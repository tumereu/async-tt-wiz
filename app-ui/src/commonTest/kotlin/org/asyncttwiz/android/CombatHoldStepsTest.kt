package org.asyncttwiz.android

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.game.GameDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Problem report R37TFU (frozen animation): first strike made two combat damage steps in one event (CR 510.4), each with its
 * combat hold (HIS-113). The two holds were equal, so the table's wait keyed by the hold never started for the second one, and
 * the steps stayed stopped at first strike's damage: the view held for ever. Each hold now has its place in the event, and the
 * steps go on from the first hold's damage to the second's.
 */
class CombatHoldStepsTest {
    private fun transition(serial: Long, steps: List<TableBoard>) =
        EngineGame.Transition(serial, "cursor-$serial", jump = false, changes = emptyList(), shuffled = emptySet(),
            forward = emptyList(), backward = emptyList(), steps = steps)

    // HIS-113, problem report R37TFU: each combat damage step that deals damage holds the steps at its own damage: first strike's
    // for the first hold, the regular damage for the second once the first is done, then on to the board itself
    @Test fun eachDamageStepOfAnEventHoldsTheStepsAtItsOwnDamage() {
        val live = tableBoard(TableFixture.play())
        val firstStrike = live.copy(nodeId = "first strike's damage", damageDealt = true)
        val regular = live.copy(nodeId = "the regular damage", damageDealt = true)
        val dies = live.copy(nodeId = "a creature dies")
        val first = GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage, 0)
        val second = GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage, 1)
        assertNotEquals(first, second, "two holds of one event are two holds")
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val combat = transition(1, listOf(firstStrike, regular, dies))
        queue.stopAt = first
        assertEquals(firstStrike, queue.board(2, combat, live))
        queue.settled()
        assertTrue(queue.stoppedAt(first), "stopped at first strike's damage for the first hold")
        assertFalse(queue.stoppedAt(second))
        assertEquals(firstStrike, queue.board(2, combat, live), "still there while it holds")
        // The first hold done: the second holds, and the board is published again
        queue.stopAt = second
        assertEquals(firstStrike, queue.board(3, combat, live), "goes on from first strike's damage")
        queue.settled()
        assertFalse(queue.stoppedAt(second), "first strike's damage doesn't hold the second hold")
        assertEquals(regular, queue.board(3, combat, live), "on to the regular damage")
        queue.settled()
        assertTrue(queue.stoppedAt(second), "stopped at the regular damage for the second hold")
        queue.settled()
        assertEquals(regular, queue.board(3, combat, live), "still there while it holds")
        // The second hold done: on to the end
        queue.stopAt = null
        assertEquals(regular, queue.board(4, combat, live))
        queue.settled()
        assertEquals(dies, queue.board(4, combat, live))
        queue.settled()
        assertFalse(queue.playing, "on to the board itself")
    }

    // HIS-113, problem report R37TFU: the second hold of an event whose regular damage step was left out of the steps (it looked
    // like the board itself, EngineMotion.trim) starts its time once the steps are over, instead of waiting for a stop that never comes
    @Test fun aSecondHoldWithNoStepOfItsOwnWaitsForTheStepsToEnd() {
        val live = tableBoard(TableFixture.play())
        val firstStrike = live.copy(nodeId = "first strike's damage", damageDealt = true)
        val first = GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage, 0)
        val second = GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage, 1)
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val combat = transition(1, listOf(firstStrike))
        queue.stopAt = first
        queue.board(2, combat, live)
        queue.settled()
        assertTrue(queue.stoppedAt(first))
        queue.stopAt = second
        assertEquals(firstStrike, queue.board(3, combat, live))
        queue.settled()
        assertFalse(queue.playing, "the steps over: the second hold's time starts on the board itself")
        assertEquals(live, queue.board(3, combat, live))
    }

    // HIS-113, SYS-134, SYS-077, CR 510.4 (push review 2026-12-24): while the steps stand at first strike's damage the other phone's same event
    // takes the place of this phone's own: the hold is still that one, not the next damage step's, and holds there for its whole time
    @Test fun aHoldWhoseEventTheOtherPhonesSameEventReplacesGoesOnHolding() {
        val live = tableBoard(TableFixture.play())
        val firstStrike = live.copy(nodeId = "first strike's damage", damageDealt = true)
        val regular = live.copy(nodeId = "the regular damage", damageDealt = true)
        val combat = transition(1, listOf(firstStrike, regular))
        val mine = GameDevice.CombatHold("mine", GameDevice.CombatMoment.Damage, 0)
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        queue.stopAt = mine
        queue.board(2, combat, live)
        queue.settled()
        assertTrue(queue.stoppedAt(mine))
        val theirs = mine.copy(event = "theirs")
        queue.stopAt = theirs
        assertEquals(firstStrike, queue.board(3, combat, live), "published again: still at first strike's damage")
        queue.settled()
        assertEquals(firstStrike, queue.board(3, combat, live), "it still holds there")
        assertTrue(queue.stoppedAt(theirs) && queue.stoppedAt(mine), "one hold, whichever event's id names it")
        // The next damage step's hold is another one, of either event
        val second = GameDevice.CombatHold("theirs", GameDevice.CombatMoment.Damage, 1, made = "mine")
        assertNotEquals(theirs, second)
        queue.stopAt = second
        queue.settled()
        assertEquals(regular, queue.board(3, combat, live), "on to the regular damage")
    }

    private fun stacked(board: TableBoard, vararg entries: String) = board.copy(board = board.board.copy(containers =
        board.board.containers.map { if (it.zone == PlayZone.STACK) it.copy(cards = entries.toList()) else it }))

    /**
     * Steps stopped at their first step, damage dealt there, for a play shown whose entry is on the Stack (HIS-112): once it lands
     * the event's combat hold [hold] holds and the board is published again. [earlier]: a combat hold of an event before, which
     * stopped its own steps first. Returns the queue and the next version to publish.
     */
    private fun stoppedForAPlayThenHeld(hold: GameDevice.CombatHold, earlier: GameDevice.CombatHold? = null): EngineMotionQueue {
        val live = tableBoard(TableFixture.play())
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        if (earlier != null) {
            val before = transition(1, listOf(live.copy(nodeId = "the earlier damage", damageDealt = true)))
            queue.stopAt = earlier
            queue.board(2, before, live)
            queue.settled()
            assertTrue(queue.stoppedAt(earlier), "the earlier event's steps stopped at its damage")
            queue.stopAt = null
            queue.board(3, before, live)
            queue.settled()
            assertFalse(queue.playing, "the earlier event's steps over")
        }
        val dealt = stacked(live.copy(nodeId = "the damage", damageDealt = true), "entry:x")
        val combat = transition(2, listOf(dealt, live.copy(nodeId = "after it")))
        queue.stopEntries = setOf("entry:x")
        assertEquals(dealt, queue.board(4, combat, live, plays = setOf("entry:x")))
        queue.settled()
        assertTrue(queue.reachedEntries(), "stopped where the play shows")
        // The play landed: the hold holds, and the board is published again
        queue.stopEntries = emptySet()
        queue.stopAt = hold
        assertEquals(dealt, queue.board(5, combat, live))
        return queue
    }

    // HIS-113, HIS-112, problem report R37TFU (review): a combat hold of an earlier event never counts as the one the steps stopped
    // for in a later event: there the steps stopped for a play shown at the step its damage was dealt, and once the play landed they
    // stay there for the event's own hold, instead of passing its damage
    @Test fun anEarlierEventsHoldNeverPassesALaterHoldsDamage() {
        val earlier = GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage, 0)
        val hold = GameDevice.CombatHold("e2", GameDevice.CombatMoment.Damage, 0)
        val queue = stoppedForAPlayThenHeld(hold, earlier)
        queue.settled()
        assertTrue(queue.stoppedAt(hold), "stopped at the damage for its own hold")
    }

    // HIS-113, HIS-112, problem report R37TFU (review): the steps stopped for a play shown at the step the damage was dealt, and
    // that stop becomes the hold's: the hold's wait hears of it and its time starts, though the steps didn't move
    @Test fun aStopForAPlayBecomingTheHoldsStartsTheHoldsWait() = runTest {
        val hold = GameDevice.CombatHold("e2", GameDevice.CombatMoment.Damage, 0)
        val queue = stoppedForAPlayThenHeld(hold)
        val started = async(UnconfinedTestDispatcher(testScheduler)) { snapshotFlow { !queue.playing || queue.stoppedAt(hold) }.first { it } }
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertTrue(started.isActive, "waiting for the steps")
        queue.settled()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertTrue(started.isCompleted, "the hold's wait heard of the stop")
        assertTrue(queue.stoppedAt(hold))
    }
}
