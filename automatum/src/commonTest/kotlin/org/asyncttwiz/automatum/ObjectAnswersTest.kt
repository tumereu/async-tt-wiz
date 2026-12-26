@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.Pending
import arcanum.engine.decision.Answer
import arcanum.engine.decision.AnsweredFor
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.CardId
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HIS-289 (problem report 6QKG9L): the per-object questions of a "for each" step, each with its object and answer, for a host. */
class ObjectAnswersTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val wave = ObjectId.Card(CardId("wave"), 0)
    private val cub = ObjectId.Card(CardId("cub"), 0)
    private val sage = ObjectId.Card(CardId("sage"), 0)
    private val item = StackItem(wave, StackItemKind.Spell, alice, wave, null, announced = mapOf("X" to 4), timestamp = 1)
    private val payLife = Cost(listOf(CostPart.PayLife(Value.Announced("X"))))
    private fun may(n: Int, player: PlayerId) = Decision.May(DecisionId("wave/0.$n"), player, wave, "unless they pay X life", payLife)
    private val first = Pending(may(0, bob), Continuation.Resolving(wave), about = listOf(cub))
    private val second = Pending(may(1, alice), Continuation.Resolving(wave), about = listOf(sage),
        answered = listOf(AnsweredFor(listOf(cub), may(0, bob), Answer.YesNo(true))))
    private fun state(pending: Pending?) = GameState.of(listOf(PlayerState(alice, 20), PlayerState(bob, 20)), stack = listOf(wave),
        stackItems = mapOf(wave to item), turn = TurnState(1, alice, TurnStep.PrecombatMain), pending = pending)

    // HIS-289: the open question with the answers its step was given for the objects before it
    @Test fun theOpenQuestionWithTheEarlierAnswers() {
        assertEquals(listOf(ObjectAnswers.Entry(listOf(cub), may(0, bob), null)), ObjectAnswers.open(state(first)))
        assertEquals(listOf(ObjectAnswers.Entry(listOf(cub), may(0, bob), Answer.YesNo(true)), ObjectAnswers.Entry(listOf(sage), may(1, alice), null)),
            ObjectAnswers.open(state(second)))
        assertEquals(emptyList(), ObjectAnswers.open(state(Pending(may(0, bob), Continuation.StateBased()))), "no per-object question")
    }

    // HIS-289: once answered, every object's answer; whether the step still asks after it
    @Test fun everyObjectsAnswerOnceAnswered() {
        assertEquals(listOf(ObjectAnswers.Entry(listOf(cub), may(0, bob), Answer.YesNo(true)), ObjectAnswers.Entry(listOf(sage), may(1, alice), Answer.YesNo(false))),
            ObjectAnswers.answered(second, Answer.YesNo(false)))
        assertTrue(ObjectAnswers.sameStep(first, second))
        assertFalse(ObjectAnswers.sameStep(second, null))
        assertFalse(ObjectAnswers.sameStep(first, Pending(may(5, bob), Continuation.StateBased())))
    }

    // HIS-288: a cost's amount as the spell announced it
    @Test fun theCostAsAnnounced() {
        assertEquals("4 life", ObjectAnswers.costWords(payLife, ObjectAnswers.item(second, state(second))))
        assertEquals("life", ObjectAnswers.costWords(payLife, null))
        assertEquals("2 life and {1}", ObjectAnswers.costWords(Cost(listOf(CostPart.PayLife(Value.Fixed(2)), CostPart.Mana(arcanum.api.ManaCost.parse("{1}")!!))), null))
    }

    // HIS-288: "sacrifice it unless you pay its mana cost reduced by {2}" (CR 118.7)
    @Test fun theManaCostOfAnObject() {
        val it = arcanum.api.Objects.Bound("put")
        assertEquals("its mana cost", ObjectAnswers.costWords(Cost(listOf(CostPart.ManaCostOf(it))), null))
        assertEquals("its mana cost reduced by {2}", ObjectAnswers.costWords(Cost(listOf(CostPart.ManaCostOf(it, arcanum.api.ManaCost.parse("{2}")))), null))
    }
}
