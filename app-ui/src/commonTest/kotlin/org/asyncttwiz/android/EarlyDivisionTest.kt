package org.asyncttwiz.android

import org.asyncttwiz.automatum.DamageDivision
import org.asyncttwiz.protocol.MtgRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** STK-034, CMB-094 (independent review, 2026-12-24: the panel never opened): when a division of combat damage may be given early. */
class EarlyDivisionTest {
    private fun division(player: String, source: String): DamageDivision {
        val among = listOf(MtgRef.Card("first", 0), MtgRef.Card("second", 0))
        return DamageDivision(player, source, 2, among, among.associateWith { 1 }, among.associateWith { 1 }, null)
    }
    private val bobs = division("bob", "ox")
    private val bobsNext = division("bob", "wall")
    private val alices = division("alice", "bear")

    private fun early(viewer: String = "bob", divider: String? = "alice", newest: Boolean = true,
        coming: List<DamageDivision> = listOf(alices, bobs), given: Set<DamageDivision> = emptySet()) =
        earlyDivision(viewer, divider, newest, coming) { it in given }

    // STK-034, CR 510.1c–d: while another player divides, the viewer's own division still to come in the damage step
    @Test fun yoursStillToComeWhileAnotherPlayerDivides() {
        assertEquals(bobs, early())
        assertEquals(bobs, early(divider = "carol"), "whichever other player divides")
    }

    // STK-034: only your own, only while another player's is open, and only at the newest event
    @Test fun notWithoutOneOfYoursNorInYourOwnNorAtAnOlderEvent() {
        assertNull(early(coming = listOf(alices)), "none of Bob's follows")
        assertNull(early(coming = emptyList()))
        assertNull(early(divider = "bob"), "Bob divides now himself")
        assertNull(early(divider = null), "no division is open")
        assertNull(early(newest = false), "an older event")
    }

    // STK-034: with several of yours to come, the next one not given yet; once all are given the last, to change or withdraw
    @Test fun severalAreGivenInTurn() {
        val coming = listOf(alices, bobs, bobsNext)
        assertEquals(bobs, early(coming = coming))
        assertEquals(bobsNext, early(coming = coming, given = setOf(bobs)))
        assertEquals(bobsNext, early(coming = coming, given = setOf(bobs, bobsNext)))
    }
}
