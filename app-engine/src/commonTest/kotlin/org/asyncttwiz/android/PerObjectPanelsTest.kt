@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.decision.Answer
import arcanum.engine.decision.AnsweredFor
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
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
import org.asyncttwiz.protocol.game.PerObjectAnswers
import org.asyncttwiz.protocol.game.PerObjectRow as AnsweredRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-254, STK-256, STK-257 (owner, 2026-12-15, problem report 6QKG9L): the panels of a question asked once per object. Alice's Tide of
 * Culling (X 4: "For each creature, its controller sacrifices it unless they pay X life") asks about Alice's Ember Sage and Ember Hound, then
 * Bob's Ember Cub, then Alice's Ember Kite (a creature Bob gave her control of), in that order.
 */
class PerObjectPanelsTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private fun id(name: String) = ObjectId.Card(CardId(name), 0)
    private val wave = id("alice.wave")
    private val sage = id("alice.sage")
    private val hound = id("alice.hound")
    private val cub = id("bob.cub")
    private val kite = id("bob.kite")
    private fun card(id: ObjectId.Card, owner: PlayerId, controller: PlayerId, zone: Zone, name: String, time: Long) =
        GameObject(id, owner, controller.takeIf { zone == Zone.Battlefield }, zone, CardDefinition(Layout.Normal, listOf(FaceDefinition(name))), timestamp = time)
    private val item = StackItem(wave, StackItemKind.Spell, alice, wave, null, announced = mapOf("X" to 4), timestamp = 30)
    private val payLife = Cost(listOf(CostPart.PayLife(Value.Announced("X"))))
    private val text = "For each creature, its controller sacrifices it unless they pay X life."
    private fun may(n: Int, player: PlayerId) = Decision.May(DecisionId("wave/0.$n"), player, wave, text, payLife)
    private val group = listOf(listOf(sage), listOf(hound), listOf(cub), listOf(kite))

    /** The board with [pending] open. */
    private fun state(pending: Pending) = GameState.of(
        players = listOf(PlayerState(alice, 20), PlayerState(bob, 20)),
        objects = listOf(card(wave, alice, alice, Zone.Stack, "Tide of Culling", 1), card(sage, alice, alice, Zone.Battlefield, "Ember Sage", 2),
            card(hound, alice, alice, Zone.Battlefield, "Ember Hound", 3), card(cub, bob, bob, Zone.Battlefield, "Ember Cub", 4),
            card(kite, bob, alice, Zone.Battlefield, "Ember Kite", 5)).associateBy { it.id },
        battlefield = listOf(sage, hound, cub, kite), stack = listOf(wave), stackItems = mapOf(wave to item),
        turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice), pending = pending)

    private fun pending(n: Int, about: ObjectId, player: PlayerId, answered: List<AnsweredFor> = emptyList()) =
        Pending(may(n, player), Continuation.Resolving(wave), about = listOf(about), answered = answered, group = group)

    // STK-254: asked about her first creature, Alice's rows are that one (asked now) and her two others to come; Bob's Cub isn't hers
    @Test
    fun theFirstRowIsAskedAndHerLaterOnesWait() {
        val rows = assertEqualsNotNull(PerObjectChooser.of(state(pending(0, sage, alice)), alice, names))
        assertEquals(listOf(listOf(sage) to PerObjectRow.Step.Current, listOf(hound) to PerObjectRow.Step.Later, listOf(kite) to PerObjectRow.Step.Later),
            rows.rows.map { it.about to it.step })
        assertEquals(listOf(sage), rows.current?.about)
        // Bob, not asked now, has no rows
        assertNull(PerObjectChooser.of(state(pending(0, sage, alice)), bob, names))
    }

    // STK-254, HIS-289: at her second creature, the first row says its answer as chosen ("pay 4 life"), the second is asked
    @Test
    fun anAnsweredRowSaysItsAnswer() {
        val answered = listOf(AnsweredFor(listOf(sage), may(0, alice), Answer.YesNo(true)))
        val rows = assertEqualsNotNull(PerObjectChooser.of(state(pending(1, hound, alice, answered)), alice, names))
        assertEquals(listOf(PerObjectRow(listOf(sage), PerObjectRow.Step.Answered("pay 4 life")), PerObjectRow(listOf(hound), PerObjectRow.Step.Current),
            PerObjectRow(listOf(kite), PerObjectRow.Step.Later)), rows.rows)
        val declined = listOf(AnsweredFor(listOf(sage), may(0, alice), Answer.YesNo(false)))
        assertEquals(PerObjectRow.Step.Answered("don't pay"), PerObjectChooser.of(state(pending(1, hound, alice, declined)), alice, names)!!.rows[0].step)
    }

    // STK-259 (owner, 2026-12-15): a question whose objects come in an order chosen as it goes (each copy cast in turn) has only its own
    // object in its group: the card asked now after those answered, nothing "Later"
    @Test
    fun anOrderChosenAsItGoesListsOnlyTheCardAskedNow() {
        val answered = listOf(AnsweredFor(listOf(sage), may(0, alice), Answer.YesNo(true)))
        val alone = pending(1, hound, alice, answered).copy(group = listOf(listOf(hound)))
        val rows = assertEqualsNotNull(PerObjectChooser.of(state(alone), alice, names))
        assertEquals(listOf(listOf(sage), listOf(hound)), rows.rows.map { it.about })
        assertEquals(PerObjectRow.Step.Current, rows.rows.last().step)
        assertEquals(emptyList(), rows.rows.filter { it.step == PerObjectRow.Step.Later })
    }

    // STK-254: Bob asked about his Cub after Alice's two: only his own row, Alice's answers aren't his
    @Test
    fun anotherPlayersAnswersAreNotInTheChoosersRows() {
        val answered = listOf(AnsweredFor(listOf(sage), may(0, alice), Answer.YesNo(true)), AnsweredFor(listOf(hound), may(1, alice), Answer.YesNo(false)))
        val rows = assertEqualsNotNull(PerObjectChooser.of(state(pending(2, cub, bob, answered)), bob, names))
        assertEquals(listOf(PerObjectRow(listOf(cub), PerObjectRow.Step.Current)), rows.rows)
    }

    // STK-257, HIS-289: once all are answered, Bob reads every row as it came out, titled by its choosers in the order they answered; to
    // Alice, "Alice and Bob" read "You and Bob"
    @Test
    fun theRevealSaysEveryAnswerAsItCameOut() {
        val s = state(pending(0, sage, alice))
        val answers = PerObjectAnswers(listOf(
            AnsweredRow(listOf(sage), listOf(sage.card), may(0, alice), Answer.YesNo(true)),
            AnsweredRow(listOf(hound), listOf(hound.card), may(1, alice), Answer.YesNo(false), sacrificed = true),
            AnsweredRow(listOf(cub), listOf(cub.card), may(2, bob), Answer.YesNo(false), sacrificed = true),
            AnsweredRow(listOf(kite), listOf(kite.card), may(3, alice), Answer.YesNo(false))))
        val bobs = PerObjectReveal.of(answers, bob, names, "Tide of Culling", item, s)
        assertEquals("Alice and you chose · Tide of Culling", bobs.title)
        assertEquals(listOf("paid 4 life", "sacrificed", "sacrificed", "didn't pay"), bobs.rows.map { it.words })
        assertEquals("You and Bob chose · Tide of Culling", PerObjectReveal.of(answers, alice, names, "Tide of Culling", item, s).title)
        val one = PerObjectAnswers(answers.rows.take(2))
        assertEquals("Alice chose · Tide of Culling", PerObjectReveal.of(one, bob, names, "Tide of Culling", item, s).title)
    }

    // STK-257, LOB-090 (fault report T2RDKG: "PerObjectReveal: player without a name"): the app log's line of the panel names its players by
    // their account ids, as its other lines do, and reports no placeholder; an answer naming a player likewise
    @Test
    fun theLogsLineOfTheRevealHasNoPlaceholder() {
        val s = state(pending(0, sage, alice))
        val choose = Decision.ChoosePlayer(DecisionId("wave/0.2"), bob, wave, listOf(alice, bob))
        val answers = PerObjectAnswers(listOf(
            AnsweredRow(listOf(sage), listOf(sage.card), may(0, alice), Answer.YesNo(true)),
            AnsweredRow(listOf(cub), listOf(cub.card), choose, Answer.Player(alice))))
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            val line = GameLog("game", bob).reveal(s, org.asyncttwiz.protocol.game.GameDevice.Reveal("event", alice, listOf(sage.card, cub.card),
                wave.card, "Tide of Culling", item = item, answers = answers))
            assertEquals(emptyList(), faults.map { it.key })
            assertTrue("per-object answers panel by [alice, bob]" in line && "paid 4 life" in line, line)
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // STK-257, TBL-193: a secret answer reads "a secret choice" to all but its chooser
    @Test
    fun aSecretAnswerIsShownOnlyToItsChooser() {
        val choose = Decision.ChooseSubtype(DecisionId("wave/0.0"), bob, wave)
        val answers = PerObjectAnswers(listOf(AnsweredRow(listOf(cub), listOf(cub.card), choose, Answer.SubtypeChoice(Subtype("Goblin")), secret = true)))
        val s = state(pending(0, sage, alice))
        assertEquals(listOf("a secret choice"), PerObjectReveal.of(answers, alice, names, null, item, s).rows.map { it.words })
        assertEquals(listOf("Goblin"), PerObjectReveal.of(answers, bob, names, null, item, s).rows.map { it.words })
        assertEquals("Bob chose", PerObjectReveal.of(answers, alice, names, null, item, s).title)
    }

    private fun <T : Any> assertEqualsNotNull(value: T?): T = kotlin.test.assertNotNull(value)
}
