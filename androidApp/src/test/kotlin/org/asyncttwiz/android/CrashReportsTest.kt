package org.asyncttwiz.android

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.protocol.AccountJson
import org.asyncttwiz.protocol.CrashReport
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashReportsTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun report(n: Int = 0) = CrashReport("2026-10-24T12:00:00Z", "debug-$n", "Android test device", "trace $n")

    @Test fun keepsOnlyTenNewestCompleteReports() {
        val directory = temporary.newFolder()
        val store = CrashReportStore(directory)
        repeat(13) { n ->
            store.write(report(n))
            // Distinct stable modification times make the oldest-file policy explicit.
            store.pending().single { AccountJson.format.decodeFromString<CrashReport>(it.readText()) == report(n) }
                .setLastModified(10_000L + n)
        }
        assertEquals((3..12).map { report(it) }, store.pending().map { AccountJson.format.decodeFromString<CrashReport>(it.readText()) })
        assertEquals(10, directory.listFiles()!!.size)
    }

    // LOB-291 (prod 2026-12-24: a table that froze at each Resolve, closed by Android, left nothing on the server): each run the system
    // closed or that crashed natively becomes one crash report with its reason, trace and the app log's end; a later start doesn't repeat it
    @Test fun earlierRunsTheSystemClosedBecomeCrashReportsOnce() {
        val directory = temporary.newFolder()
        val store = CrashReportStore(directory)
        val now = Instant.parse("2026-12-24T18:00:00Z").toEpochMilli()
        val anr = ProcessExit(now - 60_000, "closed as not responding (ANR)", "Input dispatching timed out", "\"main\" prio=5 tid=1 Waiting")
        val old = ProcessExit(now - 3 * 24 * 60 * 60 * 1000L, "native crash", "signal 11", "")
        store.recordExits(listOf(anr, old), "0.3.11 (43) release", "Android test device", "I/engine: Own pass on board v12", now)
        val sent = store.pending().map { AccountJson.format.decodeFromString<CrashReport>(it.readText()) }
        val report = sent.single()
        assertEquals("crash", report.kind)
        assertEquals("2026-12-24T17:59:00Z", report.reportedAt)
        for (part in listOf("closed as not responding (ANR)", "Input dispatching timed out", "\"main\" prio=5", "Own pass on board v12"))
            assertTrue(part in report.body, "$part in ${report.body}")
        assertTrue(AppLog.text().contains("closed as not responding (ANR)"), "named in the app log")
        CrashReportStore(directory).recordExits(listOf(anr, old), "0.3.11 (43) release", "Android test device", "", now + 1_000)
        assertEquals(1, store.pending().size, "recorded once")
    }

    @Test fun jankBufferSurvivesReopeningWithoutEnteringCrashUploadQueue() {
        val directory = temporary.newFolder()
        val store = CrashReportStore(directory)
        val jank = report().copy(kind = "jank", body = "{\"episodes\":[]}")
        store.bufferJank(jank)
        val restored = CrashReportStore(directory)
        assertEquals(jank, restored.bufferedJank())
        assertTrue(restored.pending().isEmpty())
        restored.bufferJank(null)
        assertNull(CrashReportStore(directory).bufferedJank())
    }

    // LOB-090
    @Test fun deletesOnlySuccessfulUploadsAndRetriesFailuresOnLaterStart() = runBlocking {
        val store = CrashReportStore(temporary.newFolder())
        repeat(3) { store.write(report(it)) }
        val first = store.pending()
        val attempts = mutableListOf<CrashReport>()
        store.upload(first) { input ->
            attempts += input
            when (input.appVersion) {
                "debug-0" -> true
                "debug-1" -> false
                else -> error("offline")
            }
        }
        assertEquals(3, attempts.size)
        assertEquals(2, store.pending().size)
        store.upload { true }
        assertTrue(store.pending().isEmpty())
    }

    // LOB-090, I-D43: a crash keeps the latest game's Automatum log and bundle with it
    @Test fun handlerKeepsTheAutomatumBundle() {
        val store = CrashReportStore(temporary.newFolder())
        CrashExceptionHandler(store, null, "debug", "device", automatum = { "atw-automatum-bundle/1 gzip+base64\nH4sI" })
            .uncaughtException(Thread.currentThread(), IllegalStateException("boom"))
        val saved = AccountJson.format.decodeFromString<CrashReport>(store.pending().single().readText())
        assertEquals("atw-automatum-bundle/1 gzip+base64\nH4sI", saved.automatum)
    }

    @Test fun handlerIncludesCausesSuppressedAndMetadataThenChainsEvenIfStorageFails() {
        val store = CrashReportStore(temporary.newFolder())
        val thread = Thread.currentThread()
        val failure = IllegalStateException("outer", IllegalArgumentException("cause")).apply {
            addSuppressed(UnsupportedOperationException("suppressed"))
        }
        var chained = 0
        val previous = Thread.UncaughtExceptionHandler { actualThread, actualFailure ->
            assertSame(thread, actualThread); assertSame(failure, actualFailure); chained++
        }
        CrashExceptionHandler(store, previous, "1.0 debug commit abc", "Model; Android 15") {
            Instant.parse("2026-10-24T12:00:00Z")
        }.uncaughtException(thread, failure)
        val saved = AccountJson.format.decodeFromString<CrashReport>(store.pending().single().readText())
        assertEquals("2026-10-24T12:00:00Z", saved.reportedAt)
        for (text in listOf(thread.name, "commit abc", "Android 15", "outer", "Caused by:", "cause", "Suppressed:", "suppressed"))
            assertContains(saved.body, text)
        val notDirectory = temporary.newFile()
        CrashExceptionHandler(CrashReportStore(notDirectory), previous, "debug", "device").uncaughtException(thread, failure)
        assertEquals(2, chained)
    }

    @Test fun authenticatedUploadDropsDailyCapRejectionsButKeepsServerFailures() = runBlocking {
        val store = CrashReportStore(temporary.newFolder())
        store.write(report())
        var status = HttpStatusCode.ServiceUnavailable
        val token = "a".repeat(43)
        val engine = MockEngine { request ->
            assertEquals("Bearer $token", request.headers["Authorization"])
            assertEquals("/debug/crash-reports", request.url.encodedPath)
            respond("", status)
        }
        AccountApi("https://example.invalid", HttpClient(engine)).use { api ->
            store.upload { api.uploadCrashReport(token, it) }
            assertEquals(1, store.pending().size)
            status = HttpStatusCode.TooManyRequests
            store.upload { api.uploadCrashReport(token, it) }
            assertTrue(store.pending().isEmpty())
        }
    }
}
