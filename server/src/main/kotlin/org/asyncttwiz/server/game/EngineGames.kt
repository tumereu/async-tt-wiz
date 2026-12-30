package org.asyncttwiz.server.game

import org.asyncttwiz.protocol.game.EnginePreferences
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.setup.Seat
import arcanum.engine.setup.StartOptions
import arcanum.engine.state.PlayerId
import java.security.SecureRandom
import java.util.UUID
import kotlinx.serialization.builtins.serializer
import org.asyncttwiz.protocol.EngineRewindRequest
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.EngineUpdate
import org.asyncttwiz.protocol.GameWire
import org.asyncttwiz.protocol.game.Acceptance
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameDefinitions
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameHistory
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.LineRandom
import org.asyncttwiz.protocol.game.LiveState
import org.asyncttwiz.protocol.game.MainLine
import org.asyncttwiz.protocol.game.NextStop
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.Refusal
import org.asyncttwiz.protocol.game.Rewind
import org.asyncttwiz.protocol.game.StepBack
import org.asyncttwiz.protocol.game.Submission
import org.asyncttwiz.protocol.game.TableChange
import org.asyncttwiz.protocol.game.TableState
import org.asyncttwiz.server.generated.tables.EngineAsyncRound.ENGINE_ASYNC_ROUND
import org.asyncttwiz.server.generated.tables.EngineEvent.ENGINE_EVENT
import org.asyncttwiz.server.generated.tables.EnginePlay.ENGINE_PLAY
import org.asyncttwiz.server.generated.tables.EngineSeat.ENGINE_SEAT
import org.jooq.DSLContext
import org.jooq.impl.DSL

/**
 * Test seam (I-D54, server tests only; null in the service): the engine seats of a game starting now, by its game id,
 * instead of the ones its decks make ([EngineDecks]).
 */
@Volatile internal var engineSeats: ((gameId: UUID) -> List<Seat>?)? = null

/**
 * How many plays [EngineGames] keeps warm, for a heap of [maxHeap]. Measured (WarmGameHeapTest, 2026-11-05): a kept
 * play holds about 1.8 MiB at turn 40 (state 0.5, its decoded definitions 0.7, 256 cached events 0.6) and up to 3.5 MiB
 * early on (turn 10: the start's events, which carry every card, still cached). Counted at 4 MiB, an eighth of the heap
 * keeps 128 plays (512 MiB) at the Pi's -Xmx4g; never fewer than 32 (a smaller heap, the tests' 512 MiB).
 */
internal fun warmCapacity(maxHeap: Long = Runtime.getRuntime().maxMemory()): Int =
    Math.round(maxHeap / 8.0 / (4L shl 20)).toInt().coerceIn(32, 128)

/** Tests only: a seat a refresh leaves as stored is worked out anyway and checked to be the same. */
@Volatile internal var checkSkipped: Boolean = false

/** The refusals of an engine play's actions that a device tells apart (the rest are "refusedByEngine"). */
internal val ENGINE_REASONS = setOf("stale", "revealsHidden", "rewindRequested", "requestNeeded", "newLine", "noChange",
    "inapplicable", "otherPlayerRequired", "accessDenied", org.asyncttwiz.protocol.game.Authority.AUTOPLAY_CHANGED)

/**
 * The server's engine for plays whose state is the engine's (I-D54 phase 3, I-D56 step A): it keeps active plays' states
 * warm in memory (the state at the main line's head; a cold play is one checkpoint plus the events after it), takes
 * submissions in arrival order (the caller holds the game's row lock) by [Acceptance] (at the head, a confirmation or a
 * branch at an assumed input about the author, else stale), stores each accepted event ([EngineHistoryStore]), keeps
 * each player's local head, private settings and next stop ([NextStop]) in `engine_seat`, rewinds (free, or approved
 * by the other player: an undo request) and logs async rounds (I-D56 §15).
 *
 * A warm state is taken out while a change is worked on and put back only once its transaction committed ([committed]),
 * so a rolled-back transaction leaves no state ahead of the database; a refused change puts it back at once (nothing
 * changed). Each play's decoded definitions and recent events are kept too ([EngineHistoryStore.Shared]), so the work
 * of a request doesn't grow with how far a player is behind (the main line between two events is read in one go).
 */
/** HIS-106, HIS-108: the most events of a discarded line, or of what the other player's undo took back, a snapshot
 * carries for its viewer's take-back (a longer one opens at the point the game went back to: a plain catch-up after a
 * branch, the board after an undo without its animation). */
private const val MAX_TAKEN_BACK = 200
/** HIS-297: the most characters of events a rewind sends of the line that stands again. */
private const val MAX_LINE_SENT = 2_000_000L

/** How many of a play's duplicate submissions [EngineGames] keeps (the latest ones: a device's next submissions follow). */
private const val MAX_ALIASES = 16

/** SYS-215: who the admin's events are by, as the event table stores it ([TableChange.AdminRewind.AUTHOR]). */
private val ADMIN: UUID = UUID.fromString(TableChange.AdminRewind.AUTHOR)

/** SYS-215: the most characters of one event's inputs and table changes the admin's report and the log carry. */
private const val MAX_DESCRIBED = 300

/**
 * How a game starts ([EngineGames.start]): [starter] first (I-D56), mulligans in any order, the first one free (TRN-062, TRN-027), and
 * the format's minimum deck size, which a companion's condition may count from (CR 702.139a, TRN-170): [limited], a pod game (draft,
 * sealed, a cube), counts from limited play's 40 (CR 100.2b), any other game from constructed play's 60 (CR 100.2a).
 */
internal fun startOptions(starter: PlayerId?, limited: Boolean): StartOptions =
    StartOptions(startingPlayer = starter, simultaneousMulligans = true, freeFirstMulligan = true,
        minimumDeckSize = if (limited) LIMITED_MINIMUM_DECK else CONSTRUCTED_MINIMUM_DECK)

/** CR 100.2b: limited play's minimum deck size. */
internal const val LIMITED_MINIMUM_DECK = org.asyncttwiz.protocol.game.CompanionChoices.LIMITED_MINIMUM_DECK
/** CR 100.2a: constructed play's minimum deck size. */
internal const val CONSTRUCTED_MINIMUM_DECK = org.asyncttwiz.protocol.game.CompanionChoices.CONSTRUCTED_MINIMUM_DECK

internal class EngineGames(private val capacity: Int = warmCapacity()) {
    private val warm = object : LinkedHashMap<UUID, LiveState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, LiveState>?) = size > capacity
    }
    private val random = SecureRandom()
    /** End-to-end tests only (e2e/): a file holding the next games' random secret (64 hex digits), so a test game deals
     * the hands its test chose. Unset in every deployment: each game's secret is random. */
    private val testSecretFile: java.nio.file.Path? = System.getenv("TEST_GAME_SECRET_FILE")?.takeIf(String::isNotBlank)
        ?.let { java.nio.file.Path.of(it) }

    private fun secret(): ByteArray {
        val fixed = testSecretFile?.takeIf(java.nio.file.Files::isRegularFile)?.let { java.nio.file.Files.readString(it).trim() }
        if (fixed != null) return java.util.HexFormat.of().parseHex(fixed).also { require(it.size == 32) { "TEST_GAME_SECRET_FILE: 32 bytes" } }
        return ByteArray(32).also(random::nextBytes)
    }
    /** The most characters of events a rewind sends of the line that stands again ([MAX_LINE_SENT]; tests set fewer). */
    internal var lineSent = MAX_LINE_SENT
    /** Seats whose next stop, wait and resume point were worked out so far (tests count the work of a refresh). */
    internal val seatsWorkedOut = java.util.concurrent.atomic.AtomicLong()
    private val plays = object : LinkedHashMap<UUID, EngineHistoryStore.Shared>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, EngineHistoryStore.Shared>?) = size > capacity
    }
    /**
     * Owner 2026-11-07 (SYS-077): each play's recent submissions dropped as duplicates of main-line events
     * ([Acceptance.Confirmed.alias]: a player's answer that crossed the other player's assumption of it on the wire), by
     * submission id: their author's later submissions made on one are taken on its event. Kept in memory only (a device's
     * next submissions follow at once); after a restart such a submission is stale, as before.
     */
    private val aliases = object : LinkedHashMap<UUID, LinkedHashMap<String, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, LinkedHashMap<String, String>>?) = size > capacity
    }

    private fun aliases(play: UUID): Map<String, String> = synchronized(aliases) { aliases[play]?.toMap().orEmpty() }

    /** [play]'s history store, reading through what earlier requests kept of it. */
    internal fun open(sql: DSLContext, play: UUID): EngineHistoryStore? {
        val store = EngineHistoryStore.open(sql, play, synchronized(plays) { plays[play] }) ?: return null
        synchronized(plays) { plays[play] = store.cache }
        return store
    }

    /** One player's seat: their local head, private settings, next stop and its time, whether the game waits for them
     * (I-D57, [NextStop.waitsFor]), the point they would resume at (the encoded [org.asyncttwiz.protocol.ResumePoint] of
     * their local head) and, when another player's branch took their local head back to the branch point, where it stood
     * on the discarded line ([takenBackFrom], HIS-106); when the other player's undo took back events they had been
     * shown, those events (encoded, from the undo's point on: [undone], HIS-108) and who undid ([undoneBy]); both cleared
     * by any later move of it. */
    data class SeatRow(val account: UUID, val head: String, val settings: PlaySettings, val nextStop: String?,
        val nextStopAt: java.time.OffsetDateTime? = null, val waited: Boolean = false, val resumeAt: String? = null,
        val takenBackFrom: String? = null, val mulligans: Int = 0, val undone: List<String> = emptyList(), val undoneBy: String? = null)

    /**
     * What a finished match's record takes from its play (game history spec §1.2): the turn number at the end, each
     * player's final life, mulligans and result, how it ended, and why each loser lost when the rules decided.
     */
    class MatchFacts(val turns: Int, val life: Map<String, Int>, val mulligans: Map<String, Int>,
        val results: Map<String, org.asyncttwiz.protocol.SuggestedResult>, val ending: org.asyncttwiz.protocol.MatchEnding,
        val causes: Map<String, org.asyncttwiz.protocol.LossCause>) {
        companion object {
            /** The facts of a match that ended on [engine] with [result]: [conceded] by that player, else [agreement] (who agreed,
             * the reason of the suggestion), else by the rules; [mulligans] per player. */
            fun of(engine: arcanum.engine.state.GameState, result: arcanum.engine.setup.GameResult, conceded: PlayerId?,
                agreement: Pair<String, String>?, mulligans: Map<String, Int>): MatchFacts {
                val winner = (result as? arcanum.engine.setup.GameResult.Won)?.winner
                val results = engine.players.associate { p -> p.id.value to when (winner) {
                    null -> org.asyncttwiz.protocol.SuggestedResult.DRAW
                    p.id -> org.asyncttwiz.protocol.SuggestedResult.WIN
                    else -> org.asyncttwiz.protocol.SuggestedResult.LOSS
                } }
                val reasons = engine.players.mapNotNull { p -> p.loss?.let { p.id.value to it } }.toMap()
                val ending = when {
                    conceded != null -> org.asyncttwiz.protocol.MatchEnding.Conceded(conceded.value)
                    agreement != null -> org.asyncttwiz.protocol.MatchEnding.Agreed(agreement.second)
                    winner == null -> org.asyncttwiz.protocol.MatchEnding.Draw(loop = reasons.values.any { it == arcanum.engine.setup.LossReason.Loop })
                    else -> org.asyncttwiz.protocol.MatchEnding.ByRules
                }
                // CR 104.3b-e: why each player lost by the rules (a concession or an agreement says it itself)
                val causes = reasons.mapNotNull { (player, reason) -> org.asyncttwiz.protocol.lossCause(reason)?.let { player to it } }.toMap()
                return MatchFacts(engine.turn.number, engine.players.associate { it.id.value to it.life }, mulligans, results, ending, causes)
            }
        }
    }

    /**
     * What a change did, for the caller's revision, notifications and broadcast: the new [events] (encoded, in order:
     * a rewind's new line first), a rewind's [target], the assumed event a submission [confirmed], whether the game's
     * result is now final ([ended]: the play ends), each player's local head, whether the game waits for each (their
     * move, TRN-058: [moves]), the players whose next stop is new ([newStops]: their "your move" notification, timed from their stop's event,
     * [stopTimes]), each player's last-activity time ([activity]: their next stop's time, else their local head's, §7),
     * the open undo request.
     */
    class Outcome(
        val play: UUID, val events: List<String>, val live: LiveState?, val target: String? = null, val confirmed: String? = null,
        val ended: Boolean = false, val heads: Map<String, String> = emptyMap(), val moves: Map<String, Boolean> = emptyMap(),
        val newStops: Set<String> = emptySet(), val request: EngineRewindRequest? = null, val lines: Int = 0,
        val stopTimes: Map<String, java.time.OffsetDateTime> = emptyMap(), val activity: Map<String, String> = emptyMap(),
        internal val store: EngineHistoryStore? = null,
        /** A submission's real answer differed from an assumed one: the main line branched (I-D56 §8). */
        val branched: Boolean = false,
        /** How the play ended when [ended] (LOB-111: the game-over notice reads it from the ended play). */
        val result: org.asyncttwiz.protocol.ResultSuggestion? = null,
        /** The players whose stored next stop went away with this change (their move is over: LOB-075's stretch ends). */
        val endedStops: Set<String> = emptySet(),
        /** The players whose opening is still open while the other player kept in this change (LOB-114). */
        val ready: Set<String> = emptySet(),
        /** I-D57: whether the game waits for each player ([NextStop.waitsFor]): only they are told "Your move" and reminded. */
        val waits: Map<String, Boolean> = emptyMap(),
        /** The players the game waits for since this change, or at a new next stop of theirs: their "Your move" notice. */
        val newWaits: Set<String> = emptySet(),
        /** The players the game waited for until this change. */
        val endedWaits: Set<String> = emptySet(),
        /** Whose undo a rewind is (the requester's when approved): their device waits for them at [target]. */
        val rewoundBy: String? = null,
        /** Each player's current response mode (owner 2026-11-06: the other player's device learns it at once). */
        val modes: Map<String, org.asyncttwiz.protocol.game.ResponseMode> = emptyMap(),
        /** Each player's current "Assume resolves" setting (owner 2026-11-10: the other player's device learns it at once). */
        val assumes: Map<String, org.asyncttwiz.protocol.game.AssumeResolves> = emptyMap(),
        /** When [ended]: what the match's record takes from the play. */
        val facts: MatchFacts? = null,
        /** A submission dropped as the duplicate of a main-line event: its id and the event's ([Acceptance.Confirmed.alias]). */
        val alias: Pair<String, String>? = null,
        /** HIS-042: the line counter's line is a branch's ([EngineSnapshot.lineBranch]). */
        val lineBranch: Boolean = false,
        /** Each player's autoplay (owner 2026-12-06: the other player's device learns it at once and gives their remembered answers). */
        val autoplays: Map<String, org.asyncttwiz.protocol.game.Autoplay> = emptyMap(),
        /** Macros (owner 2026-12-23): the player whose own local head this change moved back ([EngineUpdate.steppedBack]). */
        val steppedBack: String? = null,
        /** HIS-297: the line standing again is too long to send: devices load the game again ([EngineUpdate.reload]). */
        val reload: Boolean = false,
        /** HIS-297: a rewind of an answer brought back the line it had left: the other player's actions stand again. */
        val stands: Boolean = false,
    ) {
        /** Whose move the game is for the stored summary: a player the game waits for (each viewer sees their own first). */
        val attention: String? get() = moves.entries.firstOrNull { it.value }?.key
        val update: EngineUpdate get() = EngineUpdate(events.drop(1), target, heads, lines, request, confirmed, moves, activity, rewoundBy, modes, assumes, lineBranch, autoplays, steppedBack, reload)
    }

    private fun take(play: UUID): LiveState? = synchronized(warm) { warm.remove(play) }

    /** Whether any play may be engine state: found once (no query per head while the seam starts none), then set by
     * [start]. Until the switch-over, reads of today's plays pay nothing for engine plays. */
    @Volatile private var any: Boolean? = null

    fun mayExist(sql: DSLContext): Boolean = any ?: sql.fetchExists(ENGINE_PLAY).also { any = it }

    /** Puts [outcome]'s state back as its play's warm state, once its transaction committed. */
    fun committed(outcome: Outcome) {
        outcome.store?.let { store -> store.committed(); synchronized(plays) { plays[outcome.play] = store.cache } }
        outcome.alias?.let { (submission, event) -> synchronized(aliases) {
            val play = aliases.getOrPut(outcome.play) { LinkedHashMap() }
            play[submission] = event
            while (play.size > MAX_ALIASES) play.remove(play.keys.first())
        } }
        outcome.live?.let { synchronized(warm) { warm[outcome.play] = it } }
    }

    /** Puts [state] (refused: nothing changed) back as [play]'s warm state, moved to the head (abreview #10). */
    private fun keepWarm(play: UUID, history: GameHistory, state: LiveState?, head: String) {
        if (state == null) return
        val model = history.move(state.model, state.at, head)
        synchronized(warm) { warm[play] = LiveState(head, model) }
    }

    /** Whether [play] is played as engine state. */
    fun engine(sql: DSLContext, play: UUID): Boolean = open(sql, play) != null

    /**
     * Starts [play]'s engine history from [seats] (account ids as players): the state before the game is the root's
     * checkpoint (every player's "Skip when I have no choice" off in the shared engine, [EnginePreferences], I-D56 §13; the game's random
     * secret in its table state, §9), and the first event, by [author], starts it ([Input.StartGame] with mulligans in
     * any order and line 0's random answers). Both players' local heads are at it. [limited]: a pod game's decks, counted from
     * limited play's minimum deck size ([startOptions]).
     */
    fun start(sql: DSLContext, play: UUID, seats: List<Seat>, starter: PlayerId?, author: UUID, limited: Boolean,
        companions: Map<PlayerId, arcanum.engine.state.CardId?> = emptyMap(), live: (UUID) -> Boolean): Outcome {
        any = true
        // STK-289: whether the players arrange their graveyards, once from the decks (CR 404.3)
        val graveyards = org.asyncttwiz.protocol.game.GraveyardOrder.judge(seats)
        val engine = Engine.newGame(seats, arrangeGraveyards = graveyards.arranged)
        val initial = GameModel(engine, TableState(secret = LineRandom.secret(secret())))
        val rootId = UUID.randomUUID()
        val store = EngineHistoryStore.create(sql, play, rootId, GameDefinitions.of(initial.engine), initial)
        val history = GameHistory(store, store.codec)
        val builder = EventBuilder(initial, UUID.randomUUID().toString(), rootId.toString(), author.toString())
        // TRN-062: the game's rules give the first mulligan free (GameRules.STANDARD); TRN-170: the format's minimum deck size
        val options = startOptions(starter, limited).copy(companions = companions)
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Engine game {} starts: {} game, minimum deck size {} (companions), starter {}, graveyards {}",
            play, if (limited) "pod (limited)" else "constructed", options.minimumDeckSize, starter,
            if (graveyards.arranged) "arranged by their owners (${graveyards.because.joinToString()})" else "not arranged")
        builder.perform(Input.StartGame(options))
        builder.answerRandoms()
        val event = builder.build()
        store.append(history, event, author, initial)
        val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
        // LOB-113: each player's seat starts with their account's defaults for new games
        for (seat in seats) {
            val account = UUID.fromString(seat.player.value)
            // Owner, 2026-12-29: the other player's companion revealed as the game starts is news: this player's view begins before it
            val news = GameDevice.startsWithNews(event, seat.player)
            val chosen = companions[seat.player]
            val revealed = initial.engine.objects.values.firstOrNull { it.owner == seat.player && arcanum.engine.state.ObjectStatus.RevealedCompanion in it.statuses }?.card
            log.info("Engine game {}: {}'s companion chosen {}, revealed {}, outside the game {}; their view starts {}", play, account,
                if (seat.player in companions) chosen?.value ?: "none" else "not asked", revealed?.value ?: "none",
                seat.sideboard.filter { arcanum.engine.setup.Companions.ability(it.definition) != null }.map { "${it.definition.faces.first().name} (${it.card.value})" },
                if (news) "before the start, for the other player's companion" else "at the start")
            if (chosen != null && revealed != chosen) log.error("Engine game {}: {}'s companion {} was chosen with their Ready but not revealed: its condition fails for the engine",
                play, account, chosen.value)
            sql.insertInto(ENGINE_SEAT).set(ENGINE_SEAT.PLAY_ID, play).set(ENGINE_SEAT.ACCOUNT_ID, account)
                .set(ENGINE_SEAT.LOCAL_HEAD, if (news) rootId else UUID.fromString(event.id))
                .set(ENGINE_SEAT.SETTINGS, GameWire.json.encodeToString(PlaySettings.serializer(),
                    // Autoplay and macros (owner 2026-12-06): every game, a rematch too, starts with nothing remembered and no macros
                    org.asyncttwiz.server.accounts.PlayDefaultsStore.read(sql, account).copy(autoplay = org.asyncttwiz.protocol.game.Autoplay(),
                        macros = emptyList()))).execute()
        }
        val state = LiveState(event.id, initial)
        return refresh(sql, play, history, state, listOf(event), live)
    }

    /** [submission] by [author] on [play] (I-D56 §8): accepted (appended, a branch, or a confirmation), or refused
     * ([Refusal]); null when [play] isn't played as engine state. [reveals]: the game's assume reveal settings, which the
     * information rule's check honours (LOB-135). */
    fun submit(sql: DSLContext, play: UUID, author: UUID, submission: Submission, live: (UUID) -> Boolean,
        reveals: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE): Outcome? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val row = playRow(sql, play)
        val seats = seats(sql, play)
        val head = head(sql, play, store.rootId)
        val warm = take(play)
        val me = PlayerId(author.toString())
        val result = try {
            Acceptance.accept(history, head, warm, submission, me, seats.associate { PlayerId(it.account.toString()) to it.head },
                row.lines + 1, rewind = row.request, aliases = aliases(play), reveals = reveals, ids = { UUID.randomUUID().toString() },
                // SYS-063 (owner 2026-11-19): any device may answer the one-answer questions of a player on Quick now
                quick = seats.filter { it.settings.mode == org.asyncttwiz.protocol.game.ResponseMode.AutoSkip }.map { PlayerId(it.account.toString()) }.toSet(),
                lineBranch = row.lineBranch,
                // Autoplay (owner 2026-12-06): any device may give a player's remembered answer, never while they are in Control
                autoplay = org.asyncttwiz.protocol.game.Autoplays.counted(seats.associate { PlayerId(it.account.toString()) to (it.settings.mode to it.settings.autoplay) }))
        } catch (refusal: Refusal) {
            // HIS-210: what an open undo request held back, and from where (logged in full: undo and branches, owner rule)
            if (refusal.message == "rewindRequested") org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
                "Submission {} by {} on {} in play {} refused: the undo request by {} to {} asked from {} holds it (made from that point on, " +
                    "or not an answer at an assumption before it; head {}, author's head {}, acts {})",
                submission.id, author, submission.parentId, play, row.request?.by, row.request?.target,
                row.request?.let { r -> seats.firstOrNull { it.account.toString() == r.by }?.head }, head,
                seats.firstOrNull { it.account == author }?.head, submission.acts)
            keepWarm(play, history, refusal.state, head)
            throw refusal
        }
        // HIS-210 (owner 2026-12-12, problem report FRY44N): an answer at an assumption before the point an open undo request
        // was asked from is taken as without it (logged: what was asked, where, and what the request does)
        val asked = row.request
        if (asked != null && (result !is Acceptance.Accepted || result.discarded != null))
            org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
                "Submission {} by {} on {} in play {} taken before the point {} the undo request by {} to {} was asked from: {}", submission.id,
                author, submission.parentId, play, seats.firstOrNull { it.account.toString() == asked.by }?.head, asked.by, asked.target,
                when (result) {
                    is Acceptance.Confirmed -> "confirms the assumption ${result.event}, the request stands"
                    is Acceptance.Reapplied -> "an opening answer re-applying the line from ${result.discarded}"
                    is Acceptance.Accepted -> "a branch discarding the line from ${result.discarded}"
                })
        return when (result) {
            is Acceptance.Reapplied -> reapplied(sql, play, history, store, head, seats, row, author, result, live)
            is Acceptance.Confirmed -> {
                setHead(sql, play, author, result.event)
                // The warm state wasn't used: it is still the head's
                val state = warm?.takeIf { it.at == head } ?: LiveState(head, history.stateAt(head))
                refresh(sql, play, history, state, emptyList(), live, confirmed = result.event, alias = result.alias?.let { it to result.event })
            }
            is Acceptance.Accepted -> {
                val event = result.event
                val gone = if (result.discarded != null) MainLine.after(history, head, event.parentId).orEmpty().map { it.id }.toSet() else emptySet()
                // The discarded line stays in storage, shown to nobody; local heads on it fall back to the branch point,
                // remembering where they stood (HIS-106: a device opening the game later shows the take-back)
                for (seat in seats) if (seat.head in gone) takeBack(sql, play, seat.account, event.parentId, seat.head)
                event.startsLine?.let { sql.update(ENGINE_PLAY).set(ENGINE_PLAY.LINES, it).set(ENGINE_PLAY.LINE_BRANCH, result.discarded != null)
                    .where(ENGINE_PLAY.PLAY_ID.eq(play)).execute() }
                // HIS-297: which line it left, for when the answer is undone, with the undo request that goes with that line (below)
                val went = row.request?.takeIf { r -> Acceptance.requestDiscarded(r, seats.associate { PlayerId(it.account.toString()) to it.head }, gone) }
                store.append(history, event, author, result.live.model, discarded = head.takeIf { result.discarded != null }, request = went)
                if (result.authorHead) setHead(sql, play, author, event.id)
                // A concession ends an open undo request (I-D56 §10); so does a branch that discards the point it was asked from
                // (HIS-210, HIS-187: assumptions are conditions, the request a move at the tip of its line; owner 2026-12-12)
                if (row.request != null) {
                    val concession = event.engine?.steps.orEmpty().any { it.input is Input.Concede }
                    val discarded = went != null
                    org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
                        "Undo request by {} to {} in play {} {} by {}'s event {} on {}: {}", row.request.by, row.request.target, play,
                        if (concession || discarded) "cleared" else "kept", author, event.id, event.parentId,
                        if (concession) "a concession" else if (discarded) "a branch discarding the line from ${result.discarded}, the point it was asked from with it"
                        else "the point it was asked from still on the main line")
                    if (concession || discarded) clearRequest(sql, play)
                }
                refresh(sql, play, history, result.live, listOf(event), live, branched = result.discarded != null)
            }
        }
    }

    /**
     * HIS-115, HIS-116: [author]'s real opening answer at the other player's assumed keep: their event, then the other
     * player's line made again on top of it ([Acceptance.Reapplied]), are stored as the main line; the old line stays in
     * storage, shown to nobody. A local head on the old line moves to the event made from its event; one whose event was
     * taken back falls back to the branch point, remembering where it stood (HIS-106). When part of the line was taken back
     * a new line is due at the new head (the line counter moves on, [Rewind.lineDue]) and the other player is told as for
     * any branch (LOB-116). Logged in full: what was made again from what, where it stopped and why.
     */
    private fun reapplied(sql: DSLContext, play: UUID, history: GameHistory, store: EngineHistoryStore, head: String, seats: List<SeatRow>,
        row: PlayRow, author: UUID, result: Acceptance.Reapplied, live: (UUID) -> Boolean): Outcome {
        val event = result.event
        val again = result.reapply
        val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
        log.info("Re-apply in play {}: {}'s opening answer {} ({}) on {} replaces the assumed {}; {} event(s) made again, {}", play, author,
            event.id, event.engine?.steps.orEmpty().mapNotNull { it.input }.firstOrNull(), event.parentId, result.discarded, again.events.size,
            again.stoppedAt?.let { "taken back from ${it.id} (${again.why})" } ?: "the whole line stands")
        again.record.forEach { log.info("Re-apply in play {}: {}", play, it) }
        val gone = MainLine.after(history, head, event.parentId).orEmpty().map { it.id }.toSet()
        val made = listOf(event) + again.events
        // The states along the new line, for the store's checkpoints: the parent's, moved along
        val model = history.stateAt(event.parentId)
        for (e in made) {
            model.apply(e)
            store.append(history, e, UUID.fromString(e.author), model)
        }
        val newHead = made.last().id
        val carried = again.events.associate { it.carriedFrom to it.id }
        for (seat in seats) {
            if (seat.account == author) { setHead(sql, play, author, event.id); continue }
            if (seat.head !in gone) continue
            val to = carried[seat.head]
            if (to != null) setHead(sql, play, seat.account, to)
            else takeBack(sql, play, seat.account, newHead, seat.head)
            log.info("Re-apply in play {}: {}'s local head {} → {}{}", play, seat.account, seat.head, to ?: newHead, if (to == null) " (taken back)" else "")
        }
        // HIS-194: the line due is a branch's (its reshuffle follows "Reshuffle libraries on branch", HIS-042)
        if (again.stoppedAt != null) sql.update(ENGINE_PLAY).set(ENGINE_PLAY.LINES, result.nextLine).set(ENGINE_PLAY.LINE_BRANCH, true)
            .where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
        // HIS-210: the request's point went with the old line (made again under new ids, or taken back): the request goes too
        if (row.request != null) {
            log.info("Re-apply in play {}: the undo request by {} to {} goes with the old line", play, row.request.by, row.request.target)
            clearRequest(sql, play)
        }
        return refresh(sql, play, history, LiveState(newHead, result.live.model), made, live, branched = again.stoppedAt != null)
    }

    /** [account]'s device showed the main line up to [eventId] (I-D56 §7): their local head moves forward to it. [from]: where the device
     * knew it then ([GameAction.EngineSeen]): a report from before they went back ([stepBack]) is "stale", so it doesn't take them on again. */
    fun seen(sql: DSLContext, play: UUID, account: UUID, eventId: String, live: (UUID) -> Boolean, from: String? = null): Outcome? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val head = head(sql, play, store.rootId)
        val seat = seats(sql, play).single { it.account == account }
        if (eventId == seat.head) {
            // HIS-108: the device showed the other player's undo at its local head: a later opening shows it no more
            if (seat.undoneBy == null) throw Refusal("noChange")
            setHead(sql, play, account, eventId)
            return refresh(sql, play, history, warmAt(play, history, head), emptyList(), live, only = account)
        }
        val after = MainLine.after(history, head, seat.head) ?: throw Refusal("stale")
        if (after.none { it.id == eventId }) throw Refusal("stale")
        if (StepBack.outdated(history, from, seat.head)) {
            org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Report in play {} by {} up to {} refused: made while their local head was {}, " +
                "they went back to {} since", play, account, eventId, from, seat.head)
            throw Refusal("stale")
        }
        setHead(sql, play, account, eventId)
        return refresh(sql, play, history, warmAt(play, history, head), emptyList(), live, only = account)
    }

    /**
     * Macros (owner 2026-12-23): [account] goes back inside another player's repeat they were shown ([StepBack]): only their own
     * local head moves, back to [eventId]; the main line stays as it is and nobody is asked. Refused as "stale" when [eventId]
     * isn't on the line up to it, "inapplicable" when anything but repeats and table-only events lies between, and
     * "rewindRequested" while an open undo request holds them. Logged in full.
     */
    fun stepBack(sql: DSLContext, play: UUID, account: UUID, eventId: String, live: (UUID) -> Boolean): Outcome? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val head = head(sql, play, store.rootId)
        val seats = seats(sql, play)
        val seat = seats.single { it.account == account }
        val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
        fun refused(reason: String, why: String): Nothing {
            log.info("Step back in play {} by {} from {} to {} refused ({}): {}", play, account, seat.head, eventId, reason, why)
            throw Refusal(reason)
        }
        playRow(sql, play).request?.let { request ->
            val asked = seats.firstOrNull { it.account.toString() == request.by }?.head
            if (request.by == account.toString() || asked != null && MainLine.after(history, seat.head, asked) != null)
                refused("rewindRequested", "the undo request by ${request.by} to ${request.target} is open")
        }
        val between = MainLine.after(history, seat.head, eventId) ?: refused("stale", "not on the line up to their local head")
        if (between.isNotEmpty()) StepBack.refusal(between, PlayerId(account.toString()))?.let { refused("inapplicable", it) }
        // TRN-137: their device takes back their OK on the result (and an open suggestion of theirs) first
        val state = warmAt(play, history, head)
        val standing = StepBack.standing(state.model.table, PlayerId(account.toString()))
        if (standing.isNotEmpty()) { keepWarm(play, history, state, head); refused("inapplicable", "theirs still stands on the table: $standing") }
        log.info("Step back in play {} by {}: local head {} → {}, {} event(s) of the other player's repeat to go through again (rounds {} to {}); the main line stays at {}",
            play, account, seat.head, eventId, between.size, between.firstNotNullOfOrNull { it.macro }?.round, between.lastOrNull { it.macro != null }?.macro?.round, head)
        if (between.isNotEmpty()) setHead(sql, play, account, eventId)
        return refresh(sql, play, history, state, emptyList(), live, only = account, steppedBack = account.toString())
    }

    /** [account]'s private play settings for [play] (I-D56 §13). */
    fun settings(sql: DSLContext, play: UUID, account: UUID, settings: PlaySettings, live: (UUID) -> Boolean): Outcome? {
        val store = open(sql, play) ?: return null
        sql.update(ENGINE_SEAT).set(ENGINE_SEAT.SETTINGS, GameWire.json.encodeToString(PlaySettings.serializer(), settings))
            .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(account)).execute().also { if (it != 1) throw Refusal("inapplicable") }
        val history = GameHistory(store, store.codec)
        return refresh(sql, play, history, warmAt(play, history, head(sql, play, store.rootId)), emptyList(), live, only = account)
    }

    /**
     * Takes [play]'s main line back to just after [target] by [account] (I-D56 §10): at once when that is free for them
     * ([Rewind.requestNeeded]), or [approved] (the other player accepted their request); else refused
     * ("requestNeeded"). The events after the target are deleted (popped off the main line: nothing is added for the
     * rewind itself); a new line is due (the line counter moves on; the next event made there starts it with its
     * reshuffle, [Rewind.lineDue]); the other player's table-only events that may stand are added again after it while
     * they apply, the first starting the line; local heads past the target move to the new head. Where only their own answer at
     * an assumption goes, the line it had left stands again after it (HIS-297, [standsAgain]).
     */
    fun rewind(sql: DSLContext, play: UUID, account: UUID, target: String, live: (UUID) -> Boolean, approved: Boolean = false,
        passes: Boolean = false, reshuffle: Boolean = true, branch: Boolean = false, opens: EngineRewindRequest? = null): Outcome? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val head = head(sql, play, store.rootId)
        val after = MainLine.after(history, head, target) ?: throw Refusal("inapplicable")
        if (after.isEmpty()) throw Refusal("noChange")
        // The game's start is never taken back (the head is always a stored event)
        if (target == store.rootId) throw Refusal("inapplicable")
        val row = playRow(sql, play)
        val seats = seats(sql, play)
        val me = PlayerId(account.toString())
        // HIS-210 (owner 2026-12-12): the other player's open request not reached yet doesn't hold this player's own undo back
        // when its point lies past an assumption about them: the undo branches there, the line from it going with the request
        val branchAt = if (row.request != null && !approved)
            Acceptance.undoBranch(history, head, me, seats.associate { PlayerId(it.account.toString()) to it.head }, row.request) else null
        if (row.request != null && !approved && branchAt == null) throw Refusal("rewindRequested")
        val judged = if (branchAt == null) after else after.takeWhile { it.id != branchAt.id }
        if (branchAt != null) org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
            "Rewind of play {} to {} by {} branches before the undo request by {} to {} was reached: the line of {} event(s) from the assumption {} " +
                "about them ({}) goes with the request, judged on the {} event(s) before it", play, target, account, row.request?.by, row.request?.target,
            after.size - judged.size, branchAt.id, branchAt.assumed?.input, judged.size)
        val warm = take(play)
        val model = if (warm == null) history.stateAt(target) else history.move(warm.model, warm.at, target)
        if (!approved && !branch && Rewind.madeAlready(model, target, after, seats.firstOrNull { it.account == account }?.head, row.lines)) {
            org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Rewind of play {} to {} by {} refused: they stand there since an undo of theirs, " +
                "the {} event(s) after it are the line it brought back (line {} due)", play, target, account, after.size, row.lines)
            keepWarm(play, history, LiveState(target, model), head)
            throw Refusal("noChange")
        }
        if (!approved) Rewind.judge(model.copy(), target, judged, me, seats.filter { it.account != account }.map { it.head }, passes,
            seats.firstOrNull { it.account == account }?.head)
            .also { org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Rewind of play {} to {} by {} judged: {}", play, target, account, it.why) }
            .reason?.let { keepWarm(play, history, LiveState(target, model), head); throw Refusal("requestNeeded") }
        if (branchAt == null && !branch) store.discardedBy(after.map { it.id }).takeIf { it.isNotEmpty() }?.let { left ->
            when (val line = Rewind.standsAgain(model.copy(), after, me) { left[it] }) {
                is Rewind.Left.Again -> return standsAgain(sql, play, history, store, account, target, after, line, model, row, seats, live, reshuffle)
                is Rewind.Left.Away -> org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
                    "Rewind of play {} to {} by {}: the line up to {} that an answer had left stays away: {}", play, target, account, line.head, line.why)
                null -> {}
            }
        }
        store.delete(after.map { it.id })
        // A new line (§9), kept as the line counter: no event of the rewind's own (owner's rule 2026-11-04); [branch]: a
        // branch's (HIS-194, HIS-042: its reshuffle follows "Reshuffle libraries on branch")
        val line = row.lines + 1
        sql.update(ENGINE_PLAY).set(ENGINE_PLAY.LINES, line).set(ENGINE_PLAY.LINE_BRANCH, branch).where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
        // HIS-042 (owner 2026-11-26): the new line reshuffles the libraries unless the game's "Reshuffle libraries on undo" is off
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Rewind of play {} to {} by {}: {} event(s) taken back, line {} due ({})",
            play, target, account, after.size, line, if (reshuffle) "reshuffling the libraries" else "the libraries kept: the game's switch is off")
        // HIS-115: a rewind inside the rewinder's opening to before the other player's assumed keep about them makes that
        // player's line again on the point it lands on, as any opening move of theirs does
        (if (model.engine.turn.number == 0) Rewind.reapplies(model.copy(), after, me) else null)?.let { at ->
            return rewoundReapplying(sql, play, history, store, account, target, after, at, model, line, seats, approved || row.request != null, live, reshuffle, opens)
        }
        val events = Rewind.again(model, target, after, me, line, { UUID.randomUUID().toString() }, reshuffle = reshuffle, dropped = { event, why ->
            org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Rewind of play {} to {} by {}: {}'s table-only event {} doesn't stand: {}",
                play, target, account, event.author, event.id, why)
        }) { event ->
            store.append(history, event, UUID.fromString(event.author), model)
        }
        val gone = after.map { it.id }.toSet() + target
        val newHead = events.lastOrNull()?.id ?: target.also(store::raise)
        for (seat in seats) if (seat.head in gone) {
            // HIS-108: what another player had been shown of the deleted events stays with their seat (its local head at
            // the undo's point), so a device opening the game later shows the undo instead of only its result
            val seen = if (seat.account == account) emptyList() else after.take(after.indexOfFirst { it.id == seat.head } + 1)
            if (seen.isNotEmpty() && seen.size <= MAX_TAKEN_BACK) undone(sql, play, seat.account, target, account, seen.map(store.codec::encodeEvent))
            else setHead(sql, play, seat.account, newHead)
        }
        if (approved || row.request != null) clearRequest(sql, play)
        opens?.let { openRequest(sql, play, it) }
        return refresh(sql, play, history, LiveState(newHead, model), events, live, target = target, rewoundBy = account.toString())
    }

    /** What an admin's rewind did, or would do ([adminRewind]): its [outcome], and in words what the admin reads ([report]). */
    class AdminRewound(val outcome: Outcome, val report: List<String>)

    /**
     * SYS-215 (owner, 2026-12-25): the server's admin takes [play] back to just after its event [target], a game an app bug left stuck say, because of
     * [reason]. Unlike a player's [rewind] nobody is asked, nothing is judged free or not, and the events taken back stay stored as a branch nobody
     * plays on. One event, the game's record of it ([TableChange.AdminRewind]), follows [target] and starts the new line, reshuffling the libraries
     * with [reshuffle] as an undo's does (HIS-042). An open undo request closes. Every player who had seen events taken back is shown it as another
     * player's undo (HIS-108), and whoever the game then waits for is waited for anew. A result on the table is taken back only with [forceFinished].
     * Refused ([Refusal], its reason in words for the admin) when [target] is no such event of the line. Logged in full.
     */
    fun adminRewind(sql: DSLContext, play: UUID, target: String, reason: String, live: (UUID) -> Boolean, reshuffle: Boolean,
        forceFinished: Boolean): AdminRewound {
        val store = open(sql, play) ?: throw Refusal("the play has no engine history")
        val history = GameHistory(store, store.codec)
        val head = head(sql, play, store.rootId)
        if (target == store.rootId) throw Refusal("$target is the play's root, before the game's first event: the game's start is never taken back")
        if (target == head) throw Refusal("$target is already the last event of the current line: nothing to take back")
        val after = MainLine.after(history, head, target) ?: throw Refusal(if (store.node(target) == null) "the play has no event $target"
            else "event $target is on an old line, not on the current one (its last event is $head)")
        if (after.size == 1 && after.single().table.any { it is TableChange.AdminRewind })
            throw Refusal("the admin already rewound the play to $target, and nothing has happened since")
        val row = playRow(sql, play)
        val seats = seats(sql, play)
        val current = warmAt(play, history, head).model
        if (Engine.result(current.engine) != null && !forceFinished) {
            keepWarm(play, history, LiveState(head, current), head)
            throw Refusal("the game's result is on the table, waiting for the players' OKs: add --force-finished to take it back")
        }
        val report = mutableListOf<String>()
        val model = history.move(current, head, target)
        val line = row.lines + 1
        val at = model.engine.turn
        report += "Rewinds play $play from event $head to event $target: turn ${at.number}, ${at.step}"
        report += "Taken back, ${after.size} event(s), kept stored as an old line:"
        after.forEach { report += "  " + described(it) }
        report += "Line $line starts there, ${if (reshuffle) "the libraries' unknown cards reshuffled" else "the libraries kept: the game's switch for undo is off"}"
        row.request?.let { report += "Closes the undo request by ${it.by} to ${it.target}" }
        sql.update(ENGINE_PLAY).set(ENGINE_PLAY.LINES, line).set(ENGINE_PLAY.LINE_BRANCH, false).where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
        val builder = EventBuilder(model, UUID.randomUUID().toString(), target, TableChange.AdminRewind.AUTHOR)
        builder.startLine(line, reshuffle)
        builder.table(TableChange.AdminRewind(head, at.number, at.step, reason))
        val event = builder.build()
        store.append(history, event, ADMIN, model)
        for (seat in seats) {
            val index = after.indexOfFirst { it.id == seat.head }
            // A seat further back than the point keeps its place: nothing it had seen went
            if (index < 0 && seat.head != target) {
                report += "Player ${seat.account}: stays at ${seat.head}, before the point"
                continue
            }
            val seen = after.take(index + 1)
            val shows = seen.isNotEmpty() && seen.size <= MAX_TAKEN_BACK
            if (shows) undone(sql, play, seat.account, target, ADMIN, seen.map(store.codec::encodeEvent)) else setHead(sql, play, seat.account, event.id)
            report += "Player ${seat.account}: from ${seat.head} to ${if (shows) target else event.id}" + when {
                shows -> ", shown ${seen.size} event(s) going back"
                seen.isEmpty() -> ", nothing they had seen goes"
                else -> ", the ${seen.size} events they had seen too many to show going back"
            }
        }
        if (row.request != null) clearRequest(sql, play)
        val outcome = refresh(sql, play, history, LiveState(event.id, model), listOf(event), live, target = target, rewoundBy = TableChange.AdminRewind.AUTHOR)
        val pending = model.engine.pending?.decision
        report += "Then: " + (pending?.let { "${it.player.value} is asked ${it.kind}" } ?: "priority is with ${model.engine.priority.holder?.value ?: "nobody"}")
        report += "The game waits for: ${outcome.waits.filterValues { it }.keys.joinToString().ifEmpty { "nobody" }}"
        report += "Told that it is their move: ${outcome.newWaits.joinToString().ifEmpty { "nobody" }}"
        return AdminRewound(outcome, report)
    }

    /** SYS-215: the last [limit] events of [play]'s current line, oldest first, as the admin reads them to choose where to rewind to. */
    fun lastEvents(sql: DSLContext, play: UUID, limit: Int): List<String> {
        val store = open(sql, play) ?: throw Refusal("the play has no engine history")
        val head = head(sql, play, store.rootId)
        val depth = if (head == store.rootId) 0 else store.node(head)!!.depth
        val history = GameHistory(store, store.codec)
        val events = store.ancestors(head, (depth - limit).coerceAtLeast(0)).asReversed().map { it.event }
        val model = history.stateAt(events.firstOrNull()?.parentId ?: head)
        return events.map { event ->
            model.apply(event)
            "${described(event)} → turn ${model.engine.turn.number}, ${model.engine.turn.step}"
        }
    }

    /** [event] in a line for the admin and the log: its id, who made it and what it did. */
    private fun described(event: GameEvent): String {
        val inputs = event.engine?.steps.orEmpty().mapNotNull { s -> s.input?.let { "$it${if (s.assumedBy != null) " (assumed)" else ""}" } }
        val table = event.table.filter { it !is TableChange.LineMoved }.map { it.toString() }
        return "${event.id} by ${event.author}: ${(inputs + table).joinToString("; ").ifEmpty { "a new line" }.take(MAX_DESCRIBED)}"
    }

    /**
     * HIS-297 (owner, 2026-12-24): [account]'s rewind to [target] takes back only their own answer at an assumption about them, with what came of it
     * ([Rewind.standsAgain]: [left] of the events [after] the target): those events are deleted, and the line the answer had left is the main line again as it
     * was, its last event the head. The next event made there starts a new line, as after any undo. Another player's table-only events since the
     * answer are made again at that head, and an undo request of theirs that went with the line (HIS-210) is open again. [account] stands at [target];
     * another player at their own last event of the line ([Rewind.standsAt]), nothing having happened for them, but where they were shown the
     * answer their device shows it taken back first (HIS-108). [model]: the state at [target], used up. Logged in full.
     */
    private fun standsAgain(sql: DSLContext, play: UUID, history: GameHistory, store: EngineHistoryStore, account: UUID, target: String,
        after: List<GameEvent>, left: Rewind.Left.Again, model: GameModel, row: PlayRow, seats: List<SeatRow>, live: (UUID) -> Boolean,
        reshuffle: Boolean): Outcome {
        val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
        val stays = after.take(left.at)
        val gone = after.drop(left.at)
        val base = stays.lastOrNull()?.id ?: target
        val old = checkNotNull(MainLine.after(history, left.head, base)?.takeIf { it.isNotEmpty() }) { "The line up to ${left.head} doesn't follow $base" }
        val asked = store.requestLeft(gone.first().id)
        store.delete(gone.map { it.id })
        val line = row.lines + 1
        sql.update(ENGINE_PLAY).set(ENGINE_PLAY.LINES, line).set(ENGINE_PLAY.LINE_BRANCH, false).where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
        val state = history.move(model, target, left.head)
        store.raise(left.head)
        val kept = Rewind.again(state, left.head, gone, PlayerId(account.toString()), line, { UUID.randomUUID().toString() }, reshuffle = reshuffle, dropped = { event, why ->
            log.info("Rewind of play {} to {} by {}: {}'s table-only event {} doesn't stand: {}", play, target, account, event.author, event.id, why)
        }) { event -> store.append(history, event, UUID.fromString(event.author), state) }
        val events = stays + old + kept
        val newHead = kept.lastOrNull()?.id ?: left.head
        log.info("Rewind of play {} to {} by {}: their answer {} and {} event(s) after it taken back; the line of {} event(s) it had left after {} stands again " +
            "up to {}, {} table-only event(s) made again after it, line {} due ({})", play, target, account, gone.first().id, gone.size - 1, old.size, base, left.head,
            kept.size, line, if (reshuffle) "reshuffling the libraries" else "the libraries kept: the game's switch is off")
        for (seat in seats) {
            if (seat.account == account) { setHead(sql, play, account, target); continue }
            // HIS-210: their undo request, open again below, is where their local head is: that is where they asked from. Where the answer had left the line it would hold
            // the other player at the very decision they are at again
            val asks = asked?.by == seat.account.toString()
            // HIS-108, as for any undo: what they were shown of what goes stays with their seat
            val seen = if (asks) emptyList() else gone.take(gone.indexOfFirst { it.id == seat.head } + 1)
            val shows = seen.isNotEmpty() && seen.size <= MAX_TAKEN_BACK
            val to = Rewind.standsAt(PlayerId(seat.account.toString()), seat.takenBackFrom ?: seat.head, base, events)
            if (shows) undone(sql, play, seat.account, base, account, seen.map(store.codec::encodeEvent)) else setHead(sql, play, seat.account, to)
            log.info("Rewind of play {} to {} by {}: {}'s local head {} → {}{}", play, target, account, seat.account, seat.takenBackFrom ?: seat.head, if (shows) base else to, when {
                shows -> " (the undo to show first, ${seen.size} event(s) of it seen; then $to)"
                asks -> " (where their undo request was asked from; the undo isn't shown first)"
                else -> ""
            })
        }
        clearRequest(sql, play)
        if (asked != null) {
            openRequest(sql, play, asked)
            log.info("Rewind of play {} to {} by {}: the undo request by {} to {} that had gone with the line is open again", play, target, account, asked.by, asked.target)
        }
        // A repeat of a macro is over a thousand events: more than a revision is meant to carry is read from the game's head instead
        val size = events.sumOf { store.codec.encodeEvent(it).length.toLong() }
        if (size > lineSent) log.info("Rewind of play {} to {} by {}: the line standing again ({} events, {} characters) isn't sent, the devices load the game again",
            play, target, account, events.size, size)
        return refresh(sql, play, history, LiveState(newHead, state), events, live, target = target, rewoundBy = account.toString(), reload = size > lineSent, stands = true)
    }

    /**
     * HIS-115 (first turn during mulligans §3.6): [account]'s rewind to [target], inside their opening and before the other
     * player's assumed keep about them (index [at] of [after], [Rewind.reapplies]; [after] already deleted, the line counter
     * at [line]): the other player's table-only events before the keep that may stand are added again, then their line from
     * the assumed keep is made again on top of them ([Rewind.reapply]), the first event made starting the new line. Stands as
     * far as it comes out the same for them; from the first event that doesn't the rest stays taken back (with the new line
     * already started, no further one) and they are told as for a branch (LOB-116). [account]'s local head goes to where the
     * rewind landed (nothing of the other player's line shown to them, HIS-117); the other player's to the event made from
     * theirs, or, when theirs was taken back, back to the new head, remembering where it stood (HIS-106). Logged in full.
     */
    private fun rewoundReapplying(sql: DSLContext, play: UUID, history: GameHistory, store: EngineHistoryStore, account: UUID, target: String,
        after: List<GameEvent>, at: Int, model: GameModel, line: Int, seats: List<SeatRow>, closesRequest: Boolean, live: (UUID) -> Boolean,
        reshuffle: Boolean, opens: EngineRewindRequest?): Outcome {
        val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
        val me = PlayerId(account.toString())
        val r = Rewind.reapply(model, target, after, at, me, line, { UUID.randomUUID().toString() }, reshuffle = reshuffle, dropped = { event, why ->
            log.info("Rewind of play {} to {} by {}: {}'s table-only event {} doesn't stand: {}", play, target, account, event.author, event.id, why)
        }) { event -> store.append(history, event, UUID.fromString(event.author), model) }
        val again = r.reapply
        log.info("Rewind of play {} to {} by {} re-applies: {} of their event(s) taken back ({}), the other player's line of {} event(s) from {} " +
            "made again on {} (line {}): {} made, {}", play, target, account, at, after.take(at).joinToString { it.id },
            after.size - at, after[at].id, r.base, line, again.events.size,
            again.stoppedAt?.let { "taken back from ${it.id} (${again.why})" } ?: "the whole line stands")
        again.record.forEach { log.info("Rewind of play {} re-applies: {}", play, it) }
        val states = r.atBase
        for (e in again.events) {
            states.apply(e)
            store.append(history, e, UUID.fromString(e.author), states)
        }
        val made = r.standing + again.events
        val newHead = made.lastOrNull()?.id ?: target.also(store::raise)
        val gone = after.map { it.id }.toSet()
        val carried = again.events.associate { it.carriedFrom to it.id }
        for (seat in seats) {
            if (seat.account == account) {
                if (seat.head in gone || seat.head == target) setHead(sql, play, account, r.base)
                continue
            }
            if (seat.head !in gone) continue
            val to = carried[seat.head]
            if (to != null) setHead(sql, play, seat.account, to) else takeBack(sql, play, seat.account, newHead, seat.head)
            log.info("Rewind of play {} re-applies: {}'s local head {} → {}{}", play, seat.account, seat.head, to ?: newHead, if (to == null) " (taken back)" else "")
        }
        if (closesRequest) clearRequest(sql, play)
        opens?.let { openRequest(sql, play, it) }
        return refresh(sql, play, history, LiveState(newHead, model), made, live, target = target, rewoundBy = account.toString(),
            branched = again.stoppedAt != null)
    }

    /** [account] asks the other player to approve taking the main line back to just after [target] (I-D56 §10). */
    fun requestRewind(sql: DSLContext, play: UUID, account: UUID, target: String, message: String, live: (UUID) -> Boolean,
        reshuffleOnBranch: Boolean = true): Outcome? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val head = head(sql, play, store.rootId)
        val open = playRow(sql, play).request
        if (open != null) {
            // HIS-210 (owner 2026-12-12): the other player's request not reached yet, its point past an assumption about this
            // player: their own undo there is a move at their tip that differs from what was assumed, a branch. The line from
            // that assumption goes at once (the other player's moves on it and their request with it, whatever becomes of
            // this one), as a rewind to just before it by this player; this request is then the one open
            val seats = seats(sql, play)
            val heads = seats.associate { PlayerId(it.account.toString()) to it.head }
            val branch = Acceptance.undoBranch(history, head, PlayerId(account.toString()), heads, open)
            val log = org.slf4j.LoggerFactory.getLogger(EngineGames::class.java)
            if (branch == null) {
                log.info("Undo request by {} in play {} to {} refused: the undo request by {} to {} asked from {} is open and this player's head {} " +
                    "isn't before an assumption about them that it lies past", account, play, target, open.by, open.target, heads[PlayerId(open.by)],
                    heads[PlayerId(account.toString())])
                throw Refusal("rewindRequested")
            }
            if (MainLine.after(history, branch.parentId, target)?.isNotEmpty() != true) throw Refusal("inapplicable")
            log.info("Undo request by {} in play {} to {} branches before the undo request by {} to {} (asked from {}) was reached: the line of {} " +
                "event(s) from the assumption {} about them ({}) on {} goes with that request at once, this one opens", account, play, target,
                open.by, open.target, heads[PlayerId(open.by)], MainLine.after(history, head, branch.parentId)?.size, branch.id, branch.assumed?.input,
                branch.parentId)
            return rewind(sql, play, account, branch.parentId, live, approved = true, reshuffle = reshuffleOnBranch, branch = true,
                opens = EngineRewindRequest(account.toString(), target, message))
        }
        if (MainLine.after(history, head, target)?.isNotEmpty() != true) throw Refusal("inapplicable")
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Undo request by {} in play {} to {} from head {}", account, play, target, head)
        openRequest(sql, play, EngineRewindRequest(account.toString(), target, message))
        return refresh(sql, play, history, warmAt(play, history, head), emptyList(), live)
    }

    private fun openRequest(sql: DSLContext, play: UUID, request: EngineRewindRequest) {
        sql.update(ENGINE_PLAY).set(ENGINE_PLAY.REWIND_BY, UUID.fromString(request.by)).set(ENGINE_PLAY.REWIND_TARGET, UUID.fromString(request.target))
            .set(ENGINE_PLAY.REWIND_MESSAGE, request.message).where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
    }

    /** The other player's answer to [play]'s open undo request: accepted, it rewinds (its new line reshuffling the libraries
     * with [reshuffle], the game's "Reshuffle libraries on undo", HIS-042); declined, it closes. */
    fun answerRewind(sql: DSLContext, play: UUID, account: UUID, accept: Boolean, live: (UUID) -> Boolean, reshuffle: Boolean = true): Outcome? {
        val store = open(sql, play) ?: return null
        val request = playRow(sql, play).request ?: throw Refusal("inapplicable")
        if (request.by == account.toString()) throw Refusal("otherPlayerRequired")
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Undo request by {} in play {} to {} {} by {}", request.by, play, request.target,
            if (accept) "accepted" else "declined", account)
        if (accept) return rewind(sql, play, UUID.fromString(request.by), request.target, live, approved = true, reshuffle = reshuffle)
        clearRequest(sql, play)
        val history = GameHistory(store, store.codec)
        return refresh(sql, play, history, warmAt(play, history, head(sql, play, store.rootId)), emptyList(), live)
    }

    /** The requester takes their open undo request back. */
    fun cancelRewind(sql: DSLContext, play: UUID, account: UUID, live: (UUID) -> Boolean): Outcome? {
        val store = open(sql, play) ?: return null
        val request = playRow(sql, play).request ?: throw Refusal("inapplicable")
        if (request.by != account.toString()) throw Refusal("accessDenied")
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info("Undo request by {} in play {} to {} cancelled", account, play, request.target)
        clearRequest(sql, play)
        val history = GameHistory(store, store.codec)
        return refresh(sql, play, history, warmAt(play, history, head(sql, play, store.rootId)), emptyList(), live)
    }

    /** [play]'s state at the main line's head for [viewer]'s device to load (warm when it can be), with the local heads,
     * the viewer's own settings, each player's response mode, the open undo request and the line counter; and whose move it is for the viewer
     * (account id: theirs when they have a next stop, else the other player's when they have one; null once over). */
    fun snapshot(sql: DSLContext, play: UUID, viewer: UUID): Pair<EngineSnapshot, String?>? {
        val (store, head, row, seats) = opened(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        val state = warmAt(play, history, head)
        synchronized(warm) { warm[play] = state }
        // I-D56 §7: from the earliest local head (behind the head, else the head), its state and the events after it; and,
        // as a device that kept the game open holds them (GameDevice.KEPT_EVENTS), the line's events before it (owner
        // problem report KWKB3Y, HIS-084: else a device that opened the game knew none of the player's earlier actions,
        // and Undo said there was nothing to undo)
        // Macros (owner 2026-12-23): and from the start of a repeat a player may still go back in ([StepBack.start])
        val repeats = seats.mapNotNull { StepBack.start(history, it.head, PlayerId(it.account.toString())) }
        val earliest = (seats.map { it.head } + repeats).mapNotNull { at -> MainLine.after(history, head, at)?.let { at to it.size } }
            .maxByOrNull { it.second }?.first ?: head
        val depth = if (earliest == store.rootId) 0 else store.node(earliest)?.depth ?: 0
        // Early in a game the window starts at the root, before the game's first event, which a device loads as any other
        // window (e2e OpeningKeepTest; it once stopped at the first event, until the table's playback delay after the event
        // at the local head was found to hold the opening back)
        val start = store.ancestors(earliest, (depth - GameDevice.KEPT_EVENTS).coerceAtLeast(0)).lastOrNull()?.event?.parentId ?: earliest
        val after = MainLine.after(history, head, start).orEmpty()
        org.slf4j.LoggerFactory.getLogger(EngineGames::class.java).info(
            "Snapshot of play {} for {}: window from {} to head {} ({} events): the earliest local head {} at depth {}{}, at most {} events before it",
            play, viewer, if (start == store.rootId) "the root" else start, head, after.size, earliest, depth,
            seats.firstOrNull { it.head == earliest }?.let { " (${it.account}'s)" } ?: if (earliest in repeats) " (where a repeat a player may go back in began)"
                else " (the head)", GameDevice.KEPT_EVENTS)
        val base = if (after.isEmpty()) null else store.codec.encodeModel(stateAtLocalHead(history, state, start, after))
        val seat = seats.singleOrNull { it.account == viewer }
        // HIS-106: what of the discarded line the viewer had been shown, when another player's branch took it back (HIS-115:
        // from the old event its branch point was made again from, when a re-apply took it back)
        val takenBack = seat?.takenBackFrom?.let { from -> MainLine.after(history, from, seat.head)
            ?: store.node(seat.head)?.event?.carriedFrom?.let { old -> MainLine.after(history, from, old) } }
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_TAKEN_BACK && seat.head != head }.orEmpty().map(store.codec::encodeEvent)
        // HIS-108: or what of it the other player's undo took back (deleted from the line, kept with the seat)
        val undone = seat?.undone?.takeIf { seat.undoneBy != null }.orEmpty()
        return EngineSnapshot(store.codec.encodeDefinitions(), store.rootId, head, store.codec.encodeModel(state.model),
            seats.associate { it.account.toString() to it.head }, seat?.settings, row.request, row.lines,
            start.takeIf { after.isNotEmpty() }, base, after.map(store.codec::encodeEvent), takenBack.ifEmpty { undone },
            seats.associate { it.account.toString() to it.settings.mode },
            undoneBy = seat?.undoneBy?.takeIf { takenBack.isEmpty() && undone.isNotEmpty() },
            assumes = seats.associate { it.account.toString() to it.settings.assume }, lineBranch = row.lineBranch,
            autoplays = seats.associate { it.account.toString() to it.settings.autoplay }) to
            attention(seats, viewer)
    }

    /**
     * HIS-111, HIS-099 (owner 2026-11-07: the timeline and the Undo dialog reach the game's first event): the page of
     * [play]'s main line ending at its event [through] ([GameHistory.page]: the checkpoint above it and at most
     * [GameHistory.CHECKPOINT_EVERY] events, however long the game); null when [play] isn't played as engine state;
     * refused ("inapplicable") when [through] isn't on the main line (a discarded line is shown to nobody). Nothing past
     * the head is read, and a device holds everything up to the head anyway (I-D56 §7, I-D27).
     */
    fun historyPage(sql: DSLContext, play: UUID, through: String): org.asyncttwiz.protocol.EngineHistoryPage? {
        val store = open(sql, play) ?: return null
        val history = GameHistory(store, store.codec)
        return history.page(head(sql, play, store.rootId), through) ?: throw Refusal("inapplicable")
    }

    /** Whose move [play] is for [viewer] (TRN-058, I-D57): null when it isn't an engine play or it waits for nobody. */
    fun attentionFor(sql: DSLContext, play: UUID, viewer: UUID): String? =
        if (!mayExist(sql) || open(sql, play) == null) null else attention(seats(sql, play), viewer)

    /**
     * Whether each player of [play] has the move (the game waits for them, TRN-058) and their last-activity time
     * (I-D56 §7), as stored after its last change: for a revision that changes nothing of the engine's (chat, the start) to carry as an engine revision does; null
     * when [play] isn't played as engine state.
     */
    fun moves(sql: DSLContext, play: UUID): EngineUpdate? {
        if (!mayExist(sql)) return null
        val seats = seats(sql, play).takeIf { it.isNotEmpty() } ?: return null
        val heads = seats.filter { it.nextStopAt == null }.map { UUID.fromString(it.head) }
        val times = if (heads.isEmpty()) emptyMap() else sql.select(ENGINE_EVENT.ID, ENGINE_EVENT.CREATED_AT).from(ENGINE_EVENT)
            .where(ENGINE_EVENT.PLAY_ID.eq(play)).and(ENGINE_EVENT.ID.`in`(heads)).fetch().associate { it.value1()!!.toString() to it.value2()!! }
        return EngineUpdate(moves = seats.associate { it.account.toString() to it.waited },
            activity = seats.mapNotNull { seat -> (seat.nextStopAt ?: times[seat.head])?.let { seat.account.toString() to it.toInstant().toString() } }.toMap())
    }

    /** Whether the game waits for each player of [play] (I-D57), as stored after its last change; null when [play] isn't
     * played as engine state. */
    fun waits(sql: DSLContext, play: UUID): Map<String, Boolean>? {
        if (!mayExist(sql)) return null
        return seats(sql, play).takeIf { it.isNotEmpty() }?.associate { it.account.toString() to it.waited }
    }

    /** TRN-058 (I-D57): the viewer when the game waits for them, else the other player when it waits for them. */
    private fun attention(seats: List<SeatRow>, viewer: UUID): String? =
        seats.firstOrNull { it.account == viewer && it.waited }?.account?.toString()
            ?: seats.firstOrNull { it.waited }?.account?.toString()

    /** The warm state at [head], or the state there from a checkpoint (the warm one taken out). */
    private fun warmAt(play: UUID, history: GameHistory, head: String): LiveState {
        val live = take(play)
        return if (live?.at == head) live else LiveState(head, history.stateAt(head))
    }

    /**
     * After every change: each player's next stop with their own mode (I-D56 §7), stored with its time (the event at
     * their stop: the assumed input waiting for them, or the head's event for a real wait); a real wait going on across
     * table-only events (the other player arranging cards, early answers) is the same wait, kept with its time and not
     * notified again (§18.11); a new real wait at the head of a player who isn't live counts as an async round (§15);
     * each player's last-activity time (their next stop's, else their local head's: nothing past it, §7); the outcome for
     * the caller. [only]: the change was that player's own (their local head or settings), so only their seat is
     * worked out again.
     */
    private fun refresh(sql: DSLContext, play: UUID, history: GameHistory, state: LiveState, events: List<GameEvent>, live: (UUID) -> Boolean,
        target: String? = null, confirmed: String? = null, branched: Boolean = false, rewoundBy: String? = null, only: UUID? = null,
        alias: Pair<String, String>? = null, steppedBack: String? = null, reload: Boolean = false, stands: Boolean = false): Outcome {
        val head = state.at
        val seats = seats(sql, play)
        val row = playRow(sql, play)
        val newStops = mutableSetOf<String>()
        val moves = mutableMapOf<String, Boolean>()
        val stops = mutableMapOf<SeatRow, String?>()
        val found = mutableMapOf<SeatRow, NextStop.Stop?>()
        val waits = mutableMapOf<SeatRow, Boolean>()
        val resume = mutableMapOf<SeatRow, String?>()
        // The seats whose only stop is answering the open undo request or result suggestion
        val requested = mutableSetOf<SeatRow>()
        // I-D57 (TRN-058): the player whose open undo request (switchreview #12) or result suggestion (TRN-047, TRN-049:
        // it locks the game for both) waits for the other player's answer
        val asker = row.request?.by ?: state.model.table.suggestion?.by?.value
        for (seat in seats) {
            // A change of [only]'s own (their local head, their settings) can't move the other player's next stop, wait
            // or resume point (each is worked out from the head, that player's own local head and settings, and the open
            // request, none of which changed): theirs stay as stored. A seat stored before resume points were (V60) is
            // worked out anyway.
            if (only != null && seat.account != only && seat.resumeAt != null) {
                if (checkSkipped) work(history, state, seat, asker, row.request).let { w ->
                    check(w.stopId == seat.nextStop && w.waits == seat.waited && w.resume == seat.resumeAt) {
                        "The seat of ${seat.account} left as stored differs from working it out" }
                }
                stops[seat] = seat.nextStop
                waits[seat] = seat.waited
                resume[seat] = seat.resumeAt
                moves[seat.account.toString()] = seat.waited
                continue
            }
            seatsWorkedOut.incrementAndGet()
            val work = work(history, state, seat, asker, row.request)
            if (work.requested) requested += seat
            resume[seat] = work.resume
            found[seat] = work.stop
            waits[seat] = work.waits
            stops[seat] = work.stopId
            if (work.stopId != seat.nextStop && work.stop != null) newStops += seat.account.toString()
            // TRN-058, LOB-022, LOB-024 (I-D57): the move is the player the game really waits for, as notifications have it
            moves[seat.account.toString()] = work.waits
        }
        // The times of the new stops and of the local heads, in one read
        val wanted = (stops.filter { (seat, id) -> id != seat.nextStop }.values.filterNotNull() + seats.map { it.head })
            .filter { it != history.store.rootId }.map(UUID::fromString).distinct()
        val times = if (wanted.isEmpty()) emptyMap() else sql.select(ENGINE_EVENT.ID, ENGINE_EVENT.CREATED_AT).from(ENGINE_EVENT)
            .where(ENGINE_EVENT.PLAY_ID.eq(play)).and(ENGINE_EVENT.ID.`in`(wanted)).fetch().associate { it.value1()!!.toString() to it.value2()!! }
        val stopTimes = mutableMapOf<String, java.time.OffsetDateTime>()
        val activity = mutableMapOf<String, String>()
        for (seat in seats) {
            val stopId = stops[seat]
            val time = if (stopId == seat.nextStop) seat.nextStopAt
                else if (seat in requested) java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                else stopId?.let { times[it] }
            // One statement for whatever of the seat changed (I-D57: whether the game waits for them, their resume point)
            if (stopId != seat.nextStop || waits[seat] != seat.waited || resume[seat] != seat.resumeAt)
                sql.update(ENGINE_SEAT).set(ENGINE_SEAT.NEXT_STOP, stopId?.let(UUID::fromString)).set(ENGINE_SEAT.NEXT_STOP_AT, time)
                    .set(ENGINE_SEAT.WAITED, waits[seat]).set(ENGINE_SEAT.RESUME_AT, resume[seat])
                    .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(seat.account)).execute()
            if (stopId != seat.nextStop) {
                // §15: a wait for this player's real input begins at the head while they aren't live (not one going on
                // across the other player's table-only events)
                val stop = found[seat]
                val waited = seat.nextStop?.let { history.store.node(it)?.event?.assumed == null } == true
                if (stop != null && stop.event == null && !waited && seat !in requested && !live(seat.account))
                    round(sql, play, seat.account, stop.at, kind(state.model, PlayerId(seat.account.toString())))
            }
            time?.let { stopTimes[seat.account.toString()] = it }
            (time ?: times[seat.head])?.let { activity[seat.account.toString()] = it.toInstant().toString() }
        }
        // The game history's mulligans (§1.2): kept while the engine still logs them (its first two turns)
        val engine = state.model.engine
        val mulligans = if (engine.turn.number <= 1) loggedMulligans(engine) else seats.associate { it.account.toString() to it.mulligans }
        for (seat in seats) {
            val count = mulligans[seat.account.toString()] ?: 0
            if (count != seat.mulligans) sql.update(ENGINE_SEAT).set(ENGINE_SEAT.MULLIGANS, count)
                .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(seat.account)).execute()
        }
        val result = Engine.result(engine)
        val conceded = events.flatMap { e -> e.engine?.steps.orEmpty().mapNotNull { (it.input as? Input.Concede)?.player } }.firstOrNull()
        // TRN-065 (owner 2026-11-09): an accepted suggestion ends the play at once, as a concession does; a result the
        // rules gave once both players' OKs stand on it
        val agreed = events.any { e -> e.engine?.steps.orEmpty().any { it.input is Input.AgreedResult } }
        val table = state.model.table
        val ended = result != null && (conceded != null || agreed ||
            seats.all { PlayerId(it.account.toString()) in table.resultOks })
        val agreement = if (ended && conceded == null) agreement(history, head) else null
        return Outcome(play, if (reload) emptyList() else events.map(history.codec::encodeEvent), state, target, confirmed, ended,
            seats.associate { it.account.toString() to it.head }, moves, newStops, row.request, row.lines, stopTimes, activity,
            history.store as? EngineHistoryStore, branched,
            if (ended) record(result, conceded, agreement?.first, seats.map { it.account.toString() }) else null,
            seats.filter { it.nextStop != null && stops[it] == null }.map { it.account.toString() }.toSet(),
            ready(state.model.engine, events, seats),
            seats.associate { it.account.toString() to (waits[it] == true) },
            // A wait that goes on across the other player's table-only events keeps its stop: not new (§18.11)
            seats.filter { waits[it] == true && (!it.waited || stops[it] != it.nextStop) }.map { it.account.toString() }.toSet(),
            seats.filter { it.waited && waits[it] != true }.map { it.account.toString() }.toSet(), rewoundBy,
            seats.associate { it.account.toString() to it.settings.mode },
            seats.associate { it.account.toString() to it.settings.assume },
            if (ended) MatchFacts.of(engine, result, conceded, agreement, mulligans) else null, alias, row.lineBranch,
            seats.associate { it.account.toString() to it.settings.autoplay }, steppedBack, reload, stands)
    }

    /** Each player's mulligans taken in the opening (CR 103.5), from the engine's log of this and last turn. */
    private fun loggedMulligans(engine: arcanum.engine.state.GameState): Map<String, Int> = engine.players.associate { p ->
        p.id.value to (arcanum.engine.Inspect.events(engine).mapNotNull { ((it.change as? arcanum.engine.change.Change.Happened)?.event as?
            arcanum.engine.change.GameEvent.Mulliganed)?.takeIf { m -> m.player == p.id }?.count }.maxOrNull() ?: 0)
    }

    /** What [refresh] works out for one seat: its next stop (and whether answering the open undo request or result
     * suggestion is all of it: [requested]), whether the game waits for the player, the stop to store and the resume point. */
    private class SeatWork(val stop: NextStop.Stop?, val requested: Boolean, val waits: Boolean, val stopId: String?, val resume: String)

    private fun work(history: GameHistory, state: LiveState, seat: SeatRow, asker: String?, request: EngineRewindRequest?): SeatWork {
        val head = state.at
        val player = PlayerId(seat.account.toString())
        val after = MainLine.after(history, head, seat.head) ?: emptyList()
        val model = stateAtLocalHead(history, state, seat.head, after)
        // I-D57: the point a notification names: the player's own local head, never the head (before NextStop uses it up)
        val resume = GameWire.json.encodeToString(org.asyncttwiz.protocol.ResumePoint.serializer(),
            org.asyncttwiz.protocol.game.ResumePoints.of(model.engine, player))
        var requested = false
        // switchreview #12 (owner to confirm): an open undo request is the other player's move, notified like one;
        // the requester waits (or cancels) meanwhile (§10)
        val stop = when {
            request?.by == seat.account.toString() -> null
            asker != null && asker != seat.account.toString() -> NextStop.of(model, seat.head, after, player, seat.settings.mode)
                ?: NextStop.Stop(head, null).also { requested = true }
            else -> NextStop.of(model, seat.head, after, player, seat.settings.mode)
        }
        val stored = seat.nextStop
        val same = stop != null && stop.event == null && stored != null &&
            MainLine.after(history, head, stored)?.all { it.engine == null } == true
        // I-D57: the asker of an open undo request or result suggestion waits for the other player's answer
        val waits = stop != null && (if (asker != null) asker != seat.account.toString()
            else NextStop.waitsFor(state.model.engine, player, stop))
        return SeatWork(stop, requested, waits, if (same) stored else stop?.let { it.event ?: it.at }, resume)
    }

    /**
     * Who agreed the result at the main line's [head] (I-D56 §11), and the reason of the suggestion they accepted: the author of the result's own event when it holds the
     * agreement ([Input.AgreedResult]), read back from the head to its last engine event (an accepted suggestion ends the
     * play at once, TRN-065, so that is normally the head itself).
     */
    private fun agreement(history: GameHistory, head: String): Pair<String, String>? {
        var at = head
        while (at != history.store.rootId) {
            val event = history.store.node(at)?.event ?: return null
            val engine = event.engine
            // The accepting event also clears the suggestion it answered: its reason (TRN-046) is the agreement's
            if (engine != null) return if (engine.steps.none { it.input is Input.AgreedResult }) null else event.author to
                event.table.firstNotNullOfOrNull { (it as? TableChange.Suggestion)?.before?.note }.orEmpty()
            at = event.parentId
        }
        return null
    }

    /**
     * LOB-114: the players whose own opening declaration is still open on [state] (turn 0) while the other player kept by
     * their own real input in [events] ("<opponent> is ready").
     */
    private fun ready(state: arcanum.engine.state.GameState, events: List<GameEvent>, seats: List<SeatRow>): Set<String> {
        if (state.turn.number != 0) return emptySet()
        val keep = arcanum.engine.decision.Answer.Option("Keep")
        return seats.map { it.account.toString() }.filter { account ->
            val player = PlayerId(account)
            val open = state.pending?.decision?.player == player || NextStop.declares(state, player)
            open && events.any { e -> e.author != account && e.engine?.steps.orEmpty().any { step -> step.assumedBy == null &&
                ((step.input as? Input.SetupAnswer)?.answer == keep || (step.input as? Input.Answer)?.answer == keep) } }
        }.toSet()
    }

    /**
     * The ended play's result as the game-over notice reads it (LOB-111), in the form an accepted suggestion had: a
     * concession is its author's own LOSS; an agreed result is the suggestion's author's (the other player than the one
     * who agreed, I-D56 §11) from their side; the rules' result is byRules, told from each recipient's side.
     */
    private fun record(result: arcanum.engine.setup.GameResult, conceded: PlayerId?, agreedBy: String?, players: List<String>):
        org.asyncttwiz.protocol.ResultSuggestion {
        val id = UUID.randomUUID().toString()
        val winner = (result as? arcanum.engine.setup.GameResult.Won)?.winner?.value
        fun from(author: String) = when (winner) { null -> org.asyncttwiz.protocol.SuggestedResult.DRAW; author -> org.asyncttwiz.protocol.SuggestedResult.WIN
            else -> org.asyncttwiz.protocol.SuggestedResult.LOSS }
        if (conceded != null) return org.asyncttwiz.protocol.ResultSuggestion(id, conceded.value, org.asyncttwiz.protocol.SuggestedResult.LOSS)
        if (agreedBy != null) players.firstOrNull { it != agreedBy }?.let { author ->
            return org.asyncttwiz.protocol.ResultSuggestion(id, author, from(author)) }
        val author = winner ?: players.first()
        return org.asyncttwiz.protocol.ResultSuggestion(id, author, from(author), byRules = true)
    }

    /** The state at a local head [localHead] behind the head ([after] the events between): the head's state copied and
     * the events taken back, or from a checkpoint. At the head, the head's own state ([NextStop.of] applies nothing to it
     * then). */
    private fun stateAtLocalHead(history: GameHistory, state: LiveState, localHead: String, after: List<GameEvent>): GameModel {
        if (after.isEmpty()) return state.model
        // Table-only events are cheap to take back; only engine events count against the bound
        if (after.count { it.engine != null } > history.every) return history.stateAt(localHead)
        val model = state.model.copy()
        for (event in after.asReversed()) {
            model.revert(event)
            if (model.stale) return history.stateAt(localHead)
        }
        return model
    }

    /** The kind of the wait for [player] at the head (§15). */
    private fun kind(model: GameModel, player: PlayerId): String {
        val s = model.engine
        val d = s.pending?.decision
        return when {
            d != null && s.turn.number == 0 -> "keep"
            d != null -> "choice"
            org.asyncttwiz.protocol.game.Stops.stop(s, player) -> "stop"
            org.asyncttwiz.protocol.game.Attention.declarationsBy(s, player).any { it is Input.DeclareBlockers } -> "blocks"
            org.asyncttwiz.protocol.game.Stops.pause(s, player) -> "pause"
            else -> "priority"
        }
    }

    private fun round(sql: DSLContext, play: UUID, account: UUID, at: String, kind: String) {
        val ordinal = (sql.select(DSL.max(ENGINE_ASYNC_ROUND.ORDINAL)).from(ENGINE_ASYNC_ROUND).where(ENGINE_ASYNC_ROUND.PLAY_ID.eq(play))
            .fetchOne(0, Long::class.java) ?: 0L) + 1
        sql.insertInto(ENGINE_ASYNC_ROUND).set(ENGINE_ASYNC_ROUND.PLAY_ID, play).set(ENGINE_ASYNC_ROUND.ORDINAL, ordinal)
            .set(ENGINE_ASYNC_ROUND.ACCOUNT_ID, account).set(ENGINE_ASYNC_ROUND.EVENT_ID, UUID.fromString(at))
            .set(ENGINE_ASYNC_ROUND.KIND, kind).execute()
    }

    /** The async rounds logged for [play] (§15): account and kind, in order. */
    fun rounds(sql: DSLContext, play: UUID): List<Pair<String, String>> =
        sql.select(ENGINE_ASYNC_ROUND.ACCOUNT_ID, ENGINE_ASYNC_ROUND.KIND).from(ENGINE_ASYNC_ROUND).where(ENGINE_ASYNC_ROUND.PLAY_ID.eq(play))
            .orderBy(ENGINE_ASYNC_ROUND.ORDINAL).fetch { it.value1().toString() to it.value2()!! }

    internal data class PlayRow(val lines: Int, val request: EngineRewindRequest?,
        /** HIS-042: the line counter's line is a branch's (HIS-194), not an undo's ([EngineSnapshot.lineBranch]). */
        val lineBranch: Boolean = false)

    /** What reading [play]'s head needs: its history store, the main line's head, its row and its seats. */
    internal data class Opened(val store: EngineHistoryStore, val head: String, val row: PlayRow, val seats: List<SeatRow>)

    /**
     * [open], [head], [playRow] and [seats] in one statement (opening a game reads them all): the play's row (its
     * definitions only when no earlier request kept them), its newest event and its seats; null when [play] isn't played
     * as engine state.
     */
    internal fun opened(sql: DSLContext, play: UUID): Opened? {
        val shared = synchronized(plays) { plays[play] }
        val definitions = if (shared == null) ENGINE_PLAY.DEFINITIONS else DSL.inline(null, String::class.java).`as`("definitions")
        val newest = DSL.field(DSL.select(ENGINE_EVENT.ID).from(ENGINE_EVENT).where(ENGINE_EVENT.PLAY_ID.eq(ENGINE_PLAY.PLAY_ID))
            .orderBy(ENGINE_EVENT.ORDINAL.desc()).limit(1)).`as`("head")
        val rows = sql.select(ENGINE_PLAY.ROOT_ID, definitions, ENGINE_PLAY.LINES, ENGINE_PLAY.REWIND_BY, ENGINE_PLAY.REWIND_TARGET,
            ENGINE_PLAY.REWIND_MESSAGE, ENGINE_PLAY.LINE_BRANCH, newest, ENGINE_SEAT.ACCOUNT_ID, ENGINE_SEAT.LOCAL_HEAD, ENGINE_SEAT.SETTINGS, ENGINE_SEAT.NEXT_STOP,
            ENGINE_SEAT.NEXT_STOP_AT, ENGINE_SEAT.WAITED, ENGINE_SEAT.RESUME_AT, ENGINE_SEAT.TAKEN_BACK_FROM, ENGINE_SEAT.MULLIGANS,
            ENGINE_SEAT.UNDONE_EVENTS, ENGINE_SEAT.UNDONE_BY)
            .from(ENGINE_PLAY).leftJoin(ENGINE_SEAT).on(ENGINE_SEAT.PLAY_ID.eq(ENGINE_PLAY.PLAY_ID))
            .where(ENGINE_PLAY.PLAY_ID.eq(play)).orderBy(ENGINE_SEAT.ACCOUNT_ID).fetch()
        val first = rows.firstOrNull() ?: return null
        val store = EngineHistoryStore.of(sql, play, first[ENGINE_PLAY.ROOT_ID]!!.toString(), first[definitions], shared)
        synchronized(plays) { plays[play] = store.cache }
        val row = PlayRow(first[ENGINE_PLAY.LINES]!!, first[ENGINE_PLAY.REWIND_BY]?.let {
            EngineRewindRequest(it.toString(), first[ENGINE_PLAY.REWIND_TARGET]!!.toString(), first[ENGINE_PLAY.REWIND_MESSAGE].orEmpty()) }, first[ENGINE_PLAY.LINE_BRANCH]!!)
        val seats = rows.filter { it[ENGINE_SEAT.ACCOUNT_ID] != null }.map { r ->
            SeatRow(r[ENGINE_SEAT.ACCOUNT_ID]!!, r[ENGINE_SEAT.LOCAL_HEAD]!!.toString(),
                GameWire.json.decodeFromString(PlaySettings.serializer(), r[ENGINE_SEAT.SETTINGS]!!), r[ENGINE_SEAT.NEXT_STOP]?.toString(),
                r[ENGINE_SEAT.NEXT_STOP_AT], r[ENGINE_SEAT.WAITED]!!, r[ENGINE_SEAT.RESUME_AT], r[ENGINE_SEAT.TAKEN_BACK_FROM]?.toString(),
                r[ENGINE_SEAT.MULLIGANS]!!, undoneEvents(r[ENGINE_SEAT.UNDONE_EVENTS]), r[ENGINE_SEAT.UNDONE_BY]?.toString())
        }
        return Opened(store, first[newest]?.toString() ?: store.rootId, row, seats)
    }

    internal fun playRow(sql: DSLContext, play: UUID): PlayRow {
        val row = sql.select(ENGINE_PLAY.LINES, ENGINE_PLAY.REWIND_BY, ENGINE_PLAY.REWIND_TARGET, ENGINE_PLAY.REWIND_MESSAGE, ENGINE_PLAY.LINE_BRANCH).from(ENGINE_PLAY)
            .where(ENGINE_PLAY.PLAY_ID.eq(play)).fetchSingle()
        return PlayRow(row.value1()!!, row.value2()?.let { EngineRewindRequest(it.toString(), row.value3()!!.toString(), row.value4().orEmpty()) }, row.value5()!!)
    }

    private fun clearRequest(sql: DSLContext, play: UUID) {
        sql.update(ENGINE_PLAY).setNull(ENGINE_PLAY.REWIND_BY).setNull(ENGINE_PLAY.REWIND_TARGET).setNull(ENGINE_PLAY.REWIND_MESSAGE)
            .where(ENGINE_PLAY.PLAY_ID.eq(play)).execute()
    }

    internal fun seats(sql: DSLContext, play: UUID): List<SeatRow> =
        sql.select(ENGINE_SEAT.ACCOUNT_ID, ENGINE_SEAT.LOCAL_HEAD, ENGINE_SEAT.SETTINGS, ENGINE_SEAT.NEXT_STOP, ENGINE_SEAT.NEXT_STOP_AT,
            ENGINE_SEAT.WAITED, ENGINE_SEAT.RESUME_AT, ENGINE_SEAT.TAKEN_BACK_FROM, ENGINE_SEAT.MULLIGANS, ENGINE_SEAT.UNDONE_EVENTS,
            ENGINE_SEAT.UNDONE_BY)
            .from(ENGINE_SEAT).where(ENGINE_SEAT.PLAY_ID.eq(play)).orderBy(ENGINE_SEAT.ACCOUNT_ID).fetch { r ->
                SeatRow(r.value1()!!, r.value2()!!.toString(), GameWire.json.decodeFromString(PlaySettings.serializer(), r.value3()!!),
                    r.value4()?.toString(), r.value5(), r.value6()!!, r.value7(), r.value8()?.toString(), r.value9()!!,
                    undoneEvents(r.value10()), r.value11()?.toString())
            }

    private val undoneList = kotlinx.serialization.builtins.ListSerializer(String.serializer())
    private fun undoneEvents(json: String?): List<String> = json?.let { GameWire.json.decodeFromString(undoneList, it) }.orEmpty()

    private fun setHead(sql: DSLContext, play: UUID, account: UUID, event: String) {
        sql.update(ENGINE_SEAT).set(ENGINE_SEAT.LOCAL_HEAD, UUID.fromString(event)).setNull(ENGINE_SEAT.TAKEN_BACK_FROM)
            .setNull(ENGINE_SEAT.UNDONE_EVENTS).setNull(ENGINE_SEAT.UNDONE_BY)
            .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(account)).execute()
    }

    /** HIS-106: another player's branch at [branchPoint] discarded [account]'s local head [from]: it falls back to the
     * branch point and remembers [from] ([SeatRow.takenBackFrom]). */
    private fun takeBack(sql: DSLContext, play: UUID, account: UUID, branchPoint: String, from: String) {
        sql.update(ENGINE_SEAT).set(ENGINE_SEAT.LOCAL_HEAD, UUID.fromString(branchPoint)).set(ENGINE_SEAT.TAKEN_BACK_FROM, UUID.fromString(from))
            .setNull(ENGINE_SEAT.UNDONE_EVENTS).setNull(ENGINE_SEAT.UNDONE_BY)
            .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(account)).execute()
    }

    /** HIS-108: [by]'s undo to just after [target] deleted [seen] (encoded, oldest first), which [account] had been shown:
     * their local head goes to the undo's point, and the seat keeps [seen] and [by] for a device opening the game later
     * ([SeatRow.undone]). */
    private fun undone(sql: DSLContext, play: UUID, account: UUID, target: String, by: UUID, seen: List<String>) {
        sql.update(ENGINE_SEAT).set(ENGINE_SEAT.LOCAL_HEAD, UUID.fromString(target)).setNull(ENGINE_SEAT.TAKEN_BACK_FROM)
            .set(ENGINE_SEAT.UNDONE_EVENTS, GameWire.json.encodeToString(undoneList, seen)).set(ENGINE_SEAT.UNDONE_BY, by)
            .where(ENGINE_SEAT.PLAY_ID.eq(play)).and(ENGINE_SEAT.ACCOUNT_ID.eq(account)).execute()
    }

    /** The main line's head: the event the server accepted last (a branch or a rewind's new line becomes the main
     * line), else the root. */
    internal fun head(sql: DSLContext, play: UUID, rootId: String): String =
        sql.select(ENGINE_EVENT.ID).from(ENGINE_EVENT).where(ENGINE_EVENT.PLAY_ID.eq(play)).orderBy(ENGINE_EVENT.ORDINAL.desc()).limit(1)
            .fetchOne(ENGINE_EVENT.ID)?.toString() ?: rootId
}
