package org.asyncttwiz.server.game

import java.util.UUID
import kotlinx.serialization.encodeToString
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.StoredData
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.activity.OpponentPresences
import org.asyncttwiz.server.decks.DeckService
import org.asyncttwiz.server.decks.Lending
import org.asyncttwiz.server.generated.tables.Game.GAME
import org.asyncttwiz.server.generated.tables.GameInbox.GAME_INBOX
import org.asyncttwiz.server.generated.tables.GameOutbox.GAME_OUTBOX
import org.asyncttwiz.server.generated.tables.GamePlay.GAME_PLAY
import org.asyncttwiz.server.generated.tables.GameRevision.GAME_REVISION
import org.asyncttwiz.server.generated.tables.GameStream.GAME_STREAM
import org.asyncttwiz.server.generated.tables.Invitation.INVITATION
import org.asyncttwiz.server.generated.tables.RequestIdentity.REQUEST_IDENTITY
import org.asyncttwiz.server.generated.tables.records.GameRecord
import org.asyncttwiz.server.lobby.LobbyService
import org.asyncttwiz.server.pods.PodService
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL

class GameProtocolFailure(val code: String, val retryable: Boolean = false) : RuntimeException(code)

/** The longest reason of an engine refusal the server's log and the sender's [GameResult.detail] carry (problem report JVPJ8Y). */
private const val MAX_REFUSAL_DETAIL = 300

/** SYS-215: how many of a match's last events an admin's dry run without a point lists. */
private const val ADMIN_LISTED = 30

/** One durable request/execution domain per persistent game: preparation, and the play on engine state. */
class GameService @JvmOverloads constructor(private val runtime: ServiceRuntime,
    private val clock: java.time.Clock = java.time.Clock.systemUTC()) {
    private val json = GameWire.json
    private val lobby = LobbyService(runtime)
    /** I-D54: every play's state is the engine's (I-D56 step D2). */
    internal val engineGames = EngineGames()
    private fun uuid(value: String): UUID {
        if (!DeckValidation.uuid(value)) throw GameProtocolFailure("invalidInput")
        return UUID.fromString(value)
    }
    private fun actor(principal: AccountService.Principal) = uuid(principal.account.accountId)
    private fun <T> transaction(work: (DSLContext) -> T): T = runtime.transaction { connection ->
        // Expected protocol refusals are values at the ownership boundary, not database failures.
        // Rolling back drops any tentative identity; the commit that follows then has nothing to do.
        try { Result.success(work(DSL.using(connection, SQLDialect.POSTGRES))) }
        catch (failure: GameProtocolFailure) { connection.rollback(); Result.failure<T>(failure) }
    }.getOrThrow()
    private fun authorize(game: GameRecord?, actor: UUID, recovery: Boolean = false): GameRecord {
        if (game == null || actor !in listOf(game.inviterId, game.recipientId) ||
            (!recovery && game.lifecycle !in listOf("LOBBY", "ACTIVE")))
            throw GameProtocolFailure("accessDenied")
        return game
    }
    private fun locked(sql: DSLContext, game: UUID, actor: UUID, recovery: Boolean = false): GameRecord = authorize(
        sql.selectFrom(GAME).where(GAME.ID.eq(game)).forUpdate().fetchOne(), actor, recovery)

    fun open(principal: AccountService.Principal, hello: GameHello, connectionId: UUID, gameId: String,
        streamId: String, resume: List<String>? = null): GameStreamReady {
        val game = uuid(gameId); val stream = uuid(streamId); val account = actor(principal)
        val installation = uuid(hello.installationId); val process = uuid(hello.processId)
        if (resume != null) validateIds(resume)
        return transaction { sql ->
            val current = locked(sql, game, account, recovery = resume != null)
            val row = sql.selectFrom(GAME_STREAM).where(GAME_STREAM.GAME_ID.eq(game))
                .and(GAME_STREAM.ACCOUNT_ID.eq(account)).and(GAME_STREAM.INSTALLATION_ID.eq(installation)).forUpdate().fetchOne()
            if (resume != null && (row == null || row.processId != process || row.streamId != stream))
                throw GameProtocolFailure("streamFenced")
            val generation = Math.addExact(row?.generation ?: 0L, 1L)
            sql.insertInto(GAME_STREAM).set(GAME_STREAM.GAME_ID, game).set(GAME_STREAM.ACCOUNT_ID, account)
                .set(GAME_STREAM.INSTALLATION_ID, installation).set(GAME_STREAM.PROCESS_ID, process)
                .set(GAME_STREAM.STREAM_ID, stream).set(GAME_STREAM.CONNECTION_ID, connectionId).set(GAME_STREAM.GENERATION, generation)
                .onConflict(GAME_STREAM.GAME_ID, GAME_STREAM.ACCOUNT_ID, GAME_STREAM.INSTALLATION_ID).doUpdate()
                .set(GAME_STREAM.PROCESS_ID, process).set(GAME_STREAM.STREAM_ID, stream)
                .set(GAME_STREAM.CONNECTION_ID, connectionId).set(GAME_STREAM.GENERATION, generation).execute()
            // The game lock and dispatcher cutover fence the old connection before any negative status.
            GameStreamReady(gameId, streamId, generation.toString(), (resume ?: emptyList()).map {
                status(sql, game, account, it, "notAdmitted") },
                ended = if (current.lifecycle !in listOf("LOBBY", "ACTIVE")) lobby.summary(sql, game) else null)
        }
    }

    fun admit(principal: AccountService.Principal, hello: GameHello, connectionId: UUID, input: GameCommand): GameServerMessage {
        if (!GameWire.valid(input)) throw GameProtocolFailure("invalidInput")
        val game = uuid(input.scope.gameId); val account = actor(principal); val request = uuid(input.requestId)
        return transaction { sql ->
            val row = locked(sql, game, account, recovery = true)
            val stream = sql.selectFrom(GAME_STREAM).where(GAME_STREAM.GAME_ID.eq(game))
                .and(GAME_STREAM.ACCOUNT_ID.eq(account)).and(GAME_STREAM.INSTALLATION_ID.eq(uuid(hello.installationId)))
                .forUpdate().fetchOne()
            if (stream == null || stream.connectionId != connectionId || stream.processId.toString() != hello.processId ||
                stream.streamId.toString() != input.streamId || stream.generation != GameWire.ordinal(input.generation))
                throw GameProtocolFailure("streamFenced")
            val digest = GameWire.digest(input)
            // Only an already owned original may be replayed against a tombstone. Never insert
            // a new identity or disclose ordinary preparation/history after cancellation.
            if (row.lifecycle !in listOf("LOBBY", "ACTIVE") && !sql.fetchExists(sql.selectOne().from(REQUEST_IDENTITY)
                    .where(REQUEST_IDENTITY.ID.eq(request)))) throw GameProtocolFailure("accessDenied")
            val inserted = sql.insertInto(REQUEST_IDENTITY).set(REQUEST_IDENTITY.ID, request)
                .set(REQUEST_IDENTITY.ACCOUNT_ID, account).set(REQUEST_IDENTITY.KIND, "gameCommand")
                .set(REQUEST_IDENTITY.SCOPE, game.toString()).set(REQUEST_IDENTITY.INTENT_DIGEST, digest)
                .onConflictDoNothing().execute() == 1
            if (!inserted) {
                val original = sql.selectFrom(REQUEST_IDENTITY).where(REQUEST_IDENTITY.ID.eq(request)).fetchSingle()
                if (original.accountId != account || original.kind != "gameCommand" || original.scope != game.toString() || original.intentDigest != digest)
                    throw GameProtocolFailure("requestIdentityMismatch")
                val inbox = sql.selectFrom(GAME_INBOX).where(GAME_INBOX.REQUEST_ID.eq(request)).fetchSingle()
                return@transaction inbox.result?.let { GameWire.stored(GameResult.serializer(), it) }
                    ?: GameReceipt(input.requestId, input.scope, inbox.ingressOrdinal.toString())
            }
            // Original outcomes remain private and recoverable after removal. New intent does not.
            if (row.lifecycle !in listOf("LOBBY", "ACTIVE")) throw GameProtocolFailure("accessDenied")
            if (sql.fetchCount(GAME_INBOX, GAME_INBOX.GAME_ID.eq(game).and(GAME_INBOX.RESULT.isNull)) >= 1024)
                throw GameProtocolFailure("busy", true) // rolls the new identity back too
            val ordinal = row.nextIngress!!
            sql.update(GAME).set(GAME.NEXT_INGRESS, Math.addExact(ordinal, 1)).where(GAME.ID.eq(game)).execute()
            sql.insertInto(GAME_INBOX).set(GAME_INBOX.REQUEST_ID, request).set(GAME_INBOX.GAME_ID, game)
                .set(GAME_INBOX.ACCOUNT_ID, account).set(GAME_INBOX.INGRESS_ORDINAL, ordinal)
                .set(GAME_INBOX.STREAM_ID, uuid(input.streamId)).set(GAME_INBOX.GENERATION, GameWire.ordinal(input.generation))
                .set(GAME_INBOX.COMMAND, json.encodeToString<GameClientMessage>(input)).execute()
            GameReceipt(input.requestId, input.scope, ordinal.toString())
        }
    }

    fun validateIds(ids: List<String>) {
        if (ids.size > 256 || ids.distinct().size != ids.size || !ids.all(DeckValidation::uuid)) throw GameProtocolFailure("invalidInput")
    }
    private fun status(sql: DSLContext, game: UUID, account: UUID, id: String, missing: String): GameRequestStatus {
        val identity = sql.selectFrom(REQUEST_IDENTITY).where(REQUEST_IDENTITY.ID.eq(uuid(id))).fetchOne()
        if (identity == null) return GameRequestStatus(id, missing)
        if (identity.accountId != account || identity.kind != "gameCommand" || identity.scope != game.toString())
            throw GameProtocolFailure("requestIdentityMismatch")
        val inbox = sql.selectFrom(GAME_INBOX).where(GAME_INBOX.REQUEST_ID.eq(uuid(id))).fetchSingle()
        return inbox.result?.let { GameRequestStatus(id, "final", GameWire.stored(GameResult.serializer(), it)) } ?: GameRequestStatus(id, "pending")
    }
    fun results(principal: AccountService.Principal, gameId: String, ids: List<String>): GameResults {
        validateIds(ids)
        return transaction { sql ->
            locked(sql, uuid(gameId), actor(principal), recovery = true)
            // HTTP is not a stream cutover: absence here cannot prove non-admission by a live socket.
            GameResults(ids.map { status(sql, uuid(gameId), actor(principal), it, "unknown") })
        }
    }
    fun head(principal: AccountService.Principal, gameId: String): GameHead = transaction { sql ->
        readHead(sql, principal, gameId, locked(sql, uuid(gameId), actor(principal)))
    }
    /** HIS-111, HIS-099: a page of the active play's main line ending at its event [through], for a player of the game
     * ([EngineGames.historyPage]); refused ("inapplicable") when the game has no active engine play or [through] isn't
     * on its main line. */
    fun history(principal: AccountService.Principal, gameId: String, through: String): EngineHistoryPage = transaction { sql ->
        val game = locked(sql, uuid(gameId), actor(principal))
        // TRN-142 (owner, 2026-11-22): a game whose result still waits for an OK shows its ended play's table, whose timeline
        // pages back too
        val play = game.currentPlay?.takeIf { game.lifecycle == "ACTIVE" } ?: endedPlayShown(sql, game)?.first
            ?: throw GameProtocolFailure("inapplicable")
        try { engineGames.historyPage(sql, play, through) } catch (_: org.asyncttwiz.protocol.game.Refusal) { null }
            ?: throw GameProtocolFailure("inapplicable")
    }
    /** A socket may learn removal and recover originals, never reopen the removed replica. [engine] (switch-review #11):
     * the open game's head, with its play and engine state (TRN-142: a lobby whose result still waits for an OK, its ended
     * play's); otherwise an active play's head is its summary only. */
    fun subscriptionHead(principal: AccountService.Principal, gameId: String, presence: Boolean = false,
        engine: Boolean = true): GameHead = transaction { sql ->
        val game = locked(sql, uuid(gameId), actor(principal), recovery = true)
        if (game.lifecycle !in listOf("LOBBY", "ACTIVE")) {
            val summary = lobby.summary(sql, game.id)
            GameHead(gameId, summary.revision, summary)
        } else (if (engine || game.lifecycle != "ACTIVE") readHead(sql, principal, gameId, game, ended = engine) else summaryHead(sql, principal, gameId, game)).let { head ->
            if (!presence) head else head.copy(opponentPresence = OpponentPresences.read(sql, game.id,
                if (game.inviterId == actor(principal)) game.recipientId else game.inviterId,
                java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)))
        }
    }
    /** An active play's head without its play or engine state (switch-review #11: a game in the list): its summary, whose
     * move it is per viewer from the engine seats, and the chat cursor. No play row or engine state is read. */
    private fun summaryHead(sql: DSLContext, principal: AccountService.Principal, gameId: String, game: GameRecord): GameHead {
        val summary = lobby.summary(sql, game, null, actor(principal))
        return GameHead(gameId, summary.revision, summary, chatSync = ChatStore.sync(sql, uuid(gameId)),
            ownPodDeckName = PreparationStore.ownPodDeckName(sql, uuid(gameId), actor(principal)))
    }

    /** [game] is the row locked by this transaction: the play is read (and checked) once, for the summary too. [ended]
     * (TRN-142, the open game): a lobby whose result still waits for an OK carries its ended play and that play's engine
     * state, for its table, besides the lobby's preparation. */
    private fun readHead(sql: DSLContext, principal: AccountService.Principal, gameId: String, game: GameRecord,
        ended: Boolean = false): GameHead {
        val reads = headReads(sql, game.id, actor(principal))
        val play = reads.play
        // I-D54: a play whose state is the engine's says whose move it is from the engine, per viewer (I-D56 §7)
        val engine = game.currentPlay?.takeIf { game.lifecycle == "ACTIVE" && engineGames.mayExist(sql) }
            ?.let { engineGames.snapshot(sql, it, actor(principal)) }
        val summary = lobby.summary(sql, game, if (game.lifecycle != "ACTIVE") null
            else if (engine != null) engine.second else play?.board?.effectiveAttentionHolder, engine?.let { actor(principal) })
        val last = if (ended) endedPlayShown(sql, game)?.let { (id, state) ->
            engineGames.snapshot(sql, id, actor(principal))?.let { state to it.first } } else null
        return GameHead(gameId, summary.revision, summary, preparation =
            if (play == null && canReadPreparation(summary, principal.account.accountId)) PreparationStore.read(sql, summary) else null,
            play = play ?: last?.first, chatSync = reads.chatSync, ownPodDeckName = reads.ownPodDeckName, engine = engine?.first ?: last?.second)
    }

    /** TRN-142 (owner, 2026-11-22): the ended play [game]'s table still shows (its id and its play as it started): its last
     * ended play, while the game is in its lobby with an OK on that play's result still owed; else null. */
    private fun endedPlayShown(sql: DSLContext, game: GameRecord): Pair<UUID, PlayState>? =
        if (game.lifecycle != "LOBBY" || game.resultNotice == null || !engineGames.mayExist(sql)) null
        else PlayStore.lastEnded(sql, game.id)

    /** What a head reads of [game]'s other tables besides the engine's. */
    internal class HeadReads(val play: PlayState?, val chatSync: ChatSync, val ownPodDeckName: String?)

    /** [PlayStore.read], [ChatStore.sync] and [PreparationStore.ownPodDeckName] for [viewer], in one statement. Run
     * after the game's lock: a statement waiting for the lock would read the other tables as they were before it. */
    internal fun headReads(sql: DSLContext, game: UUID, viewer: UUID): HeadReads {
        val payload = PlayStore.payloadField(game)
        val (chatId, chatRevision) = ChatStore.syncFields(game)
        val deckName = PreparationStore.ownPodDeckNameField(game, viewer)
        val row = sql.select(payload, chatId, chatRevision, deckName).fetchSingle()
        return HeadReads(PlayStore.decode(game, row[payload]), ChatStore.sync(row[chatId], row[chatRevision]), row[deckName])
    }
    fun revisions(principal: AccountService.Principal, gameId: String, after: String): GameRevisions {
        val base = GameWire.ordinal(after)
        return transaction { sql ->
            val game = locked(sql, uuid(gameId), actor(principal))
            if (base > game.revision!!) throw GameProtocolFailure("invalidInput")
            val rows = sql.select(GAME_REVISION.PAYLOAD).from(GAME_REVISION).where(GAME_REVISION.GAME_ID.eq(game.id))
                .and(GAME_REVISION.REVISION.gt(base)).orderBy(GAME_REVISION.REVISION).limit(101).fetch(GAME_REVISION.PAYLOAD)
            val revisions = rows.take(100).map {
                visibleRevision(GameWire.stored(GameServerMessage.serializer(), it!!) as GameRevision, principal.account.accountId) }
            GameRevisions(revisions, if (rows.size > 100) revisions.last().resultRevision else null)
        }
    }

    fun chat(principal: AccountService.Principal, gameId: String, before: String? = null, after: String? = null): ChatPage = transaction { sql ->
        val game = locked(sql, uuid(gameId), actor(principal))
        if (before != null && after != null) throw GameProtocolFailure("invalidInput")
        ChatStore.page(sql, game.id, before?.let(GameWire::ordinal), after?.let(GameWire::ordinal))
            .copy(readState = ChatStore.readState(sql, game.id, actor(principal)))
    }

    fun chatRead(principal: AccountService.Principal, gameId: String, input: ReadChat? = null): ChatReadState = transaction { sql ->
        val account = actor(principal)
        val game = locked(sql, uuid(gameId), account)
        if (input == null) ChatStore.readState(sql, game.id, account)
        else ChatStore.read(sql, game.id, account, uuid(input.messageId))
    }

    private fun canReadPreparation(summary: GameSummary, accountId: String) = accountId == summary.inviter.accountId ||
        (accountId == summary.recipient.accountId && summary.invitationState == InvitationState.ACCEPTED)

    internal fun visibleRevision(stored: GameRevision, accountId: String): GameRevision {
        // TRN-058 (I-D57): whose move an engine play is: the viewer when the game waits for them, else the other player
        // when it waits for them; the per-player table stays here
        val moves = stored.engine?.moves
        // ... and so does the last-activity time: nothing about the line past the viewer's next stop (§7)
        // (a revision that changed nothing of the engine's carries only these: it is sent without an engine part)
        val revision = if (moves == null) stored else stored.copy(engine = stored.engine?.copy(moves = null, activity = null)?.takeIf { it != EngineUpdate() },
            summary = stored.summary.copy(attentionHolder = if (moves[accountId] == true) accountId else moves.entries.firstOrNull { it.value }?.key,
                updatedAt = stored.engine?.activity?.get(accountId) ?: stored.summary.updatedAt))
        return if (revision.summary.lifecycle !in listOf(GameLifecycle.LOBBY, GameLifecycle.ACTIVE)) revision.copy(preparation = null, play = null, chatMessage = null)
        else if (canReadPreparation(revision.summary, accountId)) revision else revision.copy(preparation = null)
    }

    /** An old unpublished board must not restore access after a later lifecycle commit. [engine] false (switch-review
     * #11: a game in the list, not the open one): an active play's revision without its engine part or play, so the
     * list gets its summary, chat and preparation only. */
    fun publicationState(principal: AccountService.Principal, revision: GameRevision, engine: Boolean = true): GameServerMessage = transaction { sql ->
        val game = locked(sql, uuid(revision.gameId), actor(principal), recovery = true)
        if (game.lifecycle !in listOf("LOBBY", "ACTIVE")) {
            val summary = lobby.summary(sql, game.id)
            GameHead(revision.gameId, summary.revision, summary)
        } else visibleRevision(revision, principal.account.accountId).let { visible ->
            if (engine || visible.summary.lifecycle != GameLifecycle.ACTIVE) visible
            else visible.copy(play = null, engineEvent = null, engine = null)
        }
    }

    /** Candidate games are independent; every selected game executes its lowest pending ordinal. */
    fun executeOne(): Boolean = executeOne(null)

    internal fun executeOne(listener: org.jooq.ExecuteListener?): Boolean {
        var committedEngine: EngineGames.Outcome? = null
        val executed = transaction { context ->
        val sql = if (listener == null) context else DSL.using(context.configuration().derive(listener))
        val game = sql.selectFrom(GAME).where(DSL.exists(sql.selectOne().from(GAME_INBOX)
            .where(GAME_INBOX.GAME_ID.eq(GAME.ID)).and(GAME_INBOX.RESULT.isNull)))
            .orderBy(GAME.ID).limit(1).forUpdate().skipLocked().fetchOne() ?: return@transaction false
        val inbox = sql.selectFrom(GAME_INBOX).where(GAME_INBOX.GAME_ID.eq(game.id)).and(GAME_INBOX.RESULT.isNull)
            .orderBy(GAME_INBOX.INGRESS_ORDINAL).limit(1).fetchSingle()
        // A pending request the current code can't read is refused like any other failing request (SYS-052).
        val command = StoredData.orSkip("game request", inbox.requestId) { GameWire.decodeClient(inbox.command) as GameCommand }
            ?: return@transaction reject(context, game.id, inbox, GameResult(inbox.requestId.toString(), GameScope(game.id.toString()),
                "rejected", "internalError", inbox.ingressOrdinal.toString()))
        val requestSavepoint = context.connectionResult { it.setSavepoint() }
        val processingStarted = System.nanoTime()
        try {
        val before = game.revision!!
        var insertedChat: ChatMessage? = null
        var engineAccepted: EngineGames.Outcome? = null
        var engineDetail: String? = null
        val rejection = if (game.lifecycle !in listOf("LOBBY", "ACTIVE")) "lifecycleEnded"
            else if (lobbyWaitsForResult(game, command.action)) "resultNotSeen".also {
                org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Lobby action refused before both OKs game={} account={} action={}",
                    game.id, inbox.accountId, command.action.latencyType())
            }
            else when (command.action) {
            GameAction.DeleteGame -> applyDeletion(sql, game, command)
            is GameAction.Submit, is GameAction.EngineSeen, is GameAction.EngineRewind, is GameAction.EngineRequestRewind,
            is GameAction.EngineAnswerRewind, GameAction.EngineCancelRewind, is GameAction.EngineSettings, is GameAction.EngineStepBack ->
                applyEngine(sql, game, inbox.accountId, command) { engineDetail = it }.let { (reason, accepted) -> engineAccepted = accepted; reason }
            is GameAction.SendChat -> ChatStore.apply(sql, game, inbox.accountId, command).also { insertedChat = it.message }.reason
            is GameAction.SetAssumeReveals -> applyAssumeReveals(sql, game, inbox.accountId, command.action as GameAction.SetAssumeReveals)
            GameAction.AcknowledgeResult -> applyAcknowledgement(sql, game, inbox.accountId)
            GameAction.CancelSetup -> applyCancellation(sql, game, inbox.accountId, command)
            is GameAction.SelectDeck -> applySelection(sql, game, inbox.accountId, command)
            is GameAction.SetDeckSettings -> applyDeckSettings(sql, game, inbox.accountId, command)
            is GameAction.TransferPreparedCard -> applyTransfer(sql, game, inbox.accountId, command)
            is GameAction.SetStarter, is GameAction.SetAlternateStarter, is GameAction.ShowDeck, GameAction.Ready, is GameAction.ReadyCompanion, GameAction.WithdrawReady ->
                applyReadiness(sql, game, inbox.accountId, command)
            else -> applyInvitation(sql, game, inbox.accountId, command)
        }
        val revision = if (rejection == null) Math.addExact(before, 1) else null
        var update: GameRevision? = null
        var encodedUpdate: String? = null
        if (revision != null) {
            // Reused summaries must have the same precision as PostgreSQL's timestamp(6).
            val updatedAt = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS)
            // Game history §4.4: a change by a player is activity (the cleanup's clock); a match whose result became final
            // ended now, and that is the last activity until the next one
            val activityAt = java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS)
            sql.update(GAME).set(GAME.REVISION, revision)
                .set(GAME.UPDATED_AT, updatedAt)
                .let { if (activity(command.action)) it.set(GAME.ACTIVITY_AT, activityAt) else it }
                .let { if (engineAccepted?.ended == true) it.set(GAME.LAST_MATCH_END_AT, activityAt) else it }
                .where(GAME.ID.eq(game.id)).execute()
            val engine = engineAccepted
            var seated: EngineUpdate? = null
            val summary = if (engine != null && !engine.ended) {
                game.revision = revision; game.updatedAt = updatedAt
                lobby.summary(sql, game, engine.attention)
            } else lobby.summary(sql, game.id).let { summary ->
                // switchreview #2: every revision of an active engine play (chat, the start) says whose move it is per
                // viewer from the engine seats, as an engine revision does ([visibleRevision]); never from the play's
                // starting board
                seated = summary.playId?.takeIf { engine == null && summary.lifecycle == GameLifecycle.ACTIVE }
                    ?.let { engineGames.moves(sql, UUID.fromString(it)) }
                seated?.let { summary.copy(attentionHolder = it.moves.orEmpty().entries.firstOrNull { (_, move) -> move }?.key) } ?: summary
            }
            val play = if (summary.lifecycle == GameLifecycle.ACTIVE) PlayStore.read(sql, game.id) else null
            val preparation = if (summary.lifecycle == GameLifecycle.LOBBY) PreparationStore.read(sql, summary) else null
            update = GameRevision(game.id.toString(), before.toString(), revision.toString(), command.requestId,
                inbox.accountId.toString(), command.scope, summary, preparation,
                if (command.action !is GameAction.SendChat && command.action !is GameAction.SetAssumeReveals && engine == null) play else null,
                insertedChat, engineEvent = engine?.events?.firstOrNull(), engine = engine?.update ?: seated)
            encodedUpdate = GameWire.encode(update)
            sql.insertInto(GAME_REVISION).set(GAME_REVISION.GAME_ID, game.id).set(GAME_REVISION.REVISION, revision)
                .set(GAME_REVISION.PAYLOAD, encodedUpdate).execute()
            val opponent = if (inbox.accountId == game.inviterId) game.recipientId else game.inviterId
            // Whether a notice tells the other player it is their move: on engine state only when the game waits for them
            // (I-D57: never while this player still plays on assumptions about them)
            val opponentMoves = (if (seated != null) summary.playId?.let { engineGames.waits(sql, UUID.fromString(it)) } else null)
                ?.get(opponent.toString()) ?: (summary.attentionHolder == opponent.toString())
            // LOB-277: a message notifies in its own chat notice; LOB-184: the game's own notices tell " · new message" from now
            // on (the game's notice itself isn't sent again for it)
            insertedChat?.let { message ->
                org.asyncttwiz.server.activity.ActivityService.messageArrived(sql, opponent, game.id, uuid(message.id),
                    inbox.accountId, yourMove = opponentMoves)
            }
            // The other player's earlier Ready is otherwise never answered when this Ready starts the game.
            if (play != null && play.startRequestId == command.requestId) {
                org.asyncttwiz.server.activity.ActivityService.resetReminders(sql, game.id)
                org.asyncttwiz.server.activity.ActivityService.record(sql, opponent, ActivityKind.GAME,
                    game.id, uuid(play.id), inbox.accountId, yourMove = opponentMoves)
                // LOB-290: this player's own notice that the other player waited for them in the lobby is answered
                org.asyncttwiz.server.activity.ActivityService.lobbyWaitEnded(sql, inbox.accountId, game.id, "their Ready started the game")
            }
            if (preparation != null) lobbyWait(sql, game.id, inbox.accountId, opponent, command, summary, preparation)
            // switchreview #3 (LOB-075, LOB-076), I-D57: a player the game waited for until now is no longer listed or
            // reminded: when their own move ended it (a confirmation, playback past their stop, an undo request, an action)
            // their stretch is answered (a wait of the other player's recorded below arms their reminder again, from its own
            // time); when the other player went on instead (assuming after all, cancelling a request) their notice is
            // withdrawn: nothing waits for them
            if (engine != null && !engine.ended) for (player in engine.endedWaits) {
                val other = if (player == game.inviterId.toString()) game.recipientId else game.inviterId
                if (player == inbox.accountId.toString()) org.asyncttwiz.server.activity.ActivityService.moveEnded(sql,
                    UUID.fromString(player), game.id, other, engine.waits[other.toString()] == true, updatedAt)
                else org.asyncttwiz.server.activity.ActivityService.waitWithdrawn(sql, UUID.fromString(player), game.id)
            }
            // I-D56 §7, I-D57: a player hears of an engine play only when the game newly waits for them ("your move", timed
            // from their next stop's event), never while the other player plays on assumptions, never of the line beyond
            // their next stop; LOB-111: the game's end once its result is final
            if (engine != null) {
                val waited = engine.waits[opponent.toString()] == true
                if (engine.ended) org.asyncttwiz.server.activity.ActivityService.record(sql, opponent, ActivityKind.GAME,
                    game.id, uuid(command.requestId), inbox.accountId)
                // I-D56 §8 (LOB-116): the assumer hears that the other player answered differently, once per branch
                else if (engine.branched) org.asyncttwiz.server.activity.ActivityService.record(sql, opponent, ActivityKind.GAME,
                    game.id, uuid(command.requestId), inbox.accountId, yourMove = waited, move = waited, branched = true)
                // HIS-297: the answer is undone before the assumer heard of it, and their actions stand again as they were: nothing to tell
                else if (engine.stands && org.asyncttwiz.server.activity.ActivityService.branchWithdrawn(sql, opponent, game.id, waited)) {}
                else if (opponent.toString() in engine.newWaits) org.asyncttwiz.server.activity.ActivityService.record(sql, opponent,
                    ActivityKind.GAME, game.id, uuid(command.requestId), inbox.accountId,
                    time = engine.stopTimes[opponent.toString()] ?: java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC), yourMove = true, move = true,
                    opponentReady = opponent.toString() in engine.ready)
            }
        }
        val created = when {
            revision == null -> emptyList()
            engineAccepted?.ended == true -> listOf(update!!.summary.preparationRound)
            command.action is GameAction.SendChat -> listOf(command.requestId)
            update!!.play?.startRequestId == command.requestId -> listOf(update.play!!.id, update.play!!.root.id)
            command.action == GameAction.Reinvite -> listOf(update.summary.invitationId)
            command.action is GameAction.SelectDeck -> update.preparation!!.players.single {
                it.accountId == inbox.accountId.toString() }.deck!!.let { listOf(it.id) }
            else -> emptyList()
        }
        if (revision != null) committedEngine = engineAccepted
        val result = GameResult(command.requestId, command.scope, if (rejection == null) "accepted" else "rejected",
            rejection, inbox.ingressOrdinal.toString(), revision?.toString(), created, detail = engineDetail.takeIf { rejection != null })
        val encoded = json.encodeToString(result)
        sql.update(GAME_INBOX).set(GAME_INBOX.RESULT, encoded).set(GAME_INBOX.ANSWERED_AT, answeredNow())
            .where(GAME_INBOX.REQUEST_ID.eq(inbox.requestId)).execute()
        sql.insertInto(GAME_OUTBOX).set(GAME_OUTBOX.GAME_ID, game.id).set(GAME_OUTBOX.ACCOUNT_ID, inbox.accountId)
            .set(GAME_OUTBOX.REQUEST_ID, inbox.requestId).set(GAME_OUTBOX.RESULT, GameWire.encode(result))
            .set(GAME_OUTBOX.REVISION, encodedUpdate).execute()
        true
        } catch (failure: org.asyncttwiz.server.database.OwnershipFailure) {
            throw failure
        } catch (failure: org.jooq.exception.DataAccessException) {
            // Storage failures remain retryable at the fenced transaction/recovery boundary.
            throw failure
        } catch (failure: Throwable) {
            // A poison request must not terminate a scheduled worker or retain tentative writes.
            context.connection { it.rollback(requestSavepoint) }
            committedEngine = null
            reject(context, game.id, inbox, GameResult(command.requestId, command.scope, "rejected",
                (failure as? GameProtocolFailure)?.code ?: "internalError", inbox.ingressOrdinal.toString()))
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).error(
                "Gameplay request rejected game={} request={} failureType={}", game.id, command.requestId, failure.javaClass.simpleName)
            true
        } finally {
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info(
                "Gameplay command game={} action={} processingMs={}", command.scope.gameId,
                command.action.latencyType(), (System.nanoTime() - processingStarted) / 1_000_000.0)
        }
    }
        committedEngine?.let(engineGames::committed)
        return executed
    }

    /** What an admin's rewind came to ([adminRewind]): [refused], why nothing was done, or null; [report], what it did, would do or lists; and for one
     * that was made, its [game] and stored [revision] for the open tables. */
    class AdminAnswer(val refused: String?, val report: List<String> = emptyList(), val game: String? = null, val revision: String? = null)

    /**
     * SYS-215 (owner, 2026-12-25): the server's admin takes the running match [play] back to just after its event [target] because of [reason]
     * ([EngineGames.adminRewind]), as one change of the game: its revision, the "Your move" notices of whoever the game newly waits for (both players
     * may be) and those that no longer hold. With [dryRun] all of it is worked out the same way and then dropped; without a [target] it only lists
     * the match's last events. A match that ended is never reopened. Logged in full, a refusal too.
     */
    fun adminRewind(play: String, target: String?, reason: String, dryRun: Boolean, forceFinished: Boolean): AdminAnswer {
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        val asked = "Admin rewind${if (dryRun) " (dry run)" else ""} of play $play to ${target ?: "(the last events listed)"}" +
            "${if (forceFinished) ", --force-finished" else ""}, reason \"$reason\""
        log.info("{}: asked by the host's command", asked)
        var made: EngineGames.Outcome? = null
        val answer = runtime.transaction { connection ->
            val sql = DSL.using(connection, SQLDialect.POSTGRES)
            try { adminRewind(sql, play, target, reason, dryRun, forceFinished) { made = it } }
            catch (refusal: org.asyncttwiz.protocol.game.Refusal) { connection.rollback(); AdminAnswer(refusal.reason) }
                .also { if (dryRun) connection.rollback() }
        }
        if (answer.refused != null) log.info("{}: refused: {}", asked, answer.refused)
        else {
            if (!dryRun) made?.let(engineGames::committed)
            // The list of a dry run without a point changes nothing and is only for the admin's screen
            if (target != null) answer.report.forEach { log.info("{}: {}", asked, it) }
            log.info("{}: {}", asked, if (dryRun) "nothing changed" else "done")
        }
        return answer
    }

    private fun adminRewind(sql: DSLContext, play: String, target: String?, reason: String, dryRun: Boolean, forceFinished: Boolean,
        made: (EngineGames.Outcome) -> Unit): AdminAnswer {
        fun refuse(why: String): Nothing = throw org.asyncttwiz.protocol.game.Refusal(why)
        if (!DeckValidation.uuid(play)) refuse("$play is no play id")
        if (reason.isBlank()) refuse("a rewind needs a reason")
        if (target == null && !dryRun) refuse("a rewind needs an event to go back to")
        val playId = UUID.fromString(play)
        val gameId = sql.select(GAME_PLAY.GAME_ID).from(GAME_PLAY).where(GAME_PLAY.ID.eq(playId)).fetchOne(GAME_PLAY.GAME_ID) ?: refuse("there is no play $play")
        val game = sql.selectFrom(GAME).where(GAME.ID.eq(gameId)).forUpdate().fetchOne() ?: refuse("there is no game of play $play")
        if (game.lifecycle != "ACTIVE" || game.currentPlay != playId) refuse("the match has ended: its result is recorded and the game went on, so it is never reopened")
        if (target == null) return AdminAnswer(null, engineGames.lastEvents(sql, playId, ADMIN_LISTED))
        val now = java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)
        val rewound = engineGames.adminRewind(sql, playId, target, reason,
            { player -> OpponentPresences.read(sql, game.id, player, now).state == PresenceState.ONLINE }, game.reshuffleOnUndo != false, forceFinished)
        val engine = rewound.outcome
        val before = game.revision!!
        val revision = Math.addExact(before, 1)
        val updatedAt = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
        sql.update(GAME).set(GAME.REVISION, revision).set(GAME.UPDATED_AT, updatedAt)
            .set(GAME.ACTIVITY_AT, now.truncatedTo(java.time.temporal.ChronoUnit.MICROS)).where(GAME.ID.eq(game.id)).execute()
        game.revision = revision; game.updatedAt = updatedAt
        val request = UUID.randomUUID()
        val encoded = GameWire.encode(GameRevision(game.id.toString(), before.toString(), revision.toString(), request.toString(),
            org.asyncttwiz.protocol.game.TableChange.AdminRewind.AUTHOR, GameScope(game.id.toString()), lobby.summary(sql, game, engine.attention),
            engineEvent = engine.events.first(), engine = engine.update))
        sql.insertInto(GAME_REVISION).set(GAME_REVISION.GAME_ID, game.id).set(GAME_REVISION.REVISION, revision).set(GAME_REVISION.PAYLOAD, encoded).execute()
        val players = listOfNotNull(game.inviterId, game.recipientId)
        for (player in players) {
            val id = player.toString()
            if (id in engine.endedWaits) org.asyncttwiz.server.activity.ActivityService.waitWithdrawn(sql, player, game.id)
            // The notice names the opponent, as every "Your move" does: the admin is nobody to play against
            if (id in engine.newWaits) org.asyncttwiz.server.activity.ActivityService.record(sql, player, ActivityKind.GAME, game.id, request,
                players.first { it != player }, time = engine.stopTimes[id] ?: updatedAt, yourMove = true, move = true)
        }
        made(engine)
        return AdminAnswer(null, rewound.report, game.id.toString(), encoded)
    }

    /** When a request is answered, on the cleanup's clock (LOB-261: answered requests go [org.asyncttwiz.server.history.GameCleanup.REQUESTS] after it). */
    private fun answeredNow() = java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)

    /** The request's final outcome without any game change: original result plus the sender's outbox notice. */
    private fun reject(sql: DSLContext, game: UUID, inbox: org.asyncttwiz.server.generated.tables.records.GameInboxRecord,
        result: GameResult): Boolean {
        sql.update(GAME_INBOX).set(GAME_INBOX.RESULT, json.encodeToString(result)).set(GAME_INBOX.ANSWERED_AT, answeredNow())
            .where(GAME_INBOX.REQUEST_ID.eq(inbox.requestId)).execute()
        sql.insertInto(GAME_OUTBOX).set(GAME_OUTBOX.GAME_ID, game).set(GAME_OUTBOX.ACCOUNT_ID, inbox.accountId)
            .set(GAME_OUTBOX.REQUEST_ID, inbox.requestId).set(GAME_OUTBOX.RESULT, GameWire.encode(result)).execute()
        return true
    }

    /**
     * I-D54 phase 3, I-D56 step A: a play whose state is the engine's ([GameAction.Submit], local-head reports, rewinds and
     * undo requests, private settings): the reason it is refused, or what it did. A result that became final ends the
     * play as an accepted result does (I-D56 §11: concession at once, else confirmed once both players saw it).
     */
    private fun applyEngine(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand,
        refusedFor: (String) -> Unit = {}): Pair<String?, EngineGames.Outcome?> {
        if (game.lifecycle != "ACTIVE") return "lifecycleEnded" to null
        val play = game.currentPlay ?: return "lifecycleEnded" to null
        val now = java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)
        val live = { player: UUID -> OpponentPresences.read(sql, game.id, player, now).state == PresenceState.ONLINE }
        val outcome = try {
            when (val action = command.action) {
                is GameAction.Submit -> engineGames.submit(sql, play, account, action.submission, live,
                    // LOB-135: the information rule's check honours the game's assume reveal settings; HIS-042: a new line its reshuffle switches
                    lobby.assumeReveals(game))
                is GameAction.EngineSeen -> engineGames.seen(sql, play, account, action.eventId, live, from = action.from)
                is GameAction.EngineStepBack -> engineGames.stepBack(sql, play, account, action.eventId, live)
                // N15, LOB-135: the game's setting decides whether the other player's passes count for a free undo
                is GameAction.EngineRewind -> engineGames.rewind(sql, play, account, action.target, live, passes = game.undoPastPasses == true,
                    // HIS-042 (owner 2026-11-26): the undo's new line reshuffles the libraries unless the game's switch is off
                    reshuffle = game.reshuffleOnUndo != false)
                is GameAction.EngineRequestRewind -> engineGames.requestRewind(sql, play, account, action.target, action.message, live,
                    reshuffleOnBranch = game.reshuffleOnBranch != false)
                is GameAction.EngineAnswerRewind -> engineGames.answerRewind(sql, play, account, action.accept, live, reshuffle = game.reshuffleOnUndo != false)
                GameAction.EngineCancelRewind -> engineGames.cancelRewind(sql, play, account, live)
                is GameAction.EngineSettings -> engineGames.settings(sql, play, account, action.settings, live)
                else -> error("Not an engine action")
            } ?: return "notEngineState" to null
        } catch (refusal: org.asyncttwiz.protocol.game.Refusal) {
            val code = if (refusal.reason in ENGINE_REASONS) refusal.reason else "refusedByEngine"
            // Problem report JVPJ8Y: the reason in the server's log (and, for "refusedByEngine", in the sender's), with what the
            // submission held: its acts (the inputs, assumed or not) on the event it was made on
            val detail = refusal.reason.take(MAX_REFUSAL_DETAIL)
            if (code == "refusedByEngine") refusedFor(detail)
            // A seen report with nothing new is routine (a device reports its local head throttled): not logged
            if (command.action !is GameAction.EngineSeen || code != "noChange") org.slf4j.LoggerFactory.getLogger(GameService::class.java).info(
                "Engine action refused game={} account={} action={} code={} reason={}{}", game.id, account,
                command.action.latencyType(), code, detail, (command.action as? GameAction.Submit)?.submission?.let(::described).orEmpty())
            return code to null
        }
        if (outcome.ended) {
            val summary = lobby.summary(sql, game.id)
            // Game history §1.1: the finished match's record, from the decks it was played with (before the lobby's return)
            org.asyncttwiz.server.history.MatchRecords.finished(sql, summary, play, outcome.facts!!, now)
            PlayStore.endEngine(sql, summary, command.requestId, outcome.result) { lobby.summary(sql, it) }
            // TRN-065 (owner 2026-11-09): after a concession or an accepted suggestion the other player sees the result until
            // their OK, and both stay at the table until it comes (the lobby takes nothing meanwhile, [lobbyWaitsForResult]);
            // the player whose own action ended it has given theirs. A result the rules gave ended on both OKs: nobody owes one
            val facts = outcome.facts
            val endedByAction = facts.ending is org.asyncttwiz.protocol.MatchEnding.Conceded || facts.ending is org.asyncttwiz.protocol.MatchEnding.Agreed
            val notice = org.asyncttwiz.protocol.ResultNotice(
                facts.results.entries.firstOrNull { it.value == org.asyncttwiz.protocol.SuggestedResult.WIN }?.key, facts.ending,
                facts.causes, listOf(game.inviterId, game.recipientId).filter { it != account }.map(UUID::toString))
                .takeIf { endedByAction }
            game.resultNotice = notice?.let { json.encodeToString(it) }
            sql.update(GAME).set(GAME.RESULT_NOTICE, game.resultNotice).where(GAME.ID.eq(game.id)).execute()
        }
        return null to outcome
    }

    /** A refused submission as the server's log tells it (problem report JVPJ8Y): its event, the event it was made on, and
     * its acts (each input, marked when assumed; a new line's start) and table changes, cut short when long. */
    private fun described(submission: org.asyncttwiz.protocol.game.Submission): String =
        (" submission=${submission.id} on=${submission.parentId} acts=" + submission.acts.joinToString(prefix = "[", postfix = "]") { act ->
            when (act) {
                is org.asyncttwiz.protocol.game.Act.Perform -> (if (act.assumed) "assumed " else "") + act.input
                is org.asyncttwiz.protocol.game.Act.NewLine -> "new line ${act.number}"
            }
        } + if (submission.table.isEmpty()) "" else " table=${submission.table.map { it::class.simpleName }}").take(MAX_REFUSAL_DETAIL * 4)

    /** Whether [action] is a change by a player that counts as the game's activity (game history §4.4): anything but a
     * device reporting what its player has seen (or that they went back in it, [GameAction.EngineStepBack]), or a player's
     * private play settings. */
    private fun activity(action: GameAction): Boolean = action !is GameAction.EngineSeen && action !is GameAction.EngineSettings &&
        action !is GameAction.EngineStepBack

    /** LOB-135: the game's assume reveal settings, changed by its host (the inviter) only, in the lobby or in play; game
     * state outside undo and history, which the information rule's check reads ([applyEngine]). HIS-042 (owner 2026-11-26):
     * its reshuffle switches change only in the lobby ("lifecycleEnded" while a match is on). */
    private fun applyAssumeReveals(sql: DSLContext, game: GameRecord, account: UUID, action: GameAction.SetAssumeReveals): String? {
        if (account != game.inviterId) return "notHost"
        val reveals = action.reveals
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        val reshufflesChanged = !reveals.sameReshuffles(lobby.assumeReveals(game))
        if (game.lifecycle != "LOBBY" && reshufflesChanged) {
            log.info("Game {} settings by {} refused: the reshuffle switches change only in the lobby (now {}; asked on undo {}, on branch {})",
                game.id, account, game.lifecycle, reveals.reshuffleOnUndo, reveals.reshuffleOnBranch)
            return "lifecycleEnded"
        }
        // LOB-282 (owner 2026-11-27): a reshuffle switch changed in the lobby clears both players' Ready, as the Decks settings do
        if (reshufflesChanged) {
            PreparationStore.settingsChanged(sql, game.id, emptyList())
            log.info("Game {} reshuffle switches changed by {}: Ready cleared for both players", game.id, account)
        }
        sql.update(GAME).set(GAME.ASSUME_LIBRARY_REVEALS, reveals.library).set(GAME.ASSUME_HAND_REVEALS, reveals.hands)
            .set(GAME.UNDO_PAST_PASSES, reveals.undoPastPasses)
            .set(GAME.RESHUFFLE_ON_UNDO, reveals.reshuffleOnUndo).set(GAME.RESHUFFLE_ON_BRANCH, reveals.reshuffleOnBranch)
            .where(GAME.ID.eq(game.id)).execute()
        game.assumeLibraryReveals = reveals.library; game.assumeHandReveals = reveals.hands
        game.undoPastPasses = reveals.undoPastPasses
        game.reshuffleOnUndo = reveals.reshuffleOnUndo; game.reshuffleOnBranch = reveals.reshuffleOnBranch
        log.info("Game {} settings by {}: library {}, hands {}, undo past passes needs a request {}, reshuffle on undo {}, on branch {}",
            game.id, account, reveals.library, reveals.hands, reveals.undoPastPasses, reveals.reshuffleOnUndo, reveals.reshuffleOnBranch)
        return null
    }

    /**
     * LOB-290 (owner, 2026-12-22): in the lobby, [actor]'s Ready while [opponent], who has joined the game, isn't Ready
     * notifies [opponent] that [actor] waits for them there (a "your move" notice, reminded as a move is: LOB-075, LOB-076);
     * once [actor] is no longer Ready (withdrawn, cleared by a change) that notice and its reminder are withdrawn. The Ready
     * that starts the game notifies as LOB-077.
     */
    private fun lobbyWait(sql: DSLContext, game: UUID, actor: UUID, opponent: UUID, command: GameCommand, summary: GameSummary,
        preparation: org.asyncttwiz.protocol.LobbyPreparation) {
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        val mine = preparation.players.singleOrNull { it.accountId == actor.toString() }?.ready == true
        val theirs = preparation.players.singleOrNull { it.accountId == opponent.toString() }?.ready == true
        if (command.action.readies && mine && !theirs) {
            if (summary.invitationState != InvitationState.ACCEPTED) {
                log.info("Lobby wait game={} account={}: Ready, but {} hasn't joined the game (invitation {}): no notice",
                    game, actor, opponent, summary.invitationState)
                return
            }
            // LOB-075, LOB-076 (owner, 2026-12-23): reminded as a move is
            org.asyncttwiz.server.activity.ActivityService.lobbyWaitStarted(sql, opponent, game, uuid(command.requestId), actor)
            log.info("Lobby wait game={} account={}: Ready while {} isn't: {} notified that they are waited for, reminded in {} s", game,
                actor, opponent, opponent, org.asyncttwiz.server.activity.ActivityService.REMINDER_SECONDS)
        } else if (!mine) org.asyncttwiz.server.activity.ActivityService.lobbyWaitEnded(sql, opponent, game,
            "$actor no longer Ready after ${command.action.latencyType()}")
    }

    /** TRN-065: the actor tapped OK on the last match's result: they no longer see it, and once neither does both players go
     * to the lobby and the next game may start ([StartRules.canStart]). Tapping it again (another device) changes nothing. */
    private fun applyAcknowledgement(sql: DSLContext, game: GameRecord, account: UUID): String? {
        if (game.lifecycle != "LOBBY") return "inapplicable"
        val notice = game.resultNotice?.let { json.decodeFromString<org.asyncttwiz.protocol.ResultNotice>(it) } ?: return null.also {
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Result OK again game={} account={}: nobody owes one", game.id, account)
        }
        val unseen = notice.unseen - account.toString()
        val stored = if (unseen.isEmpty()) null else json.encodeToString(notice.copy(unseen = unseen))
        sql.update(GAME).set(GAME.RESULT_NOTICE, stored).where(GAME.ID.eq(game.id)).execute()
        game.resultNotice = stored
        org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Result OK game={} account={} owed={} stillOwed={}{}",
            game.id, account, account.toString() in notice.unseen, unseen.size, if (unseen.isEmpty()) ": both to the lobby" else "")
        val ending = notice.ending
        if (unseen.isEmpty() && account.toString() in notice.unseen && ending is org.asyncttwiz.protocol.MatchEnding.Conceded &&
            ending.by != account.toString()) concessionAccepted(sql, game, account, UUID.fromString(ending.by))
        return null
    }

    /**
     * LOB-289 (owner, 2026-12-22): [account]'s OK on [conceder]'s concession made the result final, and both are in the lobby:
     * [conceder], who waited at the table for it (TRN-064), hears that it was accepted. The notice names the request that
     * ended the play, so it reads the result as the game-over notice does (LOB-111).
     */
    private fun concessionAccepted(sql: DSLContext, game: GameRecord, account: UUID, conceder: UUID) {
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        val gamePlay = org.asyncttwiz.server.generated.tables.GamePlay.GAME_PLAY
        val matchRecord = org.asyncttwiz.server.generated.tables.MatchRecord.MATCH_RECORD
        val ended = sql.select(gamePlay.ENDED_REQUEST_ID).from(gamePlay).join(matchRecord).on(matchRecord.PLAY_ID.eq(gamePlay.ID))
            .where(gamePlay.GAME_ID.eq(game.id)).and(gamePlay.ENDED_REQUEST_ID.isNotNull)
            .orderBy(matchRecord.ENDED_AT.desc()).limit(1).fetchOne(gamePlay.ENDED_REQUEST_ID)
        if (ended == null) {
            log.error("Concession accepted game={} by={} conceder={}: no ended play found, no notice", game.id, account, conceder)
            return
        }
        org.asyncttwiz.server.activity.ActivityService.record(sql, conceder, ActivityKind.GAME, game.id, ended, account)
        log.info("Concession accepted game={} by={}: conceder {} notified (the play ended by request {})", game.id, account, conceder, ended)
    }

    /** TRN-065, LOB-046 (owner 2026-11-09): while a player still has to tap OK on the last match's result nobody acts in the
     * game's lobby (decks, readiness, settings, cancelling it): both players are still at its table. */
    private fun lobbyWaitsForResult(game: GameRecord, action: GameAction): Boolean = game.lifecycle == "LOBBY" &&
        game.resultNotice != null && when (action) {
            is GameAction.SelectDeck, is GameAction.TransferPreparedCard, is GameAction.SetStarter,
            is GameAction.SetAlternateStarter, is GameAction.ShowDeck, is GameAction.SetAssumeReveals, is GameAction.SetDeckSettings,
            GameAction.Ready, is GameAction.ReadyCompanion, GameAction.WithdrawReady, GameAction.CancelSetup -> true
            else -> false
        }

    private fun applyDeletion(sql: DSLContext, game: GameRecord, command: GameCommand): String? {
        if (game.lifecycle != "ACTIVE") return "lifecycleEnded"
        if (command.scope.playId != game.currentPlay?.toString()) return "inapplicable"
        // Game history §1.3: the match in play leaves an Unfinished record
        org.asyncttwiz.server.history.MatchRecords.unfinished(sql, lobby.summary(sql, game.id),
            java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC))
        sql.update(GAME).set(GAME.LIFECYCLE, "DELETED").where(GAME.ID.eq(game.id)).execute()
        return null
    }

    private fun applyCancellation(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        val rejection = CancellationRules.rejection(lobby.summary(sql, game.id), account.toString(), command.scope)
        if (rejection != null) return rejection
        // Retain identity, attempts and original outcomes; lifecycle excludes every current listing/read.
        sql.update(GAME).set(GAME.LIFECYCLE, "CANCELLED").where(GAME.ID.eq(game.id)).execute()
        return null
    }

    private fun applySelection(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        val action = command.action as GameAction.SelectDeck
        val summary = lobby.summary(sql, game.id)
        // Refuse scope/access before looking at any account-private saved source.
        if (game.lifecycle != "LOBBY") return "lifecycleEnded"
        if (command.scope.preparationId != game.preparationRound.toString()) return "inapplicable"
        if (!canReadPreparation(summary, account.toString())) return "accessDenied"
        if (summary.podId != null) return "podDeckFixed"
        val settings = Lending.settings(game)
        // LOB-250: with Random nobody chooses: the server deals the decks as the game starts
        if (settings.dealt) return "decksDealt"
        val decks = DeckService(runtime)
        val own = decks.selectedSource(sql, account, action.deckId)
        // LOB-256: the other player borrows one of the creator's lent decks (only a lent one: anything else is "not found")
        val lender = game.inviterId.takeIf { own == null && account != it && settings.lending &&
            DeckValidation.uuid(action.deckId) && Lending.isLent(sql, game, UUID.fromString(action.deckId)) }
        val source = own ?: lender?.let { decks.lentSource(sql, it, action.deckId) }
        // LOB-249: with Only lent decks nothing else is used, the creator's other decks included
        if (own != null && settings.onlyLentDecks && (account != game.inviterId || !Lending.isLent(sql, game, UUID.fromString(action.deckId)))) {
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Deck choice refused game={} account={} deck={}: only lent decks are allowed",
                game.id, account, action.deckId)
            return "notLent"
        }
        // LOB-254: without Same deck allowed, both players never use the same deck
        if (source != null && !settings.sameDeck && PreparationStore.read(sql, summary).players
                .any { it.accountId != account.toString() && it.deck?.sourceId == action.deckId }) {
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Deck choice refused game={} account={} deck={}: the other player uses it",
                game.id, account, action.deckId)
            return "sameDeckTaken"
        }
        // I-D51/I-D52 (LOB-118, LOB-124): a deck Automatum can't play fully, by the card catalog's marks, can't start a game.
        source?.deck?.automatum?.takeUnless { it.supported }?.let { support ->
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Deck choice refused game={} account={} deck={}: Automatum can't play {} cards by the catalog's marks: {}",
                game.id, account, action.deckId, support.byHand.size, support.byHand.take(20))
            return "automatumUnsupported"
        }
        // The deck's cards built from the server's card catalog by their printings (owner 2026-11-10)
        val definitions = catalogDefinitions(source)
        val current = PreparationStore.read(sql, summary)
        val change = PreparationRules.select(summary, current, account.toString(),
            command.requestId, command.scope, action, source, definitions, lender?.toString())
        change.state?.let { state ->
            PreparationStore.saveSelection(sql, account, state)
            // The account default decides the deck's visibility whenever a different deck is chosen; re-selecting
            // the same deck keeps this game's own Show deck choice.
            val previous = current.players.single { it.accountId == account.toString() }.deck
            // LOB-256: a borrowed deck shows to both players, whatever the deck visibility says
            if (lender != null) DeckVisibilityStore.borrowed(sql, game.id, account)
            else if (previous?.sourceId != action.deckId || previous.lender != null) DeckVisibilityStore.apply(sql, summary, account, action.deckId)
            if (lender != null) org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Deck borrowed game={} account={} deck={} lender={}",
                game.id, account, action.deckId, lender)
        }
        return change.reason
    }

    /** The cards of [source] built from the server's card catalog by their printings (owner 2026-11-10). */
    private fun catalogDefinitions(source: SavedDeck?): List<SubmittedDefinition> =
        org.asyncttwiz.server.catalog.ServerCatalogs.current()?.let { catalog ->
            source?.entries.orEmpty().mapNotNull { it.printingId }.distinct().mapNotNull(catalog::card)
                .map { SubmittedDefinition(DeckJson.digest(it), it) }
        }.orEmpty()

    /**
     * LOB-247, LOB-257 (owner 2026-11-19): the game's deck settings, changed by its creator (the inviter) only, in the lobby. Both
     * players' Ready clears; a chosen deck the new settings don't allow (a borrowed deck no longer lent, any other deck with
     * Only lent decks, the second of two same decks without Same deck allowed, every deck as Random starts) is put back.
     * Turning lending on while the invitation waits tells the recipient again, now that decks are lent (LOB-252).
     */
    private fun applyDeckSettings(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        val settings = (command.action as GameAction.SetDeckSettings).settings
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        if (account != game.inviterId) return "notHost"
        if (game.lifecycle != "LOBBY") return "lifecycleEnded"
        if (command.scope.preparationId != game.preparationRound.toString()) return "inapplicable"
        if (game.podId != null) return "podDeckFixed"
        (settings.lend as? DeckLending.Categories)?.let { lend ->
            if (lend.ids.any { org.asyncttwiz.server.decks.DeckCategoryService.owned(sql, account, it) == null }) return "inapplicable" }
        val previous = Lending.settings(game)
        game.deckSettings = Lending.encode(settings)
        sql.update(GAME).set(GAME.DECK_SETTINGS, game.deckSettings).where(GAME.ID.eq(game.id)).execute()
        val summary = lobby.summary(sql, game.id)
        val preparation = PreparationStore.read(sql, summary)
        val lent = Lending.lentIds(sql, game.inviterId, settings)
        val kept = preparation.players.associate { player -> player.accountId to player.deck?.takeIf { deck ->
            Lending.allowed(sql, game, settings, UUID.fromString(player.accountId), deck, lent) && (!settings.dealt || previous.dealt) } }
        val sameDeck = !settings.sameDeck && kept.values.filterNotNull().let { decks -> decks.size == 2 && decks[0].sourceId == decks[1].sourceId }
        val cleared = preparation.players.filter { it.deck != null && (kept[it.accountId] == null ||
            (sameDeck && it.accountId == game.recipientId.toString())) }.map { UUID.fromString(it.accountId) }
        PreparationStore.settingsChanged(sql, game.id, cleared)
        log.info("Deck settings game={} from {} to {}: Ready cleared, decks put back for {}", game.id, previous, settings, cleared)
        val invitation = sql.selectFrom(INVITATION).where(INVITATION.ID.eq(game.currentInvitation)).fetchOne()
        if (!previous.lending && settings.lending && invitation?.state == "PENDING")
            org.asyncttwiz.server.activity.ActivityService.record(sql, game.recipientId, ActivityKind.INVITATION, game.id,
                invitation.id, account)
        return null
    }

    private fun applyTransfer(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        val summary = lobby.summary(sql, game.id)
        val change = PreparationRules.transfer(summary, PreparationStore.read(sql, summary), account.toString(),
            command.scope, command.action as GameAction.TransferPreparedCard)
        change.state?.let { PreparationStore.saveSelection(sql, account, it) }
        return change.reason
    }

    private fun applyInvitation(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        if (game.lifecycle != "LOBBY") return "lifecycleEnded"
        if (command.scope.preparationId != game.preparationRound.toString() || command.scope.invitationId != game.currentInvitation.toString())
            return "inapplicable"
        val invitation = sql.selectFrom(INVITATION).where(INVITATION.ID.eq(game.currentInvitation)).fetchSingle()
        when (command.action) {
            GameAction.AcceptInvitation, GameAction.DeclineInvitation -> {
                if (account != game.recipientId) return "accessDenied"
                // A held pod challenge is visible and declinable, but accepting waits for the recipient's deck.
                if (command.action == GameAction.AcceptInvitation && game.podInvitationHeld == true) return "inapplicable"
                if (invitation.state != "PENDING") return "inapplicable"
                if (command.action == GameAction.AcceptInvitation)
                    PodService(runtime).acceptChallenge(sql, lobby.summary(sql, game.id), command.requestId)
                sql.update(INVITATION).set(INVITATION.STATE,
                    if (command.action == GameAction.AcceptInvitation) "ACCEPTED" else "DECLINED")
                    .where(INVITATION.ID.eq(invitation.id)).execute()
            }
            GameAction.Reinvite -> {
                if (account != game.inviterId) return "accessDenied"
                if (invitation.state != "DECLINED") return "inapplicable"
                val next = UUID.randomUUID()
                sql.insertInto(INVITATION).set(INVITATION.ID, next).set(INVITATION.GAME_ID, game.id).execute()
                sql.update(GAME).set(GAME.CURRENT_INVITATION, next).where(GAME.ID.eq(game.id)).execute()
                // DRF-137: also a still-held challenge notifies at once
                org.asyncttwiz.server.activity.ActivityService.record(sql, game.recipientId, ActivityKind.INVITATION, game.id, next, account)
            }
            else -> error("Preparation uses the shared preparation processor")
        }
        return null
    }

    private fun applyReadiness(sql: DSLContext, game: GameRecord, account: UUID, command: GameCommand): String? {
        val summary = lobby.summary(sql, game.id)
        val ruled = StartRules.change(summary, PreparationStore.read(sql, summary), account.toString(), command.scope, command.action)
        // Owner, 2026-12-29: the companion chosen with the Ready is one the main deck may have (CR 702.139a)
        (command.action as? GameAction.ReadyCompanion)?.let { ready ->
            val deck = ruled.state?.players?.single { it.accountId == account.toString() }?.deck
            val card = ruled.state?.definitions?.find { it.digest == ready.choice.definition }?.definition
            val met = deck == null || card == null || org.asyncttwiz.protocol.game.CompanionChoices.met(ruled.state!!, deck, listOf(card)).single()
            org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Ready with companion game={} account={} card={}: {}", game.id, account,
                card?.name ?: ready.choice.definition ?: "none", ruled.reason ?: if (met) "taken" else "refused, the main deck doesn't meet its condition")
            if (!met) return "companionConditionFails"
        }
        // LOB-250: with Random a Ready waits for decks to deal, and the Ready that starts the game deals them
        val dealing = ruled.state?.takeIf { command.action.readies && summary.deckSettings.dealt }
        val deal = dealing?.let { deal(sql, game, summary, it, command.requestId, apply = StartRules.canStart(summary, it)) }
        if (deal?.reason != null) return deal.reason
        val changed = deal?.state?.let { ruled.copy(state = it) } ?: ruled
        // CR 309.2, LOB-117: the Ready of a deck that ventures or takes the initiative brings the dungeons of the server's
        // catalog outside the game; it needs the ones its cards ask for (a deck dealt now, its player's Ready's)
        var change = changed
        if (command.action.readies) for (player in (listOf(account.toString()) + deal?.players.orEmpty()).distinct()) {
            val state = change.state ?: break
            if (state.players.single { it.accountId == player }.deck == null) continue
            val outside = state.takeIf { EngineDecks.ventures(it, player) }
                ?.let { org.asyncttwiz.server.catalog.ServerCatalogs.current()?.dungeons }.orEmpty()
            if (!EngineDecks.outsideProvided(state, player, outside)) {
                org.slf4j.LoggerFactory.getLogger(GameService::class.java).info("Ready refused game={} account={}: {}'s deck ventures and the catalog's dungeons {} don't provide what it needs",
                    game.id, account, player, outside.map { it.definition.name })
                return "automatumUnsupported"
            }
            change = change.copy(state = StartRules.withOutside(state, player, outside))
        }
        // TRN-065: a player gets Ready only after tapping OK on the last match's result
        if (command.action.readies && summary.resultNotice?.unseen?.contains(account.toString()) == true) return "resultNotSeen"
        if (change.state?.let { preparation -> StartRules.canStart(summary, preparation) &&
            preparation.players.any { !DeckValidation.quantities(it.deck!!.entries.map { entry -> entry.quantity }) } } == true)
            return "invalidDeck"
        // I-D51/I-D52 (LOB-118, LOB-124): a player is Ready, and a game starts, only with decks Automatum can play fully: the
        // cards each player prepared, by the card catalog's marks (also in a lobby kept from before the block); a pod
        // game's decks come from the pod's source
        if (change.state?.let { preparation -> (command.action.readies || StartRules.canStart(summary, preparation)) &&
            unsupported(sql, summary, preparation, account.toString().takeUnless { StartRules.canStart(summary, preparation) }) } == true)
            return "automatumUnsupported"
        // I-D54: the play's state is the engine's, its decks parsed on the server. Switchreview #9 (I-D51/I-D52): the
        // server's own parse decides too, whatever the marks say (a pod's source kept from before): a card it can't read
        // never starts a game as a dead card
        val seats = change.state?.takeIf { StartRules.canStart(summary, it) }?.let {
            engineSeats?.invoke(game.id) ?: EngineDecks.seats(it) ?: return "automatumUnsupported"
        }
        change.state?.let { preparation ->
            PreparationStore.saveReadiness(sql, account, preparation)
            // The prepared deck with its outside cards, and their definitions
            if (command.action.readies && preparation.players.single { it.accountId == account.toString() }.deck != null)
                PreparationStore.saveSelection(sql, account, preparation)
            // LOB-250: each deck dealt now is its player's chosen deck: a borrowed one shows, the creator's own by their default
            for (player in deal?.players.orEmpty()) {
                val id = UUID.fromString(player)
                PreparationStore.saveSelection(sql, id, preparation)
                val deck = preparation.players.single { it.accountId == player }.deck!!
                if (deck.lender != null) DeckVisibilityStore.borrowed(sql, game.id, id)
                else DeckVisibilityStore.apply(sql, summary, id, deck.sourceId)
            }
            if (command.action is GameAction.ShowDeck) DeckVisibilityStore.chosen(sql, game.id, account)
            if (seats != null) {
                val play = PlayStore.start(sql, summary, preparation, command.requestId)
                // Its first event starts the game. Not kept warm here: the transaction hasn't committed yet
                run {
                    val now = java.time.OffsetDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC)
                    // TRN-170: a pod game's decks are limited decks (draft, sealed, a cube)
                    engineGames.start(sql, UUID.fromString(play.id), seats, arcanum.engine.state.PlayerId(play.starter.accountId), account,
                        limited = summary.podId != null, companions = EngineDecks.companions(preparation, deal?.players.orEmpty())) { player ->
                        OpponentPresences.read(sql, game.id, player, now).state == PresenceState.ONLINE }
                }
            }
        }
        return change.reason
    }

    /** A random deal (LOB-250): [state] with the dealt decks, the [players] dealt one, or why there is nothing to deal. */
    private class Deal(val state: LobbyPreparation?, val players: List<String>, val reason: String?)

    /**
     * LOB-250: deals each player of [preparation] without a deck one of the creator's lent decks Automatum can play fully
     * (LOB-260: LOB-115's warning keeps a deck out), different decks unless Same deck allowed, at random; with [apply] false it only
     * checks there are enough ("noDecksToDeal" when not), as a Ready that doesn't start the game yet does.
     */
    private fun deal(sql: DSLContext, game: GameRecord, summary: GameSummary, preparation: LobbyPreparation, requestId: String,
        apply: Boolean): Deal {
        val settings = summary.deckSettings
        val lender = game.inviterId
        val decks = DeckService(runtime)
        val sources = Lending.lentIds(sql, lender, settings).sorted().mapNotNull { decks.lentSource(sql, lender, it.toString()) }
            .filter { it.deck.automatum?.supported != false }
        val needing = preparation.players.filter { it.deck == null }.map { it.accountId }
        val kept = preparation.players.mapNotNull { it.deck?.sourceId }.toSet()
        val pool = if (settings.sameDeck) sources else sources.filter { it.deck.id !in kept }
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        if (needing.isNotEmpty() && (pool.isEmpty() || (!settings.sameDeck && pool.size < needing.size))) {
            log.info("Ready refused game={}: {} playable lent decks of {} lent to deal {} players (same deck {})", game.id, pool.size,
                Lending.lentIds(sql, lender, settings).size, needing.size, settings.sameDeck)
            return Deal(null, emptyList(), "noDecksToDeal")
        }
        if (!apply || needing.isEmpty()) return Deal(preparation, emptyList(), null)
        val picks = if (settings.sameDeck) needing.map { pool[dealing.nextInt(pool.size)] } else pool.shuffled(dealing).take(needing.size)
        var state = preparation
        for ((player, source) in needing.zip(picks)) {
            val change = PreparationRules.select(summary, state, player, CommandIds.uuidV5(requestId, "deal/$player"),
                GameScope(summary.id, summary.preparationRound), GameAction.SelectDeck(source.deck.id, source.deck.revision), source,
                catalogDefinitions(source), lender.toString().takeIf { it != player })
            val next = change.state ?: return Deal(null, emptyList(), change.reason ?: "noDecksToDeal").also {
                log.warn("Deal refused game={} player={} deck={}: {}", game.id, player, source.deck.id, change.reason) }
            // Dealt into a Ready: the player stays Ready
            state = next.copy(players = next.players.map { if (it.accountId == player) it.copy(ready = true) else it })
        }
        Lending.logDeal(game.id, needing.zip(picks).associate { (player, source) -> player to "${source.deck.name} (${source.deck.id})" }, pool.size)
        return Deal(state, needing, null)
    }

    private val dealing = java.security.SecureRandom()

    /**
     * Whether a deck of [preparation] ([only]'s alone when given) holds cards Automatum can't play fully (I-D52, LOB-118): a
     * pod game's by its pod's source as kept with the pod; otherwise each prepared deck's cards, Side and Maybe included
     * (LOB-141), by the card catalog's marks (LOB-124), a card without a printing counting as one. Without a catalog
     * nothing is known, so it refuses.
     */
    private fun unsupported(sql: DSLContext, summary: GameSummary, preparation: LobbyPreparation, only: String? = null): Boolean {
        summary.podId?.let { return PodService(runtime).unsupported(sql, UUID.fromString(it)) }
        val log = org.slf4j.LoggerFactory.getLogger(GameService::class.java)
        val catalog = org.asyncttwiz.server.catalog.ServerCatalogs.current()
        val definitions = preparation.definitions.associateBy({ it.digest }) { it.definition }
        return preparation.players.filter { only == null || it.accountId == only }.any { player ->
            val deck = player.deck ?: return@any false
            if (catalog == null) {
                log.warn("Automatum support unknown game={} account={} deck={}: no card catalog, so the deck is refused", summary.id,
                    player.accountId, deck.sourceId)
                return@any true
            }
            val support = catalog.support(deck.entries.map { entry ->
                definitions[entry.definition].let { it?.printingId to (it?.name ?: entry.definition) } })
            log.info("Automatum support game={} account={} deck={} revision={}: {} of {} distinct cards unsupported by catalog {}{}",
                summary.id, player.accountId, deck.sourceId, deck.sourceRevision, support.byHand.size,
                deck.entries.map { it.definition }.distinct().size, catalog.version.checksum,
                if (support.supported) "" else ": " + support.byHand.take(20))
            !support.supported
        }
    }

    /** Recovery validates the newly implemented durable worker inputs, not forgotten client queues. */
    fun validatePending() = transaction { sql ->
        // A game or pending request the current code can't decode, or a game that fails its integrity check, is logged and
        // left to fail on its own; the service still starts (SYS-052). Only explicit maintenance repairs a damaged game.
        for (game in sql.selectFrom(GAME).where(GAME.LIFECYCLE.eq("ACTIVE")).orderBy(GAME.ID).forUpdate().fetch())
            StoredData.orSkip("game", game.id) { PlayStore.read(sql, game.id) }
        sql.select(GAME_INBOX.REQUEST_ID, GAME_INBOX.COMMAND).from(GAME_INBOX).where(GAME_INBOX.RESULT.isNull).fetchLazy().use { cursor ->
            for (row in cursor) StoredData.orSkip("game request", row.value1()) { GameWire.decodeClient(row.value2()!!) as GameCommand }
                ?.let { check(GameWire.valid(it)) }
        }
        sql.selectCount().from(GAME_OUTBOX).where(GAME_OUTBOX.PUBLISHED.eq(false)).fetchSingle()
        Unit
    }

    data class Publication(val id: Long, val gameId: String, val accountId: String, val revision: String?, val result: String)
    fun publications(): List<Publication> = transaction { sql ->
        sql.selectFrom(GAME_OUTBOX).where(GAME_OUTBOX.PUBLISHED.eq(false)).orderBy(GAME_OUTBOX.ID).limit(100).fetch().map {
            Publication(it.id!!, it.gameId.toString(), it.accountId.toString(), it.revision, it.result)
        }
    }
    fun published(id: Long) = transaction { sql -> sql.update(GAME_OUTBOX).set(GAME_OUTBOX.PUBLISHED, true).where(GAME_OUTBOX.ID.eq(id)).execute(); Unit }
}
