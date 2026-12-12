package org.asyncttwiz.android

import arcanum.engine.change.Change
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TBL-249 (problem report FGB6Z9, owner 2026-12-12): each coin flipped in an event the table shows begins a chip once, in the
 * flipper's colour, saying who flipped and how it came out; a load shows none; the chip holds, then fades out.
 */
class CoinFlipChipsTest {
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private fun flipped(id: String, vararg won: Boolean) = GameEvent(id, "p", "bob", EnginePart(0, listOf(EngineStep(Input.PassPriority(PlayerId("bob")),
        won.map { Change.Happened(arcanum.engine.change.GameEvent.CoinFlipped(PlayerId("alice"), it)) }))))
    private fun transition(serial: Long, jump: Boolean, vararg events: GameEvent) =
        EngineGame.Transition(serial, events.last().id, jump, emptyList(), emptySet(), events.toList(), emptyList())

    // TBL-249: the events shown in order, a chip each, worded for the viewer
    @Test fun eachFlipShownBeginsAChip() {
        var time = 0L
        val changes = TableChanges { time }
        val told = mutableListOf<String>()
        EngineTableProbe.coins = { me, chips -> if (me == "bob") told += chips }
        try {
            coinFlipsShown(transition(1, false, flipped("a", false), flipped("b", true)), changes, "bob", names)
            assertEquals(listOf(CoinFlip("alice", false), CoinFlip("alice", true)), changes.coins.values.sortedBy { it.serial }.map { it.flip })
            assertEquals(listOf("Alice lost", "Alice won"), told)
            assertEquals("You won", coinChipText(CoinFlip("alice", true), "alice", names))
        } finally { EngineTableProbe.coins = null }
    }

    // TBL-249: a load (opening the game, coming back to it) shows no chip for flips already made, and clears those showing
    @Test fun aLoadShowsNone() {
        val changes = TableChanges { 0L }
        coinFlipsShown(transition(1, false, flipped("a", true)), changes, "bob", names)
        changes.applyEngine("b", jump = true, emptyList(), emptySet())
        coinFlipsShown(transition(2, true, flipped("b", false)), changes, "bob", names)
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
