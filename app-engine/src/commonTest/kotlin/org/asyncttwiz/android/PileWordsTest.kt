@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent.PilePicked
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.SeparatedPiles
import arcanum.engine.decision.Separating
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
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.PilePicks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-302, CR 700.3: an event's text says into which piles a player separated their permanents, and which pile of each player's was picked at
 * random with what was sacrificed. Bob, the last to separate, puts his Ember Cub in Pile 1 and his two Hill Giants in Pile 3.
 */
class PileWordsTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val carol = PlayerId("carol")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob", "carol" to "Carol")
    private fun id(name: String) = ObjectId.Card(CardId(name), 0)
    private val sage = id("alice.sage")
    private val cub = id("bob.cub")
    private val giants = listOf(id("bob.giant1"), id("bob.giant2"))
    private fun card(id: ObjectId.Card, owner: PlayerId, name: String, zone: Zone = Zone.Battlefield) =
        GameObject(id, owner, owner, zone, CardDefinition(Layout.Normal, listOf(FaceDefinition(name))), timestamp = 1)
    private val before = listOf(card(sage, alice, "Ember Sage"), card(cub, bob, "Ember Cub")) + giants.map { card(it, bob, "Hill Giant") }
    private val state = GameState.of(players = listOf(alice, bob, carol).map { PlayerState(it, 20) }, objects = before.associateBy { it.id },
        battlefield = before.map { it.id }, turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))
    private val waiting = Continuation.Event(emptyList(), emptyList(), null, null)

    private val hers = SeparatedPiles(alice, listOf(listOf(sage), emptyList(), emptyList()))
    private fun asked(n: Int, options: List<ObjectId>, now: List<List<ObjectId>>) = Pending(Decision.ChooseObjects(DecisionId("caprice/$n"), bob, null, options, 0,
        options.size, if (n == 0) "First of three piles" else "Second of three piles"), waiting, separating = Separating(listOf(hers), now, 3))
    private val first = asked(0, listOf(cub) + giants, emptyList())
    private val second = asked(1, giants, listOf(listOf(cub)))
    private fun answers(to: Pending, chosen: List<ObjectId>, vararg changes: Change) =
        EngineStep(Input.Answer(to.decision.id, Answer.Objects(chosen)), listOf(Change.PendingSet(to, null)) + changes)
    private fun sacrificed(vararg objects: GameObject) = Change.ZoneChange(objects.map { o ->
        Move(o, card(ObjectId.Card((o.id as ObjectId.Card).card, 1), o.owner, "gone", Zone.Graveyard), 0, 0, meanings = listOf(Meaning.Sacrificed)) })
    private fun picked(piles: SeparatedPiles, pick: Int) = Change.Happened(PilePicked(piles, pick, piles.piles.flatten().map { i -> state.obj(i)!!.definition!!.faces.first().name }))
    private fun event(vararg steps: EngineStep) = GameEvent("e", "p", "bob", EnginePart(0, steps.toList()))
    private fun read(event: GameEvent, viewer: String) = EngineEventText.of(event, state, viewer, names, Departed.NONE)

    private val his = SeparatedPiles(bob, listOf(listOf(cub), emptyList(), giants))
    private val picks = arrayOf(picked(hers, 0), picked(his, 2), picked(SeparatedPiles(carol, List(3) { emptyList() }), 1))

    // HIS-302: both questions answered at once are one split; then each player's pick in turn order
    @Test fun theSplitThenEveryPick() {
        val event = event(answers(first, listOf(cub)), answers(second, emptyList(), *picks, sacrificed(before[0], before[2], before[3])))
        assertEquals("Bob separated their permanents into Pile 1 (Ember Cub), Pile 2 (no cards), Pile 3 (Hill Giant ×2)" +
            " · Your Pile 1 was picked at random: Ember Sage sacrificed · Bob's Pile 3 was picked at random: Hill Giant ×2 sacrificed · Carol had no permanents",
            read(event, "alice"))
        assertEquals("You separated your permanents into Pile 1 (Ember Cub), Pile 2 (no cards), Pile 3 (Hill Giant ×2)" +
            " · Alice's Pile 1 was picked at random: Ember Sage sacrificed · Your Pile 3 was picked at random: Hill Giant ×2 sacrificed · Carol had no permanents",
            read(event, "bob"))
    }

    // HIS-302: an empty pile picked sacrifices nothing; permanents picked but not sacrificed (they can't be) aren't said to be
    @Test fun anEmptyPileAndOneNotSacrificed() {
        val event = event(answers(second, giants, picked(his, 1), picked(hers, 0)))
        assertEquals("Bob separated their permanents into Pile 1 (Ember Cub), Pile 2 (Hill Giant ×2), Pile 3 (no cards)" +
            " · Bob's Pile 2 (no cards) was picked at random · Alice's Pile 1 was picked at random: Ember Sage", read(event, "carol"))
    }

    // HIS-302: everything in the first pile (nothing more is asked), and a split still open after its first pile
    @Test fun allInOnePileAndOneOpenStill() {
        assertEquals("Bob separated their permanents into Pile 1 (Ember Cub, Hill Giant ×2), Pile 2 (no cards), Pile 3 (no cards)",
            read(event(answers(first, listOf(cub) + giants)), "alice"))
        assertEquals("Bob separated their permanents into Pile 1 (Ember Cub)", read(event(answers(first, listOf(cub))), "alice"))
    }

    // STK-296, STK-297: what an error report needs of a wrong pile: the piles before a question, and every player's piles with the pick
    @Test fun theLogHasEveryPileAndPick() {
        val open = state.deepCopy().also { it.apply(Change.PendingSet(null, second)) }
        val line = GameLog("game", bob).decision(open).orEmpty()
        assertTrue("one of 3 piles, made before by others [alice: [[Ember Sage ($sage)], [], []]], by this player so far [[Ember Cub ($cub)]]" in line, line)
        val shown = PilePicks.madeIn(event(answers(second, emptyList(), *picks))).single()
        assertEquals(listOf(sage.card, cub.card) + giants.map { it.card }, shown.cards)
        val said = GameLog("game", bob).reveal(state, GameDevice.Reveal("event", alice, shown.cards, null, null, piles = shown))
        assertTrue("bob [[Ember Cub ($cub)], [], [Hill Giant (${giants[0]}), Hill Giant (${giants[1]})]], Pile 3 picked at random" in said, said)
    }
}
