package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.BackHandler
import org.asyncttwiz.appui.LeaveScreenBackHandler
import org.asyncttwiz.appui.secondBackLeavesTable
import org.asyncttwiz.appui.rememberShortNote
import kotlinx.coroutines.delay
import org.asyncttwiz.appui.elapsedRealtime

/** Other runtime owners supply real routes. Null means unavailable, never a successful-looking stub. */
data class TableRuntimeHooks(val chat: (() -> Unit)? = null, val history: (() -> Unit)? = null,
    /** HIS-239: Table actions' Game log opens the game log; null: greyed. */
    val log: (() -> Unit)? = null,
    val undo: (() -> Boolean)? = null,
    /** HIS-083: holding Undo (the rewind dialog, I-D56 §10); null: holding it only says what it is. */
    val undoHold: (() -> Unit)? = null,
    /** Bumped when an Undo can't do anything: the button shakes. */
    val undoShakes: Int = 0,
    /** TBL-118 (owner 2026-11-19): why the Undo button shook last, said in its bubble. */
    val undoShakeReason: String? = null, val reviewing: Boolean = false,
    val controlsConnected: Boolean? = null,
    val navigation: (() -> Unit)? = null,
    val returnCurrent: (() -> Unit)? = null, val chatUnread: Int = 0,
    val bottomPanel: (@Composable (@Composable () -> Unit) -> Unit)? = null,
    val errorMessage: String? = null, val dismissError: (() -> Unit)? = null,
    val onSceneSettled: ((String) -> Unit)? = null, val sceneVersion: String? = null,
    /** Stack animation step 5 (owner spec 2026-11-14): the share of its own time the board's next animation takes (a
     * repeat's resolution plays faster); 1: its whole time. */
    val sceneTimeShare: Double = 1.0,
    /** HIS-112: the Stack entries of plays shown that landed: one arriving on the Stack appears in place (the play shown
     * flew there), never flying there itself. */
    val landedEntries: List<String> = emptyList(),
    /** STK-006: the board drawn is a take-back's (an undo, a rewind): what left the Stack comes back the way it went. */
    val takenBack: Boolean = false,
    val liveView: Boolean = !reviewing,
    val changes: TableChanges? = null,
    /** The opponent's presence: a dot on their life square and a line in their life panel. */
    val opponentPresence: ReceivedPresence? = null,
    val gameActionsBlocked: Boolean = false, val resultControls: TableResultControls? = null,
    /** Null outside timeline mode; drives the centre status line and the corner play/pause flash. */
    val timelinePlayback: TimelinePlaybackStatus? = null,
    /** TRN-066: why the table waits for the other player, in the band under their hand (never taking a touch); null when
     * it doesn't. */
    val waitingLine: String? = null,
    /** TRN-173: whose turn, combat or blocks the player decides, in a violet band in the same place, above those words; null: nobody else's. */
    val controlLine: String? = null,
    /** TRN-172: the player at the device, when the table is drawn from another player's side; null: the player it is drawn for. */
    val account: String? = null,
    /** HIS-094: the large text in the board's centre that a tap acts on ("Bob has made moves · Tap to watch"), as does a
     * tap anywhere on the table but the hand; null: none. */
    val centreAction: TableCentreAction? = null,
    /** HIS-095: a tap on the table (a card, a pile or the empty table) does only this (pausing playback); null: taps act
     * as usual. */
    val boardTap: (() -> Unit)? = null,
    /** LOB-136, LOB-137: the chat bubbles by the life squares; null: none. */
    val chatBubbles: TableChatBubbles? = null,
    /** LOB-139, TRN-030: the quick messages and Write button of your own Life panel; null: none. */
    val quickChat: TableQuickChat? = null,
    /** WEB-017: the desktop table's right dock (the docked chat), drawn while its frame has the dock open;
     * null: none. */
    val desktopDock: (@Composable () -> Unit)? = null,
    /** The version of the device's shown state the table is composed with: the table reads that state through its routes
     * (a play shown, the view's pause, who may act, assumed blocks), which no snapshot observes, so a new one composes it
     * again (the hooks stay equal while nothing else changed, web frame rate, owner 2026-11-20); null outside a game's device. */
    val shownVersion: Long? = null,
    /** HIS-272: timeline mode's step square opens "Jump to a turn"; null: greyed in timeline mode, as before. */
    val jumpToTurn: (() -> Unit)? = null,
    /** HIS-266–HIS-268: the table is a finished match's replay (its label and its top bar's own buttons); null: a game. */
    val replay: TableReplay? = null) {
    /** Timeline mode itself (not a branch's take-back, which only looks like it): its panel is taller (HIS-001, HIS-007). */
    val timelineOpen: Boolean get() = reviewing && timelinePlayback != TimelinePlaybackStatus.REWINDING
}

/** HIS-266, HIS-267: a replay's table: the board centre's [label], and its top bar's Close ([close]), Game log ([log]) and
 * Swap sides ([swap]). */
data class TableReplay(val label: String, val close: () -> Unit, val log: () -> Unit, val swap: () -> Unit)

/**
 * Web frame rate (owner, 2026-11-20: the desktop table stutters when plays happen): [block] as one lambda for the
 * composition's life that runs the [block] composed last. A hook of [TableRuntimeHooks] made anew with each composition
 * (its captured values change: the lobby state, the timeline, the board) made the hooks unequal every time, and with
 * them the whole table composed again; this one stays equal and does what the latest would.
 */
@Composable
fun steadyHook(block: () -> Unit): () -> Unit {
    val latest = rememberUpdatedState(block)
    return remember { { latest.value() } }
}

/** [steadyHook] for a hook taking a string (a board's node, [TableRuntimeHooks.onSceneSettled]). */
@Composable
fun steadyNodeHook(block: (String) -> Unit): (String) -> Unit {
    val latest = rememberUpdatedState(block)
    return remember { { value: String -> latest.value(value) } }
}

/**
 * Web frame rate (owner, 2026-11-20): [game] as the table gets it: [previous] itself while the two differ only in what the
 * table never reads (the game's revision, whose move the game lists show, when it changed), which every event changes. A new
 * object rebuilt the table's whole scene and everything remembered by the game.
 */
fun tableGame(previous: GameSummary?, game: GameSummary): GameSummary =
    if (previous != null && previous !== game && previous.id == game.id &&
        previous == game.copy(revision = previous.revision, attentionHolder = previous.attentionHolder, updatedAt = previous.updatedAt))
        previous else game

/** A large text in the board's centre that a tap acts on ([TableRuntimeHooks.centreAction]). */
data class TableCentreAction(val text: String, val run: () -> Unit)

/** The table route: a game played on engine state has its table ([EngineTableScreen], I-D56); until it first loads on
 * this device, a placeholder without cards that says it is loading (or why it can't). */
@Composable
fun TableScreen(controller: LobbyController, accountId: String, hamburger: (() -> Unit)?, landscape: Boolean) {
    // Never the whole lobby state: its games-list refresh would recompose the table every few seconds.
    val state = controller.table.value
    val game = state.detail ?: return
    if (controller.engineGame() != null) { EngineTableScreen(controller, accountId, hamburger, landscape); return }
    var loadTimedOut by remember(game.id) { mutableStateOf(false) }
    var loadAttempt by remember(game.id) { mutableIntStateOf(0) }
    LaunchedEffect(game.id, game.id in state.connectedGames, loadAttempt) {
        loadTimedOut = false
        delay(30_000); loadTimedOut = true
    }
    val back = remember(game.id) { TableBackStateMachine() }
    val shortNote = rememberShortNote()
    if (secondBackLeavesTable) BackHandler {
        when (back.back(elapsedRealtime(), false, false)) {
            TableBackAction.PROMPT -> shortNote("Press back again to leave")
            TableBackAction.LEAVE -> controller.back()
            TableBackAction.CLOSE_OVERLAY, TableBackAction.EXIT_REVIEW -> {}
        }
    } else LeaveScreenBackHandler { controller.back() }
    Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
        TableUnavailable(game.gameName, landscape, Modifier.weight(1f), hamburger,
            message = state.connectionMessage ?: if (loadTimedOut) "Connection timed out." else null,
            loading = tableIsLoading(state, game.id, null, loadTimedOut),
            retry = { loadAttempt++; controller.reconnect() })
    }
}

/** Absence of an accepted head is normal during socket admission and initial catch-up, not failure. */
fun tableIsLoading(state: LobbyTableView, gameId: String, historyError: String?, timedOut: Boolean = false) =
    historyError == null && state.connectionMessage == null && gameId !in state.reconnectingGames && !timedOut


val OwnTableColor = Color(0xff237d68)
val OpponentTableColor = Color(0xffb44853)
/** Emblem chips (I-D25): the Automatum violet of the switch (integration spec §5). */
val EmblemChipColor = Color(0xff7a4fc4)
