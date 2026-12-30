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
 * ZON-145 (Smoke Teller's "Look at target face-down creature.", CR 701.20e, 708.5): a look at a face-down creature opens a panel for its looker,
 * and never one for anybody else, its controller neither. Bob manifests a card, gives it to Alice and looks at it.
 */
class FaceDownLookTest {
    private val manifest = Cards.invent("Look02 Summons", "{0}", "Sorcery", "Manifest the top card of your library.")
    private val gift = Cards.invent("Look02 Gift", "{0}", "Sorcery", "Target opponent gains control of target creature you control.")
    private val peek = Cards.invent("Look02 Peek", "{0}", "Sorcery", "Look at target face-down creature.")

    /** Bob's hand holds each spell; both live, Bob in his main phase. */
    private fun live(): DeviceSim {
        for (seed in 1L..200L) {
            val sim = DeviceSim(EngineGames(seed, List(40) { "Forest" } to (List(14) { manifest } + List(13) { gift } + List(13) { peek })))
            sim.start(sim.bob)
            sim.keepWhileAway(sim.bob)
            sim.device(sim.alice).play()
            sim.settle()
            val state = sim.device(sim.bob).model.engine
            val hand = state.player(sim.bob).hand.map { state.obj(it)!!.definition.faces.first().name }
            if (hand.containsAll(listOf(manifest, gift, peek))) return sim
        }
        error("no deal with all three in hand")
    }

    private fun DeviceSim.bobCasts(spell: String) {
        val bobs = device(bob)
        val card = bobs.model.engine.player(bob).hand.first { bobs.model.engine.obj(it)?.definition?.faces?.first()?.name == spell }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, card), follow = { m: GameModel ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == bob }?.let { d ->
                Input.Answer(d.id, Answer.Targets(listOf(d.options.first())))
            }
        }))
        settle()
    }

    private fun DeviceSim.faceDown(): ObjectId.Card = device(bob).model.engine.let { s -> s.battlefield.single { s.obj(it)!!.faceDown } } as ObjectId.Card

    // ZON-145: Alice's face-down creature: Bob's panel shows it, with whose it is and what made him look; Alice's device opens nothing
    @Test
    fun aLookAtAFaceDownCreatureOpensItsLookersPanelAlone() {
        val sim = live()
        sim.bobCasts(manifest)
        sim.bobCasts(gift)
        val creature = sim.faceDown()
        assertEquals(sim.alice, sim.device(sim.bob).model.engine.obj(creature)!!.heldBy)
        sim.bobCasts(peek)
        val bobs = sim.device(sim.bob)
        val look = assertNotNull(bobs.reveal, "Bob's panel: ${bobs.recentRecord(10)}")
        assertEquals(GameDevice.Look(sim.alice, Zone.Battlefield), look.looked)
        assertEquals(listOf(creature.card), look.cards)
        assertNotNull(look.item, "the Peek's text under the title")
        assertTrue(bobs.recentRecord(20).any { "face-down look open" in it }, "why it opened is recorded: ${bobs.recentRecord(20)}")
        assertNull(sim.device(sim.alice).reveal, "Alice gets no panel")
        assertTrue(sim.device(sim.alice).recentRecord(40).none { "face-down look open" in it })
        assertTrue(bobs.dismissReveal())
        assertTrue(bobs.openReveals.isEmpty())
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // ZON-145: Bob's own face-down creature is no news to him: no panel
    @Test
    fun aLookAtOnesOwnFaceDownCreatureOpensNone() {
        val sim = live()
        sim.bobCasts(manifest)
        sim.bobCasts(peek)
        assertTrue(sim.device(sim.bob).openReveals.isEmpty(), "${sim.device(sim.bob).openReveals}")
        assertTrue(sim.device(sim.alice).openReveals.isEmpty())
    }
}
