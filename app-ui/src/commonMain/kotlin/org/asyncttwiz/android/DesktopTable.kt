package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.*

/**
 * WEB-015: the desktop table's frame, which [EngineTableScreen] provides in the desktop layout
 * ([AppLayout.Desktop]): whether its right dock (the game chat, WEB-017) is open. The table under it is the same
 * table as the phone's landscape one ([TableSurface] with landscape true), arranged by [TablePresentation.scene] for it.
 */
data class DesktopFrame(val dockOpen: Boolean = true) {
    /** How much of the window's width the dock takes from the battlefields. */
    val dockWidth: Float get() = if (dockOpen) DesktopTable.DOCK else 0f
}

/** The desktop table's frame while one is drawn; null in the phone layout. */
val LocalDesktopFrame = compositionLocalOf<DesktopFrame?> { null }

/** WEB-015: the desktop table's fixed parts' sizes, in dp (CSS px). */
object DesktopTable {
    /** The global top row (WEB-020) at 1×: menu, turn line and move pill, the phase track, the chat and Table actions
     * buttons. It is drawn [topRowScale] larger. */
    const val TOP_ROW = 56f
    /** WEB-020 (owner, desktop playtest 2026-11-14: its texts too small): how much larger than at 1× the top row is drawn, its
     * texts, icons and squares alike, in a window [width] wide: 1.3× where it has room (from about 1300 wide), less down to 1×
     * in the narrowest desktop window, so its phase track always fits. */
    fun topRowScale(width: Float): Float = (width / 1000f).coerceIn(1f, UI_SCALE)
    /** WEB-083: a phase track square's width and the gap between its phases (at 1×): the longest step names ("Attackers", "1st strike")
     * show whole. */
    const val TRACK_STEP = 44f
    const val TRACK_GAP = 5f
    /** WEB-083: the squares' width of a phase track of [steps] steps in [phases] phases with [room] for it: [TRACK_STEP], or what the room
     * leaves each: with the first-strike damage step (TRN-056) and timeline mode's buttons in the narrowest window 41, still whole names. */
    fun trackStep(room: Float, steps: Int, phases: Int): Float =
        kotlin.math.floor((room - 4 * phases - TRACK_GAP * (phases - 1) - 2 * (steps - phases)) / steps).coerceAtMost(TRACK_STEP)
    /** The top row's height in a window [width] wide. */
    fun topRow(width: Float): Float = TOP_ROW * topRowScale(width)
    /** WEB-018, WEB-020 (owner, desktop playtest 2026-11-14: "Others up to agent, perhaps 30%"): how much larger than the
     * phone's the desktop table draws its controls: the action area's quick actions, Undo and main button, the panels
     * (WEB-019) and the top row. */
    const val UI_SCALE = 1.3f
    /** TBL-010, WEB-084 (owner 2026-11-24): the desktop table's least zoom, half the phone's: its battlefield cards, 4× the
     * phone's, then as small as the 2× ones before were at the phone's least zoom, so the six battlefield rows fit a 1440 × 900
     * or 1920 × 1080 window (the opening view, TBL-121, and Fit table, TBL-012, zoom out as far as they need). */
    const val MIN_ZOOM = TablePresentation.MIN_ZOOM / 2
    /** WEB-084 (owner, 2026-12-24: at the phone's size beside the larger cards they couldn't be read): how much larger than the phone's
     * the combat band's target chips are, as the Stack and the panels. */
    const val CHIPS = 2f
    /** The right dock's width (WEB-017). */
    const val DOCK = 320f
    /** The action area's width at the bottom right (WEB-018), under the dock, whether the dock is open or not. */
    const val ACTIONS = 320f
    /** A seat header's life and pile row's height (WEB-016): its piles ([PILE_HEIGHT]) with their count bubbles above them
     * inside it, at the bottom of its box ([FLOAT] tall), under the avatar and name. */
    const val SEAT = 84f
    /** A seat header's life square's side (the landscape bar row's 48 dp before 2026-11-14), its number drawn as much larger. */
    const val LIFE = 64f
    /** The piles' height in a seat header (WEB-022: twice the 32 dp a landscape bar row fits). */
    const val PILE_HEIGHT = 64f
    /** Each pile's own place, side by side, the first [PILE_GAP] after the life square. */
    const val PILE_PITCH = 64f
    const val PILE_GAP = 12f
    /** How much larger than the phone's a pile's count bubble is in a seat header, with its larger piles. */
    const val PILE_BADGE = 1.25f
    /** The seat header's avatar's side and the name's size (sp). */
    const val AVATAR = 36f
    const val NAME_TEXT = 17f
    /** WEB-015, WEB-018 (owner playtest 2026-11-15: "Matching hand card panel vert size with the vert size of these controls"):
     * the height of what floats over the battlefields' bottom, alike for each: your seat header at the left, your hand's fan
     * between (its cards' part in view), the action area (its quick actions over Undo and the main button, drawn [UI_SCALE]
     * larger, with its padding) at the right. */
    val FLOAT = (DESKTOP_ACTIONS_HEIGHT + 2 * ACTIONS_PADDING) * UI_SCALE
    /** The action area's padding around its rows (at 1×). */
    const val ACTIONS_PADDING = 8f
    /** WEB-018: the gap between the action area's buttons, as between the quick actions (at 1×). */
    const val ACTION_GAP = 2f
    /** WEB-018 (owner, desktop playtest 2026-11-14: "Undo button size 1/3, resolve button size 2/3?"): Undo's width in the
     * action area's bottom row [row] wide: a third of it, as wide as the first of three quick actions above it. */
    fun undoWidth(row: Float) = (row - 2 * ACTION_GAP) / 3
    /** WEB-018: the main button's width in the bottom row [row] wide: the rest after Undo and the gap, two thirds. */
    fun mainWidth(row: Float) = row - undoWidth(row) - ACTION_GAP

    /** The right end of a seat header's life square and [places] piles from its left end [x]. */
    fun pilesRight(x: Float, places: Int) = x + LIFE + PILE_GAP + places * PILE_PITCH
    /** A prompt strip's most width (WEB-019): bottom-centre, above your seat header. */
    const val PROMPT_WIDTH = 640f
    /** A centred overlay's width (WEB-019), its least when its cards want more ([overlayWidth]). */
    const val OVERLAY_WIDTH = 560f
    /** WEB-082 (prod report YFJWGG, owner 2026-11-29): the share of the window a centred overlay widens to at most for its
     * cards. */
    const val OVERLAY_MOST_SHARE = .6f
    /** The room a panel's own frame and areas take beside its cards' row (dp at 1×): its padding, an area's padding and border. */
    const val PANEL_SIDE_ROOM = 40f

    /**
     * WEB-082 (prod report YFJWGG, owner 2026-11-29: "There would be much more width here to show the choices, the dialog
     * does not need to be that narrow"): a centred overlay's width in a window [window] wide whose battlefields end at
     * [tableRight]: [OVERLAY_WIDTH], or as wide as its cards' row of [cards] dp (at 1×, drawn [UI_SCALE] larger) wants, up to
     * [OVERLAY_MOST_SHARE] of the window, never past the battlefields less 32 at its sides.
     */
    fun overlayWidth(window: Float, tableRight: Float, cards: Float): Float {
        val wanted = maxOf(OVERLAY_WIDTH, (cards + PANEL_SIDE_ROOM) * UI_SCALE)
        return minOf(wanted, maxOf(OVERLAY_WIDTH, window * OVERLAY_MOST_SHARE), tableRight - 32f).coerceAtLeast(0f)
    }

    /** WEB-015 (owner playtest 2026-11-15): the height at the window's bottom what floats over the battlefields takes
     * ([FLOAT]); in timeline mode with the timeline strip under it (WEB-021). */
    fun band(timeline: Boolean): Float = FLOAT + if (timeline) TableTimelineHeight else 0f

    /** WEB-016 (owner playtest 2026-11-15, owner notes 2026-11-16): each seat header floating as a box (yours at the bottom
     * left, the other player's at the top left): its life square this far from its left edge, the avatar and name over its
     * life square and piles. */
    const val PLATE_PAD = 10f
    /** WEB-015 (owner playtest 2026-11-15, as in MTG Arena): your hand as a fan at the bottom centre: each card this share of
     * its width from the one before at most (closer when they don't fit), turned [FAN_TURN] degrees from the one before at
     * most and [FAN_MAX_TURN] either side about a point [FAN_PIVOT] card heights below its middle, the part of it in view as
     * tall as the action area ([FLOAT]); the card the mouse is on is drawn over the others where it lies, and a raised one
     * (owner 2026-11-16) pops out along its own turn until its lowest corner is [FAN_LIFT] above the window's bottom. */
    const val FAN_PITCH = .62f
    const val FAN_TURN = 2.5f
    const val FAN_MAX_TURN = 10f
    const val FAN_PIVOT = 3f
    const val FAN_LIFT = 8f

    /**
     * The right end of a seat header's life square, [places] piles, the other player's hand's fan ([fan] wide, ZON-001; 0 for
     * yours) and round chips ([emblems]: the player has chips; [wanted]: the room their chips would like) on a table
     * [tableWidth] wide, the life square at [start]. The chips have their room only while there are any: each seat header is a
     * box floating over the battlefields, as narrow as it can be (yours at the bottom left, owner playtest 2026-11-15; the
     * other player's at the top left, owner notes 2026-11-16).
     */
    fun rowRight(tableWidth: Float, places: Int, emblems: Boolean, wanted: Float, fan: Float = 0f, start: Float = PLATE_PAD): Float {
        val piles = pilesRight(start, places) + if (fan > 0f) TablePresentation.FAN_GAP + fan else 0f
        if (!emblems) return piles
        val fit = tableWidth - 10f - piles - 4f
        return piles + 4f + maxOf(TablePresentation.Landscape.EMBLEMS, wanted).coerceAtMost(fit).coerceAtLeast(TablePresentation.Landscape.MIN_EMBLEMS)
    }
}

/** WEB-015: where the desktop table's parts lie on the table surface (dp), worked out with its scene by [TableSurface];
 * [band]: the height at the bottom what floats over the battlefields takes ([DesktopTable.band]). */
data class DesktopGeometry(val width: Float, val height: Float, val tableRight: Float, val band: Float) {
    /** The top of what floats at the bottom (your seat header, your hand's fan, the action area): a prompt strip's bottom
     * (WEB-019). */
    val seatTop: Float get() = height - band
    /** The action area (WEB-018). */
    val actions: TableBounds get() = TableBounds(width - DesktopTable.ACTIONS, height - band, DesktopTable.ACTIONS, band)
}

/** The desktop table's geometry inside [TableSurface]; null in the phone layout. */
val LocalDesktopGeometry = compositionLocalOf<DesktopGeometry?> { null }

/** WEB-019: where a panel goes on the desktop table: [Board] for a decision that needs the board (targets, paying with
 * permanents, picking on the battlefield, a waiting line), [Choice] for one that doesn't (modes, X, ways, a list, a reveal),
 * [MainButton] for what goes with the main button (HIS-279: the other player's repeat and its skips): over the action area.
 * The phone puts all above the hand (STK-044), [MainButton] at the right in landscape, over the button. */
sealed interface PromptPlace {
    data object Board : PromptPlace
    data object Choice : PromptPlace
    data object MainButton : PromptPlace
}

/** WEB-019: how visible the panel in a desktop place is (0 to 1): one hidden with its eye (STK-044) takes a [centred] overlay's
 * dimming of the table with it, so the board shows, and its go-on in the corner ([PanelWithGoOn], WEB-081). */
class PromptDim(val centred: Boolean = true) { var shown by mutableFloatStateOf(1f) }

/** How visible the panel in the centred overlay or the strip it is drawn in is; null elsewhere (the phone). */
val LocalPromptDim = compositionLocalOf<PromptDim?> { null }

/** How dark the table is under a centred overlay (WEB-019). */
private const val OVERLAY_DIM = .45f

/**
 * WEB-019 (owner playtest 2026-11-15): a desktop panel [content] with the go-on of the open panel ([MainSlot.action]: Cast,
 * Pay, OK, Done, Keep …) in a row at its bottom right ([PanelGoOn]), as wide as the panel, on its white; none while the panel
 * has no go-on on the main button (its own buttons answer it) or is hidden with its eye (STK-044).
 */
@Composable
private fun PanelWithGoOn(content: @Composable () -> Unit) {
    val action = LocalMainSlot.current?.action
    val hidden = (LocalPromptDim.current?.shown ?: 1f) < .5f
    val shown = action?.takeIf { !hidden }
    LaunchedEffect(shown?.label, shown?.refusal) {
        if (shown != null) AppLog.info("panel", "Desktop panel go-on in its corner: \"${shown.label}\"" +
            (shown.refusal?.let { " (greyed: $it)" } ?: ""))
    }
    Layout(content = {
        // One measurable whatever the panel draws (it may draw nothing for a moment), its constraints passed on as they come
        Box(propagateMinConstraints = true) { content() }
        if (shown != null) Box(Modifier.background(Color.White).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
            contentAlignment = Alignment.CenterEnd) { PanelGoOn(shown) }
    }) { measurables, constraints ->
        val goOn = measurables.getOrNull(1)
        // The button's 48 dp and the row's padding (the button lays out by subcomposition, so it has no intrinsic height)
        val rowHeight = if (goOn == null) 0 else (48 + 14).dp.roundToPx()
        val room = if (constraints.hasBoundedHeight) (constraints.maxHeight - rowHeight).coerceAtLeast(0) else constraints.maxHeight
        val panel = measurables.first().measure(constraints.copy(minHeight = 0, maxHeight = room))
        // Under a panel that draws nothing, no go-on either
        val row = goOn?.takeIf { panel.height > 0 }?.measure(Constraints.fixed(panel.width, rowHeight))
        val height = panel.height + (row?.height ?: 0)
        layout(panel.width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            panel.place(0, 0)
            row?.place(0, panel.height)
        }
    }
}

/**
 * WEB-019 (owner, decision 28: as in MTG Arena): a panel on the desktop table. [PromptPlace.Board]: a strip bottom-centre of
 * the battlefields, at most [DesktopTable.PROMPT_WIDTH] wide, its bottom on your seat header, so the board stays in view.
 * [PromptPlace.MainButton]: such a strip at the battlefields' right end, on the action area's top.
 * [PromptPlace.Choice]: a centred overlay [DesktopTable.OVERLAY_WIDTH] wide over the battlefields, the table and the dock
 * dimmed under it and taking no input while it shows (the eye hides it, and the dimming with it), but for the battlefield cards
 * [lit] (card ids, read as it draws; WEB-144), which stay bright and take their clicks, and the glow toward those of [picks] out of view, behind it or
 * past the table's edges (TBL-250); the top row and the action
 * area stay as they are, since the go-on is the main button too; the panel has its go-on in its own bottom right corner as well
 * ([PanelWithGoOn]). Reports its height as a docked panel (D2) for the strip. Either draws the panel [DesktopTable.UI_SCALE]
 * larger than the phone's (owner, desktop playtest 2026-11-14), in its same width.
 */
@Composable
fun DesktopPrompt(geometry: DesktopGeometry, place: PromptPlace, givesWay: Boolean = false, lit: () -> Set<String> = { emptySet() },
    picks: () -> Set<String> = { emptySet() }, content: @Composable () -> Unit) {
    val docked = rememberDockedPanel(givesWay)
    if (place == PromptPlace.Board || place == PromptPlace.MainButton) {
        val atEnd = place == PromptPlace.MainButton
        val strip = remember { PromptDim(centred = false) }
        Layout(content = { CompositionLocalProvider(LocalPromptDim provides strip, LocalDockedPanel provides docked) {
            DesktopFittedScale(DesktopTable.UI_SCALE) { PanelWithGoOn(content) } } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val bottom = geometry.seatTop.dp.roundToPx().coerceIn(0, constraints.maxHeight)
            val tableRight = geometry.tableRight.dp.roundToPx().coerceAtMost(constraints.maxWidth)
            val widest = if (atEnd) LANDSCAPE_WIDTH * DesktopTable.UI_SCALE else DesktopTable.PROMPT_WIDTH.dp
            val width = minOf(widest.roundToPx(), tableRight - 16.dp.roundToPx()).coerceAtLeast(0)
            val placeable = measurables.firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = bottom))
            val height = placeable?.height ?: 0
            val x = if (atEnd) tableRight - width - 8.dp.roundToPx() else (tableRight - width) / 2
            docked.stands(TableBounds(x.toDp().value, (bottom - height).toDp().value, width.toDp().value, height.toDp().value))
            layout(constraints.maxWidth, constraints.maxHeight) { placeable?.place(x, bottom - placeable.height) }
        }
        return
    }
    val dim = remember { PromptDim() }
    val blocking = dim.shown > .5f
    SideEffect { docked.overlay(blocking) }
    // WEB-144 (owner, 2026-12-24): the cards that can pay stay bright and take their clicks through the dimming, wherever they are drawn now
    // (read while drawing and placing: a pan or a moving card recomposes nothing)
    val table = LocalPromptOpenings.current
    val litNow by rememberUpdatedState(lit)
    val openings = remember(table) { derivedStateOf { table?.of(litNow()) ?: DimOpenings.NONE } }
    if (table != null) {
        SideEffect { table.dimming = blocking }
        DisposableEffect(table) { onDispose { table.dimming = false } }
        LaunchedEffect(table) {
            snapshotFlow { litNow() }.collect { cards ->
                if (cards.isNotEmpty()) AppLog.info("panel", "Desktop overlay's dimming leaves ${cards.size} card(s) that can pay bright and clickable: " +
                    cards.joinToString { it.take(24) })
            }
        }
    }
    // The battlefields (your seat header and hand floating over their bottom) and the dock, not the action area (its main
    // button is the go-on too) nor the top row (outside the surface)
    val parts = listOf(TableBounds(0f, 0f, geometry.tableRight, geometry.seatTop),
        TableBounds(0f, geometry.seatTop, (geometry.width - DesktopTable.ACTIONS).coerceAtLeast(0f), geometry.band),
        TableBounds(geometry.tableRight, 0f, geometry.width - geometry.tableRight, geometry.seatTop))
    for (part in parts) Box(Modifier.offset(part.x.dp, part.y.dp).size(part.width.dp, part.height.dp).drawBehind {
            val shade = Color.Black.copy(alpha = OVERLAY_DIM * dim.shown)
            val open = openings.value
            if (open.none) drawRect(shade) else drawPath(open.shaded(part.x, part.y, size, density), shade)
        }.testTag("prompt-dim").then(if (blocking) Modifier.graphicsLayer {
            // What lies outside a clipped layer isn't hit: a click in an opening is the table's under it
            val open = openings.value
            val scale = density
            clip = !open.none
            shape = if (open.none) RectangleShape else DimShape { open.blocked(part.x, part.y, it, scale) }
        }.pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        } else Modifier))
    // TBL-250, WEB-144 (owner, 2026-12-27): over the dimming, under the panel, the glow toward the cards that can pay out of view
    var stands by remember { mutableStateOf<TableBounds?>(null) }
    if (table != null) HiddenChoicesGlow(picks(), { table.scene }, { listOfNotNull(stands) }, shows = { blocking })
    // WEB-082 (prod report YFJWGG): as wide as its cards want, up to 60 % of the window
    val wish = remember { PanelWidthWish() }
    val logged = remember { floatArrayOf(-1f) }
    CompositionLocalProvider(LocalPromptDim provides dim, LocalPanelWidthWish provides wish) {
        Layout(content = { DesktopFittedScale(DesktopTable.UI_SCALE) { PanelWithGoOn(content) } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val tableRight = geometry.tableRight.dp.roundToPx().coerceAtMost(constraints.maxWidth)
            val room = geometry.seatTop.dp.roundToPx().coerceIn(0, constraints.maxHeight)
            val cards = wish.widest
            val wide = DesktopTable.overlayWidth(geometry.width, tableRight.toDp().value, cards)
            if (wide != logged[0]) {
                logged[0] = wide
                AppLog.info("panel", "Desktop overlay ${wide.roundToInt()} dp wide (its cards' row ${cards.roundToInt()} dp at 1×, " +
                    "window ${geometry.width.roundToInt()} dp)")
            }
            val width = wide.dp.roundToPx()
            val placeable = measurables.firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width,
                maxHeight = (room - 32.dp.roundToPx()).coerceAtLeast(0)))
            val x = (tableRight - width) / 2
            val y = ((room - (placeable?.height ?: 0)) / 2).coerceAtLeast(0)
            stands = placeable?.takeIf { it.height > 0 }?.let { TableBounds(x.toDp().value, y.toDp().value, width.toDp().value, it.height.toDp().value) }
            layout(constraints.maxWidth, constraints.maxHeight) { placeable?.place(x, y) }
        }
    }
}

/**
 * WEB-082 (prod report YFJWGG, owner 2026-11-29): the widths a centred overlay's card rows want (dp at 1×, each a row of all
 * its cards side by side), the overlay as wide as the widest wants ([DesktopTable.overlayWidth]). Main thread.
 */
@Stable
class PanelWidthWish {
    private val wishes = mutableStateMapOf<Any, Float>()
    val widest: Float get() = wishes.values.maxOrNull() ?: 0f
    fun put(key: Any, width: Float) { if (wishes[key] != width) wishes[key] = width }
    fun remove(key: Any) { wishes.remove(key) }
}

/** The centred overlay's [PanelWidthWish] on the desktop table; null elsewhere (the phone, a strip). */
val LocalPanelWidthWish = staticCompositionLocalOf<PanelWidthWish?> { null }

/** WEB-082: a panel's row of [count] cards [cardWidth] wide, [gap] apart, would like this much room in a desktop overlay. */
@Composable
fun WishPanelCards(count: Int, cardWidth: Dp, gap: Dp) {
    val wish = LocalPanelWidthWish.current ?: return
    val key = remember { Any() }
    val width = if (count <= 0) 0f else count * cardWidth.value + (count - 1) * gap.value
    SideEffect { wish.put(key, width) }
    DisposableEffect(wish, key) { onDispose { wish.remove(key) } }
}

/**
 * WEB-020 (owner, decision 15 and 27): the desktop table's global top row: the side menu button, the turn line and move pill
 * (TRN-005, TRN-006), the phase track (WEB-020: the phase dialog's step squares, current outlined, so the step button and
 * dialog aren't needed), Return to current in timeline mode (HIS-018), the chat button (LOB-066: it unfolds the chat dock,
 * [dockOpen], and folds it away again, [toggleDock]) and Table actions. Only global things: each player's own things are on
 * their seat header.
 */
@Composable
fun DesktopTopRow(game: GameSummary, play: TableBoard, viewer: String, toolkit: TableToolkitController?, reviewing: Boolean,
    navigation: (() -> Unit)?, returnCurrent: (() -> Unit)?, changes: TableChanges?, dockOpen: Boolean,
    /** HIS-272: timeline mode's Jump to a turn; null: none. */
    jumpToTurn: (() -> Unit)? = null,
    /** HIS-267: a replay's own buttons (Close, Game log, Swap sides) instead of the chat's and Return to current. */
    replay: TableReplay? = null,
    toggleDock: () -> Unit, chat: (() -> Unit)?, chatUnread: Int, modifier: Modifier = Modifier) {
    val turnColor = if (play.board.turn.accountId == viewer) OwnTableColor else OpponentTableColor
    val attention = attentionPresentation(game, play, viewer, reviewing, toolkit?.enabled() == true)
    // WEB-020 (owner, desktop playtest 2026-11-14): drawn larger where the window has room
    BoxWithConstraints(modifier.fillMaxWidth()) { DesktopScaled(DesktopTable.topRowScale(maxWidth.value)) {
    Row(Modifier.fillMaxWidth().height(DesktopTable.TOP_ROW.dp).background(tableBarColor(play.board, viewer, reviewing))
        .padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // LOB-268: the dot of what waits for you elsewhere
        if (replay != null) ActionSquare("Close replay", "", true, Modifier.width(48.dp).testTag("replay-close"),
            icon = { Icon(Icons.Outlined.Close, null) }, onClick = replay.close)
        else WithNavigationDot(LocalNavigationDot.current.takeIf { navigation != null }, inset = 6.dp) {
            ActionSquare("Open navigation", "", navigation != null, Modifier.width(48.dp), icon = { TableChromeIcon("menu") },
                onClick = { navigation?.invoke() })
        }
        Column(Modifier.width(168.dp)) {
            val header = turnHeader(game, play.board.turn, viewer)
            Text(header, Modifier.semantics { contentDescription = game.gameName }, color = turnColor, fontSize = 13.sp,
                lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            ActionSquare(attention.label, "", attention.enabled,
                Modifier.width(IntrinsicSize.Max).height(26.dp).clip(RoundedCornerShape(13.dp))
                    .then(if (attention.own) Modifier else Modifier.border(1.dp, Color(0xffa8afaf), RoundedCornerShape(13.dp))),
                fill = if (attention.own) OwnTableColor else Color.White, ink = if (attention.own) Color.White else OpponentTableColor,
                compactContent = true,
                icon = {
                    Text(attention.label, Modifier.padding(horizontal = 8.dp), fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontWeight = if (attention.own) FontWeight.Bold else FontWeight.Normal)
                }, onClick = { if (!reviewing) toolkit?.submit(PlayAction.PassAttention) })
        }
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { DesktopPhaseTrack(play, viewer, changes, maxWidth.value) }
        // HIS-272: timeline mode's (and a replay's) Jump to a turn
        if (reviewing && jumpToTurn != null) ActionSquare(JUMP_TO_TURN, "", true, Modifier.width(48.dp).testTag("jump-to-turn"),
            icon = { Icon(Icons.Outlined.FormatListNumbered, null) }, onClick = jumpToTurn)
        if (replay != null) {
            ActionSquare("Game log", "", true, Modifier.width(48.dp).testTag("replay-log"),
                icon = { Icon(Icons.AutoMirrored.Outlined.ListAlt, null) }, onClick = replay.log)
            ActionSquare("Swap sides", "", true, Modifier.width(48.dp).testTag("replay-swap"),
                icon = { Icon(Icons.Outlined.SwapVert, null) }, onClick = replay.swap)
            return@Row
        }
        if (reviewing) ActionSquare("Return to current", "", returnCurrent != null, Modifier.width(48.dp),
            icon = { TableChromeIcon("current") }, onClick = { returnCurrent?.invoke() })
        // WEB-017, LOB-066 (owner playtest 2026-11-15: the dock is the chat only): one chat button unfolds the chat dock, ready to
        // type, and folds it away again; open, it is drawn pressed
        Box {
            ActionSquare(if (dockOpen) "Fold the chat away" else "Chat, $chatUnread unread messages", "", dockOpen || chat != null,
                Modifier.width(48.dp).testTag("dock-button")
                    .then(if (dockOpen) Modifier.background(OwnTableColor.copy(alpha = .14f), RoundedCornerShape(6.dp)) else Modifier),
                icon = { TableChromeIcon("chat") }, onClick = { if (dockOpen) toggleDock() else chat?.invoke() })
            if (chatUnread > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp)
                .background(OpponentTableColor, androidx.compose.foundation.shape.CircleShape))
        }
        // HIS-020, TRN-049: open while a suggestion blocks game actions, for its Timeline (its other entries greyed)
        if (!reviewing) ActionSquare("Table actions", "", toolkit != null, Modifier.width(48.dp), icon = { TableChromeIcon("grid") },
            onClick = { toolkit?.tableMenu() })
    }
    } }
}

/**
 * WEB-018, WEB-020 (owner, desktop playtest 2026-11-14: the top bar's and the quick action buttons' texts too small): [content]
 * drawn [scale] times larger, its sizes and texts alike, so the desktop table's controls grow without the phone's changing.
 * It is laid out in the room given divided by [scale] and then magnified by a layer, taking the room it fills: its layout
 * nodes keep the window's density, so the page's semantics mirror (which places each node by its own density) and the hover
 * pointer find its controls where they are drawn (WEB-058; a density override for the subtree put them where they would be
 * at 1×). The layer gets its scale where the content is placed ([placeScaled]), in the pass that laid it out.
 */
@Composable
fun DesktopScaled(scale: Float, content: @Composable () -> Unit) {
    Layout(content = { Box { content() } }) { measurables, constraints ->
        val placeable = measurables.firstOrNull()?.measure(constraints.divided(scale))
        layout(placeable.scaledWidth(scale, constraints), placeable.scaledHeight(scale, constraints)) {
            placeable?.let { placeScaled(it, scale) }
        }
    }
}

/**
 * WEB-019 (coordinator, 2026-11-14: a desktop panel always fits the room it gets): [content] (a panel, strip or overlay)
 * drawn as [DesktopScaled] does at up to [scale], but only as large as fits the height it is given: when it fills that height
 * at the size it is drawn (its content would scroll), it is drawn a step smaller on the next frame, down to 1×, where its
 * content scrolls as the phone's does. It grows back only when the room it is given changes, so it never swings between two
 * sizes.
 *
 * WEB-058 (found 2026-11-15: the page's semantics mirror had the Keep / Bottom overlay 11 px left of where it is drawn, its
 * last card on a second row): each step is drawn, and so mirrored, whole. The layer used to read the size it is drawn at
 * from its own state, which the snapshot applied before the panel was measured at the new size: for a frame or more the
 * panel was drawn at the next step's size with the previous step's layout. The mirror, which copies the screen once it has
 * been still for 100 ms, could copy that moment. Now the layer gets its size where the panel is placed, in the pass that
 * measured it at that size.
 */
@Composable
fun DesktopFittedScale(scale: Float, content: @Composable () -> Unit) {
    // The size to draw at, and the room it was found for
    val shown = remember { mutableFloatStateOf(scale) }
    val room = remember { mutableStateOf(Constraints()) }
    Layout(content = {
        // Centred in its room: a panel narrower than the room it gets once drawn smaller stays in the middle of it
        Box(contentAlignment = Alignment.TopCenter) { content() }
    }) { measurables, constraints ->
        if (room.value != constraints) {
            if (room.value != Constraints()) {
                AppLog.info("panel", "Desktop panel: room ${constraints.maxWidth}×${constraints.maxHeight} px, trying ${scale}× again")
                shown.floatValue = scale
            }
            room.value = constraints
        }
        val k = shown.floatValue.coerceIn(1f, scale)
        val inner = constraints.divided(k)
        val placeable = measurables.firstOrNull()?.measure(inner)
        // Filling the height it was given: its content would scroll there; a step smaller next frame, down to 1×
        if (placeable != null && inner.hasBoundedHeight && placeable.height >= inner.maxHeight && k > 1f) {
            val next = maxOf(1f, k - FIT_STEP)
            AppLog.info("panel", "Desktop panel: ${placeable.height} px fills its ${inner.maxHeight} at ${k}×, drawn at ${next}×")
            shown.floatValue = next
        }
        layout(placeable.scaledWidth(k, constraints), placeable.scaledHeight(k, constraints)) { placeable?.let { placeScaled(it, k) } }
    }
}

/** How much smaller a desktop panel is drawn each frame until it fits ([DesktopFittedScale]). */
private const val FIT_STEP = .05f

/** Placed at the corner and magnified [scale] times from it by a layer given that scale here, with the layout it scales. */
private fun androidx.compose.ui.layout.Placeable.PlacementScope.placeScaled(placeable: androidx.compose.ui.layout.Placeable,
    scale: Float) = placeable.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }

/** These constraints divided by [scale]: the room of content [scale] times magnified. */
private fun Constraints.divided(scale: Float): Constraints {
    fun shrink(value: Int) = if (value == Constraints.Infinity) value else (value / scale).toInt()
    return Constraints(shrink(minWidth), shrink(maxWidth), shrink(minHeight), shrink(maxHeight))
}
private fun androidx.compose.ui.layout.Placeable?.scaledWidth(scale: Float, constraints: Constraints) =
    ((this?.width ?: 0) * scale).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
private fun androidx.compose.ui.layout.Placeable?.scaledHeight(scale: Float, constraints: Constraints) =
    ((this?.height ?: 0) * scale).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)

/**
 * WEB-020: the phase track: the phase dialog's (TRN-008) phase labels over their step squares in the phases' colours, the
 * current step outlined in the turn player's colour, flashing on a step change (TRN-007). View-only, as the dialog is
 * (TRN-009): the game moves on only with the main button. WEB-083: its squares are as wide as the step names need, in the [room] it has
 * (dp, [DesktopTable.trackStep]).
 */
@Composable
fun DesktopPhaseTrack(play: TableBoard, viewer: String, changes: TableChanges?, room: Float) {
    val turn = play.board.turn
    val turnColor = if (turn.accountId == viewer) OwnTableColor else OpponentTableColor
    val current = TurnPosition.of(turn)
    val phases = pickerSteps(play.board).groupBy { it.phase }
    val count = phases.values.sumOf { it.size }
    val side = DesktopTable.trackStep(room, count, phases.size)
    LaunchedEffect(count, side) { AppLog.info("table", "Desktop phase track: $count steps in $room dp, each square $side dp wide") }
    Row(Modifier.testTag("phase-track").semantics(mergeDescendants = true) {
        contentDescription = "Turn ${turn.number}, ${turnStepName(turn)}"
    }, horizontalArrangement = Arrangement.spacedBy(DesktopTable.TRACK_GAP.dp), verticalAlignment = Alignment.Bottom) {
        for ((phase, steps) in phases) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(desktopPhaseLabel(phase), fontSize = 8.sp, lineHeight = 9.sp, color = MenuInk.copy(alpha = .7f), maxLines = 1,
                    softWrap = false)
                Row(Modifier.background(phaseColor(phase), RoundedCornerShape(3.dp)).padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (step in steps) {
                        val now = step == current
                        Box(Modifier.size(width = side.dp, height = 36.dp)
                            .then(if (now) Modifier.tableChangeFlash(changes, TableChangeKey("turn", TableChangeKind.STEP))
                                .background(Color.White.copy(alpha = .7f)).border(2.dp, turnColor) else Modifier.border(1.dp, MenuBorder))
                            .semantics { selected = now }, contentAlignment = Alignment.Center) {
                            CompositionLocalProvider(LocalContentColor provides if (now) turnColor else MenuInk) { StepIcon(step, side = 0.dp) }
                        }
                    }
                }
            }
        }
    }
}

/** WEB-020 (wireframe D1): a phase's label over its step squares: the main phases are "MAIN" (their one square says which). */
fun desktopPhaseLabel(phase: String): String = when (phase) {
    "PRECOMBAT_MAIN", "POSTCOMBAT_MAIN" -> "MAIN"
    else -> phaseName(phase).uppercase()
}

/**
 * WEB-017 (owner, decision 15; owner playtest 2026-11-15: "Stack is better as a thing on the field, not in the chat pane at
 * all"): the desktop table's right dock: the game chat with its input always visible ([chat]: LOB-066's panel docked, Game /
 * Pod tabs in a pod game). The Stack is never in it: it stays the table's HUD, left of the dock (STK-007). A centred overlay's
 * dimming (WEB-019) covers it too.
 */
@Composable
fun DesktopDock(modifier: Modifier = Modifier, chat: @Composable (Modifier) -> Unit) {
    // WEB-017: the chat's height, logged as it changes, so a report of a squeezed chat says what was measured
    var chatShown by remember { mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(chatShown) { if (chatShown > 0) AppLog.info("dock", "Desktop dock: chat $chatShown dp") }
    Column(modifier.fillMaxSize().background(Color(0xfffafbfb)).border(1.dp, Color(0xffd5d8dc))
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }.testTag("desktop-dock")) {
        chat(Modifier.fillMaxWidth().weight(1f).onSizeChanged { chatShown = (it.height / density).toInt() })
    }
}

/**
 * WEB-090 (prod reports 9FNZGG, SLCCVC, 2026-11-19: a click on the table while writing in the dock's chat left the chat's caret
 * where it was, the keys then pressing the table's hotkeys, "No blocks" among them, and typing the rest into the chat): a press on
 * the table outside the dock takes the keyboard from the chat, as a click outside a text field does on a web page. [dock] goes
 * on the dock, [table] on the table's surface around it.
 */
class DockFocus {
    /** Whether the dock's chat field has the keyboard. */
    var chatFocused = false
        private set
    private var dockBounds: androidx.compose.ui.geometry.Rect? = null
    private var surface: androidx.compose.ui.layout.LayoutCoordinates? = null

    fun dock(modifier: Modifier): Modifier = modifier
        .onFocusChanged { state ->
            if (state.hasFocus != chatFocused) AppLog.info("chat", "Dock's chat ${if (state.hasFocus) "has" else "let go of"} the keyboard")
            chatFocused = state.hasFocus
        }
        .onGloballyPositioned { dockBounds = it.boundsInRoot() }

    /** Whether a press at [position] on the table's surface lies outside the dock while its chat has the keyboard. */
    fun takesKeyboard(position: androidx.compose.ui.geometry.Offset): Boolean {
        if (!chatFocused) return false
        val at = surface?.takeIf { it.isAttached }?.localToRoot(position) ?: return false
        return dockBounds?.contains(at) != true
    }

    /** [modifier] for the table's surface, the same object while [modifier] and the focus manager stay (web frame rate, owner
     * 2026-11-20: a new one each composition composed the whole table again with every composition of its screen). */
    @Composable
    fun table(modifier: Modifier): Modifier {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        return androidx.compose.runtime.remember(this, modifier, focus) { tableModifier(modifier, focus) }
    }

    private fun tableModifier(modifier: Modifier, focus: androidx.compose.ui.focus.FocusManager): Modifier =
        modifier.onGloballyPositioned { surface = it }.pointerInput(this) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false,
                    pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (takesKeyboard(down.position)) {
                    AppLog.info("chat", "A press on the table took the keyboard from the dock's chat")
                    focus.clearFocus()
                }
            }
        }
}

/** The test tag of each desktop seat box (WEB-016): its bounds are the box's. */
const val DESKTOP_SEAT_BOX_TAG = "desktop-seat-box"

/**
 * WEB-016 (owner, decision 27; owner playtest 2026-11-15, owner notes 2026-11-16): each seat box's avatar and name ("You" for
 * yours) over its life square, piles and round chips (which the table scene lays out as the landscape bar row's): yours
 * floating at the bottom left, the other player's at the top left. Drawn only: no input of its own.
 */
@Composable
fun SeatHeaderNames(game: GameSummary, scene: TableScene, viewer: String) {
    // WEB-016, TBL-121: where the boxes lie and how far right of the battlefields' left they put column 0, as they change, so
    // a report of a covered card says what was laid out
    val inset = scene.world?.leftInset
    LaunchedEffect(scene.desktopPlates, inset) {
        AppLog.info("table", "Desktop seat boxes: " + scene.desktopPlates.entries.joinToString { (owner, b) ->
            "${if (owner == viewer) "yours" else "theirs"} ${b.x.roundToInt()},${b.y.roundToInt()} ${b.width.roundToInt()}×${b.height.roundToInt()}"
        } + "; column 0 ${inset?.roundToInt()} dp right of the battlefields' left in the opening view")
    }
    for ((owner, plate) in scene.desktopPlates) {
        val player = listOf(game.inviter, game.recipient).firstOrNull { it.accountId == owner } ?: continue
        val own = player.accountId == viewer
        Box(Modifier.offset(plate.x.dp, plate.y.dp).size(plate.width.dp, plate.height.dp).testTag(DESKTOP_SEAT_BOX_TAG)) {
            Row(Modifier.fillMaxWidth().height((plate.height - DesktopTable.SEAT).coerceAtLeast(0f).dp)
                    .padding(start = DesktopTable.PLATE_PAD.dp, end = DesktopTable.PLATE_PAD.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(player, size = DesktopTable.AVATAR.dp)
                Text(if (own) "You" else player.username, color = if (own) OwnTableColor else OpponentTableColor,
                    fontSize = DesktopTable.NAME_TEXT.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** WEB-016: a seat box's background: the player's colour, grey in timeline mode (HIS-008). */
fun seatHeaderColor(owner: String, viewer: String, reviewing: Boolean): Color =
    if (reviewing) TimelineBarColor else battlefieldColor(owner, viewer, owner, lands = true)
