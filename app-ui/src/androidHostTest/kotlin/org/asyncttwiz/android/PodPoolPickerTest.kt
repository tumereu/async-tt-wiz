package org.asyncttwiz.android

import org.asyncttwiz.storage.DraftableSet
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The set list as a chaos pod's pool (owner, 2027-01-01): several sets chosen, with All for every set the search shows. */
class PodPoolPickerTest {
    private val sets = listOf(DraftableSet("NEW", "Newest Lands", "2026-10-01", 1, true), DraftableSet("BAD", "Broken Lands", "2026-09-01", 1, false, listOf("Odd Cub")),
        DraftableSet("MID", "Middle Hills", "2026-08-01", 1, true), DraftableSet("OLD", "Oldest Lands", "2026-07-01", 1, true))
    private val pools = mutableListOf<List<String>>()
    private val chosen = mutableListOf<String>()
    private val worker = object : AbstractExecutorService() {
        override fun execute(command: Runnable) = command.run()
        override fun shutdown() = Unit
        override fun shutdownNow() = mutableListOf<Runnable>()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }
    private val picker = PodSetPickerController({ sets }, worker, { it() }, { pool -> pools += pool.map { it.code } }) { set, _ -> chosen += set.code }

    // DRF-344: a tap takes a set in or out, never one Automatum can't play; Done keeps the pool in the list's order
    @Test fun tappingTogglesASetAndDoneKeepsThePool() {
        picker.openPool(listOf("OLD", ""))
        assertEquals(setOf("OLD"), picker.state.pool)
        picker.choose("NEW"); picker.choose("BAD"); picker.choose("MID"); picker.choose("MID")
        assertEquals(setOf("OLD", "NEW"), picker.state.pool)
        assertTrue(picker.state.open, "the list stays open")
        picker.confirmPool()
        assertEquals(listOf(listOf("NEW", "OLD")), pools)
        assertFalse(picker.state.open)
        // Closed without Done: as it was; an empty pool can't be kept
        picker.openPool(listOf("NEW")); picker.choose("NEW"); picker.confirmPool()
        assertTrue(picker.state.open)
        picker.dismiss()
        assertEquals(1, pools.size)
        // The list for one set chooses at once, as before
        picker.open(); picker.choose("MID")
        assertEquals(listOf("MID"), chosen)
        assertNull(picker.state.pool)
    }

    // DRF-344: All takes every set the search shows, then takes them out again
    @Test fun allTogglesEverySetTheSearchShows() {
        picker.openPool(listOf("MID"))
        picker.query("lands")
        assertFalse(picker.state.allChosen)
        picker.toggleAll()
        assertEquals(setOf("MID", "NEW", "OLD"), picker.state.pool, "not the one Automatum can't play")
        assertTrue(picker.state.allChosen)
        picker.toggleAll()
        assertEquals(setOf("MID"), picker.state.pool)
        picker.query(""); picker.toggleAll(); picker.confirmPool()
        assertEquals(listOf(listOf("NEW", "MID", "OLD")), pools)
    }
}
