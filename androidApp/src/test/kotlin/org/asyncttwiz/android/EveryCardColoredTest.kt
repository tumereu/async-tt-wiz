package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.ScrollState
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
import arcanum.api.Color
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayZone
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
import kotlin.test.assertTrue

/**
 * TBL-254 (owner, 2026-12-25; Painter's Servant's wording): an effect that colours every card, on the table. Alice gives Bob a Bear, casts her
 * Ember Tinter and chooses blue: the Tinter's chip names the colour, and Inspect of a card in hand and of a permanent names it with its source.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-xhdpi")
class EveryCardColoredTest {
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

    /** What [viewer] sees holding [card]: Inspect of it alone, drawn over the table's background. */
    private fun inspect(g: EngineGameFixture, game: EngineGame, viewer: String, card: PlayCard): List<InspectGroup> {
        val groups = gameInspectGroups(game.play(), viewer, ManualInspection(g.game.id, game.play().playId, card.id, listOf(card.faceId)), card,
            mapOf(g.a to "Alice", g.b to "Bob"))
        compose.runOnIdle { shown.value = { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } } }
        compose.waitForIdle()
        return groups
    }

    private fun EngineGame.card(name: String, zone: PlayZone): PlayCard = play().board.let { board ->
        val inZone = board.containers.filter { it.zone == zone }.flatMap { it.cards }.toSet()
        board.cards.first { card -> card.id in inZone && play().definitions.first { it.digest == card.definition }.definition.faces.first().name == name }
    }

    // TBL-254, TBL-113, TBL-136, TBL-245
    @Test fun theChosenColourIsNamedOnEveryCard() {
        val c = EngineGameFixture.Choices
        val spells = listOf(c.BEAR_GIFT, c.TINTER, c.PLOTTER)
        val g = EngineGameFixture(aliceCards = spells + "Mountain", bobCards = listOf("Mountain"), aliceHand = spells)
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, c.BEAR_GIFT)))
        alice.tick(3_000)
        // Her cast up to the choice, which she makes on the table
        assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, c.TINTER).filterNot { it is Input.Answer && it.answer is Answer.ColorChoice }))
        alice.tick(4_000)
        val choice = assertIs<Decision.ChooseColor>(alice.device.model.engine.pending?.decision, "the colour: ${alice.device.recentRecord(10)}")
        render(g, alice, g.a)
        captureShot("$SCREENSHOTS/every-card-colored/picker.png", "Alice cast her Ember Tinter, which makes every card the colour she chooses as it " +
            "enters: the colour picker asks for it.")
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.Answer(choice.id, Answer.ColorChoice(Color.Blue)))))
        alice.tick(5_000)
        refresh()
        compose.onNode(hasContentDescription("${c.TINTER}, owner Alice", substring = true) and hasContentDescription(", Blue", substring = true))
            .assertExists()
        // Owner, 2026-12-27: nothing on the other permanents
        val board = assertNotNull(alice.play().values).computed
        val bearId = alice.card("Bear Token", PlayZone.BATTLEFIELD).id
        assertEquals(emptyList(), board.cards.getValue(bearId).marks)
        assertEquals(setOf(alice.card(c.TINTER, PlayZone.BATTLEFIELD).id), board.withEffects)
        captureShot("$SCREENSHOTS/every-card-colored/board.png", "She chose blue: only the Tinter says so, with its chip \"Blue\" and the violet " +
            "sparkle; Bob's Bear, blue too now, has neither, and no card's frame changes its tint.")
        val inHand = inspect(g, alice, g.a, alice.card(c.PLOTTER, PlayZone.HAND))
        assertEquals(listOf("Red, also blue: ${c.TINTER}"), inHand.single().changes.map { it.text })
        captureShot("$SCREENSHOTS/every-card-colored/inspect-hand.png", "Alice holds a red card in her hand: Inspect lists the colour it had, the one " +
            "added and what adds it.")
        val bear = alice.card("Bear Token", PlayZone.BATTLEFIELD)
        assertTrue("Green, also blue: ${c.TINTER}" in inspect(g, alice, g.a, bear).single().changes.map { it.text })
        captureShot("$SCREENSHOTS/every-card-colored/inspect-permanent.png", "Alice holds Bob's Bear: the same line with the permanent's other changes.")
        // Bob reads the same of what he sees, and nothing about the cards of Alice's hand
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        bob.watch()
        assertTrue("Green, also blue: ${c.TINTER}" in inspect(g, bob, g.b, bear).single().changes.map { it.text })
        val hidden = bob.play().board.let { board -> board.cards.filter { card -> board.containers.first { card.id in it.cards }
            .let { it.zone == PlayZone.HAND && it.accountId == g.a } } }
        assertTrue(hidden.isNotEmpty())
        for (card in hidden) assertEquals(emptyList(), inspect(g, bob, g.b, card).flatMap { it.changes })
    }
}
