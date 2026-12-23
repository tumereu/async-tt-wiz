package org.asyncttwiz.android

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
}
