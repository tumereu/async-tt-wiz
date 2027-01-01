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

/** STK-296, STK-297, CR 700.3: Bob and Alice each separate their permanents into three piles, one of each is picked at random and sacrificed. */
class PilePicksTest {
    private val caprice = Cards.invent("Ember Caprice", "{0}", "Sorcery", "Starting with you, each player separates all permanents they control into three " +
        "piles. Then each player chooses one of their piles at random and sacrifices those permanents. (Piles can be empty.)")
    private val pup = Cards.invent("Ember Pup", "{0}", "Creature — Dog", "", "1/1")
    private val goats = Cards.invent("Goat for You", "{0}", "Sorcery", "Target opponent creates a 1/1 white Goat creature token.")
    private val bears = Cards.invent("Bear for You", "{0}", "Sorcery", "Target opponent creates a 2/2 green Bear creature token.")

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)?.definition?.faces?.first()?.name

    private fun DeviceSim.cast(player: PlayerId, spell: String) {
        val device = device(player)
        val card = device.model.engine.player(player).hand.first { name(device.model, it) == spell }
        assertIs<GameDevice.Acted.Sent>(device.act(Input.Cast(player, card)))
        settle()
    }

    private fun DeviceSim.pile(player: PlayerId, vararg names: String) {
        val device = device(player)
        val d = assertIs<Decision.ChooseObjects>(device.model.engine.pending?.decision)
        assertEquals(player, d.player)
        assertIs<GameDevice.Acted.Sent>(device.act(Input.Answer(d.id, Answer.Objects(names.map { n -> d.options.first { name(device.model, it) == n } }))))
        settle()
    }

    // STK-296: the piles made are on the other player's device as they choose; STK-297: both, the last to separate too, get the same panel with every
    // player's piles and picks, the tokens gone named (CR 111.7), each with an OK of their own (HIS-154)
    @Test
    fun bothPlayersSeeThePilesAndThePicks() {
        val bobs = listOf(pup, goats, bears, caprice)
        val sim = DeviceSim(EngineGames(3, List(40) { "Forest" } to bobs))
        sim.start(sim.bob, handSizes = mapOf(sim.games.bob to bobs.size))
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        bobs.forEach { sim.cast(sim.bob, it) }
        // With one permanent, in Pile 1, he is asked for no other pile
        sim.pile(sim.bob, "Ember Pup")
        val seen = assertNotNull(sim.device(sim.alice).model.engine.pending?.separating, "Alice's question")
        assertEquals(listOf(sim.bob to listOf(1, 0, 0)), seen.made.map { m -> m.player to m.piles.map { it.size } })
        sim.pile(sim.alice, "Goat Token")
        assertNull(sim.device(sim.bob).reveal, "nothing picked yet")
        sim.pile(sim.alice, "Bear Token")
        val panels = listOf(sim.alice, sim.bob).map { assertNotNull(sim.device(it).reveal, "a panel for ${it.value}") }
        assertEquals(panels[0].piles, panels[1].piles)
        val piles = assertNotNull(panels[0].piles)
        assertEquals(listOf(sim.bob to listOf("Ember Pup"), sim.alice to listOf("Goat Token", "Bear Token")), piles.picks.map { it.separated.player to it.names })
        assertEquals(listOf(listOf(1, 0, 0), listOf(1, 1, 0)), piles.picks.map { p -> p.separated.piles.map { it.size } })
        assertNotNull(panels[0].item, "the spell that did it")
        val state = sim.device(sim.alice).model.engine
        for (p in piles.picks) for ((i, pile) in p.separated.piles.withIndex()) for (id in pile)
            assertEquals(i != p.picked, id in state.battlefield, "$id of pile ${i + 1}, pile ${p.picked + 1} picked")
        sim.device(sim.bob).dismissReveal()
        assertNull(sim.device(sim.bob).reveal)
        assertNotNull(sim.device(sim.alice).reveal)
    }
}
