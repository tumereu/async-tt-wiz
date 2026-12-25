package org.asyncttwiz.android

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import org.asyncttwiz.appui.isMainThread
import org.asyncttwiz.appui.postToMain
import org.asyncttwiz.appui.postFrameCallback

/** The app's one engine thread (made on first use), results posted to the main looper. */
actual object BackgroundEngineWorker : EngineWorker {
    @Volatile private var thread: Thread? = null
    private val watchdog by lazy {
        Executors.newSingleThreadScheduledExecutor { work -> Thread(work, "atw-engine-watch").apply { isDaemon = true } }
    }
    /** How long the main thread waits for the engine thread before the app log says so, with where the engine thread is: Android closes
     * an app whose main thread doesn't answer for 5 s, and its log then is all a report of it has (prod 2026-12-24: the castability
     * search of an X spell froze the table at each Resolve). */
    private val waitLogsMs = listOf(2_000L, 4_500L)

    /** [wait] on the main thread, logged when it takes long (with the engine thread's stack while it goes on, and its time once done). */
    private fun <T> watched(what: String, wait: () -> T): T {
        // Plain JVM unit tests have no main looper to ask (EngineCallbackFormsTest): there nothing waits on a main thread
        if (!runCatching { isMainThread() }.getOrDefault(false)) return wait()
        val engine = thread
        val started = System.nanoTime()
        val checks = waitLogsMs.map { ms ->
            watchdog.schedule({
                val at = engine?.stackTrace.orEmpty().take(24).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                AppLog.warn("engine", "The main thread has waited $ms ms for the engine thread ($what); the engine thread is at $at")
            }, ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        try { return wait() } finally {
            checks.forEach { it.cancel(false) }
            val ms = (System.nanoTime() - started) / 1_000_000
            if (ms >= waitLogsMs.first()) AppLog.warn("engine", "The main thread waited $ms ms for the engine thread ($what)")
        }
    }
    private val executor by lazy {
        Executors.newSingleThreadExecutor { work -> Thread(work, "atw-engine").apply { isDaemon = true; thread = this } }
    }

    actual override fun run(work: () -> Unit) {
        executor.execute {
            // A failing step never stops the thread: the next event or action carries on (a device that can't follow
            // asks to load the game again)
            try { work() } catch (failure: Throwable) { AppLog.error("engine", "Engine work failed", failure) }
        }
    }

    /** The main thread waits for the engine thread here, as it always has (SYS-025): [done] runs before this returns, in
     * the same frame, so the press's result, its note and its board need no frame of their own. */
    actual override fun <T> call(work: () -> T, done: (T) -> Unit) {
        if (Thread.currentThread() === thread) { done(work()); return }
        val result = try { watched("a call") { executor.submit<T> { work() }.get() } }
        catch (failure: ExecutionException) { throw failure.cause ?: failure }
        done(result)
    }

    actual override fun main(work: () -> Unit) {
        if (isMainThread()) work() else postToMain(work)
    }

    /** The next frame's callback posts [work], which runs once that frame's main-thread work (the recomposition and
     * the drawing it brings) is done. */
    actual override fun frame(work: () -> Unit) = main {
        postFrameCallback { postToMain(work) }
    }

    /** The main thread waits only until the action's release (or its end), then runs [released] before returning. */
    actual override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) {
        if (Thread.currentThread() === thread) { work(null); released(); return }
        val gate = java.util.concurrent.CountDownLatch(1)
        executor.execute {
            try { work { gate.countDown() } } catch (failure: Throwable) { AppLog.error("engine", "Engine work failed", failure) }
            finally { gate.countDown() }
        }
        watched("an own action") { gate.await() }
        released()
    }
}
