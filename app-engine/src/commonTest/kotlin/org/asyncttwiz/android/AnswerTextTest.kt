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
    private val spark = id("bob.spark")
    private val sparkGone = card(ObjectId.Card(spark.card, 1), bob, Zone.Graveyard, "Storm Spark", 7)
    private val sacrifice = Change.ZoneChange(listOf(Move(sageBefore, sageGone, 0, 0, meanings = listOf(Meaning.Sacrificed))))

    /** The board after Alice's Ember Sage was sacrificed to Alice's Tide of Culling (its X 4): Bob's Ember Cub stays. */
    private val state = GameState.of(
        players = listOf(PlayerState(alice, 20, graveyard = listOf(sageAfter)), PlayerState(bob, 16, graveyard = listOf(sparkGone.id))),
        objects = listOf(card(wave, alice, Zone.Stack, "Tide of Culling", 1), card(cub, bob, Zone.Battlefield, "Ember Cub", 2), sageGone, sparkGone)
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

    // HIS-289: Alice's answer for her Ember Sage ends the step: one line names every creature with how it came out, (HIS-290, owner
    // 2026-12-15) then that the spell resolved
    @Test fun theAnswerThatEndsTheStepNamesEveryObject() {
        val alices = Pending(may(1, alice), resolving, about = listOf(sage), answered = listOf(AnsweredFor(listOf(cub), may(0, bob), Answer.YesNo(true))))
        val event = event("alice", Answer.YesNo(false), alices, null, sacrifice, Change.StackItemRemoved(item, 0))
        assertEquals("You chose · Bob's Ember Cub: paid 4 life · your Ember Sage: sacrificed · Tide of Culling resolved", read(event, "alice"))
        assertEquals("Alice chose · your Ember Cub: paid 4 life · Alice's Ember Sage: sacrificed · Tide of Culling resolved", read(event, "bob"))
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

    // STK-182, HIS-288 (owner, 2026-12-24), CR 118.12: a way to pay a cost reads as what its payer does, from the reader's side; an option that is
    // only a word stays as it is
    @Test fun aWayToPayReadsAsWhatItsPayerDoes() {
        fun chose(option: String, viewer: String) = read(event("bob", Answer.Option(option),
            Pending(Decision.ChooseOption(DecisionId("d"), bob, wave, listOf(option, "other")), Continuation.StateBased()), null), viewer)
        assertEquals("Bob chose to sacrifice a creature", chose("sacrifice a creature", "alice"))
        assertEquals("You chose to pay 5 life", chose("pay 5 life", "bob"))
        assertEquals("Bob chose to tap an untapped artifact they control", chose("tap an untapped artifact you control", "alice"))
        assertEquals("You chose to tap an untapped artifact you control", chose("tap an untapped artifact you control", "bob"))
        assertEquals("Bob chose tap", chose("tap", "alice"))
    }

    // HIS-288: answers that aren't asked once per object say what was chosen
    @Test fun anAnswerSaysWhatWasChosen() {
        fun one(decision: Decision, answer: Answer, viewer: String = "alice", secret: Boolean = false) =
            read(event("bob", answer, Pending(decision, Continuation.StateBased(), secret = secret), null), viewer)
        val d = DecisionId("d")
        assertEquals("Bob paid 4 life", one(Decision.May(d, bob, wave, text, Cost(listOf(CostPart.PayLife(Value.Fixed(4))))), Answer.YesNo(true)))
        assertEquals("Bob didn't pay {1}", one(Decision.May(d, bob, wave, "Pay {1}?", Cost(listOf(CostPart.Mana(arcanum.api.ManaCost.parse("{1}")!!)))), Answer.YesNo(false)))
        assertEquals("Bob chose yes · You may draw a card.", one(Decision.May(d, bob, wave, "You may draw a card."), Answer.YesNo(true)))
        assertEquals("Bob chose Pile 2: Ember Cub", one(Decision.ChooseOption(d, bob, wave, listOf("first", "second"),
            piles = Decision.Piles(emptyList(), listOf(cub))), Answer.Option("second")))
        assertEquals("Bob chose trample", one(Decision.ChooseOption(d, bob, wave, listOf("reach", "trample")), Answer.Option("trample")))
        assertEquals("Bob chose 3", one(Decision.ChooseNumber(d, bob, wave, 0, 5), Answer.Number(3)))
        assertEquals("Bob chose blue", one(Decision.ChooseColor(d, bob, wave, Color.all), Answer.ColorChoice(Color.Blue)))
        // STK-263: several colours chosen at once, each named
        assertEquals("Bob chose red and green", one(Decision.ChooseColors(d, bob, wave, Color.all, 2, 2), Answer.Colors(listOf(Color.Red, Color.Green))))
        assertEquals("Bob chose white, blue, black, red and green",
            one(Decision.ChooseColors(d, bob, wave, Color.all, 1, 5), Answer.Colors(Color.all)))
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

    // HIS-288 (owner, 2026-12-15): a "you may" declined reads in the card's words from the reader's side; a face-down pile by how many cards
    @Test fun aDeclinedMayAndAFaceDownPile() {
        fun one(decision: Decision, answer: Answer, viewer: String = "alice") =
            read(event("bob", answer, Pending(decision, Continuation.StateBased()), null), viewer)
        val d = DecisionId("d")
        assertEquals("Bob didn't draw a card", one(Decision.May(d, bob, wave, "You may draw a card."), Answer.YesNo(false)))
        assertEquals("You didn't draw a card", one(Decision.May(d, bob, wave, "You may draw a card."), Answer.YesNo(false), "bob"))
        val graveyard = "When this creature enters, you may put a creature card you control into your graveyard."
        assertEquals("Bob didn't put a creature card they control into their graveyard", one(Decision.May(d, bob, wave, graveyard), Answer.YesNo(false)))
        assertEquals("You didn't put a creature card you control into your graveyard", one(Decision.May(d, bob, wave, graveyard), Answer.YesNo(false), "bob"))
        // The reveal of a card as it is drawn (miracle, CR 702.94a; owner, 2026-12-23: a yes or no): "you draw" reads "they draw"
        val reveal = "You may reveal the first card you draw each turn as you draw it."
        assertEquals("Bob didn't reveal the first card they draw each turn as they draw it", one(Decision.May(d, bob, wave, reveal), Answer.YesNo(false)))
        assertEquals("You didn't reveal this card as you draw it", one(Decision.May(d, bob, wave, "You may reveal this card as you draw it."),
            Answer.YesNo(false), "bob"))
        assertEquals("Bob chose the face-down pile (2 cards)", one(Decision.ChooseOption(d, bob, wave, listOf("first", "second"),
            piles = Decision.Piles(listOf(cub), listOf(sage, wave), secondFaceDown = true)), Answer.Option("second")))
    }

    // HIS-288 (owner, 2026-12-15), HIS-062: "its owner puts it on their choice of the top or bottom of their library" reads where the card went;
    // one the reader couldn't see before (from Bob's hand) as "a card"
    @Test fun theTopOrTheBottomOfALibrary() {
        val place = Decision.ChooseOption(DecisionId("d"), bob, wave, listOf("top", "bottom"))
        val cubCard = card(cub, bob, Zone.Battlefield, "Ember Cub", 2)
        val inLibrary = card(ObjectId.Card(cub.card, 1), bob, Zone.Library, "Ember Cub", 5)
        fun moved(from: GameObject) = Change.ZoneChange(listOf(Move(from, inLibrary, 0, 0)))
        val fromField = event("bob", Answer.Option("bottom"), Pending(place, resolving), null, moved(cubCard))
        assertEquals("Bob put Ember Cub on the bottom of their library", read(fromField, "alice"))
        assertEquals("You put Ember Cub on the bottom of your library", read(fromField, "bob"))
        val fromHand = event("bob", Answer.Option("top"), Pending(place, resolving), null, moved(cubCard.copy(zone = Zone.Hand)))
        assertEquals("Bob put a card on top of their library", read(fromHand, "alice"))
        assertEquals("You put Ember Cub on top of your library", read(fromHand, "bob"))
    }

    // HIS-290 (owner, 2026-12-15): an answer that finishes a spell says it resolved and what it countered: Bob doesn't pay for Alice's
    // "counter target spell unless its controller pays {2}"; his spell was countered, hers resolved
    @Test fun anAnswerSaysWhatItsResolutionEnded() {
        val sparkItem = StackItem(spark, StackItemKind.Spell, bob, spark, null, timestamp = 31)
        val sparkCard = card(spark, bob, Zone.Stack, "Storm Spark", 6)
        val countered = Change.ZoneChange(listOf(Move(sparkCard, sparkGone, 0, 0,
            meanings = listOf(Meaning.Countered))))
        val pay = Decision.May(DecisionId("d"), bob, wave, "Pay {2}?", Cost(listOf(CostPart.Mana(arcanum.api.ManaCost.parse("{2}")!!))))
        val event = event("bob", Answer.YesNo(false), Pending(pay, resolving), null, countered, Change.StackItemRemoved(sparkItem, 1),
            Change.StackItemRemoved(item, 0))
        assertEquals("Bob didn't pay {2} · Storm Spark was countered · Tide of Culling resolved", read(event, "alice"))
    }

    // HIS-291 (owner, 2026-12-15): the answers an event holds after its acting input (engine-automatic, I-D56 §6) are said too: Bob's pass
    // resolves Alice's spell, which asked him a "you may pay" he couldn't pay (declined for him), and his trigger's only target was chosen
    @Test fun answersAfterTheActingInputAreSaid() {
        val pay = Decision.May(DecisionId("w/0.0"), bob, wave, "Pay {2}?", Cost(listOf(CostPart.Mana(arcanum.api.ManaCost.parse("{2}")!!))), payable = false)
        val aim = Decision.Targets(DecisionId("t/0"), bob, cub, "target", listOf(arcanum.engine.state.TargetRef.Object(cub)), 1, 1)
        val pass = EngineStep(Input.PassPriority(bob), emptyList())
        val declined = EngineStep(Input.Answer(pay.id, Answer.YesNo(false)), listOf(Change.PendingSet(Pending(pay, resolving), null),
            Change.StackItemRemoved(item, 0)))
        val targeted = EngineStep(Input.Answer(aim.id, Answer.Targets(listOf(arcanum.engine.state.TargetRef.Object(cub)))),
            listOf(Change.PendingSet(Pending(aim, Continuation.PlacingTriggers(emptyList())), null)))
        val event = GameEvent("e", "p", "bob", EnginePart(0, listOf(pass, declined, targeted)))
        assertEquals("Bob didn't pay {2} · Tide of Culling resolved · Bob targeted Bob's Ember Cub", read(event, "alice"))
        assertEquals("You didn't pay {2} · Tide of Culling resolved · You targeted your Ember Cub", read(event, "bob"))
    }
}
