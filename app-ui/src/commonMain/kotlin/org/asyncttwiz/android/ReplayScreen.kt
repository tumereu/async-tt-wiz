package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import org.asyncttwiz.appui.BackHandler
import org.asyncttwiz.protocol.GameLifecycle
import org.asyncttwiz.protocol.GameSummary
import org.asyncttwiz.protocol.InvitationState
import org.asyncttwiz.protocol.MatchRecord

/**
 * HIS-265: the replay open ([ReplayController.view]), full screen over the screen it was opened from: "Loading replay…"
 * while it loads, "Couldn't load the replay." with Retry on a failure, then its table ([ReplayTable]). Back (and Close)
 * closes it to that screen.
 */
@Composable
fun ReplayOverlay(replays: ReplayController, view: ReplayView, landscape: Boolean) {
    BackHandler { replays.close("Back") }
    // Taking every touch: nothing under it reacts while the replay is open
    Box(Modifier.fillMaxSize().background(Color(0xfff3f5f5)).testTag("replay").pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    }) {
        val game = view.game
        when {
            view.failed -> ReplayMessage(view, "Couldn't load the replay.", loading = false, retry = replays::retry) { replays.close("Close") }
            game == null -> ReplayMessage(view, null, loading = true) { replays.close("Close") }
            else -> key(game) { ReplayTable(replays, view, game, landscape) }
        }
    }
}

/** HIS-265: the replay's loading spinner or failure message ([text]), with its Close (and Retry). */
@Composable
private fun ReplayMessage(view: ReplayView, text: String?, loading: Boolean, retry: (() -> Unit)? = null, close: () -> Unit) {
    Column(Modifier.fillMaxSize().background(TimelineBarColor.copy(alpha = .35f)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text(view.label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = TimelineFaintInk.copy(alpha = .8f))
        // SYS-211 (owner, 2026-12-01): loading, the spinner alone
        if (loading) LoadingSpinner(tag = "replay-loading")
        text?.let { Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            retry?.let { OutlinedButton(it, Modifier.testTag("replay-retry")) { Text("Retry") } }
            TextButton(close, Modifier.testTag("replay-message-close")) { Text("Close") }
        }
    }
}

/** The game the replay's table is drawn for: [record]'s names and players and the replay's play [playId] (no game is open:
 * nothing reads more of it). */
fun replayGame(record: MatchRecord, playId: String? = null): GameSummary {
    val inviter = record.players.first().account
    val recipient = record.players.getOrNull(1)?.account ?: inviter
    return GameSummary("replay-${record.id}", record.gameName, record.startedAt, inviter, recipient, "replay", "replay",
        InvitationState.ACCEPTED, GameLifecycle.ACTIVE, playId = playId, podId = record.podId, podName = record.podName)
}

/** The board timeline mode showed last, kept while the next point's older history loads (HIS-005). */
private class ReplayKept { var board: TableBoard? = null }

/**
 * HIS-266–HIS-268: a replay's table: timeline mode over the whole match (HIS-008's look with its label and a lighter dim),
 * opening at the game's first event once its older pages are in, Auto off; hold-inspect, the Stack list, piles, the game log
 * (its lines move the replay) and the playback settings; Close, Jump to a turn and Swap sides in its top bar. Nothing acts on
 * the game.
 */
@Composable
private fun ReplayTable(replays: ReplayController, view: ReplayView, engine: EngineGame, landscape: Boolean) {
    val shown = engine.observedShown
    val record = view.record
    val me = view.me
    val seat = engine.seat
    val names = remember(record) { record.players.associate { it.account.accountId to it.account.username } }
    val game = remember(record, engine) { replayGame(record, engine.base.id) }
    val routes = remember(engine) { EngineTableRoutes(me, { engine }, {}, { engine.observedShown?.board }) }
    routes.opponentName = view.opponent
    val services = AppServices.current
    val tokenArt = remember(services) { AndroidTokenArt.of(services) }
    SideEffect { engine.tokenArt = tokenArt }
    if (shown == null) { ReplayMessage(view, null, loading = true) { replays.close("Close") }; return }
    val timeline = engine.timeline.events(engine, names)
    // HIS-265: the replay opens at the game's first event: its older pages are read first, back to it
    val complete = shown.olderComplete
    val loading = engine.historyLoading
    var pagesFailed by remember(engine) { mutableStateOf(false) }
    var lastOlder by remember(engine) { mutableIntStateOf(-1) }
    LaunchedEffect(complete, loading, shown.older.size, pagesFailed) {
        if (complete || loading || pagesFailed) return@LaunchedEffect
        if (lastOlder == shown.older.size) {
            AppLog.warn("replay", "Replay of match ${record.id}: older events couldn't be read (${shown.older.size} held)")
            pagesFailed = true; return@LaunchedEffect
        }
        lastOlder = shown.older.size
        engine.loadOlder()
    }
    if (pagesFailed) {
        ReplayMessage(view, "Couldn't load the replay.", loading = false, retry = {
            AppLog.info("replay", "Replay of match ${record.id}: Retry of its older events")
            engine.historyRetry(); lastOlder = -1; pagesFailed = false
        }) { replays.close("Close") }
        return
    }
    if (!complete || timeline.isEmpty()) { ReplayMessage(view, null, loading = true) { replays.close("Close") }; return }
    LaunchedEffect(Unit) {
        if (routes.review == null) {
            AppLog.info("replay", "Replay of match ${record.id} opens at its first event ${timeline.first().id.take(8)} " +
                "(${timeline.size} events on its timeline, ${shown.older.size + shown.line.size} events in all)")
            routes.enterReview(timeline.first().id)
        }
    }
    val reviewId = routes.review ?: timeline.first().id
    val reviewAnswer = remember(reviewId, engine.shownVersion, seat) {
        AnsweredValue<TableBoard?>().also { answer -> engine.reviewPlay(reviewId, answer::set) }
    }
    val kept = remember(engine) { ReplayKept() }
    val reviewNow = reviewAnswer.value
    val play = reviewNow ?: kept.board ?: shown.board
    kept.board = reviewNow ?: kept.board
    LaunchedEffect(reviewId, reviewAnswer.arrived, reviewNow == null, loading) {
        if (reviewAnswer.arrived && reviewNow == null && !loading) engine.loadFor(reviewId) { started ->
            if (!started) AppLog.warn("replay", "Replay of match ${record.id}: the board at ${reviewId.take(8)} can't be shown")
        }
    }
    val toolkit = remember(engine, seat) {
        TableToolkitController(seat, { engine.observedShown?.board }, { false }, { _, _ -> false }, tokenArt = tokenArt, engine = routes,
            atTable = { false })
    }
    SideEffect { toolkit.shownBoard = { play } }
    // HIS-017: holding a card stops Auto
    val held = toolkit.peek != null
    LaunchedEffect(held) { if (held) routes.reviewPlaying = false }
    val playbackPreferences = rememberHistoryPlaybackPreferences(me)
    val playbackPause by playbackPreferences.pauseState()
    val eventTextEnabled by rememberEventTextEnabled(me).first
    val eventText = remember(engine) { EventTextFeed({ it.run() }, { it() }) }
    SideEffect { eventText.enabled = eventTextEnabled }
    val changes = remember(engine) { TableChanges() }
    val applied = remember(engine) { arrayOfNulls<String>(1) }
    SideEffect {
        if (applied[0] != play.nodeId) {
            AppLog.info("replay", "Replay of match ${record.id} at ${play.nodeId.take(8)}" + (applied[0]?.let { ", from ${it.take(8)}" } ?: ""))
            applied[0] = play.nodeId
            changes.applyEngine(play.nodeId, jump = false, emptyList(), emptySet())
            // HIS-076: in timeline mode every event shown has its chip
            engine.event(play.nodeId)?.let { eventText.post(it.id, engine.timeline.reviewText(engine, it, names)) }
        }
    }
    // TBL-150: Auto's beat after a resolution, as in timeline mode
    val moveMultiplier by rememberCardMovePreferences(me).multiplierState()
    val reviewBeat = remember(engine) { ReviewBeat() }
    SideEffect { reviewBeat.see(reviewNow, moveMultiplier) }
    var playbackSettingsOpen by remember(engine) { mutableStateOf(false) }
    var logOpen by remember(engine) { mutableStateOf(false) }
    var turnJumpOpen by remember(engine) { mutableStateOf(false) }
    val desktopLayout = LocalAppLayout.current == AppLayout.Desktop
    val desktopFrame = if (desktopLayout) DesktopFrame(dockOpen = false) else null
    val openLog = steadyHook {
        AppLog.info("replay", "Replay of match ${record.id}: game log opened at ${reviewId.take(8)} (${timeline.size} events)")
        routes.reviewPlaying = false; logOpen = true
    }
    val openTurnJump = steadyHook { routes.reviewPlaying = false; turnJumpOpen = true }
    val swap = steadyHook { replays.swap() }
    val close = steadyHook { replays.close("Close") }
    val replay = remember(view.label) { TableReplay(view.label, close, openLog, swap) }
    val refusalBubbles = rememberRefusalBubbles()
    CompositionLocalProvider(LocalEngineRoutes provides routes, LocalRefusedTap provides toolkit::refusedTap,
        LocalUnhiddenPlay provides play, LocalLivePlay provides play, LocalRefusalBubbles provides refusalBubbles,
        LocalDesktopFrame provides desktopFrame) {
        Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
            if (desktopFrame != null) DesktopTopRow(game, play, seat, toolkit, true, null, null, changes, false,
                jumpToTurn = openTurnJump, replay = replay, toggleDock = {}, chat = null, chatUnread = 0)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val hooks = TableRuntimeHooks(reviewing = true, liveView = false, controlsConnected = false, changes = changes,
                    log = openLog, gameActionsBlocked = true,
                    timelinePlayback = if (routes.reviewPlaying) TimelinePlaybackStatus.PLAYING else TimelinePlaybackStatus.PAUSED,
                    bottomPanel = { _ -> EngineReviewPanel(routes, timeline, seat, landscape, playbackPause, reviewBeat, replay = true) { playbackSettingsOpen = true } },
                    shownVersion = shown.version, jumpToTurn = openTurnJump, replay = replay)
                key(engine) {
                    TableSurface(game, play, seat, landscape || desktopLayout, Modifier.fillMaxSize(), connected = false,
                        onIntent = toolkit::handle, toolkit = toolkit, runtime = hooks)
                }
                Box(Modifier.matchParentSize()) {
                    EventTextOverlay(eventText, playbackPause, Modifier.align(Alignment.TopCenter))
                }
                RefusalBubbleOverlay(refusalBubbles, Modifier.matchParentSize())
            }
        }
    }
    // HIS-010, HIS-028: the gear's playback settings
    if (playbackSettingsOpen) PlaybackSettingsDialog(playbackPreferences, me) { playbackSettingsOpen = false }
    // HIS-272: Jump to a turn (the whole match is loaded: no earlier turns)
    if (turnJumpOpen) TurnJumpDialog(timeline, reviewId, me, names, complete = true, loading = false, earlier = {},
        pick = { id, label ->
            AppLog.info("replay", "Replay of match ${record.id}: jump to $label (${id.take(8)}) from ${reviewId.take(8)}")
            turnJumpOpen = false; routes.reviewPlaying = false; routes.review = id
        }, dismiss = { turnJumpOpen = false })
    // HIS-268: the game log; a line moves the replay to its event
    if (logOpen) {
        val lines = engine.timeline.log(engine, names)
        GameLogPanel(lines, me, onDismiss = { AppLog.info("replay", "Replay of match ${record.id}: game log closed"); logOpen = false },
            onPick = { id ->
                val line = lines.firstOrNull { it.event.id == id }
                AppLog.info("replay", "Replay of match ${record.id}: game log line ${lines.indexOfFirst { it.event.id == id } + 1} of ${lines.size} " +
                    "tapped (${id.take(8)}), the replay moves to ${line?.opens?.take(8)} from ${reviewId.take(8)}")
                logOpen = false
                if (line != null) { routes.reviewPlaying = false; routes.review = line.opens }
            })
    }
}
