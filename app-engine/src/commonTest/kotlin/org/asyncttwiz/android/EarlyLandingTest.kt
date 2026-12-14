package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals

/** TRN-119 (owner 2026-12-04): the landing an own action's early board carries. */
class EarlyLandingTest {
    // TRN-119: when the player's own pass follows their action, the early board reads where it lands
    @Test fun aPassFollowingTheActionGivesItsOwnLanding() {
        assertEquals("after the cast" to false, earlyLanding(true, "after the cast", false, "before", false))
        assertEquals(null to true, earlyLanding(true, null, true, "before", false), "unknown: Skip")
    }

    // TRN-119 (review of fix/playtest-1204-f): an action made while a hold keeps the device's own step back (its own step still
    // held on the early board) keeps the landing of the board before, never blanking the main button for a board
    @Test fun anActionDuringAHoldKeepsTheLandingBefore() {
        assertEquals("held step's landing" to false, earlyLanding(false, null, false, "held step's landing", false))
        assertEquals(null to true, earlyLanding(false, null, false, null, true), "an unknown landing stays unknown")
    }
}
