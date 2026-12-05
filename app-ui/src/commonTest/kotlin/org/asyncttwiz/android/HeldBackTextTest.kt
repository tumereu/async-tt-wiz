package org.asyncttwiz.android

import org.asyncttwiz.protocol.game.GameDevice
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * TRN-159, TRN-160 (owner 2026-12-05): the information rule's texts say what it held back: hidden cards, a random result
 * (while the game's "Reshuffle libraries on branch" is off), or both; never a reason that isn't so.
 */
class HeldBackTextTest {
    // TRN-160: the wait line's and the greyed Assume's words
    @Test fun theWordsSayWhatWasHeldBack() {
        assertEquals("hidden cards", CastController.heldWords(GameDevice.Held.Cards))
        assertEquals("a random result", CastController.heldWords(GameDevice.Held.Random))
        assertEquals("hidden cards or a random result", CastController.heldWords(GameDevice.Held.Both))
    }

    // TRN-159: a refused action's text follows its refusal
    @Test fun aRefusedActionSaysWhatWasHeldBack() {
        assertEquals("Wait for the other player to catch up: this would show you hidden cards.", refusedText(GameDevice.REVEALS_HIDDEN))
        assertEquals("Wait for the other player to catch up: this would show you a random result.", refusedText(GameDevice.REVEALS_RANDOM))
        assertEquals("Wait for the other player to catch up: this would show you hidden cards or a random result.",
            refusedText(GameDevice.REVEALS_HIDDEN_OR_RANDOM))
    }
}
