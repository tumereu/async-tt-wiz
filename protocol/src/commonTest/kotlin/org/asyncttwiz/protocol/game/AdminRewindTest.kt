package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYS-215, HIS-299 (owner, 2026-12-25): the server's admin takes a running game back: what the two devices make of it. */
internal class AdminRewindTest : MacroTable() {
    // SYS-215: no player's device may make the admin's event
    @Test
    fun aPlayersDeviceCantMakeIt() {
        val sim = repeatedWhileAway(2, ResponseMode.FullControl)
        val change = TableChange.AdminRewind(sim.server.head, 1, TurnStep.PrecombatMain, "mine")
        for (p in listOf(sim.alice, sim.bob)) {
            val refused = sim.server.submit(Submission("x", sim.server.head, table = listOf(change)), p).exceptionOrNull()
            assertEquals("Only the server's admin takes a game back this way", refused?.message)
        }
    }

    // SYS-215, HIS-299, HIS-298: into the middle of a repeat Alice made while Bob was away: both devices follow without loading again, an open undo
    // request closes, her bar names no player for it, and a move of hers made before she heard of it is refused; then the game goes on
    @Test
    fun bothDevicesFollowItAndPlayOn() {
        val sim = repeatedWhileAway(5, ResponseMode.FullControl)
        val alices = sim.device(sim.alice)
        assertEquals("Repeated 5 times", ended(sim))
        val target = sim.server.line().last { it.macro?.round == 3 }.id
        val before = sim.server.stateAt(target)
        // Alice passes just as the admin's rewind is made
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}")
        val record = sim.adminRewind(target)
        sim.flush(sim.alice)
        assertEquals(record.id, sim.server.head, "her move on the old line is refused")
        sim.settle()
        for (p in listOf(sim.alice, sim.bob)) catchUp(sim, p)
        sim.settle()
        sound(sim)
        assertNull(sim.server.request)
        assertTrue(sim.server.line().any { it.id == record.id })
        assertEquals(before.engine.battlefield.size, sim.server.stateAt(record.id).engine.battlefield.size)
        assertContains(ended(sim).orEmpty(), "part of it was taken back")
        assertTrue(mainOf(sim, sim.alice), "${alices.recentRecord(5)}")
        activate(sim, altar, answers(sim, pup))
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }
}
