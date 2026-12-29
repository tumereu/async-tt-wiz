package org.asyncttwiz.server.game

import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.input.Input
import arcanum.engine.setup.DeckCard
import arcanum.engine.setup.GameResult as EngineResult
import arcanum.engine.setup.Seat
import arcanum.engine.state.CardId
import arcanum.engine.state.PlayerId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonObject
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.Act
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.GameSession
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.asyncttwiz.protocol.game.Submission
import org.asyncttwiz.protocol.EngineRewindRequest
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.decks.DeckService
import org.asyncttwiz.server.lobby.LobbyService
import org.asyncttwiz.server.generated.tables.ActivitySummary.ACTIVITY_SUMMARY
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * I-D54 phase 3 and I-D56 step A through the game service: a play started as engine state (the test seam [engineSeats],
 * or the decks parsed on the server) takes [GameAction.Submit]s in arrival order, refuses a stale
 * parent and an impossible input, stores and broadcasts each event, confirms an assumed input by the same real answer
 * and branches on another, keeps each player's local head and next stop (whose move it is, per viewer), rewinds (free,
 * or by an approved undo request), keeps play settings private, ends the play once its result is final, and serves its
 * state at the main line's head, also after a restart (cold: checkpoint plus events).
 */
class EngineGameServiceTest {
    private fun id() = UUID.randomUUID().toString()
    private fun account(runtime: ServiceRuntime, name: String): AccountService.Principal {
        val accounts = AccountService(runtime); accounts.register(name, "$name@example.invalid", "synthetic password")
        return accounts.authenticate(accounts.login("$name@example.invalid", "synthetic password")!!.token)!!
    }
    private class Stream(val games: GameService, val actor: AccountService.Principal, val game: GameSummary) {
        val hello = GameHello(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        val connection = UUID.randomUUID()
        val stream = games.open(actor, hello, connection, game.id, UUID.randomUUID().toString())
        fun command(action: GameAction): GameCommand {
            val scope = if (action is GameAction.SetAssumeReveals) GameScope(game.id)
                else if (action is GameAction.Submit || action.isEngine) GameScope(game.id, playId = games.head(actor, game.id).summary.playId)
                else GameScope(game.id, game.preparationRound, if (action == GameAction.AcceptInvitation) game.invitationId else null)
            return GameCommand(UUID.randomUUID().toString(), scope, action, stream.streamId, stream.generation)
        }
        fun admit(c: GameCommand) = games.admit(actor, hello, connection, c)
        fun result(c: GameCommand) = games.results(actor, game.id, listOf(c.requestId)).statuses.single().result!!
        fun execute(c: GameCommand): GameResult { admit(c); assertTrue(games.executeOne()); return result(c) }
        fun execute(a: GameAction) = execute(command(a))
    }

    private val names = List(16) { if (it % 2 == 0) "Forest" else "Mountain" } +
        List(24) { listOf("Elvish Seer", "Storm Spark", "Thicketwood Elves")[it % 3] }

    private fun <T> withService(test: (ServiceRuntime) -> T): T = withDatabase { _, runtime -> test(runtime) }

    private fun <T> withDatabase(test: (FreshDatabase, ServiceRuntime) -> T): T = FreshDatabase().start().use { db ->
        FoundationMigrations.migrate(db.settings)
        ServiceRuntime(db.settings).use { runtime ->
            runtime.start(); val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (!runtime.ready()) { assertTrue(System.nanoTime() < end); Thread.sleep(20) }
            test(db, runtime)
        }
    }

    /** A started game; its play is engine state when [engine] (seats from the seam, or the decks with [decks]). */
    private inner class Fixture(runtime: ServiceRuntime, engine: Boolean, decks: Boolean = false, tag: String = "",
        bobDefaults: PlaySettings? = null, deck: List<String> = names, reveals: AssumeReveals? = null) {
        val a = account(runtime, "EngineA$tag${if (engine) "" else "x"}"); val b = account(runtime, "EngineB$tag${if (engine) "" else "x"}")
        val games = GameService(runtime)
        val game: GameSummary
        val owner: Stream; val recipient: Stream
        init {
            val lobby = LobbyService(runtime); lobby.add(a, AddContact(id(), b.account.accountId))
            game = GameWire.json.decodeFromString(lobby.create(a, CreateInvitation(id(), b.account.accountId, "Engine Spark")).body)
            owner = Stream(games, a, game); recipient = Stream(games, b, game)
            recipient.execute(GameAction.AcceptInvitation)
            for ((actor, stream) in listOf(a to owner, b to recipient)) {
                val service = DeckService(runtime)
                val saved = service.create(actor, CreateDeck(id(), "Engine deck", listOf(org.asyncttwiz.server.TestPrintings.entry("Forest", 40))))
                val deck = GameWire.json.decodeFromString<SavedDeck>(saved.body)
                stream.execute(GameAction.SelectDeck(deck.deck.id, deck.deck.revision))
            }
            owner.execute(GameAction.SetStarter(StarterChoice(a.account.accountId)))
            // The game settings its creator chose in the lobby
            reveals?.let { assertEquals("accepted", owner.execute(GameAction.SetAssumeReveals(it)).outcome) }
            bobDefaults?.let { org.asyncttwiz.server.accounts.AccountSettingsService(runtime).set(b.account.accountId, AccountSettings(playDefaults = it)) }
            val seats = listOf(a, b).map { p -> PlayerId(p.account.accountId) }.map { p ->
                Seat(p, deck.mapIndexed { i, n -> DeckCard(CardId("${p.value}.$i"), Cards.definition(n)) })
            }
            engineSeats = if (!decks) { _ -> seats } else null
            try {
                owner.execute(GameAction.Ready); recipient.execute(GameAction.Ready)
            } finally { engineSeats = null }
        }

        fun snapshot(actor: AccountService.Principal = a): EngineSnapshot = games.head(actor, game.id).engine!!
        fun codec(actor: AccountService.Principal = a) = EngineJson(EngineJson.decodeDefinitions(snapshot(actor).definitions))
        fun device(actor: AccountService.Principal): GameSession {
            val snapshot = snapshot(actor)
            return GameSession(codec(actor).decodeModel(snapshot.state), snapshot.headId, PlayerId(actor.account.accountId))
        }
        fun attention(actor: AccountService.Principal) = games.head(actor, game.id).summary.attentionHolder
        fun revisions(actor: AccountService.Principal, after: String) = games.revisions(actor, game.id, after).revisions
        val alice get() = PlayerId(a.account.accountId)
        val bob get() = PlayerId(b.account.accountId)
    }

    @Test fun `submissions are taken in arrival order, a stale parent is refused, and each event is broadcast`() = withService { runtime ->
        val f = Fixture(runtime, engine = true)
        val codec = f.codec()
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        // The server started the game: Alice's mulligan declaration is open (starter as the lobby chose)
        assertEquals(f.alice, alice.model.engine.pending!!.decision.player)
        // TRN-027 (switchreview #5): Bob may declare his own mulligan meanwhile: his move too, as each viewer sees it
        assertEquals(f.b.account.accountId, f.attention(f.b))
        assertEquals(f.a.account.accountId, f.attention(f.a))
        val revision = f.games.head(f.a, f.game.id).summary.revision
        // Both act on the same event; Bob's arrives first (mulligans in any order, §8)
        val bobs = f.recipient.command(GameAction.Submit(bob.act(id(), Input.SetupAnswer(bob.me, Answer.Option("Keep")))))
        val open = alice.model.engine.pending!!.decision
        val alices = f.owner.command(GameAction.Submit(alice.act(id(), Input.Answer(open.id, Answer.Option("Keep")))))
        f.recipient.admit(bobs); f.owner.admit(alices)
        assertTrue(f.games.executeOne()); assertTrue(f.games.executeOne())
        assertEquals("accepted", f.recipient.result(bobs).outcome)
        val refused = f.owner.result(alices)
        assertEquals("rejected", refused.outcome); assertEquals("stale", refused.reason); assertNull(refused.detail)
        // The broadcast event is Bob's own; Alice's device drops hers and updates
        val broadcast = f.revisions(f.a, revision).mapNotNull { it.engineEvent }.map(codec::decodeEvent)
        assertEquals(1, broadcast.size)
        assertEquals(GameSession.Received.Confirmed, bob.receivedShown(broadcast.single()))
        assertTrue(alice.receivedShown(broadcast.single()) is GameSession.Received.Applied)
        assertTrue(alice.model.sameAs(bob.model))
        // Alice acts again on the new state; an input of the other player's is refused
        val again = alice.model.engine.pending!!.decision
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(again.id, Answer.Option("Keep"))))).outcome)
        val illegal = Submission(id(), alice.pending.single().id, listOf(Act.Perform(Input.PassPriority(bob.me))))
        assertEquals("refusedByEngine", f.recipient.execute(GameAction.Submit(illegal)).reason)
        // The head serves the state at the main line's head, warm and after a restart (cold)
        val warm = f.snapshot()
        assertEquals(alice.pending.single().id, warm.headId)
        assertTrue(codec.decodeModel(warm.state).sameAs(alice.model))
        assertEquals(1, codec.decodeModel(warm.state).engine.turn.number)
        assertEquals(warm, GameService(runtime).head(f.a, f.game.id).engine!!)
        // Conceding is an engine input: only for oneself; it ends the play at once (I-D56 §11)
        val concede = { by: PlayerId -> Submission(id(), warm.headId, listOf(Act.Perform(Input.Concede(by)))) }
        // Problem report JVPJ8Y: a plain "refusedByEngine" carries what the engine said, for the sender's log
        val notHers = f.owner.execute(GameAction.Submit(concede(bob.me)))
        assertEquals("refusedByEngine", notHers.reason)
        assertTrue(notHers.detail.orEmpty().contains("CR 104.3a"), "${notHers.detail}")
        val start = f.games.head(f.a, f.game.id).summary.revision
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(concede(bob.me))).outcome)
        val ended = f.games.head(f.a, f.game.id).summary
        assertEquals(GameLifecycle.LOBBY, ended.lifecycle)
        assertNull(ended.attentionHolder)
        val last = codec.decodeEvent(f.revisions(f.a, start).last().engineEvent!!)
        assertTrue(last.engine!!.steps.any { it.input == Input.Concede(bob.me) })
    }

    // I-D56 §3, §7, §8, TRN-058: Alice assumes Bob's keep and plays on: her move for both viewers; the same real answer
    // confirms it
    @Test fun `an assumed keep is confirmed by the same answer, whose move it is per viewer`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "c")
        val codec = f.codec()
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id,
            Answer.Option("Keep"))))).outcome)
        val aliceKeep = alice.pending.single()
        bob.receivedShown(aliceKeep)
        alice.receivedShown(aliceKeep)
        val open = alice.model.engine.pending!!.decision
        val before = f.games.head(f.a, f.game.id).summary.revision
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(open.id, Answer.Option("Keep")), assumed = true))).outcome)
        val assumed = alice.pending.single()
        assertEquals(f.alice, assumed.assumed?.assumedBy)
        // TRN-058 (I-D57): Bob's next stop is the assumed keep, but Alice plays on: the game waits for her alone, so it is
        // her move for both viewers
        assertEquals(f.a.account.accountId, f.attention(f.b))
        assertEquals(f.a.account.accountId, f.attention(f.a))
        val stored = f.revisions(f.b, before).last()
        assertEquals(f.a.account.accountId, stored.summary.attentionHolder)
        assertNull(stored.engine!!.moves, "the per-player table stays on the server")
        // §15: the waits for a real input that began while that player wasn't live are logged (nobody has the game open);
        // at the start both players' mulligans wait at once (switchreview #5)
        val rounds = runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
            .fetch("SELECT account_id, kind FROM engine_async_round ORDER BY ordinal").map { it.get(0).toString() to it.get(1, String::class.java) } }
        assertEquals(setOf(f.a.account.accountId to "keep", f.b.account.accountId to "keep"), rounds.take(2).toSet())
        // Bob answers the same at his local head: confirmed, no new event
        val head = f.snapshot().headId
        val confirm = f.recipient.execute(GameAction.Submit(bob.act(id(), Input.Answer(open.id, Answer.Option("Keep")))))
        assertEquals("accepted", confirm.outcome)
        assertEquals(head, f.snapshot().headId)
        val revision = f.revisions(f.b, before).last()
        assertEquals(assumed.id, revision.engine!!.confirmed)
        assertEquals(assumed.id, f.snapshot().localHeads[f.b.account.accountId])
        assertTrue(codec.decodeModel(f.snapshot().state).engine.turn.number == 1)
    }

    // SYS-077, SYS-134, HIS-109, HIS-211 (owner 2026-11-07): Bob's keep crosses Alice's assumption of it on the wire, with a move of his made
    // on it right behind: the keep is the assumption's confirmation (accepted, no new event, his local head past it) and
    // his next move, made on his keep, is taken on the assumption instead of refused as stale
    @Test fun `a matching answer that crossed the assumption confirms it and the moves made on it are taken`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "x")
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        val aliceKeep = alice.pending.single()
        bob.receivedShown(aliceKeep); alice.receivedShown(aliceKeep)
        val open = alice.model.engine.pending!!.decision
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(open.id, Answer.Option("Keep")), assumed = true))).outcome)
        val assumed = alice.pending.single()
        // Bob's keep and a table-only move of his on it, both made before the assumption reached him
        val keep = bob.act(id(), Input.Answer(open.id, Answer.Option("Keep")))
        val early = bob.act(id(), null, listOf(org.asyncttwiz.protocol.game.TableChange.EarlyAnswered("early:bob", null,
            org.asyncttwiz.protocol.game.EarlyAnswer(f.bob, "early:bob", Answer.YesNo(true)))))
        assertEquals(keep.id, early.parentId)
        val before = f.games.head(f.a, f.game.id).summary.revision
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(keep)).outcome)
        assertEquals(assumed.id, f.snapshot().headId, "no new event")
        assertEquals(assumed.id, f.revisions(f.b, before).last().engine!!.confirmed)
        assertEquals(assumed.id, f.snapshot().localHeads[f.b.account.accountId], "confirmed: his local head past it")
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(early)).outcome, "taken on the assumption, not stale")
        val head = f.codec().decodeEvent(f.snapshot().events.last())
        assertEquals(early.id, head.id)
        assertEquals(assumed.id, head.parentId)
        assertEquals(early.table, head.table)
    }

    // HIS-115, HIS-193, HIS-117 (owner 2026-11-15): Bob's mulligan at Alice's assumed keep is made on his local head on the same line
    // and her line is made again on top of it (the keep, his first mulligan being free): it stands, her local head
    // moves to the keep made again, no branch notice; the old line is kept, shown to nobody, and her inputs on it are stale
    @Test fun `another opening answer at the assumed keep makes the line again`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "b")
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        val aliceKeep = alice.pending.single()
        bob.receivedShown(aliceKeep); alice.receivedShown(aliceKeep)
        val open = alice.model.engine.pending!!.decision
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(open.id, Answer.Option("Keep")), assumed = true)))
        val discarded = alice.pending.single()
        // Bob mulligans at his local head (the start, moved to Alice's keep by his submission), on the same line
        val builder = EventBuilder(bob.model, id(), aliceKeep.id, f.b.account.accountId)
        builder.perform(Input.Answer(open.id, Answer.Option("Mulligan")))
        builder.answerRandoms()
        val mulligan = builder.build()
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(Submission.of(mulligan))).outcome)
        val snapshot = f.snapshot()
        assertEquals(0, snapshot.lines, "no new line")
        val line = snapshot.events.map(f.codec()::decodeEvent)
        val after = line.dropWhile { it.id != mulligan.id }
        assertEquals(mulligan, after.first())
        // The keep made again as Alice's assumption about Bob
        assertEquals(1, after.size - 1, "the first mulligan is free (TRN-062): the keep alone")
        assertTrue(after.drop(1).all { it.author == f.a.account.accountId && it.assumed?.assumedBy == f.alice })
        assertEquals(discarded.id, after.last().carriedFrom)
        assertEquals(after.last().id, snapshot.headId)
        assertEquals(after.last().id, snapshot.localHeads[f.a.account.accountId], "her local head on the keep made again")
        assertEquals(mulligan.id, snapshot.localHeads[f.b.account.accountId])
        assertEquals(1, f.codec().decodeModel(snapshot.state).engine.turn.number)
        assertEquals(emptyList<String>(), snapshot.takenBack)
        // LOB-116: nothing was taken back: no branch notice
        assertNotEquals(true, runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
            .select(ACTIVITY_SUMMARY.BRANCHED).from(ACTIVITY_SUMMARY).where(ACTIVITY_SUMMARY.ACCOUNT_ID.eq(UUID.fromString(f.a.account.accountId)))
            .and(ACTIVITY_SUMMARY.GAME_ID.eq(UUID.fromString(f.game.id))).and(ACTIVITY_SUMMARY.KIND.eq("GAME")).fetchOne(ACTIVITY_SUMMARY.BRANCHED) })
        // HIS-117: Bob's device opens at his mulligan with her assumptions buffered, stopped before them
        val (opened, _) = org.asyncttwiz.protocol.game.GameDevice.load(snapshot, f.bob) { id() }
        opened.playToStop()
        assertTrue(opened.status is org.asyncttwiz.protocol.game.GameDevice.Status.Stopped, "stopped: ${opened.status}")
        assertEquals(0, opened.model.engine.turn.number)
        // Her later input on the discarded line is stale
        val late = Submission(id(), discarded.id, listOf(Act.Perform(Input.PassPriority(f.alice))))
        assertEquals("stale", f.owner.execute(GameAction.Submit(late)).reason)
    }

    // HIS-115, HIS-116, TRN-124 (problem report QJL33K): Alice keeps, assumes Bob's keep and casts a look at her top four cards,
    // taking a Forest from among them; Bob's mulligan makes her line again on the server and it all stands, the pick too (the
    // cards looked at named by their position among the choice's cards): nothing taken back, the Forest in her hand.
    // Each game's secret is random: a deal without the Communion in her hand or a Forest among her top four cards (about one in
    // seventeen: no choice to make, the passes went on into Bob's turn and were refused there) is dealt again in a new game.
    @Test fun `the server's re-apply keeps a choice among the cards looked at`() = withService { runtime ->
        for (deal in 1..10) if (reapplyKeepsTheChoice(runtime, deal)) return@withService
        fail<Unit>("no deal of ten had the Communion in her hand and a Forest among her top four cards")
    }

    /** [the server's re-apply keeps a choice among the cards looked at] in a new game: false when its deal doesn't serve. */
    private fun reapplyKeepsTheChoice(runtime: ServiceRuntime, deal: Int): Boolean {
        val communion = Cards.invent("Ember Communion", "{0}", "Sorcery",
            "Look at the top four cards of your library. You may reveal a land card from among them and put it into your hand. " +
                "Put the rest on the bottom of your library in a random order.")
        val f = Fixture(runtime, engine = true, tag = "l$deal", deck = List(20) { "Forest" } + List(20) { communion })
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        fun send(submission: Submission) {
            assertEquals("accepted", f.owner.execute(GameAction.Submit(submission)).outcome)
            alice.receivedShown(alice.pending.first())
        }
        send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))
        val aliceKeep = alice.events.last()
        bob.receivedShown(aliceKeep)
        send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")), assumed = true))
        fun passUntil(done: (arcanum.engine.state.GameState) -> Boolean) {
            for (i in 0 until 30) {
                val s = alice.model.engine
                if (done(s)) return
                val holder = s.priority.holder!!
                send(alice.act(id(), Input.PassPriority(holder), assumed = holder != f.alice))
            }
            fail<Unit>("not reached")
        }
        passUntil { it.turn.active == f.alice && it.turn.step == arcanum.api.TurnStep.PrecombatMain && it.priority.holder == f.alice }
        fun named(o: arcanum.engine.state.ObjectId) = alice.model.engine.obj(o)?.definition?.faces?.first()?.name
        val card = alice.model.engine.player(f.alice).hand.firstOrNull { named(it) == communion }
            ?: return false.also { println("deal $deal: no Ember Communion in her hand, dealt again") }
        send(alice.act(id(), Input.Cast(f.alice, card)))
        passUntil { it.pending != null || it.stack.isEmpty() }
        if (alice.model.engine.pending == null) return false.also { println("deal $deal: no land among her top four cards (no choice), dealt again") }
        val d = alice.model.engine.pending!!.decision as arcanum.engine.decision.Decision.ChooseObjects
        val land = d.options.first { alice.model.engine.obj(it)?.definition?.faces?.first()?.name == "Forest" }
        send(alice.act(id(), Input.Answer(d.id, Answer.Objects(listOf(land)))))
        passUntil { it.stack.isEmpty() && it.pending == null }
        val handBefore = alice.model.engine.player(f.alice).hand.toList()
        // Bob mulligans at his local head (Alice's keep)
        val builder = EventBuilder(bob.model, id(), aliceKeep.id, f.b.account.accountId)
        builder.perform(Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Mulligan")))
        builder.answerRandoms()
        val mulligan = builder.build()
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(Submission.of(mulligan))).outcome)
        val snapshot = f.snapshot()
        val after = snapshot.events.map(f.codec()::decodeEvent).dropWhile { it.id != mulligan.id }.drop(1)
        assertTrue(after.isNotEmpty() && after.all { it.carriedFrom != null }, "her whole line made again")
        val picked = (land as arcanum.engine.state.ObjectId.Card).card
        assertTrue(after.any { e -> e.engine?.steps.orEmpty().any { step ->
            (((step.input as? Input.Answer)?.answer as? Answer.Objects)?.chosen?.singleOrNull() as? arcanum.engine.state.ObjectId.Card)?.card == picked } },
            "the pick made again")
        assertEquals(after.last().id, snapshot.headId)
        assertEquals(after.last().id, snapshot.localHeads[f.a.account.accountId], "her local head on the event made from hers")
        assertEquals(emptyList<String>(), snapshot.takenBack)
        assertEquals(handBefore, f.codec().decodeModel(snapshot.state).engine.player(f.alice).hand.toList(), "the Forest in her hand")
        return true
    }

    // HIS-115, HIS-196, HIS-087, HIS-204, HIS-042 (spec §3.6): Bob mulligans twice (the first is free), Alice assumes his keep (its stand-in
    // bottom choice, then the keep), Bob's own bottom choice re-applies her line; his undo of that bottom choice is free (it
    // showed him nothing new; her line isn't taken back) and makes her line again on the point it lands on: the first event
    // made starts the rewind's new line, her local head moves to the event made from hers, his stays at the undo's point
    @Test fun `a rewind of the other player's to before the assumed keep makes the line again`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "r")
        val alice = f.device(f.a)
        val bob = f.device(f.b)
        fun submit(stream: Stream, submission: Submission) = assertEquals("accepted", stream.execute(GameAction.Submit(submission)).outcome)
        submit(f.owner, alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))
        val aliceKeep = alice.pending.single()
        bob.receivedShown(aliceKeep); alice.receivedShown(aliceKeep)
        val mulligans = List(2) {
            submit(f.recipient, bob.act(id(), Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Mulligan"))))
            bob.pending.single().also { bob.receivedShown(it); alice.receivedShown(it) }
        }
        // Alice, shown his mulligans, presses Premove turn 1: the stand-in bottom choice, then the keep
        assertEquals("accepted", f.owner.execute(GameAction.EngineSeen(mulligans.last().id)).outcome)
        repeat(2) {
            val keep = org.asyncttwiz.protocol.game.Reapply.assumedKeep(alice.model.engine, f.alice)!!
            submit(f.owner, alice.act(id(), keep, assumed = true))
            alice.receivedShown(alice.pending.single())
        }
        assertEquals(1, alice.model.engine.turn.number)
        val d = bob.model.engine.pending!!.decision as arcanum.engine.decision.Decision.ChooseObjects
        submit(f.recipient, bob.act(id(), Input.Answer(d.id, Answer.Objects(bob.model.engine.player(f.bob).hand.take(d.min)))))
        val lines = f.snapshot().lines
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRewind(mulligans.last().id)).outcome, "free")
        val snapshot = f.snapshot()
        assertEquals(lines + 1, snapshot.lines)
        val after = snapshot.events.map(f.codec()::decodeEvent).dropWhile { it.id != mulligans.last().id }.drop(1)
        assertEquals(2, after.size, "the stand-in bottom choice and the keep made again")
        assertTrue(after.all { it.author == f.a.account.accountId && it.assumed?.assumedBy == f.alice })
        assertEquals(snapshot.lines, after.first().startsLine, "the first event made starts the rewind's new line")
        assertNotNull(after.last().carriedFrom)
        assertEquals(after.last().id, snapshot.headId)
        assertEquals(after.last().id, snapshot.localHeads[f.a.account.accountId], "her local head on the event made from hers")
        assertEquals(mulligans.last().id, snapshot.localHeads[f.b.account.accountId], "his at the undo's point")
        assertEquals(1, f.codec().decodeModel(snapshot.state).engine.turn.number)
        assertEquals(null, snapshot.rewindRequest)
    }

    // I-D56 §10, HIS-086: a free undo rewinds at once: it only pops events (owner's rule 2026-11-04), and the next event
    // there starts the new line; past the other player's input it is a request
    @Test fun `free undo, an undo request and its answer`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "u")
        val alice = f.device(f.a)
        val start = f.snapshot().headId
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        // Only Alice's own keep after the start, nothing new shown: free
        val undo = f.owner.execute(GameAction.EngineRewind(start))
        assertEquals("accepted", undo.outcome)
        val after = f.snapshot()
        assertEquals(1, after.lines)
        assertEquals(start, after.headId, "nothing of the rewind's own is added")
        val rewind = f.revisions(f.a, undo.commitRevision!!.let { (it.toLong() - 1).toString() }).single()
        assertEquals(start, rewind.engine!!.target)
        assertNull(rewind.engineEvent)
        // Both keep; Alice's undo past Bob's keep needs his approval. Her keep made again must start the new line
        val fresh = f.device(f.a)
        val keep = Input.Answer(fresh.model.engine.pending!!.decision.id, Answer.Option("Keep"))
        assertEquals("stale", f.owner.execute(GameAction.Submit(f.device(f.a).act(id(), keep))).reason)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(fresh.act(id(), keep, newLine = 1))).outcome)
        val target = f.snapshot().headId
        val bob = f.device(f.b)
        f.recipient.execute(GameAction.Submit(bob.act(id(), Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        assertEquals("requestNeeded", f.owner.execute(GameAction.EngineRewind(target)).reason)
        assertEquals("accepted", f.owner.execute(GameAction.EngineRequestRewind(target, "misclick")).outcome)
        assertEquals(EngineRewindRequest(f.a.account.accountId, target, "misclick"), f.snapshot(f.b).rewindRequest)
        // While it is open nobody sends game inputs; the requester can't answer it
        val pass = Submission(id(), f.snapshot().headId, listOf(Act.Perform(Input.PassPriority(f.alice))))
        assertEquals("rewindRequested", f.owner.execute(GameAction.Submit(pass)).reason)
        assertEquals("otherPlayerRequired", f.owner.execute(GameAction.EngineAnswerRewind(true)).reason)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineAnswerRewind(true)).outcome)
        val approved = f.snapshot()
        assertNull(approved.rewindRequest)
        assertEquals(2, approved.lines)
        assertEquals(target, approved.headId)
        assertEquals(approved.headId, approved.localHeads[f.b.account.accountId])
    }

    /** Alice assumes Bob's pass in her upkeep and plays on: the fixture, the board and point at the assumption, Alice's line of events with the
     * place of that pass in it, and the line counter. */
    private class LineAhead(val f: Fixture, val parent: String, val model: GameModel, val line: List<String>, val assumed: Int, val lines: Int,
        val start: String, val bobKeep: Submission) {
        /** Bob at the assumption; his answer there, an Idle Flicker cast instead of the pass, begins line [newLine]. */
        fun flicker(id: String, newLine: Int): Submission {
            val bob = GameSession(model.copy(), parent, f.bob)
            val card = bob.model.engine.player(f.bob).hand.first { bob.model.engine.obj(it)?.definition?.faces?.first()?.name == "Idle Flicker" }
            return bob.act(id, Input.Cast(f.bob, card), newLine = newLine)
        }
    }

    private fun lineAfterAssumedPass(runtime: ServiceRuntime, tag: String): LineAhead {
        val flash = Cards.invent("Idle Flicker", "{0}", "Instant", "You gain 1 life.")
        val f = Fixture(runtime, engine = true, tag = tag, deck = List(40) { flash })
        val alice = f.device(f.a)
        val start = alice.tip
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id,
            Answer.Option("Keep"))))).outcome)
        val bobKeep = f.device(f.b)
        val keep = bobKeep.act(id(), Input.Answer(bobKeep.model.engine.pending!!.decision.id, Answer.Option("Keep")))
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(keep)).outcome)
        val keeps = f.device(f.a)
        // Alice passes on, assuming Bob's passes: the first of them is the assumption Bob answers
        var atAssumption: Pair<String, GameModel>? = null
        var assumed = -1
        val line = mutableListOf<String>()
        for (i in 0 until 8) {
            val s = keeps.model.engine
            val holder = s.priority.holder ?: break
            if (holder == f.bob && atAssumption == null) { atAssumption = keeps.tip to keeps.model.copy(); assumed = line.size }
            val submission = keeps.act(id(), Input.PassPriority(holder), assumed = holder != f.alice)
            assertEquals("accepted", f.owner.execute(GameAction.Submit(submission)).outcome)
            keeps.receivedShown(keeps.pending.first())
            line += submission.id
        }
        val (parent, model) = atAssumption!!
        assertTrue(assumed >= 0 && line.size > assumed + 2, "Alice played on after the assumed pass: $line")
        return LineAhead(f, parent, model, line, assumed, f.snapshot().lines, start, keep)
    }

    /** [lineAfterAssumedPass], and Alice asks to undo to a point past the assumed pass, from the tip of her line. */
    private fun requestAfterAssumedPass(runtime: ServiceRuntime, tag: String): LineAhead = lineAfterAssumedPass(runtime, tag).also {
        assertEquals("accepted", it.f.owner.execute(GameAction.EngineRequestRewind(it.line[it.assumed + 1], "misclick")).outcome)
    }

    // HIS-297, HIS-106, HIS-097, HIS-042 (owner, 2026-12-24): Bob answers the assumption of his pass with an instant: Alice's line from it is discarded and she is taken back there. He
    // undoes it, nothing else having happened: her line is the main line again as it was, sent to both devices; she is at its end with nothing taken back to show, he at his
    // decision, and a new line is due. So it is a second time; a server started anew has the same, and his pass there then confirms hers
    @Test fun `an answer undone brings back the line it had left`() = withService { runtime ->
        val r = lineAfterAssumedPass(runtime, "la")
        val f = r.f
        val (a, b) = f.a.account.accountId to f.b.account.accountId
        val whole = f.snapshot()
        assertEquals(r.line.last(), whole.headId)
        val board = f.codec().decodeModel(whole.state)
        repeat(2) {
            val lines = f.snapshot().lines
            val answer = r.flicker(id(), lines + 1)
            assertEquals("accepted", f.recipient.execute(GameAction.Submit(answer)).outcome)
            val answered = f.snapshot()
            assertEquals(answer.id, answered.headId)
            assertEquals(r.parent, answered.localHeads[a], "taken back to where he answered")
            assertTrue(answered.takenBack.isNotEmpty(), "and shown so when she opens the game")
            val undo = f.recipient.execute(GameAction.EngineRewind(r.parent))
            assertEquals("accepted", undo.outcome, undo.reason)
            val after = f.snapshot()
            assertEquals(whole.headId, after.headId)
            assertEquals(whole.headId, after.localHeads[a], "she is where she was")
            assertEquals(r.parent, after.localHeads[b], "he at his decision")
            assertEquals(emptyList<String>(), after.takenBack, "nothing happened for her")
            assertEquals(lines + 2, after.lines)
            assertFalse(after.lineBranch, "an undo's line")
            assertTrue(f.codec().decodeModel(after.state).sameAs(board))
            // The same undo once more (a second tap before the first one's answer came): nothing of his is there to take back
            assertEquals("noChange", f.recipient.execute(GameAction.EngineRewind(r.parent)).reason)
            assertEquals(whole.headId, f.snapshot().headId)
            for (p in listOf(f.a, f.b)) {
                val sent = f.revisions(p, (undo.commitRevision!!.toLong() - 1).toString()).single()
                assertEquals(r.parent, sent.engine!!.target)
                assertFalse(sent.engine!!.reload)
                assertEquals(r.line.drop(r.assumed), (listOf(sent.engineEvent!!) + sent.engine!!.events).map { f.codec().decodeEvent(it).id })
            }
        }
        val cold = GameService(runtime).head(f.a, f.game.id).engine!!
        assertEquals(whole.headId, cold.headId)
        assertTrue(f.codec().decodeModel(cold.state).sameAs(board))
        val pass = GameSession(r.model.copy(), r.parent, f.bob).act(id(), Input.PassPriority(f.bob))
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(pass)).outcome)
        assertEquals(whole.headId, f.snapshot().headId, "what she assumed")
        assertEquals(r.line[r.assumed], f.snapshot().localHeads[b])
    }

    // HIS-297, LOB-116 (owner, 2026-12-24): Bob's answer took Alice's later actions back, which she is to be told; he undoes it before she has seen that and they stand again: nothing to tell
    @Test fun `the notice of an answer goes once it is undone`() = withService { runtime ->
        val r = lineAfterAssumedPass(runtime, "ld")
        val f = r.f
        val activities = org.asyncttwiz.server.activity.ActivityService(runtime)
        fun notice() = activities.page(f.a, null).readyNotices.orEmpty().singleOrNull { it.kind == ActivityKind.GAME && it.gameId == f.game.id }?.notice
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), f.snapshot().lines + 1))).outcome)
        assertTrue(requireNotNull(notice()) { "she is to be told" }.branched)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRewind(r.parent)).outcome)
        assertNull(notice())
    }

    // HIS-297, HIS-210 (owner, 2026-12-24): Alice's undo request went with the line his answer left, and is open again with it once he undoes that
    @Test fun `an undo request that went with the line an answer had left comes back with it`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "le")
        val f = r.f
        assertNotNull(f.snapshot().rewindRequest)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), f.snapshot().lines + 1))).outcome)
        assertNull(f.snapshot().rewindRequest)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRewind(r.parent)).outcome)
        assertEquals(r.line.last(), f.snapshot().headId)
        assertEquals(EngineRewindRequest(f.a.account.accountId, r.line[r.assumed + 1], "misclick"), f.snapshot().rewindRequest)
    }

    // HIS-297, HIS-210, HIS-108 (owner, 2026-12-24): the same when her phone had shown his answer and was closed: with her request open again her place is where she asked from, so it doesn't hold him
    // at the decision he is at again. Without a request the undo is shown to her first, from the point he answered at
    @Test fun `an undo request that comes back doesn't hold who undid the answer`() = withService { runtime ->
        for (asks in listOf(true, false)) {
            val r = if (asks) requestAfterAssumedPass(runtime, "lf") else lineAfterAssumedPass(runtime, "lg")
            val f = r.f
            val (a, b) = f.a.account.accountId to f.b.account.accountId
            assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), f.snapshot().lines + 1))).outcome)
            assertEquals("accepted", f.owner.execute(GameAction.EngineSeen(f.snapshot().headId)).outcome)
            assertEquals(f.snapshot().headId, f.snapshot().localHeads[a], "she saw it")
            assertEquals("accepted", f.recipient.execute(GameAction.EngineRewind(r.parent)).outcome)
            val after = f.snapshot()
            assertEquals(r.line.last(), after.headId)
            assertEquals(asks, after.rewindRequest != null)
            assertEquals(if (asks) r.line.last() else r.parent, after.localHeads[a])
            assertEquals(if (asks) null else b, after.undoneBy)
            assertEquals(asks, after.takenBack.isEmpty())
            val again = f.recipient.execute(GameAction.Submit(r.flicker(id(), after.lines + 1)))
            assertEquals("accepted", again.outcome, again.reason)
            assertNull(f.snapshot().rewindRequest)
        }
    }

    // HIS-297, HIS-086 (owner, 2026-12-24): Alice answered Bob's instant with her own: taking his back needs her approval then, and her line stays away
    @Test fun `the line an answer had left stays away once the other player acted`() = withService { runtime ->
        val r = lineAfterAssumedPass(runtime, "lb")
        val f = r.f
        val lines = f.snapshot().lines
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), lines + 1))).outcome)
        val passes = f.device(f.b)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(passes.act(id(), Input.PassPriority(f.bob)))).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineSeen(f.snapshot().headId)).outcome)
        val alice = f.device(f.a)
        val card = alice.model.engine.player(f.alice).hand.first { alice.model.engine.obj(it)?.definition?.faces?.first()?.name == "Idle Flicker" }
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Cast(f.alice, card)))).outcome)
        assertEquals("requestNeeded", f.recipient.execute(GameAction.EngineRewind(r.parent)).reason)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRequestRewind(r.parent, "sorry")).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineAnswerRewind(true)).outcome)
        val after = f.snapshot()
        assertEquals(r.parent, after.headId)
        assertEquals(r.parent, after.localHeads[f.b.account.accountId])
        assertEquals(lines + 2, after.lines)
    }

    // HIS-297 (owner, 2026-12-24): a line that is too long to send (hundreds of a macro's rounds) stands again just the same; the devices are told to load the game
    @Test fun `a line standing again that is too long to send is loaded`() = withService { runtime ->
        val r = lineAfterAssumedPass(runtime, "lc")
        val f = r.f
        f.games.engineGames.lineSent = 100
        val whole = f.snapshot()
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), whole.lines + 1))).outcome)
        val (alice, _) = org.asyncttwiz.protocol.game.GameDevice.load(f.snapshot(), f.alice) { id() }
        val undo = f.recipient.execute(GameAction.EngineRewind(r.parent))
        assertEquals("accepted", undo.outcome, undo.reason)
        assertEquals(whole.headId, f.snapshot().headId)
        assertEquals(whole.headId, f.snapshot().localHeads[f.a.account.accountId])
        val sent = f.revisions(f.a, (undo.commitRevision!!.toLong() - 1).toString()).single()
        assertNull(sent.engineEvent)
        assertEquals(emptyList<String>(), sent.engine!!.events)
        assertTrue(sent.engine!!.reload)
        assertFalse(alice.needsReload)
        alice.revision(emptyList(), sent.engine)
        assertTrue(alice.needsReload)
    }

    // HIS-210 (owner 2026-12-12): Bob's own undo request, made at his decision before he reached Alice's request (her point lies
    // past her assumed pass of his), is a move at his tip that differs from what she assumed: a branch. Her line from the
    // assumption goes at once with her request, his request is the one open, shown to her at the point she is taken back to;
    // denied, her discarded moves stay discarded
    @Test fun `an own undo request before reaching the other's request branches and opens instead`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "rqo")
        val f = r.f
        // Back past Alice's keep: her real input, so it needs her consent
        assertEquals("requestNeeded", f.recipient.execute(GameAction.EngineRewind(r.start)).reason)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRequestRewind(r.start, "oops")).outcome)
        val after = f.snapshot()
        assertEquals(EngineRewindRequest(f.b.account.accountId, r.start, "oops"), after.rewindRequest, "Bob's request is the one open")
        assertEquals(EngineRewindRequest(f.b.account.accountId, r.start, "oops"), f.snapshot(f.b).rewindRequest)
        assertEquals(r.parent, after.headId, "Alice's line from the assumed pass went")
        assertEquals(r.parent, after.localHeads[f.a.account.accountId], "Alice is taken back to the point Bob asked from")
        assertEquals(r.lines + 1, after.lines)
        assertTrue(after.lineBranch, "the new line is a branch's")
        // Denied: Bob is back at his decision, Alice's discarded moves stay discarded
        assertEquals("accepted", f.owner.execute(GameAction.EngineAnswerRewind(false)).outcome)
        val denied = f.snapshot()
        assertNull(denied.rewindRequest)
        assertEquals(r.parent, denied.headId)
        val bob = GameSession(r.model.copy(), r.parent, f.bob)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(bob.act(id(), Input.PassPriority(f.bob), newLine = denied.lines))).outcome)
    }

    // HIS-210 (owner 2026-12-12): accepted, Bob's request made that way takes the line back as any undo
    @Test fun `an own undo request that branched past the other's request is accepted as any`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "rqa")
        val f = r.f
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRequestRewind(r.start, "oops")).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineAnswerRewind(true)).outcome)
        val after = f.snapshot()
        assertNull(after.rewindRequest)
        assertEquals(r.start, after.headId)
    }

    // HIS-210 (owner 2026-12-12): Bob's own undo that needs no consent (back before his keep: only his keep and Alice's passes
    // before the assumption, her line from it not counted) at his decision before he reached her request simply happens: a branch
    @Test fun `a free own undo before reaching the other's request branches`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "rqf")
        val f = r.f
        val keep = r.bobKeep
        assertEquals("accepted", f.recipient.execute(GameAction.EngineRewind(keep.parentId)).outcome)
        val after = f.snapshot()
        assertNull(after.rewindRequest, "Alice's request went with her line")
        assertEquals(keep.parentId, after.headId)
        assertEquals(r.lines + 1, after.lines)
    }

    // HIS-210, HIS-187 (owner 2026-12-12, problem report FRY44N): an undo request is a move at the tip of the requester's line.
    // Bob's same pass at Alice's assumed one, before the point she asked from, confirms it and is taken although the request is
    // open; the request stands, and anything of his from that point on is held back by it
    @Test fun `the same answer at an assumption before an undo request's point is taken and the request stands`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "rqc")
        val f = r.f
        val bob = GameSession(r.model.copy(), r.parent, f.bob)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(bob.act(id(), Input.PassPriority(f.bob)))).outcome)
        assertNotNull(f.snapshot().rewindRequest, "the request stands")
        assertNotNull(f.snapshot(f.b).rewindRequest)
        assertEquals(r.lines, f.snapshot().lines, "no branch")
        // From the point the request was asked from on, it holds Bob
        val past = Submission(id(), r.line.last(), listOf(Act.Perform(Input.PassPriority(f.bob))))
        assertEquals("rewindRequested", f.recipient.execute(GameAction.Submit(past)).reason)
    }

    // HIS-210, HIS-187, HIS-097 (owner 2026-12-12, problem report FRY44N): Bob's free instant at Alice's assumed pass instead
    // branches, taken although her request is open; the request goes with the discarded line (its point never comes)
    @Test fun `a different answer at an assumption before an undo request's point branches and the request goes`() = withService { runtime ->
        val r = requestAfterAssumedPass(runtime, "rqb")
        val f = r.f
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(r.flicker(id(), r.lines + 1))).outcome)
        val after = f.snapshot()
        assertNull(after.rewindRequest)
        assertNull(f.snapshot(f.b).rewindRequest)
        assertEquals(r.lines + 1, after.lines)
    }

    // HIS-232, LOB-135, HIS-202 (owner 2026-11-19, N15): the host's game setting "Undo past the other player's passes needs a
    // request" is kept with the game (off by default) and the server's rewind check honours it: Alice's undo past Bob's own
    // pass is refused while it is on and taken at once once she turns it off
    @Test fun `the undo past passes setting decides whether the other player's pass needs a request`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "up")
        assertEquals(false, f.games.head(f.b, f.game.id).summary.assumeReveals.undoPastPasses)
        assertEquals("notHost", f.recipient.execute(GameAction.SetAssumeReveals(AssumeReveals(undoPastPasses = true))).reason)
        assertEquals("accepted", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals(undoPastPasses = true))).outcome)
        assertEquals(AssumeReveals(undoPastPasses = true), f.games.head(f.b, f.game.id).summary.assumeReveals)
        val alice = f.device(f.a)
        fun send(submission: Submission) {
            assertEquals("accepted", f.owner.execute(GameAction.Submit(submission)).outcome)
            alice.receivedShown(alice.pending.first())
        }
        send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))
        val bobKeep = f.device(f.b)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(bobKeep.act(id(),
            Input.Answer(bobKeep.model.engine.pending!!.decision.id, Answer.Option("Keep"))))).outcome)
        // Alice passes in her first upkeep: Bob holds priority there
        val mine = f.device(f.a)
        assertEquals(f.alice, mine.model.engine.priority.holder)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(mine.act(id(), Input.PassPriority(f.alice)))).outcome)
        val target = f.snapshot().headId
        val bob = f.device(f.b)
        assertEquals(f.bob, bob.model.engine.priority.holder)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(bob.act(id(), Input.PassPriority(f.bob)))).outcome)
        assertEquals("requestNeeded", f.owner.execute(GameAction.EngineRewind(target)).reason)
        assertEquals("accepted", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals())).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineRewind(target)).outcome, "his pass doesn't count by default")
        assertEquals(target, f.snapshot().headId)
    }

    // HIS-042, LOB-135 (owner 2026-11-26, playtest F): "Reshuffle libraries on undo" and "on branch" are the game's, set by its creator
    // in the lobby only (refused while a match is on; the other settings still change); with "on undo" off Alice's free undo of
    // her keep keeps the libraries' order: her keep made again starts the undo's line without a reshuffle, the server making the
    // same event as her device
    @Test fun `the reshuffle switches are the lobby's and the server's undo line follows them`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "rs", reveals = AssumeReveals(reshuffleOnUndo = false))
        assertEquals(AssumeReveals(reshuffleOnUndo = false), f.games.head(f.b, f.game.id).summary.assumeReveals)
        assertEquals("lifecycleEnded", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals())).reason)
        assertEquals("lifecycleEnded", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals(reshuffleOnUndo = false, reshuffleOnBranch = false))).reason)
        assertEquals("accepted", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals(hands = true, reshuffleOnUndo = false))).outcome)
        val start = f.snapshot().headId
        val libraries = f.codec().decodeModel(f.snapshot().state).engine.let { e -> e.players.map { e.player(it.id).library.toList() } }
        val alice = f.device(f.a)
        val keep = Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), keep))).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineRewind(start)).outcome)
        val undone = f.snapshot()
        assertEquals(1, undone.lines)
        assertEquals(false, undone.lineBranch, "an undo's line")
        val again = f.device(f.a)
        val sent = again.act(id(), keep, newLine = undone.lines, reshuffle = false)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(sent)).outcome)
        val made = again.pending.single()
        assertEquals(1, made.startsLine)
        assertTrue(made.engine!!.steps.none { it.input == null }, "no reshuffle step")
        val head = f.codec().decodeModel(f.snapshot().state)
        assertEquals(again.pending.single().id, f.snapshot().headId)
        assertTrue(head.sameAs(again.model), "the server made her device's event")
        assertEquals(libraries, head.engine.let { e -> e.players.map { e.player(it.id).library.toList() } }, "the libraries keep their order")
    }

    // HIS-108, HIS-205 (owner playtest 2026-11-07): Alice's free undo takes back her keep that Bob's device had shown: his local
    // head goes to the undo's point and his snapshot keeps what he had been shown with who undid, so a device opening
    // the game shows the undo (where he left it, then the rewind as it is live); his device's report of that head (the
    // undo shown) clears it
    @Test fun `an undo of events the other player had seen stays with their seat until shown`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "us")
        val alice = f.device(f.a)
        val start = f.snapshot().headId
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        val keep = alice.pending.single()
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(keep.id)).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineRewind(start)).outcome)
        val snapshot = f.snapshot(f.b)
        assertEquals(start, snapshot.headId)
        assertEquals(start, snapshot.localHeads[f.b.account.accountId])
        assertEquals(listOf(keep.id), snapshot.takenBack.map { f.codec().decodeEvent(it).id })
        assertEquals(f.a.account.accountId, snapshot.undoneBy)
        // Nothing of it for the player who undid
        assertEquals(emptyList<String>(), f.snapshot().takenBack)
        assertNull(f.snapshot().undoneBy)
        val (left, _) = org.asyncttwiz.protocol.game.GameDevice.load(snapshot, f.bob, takenBack = true) { id() }
        assertEquals(keep.id, left.session.localHead)
        val undo = left.undoOnLoad!!
        left.revision(left.branchOnLoad, undo)
        assertTrue(left.notes().any { it is org.asyncttwiz.protocol.game.GameDevice.Note.TakenBack }, "the undo shown")
        assertEquals(start, left.session.localHead)
        assertEquals(listOf(GameAction.EngineSeen(start)), left.take(0).filterIsInstance<GameAction.EngineSeen>())
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(start)).outcome)
        assertEquals(emptyList<String>(), f.snapshot(f.b).takenBack)
        assertNull(f.snapshot(f.b).undoneBy)
        assertEquals("noChange", f.recipient.execute(GameAction.EngineSeen(start)).reason)
    }

    /** [count] events, each the first thing the player to act may do (a pass, a keep, a declaration), made by that
     * player's own device and shown on both: a long game made quickly. */
    private fun Fixture.events(count: Int) {
        val sessions = mapOf(alice to device(a), bob to device(b))
        val streams = mapOf(alice to owner, bob to recipient)
        repeat(count) {
            val s = sessions.getValue(alice).model.engine
            val keep = Answer.Option("Keep")
            val decision = s.pending?.decision
            val (player, input) = if (decision != null) Host.decider(s, decision.player).let { p ->
                p to Engine.options(s, p, org.asyncttwiz.protocol.game.EnginePreferences.of(s)).filterIsInstance<Input.Answer>().let { o -> o.firstOrNull { it.answer == keep } ?: o.first() }
            } else s.players.flatMap { p -> Engine.options(s, p.id, org.asyncttwiz.protocol.game.EnginePreferences.of(s)).filter { it !is Input.Concede }.map { p.id to it } }.let { o ->
                o.firstOrNull { it.second is Input.PassPriority } ?: o.first()
            }
            val session = sessions.getValue(player)
            val result = streams.getValue(player).execute(GameAction.Submit(session.act(id(), input)))
            assertEquals("accepted", result.outcome, "event $it, $input by ${player.value}: ${result.reason}")
            val event = session.pending.single()
            sessions.values.forEach { it.receivedShown(event) }
        }
    }

    // HIS-111, HIS-172, HIS-099, HIS-108, HIS-206 (owner 2026-11-07: the timeline and the Undo dialog reach the game's first event, no limit
    // on how far back): a player reads the main line in pages from the head back to the game's first event (each at
    // most a checkpoint interval); an event not on it is refused, and so is anyone outside the game. An undo request to a
    // point more than 200 events back is approved and taken: the game goes back there, and the other player, who had seen
    // it all, gets no take-back to animate when opening the game (more than 200 events: it opens at its result)
    @Test fun `older history comes in pages to the first event, and an undo request reaches far back`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "hp")
        f.events(260)
        val codec = f.codec()
        val head = f.snapshot().headId
        var through: String? = head
        val line = ArrayDeque<org.asyncttwiz.protocol.game.GameEvent>()
        var pages = 0
        while (through != null) {
            val page = f.games.history(f.b, f.game.id, through)
            assertTrue(page.events.size in 1..org.asyncttwiz.protocol.game.GameHistory.CHECKPOINT_EVERY, "${page.events.size} events")
            val events = page.events.map(codec::decodeEvent)
            assertEquals(through, events.last().id)
            events.asReversed().forEach(line::addFirst)
            through = if (page.fromStart) null else page.baseId
            pages++
        }
        assertEquals(261, line.size, "the server's first event and 260 more")
        assertEquals(5, pages)
        assertTrue(line.first().engine!!.steps.any { it.input is Input.StartGame }, "the game's first event")
        assertTrue(line.zipWithNext().all { (x, y) -> y.parentId == x.id }, "one line")
        assertEquals("inapplicable", assertThrows(GameProtocolFailure::class.java) { f.games.history(f.a, f.game.id, id()) }.code)
        val stranger = account(runtime, "EngineStranger")
        assertEquals("accessDenied", assertThrows(GameProtocolFailure::class.java) { f.games.history(stranger, f.game.id, head) }.code)

        if (f.snapshot(f.b).localHeads[f.b.account.accountId] != head)
            assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(head)).outcome)
        val target = line[3].id
        assertEquals("accepted", f.owner.execute(GameAction.EngineRequestRewind(target, "back to the start")).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineAnswerRewind(true)).outcome)
        val after = f.snapshot(f.b)
        assertEquals(target, after.headId)
        assertEquals(target, after.localHeads[f.b.account.accountId])
        assertEquals(emptyList<String>(), after.takenBack)
        assertNull(after.undoneBy)
    }

    // A player's own report (their device showed events, their settings) works out only their
    // own seat again; a submission, an undo request or a rewind works out both. The seat left as stored is checked against
    // working it out (checkSkipped).
    @Test fun `a seen report or a settings change works out only the reporting seat`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "r6")
        val work = f.games.engineGames.seatsWorkedOut
        fun seats(block: () -> Unit): Long { val before = work.get(); block(); return work.get() - before }
        checkSkipped = true
        try {
            val alice = f.device(f.a)
            val keep = Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))
            assertEquals(2, seats { assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), keep))).outcome) })
            val head = f.snapshot().headId
            assertNotEquals(head, f.snapshot().localHeads[f.b.account.accountId])
            assertEquals(1, seats { assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(head)).outcome) })
            assertEquals(head, f.snapshot().localHeads[f.b.account.accountId])
            assertEquals(1, seats { assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(
                PlaySettings(ResponseMode.FullControl))).outcome) })
            val bob = f.device(f.b)
            val bobKeep = Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Keep"))
            assertEquals(2, seats { assertEquals("accepted", f.recipient.execute(GameAction.Submit(bob.act(id(), bobKeep))).outcome) })
            val after = f.snapshot().headId
            assertEquals(1, seats { assertEquals("accepted", f.owner.execute(GameAction.EngineSeen(after)).outcome) })
            assertEquals(1, seats { assertEquals("accepted", f.owner.execute(GameAction.EngineSettings(PlaySettings(autotap = false))).outcome) })
            assertEquals(2, seats { assertEquals("accepted", f.owner.execute(GameAction.EngineRequestRewind(head, "misclick")).outcome) })
            assertEquals(2, seats { assertEquals("accepted", f.owner.execute(GameAction.EngineCancelRewind).outcome) })
        } finally { checkSkipped = false }
    }

    // Opening a game reads in one statement each what it read one by one before (the engine
    // play's row, head and seats; the play, the chat's sync point and the own pod deck name): the same values, so the same
    // head on the wire, warm and cold (nothing kept: the definitions read with the rest)
    @Test fun `a head's joined reads are the separate reads`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "j")
        val play = UUID.fromString(f.games.head(f.a, f.game.id).summary.playId!!)
        fun same(games: GameService) = runtime.transaction { c ->
            val sql = org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
            val engine = games.engineGames
            val joined = engine.opened(sql, play)!!
            val store = engine.open(sql, play)!!
            assertEquals(store.rootId, joined.store.rootId)
            assertEquals(store.codec.encodeDefinitions(), joined.store.codec.encodeDefinitions())
            assertEquals(engine.head(sql, play, store.rootId), joined.head)
            assertEquals(engine.playRow(sql, play), joined.row)
            assertEquals(engine.seats(sql, play), joined.seats)
            for (viewer in listOf(f.a, f.b).map { UUID.fromString(it.account.accountId) }) {
                val reads = games.headReads(sql, UUID.fromString(f.game.id), viewer)
                assertEquals(PlayStore.read(sql, UUID.fromString(f.game.id)), reads.play)
                assertEquals(ChatStore.sync(sql, UUID.fromString(f.game.id)), reads.chatSync)
                assertEquals(PreparationStore.ownPodDeckName(sql, UUID.fromString(f.game.id), viewer), reads.ownPodDeckName)
            }
        }
        same(f.games); same(GameService(runtime))
        // Bob behind the head, an open undo request, a chat message and a pod deck name of Alice's
        val alice = f.device(f.a)
        f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        val bob = f.device(f.b)
        f.recipient.execute(GameAction.Submit(bob.act(id(), Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        assertEquals("accepted", f.owner.execute(GameAction.EngineRequestRewind(alice.pending.single().id, "misclick")).outcome)
        assertEquals("accepted", f.owner.execute(GameCommand(id(), GameScope(f.game.id, playId = play.toString()), GameAction.SendChat("hello"),
            f.owner.stream.streamId, f.owner.stream.generation)).outcome)
        runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES).execute(
            "UPDATE player_preparation SET pod_deck_name = 'Pod deck' WHERE game_id = ?::uuid AND account_id = ?::uuid", f.game.id, f.a.account.accountId) }
        same(f.games); same(GameService(runtime))
        assertEquals("Pod deck", f.games.head(f.a, f.game.id).ownPodDeckName)
        assertNotNull(f.snapshot(f.b).rewindRequest)
    }

    // I-D56 §13, TRN-059, TRN-123 (owner 2026-11-10: the Assume setting is shared): a player's play settings are their own, kept on
    // the server; the other player's phone learns only their response mode (STK-036, STK-174) and "Assume resolves" (both snapshots
    // and every revision name each player's), never the rest (Autotap) or the settings as a whole
    @Test fun `play settings are private but the assume setting is shared`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "s")
        val a = f.a.account.accountId; val b = f.b.account.accountId
        val always = org.asyncttwiz.protocol.game.AssumeResolves.Always
        val mine = PlaySettings(ResponseMode.FullControl, assume = always, autotap = false)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(mine)).outcome)
        assertEquals(mine, f.snapshot(f.b).settings)
        assertEquals(PlaySettings.NEW_GAMES, f.snapshot(f.a).settings)
        assertEquals(mapOf(a to PlaySettings.NEW_GAMES.assume, b to always), f.snapshot(f.a).assumes)
        assertEquals(mapOf(a to PlaySettings.NEW_GAMES.assume, b to always), f.revisions(f.a, "0").last().engine?.assumes)
        assertTrue(f.revisions(f.a, "0").none { GameWire.encode(it).let { text -> text.contains("\"assume\":{") || text.contains("autotap") } })
    }

    // TRN-059, TRN-123, STK-036, STK-174 (owner 2026-11-10): a change of either shared setting with no move reaches the other seat at once:
    // its revision, as the socket publishes it to the other player (GameService.publicationState), carries both players'
    // response modes and Assume settings and nothing else of the engine (no event, no local head moved), never Autotap.
    // First Bob's Assume setting alone, then his response mode alone.
    @Test fun `a settings change reaches the other seat at once as a settings-only update`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "u")
        val a = f.a.account.accountId; val b = f.b.account.accountId
        val head = f.snapshot(f.a).headId
        val always = org.asyncttwiz.protocol.game.AssumeResolves.Always
        val mine = PlaySettings.NEW_GAMES
        /** Bob changes his settings to [settings]: the update the other seat (Alice) is sent. */
        fun change(settings: PlaySettings): EngineUpdate {
            val revision = f.games.head(f.a, f.game.id).summary.revision
            assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(settings)).outcome)
            val sent = f.games.publicationState(f.a, f.revisions(f.b, revision).single()) as GameRevision
            assertNull(sent.engineEvent)
            assertNotNull(sent.engine)
            val engine = sent.engine!!
            assertTrue(engine.events.isEmpty() && engine.target == null && engine.rewindRequest == null, "a settings-only update")
            assertTrue(!GameWire.encode(sent).contains("autotap") && !GameWire.encode(sent).contains("\"settings\""), "Autotap stays private")
            assertEquals(head, f.snapshot(f.a).headId)
            return engine
        }
        // The Assume setting alone (and Autotap, which stays private)
        val assumeOnly = change(PlaySettings(assume = always, autotap = false))
        assertEquals(mapOf(a to mine.assume, b to always), assumeOnly.assumes)
        assertEquals(mapOf(a to ResponseMode.AutoSkip, b to ResponseMode.AutoSkip), assumeOnly.modes)
        // The response mode alone
        val modeOnly = change(PlaySettings(ResponseMode.FullControl, assume = always, autotap = false))
        assertEquals(mapOf(a to ResponseMode.AutoSkip, b to ResponseMode.FullControl), modeOnly.modes)
        assertEquals(mapOf(a to mine.assume, b to always), modeOnly.assumes)
    }

    // STK-250, STK-253, SYS-071 (Macros, owner 2026-12-06, spec points 5, 10): saved macros are part of a player's settings for the game,
    // kept on the server outside undo and history (saving one is no event), at most Macros.MAX_SAVED; a repeat's mark is kept on
    // its event, and a mark of more than Macros.MAX_ROUNDS rounds is refused
    @Test fun `macros are kept per game and a repeat's mark is checked`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "m")
        val codec = f.codec()
        val head = f.snapshot(f.b).headId
        val macro = org.asyncttwiz.protocol.game.Macro(id(), listOf(org.asyncttwiz.protocol.game.MacroStep(Input.PassPriority(f.bob), "Pass", text = "Pass")))
        val saved = PlaySettings.NEW_GAMES.copy(macros = listOf(macro))
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(saved)).outcome)
        assertEquals(listOf(macro), f.snapshot(f.b).settings!!.macros)
        assertEquals(head, f.snapshot(f.b).headId, "no event")
        val tooMany = saved.copy(macros = List(org.asyncttwiz.protocol.game.Macros.MAX_SAVED + 1) { macro.copy(id = id()) })
        assertEquals("invalidInput", org.junit.jupiter.api.assertThrows<GameProtocolFailure> { f.recipient.execute(GameAction.EngineSettings(tooMany)) }.code)
        val concede = listOf(Act.Perform(Input.Concede(f.bob)))
        val over = Submission(id(), head, concede, macro = org.asyncttwiz.protocol.game.MacroMark(head, 1, org.asyncttwiz.protocol.game.Macros.MAX_ROUNDS + 1, 1))
        assertEquals("invalidInput", org.junit.jupiter.api.assertThrows<GameProtocolFailure> { f.recipient.execute(GameAction.Submit(over)) }.code)
        val mark = org.asyncttwiz.protocol.game.MacroMark(head, 1, 3, 1, org.asyncttwiz.protocol.game.MacroEnd.Stopped("step 1, nothing fits to choose"))
        val start = f.games.head(f.a, f.game.id).summary.revision
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(Submission(id(), head, concede, macro = mark))).outcome)
        assertEquals(mark, codec.decodeEvent(f.revisions(f.a, start).last().engineEvent!!).macro)
    }

    /** Alice's repeat of [rounds] rounds as her device makes it, each an artifact's ability activated, her pass and Bob's assumed pass
     * ([MacroMark] on every event, the first about Bob marked so): the fixture, the event it began after and its events. */
    private class Repeated(val f: Fixture, val alice: GameSession, val run: String, val events: List<String>, val before: List<String>)

    private fun repeated(runtime: ServiceRuntime, tag: String, rounds: Int): Repeated {
        val fountain = Cards.invent("Idle Fountain", "{0}", "Artifact", "{0}: You gain 1 life.")
        val f = Fixture(runtime, engine = true, tag = tag, deck = List(40) { fountain })
        val alice = f.device(f.a)
        fun send(submission: Submission): String {
            f.owner.execute(GameAction.Submit(submission)).let { assertEquals("accepted", it.outcome, "${submission.acts}: ${it.reason} ${it.detail}") }
            alice.receivedShown(alice.pending.first())
            return submission.id
        }
        val before = mutableListOf<String>()
        before += send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))
        before += send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")), assumed = true))
        fun passes(done: (arcanum.engine.state.GameState) -> Boolean, mark: (PlayerId) -> org.asyncttwiz.protocol.game.MacroMark? = { null }) = buildList {
            for (i in 0 until 20) {
                val state = alice.model.engine
                if (done(state)) return@buildList
                val holder = state.priority.holder!!
                val builder = alice.begin(id())
                builder.macro = mark(holder)
                builder.perform(Input.PassPriority(holder), assumedBy = if (holder == f.alice) null else f.alice)
                builder.answerRandoms()
                add(send(alice.send()))
            }
            fail<Unit>("not reached")
        }
        before += passes({ it.turn.active == f.alice && it.turn.step == arcanum.api.TurnStep.PrecombatMain && it.priority.holder == f.alice })
        before += send(alice.act(id(), Input.Cast(f.alice, alice.model.engine.player(f.alice).hand.first())))
        before += passes({ it.stack.isEmpty() })
        val run = alice.tip
        val events = (1..rounds).flatMap { round ->
            var told = round > 1
            val mark = { first: Boolean -> org.asyncttwiz.protocol.game.MacroMark(run, 2, rounds, round, first = first) }
            val state = alice.model.engine
            val gain = Engine.options(state, f.alice, org.asyncttwiz.protocol.game.EnginePreferences.of(state)).filterIsInstance<Input.Activate>().first()
            val builder = alice.begin(id())
            builder.macro = mark(false)
            builder.perform(gain)
            listOf(send(alice.send())) + passes({ it.stack.isEmpty() }) { holder -> mark(!told && holder == f.bob).also { if (holder == f.bob) told = true } }
        }
        assertEquals(3 * rounds, events.size, "each round the ability, her pass and his assumed one")
        return Repeated(f, alice, run, events, before)
    }

    // HIS-294, HIS-295, HIS-279, SYS-071, TRN-058 (Macros, owner 2026-12-23): Bob, shown Alice's repeat, goes back inside it: his local head alone
    // moves back, at once and asking nobody, and both players' devices are told so; the line, her head, whose move it is and the
    // game's activity stay. Not to a point he hasn't been shown, not over anything that isn't the repeat's, and not while an
    // undo request holds him
    @Test fun `going back inside the other player's repeat moves only the own local head`() = withService { runtime ->
        val r = repeated(runtime, "sb", rounds = 3)
        val f = r.f
        val b = f.b.account.accountId; val a = f.a.account.accountId
        val head = r.events.last()
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events[7])).outcome, "Bob is shown it into the third round")
        assertEquals("stale", f.recipient.execute(GameAction.EngineStepBack(r.events[8])).reason, "a point not shown to him yet")
        assertEquals("stale", f.recipient.execute(GameAction.EngineStepBack(id())).reason, "no event of the line")
        val revision = f.games.head(f.a, f.game.id).summary.revision
        fun activityAt() = runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
            .fetchValue("SELECT activity_at FROM game WHERE id = ?::uuid", f.game.id).toString() }
        val activity = activityAt()
        val before = f.snapshot(f.a)
        val work = f.games.engineGames.seatsWorkedOut.get()
        checkSkipped = true
        try {
            // To before Bob's assumed pass of the second round
            assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.events[4])).outcome)
        } finally { checkSkipped = false }
        assertEquals(work + 1, f.games.engineGames.seatsWorkedOut.get(), "only his own seat is worked out")
        val after = f.snapshot(f.a)
        assertEquals(mapOf(a to before.localHeads[a], b to r.events[4]), after.localHeads)
        assertEquals(head, after.headId, "the line stays")
        assertEquals(before.lines to null, after.lines to after.rewindRequest, "no new line, nobody asked")
        assertEquals(a to a, f.attention(f.a) to f.attention(f.b), "Alice's move still")
        assertEquals(activity, activityAt(), "no activity of the game's")
        val told = f.revisions(f.a, revision).single()
        assertNull(told.engineEvent)
        assertEquals(b, told.engine!!.steppedBack)
        assertEquals(r.events[4], told.engine!!.localHeads[b])
        assertTrue(told.engine!!.events.isEmpty() && told.engine!!.target == null, "nothing taken back")
        // Shown again, back to where the repeat began, but over nothing of before it
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(head)).outcome)
        assertNull(f.revisions(f.a, revision).last().engine!!.steppedBack)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.run)).outcome)
        assertEquals("inapplicable", f.recipient.execute(GameAction.EngineStepBack(r.before.first())).reason)
        assertEquals(r.run, f.snapshot().localHeads[b])
        assertEquals("inapplicable", f.owner.execute(GameAction.EngineStepBack(r.events[4])).reason, "her own repeat goes by the undo rules")
        // His own pass there is the one she assumed: the line stays, and he is past it
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events[4])).outcome)
        val pass = Submission(id(), r.events[4], listOf(Act.Perform(Input.PassPriority(f.bob))))
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(pass)).outcome)
        assertEquals(r.events[5] to head, f.snapshot().let { it.localHeads[b] to it.headId })
    }

    // HIS-294 (Macros, owner 2026-12-23): a report another device of Bob's made before it heard that he went back doesn't take him forward again; one made from where he
    // went back to does, and so does one from a device that knew only an earlier place
    @Test fun `a report from before a step back does not undo it`() = withService { runtime ->
        val r = repeated(runtime, "so", rounds = 3)
        val f = r.f
        val b = f.b.account.accountId
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events[7])).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.events[4])).outcome)
        assertEquals("stale", f.recipient.execute(GameAction.EngineSeen(r.events[8], from = r.events[7])).reason)
        assertEquals(r.events[4], f.snapshot().localHeads[b])
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events[5], from = r.events[4])).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events[6], from = r.events[2])).outcome)
        assertEquals(r.events[6], f.snapshot().localHeads[b])
    }

    // HIS-296, TRN-137, TRN-046 (Macros, owner 2026-12-23): nobody goes back while what they put on the table could end the game behind them: their device takes back an
    // open suggestion (or their OK on the result) first
    @Test fun `a step back waits until the own suggestion is taken back`() = withService { runtime ->
        val r = repeated(runtime, "sg", rounds = 2)
        val f = r.f
        val end = r.events.last()
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(end)).outcome)
        val draw = org.asyncttwiz.protocol.game.ResultSuggestion(f.bob, arcanum.engine.setup.GameResult.Draw)
        val suggested = Submission(id(), end, table = listOf(org.asyncttwiz.protocol.game.TableChange.Suggestion(null, draw)))
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(suggested)).outcome)
        assertEquals("inapplicable", f.recipient.execute(GameAction.EngineStepBack(r.events[1])).reason)
        assertEquals("accepted", f.recipient.execute(GameAction.Submit(Submission(id(), suggested.id,
            table = listOf(org.asyncttwiz.protocol.game.TableChange.Suggestion(draw, null))))).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.events[1])).outcome)
        assertEquals(r.events[1], f.snapshot().localHeads[f.b.account.accountId])
    }

    // HIS-294, HIS-210: while an undo request that holds Bob is open he doesn't go back inside the repeat either
    @Test fun `an open undo request holds the step back inside a repeat`() = withService { runtime ->
        val r = repeated(runtime, "sr", rounds = 2)
        val f = r.f
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events.last())).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.EngineRequestRewind(r.events[2], "misclick")).outcome)
        assertEquals("rewindRequested", f.recipient.execute(GameAction.EngineStepBack(r.events[1])).reason)
        assertEquals("accepted", f.owner.execute(GameAction.EngineCancelRewind).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.events[1])).outcome)
    }

    // HIS-294, HIS-295, HIS-084 (Macros, owner 2026-12-23): a device that opens the game after a long repeat was shown holds all of it, so Undo there
    // goes back inside it as far as to its start; once Alice has done something else he saw, the snapshot holds the usual
    // events again and the undo rules decide
    @Test fun `a device opening the game holds the whole repeat it may go back in`() = withService { runtime ->
        val r = repeated(runtime, "sw", rounds = 30)
        val f = r.f
        assertTrue(r.events.size > org.asyncttwiz.protocol.game.GameDevice.KEPT_EVENTS, "more than a device keeps otherwise")
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(r.events.last())).outcome)
        fun opened() = f.snapshot(f.b).let { snapshot -> snapshot to org.asyncttwiz.protocol.game.GameDevice.load(snapshot, f.bob) { id() }.first }
        val (snapshot, device) = opened()
        val ids = snapshot.events.map { f.codec().decodeEvent(it).id }
        assertTrue(ids.containsAll(r.events), "every event of the repeat")
        assertTrue(device.stepsBack(r.run) && device.stepsBack(r.events[40]), "free back to its start")
        assertFalse(device.stepsBack(r.before.last { it != r.run }))
        assertEquals("accepted", f.recipient.execute(GameAction.EngineStepBack(r.run)).outcome)
        // Alice goes on after it, and Bob is shown that too
        val on = r.alice.act(id(), Input.PassPriority(f.alice))
        assertEquals("accepted", f.owner.execute(GameAction.Submit(on)).outcome)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSeen(on.id)).outcome)
        assertEquals("inapplicable", f.recipient.execute(GameAction.EngineStepBack(r.events[40])).reason)
        val (later, usual) = opened()
        assertFalse(f.codec().decodeEvent(later.events.first()).id == ids.first(), "the usual events again")
        assertFalse(usual.stepsBack(r.events[80]))
    }

    // STK-236, SYS-071, SYS-173 (Autoplay, owner 2026-12-06): a player's remembered answers are part of their settings for the game, kept on the
    // server outside undo and history: remembering or clearing one is no event (the head stays), their own snapshot holds them, and
    // the other seat learns them at once (snapshots and every revision name each player's), as it learns the response mode
    @Test fun `autoplay is kept per game and reaches the other seat at once without an event`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "p")
        val a = f.a.account.accountId; val b = f.b.account.accountId
        val head = f.snapshot(f.a).headId
        val empty = org.asyncttwiz.protocol.game.Autoplay()
        assertEquals(mapOf(a to empty, b to empty), f.snapshot(f.a).autoplays)
        val entry = org.asyncttwiz.protocol.game.Remembered.May(org.asyncttwiz.protocol.game.AbilityKey("Opal Watcher",
            "Whenever an opponent casts a spell, you may gain 1 life."), "Gain 1 life?", yes = true, cards = listOf(null))
        val remembered = PlaySettings.NEW_GAMES.copy(autoplay = empty.with(entry))
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(remembered)).outcome)
        assertEquals(remembered, f.snapshot(f.b).settings)
        assertEquals(mapOf(a to empty, b to empty.with(entry)), f.snapshot(f.a).autoplays)
        assertEquals(mapOf(a to empty, b to empty.with(entry)), f.revisions(f.a, "0").last().engine?.autoplays)
        assertEquals(head, f.snapshot(f.a).headId, "no event")
        // Cleared from Table actions: gone for both, still no event
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(PlaySettings.NEW_GAMES)).outcome)
        assertEquals(mapOf(a to empty, b to empty), f.snapshot(f.a).autoplays)
        assertEquals(empty, f.snapshot(f.b).settings!!.autoplay)
        assertEquals(head, f.snapshot(f.a).headId, "no event")
        // A list too long is refused as an invalid command
        val tooMany = PlaySettings.NEW_GAMES.copy(autoplay = org.asyncttwiz.protocol.game.Autoplay(List(org.asyncttwiz.protocol.game.Autoplay.MAX_ENTRIES + 1) {
            entry.copy(question = "Q$it") }))
        assertEquals("invalidInput", org.junit.jupiter.api.assertThrows<GameProtocolFailure> { f.recipient.execute(GameAction.EngineSettings(tooMany)) }.code)
    }

    // STK-036, STK-174, STK-175, SYS-071 (owner 2026-11-06): each player's response mode is a per-game value kept on the server, outside
    // undo and history: both snapshots name it, and a change reaches the other player at once (its revision carries every
    // player's mode); the rest of the settings stay the player's own. An event keeps the mode its submission recorded.
    @Test fun `the response mode is shared at once and events record theirs`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "m")
        val a = f.a.account.accountId; val b = f.b.account.accountId
        assertEquals(mapOf(a to ResponseMode.AutoSkip, b to ResponseMode.AutoSkip), f.snapshot(f.a).modes)
        assertEquals("accepted", f.recipient.execute(GameAction.EngineSettings(PlaySettings(ResponseMode.FullControl, autotap = false))).outcome)
        assertEquals(ResponseMode.FullControl, f.snapshot(f.a).modes[b])
        assertEquals(PlaySettings.NEW_GAMES, f.snapshot(f.a).settings)
        val change = f.revisions(f.a, "0").last()
        assertEquals(mapOf(a to ResponseMode.AutoSkip, b to ResponseMode.FullControl), change.engine?.modes)
        assertTrue(!GameWire.encode(change).contains("autotap"), "only the mode is shared")
        // Alice's keep, recorded under Normal
        val alice = f.device(f.a)
        val keep = alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))).copy(mode = ResponseMode.Normal)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(keep)).outcome)
        val event = f.codec().decodeEvent(f.revisions(f.b, "0").last().engineEvent!!)
        assertEquals(keep.id, event.id)
        assertEquals(ResponseMode.Normal, event.mode)
    }

    // LOB-135, LOB-154, TRN-067, TRN-159 (owner 2026-11-07): the assume reveal settings are the game's, the defaults until changed (library
    // on, hands off), changed by its host only and seen by both players; the server's information rule check honours
    // them as they are when a submission comes: Alice's assumed pass over her spell revealing Bob's library top is
    // refused with the library setting off and taken once she turns it on
    @Test fun `the host's assume reveal settings are the game's and the server's check honours them`() = withService { runtime ->
        val augury = Cards.invent("Prying Augury", "{0}", "Sorcery", "Target player reveals the top two cards of their library.")
        val f = Fixture(runtime, engine = true, tag = "r", deck = List(40) { augury })
        assertEquals(AssumeReveals(), f.games.head(f.b, f.game.id).summary.assumeReveals)
        assertEquals("notHost", f.recipient.execute(GameAction.SetAssumeReveals(AssumeReveals(hands = true))).reason)
        assertEquals(AssumeReveals(), f.games.head(f.a, f.game.id).summary.assumeReveals)
        val before = f.games.head(f.b, f.game.id).summary.revision
        assertEquals("accepted", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals(library = false))).outcome)
        assertEquals(AssumeReveals(library = false), f.games.head(f.b, f.game.id).summary.assumeReveals)
        assertEquals(AssumeReveals(library = false), f.revisions(f.b, before).last().summary.assumeReveals)
        // Alice keeps, assumes Bob's keep and his passes up to her main phase, and casts the Augury at him
        val alice = f.device(f.a)
        fun send(submission: Submission) {
            assertEquals("accepted", f.owner.execute(GameAction.Submit(submission)).outcome)
            alice.receivedShown(alice.pending.first())
        }
        send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))
        send(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep")), assumed = true))
        for (i in 0 until 20) {
            val s = alice.model.engine
            if (s.turn.active == f.alice && s.turn.step == arcanum.api.TurnStep.PrecombatMain && s.priority.holder == f.alice && s.stack.isEmpty()) break
            val holder = s.priority.holder!!
            send(alice.act(id(), Input.PassPriority(holder), assumed = holder != f.alice))
        }
        val builder = alice.begin(id())
        builder.perform(Input.Cast(f.alice, alice.model.engine.player(f.alice).hand.first()))
        while (true) {
            val d = alice.model.engine.pending?.decision ?: break
            val answers = Engine.options(alice.model.engine, f.alice, org.asyncttwiz.protocol.game.EnginePreferences.of(alice.model.engine)).filterIsInstance<Input.Answer>().filter { it.decision == d.id }
            builder.perform(if (d is arcanum.engine.decision.Decision.Targets) answers.first {
                (it.answer as Answer.Targets).chosen == listOf(arcanum.engine.state.TargetRef.Player(f.bob)) } else answers.first())
        }
        send(alice.send())
        if (alice.model.engine.priority.holder == f.alice) send(alice.act(id(), Input.PassPriority(f.alice)))
        assertEquals(f.bob, alice.model.engine.priority.holder)
        // Assuming Bob's pass resolves the Augury: it would show Alice the top of Bob's library
        fun assumedPass(): Submission {
            val model = alice.model.copy()
            val pass = EventBuilder(model, id(), alice.tip, f.a.account.accountId)
            pass.perform(Input.PassPriority(f.bob), assumedBy = f.alice)
            pass.answerRandoms()
            return Submission.of(pass.build())
        }
        val refused = f.owner.execute(GameAction.Submit(assumedPass()))
        assertEquals("rejected", refused.outcome); assertEquals("revealsHidden", refused.reason)
        assertEquals("accepted", f.owner.execute(GameAction.SetAssumeReveals(AssumeReveals(library = true))).outcome)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(assumedPass())).outcome)
        assertTrue(f.codec().decodeModel(f.snapshot().state).engine.stack.isEmpty(), "the Augury resolved")
    }

    // LOB-113, LOB-228 (I-D56 §7, step D): a new game starts with each player's defaults kept on the server for their account
    @Test fun `a new game starts with the account's defaults`() = withService { runtime ->
        val defaults = PlaySettings(ResponseMode.Normal, assume = org.asyncttwiz.protocol.game.AssumeResolves.Always, autotap = false)
        val f = Fixture(runtime, engine = true, tag = "d", bobDefaults = defaults)
        assertEquals(defaults, org.asyncttwiz.server.accounts.AccountSettingsService(runtime).read(f.b.account.accountId).playDefaults)
        assertEquals(defaults, f.snapshot(f.b).settings)
        assertEquals(PlaySettings.NEW_GAMES, f.snapshot(f.a).settings)
    }

    // TRN-059, LOB-113, LOB-228, HIS-096 (single version, owner 2026-11-08): V71 keeps "Assume resolves" as one value instead of
    // three flags, in a game's seat settings and in the account's defaults alike; every stored combination becomes the
    // value the app read from it (Always first, then When they have no mana, then Never, else Normal), the rest kept
    @Test fun `V71 turns the three stored assume flags into one value`() = withDatabase { db, runtime ->
        val kept = PlaySettings(ResponseMode.Normal, autotap = false)
        val f = Fixture(runtime, engine = true, tag = "v", bobDefaults = kept)
        val bob = f.b.account.accountId
        val migration = javaClass.getResource("/db/migration/V71__assume_resolves_value.sql")!!.readText()
        fun sql(statement: String, vararg values: String) = db.connection().use { c ->
            c.prepareStatement(statement).use { s -> values.forEachIndexed { i, v -> s.setString(i + 1, v) }; s.execute() } }
        // Its jsonb "?" operator is no parameter
        fun migrate() = db.connection().use { c -> c.createStatement().use { it.execute(migration) } }
        fun read(statement: String): String = db.connection().use { c ->
            c.prepareStatement(statement).use { s -> s.setObject(1, UUID.fromString(bob)); s.executeQuery().use { it.next(); it.getString(1) } } }
        val seat = "SELECT settings FROM engine_seat WHERE account_id = ?"
        val defaults = "SELECT play_defaults FROM account WHERE id = ?"
        /** [kept] as stored before V71: the response mode and Autotap, and the given assume flags (null: not stored). */
        fun old(always: Boolean?, noMana: Boolean?, never: Boolean?): String {
            val current = GameWire.json.encodeToJsonElement(PlaySettings.serializer(), kept).jsonObject
            return kotlinx.serialization.json.JsonObject(current - "assume" + listOfNotNull(
                always?.let { "alwaysAssumeResolves" to kotlinx.serialization.json.JsonPrimitive(it) },
                noMana?.let { "assumeWhenNoMana" to kotlinx.serialization.json.JsonPrimitive(it) },
                never?.let { "assumeNever" to kotlinx.serialization.json.JsonPrimitive(it) })).toString()
        }
        val cases = buildList {
            for (always in listOf(false, true)) for (noMana in listOf(false, true)) for (never in listOf(false, true))
                add(Triple(always, noMana, never) to when {
                    always -> AssumeResolves.Always; noMana -> AssumeResolves.WhenNoMana; never -> AssumeResolves.Never
                    else -> AssumeResolves.Normal })
        }.map { (flags, value) -> old(flags.first, flags.second, flags.third) to value } +
            listOf(old(false, null, null) to AssumeResolves.Normal, old(true, null, null) to AssumeResolves.Always)
        for ((stored, value) in cases) {
            sql("UPDATE engine_seat SET settings = ? WHERE account_id = '$bob'", stored)
            sql("UPDATE account SET play_defaults = ? WHERE id = '$bob'", stored)
            migrate()
            val expected = kept.assuming(value)
            assertEquals(expected, GameWire.json.decodeFromString(PlaySettings.serializer(), read(seat)), stored)
            assertEquals(expected, GameWire.json.decodeFromString(PlaySettings.serializer(), read(defaults)), stored)
            assertEquals(expected, org.asyncttwiz.server.accounts.AccountSettingsService(runtime).read(bob).playDefaults)
            // Run again, nothing changes
            migrate()
            assertEquals(expected, GameWire.json.decodeFromString(PlaySettings.serializer(), read(seat)))
        }
        // The other player's seat and accounts without defaults stay as they were
        assertEquals(PlaySettings.NEW_GAMES, f.snapshot(f.a).settings)
        db.connection().use { c -> c.createStatement().executeQuery(
            "SELECT play_defaults FROM account WHERE id = '${f.a.account.accountId}'").use { it.next(); assertNull(it.getString(1)) } }
    }

    // I-D54 switch-over item 1: the game's decks parsed on the server become the engine seats
    @Test fun `a game's decks are parsed on the server`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, decks = true, tag = "d")
        val model: GameModel = f.codec().decodeModel(f.snapshot().state)
        val cards = model.engine.objects.values.filter { it.owner == f.alice }
        assertEquals(40, cards.size)
        assertTrue(cards.all { it.definition?.faces?.single()?.name == "Forest" })
        // The game's secret is in the shared state; nobody's "Skip when I have no choice" is on in the shared engine (I-D56 §13)
        assertTrue(model.table.secret.isNotEmpty())
        assertTrue(model.engine.players.none { org.asyncttwiz.protocol.game.EnginePreferences.of(model.engine).skipsWhenNoChoice(it.id) })
        assertNull(Engine.result(model.engine))
    }

    // HIS-084, TRN-027 (backlog "opening a game from its very first event", found 2026-11-06 by e2e OpeningKeepTest): early in
    // a game the snapshot's window starts at the root, before the game's first event (the server's start, authored by whoever's
    // Ready started it); a device loads it to the same board as from the head: in the opening the other player's keep shows
    // at once in one playback step and the player's own Keep is open, and the start is nobody's action Undo goes back to
    @Test fun `a game loaded from before its first event shows the right board`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "s")
        val alice = f.device(f.a)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))))).outcome)
        for (viewer in listOf(f.b, f.a)) {
            val snapshot = f.snapshot(viewer)
            assertEquals(snapshot.rootId, snapshot.baseId, "the window starts before the game's first event")
            val codec = f.codec(viewer)
            val line = snapshot.events.map(codec::decodeEvent)
            assertTrue(line.first().engine!!.steps.any { it.input is Input.StartGame }, "the game's start is on the line")
            assertEquals(f.b.account.accountId, line.first().author, "Bob's Ready started the game")
            val me = PlayerId(viewer.account.accountId)
            val (opened, _) = org.asyncttwiz.protocol.game.GameDevice.load(snapshot, me) { id() }
            opened.step()
            assertFalse(opened.session.behind, "the opening shows at once")
            assertTrue(opened.model.sameAs(codec.decodeModel(snapshot.state)), "the board at the head")
            assertEquals(0, opened.model.engine.turn.number)
            if (viewer == f.b) {
                assertEquals(f.bob, opened.model.engine.pending!!.decision.player, "Bob's own keep is open")
                assertEquals(org.asyncttwiz.protocol.game.GameDevice.Status.YourMove, opened.status)
                assertNull(opened.undoTarget(), "nothing of his to undo: the game's start isn't his action")
            } else assertEquals(line.last().parentId, opened.undoTarget(), "Alice's Undo goes back to just before her keep")
        }
        // Bob's keep on it begins the first turn
        val (bobs, _) = org.asyncttwiz.protocol.game.GameDevice.load(f.snapshot(f.b), f.bob) { id() }
        bobs.step()
        assertTrue(bobs.act(Input.Answer(bobs.model.engine.pending!!.decision.id, Answer.Option("Keep"))) is org.asyncttwiz.protocol.game.GameDevice.Acted.Sent)
        val submit = bobs.take(0).filterIsInstance<GameAction.Submit>().single()
        assertEquals("accepted", f.recipient.execute(submit).outcome)
        assertEquals(1, f.codec().decodeModel(f.snapshot().state).engine.turn.number)
    }

    /** Everything stored of games, plays and notices, table by table, to compare before and after. */
    private fun stored(runtime: ServiceRuntime): Map<String, String?> = runtime.transaction { c ->
        val sql = org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
        listOf("game", "game_play", "game_revision", "game_inbox", "game_outbox", "engine_play", "engine_event", "engine_checkpoint", "engine_seat",
            "engine_async_round", "account_activity", "activity_summary").associateWith { table ->
            sql.fetchOne("SELECT md5(string_agg(t::text, ',' ORDER BY t::text)) FROM $table t")!!.get(0, String::class.java) }
    }

    private fun Fixture.play() = games.head(a, game.id).summary.playId!!
    private fun Fixture.line() = snapshot().let { s -> s.events.map { codec().decodeEvent(it) } }
    private fun Fixture.rewind(target: String?, dryRun: Boolean = false, force: Boolean = false, reason: String = "stuck on a bug", play: String = play()) =
        games.adminRewind(play, target, reason, dryRun, force)

    /** How often [player] was told of [game] so far, and whether that says it is their move. */
    private fun told(runtime: ServiceRuntime, player: AccountService.Principal, game: String): Pair<Int, Boolean?> = runtime.transaction { c ->
        val sql = org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES)
        val owner = UUID.fromString(player.account.accountId)
        val event = org.asyncttwiz.server.generated.tables.AccountActivity.ACCOUNT_ACTIVITY
        sql.fetchCount(event, event.ACCOUNT_ID.eq(owner).and(event.GAME_ID.eq(UUID.fromString(game)))) to
            sql.select(ACTIVITY_SUMMARY.YOUR_MOVE).from(ACTIVITY_SUMMARY).where(ACTIVITY_SUMMARY.ACCOUNT_ID.eq(owner))
                .and(ACTIVITY_SUMMARY.GAME_ID.eq(UUID.fromString(game))).and(ACTIVITY_SUMMARY.KIND.eq("GAME")).fetchOne(ACTIVITY_SUMMARY.YOUR_MOVE)
    }

    // SYS-215, HIS-298, HIS-299, HIS-042, HIS-192 (owner, 2026-12-25): the admin takes a running game back: a dry run says it all and changes nothing; the
    // rewind leaves the state of the point it goes to (its libraries reshuffled as an undo's), one event as its record, both players shown it as an undo, an
    // open undo request closed, whoever the game waits for told, and the old line stored. The game plays on, warm or cold; the old line is stale
    @Test fun `the admin takes a running game back to an earlier event`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "ar")
        f.events(24)
        val line = f.line()
        val (at, target) = line.withIndex().first { (i, _) -> i == line.size - 11 }.let { it.index to it.value.id }
        val gone = line.drop(at + 1)
        val before = f.snapshot()
        val pointBefore = modelAt(f, target)
        val asker = if (before.localHeads[f.a.account.accountId] == before.headId) f.owner else f.recipient
        assertEquals("accepted", asker.execute(GameAction.EngineRequestRewind(target, "please")).outcome)
        val untouched = stored(runtime)
        val dry = f.rewind(target, dryRun = true)
        assertNull(dry.refused)
        assertEquals(untouched, stored(runtime), "a dry run changes nothing")
        for (event in gone) assertTrue(dry.report.any { event.id in it }, "the dry run names ${event.id}")
        val toldBefore = listOf(f.a, f.b).associateWith { told(runtime, it, f.game.id).first }
        val revision = f.games.head(f.a, f.game.id).summary.revision

        val done = f.rewind(target)
        assertNull(done.refused, done.refused)
        // (the record's own id is new each time)
        val record = f.snapshot().headId
        assertEquals(dry.report.filterNot { it.startsWith("Player ") }, done.report.filterNot { it.startsWith("Player ") }, "the dry run told what the rewind did")
        val after = f.snapshot()
        assertEquals(before.lines + 1, after.lines)
        assertFalse(after.lineBranch)
        assertNull(after.rewindRequest, "the undo request is closed")
        val event = f.line().last()
        assertEquals(target, event.parentId)
        assertEquals(org.asyncttwiz.protocol.game.TableChange.AdminRewind.AUTHOR, event.author)
        assertEquals(after.lines, event.startsLine)
        val change = event.table.filterIsInstance<org.asyncttwiz.protocol.game.TableChange.AdminRewind>().single()
        assertEquals(before.headId to "stuck on a bug", change.from to change.reason)
        val model = f.codec().decodeModel(after.state)
        assertEquals(pointBefore.engine.turn, model.engine.turn)
        assertEquals(change.turn to change.step, model.engine.turn.number to model.engine.turn.step)
        assertTrue(event.reshuffles, "the libraries are reshuffled")
        for (p in model.engine.players) {
            assertEquals(pointBefore.engine.player(p.id).hand.toList(), p.hand.toList())
            assertEquals(pointBefore.engine.player(p.id).library.toSet(), p.library.toSet())
        }
        // What each player had seen goes back as another player's undo does, by nobody of the two
        for (p in listOf(f.a, f.b)) {
            val mine = f.snapshot(p)
            val seen = gone.indexOfFirst { it.id == before.localHeads[p.account.accountId] } + 1
            assertTrue(seen > 0)
            assertEquals(gone.take(seen).map { it.id }, mine.takenBack.map { f.codec().decodeEvent(it).id })
            assertEquals(org.asyncttwiz.protocol.game.TableChange.AdminRewind.AUTHOR, mine.undoneBy)
            assertEquals(target, mine.localHeads[p.account.accountId])
            val sent = f.revisions(p, revision).single()
            assertEquals(target, sent.engine!!.target)
            assertEquals(org.asyncttwiz.protocol.game.TableChange.AdminRewind.AUTHOR, sent.engine!!.rewoundBy)
            assertEquals(record, f.codec().decodeEvent(sent.engineEvent!!).id)
        }
        // Whoever the game waits for is told anew, nobody else is left with a notice of their move
        val waits = runtime.transaction { c -> f.games.engineGames.waits(org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES), UUID.fromString(f.play())) }!!
        assertTrue(waits.values.any { it })
        for (p in listOf(f.a, f.b)) {
            val (count, move) = told(runtime, p, f.game.id)
            assertEquals(if (waits.getValue(p.account.accountId)) 1 else 0, count - toldBefore.getValue(p))
            assertEquals(waits.getValue(p.account.accountId), move == true)
        }
        // The old line stays stored, on nobody's line; a move made on it is stale
        val kept = runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES).fetch("SELECT id FROM engine_event").map { it.get(0).toString() } }
        assertTrue(kept.containsAll(gone.map { it.id }))
        assertTrue(f.line().none { e -> gone.any { it.id == e.id } })
        assertEquals("stale", f.owner.execute(GameAction.Submit(Submission(id(), before.headId, listOf(Act.Perform(Input.PassPriority(f.alice)))))).reason)
        // A server started anew has the same, and the game plays on
        val cold = GameService(runtime).head(f.a, f.game.id).engine!!
        assertEquals(after.copy(state = ""), cold.copy(state = ""))
        assertTrue(f.codec().decodeModel(cold.state).sameAs(f.codec().decodeModel(after.state)), "the same state (written in another order: worked out from the start)")
        f.events(6)
        assertEquals(record, f.line().let { l -> l[l.indexOfFirst { it.parentId == target } ].id })
    }

    private fun modelAt(f: Fixture, target: String): GameModel {
        val snapshot = f.snapshot()
        val model = f.codec().decodeModel(snapshot.base!!)
        for (event in f.line()) { model.apply(event); if (event.id == target) return model }
        error("no event $target")
    }

    // SYS-215, HIS-042, HIS-297: with the game's "Reshuffle libraries on undo" off the libraries keep their order; a player's own undo past the admin's rewind
    // takes only what came after its point, and never brings the old line back
    @Test fun `the admin's rewind keeps the libraries with the switch off, and an undo past it leaves the old line away`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "ak", reveals = AssumeReveals(reshuffleOnUndo = false))
        val start = f.snapshot().headId
        val alice = f.device(f.a)
        val keep = Input.Answer(alice.model.engine.pending!!.decision.id, Answer.Option("Keep"))
        assertEquals("accepted", f.owner.execute(GameAction.Submit(alice.act(id(), keep))).outcome)
        val kept = alice.pending.single().id
        val bob = f.device(f.b)
        f.recipient.execute(GameAction.Submit(bob.act(id(), Input.Answer(bob.model.engine.pending!!.decision.id, Answer.Option("Keep")))))
        val old = f.snapshot().headId
        val libraries = f.codec().decodeModel(f.snapshot().state).engine.let { e -> e.players.map { it.library.toList() } }
        assertNull(f.rewind(kept).refused)
        val record = f.snapshot().headId
        assertFalse(f.line().last().reshuffles)
        assertEquals(libraries, f.codec().decodeModel(f.snapshot().state).engine.let { e -> e.players.map { it.library.toList() } })
        // Doing it again there is refused: nothing has happened since
        assertTrue("already" in f.rewind(kept).refused!!)
        val undo = f.owner.execute(GameAction.EngineRewind(start))
        assertEquals("accepted", undo.outcome, undo.reason)
        val undone = f.snapshot()
        assertEquals(start, undone.headId)
        assertTrue(f.line().none { it.id == record || it.id == old })
        val again = f.device(f.a)
        assertEquals("accepted", f.owner.execute(GameAction.Submit(again.act(id(), keep, newLine = undone.lines, reshuffle = false))).outcome)
    }

    // SYS-215: what the admin's rewind can't do is refused with the reason, and nothing changes; without a point a dry run lists the last events
    @Test fun `an admin's rewind that doesn't fit is refused and changes nothing`() = withService { runtime ->
        val f = Fixture(runtime, engine = true, tag = "an")
        f.events(8)
        val line = f.line()
        val target = line[line.size - 4].id
        val old = line.last().id
        assertNull(f.rewind(target).refused)
        f.events(2)
        val before = stored(runtime)
        fun refused(part: String, answer: GameService.AdminAnswer) = assertTrue(part in answer.refused.orEmpty(), "$part: ${answer.refused}")
        refused("no play id", f.rewind(target, play = "x"))
        refused("no play", f.rewind(target, play = id()))
        refused("no event", f.rewind(id()))
        refused("no event", f.rewind("x"))
        refused("old line", f.rewind(old))
        refused("already the last event", f.rewind(f.snapshot().headId))
        refused("game's start", f.rewind(f.snapshot().rootId))
        refused("needs a reason", f.rewind(target, reason = " "))
        refused("needs an event", f.rewind(null))
        val list = f.rewind(null, dryRun = true)
        assertNull(list.refused)
        assertEquals(f.line().takeLast(30).map { it.id }, list.report.map { it.substringBefore(' ') })
        assertEquals(before, stored(runtime))
        assertEquals("accepted", f.owner.execute(GameAction.Submit(Submission(id(), f.snapshot().headId, listOf(Act.Perform(Input.Concede(f.alice)))))).outcome)
        val ended = stored(runtime)
        val play = runtime.transaction { c -> org.jooq.impl.DSL.using(c, org.jooq.SQLDialect.POSTGRES).fetchOne("SELECT id FROM game_play")!!.get(0).toString() }
        refused("match has ended", f.rewind(target, force = true, play = play))
        assertEquals(ended, stored(runtime))
    }

    // SYS-215, TRN-065: a result the rules gave, still waiting for the players' OKs, is taken back only with --force-finished
    @Test fun `a result waiting for its OKs is taken back only when the admin insists`() = withService { runtime ->
        // No card is left to draw: Bob loses at his first draw step (CR 104.3c)
        val f = Fixture(runtime, engine = true, tag = "af", deck = List(7) { "Forest" })
        fun over() = Engine.result(f.codec().decodeModel(f.snapshot().state).engine) != null
        var guard = 0
        while (!over()) { assertTrue(guard++ < 60, "no result"); f.events(1) }
        val line = f.line()
        val target = line[line.size - 2].id
        val before = stored(runtime)
        assertTrue("--force-finished" in f.rewind(target).refused!!)
        assertEquals(before, stored(runtime))
        assertNull(f.rewind(target, force = true).refused)
        assertFalse(over())
        assertEquals(GameLifecycle.ACTIVE, f.games.head(f.a, f.game.id).summary.lifecycle)
    }
}

/** The server's [event] received and played back at once (a device that shows events as they arrive, I-D56 §7). */
private fun GameSession.receivedShown(event: org.asyncttwiz.protocol.game.GameEvent): GameSession.Received =
    received(event).also { while (behind) showNext() }
