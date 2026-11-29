package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-29 (HIS-017 regressed): in timeline mode holding a card opened nothing for a card that had since
 * moved, died or left the Stack: Inspect was judged on the live board, not the board timeline mode shows.
 */
class TimelineInspectTest : E2e() {
    private val trigger = hasContentDescription("Triggered ability, Ember Herald — When this creature enters, create a 1/1 red " +
        "Elemental creature token.", substring = true)

    // HIS-017, STK-050 (owner playtest 2026-11-29): Alice's Ember Herald resolved while Bob was away, its enters trigger too. Back and
    // caught up, Bob goes back in timeline mode to where the trigger is on the Stack: holding it inspects it, though it has long
    // left the Stack on the live board
    @Test fun holdingAnEntryThatHasSinceLeftTheStackInspectsItInTimelineMode() {
        aliceCastsAHeraldWhileBobIsAway(endTurn = false, bobCanRespond = false)
        bob.back()
        waitUntil("Bob's playback at the newest event") {
            if (bob.status == GameDevice.Status.CatchUp && bob.showsWatch()) bob.once { bob.tapToWatch() }
            !bob.shown.behind && bob.shown.show == null && bob.state.stack.isEmpty() && bob.settled(this)
        }
        assertTrue(!bob.shows(trigger), "the trigger is off the live Stack")
        bob.openTimeline(this)
        waitUntil("Bob in timeline mode") { bob.showsTimelineLook() && bob.showsControl("Previous") }
        var back = 0
        while (!bob.shows(trigger) && back < 12) { bob.tap("Previous"); run(); back++ }
        assertTrue(bob.shows(trigger), "the trigger on the Stack timeline mode shows, $back events back: ${bob.screen()}")
        holding(bob.node(trigger)) {
            val shown = bob.screen()
            assertTrue("Card inspection content" in shown, "the trigger inspected in timeline mode: $shown")
            assertTrue("Triggered ability of Ember Herald" in shown, "as the Herald's ability: $shown")
        }
        assertTrue(bob.showsTimelineLook(), "still in timeline mode")
    }
}
