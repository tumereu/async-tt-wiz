package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Undo midway (owner principle 2026-12-04, report 4AHNHH): Undo in the middle of something that ends as one action of the
 * game lands just before the player began it (the owner principle and the entries it names), through two devices and the in-memory
 * server ([DeviceSim]).
 */
class UndoMidwayTest {
    private val pup = Cards.invent("Hollow Pup", "{0}", "Creature — Dog", "", "1/1")
    private val hum = Cards.invent("Mending Hum", "{0}", "Instant", "You gain 1 life.")
    private val brute = Cards.invent("Hollow Brute", "{0}", "Creature — Ox", "Trample", "3/3")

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
            while (inHand(d.model, p, pup) + inHand(d.model, p, brute) > 0) {
                val name = if (inHand(d.model, p, pup) > 0) pup else brute
                assertIs<GameDevice.Acted.Sent>(d.act(Input.Cast(p, hand(d.model, p, name)), follow = first(p)))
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

    private fun DeviceSim.creatures(p: PlayerId): List<ObjectId> = device(p).model.engine.let { s ->
        s.battlefield.filter { s.obj(it)?.controller == p && s.obj(it)?.definition?.faces?.first()?.name == pup } }

    /** Alice attacks Bob with one Hollow Pup; returns the attack's event. */
    private fun DeviceSim.aliceAttacks(): GameEvent {
        val a = device(alice)
        assertIs<GameDevice.Acted.Sent>(a.act(Input.PassPriority(alice)))
        settle()
        assertEquals(TurnStep.DeclareAttackers, a.model.engine.turn.step, "attackers awaited: ${a.status}")
        val attack = a.act(Input.DeclareAttackers(alice, listOf(Attack(creatures(alice).first(), TargetRef.Player(bob)))))
        val sent = assertIs<GameDevice.Acted.Sent>(attack)
        settle()
        return sent.event
    }

    /** Bob answers the assumption of his pass after the attack (or passes at the head): on to his blockers. */
    private fun DeviceSim.bobToBlockers() {
        val b = device(bob)
        val acted = b.act(Input.PassPriority(bob))
        assertTrue(acted is GameDevice.Acted.Sent || acted == GameDevice.Acted.Confirmed, "$acted")
        settle()
        b.playToStop()
        assertEquals(TurnStep.DeclareBlockers, b.model.engine.turn.step, "Bob declares blockers: ${b.status}")
        assertEquals(GameDevice.Status.YourMove, b.status)
    }

    private fun DeviceSim.bobStagesABlock(attack: GameEvent): List<Block> {
        val b = device(bob)
        val attacker = (attack.engine!!.steps.first().input as Input.DeclareAttackers).attacks.single().attacker
        val blocks = listOf(Block(creatures(bob).first(), attacker))
        assertTrue(b.table(listOf(TableChange.BlockDraft(b.model.table.blockDraft, blocks))).let { it is GameDevice.Acted.Sent || it == GameDevice.Acted.Kept })
        settle()
        assertEquals(blocks, sim(this).server.state().table.blockDraft)
        return blocks
    }

    private fun sim(s: DeviceSim) = s

    /** Where Bob lands after his undo right after the attack: Alice's declare attackers step, his priority, nothing staged. */
    private fun DeviceSim.assertBobJustAfterTheAttack(attack: GameEvent, landing: String) {
        val b = device(bob)
        b.playToStop()
        assertTrue(server.line().any { it.id == landing }, "the attack stands on the server's line")
        assertEquals(landing, b.session.tip, "Bob stands just after the attack: ${b.viewState()}")
        // Alice's phone may assume his pass there again: his playback stops at it (HIS-198)
        val status = b.status
        assertTrue(status == GameDevice.Status.YourMove || status is GameDevice.Status.Stopped && status.event.parentId == landing, "$status")
        assertEquals(TurnStep.DeclareAttackers, b.model.engine.turn.step)
        assertEquals(bob, b.model.engine.priority.holder, "Bob's priority")
        assertTrue(b.model.engine.combat?.attackers.orEmpty().isNotEmpty(), "her attack stands")
        assertNull(b.model.table.blockDraft, "nothing staged on Bob's table")
        assertNull(device(alice).model.table.blockDraft, "nothing staged on Alice's table")
        assertTrue(MainLine.after(server.history, server.head, attack.id) != null, "the attack is on the line")
    }

    /** The event that took Bob into his declare blockers step: his pass after the attack (whoever made it). */
    private fun DeviceSim.bobsEntry(): GameEvent = server.line().last { e ->
        e.engine?.steps?.firstNotNullOfOrNull { it.input } == Input.PassPriority(bob) && server.stateAt(e.parentId).engine.turn.step == TurnStep.DeclareAttackers
    }

    // HIS-273, HIS-274, HIS-084, HIS-085 (report 4AHNHH): Undo while Bob stages blocks lands in one tap just after Alice's attack,
    // free, with his priority: whether Alice's phone assumed his pass and he confirmed it, or he passed himself
    @Test
    fun undoWhileStagingBlocksLandsJustAfterTheAttackFree() {
        for (assumed in listOf(true, false)) {
            val sim = pups()
            sim.toAlicesThirdTurn()
            val alice = sim.alice; val bob = sim.bob
            if (!assumed) sim.device(alice).settings(PlaySettings(mode = ResponseMode.AutoSkip, assume = AssumeResolves.Never))
            sim.settle()
            val attack = sim.aliceAttacks()
            assertTrue(inHand(sim.device(bob).model, bob, hum) > 0, "Bob holds a Mending Hum: his Auto-skip stops after the attack")
            sim.bobToBlockers()
            val entry = sim.bobsEntry()
            assertEquals(assumed, entry.assumed != null, "the pass into his blockers was ${if (assumed) "her assumption" else "his"}")
            assertEquals(mapOf(entry.id to EntryStep.Blockers), sim.device(bob).entries(), "the entry shows on his timeline")
            assertEquals(entry.parentId, sim.device(bob).undoTarget(), "nothing staged yet: the entry already")
            sim.bobStagesABlock(attack)
            assertEquals(mapOf(entry.id to EntryStep.Blockers), sim.device(bob).entries())
            assertEquals(GameDevice.Undo.Free(entry.parentId), sim.device(bob).undoTap(), "assumed $assumed")
            sim.settle()
            sim.assertBobJustAfterTheAttack(attack, entry.parentId)
            assertTrue(sim.device(bob).recentRecord(40).any { "your entry pass" in it && "midway" in it }, sim.device(bob).recentRecord(40).joinToString("\n"))
        }
    }

    // HIS-273, HIS-274, HIS-085: after Bob declared his blocks there is no stop at his staging: one Undo goes straight back to
    // just after the attack; the next goes to his previous action (his End turn, past her attack: her approval)
    @Test
    fun undoAfterDeclaringBlocksGoesStraightAfterTheAttack() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val bob = sim.bob
        val attack = sim.aliceAttacks()
        sim.bobToBlockers()
        val entry = sim.bobsEntry()
        val blocks = sim.bobStagesABlock(attack)
        val b = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(b.act(Input.DeclareBlockers(bob, blocks), table = listOf(TableChange.BlockDraft(blocks, null))))
        sim.settle()
        assertTrue(b.model.engine.turn.step != TurnStep.DeclareAttackers)
        assertEquals(entry.parentId, b.undoTarget())
        assertEquals(GameDevice.Undo.Free(entry.parentId), b.undoTap())
        sim.settle()
        sim.assertBobJustAfterTheAttack(attack, entry.parentId)
        val previous = assertIs<GameDevice.Undo.Request>(b.undo())
        assertEquals("otherPlayersInput", previous.reason, "his End turn is before her attack")
        assertNotEquals(entry.parentId, previous.target)
    }

    // HIS-107, HIS-273, HIS-274: an Undo tapped right after Block, while the declaration is still on its way, waits for it and
    // then goes just after the attack (not to the staging)
    @Test
    fun aQueuedUndoRightAfterBlockGoesAfterTheAttack() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val bob = sim.bob
        val attack = sim.aliceAttacks()
        sim.bobToBlockers()
        val entry = sim.bobsEntry()
        val blocks = sim.bobStagesABlock(attack)
        val b = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(b.act(Input.DeclareBlockers(bob, blocks), table = listOf(TableChange.BlockDraft(blocks, null))))
        assertIs<GameDevice.Undo.Queued>(b.undoTap())
        sim.settle()
        sim.assertBobJustAfterTheAttack(attack, entry.parentId)
    }

    // HIS-273: a declare attackers step without an attack asks nothing of Bob: no entry, Undo goes to his previous action
    @Test
    fun aDeclareAttackersStepWithoutAttackHasNoEntry() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        val before = sim.device(bob).undoTarget()
        val a = sim.device(alice)
        a.act(Input.PassPriority(alice))
        sim.settle()
        assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, emptyList())))
        sim.settle()
        assertEquals(emptyMap(), sim.device(bob).entries())
        assertEquals(before, sim.device(bob).undoTarget())
    }

    // HIS-202 (owner 2026-12-05, Q C): Alice assumed no blocks for Bob, away; back, his playback stops at her assumption: his Undo to
    // just after her attack is free, her guess about his own decision and her passes after it never count as her input
    @Test
    fun theirAssumedBlocksYouHaventConfirmedDontMakeUndoARequest() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        sim.load(bob)
        val attack = run {
            val a = sim.device(alice)
            a.act(Input.PassPriority(alice))
            sim.settle(only = listOf(alice))
            val sent = assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, listOf(Attack(sim.creatures(alice).first(), TargetRef.Player(bob))))))
            sim.settle(only = listOf(alice))
            sent.event
        }
        assertEquals(GameDevice.Offer.AssumeBlockers, assertIs<GameDevice.Status.Waiting>(sim.device(alice).status).offer)
        assertIs<GameDevice.Acted.Sent>(sim.device(alice).assume())
        sim.settle(only = listOf(alice))
        val b = sim.load(bob)
        b.play()
        var stop: GameDevice.Status.Stopped
        while (true) {
            b.playToStop()
            stop = assertIs<GameDevice.Status.Stopped>(b.status)
            if (stop.assumed is Input.DeclareBlockers) break
            b.act(stop.assumed)
        }
        sim.settle(only = listOf(bob))
        val entry = sim.bobsEntry()
        assertEquals(entry.parentId, b.undoTarget(), "midway: his blockers awaited where he stands: ${b.recentRecord(30).joinToString("\n")}")
        assertEquals(GameDevice.Undo.Free(entry.parentId), b.undo())
        sim.settle()
        assertTrue(MainLine.after(sim.server.history, sim.server.head, attack.id) != null)
        assertEquals(entry.parentId, b.session.tip)
    }

    /** Alice's To combat from her Main 1 ([mode]: hers), on to her attackers (her own beginning of combat passed as her mode
     * says, Control stopping there); returns her press's event. */
    private fun DeviceSim.aliceToAttackers(mode: ResponseMode = ResponseMode.AutoSkip): GameEvent {
        val a = device(alice)
        if (mode != a.settings.mode) { a.settings(PlaySettings(mode = mode, assume = AssumeResolves.Always)); settle() }
        val press = assertIs<GameDevice.Acted.Sent>(a.act(Input.PassPriority(alice))).event
        settle()
        if (mode == ResponseMode.FullControl) {
            assertEquals(TurnStep.BeginningOfCombat, a.model.engine.turn.step, "Control stops at her beginning of combat")
            assertIs<GameDevice.Acted.Sent>(a.act(Input.PassPriority(alice)))
            settle()
        }
        assertEquals(TurnStep.DeclareAttackers, a.model.engine.turn.step, "attackers awaited: ${a.status}")
        assertEquals(MainPress.ToCombat, press.press)
        return press
    }

    private fun DeviceSim.aliceStages(n: Int): List<Attack> {
        val a = device(alice)
        val attacks = creatures(alice).take(n).map { Attack(it, TargetRef.Player(bob)) }
        assertEquals(n, attacks.size, "Alice has $n Pups")
        for (i in 1..n) {
            assertTrue(a.table(listOf(TableChange.AttackDraft(a.model.table.attackDraft, attacks.take(i)))).let { it is GameDevice.Acted.Sent || it == GameDevice.Acted.Kept })
            settle()
        }
        return attacks
    }

    private fun DeviceSim.assertAliceInMain1(press: GameEvent) {
        val a = device(alice)
        a.playToStop()
        assertEquals(press.parentId, a.session.tip, "just before her To combat: ${a.viewState()}")
        assertTrue(atMain(alice), "her Main 1 with priority: ${a.model.engine.turn}")
        assertNull(a.model.table.attackDraft, "nothing staged on her table")
        assertNull(device(bob).model.table.attackDraft, "nothing staged on Bob's table")
    }

    // HIS-275, HIS-273, HIS-085: two attackers staged go in one Undo, back to just before her To combat in her Main 1, free
    // (her beginning of combat passed by Auto-skip is no point)
    @Test
    fun twoStagedAttackersGoInOneUndo() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val press = sim.aliceToAttackers()
        sim.aliceStages(2)
        assertEquals(GameDevice.Undo.Free(press.parentId), sim.device(sim.alice).undoTap())
        sim.settle()
        sim.assertAliceInMain1(press)
    }

    // HIS-275, HIS-273, HIS-085: after her attack (Bob's blocks awaited) one Undo goes to just before her To combat
    @Test
    fun undoAfterAttackGoesBeforeToCombat() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val press = sim.aliceToAttackers()
        val attacks = sim.aliceStages(1)
        val a = sim.device(sim.alice)
        assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(sim.alice, attacks), table = listOf(TableChange.AttackDraft(attacks, null))))
        sim.settle(only = listOf(sim.alice))
        assertEquals(press.parentId, a.undoTarget())
        assertEquals(GameDevice.Undo.Free(press.parentId), a.undoTap())
        sim.settle()
        sim.assertAliceInMain1(press)
    }

    // HIS-275, HIS-273, HIS-119: in Control her Undo while staging goes to her priority at beginning of combat ("You went to
    // attackers"), the next to her Main 1
    @Test
    fun inControlUndoGoesToBeginningOfCombatThenMain1() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val press = sim.aliceToAttackers(ResponseMode.FullControl)
        val a = sim.device(sim.alice)
        val boc = sim.server.line().last { e -> UndoEntries.ownPass(e, sim.alice) && sim.server.stateAt(e.parentId).engine.turn.step == TurnStep.BeginningOfCombat }
        assertEquals(ResponseMode.FullControl, boc.mode)
        sim.aliceStages(1)
        assertEquals(mapOf(boc.id to EntryStep.Attackers), a.entries())
        assertEquals(GameDevice.Undo.Free(boc.parentId), a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(boc.parentId, a.session.tip)
        assertEquals(TurnStep.BeginningOfCombat, a.model.engine.turn.step)
        assertNull(a.model.table.attackDraft)
        assertEquals(GameDevice.Undo.Free(press.parentId), a.undoTap())
        sim.settle()
        sim.assertAliceInMain1(press)
    }

    // TRN-057, HIS-084: an End turn from Main 1 (it attacks with nothing) still undoes to its start
    @Test
    fun endTurnFromMain1StillUndoesToItsStart() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val a = sim.device(sim.alice)
        val start = a.session.tip
        a.endTurn(sim.now)
        sim.settle(only = listOf(sim.alice))
        assertEquals(start, a.undoTarget())
    }

    /** Bob away: Alice attacks with a Pup and assumes Bob blocks it with one of his; returns the attack and the assumption. */
    private fun DeviceSim.aliceAssumesBlocks(): Pair<GameEvent, GameEvent> {
        load(bob)
        val a = device(alice)
        a.act(Input.PassPriority(alice))
        settle(only = listOf(alice))
        val attacker = creatures(alice).first()
        val attack = assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, listOf(Attack(attacker, TargetRef.Player(bob)))))).event
        settle(only = listOf(alice))
        assertEquals(GameDevice.Offer.AssumeBlockers, assertIs<GameDevice.Status.Waiting>(a.status).offer)
        val blocker = a.model.engine.battlefield.first { a.model.engine.obj(it)?.controller == bob }
        val assumed = assertIs<GameDevice.Acted.Sent>(a.assume(listOf(Block(blocker, attacker)))).event
        settle(only = listOf(alice))
        return attack to assumed
    }

    // HIS-276 (owner 2026-12-04, question B): after Alice assumed Bob's blocks, Undo takes back only that assumption: she is
    // placing his blocks again (none placed), her attack kept, free
    @Test
    fun undoAfterAssumedBlocksGoesBackToPlacingThem() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val (attack, assumed) = sim.aliceAssumesBlocks()
        val a = sim.device(sim.alice)
        assertEquals(assumed.parentId, a.undoTarget())
        assertEquals(GameDevice.Undo.Free(assumed.parentId), a.undoTap())
        sim.settle(only = listOf(sim.alice))
        assertEquals(GameDevice.Offer.AssumeBlockers, assertIs<GameDevice.Status.Waiting>(a.status).offer, "placing his blocks again")
        assertTrue(a.session.events.any { it.id == attack.id }, "her attack kept")
        assertTrue(a.model.engine.combat?.attackers.orEmpty().isNotEmpty())
        // While she places them, Undo takes back her attack (to before her To combat, HIS-275)
        assertNotEquals(assumed.parentId, a.undoTarget())
        assertTrue(a.session.events.indexOfFirst { it.id == a.undoTarget() } < a.session.events.indexOfFirst { it.id == attack.id })
    }

    // HIS-276, HIS-202: once Bob has seen her assumed blocks, her undo of them needs his approval
    @Test
    fun undoAfterTheDefenderSawTheAssumptionIsARequest() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val (_, assumed) = sim.aliceAssumesBlocks()
        sim.server.seen(sim.bob, assumed.id)
        sim.device(sim.alice).revision(emptyList(), org.asyncttwiz.protocol.EngineUpdate(localHeads = sim.server.heads.mapKeys { it.key.value }))
        assertEquals(GameDevice.Undo.Request(assumed.parentId, "confirmed"), sim.device(sim.alice).undo())
    }

    // HIS-277, HIS-273 (owner 2026-12-04): Alice's Hollow Brute (trample) is blocked by Bob's two Pups; with her damage division
    // open her Undo lands just after the blocks, at her priority before her pass into the damage step ("You went to damage"),
    // free, the blocks kept
    @Test
    fun attackersUndoWithTheDivisionOpenLandsAfterTheBlocksFree() {
        val sim = DeviceSim(EngineGames(13, List(40) { if (it % 2 == 0) brute else hum } to List(40) { if (it % 3 == 2) hum else pup }))
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        val a = sim.device(alice); val b = sim.device(bob)
        a.act(Input.PassPriority(alice))
        sim.settle()
        val attacker = a.model.engine.battlefield.first { a.model.engine.obj(it)?.controller == alice }
        assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, listOf(Attack(attacker, TargetRef.Player(bob))))))
        sim.settle()
        // Bob to his blockers (confirming her assumption of his pass, or passing), then both his Pups block
        b.act(Input.PassPriority(bob))
        sim.settle(); b.playToStop()
        val pups = sim.creatures(bob).take(2)
        assertEquals(2, pups.size, "Bob's two Pups")
        assertIs<GameDevice.Acted.Sent>(b.act(Input.DeclareBlockers(bob, pups.map { Block(it, attacker) })))
        sim.settle()
        // Alice passes after the blocks; Bob's pass takes the game to the damage, her division open
        repeat(4) {
            if (a.model.engine.pending == null && a.model.engine.priority.holder == alice) { a.act(Input.PassPriority(alice)); sim.settle() }
            if (b.status is GameDevice.Status.Stopped || b.model.engine.priority.holder == bob && b.status == GameDevice.Status.YourMove) {
                b.act(Input.PassPriority(bob)); sim.settle()
            }
        }
        a.playToStop()
        val d = assertIs<arcanum.engine.decision.Decision>(a.model.engine.pending?.decision, "her division open: ${a.status}")
        assertEquals(alice, d.player)
        val entry = sim.server.line().last { e -> UndoEntries.ownPass(e, alice) && sim.server.stateAt(e.parentId).engine.turn.step == TurnStep.DeclareBlockers }
        assertEquals(mapOf(entry.id to EntryStep.Damage), a.entries().filterValues { it == EntryStep.Damage })
        assertEquals(GameDevice.Undo.Free(entry.parentId), a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(entry.parentId, a.session.tip)
        assertEquals(TurnStep.DeclareBlockers, a.model.engine.turn.step)
        assertEquals(alice, a.model.engine.priority.holder)
        assertEquals(2, a.model.engine.combat?.blockers.orEmpty().size, "the blocks kept: ${a.model.engine.combat}")
    }

    /** Alice starts with ten cards in [mode], both keep; she plays her first turn on to her cleanup discard (Control: her own
     * passes tapped, "To end step" from her Main 2; else her End turn from her Main 1). */
    private fun DeviceSim.toAlicesDiscard(mode: ResponseMode): String {
        start(alice, mode, handSizes = mapOf(alice to 10))
        for (p in listOf(alice, bob)) { device(p).act(keep(p)); settle() }
        catchUp(alice)
        val a = device(alice)
        val before = a.session.tip
        if (mode != ResponseMode.FullControl) {
            assertTrue(atMain(alice), "Alice's first Main 1: ${a.status}")
            a.endTurn(now); settle()
        }
        repeat(40) {
            a.playToStop()
            val d = a.model.engine.pending
            if (d != null && UndoEntries.stepOf(d.continuation) == EntryStep.Cleanup) return before
            (a.status as? GameDevice.Status.Stopped)?.let { a.act(it.assumed); settle(); return@repeat }
            if (a.model.engine.priority.holder == alice && a.status == GameDevice.Status.YourMove) a.act(Input.PassPriority(alice))
            settle()
        }
        error("no discard: ${a.status} ${a.model.engine.turn}")
    }

    // HIS-278, HIS-273, HIS-119 (owner 2026-12-04): in Control, Alice's Undo with her cleanup discard open lands at her end step
    // priority, before her pass into the cleanup ("You went to cleanup"), free
    @Test
    fun controlDiscardUndoLandsAtTheEndStep() {
        val sim = pups()
        sim.toAlicesDiscard(ResponseMode.FullControl)
        val alice = sim.alice
        val a = sim.device(alice)
        val entry = sim.server.line().last { e -> UndoEntries.ownPass(e, alice) && sim.server.stateAt(e.parentId).engine.turn.step == TurnStep.End }
        assertEquals(EntryStep.Cleanup, a.entries()[entry.id])
        assertEquals(GameDevice.Undo.Free(entry.parentId), a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(entry.parentId, a.session.tip)
        assertEquals(TurnStep.End, a.model.engine.turn.step)
        assertEquals(alice, a.model.engine.priority.holder)
    }

    // HIS-278, TRN-057: with her End turn under way the discard's Undo still goes to before her End turn
    @Test
    fun endTurnDiscardUndoStillGoesBeforeEndTurn() {
        val sim = pups()
        val before = sim.toAlicesDiscard(ResponseMode.AutoSkip)
        assertEquals(before, sim.device(sim.alice).undoTarget())
    }
}
