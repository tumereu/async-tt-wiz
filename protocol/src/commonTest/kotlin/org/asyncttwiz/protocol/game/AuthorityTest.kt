@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.engine.state.setup
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.setup.GameResult
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * I-D54 phases 3–4 and I-D56 step A through two devices and the server's rules (protocol level): devices make their
 * events on the states they show and the server makes the same events (the engine is deterministic and random answers
 * come from the line's stream); a player acts only for themselves, assumes only the other player's assumable inputs,
 * and the other player's real answer confirms the assumption or branches the game; the information rule, local heads,
 * next stops, undo and rewinds.
 */
class AuthorityTest {
    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    private fun keep(server: AsyncServer) = Input.Answer(server.pending()!!.id, Answer.Option("Keep"))

    /** [me] plays on to the point [done] says, passing their own priority and assuming the other player's passes. */
    private fun AsyncServer.playOn(me: PlayerId, done: (GameModel) -> Boolean) {
        repeat(40) {
            val s = state()
            if (done(s)) return
            check(s.engine.pending == null) { "a decision is open: ${s.engine.pending}" }
            val holder = s.engine.priority.holder!!
            act(me, Input.PassPriority(holder), assumed = holder != me).getOrThrow()
        }
        error("not reached")
    }

    private fun AsyncServer.atOwnMain(me: PlayerId) = playOn(me) {
        it.engine.turn.active == me && it.engine.turn.step == TurnStep.PrecombatMain && it.engine.priority.holder == me && it.engine.stack.isEmpty()
    }

    /** Bob's deck of Islands and [spell], Alice's of Forests: Alice has nothing she could cast. */
    private fun spells(spell: String) = AsyncServer(EngineGames(3, List(40) { "Forest" } to (List(20) { "Island" } + List(20) { spell })))

    /** Bob starts, keeps, assumes Alice's keep, plays an Island and casts [spell] (targeting Alice when it targets). */
    private fun AsyncServer.bobCasts(spell: String) {
        start(bob)
        keepAndAssumeKeep(bob)
        atOwnMain(bob)
        act(bob, Input.PlayLand(bob, hand(state(), bob, "Island"))).getOrThrow()
        act(bob, Input.Cast(bob, hand(state(), bob, spell)), follow = flow(bob) { d, answers ->
            if (d is Decision.Targets) answers.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Player(alice)) } else answers.first()
        }).getOrThrow()
        if (state().engine.priority.holder == bob) act(bob, Input.PassPriority(bob)).getOrThrow()
        check(state().engine.priority.holder == alice && state().engine.stack.isNotEmpty())
    }

    // HIS-092, SYS-073: each event is one acting point a device made of the player's own inputs; the server takes it as made
    @Test
    fun aDevicesEventIsTheServersEvent() {
        val server = AsyncServer(EngineGames(1))
        server.start()
        // Bob declares first (simultaneous mulligans): his own, then Alice's own; each event is the device's
        server.act(server.bob, Input.SetupAnswer(server.bob, Answer.Option("Keep"))).getOrThrow()
        server.act(server.alice, keep(server)).getOrThrow()
        assertEquals(1, server.state().engine.turn.number)
        // The random answers were the line's: the game's start used line 0's stream, nothing else
        assertEquals(0, server.state().table.line.number)
        assertTrue(server.state().table.line.total > 0)
    }

    // HIS-092: a submission is taken or refused whole
    @Test
    fun aStaleSubmissionIsRefused() {
        val server = AsyncServer(EngineGames(2))
        server.start()
        val head = server.head
        val (alices, _) = server.make(server.state(), head, server.alice, keep(server))
        val (bobs, _) = server.make(server.state(), head, server.bob, Input.SetupAnswer(server.bob, Answer.Option("Keep")))
        server.submit(alices, server.alice).getOrThrow()
        assertEquals("stale", server.submit(bobs, server.bob).exceptionOrNull()?.message)
    }

    // I-D56 §6: nobody decides for the other player; random answers are the line's (§9)
    // SYS-036, SYS-038: each player makes only their own decisions
    @Test
    fun onlyTheDeciderMakesTheirInputs() {
        val server = AsyncServer(EngineGames(3))
        server.start()
        val alice = server.alice; val bob = server.bob
        // Alice's declaration is open: Bob may not answer it, nor concede or suggest for her
        assertEquals("Only alice decides this (I-D56 §6)", server.act(bob, keep(server)).exceptionOrNull()?.message)
        assertTrue(server.act(alice, Input.Concede(bob)).isFailure)
        assertTrue(server.act(alice, Input.AgreedResult(GameResult.Draw)).isFailure)
        assertTrue(server.submit(Submission("x", server.head, table = listOf(TableChange.LineMoved(Line(), Line(1)))), alice).isFailure)
        assertTrue(Authority.mayMake(server.state().engine, keep(server), alice))
        assertTrue(!Authority.mayMake(server.state().engine, keep(server), bob))
        // A mulligan shuffles (once both declared): a shuffle that isn't the line's next random answer is refused, the
        // line's is taken
        server.act(bob, Input.SetupAnswer(bob, Answer.Option("Keep"))).getOrThrow()
        val mulligan = keep(server).copy(answer = Answer.Option("Mulligan"))
        val model = server.state()
        val builder = EventBuilder(model, "probe", server.head, alice.value)
        builder.perform(mulligan)
        val d = model.engine.pending!!.decision as Decision.Random
        val right = builder.randomAnswer(d) as Answer.RandomObjects
        builder.abandon()
        val wrong = right.copy(chosen = right.chosen.reversed())
        val shuffled = { answer: Answer, id: String -> Submission(id, server.head, listOf(Act.Perform(mulligan), Act.Perform(Input.Answer(d.id, answer)))) }
        assertEquals("A random answer that isn't the line's (I-D56 §9)", server.submit(shuffled(wrong, "w"), alice).exceptionOrNull()?.message)
        assertTrue(server.submit(shuffled(right, "r"), alice).isSuccess)
    }

    // I-D56 §3, §8: the opening keep assumed by the starting player; the same real answer confirms it
    @Test
    fun anAssumedKeepIsConfirmedByTheSameAnswer() {
        val server = AsyncServer(EngineGames(4))
        server.start()
        val alice = server.alice; val bob = server.bob
        server.act(alice, keep(server)).getOrThrow()
        val aliceKeep = server.head
        // Only the starting player assumes, only after their own keep: Bob's assumed keep of Alice was refused before
        server.act(alice, keep(server), assumed = true).getOrThrow()
        val assumed = server.head
        assertEquals(alice, server.line().last().assumed?.assumedBy)
        // Bob's playback stops at the assumed keep, whatever his mode (assumed keeps always stop, §7)
        for (mode in listOf(ResponseMode.AutoSkip, ResponseMode.Normal, ResponseMode.FullControl))
            assertEquals(NextStop.Stop(aliceKeep, assumed), server.nextStop(bob, mode))
        // He answers at his local head (the start: his submission moves it to Alice's keep first)
        val open = server.stateAt(aliceKeep).engine.pending!!.decision
        val (same, _) = server.make(server.stateAt(aliceKeep), aliceKeep, bob, Input.Answer(open.id, Answer.Option("Keep")))
        val confirmed = server.submit(same, bob).getOrThrow()
        assertIs<Acceptance.Confirmed>(confirmed)
        assertEquals(assumed, confirmed.event)
        assertEquals(assumed, server.heads[bob])
        assertEquals(assumed, server.head)
    }

    // HIS-115, HIS-097 (owner 2026-11-15): another opening answer at the assumed keep doesn't branch at once: Bob's mulligan
    // is made on his local head on the same line and Alice's line is made again on top of it (her passes stand)
    // HIS-043: the old line is kept in storage and shown to nobody; her inputs on it are stale
    @Test
    fun aMulliganAtTheAssumedKeepMakesTheLineAgainAndTheOldLineIsShownToNobody() {
        val server = AsyncServer(EngineGames(5))
        server.start()
        val alice = server.alice; val bob = server.bob
        server.act(alice, keep(server)).getOrThrow()
        val aliceKeep = server.head
        server.act(alice, keep(server), assumed = true).getOrThrow()
        val assumed = server.head
        // Alice plays on in her turn, assuming Bob's passes (not at his stops)
        server.playOn(alice) { it.engine.turn.step == TurnStep.PrecombatMain }
        val oldLine = server.line().map { it.id }
        assertEquals(server.head, server.heads[alice])
        val at = server.stateAt(aliceKeep)
        val open = at.engine.pending!!.decision
        val (plain, made) = server.make(server.stateAt(aliceKeep), aliceKeep, bob, Input.Answer(open.id, Answer.Option("Mulligan")))
        val reapplied = assertIs<Acceptance.Reapplied>(server.submit(plain, bob).getOrThrow())
        assertEquals(made, reapplied.event)
        assertEquals(assumed, reapplied.discarded)
        assertNull(reapplied.event.startsLine, "no new line")
        // The stand-in bottom his mulligan owes (two players: the first isn't free), the keep again, then her passes made again
        assertNull(reapplied.reapply.stoppedAt, reapplied.reapply.why)
        assertEquals(listOf("start", aliceKeep, made.id) + reapplied.reapply.events.map { it.id }, server.line().map { it.id })
        assertTrue(oldLine.drop(2).all { server.store.node(it) != null && it !in server.line().map { e -> e.id } })
        assertEquals(server.head, server.heads[alice])
        // Her inputs on the old line are stale now
        val (late, _) = server.make(server.stateAt(oldLine.last()), oldLine.last(), alice, Input.PassPriority(alice))
        assertEquals("stale", server.submit(late, alice).exceptionOrNull()?.message)
        assertEquals(0, server.lines)
    }

    // HIS-042, HIS-192 (I-D56 §9): the k-th random answer of player X on line n is H(secret, n, X, k): the same on a line, new on
    // another line, and each player's own
    @Test
    fun randomAnswersAreDeterministicPerLineAndPlayer() {
        val secret = LineRandom.secret(ByteArray(32) { it.toByte() })
        val kind = arcanum.engine.decision.RandomKind.Objects((1..30).map { ObjectId.Card(arcanum.engine.state.CardId("c$it"), 0) }, 30)
        val alice = PlayerId("alice")
        assertEquals(LineRandom.answer(secret, 2, alice, 5, kind), LineRandom.answer(secret, 2, alice, 5, kind))
        assertNotEquals(LineRandom.answer(secret, 2, alice, 5, kind), LineRandom.answer(secret, 3, alice, 5, kind))
        assertNotEquals(LineRandom.answer(secret, 2, alice, 5, kind), LineRandom.answer(secret, 2, alice, 6, kind))
        assertNotEquals(LineRandom.answer(secret, 2, alice, 5, kind), LineRandom.answer(secret, 2, PlayerId("bob"), 5, kind))
        assertNotEquals(LineRandom.answer(secret, 2, alice, 5, kind), LineRandom.answer(LineRandom.secret(ByteArray(32)), 2, alice, 5, kind))
    }

    // HIS-042, HIS-192 (first turn during mulligans §5): each player's random answers come from their own stream: Bob's mulligans
    // (his shuffles) before Alice's draw never change the cards she draws
    @Test
    fun theOtherPlayersRandomAnswersDontMoveAPlayersOwn() {
        fun aliceAfter(bobMulligans: Int): List<ObjectId> {
            val server = AsyncServer(EngineGames(1))
            server.start()
            repeat(bobMulligans) { server.act(server.bob, Input.SetupAnswer(server.bob, Answer.Option("Mulligan"))).getOrThrow()
                server.pending()?.takeIf { it is arcanum.engine.decision.Decision.ChooseObjects && it.player == server.bob }
                    ?.let { d -> server.act(server.bob, Input.Answer(d.id, Answer.Objects((d as arcanum.engine.decision.Decision.ChooseObjects).options.takeLast(d.min)))).getOrThrow() }
                Engine.options(server.state().engine, server.bob).filterIsInstance<Input.SetupAnswer>().firstOrNull { it.answer is Answer.Objects }
                    ?.let { server.act(server.bob, it).getOrThrow() } }
            server.act(server.alice, Input.Answer(server.pending()!!.id, Answer.Option("Mulligan"))).getOrThrow()
            return server.state().engine.player(server.alice).hand.toList()
        }
        val hand = aliceAfter(0)
        assertEquals(hand, aliceAfter(1))
        assertEquals(hand, aliceAfter(3))
    }

    // I-D56 §3: only the assumable kinds, only where the other player decides, never at their stop
    @Test
    fun onlyTheAssumableKindsAreAssumed() {
        val server = AsyncServer(EngineGames(6))
        server.start()
        val alice = server.alice; val bob = server.bob
        // Bob isn't the starting player: he can't assume Alice's keep; Alice can't assume before her own keep
        assertTrue(server.act(bob, keep(server), assumed = true).isFailure)
        server.act(bob, Input.SetupAnswer(bob, Answer.Option("Keep"))).getOrThrow()
        assertTrue(server.act(alice, keep(server), assumed = true).isFailure, "her own input isn't assumed")
        server.act(alice, keep(server)).getOrThrow()
        server.playOn(alice) { it.engine.turn.step == TurnStep.PrecombatMain }
        // In Alice's main phase she can't pass for Bob, nor assume anything of his but a pass at his priority
        assertTrue(server.act(alice, Input.PassPriority(bob)).isFailure)
        assertTrue(server.act(alice, Input.PassPriority(bob), assumed = true).isFailure)
        // Into Bob's turn: Alice may assume his passes in his upkeep and draw step, never at his main phase (his stop)
        server.playOn(alice) { it.engine.turn.active == bob && it.engine.turn.step == TurnStep.PrecombatMain }
        assertEquals(bob, server.state().engine.priority.holder)
        val refused = server.act(alice, Input.PassPriority(bob), assumed = true).exceptionOrNull()?.message
        assertEquals("Passing at their own main phase is skipping their turn, not assumed (I-D56 §3)", refused)
    }

    // I-D56 §5: while the line is tentative, an outcome that would show a hidden card is refused; the real pass isn't
    @Test
    fun theInformationRuleStopsALookAtTheOtherPlayersHand() {
        val server = spells("Cerebral Scan")
        val alice = server.alice; val bob = server.bob
        server.bobCasts("Cerebral Scan")
        // Assuming Alice's pass would resolve "look at target player's hand": refused
        val stop = server.act(bob, Input.PassPriority(alice), assumed = true)
        assertEquals(Authority.REVEALS_HIDDEN, stop.exceptionOrNull()?.message)
        val waiting = server.head
        // Alice plays back: her playback stops at the assumed keep (always), confirms it by keeping
        val keepAt = server.nextStop(alice)!!
        assertNotNull(keepAt.event)
        val open = server.stateAt(keepAt.at).engine.pending!!.decision
        val (keeps, _) = server.make(server.stateAt(keepAt.at), keepAt.at, alice, Input.Answer(open.id, Answer.Option("Keep")))
        assertIs<Acceptance.Confirmed>(server.submit(keeps, alice).getOrThrow())
        // Bob's assumed upkeep passes aren't her pauses: Auto-skip plays on to the real wait at the head
        assertEquals(NextStop.Stop(waiting, null), server.nextStop(alice))
        server.seen(alice, waiting)
        // Her own pass lets the spell resolve: Bob looks at her hand as the rules allow
        val accepted = assertIs<Acceptance.Accepted>(server.act(alice, Input.PassPriority(alice)).getOrThrow())
        assertTrue(Host.revealed(server.stateAt(waiting).engine, accepted.event.engine!!.changes, bob).isNotEmpty())
    }

    // I-D56 §7: playback stops by the player's private response mode
    @Test
    fun nextStopsFollowTheResponseMode() {
        val server = spells("Glance Ahead")
        val alice = server.alice; val bob = server.bob
        server.bobCasts("Glance Ahead")
        // Bob's own library: the scry in passing doesn't stop him
        server.act(bob, Input.PassPriority(alice), assumed = true).getOrThrow()
        val events = server.line()
        val pauseAt = events.last().parentId
        server.seen(alice, events.first { it.assumed?.input is Input.Answer }.id)
        // Full control stops at Bob's first assumed upkeep pass; Normal only at the pause (Bob's spell on top);
        // Auto-skip not even there: Alice holds only Forests, so she couldn't respond (judged with her own cards)
        val first = events.first { it.assumed?.input is Input.PassPriority }
        assertEquals(first.id, server.nextStop(alice, ResponseMode.FullControl)?.event)
        assertEquals(NextStop.Stop(pauseAt, events.last().id), server.nextStop(alice, ResponseMode.Normal))
        val auto = server.nextStop(alice, ResponseMode.AutoSkip)
        assertTrue(auto == null || auto.event == null, "no stop at an assumed pass she couldn't respond to: $auto")
    }

    // I-D56 §10: undo is free while everything after the target is your own and showed you nothing new
    // HIS-087, HIS-203, ZON-026: undo is free until something new was shown (a scry's look makes it a request)
    @Test
    fun undoIsFreeUntilSomethingNewWasShown() {
        val server = spells("Glance Ahead")
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        server.atOwnMain(bob)
        val beforeLand = server.head
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        assertNull(server.rewindNeeds(bob, beforeLand))
        val library = server.state().engine.player(bob).library
        // The rewind only pops the land's event (owner's rule 2026-11-04): it adds none of its own; a new line is due
        assertEquals(emptyList(), server.rewind(bob, beforeLand))
        assertEquals(beforeLand, server.head)
        assertEquals(beforeLand, server.heads[bob])
        assertEquals(library, server.state().engine.player(bob).library)
        assertEquals(1, server.lines)
        // The next event there starts it: its first step reshuffled Bob's library's unknown part
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        assertEquals(1, server.history.store.node(server.head)!!.event.startsLine)
        assertNotEquals(library, server.state().engine.player(bob).library)
        assertEquals(library.toSet(), server.state().engine.player(bob).library.toSet())
        // Cast Glance Ahead, assume Alice's pass, scry the top card to the bottom, draw
        val beforeCast = server.head
        server.act(bob, Input.Cast(bob, hand(server.state(), bob, "Glance Ahead")), follow = server.flow(bob)).getOrThrow()
        if (server.state().engine.priority.holder == bob) server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.act(bob, Input.PassPriority(alice), assumed = true).getOrThrow()
        val scry = server.pending() as Decision.ChooseObjects
        server.act(bob, Input.Answer(scry.id, Answer.Objects(scry.options))).getOrThrow()
        val bottom = server.state().engine.player(bob).library.last()
        assertEquals(scry.options.single().let { (it as ObjectId.Card).card }, (bottom as ObjectId.Card).card)
        // Undoing past the look and the draw needs Alice's approval (your own library counts here)
        assertEquals("shown", server.rewindNeeds(bob, beforeCast))
        // After the draw, Bob passes (nothing new shown): free; the rewind's reshuffle keeps the scried card at the bottom
        val afterDraw = server.head
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        assertNull(server.rewindNeeds(bob, afterDraw))
        server.rewind(bob, afterDraw)
        assertEquals(2, server.lines)
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        assertEquals(2, server.history.store.node(server.head)!!.event.startsLine)
        assertEquals(bottom, server.state().engine.player(bob).library.last())
        val places = server.state().engine.let { s -> s.setup.libraryPlaces(bob).filterKeys { it in s.player(bob).library } }
        assertEquals(mapOf<ObjectId, Int>(bottom to 0), places)
        // Alice confirming Bob's assumption of her pass changes nothing (owner problem report VXSGKH: passes never count):
        // the look still makes it a request
        server.seen(alice, server.head)
        assertEquals("shown", server.rewindNeeds(bob, beforeCast))
    }

    // HIS-087, HIS-202, HIS-203 (owner problem report VXSGKH: "undoing a pass should never need consent"): the other player's passes after the
    // point never make undo a request, whether they passed themselves (a tap or their device) or confirmed the undoer's
    // assumption of their pass; a resolution their pass let through that shows the undoer a card still does
    @Test
    fun theOtherPlayersPassesNeverMakeUndoARequest() {
        val glimmer = arcanum.engine.cards.Cards.invent("Idle Glimmer", "{0}", "Instant", "Draw a card.")
        val server = AsyncServer(EngineGames(3, List(40) { "Forest" } to (List(20) { "Island" } + List(20) { glimmer })))
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        server.atOwnMain(bob)
        server.seen(alice, server.head)
        val beforeLand = server.head
        // Bob plays an Island and passes; Alice passes herself, and has seen it all: the game moves on to his combat
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.seen(alice, server.head)
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        assertEquals(TurnStep.BeginningOfCombat, server.state().engine.turn.step)
        assertEquals(server.head, server.heads[alice])
        assertNull(server.rewindNeeds(bob, beforeLand))
        server.rewind(bob, beforeLand)
        // His assumption of her pass, confirmed by her
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.act(bob, Input.PassPriority(alice), assumed = true).getOrThrow()
        server.seen(alice, server.head)
        assertNull(server.rewindNeeds(bob, beforeLand))
        server.rewind(bob, beforeLand)
        // Her own pass lets his Idle Glimmer resolve: he draws a card, something new for him
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        val beforeCast = server.head
        server.act(bob, Input.Cast(bob, hand(server.state(), bob, "Idle Glimmer")), follow = server.flow(bob)).getOrThrow()
        if (server.state().engine.priority.holder == bob) server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.seen(alice, server.head)
        val hand = server.state().engine.player(bob).hand.size
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        assertEquals(hand + 1, server.state().engine.player(bob).hand.size, "the Glimmer resolved on her pass")
        assertEquals("shown", server.rewindNeeds(bob, beforeCast))
    }

    // HIS-232, LOB-135, HIS-202 (owner 2026-11-19, N15): with the game setting "Undo past the other player's passes needs a
    // request" on, a pass of hers after the point (her own, or Bob's assumption of it once she has seen it) makes his undo a
    // request; off (the default) the same undo is free; his own events alone stay free either way
    @Test
    fun theGameSettingMakesTheOtherPlayersPassesNeedARequest() {
        val server = AsyncServer(EngineGames(3, List(40) { "Forest" } to List(40) { "Island" }))
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        server.atOwnMain(bob)
        server.seen(alice, server.head)
        val beforeLand = server.head
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        assertNull(server.rewindNeeds(bob, beforeLand, passes = true), "only his own land: free")
        // Her own pass
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.seen(alice, server.head)
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        assertNull(server.rewindNeeds(bob, beforeLand))
        assertEquals("otherPlayersPass", server.rewindNeeds(bob, beforeLand, passes = true))
        server.rewind(bob, beforeLand)
        // His assumption of her pass: free until she has seen it, then hers
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        server.act(bob, Input.PassPriority(bob)).getOrThrow()
        server.act(bob, Input.PassPriority(alice), assumed = true).getOrThrow()
        assertNull(server.rewindNeeds(bob, beforeLand, passes = true), "an assumed pass she hasn't seen")
        server.seen(alice, server.head)
        assertNull(server.rewindNeeds(bob, beforeLand))
        assertEquals("confirmed", server.rewindNeeds(bob, beforeLand, passes = true))
    }

    // HIS-232, HIS-202: with the game setting "Undo past the other player's passes needs a request" on, the other player's
    // assumption of the undoer's own pass is the undoer's pass, not theirs: going back past it stays free; her own pass after
    // it still needs a request
    @Test
    fun yourPassTheyAssumedIsNotTheirPassWithTheSetting() {
        val server = AsyncServer(EngineGames(3, List(40) { "Forest" } to List(40) { "Island" }))
        val alice = server.alice; val bob = server.bob
        server.start(alice)
        server.keepAndAssumeKeep(alice)
        server.atOwnMain(alice)
        // Alice passes in her main phase: Bob's priority there is the point he goes back to
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        assertEquals(bob, server.state().engine.priority.holder)
        server.seen(bob, server.head)
        val bobsPriority = server.head
        // Her phone assumes his pass
        server.act(alice, Input.PassPriority(bob), assumed = true).getOrThrow()
        assertEquals(TurnStep.BeginningOfCombat, server.state().engine.turn.step)
        assertNull(server.rewindNeeds(bob, bobsPriority, passes = true), "only his own pass, assumed by her")
        // Her own pass after it is hers
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        assertEquals("otherPlayersPass", server.rewindNeeds(bob, bobsPriority, passes = true))
        assertNull(server.rewindNeeds(bob, bobsPriority), "the setting off: free")
    }

    // I-D56 §11: conceding while behind is the conceder's real input at their local head: a branch
    @Test
    fun aConcessionWhileBehindBranches() {
        val server = AsyncServer(EngineGames(7))
        server.start()
        val alice = server.alice; val bob = server.bob
        server.act(alice, keep(server)).getOrThrow()
        server.act(alice, keep(server), assumed = true).getOrThrow()
        server.playOn(alice) { it.engine.turn.step == TurnStep.PrecombatMain }
        val (concede, _) = server.make(server.stateAt("start"), "start", bob, Input.Concede(bob), newLine = server.lines + 1)
        val accepted = assertIs<Acceptance.Accepted>(server.submit(concede, bob).getOrThrow())
        assertEquals("start", accepted.event.parentId)
        assertEquals(GameResult.Won(alice), Engine.result(server.state().engine))
    }

    // TRN-065, TRN-137 (owner, 2026-11-09): each player's OK is their own, needs a result, and can be taken back; nothing makes a
    // result final by one player's word any more
    @Test
    fun anOkIsTheAuthorsOwnAndNeedsAResult() {
        val server = AsyncServer(EngineGames(8))
        server.start()
        val alice = server.alice; val bob = server.bob
        assertTrue(server.submit(Submission("c0", server.head, table = listOf(TableChange.ResultOk(alice, true))), alice).isFailure, "no result yet")
        server.act(alice, Input.Concede(alice)).getOrThrow()
        assertTrue(server.submit(Submission("c2", server.head, table = listOf(TableChange.ResultOk(bob, true))), alice).isFailure, "Bob's to make")
        assertTrue(server.submit(Submission("c3", server.head, table = listOf(TableChange.ResultOk(alice, true))), alice).isSuccess, "Bob hasn't seen it")
        assertEquals(setOf(alice), server.state().table.resultOks)
        assertTrue(server.submit(Submission("c4", server.head, table = listOf(TableChange.ResultOk(alice, true))), alice).isFailure, "already there")
        assertTrue(server.submit(Submission("c5", server.head, table = listOf(TableChange.ResultOk(alice, false))), alice).isSuccess)
        assertEquals(emptySet(), server.state().table.resultOks)
    }

    // TRN-048, SYS-006: a result suggestion is its own table event, not an undo
    @Test
    fun aSuggestedResultIsAgreedByTheOtherPlayer() {
        val server = AsyncServer(EngineGames(9))
        server.start()
        val alice = server.alice; val bob = server.bob
        val suggestion = ResultSuggestion(alice, GameResult.Draw)
        server.submit(Submission("r1", server.head, table = listOf(TableChange.Suggestion(null, suggestion))), alice).getOrThrow()
        val agree = listOf(Act.Perform(Input.AgreedResult(GameResult.Draw)))
        val clear = listOf(TableChange.Suggestion(suggestion, null))
        assertTrue(server.submit(Submission("r2", server.head, agree, clear), alice).isFailure)
        server.seen(alice, server.head)
        server.submit(Submission("r3", server.head, agree, clear), bob).getOrThrow()
        assertEquals(GameResult.Draw, Engine.result(server.state().engine))
    }

    // Seeded games where each device makes only its own inputs (and the engine-automatic passes any device may make):
    // every accepted event is the one the device made, and the line stays one (equivalence with synchronous play)
    @Test
    fun devicesAndTheServerStayInStep() {
        for (seed in 1L..3L) {
            val server = AsyncServer(EngineGames(seed))
            server.start()
            val rnd = Random(seed)
            var events = 0
            while (events < 120 && Engine.result(server.state().engine) == null) {
                val state = server.state().engine
                val me = Attention.of(state) ?: break
                val listed = Engine.options(state, me, org.asyncttwiz.protocol.game.EnginePreferences.of(state)).filter { it !is Input.Concede && Authority.mayMake(state, it, me) }
                val input = listed.randomOrNull(rnd) ?: break
                server.act(me, input).getOrThrow()
                server.heads.keys.toList().forEach { server.seen(it, server.head) }
                events++
            }
            assertTrue(events > 50, "seed $seed: $events events")
            assertEquals(0, server.lines)
        }
    }

    /** Bob's Mountains and Storm Sparks, Alice's Forests: Bob starts, keeps, assumes Alice's keep and plays a Mountain in
     * his main phase. */
    private fun sparksAtMain(): AsyncServer {
        val server = AsyncServer(EngineGames(3, List(40) { "Forest" } to (List(20) { "Mountain" } + List(20) { "Storm Spark" })))
        server.start(server.bob)
        server.keepAndAssumeKeep(server.bob)
        server.atOwnMain(server.bob)
        server.act(server.bob, Input.PlayLand(server.bob, hand(server.state(), server.bob, "Mountain"))).getOrThrow()
        return server
    }

    /** Bob's own answers of a Storm Spark cast: Alice as its target, else the first answer listed. */
    private fun AsyncServer.atAlice() = flow(bob) { d, answers ->
        if (d is Decision.Targets) answers.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Player(alice)) } else answers.first()
    }

    // SYS-010 (HIS-092): a player action that needs several engine inputs (a Storm Spark: the cast, its target, its
    // payment) goes to the server as one submission and becomes one event; with one of its inputs one the engine refuses,
    // the whole submission is refused and nothing of it is taken
    @Test
    fun aCastWithItsChoicesIsOneSubmissionTakenOrRefusedWhole() {
        val server = sparksAtMain()
        val bob = server.bob
        val head = server.head
        val spark = hand(server.state(), bob, "Storm Spark")
        val (submission, made) = server.make(server.state(), head, bob, Input.Cast(bob, spark), follow = server.atAlice())
        val inputs = submission.acts.filterIsInstance<Act.Perform>().map { it.input }
        assertIs<Input.Cast>(inputs.first())
        assertTrue(inputs.size >= 2 && inputs.drop(1).all { it is Input.Answer }, "the cast with its choices: $inputs")
        // Its last input changed to an answer the engine refuses: refused whole
        val broken = submission.copy(id = "broken", acts = submission.acts.dropLast(1) +
            Act.Perform(Input.Answer((inputs.last() as Input.Answer).decision, Answer.Option("Nothing of the kind"))))
        assertTrue(server.submit(broken, bob).isFailure)
        assertEquals(head, server.head, "nothing of it was taken")
        assertTrue(spark in server.state().engine.player(bob).hand)
        assertTrue(server.state().engine.stack.isEmpty())
        // As made: one event holding every input
        val accepted = assertIs<Acceptance.Accepted>(server.submit(submission, bob).getOrThrow())
        assertEquals(made, accepted.event)
        assertEquals(listOf(made), MainLine.after(server.history, server.head, head))
        assertEquals(inputs, made.engine!!.steps.mapNotNull { it.input })
        assertEquals(1, server.state().engine.stack.size)
    }

    // SYS-004 (HIS-092, HIS-085): each event is one acting point: Alice's pass is one event with everything that then
    // happens by itself (the Storm Spark resolving, her life going down); taking it back takes all of it back at once
    @Test
    fun aPassIsOneEventWithWhatFollowsAndGoesBackAsOne() {
        val server = sparksAtMain()
        val alice = server.alice; val bob = server.bob
        server.act(bob, Input.Cast(bob, hand(server.state(), bob, "Storm Spark")), follow = server.atAlice()).getOrThrow()
        if (server.state().engine.priority.holder == bob) server.act(bob, Input.PassPriority(bob)).getOrThrow()
        assertEquals(alice, server.state().engine.priority.holder)
        val before = server.head
        server.act(alice, Input.PassPriority(alice)).getOrThrow()
        val event = MainLine.after(server.history, server.head, before)!!.single()
        assertEquals(listOf<Input>(Input.PassPriority(alice)), event.engine!!.steps.mapNotNull { it.input })
        assertTrue(event.engine!!.changes.any { it is arcanum.engine.change.Change.StackItemRemoved }, "the spell resolved in it")
        assertTrue(server.state().engine.stack.isEmpty())
        assertEquals(17, server.state().engine.player(alice).life)
        server.seen(alice, server.head); server.seen(bob, server.head)
        assertNull(server.rewindNeeds(alice, before), "her own latest action, nothing new shown")
        server.rewind(alice, before)
        assertEquals(before, server.head)
        assertEquals(20, server.state().engine.player(alice).life)
        assertEquals(1, server.state().engine.stack.size, "the spell waits on the Stack again")
    }

    // SYS-053, SYS-171: the server refuses an action the rules don't allow (a second land in a turn) with a message saying why,
    // never taking it silently; the device's options, which the app offers, don't list it
    @Test
    fun anActionTheRulesDontAllowIsRefusedWithItsReason() {
        val server = sparksAtMain()
        val bob = server.bob
        val head = server.head
        val mountain = hand(server.state(), bob, "Mountain")
        assertTrue(Engine.options(server.state().engine, bob, org.asyncttwiz.protocol.game.EnginePreferences.of(server.state().engine)).none { it is Input.PlayLand }, "not offered")
        val refused = server.submit(Submission("second-land", head, listOf(Act.Perform(Input.PlayLand(bob, mountain)))), bob)
            .exceptionOrNull()
        assertIs<Refusal>(refused)
        assertTrue(refused.reason.startsWith("Refused by the engine: ") && refused.reason.length > "Refused by the engine: ".length,
            "a message saying why: ${refused.reason}")
        assertEquals(head, server.head, "nothing was taken")
        assertTrue(mountain in server.state().engine.player(bob).hand)
    }

    // TRN-002: turn numbers count both players' turns: turn 1 is only the starting player's first turn; passing on from
    // its Cleanup gives turn 2 to the other player, at their Untap
    @Test
    fun turnNumbersCountBothPlayersTurns() {
        val server = AsyncServer(EngineGames(4, List(40) { "Forest" } to List(40) { "Island" }))
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        assertEquals(1, server.state().engine.turn.number)
        assertEquals(bob, server.state().engine.turn.active)
        val start = server.head
        server.playOn(bob) { it.engine.turn.number == 2 }
        assertEquals(alice, server.state().engine.turn.active)
        val steps = MainLine.after(server.history, server.head, start)!!.flatMap { it.engine?.changes.orEmpty() }
            .filterIsInstance<arcanum.engine.change.Change.Step>()
        val change = steps.single { it.before.number != it.after.number }
        assertEquals(1 to TurnStep.Cleanup, change.before.number to change.before.step)
        assertEquals(Triple(2, alice, TurnStep.Untap), Triple(change.after.number, change.after.active, change.after.step))
    }

    // TRN-060, TRN-101 (CR 104.4b): abilities that keep triggering without anyone getting priority (two Mirror Motes, each
    // targeting the other whenever it becomes a target) stop after 200 rounds with the same loop choice, "Possible loop:
    // …", for the player who would get priority; Draw makes the game a draw
    @Test
    fun endlessTriggersStopAtTheCapWithTheLoopChoice() {
        val base = arcanum.engine.cards.Cards.definition(arcanum.engine.cards.Cards.invent("Mirror Mote Base", "{0}",
            "Creature — Faerie", "Whenever this creature attacks, tap another target creature.", "1/1"))
        val face = base.faces.single()
        val attacks = face.abilities.single() as arcanum.api.Ability.Triggered
        val targeted = attacks.copy(trigger = arcanum.api.Trigger.On(arcanum.api.EventPattern.BecomesTarget(
            arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self), arcanum.api.ObjectFilter.Any)))
        val mote = arcanum.engine.cards.Cards.define("Mirror Mote",
            arcanum.api.CardDefinition(base.layout, listOf(face.copy(name = "Mirror Mote", abilities = listOf(targeted)))))
        val look = arcanum.engine.cards.Cards.invent("Prying Look", "{0}", "Instant", "Tap target creature.")
        val server = AsyncServer(EngineGames(5, List(40) { if (it % 2 == 0) mote else look } to List(40) { "Island" }))
        val alice = server.alice
        server.start(alice)
        server.keepAndAssumeKeep(alice)
        server.atOwnMain(alice)
        repeat(2) {
            server.act(alice, Input.Cast(alice, hand(server.state(), alice, mote)), follow = server.flow(alice)).getOrThrow()
            server.atOwnMain(alice)
        }
        val motes = server.state().engine.battlefield
        assertEquals(2, motes.size)
        server.act(alice, Input.Cast(alice, hand(server.state(), alice, look)), follow = server.flow(alice) { d, answers ->
            when (d) {
                is Decision.Targets -> answers.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Object(motes.first())) }
                is Decision.ChooseOption -> null
                else -> answers.first()
            }
        }).getOrThrow()
        val state = server.state().engine
        val choice = assertIs<Decision.ChooseOption>(state.pending?.decision, "the loop choice")
        assertEquals(listOf("Continue", "Draw"), choice.options)
        assertTrue(choice.text!!.startsWith("Possible loop: the game stopped after 200 rounds"), choice.text)
        assertEquals(alice, choice.player, "the caster, who would get priority next")
        server.act(alice, Input.Answer(choice.id, Answer.Option("Draw"))).getOrThrow()
        assertEquals(GameResult.Draw, Engine.result(server.state().engine))
    }
}
