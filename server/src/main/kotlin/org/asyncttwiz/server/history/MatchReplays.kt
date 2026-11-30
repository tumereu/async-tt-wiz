package org.asyncttwiz.server.history

import java.time.OffsetDateTime
import java.util.UUID
import org.asyncttwiz.protocol.EngineHistoryPage
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.GameWire
import org.asyncttwiz.protocol.MatchReplay
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.protocol.game.GameHistory
import org.asyncttwiz.server.StoredData
import org.asyncttwiz.server.generated.tables.EngineEvent.ENGINE_EVENT
import org.asyncttwiz.server.generated.tables.EnginePlay.ENGINE_PLAY
import org.asyncttwiz.server.generated.tables.GamePlay.GAME_PLAY
import org.asyncttwiz.server.generated.tables.MatchReplay.MATCH_REPLAY
import org.asyncttwiz.server.generated.tables.ReplayCheckpoint.REPLAY_CHECKPOINT
import org.asyncttwiz.server.generated.tables.ReplayEvent.REPLAY_EVENT
import org.jooq.DSLContext

/**
 * Replays of finished matches (owner, 2026-11-29, feature P): each match that ended has one, kept while it is among the last
 * [MatchReplay.KEPT] finished matches of either of its players; only those two may watch it. Written in the transaction that
 * makes the result final ([keep], from [MatchRecords.finished]) as a copy of the play's main line, its checkpoints, its card
 * definitions and the play as it started, so it outlives its game's deletion by hand or by the cleanup (LOB-133) as the
 * records do. Read the way a live game's history is (SYS-026: a state is a checkpoint and at most 63 events after it, never a
 * replay from the game's first event): [read] gives the engine state at the match's last event with the line's last events,
 * [page] a page of older events ending at an event.
 */
internal object MatchReplays {
    private val json = GameWire.json
    private const val EVERY = GameHistory.CHECKPOINT_EVERY
    private fun log(message: String) = println("${java.time.Instant.now()} Replays: $message")

    /**
     * Keeps the replay of the finished match [match] (played as [play], by [inviter] and [recipient], ended [at]), then drops
     * the replays that are among neither player's last [MatchReplay.KEPT]. Nothing when [play] has no engine history or its
     * replay is kept already.
     */
    fun keep(sql: DSLContext, match: UUID, play: UUID, inviter: UUID, recipient: UUID, at: OffsetDateTime) {
        val engine = sql.select(ENGINE_PLAY.ROOT_ID, ENGINE_PLAY.DEFINITIONS).from(ENGINE_PLAY).where(ENGINE_PLAY.PLAY_ID.eq(play)).fetchOne()
        val payload = sql.select(GAME_PLAY.PAYLOAD).from(GAME_PLAY).where(GAME_PLAY.ID.eq(play)).fetchOne(GAME_PLAY.PAYLOAD)
        if (engine == null || payload == null) { log("match $match (play $play): no engine history, no replay kept"); return }
        val root = engine.value1()!!
        // The main line's head: the event the server accepted last (EngineGames.head)
        val head = sql.select(ENGINE_EVENT.ID, ENGINE_EVENT.DEPTH).from(ENGINE_EVENT).where(ENGINE_EVENT.PLAY_ID.eq(play))
            .orderBy(ENGINE_EVENT.ORDINAL.desc()).limit(1).fetchOne()
        val written = sql.insertInto(MATCH_REPLAY).set(MATCH_REPLAY.MATCH_ID, match).set(MATCH_REPLAY.PLAY_ID, play)
            .set(MATCH_REPLAY.INVITER_ID, inviter).set(MATCH_REPLAY.RECIPIENT_ID, recipient).set(MATCH_REPLAY.ENDED_AT, at)
            .set(MATCH_REPLAY.ROOT_ID, root).set(MATCH_REPLAY.HEAD_ID, head?.value1() ?: root).set(MATCH_REPLAY.HEAD_DEPTH, head?.value2() ?: 0)
            .set(MATCH_REPLAY.DEFINITIONS, engine.value2()).set(MATCH_REPLAY.PLAY, payload)
            .onConflictDoNothing().execute()
        if (written == 0) { log("match $match (play $play): replay kept already"); return }
        // The main line from the head back to the game's first event (ids only in the recursion), then the bodies
        val events = if (head == null) 0 else sql.execute("""
            WITH RECURSIVE line(id, parent_id) AS (
                SELECT e.id, e.parent_id FROM engine_event e WHERE e.play_id = ? AND e.id = ?
                UNION ALL
                SELECT e.id, e.parent_id FROM line JOIN engine_event e ON e.play_id = ? AND e.id = line.parent_id
            )
            INSERT INTO replay_event (match_id, depth, id, parent_id, author_id, body)
            SELECT ?, e.depth, e.id, e.parent_id, e.author_id, e.body FROM line JOIN engine_event e ON e.play_id = ? AND e.id = line.id""",
            play, head.value1(), play, match, play)
        // The checkpoints on that line and the root's
        val checkpoints = sql.execute("""
            INSERT INTO replay_checkpoint (match_id, event_id, depth, state)
            SELECT ?, c.event_id, coalesce(r.depth, 0), c.state FROM engine_checkpoint c
            LEFT JOIN replay_event r ON r.match_id = ? AND r.id = c.event_id
            WHERE c.play_id = ? AND (c.event_id = ? OR r.id IS NOT NULL)""", match, match, play, root)
        // The prod Pi's storage: what each replay takes as stored (TOAST-compressed sizes)
        val bytes = sql.fetchValue("""
            SELECT coalesce((SELECT sum(pg_column_size(body)) FROM replay_event WHERE match_id = ?), 0)
                 + coalesce((SELECT sum(pg_column_size(state)) FROM replay_checkpoint WHERE match_id = ?), 0)
                 + (SELECT pg_column_size(definitions) + pg_column_size(play) FROM match_replay WHERE match_id = ?)""",
            match, match, match) as Number
        log("match $match (play $play) kept: $events events to head ${head?.value1() ?: "the root"} (depth ${head?.value2() ?: 0}), " +
            "$checkpoints checkpoints, ${bytes.toLong() / 1024} KiB stored")
        drop(sql, listOf(inviter, recipient))
    }

    /** [account]'s last [MatchReplay.KEPT] replays, newest first. */
    private fun kept(sql: DSLContext, account: UUID): List<UUID> = sql.select(MATCH_REPLAY.MATCH_ID).from(MATCH_REPLAY)
        .where(MATCH_REPLAY.INVITER_ID.eq(account).or(MATCH_REPLAY.RECIPIENT_ID.eq(account)))
        .orderBy(MATCH_REPLAY.ENDED_AT.desc(), MATCH_REPLAY.MATCH_ID.desc()).limit(MatchReplay.KEPT).fetch(MATCH_REPLAY.MATCH_ID)

    /** The replays of [accounts] that are among neither of their players' last [MatchReplay.KEPT] are deleted. */
    private fun drop(sql: DSLContext, accounts: List<UUID>) {
        val keptBy = HashMap<UUID, Set<UUID>>()
        fun keptBy(account: UUID) = keptBy.getOrPut(account) { kept(sql, account).toSet() }
        val outside = sql.select(MATCH_REPLAY.MATCH_ID, MATCH_REPLAY.INVITER_ID, MATCH_REPLAY.RECIPIENT_ID).from(MATCH_REPLAY)
            .where(MATCH_REPLAY.INVITER_ID.`in`(accounts).or(MATCH_REPLAY.RECIPIENT_ID.`in`(accounts)))
            .fetch().filter { row -> accounts.none { row.value1() in keptBy(it) } }
        for (row in outside) {
            val (match, inviter, recipient) = Triple(row.value1()!!, row.value2()!!, row.value3()!!)
            if (match in keptBy(inviter) || match in keptBy(recipient)) continue
            sql.deleteFrom(MATCH_REPLAY).where(MATCH_REPLAY.MATCH_ID.eq(match)).execute()
            log("match $match dropped: among neither player's last ${MatchReplay.KEPT} replays ($inviter, $recipient)")
        }
    }

    private class Stored(val root: String, val head: String, val headDepth: Int, val definitions: String, val play: String)

    private fun stored(sql: DSLContext, viewer: UUID, match: UUID): Stored? =
        sql.select(MATCH_REPLAY.ROOT_ID, MATCH_REPLAY.HEAD_ID, MATCH_REPLAY.HEAD_DEPTH, MATCH_REPLAY.DEFINITIONS, MATCH_REPLAY.PLAY)
            .from(MATCH_REPLAY).where(MATCH_REPLAY.MATCH_ID.eq(match))
            .and(MATCH_REPLAY.INVITER_ID.eq(viewer).or(MATCH_REPLAY.RECIPIENT_ID.eq(viewer))).fetchOne()
            ?.let { Stored(it.value1()!!.toString(), it.value2()!!.toString(), it.value3()!!, it.value4()!!, it.value5()!!) }

    /** The id of the line's event at [depth] (0: the root). */
    private fun idAt(sql: DSLContext, match: UUID, stored: Stored, depth: Int): String? = if (depth == 0) stored.root
        else sql.select(REPLAY_EVENT.ID).from(REPLAY_EVENT).where(REPLAY_EVENT.MATCH_ID.eq(match)).and(REPLAY_EVENT.DEPTH.eq(depth))
            .fetchOne(REPLAY_EVENT.ID)?.toString()

    /** The stored bodies of the line's events deeper than [from] up to [to], oldest first. */
    private fun bodies(sql: DSLContext, match: UUID, from: Int, to: Int): List<String> =
        sql.select(REPLAY_EVENT.BODY).from(REPLAY_EVENT).where(REPLAY_EVENT.MATCH_ID.eq(match))
            .and(REPLAY_EVENT.DEPTH.gt(from)).and(REPLAY_EVENT.DEPTH.le(to)).orderBy(REPLAY_EVENT.DEPTH).fetch(REPLAY_EVENT.BODY).map { it!! }

    private fun checkpoint(sql: DSLContext, match: UUID, id: String): String? =
        sql.select(REPLAY_CHECKPOINT.STATE).from(REPLAY_CHECKPOINT).where(REPLAY_CHECKPOINT.MATCH_ID.eq(match))
            .and(REPLAY_CHECKPOINT.EVENT_ID.eq(UUID.fromString(id))).fetchOne(REPLAY_CHECKPOINT.STATE)

    /** The checkpoint depth a page or window ending at [depth] starts from: the last one before it (0 for the root). */
    private fun top(depth: Int): Int = if (depth <= 0) 0 else EVERY * ((depth - 1) / EVERY)

    /**
     * [viewer]'s replay of [match]: its record as they may see it, the play as it started and the engine state at its last
     * event with the line's events since the checkpoint before it (at most [GameHistory.CHECKPOINT_EVERY]), as a device
     * loads a live game; null when it isn't kept or [viewer] isn't one of its players.
     */
    fun read(sql: DSLContext, viewer: UUID, match: UUID): MatchReplay? {
        val stored = stored(sql, viewer, match) ?: return null
        val record = MatchRecords.one(sql, viewer, match) ?: return null
        val play = StoredData.decode("replay play", match) { json.decodeFromString(PlayState.serializer(), stored.play) }
        val codec = StoredData.decode("replay definitions", match) { EngineJson(EngineJson.decodeDefinitions(stored.definitions)) }
        val top = top(stored.headDepth)
        val baseId = idAt(sql, match, stored, top) ?: error("Replay $match has no event at depth $top")
        val base = checkpoint(sql, match, baseId) ?: error("Replay $match has no checkpoint at $baseId")
        val events = bodies(sql, match, top, stored.headDepth)
        // The state at the last event: the checkpoint before it and at most a page of events applied
        val model = codec.decodeModel(base)
        for (body in events) model.apply(StoredData.decode("replay event", match) { codec.decodeEvent(body) })
        val heads = record.players.associate { it.account.accountId to stored.head }
        val snapshot = EngineSnapshot(stored.definitions, stored.root, stored.head, codec.encodeModel(model), heads,
            baseId = baseId.takeIf { events.isNotEmpty() }, base = base.takeIf { events.isNotEmpty() }, events = events, replay = true)
        log("match $match opened by $viewer: head ${stored.head} at depth ${stored.headDepth}, window from depth $top (${events.size} events)")
        return MatchReplay(record, play, snapshot)
    }

    /**
     * HIS-111 for replays: [viewer]'s page of [match]'s line ending at its event [through] (the checkpoint before it and the
     * events after it up to [through]), read as stored, nothing decoded; null when it isn't kept, [viewer] isn't one of its
     * players or [through] isn't an event of its line.
     */
    fun page(sql: DSLContext, viewer: UUID, match: UUID, through: String): EngineHistoryPage? {
        val stored = stored(sql, viewer, match) ?: return null
        val id = runCatching { UUID.fromString(through) }.getOrNull() ?: return null
        val depth = sql.select(REPLAY_EVENT.DEPTH).from(REPLAY_EVENT).where(REPLAY_EVENT.MATCH_ID.eq(match)).and(REPLAY_EVENT.ID.eq(id))
            .fetchOne(REPLAY_EVENT.DEPTH) ?: return null
        val top = top(depth)
        val baseId = idAt(sql, match, stored, top) ?: return null
        val base = checkpoint(sql, match, baseId) ?: error("Replay $match has no checkpoint at $baseId")
        val events = bodies(sql, match, top, depth)
        log("match $match page for $viewer: to $through (depth $depth) from depth $top, ${events.size} events")
        return EngineHistoryPage(through, baseId, base, events, top == 0)
    }

    /** How many replays are kept (tests). */
    fun count(sql: DSLContext): Int = sql.fetchCount(MATCH_REPLAY)
}
