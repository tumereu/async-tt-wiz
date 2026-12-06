package org.asyncttwiz.android

import org.asyncttwiz.protocol.game.Macros
import org.asyncttwiz.protocol.game.Qualifier
import kotlin.test.Test
import kotlin.test.assertEquals

/** Macros (owner, 2026-12-06): the words of the table's macro bands and chips. */
class MacroWordsTest {
    // STK-246: the recording band counts the steps
    @Test fun recordingBand() {
        assertEquals("Recording · 0 steps", MacroWords.recording(0))
        assertEquals("Recording · 1 step", MacroWords.recording(1))
        assertEquals("Recording · 6 steps", MacroWords.recording(6))
    }

    // HIS-279, STK-252: the other player's band and the own repeat's, with the round
    @Test fun repeatBands() {
        assertEquals("Alice repeats a 6-step macro ×100", MacroWords.playback("Alice", 6, 100))
        assertEquals("Alice repeats an 8-step macro ×3", MacroWords.playback("Alice", 8, 3))
        assertEquals("Repeating an 18-step macro ×2", MacroWords.running(18, 2))
        assertEquals("round 12 / 100", MacroWords.round(12, 100))
    }

    // STK-249, STK-253: the review's button, the rounds 1 to 200
    @Test fun rounds() {
        assertEquals("Repeat ×10", MacroWords.repeat(10))
        assertEquals(1, MacroWords.rounds(0))
        assertEquals(Macros.MAX_ROUNDS, MacroWords.rounds(1000))
        assertEquals(200, Macros.MAX_ROUNDS)
    }

    // STK-247: each qualifier as its chip says it
    @Test fun chips() {
        assertEquals(listOf("Made this round", "Newest to enter", "Oldest", "Named Thopter", "Any that fits", "Ask me", "The same answer"),
            listOf(Qualifier.MadeThisRound(0, 1), Qualifier.Newest, Qualifier.Oldest, Qualifier.Named("Thopter"), Qualifier.AnyFits,
                Qualifier.AskMe, Qualifier.SameAnswer).map(MacroWords::label))
    }
}
