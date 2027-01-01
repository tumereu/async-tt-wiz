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
import arcanum.engine.state.ControlSince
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

    // HIS-300, CR 701.38a: a vote says who voted for what, to both players; STK-291: the log names the vote it is one of
    @Test fun aVoteSaysWhatWasVotedFor() {
        val choice = Decision.ChooseObjects(DecisionId("wave/0.1"), bob, wave, listOf(cub), 1, 1, "Vote for a nonland permanent they don't control.", they = listOf(alice))
        val voters = arcanum.engine.decision.Voting(listOf(alice, bob), listOf(arcanum.engine.decision.Vote(alice, cub)))
        val event = event("bob", Answer.Objects(listOf(cub)), Pending(choice, resolving, voting = voters), null)
        assertEquals("Bob voted for Bob's Ember Cub", read(event, "alice"))
        assertEquals("You voted for your Ember Cub", read(event, "bob"))
        val open = state.deepCopy().also { it.apply(Change.PendingSet(null, Pending(choice, resolving, voting = voters))) }
        val line = GameLog("game", alice).decision(open).orEmpty()
        assertTrue("a vote of [alice, bob], given so far: [alice for Ember Cub" in line, line)
    }

    // STK-291: the most votes first, those with as many in the order of their first vote; the reader is "you"
    @Test fun theVotesAreCountedForEachPermanent() {
        fun vote(voter: PlayerId, choice: ObjectId) = arcanum.engine.decision.Vote(voter, choice)
        val carol = PlayerId("carol")
        val tally = VoteTally.of(listOf(vote(alice, sage), vote(bob, cub), vote(carol, cub)))
        assertEquals(listOf<ObjectId>(cub, sage), tally.rows.map { it.choice })
        assertEquals(listOf("2 votes: you, Carol", "1 vote: Alice"), tally.rows.map { it.words(bob, names + ("carol" to "Carol")) })
    }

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
        // STK-287, CR 106.7: colourless chosen as a type of mana
        assertEquals("Bob chose colorless", one(Decision.ChooseColor(d, bob, wave, listOf(Color.Green), colorless = true), Answer.Colorless))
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

    // HIS-288, CR 601.2b, 118.13a (owner, 2026-12-31): where several costs would do, the line names the one the mana paid; the mana an ability of the payment
    // took for its own cost doesn't count
    @Test fun aPaymentNamesTheCostItPaid() {
        fun cost(text: String) = arcanum.api.ManaCost.parse(text)!!
        fun mana(vararg colors: Color?) = colors.map { arcanum.engine.state.ManaUnit(it) }
        fun paid(vararg took: List<arcanum.engine.state.ManaUnit>, viewer: String = "alice", or: String? = "{U}"): String {
            val payment = Decision.ManaPayment(DecisionId("d"), bob, wave, cost("{W/B}"), emptyList(), emptyList(), orCosts = listOfNotNull(or?.let(::cost)))
            val spent = took.map { Change.ManaPool(bob, it + mana(Color.Red), mana(Color.Red), listOf(Meaning.ManaSpent)) }
            return read(event("bob", Answer.ManaPayment(emptyList()), Pending(payment, Continuation.StateBased()), null, *spent.toTypedArray()), viewer)
        }
        assertEquals("Bob paid {U}", paid(mana(Color.Blue)))
        assertEquals("You paid {U}", paid(mana(Color.Blue), viewer = "bob"))
        assertEquals("Bob paid {W/B}", paid(mana(Color.Black)))
        assertEquals("Bob paid {U}", paid(mana(Color.White), mana(Color.Blue)))
        assertEquals("Bob paid {W/B}", paid(mana(Color.White), or = null))
    }

    // HIS-288, HIS-244, CR 613.1b (push review 2026-12-24): a chosen creature that changed hands reads by who controlled it at the answer
    @Test fun aChosenCreatureIsItsControllersAtTheAnswer() {
        val choice = Pending(Decision.ChooseObjects(DecisionId("d"), bob, wave, listOf(cub), 1, 1, "Choose a creature"), Continuation.StateBased())
        fun chosen(id: String) = event("bob", Answer.Objects(listOf(cub)), choice, null).copy(id = id)
        val before = chosen("before")
        val taken = GameEvent("taken", "p", "alice", EnginePart(0, listOf(EngineStep(null, listOf(Change.ControlStart(cub, ControlSince(bob, 1), ControlSince(alice, 3)))))))
        val after = chosen("after")
        val now = GameState.of(players = state.players, objects = state.objects + (cub to state.objects.getValue(cub).copy(controlSince = ControlSince(alice, 3))),
            battlefield = state.battlefield, turn = state.turn)
        val departed = Departed.of(listOf(before, taken, after))
        assertEquals("Bob chose Bob's Ember Cub", EngineEventText.of(before, now, "alice", names, departed))
        assertEquals("Bob chose your Ember Cub", EngineEventText.of(after, now, "alice", names, departed))
        assertEquals("You chose Alice's Ember Cub", EngineEventText.of(after, now, "bob", names, departed))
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

    // HIS-062, HIS-288, CR 702.94a, 402.3 (push review 2026-12-24): Bob keeps the miracle card he draws hidden: Alice reads only that he chose,
    // as the card's own words would tell her what he drew; Bob's own line says it. Once revealed, it is public
    @Test fun aDeclinedMayOfACardTheReaderCantSeeSaysOnlyThatTheyChose() {
        val top = id("bob.wonder")
        val inLibrary = card(top, bob, Zone.Library, "Ember Wonder", 8)
        val inHand = card(ObjectId.Card(top.card, 1), bob, Zone.Hand, "Ember Wonder", 9)
        val pending = Pending(Decision.May(DecisionId("d"), bob, top, "You may reveal this card as you draw it."), Continuation.StateBased())
        val drew = Change.ZoneChange(listOf(Move(inLibrary, inHand, 0, 0, meanings = listOf(Meaning.Drew))))
        val declined = event("bob", Answer.YesNo(false), pending, null, drew)
        assertEquals("Bob chose", read(declined, "alice"))
        assertEquals("You didn't reveal this card as you draw it", read(declined, "bob"))
        assertEquals("Bob chose (assumed)", read(event("alice", Answer.YesNo(false), pending, null, drew, assumedBy = alice), "alice"))
        assertEquals("Bob chose yes · You may reveal this card as you draw it.", read(event("bob", Answer.YesNo(true), pending, null, drew), "alice"))
        // Another question comes before the card is drawn (CR 121.2: he draws two): it still lies in his library
        val waiting = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20, library = listOf(top))), mapOf(top to inLibrary),
            turn = TurnState(3, bob, TurnStep.Draw))
        val asked = event("bob", Answer.YesNo(false), pending, pending.copy(decision = Decision.May(DecisionId("e"), bob, wave, "You may draw a card.")))
        assertEquals("Bob chose", EngineEventText.of(asked, waiting, "alice", names, Departed.NONE))
        assertEquals("You didn't reveal this card as you draw it", EngineEventText.of(asked, waiting, "bob", names, Departed.NONE))
        // Read again once he has drawn it: it left his library in a later event
        assertEquals("Bob chose", EngineEventText.of(asked, state, "alice", names, Departed.of(listOf(asked, declined))))
    }

    // HIS-288, CR 731.3a, 401.4 (push review 2026-12-24): Bob orders the cards of his merged creature as it goes into his library: each reads
    // by its own card's name, in the order he chose, not by the creature's name for the one and "a card" for the other
    @Test fun theCardsOfAMergedCreatureAreNamedEachByItsOwnName() {
        val bear = id("bob.bear")
        val drake = id("bob.drake")
        val merged = card(bear, bob, Zone.Battlefield, "Stout Bear", 8).copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Merged(
            above = listOf(arcanum.engine.state.MergedPart(drake, bob, CardDefinition(Layout.Normal, listOf(FaceDefinition("Sky Drake"))), timestamp = 9)))))
        val gone = card(ObjectId.Card(bear.card, 1), bob, Zone.Library, "Stout Bear", 10)
        val order = Decision.ChooseObjects(DecisionId("d"), bob, wave, listOf(bear, drake), 2, 2, "Order, first on top")
        val left = Change.ZoneChange(listOf(Move(merged, gone, 0, 0)))
        fun ordered(vararg cards: ObjectId) = event("bob", Answer.Objects(cards.toList()), Pending(order, resolving), null, left)
        assertEquals("You chose your Sky Drake and your Stout Bear", read(ordered(drake, bear), "bob"))
        assertEquals("You chose your Stout Bear and your Sky Drake", read(ordered(bear, drake), "bob"))
        // While another player still orders theirs it is on the battlefield; once it has left in a later event, as it was there
        val waiting = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20)), mapOf(bear to merged), battlefield = listOf(bear),
            turn = TurnState(3, bob, TurnStep.PrecombatMain))
        val asked = event("bob", Answer.Objects(listOf(drake, bear)), Pending(order, resolving), Pending(may(1, alice), resolving))
        assertEquals("You chose your Sky Drake and your Stout Bear", EngineEventText.of(asked, waiting, "bob", names, Departed.NONE))
        assertEquals("You chose your Sky Drake and your Stout Bear", EngineEventText.of(asked, state, "bob", names, Departed.of(listOf(asked, ordered(drake, bear)))))
        assertEquals("Bob ordered the cards", read(ordered(drake, bear), "alice"))
        assertEquals("Bob ordered the cards", EngineEventText.of(asked, waiting, "alice", names, Departed.NONE))
    }

    // STK-289, CR 404.3 (owner, 2026-12-25): the order Bob puts his cards in his graveyard is there for everyone to read, from the top down
    @Test fun theOrderOfAGraveyardIsEveryonesToRead() {
        val bolt = id("bob.bolt")
        val board = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20, graveyard = listOf(cub, bolt))),
            mapOf(cub to card(cub, bob, Zone.Graveyard, "Ember Cub", 2), bolt to card(bolt, bob, Zone.Graveyard, "Storm Bolt", 3)),
            turn = TurnState(3, bob, TurnStep.PrecombatMain))
        val asked = Pending(Decision.ChooseObjects(DecisionId("d"), bob, null, listOf(cub, bolt), 2, 2, Decision.ChooseObjects.ORDER_INTO_GRAVEYARD), resolving)
        val event = event("bob", Answer.Objects(listOf(bolt, cub)), asked, null)
        assertEquals("Bob ordered the cards going to their graveyard, from the top: Storm Bolt, Ember Cub",
            EngineEventText.of(event, board, "alice", names, Departed.NONE))
        assertEquals("You ordered the cards going to your graveyard, from the top: Storm Bolt, Ember Cub",
            EngineEventText.of(event, board, "bob", names, Departed.NONE))
    }

    // HIS-062, HIS-288 (owner, 2026-12-24), CR 401.4: the order Bob puts cards of his library in is his to know: Alice reads that he ordered them, the
    // same whatever the order; he reads his cards in it
    @Test fun theOrderOfALibrarysCardsIsOnlyTheirChoosersToRead() {
        val bolt = id("bob.bolt")
        val board = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20, graveyard = listOf(cub, bolt))),
            mapOf(cub to card(cub, bob, Zone.Graveyard, "Ember Cub", 2), bolt to card(bolt, bob, Zone.Graveyard, "Storm Bolt", 3)),
            turn = TurnState(3, bob, TurnStep.PrecombatMain))
        fun answered(text: String, order: List<ObjectId>, viewer: String, assumedBy: PlayerId? = null): String {
            val asked = Pending(Decision.ChooseObjects(DecisionId("d"), bob, wave, listOf(cub, bolt), 2, 2, text), resolving)
            val event = event(if (assumedBy == null) "bob" else "alice", Answer.Objects(order), asked, null, assumedBy = assumedBy)
            return EngineEventText.of(event, board, viewer, names, Departed.NONE)
        }
        // "In any order" and costs; scry (CR 701.22a) and surveil (CR 701.25a)
        for (text in listOf("Order, first on top", "Order on top, first on top", "Order on the bottom, first on top",
            Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY)) {
            assertEquals("Bob ordered the cards", answered(text, listOf(cub, bolt), "alice"), text)
            assertEquals("Bob ordered the cards", answered(text, listOf(bolt, cub), "alice"), text)
            assertEquals("Bob ordered the cards (assumed)", answered(text, listOf(bolt, cub), "alice", alice), text)
            assertEquals("You chose Storm Bolt in your graveyard and Ember Cub in your graveyard", answered(text, listOf(bolt, cub), "bob"), text)
        }
        // The orders everyone sees keep their cards
        for (text in listOf("Order to cast, first cast first", "Order the copies: the first one chosen goes on the Stack first",
            Decision.ChooseObjects.ORDER_SPLICED))
            assertEquals("Bob chose Storm Bolt in Bob's graveyard and Ember Cub in Bob's graveyard", answered(text, listOf(bolt, cub), "alice"), text)
    }

    // HIS-062, HIS-288, CR 701.23e, 401.4 (owner, 2026-12-25): the cards Bob picks of his library and graveyard together: Alice reads those of the
    // public graveyard by name and only how many of his library, the same whatever order he picked them in (the order list opens in it)
    @Test fun aSearchOfALibraryAndGraveyardNamesOnlyTheGraveyardsCards() {
        val bolt = id("bob.bolt")
        val (lynx, moth, newt) = listOf("lynx", "moth", "newt").map { id("bob.$it") }
        val library = mapOf(lynx to "Pale Lynx", moth to "Pale Moth", newt to "Pale Newt")
        val board = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20, library = library.keys.toList(), graveyard = listOf(cub, bolt))),
            library.entries.associate { (i, name) -> i to card(i, bob, Zone.Library, name, 4) } +
                mapOf(cub to card(cub, bob, Zone.Graveyard, "Ember Cub", 2), bolt to card(bolt, bob, Zone.Graveyard, "Storm Bolt", 3)),
            turn = TurnState(3, bob, TurnStep.PrecombatMain))
        fun answered(vararg picked: ObjectId, viewer: String = "alice"): String {
            val asked = Pending(Decision.ChooseObjects(DecisionId("d"), bob, wave, library.keys.toList() + listOf(cub, bolt), picked.size, picked.size,
                "Search your library and graveyard for five cards and exile the rest."), resolving)
            return EngineEventText.of(event("bob", Answer.Objects(picked.toList()), asked, null), board, viewer, names, Departed.NONE)
        }
        val said = "Bob chose Ember Cub in Bob's graveyard, Storm Bolt in Bob's graveyard and 3 cards in Bob's library"
        assertEquals(said, answered(moth, bolt, lynx, cub, newt))
        assertEquals(said, answered(cub, newt, bolt, moth, lynx))
        assertEquals("Bob chose Ember Cub in Bob's graveyard and a card in Bob's library", answered(moth, cub))
        assertEquals("Bob chose 2 cards in Bob's library", answered(newt, lynx))
        // He saw them as he picked: his own line names them, in his order, though they are hidden from him in his library again
        assertEquals("You chose Pale Moth in your library, Ember Cub in your graveyard and Pale Lynx in your library", answered(moth, cub, lynx, viewer = "bob"))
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
