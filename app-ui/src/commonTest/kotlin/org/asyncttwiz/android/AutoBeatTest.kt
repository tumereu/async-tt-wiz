package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Playtest Q's independent review (2026-11-29), items 5 and 6: timeline Auto's beat. */
class AutoBeatTest {
    // HIS-023, TBL-150 (review 5, 6): Auto's wait goes by the board actually shown: none while the cursor's board isn't shown yet (the
    // browser's engine side answers later), the beat of that board, and no beat before the first step after Auto turns on
    @Test fun autoWaitsByTheBoardShown() {
        assertNull(reviewAutoDelay("e2", "e1" to 350L, 1_000, first = false), "the board before still shown: wait for e2's")
        assertEquals(1_350L, reviewAutoDelay("e2", "e2" to 350L, 1_000, first = false))
        assertEquals(1_000L, reviewAutoDelay("e2", "e2" to 350L, 1_000, first = true), "no beat before Auto's first step")
        assertEquals(1_000L, reviewAutoDelay("e3", "e3" to 0L, 1_000, first = false))
    }
}
