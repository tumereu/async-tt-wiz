package org.asyncttwiz.e2e

import org.asyncttwiz.android.EngineWorker
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The app's engine thread ([EngineWorker.Background]), but what it posts to the main thread for the table waits while
 * [holding]: the table still shows the board from before (a newer one is published but hasn't reached the screen),
 * as on a busy phone. [release] (main thread) shows them in order; [observe] runs after each one.
 */
internal class HeldWorker : EngineWorker {
    @Volatile var holding = false
    var observe: () -> Unit = {}
    private val held = ConcurrentLinkedQueue<() -> Unit>()

    override fun run(work: () -> Unit) = EngineWorker.Background.run(work)
    override fun <T> call(work: () -> T, done: (T) -> Unit) = EngineWorker.Background.call(work, done)
    override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) = EngineWorker.Background.early(work, released)
    override fun main(work: () -> Unit) = EngineWorker.Background.main {
        if (holding) held.add(work) else { work(); observe() }
    }
    override fun frame(work: () -> Unit) = EngineWorker.Background.frame { main(work) }

    /** Shows only the next thing held (main thread), the rest still waiting; false when nothing is held. */
    fun releaseNext(): Boolean {
        val work = held.poll() ?: return false
        work(); observe()
        return true
    }

    fun release() {
        holding = false
        while (true) { val work = held.poll() ?: break; work(); observe() }
    }
}

/**
 * [inner] as the app's engine worker, but what it hands the main thread (each board the table shows, its notes) waits while
 * [holding] runs (main thread), then runs in order: a helper tapping by itself checks the board and taps with no newer
 * board coming in between ([E2ePlayer.tapDecided]).
 */
internal class TapHold(private val inner: EngineWorker) : EngineWorker {
    private var held: ArrayDeque<() -> Unit>? = null

    override fun run(work: () -> Unit) = inner.run(work)
    override fun <T> call(work: () -> T, done: (T) -> Unit) = inner.call(work, done)
    override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) = inner.early(work, released)
    override fun main(work: () -> Unit) = inner.main { held?.add(work) ?: work() }
    override fun frame(work: () -> Unit) = inner.frame { held?.add(work) ?: work() }

    /** Runs [block] on the main thread with what [inner] hands the main thread meanwhile held, then lets that run in order. */
    fun <T> holding(block: () -> T): T {
        check(held == null) { "already holding" }
        val queue = ArrayDeque<() -> Unit>()
        held = queue
        try { return block() } finally {
            held = null
            while (queue.isNotEmpty()) queue.removeFirst()()
        }
    }
}
