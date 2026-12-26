@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STK-171 (CR 112.2, 109.5; push review 2026-12-24): a spell another player gained control of is that player's: its caster is stopped at it as
 * at any spell of the other player's, and nobody waits for the one it now belongs to.
 */
class StolenSpellTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val usurp = Cards.invent("Moment Usurped", "{0}", "Instant",
        "Choose target spell, then flip a coin. If you win the flip, gain control of that spell and you may choose new targets for it. If you lose the flip, counter that spell.")
    private val tithe = Cards.invent("Tithe on Loan", "{0}", "Sorcery", "Each opponent loses 2 life and you gain 2 life.")

    private fun card(owner: PlayerId, name: String, zone: Zone, time: Long) = GameObject(ObjectId.Card(CardId("${owner.value}.$time"), 0), owner,
        zone = zone, definition = Cards.definition(name), timestamp = time)

    /** Performs [input] and answers what it asks: the coin won, the first target, no new targets. */
    private fun GameState.play(input: Input) {
        var next = input
        while (true) {
            Engine.perform(this, next, EnginePreferences.of(this)).changes.forEach(::apply)
            val asked = pending?.decision ?: return
            next = Input.Answer(asked.id, when (asked) {
                is Decision.Random -> Answer.CoinFlip(true)
                is Decision.Targets -> Answer.Targets(listOf(asked.options.first()))
                is Decision.May -> Answer.YesNo(false)
                else -> error("Not expected here: $asked")
            })
        }
    }

    /** Bob's turn: his Tithe on Loan on the Stack, Alice's Moment Usurped cast at it and, with [won], resolved: it is hers now. */
    private fun board(won: Boolean): GameState {
        val hers = card(alice, usurp, Zone.Hand, 1)
        val his = card(bob, tithe, Zone.Hand, 2)
        val libraries = listOf(card(alice, "Island", Zone.Library, 3), card(bob, "Island", Zone.Library, 4))
        val state = GameState.of(
            players = listOf(PlayerState(alice, 20, hand = listOf(hers.id), library = listOf(libraries[0].id)),
                PlayerState(bob, 20, hand = listOf(his.id), library = listOf(libraries[1].id))),
            objects = (libraries + hers + his).associateBy { it.id }, turn = TurnState(3, bob, TurnStep.PrecombatMain), priority = PriorityState(bob))
        state.play(Input.Cast(bob, his.id))
        if (!won) return state
        state.play(Input.PassPriority(bob))
        state.play(Input.Cast(alice, hers.id))
        state.play(Input.PassPriority(alice))
        state.play(Input.PassPriority(bob))
        return state
    }

    // STK-171, HIS-095, CR 112.2: Bob's own spell stops Alice in Normal and not him; once she controls it, it stops him and not her
    @Test
    fun aStolenSpellStopsItsCasterAndNotItsNewController() {
        val before = board(won = false)
        assertEquals(bob, StackControl.of(before, before.stack.single()))
        assertTrue(Stops.pause(before, alice))
        assertFalse(Stops.pause(before, bob))

        val state = board(won = true)
        val spell = state.stack.single()
        assertEquals(bob, state.stackItems[spell]?.controller, "he put it on the Stack")
        assertEquals(alice, StackControl.of(state, spell), "she controls it now")
        assertEquals(bob, state.priority.holder, "CR 117.3b: the active player gets priority")
        assertFalse(Stops.passes(ResponseMode.Normal, state, bob) { false }, "his Normal waits for him at her spell")
        assertTrue(NextStop.stopsAt(state, Input.PassPriority(bob), bob, ResponseMode.Normal), "and so does his playback")
        assertTrue(Stops.passes(ResponseMode.Normal, state, alice) { false }, "her Normal passes over her own")
        assertFalse(NextStop.stopsAt(state, Input.PassPriority(alice), alice, ResponseMode.Normal))
    }
}
