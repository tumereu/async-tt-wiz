package org.asyncttwiz.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.PodGridView as GridViewData

/** Selection is personal UI state; neither the board nor the pool predicts a pick. */
class PodGridRules(val board: GridPublicBoard, mine: GridPrivateView) {
    val myTurn = board.currentPlayer == mine.player && board.id == mine.headGridId

    fun positions(line: GridLine): List<Int> = line.positions()

    fun canSelect(line: GridLine) = myTurn && positions(line).any { board.positions.getOrNull(it) != null }
    fun highlighted(position: Int, line: GridLine?) = line != null && canSelect(line) && position in positions(line)
}

/** Picker colours: yours as at the table, then one per other member in seating order. */
fun podGridColors(seating: List<String>, me: String): Map<String, Color> {
    val others = listOf(OpponentTableColor, Color(0xff3457b3), Color(0xffb7791f))
    return (listOf(me to OwnTableColor) + seating.filter { it != me }.mapIndexed { index, player -> player to others[index % others.size] })
        .toMap()
}

/** One grid card: shown in place as dealt, its picker, whether it was discarded, whether it is a refill card. */
data class PodGridCell(val copy: DraftCopy?, val pickedBy: String?, val discarded: Boolean, val refill: Boolean)

/**
 * [latest] is the grid's newest board (see [gridBoardStages]): only there are a finished grid's unpicked cards
 * discarded; a board before a refill had none.
 */
fun podGridCells(board: GridPublicBoard, slots: List<GridPublicSlot> = board.slots, latest: Boolean = true): List<PodGridCell> =
    slots.map { PodGridCell(it.copy, it.pickedBy, latest && board.finished && it.pickedBy == null && it.copy != null, it.refill) }

/**
 * The picks whose line band passes under [position], in drawing order: the latest pick first, so each earlier pick's
 * band lies on top of later ones (where lines cross, the card went to the earlier pick, whose band frames it).
 */
fun podGridBands(picks: List<GridPublicPickLog>, position: Int): List<GridPublicPickLog> =
    picks.filter { pick -> pick.line?.positions()?.contains(position) == true }.asReversed()

/** Sub-label of one of a refilled grid's boards; null for a grid with one board. */
fun podGridStageLabel(index: Int, count: Int): String? = when {
    count < 2 -> null
    index == 0 -> "Before refill"
    count == 2 -> "After refill"
    else -> "After refill $index"
}

/** Your current pick first, then the other open grids in number order, then finished grids (as the server orders them). */
fun podGridOrder(view: GridViewData): List<GridPublicBoard> {
    val head = view.publicView.grids.firstOrNull { it.id == view.mine.headGridId && it.currentPlayer == view.mine.player }
    return listOfNotNull(head) + view.publicView.grids.filter { it != head }.sortedBy { it.number } + view.publicView.finishedGrids
}

fun podGridHeader(board: GridPublicBoard, view: GridViewData, totalGrids: Int, members: List<AccountIdentity>): String {
    val me = view.mine.player
    val status = when {
        board.finished -> "Finished"
        board.currentPlayer == me && board.id == view.mine.headGridId -> "Your pick"
        board.currentPlayer == me -> "Your pick next"
        else -> "Waiting for " + (members.find { it.accountId == board.currentPlayer }?.username ?: "other players")
    }
    return "$status · Grid ${board.number}/$totalGrids"
}

/** DRF-295, DRF-326: how long the Grid screen's slides and fades take at Card move speed 1× (TBL-038 scales them). */
const val PodGridSwapMillis = 450

/** [PodGridSwapMillis] at Card move speed [multiplier] (TBL-038). */
fun podGridMotionMillis(multiplier: Float): Int = (PodGridSwapMillis / cardMoveMultiplier(multiplier)).roundToInt().coerceAtLeast(1)

/** DRF-295: the share of the move the grid you picked from takes to fade out while your next grid rises into its place, and
 * the share the waiting text takes to fade out when a grid reaches your pick (DRF-326). */
const val PodGridFadeShare = .55f

/** DRF-295: the share of the move after which the grid you picked from fades back in at its place. */
const val PodGridReturnShare = .65f

/**
 * One change between two views of a Grid draft, which the Grid screen animates and logs (DRF-295, DRF-326): no grid nor the
 * waiting text appears, disappears or jumps at once.
 */
sealed interface PodGridChange {
    /** Your pick on grid [grid] was taken: it slides to its place among the other grids while [next], your next grid, slides
     * up into the pick spot (the picked grid fading out over it and back in at its place, DRF-295), or with none ([next] null)
     * the waiting text fades in above. */
    data class PickTaken(val grid: Int, val next: Int?) : PodGridChange
    /** Grid [grid] became your pick while you waited: it slides up into the pick spot, its arrows fading in, and the waiting
     * text fades out. */
    data class PickReached(val grid: Int) : PodGridChange
    /** Grid [grid] shows for the first time (a new round's grids opening): it fades in while the others slide to make room. */
    data class Opened(val grid: Int) : PodGridChange
    /** [player] took a line of grid [grid] (shown before): the pick's band and avatars fade in. */
    data class Picked(val grid: Int, val player: String) : PodGridChange
    /** Grid [grid] was refilled: its After refill board fades in under its board, now Before refill. */
    data class Refilled(val grid: Int) : PodGridChange
    /** Grid [grid] finished: it slides into the finished grids, latest first, its discarded cards dimming. */
    data class Finished(val grid: Int) : PodGridChange
}

/** The grid you pick from now, if any. */
fun podGridHead(view: GridViewData): GridPublicBoard? =
    view.publicView.grids.firstOrNull { it.id == view.mine.headGridId && it.currentPlayer == view.mine.player }

/** DRF-326: what changed on the Grid screen from [before] to [after], in the order the log tells it. */
fun podGridChanges(before: GridViewData, after: GridViewData): List<PodGridChange> = buildList {
    val was = podGridHead(before)
    val now = podGridHead(after)
    if (was != null && was.id != now?.id) add(PodGridChange.PickTaken(was.number, now?.number))
    else if (was == null && now != null) add(PodGridChange.PickReached(now.number))
    val seen = (before.publicView.grids + before.publicView.finishedGrids).associateBy { it.id }
    val all = after.publicView.grids + after.publicView.finishedGrids
    all.filter { it.id !in seen }.sortedBy { it.number }.forEach { add(PodGridChange.Opened(it.number)) }
    // The log only grows; what is new in it are picks (of grids seen before: a grid opening shows its picks with it)
    val earlier = before.publicView.log.groupingBy { it }.eachCount().toMutableMap()
    after.publicView.log.forEach { pick ->
        val left = earlier[pick] ?: 0
        if (left > 0) earlier[pick] = left - 1
        else seen[pick.gridId]?.let { add(PodGridChange.Picked(it.number, pick.player)) }
    }
    all.forEach { board ->
        val old = seen[board.id] ?: return@forEach
        if (gridBoardStages(board, after.publicView.log).size > gridBoardStages(old, before.publicView.log).size)
            add(PodGridChange.Refilled(board.number))
    }
    val open = before.publicView.grids.map { it.id }.toSet()
    after.publicView.finishedGrids.filter { it.id in open }.forEach { add(PodGridChange.Finished(it.number)) }
}

/** The log's words for [this] change, with [names] for players. */
fun PodGridChange.describe(names: (String) -> String): String = when (this) {
    is PodGridChange.PickTaken -> if (next != null) "grid $grid picked: it goes to its place, fading out and back in, as grid $next " +
        "slides up into your pick" else "grid $grid picked, your last queued: it goes to its place as the waiting text fades in"
    is PodGridChange.PickReached -> "grid $grid reached your pick: it slides up into the pick spot as the waiting text fades out"
    is PodGridChange.Opened -> "grid $grid opened: it fades in"
    is PodGridChange.Picked -> "${names(player)} picked on grid $grid: the band and avatars fade in"
    is PodGridChange.Refilled -> "grid $grid refilled: its After refill board fades in"
    is PodGridChange.Finished -> "grid $grid finished: it slides into the finished grids"
}

/** The Grid screen's entries, top to bottom: the waiting text (while you have no grid to pick from) and then the grids. */
private const val PodGridWaitingKey = "waiting"

/**
 * DRF-326: what the Grid screen (or one grid's boards) last showed, so that what changes slides and fades: each entry slides
 * from where it was drawn to its new place, and an entry composed after the first showing fades in.
 */
private class PodGridMotion(val scope: CoroutineScope) {
    var millis = PodGridSwapMillis
    /** The first showing is over: entries composed from now on are new. */
    var settled = false
    private val places = HashMap<String, Float>()
    /** [key]'s entry was placed at [y]: from a place it had before, it slides there, [rising] told whether it moves up. */
    fun placed(key: String, y: Float, slide: Animatable<Float, AnimationVector1D>, rising: (Boolean) -> Unit) {
        val before = places.put(key, y) ?: return
        if (before == y) return
        // From where it is drawn now (mid-slide too) to its new place; set before this frame draws
        val from = before + slide.value - y
        rising(from > 0f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            slide.snapTo(from)
            slide.animateTo(0f, tween(millis, easing = FastOutSlowInEasing))
            rising(false)
        }
    }
    fun forget(key: String) { places.remove(key) }
}

/** DRF-326: [key]'s entry slides from where it was placed before to its new place; one rising (or with [above] more than 0) is
 * drawn over the entries it passes. */
@Composable
private fun Modifier.podGridSlide(motion: PodGridMotion, key: String, above: Float = 0f): Modifier {
    val slide = remember(key) { Animatable(0f) }
    var rising by remember(key) { mutableStateOf(false) }
    DisposableEffect(key) { onDispose { motion.forget(key) } }
    return zIndex(maxOf(above, if (rising) 1f else 0f))
        .onPlaced { motion.placed(key, it.positionInParent().y, slide) { up -> if (rising != up) rising = up } }
        .graphicsLayer { translationY = slide.value }
}

/** DRF-326: an entry composed after [motion]'s first showing fades in; earlier ones show at once. */
@Composable
private fun rememberPodGridFade(motion: PodGridMotion): Animatable<Float, AnimationVector1D> {
    val fade = remember { Animatable(if (motion.settled) 0f else 1f) }
    LaunchedEffect(fade) { if (fade.value < 1f) fade.animateTo(1f, tween(motion.millis)) }
    return fade
}

/** One view's changes ([PodGridChange]); a new one for each new view, so each is played and logged once. */
private class PodGridStep(val changes: List<PodGridChange>)

@Composable
fun PodGridView(
    view: GridViewData?,
    totalGrids: Int,
    definitions: Map<String, CardDefinition>,
    members: List<AccountIdentity>,
    busy: Boolean,
    onConfirm: (gridId: String, line: GridLineType, index: Int) -> Unit,
    modifier: Modifier = Modifier,
    waitingText: String = "Waiting for other players",
    onMainMenu: (() -> Unit)? = null,
    /** DRF-293: the draft's Auto toggle (personal UI); null keeps it in this composition only (previews and tests). */
    autoconfirm: Boolean? = null,
    onAutoconfirm: (Boolean) -> Unit = {},
    /** DRF-069: the selected line kept by the pod's controller across tabs and restarts; without [onChoice], this composition's. */
    choice: DraftChoice? = null,
    onChoice: ((DraftChoice?) -> Unit)? = null,
) {
    var localAuto by remember { mutableStateOf(false) }
    val auto = autoconfirm ?: localAuto
    val setAuto: (Boolean) -> Unit = { on -> if (autoconfirm == null) localAuto = on; onAutoconfirm(on) }
    val head = view?.let(::podGridHead)
    val log = view?.publicView?.log.orEmpty()
    // A refill can preserve both the grid id and player: a line is chosen at the grid's pick count, and only shows while the
    // authoritative log still has it (DRF-069: kept, as the controller's choice, until then)
    val (chosen, choose) = rememberPodDraftChoice(choice, onChoice)
    val picks = log.count { it.gridId == head?.id }
    val selected = (chosen as? DraftChoice.Line)?.takeIf { head != null && it.gridId == head.id && it.picks == picks }?.line
    // The same grid's board changing under a chosen line (the server refilled it) drops the line, as a new pick count does
    val lastHead = remember { Ref<GridPublicBoard>() }
    LaunchedEffect(head) {
        val before = lastHead.value
        lastHead.value = head
        if (before != null && head != null && before.id == head.id && before.positions != head.positions && selected != null) {
            AppLog.info("pod", "Grid ${head.number} (${head.id}): its board changed under the chosen line, dropped")
            choose(null)
        }
    }
    val rules = if (head != null) PodGridRules(head, view.mine) else null
    val confirm: (GridLine?) -> Unit = { line ->
        if (head != null) line?.takeIf { !busy && rules?.canSelect(it) == true }?.let { onConfirm(head.id, it.type, it.index) }
    }
    val select: (GridLine) -> Unit = { line ->
        if (head != null) choose(DraftChoice.Line(head.id, picks, line))
        // DRF-293: with Auto on, tapping a line's arrow takes that line at once, as Confirm would (only a tap made now, never
        // turning Auto on over a line already chosen)
        if (auto && head != null && !busy && rules?.canSelect(line) == true) {
            AppLog.info("pod", "Autoconfirm on grid ${head.number} (${head.id}): ${line.type.name.lowercase()} ${line.index + 1} " +
                "tapped, taking it")
            confirm(line)
        }
    }
    var inspected by remember { mutableStateOf<DraftCopy?>(null) }
    val previewScroll = rememberScrollState()
    val previewScreen = holdPreviewScreenHeight()
    val colors = view?.let { podGridColors(it.publicView.seating, it.mine.player) }.orEmpty()
    // DRF-326 (owner, 2026-11-29: "grids remain the same size and slide and fade around instead of immediately appearing/
    // disappearing"), at the Card move speed (TBL-038)
    val scope = rememberCoroutineScope()
    val motion = remember { PodGridMotion(scope) }
    val multiplier by rememberCardMovePreferences(view?.mine?.player.orEmpty()).multiplierState()
    val millis = podGridMotionMillis(multiplier)
    motion.millis = millis
    val shown = remember { Ref<GridViewData?>() }
    val step = remember(view) { PodGridStep(shown.value?.let { before -> view?.let { podGridChanges(before, it) } }.orEmpty()) }
    SideEffect { if (view != null) { shown.value = view; motion.settled = true } }
    // DRF-295: the grid you picked from fades out over your next grid rising into its place, and back in at its own place
    val taken = step.changes.firstNotNullOfOrNull { it as? PodGridChange.PickTaken }?.takeIf { it.next != null }
    val passing = remember { mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>() }
    // DRF-326: the waiting text fades out where it was when a grid reaches your pick
    val reached = step.changes.any { it is PodGridChange.PickReached }
    var waitingGone by remember(step) { mutableStateOf(reached) }
    val waitingFade = remember(step) { Animatable(if (reached) 1f else 0f) }
    LaunchedEffect(step) {
        if (step.changes.isEmpty()) return@LaunchedEffect
        val names: (String) -> String = { id -> if (id == view?.mine?.player) "you" else members.find { it.accountId == id }?.username ?: "another player" }
        AppLog.info("pod", "Grid screen: " + step.changes.joinToString("; ") { it.describe(names) })
        // Launched apart from this effect, so a newer view never cuts them short
        if (taken != null) passing[taken.grid]?.let { pass ->
            scope.launch {
                pass.animateTo(0f, tween((millis * PodGridFadeShare).roundToInt()))
                delay(((PodGridReturnShare - PodGridFadeShare) * millis).roundToLong())
                pass.animateTo(1f, tween(((1f - PodGridReturnShare) * millis).roundToInt()))
            }
        }
        if (reached) scope.launch {
            waitingFade.animateTo(0f, tween((millis * PodGridFadeShare).roundToInt()))
            waitingGone = false
        }
    }
    val inspect: (DraftCopy, Boolean) -> Unit = { copy, open ->
        // Several fingers may hold cards: the latest hold shows, and only its release closes.
        if (open) { previewScroll.dispatchRawDelta(-previewScroll.value.toFloat()); inspected = copy }
        else if (inspected == copy) inspected = null
    }
    Column(modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        val boards = view?.let(::podGridOrder).orEmpty()
        if (head == null && boards.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            PodPickWaiting(waitingText, onMainMenu)
        } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (head == null) key(PodGridWaitingKey) {
                        val fade = rememberPodGridFade(motion)
                        Box(Modifier.fillMaxWidth().podGridSlide(motion, PodGridWaitingKey).graphicsLayer { alpha = fade.value },
                            contentAlignment = Alignment.Center) {
                            PodPickWaiting(waitingText, onMainMenu)
                        }
                    }
                    if (view != null) boards.forEach { board -> key(board.id) {
                        val fade = rememberPodGridFade(motion)
                        val pass = remember { Animatable(1f) }
                        DisposableEffect(board.number) { passing[board.number] = pass; onDispose { passing.remove(board.number) } }
                        PodGridBlock(board, view, totalGrids, members, log, rules.takeIf { board.id == head?.id },
                            selected.takeIf { head?.id == board.id }, !busy, onSelect = select, definitions = definitions,
                            colors = colors, inspect = inspect, millis = millis,
                            // Rows and columns are chosen with the arrows; a card is inspected by holding it (DRF-084).
                            inspectScroll = { previewScroll.holdPreviewScroll(it, previewScreen) },
                            // The grid you picked from fades out over the one rising into its place (DRF-295); a grid
                            // fading in or rising lies over those it passes
                            modifier = Modifier.podGridSlide(motion, board.id,
                                above = if (taken?.grid == board.number) 2f else if (fade.isRunning) 1f else 0f)
                                .graphicsLayer { alpha = fade.value * pass.value })
                    } }
                }
                // Where the waiting text was, fading out over the grid rising into the pick spot
                if (waitingGone) Box(Modifier.fillMaxWidth().testTag("pod-waiting-leaving").clearAndSetSemantics {}
                    .graphicsLayer { alpha = waitingFade.value }, contentAlignment = Alignment.Center) {
                    PodPickWaiting(waitingText, onMainMenu)
                }
            }
        }
        // DRF-293, DRF-294: Confirm with Auto as its right-hand tip, a full-width row on every layout; with Auto on both are
        // yellow, Confirm with its shine. DRF-326: it slides in and out with your pick
        AnimatedVisibility(head != null, enter = fadeIn(tween(millis)) + expandVertically(tween(millis)),
            exit = fadeOut(tween(millis)) + shrinkVertically(tween(millis))) {
            Row(Modifier.fillMaxWidth().testTag("pod-pick-confirm-row")) {
                PodConfirmAuto(auto, setAuto, !busy && selected?.let { rules?.canSelect(it) } == true, { confirm(selected) },
                    "pod-grid-confirm", Modifier.weight(1f))
            }
        }
    }
    inspected?.let { PodPickArtPreview(it, definitions[it.definition], previewScroll) }
}

/** A value kept across compositions without composing again when it changes. */
private class Ref<T> { var value: T? = null }

/** One grid in the list: its header, then its boards (a refilled grid's oldest first, framed together as one grid). [rules]
 * only for the grid you pick from now. */
@Composable
private fun PodGridBlock(board: GridPublicBoard, view: GridViewData, totalGrids: Int, members: List<AccountIdentity>,
    log: List<GridPublicPickLog>, rules: PodGridRules?, selected: GridLine?, enabled: Boolean, onSelect: (GridLine) -> Unit,
    definitions: Map<String, CardDefinition>, colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit,
    millis: Int, inspectScroll: (Float) -> Unit = {}, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val motion = remember { PodGridMotion(scope) }
    motion.millis = millis
    SideEffect { motion.settled = true }
    // DRF-326: a new pick's band and avatars fade in
    val fades = rememberPodGridPickFades(log.filter { it.gridId == board.id }, millis)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // DRF-326: a header that changes ("Your pick next" to "Your pick", "Waiting for Bob" to "Finished") fades over
        Crossfade(podGridHeader(board, view, totalGrids, members), Modifier.padding(top = 8.dp), tween(millis), label = "grid header") {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        val stages = remember(board, log) { gridBoardStages(board, log) }
        // A refilled grid shows each of its boards, oldest first, framed together as one grid. DRF-325: every grid keeps the
        // frame's room, so its cards are as large as a refilled grid's; DRF-326: the frame fades in with the refill
        val framed by animateFloatAsState(if (stages.size > 1) 1f else 0f, tween(millis), label = "grid frame")
        val frame = MaterialTheme.colorScheme.outlineVariant
        val shape = MaterialTheme.shapes.small
        Column(Modifier.fillMaxWidth()
            .drawWithContent {
                drawContent()
                val stroke = PodGridFrameBorder.toPx()
                if (framed > 0f) inset(stroke / 2) {
                    drawOutline(shape.createOutline(size, layoutDirection, this), frame.copy(alpha = frame.alpha * framed),
                        style = Stroke(stroke))
                }
            }
            .padding(PodGridFrameBorder + PodGridFramePadding)
            .testTag("pod-grid-${board.id}-group"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            stages.forEachIndexed { index, stage ->
                val latest = index == stages.lastIndex
                podGridStageLabel(index, stages.size)?.let { label -> key("label$index") {
                    val fade = rememberPodGridFade(motion)
                    Text(label, Modifier.podGridSlide(motion, "label$index").graphicsLayer { alpha = fade.value },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } }
                key("board$index") {
                    // DRF-326: the After refill board fades in under the board it refilled, which slides down below its label
                    val fade = rememberPodGridFade(motion)
                    PodGridBoard(board, stage, latest, if (latest) "pod-grid-${board.id}" else "pod-grid-${board.id}-stage$index",
                        rules.takeIf { latest }, selected.takeIf { latest }, enabled,
                        onSelect = onSelect, definitions = definitions, members = members, colors = colors,
                        inspect = inspect, inspectScroll = inspectScroll, fades = fades, millis = millis,
                        selectionColor = colors[view.mine.player] ?: OwnTableColor,
                        modifier = Modifier.podGridSlide(motion, "board$index").graphicsLayer { alpha = fade.value })
                }
            }
        }
    }
}

/** DRF-326: each of [picks]' opacity: those shown at first at once, later ones fading in over [millis]. */
@Composable
private fun rememberPodGridPickFades(picks: List<GridPublicPickLog>, millis: Int): Map<GridPublicPickLog, Animatable<Float, AnimationVector1D>> {
    val first = remember { picks.toSet() }
    val fades = remember { HashMap<GridPublicPickLog, Animatable<Float, AnimationVector1D>>() }
    picks.forEach { pick -> fades.getOrPut(pick) { Animatable(if (pick in first) 1f else 0f) } }
    LaunchedEffect(picks) {
        // A newer view relaunches this: a fade cut short goes on from where it was
        picks.forEach { pick -> fades[pick]?.takeIf { it.value < 1f }?.let { fade -> launch { fade.animateTo(1f, tween(millis)) } } }
    }
    return fades
}

/** Opacity of the primary tint over the selected row's or column's cards. */
const val PodGridHighlightTint = .28f

/** Space around each card where the line bands of picks show: the visible band is this minus [PodGridBandGap]. */
val PodGridBandWidth = 5.dp

/** Bands stop this short of a cell's sides across their line, so two adjacent parallel bands stay apart. */
val PodGridBandGap = 1.dp

/** Discarded cards fade most, and so do the cards already taken in the grid you pick from ([picking], DRF-083); while a line
 * is selected the other live cards dim slightly so the selection stands out. */
fun podGridArtAlpha(cell: PodGridCell, live: Boolean, highlighted: Boolean, selecting: Boolean, picking: Boolean = false) = when {
    cell.discarded -> .35f
    picking && cell.pickedBy != null -> .35f
    selecting && live && !highlighted -> .7f
    else -> 1f
}

/** DRF-325: the room above a board for its column arrows, kept by every board whether it has arrows or not. */
val PodGridArrowRow = 40.dp

/** DRF-325: the room left of a board for its row arrows (and the gap after them), kept by every board. */
val PodGridArrowColumn = 44.dp

/** DRF-325: a refilled grid's frame (DRF-086), whose room every grid keeps. */
val PodGridFrameBorder = 1.dp
val PodGridFramePadding = 6.dp

/**
 * One board of a grid ([stage], see [gridBoardStages]) with a band in its picker's colour under each pick's line.
 * Arrows only when [rules] is given (the grid you are picking from now; they fade in and out, DRF-326); every board keeps
 * their room (DRF-325), so all grids' cards are the same size and a grid becoming your pick only gains its arrows. [tag]
 * prefixes the test tags; [fades] holds each pick's band opacity. The selected line has a wide band in [selectionColor]
 * behind it (DRF-083). "Your picks" (DRF-334) shows a board without the arrows' room ([arrows] false) and with each rated
 * card's [ratings] chip (DRF-315).
 */
@Composable
private fun PodGridBoard(board: GridPublicBoard, stage: GridBoardStage, latest: Boolean, tag: String, rules: PodGridRules?,
    selected: GridLine?, enabled: Boolean,
    onSelect: (GridLine) -> Unit, definitions: Map<String, CardDefinition>, members: List<AccountIdentity>,
    colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit, inspectScroll: (Float) -> Unit = {},
    fades: Map<GridPublicPickLog, Animatable<Float, AnimationVector1D>>, millis: Int, selectionColor: Color,
    modifier: Modifier = Modifier, arrows: Boolean = true, ratings: PodHistoryRatings? = null) {
    val cells = podGridCells(board, stage.slots, latest)
    // DRF-083 (owner, 2026-11-29: "your current active selection is quite dim"): the selected line's band, fading in, and from
    // one line to another fading over (DRF-326)
    val chosen = selected?.takeIf { rules?.canSelect(it) == true }
    val selection = PodGridLines.map { line ->
        animateFloatAsState(if (line == chosen) 1f else 0f, tween(millis), label = "grid selection")
    }
    // The arrows keep the look they had while they fade out; a tap on them then does nothing
    val lastRules = remember { Ref<PodGridRules>() }
    if (rules != null) lastRules.value = rules
    val arrowRules = rules ?: lastRules.value
    val choose: (GridLine) -> Unit = { line -> if (rules != null) onSelect(line) }
    val arrow: @Composable (GridLine, Modifier) -> Unit = { line, arrowModifier ->
        Box(arrowModifier) {
            AnimatedVisibility(rules != null, enter = fadeIn(tween(millis)), exit = fadeOut(tween(millis))) {
                PodGridArrow(line, arrowRules, selected, enabled, Modifier.fillMaxWidth(), choose)
            }
        }
    }
    // Cells touch so bands run unbroken along their line; the cards keep apart by the band space around each.
    Column(modifier.fillMaxWidth().drawBehind {
        PodGridLines.forEachIndexed { index, line ->
            val opacity = selection[index].value
            if (opacity > 0f) drawPodGridSelection(line, selectionColor, opacity)
        }
    }) {
        if (arrows) Row(Modifier.fillMaxWidth().height(PodGridArrowRow)) {
            Spacer(Modifier.width(PodGridArrowColumn))
            repeat(3) { column -> arrow(GridLine(GridLineType.COLUMN, column), Modifier.weight(1f)) }
        }
        repeat(3) { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (arrows) {
                    arrow(GridLine(GridLineType.ROW, row), Modifier.width(PodGridArrowColumn - 4.dp))
                    Spacer(Modifier.width(4.dp))
                }
                repeat(3) { column ->
                    val position = row * 3 + column
                    val bands = podGridBands(stage.picks, position).mapNotNull { pick ->
                        pick.line?.let { PodGridBand(it, colors[pick.player] ?: OpponentTableColor, fades[pick]) }
                    }
                    Box(Modifier.weight(1f).drawBehind { drawPodGridBands(bands, row, column) }.padding(PodGridBandWidth)) {
                        PodGridSlot(board, cells[position], position, tag, latest, rules, selected, definitions, members,
                            colors, inspect, inspectScroll, stage.picks.firstOrNull { pick -> cells[position].copy in pick.kept }
                                ?.let { fades[it] }, millis, ratings)
                    }
                }
            }
        }
    }
}

/**
 * DRF-334 (owner, 2026-11-30): one grid of "Your picks" as it was when you picked ([pick]): its cards in place, the lines taken
 * before you with their pickers' bands and avatars (DRF-085), your line with your band, each rated card's [ratings] chip; no
 * arrows and no line totals. Holding a card inspects it ([inspect]); [tag] prefixes the test tags.
 */
@Composable
fun PodGridReviewBoard(pick: DraftReviewPick.Grid, definitions: Map<String, CardDefinition>, members: List<AccountIdentity>,
    colors: Map<String, Color>, ratings: PodHistoryRatings?, tag: String, inspect: (DraftCopy, Boolean) -> Unit,
    inspectScroll: (Float) -> Unit, modifier: Modifier = Modifier) {
    val board = remember(pick) {
        GridPublicBoard("review-${pick.number}", pick.number, pick.slots.map { slot -> slot.copy.takeIf { slot.pickedBy == null } },
            null, 0, false, pick.slots)
    }
    PodGridBoard(board, GridBoardStage(pick.slots, pick.picks), latest = true, tag = tag, rules = null, selected = null,
        enabled = false, onSelect = {}, definitions = definitions, members = members, colors = colors, inspect = inspect,
        inspectScroll = inspectScroll, fades = emptyMap(), millis = 1, selectionColor = OwnTableColor, modifier = modifier,
        arrows = false, ratings = ratings)
}

/** A grid's six lines: its rows, then its columns. */
private val PodGridLines = GridLineType.entries.flatMap { type -> List(3) { GridLine(type, it) } }

/** DRF-083: how far the selected line's band reaches past its cells' band room on each side, so it shows around the cards. */
val PodGridSelectionOutset = 3.dp

/**
 * DRF-083: the selected [line]'s band, under everything on its board: from its arrow along its three cells, wider than a
 * pick's band (by [PodGridSelectionOutset] on each side), with rounded ends. The board's geometry: the arrows' room above
 * and left ([PodGridArrowRow], [PodGridArrowColumn]), then three equal rows and columns of cells.
 */
private fun DrawScope.drawPodGridSelection(line: GridLine, color: Color, opacity: Float) {
    val top = PodGridArrowRow.toPx()
    val left = PodGridArrowColumn.toPx()
    val out = PodGridSelectionOutset.toPx()
    val cellWidth = (size.width - left) / 3
    val cellHeight = (size.height - top) / 3
    val radius = CornerRadius(PodGridBandWidth.toPx() * 1.6f + out)
    val rect = if (line.type == GridLineType.ROW)
        RoundRect(0f, top + line.index * cellHeight - out, size.width + out, top + (line.index + 1) * cellHeight + out, radius)
        else RoundRect(left + line.index * cellWidth - out, 0f, left + (line.index + 1) * cellWidth + out, size.height + out, radius)
    drawPath(Path().apply { addRoundRect(rect) }, color, alpha = opacity)
}

/** A pick's band along [line] in [color], at [fade]'s opacity (DRF-326; none: full). */
private class PodGridBand(val line: GridLine, val color: Color, val fade: Animatable<Float, AnimationVector1D>?)

/** Bands passing this cell, bottom first; a band's ends round off at the outer cells of its line. */
private fun DrawScope.drawPodGridBands(bands: List<PodGridBand>, row: Int, column: Int) {
    if (bands.isEmpty()) return
    val gap = PodGridBandGap.toPx()
    val radius = CornerRadius(PodGridBandWidth.toPx() * 1.6f)
    bands.forEach { band ->
        val horizontal = band.line.type == GridLineType.ROW
        val along = if (horizontal) column else row
        val start = if (along == 0) radius else CornerRadius.Zero
        val end = if (along == 2) radius else CornerRadius.Zero
        val shape = if (horizontal) RoundRect(0f, gap, size.width, size.height - gap, start, end, end, start)
            else RoundRect(gap, 0f, size.width - gap, size.height, start, start, end, end)
        drawPath(Path().apply { addRoundRect(shape) }, band.color, alpha = band.fade?.value ?: 1f)
    }
}

@Composable
private fun PodGridSlot(board: GridPublicBoard, cell: PodGridCell, position: Int, tag: String, latest: Boolean,
    rules: PodGridRules?, selected: GridLine?, definitions: Map<String, CardDefinition>, members: List<AccountIdentity>,
    colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit, inspectScroll: (Float) -> Unit,
    pickFade: Animatable<Float, AnimationVector1D>?, millis: Int, ratings: PodHistoryRatings? = null) {
    val copy = cell.copy
    val live = latest && board.positions.getOrNull(position) != null
    val highlighted = rules?.highlighted(position, selected) == true
    val selecting = selected != null && rules?.canSelect(selected) == true
    val picker = cell.pickedBy?.let { colors[it] ?: OpponentTableColor }
    val name = copy?.let { definitions[it.definition]?.name ?: cardDataUnavailable("PodGridView", it.definition) }
    val pickerName = cell.pickedBy?.let { id -> members.find { it.accountId == id }?.username ?: "another player" }
    val rating = copy?.let { ratings?.rating(definitions[it.definition]) }
    // DRF-326: a card dims (taken, discarded, or beside a selected line) and brightens again over the screen's move time
    val artAlpha by animateFloatAsState(podGridArtAlpha(cell, live, highlighted, selecting, picking = rules != null), tween(millis),
        label = "grid card")
    // Like the pick screen's card face: the art is cropped to fill the clipped slot and the
    // border is drawn over its edge, so the frame hugs the card on all four sides.
    val shape = MaterialTheme.shapes.extraSmall
    // An empty slot is see-through, so a band still shows passing under it.
    Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.4f)
        .testTag("$tag-slot-$position").semantics {
            contentDescription = name?.let { listOfNotNull(it, pickerName?.let { "picked by $it" },
                "discarded".takeIf { cell.discarded }, "new".takeIf { cell.refill }, rating?.let { "rated ${podRatingText(it)}" })
                .joinToString(", ") } ?: "Empty slot"
            stateDescription = if (highlighted) "Highlighted" else "Unselected"
        }
        .clip(shape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f))) {
        if (copy != null) {
            val currentInspect by rememberUpdatedState(inspect)
            val currentInspectScroll by rememberUpdatedState(inspectScroll)
            PodGridCard(copy, definitions[copy.definition], Modifier.fillMaxSize()
                .graphicsLayer { alpha = artAlpha }.fingerTarget(copy.id) { currentInspect(copy, it) }
                .pointerInput(copy) {
                    podPickGestures(onTap = {}, onInspect = { currentInspect(copy, it) },
                        onInspectScroll = { currentInspectScroll(it) })
                })
        }
        // DRF-083: the selected line's cards keep their full brightness, with no tint or frame of their own: the band behind them
        // shows the selection
        Box(Modifier.matchParentSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape))
        if (copy != null) {
            if (cell.refill) Text("New", Modifier.align(Alignment.BottomStart).padding(3.dp)
                .background(MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onTertiary, fontSize = 9.sp,
                lineHeight = 10.sp)
            if (cell.pickedBy != null) Box(Modifier.matchParentSize().graphicsLayer { alpha = pickFade?.value ?: 1f }) {
                PodPickerBadge(members.find { it.accountId == cell.pickedBy }, picker ?: OpponentTableColor, "$tag-picker-$position")
            }
            // DRF-334, DRF-315: "Your picks" shows each rated card's win rate on its bottom edge
            if (rating != null && ratings != null) PodRatingChip(rating, ratings.step(rating), "$tag-slot-$position-rating",
                Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * A taken card's picker: their small avatar in a ring of their pick colour, in the card's top left corner over the name
 * (DRF-085). Grid, Rotisserie and Rochester cards all use it.
 */
@Composable
fun BoxScope.PodPickerBadge(account: AccountIdentity?, color: Color, tag: String) {
    Box(Modifier.align(Alignment.TopStart).testTag(tag).clearAndSetSemantics {}.size(18.dp)
        .background(color, CircleShape).padding(2.dp)) {
        if (account != null) Avatar(account, size = 14.dp)
    }
}

@Composable
private fun PodGridArrow(line: GridLine, rules: PodGridRules?, selected: GridLine?, enabled: Boolean,
    modifier: Modifier, onSelect: (GridLine) -> Unit) {
    val description = "Select ${if (line.type == GridLineType.ROW) "row" else "column"} ${line.index + 1}"
    // I-D48: a symbol-only button says what it does on hold
    HoldTip(description, modifier) {
    TextButton({ onSelect(line) }, Modifier.fillMaxWidth().height(40.dp).semantics {
        contentDescription = description
        this.selected = selected == line
    }, enabled = enabled && rules?.canSelect(line) == true, contentPadding = PaddingValues(0.dp)) {
        // DRF-083: the selected line's arrow is lit, white on its band
        val lit = selected == line && rules?.canSelect(line) == true
        Text(if (line.type == GridLineType.ROW) "→" else "↓", color = if (lit) Color.White else Color.Unspecified,
            fontWeight = if (lit) FontWeight.Bold else null)
    }
    }
}

@Composable
private fun PodGridCard(copy: DraftCopy, definition: CardDefinition?, modifier: Modifier) {
    val card = remember(copy.definition, definition) {
        definition?.takeIf { it.faces.isNotEmpty() }?.let { InspectedCard.retained(it) }
    }
    val name = definition?.shownName ?: cardDataUnavailable("PodGridView", copy.definition)
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        CardArtwork(card?.artwork?.firstOrNull()?.takeIf { it.printing != null || it.customUrl != null }?.copy(size = "normal"),
            name,
            with(density) { maxWidth.roundToPx() }.coerceIn(1, 4096),
            with(density) { maxHeight.roundToPx() }.coerceIn(1, 4096), Modifier.fillMaxSize(),
            crop = true, placeholder = { PodCardPlaceholder(name) })
    }
}
