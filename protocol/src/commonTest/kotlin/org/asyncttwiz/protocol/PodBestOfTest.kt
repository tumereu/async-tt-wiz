package org.asyncttwiz.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodBestOfTest {
    // DRF-342: best of 1, 3 or 5, best of 3 by default; a match is won by the first to win more than half
    @Test fun lengths() {
        assertEquals(listOf(1, 3, 5), BestOf.CHOICES)
        assertEquals(3, BestOf.DEFAULT)
        assertEquals(listOf(1, 2, 3), BestOf.CHOICES.map(BestOf::needed))
        assertFalse(BestOf.valid(2))
        assertFalse(BestOf.valid(0))
        assertTrue(BestOf.valid(5))
    }

    // DRF-342, DRF-235: games after the deciding one don't count; a draw counts for neither player
    @Test fun scoreStopsAtTheDecidingGame() {
        val score = BestOf.score(3, listOf("a", null, "b", "a", "b", "b"))
        assertEquals("a", score.winner)
        assertEquals(4, score.counted)
        assertEquals(2, score.wins("a"))
        assertEquals(1, score.wins("b"))
        val open = BestOf.score(5, listOf("a", "b", null))
        assertNull(open.winner)
        assertEquals(3, open.counted)
        assertEquals(1, open.wins("a"))
        assertEquals(0, open.wins("c"))
        assertEquals("b", BestOf.score(1, listOf(null, "b", "a")).winner)
    }

    // TRN-169: the game that decided the match, also while its record isn't written yet
    @Test fun decidingGame() {
        val match = PodMatch(3, listOf(PodMatchGame("p1", "a"), PodMatchGame("p2", "b")))
        assertFalse(match.score.decided)
        val third = match.with("p3", "a")
        assertTrue(third.decidedBy("p3"))
        assertFalse(third.decidedBy("p2"))
        assertEquals(third, third.with("p3", "a"), "a game already recorded counts once")
        assertFalse(third.with("p4", "b").decidedBy("p4"), "a game after the match was decided decides nothing")
        assertEquals(match, match.with(null, "a"))
    }
}
