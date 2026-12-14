package org.asyncttwiz.protocol.game

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HIS-282, HIS-110, HIS-153 (problem report SG6MC4, 2026-12-12: "explore doesnt show me what the card is"): a card revealed on the way to a
 * question of the same step (an explore's nonland card before "Put it into your graveyard?", CR 701.44a) opens its reveal panel on both
 * phones while the question waits, not only after the answer; the answer, which reveals it again as the step is redone, opens no second one.
 */
class RevealBeforeQuestionTest {
    private val scout = Cards.invent("Ember Scout", "{0}", "Creature — Merfolk Scout", "When this creature enters, it explores. (Reveal the top card of " +
        "your library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on this creature, then put the card back or put it " +
        "into your graveyard.)", "1/1")
    private val wolf = Cards.invent("Gray Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")

    /** Bob's deck of Ember Scouts and Gray Wolves (no land: the top card is a nonland), Alice's of Forests; both live, Bob in his main phase. */
    private fun live(): DeviceSim {
        val sim = DeviceSim(EngineGames(3, List(40) { "Forest" } to (List(20) { scout } + List(20) { wolf })))
        sim.start(sim.bob)
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        return sim
    }

    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    // HIS-282, HIS-153: the explored card opens a reveal panel on Alice's phone and on Bob's while his "Put it into your graveyard?" waits;
    // after his answer neither phone opens another panel for it
    @Test
    fun theExploredCardIsRevealedWhileTheQuestionWaits() {
        val sim = live()
        val bobs = sim.device(sim.bob)
        val alices = sim.device(sim.alice)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, hand(bobs.model, sim.bob, scout))))
        sim.settle()
        val d = assertIs<Decision.May>(bobs.model.engine.pending?.decision, "Bob's explore question waits")
        assertEquals("Put it into your graveyard?", d.text)
        val top = bobs.model.engine.player(sim.bob).library.first() as ObjectId.Card
        val hers = assertNotNull(alices.reveal, "Alice's panel of the explored card while Bob's question waits")
        assertEquals(sim.bob, hers.by)
        assertEquals(listOf(top.card), hers.cards)
        assertEquals(scout, hers.sourceName)
        val his = assertNotNull(bobs.reveal, "Bob's own panel of the card he explored, before his choice (HIS-153)")
        assertEquals(listOf(top.card), his.cards)
        assertTrue(alices.dismissReveal())
        assertTrue(bobs.dismissReveal())
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.YesNo(false))))
        sim.settle()
        assertNull(bobs.model.engine.pending, "answered")
        assertEquals(top, bobs.model.engine.player(sim.bob).library.first(), "kept on top")
        assertTrue(alices.openReveals.isEmpty(), "no second panel of Alice's after the answer: ${alices.openReveals}")
        assertTrue(bobs.openReveals.isEmpty(), "no second panel of Bob's after the answer: ${bobs.openReveals}")
    }
}
