package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-292 (owner, 2026-12-25), CR 701.23d, 401.4: Alice casts her Ember Winnowing with a big library and three cards in her graveyard: she picks
 * five cards of both in one panel, drags them into the order they go on top of her library in, and nothing else is asked. Bob sees what was exiled
 * and which cards left her graveyard, never which cards of her library she kept or any order.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class SearchBothZonesTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() {
        AutomatumBoards.reset()
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("card-appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val frame = mutableIntStateOf(0)
    private fun refresh() { compose.runOnIdle { frame.intValue++ }; compose.waitForIdle() }

    /** What the test's one content shows: [render] changes it. */
    private val shown = mutableStateOf<(@Composable () -> Unit)?>(null)

    private fun render(g: EngineGameFixture, game: EngineGame, viewer: String) {
        val names = mapOf(g.a to "Alice", g.b to "Bob")
        val routes = EngineTableRoutes(viewer, { game }, {}, { game.play() }).apply { opponentName = names.getValue(if (viewer == g.a) g.b else g.a) }
        val toolkit = TableToolkitController(viewer, { game.play() }, { routes.canAct() }, { action, _ -> routes.local(listOf(action)) },
            playBatch = { actions, _ -> routes.local(actions) }, engine = routes)
        val first = shown.value == null
        val content: @Composable () -> Unit = {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes) {
                        key(frame.intValue) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(g.game, game.play(), viewer, false, Modifier.fillMaxSize(), onIntent = toolkit::handle, toolkit = toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, waitingLine = routes.waitingLine(game.play())))
                            }
                        }
                    }
                }
            }
        }
        if (first) { shown.value = content; compose.setContent { key(shown.value) { shown.value?.invoke() } } }
        else compose.runOnIdle { shown.value = content }
        compose.waitForIdle()
    }

    /** [game]'s player's cast of the hand card [name] with their own answers, as the cast panel makes it. */
    private fun cast(game: EngineGame, name: String): List<Input> {
        val me = PlayerId(game.me)
        val card = game.device.model.engine.let { s -> s.player(me).hand.first { s.obj(it)?.definition?.faces?.first()?.name == name } }
        val copy = game.device.model.engine.deepCopy()
        val inputs = mutableListOf<Input>(Input.Cast(me, card))
        var next: Input = inputs.first()
        while (true) {
            Engine.perform(copy, next, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != me) break
            next = if (d is Decision.ManaPayment) Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                else Engine.options(copy, me, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
            inputs += next
        }
        return inputs
    }

    private fun EngineGame.watch() {
        startPlayback()
        var guard = 0
        while (shown?.status is GameDevice.Status.Playing && shown?.reveal == null && guard++ < 200) step()
    }

    private fun EngineGame.nameOf(id: ObjectId) = device.model.engine.obj(id)!!.definition.faces.first().name

    private val c = EngineGameFixture.Choices
    private val spells = listOf(c.RAIDER, c.UNMAKING, c.FLARE, c.WINNOWING)

    /** Alice with [before] cast, one after another, then her Winnowing, its search open. */
    private fun searching(g: EngineGameFixture, before: List<String>): EngineGame {
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        var now = 3_000L
        for (spell in before + c.WINNOWING) {
            assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)))
            alice.tick(now)
            now += 1_000
        }
        return alice
    }

    /** What Bob reads of [events]: their texts and the indented lines under them. */
    private fun textsForBob(g: EngineGameFixture, game: EngineGame, events: List<org.asyncttwiz.protocol.game.GameEvent>): List<String> {
        val names = mapOf(g.a to "Alice", g.b to "Bob")
        return events.map { EngineEventText.of(it, game.device.model.engine, g.b, names, Departed.of(events)) }
    }

    // STK-292, STK-286, HIS-062, HIS-233, HIS-114
    @Test fun fiveOfBothZonesThenTheirOrder() {
        // More than 40 cards in the library, on a phone
        val g = EngineGameFixture(aliceCards = listOf("Mountain", c.CHAPLAIN, c.WHELP, c.SCOUT, c.SEEKING, c.LANTERN, "Mountain", c.PORTENT),
            bobCards = listOf("Mountain"), aliceHand = spells, deckSize = 50)
        val alice = searching(g, spells - c.WINNOWING)
        val search = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "the search: ${alice.device.recentRecord(10)}")
        val engine = alice.device.model.engine
        val library = engine.player(PlayerId(g.a)).library.toList()
        val graveyard = engine.player(PlayerId(g.a)).graveyard.toList()
        val graveyardNames = graveyard.associate { (it as ObjectId.Card).card to alice.nameOf(it) }
        assertTrue(library.size > 40, "${library.size} cards")
        assertEquals(setOf(c.RAIDER, c.UNMAKING, c.FLARE), graveyard.map { alice.nameOf(it) }.toSet())
        assertEquals((library + graveyard).toSet(), search.options.toSet())
        assertEquals(5 to 5, search.min to search.max)
        render(g, alice, g.a)
        compose.onNode(hasText("Your library") and isHeading()).assertExists()
        compose.onNode(hasText("Your graveyard") and isHeading()).assertExists()
        compose.onNodeWithText("Tap 5 cards, then OK.").assertExists()
        captureShot("$SCREENSHOTS/search-both/picker.png", "Alice cast her Ember Winnowing with ${library.size} cards in her library and three in her " +
            "graveyard: one panel asks for five of them, her library's cards under \"Your library\", her graveyard's under \"Your graveyard\".")
        // Five picked: two of the graveyard, three different ones of the library
        val fromGraveyard = listOf(c.RAIDER, c.FLARE).map { name -> graveyard.first { alice.nameOf(it) == name } }
        val fromLibrary = listOf(c.WHELP, c.SEEKING, c.LANTERN).map { name -> library.first { alice.nameOf(it) == name } }
        val picked = listOf(fromLibrary[0], fromGraveyard[0], fromLibrary[1], fromLibrary[2], fromGraveyard[1])
        for (id in picked) {
            val zone = if (id in library) "Your library, ${library.size}" else "Your graveyard, ${graveyard.size}"
            compose.onAllNodes(hasContentDescription(alice.nameOf(id)) and hasAnyAncestor(hasContentDescription(zone))).onFirst().performScrollTo().performClick()
            compose.waitForIdle()
        }
        captureShot("$SCREENSHOTS/search-both/picked.png", "The same panel with five cards picked, three of her library and two of her graveyard: the picked ones have " +
            "a violet border and their number, and OK is ready.")
        compose.onNodeWithText("OK").performClick()
        alice.tick(20_000)
        refresh()
        val order = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "the order: ${alice.device.recentRecord(10)}")
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, order.text)
        assertEquals(5, order.options.size)
        // HIS-288: her own line names her cards, in the order she picked them
        val own = EngineEventText.of(alice.device.session.pending.last(), alice.device.model.engine, g.a, mapOf(g.a to "Alice", g.b to "Bob"), Departed.NONE)
        assertTrue("You chose ${c.WHELP} in your library, ${c.RAIDER} in your graveyard, ${c.SEEKING} in your library and 2 more" in own, own)
        assertNull(alice.shown?.reveal, "her own exile opens no panel before the order")
        assertEquals(library.size + graveyard.size - 5, alice.device.model.engine.exile.size)
        compose.onNode(hasText("Order library") and isHeading()).assertExists()
        captureShot("$SCREENSHOTS/search-both/order.png", "The five cards she picked in the list triggers are ordered in, titled \"Order library\": row 1 " +
            "goes on top of her library; the other cards are in exile already.")
        // Bob, who watches from his keep on: what was exiled, then waiting for her order
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        val panels = mutableListOf<GameDevice.Reveal>()
        bob.watch()
        val exiled = assertNotNull(bob.shown?.reveal, "Bob's panel of the exiled cards")
        assertNotNull(exiled.exiled)
        assertEquals(library.size - 3, exiled.cards.size)
        panels += exiled
        render(g, bob, g.b)
        captureShot("$SCREENSHOTS/search-both/other-exiled.png", "Bob's screen: the cards exiled from Alice's library, face up for everyone, in the panel " +
            "every exile from a library opens; nothing tells which cards she kept.")
        compose.runOnIdle { bob.dismissReveal(exiled, 0L) }
        bob.watch()
        assertNull(bob.shown?.reveal)
        render(g, bob, g.b)
        captureShot("$SCREENSHOTS/search-both/other-waiting.png", "Bob waits while Alice orders the five cards: he sees her library face down, her graveyard and " +
            "the exiled cards, and that she is choosing, not the cards she kept or their order.")
        // Alice drags her second card to the top
        render(g, alice, g.a)
        compose.onAllNodesWithContentDescription("Drag to reorder").onFirst().performTouchInput {
            down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 8f)) }; up() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/search-both/order-dragged.png", "The same list after its first row was dragged down one place: the second card picked is now 1, " +
            "on top of her library.")
        compose.onNodeWithText("OK").performClick()
        alice.tick(30_000)
        refresh()
        val after = alice.device.model.engine
        assertNull(after.pending)
        val wanted = listOf(picked[1], picked[0]) + picked.drop(2)
        assertEquals(wanted.map { (it as ObjectId.Card).card }, after.player(PlayerId(g.a)).library.map { (it as ObjectId.Card).card })
        assertEquals(11, after.player(PlayerId(g.a)).life, "20 and 2 of the Flare, less 11")
        // Nothing Bob reads or is shown names a card of her library she kept, or tells an order
        val events = alice.device.session.pending
        val texts = textsForBob(g, alice, events)
        assertTrue(texts.any { "chose ${c.FLARE} in Alice's graveyard, ${c.RAIDER} in Alice's graveyard and 3 cards in Alice's library" in it }, "$texts")
        assertTrue(texts.any { "Alice ordered the cards" in it }, "$texts")
        val end = EngineGame(g.game.id, g.b, g.base, g.behind(events, alice.device.model))
        var guard = 0
        while (guard++ < 20) {
            end.watch()
            val panel = end.shown?.reveal ?: break
            panels += panel
            end.dismissReveal(panel, 0L)
        }
        val left = assertNotNull(panels.firstOrNull { it.left != null }, "the graveyard's cards that went into her library")
        assertEquals(listOf(c.FLARE, c.RAIDER), left.cards.map { graveyardNames.getValue(it) }, "by name, not in her order")
        val libraryKept = fromLibrary.map { (it as ObjectId.Card).card }.toSet()
        for (panel in panels) assertTrue(panel.cards.none { it in libraryKept }, "a kept library card in ${panel.sourceName}'s panel")
        assertTrue(Host.visible(end.device.model.engine, PlayerId(g.b)).none { it in end.device.model.engine.player(PlayerId(g.a)).library })
    }

    // STK-292: with no card in the graveyard only the library's cards are there, with no heading for a zone that has none
    @Test fun anEmptyGraveyard() {
        val g = EngineGameFixture(aliceCards = listOf("Mountain", c.CHAPLAIN, c.WHELP, c.SCOUT), bobCards = listOf("Mountain"), aliceHand = listOf(c.WINNOWING))
        val alice = searching(g, emptyList())
        val search = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision)
        assertEquals(alice.device.model.engine.player(PlayerId(g.a)).library.toSet(), search.options.toSet())
        render(g, alice, g.a)
        compose.onNode(hasText("Your graveyard") and isHeading()).assertDoesNotExist()
        compose.onNodeWithText("Tap 5 cards, then OK.").assertExists()
        captureShot("$SCREENSHOTS/search-both/empty-graveyard.png", "The same search with an empty graveyard: only her library's cards, without a heading.")
    }
}
