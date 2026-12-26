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

/** STK-291 (owner, 2026-12-25), CR 701.38: Bob calls a vote on Alice's permanents; both see the votes, the last voter in their own choice. */
class VoteResultsTest {
    private val verdict = Cards.invent("Ember Verdict", "{0}", "Sorcery", "Will of the council — Starting with you, each player votes for a " +
        "nonland permanent you don't control. Exile each permanent with the most votes or tied for most votes.")
    private val goats = Cards.invent("Goat for You", "{0}", "Sorcery", "Target opponent creates a 1/1 white Goat creature token.")
    private val bears = Cards.invent("Bear for You", "{0}", "Sorcery", "Target opponent creates a 2/2 green Bear creature token.")

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)?.definition?.faces?.first()?.name

    private fun DeviceSim.cast(player: PlayerId, spell: String) {
        val device = device(player)
        val card = device.model.engine.player(player).hand.first { name(device.model, it) == spell }
        assertIs<GameDevice.Acted.Sent>(device.act(Input.Cast(player, card)))
        settle()
    }

    private fun DeviceSim.votes(player: PlayerId, name: String) {
        val device = device(player)
        val d = assertIs<Decision.ChooseObjects>(device.model.engine.pending?.decision)
        assertEquals(player, d.player)
        assertIs<GameDevice.Acted.Sent>(device.act(Input.Answer(d.id, Answer.Objects(listOf(d.options.first { name(device.model, it) == name })))))
        settle()
    }

    // STK-291: Alice sees Bob's vote as she votes (the engine's open vote, on her device too); Bob, whose vote came first, gets a panel with
    // both, named though the tokens are gone (CR 111.7)
    @Test
    fun theFirstVoterGetsEveryVoteOnceTheyAreIn() {
        val bobs = listOf(goats, bears, verdict)
        val sim = DeviceSim(EngineGames(3, List(40) { "Forest" } to bobs))
        sim.start(sim.bob, handSizes = mapOf(sim.games.bob to bobs.size))
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        bobs.forEach { sim.cast(sim.bob, it) }
        sim.votes(sim.bob, "Goat Token")
        val waiting = assertNotNull(sim.device(sim.alice).model.engine.pending?.voting)
        assertEquals(listOf(sim.bob to "Goat Token"), waiting.votes.map { it.voter to name(sim.device(sim.alice).model, it.choice) })
        assertNull(sim.device(sim.bob).reveal, "nothing while Alice still votes")
        sim.votes(sim.alice, "Bear Token")
        assertNull(sim.device(sim.alice).reveal, "Alice voted last and saw every vote")
        val panel = assertNotNull(sim.device(sim.bob).reveal, "Bob's panel")
        val votes = assertNotNull(panel.votes)
        assertEquals(listOf(sim.bob to "Goat Token", sim.alice to "Bear Token"), votes.votes.map { it.voter to votes.names[it.choice] })
        assertEquals(setOf(sim.alice), votes.votes.map { votes.owners[it.choice] }.toSet(), "both were Alice's")
        assertEquals(2, panel.cards.size)
        assertNotNull(panel.item, "the spell that called it")
        // HIS-154: its OK is Bob's own
        sim.device(sim.bob).dismissReveal()
        assertNull(sim.device(sim.bob).reveal)
    }
}
