package org.asyncttwiz.android

import org.asyncttwiz.appui.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-031 (playtest Q, owner 2026-11-29: "with multiple triggers on the stack, i suspect some anims play too fast. ex life gain,
 * counters"): every change is seen: a delta tag still adds up, but each change starts its value's clock anew, so its tag pops
 * and its value flashes again ("+1", then "+2", then "+3").
 */
class DeltaTagPopTest {
    private fun life(n: Long) = TableChange(TableChangeKey("alice", TableChangeKind.LIFE), listOf(BigInteger(n.toString())))

    // HIS-031: three life gains shown one after another add up, each a change of its own (a new serial: the flash and pop again)
    @Test fun eachChangeAddsUpAndStartsItsClockAgain() {
        var now = 0L
        val changes = TableChanges { now }
        val key = TableChangeKey("alice", TableChangeKind.LIFE)
        val tags = ArrayList<String>()
        val serials = ArrayList<Long>()
        repeat(3) {
            changes.add(listOf(life(1)))
            val active = changes.active.getValue(key)
            tags += active.tag
            serials += active.serial
            assertEquals(now, active.started, "its clock starts with the change")
            now += 700
        }
        assertEquals(listOf("+1", "+2", "+3"), tags)
        assertEquals(serials.distinct(), serials, "each change pops anew")
        // After the window the next change starts a tag of its own
        now += TableChanges.WINDOW_MS
        changes.add(listOf(life(1)))
        assertEquals("+1", changes.active.getValue(key).tag)
    }

    // HIS-031: the tag pops at each change, larger at once and back to its size within 0.2 s
    @Test fun theTagPopsAtEachChange() {
        assertEquals(1f + TableChanges.TAG_POP, TableChanges.tagScale(0f))
        val half = TableChanges.TAG_POP_MS / 2f / TableChanges.WINDOW_MS
        assertTrue(TableChanges.tagScale(half) in 1.01f..(1f + TableChanges.TAG_POP - .01f))
        assertEquals(1f, TableChanges.tagScale(TableChanges.TAG_POP_MS.toFloat() / TableChanges.WINDOW_MS))
        assertEquals(1f, TableChanges.tagScale(1f))
    }
}
