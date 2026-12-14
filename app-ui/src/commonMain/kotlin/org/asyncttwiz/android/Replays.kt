package org.asyncttwiz.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.asyncttwiz.appui.ExecutorService
import org.asyncttwiz.appui.executeSuspending
import org.asyncttwiz.protocol.EngineHistoryPage
import org.asyncttwiz.protocol.MatchRecord
import org.asyncttwiz.protocol.MatchReplay
import kotlin.concurrent.Volatile

/**
 * The replay open over the screen it was opened from (HIS-265, personal UI): the [record] watched, from [from] (for the log),
 * by [me]; its engine [game] once loaded ([failed]: the read failed, Retry reads it again).
 */
class ReplayView(val record: MatchRecord, val me: String, val from: String, val game: EngineGame? = null,
    val failed: Boolean = false, val replay: MatchReplay? = null) {
    /** The other player (HIS-266's "vs <opponent>"). */
    val opponent: String get() = record.opponent(me)?.account?.username ?: "the other player"
    /** The board centre's label (HIS-266). */
    val label: String get() = "Replay · ${record.gameName} · vs $opponent"
}

/**
 * Replays of finished matches (owner, 2026-11-29, HIS-260–HIS-268): opens a match's replay as an engine game of its own
 * ([EngineGame], [org.asyncttwiz.protocol.EngineSnapshot.replay]): read once from the server with the line's last events,
 * its older pages read as the timeline asks for them (HIS-172), never connected to a game's stream and never sending
 * anything. Each open, load, page, seat swap, close and failure is logged with the match's id (owner rule, 2026-11-09).
 */
class ReplayController(private val api: Lobbies, private val credential: () -> String?,
    private val worker: ExecutorService, private val post: (() -> Unit) -> Unit,
    private val engineWorker: EngineWorker = EngineWorker.Background,
    private val namedCards: org.asyncttwiz.protocol.game.NamedCards = org.asyncttwiz.protocol.game.NamedCards.NONE,
    /** The browser's engine Web Worker channel, where a replay's device then lives (null: on [engineWorker]). */
    private val devices: () -> DeviceChannel? = { EngineBoundary.devices }) {
    /** The replay open, or null. */
    var view by mutableStateOf<ReplayView?>(null)
        private set
    @Volatile private var epoch = 0L

    /** HIS-265: opens [record]'s replay for [me] (from [from]: "Stats" or "the game's History tab"). */
    fun open(record: MatchRecord, me: String, from: String) {
        close("another replay opened")
        AppLog.info("replay", "Replay of match ${record.id} ('${record.gameName}', game ${record.gameId.take(8)}) opened from $from")
        view = ReplayView(record, me, from)
        load()
    }

    /** HIS-265: the failed read is tried again. */
    fun retry() { val open = view ?: return; AppLog.info("replay", "Replay of match ${open.record.id}: Retry"); view = ReplayView(open.record, open.me, open.from); load() }

    private fun load() {
        val open = view ?: return
        val generation = ++epoch
        val token = credential() ?: return failed(open, generation, "signed out")
        val started = org.asyncttwiz.appui.uptimeMillis()
        worker.executeSuspending {
            val replay = try { api.replay(token, open.record.id) } catch (failure: Exception) {
                AppLog.warn("replay", "Replay of match ${open.record.id}: read failed", failure); null
            }
            post {
                if (generation != epoch || view?.record?.id != open.record.id) return@post
                if (replay == null) return@post failed(open, generation, "the read failed")
                val snapshot = replay.engine
                AppLog.info("replay", "Replay of match ${open.record.id} loaded in ${org.asyncttwiz.appui.uptimeMillis() - started} ms: " +
                    "head ${snapshot.headId.take(8)}, window of ${snapshot.events.size} events from " +
                    "${if (snapshot.baseId == null) "the head" else if (snapshot.baseId == snapshot.rootId) "the game's start" else snapshot.baseId?.take(8)}, " +
                    "${snapshot.definitions.length / 1024} KiB of definitions, ${snapshot.state.length / 1024} KiB of state")
                val game = try {
                    EngineGame(gameId = "replay-${open.record.id}", me = open.me, base = replay.play, snapshot = snapshot, worker = engineWorker,
                        onShown = {}, pages = { through, done -> page(open.record.id, generation, through, done) }, namedCards = namedCards,
                        device = devices())
                } catch (failure: Exception) {
                    AppLog.error("replay", "Replay of match ${open.record.id}: its game couldn't load", failure); null
                }
                if (game == null) return@post failed(open, generation, "its game couldn't load")
                view = ReplayView(open.record, open.me, open.from, game, replay = replay)
            }
        }
    }

    private fun failed(open: ReplayView, generation: Long, why: String) {
        if (generation != epoch) return
        AppLog.warn("replay", "Replay of match ${open.record.id} couldn't be loaded: $why")
        view = ReplayView(open.record, open.me, open.from, failed = true)
    }

    /** HIS-172 for replays: the page ending at [through], read from the server; [done] gets it (null: it failed). */
    private fun page(match: String, generation: Long, through: String, done: (EngineHistoryPage?) -> Unit): Boolean {
        val token = credential() ?: return false
        worker.executeSuspending {
            val page = try { api.replayPage(token, match, through) } catch (failure: Exception) {
                AppLog.warn("replay", "Replay of match $match: the page to ${through.take(8)} failed", failure); null
            }
            if (page != null) AppLog.info("replay", "Replay of match $match: the page to ${through.take(8)} read, ${page.events.size} events" +
                if (page.fromStart) " from the game's start" else " from ${page.baseId.take(8)}")
            post { if (generation == epoch) done(page) else done(null) }
        }
        return true
    }

    /** HIS-267: Swap sides: the other player's seat at the bottom (again: [ReplayView.me]'s). */
    fun swap(): String? {
        val open = view ?: return null
        val game = open.game ?: return null
        val other = open.record.players.map { it.account.accountId }.firstOrNull { it != game.seat } ?: return null
        game.seat(other)
        AppLog.info("replay", "Replay of match ${open.record.id}: Swap sides, ${if (other == open.me) "your seat" else "the other player's seat"} at the bottom")
        view = ReplayView(open.record, open.me, open.from, game, replay = open.replay)
        return other
    }

    /** HIS-265: closes the replay ([why] for the log), back to the match details it was opened from (the screen that opened
     * it shows them again, owner 2026-12-01). */
    fun close(why: String) {
        val open = view ?: return
        epoch++
        AppLog.info("replay", "Replay of match ${open.record.id} closed ($why), back to ${open.from}'s match details")
        open.game?.close()
        view = null
    }
}
