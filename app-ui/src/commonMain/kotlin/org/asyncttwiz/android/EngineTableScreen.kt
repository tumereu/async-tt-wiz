package org.asyncttwiz.android

import org.asyncttwiz.appui.BackHandler
import org.asyncttwiz.appui.LeaveScreenBackHandler
import org.asyncttwiz.appui.secondBackLeavesTable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import arcanum.engine.setup.GameResult
import arcanum.engine.state.PlayerId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.appui.uptimeMillis
import org.asyncttwiz.appui.elapsedRealtime
import org.asyncttwiz.appui.rememberShortNote
import org.asyncttwiz.appui.rememberMoveVibration
import kotlin.concurrent.Volatile
import org.asyncttwiz.protocol.game.TableChange as GameTableChange
import org.asyncttwiz.appui.AtomicReference
import org.asyncttwiz.appui.edgeToEdgeDialogProperties

/**
 * The table of a game (every game is played on engine state, I-D56): the same table
 * surface, panels and controls as today's, drawn from the engine's state ([EngineGame.play]) and acting through the device
 * core ([EngineTableRoutes]), with the async play panels ([EngineAsyncHost]); timeline mode shows the main
 * line up to the viewer's local head, view-only ([EngineTimeline], HIS-001–HIS-019), the change flashes and the event
 * chip come from the shown events ([EngineGame.Transition], HIS-031, HIS-075).
 */
@Composable
fun EngineTableScreen(controller: LobbyController, accountId: String, hamburger: (() -> Unit)?, landscape: Boolean) {
    val state = controller.table.value
    val detail = state.detail ?: return
    val live = state.board ?: return
    // TRN-065: a table staying on after its play ended (until the player's own OK) still draws that play
    val game = if (detail.playId == live.playId) detail else detail.copy(playId = live.playId)
    val engine = controller.engineGame() ?: return
    // What the engine thread published last (I-D56 step D2): the table reads nothing else of the device
    // Every board published composes the table again, read as snapshot state (observedShown; owner, 2026-11-22: a board that only ended a
    // play shown or a combat hold, the same board otherwise, changed nothing the lobby holds, and the table waited for an
    // unrelated message to begin what came next)
    val shown = engine.observedShown ?: return
    val interactive = game.id !in state.reconnectingGames
    val routes = remember(controller, game.id, accountId) {
        EngineTableRoutes(accountId, { controller.engineGame() }, { controller.engineSent() },
            { controller.table.value.board?.takeIf { it.gameId == game.id } }, { controller.acknowledgeResult() })
    }
    val services = AppServices.current
    val tokenArt = remember(services) { AndroidTokenArt.of(services) }
    val automatumWork = LocalAutomatumWork.current
    val shortNote = rememberShortNote()
    val playId = live.playId
    // TRN-172, CMB-108: the side the table is drawn from: another player's while this one makes their decisions
    val seat = live.engine?.viewer?.value ?: accountId
    val toolkit = remember(controller, game.id, playId, accountId, seat) {
        TableToolkitController(seat, { controller.table.value.board?.takeIf { it.playId == playId && it.gameId == game.id } },
            { game.id !in controller.table.value.reconnectingGames && routes.canAct() && routes.review == null },
            { action, _ -> routes.local(listOf(action)) },
            ending = { intent -> engineEnding(routes, intent) },
            waitingForConnection = { game.id !in controller.table.value.connectedGames },
            playBatch = { actions, requestId -> routes.local(actions, requestId) },
            automatumWork = automatumWork, tokenArt = tokenArt, engine = routes,
            // TRN-064: Concede whenever the player is at the table, their move or not
            atTable = { game.id !in controller.table.value.reconnectingGames && routes.review == null }, account = accountId)
    }
    // I-D43: problem and crash reports carry this game's device bundle while it is the latest open
    DisposableEffect(controller, game.id) {
        AutomatumReports.engine = { done -> controller.engineGame()?.repro(done) ?: done(null) }
        AutomatumReports.board = { done -> controller.engineGame()?.logBoard(done) ?: done() }
        onDispose { }
    }
    // SYS-072: the engine's tokens show the best matching token picture
    SideEffect { engine.tokenArt = tokenArt }
    // LOB-113 (I-D56 §7): a new game starts with the player's defaults, which the server gives its seat from their account
    // I-D56 §13: Autotap is the player's private setting of this game; the cast flow reads it
    SideEffect { toolkit.cast.autotap = shown.settings.autotap }
    // LOB-135: Table actions → Game settings changes the game's assume reveal settings (the host's)
    SideEffect { toolkit.assumeReveals = controller::assumeReveals }
    // The device's own steps (its passes, assumptions, a live wait turning async) and its local-head reports
    // On the main thread's clock while the table is shown, in the background too, as before (LobbyController.engineTicks)
    DisposableEffect(controller, game.id) { controller.engineTick(); val stop = controller.engineTicks(game.id); onDispose { stop() } }
    val locked = shown.locked
    LaunchedEffect(locked) { if (locked) { toolkit.dismiss(); toolkit.peek(null) } }
    val names = remember(game) { mapOf(game.inviter.accountId to game.inviter.username, game.recipient.accountId to game.recipient.username) }
    routes.opponentName = org.asyncttwiz.automatum.PlayerNames.of(names, shown.opponent.value, "The other player", "EngineTableScreen")
    routes.ownName = org.asyncttwiz.automatum.PlayerNames.of(names, accountId, "The other player", "EngineTableScreen")
    val playbackPreferences = rememberHistoryPlaybackPreferences(accountId)
    val playbackPause by playbackPreferences.pauseState()
    // HIS-075: the event chip
    val eventTextEnabled by rememberEventTextEnabled(accountId).first
    val eventText = remember(game.id) { EventTextFeed({ it.run() }, { it() }) }
    SideEffect { eventText.enabled = eventTextEnabled }
    // HIS-031: the change flashes; HIS-030: the card motion of the shown events (none on a load)
    val changes = remember(game.id, playId) { TableChanges() }
    // HIS-112, HIS-031 (owner, 2026-11-20): the flashes of a special action's card, kept until its play lands in it
    val heldFlashes = remember(game.id, playId) { HashMap<String, List<TableChange>>() }
    val applied = remember(game.id, playId) { AppliedMarks() }
    // Timeline mode (HIS-004, HIS-012): the board at the review cursor, view-only
    val reviewId = routes.review
    // The board arrives through a callback (on Android at once, in the same composition)
    val reviewAnswer = remember(reviewId, engine.shownVersion) {
        AnsweredValue<TableBoard?>().also { answer -> if (reviewId == null) answer.set(null) else engine.reviewPlay(reviewId, answer::set) }
    }
    val reviewNow = reviewAnswer.value
    // HIS-005 (owner 2026-11-07: the timeline reaches the game's first event): a point whose board needs older history
    // keeps the board shown before until its page is in; one that can't be shown leaves timeline mode. In the browser the
    // board shown before stays too until the engine side's answer arrives
    val reviewKept = remember(game.id) { ReviewKept() }
    val reviewPlay = reviewNow ?: reviewKept.board.takeIf { reviewId != null && (engine.historyLoading || !reviewAnswer.arrived) }
    reviewKept.board = if (reviewId == null) null else reviewNow ?: reviewKept.board
    LaunchedEffect(reviewId, reviewAnswer.arrived, reviewNow == null, engine.historyLoading) {
        if (reviewId != null && reviewAnswer.arrived && reviewNow == null && !engine.historyLoading) engine.loadFor(reviewId) { started ->
            if (!started) routes.leaveReview()
        }
    }
    // TBL-040 (owner playtest 2026-11-04): what a published board changed plays step by step, in event order
    val motion = remember(game.id, playId) { EngineMotionQueue() }
    // Stack animation (owner spec 2026-11-14): an entry stays on the Stack only as long as its own animation; while its target
    // arrows play (step 4) a newer board waits (never a take-back)
    val stackAnimation = routes.stackAnimation
    // The screen's own scope: what it starts lives as long as the table (the Stack animation's settles, its fallback's arrows)
    val scope = rememberCoroutineScope()
    // CMB-040 (owner, 2026-11-05): while waiting for the defender's blocks the attacker's lanes show the blocks placed to assume
    // HIS-112 (owner playtest 2026-11-14: a play flew to the middle and at the same time straight to the Stack): until a play
    // shown lands, its Stack entry isn't drawn anywhere (the Stack, its count) and nothing moves to the Stack for it; the
    // board's steps stop where it is on the Stack meanwhile, so nothing after it (its resolution) plays under it
    // (owner playtest 2026-11-15, report VSVLSK) an own action's early board keeps off the plays its event will show too
    val hidden = if (reviewPlay != null) emptySet() else stackAnimation.hidden(shown.moments, shown.coming)
    // HIS-112 (owner, 2026-11-20): the other player's special action shows before its card changes: the board's steps wait
    // before the step changing the card until its play has landed in it
    val heldCards = if (reviewPlay != null) emptySet() else stackAnimation.heldCards(shown.moments)
    val unhidden = reviewPlay ?: motion.board(shown.version, shown.transition, live, hold = stackAnimation.busy, plays = hidden,
        cards = heldCards)
        .let { b -> routes.assuming()?.board(b) ?: b }
    val play = if (reviewPlay != null) unhidden else stackAnimation.board(unhidden, hidden)
    SideEffect {
        // HIS-017: a hold inspects the board shown (timeline mode's, the board's steps), with a play shown's entry on it
        toolkit.shownBoard = { unhidden }
        routes.motionBusy = { motion.playing }
        // TRN-165 (owner 2026-11-19): what the main button skips of the table's own animations, and how
        routes.viewBusy = { reviewPlay == null && (motion.playing || stackAnimation.busy) }
        routes.skipView = { why ->
            val steps = motion.skipToEnd(why)
            changes.stopMotion()
            stackAnimation.end("skipped by $why")
            // The skip lands on the live board, taken as it is: what comes after it (the press's own result) animates from there.
            // (A step ending only at its next frame used to hold one more frame of the board drawn, which did that by chance)
            stackAnimation.drawn(live, instant = true)
            if (steps) AppLog.info("game", "Table skipped to the live board ${live.nodeId.take(8)} ($why)")
            // TBL-200 (problem report MGUUWV: a skip left step 4 busy and the table on turn 7): a skip settles every animation
            val busy = listOfNotNull("the board's steps".takeIf { motion.playing }, "the Stack entry's arrows".takeIf { stackAnimation.busy },
                "the resolution beat".takeIf { stackAnimation.beatOwed })
            if (busy.isNotEmpty()) {
                AppLog.error("game", "Animation still busy after a skip ($why): ${busy.joinToString()}; forced to end")
                org.asyncttwiz.protocol.Faults.report("EngineTable", "animation still busy after a skip", mapOf("busy" to busy.joinToString(),
                    "why" to why, "motion" to motion.key(), "arrows" to "${stackAnimation.targeting?.entry?.take(24)} pending ${stackAnimation.pending?.take(24)}"))
                motion.skipToEnd("still busy after a skip")
                stackAnimation.forceEnd("still busy after a skip")
            }
        }
        routes.showReady = { !stackAnimation.busy && !stackAnimation.beatOwed && motion.reachedEntries() }
        // HIS-112, STK-058, TBL-125 (owner playtest 2026-11-15: "'You may pay' was asked before the trigger had animated to
        // its place on the Stack"): a choice asked while something resolves waits for the plays shown to land, the top
        // entry's arrows and the board's steps up to it
        routes.choiceHold = {
            when {
                reviewPlay != null -> null
                hidden.isNotEmpty() -> "plays shown not landed yet (${hidden.joinToString { it.take(24) }})"
                heldCards.isNotEmpty() -> "special actions shown not landed yet (${heldCards.joinToString { it.take(24) }})"
                stackAnimation.busy -> "the top entry's arrows (step 4 of ${(stackAnimation.targeting?.entry ?: stackAnimation.pending)?.take(24)})"
                motion.playing -> "the board's steps (${motion.key()})"
                else -> null
            }
        }
        motion.stopEntries = hidden
        motion.stopCards = heldCards
        stackAnimation.specialLanded = { show ->
            val card = show.card?.value
            if (card != null) {
                // Its own flashes (a face turned up flips, HIS-031), with the special action's pulse in the door's place
                val kept = heldFlashes.remove(card).orEmpty().filter { it.key.kind != TableChangeKind.UNLOCK }
                val flashes = kept + TableChange(TableChangeKey(card, TableChangeKind.SPECIAL), owner = show.by.value)
                changes.flash(flashes)
                EngineTableProbe.flashed?.invoke(accountId, flashes)
                AppLog.info("game", "Special action landed in ${card.take(24)}: it flashes" +
                    (if (kept.isEmpty()) "" else " with ${kept.joinToString { it.key.kind.name }}"))
            }
        }
        // HIS-031: the flashes kept for a special action's card are dropped when its play ends without landing (a skip, a
        // take-back): nothing flashes for what was passed
        if (heldFlashes.keys.retainAll(heldCards)) AppLog.info("game", "Special action flashes dropped: their plays ended without landing")
        stackAnimation.prune(shown.moments)
        // TBL-150 (playtest Q review): a newer board ends the beat after an older one's resolution at once
        if (reviewPlay == null) stackAnimation.boardChanged(shown.transition?.serial)
        if (reviewPlay == null) stackAnimation.drawn(play, instant = shown.transition?.let { it.jump || it.undone != null } ?: true,
            unhidden = unhidden, hidden = hidden)
    }
    // A take-back ends what plays at once; timeline mode ends it too (its board is looked at as it is)
    LaunchedEffect(shown.transition?.serial, shown.transition?.undone != null) {
        if (shown.transition?.undone != null) stackAnimation.end("taken back")
    }
    LaunchedEffect(reviewId != null) { if (reviewId != null) stackAnimation.end("timeline mode") }
    val moveMultiplier by rememberCardMovePreferences(accountId).multiplierState()
    // What the game waits for once an entry's arrows are drawn (the step 4 to step 5 log)
    val gameWaits = { stackWaitText(engine.observedShown, routes.viewPause) }
    // A step 4 whose board never settles (nothing moved on it) still plays, and so does a resolution's beat (TBL-150)
    StackAnimationFallbacks(stackAnimation, scope, play, moveMultiplier, routes.viewPause, gameWaits)
    // TBL-248: an animation that stops moving ends by itself (not in timeline mode: nothing plays there); never a take-back's steps,
    // which wait the Rewind pause after each and play to their end (HIS-097, HIS-022)
    AnimationWatchdogs(stackAnimation, motion.takeIf { !shown.takingBack }, routes.viewPause, enabled = reviewPlay == null) { why -> routes.skipView(why) }
    // HIS-113: a combat holds the view on the damage (owner 2026-11-25: not on the attackers) for the plays' time, once the table
    // shows it (owner playtest 2026-11-09: the damage right after it is dealt, before the creatures it destroys die); a held
    // finger pauses that time; the main button skips it (TRN-165); timeline mode ends it (EngineAsyncHost)
    // (problem report R37TFU: keyed by the hold itself, its place in its event included, so the second combat damage step's hold
    // of an event with first strike times its own wait instead of keeping the first one's, which had ended)
    val combatHold = shown.combatHold?.takeIf { reviewId == null }
    SideEffect { motion.stopAt = combatHold }
    val combatHoldMillis by playbackPreferences.showPlaysState()
    if (combatHold != null) LaunchedEffect(combatHold) {
        snapshotFlow { !motion.playing || motion.stoppedAt(combatHold) }.first { it }
        // Problem report QVERHX: when the hold's time starts (the steps reached the damage, or ended)
        AppLog.info("game", "Combat hold ${combatHold.label}: ${combatHoldMillis} ms" +
            (if (motion.playing) " (steps stopped at the damage dealt)"
                else " (steps over, the board as it is)") + if (routes.viewPause.paused) ", paused by a finger or Inspect" else "")
        // WEB-067: the frame times name the hold among what animates while it lasts
        DebugJank.animation("combat hold", true)
        try { routes.viewPause.wait(combatHoldMillis) } finally { DebugJank.animation("combat hold", false) }
        engine.dismissCombatHold(combatHold); controller.engineSent()
    }
    // HIS-107: an Undo tapped while the player's own action is still being worked out waits for it
    SideEffect { routes.working = { toolkit.flows.busy || toolkit.cast.busy } }
    LaunchedEffect(routes, toolkit) { snapshotFlow { toolkit.flows.busy || toolkit.cast.busy }.collect { if (!it) routes.workDone() } }
    // HIS-097, HIS-022 (owner playtest 2026-11-05): a branch's rewind back to the branch point waits the Rewind pause
    // after each step
    val rewindPause by playbackPreferences.rewindPauseState()
    // HIS-106 (owner 2026-11-08): once the rewind has played, it stops at the branch point as playback stops: the table
    // is live there with the centre text, and Back, the menu and the timeline work again
    val branchRewound = shown.branchStop && !(shown.transition?.undone?.branch == true && motion.playing)
    val takingBack = shown.takingBack && reviewPlay == null && !branchRewound
    val rewindingBranch = takingBack && shown.transition?.undone?.branch == true && motion.playing
    SideEffect {
        if (reviewPlay != null) {
            // TBL-249: no coin chips in timeline mode, nor later for the flips shown meanwhile
            applied.coin = maxOf(applied.coin, shown.coins.lastOrNull()?.serial ?: 0L)
            // TRN-074: never a turn banner in timeline mode
            routes.banners.drop()
            shown.turnChange?.let { applied.turnChange = it.serial }
            if (applied.reviewed != reviewPlay.nodeId) {
                applied.reviewed = reviewPlay.nodeId
                changes.applyEngine(reviewPlay.nodeId, jump = false, emptyList(), emptySet())
                // HIS-076: in timeline mode every event shown has its chip, yours too
                engine.event(reviewPlay.nodeId)?.let { eventText.post(it.id, engine.timeline.reviewText(engine, it, names)) }
            }
        } else {
            applied.reviewed = null
            shown.transition?.takeIf { it.serial != applied.transition }?.let { t ->
                applied.transition = t.serial
                EngineTableProbe.applied?.invoke(accountId, t, !applied.drawn)
                // TRN-074: a take-back ends the banner showing
                if (t.undone != null) routes.banners.drop()
                // HIS-112, HIS-031 (owner, 2026-11-20): a special action's card flashes once its play lands in it, not before
                val kept = heldFlashesOf(t, heldCards)
                for ((card, held) in kept.groupBy { it.key.target }) {
                    heldFlashes[card] = heldFlashes[card].orEmpty() + held
                    AppLog.info("game", "Flashes of ${card.take(24)} (${held.joinToString { it.key.kind.name }}) kept until its special action's play lands")
                }
                // HIS-031 (playtest Q): the tags that add up show board by board as the table draws each ([stepped] below)
                changes.applyEngine(t.cursor, t.jump, (t.changes - kept.toSet()).filterNot {
                    t.stepChanges.isNotEmpty() && it.key.kind in EngineChanges.STEPPED }, t.shuffled, t.coinsEnded)
                // HIS-076 (owner playtest 2026-11-04 #5): live, the newest event just shown, yours too (your own action's
                // text fades at the top like the other player's); quiet on open and return. HIS-168, HIS-236 (owner,
                // 2026-11-22 and 2026-11-23): an undo, yours or the other player's, shows no text at the top
                val told = t.forward.lastOrNull { !EngineEventText.hidden(it, accountId) }
                val undone = t.undone
                when {
                    // HIS-097: a branch's take-back has its note instead
                    undone != null && undone.branch -> eventText.moved(t.cursor)
                    // HIS-168, HIS-236: what it took back (and a library reshuffled by your free undo, HIS-042) only logged
                    undone != null -> {
                        AppLog.info("game", "${when (undone.by) { accountId -> "Your own undo"; GameTableChange.AdminRewind.AUTHOR -> "The admin's rewind"; else -> "The other player's undo" }}, shown " +
                            "without a top text: " + EngineEventText.undoNote(undone, accountId, names).replace('\n', ' '))
                        eventText.moved(t.cursor)
                    }
                    told != null -> eventText.post(t.cursor, engine.timeline.text(engine, told, names))
                    else -> eventText.moved(t.cursor)
                }
            }
            // TRN-074: at a turn change, live and in catch-up playback, in order with the plays shown; not on opening the game
            shown.turnChange?.takeIf { it.serial != applied.turnChange }?.let { change ->
                applied.turnChange = change.serial
                if (applied.drawn) routes.banners.post(change, shown.show)
            }
            // TBL-249, HIS-283 (problem report FGB6Z9): the coins the shown events flipped, a chip each in the flipper's field, live
            // and in catch-up playback in order, each once, also when boards came between two frames; none on opening the table
            applied.coin = coinFlipsShown(shown.coins, applied.coin, changes, accountId, names, opened = !applied.drawn)
            applied.drawn = true
            // HIS-031 (playtest Q, owner 2026-11-29: every change is seen): the delta tags of each board the table now draws, so
            // a tag adding up pops with each change ("+1", "+2", "+3")
            val stepped = motion.takeChanges()
            if (stepped.isNotEmpty()) {
                val held = stepped.filter { it.key.target in heldCards }
                for ((card, list) in held.groupBy { it.key.target }) heldFlashes[card] = heldFlashes[card].orEmpty() + list
                changes.add(stepped - held.toSet())
                AppLog.info("game", "Delta tags shown with ${motion.key()}: " + stepped.joinToString {
                    "${it.key.kind.name} ${it.key.target.take(8)}${it.key.name?.let { n -> " $n" } ?: ""} ${it.text ?: it.delta.joinToString("/")}" + (if (it in held) " (kept for its special action)" else "") +
                        (changes.active[it.key]?.tag?.takeIf { t -> t.isNotEmpty() }?.let { t -> " now $t" } ?: "") })
                EngineTableProbe.tagged?.invoke(accountId, stepped.mapNotNull { c -> changes.active[c.key] })
            }
        }
        if (rewindingBranch) EngineTableProbe.rewinding?.invoke(accountId)
    }
    // TRN-075: the move passing to you from the other player: one short vibration, the "Your move" sound (LOB-146) and one
    // pulse of the main button, not in timeline mode
    val moveCue = remember(game.id) { YourMoveCue() }
    // LOB-146: the account's "Your move" sound with the cue
    val moveSound = rememberMoveSound(accountId, controller::sessionToken, controller.accountOrigin)
    val moveVibration = rememberMoveVibration()
    val recordShown = LocalShownTexts.current
    SideEffect {
        // Owner playtest 2026-11-29: none while the phone makes the player's next step itself (Quick passing after a play shown)
        val cue = moveCue.see(shown.status, shown.line, shown.tip, shown.show != null || shown.combatHold != null || shown.reveal != null, accountId,
            uptimeMillis(), ownStep = shown.ownStepComes)
        if (shown.ownStepComes && shown.version != applied.cueWithheld) {
            applied.cueWithheld = shown.version
            AppLog.info("game", "Your move cue: none on board v${shown.version}, the phone makes the next step itself (" +
                "${shown.mode::class.simpleName}${if (shown.show != null) ", after the play shown" else ""})")
        }
        if (cue && reviewPlay == null) {
            routes.moveCue++
            val why = "the move passed to ${accountId.take(8)} in game ${game.id.take(8)}"
            moveVibration(why)
            MoveSounds.play(moveSound, why)
            recordShown(YOUR_MOVE_CUE)
        }
    }
    val status = shown.status
    val playing = status is GameDevice.Status.Playing
    // HIS-094, HIS-095 (owner 2026-11-05): catch-up playback looks like live play: its paused start and a stop its pause
    // made show only the centre text that resumes it; a tap on the table while it runs pauses it
    val catchUp = status == GameDevice.Status.CatchUp
    val pausedStop = (status as? GameDevice.Status.Stopped)?.paused == true
    // HIS-017: holding a card to inspect it stops timeline mode's Auto, and releasing it doesn't resume it (live and in
    // catch-up playback the hold only pauses what the view waits on, [ViewPause])
    val held = toolkit.peek != null
    LaunchedEffect(held) { if (held && routes.review != null) routes.reviewPlaying = false }
    // HIS-023 (owner playtest 2026-11-05): the centre text goes at once when tapped, before the engine thread publishes
    // the playing board, and stays away over the boards published before the tap was taken in (HIS-160; owner, 2026-12-25: with the
    // other player still making moves it came back on each of them, until the tap's turn came)
    var watchTapped by remember(engine) { mutableStateOf(engine.watchAsked) }
    val back = remember(game.id) { TableBackStateMachine() }
    // WEB-015: the desktop layout's table: the global top row, seat headers, the right dock and the action area; the dock is
    // personal UI, open until folded away (WEB-017), and the chat in it counts as open (LOB-138's reading)
    val desktopLayout = LocalAppLayout.current == AppLayout.Desktop
    var dockOpen by remember { mutableStateOf(true) }
    val chatDocked = desktopLayout && dockOpen
    SideEffect { controller.chatDocked = chatDocked }
    DisposableEffect(controller) { onDispose { controller.chatDocked = false } }
    // The chat as a layer over the table (a side panel): never on the desktop table, whose one chat is the dock's (WEB-017,
    // owner, desktop playtest 2026-11-14: "Two different ways of showing chat, do we need those?")
    val chatLayer = state.chatOpen && !desktopLayout
    // WEB-017, LOB-066: whatever opens the chat there (the top row's chat button, C, Write, a bubble) unfolds the dock to it
    LaunchedEffect(desktopLayout, state.chatOpen, dockOpen) {
        if (desktopLayout && state.chatOpen && !dockOpen) {
            AppLog.info("chat", "Desktop dock shown for the chat (on ${controller.state.chatTab.name.lowercase()}" +
                (if (controller.state.chatWrite) ", ready to type" else "") + ")")
            dockOpen = true
        }
    }
    // LOB-145: a pod game's chat has the pod's beside it; its unread messages light the chat button (no bubbles)
    val podChat = LocalPodChat.current
    val podId = game.chatPodId
    if (podChat != null && podId != null) PodChatRefresh(podChat, podId, state.chatOpen || chatDocked, "table")
    val podView = podId?.let { podChat?.views?.get(it) }?.takeIf { !it.unavailable }
    val podUnread = podView?.unread(accountId) ?: 0
    val overlay = toolkit.hasBackOverlay || chatLayer
    if (secondBackLeavesTable) BackHandler {
        // HIS-097: a branch's take-back can't be skipped or left
        if (takingBack) return@BackHandler
        if (!overlay && routes.review != null) { routes.leaveReview(); return@BackHandler }
        when (back.back(elapsedRealtime(), overlay, false)) {
            TableBackAction.CLOSE_OVERLAY -> if (chatLayer) controller.closeChat() else toolkit.dismissBackOverlay()
            TableBackAction.PROMPT -> shortNote("Press back again to leave")
            TableBackAction.LEAVE -> controller.back()
            TableBackAction.EXIT_REVIEW -> {}
        }
    } else {
        // WEB-002, WEB-004: in the browser Back and Esc close what is open (the chat, a panel, timeline mode) and then
        // leave the table at once
        BackHandler(enabled = takingBack || overlay || routes.review != null) {
            if (takingBack) return@BackHandler
            if (!overlay && routes.review != null) routes.leaveReview()
            else if (chatLayer) controller.closeChat() else toolkit.dismissBackOverlay()
        }
        LeaveScreenBackHandler { controller.back() }
    }
    // HIS-008: timeline mode's look, also while a branch's take-back goes back (HIS-106)
    val reviewing = reviewPlay != null || rewindingBranch
    var playbackSettingsOpen by remember(game.id) { mutableStateOf(false) }
    // HIS-272: timeline mode's Jump to a turn
    var turnJumpOpen by remember(game.id) { mutableStateOf(false) }
    if (reviewPlay == null && turnJumpOpen) turnJumpOpen = false
    val openTurnJump = steadyHook { routes.reviewPlaying = false; turnJumpOpen = true }
    // HIS-239: the game log, personal UI over the table
    var logOpen by remember(game.id) { mutableStateOf(false) }
    val timeline = engine.timeline.events(engine, names)
    // A point no longer on the timeline (the device let it go) can't be looked at: timeline mode ends
    LaunchedEffect(reviewId, timeline) { if (reviewId != null && timeline.none { it.id == reviewId }) routes.leaveReview() }
    // HIS-075: while the other player makes a choice the event text says so (also with Event text off, never in timeline
    // mode); TBL-118: a refused control's shake meanwhile flashes it
    val choosing = if (reviewPlay == null) routes.choosingText(play) else null
    // TRN-066: what the band says reaches the report, once per change
    val waitLogged = remember(game.id) { AtomicReference<String?>(null) }
    // Web frame rate (owner, 2026-11-20: the desktop table stutters when plays happen): the table's hooks keep the same lambdas
    // while their captured values change (steadyHook), so a new lobby state alone doesn't compose the whole table again
    // LOB-145 (owner, 2026-11-29): the chat button opens Game, whatever was used last or is unread
    val chatOpener = steadyHook { controller.openChat(podUnread = podUnread.takeIf { podView != null }) }
    val desktopFrame = if (desktopLayout) DesktopFrame(dockOpen) else null
    // WEB-031, WEB-032: the desktop table's hotkeys (§6), never while a text field has the keyboard
    val hotkeys = remember(game.id) { TableHotkeys() }
    // WEB-090 (prod reports 9FNZGG, SLCCVC): a press on the table takes the keyboard from the dock's chat
    val dockFocus = remember(game.id) { DockFocus() }
    val bindings = currentKeyBindings()
    DesktopKeyboard.Listen(desktopLayout) { key ->
        if (!key.down || key.textField) return@Listen false
        val chord = KeyChord.of(key) ?: return@Listen false
        // A popup, Inspect, panel view or the chat over the table takes the keys but Esc (Compose's Back closes it)
        val layer = toolkit.hasBackOverlay || chatLayer
        fun did(what: String, done: Boolean): Boolean {
            AppLog.info("keys", "Hotkey ${chord.text} on the table: $what${if (done) "" else " (nothing to do)"}")
            return done
        }
        // §6: Enter is the open panel's go-on on the main button; 1–9 choose its Nth option
        if (chord == KeyChord("Enter")) return@Listen if (layer || key.repeat || toolkit.mainSlot.action == null) false
            else did("the panel's ${toolkit.mainSlot.action?.label}", hotkeys.main.tap?.invoke() != null)
        val digit = chord.key.singleOrNull()?.takeIf { !chord.ctrl && it in '1'..'9' }?.digitToInt()
        if (digit != null) return@Listen if (layer || key.repeat) false else did("option $digit", hotkeys.options.choose(digit))
        val action = bindings.actionOf(chord) ?: return@Listen false
        if (layer) return@Listen false
        // A held key repeats only the timeline's steps
        if (key.repeat && action != HotkeyAction.Previous && action != HotkeyAction.Next) return@Listen true
        val opponent = shown.opponent.value
        val side = play.engine?.viewer?.value ?: accountId
        val across = if (side == opponent) accountId else opponent
        fun pile(owner: String, zone: PlayZone) = play.board.containers.firstOrNull { it.zone == zone && it.accountId == owner }?.id
            ?.let { toolkit.openPublicPile(it); true } ?: false
        val events = timeline
        val at = routes.review?.let { cursor -> events.indexOfFirst { it.id == cursor } }?.takeIf { it >= 0 }
        when (action) {
            HotkeyAction.Main -> did("main button", hotkeys.main.tap?.invoke() != null)
            HotkeyAction.MainHold -> did("main button's hold", hotkeys.main.hold?.invoke() != null)
            HotkeyAction.Undo -> did("Undo", hotkeys.undo.tap?.invoke() != null)
            HotkeyAction.Fit -> did("zoom to fit", toolkit.fitTable?.invoke() != null)
            HotkeyAction.Stack -> did("Stack list", CombatStackRules.stack(play.board).cards.isNotEmpty().also { if (it) toolkit.stackContents() })
            HotkeyAction.Graveyard -> did("own graveyard", pile(side, PlayZone.GRAVEYARD))
            HotkeyAction.Exile -> did("own exile", pile(side, PlayZone.EXILE))
            HotkeyAction.OpponentGraveyard -> did("the other player's graveyard", pile(across, PlayZone.GRAVEYARD))
            HotkeyAction.OpponentExile -> did("the other player's exile", pile(across, PlayZone.EXILE))
            HotkeyAction.Mode -> did("next response mode", !takingBack && routes.nextResponseMode())
            HotkeyAction.Chat -> did("write in chat", (game.lifecycle == GameLifecycle.ACTIVE).also { if (it) controller.writeChat("the chat key") })
            HotkeyAction.Timeline -> when {
                reviewPlay != null -> did("timeline mode off", true).also { routes.leaveReview() }
                events.isNotEmpty() && !takingBack -> did("timeline mode on", true).also { routes.enterReview(events.last().id) }
                else -> did("timeline mode", false)
            }
            HotkeyAction.Previous -> did("previous event", at != null && at > 0).also { done ->
                if (done && at != null) { routes.reviewPlaying = false; routes.review = events[at - 1].id } }
            HotkeyAction.Next -> did("next event", at != null && at < events.lastIndex).also { done ->
                if (done && at != null) { routes.reviewPlaying = false; routes.review = events[at + 1].id } }
            HotkeyAction.Auto -> did("Auto", at != null).also { if (it) routes.reviewPlaying = !routes.reviewPlaying }
            else -> false
        }
    }
    // WEB-031 (owner playtest 2026-11-15): holding Ctrl (its hold key, WEB-035) keeps the response mode Control until it is let
    // go, back to the mode you had; another key with it is that key's hotkey (Ctrl+Z). Heard before the hotkeys above (it never
    // takes a key), so it sees every key pressed with it
    val holdScope = rememberCoroutineScope()
    val holdKey = remember(game.id) { HoldKey(holdScope, { name -> routes.holdControl(name) },
        { previous, why -> routes.releaseControl(previous, why) }) }
    DisposableEffect(holdKey) { onDispose { holdKey.release("the table closed") } }
    DesktopKeyboard.Listen(desktopLayout) { key ->
        val chord = bindings.keyOf(HotkeyAction.ControlHold) ?: return@Listen false
        val matches = KeyChord.holdOf(key) == chord
        when {
            matches && key.down && !key.repeat && !key.textField && !takingBack -> holdKey.press(key.key)
            matches && !key.down -> holdKey.release(key.lost?.let { "let go ($it)" } ?: "let go")
            key.down && !key.repeat && !matches && holdKey.held -> holdKey.release("${key.key} pressed with it")
        }
        false
    }
    // TBL-118 (owner 2026-11-19): the table's refusal bubbles, rising from what shook
    val refusalBubbles = rememberRefusalBubbles()
    CompositionLocalProvider(LocalEngineRoutes provides routes, LocalRefusedTap provides toolkit::refusedTap,
        LocalUnhiddenPlay provides unhidden, LocalLivePlay provides live, LocalRefusalBubbles provides refusalBubbles,
        LocalDesktopFrame provides desktopFrame, LocalTableHotkeys provides hotkeys.takeIf { desktopLayout },
        LocalPanelOptions provides hotkeys.options.takeIf { desktopLayout }) {
        Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
            // WEB-020: the desktop table's global top row
            if (desktopFrame != null) DesktopTopRow(game, play, accountId, toolkit, reviewing, hamburger.takeIf { !takingBack },
                if (reviewPlay != null) ({ routes.leaveReview() }) else null, changes, dockOpen,
                jumpToTurn = if (reviewPlay != null) openTurnJump else null,
                toggleDock = {
                    AppLog.info("game", "Desktop chat dock ${if (dockOpen) "folded away" else "shown"}")
                    // The docked chat doesn't turn into the side panel
                    if (dockOpen) controller.closeChat()
                    dockOpen = !dockOpen
                }, chat = {
                    // WEB-017, LOB-066, LOB-162 (owner, 2026-11-29): the dock's chat, unfolded and ready to type, on Game
                    controller.writeChat("the desktop chat button", podUnread.takeIf { podView != null })
                }, chatUnread = ChatTabs.buttonUnread(state.chatUnread, podUnread))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // HIS-113, HIS-021 (full e2e run 2026-11-15, CombatHoldTest): the table stays the same one throughout the game.
                // Its hooks worked out in its own call, Compose made the table anew as a combat's hold began and as it ended (when
                // the hooks' double-tap skip comes and goes), and all it held went with it: a finger already down
                // on it lost its hold and the pause, its gestures, its card animation. Worked out before it, and the table keyed,
                // Compose finds the same table. The app log says when a table is made and let go (TableSurface)
                // (owner playtest 2026-11-16, combat animations: it was still made anew as a combat's hold ended, on both phones,
                // and the attacker's band then closed at once on the new table, with nothing to fade.) Compose remembers each
                // lambda below, and one made only under a condition (the hold's skip, the centre text's tap) shifted what the
                // ones after it remembered, the table's key with them: every lambda is made whatever holds, a condition only
                // picks one, and the hooks have a group of their own, so nothing in them reaches the table's
                val rewindSettled = { _: String -> scope.launch { delay(rewindPause); motion.settled() }; Unit }
                val enterTimeline = steadyHook { routes.enterReview(timeline.last().id) }
                val openLog = steadyHook {
                    AppLog.info("game", "Game log opened: ${timeline.size} events, the newest \"${timeline.lastOrNull()?.description}\" " +
                        "(${timeline.lastOrNull()?.id?.take(8)}), older history ${if (shown.olderComplete) "complete" else "not all loaded"}")
                    logOpen = true
                }
                val leaveTimeline = { routes.leaveReview() }
                // TBL-150 (playtest Q): Auto keeps a beat after an event that resolved something you can see
                val reviewBeat = remember(game.id) { ReviewBeat() }
                SideEffect { reviewBeat.see(reviewPlay, moveMultiplier) }
                val reviewPanel: @Composable (@Composable () -> Unit) -> Unit = { _ ->
                    EngineReviewPanel(routes, timeline, accountId, landscape, playbackPause, reviewBeat) { playbackSettingsOpen = true }
                }
                val rewindPanel: @Composable (@Composable () -> Unit) -> Unit = { _ -> EngineRewindPanel(landscape) }
                val watch = { watchTapped = engine.startPlayback(); controller.engineSent() }
                val pausePlayback = { engine.pause(); controller.engineSent() }
                // WEB-090: the dock's focus modifier made once (web frame rate, owner 2026-11-20: a new one each composition
                // composed the dock and its chat again whenever the table did)
                val dockModifier = remember(dockFocus) { dockFocus.dock(Modifier) }
                val dock: @Composable () -> Unit = {
                    DesktopDock(dockModifier) { modifier -> ChatPanel(controller, accountId, modifier, docked = true) }
                }
                // Stack animation step 4's settle, made anew with each board, as one lambda that runs the latest (steadyNodeHook)
                val settle = steadyNodeHook(stackAnimation.settleHook(scope, play, moveMultiplier, routes.viewPause, gameWaits, motion::key, motion::settled))
                val gameId = game.id
                // The side of the board drawn (timeline mode's is always the player's own)
                val drawnFrom = play.engine?.viewer?.value ?: accountId
                val hooks = key("table hooks") { TableRuntimeHooks(chat = chatOpener,
                        navigation = hamburger.takeIf { !takingBack }, chatUnread = ChatTabs.buttonUnread(state.chatUnread, podUnread),
                        undo = { routes.undo() }, undoHold = { routes.holdUndo() }, undoShakes = routes.undoShake, undoShakeReason = routes.undoShakeReason,
                        opponentPresence = state.opponentPresence, gameActionsBlocked = locked,
                        errorMessage = state.connectionMessage ?: state.error, dismissError = controller::dismissSessionError,
                        resultControls = TableResultControls(interactive,
                            reject = { engine.answerSuggestion(false) { controller.engineSent() } },
                            accept = { engine.answerSuggestion(true) { controller.engineSent() } }),
                        controlsConnected = interactive && !locked && reviewPlay == null,
                        reviewing = reviewing, liveView = !reviewing, changes = changes,
                        // Stack animation step 4: the top entry's arrows play before the board's next step
                        onSceneSettled = if (reviewPlay != null) null else if (rewindingBranch) rewindSettled
                            else settle,
                        // Stack animation step 5: a repeat's resolution plays its effect's animations faster
                        sceneTimeShare = if (reviewPlay != null) 1.0 else stackAnimation.resolutionShare(play, unhidden),
                        // HIS-112: a play shown's entry appears on the Stack where it landed, never flying there again
                        landedEntries = stackAnimation.landed,
                        takenBack = reviewPlay == null && shown.transition?.undone != null,
                        sceneVersion = if (reviewPlay != null) null else motion.key(),
                        waitingLine = routes.waitingLine(play).also { line -> if (waitLogged.getAndSet(line) != line) AppLog.info("game", "Wait: $line") },
                        controlLine = if (reviewPlay == null) routes.controlLine(names) else null,
                        account = accountId.takeIf { it != drawnFrom },
                        timelinePlayback = when {
                            rewindingBranch -> TimelinePlaybackStatus.REWINDING
                            reviewPlay != null -> if (routes.reviewPlaying) TimelinePlaybackStatus.PLAYING else TimelinePlaybackStatus.PAUSED
                            else -> null
                        },
                        history = if (timeline.isNotEmpty() && !takingBack) enterTimeline else null,
                        log = if (timeline.isNotEmpty() && !takingBack) openLog else null,
                        returnCurrent = if (reviewPlay != null) leaveTimeline else null,
                        bottomPanel = when {
                            reviewPlay != null && timeline.isNotEmpty() -> reviewPanel
                            rewindingBranch -> rewindPanel
                            else -> null
                        },
                        centreAction = if (reviewPlay == null && (catchUp || pausedStop) && !takingBack && watchTapped <= shown.watched)
                            // HIS-094, HIS-106, HIS-108: what waits: a take-back held on the return, or the other player's moves
                            TableCentreAction(if (shown.branchStop) "${routes.opponentName} responded differently from here · ${PointerWords.tap(desktopLayout)} to continue"
                            else when (shown.takeBack?.undo) {
                                false -> "${routes.opponentName} responded differently · ${PointerWords.tap(desktopLayout)} to watch"
                                // HIS-299: the server's admin took the game back
                                true -> if (shown.takeBack?.by == GameTableChange.AdminRewind.AUTHOR) "The game was rewound · ${PointerWords.tap(desktopLayout)} to watch"
                                    else "${routes.opponentName} undid moves · ${PointerWords.tap(desktopLayout)} to watch"
                                null -> "${routes.opponentName} has made moves · ${PointerWords.tap(desktopLayout)} to watch"
                            }, watch)
                            else null,
                        boardTap = if (reviewPlay == null && playing && !shown.pausing && !takingBack) pausePlayback else null,
                        // LOB-136, LOB-137: chat bubbles, also in timeline mode (chat isn't game history); the own one
                        // waits while the chat covers the table (portrait)
                        // WEB-137, WEB-138: on the desktop table twice the size, the other player's shown while the dock is open
                        // too and gone by itself after a few seconds (a click reads it and closes it)
                        chatBubbles = if (desktopLayout) TableChatBubbles(state.chatDesktopBubble, state.chatSent, tableShown = true,
                            routes.opponentName, read = { controller.readChatBubble(gameId, it); controller.desktopChatBubbleGone(gameId, it) },
                            open = { controller.openChat(it) }, sentShown = { controller.chatSentShown(gameId, it) },
                            scale = ChatBubbleRules.DESKTOP_SCALE, incomingGone = { controller.desktopChatBubbleGone(gameId, it) })
                        else TableChatBubbles(state.chatBubble, state.chatSent, tableShown = !state.chatOpen || landscape,
                            routes.opponentName, read = { controller.readChatBubble(gameId, it) },
                            open = { controller.openChat(it) }, sentShown = { controller.chatSentShown(gameId, it) }),
                        // LOB-139: quick messages from your own Life panel, sent as any message; Write opens the chat
                        quickChat = TableQuickChat(interactive && game.lifecycle == GameLifecycle.ACTIVE && game.playId != null,
                            send = controller::sendQuickChat, write = { controller.writeChat() }),
                        // WEB-017: the game chat docked at the right (the Stack stays on the table, STK-007)
                        desktopDock = if (!chatDocked) null else dock,
                        // The device's shown state the table reads through its routes: a new one composes it again
                        shownVersion = shown.version,
                        jumpToTurn = if (reviewPlay != null) openTurnJump else null) }
                // WEB-068: a frame that composed this screen again says so in the frame times
                SideEffect { DebugJank.composed("screen"); TableProbes.part?.invoke("screen") }
                // Web frame rate (owner, 2026-11-20): the game as the table reads it, the same object across its revisions; and the
                // hooks the table had while the new ones are equal (Compose tells them apart by identity: new equal hooks
                // composed the whole table again with every composition of this screen)
                val tableGameShown = remember(game.id) { arrayOfNulls<GameSummary>(1) }
                val steadyGame = tableGame(tableGameShown[0], game)
                SideEffect { tableGameShown[0] = steadyGame }
                val hooksShown = remember(game.id) { arrayOfNulls<TableRuntimeHooks>(1) }
                val steadyHooks = hooksShown[0]?.takeIf { it == hooks } ?: hooks
                SideEffect { hooksShown[0] = steadyHooks }
                key(game.id) {
                    TableSurface(steadyGame, play, drawnFrom, landscape || desktopLayout,
                        if (desktopLayout) dockFocus.table(Modifier.fillMaxSize()) else Modifier.fillMaxSize(), connected = interactive && !locked && reviewPlay == null,
                        onIntent = toolkit::handle, toolkit = toolkit, runtime = steadyHooks)
                }
                // Over the top row (whose move/step/turn), never taking its taps; WEB-020: on the desktop table at the
                // battlefields' top, centred over them (the other player's seat box floats at their top left, WEB-016)
                Box(if (desktopFrame == null) Modifier.matchParentSize()
                    else Modifier.width((maxWidth.value - desktopFrame.dockWidth).coerceAtLeast(0f).dp).fillMaxHeight()
                        .padding(top = 4.dp)) {
                    EventTextOverlay(eventText, playbackPause, Modifier.align(Alignment.TopCenter), status = choosing,
                        flashes = toolkit.choiceFlashes)
                    TurnBannerOverlay(routes.banners, shown.show != null, accountId, names, Modifier.align(Alignment.Center))
                }
                // TBL-118: over everything on the table, never taking a tap
                RefusalBubbleOverlay(refusalBubbles, Modifier.matchParentSize())
            }
        }
    }
    // HIS-010, HIS-028: the timeline panel's gear opens the playback settings
    if (playbackSettingsOpen) PlaybackSettingsDialog(playbackPreferences, accountId) { playbackSettingsOpen = false }
    // HIS-272: Jump to a turn
    if (turnJumpOpen && reviewId != null) TurnJumpDialog(timeline, reviewId, accountId, names, shown.olderComplete, engine.historyLoading,
        earlier = { AppLog.info("timeline", "Jump to a turn: earlier turns asked for"); engine.loadOlder() },
        pick = { id, label ->
            AppLog.info("timeline", "Jump to a turn: $label (${id.take(8)}) from ${reviewId.take(8)}")
            turnJumpOpen = false; routes.reviewPlaying = false; routes.review = id
        }, dismiss = { turnJumpOpen = false })
    // HIS-239: the game log (the timeline's events and texts, HIS-091); it closes when a branch's take-back starts or timeline
    // mode opens
    if (logOpen && (takingBack || reviewPlay != null)) {
        AppLog.info("game", "Game log closed: ${if (takingBack) "a take-back started" else "timeline mode opened"}")
        logOpen = false
    }
    if (logOpen) {
        val lines = engine.timeline.log(engine, names)
        val olderComing = !shown.olderComplete
        GameLogPanel(lines, accountId, onDismiss = { AppLog.info("game", "Game log closed"); logOpen = false },
            onPick = { id ->
                // HIS-241: a line opens timeline mode at its event
                val line = lines.firstOrNull { it.event.id == id }
                // HIS-247: a log-only combat damage line opens it at the nearest event on the timeline
                AppLog.info("game", "Game log: line ${lines.indexOfFirst { it.event.id == id } + 1} of ${lines.size} tapped " +
                    "(${id.take(8)}, \"${line?.event?.description}\"): timeline mode opens " +
                    if (line == null || line.opens == id) "there" else "at the nearest timeline event ${line.opens.take(8)}")
                logOpen = false
                if (line != null) routes.enterReview(line.opens)
            },
            loadingOlder = olderComing && engine.historyLoading,
            onTop = {
                // HIS-172: the oldest line shown asks for older history, back to the game's first event
                if (olderComing && !engine.historyLoading) {
                    AppLog.info("game", "Game log: older events asked for (${lines.size} lines shown, the oldest ${lines.firstOrNull()?.event?.id?.take(8)})")
                    engine.loadOlder()
                }
            })
    }
    if (chatLayer) {
        Dialog(onDismissRequest = controller::closeChat, properties = edgeToEdgeDialogProperties()) {
            TrackGameDialogInput()
            Box(Modifier.fillMaxSize()) {
                ChatPanel(controller, accountId, Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (landscape) .5f else 1f))
            }
        }
    }
}

/**
 * Timeline mode on engine state (HIS-004, HIS-010–HIS-015, HIS-021): the strip (swipe or tap an event to look at the board
 * there), Previous / Auto / Next one event at a time up to the local head; automatic playback reaching the newest event
 * returns to play mode. View-only: no branching (HIS-019).
 */
@Composable
fun EngineReviewPanel(routes: EngineTableRoutes, events: List<HistoryTimelineEvent>, viewer: String, landscape: Boolean,
    pauseMillis: Long, beat: ReviewBeat? = null,
    /** HIS-268: a replay's panel: no Exit timeline, Auto greyed at the last event and stopping there. */
    replay: Boolean = false, onSettings: () -> Unit = {}) {
    val cursor = routes.review ?: return
    val at = events.indexOfFirst { it.id == cursor }.takeIf { it >= 0 } ?: return
    val engine = routes.engine
    // HIS-005 (owner 2026-11-07): coming near the oldest event held asks for older history, back to the game's first event;
    // also after each board published, as a page may bring only events the strip doesn't show (the next one is asked then)
    LaunchedEffect(at, events.size, engine?.shownVersion) { if (at < OLDER_HISTORY_MARGIN) engine?.loadOlder() }
    // HIS-023: whether Auto has stepped since it turned on (no beat before its first step)
    val autoStepped = remember { booleanArrayOf(false) }
    // HIS-270: at the playback speed chosen
    val speed = TimelineSpeed.factor
    LaunchedEffect(routes.reviewPlaying, cursor, speed) {
        if (!routes.reviewPlaying) { autoStepped[0] = false; return@LaunchedEffect }
        // HIS-268: a replay's Auto stops at the last event
        if (replay && at >= events.lastIndex) { routes.reviewPlaying = false; return@LaunchedEffect }
        val pause = TimelineSpeed.pause(pauseMillis.coerceIn(100L, 10_000L))
        val first = !autoStepped[0]
        // TBL-150 (playtest Q review): after an event that resolved something you can see, the beat too, by the board actually shown
        // (in the browser the cursor's board comes later); the pause counts from the step either way
        val started = uptimeMillis()
        val wait = if (beat == null) pause else withTimeoutOrNull(pause) {
            snapshotFlow { reviewAutoDelay(cursor, beat.shown, pause, first) }.filterNotNull().first()
        } ?: pause
        if (wait > pause) AppLog.info("timeline", "Auto at ${cursor.take(8)}: a beat of ${wait - pause} ms after its resolution, then the pause")
        delay((wait - (uptimeMillis() - started)).coerceAtLeast(0L))
        autoStepped[0] = true
        if (at >= events.lastIndex) { if (replay) routes.reviewPlaying = false else routes.leaveReview() }
        else {
            routes.review = events[at + 1].id
            if (replay && at + 1 >= events.lastIndex) {
                AppLog.info("timeline", "Replay Auto reached the last event ${events[at + 1].id.take(8)}: it stops there")
                routes.reviewPlaying = false
            }
        }
    }
    val position = HistoryPosition(cursor, HistoryMode.PLAYBACK, routes.reviewPlaying, cursor)
    val strip: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(TableTimelineHeight.dp)) {
            val gear = if (landscape) 36.dp else 40.dp
            HistoryTimeline(events, cursor, viewer, { routes.reviewPlaying = false }, { routes.review = it }, Modifier.fillMaxWidth(),
                loadingStart = engine != null && engine.historyLoading && engine.observedShown?.olderComplete == false,
                endInset = gear + 40.dp, scrubber = true)
            // HIS-270: the playback speed chip before the gear
            Row(Modifier.align(Alignment.CenterEnd).background(TimelineBarColor), verticalAlignment = Alignment.CenterVertically) {
                TimelineSpeedChip(Modifier.padding(start = 2.dp, end = 2.dp))
                IconButton(onClick = { routes.reviewPlaying = false; onSettings() }, modifier = Modifier.size(gear)) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Playback settings")
                }
            }
        }
    }
    val transport: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            HistoryTransport(position, at > 0, at < events.lastIndex,
                onPrevious = { routes.reviewPlaying = false; routes.review = events[(at - 1).coerceAtLeast(0)].id },
                onNext = { routes.reviewPlaying = false; routes.review = events[(at + 1).coerceAtMost(events.lastIndex)].id },
                onPlay = { routes.reviewPlaying = true }, onPause = { routes.reviewPlaying = false },
                // HIS-015, HIS-018 (owner, 2026-11-08): at the last event one tap leaves timeline mode, to where you were;
                // HIS-268: a replay has no Exit timeline, its Auto greyed there
                onExit = if (!replay && at == events.lastIndex && !routes.reviewPlaying) routes::leaveReview else null,
                autoEnabled = !replay || at < events.lastIndex)
        }
    }
    val desktop = LocalDesktopGeometry.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // WEB-021: on the desktop table the strip runs along the bottom band under your hand, Previous / Auto / Next take the
        // action area
        if (desktop != null) {
            Box(Modifier.align(Alignment.BottomStart).width((desktop.width - DesktopTable.ACTIONS).coerceAtLeast(0f).dp)
                .height(TableTimelineHeight.dp).padding(horizontal = 8.dp)) { strip() }
            Box(Modifier.align(Alignment.BottomEnd).width(DesktopTable.ACTIONS.dp).height(desktop.band.dp)) {
                DesktopScaled(DesktopTable.UI_SCALE) { transport() } }
        }
        // TBL-009: in landscape your life square, piles and emblems keep the bar's left end (the table's own grey bar
        // lies under them); the strip and Previous / Auto / Next share the rest
        // TBL-009 (owner, 2026-11-08): in the controls' fixed-width place at the bar's right end, your hand left of it
        else if (landscape) Row(Modifier.align(Alignment.BottomEnd).width(TablePresentation.Landscape.controls(maxWidth.value).dp)
            .height(tableBottomHeight(true, timeline = true).dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(TableTimelineHeight.dp)) { strip() }
            Box(Modifier.weight(1f).height(TableControlsHeight.dp)) { transport() }
        } else Column(Modifier.fillMaxWidth().height(tableBottomHeight(false, timeline = true).dp).background(TimelineBarColor)) {
            Box(Modifier.height(TableTimelineHeight.dp)) { strip() }
            Box(Modifier.fillMaxWidth().height(TableControlsHeight.dp)) { transport() }
        }
    }
}

/**
 * HIS-106: while a branch's take-back goes back to the branch point, the bottom bar has timeline mode's grey look, at play
 * mode's height and without the controls (no event strip, HIS-001).
 */
@Composable
fun EngineRewindPanel(landscape: Boolean) {
    // WEB-018: on the desktop table the action area
    LocalDesktopGeometry.current?.let { desktop ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
            Box(Modifier.width(DesktopTable.ACTIONS.dp).height(desktop.band.dp).background(TimelineBarColor).testTag("rewind-panel"))
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = if (landscape) Alignment.BottomEnd else Alignment.BottomCenter) {
        // TBL-009: in landscape the controls' fixed-width place at the bar's right end
        Box(Modifier.then(if (landscape) Modifier.width(TablePresentation.Landscape.controls(maxWidth.value).dp) else Modifier.fillMaxWidth())
            .height(tableBottomHeight(landscape).dp).background(TimelineBarColor).testTag("rewind-panel"))
    }
}

/** HIS-005: the last board timeline mode showed, kept while the next point's older history loads. */
private class ReviewKept { var board: TableBoard? = null }

/** What the engine table applied once: the last transition and the board reviewed; [drawn]: the table has drawn a live
 * board of this game (a transition applied later animates from it). */
private class AppliedMarks { var transition = 0L; var reviewed: String? = null; var drawn = false; var turnChange = 0L; var cueWithheld = -1L
    /** TBL-249: the serial of the last coin flip whose chip the table began ([coinFlipsShown]). */
    var coin = 0L }

/** Tests: what the engine table did with the boards it was given (main thread, after composition), with its player's
 * account id: each transition it applied, and whether it opened on it ([applied]'s `opened`: no board of the game drawn
 * before, so nothing animates); and each composition drawing a step of a branch's take-back (HIS-106, [rewinding]). */
object EngineTableProbe {
    @Volatile var applied: ((me: String, transition: EngineGame.Transition, opened: Boolean) -> Unit)? = null
    @Volatile var rewinding: ((me: String) -> Unit)? = null
    /** HIS-112, HIS-031: the flashes a special action's card starts as its play lands in it. */
    @Volatile var flashed: ((me: String, changes: List<TableChange>) -> Unit)? = null
    /** HIS-031 (playtest Q): the delta tags as they are once a board the table draws brought their change (each popping). */
    @Volatile var tagged: ((me: String, tags: List<ActiveTableChange>) -> Unit)? = null
    /** TBL-249: the coin chips the table began (their words as the chip says them). */
    @Volatile var coins: ((me: String, chips: List<String>) -> Unit)? = null
}

/**
 * TBL-249, HIS-283 (problem report FGB6Z9, owner 2026-12-12): the coin chips of the flips in [coins] after serial [taken], begun in
 * [changes] once each; on the table's first board ([opened]) none, those flips were made before it opened. The serial taken now.
 */
internal fun coinFlipsShown(coins: List<ShownCoin>, taken: Long, changes: TableChanges, viewer: String, names: Map<String, String>,
    opened: Boolean = false): Long {
    val fresh = coins.filter { it.serial > taken }
    if (fresh.isEmpty()) return taken
    val last = fresh.last().serial
    if (opened) {
        AppLog.info("game", "Coin flips up to $last made before the table opened for ${viewer.take(8)}: no chip")
        return last
    }
    // Flips the feed no longer holds (more than it keeps between two frames) can't be shown: said, not hidden
    if (fresh.first().serial > taken + 1 && taken > 0) AppLog.warn("game", "Coin flips ${taken + 1} to ${fresh.first().serial - 1} " +
        "left the feed before the table drew them: no chip for them")
    val flips = fresh.map { it.flip }
    changes.flipped(flips)
    AppLog.info("game", "Coin chips begun for ${viewer.take(8)} (flips ${fresh.first().serial}..$last): " +
        flips.joinToString { coinChipText(it, viewer, names) })
    EngineTableProbe.coins?.invoke(viewer, flips.map { coinChipText(it, viewer, names) })
    return last
}

/** TBL-249: a coin chip's words: who flipped ("You", the other player's name) and how it came out: "Bob lost", "You won"; a flip
 * nobody wins or loses (CR 705.2) by the side it came up, "Bob flipped heads". */
fun coinChipText(flip: CoinFlip, viewer: String, names: Map<String, String>): String =
    "${EngineEventText.coinFlipper(flip, viewer, names)} " +
        if (flip.called) (if (flip.won) "won" else "lost") else "flipped ${EngineEventText.coinSide(flip)}"

/** HIS-112, HIS-031: the flashes of transition [t] kept until the special action shown of their card in [held] lands in it; the tags
 * that come board by board ([EngineGame.Transition.stepChanges]) are kept as their boards bring them, never also from [t]'s sums
 * (playtest Q review: a morph turned face up showed +4/+6 for +2/+3). */
internal fun heldFlashesOf(t: EngineGame.Transition, held: Set<String>): List<TableChange> =
    if (t.jump) emptyList() else t.changes.filter { it.key.target in held &&
        !(t.stepChanges.isNotEmpty() && it.key.kind in EngineChanges.STEPPED) }

/** TBL-150 (playtest Q): timeline mode's board shown and the one before, for the beat Auto keeps after a resolution
 * ([reviewBeatMillis]). */
class ReviewBeat {
    private var before: TableBoard? = null
    private var now: TableBoard? = null

    /** The node of the board shown and the beat after it (state: Auto waits for the cursor's board, [reviewAutoDelay]). */
    var shown by mutableStateOf<Pair<String, Long>?>(null)
        private set

    /** Timeline mode shows [board] (null outside it) at Card move speed [multiplier]. */
    fun see(board: TableBoard?, multiplier: Float) {
        if (board == null) { before = null; now = null; shown = null; return }
        if (board.nodeId == now?.nodeId) return
        before = now
        now = board
        shown = board.nodeId to reviewBeatMillis(before, board, multiplier)
    }
}

/** The ending tools on engine state (TRN-046, TRN-064): suggestions are table changes, conceding an engine input. */
private fun engineEnding(routes: EngineTableRoutes, intent: TableActionIntent.Ending): Boolean {
    val game = routes.engine ?: return false
    val me = PlayerId(routes.viewer)
    val loss = game.observedShown?.opponent?.let { GameResult.Won(it) }
    if (intent.tool == EndingTool.SUGGEST_LOSS && loss == null) return false
    // The callback forms (the device may be in the browser's worker; Android answers at once)
    return routes.ending(intent.tool.name) { done ->
        when (intent.tool) {
            EndingTool.SUGGEST_WIN -> game.suggest(GameResult.Won(me), intent.note, done)
            EndingTool.SUGGEST_LOSS -> game.suggest(loss ?: GameResult.Draw, intent.note, done)
            EndingTool.SUGGEST_DRAW -> game.suggest(GameResult.Draw, intent.note, done)
            EndingTool.ACCEPT -> game.answerSuggestion(true, done)
            EndingTool.CONCEDE -> game.concede(done)
        }
    }
}
