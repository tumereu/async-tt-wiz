package org.asyncttwiz.server.game

import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.database.TestPostgres
import org.asyncttwiz.server.decks.DeckService
import org.asyncttwiz.server.lobby.LobbyService
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class GameStartTest {
    // LOB-063
    @Test fun `oversized create and contents over the limit across every section are terminal validation errors`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "BudgetA"); val source = deck(runtime, a)
                val decks = DeckService(runtime)
                val input = CreateDeck(id(), "Oversized", listOf(org.asyncttwiz.server.TestPrintings.entry("Forest", Int.MAX_VALUE)))
                val rejected = decks.create(a, input)
                assertEquals(400, rejected.status); assertEquals("invalid_deck", json.decodeFromString<DeckError>(rejected.body).code)
                assertEquals(rejected, decks.create(a, input))
                // The limit counts Maybe too.
                val first = source.entries.first().printingId
                val over = UpdateDeck(id(), contents = DeckContentsImport(listOf(CardListEntry(SavedDeckSection.MAINBOARD, first, 1000),
                    CardListEntry(SavedDeckSection.MAYBEBOARD, first, 1))))
                assertEquals(400, decks.update(a, source.deck.id, over).status)
                assertEquals(source, json.decodeFromString<SavedDeck>(decks.read(a, source.deck.id).body))
            }
        }
    }

    @Test fun `legacy oversized prepared deck rejects Ready without allocating a play`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "LegacyBudgetA"); val b = account(runtime, "LegacyBudgetB")
                val game = game(runtime, a, b); val games = GameService(runtime)
                val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                recipient.execute(GameAction.AcceptInvitation)
                owner.execute(owner.select(deck(runtime, a))); recipient.execute(recipient.select(deck(runtime, b)))
                owner.execute(GameAction.Ready)
                val prepared = games.head(a, game.id).preparation!!.players.single { it.accountId == a.account.accountId }.deck!!
                val oversized = prepared.copy(entries = listOf(prepared.entries.first().copy(quantity = 1001)))
                sql(db, "UPDATE player_preparation SET deck='${json.encodeToString(oversized)}' WHERE game_id='${game.id}' AND account_id='${a.account.accountId}'")
                val command = recipient.command(GameAction.Ready)
                val result = recipient.execute(command)
                assertEquals("rejected", result.outcome); assertEquals("invalidDeck", result.reason)
                assertEquals(result, recipient.admit(command))
                assertNull(games.head(a, game.id).play)
                assertFalse(games.head(a, game.id).preparation!!.players.single { it.accountId == b.account.accountId }.ready)
                assertFalse(games.executeOne())
            }
        }
    }

    @Test fun `request Error rolls back partial work records a terminal rejection and allows the next request`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "ErrorA"); val b = account(runtime, "ErrorB")
                val game = game(runtime, a, b); val games = GameService(runtime)
                val owner = Stream(games, a, game)
                owner.execute(owner.select(deck(runtime, a)))
                val before = games.head(a, game.id)
                val command = owner.command(GameAction.Ready)
                assertTrue(owner.admit(command) is GameReceipt)
                val listener = object : org.jooq.impl.DefaultExecuteListener() {
                    override fun executeStart(ctx: org.jooq.ExecuteContext) {
                        if (ctx.sql().orEmpty().startsWith("update \"public\".\"game\""))
                            throw AssertionError("synthetic request failure")
                    }
                }
                assertTrue(games.executeOne(listener))
                val result = owner.result(command)
                assertEquals("rejected", result.outcome); assertEquals("internalError", result.reason)
                assertEquals(before, games.head(a, game.id))
                assertEquals(result, owner.admit(command))
                assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                assertFalse(games.executeOne())
            }
        }
    }

    // LOB-077, LOB-290 (owner, 2026-12-22: the earlier Ready notifies the other player that they are waited for in the lobby,
    // a notice their own Ready answers)
    @Test fun `the Ready that starts the game notifies only the player who readied earlier`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "NoticeA"); val b = account(runtime, "NoticeB")
                val activity = org.asyncttwiz.server.activity.ActivityService(runtime)
                fun start(present: Boolean): GameHead {
                    val game = game(runtime, a, b); val games = GameService(runtime)
                    val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                    recipient.execute(GameAction.AcceptInvitation)
                    owner.execute(owner.select(deck(runtime, a))); recipient.execute(recipient.select(deck(runtime, b)))
                    assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                    // LOB-290: the earlier Ready tells only the other player they are waited for
                    assertEquals(1, number(db, "SELECT count(*) FROM account_activity WHERE kind='GAME' AND game_id='${game.id}' " +
                        "AND account_id='${b.account.accountId}'"))
                    assertEquals(0, number(db, "SELECT count(*) FROM account_activity WHERE kind='GAME' AND game_id='${game.id}' " +
                        "AND account_id='${a.account.accountId}'"))
                    if (present) activity.heartbeat(a, GamePresence(game.id, id()))
                    assertEquals("accepted", recipient.execute(GameAction.Ready).outcome)
                    return games.head(a, game.id)
                }
                val head = start(present = false); val play = head.play!!
                val where = "kind='GAME' AND game_id='${head.summary.id}'"
                assertEquals(1, number(db, "SELECT count(*) FROM account_activity WHERE $where AND account_id='${a.account.accountId}'"))
                // LOB-290: the later player's own Ready answered their notice of being waited for: nothing of it waits any more
                assertEquals(0, number(db, "SELECT count(*) FROM activity_summary WHERE $where AND account_id='${b.account.accountId}' " +
                    "AND (seen_through < activity_id OR opponent_ready)"))
                assertEquals(1, number(db, "SELECT count(*) FROM account_activity WHERE $where AND account_id='${a.account.accountId}' " +
                    "AND identity='${play.id}' AND author_id='${b.account.accountId}'"))
                assertEquals(1, number(db, "SELECT count(*) FROM activity_summary WHERE $where AND account_id='${a.account.accountId}' " +
                    "AND your_move=${head.summary.attentionHolder == a.account.accountId} AND seen_through < activity_id"))
                // A player looking at the game sees it with their next heartbeat, as with any other game activity;
                // an earlier heartbeat alone does not prove they still look.
                val watched = start(present = true)
                fun seen() = number(db, "SELECT count(*) FROM activity_summary WHERE kind='GAME' AND game_id='${watched.summary.id}' " +
                    "AND account_id='${a.account.accountId}' AND seen_through = activity_id")
                assertEquals(0, seen())
                activity.heartbeat(a, GamePresence(watched.summary.id, id()))
                assertEquals(1, seen())
                // Only the lobby waits (LOB-290), never the start (LOB-077), went to the player whose Ready started each game
                assertEquals(2, number(db, "SELECT count(*) FROM account_activity WHERE kind='GAME' AND account_id='${b.account.accountId}'"))
                assertEquals(0, number(db, "SELECT count(*) FROM account_activity a JOIN game_play p ON p.id = a.identity " +
                    "WHERE a.kind='GAME' AND a.account_id='${b.account.accountId}'"))
            }
        }
    }

    // LOB-290, LOB-075 (owner, 2026-12-22; its reminder 2026-12-23): Alice gets Ready in the lobby while Bob, who has accepted,
    // isn't: Bob's feed tells him "Alice is ready · waiting for you in the lobby" (a Your move notice); none comes before Bob has
    // accepted the invitation; its reminder comes as a move's does, "Alice is waiting for you in the lobby" (a Reminders notice);
    // Alice withdrawing her Ready withdraws both, and the notice comes again with her next Ready
    @Test fun `a Ready in the lobby tells the other player they are waited for until it is withdrawn`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "WaitA"); val b = account(runtime, "WaitB")
                val activity = org.asyncttwiz.server.activity.ActivityService(runtime)
                val game = game(runtime, a, b); val games = GameService(runtime)
                val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                fun notices() = activity.page(b, null).readyNotices!!.filter { it.kind == ActivityKind.GAME && it.gameId == game.id }
                fun notice() = notices().singleOrNull { it.notice?.reminder != true }
                fun reminder() = notices().singleOrNull { it.notice?.reminder == true }
                owner.execute(owner.select(deck(runtime, a)))
                assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                assertNull(notice(), "Bob hasn't joined the game yet: his invitation tells him of it")
                assertEquals(0, number(db, "SELECT count(*) FROM account_activity WHERE kind='GAME' AND game_id='${game.id}'"))
                recipient.execute(GameAction.AcceptInvitation)
                owner.execute(GameAction.WithdrawReady)
                val ready = owner.command(GameAction.Ready)
                assertEquals("accepted", owner.execute(ready).outcome)
                val told = notice()!!
                assertEquals(ready.requestId, told.identity); assertEquals(a.account.accountId, told.authorId)
                assertTrue(told.notice!!.lobbyWaiting); assertTrue(told.notice!!.yourMove)
                assertFalse(told.notice!!.opponentReady, "not the opening's '<opponent> is ready' (LOB-114)")
                assertNull(told.notice!!.resumeAt, "no point in a game to resume at")
                assertEquals("WaitA is ready · waiting for you in the lobby", ActivityTexts.gameText(told.notice!!))
                assertEquals(NotificationKind.YourMove, NotificationKind.of(told))
                runtime.transaction { connection ->
                    org.asyncttwiz.server.activity.ActivityService.remindDue(org.jooq.impl.DSL.using(connection, org.jooq.SQLDialect.POSTGRES),
                        java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).plusHours(1))
                }
                val reminded = reminder()!!
                assertTrue(reminded.notice!!.lobbyWaiting); assertTrue(reminded.notice!!.yourMove)
                assertNull(reminded.notice!!.resumeAt, "no point in a game to resume at")
                assertEquals("WaitA is waiting for you in the lobby", ActivityTexts.gameText(reminded.notice!!))
                assertEquals(NotificationKind.Reminders, NotificationKind.of(reminded))
                // Alice withdraws her Ready: nothing waits for Bob any more
                owner.execute(GameAction.WithdrawReady)
                assertNull(notice(), "withdrawn with her Ready")
                assertNull(reminder(), "its reminder too")
                assertEquals(0, number(db, "SELECT count(*) FROM activity_summary WHERE kind='GAME' AND game_id='${game.id}' " +
                    "AND account_id='${b.account.accountId}' AND (seen_through < activity_id OR opponent_ready OR reminder_activity_id IS NOT NULL)"))
                // Her next Ready tells him again; opening the lobby (a heartbeat) sees it
                assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                assertTrue(notice()!!.notice!!.lobbyWaiting)
                activity.heartbeat(b, GamePresence(game.id, id()))
                assertNull(notice(), "seen in the lobby")
            }
        }
    }

    // LOB-290: a notice of being waited for whose sender is no longer Ready (cleared by a change of theirs) isn't told
    @Test fun `a Ready cleared by the readied player's own change withdraws the other player's notice`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "ClearA"); val b = account(runtime, "ClearB")
                val activity = org.asyncttwiz.server.activity.ActivityService(runtime)
                val game = game(runtime, a, b); val games = GameService(runtime)
                val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                recipient.execute(GameAction.AcceptInvitation)
                owner.execute(owner.select(deck(runtime, a)))
                assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                fun notice() = activity.page(b, null).readyNotices!!.singleOrNull { it.kind == ActivityKind.GAME && it.gameId == game.id }
                assertTrue(notice()!!.notice!!.lobbyWaiting)
                // LOB-037: changing her deck clears her own Ready
                owner.execute(owner.select(deck(runtime, a)))
                assertFalse(games.head(a, game.id).preparation!!.players.single { it.accountId == a.account.accountId }.ready)
                assertNull(notice(), "she no longer waits")
            }
        }
    }

    // TRN-027, TRN-058, LOB-022, LOB-024 (I-D57, async-play §28): while both openings are open the game waits for both
    // players, so each viewer's head names them as the move; the heads are otherwise the same
    private fun assertSameStart(first: GameHead, firstViewer: String, second: GameHead, secondViewer: String) {
        assertEquals(firstViewer, first.summary.attentionHolder); assertEquals(secondViewer, second.summary.attentionHolder)
        assertEquals(first, second.copy(summary = second.summary.copy(attentionHolder = firstViewer)))
    }

    private val json = GameWire.json
    private fun id() = UUID.randomUUID().toString()
    private fun sql(db: TestPostgres, statement: String) { db.connection().use { it.createStatement().execute(statement) } }
    private fun number(db: TestPostgres, statement: String): Long = db.connection().use { c ->
        c.createStatement().executeQuery(statement).use { it.next(); it.getLong(1) } }
    private fun ready(runtime: ServiceRuntime) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!runtime.ready()) { assertTrue(System.nanoTime() < end); Thread.sleep(20) }
    }
    private fun account(runtime: ServiceRuntime, name: String): AccountService.Principal {
        val accounts = AccountService(runtime)
        accounts.register(name, "$name@example.invalid", "synthetic password")
        return accounts.authenticate(accounts.login("$name@example.invalid", "synthetic password")!!.token)!!
    }
    private fun game(runtime: ServiceRuntime, a: AccountService.Principal, b: AccountService.Principal): GameSummary {
        val lobby = LobbyService(runtime); lobby.add(a, AddContact(id(), b.account.accountId))
        return json.decodeFromString(lobby.create(a, CreateInvitation(id(), b.account.accountId, "Starting Spark")).body)
    }
    private fun deck(runtime: ServiceRuntime, actor: AccountService.Principal, sideOnly: Boolean = false): SavedDeck {
        val entries = if (sideOnly) listOf(org.asyncttwiz.server.TestPrintings.entry("Idle Glimmer", 1, SavedDeckSection.SIDEBOARD)) else
            listOf(org.asyncttwiz.server.TestPrintings.entry("Ash Pup", 7), org.asyncttwiz.server.TestPrintings.entry("Idle Glimmer", 2, SavedDeckSection.SIDEBOARD))
        return json.decodeFromString(DeckService(runtime).create(actor, CreateDeck(id(), "Saved source", entries)).body)
    }
    private class Stream(val games: GameService, val actor: AccountService.Principal, val game: GameSummary) {
        val hello = GameHello(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        val connection = UUID.randomUUID()
        val stream = games.open(actor, hello, connection, game.id, UUID.randomUUID().toString())
        fun command(action: GameAction) = GameCommand(UUID.randomUUID().toString(), GameScope(game.id, game.preparationRound,
            if (action == GameAction.AcceptInvitation || action == GameAction.DeclineInvitation || action == GameAction.Reinvite) game.invitationId else null),
            action, stream.streamId, stream.generation)
        fun select(source: SavedDeck) = command(GameAction.SelectDeck(source.deck.id, source.deck.revision))
        fun admit(input: GameCommand) = games.admit(actor, hello, connection, input)
        fun result(input: GameCommand) = games.results(actor, game.id, listOf(input.requestId)).statuses.single().result!!
        fun execute(input: GameCommand): GameResult {
            assertTrue(admit(input) is GameReceipt); assertTrue(games.executeOne()); return result(input)
        }
        fun execute(action: GameAction) = execute(command(action))
    }
    private fun assertInitial(game: GameSummary, preparation: LobbyPreparation, state: PlayState) {
        assertEquals(game.id, state.gameId); assertEquals(game.preparationRound, state.preparationRound)
        assertNotEquals(game.preparationRound, state.id); assertNotEquals(state.id, state.root.id)
        assertNull(state.root.parentId)
        assertEquals(TurnState(state.starter.accountId), state.board.turn)
        assertEquals(listOf("20", "20"), state.board.players.map { it.life })
        assertTrue(state.board.players.all { it.counters.isEmpty() })
        assertTrue(state.board.cards.all { !it.tapped && it.covered && it.counters.isEmpty() && it.note.isEmpty() })
        // I-D49, I-D52: each opening hand is drawn from the top of the shuffled library
        assertTrue(state.board.containers.filter { it.zone != PlayZone.LIBRARY && it.zone != PlayZone.HAND }.all { it.cards.isEmpty() })
        for (player in preparation.players) {
            val deck = player.deck!!
            val members = deck.entries.filter { it.section == SavedDeckSection.MAINBOARD }.flatMap { entry ->
                List(entry.quantity) { deck.card(entry, it).id } }.toSet()
            val library = state.board.containers.single { it.zone == PlayZone.LIBRARY && it.accountId == player.accountId }
            val hand = state.board.containers.single { it.zone == PlayZone.HAND && it.accountId == player.accountId }
            val shuffled = state.shuffles.single { it.accountId == player.accountId }
            assertEquals(members, (hand.cards + library.cards).toSet())
            assertEquals(hand.cards + library.cards, shuffled.order); assertEquals(GameRules.STANDARD.openingHand.coerceAtMost(members.size), hand.cards.size)
            assertEquals(shuffled.order, RandomV1.shuffle(members.toList(), shuffled.seed))
            assertEquals(members, state.board.cards.filter { it.owner == player.accountId }.map { it.id }.toSet())
        }
        // The board's cards and the cards outside the game (Side and Maybe, LOB-141)
        val outside = preparation.players.flatMap { player -> player.deck!!.entries.filter { it.section != SavedDeckSection.MAINBOARD }
            .map { it.definition } + player.deck!!.outside }
        assertEquals(state.board.cards.map { it.definition }.toSet() + outside, state.definitions.map { it.digest }.toSet())
        assertEquals(2, state.shuffles.map { it.seed }.distinct().size)
    }

    // LOB-033, LOB-036, LOB-037
    @Test fun `inviter readies before acceptance edits clear only own and second accepted Ready starts exactly once`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "StartA"); val b = account(runtime, "StartB"); val other = account(runtime, "StartOther")
                val game = game(runtime, a, b); val games = GameService(runtime)
                val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                val source = deck(runtime, a); val bSource = deck(runtime, b, sideOnly = true)
                assertEquals("deckRequired", owner.execute(GameAction.Ready).reason)
                assertEquals("accepted", owner.execute(GameAction.SetStarter(StarterChoice(b.account.accountId))).outcome)
                assertEquals("accepted", owner.execute(owner.select(source)).outcome)
                assertEquals("accepted", owner.execute(GameAction.Ready).outcome)
                val first = games.head(a, game.id)
                assertTrue(first.preparation!!.players[0].ready); assertNull(first.play)
                owner.execute(GameAction.WithdrawReady)
                assertFalse(games.head(a, game.id).preparation!!.players[0].ready)
                owner.execute(GameAction.Ready)
                owner.execute(GameAction.SetStarter(StarterChoice()))
                assertFalse(games.head(a, game.id).preparation!!.players[0].ready)
                owner.execute(GameAction.Ready)
                assertNull(games.head(b, game.id).preparation)
                assertEquals("accessDenied", recipient.execute(GameAction.Ready).reason)
                assertEquals("accepted", recipient.execute(GameAction.AcceptInvitation).outcome)
                assertNull(games.head(b, game.id).play); assertTrue(games.head(b, game.id).preparation!!.players[0].ready)
                assertEquals("accepted", recipient.execute(recipient.select(bSource)).outcome)
                assertTrue(games.head(b, game.id).preparation!!.players[0].ready)
                // Own starter edit and withdrawal never clear the other player's accepted Ready.
                assertEquals("accepted", recipient.execute(GameAction.SetStarter(StarterChoice(a.account.accountId))).outcome)
                assertTrue(games.head(b, game.id).preparation!!.players[0].ready)
                assertEquals("accepted", recipient.execute(GameAction.WithdrawReady).outcome)
                assertTrue(games.head(b, game.id).preparation!!.players[0].ready)
                val prepared = games.head(a, game.id).preparation!!
                val decks = DeckService(runtime)
                assertEquals(200, decks.update(a, source.deck.id, UpdateDeck(id(), "Renamed source", contents = DeckContentsImport(
                    listOf(CardListEntry(SavedDeckSection.MAINBOARD, source.entries[0].printingId, 1))))).status)
                assertEquals(200, decks.delete(a, source.deck.id, DeleteDeck(id())).status)
                assertEquals(prepared, games.head(a, game.id).preparation)
                val last = recipient.command(GameAction.Ready)
                val receipt = recipient.admit(last); assertEquals(receipt, recipient.admit(last))
                assertNull(games.head(a, game.id).play); assertEquals("pending", games.results(b, game.id, listOf(last.requestId)).statuses.single().status)
                assertTrue(games.executeOne()); assertFalse(games.executeOne())
                val result = recipient.result(last); assertEquals("accepted", result.outcome)
                val head = games.head(a, game.id); val state = head.play!!
                assertInitial(game, prepared, state)
                assertEquals(GameLifecycle.ACTIVE, head.summary.lifecycle); assertEquals(state.id, head.summary.playId)
                assertNull(head.preparation) // Sideboard is retained for return, not an in-play contents path.
                assertEquals(a.account.accountId, state.starter.accountId); assertNull(state.starter.seed)
                assertEquals(listOf(state.id, state.root.id), result.createdIds)
                assertSameStart(head, a.account.accountId, games.head(b, game.id), b.account.accountId); assertEquals(game.gameName, head.summary.gameName); assertEquals(game.createdAt, head.summary.createdAt)
                val revision = games.revisions(b, game.id, (result.commitRevision!!.toLong() - 1).toString()).revisions.single()
                assertEquals(state, revision.play); assertNull(revision.preparation)
                assertEquals(result, recipient.admit(last))
                assertEquals("requestIdentityMismatch", assertThrows(GameProtocolFailure::class.java) {
                    recipient.admit(last.copy(action = GameAction.WithdrawReady)) }.code)
                assertEquals("requestIdentityMismatch", assertThrows(GameProtocolFailure::class.java) { games.results(a, game.id, listOf(last.requestId)) }.code)
                assertEquals("accessDenied", assertThrows(GameProtocolFailure::class.java) { games.head(other, game.id) }.code)
                for (action in listOf(GameAction.Ready, GameAction.WithdrawReady, GameAction.SetStarter(StarterChoice()),
                    GameAction.SelectDeck(bSource.deck.id, bSource.deck.revision)))
                    assertEquals("lifecycleEnded", recipient.execute(action).reason)
                assertEquals(head, games.head(a, game.id))
                assertEquals(1, number(db, "SELECT count(*) FROM game_play"))
                assertEquals(2, number(db, "SELECT count(*) FROM player_preparation WHERE deck IS NOT NULL AND ready"))
                assertEquals(prepared.definitions.size.toLong(), number(db, "SELECT count(*) FROM game_definition"))
                assertEquals(0, number(db, "SELECT count(*) FROM saved_deck WHERE id='${source.deck.id}'"))
            }
            assertEquals(0, number(db, "SELECT count(*) FROM pg_locks WHERE locktype='advisory'"))
            println("PASS own selected deck only/no size or presence gate, inviter persistent Ready before acceptance; ordinary acceptance not start; explicit participant/starter change/withdraw own-only; source overwrite/delete isolation; second accepted Ready commits one root/play, 20 life/turn1 Untap/empty Hand/no Sideboard; duplicate/private original recovery and late lobby refusal")
        }
    }

    @Test fun `arrival order applies preparation change before second Ready and fresh starts use independent random inputs`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                val a = account(runtime, "OrderingA"); val b = account(runtime, "OrderingB")
                val aSource = deck(runtime, a); val bSource = deck(runtime, b); val games = GameService(runtime)
                val states = mutableListOf<PlayState>()
                repeat(2) {
                    val game = game(runtime, a, b); val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                    assertEquals(StarterChoice(), games.head(a, game.id).preparation!!.starter)
                    assertEquals(1, number(db, """SELECT count(*) FROM game WHERE id='${game.id}' AND starter_choice='{"accountId":null}'"""))
                    owner.execute(owner.select(aSource)) // Random is already selected, no SetStarter required.
                    assertEquals(0, number(db, "SELECT count(*) FROM game_play WHERE game_id='${game.id}'")) // No roll on selecting Random.
                    recipient.execute(GameAction.AcceptInvitation); recipient.execute(recipient.select(bSource)); owner.execute(GameAction.Ready)
                    var preparation = games.head(a, game.id).preparation!!
                    val deck = preparation.players[0].deck!!; val entry = deck.entries.first()
                    val change = owner.command(GameAction.TransferPreparedCard(deck.id, deck.card(entry, 0).id, entry.firstIndex, SavedDeckSection.MAINBOARD))
                    val second = recipient.command(GameAction.Ready)
                    owner.admit(change); recipient.admit(second)
                    games.executeOne(); games.executeOne()
                    assertFalse(games.head(a, game.id).preparation!!.players[0].ready)
                    assertTrue(games.head(a, game.id).preparation!!.players[1].ready); assertNull(games.head(a, game.id).play)
                    assertEquals("accepted", owner.result(change).outcome); assertEquals("accepted", recipient.result(second).outcome)
                    // A selection/reselection while still in lobby clears actor Ready, not the recipient's.
                    owner.execute(owner.select(aSource)); preparation = games.head(a, game.id).preparation!!
                    assertFalse(preparation.players[0].ready); assertTrue(preparation.players[1].ready)
                    assertEquals("inapplicable", owner.execute(owner.command(GameAction.Ready).let { it.copy(scope = it.scope.copy(preparationId = id())) }).reason)
                    owner.execute(GameAction.Ready)
                    val state = games.head(a, game.id).play!!; assertInitial(game, preparation, state)
                    assertNotNull(state.starter.seed); assertEquals("starter-v1", state.starter.algorithm)
                    assertEquals(state.starter.accountId, RandomV1.starter(listOf(a.account.accountId, b.account.accountId), state.starter.seed!!))
                    assertEquals(3, (state.shuffles.map { it.seed } + state.starter.seed!!).distinct().size)
                    assertEquals("lifecycleEnded", owner.execute(change.copy(requestId = id())).reason)
                    states.add(state)
                }
                assertNotEquals(states[0].id, states[1].id); assertNotEquals(states[0].root.id, states[1].root.id)
                assertEquals(6, states.flatMap { it.shuffles.map { shuffle -> shuffle.seed } + it.starter.seed!! }.distinct().size)
                assertEquals(2, number(db, "SELECT count(*) FROM game_play"))
            }
            println("PASS durable admission order: exact per-copy change precedes second Ready, own-only clearing prevents stale start; selection preserves other Ready; stale round refused; actual Random start retains independently acquired two Library and starter seeds with deterministic concrete outcomes, distinct starts have fresh inputs; no pre-start sampling")
        }
    }

    @Test fun `failed start transaction rolls back all initialization and admitted request survives worker restart once`() {
        FreshDatabase().start().use { db ->
            FoundationMigrations.migrate(db.settings)
            lateinit var a: AccountService.Principal; lateinit var b: AccountService.Principal; lateinit var game: GameSummary
            lateinit var pending: GameCommand; lateinit var hello: GameHello; lateinit var before: GameHead
            ServiceRuntime(db.settings).use { runtime ->
                runtime.start(); ready(runtime)
                a = account(runtime, "AtomicStartA"); b = account(runtime, "AtomicStartB"); game = game(runtime, a, b)
                val games = GameService(runtime); val owner = Stream(games, a, game); val recipient = Stream(games, b, game)
                owner.execute(owner.select(deck(runtime, a))); owner.execute(GameAction.SetStarter(StarterChoice()))
                recipient.execute(GameAction.AcceptInvitation); recipient.execute(recipient.select(deck(runtime, b))); owner.execute(GameAction.Ready)
                before = games.head(a, game.id); pending = recipient.command(GameAction.Ready); hello = recipient.hello
                assertTrue(recipient.admit(pending) is GameReceipt)
                sql(db, """CREATE FUNCTION fail_initial_commit() RETURNS trigger LANGUAGE plpgsql AS ${'$'}${'$'}
                    BEGIN RAISE EXCEPTION 'owned start rollback after root board revision and result writes'; END ${'$'}${'$'};
                    CREATE TRIGGER fail_initial_commit BEFORE INSERT ON game_outbox FOR EACH ROW EXECUTE FUNCTION fail_initial_commit();""")
                assertThrows(Exception::class.java) { games.executeOne() }
                assertEquals(0, number(db, "SELECT count(*) FROM game_play"))
                assertEquals(1, number(db, "SELECT count(*) FROM game WHERE lifecycle='LOBBY' AND current_play IS NULL AND revision=${before.revision}"))
                assertEquals(1, number(db, "SELECT count(*) FROM player_preparation WHERE ready"))
                assertEquals(before.revision.toLong(), number(db, "SELECT count(*) FROM game_revision"))
                assertEquals(before.revision.toLong(), number(db, "SELECT count(*) FROM game_outbox"))
                assertEquals(1, number(db, "SELECT count(*) FROM game_inbox WHERE result IS NULL"))
                sql(db, "DROP TRIGGER fail_initial_commit ON game_outbox; DROP FUNCTION fail_initial_commit()")
            }
            lateinit var accepted: GameHead; lateinit var original: GameResult
            ServiceRuntime(db.settings).use { runtime ->
                val hub = GameHub(runtime); runtime.attachWorker(hub::validatePending, hub::available)
                try {
                    hub.start(); runtime.start(); ready(runtime)
                    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                    while (hub.games.results(b, game.id, listOf(pending.requestId)).statuses.single().status != "final") {
                        assertTrue(System.nanoTime() < end); Thread.sleep(20)
                    }
                    accepted = hub.games.head(a, game.id); assertInitial(game, before.preparation!!, accepted.play!!)
                    original = hub.games.results(b, game.id, listOf(pending.requestId)).statuses.single().result!!
                    val connection = UUID.randomUUID()
                    val resumed = hub.games.open(b, hello, connection, game.id, pending.streamId, listOf(pending.requestId))
                    assertEquals(original, resumed.statuses.single().result)
                    assertEquals(original, hub.games.admit(b, hello, connection, pending.copy(generation = resumed.generation)))
                    assertSameStart(accepted, a.account.accountId, hub.games.head(b, game.id), b.account.accountId)
                } finally { hub.close() }
            }
            ServiceRuntime(db.settings).use { runtime ->
                val games = GameService(runtime); runtime.attachWorker(games::validatePending) { true }; runtime.start(); ready(runtime)
                assertEquals(accepted, games.head(a, game.id)); assertFalse(games.executeOne())
                assertEquals(original, games.results(b, game.id, listOf(pending.requestId)).statuses.single().result)
                assertEquals(1, number(db, "SELECT count(*) FROM game_play"))
                assertEquals(before.revision.toLong() + 1, number(db, "SELECT count(*) FROM game_revision"))
                assertEquals(before.revision.toLong() + 1, number(db, "SELECT count(*) FROM game_outbox"))
                assertEquals(0, number(db, "SELECT count(*) FROM game_inbox WHERE result IS NULL"))
            }
            assertEquals(0, number(db, "SELECT count(*) FROM pg_locks WHERE locktype='advisory'"))
            println("PASS real SQL fault rolls back Ready/play/root/orders/lifecycle/revision/result/outbox atomically; committed pending original survives shutdown; production GameHub worker recovers and initializes once; renewed stream/final duplicate and second runtime restart return byte-equivalent retained state without resampling/reset/draw; exact advisory cleanup")
        }
    }

    @Test fun `explicit V8 migration retains original prepared snapshots ready flags definitions streams and outcomes`() {
        FreshDatabase(migrated = false).start().use { db ->
            Flyway.configure().configuration(FoundationMigrations.flyway(db.settings).configuration).target("8").load().migrate()
            val a = id(); val b = id(); val game = id(); val invite = id(); val round = id(); val select = id(); val stream = id(); val request = id()
            val def = CardDefinition("Old retained", listOf(DefinitionFace(id(), "Old face", corner = "1/2")))
            val submitted = SubmittedDefinition(DeckJson.digest(def), def)
            val deck = PreparedDeck(CommandIds.output(select, "prepared-deck", 0), id(), "7", "Old selected", submitted.digest, select,
                listOf(PreparedEntry(submitted.digest, SavedDeckSection.MAINBOARD, "0", 60), PreparedEntry(submitted.digest, SavedDeckSection.SIDEBOARD, "60", 15)))
            val command = GameCommand(request, GameScope(game, round, invite), GameAction.DeclineInvitation, stream, "1")
            sql(db, """INSERT INTO account(id,username,username_key,email_delivery,email_key,password_phc) VALUES
                ('$a','A','a','a@example.invalid','a@example.invalid','retained'),('$b','B','b','b@example.invalid','b@example.invalid','retained');
                INSERT INTO definition VALUES ('${submitted.digest}',1,'${DeckJson.canonical(def)}');
                BEGIN;
                INSERT INTO game(id,game_name,inviter_id,recipient_id,preparation_round,current_invitation,next_ingress,revision)
                VALUES ('$game','Retained start','$a','$b','$round','$invite',2,9);
                INSERT INTO invitation VALUES ('$invite','$game','PENDING'); COMMIT;
                INSERT INTO player_preparation VALUES ('$game','$a',true,'${json.encodeToString(deck)}');
                INSERT INTO game_definition VALUES ('$game','${submitted.digest}');
                INSERT INTO request_identity VALUES ('$request','$b','gameCommand','$game','${GameWire.digest(command)}');
                INSERT INTO game_inbox VALUES ('$request','$game','$b',1,'$stream',1,'${json.encodeToString<GameClientMessage>(command)}',NULL);""")
            val migrations = FoundationMigrations.flyway(db.settings)
            val pendingForwards = migrations.info().pending().count { it.version != null }
            assertTrue(pendingForwards > 0)
            assertEquals(pendingForwards, FoundationMigrations.migrate(db.settings))
            migrations.validate()
            assertEquals(0, migrations.info().pending().size)
            assertEquals(0, FoundationMigrations.migrate(db.settings))
            ServiceRuntime(db.settings).use { runtime ->
                val games = GameService(runtime); runtime.attachWorker(games::validatePending) { true }; runtime.start(); ready(runtime)
                val principal = AccountService.Principal(UUID.randomUUID(), AccountIdentity(a, "A"))
                val head = games.head(principal, game)
                assertNull(head.play); assertEquals(StarterChoice(), head.preparation!!.starter)
                assertEquals(deck, head.preparation!!.players[0].deck); assertTrue(head.preparation!!.players[0].ready)
                assertEquals(listOf(submitted), head.preparation!!.definitions)
                assertTrue(games.executeOne()); assertFalse(games.executeOne())
                assertEquals(deck, games.head(principal, game).preparation!!.players[0].deck)
                assertEquals("10", games.head(principal, game).revision)
            }
            assertEquals(0, number(db, "SELECT count(*) FROM game_play"))
            assertEquals(1, number(db, "SELECT count(*) FROM game_inbox WHERE result IS NOT NULL"))
            println("PASS non-destructive migration retains prepared snapshots and pending requests, defaults legacy unset starter to Random without rolling or starting")
        }
    }
}
