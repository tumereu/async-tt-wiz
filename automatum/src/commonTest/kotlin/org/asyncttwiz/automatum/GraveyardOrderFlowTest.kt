@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.setup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * STK-289 (owner, 2026-12-27), CR 404.3: cards that go to a graveyard from a choice of two areas (surveil, a discard) are put in order with the choice:
 * the order goes out with it, as an answer of its own that everyone may read, and nothing more is asked.
 */
class GraveyardOrderFlowTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val names = listOf("Flow Ant", "Flow Bat", "Flow Cat").map { Cards.invent(it, "{G}", "Creature — Insect", "", "1/1") }

    private fun state(arranges: Boolean = true): GameState = table.state().also { it.setup.arrangesGraveyards = arranges }
    private fun GameState.pile() = player(PlayerId(alice)).graveyard.reversed().map { obj(it)!!.definition!!.faces.first().name }

    /** Alice's [spell], cast without mana, resolves as far as its first question. */
    private fun asked(spell: String, state: GameState): SharedFlow {
        val flow = cast(spell, state)
        assertNull(flow.pending)
        var shared = table.flow(flow.sending(null).cast.working)
        while (shared.decision == null) shared = table.flow(shared.pass(shared.priority!!).working)
        return shared
    }
    private fun cast(spell: String, state: GameState): CastFlow =
        CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed))

    // STK-289, CR 701.25a
    @Test
    fun aSurveilsOrdersGoOutWithIt() {
        val cards = table.put(alice, Zone.Library, *names.toTypedArray(), names[0])
        val spell = table.put(alice, Zone.Hand, Cards.invent("Flow Survey", "{0}", "Sorcery", "Surveil 4.")).single()
        val shared = asked(spell, state())
        val (a, b, c, d) = cards.map(table::obj)
        val run = shared.answer(Answer.Objects(listOf(b, a)), listOf(Answer.Objects(listOf(d, c)), Answer.Objects(listOf(b, a))))
        assertNull(run.pending)
        assertEquals(listOf("Flow Survey", "Flow Bat", "Flow Ant"), run.working.pile())
        assertEquals(listOf(d.card, c.card), run.working.player(PlayerId(alice)).library.map { (it as arcanum.engine.state.ObjectId.Card).card })
    }

    // STK-289, CR 701.9
    @Test
    fun aDiscardsOrderGoesOutWithIt() {
        val cards = table.put(alice, Zone.Hand, *names.toTypedArray()).map(table::obj)
        val spell = table.put(alice, Zone.Hand, Cards.invent("Flow Emptying", "{0}", "Sorcery", "Discard two cards.")).single()
        val run = asked(spell, state()).answer(Answer.Objects(listOf(cards[2], cards[0])), listOf(Answer.Objects(listOf(cards[2], cards[0]))))
        assertNull(run.pending)
        assertEquals(listOf("Flow Emptying", "Flow Cat", "Flow Ant"), run.working.pile())
    }

    // STK-289, CR 614.6: a card a replacement sends elsewhere is left out of the order sent
    @Test
    fun aCardThatGoesElsewhereIsLeftOutOfTheOrder() {
        table.put(alice, Zone.Battlefield, Cards.invent("Flow Void", "{2}", "Artifact", "If a creature card would be put into your graveyard from anywhere, exile it instead."))
        val cards = (table.put(alice, Zone.Hand, "Island", "Forest") + table.put(alice, Zone.Hand, names[0], names[1])).map(table::obj)
        val spell = table.put(alice, Zone.Hand, Cards.invent("Flow Purge", "{0}", "Sorcery", "Discard three cards.")).single()
        val chosen = listOf(cards[1], cards[2], cards[0])
        val run = asked(spell, state()).answer(Answer.Objects(chosen), listOf(Answer.Objects(chosen)))
        assertNull(run.pending)
        assertEquals(listOf("Flow Purge", "Forest", "Island"), run.working.pile())
    }

    // STK-289, CR 601.2h: a cost's discard is ordered as it was chosen; the cast sends that order as an answer. All of a hand, which nobody chose from, is asked
    @Test
    fun aCostsDiscardIsOrderedAsItWasChosen() {
        val cards = table.put(alice, Zone.Hand, *names.toTypedArray()).map(table::obj)
        table.put(alice, Zone.Library, "Island")
        val tithe = Cards.invent("Flow Tithe", "{0}", "Sorcery", "As an additional cost to cast this spell, discard two cards.\nDraw a card.")
        val spell = table.put(alice, Zone.Hand, tithe).single()
        val flow = cast(spell, state())
        assertEquals("Discard", assertIs<Decision.ChooseObjects>(flow.pending).text)
        val paid = flow.answer(Answer.Objects(listOf(cards[1], cards[0])))
        assertNull(paid.pending)
        assertEquals(1, paid.steps.size)
        assertEquals(listOf("Flow Bat", "Flow Ant"), paid.state.pile())
        assertEquals(listOf("Flow Bat", "Flow Ant"), paid.sending(null).cast.working.pile())
        // A game that asks nobody takes the same answer
        assertNull(cast(spell, state(arranges = false)).answer(Answer.Objects(listOf(cards[1], cards[0]))).pending)
    }

    @Test
    fun aWholeHandDiscardedForACostIsAsked() {
        table.put(alice, Zone.Hand, names[0], names[1])
        val spell = table.put(alice, Zone.Hand, Cards.invent("Flow Levy", "{0}", "Sorcery", "As an additional cost to cast this spell, discard two cards.\nDraw a card.")).single()
        val open = assertIs<Decision.ChooseObjects>(cast(spell, state()).pending)
        assertEquals(Decision.ChooseObjects.ORDER_INTO_GRAVEYARD, open.text)
    }
}
