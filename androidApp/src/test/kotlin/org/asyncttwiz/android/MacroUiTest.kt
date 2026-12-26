package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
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
import org.asyncttwiz.protocol.game.MacroCommand
import org.asyncttwiz.protocol.game.MacroEnd
import org.asyncttwiz.protocol.game.MacroStep
import org.asyncttwiz.protocol.game.Macros
import org.asyncttwiz.protocol.game.Qualifier
import org.asyncttwiz.protocol.game.ResponseMode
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
 * Macros (owner, 2026-12-06, 2026-12-23, 2026-12-24), on the tables. Alice records a round of her loop, in Control: the recording bar
 * over her hand, the question what a choice means as she makes it, the review, the repeat and its bar, Table actions → Macros. Bob's
 * table tells him of her repeat over the main button, with the skips; he skips, resolves, goes back with Undo and responds.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class MacroUiTest {
    @get:Rule val compose = createComposeRule()
    /** The artifact loop: the Station sacrificing the Knickknack and the Thopter the Recycler made of it, the Crane returning the
     * Knickknack for {1}, which a Shard pays: three rounds of it. */
    private val artifacts = listOf(Choices.STATION, Choices.RECYCLER, Choices.CRANE, Choices.KNICKKNACK, Choices.SHARD, Choices.SHARD, Choices.SHARD)
    private lateinit var kit: EngineTableKit
    private var version by mutableIntStateOf(0)
    /** Bob's table shown instead of Alice's. */
    private var bobView by mutableStateOf(false)
    /** The table shown as with the timeline open. */
    private var timeline by mutableStateOf(false)

    private enum class Screen { Portrait, Landscape, Desktop }

    @After fun forget() = AutomatumBoards.reset()

    private fun render(screen: Screen = Screen.Portrait) {
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.a).showPlaysMillis = 0
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.b).showPlaysMillis = 0
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    val bob = bobView
                    val routes = if (bob) kit.bobRoutes else kit.routes
                    val toolkit = if (bob) kit.bobToolkit else kit.toolkit
                    val viewer = if (bob) kit.f.b else kit.f.a
                    version
                    val play = (if (bob) kit.bob else kit.alice).play()
                    val table = @androidx.compose.runtime.Composable {
                        TableSurface(kit.f.game, play, viewer, screen != Screen.Portrait, Modifier.fillMaxSize(), connected = true,
                            onIntent = toolkit::handle, toolkit = toolkit,
                            runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true, reviewing = timeline))
                    }
                    if (screen == Screen.Desktop) CompositionLocalProvider(LocalAppLayout provides AppLayout.Desktop, LocalEngineRoutes provides routes,
                        LocalDesktopFrame provides DesktopFrame(false)) {
                        Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
                            DesktopTopRow(kit.f.game, play, viewer, toolkit, reviewing = false, navigation = {}, returnCurrent = null,
                                changes = null, dockOpen = false, toggleDock = {}, chat = null, chatUnread = 0)
                            Box(Modifier.weight(1f).fillMaxWidth()) { table() }
                        }
                    } else CompositionLocalProvider(LocalEngineRoutes provides routes) { Box(Modifier.fillMaxSize()) { table() } }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun refresh(bobActs: Boolean = true) { kit.settle(bobActs); version++; compose.waitForIdle() }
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

    private fun cast(card: String) {
        val id = kit.hand(card).firstOrNull() ?: error("$card not in Alice's hand: ${kit.state().player(kit.me).hand.map { name(kit.state(), it) }}")
        assertTrue(kit.toolkit.cast.start(kit.atw(id)), "$card cast: ${kit.toolkit.error}")
        resolveAll("$card on the battlefield")
    }

    /** Alice activates [source]'s [nth] ability choosing what starts with [pick], her payment the suggested one; it stays on the Stack. */
    private fun use(source: String, pick: String = "", nth: Int = 0) {
        val s = kit.state()
        val src = kit.field(source).first()
        val first = Engine.options(s, kit.me, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().filter { it.source == src }.distinctBy { it.ability }[nth]
        val copy = s.deepCopy()
        // As her action begins (STK-277): every choice asked of her while she records
        Host.askEveryChoice(copy, kit.me, kit.alice.device.everyChoice)?.let(copy::apply)
        val inputs = mutableListOf<Input>(first)
        var input: Input = first
        for (i in 0 until 10) {
            Engine.perform(copy, input, EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != kit.me) break
            input = when (d) {
                // The newest of several
                is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.filter { name(copy, it).startsWith(pick) }.maxBy { copy.obj(it)!!.timestamp })))
                is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { name(copy, it.id).startsWith(pick) })))
                is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                else -> break
            }
            inputs += input
        }
        assertIs<GameDevice.Acted.Sent>(kit.alice.send(inputs), "$source activated")
    }

    private fun activate(source: String, pick: String = "", nth: Int = 0) { use(source, pick, nth); resolveAll("$source's ability resolved") }

    /** Alice's table with the artifact loop's cards on the battlefield, Table actions → Record macro pressed. */
    private fun recording(screen: Screen = Screen.Portrait) {
        kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD), aliceHand = artifacts)))
        render(screen)
        kit.opening()
        artifacts.forEach(::cast)
        refresh()
        record()
    }

    private fun record() {
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Record macro (experimental)").performClick()
        refresh()
        compose.onNodeWithContentDescription("Recording").assertExists()
        compose.onNodeWithText("Play one round: each thing you do is a step").assertExists()
    }

    private fun steps(): List<MacroStep> = assertNotNull(kit.alice.device.macroShown()?.recording).steps
    /** The place of the recorded round's choice of a token. */
    private fun tokenStep(): Int = steps().indexOfFirst { s -> s.slots.singleOrNull()?.token == true }
    /** The number the player reads of the step at [place] (the passes between steps have none, STK-246). */
    private fun number(place: Int): Int = Macros.number(steps(), place)

    /** The artifact loop's round recorded, the question about its Thopter answered with the likeliest way, up to the review. */
    private fun reviewing() {
        recording()
        activate(Choices.STATION, Choices.KNICKKNACK)
        activate(Choices.STATION, "Thopter")
        refresh()
        compose.onNodeWithText("The 1st made this round, by step ${madeBy()}").performClick()
        refresh()
        activate(Choices.CRANE, Choices.KNICKKNACK)
        refresh()
        compose.onNodeWithText("Stop recording").performClick()
        refresh()
        compose.onNodeWithText("Macro · ${Macros.count(steps())} steps").assertExists()
    }

    /** The step that made the Thopter chosen, as the player reads it. */
    private fun madeBy(): Int = number(steps()[tokenStep()].picks.single().readings.firstNotNullOf { it.single() as? Qualifier.MadeThisRound }.step)

    private fun chip(step: Int) = compose.onNode(hasTestTag("macro-chip") and hasContentDescription("Step ${number(step)} ", substring = true))

    // STK-246, STK-247, STK-248, STK-249, STK-250, STK-252, STK-253, STK-271, STK-266, STK-270, TRN-010 (Macros, owner 2026-12-06, 2026-12-23): the whole of Alice's
    // side: a Knickknack with no other copy isn't asked about, the Thopter is, as she sacrifices it; the review, a chip changed
    // there, the repeat to its end, the list, the saved macro reviewed again and deleted
    @Test fun recordingReviewRepeatAndMacros() {
        recording()
        activate(Choices.STATION, Choices.KNICKKNACK)
        refresh()
        assertNull(kit.alice.device.macroShown()?.recording?.ask, "one Knickknack: nothing to ask")
        compose.onNodeWithContentDescription(MacroWords.recording(MacroWords.counted(steps()))).assertExists()
        compose.onAllNodes(hasTestTag("macro-chip")).onFirst().assertExists()
        captureShot("$SCREENSHOTS/macros/recording.png", "Alice records one round of her artifact loop and has sacrificed the Knickknack to the " +
            "Station: the recording's bar over her hand counts the steps, says in words what came last and shows her choice with its card, a chip " +
            "saying what a later round chooses, and Stop recording.")
        // The Thopter it made: asked about as she sacrifices it, the ability still on the Stack
        use(Choices.STATION, "Thopter")
        refresh()
        compose.onNodeWithText("Which one each round?").assertExists()
        // STK-247, STK-044, TBL-239, TBL-104 (owner, 2026-11-19: a token without its picture is an error): no Thopter is left on the board, and the one chosen is still drawn as it was there,
        // and inspected by a hold
        assertTrue(kit.state().battlefield.none { name(kit.state(), it).startsWith("Thopter") }, "sacrificed as a cost")
        val thopterCard = hasContentDescription("Thopter Token") and SemanticsMatcher.expectValue(ChoiceCardValues, "Artifact, Creature, 1/1")
        val chosen = compose.onNode(thopterCard)
        chosen.assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        chosen.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(CardPeekHoldMillis + 250)
        compose.onNodeWithTag("card-inspection").assertExists()
        compose.onNodeWithContentDescription("Card image: Thopter Token").assertExists()
        chosen.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("card-inspection").assertDoesNotExist()
        captureShot("$SCREENSHOTS/macros/question.png", "Alice, recording, just sacrificed the Thopter Token the round made: a panel over her hand " +
            "asks which one each round, showing the token, the step and how many there were to choose from, with each way it can be meant as a " +
            "button, the likeliest filled.")
        // STK-268: she plays on without saying: the game's next question to her waits until she has
        untapAsked()
        refresh()
        compose.onNodeWithText("Which one each round?").assertExists()
        compose.onNodeWithText("Yes").assertDoesNotExist()
        compose.onNodeWithText("The 1st made this round, by step ${madeBy()}").performClick()
        refresh()
        compose.onNodeWithText("Which one each round?").assertDoesNotExist()
        compose.onNodeWithText("Yes").assertExists()
        val thopter = tokenStep()
        assertIs<Qualifier.MadeThisRound>(steps()[thopter].slots.single().qualifier)
        resolveAll("the Station's ability resolved")
        activate(Choices.CRANE, Choices.KNICKKNACK)
        refresh()
        compose.onNodeWithText("Stop recording").performClick()
        refresh()
        val steps = Macros.count(steps())
        assertTrue(steps < steps().size, "her passes between them aren't counted")
        compose.onNodeWithText("Macro · $steps steps").assertExists()
        compose.onNodeWithText("Repeat ×10").assertIsDisplayed()
        compose.onAllNodes(thopterCard).onFirst().assertExists()
        captureShot("$SCREENSHOTS/macros/review.png", "Alice stopped the recording: the review lists her steps in words, each choice with its card " +
            "and a chip saying what a later round chooses, her passes between them as thin lines saying what they let resolve; under the scrolling " +
            "steps the rounds, Close and Repeat ×10 stay in sight.")
        // A chip's choices: "The newest" chosen for the Thopter
        chip(thopter).performScrollTo().performClick()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/macros/chip-choices.png", "Alice tapped the Thopter's chip in the review: every way a later round may choose it, " +
            "the one it has now checked.")
        compose.onNode(hasText("The newest") and !hasTestTag("macro-chip")).performClick()
        refresh()
        assertEquals("Thopter Token", assertIs<Qualifier.Newest>(steps()[thopter].slots.single().qualifier).name)
        // Ten rounds less eight: Repeat ×2
        repeat(8) { compose.onNodeWithContentDescription("One less").performClick(); compose.waitForIdle() }
        val life = kit.state().player(kit.me).life
        compose.onNodeWithText("Repeat ×2").performClick()
        refresh()
        kit.playOn("the repeat done") { kit.alice.device.macroShown()?.run?.ended != null }
        refresh()
        assertEquals(life + 4, kit.state().player(kit.me).life)
        assertEquals(MacroEnd.Done, kit.alice.device.session.events.last { it.macro != null }.macro?.end)
        compose.onNodeWithContentDescription("Repeated 2 times").assertExists()
        captureShot("$SCREENSHOTS/macros/repeated.png", "Alice repeated her macro twice: the bar over her hand says \"Repeated 2 times\", with Close.")
        compose.onNodeWithText("Close").performClick()
        refresh()
        assertNull(kit.alice.device.macroShown(), "closed")
        macrosList()
        compose.onNodeWithContentDescription("Macro of $steps steps").assertExists()
        // STK-250: in the list too, the recording and the rounds of its repeat long over
        compose.onAllNodes(thopterCard).onFirst().assertExists()
        captureShot("$SCREENSHOTS/macros/list.png", "Table actions → Macros after Alice's repeat: her saved macro with its steps in words, their " +
            "cards, the rounds, Repeat ×10, Review and Delete.")
        compose.onNodeWithText("Review").performClick()
        refresh()
        compose.onNodeWithText("Macro · $steps steps").assertExists()
        compose.onNodeWithText("Close").performClick()
        refresh()
        macrosList()
        compose.onNodeWithContentDescription("Delete macro", substring = true).performClick()
        refresh()
        assertTrue(kit.alice.device.settings.macros.isEmpty(), "deleted")
        macrosList()
        compose.onNodeWithText("No macros in this game yet", substring = true).assertExists()
        captureShot("$SCREENSHOTS/macros/list-empty.png", "Table actions → Macros after Alice deleted her only macro: it says how to record one.")
    }

    // STK-271, STK-044 (owner 2026-12-23): a question the game asks while recording has the place over the hand to itself, the recording's bar
    // back after it: the Station's "you may untap" answered in its panel
    @Test fun theRecordingBarGivesWayToAPanel() {
        recording()
        use(Choices.STATION, Choices.KNICKKNACK)
        untapAsked()
        refresh()
        compose.onNodeWithText("Yes").assertIsDisplayed()
        compose.onNodeWithContentDescription("Recording · ", substring = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/macros/panel-while-recording.png", "While Alice records, the Station's trigger asks whether she untaps it: the " +
            "game's question has the place over her hand to itself; the recording's bar is back once she has answered.")
        compose.onNodeWithText("Yes").performClick()
        refresh()
        assertTrue(!untaps(), "answered in its panel")
        compose.onNodeWithContentDescription("Recording · ", substring = true).assertExists()
    }

    private fun untaps() = (kit.state().pending?.decision as? Decision.May)?.player == kit.me

    /** Alice passes over her own abilities until the Station asks whether she untaps it. */
    private fun untapAsked() = kit.playOn("the Station's you may untap") {
        val s = kit.state()
        if (s.pending == null && s.stack.isNotEmpty() && s.priority.holder == kit.me && kit.alice.device.status == GameDevice.Status.YourMove) kit.alice.pass()
        untaps()
    }

    private fun macrosList() {
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Macros (experimental)").performClick()
        compose.waitForIdle()
    }

    // STK-248, STK-249, STK-252, STK-269 (Macros, owner 2026-12-06, 2026-12-23, 2026-12-24): the Thopter meant as "Exactly this one", gone since the
    // recorded round: the review says at once why the next round can't be made, there and at the step, Repeat greyed; made "Made this round"
    // again it repeats until the Shards run out, the bar saying after how many rounds, at which step and why
    @Test fun aRepeatThatCantBeginAndOneThatStops() {
        reviewing()
        val thopter = tokenStep()
        chip(thopter).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Exactly this one") and !hasTestTag("macro-chip")).performClick()
        refresh()
        compose.onNodeWithText("Can't repeat it now: step ${number(thopter)}, the Thopter Token is gone").assertIsDisplayed()
        compose.onNodeWithText("The Thopter Token is gone").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/cant-begin.png", "Alice set the Thopter to \"Exactly this one\": that token is gone, so the next round can't be " +
            "made. The review says so at once over its buttons, Repeat ×10 greyed, and marks the step, scrolled into view.")
        compose.onNodeWithText("Repeat ×10").performClick()
        refresh()
        assertNull(kit.alice.device.macroShown()?.run, "nothing of it made")
        chip(thopter).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("The 1st made this round, by step ${madeBy()}") and !hasTestTag("macro-chip")).performClick()
        refresh()
        compose.onNodeWithText("Can't repeat it now", substring = true).assertDoesNotExist()
        val crane = number(steps().indexOfFirst { it.text == "Activate ${Choices.CRANE}" })
        compose.onNodeWithText("Repeat ×10").performClick()
        refresh()
        kit.playOn("the repeat ended") { kit.alice.device.macroShown()?.run?.ended != null }
        refresh()
        compose.onNodeWithContentDescription("Stopped after 2 of 10: step $crane, not enough mana for ${Choices.CRANE}'s ability").assertExists()
        captureShot("$SCREENSHOTS/macros/stopped.png", "Alice repeated her macro ×10 with two Shards left to pay for it: the bar over her hand says " +
            "the repeat stopped after 2 of 10 rounds, at which step and why, with Close.")
    }

    // STK-277, TRN-059, WEB-031 (owner, 2026-12-24): while Alice records, the response mode's cell says Control and stays so: a tap changes nothing, holding it says why,
    // and neither the mode's key nor the hold key changes it; her own mode is there again once she stops
    @Test fun theResponseModeWhileRecording() {
        kit = foundry()
        render()
        refresh()
        val cell = compose.onNodeWithContentDescription("Response mode")
        fun reads(mode: ResponseMode) = cell.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, mode.label()))
        reads(ResponseMode.AutoSkip)
        record()
        reads(ResponseMode.FullControl)
        cell.assertIsNotEnabled().performClick()
        refresh()
        reads(ResponseMode.FullControl)
        // The recording uses the other two as they are set (owner, 2026-12-25: each quick action shows the state really used): they say so and can be changed
        val set = kit.alice.device.settings
        compose.onNodeWithContentDescription("Assume resolves setting").assertIsEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, set.assume.label()))
        val autotap = compose.onNodeWithContentDescription("Autotap mana")
        fun autotapReads(on: Boolean) = autotap.assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (on) "On" else "Off"))
        autotapReads(set.autotap)
        autotap.performClick()
        refresh()
        autotapReads(!set.autotap)
        assertEquals(!set.autotap, kit.alice.device.settings.autotap, "the setting itself, used from the next cast on")
        autotap.performClick()
        refresh()
        autotapReads(set.autotap)
        assertTrue(!kit.routes.nextResponseMode(), "the mode's key")
        assertNull(kit.routes.holdControl("Control"), "the hold key: already Control")
        assertEquals(ResponseMode.AutoSkip, kit.alice.device.settings.mode, "her own mode stays set")
        // The refusal's bubble after the tap has faded before the hold
        compose.mainClock.advanceTimeBy(REFUSAL_BUBBLE_MILLIS + 500)
        cell.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithText(recordingModeReason(ResponseMode.AutoSkip)).assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/mode-while-recording.png", "Alice, recording a macro, holds the response mode's cell: it is Control for as long as she " +
            "records and a tap doesn't change it; the tooltip says why, and that it is Quick again afterwards.")
        cell.performTouchInput { up() }
        activate(Choices.FOUNDRY)
        refresh()
        compose.onNodeWithText("Stop recording").performClick()
        refresh()
        compose.onNodeWithText("Close").performClick()
        refresh()
        reads(ResponseMode.AutoSkip)
        cell.assertIsEnabled()
        assertTrue(kit.routes.nextResponseMode(), "changed as ever")
        assertTrue(kit.alice.device.settings.mode != ResponseMode.AutoSkip)
    }

    // STK-249, STK-250 (owner, 2026-12-24): a review closed with a choice still to be said keeps the macro: the list says so, and its Repeat opens the review
    // at that choice first; said there, it repeats
    @Test fun aMacroWithAChoiceStillToBeSaid() {
        kit = foundry()
        render()
        foundryRound(answer = false)
        resolveAll("the Foundry's ability resolved")
        refresh()
        compose.onNodeWithText("Stop recording").performClick()
        refresh()
        compose.onNodeWithText("First say what you mean in step 3.").assertIsDisplayed()
        compose.onNodeWithText("Repeat ×10").assertIsNotEnabled()
        captureShot("$SCREENSHOTS/macros/review-to-say.png", "Alice stopped the recording before saying which Thopter Token she means: the review asks it at its " +
            "step and says so over its buttons, Repeat ×10 greyed until she has; Close keeps the macro as it is.")
        compose.onNodeWithText("Close").performClick()
        refresh()
        assertNull(kit.alice.device.macroShown(), "the review closed")
        macrosList()
        compose.onNodeWithText("1 choice still to say what you mean by").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/list-to-say.png", "Table actions → Macros after Alice closed that review: her macro is there, with a line saying one choice " +
            "is still to be said; its Repeat ×10 opens the review at it first.")
        compose.onNodeWithText("Repeat ×10").performClick()
        refresh()
        compose.onNodeWithText("First say what you mean in step 3.").assertIsDisplayed()
        assertNull(kit.alice.device.macroShown()?.run, "nothing repeated yet")
        compose.onNodeWithText("The newest").performScrollTo().performClick()
        refresh()
        compose.onNodeWithText("First say what you mean", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Repeat ×10").assertIsEnabled()
    }

    // STK-282, STK-252 (owner, 2026-12-24): Bob responded in the 2nd of Alice's 5 rounds. His response and that round dealt with, the bar over her hand
    // offers the rounds left; pressed, they are made
    @Test fun theRoundsLeftAfterAResponse() {
        bobAtTheRepeat(5, Screen.Portrait)
        while (round() < 2) {
            kit.bob.act(assertIs<GameDevice.Status.Stopped>(kit.bob.device.status).assumed)
            kit.scenario.settle()
        }
        assertIs<GameDevice.Acted.Sent>(kit.bob.send(listOf(Input.Cast(kit.other, kit.hand(Choices.GLINT, kit.other).first()))))
        kit.scenario.confirmStops[kit.f.b] = true
        kit.scenario.settle()
        bobView = false; version++; compose.waitForIdle()
        compose.onNodeWithContentDescription("Bob responded in round 2 of 5").assertExists()
        compose.onNodeWithText("Repeat 3 more").assertDoesNotExist()
        resolveAll("his Glint and her Thopter resolved")
        activate(Choices.FOUNDRY, "Thopter", nth = 1)
        refresh()
        compose.onNodeWithContentDescription("Bob responded in round 2 of 5").assertExists()
        compose.onNodeWithText("Repeat 3 more").assertIsDisplayed()
        fun box(text: String) = compose.onNode(hasText(text) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue(box("Close").left - box("Repeat 3 more").right >= 4f, "the two buttons lie apart: ${box("Repeat 3 more")} ${box("Close")}")
        captureShot("$SCREENSHOTS/macros/rest.png", "Bob responded in the 2nd of the 5 rounds Alice repeats. His response has resolved and she has played that round " +
            "to its end: the bar over her hand offers the three rounds left, with Close.")
        val life = kit.state().player(kit.me).life
        compose.onNodeWithText("Repeat 3 more").performClick()
        refresh()
        kit.playOn("the rounds left made") { kit.alice.device.macroShown()?.run?.ended != null }
        refresh()
        assertEquals(life + 3, kit.state().player(kit.me).life)
        compose.onNodeWithContentDescription("Repeated 3 times").assertExists()
        compose.onNodeWithText("Repeat 3 more").assertDoesNotExist()
    }

    // STK-247, WEB-018, WEB-019 (owner 2026-12-23): the question in landscape, at the left over the bottom bar as every panel there
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun theQuestionInLandscape() {
        kit = foundry()
        render(Screen.Landscape)
        foundryRound(answer = false)
        compose.onNodeWithText("Which one each round?").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/question-landscape.png", "In landscape Alice, recording, sacrificed one of her three Thopter Tokens: the panel " +
            "at the left over the bottom bar asks which one each round, with each way it can be meant as a button.")
    }

    // STK-247, WEB-018, WEB-019, WEB-032: and on the desktop table, a strip over the bottom band; 1 answers with the first way
    @Config(qualifiers = "w1440dp-h900dp-land-mdpi")
    @Test fun theQuestionOnTheDesktop() {
        kit = foundry()
        render(Screen.Desktop)
        foundryRound(answer = false)
        compose.onNodeWithText("Which one each round?").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/question-desktop.png", "On the desktop table Alice, recording, sacrificed one of her three Thopter Tokens: a " +
            "strip over the bottom band asks which one each round, with each way it can be meant as a button, the keys 1 to 9 answering.")
    }

    /** Alice with the Foundry and two Thopters it made, Bob holding free instants. */
    private fun foundry() = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD), aliceHand = listOf(Choices.FOUNDRY),
        bobCards = listOf(Choices.GLINT)))).also {
        kit = it
        it.opening()
        cast(Choices.FOUNDRY)
        repeat(2) { activate(Choices.FOUNDRY) }
    }

    /** Alice records a round of the Foundry's loop, a Thopter made and one sacrificed; [answer]: its question answered "Made this round". */
    private fun foundryRound(answer: Boolean = true) {
        refresh()
        assertTrue(kit.alice.device.macro(MacroCommand.Record))
        activate(Choices.FOUNDRY)
        use(Choices.FOUNDRY, "Thopter", nth = 1)
        refresh()
        val ask = assertNotNull(kit.alice.device.macroShown()?.recording?.ask, "three Thopters to choose from")
        if (!answer) return
        assertTrue(kit.alice.device.macro(MacroCommand.SetQualifier(ask.step, ask.slots, steps()[ask.step].picks.single().readings.first())))
        resolveAll("the Foundry's ability resolved")
        assertTrue(kit.alice.device.macro(MacroCommand.StopRecording))
    }

    /** Bob was away while Alice repeated the Foundry's loop ×[rounds]; back, his table (shown on [screen]) stands at its first point. */
    private fun bobAtTheRepeat(rounds: Int, screen: Screen) {
        kit = foundry()
        foundryRound()
        kit.scenario.online[kit.f.b] = false
        assertTrue(kit.alice.device.macro(MacroCommand.Repeat(rounds)))
        kit.playOn("the repeat done", rounds = 200, bobActs = false) { kit.alice.device.macroShown()?.run?.ended != null && kit.alice.device.session.pending.isEmpty() }
        // His stops are his own to answer
        kit.scenario.online[kit.f.b] = true
        kit.scenario.confirmStops[kit.f.b] = false
        kit.scenario.settle()
        while (kit.bob.device.macroShown()?.playback == null) {
            val stop = assertIs<GameDevice.Status.Stopped>(kit.bob.device.status, "Bob's playback on to her repeat")
            kit.bob.act(stop.assumed)
            kit.scenario.settle()
        }
        bobView = true
        render(screen)
    }

    private fun round() = assertNotNull(kit.bob.device.macroShown()?.playback).round

    // HIS-279, HIS-292, HIS-294, STK-252, TRN-168 (Macros, owner 2026-12-23): Bob, back at the table, is told over the main button that Alice repeats
    // a macro ×100; he skips 10 rounds and stands at the same point of the 11th, resolves on as in normal play, goes back with
    // Undo to where he pressed last, asking nobody, and responds there: her bar says in which round
    @Test fun theOtherPlayersRepeat() {
        bobAtTheRepeat(100, Screen.Portrait)
        compose.onNodeWithContentDescription("Alice repeats a 3-step macro ×100").assertExists()
        compose.onNodeWithText("Round 1 of 100").assertIsDisplayed()
        compose.onNodeWithTag("main-button").assert(hasContentDescription("Resolve"))
        captureShot("$SCREENSHOTS/macros/other-player/told.png", "Bob is back while Alice repeats a macro ×100: he stands at the first point he may respond " +
            "at, and over the main button he is told of the repeat and the round, with − and + for how many rounds to skip, Skip to end and " +
            "Skip 10 rounds; Resolve goes on as in normal play.")
        // The number he sets is this repeat's, there again once the notice is back after the timeline
        repeat(2) { compose.onNodeWithContentDescription("One more").performClick(); compose.waitForIdle() }
        compose.onNodeWithText("Skip 12 rounds").assertIsDisplayed()
        timeline = true; compose.waitForIdle()
        compose.onNodeWithText("Skip 12 rounds").assertDoesNotExist()
        timeline = false; compose.waitForIdle()
        compose.onNodeWithText("Skip 12 rounds").assertIsDisplayed()
        repeat(2) { compose.onNodeWithContentDescription("One less").performClick(); compose.waitForIdle() }
        val first = assertIs<GameDevice.Status.Stopped>(kit.bob.device.status).event
        compose.onNodeWithText("Skip 10 rounds").performClick()
        kit.scenario.settle(); version++; compose.waitForIdle()
        assertEquals(11, round())
        val landed = assertIs<GameDevice.Status.Stopped>(kit.bob.device.status, "he stands at a point of his").event
        assertEquals(first.engine!!.steps.map { it.input }, landed.engine!!.steps.map { it.input }, "the same point of the round")
        assertTrue(assertNotNull(kit.bob.transition).let { it.jump && it.steps.isEmpty() && it.changes.isEmpty() }, "the board alone, nothing played in between")
        compose.onNodeWithText("Round 11 of 100").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/other-player/skipped.png", "Bob pressed Skip 10 rounds: he stands at the same point of the 11th round, the board " +
            "as it is there at once, with nothing played in between.")
        compose.onNodeWithTag("main-button").performClick()
        kit.scenario.settle(); version++; compose.waitForIdle()
        val next = assertIs<GameDevice.Status.Stopped>(kit.bob.device.status).event
        assertTrue(next.id != landed.id && round() == 11, "his next point, in the same round")
        assertTrue(!assertNotNull(kit.bob.transition).jump, "played on as in normal play")
        captureShot("$SCREENSHOTS/macros/other-player/resolved.png", "Bob pressed Resolve: Alice's ability resolved as in normal play and he stands at " +
            "his next point of the same round, the Foundry's other ability on the Stack.")
        compose.onNodeWithContentDescription("Undo").performClick()
        kit.scenario.settle(); version++; compose.waitForIdle()
        assertEquals(landed.id, assertIs<GameDevice.Status.Stopped>(kit.bob.device.status).event.id, "back where he pressed Resolve")
        assertNull(kit.bob.device.request ?: kit.alice.device.request, "nobody asked")
        assertTrue(assertNotNull(kit.bob.transition).jump, "back at once")
        compose.onNodeWithText("Round 11 of 100").assertIsDisplayed()
        captureShot("$SCREENSHOTS/macros/other-player/undone.png", "Bob pressed Undo: he is back at once where he last pressed Resolve, in the 11th round, " +
            "with the same choices again and Alice asked nothing.")
        // He responds there: the rounds after it are taken back
        val glint = kit.hand(Choices.GLINT, kit.other).first()
        assertIs<GameDevice.Acted.Sent>(kit.bob.send(listOf(Input.Cast(kit.other, glint))))
        kit.scenario.settle()
        bobView = false; version++; compose.waitForIdle()
        compose.onNodeWithContentDescription("Bob responded in round 11 of 100").assertExists()
        captureShot("$SCREENSHOTS/macros/other-player/responded.png", "Bob responded in the 11th round of Alice's repeat: on her table the rounds after it are " +
            "taken back, his Ember Glint is on the Stack over her ability, and the bar over her hand says in which round he responded.")
    }

    // HIS-279, STK-044 (owner 2026-12-23): in landscape the notice stands at the right, over the main button
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun theOtherPlayersRepeatInLandscape() {
        bobAtTheRepeat(20, Screen.Landscape)
        val notice = compose.onNodeWithContentDescription("Alice repeats a 3-step macro ×20").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithTag("main-button").fetchSemanticsNode().boundsInRoot
        assertTrue(notice.right >= button.right - 24f && notice.width <= 421f && notice.bottom <= button.top + 1f, "over the main button $button: $notice")
        captureShot("$SCREENSHOTS/macros/other-player/told-landscape.png", "In landscape Bob is told of Alice's repeat at the right, over the main button, with " +
            "the skips; the rest of the battlefields stays in view.")
    }

    // HIS-279, WEB-018, WEB-019: and on the desktop table, over the action area
    @Config(qualifiers = "w1440dp-h900dp-land-mdpi")
    @Test fun theOtherPlayersRepeatOnTheDesktop() {
        bobAtTheRepeat(20, Screen.Desktop)
        val notice = compose.onNodeWithContentDescription("Alice repeats a 3-step macro ×20").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithTag("main-button").fetchSemanticsNode().boundsInRoot
        assertTrue(notice.left <= button.left && notice.right >= button.center.x && notice.bottom <= button.top + 1f, "over the main button $button: $notice")
        captureShot("$SCREENSHOTS/macros/other-player/told-desktop.png", "On the desktop table Bob is told of Alice's repeat at the right end of the " +
            "battlefields, over the action area with Resolve, with the skips.")
    }
}
