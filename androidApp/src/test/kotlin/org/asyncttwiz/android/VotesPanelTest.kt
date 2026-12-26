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
import kotlin.test.assertTrue

/**
 * STK-291 (owner, 2026-12-25), CR 701.38: a vote on the table. Alice gives Bob a Goat and a Bear, then casts her Ember Verdict: she votes by
 * picking a permanent, the vote given shows as "Voted" on it and in the votes panel while Bob votes, and at the end Alice sees every vote.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class VotesPanelTest {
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

    private fun votes(game: EngineGame, name: String) {
        val state = game.device.model.engine
        val d = assertIs<Decision.ChooseObjects>(state.pending?.decision)
        assertIs<GameDevice.Acted.Sent>(game.send(listOf(Input.Answer(d.id, Answer.Objects(listOf(d.options.first {
            state.obj(it)!!.definition.faces.first().name == name }))))))
    }

    private fun EngineGame.watch() {
        startPlayback()
        var guard = 0
        while (shown?.status is GameDevice.Status.Playing && shown?.reveal == null && guard++ < 200) step()
    }

    // STK-291, TBL-253
    @Test fun everyPlayerSeesTheVotes() {
        val c = EngineGameFixture.Choices
        val spells = listOf(c.GOAT_GIFT, c.BEAR_GIFT, c.VERDICT)
        val g = EngineGameFixture(aliceCards = spells + "Mountain", bobCards = listOf("Mountain"), aliceHand = spells)
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        var now = 3_000L
        for (spell in spells) {
            assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)))
            alice.tick(now)
            now += 1_000
        }
        assertNotNull(alice.device.model.engine.pending?.voting, "the vote: ${alice.device.recentRecord(10)}")
        render(g, alice, g.a)
        compose.onAllNodes(hasTestTag(voteRowTag(0)), useUnmergedTree = true).assertCountEquals(0)
        captureShot("$SCREENSHOTS/votes/first-voter.png", "Alice cast her Ember Verdict over Bob's Goat and Bear and votes first: she taps one of " +
            "Bob's permanents on the battlefield; no arrow points at it, a vote isn't a target, and there are no votes to list yet.")
        votes(alice, "Goat Token")
        alice.tick(now)
        refresh()
        compose.onNodeWithTag(voteRowTag(0), useUnmergedTree = true).assertExists()
        compose.onNodeWithText("1 vote: you", useUnmergedTree = true).assertExists()
        // TBL-253
        compose.onNode(hasContentDescription("Goat Token, owner Bob", substring = true) and hasContentDescription(", Voted", substring = true)).assertExists()
        captureShot("$SCREENSHOTS/votes/waiting.png", "Alice voted for the Goat and waits for Bob's vote: the Goat's chip says \"Voted\" and " +
            "the votes panel lists it as a card with \"1 vote: you\"; a tap on the row flashes the Goat on the battlefield.")
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        bob.watch()
        assertEquals(g.b, bob.device.model.engine.pending?.decision?.player?.value)
        render(g, bob, g.b)
        compose.onNodeWithText("1 vote: Alice", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/votes/second-voter.png", "Bob's turn to vote: the slim bar over his pick bar lists the votes so far, Alice's for the " +
            "Goat, whose chip says \"Voted\"; he taps the permanent he votes for.")
        votes(bob, "Bear Token")
        assertNull(bob.device.reveal, "Bob voted last: he saw every vote")
        // Alice comes back with her own vote as the last thing she saw
        val (hers, his) = alice.device.session.pending to bob.device.session.pending
        val back = EngineGame(g.game.id, g.a, g.base, g.behind(hers + his, bob.device.model)
            .copy(localHeads = mapOf(g.a to hers.last().id, g.b to his.last().id)))
        back.watch()
        assertEquals(2, assertNotNull(back.shown?.reveal?.votes, "Alice's panel").votes.size)
        render(g, back, g.a)
        compose.onNodeWithText("Votes · ${c.VERDICT}").assertExists()
        compose.onNodeWithText("1 vote: Bob", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/votes/result.png", "Bob voted for the Bear, so both were tied for the most votes and exiled: Alice's panel " +
            "\"Votes · Ember Verdict\" lists every vote, one row per permanent, until her OK.")
        compose.onNode(hasTestTag("main-button") and hasContentDescription("OK")).performClick()
        refresh()
        compose.runOnIdle { assertNull(back.shown?.reveal) }
    }
}
