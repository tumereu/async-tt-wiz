package org.asyncttwiz.protocol.game

import arcanum.engine.EngineProbes
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Owner-reported prod bug (2026-12-24, play 87f7ade3): TjamTjam's app froze, Android closed it, at every Resolve of the opponent's
 * Tidehollow Sculler's enter trigger ("target opponent reveals their hand and you choose a nonland card from it"), which resolves on the
 * revealing player's device. His hand held March of Otherworldly Light ({X}{W}, "you may exile any number of white cards from your hand.
 * This spell costs {2} less to cast for each card exiled this way"), every land of his tapped: whether he could cast it, which his device
 * asks again and again around each press (may his priority be passed for him, which cards light up), was searched through every X up to
 * the limit with every target, since the reduction counted as unbounded: about 170 full layer workings per look on that board, seconds on
 * the phone's engine thread, which the main thread waits for. Here Alice holds an invented March, no land, Bob's invented Sculler's
 * trigger resolving on her device.
 */
class RevealedHandXSpellTest {
    private val warden = Cards.invent("Hollow Warden", "{0}", "Artifact Creature — Zombie", """
        When this creature enters, target opponent reveals their hand and you choose a nonland card from it. Exile that card.
        When this creature leaves the battlefield, return the exiled card to its owner's hand.
    """.trimIndent(), "2/2")
    private val procession = Cards.invent("Procession of Dusk Light", "{X}{W}", "Instant", """
        As an additional cost to cast this spell, you may exile any number of white cards from your hand. This spell costs {2} less to cast for each card exiled this way.
        Exile target artifact, creature, or enchantment with mana value X or less.
    """.trimIndent())
    private val wolf = Cards.invent("Dusk Hollow Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)?.definition?.faces?.first()?.name

    // CR 601.2f, 117.3: Alice, tapped out, can't cast her Procession at any X; her device proves it without trying every X and target, so
    // the trigger resolves on her device (her press, or her device passing for her) and Bob chooses from her revealed hand
    @Test
    fun theRevealingPlayersDeviceResolvesTheTriggerWithoutSearchingEveryX() {
        val sim = DeviceSim(EngineGames(7, listOf(procession, wolf, "Plains", "Plains") to List(40) { warden }))
        sim.start(sim.bob, handSizes = mapOf(sim.games.alice to 4))
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        var layers = 0
        EngineProbes.layersWorkedOut = { layers++ }
        try {
            val bobs = sim.device(sim.bob)
            val card = bobs.model.engine.player(sim.bob).hand.first { name(bobs.model, it) == warden }
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, card)))
            sim.settle()
            // Alice holds priority over the Warden or its trigger only while her device can't tell she has nothing to do
            repeat(4) {
                val alices = sim.device(sim.alice)
                if (alices.model.engine.priority.holder == sim.alice && alices.model.engine.pending == null) {
                    alices.act(Input.PassPriority(sim.alice)); sim.settle()
                }
            }
            val choice = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "Bob chooses from Alice's revealed hand")
            assertEquals(setOf<String?>(procession, wolf), choice.options.map { name(bobs.model, it) }.toSet())
        } finally {
            EngineProbes.layersWorkedOut = null
        }
        // Each look at whether she can cast the Procession took about 170 layer workings, and the devices look many times
        assertTrue(layers < LAYERS, "the layers worked out $layers times from the cast to Bob's choice")
    }

    private companion object {
        const val LAYERS = 400
    }
}
