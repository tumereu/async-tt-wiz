package org.asyncttwiz.android

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import org.asyncttwiz.appui.AppPlatform
import java.io.File

/** Open only for Robolectric's TestTabletopApplication (test sources). */
open class TabletopApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The shared UI's platform services, before anything that uses them.
        AppPlatform.install(AndroidAppPlatform(this))
        AppServices.install(AndroidAppServices(this))
        AppLog.install(File(filesDir, "app-log.txt"))
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, failure ->
            // Logging must never replace Android's crash handling.
            try { AppLog.error("crash", "Uncaught exception on thread ${thread.name}", failure) } catch (_: Throwable) {
            } finally { previous?.uncaughtException(thread, failure) }
        }
        AppLog.info("app", "Started. ${appVersionText()}; ${Build.MANUFACTURER} ${Build.MODEL}; API ${Build.VERSION.SDK_INT}")
        AutomatumReports.install()
        FaultReports.install()
        Diagnostics.start(AndroidReportHooks(this))
    }
}

/** Reports' platform side on Android ([ReportHooks]): kept in the app's files; the activities' lifecycle tells
 * [DebugLatency] when the app goes to the background, and JankStats gives [DebugJank] each activity's frames. */
internal class AndroidReportHooks(private val application: Application) : ReportHooks {
    override val directory: File get() = File(application.filesDir, "debug-crashes")

    override fun start() {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) { started++ }
            override fun onActivityStopped(activity: Activity) {
                if (--started == 0 && !activity.isChangingConfigurations) DebugLatency.appBackgrounded()
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                activity.window.decorView.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    val holder = PerformanceMetricsState.getHolderForHierarchy(activity.window.decorView)
                    val stats = JankStats.createAndTrack(activity.window) { frame ->
                        if (!Diagnostics.enabled) return@createAndTrack
                        DebugJank.frame(frame.frameStartNanos, frame.frameDurationUiNanos, frame.isJank,
                            activity.window.decorView.display?.refreshRate ?: 60f,
                            frame.states.take(16).associate { it.key to it.value })
                    }.apply { jankHeuristicMultiplier = 1f }
                    DebugJank.track(activity, JankTracking({ stats.isTrackingEnabled = false },
                        { key, value -> holder.state?.putState(key, value) }))
                }
            }
            override fun onActivityPaused(activity: Activity) { DebugJank.untrack(activity) }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)
        })
    }

    /** Android 11+: the system's record of the app's latest runs that it closed as not responding or that crashed natively, with
     * the threads' stacks of one not responding (prod 2026-12-24: such runs left no report at all). */
    override fun exits(): List<ProcessExit> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val manager = application.getSystemService(android.app.ActivityManager::class.java) ?: return emptyList()
        return manager.getHistoricalProcessExitReasons(application.packageName, 0, EXITS).mapNotNull { info ->
            val reason = when (info.reason) {
                android.app.ApplicationExitInfo.REASON_ANR -> "closed as not responding (ANR)"
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                else -> return@mapNotNull null
            }
            val trace = try {
                info.traceInputStream?.use { stream ->
                    // InputStream.readNBytes is Android 13+
                    val bytes = ByteArray(TRACE_BYTES)
                    var read = 0
                    while (read < bytes.size) { val n = stream.read(bytes, read, bytes.size - read); if (n < 0) break; read += n }
                    String(bytes, 0, read, Charsets.UTF_8)
                }.orEmpty()
            } catch (_: Exception) { "" }
            ProcessExit(info.timestamp, reason, "${info.description.orEmpty()}; importance ${info.importance}, pss ${info.pss} kB", trace)
        }
    }

    private companion object {
        const val EXITS = 8
        const val TRACE_BYTES = 48 * 1024
    }
}
