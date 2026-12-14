@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.decision.Answer
import arcanum.engine.decision.AnsweredFor
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.LoggedChange
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-288, HIS-289 (problem report 6QKG9L, owner 2026-12-14: choices are shown in the log): an answer's event text says what was
 * chosen, and the answers of a question asked once per object ("For each creature, its controller sacrifices it unless they pay X
 * life") name each object with its answer, from both players' sides.
 */
class AnswerTextTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private fun id(name: String) = ObjectId.Card(CardId(name), 0)
    private val wave = id("alice.wave")
    private val cub = id("bob.cub")
    private val sage = id("alice.sage")
    private val sageAfter = ObjectId.Card(sage.card, 1)
    private fun card(id: ObjectId.Card, owner: PlayerId, zone: Zone, name: String, time: Long) =
        GameObject(id, owner, owner, zone, CardDefinition(Layout.Normal, listOf(FaceDefinition(name))), timestamp = time)
    private val sageBefore = card(sage, alice, Zone.Battlefield, "Ember Sage", 3)
    private val sageGone = card(sageAfter, alice, Zone.Graveyard, "Ember Sage", 4)
    private val item = StackItem(wave, StackItemKind.Spell, alice, wave, null, announced = mapOf("X" to 4), timestamp = 30)
    private val sacrifice = Change.ZoneChange(listOf(Move(sageBefore, sageGone, 0, 0, meanings = listOf(Meaning.Sacrificed))))

    /** The board after Alice's Ember Sage was sacrificed to Alice's Tide of Culling (its X 4): Bob's Ember Cub stays. */
    private val state = GameState.of(
        players = listOf(PlayerState(alice, 20, graveyard = listOf(sageAfter)), PlayerState(bob, 16)),
        objects = listOf(card(wave, alice, Zone.Stack, "Tide of Culling", 1), card(cub, bob, Zone.Battlefield, "Ember Cub", 2), sageGone)
            .associateBy { it.id },
        battlefield = listOf(cub), stack = listOf(wave), stackItems = mapOf(wave to item),
        turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice),
        log = listOf(LoggedChange(3, sacrifice)))

    private val payLife = Cost(listOf(CostPart.PayLife(Value.Announced("X"))))
    private val text = "For each creature, its controller sacrifices it unless they pay X life."
    private fun may(n: Int, player: PlayerId) = Decision.May(DecisionId("wave/0.$n"), player, wave, text, payLife)
    private val resolving = Continuation.Resolving(wave)
    private fun event(author: String, answer: Answer, before: Pending, after: Pending?, vararg more: Change, assumedBy: PlayerId? = null) =
        GameEvent("e", "p", author, EnginePart(0, listOf(EngineStep(Input.Answer(before.decision.id, answer),
            listOf(Change.PendingSet(before, after)) + more, assumedBy))))
    private fun read(event: GameEvent, viewer: String) = EngineEventText.of(event, state, viewer, names, Departed.NONE)

    // HIS-289: Bob pays for his Ember Cub while the question goes on to Alice's Ember Sage: his answer for it, as chosen
    @Test fun aPerObjectAnswerNamesItsObjectWhileTheStepStillAsks() {
        val bobs = Pending(may(0, bob), resolving, about = listOf(cub))
        val alices = Pending(may(1, alice), resolving, about = listOf(sage), answered = listOf(AnsweredFor(listOf(cub), may(0, bob), Answer.YesNo(true))))
        val event = event("bob", Answer.YesNo(true), bobs, alices)
        assertEquals("Bob chose · Bob's Ember Cub: pay 4 life", read(event, "alice"))
        assertEquals("You chose · your Ember Cub: pay 4 life", read(event, "bob"))
        val declined = event("bob", Answer.YesNo(false), bobs, alices)
        assertEquals("Bob chose · Bob's Ember Cub: don't pay", read(declined, "alice"))
    }

    // HIS-289: Alice's answer for her Ember Sage ends the step: one line names every creature with how it came out
    @Test fun theAnswerThatEndsTheStepNamesEveryObject() {
        val alices = Pending(may(1, alice), resolving, about = listOf(sage), answered = listOf(AnsweredFor(listOf(cub), may(0, bob), Answer.YesNo(true))))
        val event = event("alice", Answer.YesNo(false), alices, null, sacrifice, Change.StackItemRemoved(item, 0))
        assertEquals("You chose · Bob's Ember Cub: paid 4 life · your Ember Sage: sacrificed", read(event, "alice"))
        assertEquals("Alice chose · your Ember Cub: paid 4 life · Alice's Ember Sage: sacrificed", read(event, "bob"))
        // HIS-240: each object in its player's colour
        val marks = EngineEventText.marks(event, state, "bob", names, Departed.NONE)
        assertTrue(EventTextMark("your Ember Cub", "bob") in marks && EventTextMark("Alice's Ember Sage", "alice") in marks, "$marks")
    }

    // HIS-123: an answer assumed for the other player reads as theirs with "(assumed)", to the assuming player only
    @Test fun anAssumedPerObjectAnswerSaysSo() {
        val bobs = Pending(may(0, bob), resolving, about = listOf(cub))
        val alices = Pending(may(1, alice), resolving, about = listOf(sage), answered = listOf(AnsweredFor(listOf(cub), may(0, bob), Answer.YesNo(true))))
        val event = event("alice", Answer.YesNo(true), bobs, alices, assumedBy = alice)
        assertEquals("Bob chose (assumed) · Bob's Ember Cub: pay 4 life", read(event, "alice"))
    }

    // HIS-288: answers that aren't asked once per object say what was chosen
    @Test fun anAnswerSaysWhatWasChosen() {
        fun one(decision: Decision, answer: Answer, viewer: String = "alice", secret: Boolean = false) =
            read(event("bob", answer, Pending(decision, Continuation.StateBased(), secret = secret), null), viewer)
        val d = DecisionId("d")
        assertEquals("Bob paid 4 life", one(Decision.May(d, bob, wave, text, Cost(listOf(CostPart.PayLife(Value.Fixed(4))))), Answer.YesNo(true)))
        assertEquals("Bob didn't pay {1}", one(Decision.May(d, bob, wave, "Pay {1}?", Cost(listOf(CostPart.Mana(arcanum.api.ManaCost.parse("{1}")!!)))), Answer.YesNo(false)))
        assertEquals("Bob chose yes · You may draw a card.", one(Decision.May(d, bob, wave, "You may draw a card."), Answer.YesNo(true)))
        assertEquals("Bob chose Pile 2", one(Decision.ChooseOption(d, bob, wave, listOf("first", "second"),
            piles = Decision.Piles(listOf(cub), emptyList())), Answer.Option("second")))
        assertEquals("Bob chose trample", one(Decision.ChooseOption(d, bob, wave, listOf("reach", "trample")), Answer.Option("trample")))
        assertEquals("Bob chose 3", one(Decision.ChooseNumber(d, bob, wave, 0, 5), Answer.Number(3)))
        assertEquals("Bob chose blue", one(Decision.ChooseColor(d, bob, wave, Color.all), Answer.ColorChoice(Color.Blue)))
        assertEquals("Bob chose you", one(Decision.ChoosePlayer(d, bob, wave, listOf(alice, bob)), Answer.Player(alice)))
        assertEquals("Bob chose Bob's Ember Cub", one(Decision.ChooseObjects(d, bob, wave, listOf(cub), 1, 1, "Choose a creature"), Answer.Objects(listOf(cub))))
        val order = Decision.OrderTriggers(d, bob, null, emptyList())
        assertEquals("Bob ordered their triggers", one(order, Answer.Order(emptyList())))
        assertEquals("You ordered your triggers", one(order, Answer.Order(emptyList()), "bob"))
        // TBL-193: a secret choice's answer only to its chooser
        val secret = Decision.ChooseSubtype(d, bob, wave)
        assertEquals("Bob chose", one(secret, Answer.SubtypeChoice(Subtype("Goblin")), secret = true))
        assertEquals("You chose Goblin (secret)", one(secret, Answer.SubtypeChoice(Subtype("Goblin")), "bob", secret = true))
    }
}
