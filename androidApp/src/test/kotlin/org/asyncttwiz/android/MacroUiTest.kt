package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.EnginePreferences
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.MacroEnd
import org.asyncttwiz.protocol.game.Qualifier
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
 * Macros (owner, 2026-12-06), on the tables: Alice records a round of her artifact loop (the Station sacrificing the Knickknack
 * and the Thopter the Recycler made, the Crane returning the Knickknack): the recording band with its chips, the review with
 * a choice worth a look, the repeat and its band, Table actions → Macros; Bob's table shows her repeat as one band.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class MacroUiTest {
    @get:Rule val compose = createComposeRule()
    private val loop = listOf(Choices.STATION, Choices.RECYCLER, Choices.CRANE, Choices.KNICKKNACK, Choices.SHARD, Choices.SHARD, Choices.SHARD)
    private val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD), aliceHand = loop)))
    private val toolkit = kit.toolkit
    private var version by mutableIntStateOf(0)
    /** Bob's table shown instead of Alice's. */
    private var bobView by androidx.compose.runtime.mutableStateOf(false)

    @After fun forget() = AutomatumBoards.reset()

    private fun render() {
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.a).showPlaysMillis = 0
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.b).showPlaysMillis = 0
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    val bob = bobView
                    CompositionLocalProvider(LocalEngineRoutes provides if (bob) kit.bobRoutes else kit.routes) {
                        Box(Modifier.fillMaxSize()) {
                            version
                            if (bob) TableSurface(kit.f.game, kit.bob.play(), kit.f.b, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = kit.bobToolkit::handle, toolkit = kit.bobToolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.bobRoutes.undo() }, controlsConnected = true))
                            else TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun refresh(bobActs: Boolean = true) { kit.settle(bobActs); version++; compose.waitForIdle() }
    private fun pending(): Decision? = kit.state().pending?.decision
    private fun name(s: GameState, id: ObjectId) = s.obj(id)?.definition?.faces?.first()?.name.orEmpty()

    /** Alice's own "you may untap" answered yes, her passes over her own abilities made, until her Main 1 with an empty Stack. */
    private fun resolveAll(what: String) = kit.playOn(what) {
        val s = kit.state()
        val d = s.pending?.decision
        if (d is Decision.May && d.player == kit.me && kit.alice.device.status == GameDevice.Status.YourMove)
            kit.alice.send(listOf(Input.Answer(d.id, Answer.YesNo(true))))
        else if (d == null && s.stack.isNotEmpty() && s.priority.holder == kit.me && kit.alice.device.status == GameDevice.Status.YourMove) kit.alice.pass()
        kit.state().let { it.stack.isEmpty() && it.pending == null } && kit.aliceMain()
    }

    private fun castAll() {
        for (card in loop) {
            val id = kit.hand(card).firstOrNull() ?: error("$card not in Alice's hand: ${kit.state().player(kit.me).hand.map { name(kit.state(), it) }}")
            assertTrue(toolkit.cast.start(kit.atw(id)), "$card cast: ${toolkit.error}")
            resolveAll("$card on the battlefield")
        }
    }

    /** Alice activates [source]'s ability choosing what starts with [pick], her payment the suggested one. */
    private fun activate(source: String, pick: String) {
        val s = kit.state()
        val src = kit.field(source).first()
        val first = Engine.options(s, kit.me, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == src }
        val copy = s.deepCopy()
        val inputs = mutableListOf<Input>(first)
        var input: Input = first
        for (i in 0 until 10) {
            Engine.perform(copy, input, EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != kit.me) break
            input = when (d) {
                is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.first { name(copy, it).startsWith(pick) })))
                is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { name(copy, it.id).startsWith(pick) })))
                is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                else -> break
            }
            inputs += input
        }
        assertIs<GameDevice.Acted.Sent>(kit.alice.send(inputs), "$source activated")
        resolveAll("$source's ability resolved")
    }

    /** Alice's table up to a recorded round under review. */
    private fun recorded() {
        kit.opening()
        castAll()
        refresh()
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Record macro (experimental)").performClick()
        refresh()
        compose.onNodeWithContentDescription("Recording · 0 steps", substring = true).assertExists()
        activate(Choices.STATION, Choices.KNICKKNACK)
        activate(Choices.STATION, "Thopter")
        activate(Choices.CRANE, Choices.KNICKKNACK)
        refresh()
    }

    // STK-246, STK-247, STK-249, STK-250, STK-252, TRN-010 (Macros, owner 2026-12-06): Table actions → Record macro shows the recording
    // band with the chips of the choices; Stop recording opens the review, the Thopter's choice guessed "Made this round" and
    // outlined; Repeat ×2 repeats it (the band says so) and Table actions → Macros lists it
    @Test fun recordingReviewRepeatAndMacros() {
        render()
        recorded()
        val shown = assertNotNull(kit.alice.device.macroShown()?.recording)
        compose.onNodeWithContentDescription(MacroWords.recording(shown.steps.size), substring = true).assertExists()
        compose.onAllNodes(hasTestTag("macro-chip")).onFirst().assertExists()
        captureShot("$SCREENSHOTS/macros/recording.png", "Alice recorded one round of her artifact loop (the Station sacrificing the " +
            "Knickknack and the Thopter made, the Crane returning the Knickknack): the recording band with its step count, Stop " +
            "recording and the chips of her choices with their cards.")
        compose.onNodeWithContentDescription("Stop recording").performClick()
        refresh()
        val steps = assertNotNull(kit.alice.device.macroShown()?.recording?.takeIf { it.reviewing }).steps
        compose.onNodeWithText("Macro · ${steps.size} steps").assertExists()
        val thopter = steps.indexOfFirst { s -> s.kind == "ChooseObjects" && s.slots.singleOrNull()?.token == true }
        assertIs<Qualifier.MadeThisRound>(steps[thopter].slots.single().qualifier)
        compose.onNode(hasContentDescription("Step ${thopter + 1} ", substring = true) and hasContentDescription("Made this round, worth a look", substring = true))
            .assertExists()
        captureShot("$SCREENSHOTS/macros/review.png", "Alice stopped the recording: the review lists her steps with their cards and chips, " +
            "the Thopter's \"Made this round\" outlined as worth a look; the rounds and Repeat are further down.")
        // A chip's choices: "Newest to enter" chosen for the Thopter
        compose.onNode(hasContentDescription("Step ${thopter + 1} ", substring = true) and hasTestTag("macro-chip")).performScrollTo().performClick()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/macros/chip-choices.png", "Alice tapped the Thopter's \"Made this round\" chip in the review: " +
            "its choices open, from This exact one to Ask me.")
        compose.onNodeWithText("Newest to enter").performClick()
        refresh()
        assertEquals(Qualifier.Newest, kit.alice.device.macroShown()?.recording?.steps?.get(thopter)?.slots?.single()?.qualifier)
        // Ten rounds less eight: Repeat ×2
        // The review is long (every step of hers, her passes too): its controls are scrolled to first
        repeat(8) {
            compose.onAllNodes(hasContentDescription("Decrease rounds", substring = true)).onFirst().performScrollTo().performClick()
            compose.waitForIdle()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Repeat ×2").performScrollTo()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/macros/review-rounds.png", "The end of Alice's review after she chose \"Newest to enter\" for the " +
            "Thopter and stepped the rounds down from 10: the rounds ×2 with − and +, Repeat ×2 and Cancel.")
        val life = kit.state().player(kit.me).life
        compose.onNodeWithText("Repeat ×2").performScrollTo().performClick()
        refresh()
        kit.playOn("the repeat done") { kit.alice.device.macroShown()?.run?.ended == true }
        refresh()
        assertEquals(life + 4, kit.state().player(kit.me).life)
        assertEquals(MacroEnd.Done, kit.alice.device.session.events.last { it.macro != null }.macro?.end)
        compose.onNodeWithContentDescription("Repeated 2 times").assertExists()
        captureShot("$SCREENSHOTS/macros/repeated.png", "Alice repeated her macro twice: the band says \"Repeated 2 times\" with Close.")
        compose.onAllNodes(hasContentDescription("Close")).onFirst().performClick()
        refresh()
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Macros (experimental)").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Macro of ${steps.size} steps").assertExists()
        captureShot("$SCREENSHOTS/macros/list.png", "Table actions → Macros after Alice's repeat: her saved macro with its steps, their " +
            "cards, the rounds, Repeat ×10 and Delete.")
        compose.onAllNodes(hasContentDescription("Delete macro", substring = true)).onFirst().performClick()
        refresh()
        assertTrue(kit.alice.device.settings.macros.isEmpty(), "deleted")
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Macros (experimental)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No macros in this game yet", substring = true).assertExists()
        captureShot("$SCREENSHOTS/macros/list-empty.png", "Table actions → Macros after Alice deleted her only macro: it says how to " +
            "record one.")
    }

    // STK-247, STK-251, STK-252 (Macros, owner 2026-12-06): a chip set to "Ask me" makes the repeat wait there each round, the band
    // saying why with Stop
    @Test fun aRepeatWaitingAtAskMe() {
        render()
        recorded()
        compose.onNodeWithContentDescription("Stop recording").performClick()
        refresh()
        compose.onAllNodes(hasContentDescription("Step 1 ", substring = true) and hasTestTag("macro-chip")).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ask me").performClick()
        refresh()
        compose.onNodeWithText("Repeat ×10").performScrollTo().performClick()
        refresh()
        kit.playOn("the repeat waiting") { kit.alice.device.macroShown()?.run?.let { it.ended || it.waiting != null } == true }
        refresh()
        val run = assertNotNull(kit.alice.device.macroShown()?.run)
        assertTrue(!run.ended && run.waiting != null, "waiting: $run")
        compose.onNodeWithContentDescription("Repeating a", substring = true).assertExists()
        captureShot("$SCREENSHOTS/macros/waiting.png", "Alice set the first step's chip to \"Ask me\" and repeated ×10: the band says " +
            "she repeats it, at which round and that it waits for her choice there, with Stop.")
    }

    // STK-248, STK-252 (Macros, owner 2026-12-06): the Thopter's chip set to "This exact one": that token is gone after the recorded
    // round, so the repeat stops before its first round and the band says why with Close
    @Test fun aRepeatThatStops() {
        render()
        recorded()
        compose.onNodeWithContentDescription("Stop recording").performClick()
        refresh()
        val steps = assertNotNull(kit.alice.device.macroShown()?.recording).steps
        val thopter = steps.indexOfFirst { s -> s.kind == "ChooseObjects" && s.slots.singleOrNull()?.token == true }
        compose.onNode(hasContentDescription("Step ${thopter + 1} ", substring = true) and hasTestTag("macro-chip")).performScrollTo().performClick()
        compose.waitForIdle()
        // The menu's item, not the chips saying it
        compose.onNode(hasText("This exact one") and !hasTestTag("macro-chip")).performClick()
        refresh()
        compose.onNodeWithText("Repeat ×10").performScrollTo().performClick()
        refresh()
        kit.playOn("the repeat ended") { kit.alice.device.macroShown()?.run?.ended == true }
        refresh()
        compose.onNodeWithContentDescription("Stopped after", substring = true).assertExists()
        captureShot("$SCREENSHOTS/macros/stopped.png", "Alice set the Thopter's chip to \"This exact one\" and repeated ×10: that " +
            "token is gone, so the band says the repeat stopped before its first round, naming the step and why, with Close.")
    }

    // HIS-279 (Macros, owner 2026-12-06): Bob away while Alice repeats her macro; back, his table shows her repeat as one band with
    // Skip to end, Skip 10 and Stop here; Skip to end shows it all at once
    @Test fun theOtherPlayersBand() {
        render()
        recorded()
        compose.onNodeWithContentDescription("Stop recording").performClick()
        refresh()
        kit.scenario.online[kit.f.b] = false
        kit.alice.device.macro(org.asyncttwiz.protocol.game.MacroCommand.Repeat(2))
        refresh(bobActs = false)
        kit.playOn("the repeat done", bobActs = false) { kit.alice.device.macroShown()?.run?.ended == true }
        kit.scenario.sim.deliver(kit.f.b)
        assertNotNull(kit.bob.device.macroShown()?.playback, "Bob's band: ${kit.bob.device.status}")
        bobView = true
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alice repeats a", substring = true).assertExists()
        compose.onNodeWithContentDescription("Skip 10").assertExists()
        compose.onNodeWithContentDescription("Stop here").assertExists()
        captureShot("$SCREENSHOTS/macros/playback.png", "Bob back while Alice's repeat waits to be played back: the band says she " +
            "repeats an 18-step macro twice and at which round, with Skip to end, Skip 10 and Stop here.")
        compose.onNodeWithContentDescription("Skip to end").performClick()
        compose.waitForIdle()
        assertEquals(null, kit.bob.device.macroShown()?.playback, "past her repeat")
    }
}
