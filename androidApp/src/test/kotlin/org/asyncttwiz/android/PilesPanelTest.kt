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

/**
 * STK-296, STK-297 (Whims of the Fates' wording), CR 700.3: Alice gives Bob a Goat and a Bear and casts her Ember Caprice: she separates her permanents
 * into three piles, Bob his seeing hers, then both see which pile of each was picked at random.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PilesPanelTest {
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

    /** [game]'s player's answer to both their questions, as the screen's OK gives it: the named permanents in Pile 1 and in Pile 2. */
    private fun separates(game: EngineGame, vararg piles: List<String>) {
        val copy = game.device.model.engine.deepCopy()
        val inputs = piles.map { names ->
            val d = assertIs<Decision.ChooseObjects>(copy.pending?.decision)
            assertEquals(game.me, d.player.value)
            Input.Answer(d.id, Answer.Objects(names.map { n -> d.options.first { copy.obj(it)!!.definition.faces.first().name == n } })).also {
                Engine.perform(copy, it, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).changes.forEach(copy::apply)
            }
        }
        assertIs<GameDevice.Acted.Sent>(game.send(inputs))
    }

    private fun EngineGame.watch() {
        startPlayback()
        var guard = 0
        while (shown?.status is GameDevice.Status.Playing && shown?.reveal == null && guard++ < 200) step()
    }

    private val inChoice = hasAnyAncestor(hasContentDescription("Automatum choice"))
    private fun inPile(name: String, pile: Int) = hasContentDescription(name) and hasAnyAncestor(hasContentDescription("Pile $pile area")) and inChoice

    /** Taps the card [name] of the split until it is in Pile [pile]. */
    private fun moveTo(name: String, pile: Int) {
        repeat(pile - 1) { compose.onAllNodes(hasContentDescription(name) and inChoice, useUnmergedTree = true)[0].performClick(); compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(inPile(name, pile), useUnmergedTree = true).assertExists()
    }

    // STK-296, STK-297
    @Test fun everyoneSeesThePilesAndThePicks() {
        val c = EngineGameFixture.Choices
        val permanents = listOf(c.PUP, c.SHARD, c.CHIME, c.LEECH)
        val spells = permanents + listOf(c.GOAT_GIFT, c.BEAR_GIFT, c.CAPRICE)
        val g = EngineGameFixture(aliceCards = spells, bobCards = listOf("Mountain"), aliceHand = spells)
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        var now = 3_000L
        for (spell in spells) {
            assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)), spell)
            alice.tick(now)
            now += 1_000
        }
        assertNotNull(alice.device.model.engine.pending?.separating, "the split: ${alice.device.recentRecord(10)}")
        render(g, alice, g.a)
        // TablePick (D1): permanents, yet picked in the panel, as two piles are
        compose.onNode(hasText("Separate into piles") and isHeading()).assertExists()
        compose.onNode(hasText("Pile 1 · 4") and inChoice, useUnmergedTree = true).assertExists()
        for (pile in 2..3) compose.onNode(hasText("Pile $pile · 0") and inChoice, useUnmergedTree = true).assertExists()
        moveTo(c.SHARD, 2); moveTo(c.CHIME, 2); moveTo(c.LEECH, 3)
        captureShot("$SCREENSHOTS/three-piles/first-player.png", "Alice cast her Ember Caprice and is the first to separate her permanents into three piles: she " +
            "tapped the Shard and the Chime once, to Pile 2, and the Leech twice, to Pile 3; one OK makes all three piles.")
        separates(alice, listOf(c.PUP), listOf(c.SHARD, c.CHIME))
        alice.tick(now)
        refresh()
        compose.onNodeWithText("Piles so far", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Your piles", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/three-piles/waiting.png", "Alice made her three piles and waits while Bob separates his permanents: the piles made so far, " +
            "her own, stay in a panel everyone has.")
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        bob.watch()
        assertEquals(g.b, bob.device.model.engine.pending?.decision?.player?.value)
        render(g, bob, g.b)
        compose.onNode(hasText("Alice's piles") and inChoice, useUnmergedTree = true).assertExists()
        moveTo("Goat Token", 2)
        // On a phone her piles are below his: scrolled to
        compose.onAllNodes(hasContentDescription(c.LEECH) and inChoice, useUnmergedTree = true).onLast().performScrollTo()
        compose.waitForIdle()
        for (name in listOf(c.PUP, c.SHARD, c.CHIME, c.LEECH)) compose.onNode(hasContentDescription(name) and inChoice, useUnmergedTree = true).assertIsDisplayed()
        captureShot("$SCREENSHOTS/three-piles/second-player.png", "Bob separates his Goat and Bear, the Goat tapped to Pile 2, and scrolled down to the three piles " +
            "Alice made before him, under his own.")
        separates(bob, listOf("Bear Token"), listOf("Goat Token"))
        assertNotNull(bob.device.reveal?.piles, "Bob, the last to separate, sees the picks too: ${bob.device.recentRecord(10)}")
        // Alice comes back with her own split as the last thing she saw
        val (hers, his) = alice.device.session.pending to bob.device.session.pending
        val back = EngineGame(g.game.id, g.a, g.base, g.behind(hers + his, bob.device.model)
            .copy(localHeads = mapOf(g.a to hers.last().id, g.b to his.last().id)))
        back.watch()
        val picks = assertNotNull(back.shown?.reveal?.piles, "Alice's panel").picks
        assertEquals(listOf(g.a, g.b), picks.map { it.separated.player.value })
        render(g, back, g.a)
        compose.onNodeWithText("Piles · ${c.CAPRICE}").assertExists()
        for (pick in picks) compose.onNodeWithText(PileWords.picked(pick, g.a, mapOf(g.a to "Alice", g.b to "Bob")), useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasContentDescription(", picked at random", substring = true), useUnmergedTree = true).assertCountEquals(2)
        captureShot("$SCREENSHOTS/three-piles/result.png", "Both separated, one pile of each was picked at random and sacrificed: Alice's panel \"Piles · Ember " +
            "Caprice\" shows every player's three piles with the picked one framed, until her OK; Bob has the same.")
        compose.onNode(hasTestTag("main-button") and hasContentDescription("OK")).performClick()
        refresh()
        compose.runOnIdle { assertNull(back.shown?.reveal) }
    }
}
