package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CMB-108 (CR 509.1a): "Creatures your opponents control block this turn if able, and you choose how those creatures block.": the blocks of
 * the defending player are the other player's move, on both devices and the server.
 */
class ChosenBlocksDeviceTest {
    private val hound: String by lazy { arcanum.engine.cards.Cards.invent("Drilled Hound", "{0}", "Creature — Dog", "Haste", "2/2") }
    private val drill: String by lazy { arcanum.engine.cards.Cards.invent("Idle Drill", "{0}", "Sorcery",
        "Creatures your opponents control block this turn if able, and you choose how those creatures block.") }

    private fun name(m: GameModel, id: ObjectId) = m.engine.obj(id)?.definition?.faces?.first()?.name
    private fun DeviceSim.hand(p: PlayerId, card: String) = device(p).model.let { m -> m.engine.player(p).hand.first { name(m, it) == card } }
    private fun DeviceSim.creature(p: PlayerId) = device(p).model.engine.let { s -> s.battlefield.single { s.obj(it)?.owner == p } }
    private fun DeviceSim.sends(p: PlayerId, input: Input) {
        assertIs<GameDevice.Acted.Sent>(device(p).act(input), "$input at ${device(p).model.engine.turn}: ${device(p).status}")
        settle()
    }

    /** Alice attacks Bob's one Hound with hers in her first turn, her Drill resolved, both on Quick ([control]: she attacks in Control and
     * passes herself); the blocks are awaited. */
    private fun awaitingBlocks(control: Boolean = false): DeviceSim {
        val sim = DeviceSim(EngineGames(3, (List(20) { hound } + List(20) { drill }) to List(40) { hound }))
        sim.start(sim.bob, alwaysAssume = false)
        sim.settle()
        for (p in listOf(sim.bob, sim.alice)) sim.sends(p, sim.keep(p))
        sim.sends(sim.bob, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        sim.device(sim.bob).endTurn(sim.now)
        sim.settle()
        val s = sim.device(sim.alice).model.engine
        assertTrue(s.turn.active == sim.alice && s.turn.step == TurnStep.PrecombatMain, "${s.turn}")
        sim.sends(sim.alice, Input.Cast(sim.alice, sim.hand(sim.alice, hound)))
        sim.sends(sim.alice, Input.Cast(sim.alice, sim.hand(sim.alice, drill)))
        sim.sends(sim.alice, Input.PassPriority(sim.alice))
        if (control) sim.device(sim.alice).settings(PlaySettings(mode = ResponseMode.FullControl))
        sim.attacks()
        if (control) sim.sends(sim.alice, Input.PassPriority(sim.alice))
        return sim
    }

    private fun DeviceSim.attacks() =
        sends(alice, Input.DeclareAttackers(alice, listOf(Attack(creature(alice), TargetRef.Player(bob)))))

    private fun DeviceSim.assertAwaited() {
        for (p in listOf(alice, bob)) assertEquals(TurnStep.DeclareBlockers to false, device(p).model.engine.let { it.turn.step to it.combat!!.blocksDecided })
        assertEquals(alice, Attention.of(server.state().engine))
        assertEquals(bob to alice, bob to Attention.blocksChosenFor(server.state().engine, bob))
        assertEquals(GameDevice.Status.YourMove, device(alice).status, "Quick doesn't choose for her")
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.YourBlocks), device(bob).status)
    }

    // CMB-108: Alice's device has the move, Bob's waits with nothing to assume; the server refuses the blocks from Bob, as his own or as an
    // assumption, and any that leave his Hound out, and takes them from Alice; the combat then goes on as after blocks of his own
    @Test
    fun theOtherPlayerDeclaresTheBlocks() {
        val sim = awaitingBlocks()
        sim.assertAwaited()
        val blocks = Input.DeclareBlockers(sim.bob, listOf(Block(sim.creature(sim.bob), sim.creature(sim.alice))))
        assertTrue(sim.server.act(sim.bob, blocks).isFailure, "not Bob's to make")
        assertTrue(sim.server.act(sim.bob, blocks, assumed = true).isFailure, "nor to assume")
        assertTrue(sim.device(sim.bob).act(blocks) !is GameDevice.Acted.Sent, "his device neither")
        assertTrue(sim.server.act(sim.alice, Input.DeclareBlockers(sim.bob, emptyList())).isFailure, "his Hound can block")
        sim.sends(sim.alice, blocks)
        val s = sim.server.state().engine
        assertTrue(s.battlefield.none { s.obj(it)?.owner == sim.bob || s.obj(it)?.owner == sim.alice }, "the Hounds fought: ${s.turn}")
        assertEquals(20, s.player(sim.bob).life)
        assertNull(s.pending)
    }

    // CMB-108, HIS-273: the blocks are Alice's own action to Undo, free, like a declaration of her own: back to her last stop before them,
    // both while she chooses them and after: in Control her priority just after the attack; on Quick, where her pass is part of the attack,
    // the attack itself. From there she comes to choose them again while Bob waits
    @Test
    fun undoGoesBackToBeforeTheBlocks() {
        for (control in listOf(false, true)) for (declared in listOf(false, true)) {
            val case = "control $control, declared $declared"
            val sim = awaitingBlocks(control)
            val alice = sim.device(sim.alice)
            assertEquals(EntryStep.Blockers, UndoEntries.awaited(alice.model.engine, sim.alice))
            assertNull(UndoEntries.awaited(sim.device(sim.bob).model.engine, sim.bob))
            if (declared) sim.sends(sim.alice, Input.DeclareBlockers(sim.bob, listOf(Block(sim.creature(sim.bob), sim.creature(sim.alice)))))
            val undo = assertIs<GameDevice.Undo.Free>(alice.undoTap(), case)
            sim.settle()
            assertEquals(undo.target, sim.server.head, case)
            val s = sim.server.state().engine
            assertEquals(TurnStep.DeclareAttackers to sim.alice.takeIf { control }, s.turn.step to s.priority.holder, case)
            assertEquals(2, s.battlefield.size, case)
            if (control) sim.sends(sim.alice, Input.PassPriority(sim.alice)) else sim.attacks()
            sim.assertAwaited()
        }
    }
}
