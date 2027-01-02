package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TRN-172 to TRN-175 (CR 724): a turn or combat of Bob's that Alice controls is played on her device, from his side of the table, while his
 * waits for its end and then plays it back.
 */
class ControlledTurnDeviceTest {
    private val hound: String by lazy { arcanum.engine.cards.Cards.invent("Swayed Hound", "{0}", "Creature — Dog", "Haste", "2/2") }
    private val sway: String by lazy { arcanum.engine.cards.Cards.invent("Idle Sway", "{0}", "Sorcery", "You control target opponent during their next turn.") }
    private val reins: String by lazy { arcanum.engine.cards.Cards.invent("Idle Reins", "{0}", "Sorcery", "As an additional cost to cast this spell, you may waterbend {10}.\n" +
        "You control target opponent during their next combat phase. If this spell's additional cost was paid, you control that player during their next turn instead.") }

    private fun name(m: GameModel, id: ObjectId) = m.engine.obj(id)?.definition?.faces?.first()?.name
    private fun DeviceSim.hand(p: PlayerId, card: String) = server.state().let { m -> m.engine.player(p).hand.first { name(m, it) == card } }
    private fun DeviceSim.creatures(on: GameModel, p: PlayerId) = on.engine.let { s -> s.battlefield.filter { s.obj(it)?.owner == p } }
    private fun DeviceSim.sends(p: PlayerId, input: Input) {
        assertIs<GameDevice.Acted.Sent>(device(p).act(input), "$input at ${device(p).model.engine.turn}: ${device(p).status}")
        settle()
    }
    /** Alice passes each priority that is hers to pass, Bob's too, until the game is at [step]. */
    private fun DeviceSim.passesTo(step: TurnStep) {
        repeat(10) {
            val s = server.state().engine
            if (s.turn.step == step) return
            sends(alice, Input.PassPriority(assertNotNull(s.priority.holder, "nobody has priority: ${s.turn}")))
        }
        assertEquals(step, at().third)
    }
    private fun DeviceSim.endsTurn(p: PlayerId) { device(p).endTurn(now); settle() }

    /** Alice, who plays first, has cast [spell] on Bob (with a Hound of her own when [blocker]) and ended her turn, Bob's device away when [bobAway]. */
    private fun controlled(spell: String, blocker: Boolean = false, bobAway: Boolean = false): DeviceSim {
        val sim = DeviceSim(EngineGames(3, (List(20) { hound } + List(20) { spell }) to List(40) { hound }))
        sim.start(sim.alice, alwaysAssume = false)
        sim.settle()
        for (p in listOf(sim.alice, sim.bob)) sim.sends(p, sim.keep(p))
        if (blocker) sim.sends(sim.alice, Input.Cast(sim.alice, sim.hand(sim.alice, hound)))
        sim.sends(sim.alice, Input.Cast(sim.alice, sim.hand(sim.alice, spell)))
        while (sim.server.state().engine.pending != null) {
            val s = sim.device(sim.alice).model.engine
            sim.sends(sim.alice, arcanum.engine.Engine.options(s, sim.alice, EnginePreferences.of(s)).first { it is Input.Answer })
        }
        if (sim.server.state().engine.stack.isNotEmpty()) sim.sends(sim.alice, Input.PassPriority(sim.alice))
        if (bobAway) { sim.device(sim.alice).endTurn(sim.now); sim.settle(only = listOf(sim.alice)) } else sim.endsTurn(sim.alice)
        return sim
    }

    private fun DeviceSim.at(): Triple<Int, PlayerId, TurnStep> = server.state().engine.turn.let { Triple(it.number, it.active, it.step) }

    // TRN-172, TRN-174: Alice has the move in Bob's turn, at his side, sees his hand and plays and attacks with his cards; Bob's device waits
    // showing nothing of it, and neither it nor the server takes a move of his; her next turn begins and his device has shown it all
    @Test
    fun theControllerPlaysTheTurn() {
        val sim = controlled(sway)
        val (alice, bob) = sim.device(sim.alice) to sim.device(sim.bob)
        assertEquals(Triple(2, sim.bob, TurnStep.PrecombatMain), sim.at())
        assertEquals(sim.alice, Attention.of(sim.server.state().engine))
        assertEquals(GameDevice.Status.YourMove, alice.status)
        assertEquals(sim.bob, alice.seat)
        assertTrue(alice.model.visible(sim.alice).containsAll(alice.model.engine.player(sim.bob).hand), "she sees his hand")
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), bob.status)
        assertEquals(sim.bob, bob.seat)
        val his = Input.Cast(sim.bob, sim.hand(sim.bob, hound))
        assertTrue(sim.server.act(sim.bob, his).isFailure, "not Bob's to cast now")
        assertTrue(bob.act(his) !is GameDevice.Acted.Sent, "his device neither")
        sim.sends(sim.alice, his)
        assertEquals(sim.bob, sim.server.line().last { it.decidedFor != null }.decidedFor)
        assertEquals(1, sim.creatures(sim.server.state(), sim.bob).size)
        assertTrue(bob.session.behind && sim.creatures(bob.model, sim.bob).isEmpty(), "his device shows nothing of it yet")
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), bob.status)
        sim.passesTo(TurnStep.DeclareAttackers)
        sim.sends(sim.alice, Input.DeclareAttackers(sim.bob, listOf(Attack(sim.creatures(sim.server.state(), sim.bob).single(), TargetRef.Player(sim.alice)))))
        sim.passesTo(TurnStep.PostcombatMain)
        assertEquals(18, sim.server.state().engine.player(sim.alice).life)
        sim.endsTurn(sim.alice)
        assertEquals(Triple(3, sim.alice, TurnStep.PrecombatMain), sim.at())
        assertEquals(sim.alice, alice.seat)
        assertTrue(alice.model.visible(sim.alice).none { it in alice.model.engine.player(sim.bob).hand }, "his hand is his own again")
        assertTrue(!bob.session.behind, "his device has played it back")
        assertEquals(1, sim.creatures(bob.model, sim.bob).size)
        assertEquals(emptyList(), sim.equivalence())
        assertEquals(emptyList(), sim.leaks)
        assertEquals(emptyList(), sim.ownMainPasses)
    }

    // TRN-057, TRN-172: End turn in the controlled turn ends it at once: no attack is declared for Bob, and the device stops in no step of it
    @Test
    fun endTurnEndsTheControlledTurn() {
        val sim = controlled(sway)
        sim.sends(sim.alice, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        sim.endsTurn(sim.alice)
        assertEquals(Triple(3, sim.alice, TurnStep.PrecombatMain), sim.at())
        assertEquals(20, sim.server.state().engine.player(sim.alice).life)
    }

    // TRN-172, TRN-174 (CR 514.1, 724.5): Alice ends the turn with Bob's eight cards in hand: his discard is hers to choose. All she did is pass,
    // which a live table shows at once (HIS-095), but not his: it stays where the turn began until the turn is over
    @Test
    fun theirDiscardIsTheControllers() {
        val sim = controlled(sway)
        val bob = sim.device(sim.bob)
        val began = bob.session.localHead
        sim.endsTurn(sim.alice)
        val discard = assertIs<arcanum.engine.decision.Decision.ChooseObjects>(sim.server.state().engine.pending?.decision)
        assertEquals(sim.bob, discard.player)
        assertEquals(GameDevice.Status.YourMove to sim.bob, sim.device(sim.alice).status to sim.device(sim.alice).seat)
        assertTrue(!bob.showPasses(), "his table doesn't follow her passes")
        assertEquals(began, bob.session.localHead)
        assertNull(bob.model.engine.pending)
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), bob.status)
        sim.sends(sim.alice, Input.Answer(discard.id, arcanum.engine.decision.Answer.Objects(discard.options.take(1))))
        assertEquals(Triple(3, sim.alice, TurnStep.PrecombatMain), sim.at())
        assertEquals(1, sim.server.state().engine.player(sim.bob).graveyard.size)
        assertTrue(!bob.session.behind, "his table has played the turn back")
    }

    // TRN-176: what Alice did for Bob is hers to Undo, free: nobody else has seen it; Bob's device goes on waiting
    @Test
    fun undoInTheControlledTurnIsFree() {
        val sim = controlled(sway)
        val before = sim.server.head
        sim.sends(sim.alice, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        assertEquals(before, assertIs<GameDevice.Undo.Free>(sim.device(sim.alice).undoTap()).target)
        sim.settle()
        assertTrue(sim.creatures(sim.server.state(), sim.bob).isEmpty())
        assertEquals(Triple(2, sim.bob, TurnStep.PrecombatMain), sim.at())
        assertEquals(sim.bob, sim.device(sim.alice).seat)
        assertEquals(GameDevice.Status.YourMove, sim.device(sim.alice).status)
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), sim.device(sim.bob).status)
    }

    // TRN-173: a decision of Alice's own in Bob's turn, her blocks, turns the table to her side, and back after it
    @Test
    fun herOwnBlocksAreAtHerOwnSide() {
        val sim = controlled(sway, blocker = true)
        val alice = sim.device(sim.alice)
        sim.sends(sim.alice, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        assertEquals(sim.bob, alice.seat)
        sim.passesTo(TurnStep.DeclareAttackers)
        sim.sends(sim.alice, Input.DeclareAttackers(sim.bob, listOf(Attack(sim.creatures(sim.server.state(), sim.bob).single(), TargetRef.Player(sim.alice)))))
        assertEquals(TurnStep.DeclareBlockers, sim.at().third)
        assertEquals(GameDevice.Status.YourMove, alice.status)
        assertEquals(sim.alice, alice.seat)
        sim.sends(sim.alice, Input.DeclareBlockers(sim.alice, emptyList()))
        // After blocks Bob's pause comes, hers to pass, at his side; her own pass, nothing in hand to respond with, is automatic
        assertEquals(sim.bob to sim.bob, sim.server.state().engine.priority.holder to alice.seat)
        sim.sends(sim.alice, Input.PassPriority(sim.bob))
        assertEquals(Triple(2, sim.bob, TurnStep.PostcombatMain), sim.at())
        assertEquals(sim.bob, alice.seat)
    }

    // TRN-174, TRN-175: Bob opens the game in the controlled turn: he waits as at the table; opening it once the turn is over, the turn waits for
    // his tap as any moves made while he was away, and then plays back
    @Test
    fun bobAwayDuringTheTurnCatchesUpOnIt() {
        val sim = controlled(sway)
        sim.sends(sim.alice, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        val waiting = sim.load(sim.bob)
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), waiting.status)
        sim.settle(only = listOf(sim.alice))
        sim.device(sim.alice).endTurn(sim.now)
        sim.settle(only = listOf(sim.alice))
        val back = sim.load(sim.bob)
        assertEquals(GameDevice.Status.CatchUp, back.status)
        assertTrue(sim.creatures(back.model, sim.bob).isEmpty())
        back.play()
        sim.settle()
        assertTrue(!back.session.behind)
        assertEquals(1, sim.creatures(back.model, sim.bob).size)
    }

    // TRN-067, TRN-172: with Bob away, Alice's end step rests on what her device assumes he passes: she sees nothing of his hand before he has
    // really passed (he could still answer there), and then the turn is hers to play
    @Test
    fun hisHandIsHiddenWhileTheLineIsTentative() {
        val sim = controlled(sway, bobAway = true)
        val alice = sim.device(sim.alice)
        val his = alice.model.engine.player(sim.bob)
        assertTrue(alice.model.visible(sim.alice).none { it in his.hand || it in his.library }, "${alice.status} at ${alice.model.engine.turn}")
        assertTrue(alice.status is GameDevice.Status.Waiting, "${alice.status} at ${alice.model.engine.turn}")
        sim.load(sim.bob).play()
        sim.settle()
        assertEquals(Triple(2, sim.bob, TurnStep.PrecombatMain), sim.at())
        assertEquals(GameDevice.Status.YourMove to sim.bob, alice.status to alice.seat)
        assertTrue(alice.model.visible(sim.alice).containsAll(alice.model.engine.player(sim.bob).hand), "his hand is hers to see now")
        assertEquals(emptyList(), sim.leaks)
    }

    // TRN-172, TRN-174, TRN-176, HIS-087: the turn is over and Bob has seen it: Alice's Undo needs his yes, which takes both back into it: hers to
    // play again, his device waiting again. Both records say so
    @Test
    fun undoAfterItGoesBackIntoTheControlledTurn() {
        val sim = controlled(sway)
        val (alice, bob) = sim.device(sim.alice) to sim.device(sim.bob)
        sim.sends(sim.alice, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        sim.endsTurn(sim.alice)
        assertEquals(Triple(3, sim.alice, TurnStep.PrecombatMain), sim.at())
        val target = assertIs<GameDevice.Undo.Request>(alice.undoTap()).target
        alice.requestUndo(target)
        sim.settle()
        bob.answerRequest(accept = true)
        sim.settle()
        assertEquals(Triple(2, sim.bob, TurnStep.PrecombatMain), sim.at())
        assertEquals(1, sim.creatures(sim.server.state(), sim.bob).size)
        assertEquals(GameDevice.Status.YourMove to sim.bob, alice.status to alice.seat)
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), bob.status)
        assertTrue(alice.recentRecord(30).any { "table turns to ${sim.bob.value.take(8)}'s side" in it }, alice.recentRecord(30).joinToString("\n"))
        assertTrue(bob.recentRecord(60).count { "controls this player's turn 2" in it } == 2, bob.recentRecord(60).joinToString("\n"))
        sim.endsTurn(sim.alice)
        assertEquals(Triple(3, sim.alice, TurnStep.PrecombatMain), sim.at())
        assertEquals(1, sim.creatures(bob.model, sim.bob).size)
        assertEquals(emptyList(), sim.leaks)
    }

    // TRN-172, TRN-174 (CR 724.2): only Bob's combat is Alice's: his main phases are his own, and his device goes on by itself after it
    @Test
    fun onlyTheCombatIsControlled() {
        val sim = controlled(reins)
        val (alice, bob) = sim.device(sim.alice) to sim.device(sim.bob)
        assertEquals(Triple(2, sim.bob, TurnStep.PrecombatMain), sim.at())
        assertEquals(GameDevice.Status.YourMove, bob.status)
        assertEquals(sim.alice, alice.seat)
        sim.sends(sim.bob, Input.Cast(sim.bob, sim.hand(sim.bob, hound)))
        sim.sends(sim.bob, Input.PassPriority(sim.bob))
        assertEquals(TurnStep.DeclareAttackers, sim.at().third)
        assertTrue(assertNotNull(alice.model.engine.control).combatOnly)
        assertEquals(GameDevice.Status.YourMove to sim.bob, alice.status to alice.seat)
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = true)), bob.status)
        sim.sends(sim.alice, Input.DeclareAttackers(sim.bob, listOf(Attack(sim.creatures(sim.server.state(), sim.bob).single(), TargetRef.Player(sim.alice)))))
        sim.passesTo(TurnStep.PostcombatMain)
        assertEquals(Triple(2, sim.bob, TurnStep.PostcombatMain), sim.at())
        assertNull(sim.server.state().engine.control)
        assertEquals(sim.alice, alice.seat)
        assertEquals(GameDevice.Status.YourMove, bob.status)
        assertEquals(18, bob.model.engine.player(sim.alice).life)
    }

    // TRN-174: Bob can concede in the controlled turn, as at any time (CR 104.3a)
    @Test
    fun bobCanConcedeInTheControlledTurn() {
        val sim = controlled(sway)
        assertIs<GameDevice.Acted.Sent>(sim.device(sim.bob).concede())
        sim.settle()
        assertIs<arcanum.engine.setup.GameResult.Won>(arcanum.engine.Engine.result(sim.server.state().engine))
        assertTrue(sim.device(sim.alice).status is GameDevice.Status.Over, "${sim.device(sim.alice).status}")
        assertTrue(sim.device(sim.bob).status is GameDevice.Status.Over, "${sim.device(sim.bob).status}")
        assertEquals(sim.alice, sim.device(sim.alice).seat)
    }
}
