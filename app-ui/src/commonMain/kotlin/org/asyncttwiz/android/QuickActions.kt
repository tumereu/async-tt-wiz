package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.uptimeMillis

data class QuickContext(val combatAreaId: String? = null,
    val playable: Boolean = true, val viewer: String? = null,
    /** Automatum on (I3): what the engine allows in combat now, once worked out ([automatumCombatQuickActions]). */
    val automatumCombat: org.asyncttwiz.automatum.CombatShown? = null,
    /** CMB-028: the active attack target lane (null: the defending player) and its name, for "Rest → <target>". */
    val combatTarget: String? = null, val combatTargetName: String = "",
    /** UI review round 2 #3: the viewer's own cast is open, so the step arrow can't act ([stepBlocked]). */
    val castOpen: Boolean = false,
    /** HIS-110 (owner, 2026-11-07): the other player's reveal panel is open: the main button is greyed until its OK. */
    val revealOpen: Boolean = false,
    /** CMB-040 (owner, 2026-11-05): how many of the defender's creatures the viewer placed as assumed blockers while
     * waiting for their blocks; null when not waiting for them. */
    val assumedBlockers: Int? = null,
    /** CMB-033 (owner, 2026-11-05): the go-on action of an open combat choice, shown on the main button. */
    val mainAction: MainAction? = null,
    /** CMB-098: the viewer's costs panel is open: the staging's quick actions are greyed until Back. */
    val costsOpen: Boolean = false)

/** A disabled action stays in place, greyed and inert; one [refused] says why on tap (Automatum on, I-D28). */
data class QuickAction(val name: String, val glyph: String, val intent: TableActionIntent, val badge: String? = null,
    val enabled: Boolean = true, val refused: String? = null)

/** Complete G11/G12 catalog. Phase offerings precede an explicit Stack target; never guess top. */
object QuickActions {
    const val contextualPositions = 3
    /** I-D49: the opening's quick actions with Automatum on. */
    const val MULLIGAN = "Mulligan"
    const val KEEP = "Keep"
    const val NO_MORE_MULLIGANS = "No more mulligans: the hand you keep would have no cards."
    /** While the viewer's status is exactly the opening status, they are still mulliganing: Mulligan and Keep (I-D49). */
    fun openingMulligan(play: TableBoard, viewer: String?) = PlayerStatus.opening(play.board, viewer)
    /** Only mulligan offerings: no step arrow for a player who would not otherwise see the strip. */
    fun mulliganOnly(play: TableBoard, viewer: String?) = openingMulligan(play, viewer) &&
        play.board.turn.accountId != viewer && play.board.effectiveAttentionHolder != viewer
    fun visible(play: TableBoard, viewer: String?) = viewer != null &&
        (play.board.turn.accountId == viewer || play.board.effectiveAttentionHolder == viewer || openingMulligan(play, viewer))
    /** The quick actions besides the Automatum toggles: Automatum's combat staging while it offers it (CMB-028,
     * CMB-034), else the viewer's opening (Mulligan and Keep, TRN-062). Nothing changes the game by hand (I-D52). */
    fun contextual(play: TableBoard, context: QuickContext): List<QuickAction> {
        if (!context.playable) return emptyList()
        val scope = TableActionScope(play.gameId, play.playId)
        automatumCombatQuickActions(play, context, scope)?.let { return it }
        if (!openingMulligan(play, context.viewer)) return emptyList()
        val taken = play.board.players.firstOrNull { it.accountId == context.viewer }?.mulligans ?: 0
        val more = GameRules.STANDARD.canMulligan(taken)
        // TRN-062 (owner problem report 5DDSKK): both greyed while the bottom after a mulligan is open
        val owed = AutomatumOpening.bottomOwed(play)
        if (owed > 0) return listOf(QuickAction(MULLIGAN, "⇄", TableActionIntent.OpeningMulligan(scope), enabled = false,
            refused = bottomFirst(owed)), QuickAction(KEEP, "", TableActionIntent.Keep(scope), enabled = false, refused = bottomFirst(owed)))
        return listOf(QuickAction(MULLIGAN, "⇄", TableActionIntent.OpeningMulligan(scope), enabled = more,
            refused = if (more) null else NO_MORE_MULLIGANS), QuickAction(KEEP, "", TableActionIntent.Keep(scope)))
    }
}

enum class PressAction { TAP, HOLD, TOOLTIP }

/** Same arbitration for pointer controls and focused host tests. Each press has one terminal action. */
class ActionPress(private val assignedHold: Boolean) {
    var consumed = false
        private set
    fun hold(): PressAction? {
        if (consumed) return null
        consumed = true
        return if (assignedHold) PressAction.HOLD else PressAction.TOOLTIP
    }
    fun release(): PressAction? {
        if (consumed) return null
        consumed = true
        return PressAction.TAP
    }
    fun cancel() { consumed = true }
}

/** Equal-width popup cells fill the space before the right-corner advance arrow. */
@Composable
fun QuickActionStrip(play: TableBoard, context: QuickContext, controller: TableActionController,
    endingPlayerColor: Color, modifier: Modifier = Modifier, perform: (TableActionIntent) -> Boolean = controller::perform,
    /** I-D46 (c): sends the viewer's own Automatum setting changes (Skip when I have no choice). */
    submit: (PlayAction) -> Boolean = { false },
    /** SYS-012: goes up to shake the main button (a refusal of an action made on it). */
    mainShakes: Int = 0,
    /** TBL-118 (owner 2026-11-19): why the main button shook last, said in its bubble. */
    mainShakeReason: String? = null,
    /** WEB-018: the desktop table's action area: the quick actions in a row over the main button, which is wider. */
    stacked: Boolean = false) {
    if (!context.playable) return
    // I-D46 (c): with Automatum on the row is the viewer's Automatum toggles, on either player's turn
    val toggles = AutomatumToggles.shown(play, context)
    val visible = QuickActions.visible(play, context.viewer)
    // TRN-063 (owner playtest 2026-11-09): an open panel's go-on action is the main button whenever it is open
    val panelMain = context.mainAction
    if (!visible && !toggles && panelMain == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Opponent's turn", color = Color.Black.copy(alpha = .38f), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val actions = if (toggles) emptyList() else QuickActions.contextual(play, context)
    val scope = TableActionScope(play.gameId, play.playId)
    Box(modifier, contentAlignment = Alignment.Center) {
        val engine = LocalEngineRoutes.current
        // TRN-016, TRN-017 (owner playtest 2026-11-06): the main button keeps one width whatever quick actions show; they
        // share the rest of the row equally
        val cells: @Composable RowScope.() -> Unit = {
                // I-D56 §14 (TRN-059): on engine state the toggles are the player's private settings for this game
                if (toggles && engine != null) EngineToggleCells(engine, true)
                for (action in actions) key(action.intent) {
                    // CMB-040: Clear of the assumed blocks works while the viewer waits for the defender
                    val assumed = (action.intent as? TableActionIntent.Combat)?.tool == CombatTool.ASSUME_CLEAR
                    InlinePopupCell(MenuControl(action.name, action.enabled && (assumed || controller.enabled(scope)), refused = action.refused) { perform(action.intent) },
                        quickActionLabel(action.name), owner = Color.Black, modifier = Modifier.weight(1f).height(48.dp))
                }
            }
            // I-D46 d: with Automatum on the main button (the step arrow, TRN-063) says what a tap does, in a neutral colour;
            // it is the one way to go on (UI review round 2 #1), Resolve included (STK-029, owner 2026-11-05). Owner playtest
            // 2026-11-03 #2: in the other player's turn only while the viewer holds priority or must decide; its room stays,
            // so the toggles don't move. I-D56 §14: on engine state only the viewer's own actions: hidden while the other
            // player must act
            // TRN-163, TRN-164 (owner 2026-11-19): what it holds comes from where the game really is for the player (the point the
            // view comes to rest at while playback is behind, else the live board), never from the step the table still animates
            // Read as snapshot state: a board published while the table still draws an older one (its steps, a Stack entry's
            // arrows holding it) changes what the button holds at once
            val version = engine?.engine?.shownVersion ?: 0L
            val real = engine?.real(play)
            val board = real?.board ?: play
            val realStatus = real?.status
            // TRN-063, STK-029, TRN-119 (owner playtest 2026-11-12; owner 2026-12-04): no press the device is about to make itself:
            // while it is about to step on by itself the button reads where those steps land ([EngineTableRoutes.real]); only
            // when no landing was published for them it holds nothing
            val ownStepHeld = real?.rest != true && engine?.ownStepHeld() == true
            val arrowAt = panelMain == null && (toggles || QuickActions.visible(board, context.viewer) && !QuickActions.mulliganOnly(board, context.viewer)) &&
                (engine?.arrowShown(realStatus) ?: stepArrowShown(play, context.viewer)) && !ownStepHeld
            // TRN-066, TRN-070: while the other player must act, its place holds the wait's Assume (or Cancel)
            val waitAt = if (arrowAt || panelMain != null) null else engine?.waitAction(realStatus, board.engine?.state)?.let { w ->
                if (context.revealOpen) EngineTableRoutes.WaitAction(w.label, w.icon, w.tooltip, REVEAL_BUSY, assumption = w.assumption, run = w.run) else w }
            // HIS-110: the reveal panel's own OK is the main button while it is open (other panels wait behind it)
            val main = panelMain
            val control = engine?.control() == true
            val step = AutomatumStep.of(board, control)
            // TRN-165, TBL-152 (C, owner 2026-12-04; problem report U93P7L): a choice of the player's that waits only for what
            // leads to it to play: the button isn't greyed, its press skips and the choice opens
            val choiceHold = if (arrowAt && step == AutomatumStep.Waiting && real?.rest != true) engine?.choiceHeld() else null
            val choiceAhead = choiceHold != null && engine?.skipNeeded() == true
            // TRN-119, TRN-166 (owner 2026-12-04, R1): reading a point ahead, the button shows its press itself only for Resolve,
            // Assume or a step press; anything else waiting there (a choice, a declaration, a reveal on the way) or a landing
            // that can't be foreseen shows Skip
            val skipWhy = mainSkipReason(panelMain != null, choiceHold.takeIf { choiceAhead }, real?.rest == true, real?.unknown == true,
                real?.revealOnWay == true, arrowAt, step, board.flowOpen, arrowAt || waitAt != null || engine?.quietWait(realStatus) != null)
            val skip = skipWhy != null
            val arrow = arrowAt && !skip
            val wait = waitAt.takeIf { !skip }
            // TRN-004 (owner playtest 2026-11-12): waiting on the other player with nothing on the button, its place says so quietly
            val quiet = if (arrow || panelMain != null || wait != null || skip) null else engine?.quietWait(realStatus)
            val says = step.words(board)
            val record = bottomBarRecord(main?.label ?: if (arrow) says else if (skip) SKIP_LABEL else wait?.label,
                if (toggles) null else actions.map { it.name }, quiet)
            RecordShown(record)
            // TRN-063, STK-029, TRN-004, TRN-163: each change of what the main button says reaches the app log, with what decided it
            LaunchedEffect(record) {
                val shown = engine?.engine?.observedShown
                val drawn = play.engine?.state
                val at = board.engine?.state
                AppLog.info("game", "Main button (seat ${context.viewer?.take(8)}): ${record.removePrefix(BOTTOM_BAR)} (panel ${panelMain?.label ?: "none"}, " +
                    "status ${realStatus?.let { it::class.simpleName } ?: "?"}${if (real?.landing == true) " where the phone's own steps land" else
                        if (real?.unknown == true) ", the phone's own steps' landing unknown" else if (real?.rest == true) " at the rest point ahead" else ""}" +
                    "${if (real?.revealOnWay == true) ", a reveal on the way" else ""}${skipWhy?.let { ", Skip: $it" } ?: ""}, " +
                    "own step held $ownStepHeld, show ${shown?.show?.kind?.let { it::class.simpleName } ?: "none"}, own action shown ${shown?.ownActionShown}, " +
                    "from ${board.nodeId.take(8)}${if (at != null) " at turn ${at.turn.number} ${at.turn.step}" else ""}" +
                    // Problem report B7UZB5: the step the table still draws when it is behind what the button says
                    (if (drawn != null && at != null && drawn !== at) ", the table drawing ${play.nodeId.take(8)} at turn ${drawn.turn.number} ${drawn.turn.step}" else "") +
                    ", stack ${at?.stack?.size ?: 0})")
            }
            // TRN-165 (C): a choice held behind animations with nothing left to skip should not happen: the greyed button stays
            val stuckChoice = choiceHold.takeIf { !choiceAhead }
            LaunchedEffect(stuckChoice) {
                if (stuckChoice != null) AppLog.warn("game", "Main button greyed: the player's choice is held ($stuckChoice) with nothing left to skip")
            }
            // TRN-063 (owner, 2026-11-06): a main button action is the player's own action, whose result the working sign
            // waits for; one not taken drops it
            fun own(action: () -> Boolean) { engine?.ownAction(); if (!action()) engine?.ownActionDropped() }
            // TRN-057 (reports P2XUER, 3WWPA8): every press goes into the app log, with what the button said and the step
            fun pressed(label: String, hold: Boolean = false) = engine?.engine?.logPress(board, label, hold)
            // TRN-063 (owner playtest 2026-11-09): a second tap within a very short time of the first is ignored, whatever the button
            // says by then (a double tap on Cast never also passes)
            val fallbackPress = remember { longArrayOf(Long.MIN_VALUE / 2) }
            fun taken(label: String): Boolean {
                val now = uptimeMillis()
                val game = engine?.engine
                val ok = game?.pressTaken(now) ?: (now - fallbackPress[0] >= MainButtonGuard.MILLIS).also { if (it) fallbackPress[0] = now }
                if (!ok) AppLog.info("game", "Main button: a quick second tap on \"$label\" ignored (within ${MainButtonGuard.MILLIS} ms of the last press)")
                return ok
            }
            // TRN-165 (owner 2026-11-19): a press while the view still waits on something skips that first; it is made now, or on
            // the board the skip brings (below)
            fun press(label: String, hold: Boolean, action: () -> Unit) {
                pressed(label, hold)
                if (engine?.skipFirst(label, hold) != true) action()
            }
            val next = { own { perform(TableActionIntent.Next(scope)) } }
            val endTurn = { own { perform(TableActionIntent.End(scope)) } }
            // TRN-017, STK-029 (owner 2026-11-07): holding Resolve is the Resolve chain
            val resolveChain: (() -> Unit)? = engine?.let { routes -> { own { routes.holdResolve() } } }
            val blocked = stepBlocked(board, context.castOpen, context.automatumCombat.takeIf { board.nodeId == play.nodeId }, context.revealOpen)
                ?.let { combatWords(it, board, context.viewer, engine?.opponentName) }
            // TRN-165: what a press waiting for its skip's board makes there, as the button holds it now (a panel's go-on never waits)
            val target = when {
                main != null -> null
                arrow -> MainPress(says, controller.enabled(scope) && blocked == null && step != AutomatumStep.Waiting, next,
                    if (step == AutomatumStep.Resolve) resolveChain else endTurn)
                wait != null -> MainPress(wait.label, wait.refusal == null, { own { wait.run(); true } }, wait.hold?.let { h -> { own { h(); true } } })
                else -> null
            }
            val currentTarget by rememberUpdatedState(target)
            val pending = engine?.pendingPress
            LaunchedEffect(pending, version) {
                val p = pending ?: return@LaunchedEffect
                if (version < p.version) return@LaunchedEffect
                engine?.pendingPress = null
                val now = currentTarget
                // TRN-119, R1: Skip presses nothing where it stops
                if (p.label == SKIP_LABEL) {
                    AppLog.info("game", "Main button Skip ${if (p.hold) "held" else "tapped"}: stopped where the player acts next, nothing pressed; the button now " +
                        (now?.let { "says \"${it.label}\"${if (!it.enabled) ", greyed" else ""}" } ?: "holds no press") + " (board v$version)")
                    return@LaunchedEffect
                }
                if (now != null && madeAfterSkip(p.label, now)) {
                    AppLog.info("game", "Main button ${if (p.hold) "hold" else "tap"} \"${p.label}\" made after its skip (board v$version)")
                    if (p.hold) (now.hold ?: now.tap)() else now.tap()
                } else {
                    val line = "Main button ${if (p.hold) "hold" else "tap"} \"${p.label}\" not made after its skip: the button now " +
                        (now?.let { "says \"${it.label}\"${if (!it.enabled) ", greyed" else ""}" } ?: "holds nothing") + " (board v$version)"
                    // TRN-119: a press shown where the phone's own steps were foreseen to land and not made there: a wrong guess, or
                    // the other player's move arrived meanwhile
                    if (p.landing) AppLog.warn("game", "$line; it was pressed where the phone's own steps were foreseen to land")
                    else AppLog.info("game", line)
                }
            }
            DisposableEffect(engine) { onDispose { engine?.pendingPress = null } }
            val working = rememberSlowActionSign { engine?.ownActionPending(play) == true } && (arrow || wait != null)
            val mainButton: @Composable (Modifier) -> Unit = { place -> Box(place.shaken(mainShakes, mainShakeReason, "main button refusal")) {
                if (main != null) MainActionArrow(MainAction(main.label, main.icon, main.refusal, main.tooltip, main.swords) {
                    pressed(main.label); own { main.run(); true } }, controller.enabled(scope) || panelMain != null, Modifier.fillMaxWidth(), ::taken)
                // TRN-164, TRN-165: while playback is behind its rest point, a press skips there first (made there when it may act)
                // TRN-119, TRN-165 (owner 2026-12-04, R1): Skip: everything in the way is skipped, stopping where the player acts next
                else if (skip) MainSkipButton(Modifier.fillMaxWidth(), onHold = {
                    AppLog.info("game", "Main button Skip held: $skipWhy"); press(SKIP_LABEL, true) {}
                }) {
                    if (taken(SKIP_LABEL)) { AppLog.info("game", "Main button Skip tapped: $skipWhy"); press(SKIP_LABEL, false) {} }
                }
                else if (arrow) AutomatumStepArrow(board, controller.enabled(scope) || real?.rest == true, Modifier.fillMaxWidth(),
                    onHold = { press(says, true, endTurn) },
                    onResolveHold = resolveChain?.let { chain -> { press(says, true, chain) } },
                    blocked = blocked,
                    resolveTip = "Resolve: pass, so the top of the Stack resolves once ${engine?.opponentName ?: "the other player"} passes too",
                    control = control) {
                    if (taken(says)) press(says, false, next)
                }
                else if (wait != null) EngineWaitArrow(EngineTableRoutes.WaitAction(wait.label, wait.icon, wait.tooltip, wait.refusal,
                    wait.hold?.let { hold -> { press(wait.label, true) { own { hold(); true } } } }, wait.holdName, wait.assumption) {
                    if (taken(wait.label)) press(wait.label, false) { own { wait.run(); true } } }, Modifier.fillMaxWidth())
                else if (quiet != null) QuietWaitStatus(quiet, Modifier.fillMaxWidth())
                else Spacer(Modifier.fillMaxWidth().height(48.dp))
                // TRN-075: the move passed to you: one pulse in your colour
                MoveCuePulse(engine?.moveCue ?: 0, Modifier.matchParentSize().clip(AdvanceArrowShape))
                // TRN-063: over the Assume violet the working sign sweeps white
                if (working) SlowActionShimmer(Modifier.matchParentSize().clip(AdvanceArrowShape),
                    if (main == null && !arrow && wait != null && assumeLook(wait)) Color.White else AutomatumViolet)
            } }
        // WEB-018 (owner playtest 2026-11-15: "no need for such a large margin"): only the quick actions' gap between the rows
        if (stacked) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DesktopTable.ACTION_GAP.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DesktopTable.ACTION_GAP.dp), content = cells)
            // WEB-018: the right two thirds of the bottom row, Undo (the action area's) in the first third
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                mainButton(Modifier.width(DesktopTable.mainWidth(maxWidth.value).dp))
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp), content = cells)
            mainButton(Modifier.width(MainButtonWidth))
        }
    }
}

/**
 * TRN-119, TRN-164, TRN-165 (owner 2026-12-04, R1): why the main button shows Skip instead of what it would hold, or null. Not
 * while a panel's go-on is on it ([panelOpen]). Skip: a choice of the player's waits only for what leads to it to play
 * ([choiceAhead]: the hold's reason, C); where the phone's own steps land can't be foreseen ([unknown]); or, reading a point
 * ahead of the shown one ([ahead]: a rest point, a landing), a reveal opens on the way there ([revealOnWay]; [holds]: the button
 * holds anything there, a press, an Assume or the quiet status), or the step arrow ([arrow]) there is no press it shows itself
 * ([AutomatumStep.pressedAhead]: a choice there when [flowOpen], else a declaration).
 */
fun mainSkipReason(panelOpen: Boolean, choiceAhead: String?, ahead: Boolean, unknown: Boolean, revealOnWay: Boolean, arrow: Boolean,
    step: AutomatumStep, flowOpen: Boolean, holds: Boolean): String? = when {
    panelOpen -> null
    choiceAhead != null -> "a choice of the player's waits for what leads to it ($choiceAhead)"
    unknown -> "where the phone's own steps land can't be foreseen"
    ahead && revealOnWay && holds -> "a reveal on the way"
    ahead && arrow && !step.pressedAhead -> "${step.label} waits ahead (${if (flowOpen) "a choice" else "a declaration"})"
    else -> null
}

/** TRN-165: what the main button does as it holds it now: its words ([label]), whether a press acts ([enabled]), its tap and its
 * hold (null: none). */
class MainPress(val label: String, val enabled: Boolean, val tap: () -> Unit, val hold: (() -> Unit)?)

/** TRN-166: whether a press of the main button saying [pressed], waiting for its skip's board, is made there: the button holds
 * [now] there, and it still says the same and isn't greyed (else only the skip was made). */
fun madeAfterSkip(pressed: String, now: MainPress?): Boolean = now != null && now.label == pressed && now.enabled

/** TRN-017: the main button's one width, whatever quick actions show beside it. */
val MainButtonWidth = 112.dp

val AdvanceArrowShape = GenericShape { size, _ ->
    val tip = size.height / 4f
    moveTo(0f, 0f)
    lineTo(size.width - tip, 0f)
    lineTo(size.width, size.height / 2f)
    lineTo(size.width - tip, size.height)
    lineTo(0f, size.height)
    close()
}

fun quickActionLabel(name: String) = ringShortLabel(name)

/** What the bottom bar shows, for the record of shown texts ([LocalShownTexts], the e2e tests' phones): the main button's
 * words ([main]; null: none), the quiet waiting status in its place ([quiet], TRN-004) and the quick actions besides the
 * settings toggles ([actions]; null: the toggles). */
fun bottomBarRecord(main: String?, actions: List<String>?, quiet: String? = null): String =
    "$BOTTOM_BAR${main ?: "none"}${quiet?.let { " · status $it" } ?: ""} · quick actions: ${actions?.joinToString(", ") ?: "settings"}"

/** The test tag of the quiet waiting status in the main button's place (TRN-004). */
const val QUIET_WAIT_TAG = "quiet-wait"

/**
 * TRN-004 (owner playtest 2026-11-12): while the player waits on the other player and the main button holds nothing, its
 * place says so in plain words ("Bob's answer…"), quietly: grey words, no button shape, nothing to tap, so the pause
 * doesn't read as lag.
 */
@Composable
fun QuietWaitStatus(text: String, modifier: Modifier = Modifier) {
    Box(modifier.height(48.dp).testTag(QUIET_WAIT_TAG).semantics(mergeDescendants = true) {}, contentAlignment = Alignment.Center) {
        Text(text, color = MenuInk.copy(alpha = .55f), fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2,
            textAlign = TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp))
    }
}

/** The start of every [bottomBarRecord]. */
const val BOTTOM_BAR = "Bottom bar: main button "

/** Name-only hold tooltip, unless a real hold command is assigned. Never invokes click on release. */
@Composable
fun ActionSquare(name: String, glyph: String, enabled: Boolean, modifier: Modifier = Modifier,
    fill: Color = Color.Transparent, badge: String? = null, selected: Boolean = false,
    holdName: String? = null, onHold: (() -> Unit)? = null, ink: Color? = null,
    gestureKey: Any? = null, icon: (@Composable () -> Unit)? = null, compactContent: Boolean = false,
    /** What holding it shows when no hold command is assigned (its [name] otherwise). */
    tooltip: String? = null,
    /** Greyed with a reason ([tooltip]): it reads as disabled to accessibility, while a tap still reaches [onClick] (which shakes it). */
    refused: Boolean = false,
    /** WEB-031: the hotkeys that press it (the desktop table's main button and Undo): a key's tap is a tap, its hold the hold. */
    keys: ControlKeys? = null, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    val haptic = LocalHapticFeedback.current
    val performHold: (() -> Unit)? = onHold?.let { action -> { haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick); action() } }
    val currentPerformHold by rememberUpdatedState(performHold)
    var holdTip by remember(name) { mutableStateOf(false) }
    var pressed by remember(name) { mutableStateOf(false) }
    // WEB-028 (§5): on the desktop layout a right-click does the hold action, and resting the pointer shows the tooltip
    val desktop = LocalAppLayout.current == AppLayout.Desktop
    val foreground = ink ?: if (fill == Color.Transparent) LocalContentColor.current else Color.White
    ControlKeysTarget(keys, tap = {
        if (enabled) { AppLog.info("game", "A hotkey pressed $name"); click() }
        else AppLog.info("game", "A hotkey pressed $name: greyed, nothing done")
    }, hold = {
        if (enabled && currentPerformHold != null) { AppLog.info("game", "A hotkey held $name"); currentPerformHold?.invoke() }
        else AppLog.info("game", "A hotkey held $name: no hold action now")
    })
    // Pressed, the whole control shrinks a little and takes the tint edge to edge: its shape, outline and shadow from [modifier]
    // too (owner 2026-11-22: the main button's "Resolve" left a strip at its left untouched when only its inside shrank)
    Box(Modifier.graphicsLayer {
        scaleX = if (pressed) .92f else 1f; scaleY = scaleX
    }.then(modifier).then(if (compactContent) Modifier.height(48.dp) else Modifier.size(48.dp)).background(fill).hoverLook(HoverLook.Tint(foreground), enabled && !refused).drawWithContent {
        drawContent()
        if (pressed && enabled) drawRect(foreground.copy(alpha = .16f))
    }.onKeyEvent { event ->
        if (enabled && event.key in listOf(Key.Enter, Key.Spacebar, Key.DirectionCenter)) {
            // TRN-057 (reports P2XUER, 3WWPA8): a press that isn't a finger on the screen says so in the app log
            if (event.type == KeyEventType.KeyUp) { AppLog.info("game", "A key pressed $name"); click() }
            true
        } else false
    }.focusable(enabled).semantics(mergeDescendants = true) {
        contentDescription = name
        role = Role.Button
        if (!enabled || refused) disabled()
        this.selected = selected
        onClick(name) { if (enabled) { AppLog.info("game", "An accessibility action pressed $name"); click(); true } else false }
        if (holdName != null) customActions = listOf(CustomAccessibilityAction(holdName) {
            if (enabled) { currentPerformHold?.invoke(); true } else false
        })
    }.then(if (!desktop) Modifier else Modifier.desktopControl(listOf(name, enabled, holdName, gestureKey), onRight = {
        if (!enabled) Unit
        else if (currentPerformHold != null) { AppLog.info("game", "A right-click held $name"); currentPerformHold?.invoke() }
        else holdTip = true
    }, onHover = { holdTip = it })).pointerInput(name, desktop) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                // WEB-028: the mouse moving over it keeps the hover tooltip; a press or a release takes it away
                if (desktop) { if (event.changes.any { !it.isConsumed && it.pressed != it.previousPressed }) holdTip = false }
                else if (event.changes.any { it.position != it.previousPosition || !it.pressed }) holdTip = false
            }
        }
    }.pointerInput(name, enabled, holdName, gestureKey) {
        var press = ActionPress(onHold != null)
        var capturedClick: (() -> Unit)? = null
        var capturedHold: (() -> Unit)? = null
        detectTapGestures(
            onPress = {
                capturedClick = click; capturedHold = currentPerformHold
                press = ActionPress(capturedHold != null)
                pressed = enabled
                try { if (!tryAwaitRelease()) press.cancel() }
                finally { holdTip = false; pressed = false }
            },
            onTap = { if (enabled && press.release() == PressAction.TAP) capturedClick?.invoke() },
            onLongPress = {
                if (enabled) when (press.hold()) {
                    PressAction.HOLD -> capturedHold?.invoke()
                    PressAction.TOOLTIP -> holdTip = true
                    else -> Unit
                }
            })
    }, contentAlignment = Alignment.Center) {
        if (icon != null) CompositionLocalProvider(LocalContentColor provides foreground) { icon() }
        else MenuIcon(name, tint = foreground)
        if (badge != null) Icon(menuIcon(if (badge == "↷") "Tap" else if (badge == "↓") "Draw one" else "Next step"),
            null, Modifier.align(Alignment.BottomEnd).padding(2.dp).size(12.dp), tint = foreground)
        if (holdTip) HoldTooltip(tooltip ?: name)
    }
}
