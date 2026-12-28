package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TBL-249 (problem report FGB6Z9, owner 2026-12-12): each coin flipped in an event the table shows begins a chip once, in the
 * flipper's colour, saying who flipped and how it came out; a load shows none; the chip holds, then fades out.
 */
class CoinFlipChipsTest {
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private fun feed(vararg flips: Pair<Long, Boolean>) = flips.map { (serial, won) -> ShownCoin(serial, CoinFlip("alice", won)) }

    // TBL-249: the flips shown in order, a chip each, worded for the viewer; the serial taken returned
    @Test fun eachFlipShownBeginsAChip() {
        var time = 0L
        val changes = TableChanges { time }
        val told = mutableListOf<String>()
        EngineTableProbe.coins = { me, chips -> if (me == "bob") told += chips }
        try {
            assertEquals(2L, coinFlipsShown(feed(1L to false, 2L to true), 0L, changes, "bob", names))
            assertEquals(listOf(CoinFlip("alice", false), CoinFlip("alice", true)), changes.coins.values.sortedBy { it.serial }.map { it.flip })
            assertEquals(listOf("Alice lost", "Alice won"), told)
            assertEquals("You won", coinChipText(CoinFlip("alice", true), "alice", names))
        } finally { EngineTableProbe.coins = null }
    }

    // TBL-249, CR 705.2: a flip nobody calls (heads or tails only) is neither won nor lost: its chip says the side it came up, as the
    // game log does (HIS-283)
    @Test fun aFlipNobodyCallsShowsItsSide() {
        assertEquals("Alice flipped heads", coinChipText(CoinFlip("alice", true, called = false), "bob", names))
        assertEquals("You flipped tails", coinChipText(CoinFlip("alice", false, called = false), "alice", names))
    }

    // TBL-249 (problem report FGB6Z9 follow-up, merge gate 2026-12-12): boards arriving between two frames (the flipper's own
    // tentative flip, then a board corrected after their move lost a race) leave each flip in the feed: the one the table never
    // drew still begins its chip, and one taken before never begins again (a recomposition, the same board again)
    @Test fun aFlipOnABoardNeverDrawnStillShowsOnce() {
        val changes = TableChanges { 0L }
        var taken = coinFlipsShown(feed(1L to true), 0L, changes, "alice", names)
        // Boards 2 and 3 came between two frames; the table draws only the last, whose feed holds both flips
        taken = coinFlipsShown(feed(1L to true, 2L to false, 3L to true), taken, changes, "alice", names)
        assertEquals(3L, taken)
        assertEquals(listOf(true, false, true), changes.coins.values.sortedBy { it.serial }.map { it.flip.won })
        assertEquals(3L, coinFlipsShown(feed(1L to true, 2L to false, 3L to true), taken, changes, "alice", names))
        assertEquals(3, changes.coins.size, "nothing begun again")
    }

    // TBL-249 (full-verify 0.3.13): the flipper's own move lost a race just after its flip was shown: the board jumps to the
    // corrected one, whose events make the same flip again: the chip shows on for its time (it was gone after 14 ms); a flip
    // the correction took back ends, and a load ends them all
    @Test fun aCorrectedBoardKeepsTheChipShowing() {
        val changes = TableChanges { 0L }
        coinFlipsShown(feed(1L to true, 2L to false), 0L, changes, "alice", names)
        changes.applyEngine("corrected", jump = true, emptyList(), emptySet(), coinsEnded = emptyList())
        assertEquals(listOf(true, false), changes.coins.values.sortedBy { it.serial }.map { it.flip.won })
        changes.applyEngine("corrected again", jump = true, emptyList(), emptySet(), coinsEnded = listOf(CoinFlip("alice", false)))
        assertEquals(listOf(true), changes.coins.values.map { it.flip.won })
        changes.applyEngine("loaded", jump = true, emptyList(), emptySet())
        assertTrue(changes.coins.isEmpty())
    }

    // TBL-249: the table's first board (opening the game, coming back to it) begins no chip for flips made before
    @Test fun openingShowsNone() {
        val changes = TableChanges { 0L }
        assertEquals(2L, coinFlipsShown(feed(1L to true, 2L to false), 0L, changes, "bob", names, opened = true))
        assertTrue(changes.coins.isEmpty())
    }

    // TBL-249: the chip shows fully for its hold, then fades out by its window's end
    @Test fun theChipHoldsThenFades() {
        assertEquals(1f, TableChanges.coinAlpha(0f))
        assertEquals(1f, TableChanges.coinAlpha(TableChanges.COIN_HOLD_MS.toFloat()))
        assertEquals(.5f, TableChanges.coinAlpha((TableChanges.COIN_HOLD_MS + TableChanges.COIN_WINDOW_MS) / 2f), .01f)
        assertEquals(0f, TableChanges.coinAlpha(TableChanges.COIN_WINDOW_MS.toFloat()))
    }
}
