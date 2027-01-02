package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** STK-296, CR 700.3: the piles of a separation into three go out as one answer, though the engine asks for them one after another. */
class PilesFlowTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val names = listOf("Flow Ant", "Flow Bat", "Flow Cat").map { Cards.invent(it, "{G}", "Creature — Insect", "", "1/1") }

    private val caprice = Cards.invent("Flow Caprice", "{0}", "Sorcery", "Starting with you, each player separates all permanents they control into three piles. " +
        "Then each player chooses one of their piles at random and sacrifices those permanents. (Piles can be empty.)")

    /** Alice's [spell], cast without mana, resolves as far as its first question. */
    private fun asked(spell: String, state: GameState = table.state()): SharedFlow {
        val flow = cast(spell, state)
        assertNull(flow.pending)
        var shared = table.flow(flow.sending(null).cast.working)
        while (shared.decision == null) shared = table.flow(shared.pass(shared.priority!!).working)
        return shared
    }
    private fun cast(spell: String, state: GameState): CastFlow =
        CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed))

    // STK-296: Alice's Pile 1 and Pile 2 as one answer, Pile 3 being the rest: next Bob is asked, and sees all three
    @Test
    fun bothQuestionsAreAnsweredAtOnce() {
        val (a, b, c) = table.put(alice, Zone.Battlefield, *names.toTypedArray()).map(table::obj)
        table.put(table.bob, Zone.Battlefield, names[0])
        val spell = table.put(alice, Zone.Hand, caprice).single()
        val run = asked(spell).answer(Answer.Objects(listOf(b)), listOf(Answer.Objects(listOf(a, c))))
        val next = run.pending!!
        assertEquals(PlayerId(table.bob), next.decision.player)
        assertEquals(listOf(listOf(listOf(b), listOf(a, c), emptyList())), next.separating!!.made.map { it.piles })
    }

    // STK-296: everything in Pile 1 leaves nothing to ask for Pile 2: its empty answer isn't given to Bob's question
    @Test
    fun anEmptySecondPileIsLeftOut() {
        val mine = table.put(alice, Zone.Battlefield, *names.toTypedArray()).map(table::obj)
        table.put(table.bob, Zone.Battlefield, names[0])
        val spell = table.put(alice, Zone.Hand, caprice).single()
        val next = asked(spell).answer(Answer.Objects(mine), listOf(Answer.Objects(emptyList()))).pending!!
        assertEquals(PlayerId(table.bob), next.decision.player)
        assertEquals(emptyList(), next.separating!!.now)
        assertEquals(listOf(listOf(mine, emptyList(), emptyList())), next.separating!!.made.map { it.piles })
    }
}
