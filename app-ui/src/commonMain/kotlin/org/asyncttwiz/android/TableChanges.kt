package org.asyncttwiz.android

import androidx.compose.runtime.mutableStateMapOf
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.BigInteger
import org.asyncttwiz.appui.plus
import org.asyncttwiz.appui.nanoTime

/** Table-lifetime UI state; the clock is sampled on events, never by board composition. */
class TableChanges(private val now: () -> Long = { nanoTime() / 1_000_000 }) {
    val active = mutableStateMapOf<TableChangeKey, ActiveTableChange>()
    private var motionCursor: String? = null
    private var shuffledLibraries: Set<String> = emptySet()
    fun shuffles(cursor: String): Set<String> = if (animates(cursor)) shuffledLibraries else emptySet()
    fun animates(cursor: String): Boolean = motionCursor == cursor

    /** TRN-165: the main button skipped what plays: the next scene is drawn where it is, without moving (the flashes stay). */
    fun stopMotion() { motionCursor = null }
    private var serial = 0L
    /** On engine state (I-D56 step D): [changes] the shown events made, worked out from the engine's own changes; the
     * board at [cursor] animates (its card motion, and the [shuffled] libraries); a [jump] (a load) clears instead. */
    fun applyEngine(cursor: String, jump: Boolean, changes: List<TableChange>, shuffled: Set<String>) {
        if (jump) { clear(); motionCursor = null; return }
        motionCursor = cursor
        shuffledLibraries = shuffled
        add(changes)
    }
    /**
     * HIS-031 (playtest Q): [changes] shown from now on, each adding up with the same value's change shown within [WINDOW_MS]
     * ("+1" then "+2"): every change starts the value's clock anew (its own serial), so its flash and its tag's pop show again.
     */
    fun add(changes: List<TableChange>) {
        val time = now()
        active.entries.removeAll { time - it.value.started >= WINDOW_MS }
        for (change in changes) {
            val old = active[change.key]?.takeIf { time - it.started < WINDOW_MS }
            val delta = if (old != null && old.change.delta.size == change.delta.size)
                old.change.delta.zip(change.delta) { a, b -> a + b } else change.delta
            active[change.key] = ActiveTableChange(change.copy(delta = delta), time, ++serial)
        }
    }
    /** HIS-112, HIS-031 (owner, 2026-11-20): [changes] flash from now on (a special action's card as its play lands in it),
     * the motion's cursor as it is. */
    fun flash(changes: List<TableChange>) {
        val time = now()
        for (change in changes) active[change.key] = ActiveTableChange(change, time, ++serial)
    }
    fun expire(key: TableChangeKey, serial: Long) { if (active[key]?.serial == serial) active.remove(key) }
    fun clear() { active.clear(); motionCursor = null; shuffledLibraries = emptySet() }
    companion object {
        const val HOLD_MS = 1_000L
        const val WINDOW_MS = 1_500L
        /** HIS-031 (playtest Q): a tag pops this long each time its value changes: it grows by [TAG_POP] and settles back. */
        const val TAG_POP_MS = 200L
        const val TAG_POP = .35f

        /** HIS-031 (playtest Q): the delta tag's size at [progress] (0–1) of its value's clock: [TAG_POP] larger at the change,
         * back to 1 after [TAG_POP_MS]. */
        fun tagScale(progress: Float): Float {
            val t = (progress * WINDOW_MS / TAG_POP_MS).coerceIn(0f, 1f)
            return 1f + TAG_POP * (1f - t) * (1f - t)
        }
    }
}
