package org.asyncttwiz.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The fallbacks of [stackAnimation] for a board that never settles in time (nothing moved on it): its top entry's arrows
 * (step 4) and the beat after a resolution (TBL-150) still play, on [play] at Card move speed [multiplier], paused by [pause].
 * Problem report MGUUWV (2026-12-02: the table held turn 7 for 46 minutes): the arrows start in [scope], which outlives this
 * effect, since starting them clears what keys it (step 4 no longer pending) and so cancelled them before their first frame.
 */
@Composable
fun StackAnimationFallbacks(stackAnimation: StackAnimation, scope: CoroutineScope, play: TableBoard, multiplier: Float, pause: ViewPause,
    why: () -> String) {
    stackAnimation.pending?.let { entry -> LaunchedEffect(entry) {
        delay((2 * MAX_CARD_MOVE_DURATION_MILLIS / cardMoveMultiplier(multiplier)).toLong() + 100)
        if (stackAnimation.pending == entry) {
            AppLog.info("game", "Stack entry ${entry.take(24)} step 4 begins without its board settling")
            scope.launch { stackAnimation.settled(play, multiplier, pause, why) }
        }
    } }
    stackAnimation.beat?.takeIf { !it.done }?.let { b -> LaunchedEffect(b) {
        delay(((2 * MAX_CARD_MOVE_DURATION_MILLIS + DEATH_MARK_MILLIS) / cardMoveMultiplier(multiplier)).toLong() + 100)
        if (!b.done) {
            AppLog.info("game", "Resolution beat after ${b.entries.joinToString { it.take(24) }} begins without its board settling")
            stackAnimation.beatThrough(b, multiplier, pause)
        }
    } }
}

/**
 * TBL-248 (owner, 2026-12-04, problem report MGUUWV): whether an animation stopped moving: [sample] is called about once a
 * second of frame time with what shows its progress ([progress], null while nothing of it plays) and whether a finger or Alt
 * pauses the view; true once that progress hasn't changed for [limitMillis] of unpaused time. Paused time never counts.
 */
class AnimationWatchdog(private val limitMillis: Long = LIMIT_MILLIS) {
    private var last: Any? = null
    private var still = 0L

    /** How long, unpaused, the progress has stood still. */
    val stillMillis: Long get() = still

    fun sample(progress: Any?, paused: Boolean, sinceLastMillis: Long): Boolean {
        if (progress == null || progress != last) { last = progress; still = 0L; return false }
        if (paused) return false
        still += sinceLastMillis
        return still >= limitMillis
    }

    companion object {
        /** 3 s with no progress at all: far beyond any frame gap or slow step. */
        const val LIMIT_MILLIS = 3_000L
    }
}

/**
 * TBL-248 (owner, 2026-12-04, problem report MGUUWV): while an animation of the table plays (a Stack entry's arrows, a
 * resolution's beat, the board's steps [motion]), once a second of frame time it checks that it moves on; one standing still
 * for 3 s while nothing pauses the view ([pause], HIS-126) ends at once, as a skip would ([StackAnimation.end],
 * [EngineMotionQueue.skipToEnd]), logged as an error and reported as a fault. Frame time: a table not drawn (the app in the
 * background) never counts as standing still.
 */
@Composable
fun AnimationWatchdogs(stackAnimation: StackAnimation, motion: EngineMotionQueue?, pause: ViewPause, enabled: Boolean) {
    val step = stackAnimation.targeting?.takeIf { enabled && !it.done }
    val beat = stackAnimation.beat?.takeIf { enabled && !it.done }
    val steps = enabled && motion?.playing == true
    LaunchedEffect(step, beat, steps) {
        if (step == null && beat == null && !steps) return@LaunchedEffect
        val arrows = AnimationWatchdog()
        val rest = AnimationWatchdog()
        val board = AnimationWatchdog()
        var sampled = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            if (now - sampled < 1_000) continue
            val since = now - sampled
            sampled = now
            val paused = pause.paused
            if (step != null && arrows.sample(step.takeIf { !it.done }?.let { it.entry to it.elapsed }, paused, since)) {
                stuck("the Stack entry's arrows", "step 4 of ${step.entry.take(24)} at ${step.elapsed} of ${step.total} ms", arrows)
                stackAnimation.end("stuck")
            }
            if (beat != null && rest.sample(beat.takeIf { it.started && !it.done }?.let { it to it.elapsed }, paused, since)) {
                stuck("the resolution beat", "after ${beat.entries.joinToString { it.take(24) }} at ${beat.elapsed} of ${beat.total} ms", rest)
                stackAnimation.end("stuck")
            }
            val moving = motion?.takeIf { it.playing && !it.heldOnPurpose() && !stackAnimation.holdsSettle }
            if (motion != null && board.sample(moving?.key(), paused, since)) {
                stuck("the board's steps", motion.key(), board)
                motion.skipToEnd("stuck")
            }
        }
    }
}

private fun stuck(what: String, where: String, dog: AnimationWatchdog) {
    AppLog.error("game", "Animation stopped moving, ended by itself: $what ($where) stood still ${dog.stillMillis} ms unpaused")
    org.asyncttwiz.protocol.Faults.report("EngineTable", "animation stopped moving", mapOf("what" to what, "where" to where))
}
