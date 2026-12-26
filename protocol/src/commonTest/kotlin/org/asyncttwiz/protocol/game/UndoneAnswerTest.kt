package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.asyncttwiz.protocol.GameAction

/**
 * HIS-297 (owner, 2026-12-24: "discarded rounds come back when the other player undoes his response and nothing else happened"): an answer that left the other
 * player's line, undone while they did nothing since but pass, brings that line back as it was: inside a repeat and in ordinary play, whoever was away
 * and whatever crossed on the wire.
 */
internal class UndoneAnswerTest : MacroTable() {
    private val boon = Cards.invent("Opal Boon", "{0}", "Instant", "You gain 1 life.")
    private val insight = Cards.invent("Opal Insight", "{0}", "Instant", "Draw a card.")
    private val tribute = Cards.invent("Opal Tribute", "{0}", "Instant", "Each player sacrifices a creature.")
    private val litter = Cards.invent("Opal Litter", "{0}", "Artifact", "{0}: Target opponent creates two 1/1 white Dog creature tokens.")

    /** Alice at her main phase holding Cubs, Bob holding [answer]s; both at the table. */
    private fun table(answer: String, alice: List<String> = List(33) { pup }, needed: List<String> = listOf(pup, pup, pup)): DeviceSim =
        game(alice, needed, bob = List(30) { answer }, hand = 7)

    /** Alice casts [name] and goes on with Bob's passes assumed. */
    private fun casts(sim: DeviceSim, name: String) {
        val alices = sim.device(sim.alice)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(sim.alice, alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == name })), "${alices.recentRecord(5)}")
        sim.settle()
    }

    private fun onTable(sim: DeviceSim, name: String): Int = sim.server.state().let { m -> m.engine.battlefield.count { Macros.nameOf(m, it) == name } }

    /** How Alice's line ended before Bob's answer, and her board there. */
    private class Line(val events: List<String>, val board: GameModel)

    private fun line(sim: DeviceSim) = Line(sim.server.line().map { it.id }, sim.server.state())

    /** [line] stands again: the same events, Alice at their end on the same board, Bob at his decision [at] again. */
    private fun standsAgain(sim: DeviceSim, line: Line, at: GameEvent) {
        assertEquals(line.events, sim.server.line().map { it.id }, "why not: ${sim.server.away}")
        assertEquals(line.events.last(), sim.device(sim.alice).session.localHead, "${sim.device(sim.alice).recentRecord(8)}")
        assertTrue(sim.device(sim.alice).model.sameAs(line.board))
        assertEquals(at.id, bobAt(sim).id)
        sound(sim)
    }

    // HIS-297, HIS-097, STK-252, HIS-279 (owner, 2026-12-24): Bob responds in the third round of Alice's repeat and takes it back: all five rounds stand again, her bar says how the repeat ended
    // as before, and he is at the same point of the third round. He can do so again, there or elsewhere, and in the end resolve everything
    @Test
    fun aResponseUndoneInARepeatBringsItsRoundsBack() {
        val sim = repeatedWhileAway(5, ResponseMode.FullControl)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        val whole = line(sim)
        bobs.playToStop()
        assertTrue(bobs.macro(MacroCommand.Skip(2)))
        for (round in listOf(3, 3, 4)) {
            if (bobAt(sim).macro!!.round != round) assertTrue(bobs.macro(MacroCommand.Skip(1)))
            val at = bobAt(sim)
            assertEquals(round, at.macro!!.round)
            bobCasts(sim, snare, altar)
            sim.settle()
            assertEquals("Bob responded in round $round of 5", ended(sim))
            assertTrue(sim.server.line().none { it.id == whole.events.last() })
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            sim.settle()
            standsAgain(sim, whole, at)
            assertEquals("Repeated 5 times", ended(sim))
            assertNull(alices.macroShown()?.run?.rest, "nothing is left of it")
            // Every choice is asked of her again, as after her rounds before: for what this phone did, not for another device of hers (STK-277)
            assertTrue(sim.alice in alices.model.engine.askedEveryChoice)
            assertEquals(alices.settings.mode to false, alices.mode to alices.askedElsewhere, "${alices.recentRecord(5)}")
        }
        assertEquals(3, sim.rewinds)
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        catchUp(sim, sim.bob); sim.settle()
        assertEquals(sim.server.head, sim.server.heads[sim.bob])
        // The next thing done begins a new line, as after any undo (HIS-042)
        activate(sim, altar, answers(sim, pup))
        assertEquals(sim.server.lines, sim.server.line().mapNotNull { it.startsLine }.last())
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // HIS-297, HIS-097, HIS-084 (owner, 2026-12-24): the same in ordinary play: Alice cast two Cubs, Bob answers the first with a Boon, which resolves as both pass; undone, her second Cub
    // is on the table again and the game goes on from there
    @Test
    fun soItIsInOrdinaryPlay() {
        val sim = table(boon)
        val bobs = sim.device(sim.bob)
        val life = life(sim, sim.bob)
        repeat(2) { casts(sim, pup) }
        assertTrue(mainOf(sim, sim.alice), "${sim.device(sim.alice).recentRecord(5)}")
        assertEquals(2, onTable(sim, pup))
        val whole = line(sim)
        val at = bobAt(sim)
        bobCasts(sim, boon)
        sim.settle()
        // Whoever is to pass over the Boon does, and nothing more
        repeat(4) {
            for (d in listOf(sim.device(sim.alice), bobs)) if (life(sim, sim.bob) == life && d.status == GameDevice.Status.YourMove) {
                assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(d.me)), "${d.recentRecord(5)}"); sim.settle()
            }
        }
        assertEquals(life + 1, life(sim, sim.bob), "his Boon resolved")
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undo(at.parentId))
        sim.settle()
        standsAgain(sim, whole, at)
        assertEquals(life, life(sim, sim.bob))
        catchUp(sim, sim.bob); sim.settle()
        casts(sim, pup)
        catchUp(sim, sim.bob); sim.settle()
        assertEquals(3, onTable(sim, pup))
        sound(sim)
    }

    // HIS-297, HIS-086, STK-252, STK-282 (owner, 2026-12-24): once Alice did something else after his answer, his Undo needs her approval, and her line stays away: she is at the point he
    // answered at. In a repeat her bar says how many rounds stand, and the rest is still offered once she has finished the round it came in
    @Test
    fun nothingComesBackOnceSheActed() {
        val sim = table(boon, List(18) { pup } + List(15) { boon }, listOf(pup, pup, boon))
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        repeat(2) { casts(sim, pup) }
        val end = sim.server.head
        val at = bobAt(sim)
        bobCasts(sim, boon)
        sim.settle()
        while (bobs.status == GameDevice.Status.YourMove) { assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob))); sim.settle() }
        casts(sim, boon)
        assertIs<GameDevice.Undo.Request>(bobs.undo(at.parentId))
        bobs.requestUndo(at.parentId); sim.settle()
        alices.answerRequest(accept = true); sim.settle()
        assertTrue(assertNotNull(sim.server.away).contains("came after the answer"), sim.server.away)
        assertTrue(sim.server.line().none { it.id == end })
        assertEquals(at.parentId, sim.server.heads[sim.bob])
        // The first Cub is still on its way, or in as her device assumes his pass again; the second is back in her hand
        assertEquals(1, onTable(sim, pup) + sim.server.state().engine.stack.size)
        sound(sim)

        val repeated = repeatedWhileAway(5, ResponseMode.FullControl, bob = List(30) { boon })
        val hers = repeated.device(repeated.alice)
        val his = repeated.device(repeated.bob)
        his.playToStop()
        assertTrue(his.macro(MacroCommand.Skip(2)))
        val point = bobAt(repeated)
        bobCasts(repeated, boon)
        repeated.settle()
        assertIs<GameDevice.Acted.Sent>(his.act(Input.PassPriority(repeated.bob))); repeated.settle()
        // She sacrifices the Cub over his Boon
        use(repeated, altar, follow = answers(repeated, pup))
        assertIs<GameDevice.Undo.Request>(his.undo(point.parentId))
        his.requestUndo(point.parentId); repeated.settle()
        hers.answerRequest(accept = true); repeated.settle()
        assertEquals("Stopped after 2 of 5: Bob responded, and that was undone", ended(repeated))
        assertEquals("Stopped after 2 of 5: Bob responded, and that was undone",
            Macros.ended(assertNotNull(repeated.server.line().last { it.macro != null }.macro), repeated.alice) { _ -> "Bob" }, "the game log")
        assertNull(hers.macroShown()?.run?.rest, "the third round isn't finished")
        resolve(repeated)
        activate(repeated, mender, answers(repeated))
        assertEquals(2, hers.macroShown()?.run?.rest, "${hers.recentRecord(6)}")
        sound(repeated)
    }

    // HIS-297, HIS-086 (owner, 2026-12-24): his Insight showed him a new card, so taking it back needs her approval; she gives it, having done nothing else, and her line stands again
    @Test
    fun anUndoSheApprovesBringsHerLineBackToo() {
        val sim = table(insight)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        repeat(2) { casts(sim, pup) }
        val whole = line(sim)
        val at = bobAt(sim)
        val held = names(sim, sim.bob).size
        bobCasts(sim, insight)
        sim.settle()
        repeat(4) {
            for (d in listOf(alices, bobs)) if (sim.server.state().engine.player(sim.bob).hand.size < held && d.status == GameDevice.Status.YourMove) {
                assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(d.me)), "${d.recentRecord(5)}"); sim.settle()
            }
        }
        assertEquals(held, sim.server.state().engine.player(sim.bob).hand.size, "the Insight drew a card")
        assertIs<GameDevice.Undo.Request>(bobs.undo(at.parentId))
        bobs.requestUndo(at.parentId); sim.settle()
        alices.answerRequest(accept = true); sim.settle()
        standsAgain(sim, whole, at)
    }

    // HIS-297, HIS-274, CMB-082 (owner, 2026-12-24): Alice attacked, assumed no blocks and is past the damage; Bob blocks, then goes back to just after her attack with his priority, before her
    // assumption of his pass there: her second main phase stands again, and he comes to the blocks anew
    @Test
    fun aBlockUndoneToJustAfterTheAttack() {
        val cards = listOf(gift, racer)
        val sim = game(cards + List(20) { pup }, cards, hand = 7)
        for (name in cards) cast(sim, name)
        activate(sim, gift) { null }
        catchUp(sim, sim.bob); sim.settle()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        val only = listOf(sim.alice)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice))); sim.settle(only = only)
        assertEquals(TurnStep.DeclareAttackers, alices.model.engine.turn.step, "${alices.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.DeclareAttackers(sim.alice, listOf(Attack(onField(alices.model, racer), TargetRef.Player(sim.bob)))))); sim.settle(only = only)
        // His passes and his blocks assumed, her own passes by hand, on to her second main phase
        repeat(8) {
            if (alices.model.engine.turn.step == TurnStep.PostcombatMain) return@repeat
            val acted = if (alices.status == GameDevice.Status.YourMove) alices.act(Input.PassPriority(sim.alice)) else alices.assume()
            assertIs<GameDevice.Acted.Sent>(acted, "${alices.status} ${alices.recentRecord(5)}"); sim.settle(only = only)
        }
        assertEquals(TurnStep.PostcombatMain, alices.model.engine.turn.step, "${alices.status} ${alices.recentRecord(5)}")
        assertEquals(19, life(sim, sim.bob))
        val whole = line(sim)
        val attack = sim.server.line().first { e -> e.engine?.steps.orEmpty().any { it.input is Input.DeclareAttackers } }
        sim.settle(only = listOf(sim.bob))
        repeat(5) {
            val assumed = (bobs.status as? GameDevice.Status.Stopped)?.assumed
            if (assumed is Input.PassPriority) { bobs.act(assumed); bobs.playToStop() }
        }
        val blocks = bobAt(sim)
        assertIs<Input.DeclareBlockers>(assertIs<GameDevice.Status.Stopped>(bobs.status).assumed)
        val spirit = bobs.model.engine.battlefield.first { bobs.model.engine.obj(it)?.controller == sim.bob }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.DeclareBlockers(sim.bob, listOf(Block(spirit, onField(bobs.model, racer)))))); sim.settle()
        assertEquals(20, life(sim, sim.bob))
        val back = assertIs<GameDevice.Undo.Free>(bobs.undo()).target
        sim.settle()
        assertEquals(TurnStep.DeclareAttackers, sim.server.stateAt(back).engine.turn.step)
        assertTrue(whole.events.indexOf(back) in whole.events.indexOf(attack.id) until whole.events.indexOf(blocks.id), "from his attack stop to the blocks: $back")
        standsAgain(sim, whole, sim.server.line().first { it.parentId == back })
    }

    // HIS-297, HIS-095 (owner, 2026-12-24): Alice's phone closed for all of it: opened again she is where she was, whether she comes back after the undo or in between, having seen his response
    @Test
    fun aliceAwayMeanwhile() {
        for (between in listOf(false, true)) {
            val sim = repeatedWhileAway(4, ResponseMode.FullControl)
            val bobs = sim.device(sim.bob)
            val whole = line(sim)
            bobs.playToStop()
            assertTrue(bobs.macro(MacroCommand.Skip(1)))
            val at = bobAt(sim)
            bobCasts(sim, snare, altar)
            bobSends(sim)
            assertEquals(at.parentId, sim.server.heads[sim.alice], "her place goes back to where he answered")
            if (between) {
                sim.load(sim.alice).play()
                sim.settle()
                assertEquals(sim.server.head, sim.device(sim.alice).session.localHead, "she saw his response")
            }
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            bobSends(sim)
            if (!between) sim.load(sim.alice)
            sim.settle()
            assertEquals(whole.events.last(), sim.server.heads[sim.alice])
            standsAgain(sim, whole, at)
        }
    }

    // HIS-297, SYS-025, SYS-011, HIS-198 (owner, 2026-12-24): nothing he does right after another waits for the server's answer: his Undo right behind the response; after an Undo another response at the
    // same point, which leaves the line anew; after an Undo Resolve, which confirms what stands there again
    @Test
    fun whatCrossesOnTheWire() {
        fun responded(): Triple<DeviceSim, Line, GameEvent> {
            val sim = repeatedWhileAway(4, ResponseMode.FullControl)
            val whole = line(sim)
            sim.device(sim.bob).playToStop()
            assertTrue(sim.device(sim.bob).macro(MacroCommand.Skip(1)))
            val at = bobAt(sim)
            bobCasts(sim, snare, altar)
            return Triple(sim, whole, at)
        }
        responded().let { (sim, whole, at) ->
            assertEquals(GameDevice.Undo.Free(at.parentId), sim.device(sim.bob).undoTap(), "the response still on its way")
            sim.settle()
            standsAgain(sim, whole, at)
        }
        // (also where the connection broke in between: the refusal of what he did then reaches his phone before the undo's own answer)
        for (refusalFirst in listOf(false, true)) responded().let { (sim, whole, at) ->
            val bobs = sim.device(sim.bob)
            sim.settle()
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            bobCasts(sim, snare, mender)
            if (refusalFirst) { sim.flush(sim.bob); sim.deliverRefusalsFirst(sim.bob) }
            sim.settle()
            assertTrue(sim.server.line().none { it.id == whole.events.last() }, "his second response left the line")
            val s = sim.server.state().engine
            assertEquals(listOf(TargetRef.Object(onField(sim.server.state(), mender))), s.stackItems.getValue(s.stack.last()).targets.values.flatten(), "${bobs.recentRecord(10)}")
            assertEquals("Bob responded in round 2 of 4", ended(sim))
            sound(sim)
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            sim.settle()
            standsAgain(sim, whole, at)
        }
        responded().let { (sim, whole, at) ->
            val bobs = sim.device(sim.bob)
            sim.settle()
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob)), "${bobs.recentRecord(5)}")
            sim.settle()
            assertEquals(whole.events, sim.server.line().map { it.id })
            val next = bobAt(sim)
            assertTrue(whole.events.indexOf(next.id) > whole.events.indexOf(at.id), "at his next point: ${bobs.recentRecord(8)}")
            assertEquals("Repeated 4 times", ended(sim))
            sound(sim)
        }
    }

    // HIS-297, HIS-107 (owner, 2026-12-24): Undo tapped again before his table shows the first one's effect asks for nothing more; nor does one that reaches the server a second time, sooner or later,
    // take back Alice's moves, which stand again by then
    @Test
    fun undoTappedTwice() {
        val sim = table(boon)
        val bobs = sim.device(sim.bob)
        repeat(2) { casts(sim, pup) }
        val whole = line(sim)
        val at = bobAt(sim)
        bobCasts(sim, boon)
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
        assertIs<GameDevice.Undo.Queued>(bobs.undoTap())
        sim.flush(sim.bob)
        while (bobs.session.pending.isNotEmpty()) sim.deliver(sim.bob, count = 1)
        assertIs<GameDevice.Undo.Queued>(bobs.undoTap(), "the response is in, its undo not yet: ${bobs.recentRecord(5)}")
        sim.settle()
        assertEquals(1, sim.rewinds)
        standsAgain(sim, whole, at)
        sim.handleFor(sim.bob, GameAction.EngineRewind(at.parentId))
        sim.settle()
        standsAgain(sim, whole, at)
        casts(sim, pup)
        val on = line(sim)
        sim.handleFor(sim.bob, GameAction.EngineRewind(at.parentId))
        sim.settle()
        standsAgain(sim, on, at)
        assertEquals(1, sim.rewinds)
        assertTrue(bobs.notes().none { it is GameDevice.Note.Refused }, "he is told nothing of it")
    }

    // HIS-297, TRN-057, HIS-058 (owner, 2026-12-24): End turn held right after the undo, before the server's answer to it: it passes for Bob over Alice's line as it stands again, to the end of her turn
    @Test
    fun endTurnRightAfterTheUndo() {
        val sim = table(boon)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        casts(sim, pup)
        val turn = alices.model.engine.turn.number
        alices.endTurn(sim.now)
        sim.settle(only = listOf(sim.alice))
        assertTrue(alices.model.engine.turn.number > turn, "her turn is over: ${alices.status} ${alices.recentRecord(5)}")
        val whole = line(sim)
        sim.settle(only = listOf(sim.bob))
        val at = bobAt(sim)
        assertEquals(turn, bobs.model.engine.turn.number)
        bobCasts(sim, boon)
        sim.settle()
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
        bobs.endTurn(sim.now)
        sim.settle()
        assertEquals(whole.events, sim.server.line().map { it.id }.take(whole.events.size), "why not: ${sim.server.away}")
        assertTrue(bobs.model.engine.turn.number > turn, "past her turn: ${bobs.status} ${bobs.recentRecord(10)}")
        assertEquals(1, onTable(sim, pup))
        sound(sim)
    }

    // HIS-297, HIS-202, SYS-063, SYS-208 (owner, 2026-12-24): Bob's Tribute has him sacrifice one of two Dogs made at once, so alike, and Alice's phone, passing over it, answers that for him, who
    // is on Quick: she did nothing but pass, so his undo asks nobody and her line stands again
    @Test
    fun anAnswerHerPhoneGaveForHimIsNotHers() {
        val sim = table(tribute, listOf(litter) + List(32) { pup }, listOf(litter, pup, pup))
        val bobs = sim.device(sim.bob)
        cast(sim, litter)
        activate(sim, litter) { null }
        catchUp(sim, sim.bob); sim.settle()
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never)); sim.settle()
        fun dogs() = sim.server.state().engine.let { s -> s.battlefield.count { s.obj(it)?.controller == sim.bob } }
        assertEquals(2, dogs())
        repeat(2) { casts(sim, pup) }
        val whole = line(sim)
        val at = bobAt(sim)
        bobCasts(sim, tribute)
        sim.settle()
        repeat(4) {
            for (d in listOf(sim.device(sim.alice), bobs)) if (dogs() == 2 && d.status == GameDevice.Status.YourMove) {
                assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(d.me)), "${d.recentRecord(5)}"); sim.settle()
            }
        }
        assertEquals(1, dogs(), "${bobs.status} ${bobs.recentRecord(5)}")
        val answer = sim.server.line().last { e -> e.engine?.steps.orEmpty().any { it.input is Input.Answer } }
        assertEquals(sim.alice.value, answer.author, "her phone answered it")
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undo(at.parentId), bobs.undoWhy)
        sim.settle()
        standsAgain(sim, whole, at)
        assertEquals(2, dogs())
    }

    // HIS-297, HIS-210 (owner, 2026-12-24): Alice asked to undo her last Cub and went: his answer before the point she asked from takes her request away with her line, his undo of it brings both back, and he is
    // asked as he comes to that point
    @Test
    fun anUndoRequestComesBackWithItsLine() {
        val sim = table(boon)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        repeat(3) { casts(sim, pup) }
        val whole = line(sim)
        val at = bobAt(sim)
        val target = sim.server.line().last { e -> e.engine?.steps.orEmpty().any { it.input is Input.Cast } }.parentId
        alices.requestUndo(target, "misclick")
        sim.settle()
        val asked = assertNotNull(sim.server.request)
        bobCasts(sim, boon)
        sim.settle()
        assertNull(sim.server.request)
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
        sim.settle()
        standsAgain(sim, whole, at)
        assertEquals(asked, sim.server.request)
        assertEquals(asked, alices.request)
        catchUp(sim, sim.bob)
        assertEquals("misclick", assertNotNull(bobs.requestPreview(), "${bobs.recentRecord(5)}").message)
        bobs.answerRequest(accept = true)
        sim.settle()
        assertEquals(2, onTable(sim, pup))
        assertEquals(target, sim.server.heads[sim.alice])
        sound(sim)
    }

    // HIS-297, HIS-210 (owner, 2026-12-24): the same with Alice's phone closed once it had shown his answer: her request is open again where she asked from, past the decision he is at again, so he is
    // free there and can answer otherwise, which takes both away once more. Opened again, her phone is at her request
    @Test
    fun anUndoRequestComesBackWhileSheIsAway() {
        val sim = table(boon)
        val bobs = sim.device(sim.bob)
        repeat(3) { casts(sim, pup) }
        val whole = line(sim)
        val at = bobAt(sim)
        val target = sim.server.line().last { e -> e.engine?.steps.orEmpty().any { it.input is Input.Cast } }.parentId
        sim.device(sim.alice).requestUndo(target, "misclick")
        sim.settle()
        val asked = assertNotNull(sim.server.request)
        bobCasts(sim, boon)
        sim.settle()
        assertTrue(sim.server.heads[sim.alice] !in whole.events && sim.server.heads[sim.alice] != at.parentId, "she saw his answer")
        repeat(2) {
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
            sim.settle(only = listOf(sim.bob))
            assertEquals(whole.events, sim.server.line().map { it.id }, "why not: ${sim.server.away}")
            assertEquals(asked to whole.events.last(), sim.server.request to sim.server.heads[sim.alice])
            assertEquals(at.id, bobAt(sim).id)
            assertTrue(!bobs.requestReached(), "${bobs.recentRecord(5)}")
            if (it == 0) {
                bobCasts(sim, boon)
                sim.settle(only = listOf(sim.bob))
                assertNull(sim.server.request)
                assertTrue(sim.server.line().none { e -> e.id == whole.events.last() })
            }
        }
        sim.load(sim.alice)
        sim.settle()
        standsAgain(sim, whole, at)
        assertEquals(asked, sim.device(sim.alice).request)
        catchUp(sim, sim.bob)
        assertEquals("misclick", assertNotNull(bobs.requestPreview(), "${bobs.recentRecord(5)}").message)
        bobs.answerRequest(accept = true)
        sim.settle()
        assertEquals(2, onTable(sim, pup))
        sound(sim)
    }

    // HIS-297, STK-252, STK-282, HIS-280 (owner, 2026-12-24): his response reaches Alice's phone while it makes the rounds, some of them not sent yet: those are gone. Undone, the rounds the server has
    // stand again; the repeat doesn't go on by itself: her bar and the game log say it was interrupted, and the rounds left are hers to have made, the one cut in its middle finished first
    @Test
    fun aRepeatCutWhileItGoesOn() {
        for (cutRound in listOf(false, true)) {
            val sim = recorded(wells = 6, bob = List(30) { boon })
            val alices = sim.device(sim.alice)
            val bobs = sim.device(sim.bob)
            catchUp(sim, sim.bob)
            bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
            val life = life(sim, sim.alice)
            assertTrue(alices.macro(MacroCommand.Repeat(5)), "${refused(sim)}")
            alices.advance(sim.now)
            // The first two rounds reach the server, with the first event of the third where it is cut
            val sent = alices.take(sim.now)
            val third = sent.indexOfFirst { (it as? org.asyncttwiz.protocol.GameAction.Submit)?.submission?.macro?.round == 3 }
            assertTrue(third > 0, "${sent.size} sent")
            for (action in sent.take(if (cutRound) third + 1 else third)) sim.handleFor(sim.alice, action)
            val cut = sim.server.head
            sim.deliver(sim.bob)
            bobs.playToStop()
            val at = bobAt(sim)
            assertEquals(1, at.macro!!.round)
            bobCasts(sim, boon)
            bobSends(sim)
            sim.deliver(sim.alice)
            assertEquals("Bob responded in round 1 of 5", ended(sim))
            assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undo(at.parentId))
            sim.settle()
            assertEquals("Stopped after 2 of 5: Bob responded, and that was undone", ended(sim), "${alices.recentRecord(12)}")
            assertTrue(sim.server.line().any { it.id == cut })
            assertEquals("Stopped after 2 of 5: Bob responded, and that was undone", sim.server.line().last { it.macro != null }.macro?.let { Macros.ended(it, sim.alice) { _ -> "Bob" } })
            if (cutRound) {
                assertNull(alices.macroShown()?.run?.rest, "the third round isn't finished")
                resolve(sim)
                activate(sim, mender, answers(sim))
            }
            assertEquals(if (cutRound) 2 else 3, alices.macroShown()?.run?.rest, "${alices.recentRecord(8)}")
            assertTrue(alices.macro(MacroCommand.RepeatRest), "${alices.recentRecord(5)}")
            sim.settle()
            assertEquals(if (cutRound) "Repeated 2 times" else "Repeated 3 times", ended(sim))
            assertEquals(life + 5, life(sim, sim.alice), "each round once")
            catchUp(sim, sim.bob); sim.settle()
            sound(sim)
        }
    }
}
