package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** TBL-248 (owner, 2026-12-04, problem report MGUUWV): an animation of the table that stops moving ends by itself after 3 s unpaused. */
class AnimationWatchdogTest {
    // TBL-248: a step whose time stands still is stuck after 3 s of unpaused time, not before
    @Test fun progressStandingStillForThreeSecondsIsStuck() {
        val dog = AnimationWatchdog()
        assertFalse(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000))
        assertFalse(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000))
        assertFalse(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000))
        assertTrue(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000), "3 s still")
    }

    // TBL-248, HIS-126: held paused (a finger, Alt) for 10 s it never counts; progress moving on starts the count again
    @Test fun pausedTimeAndProgressNeverCount() {
        val dog = AnimationWatchdog()
        dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000)
        repeat(10) { assertFalse(dog.sample("arrows" to 120L, paused = true, sinceLastMillis = 1_000), "paused") }
        assertFalse(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000))
        assertFalse(dog.sample("arrows" to 120L, paused = false, sinceLastMillis = 1_000))
        assertFalse(dog.sample("arrows" to 400L, paused = false, sinceLastMillis = 1_000), "moved on")
        assertFalse(dog.sample("arrows" to 400L, paused = false, sinceLastMillis = 1_000))
        assertFalse(dog.sample(null, paused = false, sinceLastMillis = 1_000), "nothing plays")
    }
}
