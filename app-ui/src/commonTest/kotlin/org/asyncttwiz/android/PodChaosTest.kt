package org.asyncttwiz.android

import org.asyncttwiz.protocol.DraftMode
import org.asyncttwiz.protocol.DraftSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Chaos draft's setup (owner, 2027-01-01): No repeats and what modes keep. */
class PodChaosTest {
    // DRF-346: No repeats needs a set for each of a player's packs
    @Test fun noRepeatsSaysWhyItCantBeOn() {
        assertNull(podNoRepeatsBlocked(DraftSettings(), 3))
        assertEquals("Repeats allowed: 3 packs each but only 2 sets", podNoRepeatsBlocked(DraftSettings(), 2))
        assertEquals("Repeats allowed: 18 grids but only 1 set", podNoRepeatsBlocked(DraftSettings.grid(), 1))
        assertEquals("Repeats allowed: 45 picks each but only 4 sets", podNoRepeatsBlocked(DraftSettings.arena(), 4))
    }

    // DRF-344: a mode change keeps chaos, but for Rotisserie, which takes one set
    @Test fun aModeChangeKeepsChaos() {
        val chaos = DraftSettings(chaos = true, noRepeats = true)
        podModeSettings(DraftMode.SEALED, chaos).let { assertTrue(it.chaos && it.noRepeats) }
        assertFalse(podModeSettings(DraftMode.ROTISSERIE, chaos).chaos)
    }
}
