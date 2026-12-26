package org.asyncttwiz.automatum

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameState
import org.asyncttwiz.protocol.game.EnginePreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * STK-283, STK-284 (owner, 2026-12-24): a cost that may be paid by removing a loyalty counter instead, paid through the cast panel's flow ([CastFlow]) by a
 * player on Quick ([CastFlow.quick]) and by one on Normal or Control. Alice's Galley has crew 3 and "You may remove a loyalty counter from a
 * planeswalker you control rather than pay" that; nobody crews it unless a test says so.
 */
class LoyaltyCounterCostTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val warden = Cards.invent("Test Hearth Warden", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
    private val seer = Cards.invent("Test Storm Seer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3")
    private val ox = Cards.invent("Test Harbor Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val galley = table.put(alice, Zone.Battlefield, Cards.invent("Test Oathbound Galley", "{2}", "Legendary Artifact — Vehicle", "Crew 3\n" +
        "You may remove a loyalty counter from a planeswalker you control rather than pay Test Oathbound Galley's crew cost.", "4/4")).single()

    /** [name] on Alice's battlefield with three loyalty counters; its card id. */
    private fun planeswalker(name: String): String = table.put(alice, Zone.Battlefield, name).single().also { card ->
        table.update(card) { it.copy(counters = listOf(CounterEntry(CounterKind.Loyalty, 3, 1))) }
    }

    private fun GameState.loyalty(card: String): Int = assertNotNull(obj(table.obj(card))).counters(CounterKind.Loyalty)

    /** Alice crews the Galley on [state], [quick] or not. */
    private fun crew(quick: Boolean, state: GameState = table.state()): CastFlow =
        CastFlow.start(table.source(state), alice, assertNotNull(table.plays(state).of(galley).single().input), CastFlow.Seeds(table::seed), quick = quick)

    // STK-283, SYS-063: on Quick the counter is taken without a question when it is the only way: the activation is complete, no step of it shown
    @Test fun quickTakesTheCounterItself() {
        val warden = planeswalker(warden)
        val flow = crew(quick = true)
        assertNull(flow.pending)
        assertEquals(emptyList(), flow.steps)
        assertEquals(listOf(COUNTER), flow.taken)
        assertEquals(2, flow.state.loyalty(warden))
        assertEquals(1, flow.state.stack.size, "the crew ability is on the Stack")
    }

    // STK-283, STK-284, STK-172, CR 602.2b, 118.3: Normal and Control ask, naming the way that can't be paid now, which is refused; nothing is paid before
    // the answer
    @Test fun normalAndControlAsk() {
        val warden = planeswalker(warden)
        val flow = crew(quick = false)
        val asked = assertIs<Decision.ChooseOption>(flow.pending)
        assertEquals(listOf(CREATURES, COUNTER), asked.options)
        assertEquals(listOf(CREATURES), asked.unpayable)
        assertEquals(listOf<Answer>(Answer.Option(COUNTER)), flow.listedAnswers())
        assertEquals(3, flow.state.loyalty(warden))
        assertEquals(0, flow.state.stack.size)
        assertFailsWith<IllegalArgumentException> { flow.answer(Answer.Option(CREATURES)) }
        val paid = flow.answer(Answer.Option(COUNTER))
        assertNull(paid.pending)
        assertEquals(emptyList(), paid.taken)
        assertEquals(2, paid.state.loyalty(warden))
    }

    // STK-284: on Quick too, which of several planeswalkers gives the counter is hers to say; that answer opened again asks only that again
    @Test fun quickStillAsksWhichPlaneswalker() {
        val warden = planeswalker(warden)
        val seer = planeswalker(seer)
        val flow = crew(quick = true)
        assertEquals(setOf(table.obj(warden), table.obj(seer)), assertIs<Decision.ChooseObjects>(flow.pending).options.toSet())
        assertEquals(emptyList(), flow.steps)
        val paid = flow.answer(Answer.Objects(listOf(table.obj(seer))))
        assertNull(paid.pending)
        assertEquals(listOf(3, 2), listOf(warden, seer).map { paid.state.loyalty(it) })
        assertIs<Decision.ChooseObjects>(paid.back(0).pending)
    }

    // STK-283: where creatures can crew it as well, Quick asks how as Normal does, no way named as one that can't be paid; without a planeswalker
    // neither asks for a way
    @Test fun aCostWithTwoWaysIsAskedAboutInEveryMode() {
        table.put(alice, Zone.Battlefield, ox)
        for (quick in listOf(true, false)) assertIs<Decision.ChooseObjects>(crew(quick).pending, "only creatures can crew it, quick $quick")
        planeswalker(warden)
        for (quick in listOf(true, false))
            assertEquals(emptyList(), assertIs<Decision.ChooseOption>(crew(quick).pending, "two ways, quick $quick").unpayable)
    }

    // STK-283: the same inputs go out whether Quick or Alice answered, and the other player's device, which knows only those, comes to the same game
    @Test fun bothDevicesPlayTheSameActivation() {
        planeswalker(warden)
        val which = Answer.Objects(listOf(table.obj(planeswalker(seer))))
        val state = table.state()
        val quick = crew(quick = true, state = state).answer(which)
        val asked = crew(quick = false, state = state).answer(Answer.Option(COUNTER)).answer(which)
        assertEquals(quick.call.inputs.toList(), asked.call.inputs.toList())
        for (flow in listOf(quick, asked)) {
            val other = state.deepCopy()
            for (input in flow.sending(null).cast.inputs) Engine.perform(other, input, EnginePreferences.of(other)).changes.forEach(other::apply)
            assertEquals(flow.state, other)
        }
    }

    // STK-283, D32: worked out again on a board that changed under it, a flow keeps the mode it began in: with the Ox tapped only the counter is
    // left, which Quick then takes and Normal asks about
    @Test fun aFlowKeepsItsModeOnAnotherBoard() {
        val (ox) = table.put(alice, Zone.Battlefield, ox)
        planeswalker(warden)
        val quick = crew(quick = true)
        val asked = crew(quick = false)
        table.update(ox) { it.copy(tapped = true) }
        val source = table.source(table.state())
        assertEquals(listOf(COUNTER), quick.on(source).taken)
        assertNull(quick.on(source).pending)
        assertEquals(listOf(CREATURES), assertIs<Decision.ChooseOption>(asked.on(source).pending).unpayable)
    }

    private companion object {
        const val CREATURES = "Tap any number of other untapped creatures you control with total power 3 or more"
        const val COUNTER = "Remove a loyalty counter from a planeswalker you control"
    }
}
