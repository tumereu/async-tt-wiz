package org.asyncttwiz.server.game

import java.util.UUID
import java.util.concurrent.TimeUnit
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.accounts.AccountSettingsService
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.database.TestPostgres
import org.asyncttwiz.server.decks.DeckService
import org.asyncttwiz.server.lobby.LobbyService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The account's deck visibility default sets each new deck selection's "Show deck name & art" flag. */
class DeckVisibilityTest {
    private fun id() = UUID.randomUUID().toString()

    private class Stream(val games: GameService, val actor: AccountService.Principal, val gameId: String) {
        val hello = GameHello(UUID.randomUUID().toString(), UUID.randomUUID().toString()); val connection = UUID.randomUUID()
        val stream = games.open(actor, hello, connection, gameId, UUID.randomUUID().toString())
        fun execute(action: GameAction): GameResult {
            val summary = games.head(actor, gameId).summary
            val scope = if (action is GameAction.Submit) GameScope(gameId, playId = summary.playId)
                else if (action == GameAction.AcknowledgeResult) GameScope(gameId)
                else GameScope(gameId, summary.preparationRound, if (action == GameAction.AcceptInvitation) summary.invitationId else null)
            val command = GameCommand(UUID.randomUUID().toString(), scope, action, stream.streamId, stream.generation)
            assertTrue(games.admit(actor, hello, connection, command) is GameReceipt); assertTrue(games.executeOne())
            return games.results(actor, gameId, listOf(command.requestId)).statuses.single().result!!
        }
    }

    private class Fixture(val runtime: ServiceRuntime, val db: TestPostgres) {
        private val accounts = AccountService(runtime)
        fun account(name: String): AccountService.Principal {
            accounts.register(name, "$name@example.invalid", "synthetic password")
            return accounts.authenticate(accounts.login("$name@example.invalid", "synthetic password")!!.token)!!
        }
        val a = account("VisibleA"); val b = account("VisibleB"); val c = account("VisibleC")
        val games = GameService(runtime); val lobby = LobbyService(runtime); val decks = DeckService(runtime)
        val settings = AccountSettingsService(runtime)
        fun deck(actor: AccountService.Principal, name: String): SavedDeck {
            return GameWire.json.decodeFromString(decks.create(actor, CreateDeck(UUID.randomUUID().toString(), name,
                listOf(org.asyncttwiz.server.TestPrintings.entry("Forest", 5)))).body)
        }
        fun game(inviter: AccountService.Principal, recipient: AccountService.Principal): Pair<Stream, Stream> {
            lobby.add(inviter, AddContact(UUID.randomUUID().toString(), recipient.account.accountId))
            val game = GameWire.json.decodeFromString<GameSummary>(lobby.create(inviter,
                CreateInvitation(UUID.randomUUID().toString(), recipient.account.accountId, "Visibility")).body)
            return Stream(games, inviter, game.id) to Stream(games, recipient, game.id)
        }
        fun select(stream: Stream, deck: SavedDeck) =
            assertEquals("accepted", stream.execute(GameAction.SelectDeck(deck.deck.id, current(stream.actor, deck).deck.revision)).outcome)
        fun current(owner: AccountService.Principal, deck: SavedDeck): SavedDeck =
            GameWire.json.decodeFromString(decks.read(owner, deck.deck.id).body)
        fun shown(stream: Stream, of: AccountService.Principal = stream.actor) =
            games.head(stream.actor, stream.gameId).preparation!!.players.single { it.accountId == of.account.accountId }.deckShown
        /** Both ready, start, and end the play with the other player's concession. */
        fun finish(owner: Stream, other: Stream) {
            owner.execute(GameAction.Ready); other.execute(GameAction.Ready)
            assertEquals(GameLifecycle.ACTIVE, games.head(owner.actor, owner.gameId).summary.lifecycle)
            assertEquals("accepted", other.execute(games.concession(other.actor, other.gameId)).outcome)
            // TRN-065, TRN-143: the next play starts only once the owner too tapped OK on the result
            assertEquals("accepted", owner.execute(GameAction.AcknowledgeResult).outcome)
        }
    }

    private fun fixture(test: (Fixture) -> Unit) = FreshDatabase().start().use { db ->
        FoundationMigrations.migrate(db.settings)
        ServiceRuntime(db.settings).use { runtime ->
            runtime.start()
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while (!runtime.ready()) { assertTrue(System.nanoTime() < end); Thread.sleep(20) }
            test(Fixture(runtime, db))
        }
    }

    // LOB-044
    @Test fun `show after first game reveals a deck only once it finished a game against the same opponent`() = fixture { f ->
        assertEquals(DeckVisibility.AFTER_FIRST_GAME, f.settings.read(f.a.account.accountId).deckVisibility)
        val x = f.deck(f.a, "Deck X"); val y = f.deck(f.a, "Deck Y"); val bDeck = f.deck(f.b, "Deck B")
        val (a1, b1) = f.game(f.a, f.b)
        f.select(a1, x); b1.execute(GameAction.AcceptInvitation); f.select(b1, bDeck)
        assertFalse(f.shown(a1)); assertFalse(f.shown(b1))
        // Other games of the pair already holding a deck before the first game finishes.
        val (waiting, _) = f.game(f.a, f.b); f.select(waiting, x)
        val (chosen, _) = f.game(f.a, f.b); f.select(chosen, x)
        assertEquals("accepted", chosen.execute(GameAction.ShowDeck(true)).outcome)
        assertEquals("accepted", chosen.execute(GameAction.ShowDeck(false)).outcome)
        val (other, _) = f.game(f.a, f.b); f.select(other, y)
        val (elsewhere, _) = f.game(f.a, f.c); f.select(elsewhere, x)
        val waitingRevision = f.games.head(f.a, waiting.gameId).summary.revision
        f.finish(a1, b1)
        // The finished game's next play shows both decks, to the opponent too.
        assertTrue(f.shown(a1)); assertTrue(f.shown(b1)); assertTrue(f.shown(b1, f.a)); assertTrue(f.shown(a1, f.b))
        // Another lobby game already holding the deck shows it too, through a revision of its own.
        assertTrue(f.shown(waiting))
        val revision = f.games.revisions(f.a, waiting.gameId, waitingRevision).revisions.single()
        assertTrue(revision.preparation!!.players.single { it.accountId == f.a.account.accountId }.deckShown)
        assertFalse(f.shown(chosen), "The player's own choice in a game stays")
        assertFalse(f.shown(other), "Another deck has not finished a game against B")
        assertFalse(f.shown(elsewhere), "The deck has not finished a game against C")
        // Hidden again by hand in the finished game: later finishes keep that choice.
        assertEquals("accepted", a1.execute(GameAction.ShowDeck(false)).outcome)
        f.finish(a1, b1)
        assertFalse(f.shown(a1)); assertTrue(f.shown(b1))

        // A later game against the same opponent: the same saved deck, even after editing it, starts shown.
        assertEquals(200, f.decks.update(f.a, x.deck.id, UpdateDeck(id(), "Deck X renamed")).status)
        val (a2, b2) = f.game(f.a, f.b)
        f.select(a2, x)
        assertTrue(f.shown(a2))
        b2.execute(GameAction.AcceptInvitation); assertTrue(f.shown(b2, f.a), "The opponent sees the flag too")
        f.select(b2, bDeck); assertTrue(f.shown(b2))
        // The per-game toggle overrides the default, and re-selecting the same deck keeps that choice.
        assertEquals("accepted", a2.execute(GameAction.ShowDeck(false)).outcome)
        f.select(a2, x); assertFalse(f.shown(a2))
        // Another deck has not finished a game against B yet; switching back applies the default again.
        f.select(a2, y); assertFalse(f.shown(a2))
        f.select(a2, x); assertTrue(f.shown(a2))

        // The same deck against a different opponent is a first game again.
        val (a3, _) = f.game(f.a, f.c)
        f.select(a3, x); assertFalse(f.shown(a3))
    }

    // LOB-043
    @Test fun `visible and hidden apply to every new deck selection and the per game toggle still overrides`() = fixture { f ->
        val x = f.deck(f.a, "Deck X"); val y = f.deck(f.a, "Deck Y"); val bDeck = f.deck(f.b, "Deck B")
        assertEquals(AccountSettings(DeckVisibility.VISIBLE), f.settings.set(f.a.account.accountId, AccountSettings(DeckVisibility.VISIBLE)))
        val (a1, b1) = f.game(f.a, f.b)
        f.select(a1, x); assertTrue(f.shown(a1))
        b1.execute(GameAction.AcceptInvitation); f.select(b1, bDeck)
        assertFalse(f.shown(b1), "Each player's own setting decides only their own deck")
        assertEquals("accepted", a1.execute(GameAction.ShowDeck(false)).outcome); assertFalse(f.shown(a1))
        f.finish(a1, b1)

        f.settings.set(f.a.account.accountId, AccountSettings(DeckVisibility.HIDDEN))
        val (a2, _) = f.game(f.a, f.b)
        f.select(a2, x); assertFalse(f.shown(a2), "Hidden even after a finished game")
        assertEquals("accepted", a2.execute(GameAction.ShowDeck(true)).outcome); assertTrue(f.shown(a2))
        f.select(a2, y); assertFalse(f.shown(a2))
        // A changed setting affects later selections only.
        f.settings.set(f.a.account.accountId, AccountSettings(DeckVisibility.VISIBLE))
        assertFalse(f.shown(a2))
        f.select(a2, x); assertTrue(f.shown(a2))
    }

    // SYS-052, SYS-175
    @Test fun `finishing a game still reveals decks when another lobby game of the pair can't be read`() = fixture { f ->
        val x = f.deck(f.a, "Deck X"); val bDeck = f.deck(f.b, "Deck B")
        val (a1, b1) = f.game(f.a, f.b)
        f.select(a1, x); b1.execute(GameAction.AcceptInvitation); f.select(b1, bDeck)
        val (waiting, _) = f.game(f.a, f.b); f.select(waiting, x)
        val (broken, brokenB) = f.game(f.a, f.b)
        f.select(broken, x); brokenB.execute(GameAction.AcceptInvitation); f.select(brokenB, bDeck)
        // B's stored deck in that other lobby game is in a form the current code can't read.
        f.db.connection().use { it.createStatement().execute("UPDATE player_preparation SET deck = '{\"retiredField\":true,' || " +
            "substr(deck, 2) WHERE game_id = '${broken.gameId}' AND account_id = '${f.b.account.accountId}'") }
        f.finish(a1, b1)
        assertTrue(f.shown(a1)); assertTrue(f.shown(b1)); assertTrue(f.shown(waiting))
        assertThrows(org.asyncttwiz.server.database.UnreadableStoredData::class.java) { f.games.head(f.a, broken.gameId) }
        f.db.connection().use { c -> c.createStatement().executeQuery(
            "SELECT bool_or(deck_shown) FROM player_preparation WHERE game_id = '${broken.gameId}'").use { assertTrue(it.next()); assertFalse(it.getBoolean(1)) } }
    }

    @Test fun `the migration shows lobby decks that already finished a game against the same opponent`() = fixture { f ->
        val x = f.deck(f.a, "Deck X"); val y = f.deck(f.a, "Deck Y"); val bDeck = f.deck(f.b, "Deck B")
        val (a1, b1) = f.game(f.a, f.b)
        f.select(a1, x); b1.execute(GameAction.AcceptInvitation); f.select(b1, bDeck)
        val (other, _) = f.game(f.a, f.b); f.select(other, y)
        f.finish(a1, b1)
        // The state the earlier server left: the finished game back in its lobby with both decks still hidden.
        fun sql(statement: String) = f.db.connection().use { it.createStatement().execute(statement) }
        sql("UPDATE player_preparation SET deck_shown = false")
        f.settings.set(f.b.account.accountId, AccountSettings(DeckVisibility.HIDDEN))
        // Back to the V45 schema: undo V108 (the line a branch discarded: its column goes with the engine tables below), V107 (submitted pod decks counted in each colour: the table goes with V106's undo), V106 (submitted pod decks by colour), V105 (pods' and pod games' match length), V104 (kept drafts of Winston, Winchester, Grid, Rochester and Rotisserie dropped: data only, nothing to undo here), V103 (match replays), V102 (members' unconfirmed draft choices), V101 (Chat notifications off in stored switches: data only, nothing to undo here), V100 (the reshuffle game settings and the line counter's kind), V99 (kept drafts), V98 (notification settings, chat notice kinds; browsers' subscriptions lost their kinds: data only, nothing to undo here), V97 (games orphaned from their pod), V96 (the removed-member notice kind: its notices go, the kinds as V81 left them), V95 (lobby chat: messages without a play go, the column NOT NULL again), V94 (the Rotisserie picks a member has seen), V93 (the undo past passes game setting), V92 (game requests' answer time), V91 (deck categories and game deck settings), V90 (notices that may show: its tables go below), V89 (games with plays wiped: nothing to undo here), V88 (every account's Glimpse preset: data only, nothing to undo here), V87 (browsers' push subscriptions), V86 (the account's hotkeys), V85 (games with plays wiped: nothing to undo here), V84 (problem report kinds), V83 (the account's move sound), V82 (pack grids), V81 (pod chat notices deleted: nothing to undo here), V80 (lists by printing: rows name the card data of their printing again), V79 (lists'
        // stored Automatum support dropped: the columns come back empty), V78 (the grants of uploaded card data dropped: the table comes back empty), V77 (token favourites
        // dropped: the table comes back empty), V76 (old-form request rows deleted: nothing to undo here), V75 (pod chat: its tables go below), V74 (games with plays wiped: nothing to undo here), V73 (Assume resolves' new default: data only, nothing to undo here), V72 (a member's draft deck cover), V71 (Assume resolves as one value: data only, nothing to undo here), V70 (Build's Trash renamed Maybe: data only, nothing to undo here), V69 (result notice), V68 (assume reveal settings), V67 (engine seat undone events: its table goes below), V66 (game history records, deck reveals, cleanup columns), V65 (play settings: nothing to undo here), V64 (engine seat take-back position: its table goes below), V63 (games with plays wiped: nothing to undo here), V62 (the old model's tables dropped: V49 below needs its gameplay_mutation
        // constraint back), V61 (games' change marker), V60 (engine seat waits: the table goes below), V59 (games with plays wiped: nothing to undo here), V58 (play defaults, branch notices), V57 (engine async play), V56 (engine history tables), V55 (pods' Automatum support), V54 (games with plays wiped, game Automatum dropped: nothing to undo here), V53 (lists' Automatum support), V52 (opponent ready notices), V51 (game Automatum), V50 (Automatum reports), V49 (automated batch members), V48 (prepared
        // cube), V47 (Maybe sections) and V46, then migrate forward again.
        sql("""
            DROP TABLE pod_deck_colours;
            ALTER TABLE pod DROP COLUMN best_of; ALTER TABLE game DROP COLUMN pod_best_of;
            DROP TABLE replay_checkpoint; DROP TABLE replay_event; DROP TABLE match_replay;
            DROP TABLE pod_draft_choice;
            ALTER TABLE game DROP COLUMN reshuffle_on_undo, DROP COLUMN reshuffle_on_branch; ALTER TABLE engine_play DROP COLUMN line_branch;
            DROP TABLE draft_record;
            ALTER TABLE account DROP COLUMN notification_settings;
            DELETE FROM activity_push WHERE kind IN ('CHAT','POD_CHAT'); DELETE FROM activity_summary WHERE kind IN ('CHAT','POD_CHAT');
            DELETE FROM account_activity WHERE kind IN ('CHAT','POD_CHAT');
            ALTER TABLE account_activity DROP CONSTRAINT account_activity_kind_check; ALTER TABLE activity_summary DROP CONSTRAINT activity_summary_kind_check;
            ALTER TABLE account_activity ADD CHECK (kind IN ('INVITATION','GAME','POD_INVITATION','POD_YOUR_PICK','POD_DRAFT_COMPLETE','POD_DECKS_READY','POD_DRAFT_CANCELLED','POD_DESTROYED','POD_AUTO_START_OFF','GAME_REMOVAL','POD_REMOVAL','POD_MEMBER_REMOVED'));
            ALTER TABLE activity_summary ADD CHECK (kind IN ('INVITATION','GAME','POD_INVITATION','POD_YOUR_PICK','POD_DRAFT_COMPLETE','POD_DECKS_READY','POD_DRAFT_CANCELLED','POD_DESTROYED','POD_AUTO_START_OFF','GAME_REMOVAL','POD_REMOVAL','POD_MEMBER_REMOVED'));
            ALTER TABLE game DROP COLUMN pod_orphaned;
            DELETE FROM activity_push WHERE kind = 'POD_MEMBER_REMOVED'; DELETE FROM activity_summary WHERE kind = 'POD_MEMBER_REMOVED';
            DELETE FROM account_activity WHERE kind = 'POD_MEMBER_REMOVED';
            ALTER TABLE account_activity DROP CONSTRAINT account_activity_kind_check; ALTER TABLE activity_summary DROP CONSTRAINT activity_summary_kind_check;
            ALTER TABLE account_activity ADD CHECK (kind IN ('INVITATION','GAME','POD_INVITATION','POD_YOUR_PICK','POD_DRAFT_COMPLETE','POD_DECKS_READY','POD_DRAFT_CANCELLED','POD_DESTROYED','POD_AUTO_START_OFF','GAME_REMOVAL','POD_REMOVAL'));
            ALTER TABLE activity_summary ADD CHECK (kind IN ('INVITATION','GAME','POD_INVITATION','POD_YOUR_PICK','POD_DRAFT_COMPLETE','POD_DECKS_READY','POD_DRAFT_CANCELLED','POD_DESTROYED','POD_AUTO_START_OFF','GAME_REMOVAL','POD_REMOVAL'));
            DELETE FROM game_chat WHERE play_id IS NULL; ALTER TABLE game_chat ALTER COLUMN play_id SET NOT NULL;
            ALTER TABLE deck_entry ADD COLUMN definition_digest text REFERENCES definition(digest);
            UPDATE deck_entry e SET definition_digest = (SELECT min(digest) FROM definition d WHERE d.payload::jsonb ->> 'printingId' = e.printing_id);
            DROP INDEX deck_entry_card; ALTER TABLE deck_entry DROP COLUMN printing_id, DROP COLUMN name;
            ALTER TABLE deck_entry ADD CONSTRAINT deck_entry_deck_id_section_definition_digest_key UNIQUE (deck_id, section, definition_digest);
            ALTER TABLE cube_entry ADD COLUMN definition_digest text REFERENCES definition(digest);
            DROP INDEX cube_entry_card; ALTER TABLE cube_entry DROP COLUMN printing_id, DROP COLUMN name;
            ALTER TABLE cube_entry ADD CONSTRAINT cube_entry_cube_id_section_definition_digest_key UNIQUE (cube_id, section, definition_digest);
            ALTER TABLE saved_deck ADD COLUMN cover_digest text REFERENCES definition(digest); ALTER TABLE saved_deck DROP COLUMN cover_printing;
            ALTER TABLE saved_deck ADD COLUMN automatum_support text; ALTER TABLE saved_cube ADD COLUMN automatum_support text;
            CREATE TABLE account_definition (account_id uuid NOT NULL REFERENCES account(id), digest text NOT NULL REFERENCES definition(digest),
                PRIMARY KEY (account_id, digest));
            CREATE TABLE account_token_favorites (account_id uuid PRIMARY KEY REFERENCES account(id) ON DELETE CASCADE, keys_json text NOT NULL);
            DROP INDEX game_inbox_answered_at; ALTER TABLE game_inbox DROP COLUMN answered_at;
            ALTER TABLE game DROP COLUMN deck_settings; ALTER TABLE saved_deck DROP COLUMN category_id; DROP TABLE deck_category;
            DROP TABLE activity_notice_browser; DROP TABLE activity_notice;
            DROP TABLE pod_chat_read_cursor; DROP TABLE pod_chat;
            ALTER TABLE pod_member DROP COLUMN deck_cover, DROP COLUMN picks_seen;
            DROP TRIGGER deck_shown_to_record ON player_preparation; DROP FUNCTION deck_shown_to_record();
            DROP TABLE deck_shown_to; DROP TABLE match_record; DROP TABLE game_removed;
            ALTER TABLE game DROP COLUMN result_notice;
            ALTER TABLE game DROP COLUMN undo_past_passes;
            ALTER TABLE game DROP COLUMN assume_library_reveals, DROP COLUMN assume_hand_reveals;
            ALTER TABLE game DROP COLUMN activity_at, DROP COLUMN last_match_end_at, DROP COLUMN removal_warned_at;
            ALTER TABLE pod DROP COLUMN removal_warned_at;
            CREATE TABLE gameplay_mutation (member_index integer NOT NULL DEFAULT 0
                CONSTRAINT gameplay_mutation_member_index_check CHECK (member_index BETWEEN 0 AND 99));
            DROP TRIGGER game_change_xid ON game; DROP FUNCTION game_change_xid(); DROP TABLE game_change;
            ALTER TABLE account DROP COLUMN play_defaults; ALTER TABLE activity_summary DROP COLUMN branched;
            DROP TABLE engine_async_round; DROP TABLE engine_seat;
            DROP TABLE engine_checkpoint; DROP TABLE engine_event; DROP TABLE engine_play;
            ALTER TABLE pod DROP COLUMN automatum_support;
            ALTER TABLE saved_deck DROP COLUMN automatum_support; ALTER TABLE saved_cube DROP COLUMN automatum_support;
            ALTER TABLE activity_summary DROP COLUMN opponent_ready;
            ALTER TABLE problem_report DROP COLUMN automatum; ALTER TABLE debug_crash_report DROP COLUMN automatum;
            ALTER TABLE pod DROP COLUMN source_maybe;
            ALTER TABLE cube_entry DROP CONSTRAINT cube_entry_cube_id_section_definition_digest_key;
            ALTER TABLE cube_entry DROP COLUMN section;
            ALTER TABLE cube_entry ADD CONSTRAINT cube_entry_cube_id_definition_digest_key UNIQUE (cube_id, definition_digest);
            ALTER TABLE deck_entry DROP CONSTRAINT deck_entry_section_check;
            ALTER TABLE deck_entry ADD CONSTRAINT deck_entry_section_check CHECK (section IN ('MAINBOARD', 'SIDEBOARD'));
            ALTER TABLE pod_preset DROP COLUMN pack_sets;
            ALTER TABLE problem_report DROP COLUMN kind;
            ALTER TABLE account DROP COLUMN move_sound;
            ALTER TABLE account DROP COLUMN key_bindings;
            ALTER TABLE activity_installation DROP COLUMN web_push;
            ALTER TABLE player_preparation DROP COLUMN deck_shown_chosen; DELETE FROM flyway_schema_history WHERE version IN ('46', '47', '48', '49', '50', '51', '52', '53', '54', '55', '56', '57', '58', '59', '60', '61', '62', '63', '64', '65', '66', '67', '68', '69', '70', '71', '72', '73', '74', '75', '76', '77', '78', '79', '80', '81', '82', '83', '84', '85', '86', '87', '88', '89', '90', '91', '92', '93', '94', '95', '96', '97', '98', '99', '100', '101', '102', '103', '104', '105', '106', '107', '108')
        """.trimIndent())
        // Up to V53: V54 would remove the finished game this checks
        assertEquals(8, org.flywaydb.core.Flyway.configure().configuration(FoundationMigrations.flyway(f.db.settings).configuration)
            .target("53").load().migrate().migrationsExecuted)
        // Read from the table at that schema: today's game reads need columns added after V53 (V66)
        fun shown(stream: Stream, of: AccountService.Principal = stream.actor) = f.db.connection().use { c -> c.createStatement().executeQuery(
            "SELECT deck_shown FROM player_preparation WHERE game_id = '${stream.gameId}' AND account_id = '${of.account.accountId}'")
            .use { assertTrue(it.next()); it.getBoolean(1) } }
        assertTrue(shown(a1)); assertTrue(shown(b1, f.a))
        assertFalse(shown(b1), "An account that hides its decks stays hidden")
        assertFalse(shown(other), "Another deck has not finished a game against B")
    }
}
