package org.asyncttwiz.protocol.game

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-256, STK-257 (owner, 2026-12-15, problem report 6QKG9L): "For each creature, its controller sacrifices it unless they pay 2 life"
 * asks Bob about each of his two creatures in turn. Its answers are neither remembered nor answered from a remembered one; once both are
 * given, Alice (who gave none) gets a panel with every creature's answer, Bob (who gave them all) none.
 */
class PerObjectAnswersTest {
    private val culling = Cards.invent("Ember Culling", "{0}", "Sorcery", "For each creature, its controller sacrifices it unless they pay 2 life.")
    private val goat = Cards.invent("Lone Goat", "{0}", "Creature — Goat", "", "1/1")
    private val bear = Cards.invent("Elf Bear", "{0}", "Creature — Bear", "", "2/2")

    /** Bob, starting, with his whole deck (a Goat, a Bear, a Culling) in hand; Alice away. */
    private fun live(): DeviceSim {
        val bobs = listOf(goat, bear, culling)
        val sim = DeviceSim(EngineGames(3, List(40) { "Forest" } to bobs))
        sim.start(sim.bob, handSizes = mapOf(sim.games.bob to bobs.size))
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        return sim
    }

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)?.definition?.faces?.first()?.name
    private fun named(model: GameModel, card: CardId) = model.engine.objects.values.firstOrNull { it.card == card }?.definition?.faces?.first()?.name

    private fun DeviceSim.bobCasts(spell: String) {
        val bobs = device(bob)
        val card = bobs.model.engine.player(bob).hand.first { name(bobs.model, it) == spell }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, card)))
        settle()
    }

    private fun DeviceSim.bobAnswers(yes: Boolean) {
        val bobs = device(bob)
        val d = assertIs<Decision.May>(bobs.model.engine.pending?.decision, "Bob's question")
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.YesNo(yes))))
        settle()
    }

    // STK-256, STK-257, HIS-110: Bob pays for the first creature asked about and not the other: no Remember, Alice's panel holds both rows,
    // the second sacrificed, and Bob gets none
    @Test
    fun theOtherPlayerGetsEveryCreaturesAnswer() {
        val sim = live()
        sim.bobCasts(goat)
        sim.bobCasts(bear)
        sim.bobCasts(culling)
        val bobs = sim.device(sim.bob)
        val first = assertNotNull(bobs.model.engine.pending, "the first question")
        assertEquals(1, first.about.size)
        assertEquals(listOf(goat, bear).toSet(), first.group.flatten().map { name(bobs.model, it) }.toSet(), "the group: both creatures")
        // STK-256: no Remember, and a remembered answer to the same question isn't used for it
        val d = first.decision as Decision.May
        assertFalse(Autoplays.rememberable(bobs.model, d), "no Remember switch")
        assertNull(Autoplays.entry(bobs.model, d, Answer.YesNo(true)))
        val firstAbout = name(bobs.model, first.about.single())
        sim.bobAnswers(true)
        val second = assertNotNull(bobs.model.engine.pending, "the second question")
        assertEquals(1, second.answered.size)
        assertNull(sim.device(sim.alice).reveal, "nothing for Alice while Bob still answers")
        sim.bobAnswers(false)
        assertNull(bobs.model.engine.pending)
        assertNull(bobs.reveal, "Bob gave every answer: no panel of his")
        val panel = assertNotNull(sim.device(sim.alice).reveal, "Alice's panel")
        val answers = assertNotNull(panel.answers, "a per-object answers panel")
        assertEquals(listOf(sim.bob), answers.choosers)
        assertEquals(sim.bob, panel.by)
        assertEquals(culling, panel.source?.let { named(sim.device(sim.alice).model, it) })
        assertEquals(2, answers.rows.size)
        assertEquals(firstAbout, named(sim.device(sim.alice).model, answers.rows[0].cards.single()))
        assertEquals(Answer.YesNo(true), answers.rows[0].answer)
        assertFalse(answers.rows[0].sacrificed)
        assertEquals(Answer.YesNo(false), answers.rows[1].answer)
        assertTrue(answers.rows[1].sacrificed, "the creature not paid for was sacrificed")
        // HIS-154: its OK is Alice's own
        assertTrue(sim.device(sim.alice).dismissReveal())
        assertNull(sim.device(sim.alice).reveal)
    }
}
