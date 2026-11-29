package org.asyncttwiz.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** DRF-295: how long the grid you picked from takes to fade out while the next one slides up into its place. */
const val PodGridSwapMillis = 450

/** DRF-295: the share of the swap the picked grid takes to fade out. */
const val PodGridFadeShare = .55f

/** The grid you pick from as last drawn: what fades out when your next grid takes its place (DRF-295). */
private class PodGridShownHead {
    var board: GridPublicBoard? = null
    var view: GridViewData? = null
    var selected: GridLine? = null
    /** The height of its header and boards together, in pixels. */
    var height = 0
}

/** The grid you just picked from, fading out over the next one (DRF-295). */
private data class PodGridLeaving(val board: GridPublicBoard, val view: GridViewData, val selected: GridLine?, val height: Int)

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
) {
    var localAuto by remember { mutableStateOf(false) }
    val auto = autoconfirm ?: localAuto
    val setAuto: (Boolean) -> Unit = { on -> if (autoconfirm == null) localAuto = on; onAutoconfirm(on) }
    val head = view?.publicView?.grids?.firstOrNull { it.id == view.mine.headGridId && it.currentPlayer == view.mine.player }
    val log = view?.publicView?.log.orEmpty()
    // A refill can preserve both the grid id and player: reset on the authoritative board/log too.
    var selected by remember(head, log.count { it.gridId == head?.id }) { mutableStateOf<GridLine?>(null) }
    val rules = if (head != null) PodGridRules(head, view.mine) else null
    val confirm: (GridLine?) -> Unit = { line ->
        if (head != null) line?.takeIf { !busy && rules?.canSelect(it) == true }?.let { onConfirm(head.id, it.type, it.index) }
    }
    val select: (GridLine) -> Unit = { line ->
        selected = line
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
    // DRF-295 (owner, 2026-11-21): when your pick moves on to another grid, the grid you picked from fades out while the next
    // slides up from underneath into its place; never when you have no grid to pick from next (the waiting text shows)
    val shown = remember { PodGridShownHead() }
    val leaving = remember(head?.id) {
        val board = shown.board
        val before = shown.view
        if (board != null && before != null && head != null && board.id != head.id && shown.height > 0)
            PodGridLeaving(board, before, shown.selected, shown.height).also {
                AppLog.info("pod", "Grid ${board.number} picked: it fades out while grid ${head.number} slides up into its place")
            }
        else null
    }
    val swap = remember(head?.id) { Animatable(if (leaving != null) 0f else 1f) }
    LaunchedEffect(head?.id) { if (leaving != null) swap.animateTo(1f, tween(PodGridSwapMillis, easing = FastOutSlowInEasing)) }
    SideEffect {
        shown.board = head
        shown.view = view.takeIf { head != null }
        shown.selected = selected
        if (head == null) shown.height = 0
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
                val progress = swap.value
                val gap = with(LocalDensity.current) { 8.dp.toPx() }
                // The grids under the one leaving start one grid lower and slide up as it fades
                Column(Modifier.fillMaxWidth().graphicsLayer {
                    translationY = if (leaving != null) (leaving.height + gap) * (1f - progress) else 0f
                }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (head == null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PodPickWaiting(waitingText, onMainMenu)
                    }
                    if (view != null) boards.forEach { board -> key(board.id) {
                        PodGridBlock(board, view, totalGrids, members, log, rules.takeIf { board.id == head?.id },
                            selected.takeIf { head?.id == board.id }, !busy, onSelect = select, definitions = definitions,
                            colors = colors, inspect = inspect,
                            // Rows and columns are chosen with the arrows; a card is inspected by holding it (DRF-084).
                            inspectScroll = { previewScroll.holdPreviewScroll(it, previewScreen) },
                            modifier = if (board.id == head?.id) Modifier.onSizeChanged { shown.height = it.height } else Modifier)
                    } }
                }
                // Drawn over the rising grids, so they come from underneath it; gone early, so the rising grid is soon seen clearly
                if (leaving != null && progress < PodGridFadeShare) PodGridBlock(leaving.board, leaving.view, totalGrids, members,
                    leaving.view.publicView.log, PodGridRules(leaving.board, leaving.view.mine), leaving.selected, false,
                    onSelect = {}, definitions = definitions, colors = colors, inspect = { _, _ -> },
                    modifier = Modifier.fillMaxWidth().testTag("pod-grid-leaving").clearAndSetSemantics {}
                        .graphicsLayer { alpha = 1f - progress / PodGridFadeShare })
            }
        }
        // DRF-293, DRF-294: Confirm with Auto as its right-hand tip, a full-width row on every layout; with Auto on both are
        // yellow, Confirm with its shine
        if (head != null) Row(Modifier.fillMaxWidth().testTag("pod-pick-confirm-row")) {
            PodConfirmAuto(auto, setAuto, !busy && selected?.let { rules?.canSelect(it) } == true, { confirm(selected) },
                "pod-grid-confirm", Modifier.weight(1f))
        }
    }
    inspected?.let { PodPickArtPreview(it, definitions[it.definition], previewScroll) }
}

/** One grid in the list: its header, then its boards (a refilled grid's oldest first, framed together as one grid). [rules]
 * only for the grid you pick from now. */
@Composable
private fun PodGridBlock(board: GridPublicBoard, view: GridViewData, totalGrids: Int, members: List<AccountIdentity>,
    log: List<GridPublicPickLog>, rules: PodGridRules?, selected: GridLine?, enabled: Boolean, onSelect: (GridLine) -> Unit,
    definitions: Map<String, CardDefinition>, colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit,
    inspectScroll: (Float) -> Unit = {}, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(podGridHeader(board, view, totalGrids, members), Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall)
        val stages = remember(board, log) { gridBoardStages(board, log) }
        // A refilled grid shows each of its boards, oldest first, framed together as one grid. DRF-325: every grid keeps the
        // frame's room, so its cards are as large as a refilled grid's
        val frame = if (stages.size > 1) MaterialTheme.colorScheme.outlineVariant else Color.Transparent
        Column(Modifier.fillMaxWidth().border(PodGridFrameBorder, frame, MaterialTheme.shapes.small).padding(PodGridFramePadding)
            .testTag("pod-grid-${board.id}-group"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            stages.forEachIndexed { index, stage ->
                val latest = index == stages.lastIndex
                podGridStageLabel(index, stages.size)?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PodGridBoard(board, stage, latest, if (latest) "pod-grid-${board.id}" else "pod-grid-${board.id}-stage$index",
                    rules.takeIf { latest }, selected.takeIf { latest }, enabled,
                    onSelect = onSelect, definitions = definitions, members = members, colors = colors,
                    inspect = inspect, inspectScroll = inspectScroll)
            }
        }
    }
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
 * Arrows only when [rules] is given (the grid you are picking from now); every board keeps their room (DRF-325), so all
 * grids' cards are the same size and a grid becoming your pick only gains its arrows. [tag] prefixes the test tags.
 */
@Composable
private fun PodGridBoard(board: GridPublicBoard, stage: GridBoardStage, latest: Boolean, tag: String, rules: PodGridRules?,
    selected: GridLine?, enabled: Boolean,
    onSelect: (GridLine) -> Unit, definitions: Map<String, CardDefinition>, members: List<AccountIdentity>,
    colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit, inspectScroll: (Float) -> Unit = {}) {
    val cells = podGridCells(board, stage.slots, latest)
    // Cells touch so bands run unbroken along their line; the cards keep apart by the band space around each.
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(PodGridArrowRow)) {
            Spacer(Modifier.width(PodGridArrowColumn))
            if (rules != null) repeat(3) { column ->
                PodGridArrow(GridLine(GridLineType.COLUMN, column), rules, selected, enabled, Modifier.weight(1f), onSelect)
            }
        }
        repeat(3) { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (rules != null) PodGridArrow(GridLine(GridLineType.ROW, row), rules, selected, enabled,
                    Modifier.width(PodGridArrowColumn - 4.dp), onSelect)
                Spacer(Modifier.width(if (rules != null) 4.dp else PodGridArrowColumn))
                repeat(3) { column ->
                    val position = row * 3 + column
                    val bands = podGridBands(stage.picks, position).mapNotNull { pick -> pick.line?.let { it to (colors[pick.player] ?: OpponentTableColor) } }
                    Box(Modifier.weight(1f).drawBehind { drawPodGridBands(bands, row, column) }.padding(PodGridBandWidth)) {
                        PodGridSlot(board, cells[position], position, tag, latest, rules, selected, definitions, members,
                            colors, inspect, inspectScroll)
                    }
                }
            }
        }
    }
}

/** Bands passing this cell, bottom first; a band's ends round off at the outer cells of its line. */
private fun DrawScope.drawPodGridBands(bands: List<Pair<GridLine, Color>>, row: Int, column: Int) {
    if (bands.isEmpty()) return
    val gap = PodGridBandGap.toPx()
    val radius = CornerRadius(PodGridBandWidth.toPx() * 1.6f)
    bands.forEach { (line, color) ->
        val horizontal = line.type == GridLineType.ROW
        val along = if (horizontal) column else row
        val start = if (along == 0) radius else CornerRadius.Zero
        val end = if (along == 2) radius else CornerRadius.Zero
        val shape = if (horizontal) RoundRect(0f, gap, size.width, size.height - gap, start, end, end, start)
            else RoundRect(gap, 0f, size.width - gap, size.height, start, start, end, end)
        drawPath(Path().apply { addRoundRect(shape) }, color)
    }
}

@Composable
private fun PodGridSlot(board: GridPublicBoard, cell: PodGridCell, position: Int, tag: String, latest: Boolean,
    rules: PodGridRules?, selected: GridLine?, definitions: Map<String, CardDefinition>, members: List<AccountIdentity>,
    colors: Map<String, Color>, inspect: (DraftCopy, Boolean) -> Unit, inspectScroll: (Float) -> Unit) {
    val copy = cell.copy
    val live = latest && board.positions.getOrNull(position) != null
    val highlighted = rules?.highlighted(position, selected) == true
    val selecting = selected != null && rules?.canSelect(selected) == true
    val picker = cell.pickedBy?.let { colors[it] ?: OpponentTableColor }
    val name = copy?.let { definitions[it.definition]?.name ?: cardDataUnavailable("PodGridView", it.definition) }
    val pickerName = cell.pickedBy?.let { id -> members.find { it.accountId == id }?.username ?: "another player" }
    // Like the pick screen's card face: the art is cropped to fill the clipped slot and the
    // border is drawn over its edge, so the frame hugs the card on all four sides.
    val shape = MaterialTheme.shapes.extraSmall
    // An empty slot is see-through, so a band still shows passing under it.
    Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.4f)
        .testTag("$tag-slot-$position").semantics {
            contentDescription = name?.let { listOfNotNull(it, pickerName?.let { "picked by $it" },
                "discarded".takeIf { cell.discarded }, "new".takeIf { cell.refill }).joinToString(", ") } ?: "Empty slot"
            stateDescription = if (highlighted) "Highlighted" else "Unselected"
        }
        .clip(shape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f))) {
        if (copy != null) {
            val currentInspect by rememberUpdatedState(inspect)
            val currentInspectScroll by rememberUpdatedState(inspectScroll)
            PodGridCard(copy, definitions[copy.definition], Modifier.fillMaxSize()
                .alpha(podGridArtAlpha(cell, live, highlighted, selecting, picking = rules != null))
                .pointerInput(copy) {
                    podPickGestures(onTap = {}, onInspect = { currentInspect(copy, it) },
                        onInspectScroll = { currentInspectScroll(it) })
                })
        }
        if (highlighted && live) Box(Modifier.matchParentSize()
            .background(MaterialTheme.colorScheme.primary.copy(alpha = PodGridHighlightTint)))
        Box(Modifier.matchParentSize().border(if (highlighted && live) 3.dp else 1.dp,
            if (highlighted && live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape))
        if (copy != null) {
            if (cell.refill) Text("New", Modifier.align(Alignment.BottomStart).padding(3.dp)
                .background(MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onTertiary, fontSize = 9.sp,
                lineHeight = 10.sp)
            if (cell.pickedBy != null) PodPickerBadge(members.find { it.accountId == cell.pickedBy },
                picker ?: OpponentTableColor, "$tag-picker-$position")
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
        Text(if (line.type == GridLineType.ROW) "→" else "↓")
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
