@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.setup.GameResult
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Adversarial review of I-D54 + I-D56 steps A and B (2026-11-04, `~/projects/atw-cache/ab-review-2026-11-04.md`):
 * each finding's reproduction, ignored with its number until fixed. Expected behaviour is the spec's (or the plainest
 * reading where the spec is silent); the report says why.
 */
class AbReviewTest {
    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    /** Bob's deck of [land]s and [spell]s, Alice's of Forests (she can cast nothing); [mixed]: of Forests and Plains, so a discard
     * from her hand is a real choice (SYS-208: of a hand of Forests alone it is one answer, which Quick gives). */
    private fun sim(spell: String, land: String = "Island", mixed: Boolean = false) =
        DeviceSim(EngineGames(3, List(40) { if (mixed && it % 2 == 1) "Plains" else "Forest" } to (List(20) { land } + List(20) { spell })))

    private fun DeviceSim.atMain(p: PlayerId) = device(p).model.engine.let {
        it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.priority.holder == p
    }

    /** Bob starts and keeps; Alice keeps and is away, so his device assumes her passes up to his main phase. */
    private fun DeviceSim.bobToMain() {
        start(bob)
        keepWhileAway(bob)
        assertTrue(atMain(bob), "Bob is at his main phase")
    }

    /** [p] comes back and plays back to the head, confirming each assumption their playback stops at. */
    private fun DeviceSim.catchUp(p: PlayerId): GameDevice {
        val d = load(p)
        d.play()
        while (d.session.behind) {
            d.playToStop()
            (d.status as? GameDevice.Status.Stopped)?.let { d.act(it.assumed) }
        }
        settle()
        return d
    }

    /** The flow answers for [p]: targets at [target] when asked, else the first answer listed. */
    private fun answers(p: PlayerId, target: PlayerId): (GameModel) -> Input? = { m ->
        val d = m.engine.pending?.decision
        if (d == null || d is Decision.Random || d.player != p) null
        else Engine.options(m.engine, p, org.asyncttwiz.protocol.game.EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().filter { it.decision == d.id }.let { listed ->
            if (d is Decision.Targets) listed.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Player(target)) } else listed.first()
        }
    }

    // abreview #1 (I-D54 §3, I-D56 §6): a table-only event of the other player (placing their cards, an early answer)
    // decides nothing and never confirms or branches; an engine input made on the event before it must not be refused
    // as stale because of it, or every card the other player drags cancels what you were doing in live play
    @Test
    fun theOtherPlayersTableOnlyEventDoesNotMakeAnInputStale() {
        val server = AsyncServer(EngineGames(1))
        server.start()
        val alice = server.alice; val bob = server.bob
        val head = server.head
        // Bob declares his keep early (simultaneous mulligans) on the start event...
        val (bobs, _) = server.make(server.state(), head, bob, Input.SetupAnswer(bob, Answer.Option("Keep")))
        // ...while Alice's early answer (a table-only event of hers) reaches the server first
        val early = EventBuilder(server.state(), "early", head, alice.value).also {
            it.table(TableChange.EarlyAnswered("k", null, EarlyAnswer(alice, "k", Answer.YesNo(true))))
        }.build()
        server.submit(Submission.of(early), alice).getOrThrow()
        val result = server.submit(bobs, bob)
        assertTrue(result.isSuccess, "refused: ${result.exceptionOrNull()?.message}")
    }

    // abreview #2 (I-D56 §6, §19.3): Bob is casting (a draft open) when Alice's table-only event arrives; the session
    // drops the draft silently while GameDevice keeps it as open, so the flow goes on outside any draft and send() fails
    @Test
    fun aDraftSurvivesTheOtherPlayersTableOnlyEvent() {
        val sim = sim("Thought Siphon")
        sim.bobToMain()
        val alice = sim.alice; val bob = sim.bob
        val alices = sim.catchUp(alice)
        val bobs = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Island"))))
        sim.settle()
        assertEquals(sim.server.head, alices.session.localHead)
        // Bob starts casting Thought Siphon at Alice (a target to choose)
        val draft = assertNotNull(bobs.begin())
        draft.perform(Input.Cast(bob, hand(bobs.model, bob, "Thought Siphon")))
        // Meanwhile Alice gives an early answer (table-only, at the head), which reaches Bob mid-flow
        assertIs<GameDevice.Acted.Sent>(alices.earlyAnswer("k", EarlyAnswer(alice, "k", Answer.YesNo(true))))
        sim.flush(alice)
        sim.deliver(bob)
        // Bob finishes his flow and sends it
        val flow = answers(bob, alice)
        while (true) draft.perform(flow(bobs.model) ?: break)
        val sent = bobs.send()
        sim.settle()
        assertIs<GameDevice.Acted.Sent>(sent)
        assertTrue(bobs.session.pending.isEmpty() && bobs.model.sameAs(sim.server.stateAt(bobs.session.localHead)),
            "Bob's device shows the server's state")
        assertTrue(sim.server.line().any { e -> e.engine?.steps.orEmpty().any { it.input is Input.Cast } }, "the cast was taken")
    }

    // abreview #3 (I-D56 §8, §19.2): at a decision stop Alice answers with a draft whose first input is the assumed
    // pass and that goes on with her next decision (the discard the resolution asks); the server confirms (it compares
    // only the first input and drops the rest) while her device made a branch: her device waits forever for its branch
    // and ignores the line the server goes on with
    @Test
    fun aDraftStartingWithTheAssumedInputAgreesWithTheServer() {
        val sim = sim("Crow's Larceny", land = "Swamp", mixed = true)
        sim.bobToMain()
        val alice = sim.alice; val bob = sim.bob
        val bobs = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Swamp"))))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, "Crow's Larceny")), follow = answers(bob, alice)))
        sim.settle()
        assertEquals(alice, sim.server.state().engine.pending?.decision?.player, "Alice's pass was assumed: her discard waits")
        // Alice comes back in Control: playback stops at the assumed pass at Bob's spell (her pause)
        val alices = sim.load(alice)
        alices.settings(PlaySettings(mode = ResponseMode.FullControl))
        alices.play()
        var stop: GameDevice.Status.Stopped
        while (true) {
            alices.playToStop()
            stop = assertIs(alices.status)
            if (stop.assumed is Input.PassPriority && alices.model.engine.stack.isNotEmpty()) break
            alices.act(stop.assumed)
        }
        // Her answer as one flow: the same pass, then the discard it leads to
        val draft = assertNotNull(alices.begin())
        draft.perform(Input.PassPriority(alice))
        val discard = assertNotNull(answers(alice, bob)(alices.model))
        draft.perform(discard)
        alices.send()
        sim.settle()
        assertTrue(alices.session.pending.isEmpty(), "her device agrees with the server about what her answer did")
        assertEquals(sim.server.head, alices.session.head)
        assertTrue(alices.model.sameAs(sim.server.stateAt(alices.session.localHead)))
    }

    // abreview #4 (I-D56 §11, CR 104.3a): conceding is taken at any time; a concession made at the device's head after
    // the server's head moved on (an event still on the wire) is refused as "newLine" and lost
    // TRN-064: conceding is taken at once, also with an event of the other player on the wire
    @Test
    fun aConcessionCrossingAnEventIsStillTaken() {
        val sim = sim("Thought Siphon")
        sim.bobToMain()
        val alice = sim.alice; val bob = sim.bob
        val alices = sim.catchUp(alice)
        val bobs = sim.device(bob)
        // Bob plays an Island; it reaches the server but not yet Alice's device
        bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Island")))
        sim.flush(bob)
        assertIs<GameDevice.Acted.Sent>(alices.concede())
        sim.flush(alice)
        sim.settle()
        assertEquals(GameResult.Won(bob), Engine.result(sim.server.state().engine), "Alice's concession was taken; her notes: ${alices.notes()}")
    }

    // abreview #5 (I-D56 §9, §10, §18.6): a random result seen makes undo a request (no re-roll); Rewind misses one in
    // an event that starts a line (a branch at a decision stop whose outcome flips a coin with forced passes folded:
    // both players with empty hands), so undoing it is free and the new line flips again
    @Test
    fun aCoinFlipInALineStartingEventMakesUndoARequest() {
        val toss = Cards.invent("Review Toss", "{U}", "Instant", "Flip a coin. If you win the flip, you gain 6 life.")
        val server = AsyncServer(EngineGames(4, List(40) { "Forest" } to (List(20) { "Island" } + List(20) { toss })))
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        repeat(40) {
            val s = server.state().engine
            if (s.turn.active == bob && s.turn.step == TurnStep.PrecombatMain && s.priority.holder == bob && s.stack.isEmpty()) return@repeat
            val holder = s.priority.holder!!
            server.act(bob, Input.PassPriority(holder), assumed = holder != bob).getOrThrow()
        }
        server.act(bob, Input.PlayLand(bob, hand(server.state(), bob, "Island"))).getOrThrow()
        server.act(bob, Input.Cast(bob, hand(server.state(), bob, toss)), follow = server.flow(bob)).getOrThrow()
        val target = server.head
        // The event's shape: a new line's reshuffle, Bob's pass, the other player's forced pass folded, the flip
        fun flipEvent(newLine: Boolean): GameEvent {
            val model = server.stateAt(target)
            val builder = EventBuilder(model, "flip", target, bob.value)
            if (newLine) builder.startLine(server.lines + 1)
            builder.perform(Input.PassPriority(bob))
            builder.perform(Input.PassPriority(alice))
            builder.answerRandoms()
            return builder.build()
        }
        val plain = flipEvent(newLine = false)
        assertEquals("random", Rewind.requestNeeded(server.stateAt(target), target, listOf(plain), bob, listOf(target)),
            "the same event without a line start is a request")
        val branching = flipEvent(newLine = true)
        assertTrue(branching.startsLine != null)
        assertEquals("random", Rewind.requestNeeded(server.stateAt(target), target, listOf(branching), bob, listOf(target)))
    }

    // Coverage (review scope: results rarely reached in the simulations): a lethal attack on a tentative line, and the
    // defender concedes while behind (I-D56 §11): the line beyond his local head is discarded, the result is his
    // concession, final at once, and the attacker's "win" on the discarded line is taken back
    @Test
    fun aConcessionWhileBehindDiscardsATentativeWin() {
        val sim = DeviceSim(EngineGames(5, List(40) { if (it % 2 == 0) "Forest" else "Elvish Seer" }.let { it to it }, life = 1))
        val alice = sim.alice; val bob = sim.bob
        sim.start(alice, ResponseMode.Normal)
        for (p in listOf(alice, bob)) { sim.device(p).act(sim.keep(p)); sim.settle() }
        for (p in listOf(alice, bob)) {
            sim.catchUp(p)
            val d = sim.device(p)
            d.act(Input.PlayLand(p, hand(d.model, p, "Forest")))
            d.act(Input.Cast(p, hand(d.model, p, "Elvish Seer")), follow = answers(p, sim.other(p)))
            sim.settle()
            d.endTurn(sim.now)
            sim.settle()
        }
        sim.catchUp(alice)
        val alices = sim.device(alice)
        val m = alices.model.engine
        val seer = m.battlefield.first { m.obj(it)?.controller == alice && m.obj(it)?.definition?.faces?.first()?.name == "Elvish Seer" }
        alices.act(Input.PassPriority(alice))
        sim.settle(only = listOf(alice))
        alices.act(Input.DeclareAttackers(alice, listOf(arcanum.engine.input.Attack(seer, TargetRef.Player(bob)))))
        sim.settle(only = listOf(alice))
        assertIs<GameDevice.Acted.Sent>(alices.assume())
        sim.settle(only = listOf(alice))
        while (alices.status == GameDevice.Status.YourMove && alices.model.engine.priority.holder == alice) {
            alices.act(Input.PassPriority(alice)); sim.settle(only = listOf(alice))
        }
        assertIs<GameDevice.Status.Over>(alices.status)
        // Bob loads the game behind the attack and concedes at once
        val bobs = sim.load(bob)
        assertTrue(bobs.session.behind)
        assertIs<GameDevice.Acted.Sent>(bobs.concede())
        sim.settle()
        assertEquals(GameResult.Won(alice), Engine.result(sim.server.state().engine))
        assertTrue(sim.server.line().none { it.assumed?.input is Input.DeclareBlockers }, "the assumed blocks are off the main line")
        val over = assertIs<GameDevice.Status.Over>(alices.status)
        assertTrue(over.final)
        assertTrue(sim.leaks.isEmpty())
    }

    // abreview #9 (I-D56 §5, §9), TRN-067 (owner report 2026-12-05): an assumed pass whose outcome flips a coin is made while
    // "Reshuffle libraries on branch" is on: a branch works the flip out again (HIS-192), and undoing past it asks (HIS-087). That
    // the hold-back can't be decided by the flip (a flip deciding a look) is AssumeRevealsTest.aFlipDecidingALookWaitsWhateverTheFlip
    @Test
    fun anAssumptionWhoseOutcomeFlipsACoinIsMade() {
        val toss = Cards.invent("Review Toss", "{U}", "Instant", "Flip a coin. If you win the flip, you gain 6 life.")
        val sim = DeviceSim(EngineGames(4, List(40) { "Forest" } to (List(20) { "Island" } + List(20) { toss })))
        sim.bobToMain()
        val bob = sim.bob
        val bobs = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Island"))))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, toss))))
        sim.settle(only = listOf(bob))
        assertTrue(bobs.status != GameDevice.Status.Waiting(GameDevice.Wait.HeldBack()), "${bobs.status}")
        assertTrue(sim.server.state().engine.stack.isEmpty(), "the toss resolved on Bob's assumption of Alice's pass")
        assertTrue(sim.server.line().any { e -> e.engine?.steps.orEmpty().any { (it.input as? Input.Answer)?.answer is arcanum.engine.decision.Answer.CoinFlip } })
        // HIS-087, HIS-203 (owner 2026-12-05: a coin flip is like a draw): undoing his cast past the flip he saw asks Alice
        val beforeCast = sim.server.line().first { e -> e.engine?.steps.orEmpty().any { it.input is Input.Cast } }.parentId
        assertIs<GameDevice.Undo.Request>(bobs.undo(beforeCast))
    }

    // abreview #10: a refused submission hands back the state it worked on (the server keeps it warm instead of loading
    // a checkpoint for the next request)
    @Test
    fun aRefusalKeepsTheStateAtHand() {
        val server = AsyncServer(EngineGames(1))
        server.start()
        val alice = server.alice
        val warm = LiveState(server.head, server.state())
        // Alice may not pass for Bob: refused by the gate, on the head's state
        val refusal = kotlin.test.assertFailsWith<Refusal> {
            Acceptance.accept(server.history, server.head, warm, Submission("x", server.head, listOf(Act.Perform(Input.Concede(server.bob)))),
                alice, server.heads, server.lines + 1)
        }
        val kept = assertNotNull(refusal.state)
        assertEquals(server.head, kept.at)
        assertTrue(kept.model.sameAs(server.state()))
    }

    // abreview #11 (I-D56 §6): assumed inputs only by a player whose own local head is where they are made: never by a
    // player who is behind (it would confirm the other player's assumptions about them unseen)
    @Test
    fun anAssumptionFromAPlayerWhoIsBehindIsRefused() {
        val server = AsyncServer(EngineGames(2))
        val alice = server.alice; val bob = server.bob
        server.start(bob)
        server.keepAndAssumeKeep(bob)
        // On to a point of Bob's that Alice may assume (his priority anywhere but his own main phase)
        repeat(40) {
            val s = server.state().engine
            val holder = s.priority.holder
            if (holder == bob && s.pending == null && !Stops.stop(s, bob)) return@repeat
            if (holder != null) server.act(bob, Input.PassPriority(holder), assumed = holder != bob).getOrThrow()
            else server.act(bob, Engine.options(s, bob, org.asyncttwiz.protocol.game.EnginePreferences.of(s)).first { it is Input.DeclareAttackers && it.attacks.isEmpty() }).getOrThrow()
        }
        val s = server.state().engine
        assertTrue(s.priority.holder == bob && !Stops.stop(s, bob))
        assertEquals("stale", server.act(alice, Input.PassPriority(bob), assumed = true).exceptionOrNull()?.message)
        server.seen(alice, server.head)
        assertTrue(server.act(alice, Input.PassPriority(bob), assumed = true).isSuccess)
    }

    // TRN-065, TRN-137 (owner, 2026-11-09; was abreview #11): an OK isn't tied to what the other player saw: it stands on the head
    @Test
    fun anOkStandsWhateverTheOtherPlayerHasSeen() {
        val server = AsyncServer(EngineGames(9))
        server.start()
        val alice = server.alice; val bob = server.bob
        val suggestion = ResultSuggestion(alice, GameResult.Draw)
        server.submit(Submission("r1", server.head, table = listOf(TableChange.Suggestion(null, suggestion))), alice).getOrThrow()
        server.submit(Submission("r2", server.head, listOf(Act.Perform(Input.AgreedResult(GameResult.Draw))),
            listOf(TableChange.Suggestion(suggestion, null))), bob).getOrThrow()
        assertEquals(GameResult.Draw, Engine.result(server.state().engine))
        val ok = Submission("c1", server.head, table = listOf(TableChange.ResultOk(alice, true)))
        assertTrue(server.submit(ok, alice).isSuccess, "Alice hasn't been shown Bob's agreement")
        assertEquals(setOf(alice), server.state().table.resultOks)
    }

    // abreview #12 (I-D56 §5, §14): the waiting bar's "is choosing · <card>" names the card only when the viewer can
    // see it; a choice from a card hidden from them gives no id the UI could show
    @Test
    fun theWaitingBarNamesOnlyACardTheViewerSees() {
        val sim = sim("Crow's Larceny", land = "Swamp", mixed = true)
        sim.bobToMain()
        val alice = sim.alice; val bob = sim.bob
        val bobs = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Swamp"))))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, "Crow's Larceny")), follow = answers(bob, alice)))
        sim.settle(only = listOf(bob))
        val waiting = assertIs<GameDevice.Status.Waiting>(bobs.status)
        val choosing = assertIs<GameDevice.Wait.Choosing>(waiting.reason)
        val state = bobs.model.engine
        val source = assertNotNull(choosing.source, "the spell on the Stack is public")
        assertTrue(source in Host.visible(state, bob))
        // The same choice as if from a card in Alice's hand (a "reveal this from your hand" trigger): no id
        val pending = assertNotNull(state.pending)
        val hidden = state.player(alice).hand.first()
        val from = when (val d = pending.decision) {
            is Decision.ChooseObjects -> d.copy(source = hidden)
            is Decision.ChooseOption -> d.copy(source = hidden)
            is Decision.May -> d.copy(source = hidden)
            is Decision.Targets -> d.copy(source = hidden)
            else -> error("unexpected decision $d")
        }
        state.setup.pending = pending.copy(decision = from)
        try {
            assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Choosing(null)), bobs.status)
        } finally { state.setup.pending = pending }
    }
}
