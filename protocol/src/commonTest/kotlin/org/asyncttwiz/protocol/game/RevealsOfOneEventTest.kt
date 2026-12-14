package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HIS-110, HIS-233 (problem report E9UCDK, 2026-12-03): one event can open several reveal panels (Etali exiling from every
 * library: one panel per library). Each is closed by its own dismissal: dismissing the first leaves the second open and
 * playback held, the second frees it. STK-244 (owner, 2026-12-06): a choice from among the cards exiled ("You may cast any number of spells
 * from among the nonland cards exiled this way") is one panel instead, the choice's (RevealChoicesTest), so the spell here exiles from
 * every library with no choice among the cards.
 */
class RevealsOfOneEventTest {
    private val sweep = Cards.invent("Rift Gamble", "{0}", "Sorcery", "Each player exiles the top card of their library. Until end of turn, " +
        "you may play the card you own exiled this way and each other card exiled this way with lesser mana value than it without paying their mana costs.")
    private val bear = Cards.invent("Rift Bear", "{0}", "Creature — Bear", "", "2/2")

    /** Bob's deck of Islands and Rift Sweeps, Alice's of Forests and Rift Bears, the game's assume reveal settings the default ones
     * (LOB-152: the other player's library doesn't hold an assumption back); Bob starts and keeps, Alice is away. */
    private fun sim() = DeviceSim(EngineGames(3, (List(20) { "Forest" } + List(20) { bear }) to (List(20) { "Island" } + List(20) { sweep }))).apply {
        reveals = org.asyncttwiz.protocol.AssumeReveals()
        start(bob)
        keepWhileAway(bob)
    }

    /** Bob casts a Rift Sweep and casts nothing it exiled. */
    private fun DeviceSim.bobCastsSweep() {
        val bob = bob
        val model = device(bob).model
        val card = model.engine.player(bob).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == sweep }
        val cast = device(bob).act(Input.Cast(bob, card)) { m ->
            val d = m.engine.pending?.decision
            when {
                d == null || d is Decision.Random || d.player != bob -> null
                d is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(emptyList()))
                else -> Engine.options(m.engine, bob, EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().first()
            }
        }
        assertIs<GameDevice.Acted.Sent>(cast)
    }

    /** Bob's choice of the spells to cast from among the cards exiled, when it waits: none. */
    private fun DeviceSim.bobCastsNone() {
        val d = device(bob).model.engine.pending?.decision as? Decision.ChooseObjects ?: return
        assertIs<GameDevice.Acted.Sent>(device(bob).act(Input.Answer(d.id, Answer.Objects(emptyList()))))
    }

    // HIS-110, HIS-233 (E9UCDK): live, Alice's own pass resolves Bob's Sweep and opens two panels of the one event, one per library,
    // indexed 0 and 1; while Bob plays on, dismissing the first leaves the second open and her view held at the event; dismissing it
    // lets playback go on
    @Test
    fun eachPanelOfAnEventClosesByItsOwnDismissal() {
        val sim = sim()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        alices.play()
        sim.settle()
        sim.bobCastsSweep()
        sim.settle()
        sim.bobCastsNone()
        sim.settle()
        val panels = alices.openReveals
        assertEquals(2, panels.size, "one panel per library: $panels")
        val event = panels.first().event
        assertTrue(panels.all { it.event == event }, "both of one event")
        assertEquals(listOf(0, 1), panels.map { it.index })
        assertEquals(setOf(sim.alice, sim.bob), panels.map { assertNotNull(it.exiled).owner }.toSet())
        assertEquals(2, panels.map { it.key }.toSet().size, "told apart by their keys")
        while (bobs.reveal != null) bobs.reveal!!.let { assertTrue(bobs.dismissReveal(it.event, it.index)) }
        bobs.endTurn(sim.now)
        sim.settle()
        val at = alices.session.localHead
        assertTrue(sim.server.line().last().id != at, "the game went on")
        assertTrue(alices.dismissReveal(event, 0))
        assertEquals(listOf(panels[1]), alices.openReveals, "the second still open")
        sim.settle()
        assertEquals(at, alices.session.localHead, "her view still held by the second")
        assertFalse(alices.dismissReveal(event, 0), "the first is gone already")
        assertTrue(alices.dismissReveal(event, 1))
        assertNull(alices.reveal)
        sim.settle()
        assertTrue(sim.server.line().indexOfFirst { it.id == alices.session.localHead } > sim.server.line().indexOfFirst { it.id == at },
            "playback went on past the panels")
    }

    // HIS-110, HIS-233, SYS-077 (E9UCDK): live, Alice's own pass resolves Bob's Sweep and opens both panels on her pending event; his
    // assumption of that pass takes its place: both panels stay open, now of his event, with their indexes, each closed by its own
    @Test
    fun panelsKeepTheirPlacesWhenTheOtherPlayersSameEventTakesTheirEventsPlace() {
        val sim = sim()
        sim.device(sim.alice).play()
        sim.settle()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        sim.bobCastsSweep()
        sim.flush(sim.bob)
        sim.deliver(sim.alice, 1)
        alices.playToStop()
        alices.advance(sim.now)
        val mine = assertNotNull(alices.session.pending.singleOrNull(), "her own pass on its way")
        assertEquals(listOf(0, 1), alices.openReveals.map { it.index }, "both panels on her own pass")
        assertTrue(alices.openReveals.all { it.event == mine.id })
        bobs.advance(sim.now)
        sim.flush(sim.bob)
        val assumption = sim.server.line().last()
        assertNotNull(assumption.assumed, "Bob assumed her pass")
        sim.deliver(sim.alice)
        assertEquals(assumption.id, alices.adoptedAs(mine.id), "his event took her event's place")
        assertEquals(listOf(assumption.id to 0, assumption.id to 1), alices.openReveals.map { it.event to it.index })
        assertTrue(alices.dismissReveal(mine.id, 0), "dismissed by her own event's id")
        assertEquals(listOf(1), alices.openReveals.map { it.index })
        assertTrue(alices.dismissReveal(assumption.id, 1))
        assertNull(alices.reveal)
    }
}
