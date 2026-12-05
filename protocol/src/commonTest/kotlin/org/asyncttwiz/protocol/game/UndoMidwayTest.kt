package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Undo midway (owner principle 2026-12-04, report 4AHNHH): Undo in the middle of something that ends as one action of the
 * game lands just before the player began it (the owner principle and the entries it names), through two devices and the in-memory
 * server ([DeviceSim]).
 */
class UndoMidwayTest {
    private val pup = Cards.invent("Hollow Pup", "{0}", "Creature — Dog", "", "1/1")
    private val hum = Cards.invent("Mending Hum", "{0}", "Instant", "You gain 1 life.")

    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    private fun inHand(model: GameModel, player: PlayerId, name: String): Int =
        model.engine.player(player).hand.count { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    /** Answers [player]'s own decisions of a flow with their first listed answer. */
    private fun first(player: PlayerId): (GameModel) -> Input? = { m ->
        val d = m.engine.pending?.decision
        if (d == null || d is Decision.Random || d.player != player) null
        else Engine.options(m.engine, player, EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
    }

    /** [p] plays back to the head, confirming each assumption their playback stops at. */
    private fun DeviceSim.catchUp(p: PlayerId) {
        val d = device(p)
        d.play()
        while (d.session.behind) {
            d.playToStop()
            (d.status as? GameDevice.Status.Stopped)?.let { d.act(it.assumed) }
        }
        settle()
    }

    private fun DeviceSim.atMain(p: PlayerId) = device(p).model.engine.let {
        it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.priority.holder == p
    }

    /** Both players' decks: Hollow Pups and Mending Hums. */
    private fun pups() = DeviceSim(EngineGames(11, List(40) { if (it % 2 == 0) pup else hum }.let { it to it }))

    /**
     * Both keep; each casts the Hollow Pups in their hand in their first turn and ends it; Alice's third turn's first main
     * phase, both devices live (prompt delivery), [mode] for both.
     */
    private fun DeviceSim.toAlicesThirdTurn(mode: ResponseMode = ResponseMode.AutoSkip) {
        start(alice, mode)
        for (p in listOf(alice, bob)) { device(p).act(keep(p)); settle() }
        for (p in listOf(alice, bob)) {
            catchUp(p)
            assertTrue(atMain(p), "${p.value} at their main phase: ${device(p).status} ${device(p).model.engine.turn}")
            val d = device(p)
            while (inHand(d.model, p, pup) > 0) {
                assertIs<GameDevice.Acted.Sent>(d.act(Input.Cast(p, hand(d.model, p, pup)), follow = first(p)))
                settle()
            }
            d.endTurn(now)
            settle()
        }
        catchUp(alice)
        assertTrue(atMain(alice), "Alice's third turn: ${device(alice).model.engine.turn}")
    }

    // HIS-198: after Bob's undo his phone passes nothing for him at the point he landed on until he acts, also when Alice's
    // phone assumes his pass there again: his playback stops at that assumption whatever his response mode (Normal doesn't
    // pause in her main phase)
    @Test
    fun theirReassumedPassAtYourUndoPointStops() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        val bobs = sim.device(bob)
        bobs.settings(PlaySettings(mode = ResponseMode.FullControl))
        sim.settle()
        // Alice goes to combat: her phone assumes Bob's pass in her main phase, where his Control stops
        assertIs<GameDevice.Acted.Sent>(sim.device(alice).act(Input.PassPriority(alice)))
        sim.settle()
        val stop = assertIs<GameDevice.Status.Stopped>(bobs.status, "Bob stops at her assumption of his pass")
        assertEquals(Input.PassPriority(bob), stop.assumed)
        val landing = stop.event.parentId
        assertTrue(inHand(bobs.model, bob, hum) > 0, "Bob holds a Mending Hum")
        // He casts a Mending Hum there instead (a branch), then goes to Normal and takes it back
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, hum)), follow = first(bob)))
        sim.settle()
        bobs.settings(PlaySettings(mode = ResponseMode.Normal))
        sim.settle()
        assertEquals(GameDevice.Undo.Free(landing), bobs.undo())
        sim.settle()
        // Alice's phone assumed his pass there again; Bob's playback stops at it
        val again = assertIs<GameDevice.Status.Stopped>(bobs.status, "stopped at her new assumption: ${bobs.viewState()}")
        assertEquals(Input.PassPriority(bob), again.assumed)
        assertEquals(landing, again.event.parentId)
        assertEquals(landing, bobs.session.tip)
    }
}
