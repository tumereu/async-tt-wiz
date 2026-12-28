@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.engine.view.AbilityOrigin
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HIS-283 (problem report FGB6Z9, owner 2026-12-12): the engine flipped a coin and nothing in the app said how it came out. An
 * event's text, and so its game log line, says after what was done who flipped and whether they won or lost the flip; (owner,
 * 2026-12-23) a flip nobody calls, whether it came up heads or tails.
 */
class CoinFlipTextTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private val reliquary = ObjectId.Card(CardId("alice.reliquary"), 0)
    private val state = GameState.of(players = listOf(PlayerState(alice, 17), PlayerState(bob, 20)),
        objects = mapOf(reliquary to GameObject(reliquary, alice, alice, Zone.Battlefield,
            CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Reliquary"))), timestamp = 1)),
        battlefield = listOf(reliquary), turn = TurnState(3, alice, TurnStep.Upkeep), priority = PriorityState(alice))
    private val trigger = StackItem(ObjectId.StackItem("stack:trigger:9"), StackItemKind.Triggered, alice, reliquary, null,
        AbilityOrigin.Printed(0, 0), timestamp = 2)

    /** Bob's pass resolving Alice's Reliquary's upkeep trigger, its coins flipped as [flips] (Alice's; not [called]: heads or tails). */
    private fun resolved(vararg flips: Boolean, called: Boolean = true) = GameEvent("e", "p", "bob", EnginePart(0, listOf(EngineStep(Input.PassPriority(bob),
        listOf(Change.StackItemRemoved(trigger, 0)) + flips.map { Change.Happened(arcanum.engine.change.GameEvent.CoinFlipped(alice, it, called)) }))))

    // HIS-283: a lost flip, read by both players: the other player by name, the flipper as "You"
    @Test fun aLostFlipIsSaidToBoth() {
        assertEquals("Ember Reliquary's ability resolved · Alice lost the flip", EngineEventText.of(resolved(false), state, "bob", names, Departed.NONE))
        assertEquals("Ember Reliquary's ability resolved · You lost the flip", EngineEventText.of(resolved(false), state, "alice", names, Departed.NONE))
    }

    // HIS-283: a won flip; several flips in one event each in order
    @Test fun aWonFlipAndSeveralInOrder() {
        assertEquals("Ember Reliquary's ability resolved · Alice won the flip", EngineEventText.of(resolved(true), state, "bob", names, Departed.NONE))
        assertEquals("Ember Reliquary's ability resolved · You won the flip · You lost the flip",
            EngineEventText.of(resolved(true, false), state, "alice", names, Departed.NONE))
        assertEquals(listOf(CoinFlip("alice", true), CoinFlip("alice", false)), EngineChanges.coinFlips(resolved(true, false)))
    }

    // HIS-283 (owner, 2026-12-23), CR 705.2: a flip that only asks heads or tails (nobody calls it, "for each coin that comes up heads")
    // is neither won nor lost: the text says how it came up, to both players
    @Test fun aFlipNobodyCallsSaysHowItCameUp() {
        assertEquals("Ember Reliquary's ability resolved · Alice flipped a coin: heads · Alice flipped a coin: tails",
            EngineEventText.of(resolved(true, false, called = false), state, "bob", names, Departed.NONE))
        assertEquals("Ember Reliquary's ability resolved · You flipped a coin: tails",
            EngineEventText.of(resolved(false, called = false), state, "alice", names, Departed.NONE))
        assertEquals(listOf(CoinFlip("alice", true, called = false)), EngineChanges.coinFlips(resolved(true, called = false)))
    }

    // HIS-283, HIS-240: in the game log the flipper's name shows in their colour
    @Test fun theFlipperInTheirColour() {
        val event = resolved(false)
        val pieces = EngineEventText.pieces(EngineEventText.of(event, state, "bob", names, Departed.NONE),
            EngineEventText.marks(event, state, "bob", names, Departed.NONE))
        assertEquals("Alice" to "alice", pieces.first { it.first == "Alice" })
    }

    // HIS-283, TBL-249 (problem report FGB6Z9 follow-up, merge gate 2026-12-12): Alice's own End turn resolved her flip on a tentative
    // line (her own event "own", shown); Bob's real events came first ("b1", then "real" resolving the same trigger, the same flip):
    // after the board's correction the flip made again isn't new to her, while another flip among the new events is
    @Test fun aCorrectedBoardBringsOnlyFlipsNotShownBefore() {
        fun flips(id: String, author: String, vararg won: Boolean) = GameEvent(id, "p", author, EnginePart(0, listOf(EngineStep(null,
            won.map { Change.Happened(arcanum.engine.change.GameEvent.CoinFlipped(alice, it)) }))))
        val common = flips("c", "bob")
        val own = flips("own", "alice", false)
        val shown = listOf(common, own)
        val line = listOf(common, flips("b1", "bob"), flips("real", "bob", false))
        EngineChanges.correctedFlips(shown, "own", line, line.drop(1)).let { assertEquals(emptyList(), it.fresh); assertEquals(emptyList(), it.ended) }
        val more = line + flips("next", "bob", true)
        assertEquals(listOf(CoinFlip("alice", true)), EngineChanges.correctedFlips(shown, "own", more, more.drop(1)).fresh)
        // Bob's real events don't make her flip: it was taken back, its chip ends
        val without = line.take(2)
        assertEquals(listOf(CoinFlip("alice", false)), EngineChanges.correctedFlips(shown, "own", without, without.drop(1)).ended)
        // Nothing of the shown line dropped (it isn't on it): every flip new
        assertEquals(listOf(CoinFlip("alice", false)), EngineChanges.correctedFlips(listOf(common), "x", line, line.drop(1)).fresh)
    }
}
