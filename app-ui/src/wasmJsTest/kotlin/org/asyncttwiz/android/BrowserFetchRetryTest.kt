package org.asyncttwiz.android

import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** WEB-064: the emoji font's download is tried again after a dropped connection or a server error, not after a refusal. */
class BrowserFetchRetryTest {
    // WEB-064 (full check of 2026-12-05: net::ERR_CONNECTION_RESET left every emoji a box): two dropped tries, then the font
    @Test fun aDroppedFetchIsTriedAgainAfterAShortWait() = runTest {
        var tries = 0
        val got = withFetchRetries("Emoji font") { if (++tries < 3) throw IllegalStateException("Failed to fetch") else "font" }
        assertEquals("font", got)
        assertEquals(3, tries)
        assertEquals(FETCH_RETRY_WAITS.take(2).sum(), currentTime)
    }

    // WEB-064: a server error is tried again until the tries run out, then fails as the last try did
    @Test fun aServerErrorIsTriedUntilTheTriesRunOut() = runTest {
        var tries = 0
        val failure = assertFailsWith<FetchStatus> { withFetchRetries("Emoji font") { tries++; throw FetchStatus(503) } }
        assertEquals(503, failure.status)
        assertEquals(FETCH_RETRY_WAITS.size + 1, tries)
    }

    // WEB-064: a refusal (404) isn't tried again
    @Test fun aRefusalIsNotTriedAgain() = runTest {
        var tries = 0
        assertFailsWith<FetchStatus> { withFetchRetries("Emoji font") { tries++; throw FetchStatus(404) } }
        assertEquals(1, tries)
    }
}
