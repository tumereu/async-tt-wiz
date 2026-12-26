package org.asyncttwiz.android

import arcanum.engine.decision.Answer
import arcanum.engine.decision.DecisionId
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.MacroPlayback
import org.asyncttwiz.protocol.game.MacroSlot
import org.asyncttwiz.protocol.game.MacroStep
import org.asyncttwiz.protocol.game.Macros
import org.asyncttwiz.protocol.game.Qualifier
import org.asyncttwiz.protocol.game.ResponseMode
import kotlin.test.Test
import kotlin.test.assertEquals

/** Macros (owner, 2026-12-06, 2026-12-23): the words of the table's macro bars and panels. */
class MacroWordsTest {
    /** A step choosing cards called [names]; with none a pass. */
    private fun step(text: String, vararg names: String, copies: Int = 1): MacroStep {
        val ids = names.withIndex().map { (i, name) -> ObjectId.Card(CardId("$name$i"), 1) }
        val input = if (ids.isEmpty()) Input.PassPriority(PlayerId("alice")) else Input.Answer(DecisionId("d1"), Answer.Objects(ids))
        return MacroStep(input, if (ids.isEmpty()) "Pass" else "ChooseObjects", ids.withIndex().map { (i, id) ->
            MacroSlot(id, Qualifier.ThisExact(id), names[i], asks = true, newest = i + 1, oldest = i + 1, copies = copies) }, text = text)
    }
    private val name = { p: PlayerId -> p.value.replaceFirstChar { it.uppercase() } }

    // STK-246, STK-271 (owner 2026-12-24): the recording bar counts what the player did and chose, no pass, and says what came last in words, or that the round is too long
    @Test fun recordingBar() {
        assertEquals("Recording", MacroWords.recording(0))
        assertEquals("Recording · 1 step", MacroWords.recording(1))
        assertEquals("Recording · 6 steps", MacroWords.recording(6))
        assertEquals("Play one round: each thing you do is a step", MacroWords.latest(emptyList(), tooLong = false, name))
        val sacrifice = step("Sacrifice", "Thopter")
        val lens = step("Pass: Lens's ability resolves")
        assertEquals("1 · Sacrifice Thopter", MacroWords.latest(listOf(lens, sacrifice), tooLong = false, name))
        assertEquals("Lens's ability resolves", MacroWords.latest(listOf(sacrifice, lens), tooLong = false, name))
        assertEquals("Lens's ability resolves", MacroWords.latest(listOf(lens), tooLong = false, name))
        assertEquals("Too long: a macro holds at most 64 steps", MacroWords.latest(listOf(sacrifice), tooLong = true, name))
        assertEquals(1, MacroWords.counted(listOf(lens, sacrifice, lens)))
        assertEquals(0, MacroWords.counted(listOf(lens)))
    }

    // STK-249, STK-271 (owner 2026-12-23: "for each thing you do, the logic must be clear"): a step says what was chosen, not only what was asked for
    @Test fun aStepSaysWhatItChose() {
        assertEquals("1 · Sacrifice Thopter", MacroWords.step(1, step("Sacrifice", "Thopter"), name))
        assertEquals("1 · Sacrifice Thopter ×2, Cub", MacroWords.step(1, step("Sacrifice", "Thopter", "Thopter", "Cub"), name))
        assertEquals("1 · Discard a card: Cub", MacroWords.step(1, step("Discard a card.", "Cub"), name))
        val targets = Answer.Targets(listOf(TargetRef.Player(PlayerId("bob"))))
        assertEquals("1 · Choose a target for Lens: Bob", MacroWords.step(1, MacroStep(Input.Answer(DecisionId("d1"), targets), "Targets", text = "Choose a target for Lens"), name))
    }

    // STK-247 (owner 2026-12-23): the question about a choice that can be meant in several ways: the step, and how many there were
    @Test fun theQuestion() {
        assertEquals("Which one each round?", MacroWords.question(1))
        assertEquals("Which 2 each round?", MacroWords.question(2))
        val one = step("Sacrifice", "Thopter", copies = 3)
        assertEquals("Step 4: Sacrifice Thopter. There were 3 to choose from.", MacroWords.about(4, one, one.picks.single(), name))
        val only = step("Sacrifice", "Thopter")
        assertEquals("Step 1: Sacrifice Thopter. It was the only one this time.", MacroWords.about(1, only, only.picks.single(), name))
        val both = step("Sacrifice", "Thopter", "Thopter", copies = 2)
        assertEquals("Step 1: Sacrifice Thopter ×2. They were the only ones this time.", MacroWords.about(1, both, both.picks.single(), name))
    }

    // HIS-279, HIS-292, HIS-293, STK-252: the other player's repeat over the main button and the own repeat's bar, with the round
    @Test fun repeats() {
        assertEquals("Alice repeats a 6-step macro ×100", MacroWords.playback("Alice", 6, 100))
        assertEquals("Alice repeats an 8-step macro ×3", MacroWords.playback("Alice", 8, 3))
        assertEquals("Repeating an 18-step macro ×2", MacroWords.running(18, 2))
        assertEquals("Round 12 of 100", MacroWords.round(12, 100))
        val at = MacroPlayback("alice", "run", 6, 100, 12)
        assertEquals("Round 12 of 100", MacroWords.place(at))
        assertEquals("Round 12 of 100 · the next rounds are still to come", MacroWords.place(at.copy(more = false)))
        assertEquals("Round 12 of 100 · skipping on as the next rounds come", MacroWords.place(at.copy(skipping = true, more = false)))
        assertEquals("Skip 10 rounds", MacroWords.skip(10))
        assertEquals("Skip 1 round", MacroWords.skip(1))
        // STK-252 (owner, 2026-12-24): the rounds left after the other player's response
        assertEquals("Repeat 88 more", MacroWords.rest(88))
    }

    // STK-249, STK-253: the review's button, at most 200 rounds
    @Test fun rounds() {
        assertEquals("Repeat ×10", MacroWords.repeat(10))
        assertEquals("1 choice still to say what you mean by", MacroWords.toSay(1))
        assertEquals("3 choices still to say what you mean by", MacroWords.toSay(3))
        assertEquals(200, Macros.MAX_ROUNDS)
    }

    // STK-277 (owner, 2026-12-24): why the response mode is Control, on the device that records and on another of the player's, and when their own is back
    @Test fun theModeHeldInControl() {
        assertEquals("Response mode: Control while you record a macro, so every pass and choice is yours to make. It is Quick again once the recording ends.",
            recordingModeReason(ResponseMode.AutoSkip))
        assertEquals("Response mode: Control while you record a macro, so every pass and choice is yours to make. You can change it once the recording ends.",
            recordingModeReason(ResponseMode.FullControl))
        assertEquals("Response mode: Control while you record or repeat a macro on another device, or did so before the app was closed. It is Normal again after your next action here.",
            recordingModeReason(ResponseMode.Normal, here = false))
        assertEquals("Response mode: Control while you record or repeat a macro on another device, or did so before the app was closed. You can change it after your next action here.",
            recordingModeReason(ResponseMode.FullControl, here = false))
    }

    // TRN-010: an entry marked experimental keeps its own icon in Table actions
    @Test fun experimentalEntriesKeepTheirIcons() {
        assertEquals(menuIcon("Record macro"), menuIcon("Record macro (experimental)"))
        assertEquals(menuIcon("Macros"), menuIcon("Macros (experimental)"))
    }
}
