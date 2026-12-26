package org.asyncttwiz.protocol.game

import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** STK-292 (owner, 2026-12-25), CR 701.23e, 401.4: Bob keeps five cards of his library and graveyard on top of his library; what Alice's device shows her. */
class SearchBothZonesTest {
    private val winnowing = Cards.invent("Ember Winnowing", "{0}", "Sorcery", "Search your library and graveyard for five cards and exile the rest. " +
        "Put the chosen cards on top of your library in any order. You lose half your life, rounded up.")
    private val slide = Cards.invent("Ember Mudslide", "{0}", "Sorcery", "You mill four cards.")

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)!!.definition.faces.first().name

    // HIS-233, HIS-155, HIS-114, HIS-062: Alice sees the cards exiled from his library and, by name, those that left his graveyard; no panel of hers has
    // a card of his library he kept, and his own exile opens none for him between his pick and the order
    @Test
    fun theOtherPlayerNeverSeesTheKeptLibraryCards() {
        val sim = (1L..50L).firstNotNullOf { seed ->
            DeviceSim(EngineGames(seed, List(40) { "Forest" } to List(10) { winnowing } + List(10) { slide } + List(10) { "Forest" } + List(10) { "Island" }))
                .also { it.start(it.bob) }
                .takeIf { s -> s.server.state().let { m -> m.engine.player(s.bob).hand.map { name(m, it) }.containsAll(listOf(winnowing, slide)) } }
        }
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        val panels = mutableListOf<GameDevice.Reveal>()
        fun alicesPanels() {
            val alice = sim.device(sim.alice)
            repeat(10) { alice.reveal?.let { panels += it; alice.dismissReveal(); sim.settle() } }
        }
        val bob = sim.device(sim.bob)
        for (spell in listOf(slide, winnowing)) {
            assertIs<GameDevice.Acted.Sent>(bob.act(Input.Cast(sim.bob, bob.model.engine.player(sim.bob).hand.first { name(bob.model, it) == spell })))
            sim.settle()
            alicesPanels()
        }
        panels.clear()
        val search = assertIs<Decision.ChooseObjects>(bob.model.engine.pending?.decision)
        val library = bob.model.engine.player(sim.bob).library.toList()
        val graveyard = bob.model.engine.player(sim.bob).graveyard.toList()
        assertEquals(library.size + graveyard.size, search.options.size)
        val graves = graveyard.take(2)
        val picked = listOf(library[3], graves[1], library[7], graves[0], library[11])
        assertIs<GameDevice.Acted.Sent>(bob.act(Input.Answer(search.id, Answer.Objects(picked))))
        sim.settle()
        assertNull(bob.reveal, "he saw the cards in his own choice")
        alicesPanels()
        val order = assertIs<Decision.ChooseObjects>(bob.model.engine.pending?.decision)
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, order.text)
        assertIs<GameDevice.Acted.Sent>(bob.act(Input.Answer(order.id, Answer.Objects(picked.reversed()))))
        sim.settle()
        assertNull(bob.reveal)
        alicesPanels()
        fun cards(ids: List<ObjectId>) = ids.map { (it as ObjectId.Card).card }
        val alice = sim.device(sim.alice).model.engine
        assertEquals(cards(picked.reversed()), cards(alice.player(sim.bob).library))
        assertNotNull(panels.singleOrNull { it.exiled != null }, "what was exiled of his library").let { assertEquals(library.size - 3, it.cards.size) }
        assertEquals(cards(graves).toSet(), assertNotNull(panels.singleOrNull { it.left != null }, "what left his graveyard").cards.toSet())
        val kept = cards(picked).toSet() - cards(graves).toSet()
        assertTrue(panels.all { p -> p.cards.none { it in kept } }, "a kept library card in a panel of hers")
        assertTrue(Host.visible(alice, sim.alice).none { it in alice.player(sim.bob).library })
        assertEquals(emptyList(), sim.leaks)
    }

    /** Bob at his Ember Winnowing's question, both devices live; his hand and library as they were before he cast it. */
    private fun atTheSearch(): Pair<DeviceSim, GameModel> {
        val sim = (1L..50L).firstNotNullOf { seed ->
            DeviceSim(EngineGames(seed, List(40) { "Forest" } to List(10) { winnowing } + List(20) { "Forest" } + List(10) { "Island" })).also { it.start(it.bob) }
                .takeIf { s -> s.server.state().let { m -> m.engine.player(s.bob).hand.any { name(m, it) == winnowing } } }
        }
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        val bob = sim.device(sim.bob)
        val before = bob.model.copy()
        assertIs<GameDevice.Acted.Sent>(bob.act(Input.Cast(sim.bob, bob.model.engine.player(sim.bob).hand.first { name(bob.model, it) == winnowing })))
        sim.settle()
        assertIs<Decision.ChooseObjects>(bob.model.engine.pending?.decision)
        return sim to before
    }

    /** Bob's Undo, Alice agreeing if it needs her: where the game then stands. */
    private fun DeviceSim.undoes() {
        val bobs = device(bob)
        when (val undo = bobs.undo()) {
            is GameDevice.Undo.Free -> {}
            is GameDevice.Undo.Request -> { bobs.requestUndo(undo.target); settle(); device(alice).answerRequest(true) }
            else -> error("$undo")
        }
        settle()
    }

    // HIS-084, HIS-086 (CR 701.23, 401.4): Undo in the middle of it, and after it all, goes back one answer of his at a time: the order open again with
    // the rest still exiled, the search open again with every card back in the zone and place it lay in, then before the cast; on both devices
    @Test
    fun undoMidwayPutsBothZonesBack() {
        for (answers in 0..2) {
            val (sim, before) = atTheSearch()
            val bobs = sim.device(sim.bob)
            val points = mutableListOf(before)
            repeat(answers) {
                points += bobs.model.copy()
                val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision)
                assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.Objects(d.options.take(5).reversed()))))
                sim.settle()
            }
            assertEquals(if (answers == 2) 10 else 20, bobs.model.engine.player(sim.bob).life)
            assertEquals(answers == 2, bobs.model.engine.pending == null)
            for ((left, was) in points.withIndex().reversed()) {
                sim.undoes()
                for (p in listOf(sim.alice, sim.bob)) {
                    val now = sim.device(p).model.engine
                    val at = "$answers answers, back to $left, ${p.value}"
                    assertEquals(was.engine.pending?.decision, now.pending?.decision, at)
                    assertEquals(was.engine.player(sim.bob), now.player(sim.bob), at)
                    assertEquals(was.engine.exile.toList(), now.exile.toList(), at)
                }
            }
            assertEquals(emptyList(), sim.leaks)
            // Before the cast again: it can be cast anew
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, bobs.model.engine.player(sim.bob).hand.first { name(bobs.model, it) == winnowing })))
            sim.settle()
            assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision)
        }
    }
}
