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
import kotlin.test.assertNotNull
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
            if (inHand(d.model, p, "Forest") > 0) { assertIs<GameDevice.Acted.Sent>(d.act(Input.PlayLand(p, hand(d.model, p, "Forest")))); settle() }
            val creatures = listOf(pup, brute, tollward, duelist)
            while (creatures.sumOf { inHand(d.model, p, it) } > 0) {
                val name = creatures.first { inHand(d.model, p, it) > 0 }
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
        s.battlefield.filter { s.obj(it)?.controller == p && s.obj(it)?.definition?.faces?.first()?.name in setOf(pup, brute, duelist, tollward, mule) } }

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
        assertTrue(sim.device(sim.alice).entries().values.none { it == EntryStep.Attackers }, "her Auto-skip pass at beginning of combat is no point")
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

    /** Alice's [attackerName] attacks, Bob's two Pups block it; Alice passes after the blocks ([early]: her early answer first,
     * STK-034), Bob passes: her division open. Returns the sim. */
    private fun toDivision(attackerName: String, early: Boolean = false, blocker: String = pup): DeviceSim {
        val sim = DeviceSim(EngineGames(13, List(40) { if (it % 2 == 0) attackerName else hum } to List(40) { if (it % 3 == 2) hum else blocker }))
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        val a = sim.device(alice); val b = sim.device(bob)
        a.act(Input.PassPriority(alice))
        sim.settle()
        val attacker = a.model.engine.battlefield.first { a.model.engine.obj(it)?.controller == alice }
        assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, listOf(Attack(attacker, TargetRef.Player(bob))))))
        sim.settle()
        if (early) {
            a.playToStop()
            assertIs<GameDevice.Acted.Sent>(a.earlyAnswer("k", EarlyAnswer(alice, "k", arcanum.engine.decision.Answer.YesNo(true))))
            sim.settle()
        }
        // Bob to his blockers (confirming her assumption of his pass, or passing), then both his Pups block
        b.act(Input.PassPriority(bob))
        sim.settle(); b.playToStop()
        val pups = sim.creatures(bob).take(2)
        assertEquals(2, pups.size, "Bob's two blockers")
        assertIs<GameDevice.Acted.Sent>(b.act(Input.DeclareBlockers(bob, pups.map { Block(it, attacker) })))
        sim.settle()
        passToDivision(sim)
        return sim
    }

    /** Both pass on until Alice's division is open. */
    private fun passToDivision(sim: DeviceSim) {
        val alice = sim.alice; val bob = sim.bob
        val a = sim.device(alice); val b = sim.device(bob)
        repeat(6) {
            (a.status as? GameDevice.Status.Stopped)?.let { a.act(it.assumed); sim.settle() }
            if (a.model.engine.pending == null && a.model.engine.priority.holder == alice && a.status == GameDevice.Status.YourMove) { a.act(Input.PassPriority(alice)); sim.settle() }
            if (b.status is GameDevice.Status.Stopped || b.model.engine.priority.holder == bob && b.status == GameDevice.Status.YourMove) {
                b.act(Input.PassPriority(bob)); sim.settle()
            }
        }
        a.playToStop()
        val d = assertIs<arcanum.engine.decision.Decision>(a.model.engine.pending?.decision, "her division open: ${a.status}")
        assertEquals(alice, d.player)
    }

    /** Alice's own pass that took the game on into the damage step: her last in [step]. */
    private fun DeviceSim.alicesEntryIn(step: TurnStep, firstStrike: Boolean = false) = server.line().last { e ->
        UndoEntries.ownPass(e, alice) && server.stateAt(e.parentId).engine.let { it.turn.step == step && (it.combat?.firstStrikeStep == true) == firstStrike }
    }

    // HIS-277, HIS-273 (owner 2026-12-04): Alice's Hollow Brute (trample) is blocked by Bob's two Pups; with her damage division
    // open her Undo lands just after the blocks, at her priority before her pass into the damage step ("You went to damage"),
    // free, the blocks kept
    @Test
    fun attackersUndoWithTheDivisionOpenLandsAfterTheBlocksFree() {
        val sim = toDivision(brute)
        val alice = sim.alice
        val a = sim.device(alice)
        val entry = sim.alicesEntryIn(TurnStep.DeclareBlockers)
        assertEquals(mapOf(entry.id to EntryStep.Damage), a.entries().filterValues { it == EntryStep.Damage })
        assertEquals(GameDevice.Undo.Free(entry.parentId), a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(entry.parentId, a.session.tip)
        assertEquals(TurnStep.DeclareBlockers, a.model.engine.turn.step)
        assertEquals(alice, a.model.engine.priority.holder)
        assertEquals(2, a.model.engine.combat?.blockers.orEmpty().size, "the blocks kept: ${a.model.engine.combat}")
    }

    // HIS-277, STK-034: her early answer given before her pass into the damage step stays when her Undo goes back there
    @Test
    fun anEarlyAnswerBeforeTheEntryStays() {
        val sim = toDivision(brute, early = true)
        val a = sim.device(sim.alice)
        val entry = sim.alicesEntryIn(TurnStep.DeclareBlockers)
        assertEquals(GameDevice.Undo.Free(entry.parentId), a.undoTap())
        sim.settle()
        assertTrue(sim.server.line().any { e -> e.table.any { it is TableChange.EarlyAnswered } }, "her early answer stands")
        assertTrue(a.model.table.earlyAnswers.containsKey("k"))
    }

    // HIS-273, HIS-274, HIS-087: once Alice divided the damage, Bob's Undo back to just after her attack (his blocks went with it)
    // needs her approval: her division is her real input
    @Test
    fun defendersUndoAfterTheAttackerDividedIsARequest() {
        val sim = toDivision(brute)
        val alice = sim.alice; val bob = sim.bob
        val a = sim.device(alice)
        val division = Engine.options(a.model.engine, alice, EnginePreferences.of(a.model.engine)).filterIsInstance<Input.Answer>().first()
        assertIs<GameDevice.Acted.Sent>(a.act(division))
        sim.settle()
        val b = sim.device(bob)
        b.playToStop()
        val line = sim.server.line()
        val attack = line.indexOfLast { e -> e.engine?.steps?.firstOrNull()?.input is Input.DeclareAttackers }
        val blocks = line.indexOfLast { e -> e.author == bob.value && e.engine?.steps?.firstOrNull()?.input is Input.DeclareBlockers }
        val undo = assertIs<GameDevice.Undo.Request>(b.undo())
        // Just after her attack: before his pass after it, or (his pass folded into her attack, nobody could avoid it) just
        // before his declaration
        val target = line.indexOfFirst { it.id == undo.target }
        assertTrue(target in attack until blocks, "$target in $attack..$blocks")
        assertEquals("otherPlayersInput", undo.reason)
    }

    private val duelist = Cards.invent("Hollow Duelist", "{0}", "Creature — Warrior", "Double strike, trample", "4/4")

    // HIS-277, CR 510.4: Alice's Hollow Duelist (double strike, trample) divides in the first-strike damage step, then again in
    // the regular one: Undo there lands at her priority in the first-strike damage step
    @Test
    fun firstStrikeThenRegularDivisionUndoLandsInTheFirstStrikeStep() {
        val sim = toDivision(duelist, blocker = brute)
        val alice = sim.alice
        val a = sim.device(alice)
        assertTrue(a.model.engine.combat?.firstStrikeStep == true, "the first-strike division first")
        val division = Engine.options(a.model.engine, alice, EnginePreferences.of(a.model.engine)).filterIsInstance<Input.Answer>().first()
        assertIs<GameDevice.Acted.Sent>(a.act(division))
        sim.settle()
        if (a.model.engine.pending == null) passToDivision(sim)
        assertTrue(a.model.engine.combat?.firstStrikeStep != true, "the regular division now")
        val dump = sim.server.line().takeLast(8).joinToString("\n") { e -> "${e.id} ${sim.server.stateAt(e.parentId).engine.let { "${it.turn.step} fs=${it.combat?.firstStrikeStep}" }} " +
            "${e.engine?.steps?.map { st -> "${st.input.toString().take(40)}/${st.assumedBy}" }?.take(5)} moves=${e.engine?.changes.orEmpty().any { it is arcanum.engine.change.Change.Step || it is arcanum.engine.change.Change.Combat }}" }
        // Her priority in the first-strike step: her own pass there, or (folded into her first division's event by her mode) just
        // before that event
        val undo = assertIs<GameDevice.Undo.Free>(a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(undo.target, a.session.tip)
        assertEquals(TurnStep.CombatDamage, a.model.engine.turn.step, dump + "\n" + a.recentRecord(12).joinToString("\n"))
        assertTrue(a.model.engine.combat?.firstStrikeStep == true, "back in the first-strike damage step: ${a.model.engine.combat}")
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

    /** Alice attacks with Bob present and her phone waiting for his pass after it (her Assume resolves Never): Bob holds priority
     * after the attack at the head. Returns the attack. */
    private fun DeviceSim.bobAfterTheAttackAtTheHead(): GameEvent {
        device(alice).settings(PlaySettings(mode = ResponseMode.AutoSkip, assume = AssumeResolves.Never))
        settle()
        val attack = aliceAttacks()
        val b = device(bob)
        b.playToStop()
        assertEquals(GameDevice.Status.YourMove, b.status, "Bob's priority after the attack")
        assertEquals(TurnStep.DeclareAttackers, b.model.engine.turn.step)
        return attack
    }

    // HIS-107, HIS-274 (review 2026-12-05): an Undo tapped right after To blockers, while that pass is still on its way, waits for
    // it and lands just after the attack (not at his previous action, a request)
    @Test
    fun aQueuedUndoRightAfterToBlockersGoesAfterTheAttack() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val attack = sim.bobAfterTheAttackAtTheHead()
        val b = sim.device(sim.bob)
        val landing = b.session.tip
        val pass = assertIs<GameDevice.Acted.Sent>(b.act(Input.PassPriority(sim.bob))).event
        assertEquals(landing, pass.parentId)
        assertIs<GameDevice.Undo.Queued>(b.undoTap())
        sim.settle()
        sim.assertBobJustAfterTheAttack(attack, landing)
        assertTrue(b.recentRecord(40).any { "undo queued after the player's own steps goes to $landing" in it }, b.recentRecord(40).joinToString("\n"))
    }

    // HIS-208, HIS-274 (review 2026-12-05): while Bob's own staging is still on its way, Undo's point (the one the Undo dialog opens
    // at) is already just after the attack
    @Test
    fun undosPointWithTheStagingOnItsWayIsTheEntry() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val attack = sim.aliceAttacks()
        sim.bobToBlockers()
        val entry = sim.bobsEntry()
        val b = sim.device(sim.bob)
        val attacker = (attack.engine!!.steps.first().input as Input.DeclareAttackers).attacks.single().attacker
        assertIs<GameDevice.Acted.Sent>(b.table(listOf(TableChange.BlockDraft(null, listOf(Block(sim.creatures(sim.bob).first(), attacker))))))
        assertTrue(b.session.pending.isNotEmpty(), "the staging on its way")
        assertEquals(entry.parentId, b.undoTarget())
        assertEquals(mapOf(entry.id to EntryStep.Blockers), b.entries())
    }

    // CMB-081, CMB-082, HIS-274 (Q9): Bob stopped at Alice's assumed blocks behind the head stages his own block there (kept on his
    // device); his Undo back to just after the attack drops it on both devices
    @Test
    fun stagingKeptBehindTheHeadGoesWithTheUndo() {
        val sim = pups()
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        sim.load(bob)
        val a = sim.device(alice)
        a.act(Input.PassPriority(alice))
        sim.settle(only = listOf(alice))
        val attacker = sim.creatures(alice).first()
        a.act(Input.DeclareAttackers(alice, listOf(Attack(attacker, TargetRef.Player(bob)))))
        sim.settle(only = listOf(alice))
        assertIs<GameDevice.Acted.Sent>(a.assume())
        sim.settle(only = listOf(alice))
        val b = sim.load(bob)
        b.play()
        while (true) {
            b.playToStop()
            val stop = assertIs<GameDevice.Status.Stopped>(b.status)
            if (stop.assumed is Input.DeclareBlockers) break
            b.act(stop.assumed)
        }
        sim.settle(only = listOf(bob))
        val blocks = listOf(Block(sim.creatures(bob).first(), attacker))
        // Behind the head the staging stays on his device (the table keeps it, CMB-081): nothing goes out
        assertEquals(GameDevice.Acted.Kept, b.table(listOf(TableChange.BlockDraft(b.model.table.blockDraft, blocks))))
        val entry = sim.bobsEntry()
        assertEquals(GameDevice.Undo.Free(entry.parentId), b.undo())
        sim.settle()
        b.playToStop()
        assertNull(b.model.table.blockDraft, "dropped on his device")
        assertNull(sim.server.state().table.blockDraft, "nothing staged on the server")
    }

    private val mule = Cards.invent("Stubborn Mule", "{0}", "Creature — Ox", "You may choose not to untap this creature during your untap step.", "2/2")

    // HIS-278 (owner 2026-12-04): Alice's Stubborn Mule attacked (tapped); in her next untap step her untap choice is open; her
    // Undo lands at her last priority in Bob's turn, before her pass into her turn ("You went to your turn"), free
    @Test
    fun untapChoiceUndoLandsAtYourLastPassInTheirTurnFree() {
        val sim = DeviceSim(EngineGames(17, List(40) { if (it % 2 == 0) mule else hum } to List(40) { if (it % 2 == 0) "Forest" else hum }))
        sim.start(sim.alice, ResponseMode.FullControl)
        val alice = sim.alice; val bob = sim.bob
        for (p in listOf(alice, bob)) { sim.device(p).act(sim.keep(p)); sim.settle() }
        val a = sim.device(alice); val b = sim.device(bob)
        fun step(until: () -> Boolean) {
            repeat(200) {
                if (until()) return
                for (d in listOf(a, b)) {
                    d.playToStop()
                    val s = d.status
                    val e0 = d.model.engine
                    when {
                        s is GameDevice.Status.Stopped -> d.act(s.assumed)
                        // Bob plays a Forest in each of his turns: his hand stays at seven, no cleanup discard of his
                        s == GameDevice.Status.YourMove && d.me == bob && e0.pending == null && e0.priority.holder == bob && e0.turn.active == bob &&
                            e0.turn.step == TurnStep.PrecombatMain && (e0.turn.landsPlayed[bob] ?: 0) == 0 && inHand(d.model, bob, "Forest") > 0 ->
                            d.act(Input.PlayLand(bob, hand(d.model, bob, "Forest")))
                        s == GameDevice.Status.YourMove && d.model.engine.pending == null && d.model.engine.priority.holder == d.me -> {
                            val e = d.model.engine
                            val cast = if (e.turn.active == d.me && e.turn.step == TurnStep.PrecombatMain && e.turn.number == 1 && inHand(d.model, d.me, mule) > 0)
                                Input.Cast(d.me, hand(d.model, d.me, mule)) else null
                            if (cast != null) d.act(cast, follow = first(d.me)) else d.act(Input.PassPriority(d.me))
                        }
                        s == GameDevice.Status.YourMove && d.model.engine.pending == null && d.model.engine.priority.holder == null && d.me == alice &&
                            d.model.engine.turn.step == TurnStep.DeclareAttackers -> {
                            val mules = d.model.engine.battlefield.filter { d.model.engine.obj(it)?.controller == alice && d.model.engine.obj(it)?.definition?.faces?.first()?.name == mule }
                            d.act(Input.DeclareAttackers(alice, mules.map { Attack(it, TargetRef.Player(bob)) }))
                        }
                        s == GameDevice.Status.YourMove && d.model.engine.pending == null && d.model.engine.priority.holder == null && d.me == bob ->
                            d.act(Input.DeclareBlockers(bob, emptyList()))
                        s == GameDevice.Status.YourMove && d.model.engine.pending?.decision?.player == d.me && d.me == bob ->
                            d.act(Engine.options(d.model.engine, bob, EnginePreferences.of(d.model.engine)).filterIsInstance<Input.Answer>().first())
                    }
                    sim.settle()
                    if (until()) return
                }
            }
            error("not reached: ${a.status} ${a.model.engine.turn}")
        }
        step { a.model.engine.pending?.let { UndoEntries.stepOf(it.continuation) } == EntryStep.Untap }
        val entry = sim.server.line().last { e -> UndoEntries.ownPass(e, alice) && sim.server.stateAt(e.parentId).engine.turn.active == bob }
        assertEquals(EntryStep.Untap, a.entries()[entry.id])
        assertEquals(GameDevice.Undo.Free(entry.parentId), a.undoTap())
        sim.settle()
        a.playToStop()
        assertEquals(entry.parentId, a.session.tip)
        assertEquals(bob, a.model.engine.turn.active, "back in Bob's turn")
        assertEquals(alice, a.model.engine.priority.holder)
    }

    private val tollward = Cards.invent("Hollow Tollward", "{0}", "Creature — Spirit",
        "As long as this creature is attacking, creatures can't block unless their controller pays {1} for each of those creatures.", "2/3")

    // HIS-274, HIS-085 (CR 509.1d): Alice's Hollow Tollward attacks; Bob blocks with a Pup and his block's cost waits for his
    // payment: Undo with it open lands just after the attack, free, nothing declared
    @Test
    fun undoWithABlockCostOpenGoesAfterTheAttack() {
        val sim = DeviceSim(EngineGames(19, List(40) { if (it % 2 == 0) tollward else hum } to List(40) { if (it % 2 == 0) "Forest" else pup }))
        sim.toAlicesThirdTurn()
        val alice = sim.alice; val bob = sim.bob
        val a = sim.device(alice); val b = sim.device(bob)
        a.act(Input.PassPriority(alice))
        sim.settle()
        val attacker = a.model.engine.battlefield.first { a.model.engine.obj(it)?.controller == alice && a.model.engine.obj(it)?.definition?.faces?.first()?.name == tollward }
        val attack = assertIs<GameDevice.Acted.Sent>(a.act(Input.DeclareAttackers(alice, listOf(Attack(attacker, TargetRef.Player(bob)))))).event
        sim.settle()
        b.act(Input.PassPriority(bob))
        sim.settle(); b.playToStop()
        val entry = sim.bobsEntry()
        // In Control his payment isn't made by itself (Auto-skip answers a one-answer question for him)
        b.settings(PlaySettings(mode = ResponseMode.FullControl))
        sim.settle()
        assertIs<GameDevice.Acted.Sent>(b.act(Input.DeclareBlockers(bob, listOf(Block(sim.creatures(bob).first(), attacker)))))
        sim.settle()
        val open = assertNotNull(b.model.engine.pending, "his block's cost waits for him")
        assertEquals(EntryStep.Blockers, UndoEntries.stepOf(open.continuation))
        assertEquals(entry.parentId, b.undoTarget())
        assertEquals(GameDevice.Undo.Free(entry.parentId), b.undoTap())
        sim.settle()
        sim.assertBobJustAfterTheAttack(attack, entry.parentId)
        assertTrue(b.model.engine.combat?.blockers.isNullOrEmpty(), "nothing declared")
    }
}
