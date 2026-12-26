package org.asyncttwiz.protocol.game

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ZON-144 (problem report PPNPF6, Frost Augur): a look at cards of a library opens a panel for its looker when nothing they are asked shows
 * those cards, and never one for anybody else. Bob casts free invented sorceries.
 */
class LibraryLookTest {
    private val augur = Cards.invent("Look01 Augur", "{0}", "Sorcery",
        "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand.")
    private val spy = Cards.invent("Look01 Spy", "{0}", "Sorcery", "Look at the top card of target player's library.")
    private val scry = Cards.invent("Look01 Scrying", "{0}", "Sorcery", "Scry 1.")
    private val dig = Cards.invent("Look01 Dig", "{0}", "Sorcery",
        "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.")
    private val wolf = Cards.invent("Gray Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")

    /** Bob's hand holds [spell]s, his library only [below]; both live, Bob in his main phase. */
    private fun live(spell: String, below: String): DeviceSim {
        for (seed in 1L..200L) {
            val sim = DeviceSim(EngineGames(seed, List(40) { "Forest" } to (List(20) { spell } + List(20) { below })))
            sim.start(sim.bob)
            sim.keepWhileAway(sim.bob)
            sim.device(sim.alice).play()
            sim.settle()
            val state = sim.device(sim.bob).model.engine
            fun name(id: ObjectId) = state.obj(id)?.definition?.faces?.first()?.name
            val me = state.player(sim.bob)
            if (me.hand.any { name(it) == spell } && name(me.library.first()) == below) return sim
        }
        error("no deal with $spell in hand and $below on top")
    }

    private fun DeviceSim.bobCasts(spell: String) {
        val bobs = device(bob)
        val card = bobs.model.engine.player(bob).hand.first { bobs.model.engine.obj(it)?.definition?.faces?.first()?.name == spell }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, card), follow = { m: GameModel ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == bob }
                ?.let { Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(alice)))) }
        }))
        settle()
    }

    // ZON-144: a land on top: nothing is asked, so Bob's panel shows it, with what made him look; Alice's device opens nothing
    @Test
    fun aCardNothingIsAskedAboutOpensThePanel() {
        val sim = live(augur, "Forest")
        sim.bobCasts(augur)
        val bobs = sim.device(sim.bob)
        assertNull(bobs.model.engine.pending)
        val look = assertNotNull(bobs.reveal, "Bob's panel: ${bobs.recentRecord(10)}")
        assertEquals(GameDevice.Look(sim.bob, Zone.Library, top = true), look.looked)
        assertEquals(listOf((bobs.model.engine.player(sim.bob).library.first() as ObjectId.Card).card), look.cards)
        assertNotNull(look.item, "the Augur's text under the title")
        assertNull(sim.device(sim.alice).reveal, "nothing of it for Alice")
        assertTrue(bobs.dismissReveal())
        assertTrue(bobs.openReveals.isEmpty())
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // ZON-144, STK-030, HIS-155: a creature card on top: the "you may" shows it, so no panel, neither while it waits nor after either answer
    // (a yes reveals the card Bob has just seen: only Alice's device shows it)
    @Test
    fun aCardTheYouMayIsAboutOpensNone() {
        for (yes in listOf(true, false)) {
            val sim = live(augur, wolf)
            sim.bobCasts(augur)
            val bobs = sim.device(sim.bob)
            val d = assertIs<Decision.May>(bobs.model.engine.pending?.decision)
            assertTrue(bobs.openReveals.isEmpty(), "while asked: ${bobs.openReveals}")
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.YesNo(yes))))
            sim.settle()
            assertTrue(bobs.openReveals.isEmpty(), "after $yes: ${bobs.openReveals}")
            assertEquals(if (yes) 1 else 0, sim.device(sim.alice).openReveals.size, "Alice sees the reveal alone, never the look")
            assertTrue(sim.device(sim.alice).openReveals.none { it.looked != null })
        }
    }

    // ZON-144: a look at the other player's library names whose it is and stays the looker's: the library's owner sees nothing
    @Test
    fun aLookAtAnotherPlayersLibraryIsTheLookersAlone() {
        val sim = live(spy, "Forest")
        sim.bobCasts(spy)
        val look = assertNotNull(sim.device(sim.bob).reveal)
        assertEquals(sim.alice, look.looked?.owner)
        assertNull(sim.device(sim.alice).reveal, "Alice isn't shown which card he saw")
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // ZON-144, STK-225: a scry's or a dig's own choice shows the cards: no panel beside it
    @Test
    fun cardsAChoiceShowsOpenNone() {
        for (spell in listOf(scry, dig)) {
            val sim = live(spell, "Forest")
            sim.bobCasts(spell)
            val bobs = sim.device(sim.bob)
            assertTrue(bobs.openReveals.none { it.looked != null }, "$spell: ${bobs.openReveals}")
        }
    }
}
