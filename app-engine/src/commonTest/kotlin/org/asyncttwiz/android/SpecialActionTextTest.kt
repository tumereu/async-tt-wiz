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
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.engine.view.AbilityOrigin
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HIS-091 (prod faults 9SF97R, P86WUK, owner 2026-11-19: unlocking a door showed nothing anywhere): a special action's event
 * reads as what it did, to both players, instead of an ability activated.
 */
class SpecialActionTextTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private val room = ObjectId.Card(CardId("alice.1"), 0)
    private val mask = ObjectId.Card(CardId("alice.2"), 0)
    private val state = GameState.of(
        players = listOf(PlayerState(alice, 20), PlayerState(bob, 20)),
        objects = mapOf(
            room to GameObject(room, alice, alice, Zone.Battlefield,
                CardDefinition(Layout.Split, listOf(FaceDefinition("Lamplit Parlor"), FaceDefinition("Dusty Attic"))), timestamp = 1),
            mask to GameObject(mask, alice, alice, Zone.Battlefield, CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Mask"))),
                timestamp = 2)),
        battlefield = listOf(room, mask), turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))

    private fun event(source: ObjectId, rule: String) = GameEvent("e", "p", "alice",
        EnginePart(0, listOf(EngineStep(Input.Activate(alice, source, AbilityOrigin.Rule(rule)), emptyList()))))

    // CR 709.5e: the door's name, for the one who unlocked it and the other player
    @Test fun anUnlockReadsAsTheDoorUnlocked() {
        assertEquals("Alice unlocked Dusty Attic", EngineEventText.of(event(room, "unlock-right"), state, "bob", names, Departed.NONE))
        assertEquals("You unlocked Lamplit Parlor", EngineEventText.of(event(room, "unlock-left"), state, "alice", names, Departed.NONE))
    }

    // HIS-031 (owner 2026-11-19): the Room whose door the event unlocked pulses, in its controller's colour, as a control change does
    @Test fun anUnlockedRoomPulses() {
        fun board() = TableBoard("g", "p", "n", org.asyncttwiz.protocol.BoardState(
            players = listOf(org.asyncttwiz.protocol.PlayPlayer("alice"), org.asyncttwiz.protocol.PlayPlayer("bob")),
            cards = listOf(org.asyncttwiz.protocol.PlayCard("alice.1", "d", "alice", "bf-alice", "f", covered = false)),
            containers = listOf(org.asyncttwiz.protocol.PlayContainer("bf-alice", org.asyncttwiz.protocol.PlayZone.BATTLEFIELD, "alice",
                listOf("alice.1"))),
            turn = org.asyncttwiz.protocol.TurnState("alice")), emptyList())
        val unlock = GameEvent("e", "p", "alice", EnginePart(0, listOf(EngineStep(Input.Activate(alice, room, AbilityOrigin.Rule("unlock-right")),
            listOf(arcanum.engine.change.Change.Happened(arcanum.engine.change.GameEvent.Unlocked(alice, room, 1, fully = true)))))))
        val changes = EngineChanges.between(board(), board(), emptyMap(), emptyMap(), listOf(unlock))
        assertEquals(listOf(TableChange(TableChangeKey("alice.1", TableChangeKind.UNLOCK), owner = "alice")), changes)
        assertEquals(emptyList(), EngineChanges.between(board(), board(), emptyMap(), emptyMap(), listOf(event(room, "unlock-right"))))
    }

    // HIS-091, CR 702.139a: a companion put into its player's hand is named to both, wherever it is by then
    @Test fun aCompanionReadsAsPutIntoTheHand() {
        val companion = arcanum.api.Keyword.CompanionAbility("Your starting deck is small.")
        val card = ObjectId.Card(CardId("alice.3"), 0)
        val definition = CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Stowaway", abilities = listOf(companion))))
        val action = arcanum.engine.view.KeywordMeanings.expand(companion).indexOfFirst { it is arcanum.api.Ability.SpecialAction }
        val held = GameState.of(players = listOf(PlayerState(alice, 20, hand = listOf(card)), PlayerState(bob, 20)),
            objects = mapOf(card to GameObject(card, alice, alice, Zone.Hand, definition, timestamp = 3)),
            turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))
        val put = GameEvent("e", "p", "alice", EnginePart(0, listOf(EngineStep(Input.Activate(alice, card,
            AbilityOrigin.Expansion(AbilityOrigin.Printed(0, 0), action)), emptyList()))))
        assertEquals("You put Ember Stowaway into your hand ({3})", EngineEventText.of(put, held, "alice", names, Departed.NONE))
        assertEquals("Alice put Ember Stowaway into their hand ({3})", EngineEventText.of(put, held, "bob", names, Departed.NONE))
    }

    // LOB-297, HIS-091: a companion chosen on the table ahead of the open decision; choosing none is said to its player only, and cards put on the
    // bottom stay a choice
    @Test fun aCompanionChosenOnTheTableReadsAsRevealed() {
        val card = ObjectId.Card(CardId("alice.3"), 0)
        val outside = GameState.of(players = listOf(PlayerState(alice, 20, outside = listOf(card)), PlayerState(bob, 20)),
            objects = mapOf(card to GameObject(card, alice, alice, Zone.Outside, CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Stowaway"))),
                timestamp = 3, statuses = listOf(arcanum.engine.state.ObjectStatus.RevealedCompanion))),
            turn = TurnState(0, alice, TurnStep.Upkeep), priority = PriorityState(null))
        fun answer(chosen: List<ObjectId>, vararg changes: Change) = GameEvent("e", "p", "alice", EnginePart(0, listOf(EngineStep(
            Input.SetupAnswer(alice, arcanum.engine.decision.Answer.Objects(chosen)), changes.toList()))))
        val revealed = answer(listOf(card), Change.ObjectStatusChanged(card, null, arcanum.engine.state.ObjectStatus.RevealedCompanion))
        assertEquals("You revealed Ember Stowaway as your companion", EngineEventText.of(revealed, outside, "alice", names, Departed.NONE))
        assertEquals("Alice revealed Ember Stowaway as their companion", EngineEventText.of(revealed, outside, "bob", names, Departed.NONE))
        assertEquals("You chose no companion", EngineEventText.of(answer(emptyList()), outside, "alice", names, Departed.NONE))
        // Owner, 2026-12-31: the other player reads nothing of it, nowhere
        assertEquals("", EngineEventText.of(answer(emptyList()), outside, "bob", names, Departed.NONE))
        assertEquals(listOf(false, true), listOf("alice", "bob").map { EngineEventText.hidden(answer(emptyList()), it) })
        assertEquals(listOf(true, false), listOf("alice", "bob").map { EngineEventText.onTimeline(answer(emptyList()), it) })
        assertEquals(listOf(false, false), listOf("alice", "bob").map { EngineEventText.hidden(revealed, it) })
        // The same made as the open decision's answer
        val open = arcanum.engine.Pending(arcanum.engine.decision.Decision.ChooseObjects(arcanum.engine.decision.DecisionId("c"), alice, null, listOf(card), 0, 1,
            arcanum.engine.decision.Decision.ChooseObjects.revealCompanion(listOf("Ember Stowaway"))), arcanum.engine.decision.Continuation.StateBased())
        val none = GameEvent("e2", "p", "alice", EnginePart(0, listOf(EngineStep(Input.Answer(open.decision.id, arcanum.engine.decision.Answer.Objects(emptyList())),
            listOf(Change.PendingSet(open, null))))))
        assertEquals("You chose no companion", EngineEventText.of(none, outside, "alice", names, Departed.NONE))
        assertEquals("", EngineEventText.of(none, outside, "bob", names, Departed.NONE))
        assertEquals(listOf(false, true), listOf("alice", "bob").map { EngineEventText.hidden(none, it) })
        assertEquals("You chose", EngineEventText.of(answer(listOf(card)), outside, "alice", names, Departed.NONE))
    }

    // CR 701.40b: a manifested card turned face up is named, as it now shows face up
    @Test fun turningFaceUpReadsAsIt() {
        assertEquals("Alice turned Ember Mask face up", EngineEventText.of(event(mask, "manifested"), state, "bob", names, Departed.NONE))
    }
}
