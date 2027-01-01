package org.asyncttwiz.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Chaos draft (owner, 2027-01-01): the set of every pack, drawn from the pool when the draft starts. */
class ChaosPacksTest {
    private fun seed(n: Int) = RandomV1.encodeSeed(ByteArray(32) { (n * 31 + it).toByte() })
    private fun pool(size: Int) = List(size) { "S$it" }
    private val booster = DraftSettings.booster().copy(chaos = true)

    /** Each seat's packs in order, from an engine's order of one pack number after another. */
    private fun bySeat(dealt: List<String>, seats: Int) = List(seats) { seat -> dealt.filterIndexed { index, _ -> index % seats == seat } }

    // DRF-345
    @Test fun everyonesPacksOfOneNumberComeFromDifferentSetsWhileThePoolLasts() {
        for (n in 0 until 40) for (players in 2..8) for (size in listOf(1, 2, 3, 5, 8, 20)) for (once in listOf(false, true)) {
            val dealt = ChaosPacks.deal(pool(size), booster.copy(noRepeats = once), players, seed(n))
            assertEquals(3 * players, dealt.size)
            dealt.chunked(players).forEach { row ->
                val most = (players + size - 1) / size
                assertTrue(row.groupingBy { it }.eachCount().values.max() <= most, "$players players, $size sets: $row")
            }
        }
        assertEquals(ChaosPacks.deal(pool(5), booster, 4, seed(1)), ChaosPacks.deal(pool(5), booster, 4, seed(1)), "the seed alone decides")
        assertNotEquals(ChaosPacks.deal(pool(20), booster, 4, seed(1)), ChaosPacks.deal(pool(20), booster, 4, seed(2)))
    }

    // DRF-346: no set twice among one player's packs, however many players and however tight the pool
    @Test fun noRepeatsGivesNoPlayerASetTwice() {
        for (n in 0 until 40) for (players in 2..8) for (size in listOf(3, 4, 9)) {
            val dealt = ChaosPacks.deal(pool(size), booster.copy(noRepeats = true), players, seed(n))
            bySeat(dealt, players).forEach { packs -> assertEquals(3, packs.distinct().size, "$players players, $size sets: $packs") }
        }
        val repeated = (0 until 40).any { n -> bySeat(ChaosPacks.deal(pool(4), booster, 2, seed(n)), 2).any { it.distinct().size < 3 } }
        assertTrue(repeated, "without it sets repeat")
    }

    // DRF-346: fewer sets than packs per player: repeats are allowed whatever was chosen
    @Test fun aPoolSmallerThanThePacksAllowsRepeats() {
        val settings = booster.copy(noRepeats = true)
        assertFalse(ChaosPacks.noRepeats(settings, 2))
        assertTrue(ChaosPacks.noRepeats(settings, 3))
        assertFalse(ChaosPacks.noRepeats(booster, 3), "only when chosen")
        assertEquals(setOf("S0", "S1"), ChaosPacks.deal(pool(2), settings, 4, seed(3)).toSet())
        // Grid's packs are its grids, Arena's its picks
        assertFalse(ChaosPacks.canAvoidRepeats(DraftSettings.grid(), 17))
        assertTrue(ChaosPacks.canAvoidRepeats(DraftSettings.grid(), 18))
        assertFalse(ChaosPacks.canAvoidRepeats(DraftSettings.arena(), 44))
    }

    // DRF-345, DRF-179: each engine's order of packs
    @Test fun sealedGridAndArenaGetTheirPacksInTheirOwnOrder() {
        val sealed = ChaosPacks.deal(pool(6), DraftSettings.sealed().copy(chaos = true, noRepeats = true), 3, seed(5))
        assertEquals(18, sealed.size)
        sealed.chunked(6).forEach { boosters -> assertEquals(6, boosters.distinct().size, "each player's boosters together") }
        val grid = ChaosPacks.deal(pool(18), DraftSettings.grid().copy(chaos = true, noRepeats = true), 4, seed(5))
        assertEquals(18, grid.distinct().size, "one set per grid, everyone's")
        // Arena: a set for each seat's pick
        val settings = DraftSettings.arena().copy(packsPerPlayer = 3, chaos = true)
        val sets = ChaosPacks.deal(pool(4), settings, 2, seed(5))
        val cards = pool(4).flatMap { set -> List(20) { ArenaCard("$set:$it", listOf("$set-$it"), emptySet(), SetCardRarity.RARE, set) } }
        val state = ArenaEngine.start(listOf("p0", "p1"), cards, settings, seed(6), cube = false, pickSets = sets)
        state.seating.forEachIndexed { seat, player ->
            val pack = state.packs.single { it.initialPlayer == player }
            val definitions = state.copies.associate { it.id to it.definition }
            assertTrue(pack.cards.all { definitions.getValue(it).startsWith(sets[seat] + "-") }, "seat $seat: $sets")
        }
    }

    // DRF-344: the pool is each set once; the grid's own list stays as it was
    @Test fun aPoolIsEachSetOnce() {
        assertEquals(listOf("A", "B"), PodPackGrid.normalize(listOf("A", "B", "A", "B"), booster))
        assertEquals(pool(50), PodPackGrid.normalize(pool(50), booster), "not cut to the packs")
        assertTrue(PodPackGrid.valid(pool(200), chaos = true))
        assertFalse(PodPackGrid.valid(pool(200)))
        assertEquals("Chaos · 1 set", chaosLabel(1))
        assertEquals("Chaos · 12 sets", chaosLabel(12))
    }
}
