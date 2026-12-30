package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * "You control target opponent during their next turn." (CR 724.1, 724.5): the controlled player's attacks, and the blocks they would choose,
 * are the controlling player's to declare, on both devices and the server.
 */
class ControlledPlayerDeviceTest {
    private val hound: String by lazy { arcanum.engine.cards.Cards.invent("Leashed Drill Hound", "{0}", "Creature — Dog", "Haste", "2/2") }
    private val leash: String by lazy { arcanum.engine.cards.Cards.invent("Whispered Leash", "{0}", "Sorcery", "You control target opponent during their next turn.") }
    private val drill: String by lazy { arcanum.engine.cards.Cards.invent("Leashed Drill", "{0}", "Sorcery",
        "Creatures your opponents control block this turn if able, and you choose how those creatures block.") }

    private fun DeviceSim.hand(p: PlayerId, card: String) = device(p).model.engine.let { s -> s.player(p).hand.first { s.obj(it)?.definition?.faces?.first()?.name == card } }
    private fun DeviceSim.creature(p: PlayerId): ObjectId = server.state().engine.let { s -> s.battlefield.single { s.obj(it)?.owner == p } }
    private fun DeviceSim.sends(p: PlayerId, input: Input) {
        assertIs<GameDevice.Acted.Sent>(device(p).act(input), "$input at ${device(p).model.engine.turn}: ${device(p).status}")
        settle()
    }
    private fun DeviceSim.resolves(controller: PlayerId) {
        while (server.state().engine.stack.isNotEmpty()) sends(controller, Input.PassPriority(server.state().engine.priority.holder!!))
    }

    /** [input] is refused of [author] because it isn't theirs to decide. */
    private fun DeviceSim.refused(author: PlayerId, input: Input) {
        val said = server.act(author, input).exceptionOrNull()?.message.orEmpty()
        assertTrue("decides this" in said, "$input of $author: $said")
        assertTrue(device(author).act(input) !is GameDevice.Acted.Sent, "$author's device sends $input")
    }

    // CR 724.1, 724.5, 508.1, 509.1a: in Bob's turn Alice attacks with his Hound, and the blocks his Drill lets him choose are hers to choose
    // too: neither the server nor his device takes them from Bob
    @Test
    fun theControllingPlayerDeclaresAttacksAndBlocks() {
        val sim = DeviceSim(EngineGames(3, (List(20) { hound } + List(20) { leash }) to (List(20) { hound } + List(20) { drill })))
        val alice = sim.alice
        val bob = sim.bob
        sim.start(bob, alwaysAssume = false)
        sim.settle()
        for (p in listOf(bob, alice)) sim.sends(p, sim.keep(p))
        sim.sends(bob, Input.Cast(bob, sim.hand(bob, hound)))
        sim.device(bob).endTurn(sim.now)
        sim.settle()
        sim.sends(alice, Input.Cast(alice, sim.hand(alice, hound)))
        sim.resolves(alice)
        sim.sends(alice, Input.Cast(alice, sim.hand(alice, leash)))
        sim.server.state().engine.pending?.decision?.let { sim.sends(alice, Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(bob))))) }
        sim.resolves(alice)
        sim.device(alice).endTurn(sim.now)
        sim.settle()

        fun state() = sim.server.state().engine
        while (state().turn.step != TurnStep.PrecombatMain) sim.sends(alice, Input.PassPriority(state().priority.holder!!))
        assertEquals(bob to alice, state().turn.active to Host.decider(state(), bob))
        assertEquals(alice, Attention.of(state()))
        sim.refused(bob, Input.Cast(bob, sim.hand(bob, drill)))
        sim.sends(alice, Input.Cast(bob, sim.hand(bob, drill)))
        sim.resolves(alice)

        // To the declare attackers step, where the declaration is awaited: of Alice
        while (state().turn.step in setOf(TurnStep.PrecombatMain, TurnStep.BeginningOfCombat)) sim.sends(alice, Input.PassPriority(state().priority.holder!!))
        assertEquals(TurnStep.DeclareAttackers to null, state().turn.step to state().priority.holder)
        assertEquals(alice, Attention.of(state()))
        val attack = Input.DeclareAttackers(bob, listOf(Attack(sim.creature(bob), TargetRef.Player(alice))))
        sim.refused(bob, attack)
        sim.sends(alice, attack)
        while (state().turn.step == TurnStep.DeclareAttackers) sim.sends(alice, Input.PassPriority(state().priority.holder!!))
        assertEquals(TurnStep.DeclareBlockers to false, state().turn.step to state().combat!!.blocksDecided)
        assertEquals(listOf(sim.creature(bob)), state().combat!!.attackers.map { it.id })

        assertEquals(alice, Attention.of(state()))
        val blocks = Input.DeclareBlockers(alice, listOf(Block(sim.creature(alice), sim.creature(bob))))
        sim.refused(bob, blocks)
        sim.sends(alice, blocks)
        while (state().turn.step == TurnStep.DeclareBlockers) sim.sends(alice, Input.PassPriority(state().priority.holder!!))
        assertTrue(state().battlefield.isEmpty(), "the Hounds fought: ${state().turn}")
        assertEquals(20, state().player(alice).life)
    }
}
