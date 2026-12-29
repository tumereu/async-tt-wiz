package org.asyncttwiz.android

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.MtgStackItem
import org.asyncttwiz.protocol.MtgStackKind
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.StackEffect
import kotlin.coroutines.resume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Problem report MGUUWV (owner, 2026-12-02: the table drew turn 7 for 46 minutes while the game went on to turn 10): a Stack
 * entry's arrows (step 4) started by the fallback were cancelled before their first frame, outside the code that marks them done,
 * so the table held its board for good; the main button's skip only asked a loop that no longer ran to stop. Every way a step
 * or a resolution's beat stops now ends it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StackAnimationCancelTest {
    private val base = TableFixture.play(board = 2, library = 2)
    private val entry = "entry:stack:a1"
    private val empty = tableBoard(base)
    /** A triggered ability targeting player b on top of the Stack. */
    private val targeted = tableBoard(base.copy(root = base.root.copy(id = "targeted"), board = base.board.copy(
        containers = base.board.containers.map { if (it.zone == PlayZone.STACK) it.copy(cards = listOf(entry)) else it },
        stackEffects = listOf(StackEffect(entry, "a/BATTLEFIELD/0", controller = "a", item = MtgStackItem(MtgRef.StackItem("a1"),
            MtgStackKind.Triggered, "a", targets = mapOf("player" to listOf(MtgRef.Player("b"))), timestamp = 1))))))

    /** A frame clock whose frames never come unless [frame] is called. */
    private class HeldFrames : MonotonicFrameClock {
        val waiting = ArrayList<(Long) -> Unit>()
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = suspendCancellableCoroutine { c ->
            waiting += { t -> c.resume(onFrame(t)) }
        }
    }

    private fun pendingArrows(): StackAnimation = StackAnimation("a") { 0L }.apply {
        drawn(empty, instant = false)
        drawn(targeted, instant = false)
        assertTrue(pending == entry, "step 4 pending")
    }

    // HIS-134, HIS-137, STK-127 (problem report SW4863): a spell shown lands before its own trigger, whose board step comes after its own: its
    // arrows wait while the trigger is still to land on it, and grow once nothing is
    @Test fun aLandedSpellsArrowsWaitForTheRestOfItsPile() {
        val animation = StackAnimation("a") { 0L }
        val spell = org.asyncttwiz.protocol.game.GameDevice.PlayShow("e1", arcanum.engine.state.PlayerId("b"), arcanum.engine.state.ObjectId.StackItem("a1"),
            org.asyncttwiz.protocol.game.GameDevice.PlayKind.Cast, null)
        val trigger = "entry:stack:a2"
        animation.drawn(empty, instant = false, unhidden = targeted, hidden = setOf(entry, trigger))
        animation.land(spell)
        assertTrue(entry in animation.landed, "${animation.landed}")
        animation.drawn(targeted, instant = false, hidden = setOf(trigger))
        assertEquals(null, animation.pending, "its trigger is still to land on it")
        animation.drawn(targeted.copy(board = targeted.board.copy()), instant = false)
        assertEquals(entry, animation.pending, "nothing is still to land")
    }

    // TBL-204, TBL-200: the arrows' settle cancelled right after it took the pending step, before its first frame (the fallback's
    // effect removed by that very step): the step is done and holds the table no longer
    @Test fun arrowsCancelledBeforeTheirFirstFrameEnd() = runTest {
        val animation = pendingArrows()
        val job = launch(HeldFrames()) { animation.settled(targeted, 1f, null) { "the test" } }
        runCurrent()
        val step = assertNotNull(animation.targeting, "step 4 begun")
        assertTrue(animation.pending == null)
        job.cancel()
        runCurrent()
        assertTrue(step.done, "done however it ended")
        assertFalse(animation.busy, "the table holds its board no longer")
    }

    // TBL-150, TBL-200: the beat after a resolution cancelled before its first frame is done: owed no longer
    @Test fun aBeatCancelledBeforeItsFirstFrameEnds() = runTest {
        val animation = StackAnimation("a") { 0L }
        val beat = StackAnimation.Beat(listOf(entry), "resolved", 0)
        val job = launch(HeldFrames()) { animation.beatThrough(beat, 1f, null) }
        runCurrent()
        job.cancel()
        runCurrent()
        assertTrue(beat.done, "owed no longer")
    }

    // TBL-200, TRN-165: the main button's skip ends a step whose loop isn't running (no frame comes) at once
    @Test fun aSkipEndsArrowsWhoseLoopDoesNotRun() = runTest {
        val animation = pendingArrows()
        val job = launch(HeldFrames()) { animation.settled(targeted, 1f, null) { "the test" } }
        runCurrent()
        assertTrue(animation.busy)
        animation.end("the test's skip")
        assertFalse(animation.busy, "ended without waiting for a frame")
        job.cancel()
    }

    // TBL-204, TRN-165 (review of MGUUWV): a skip before the top entry's arrows began leaves them drawn whole: the board after it, taken
    // as it is with the same top entry, keeps them
    @Test fun aSkipBeforeTheArrowsBeginLeavesThemDrawn() {
        val animation = pendingArrows()
        assertTrue(animation.arrowProgress(entry, 0) == 0f, "not begun")
        animation.end("the test's skip")
        animation.drawn(targeted, instant = true)
        assertTrue(animation.arrowProgress(entry, 0) == 1f, "drawn whole")
        assertFalse(animation.busy)
    }

    // TBL-248, TBL-204: arrows whose time stands still for 3 s unpaused end as the main button's skip ends them (the skip given), and
    // stay drawn whole
    @Test fun stuckArrowsEndAsASkipDoes() = runTest {
        val animation = pendingArrows()
        val job = launch(HeldFrames()) { animation.settled(targeted, 1f, null) { "the test" } }
        runCurrent()
        val skips = ArrayList<String>()
        val dog = TableWatchdog(animation, null) { why -> skips += why; animation.end(why); animation.drawn(targeted, instant = true) }
        repeat(3) { assertFalse(dog.sample(paused = false, sinceMillis = 1_000)) }
        assertTrue(dog.sample(paused = false, sinceMillis = 1_000), "3 s still")
        assertEquals(1, skips.size, "skipped once: $skips")
        assertFalse(animation.busy)
        assertTrue(animation.arrowProgress(entry, 0) == 1f, "drawn whole")
        job.cancel()
    }
}
