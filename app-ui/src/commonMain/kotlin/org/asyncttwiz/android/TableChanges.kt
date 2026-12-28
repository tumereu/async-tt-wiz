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
    /** What stopped the motion last, for [stillWhy]. */
    private var stoppedBy: String? = null
    /** TBL-040 (owner report, prod game bb8ece48): why a scene on [cursor] doesn't animate, for the app log. */
    fun stillWhy(cursor: String): String = motionCursor?.let { "the motion is on another board (${it.take(8)}, not ${cursor.take(8)})" }
        ?: "the motion was stopped by ${stoppedBy ?: "nothing yet (no transition given)"}"

    /** TRN-165: the main button skipped what plays: the next scene is drawn where it is, without moving (the flashes stay). */
    fun stopMotion() { motionCursor = null; stoppedBy = "the main button's skip" }
    private var serial = 0L
    /** On engine state (I-D56 step D): [changes] the shown events made, worked out from the engine's own changes; the
     * board at [cursor] animates (its card motion, and the [shuffled] libraries); a [jump] (a load) clears instead.
     * TBL-249: on the jump to a board corrected after the player's own move lost a race ([coinsEnded] not null) the coin chips
     * show on for their time, but for the flips the correction took back. */
    fun applyEngine(cursor: String, jump: Boolean, changes: List<TableChange>, shuffled: Set<String>, coinsEnded: List<CoinFlip>? = null) {
        if (jump) {
            val kept = if (coinsEnded == null) emptyMap() else coins.toMap().toMutableMap().also { left ->
                for (flip in coinsEnded) left.values.filter { it.flip == flip }.maxByOrNull { it.serial }?.let { left.remove(it.serial) }
            }
            if (coins.isNotEmpty()) AppLog.info("game", "Coin chips at the jump to ${cursor.take(8)}" +
                (if (coinsEnded == null) "" else " (the board corrected after a lost race)") + ": ${kept.size} of ${coins.size} show on")
            clear(); coins.putAll(kept); stoppedBy = "a jump to ${cursor.take(8)} (a load, a reload or a skip ahead)"; return
        }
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

    /** TBL-249 (problem report FGB6Z9, owner 2026-12-12): the coin chips showing, by the order they began. */
    val coins = mutableStateMapOf<Long, ActiveCoinFlip>()

    /** TBL-249: [flips] begin their chips now (once, as the events that made them are shown; a load shows none). */
    fun flipped(flips: List<CoinFlip>) {
        if (flips.isEmpty()) return
        val time = now()
        coins.entries.removeAll { time - it.value.started >= COIN_WINDOW_MS }
        for (flip in flips) { val n = ++serial; coins[n] = ActiveCoinFlip(flip, time, n) }
        // A fixed visible number, even when many coins are flipped at once
        while (coins.size > MAX_COINS) coins.remove(coins.keys.min())
    }
    fun elapsed(started: Long): Long = (now() - started).coerceAtLeast(0)
    fun expireCoin(serial: Long) { coins.remove(serial) }

    fun clear() { active.clear(); coins.clear(); motionCursor = null; stoppedBy = "a clear"; shuffledLibraries = emptySet() }
    companion object {
        /** TBL-249: a coin chip shows fully for [COIN_HOLD_MS], then fades out until [COIN_WINDOW_MS]. */
        const val COIN_HOLD_MS = 2_500L
        const val COIN_WINDOW_MS = 3_000L
        const val MAX_COINS = 32
        /** TBL-249: a coin chip's opacity [elapsed] ms after it began. */
        fun coinAlpha(elapsed: Float): Float = ((COIN_WINDOW_MS - elapsed) / (COIN_WINDOW_MS - COIN_HOLD_MS)).coerceIn(0f, 1f)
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

/** TBL-249: a coin chip showing: [flip] since [started] (the table's clock), the [serial]-th thing shown. */
data class ActiveCoinFlip(val flip: CoinFlip, val started: Long, val serial: Long)
