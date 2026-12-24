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

    // STK-246, STK-271: the recording bar counts the steps and says the last one in words, or that the round is too long
    @Test fun recordingBar() {
        assertEquals("Recording · 0 steps", MacroWords.recording(0))
        assertEquals("Recording · 1 step", MacroWords.recording(1))
        assertEquals("Recording · 6 steps", MacroWords.recording(6))
        assertEquals("Play one round: each thing you do is a step", MacroWords.latest(emptyList(), tooLong = false, name))
        assertEquals("2 · Pass, nothing on the Stack", MacroWords.latest(listOf(step("Cast X"), step("Pass, nothing on the Stack")), tooLong = false, name))
        assertEquals("Too long: a macro holds at most 64 steps", MacroWords.latest(listOf(step("Cast X")), tooLong = true, name))
    }

    // STK-249, STK-271 (owner 2026-12-23: "for each thing you do, the logic must be clear"): a step says what was chosen, not only what was asked for
    @Test fun aStepSaysWhatItChose() {
        assertEquals("1 · Sacrifice Thopter", MacroWords.step(0, step("Sacrifice", "Thopter"), name))
        assertEquals("1 · Sacrifice Thopter ×2, Cub", MacroWords.step(0, step("Sacrifice", "Thopter", "Thopter", "Cub"), name))
        assertEquals("1 · Discard a card: Cub", MacroWords.step(0, step("Discard a card.", "Cub"), name))
        val targets = Answer.Targets(listOf(TargetRef.Player(PlayerId("bob"))))
        assertEquals("1 · Choose a target for Lens: Bob", MacroWords.step(0, MacroStep(Input.Answer(DecisionId("d1"), targets), "Targets", text = "Choose a target for Lens"), name))
        assertEquals("1 · Pass: Lens's ability resolves", MacroWords.step(0, step("Pass: Lens's ability resolves"), name))
    }

    // STK-247 (owner 2026-12-23): the question about a choice that can be meant in several ways: the step, and how many there were
    @Test fun theQuestion() {
        assertEquals("Which one each round?", MacroWords.question(1))
        assertEquals("Which 2 each round?", MacroWords.question(2))
        val one = step("Sacrifice", "Thopter", copies = 3)
        assertEquals("Step 4: Sacrifice Thopter. There were 3 to choose from.", MacroWords.about(3, one, one.picks.single(), name))
        val only = step("Sacrifice", "Thopter")
        assertEquals("Step 1: Sacrifice Thopter. It was the only one this time.", MacroWords.about(0, only, only.picks.single(), name))
        val both = step("Sacrifice", "Thopter", "Thopter", copies = 2)
        assertEquals("Step 1: Sacrifice Thopter ×2. They were the only ones this time.", MacroWords.about(0, both, both.picks.single(), name))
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
    }

    // STK-249, STK-253: the review's button, at most 200 rounds
    @Test fun rounds() {
        assertEquals("Repeat ×10", MacroWords.repeat(10))
        assertEquals(200, Macros.MAX_ROUNDS)
    }

    // TRN-010: an entry marked experimental keeps its own icon in Table actions
    @Test fun experimentalEntriesKeepTheirIcons() {
        assertEquals(menuIcon("Record macro"), menuIcon("Record macro (experimental)"))
        assertEquals(menuIcon("Macros"), menuIcon("Macros (experimental)"))
    }
}
