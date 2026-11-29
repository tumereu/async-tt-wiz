package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** TBL-241, TBL-242: a linked card in Inspect shows as its viewer may see it. */
class LinkedCardsTest {
    private val f = TableFixture

    /** [TableFixture]'s board with Alice's two exiled cards: one face up, one face down (a hideaway card, CR 702.75a). */
    private val board: TableBoard = f.play(board = 1).let { play ->
        val exile = f.container("a", PlayZone.EXILE)
        val cards = listOf(PlayCard("a/EXILE/up", f.submitted.digest, "a", exile, "face", covered = false),
            PlayCard("a/EXILE/down", f.submitted.digest, "a", exile, "face", covered = true, explicitlyCovered = true))
        tableBoard(play.copy(board = play.board.copy(cards = play.board.cards + cards,
            containers = play.board.containers.map { if (it.id == exile) it.copy(cards = cards.map { c -> c.id }) else it })))
    }

    // TBL-241, TBL-242, ZON-073: a face-up exiled card shows to both players; a face-down one to its owner, who may look at it, and as a
    // card back to the other player
    @Test fun aFaceDownLinkedCardIsABackToWhoMayNotLookAtIt() {
        assertEquals(true to "Secret face", linkedCard(board, "a", "a/EXILE/up")!!.let { it.shown to it.name })
        assertEquals(true to "Secret face", linkedCard(board, "b", "a/EXILE/up")!!.let { it.shown to it.name })
        assertEquals(true to "Secret face", linkedCard(board, "a", "a/EXILE/down")!!.let { it.shown to it.name })
        assertEquals(false to "Hidden card", linkedCard(board, "b", "a/EXILE/down")!!.let { it.shown to it.name })
        assertEquals(null, linkedCard(board, "b", "a/EXILE/down")!!.art, "no picture of it")
        assertNull(linkedCard(board, "a", "nowhere"))
    }
}
