package org.asyncttwiz.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.CombatStackRules
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.asyncttwiz.appui.screenHeightDp

/**
 * One place for every Automatum panel (UI review #4, decided for the owner 2026-11-03): like the cast panel (I-D47), the
 * table's full width with its bottom exactly on the top of the viewer's hand row [hand] (the table's bottom without one),
 * so the hand is never covered. In landscape it is at most [LANDSCAPE_WIDTH] wide from the left edge, so the combat area and
 * its damage preview in the middle of the wide table stay visible (CMB-029; [PromptPlace.MainButton]: from the right edge, over the
 * main button, HIS-279); there [hand] is the bottom bar's part of the hand
 * ([handRow]), so the panel stands on the bar, and the hand's cards standing over the battlefield are drawn in front of it
 * ([LocalHandFront], STK-044, owner 2026-11-26). [givesWay]: it is a macro's bar or question, not one of the panels those are out of the
 * way of ([DockedPanels.occupied]).
 */
@Composable
fun AboveHand(hand: TableBounds?, place: PromptPlace = PromptPlace.Board, givesWay: Boolean = false, lit: () -> Set<String> = { emptySet() },
    picks: () -> Set<String> = { emptySet() }, content: @Composable () -> Unit) {
    // WEB-019: on the desktop table a strip bottom-centre or a centred overlay, by [place]; WEB-144: [lit], the cards its dimming leaves out; TBL-250: [picks], those it glows toward when out of view
    LocalDesktopGeometry.current?.let { DesktopPrompt(it, place, givesWay, lit, picks, content); return }
    val docked = rememberDockedPanel(givesWay)
    val placed = remember { arrayOfNulls<Rect>(1) }
    Layout(content = { CompositionLocalProvider(LocalDockedPanel provides docked, content = content) },
        modifier = Modifier.fillMaxSize().handInFront(placed)) { measurables, constraints ->
        val bottom = (hand?.y?.dp?.roundToPx() ?: constraints.maxHeight).coerceIn(0, constraints.maxHeight)
        val width = if (constraints.maxWidth > constraints.maxHeight) minOf(LANDSCAPE_WIDTH.roundToPx(), constraints.maxWidth)
            else constraints.maxWidth
        val placeable = measurables.firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = bottom))
        val height = placeable?.height ?: 0
        val x = if (place == PromptPlace.MainButton) constraints.maxWidth - width else 0
        docked.stands(TableBounds(x.toDp().value, (bottom - height).toDp().value, (placeable?.width ?: 0).toDp().value, height.toDp().value))
        placed[0] = placeable?.let { Rect(x.toFloat(), (bottom - it.height).toFloat(), (x + it.width).toFloat(), bottom.toFloat()) }
        layout(constraints.maxWidth, constraints.maxHeight) { placeable?.place(x, bottom - placeable.height) }
    }
}

/**
 * STK-044, TBL-238 (owner 2026-11-26): draws the viewer's hand cards standing over the battlefield again, within [clip] (px, the
 * docked panel's place), in front of what lies there: the table provides one in the phone's landscape layout, where a panel
 * stands on the bottom bar under the hand's large cards; none elsewhere.
 */
fun interface HandFront {
    fun DrawScope.drawFront(clip: Rect)
}

/** The table's [HandFront], null where nothing docked has hand cards in front of it. */
val LocalHandFront = compositionLocalOf<HandFront?> { null }

/** A docked panel's layout drawing the hand's cards in front of the panel where it was placed ([placed], px), with [LocalHandFront]. */
@Composable
fun Modifier.handInFront(placed: Array<Rect?>): Modifier {
    val front = LocalHandFront.current ?: return this
    return drawWithContent {
        drawContent()
        placed[0]?.let { with(front) { drawFront(it) } }
    }
}

/**
 * D2 (SYS-041): the Automatum panels and bars open over the table's bottom: their heights, read by the table's pan bounds when a pan
 * starts, and where each stands, which the battlefields' window follows ([ChoiceWindow], TBL-250). Personal UI.
 */
class DockedPanels {
    private val heights = mutableMapOf<Any, Float>()
    /** The tallest open panel's height (dp), one hidden with its eye too; 0 with none open. Never state that recomposes anything. */
    val height: Float get() = heights.values.maxOrNull() ?: 0f
    fun report(key: Any, height: Float) { if (height > 0f) heights[key] = height else heights.remove(key) }

    /** TBL-250: an open panel or bar: where it stands (dp on the table; null: a centred overlay, WEB-019), whether it is [hidden] now
     * (with its eye, or stepping aside for a card's blink, STK-262), and whether it [blocks] the table (an overlay that shows).
     * [givesWay]: it is a macro's bar or question ([occupied]). */
    data class Place(val bounds: TableBounds?, val hidden: Boolean = false, val blocks: Boolean = false, val givesWay: Boolean = false)
    private val places = LinkedHashMap<Any, Place>()
    /** [places] as what follows them sees them: changed only when one does, so the measuring that tells of them reads no state. */
    private var shown by mutableStateOf<List<Place>>(emptyList())
    val open: List<Place> get() = shown
    /** Where the panels covering the battlefields stand now. */
    val covering: List<TableBounds> get() = shown.filter { !it.hidden }.mapNotNull { it.bounds }
    /** WEB-019: a centred overlay dims the table, which takes no input. */
    val blocking: Boolean get() = shown.any { it.blocks }
    /** STK-271 (owner, 2026-12-23): whether one of the game's own panels is open, hidden with its eye or not: macros' bars and question are out of its way. */
    val occupied: Boolean get() = shown.any { !it.givesWay }
    fun place(key: Any, place: Place?) {
        if (places[key] == place) return
        if (place == null) places.remove(key) else places[key] = place
        shown = places.values.toList()
    }
}

val LocalDockedPanels = compositionLocalOf<DockedPanels?> { null }

/** One panel or bar, telling the table's [DockedPanels] ([panels]; null: drawn without a table) of itself while it is open. [givesWay]: it is a macro's
 * bar or question, out of the way of every other. */
class DockedPanel(private val panels: DockedPanels?, private val givesWay: Boolean = false) {
    private var place = DockedPanels.Place(null, givesWay = givesWay)
    private fun tell(next: DockedPanels.Place) {
        place = next
        // Drawing nothing (yet), it isn't open
        panels?.place(this, next.takeIf { it.bounds == null || it.bounds.height > 0f })
    }
    /** Measured: it stands at [bounds] (dp on the table). */
    fun stands(bounds: TableBounds) { panels?.report(this, bounds.height); tell(place.copy(bounds = bounds)) }
    /** WEB-019: it is a centred overlay, which [blocks] the table while it shows. */
    fun overlay(blocks: Boolean) { panels?.report(this, 0f); tell(DockedPanels.Place(null, hidden = !blocks, blocks = blocks, givesWay = givesWay)) }
    fun hidden(now: Boolean) { if (place.bounds != null) tell(place.copy(hidden = now)) else place = place.copy(hidden = now) }
    fun closed() { place = DockedPanels.Place(null, givesWay = givesWay); panels?.report(this, 0f); panels?.place(this, null) }
}

/** The [DockedPanel] of the panel composing this, open until it leaves. */
@Composable
fun rememberDockedPanel(givesWay: Boolean = false): DockedPanel {
    val panels = LocalDockedPanels.current
    val panel = remember(panels, givesWay) { DockedPanel(panels, givesWay) }
    DisposableEffect(panel) { onDispose { panel.closed() } }
    return panel
}

/** The [DockedPanel] a panel's or bar's content is in, null outside one. */
val LocalDockedPanel = compositionLocalOf<DockedPanel?> { null }

/** TBL-250: tells the table that the panel composing this is [hidden] now (with its eye, or stepping aside for a card's blink): it covers
 * nothing of the battlefields then. */
@Composable
fun TellPanelHidden(hidden: Boolean) {
    val panel = LocalDockedPanel.current ?: return
    SideEffect { panel.hidden(hidden) }
    DisposableEffect(panel) { onDispose { panel.hidden(false) } }
}

val LANDSCAPE_WIDTH = 420.dp

/** The viewer's hand row on [scene], where Automatum's panels dock ([AboveHand]): in the phone's landscape layout its part in the
 * bottom bar (STK-044, owner 2026-11-26: a panel stands on the bar, its fan's cards above it drawn in front of the panel). */
fun handRow(scene: TableScene?, viewer: String): TableBounds? =
    scene?.items?.firstOrNull { it.kind == TableItemKind.HAND && it.owner == viewer }?.let { it.handBand ?: it.bounds }

/**
 * An Automatum panel docked above the hand ([AboveHand]) in the cast panel's look: white with a violet top edge, its
 * [content] above a bottom row of fixed height with the eye at its left and the panel's [buttons] at its right (Hold
 * first, then the others, the main one last). The eye never moves: [hiddenByEye] fades everything else away around it, as does a card's
 * blink on the battlefield a panel's tap asked for (STK-255, STK-262: the panel steps aside meanwhile).
 * [what] names the panel for the eye's description and hold tip. [resizable]: its content has the drag handle and the
 * shared size of the large panels ([ResizablePanelContent], STK-222), as every panel above the hand has, not one attached to
 * the combat band (CMB-033) nor a one-line bar.
 */
@Composable
fun AutomatumDockPanel(description: String, hiddenByEye: Boolean, toggleHidden: () -> Unit, what: String,
    buttons: @Composable RowScope.() -> Unit = {}, resizable: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    // STK-255, STK-262: stepping aside while a card a tap asked for blinks on the battlefield, as the eye hides it, its content kept
    val hidden = hiddenByEye || LocalBoardLocate.current?.peeking == true
    TellPanelHidden(hidden)
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(180), label = description)
    val aside = asideShown("$description aside")
    // WEB-019: hidden, a centred overlay's dimming goes with it
    val dim = LocalPromptDim.current
    if (dim != null) SideEffect { dim.shown = shown }
    Column(Modifier.fillMaxWidth()
        .then(if (hidden) Modifier else Modifier.pointerInput(Unit) {}.semantics { contentDescription = description })
        .drawBehind {
            drawRect(Color.White.copy(alpha = shown))
            drawLine(AutomatumViolet.copy(alpha = shown), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
        }) {
        // Measured after the button row, so a panel given little room (attached to the combat band) scrolls inside; STK-176: hidden
        // with the eye, the content stays as the player left it (stepping aside for a blink keeps it composed, STK-255)
        EyeHiddenContent(hiddenByEye, what, Modifier.weight(1f, fill = false)) {
            Box(Modifier.steppedAside(aside)) {
                // STK-222, STK-223: at most the shared panel size high, with its drag handle
                ResizablePanelContent(440.dp, what, Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp), resizable,
                    Arrangement.spacedBy(6.dp), content)
            }
        }
        DockButtonRow(hidden, shown, toggleHidden, what, buttons)
    }
}

/** The dock's bottom row: the eye at a fixed spot at the left, [buttons] at the right (hidden with the panel). */
@Composable
private fun DockButtonRow(hidden: Boolean, shown: Float, toggleHidden: () -> Unit, what: String, buttons: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = Color.White, border = BorderStroke(2.dp, AutomatumViolet.copy(alpha = 1f - shown)),
            shadowElevation = if (hidden) 6.dp else 0.dp) {
            HoldTip(if (hidden) "Show the $what" else "Hide the $what") { EyeButton(hidden = hidden, toggleHidden, what) }
        }
        Spacer(Modifier.weight(1f))
        AnimatedVisibility(!hidden, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
        }
    }
}

/** A slim Automatum bar docked above the hand ([AboveHand]): one line of [content] (a prompt, then its buttons), in the
 * dock's look. A choice's bar ([eye], the target bars) has the eye at its left (STK-044, owner playtest 2026-11-04 #4:
 * every choice can be hidden to look at the board, and shown again); hidden, only the eye stays, at the same spot. [of]: the choice
 * it is for: the next choice's bar opens shown (STK-176). Its go-on is put on the main button beside the bar, not in [content], so it
 * stays there while the bar is hidden (TRN-114). */
@Composable
fun AutomatumDockBar(description: String, eye: Boolean = false, of: Any? = null, content: @Composable RowScope.() -> Unit) {
    // STK-262: stepping aside too while a card a tap on it asked for blinks on the battlefield, its content kept (a pick bar's Done on
    // the main button with it)
    val peeking = LocalBoardLocate.current?.peeking == true
    val aside = asideShown("$description aside")
    // WEB-019, WEB-081: hidden on the desktop table, its strip's go-on in the corner goes with it
    val dim = LocalPromptDim.current
    if (!eye) {
        TellPanelHidden(peeking)
        if (dim != null) SideEffect { dim.shown = 1f }
        Row(Modifier.steppedAside(aside).fillMaxWidth().heightIn(min = 52.dp).pointerInput(Unit) {}.semantics { contentDescription = description }
            .drawBehind {
                drawRect(Color.White)
                drawLine(AutomatumViolet, Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
            }.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        return
    }
    var hiddenByEye by remember(description, of) { mutableStateOf(false) }
    val hidden = hiddenByEye || peeking
    TellPanelHidden(hidden)
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(180), label = description)
    if (dim != null) SideEffect { dim.shown = shown }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .then(if (hidden) Modifier else Modifier.pointerInput(Unit) {}.semantics { contentDescription = description })
        .drawBehind {
            drawRect(Color.White.copy(alpha = shown))
            drawLine(AutomatumViolet.copy(alpha = shown), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
        }.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // STK-176 (owner-reported 2026-11-26: the eye moved): at the bar's bottom left, in a row of the panels' bottom row's height,
        // so it sits where every panel's eye does however tall the bar's words and card make it, and stays there hidden
        Box(Modifier.align(Alignment.Bottom).height(52.dp), contentAlignment = Alignment.Center) {
            Surface(shape = CircleShape, color = Color.White, border = BorderStroke(2.dp, AutomatumViolet.copy(alpha = 1f - shown)),
                shadowElevation = if (hidden) 6.dp else 0.dp) {
                HoldTip(if (hidden) "Show the bar" else "Hide the bar") { EyeButton(hidden = hidden, { hiddenByEye = !hiddenByEye }, "bar") }
            }
        }
        EyeHiddenContent(hiddenByEye, "bar", Modifier.weight(1f), expand = false, of = of) {
            Row(Modifier.steppedAside(aside).fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** What a panel's content holds of the player's work so far ([KeptInput]), named in the log when its eye hides and shows it. */
class PanelKept {
    private val inputs = LinkedHashMap<Any, String>()
    fun put(key: Any, said: String) { inputs[key] = said }
    fun remove(key: Any) { inputs.remove(key) }
    fun said(): String = if (inputs.isEmpty()) "nothing entered in it" else inputs.values.joinToString("; ")
}

/** The [PanelKept] of the panel composing this, null outside one. */
val LocalPanelKept = compositionLocalOf<PanelKept?> { null }

/** Tells the panel's log what this input of its content holds now ([what] [value]: "trigger order [2, 0, 1]", "X 3"). */
@Composable
fun KeptInput(what: String, value: Any?) {
    val kept = LocalPanelKept.current ?: return
    val key = remember { Any() }
    val said = "$what $value"
    SideEffect { kept.put(key, said) }
    DisposableEffect(kept, key) { onDispose { kept.remove(key) } }
}

/**
 * STK-176: an Automatum panel's [content], which its eye hides and shows again: hiding only takes it out of view (it fades and,
 * with [expand], folds down towards the eye's row). What the player has done in it is kept by its saveable state
 * ([rememberSaveable], keyed by its decision): a trigger order being arranged, an X set, a division made, the cards picked come
 * back exactly as they were; it starts afresh only when its decision changes or is answered. Each hide and show is logged with
 * what the content kept; one shown because its choice changed ([of]) as that.
 */
@Composable
fun EyeHiddenContent(hidden: Boolean, what: String, modifier: Modifier = Modifier, expand: Boolean = true, of: Any? = null, content: @Composable () -> Unit) {
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val kept = remember { PanelKept() }
    val last = remember { booleanArrayOf(hidden) }
    val about = remember { arrayOf(of) }
    androidx.compose.runtime.LaunchedEffect(hidden, of) {
        val another = about[0] != of
        about[0] = of
        if (last[0] == hidden) return@LaunchedEffect
        last[0] = hidden
        // Hidden, it is still composed while it folds away; shown, composed again from its saved state: what it holds is here
        AppLog.debug("panels", when {
            hidden -> "The $what hidden with its eye, its content kept: ${kept.said()}"
            another -> "The $what, hidden with its eye, opens shown for the next choice"
            else -> "The $what shown again with its eye, restored: ${kept.said()}"
        })
    }
    AnimatedVisibility(!hidden, modifier,
        enter = if (expand) fadeIn(tween(180)) + expandVertically(tween(180), expandFrom = Alignment.Bottom) else fadeIn(tween(180)),
        exit = if (expand) fadeOut(tween(180)) + shrinkVertically(tween(180), shrinkTowards = Alignment.Bottom) else fadeOut(tween(180))) {
        saved.SaveableStateProvider(what) {
            CompositionLocalProvider(LocalPanelKept provides kept, content = content)
        }
    }
}

/** UI review round 2 N3: where an open choice in a dock panel puts its own buttons (OK, Yes / No, Keep): the panel's
 * bottom row beside the eye, as in the cast and respond panels ([DockButtons]). */
class DockSlot {
    var buttons by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)
}

/** The dock panel the composed choice sits in, null outside one. */
val LocalDockSlot = compositionLocalOf<DockSlot?> { null }

/** A choice's own buttons: in its dock panel's bottom row ([LocalDockSlot]); elsewhere (the cast panel) right-aligned
 * under the choice. The main button last. */
@Composable
fun DockButtons(content: @Composable RowScope.() -> Unit) {
    val slot = LocalDockSlot.current
    if (slot == null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically, content = content)
        return
    }
    SideEffect { slot.buttons = content }
    DisposableEffect(slot) { onDispose { slot.buttons = null } }
}

/** A target bar's title ("Choose any target") over the sentence it asks about ([line], STK-047), in the bar's room; [count]: how
 * many are picked of how many (owner playtest 2026-11-09), beside the title. STK-178 (owner 2026-11-21, E12): [source] names
 * what the choice comes from, between the title and the sentence. The title is cut after two lines, unless it is a question naming
 * another player ([whole], STK-260: "… they (Bob) control." is shown whole however long). */
@Composable
fun RowScope.TargetBarTitle(title: String, line: String?, count: String? = null, pieces: List<PickPiece>? = null, source: String? = null,
    asked: AskedSpan? = null, whole: Boolean = false) {
    Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardText(title, Modifier.weight(1f, fill = false).semantics { heading() }, style = androidx.compose.ui.text.TextStyle(fontSize = 13.sp,
                fontWeight = FontWeight.Medium), maxLines = if (whole) Int.MAX_VALUE else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (count != null) Text(count, Modifier.semantics { contentDescription = "Picked: $count" }, fontSize = 12.sp,
                fontWeight = FontWeight.Medium, color = AutomatumViolet, maxLines = 1)
        }
        if (source != null) ChoiceSourceName(source, small = true)
        // STK-047 (owner 2026-11-11, which pick is which): the whole text, the phrase picked now shining, earlier picks named
        if (!pieces.isNullOrEmpty()) TargetBarLine(pieces.joinToString("") { it.text }, pieces)
        // STK-230, STK-142 (owner 2026-11-25): the part [asked] about (a payment's "you may pay") shines as the phrase picked now does
        else if (line != null && asked != null && asked.end <= line.length) TargetBarLine(line, listOf(PickPiece(line.substring(0, asked.start)),
            PickPiece(asked.of(line), now = true), PickPiece(line.substring(asked.end))).filter { it.text.isNotEmpty() })
        else if (line != null) TargetBarLine(line, null)
    }
}

/**
 * STK-047 (owner 2026-11-11, which pick is which): a piece of a target bar's text: its words, the account id of a chosen
 * name's [controller] (which colours it, as on the Stack, STK-057), or the phrase being picked [now].
 */
data class PickPiece(val text: String, val controller: String? = null, val now: Boolean = false)

/** The violet the phrase picked now shines in, softly and slowly (owner 2026-11-11: gentle, calm, readable). */
private val PickNowViolet = Color(0xff5b3fb0)

/** STK-047, STK-142 (owner, 2026-12-29, problem report 883YZA: "never cut the text"): the whole sentence, never cut; it takes no taps.
 * Only a text taller than half the table (none of the supported cards' at 360 dp) scrolls there (STK-144). [pieces]: the text as picks name it, the phrase
 * picked now in violet on a softly pulsing light violet, chosen names in their controllers' colours. */
@Composable
private fun TargetBarLine(line: String, pieces: List<PickPiece>?) {
    val scroll = rememberScrollState()
    val viewer = LocalChoiceFrame.current.viewer
    val now = pieces?.firstOrNull { it.now }?.text
    val glow = pickNowGlow(now != null)
    val limit = screenHeightDp()
    // What the bar's text takes, for a report of it: logged once per text and phrase
    var lines by remember(line) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(line, now, lines) {
        val (count, height) = lines ?: return@LaunchedEffect
        AppLog.info("decision", "Bar text whole: $count lines, $height px of a table $limit dp high (it scrolls past half), ${line.length} characters, " +
            "phrase now ${now?.let { "\"${it.take(60)}\"" } ?: "none"}")
    }
    val measured = { it: androidx.compose.ui.text.TextLayoutResult -> lines = it.lineCount to it.size.height }
    Box(Modifier.heightIn(max = limit.dp / 2).verticalScroll(scroll)) {
        val style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 13.sp)
        val textModifier = Modifier.semantics { contentDescription = "Question: $line" }
        if (pieces == null) CardText(line, textModifier, color = Color(0xff4b5a5f), style = style, onTextLayout = measured)
        else CardTextStyled(pieces.map { piece ->
            piece.text to when {
                piece.now -> pickNowStyle(glow)
                piece.controller != null -> androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Medium,
                    color = if (piece.controller == viewer) OwnTableColor else OpponentTableColor)
                else -> null
            }
        }, textModifier, color = Color(0xff4b5a5f), style = style, onTextLayout = measured)
        if (now != null) Box(Modifier.size(0.dp).semantics { contentDescription = "Choosing now: $now" })
    }
}

/** STK-142: how strongly the phrase picked now glows, softly pulsing while [on]; 0 when not. */
@Composable
private fun pickNowGlow(on: Boolean): Float = if (!on) 0f else androidx.compose.animation.core.rememberInfiniteTransition(label = "pick now")
    .animateFloat(.12f, .30f, androidx.compose.animation.core.infiniteRepeatable(tween(1400), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "pick now glow").value

/** STK-142: the phrase picked now, violet on a light violet [glow]. */
private fun pickNowStyle(glow: Float) = androidx.compose.ui.text.SpanStyle(color = PickNowViolet, fontWeight = FontWeight.SemiBold,
    background = AutomatumViolet.copy(alpha = glow))

/**
 * STK-230, STK-142 (owner 2026-11-25): a spell's or ability's whole [text] under a panel's title, small and grey, with the part
 * the panel is about ([asked]: the clause its question asks, the reveal it shows) drawn as the target bar draws the phrase
 * picked now: violet on a softly pulsing light violet. Its semantics say the text (with [label] before it) and, apart, the part
 * highlighted ("Highlighted: …").
 */
@Composable
fun AskedText(text: String, asked: AskedSpan?, label: String, modifier: Modifier = Modifier) {
    val style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 14.sp)
    val textModifier = modifier.semantics { contentDescription = "$label: $text" }
    if (asked == null || asked.end > text.length) {
        CardText(text, textModifier, color = Color(0xff4b5a5f), style = style)
        return
    }
    val glow = pickNowGlow(true)
    Box {
        CardTextStyled(listOf(text.substring(0, asked.start) to null, asked.of(text) to pickNowStyle(glow), text.substring(asked.end) to null)
            .filter { it.first.isNotEmpty() }, textModifier, color = Color(0xff4b5a5f), style = style)
        Box(Modifier.size(0.dp).semantics { contentDescription = "Highlighted: ${asked.of(text)}" })
    }
}

/** The test tag of a choice's source card ([ChoiceSource]). */
const val CHOICE_SOURCE_TAG = "choice-source"

/** The test tag of a choice's source named in words beside its card ([ChoiceSourceName], STK-178). */
const val CHOICE_SOURCE_NAME_TAG = "choice-source-name"

/**
 * STK-178 (owner 2026-11-21, E12): what a choice comes from in words, beside its source card: the source's [name] ("Ember
 * Kindler's ability", "Copy of Spark Seer's triggered ability", a spell's or permanent's name) and an ability's whole [text].
 */
data class ChoiceSourceWords(val name: String, val text: String?) {
    companion object {
        /** The words of [source] as its card or token at the panel's right shows it; [copy]: the choice is asked for a copy of it
         * before the copy is put on the Stack (CR 707.10c), so it is named as the copy. None for no source or one the viewer
         * may not see. */
        fun of(source: ChoiceCardData?, copy: Boolean = false): ChoiceSourceWords? {
            if (source == null || !source.shown) return null
            val ability = source.ability?.let { if (copy && !it.copy) it.copy(copy = true) else it }
            if (ability != null) return ChoiceSourceWords(ability.name, ability.text.trim().ifEmpty { null })
            return ChoiceSourceWords(if (copy) "Copy of ${source.name}" else source.name, null)
        }
    }
}

/** STK-178 (E12): the name of what a choice comes from, under the panel's or bar's title ([small] in a slim bar). */
@Composable
fun ChoiceSourceName(name: String, small: Boolean = false) {
    Text(name, Modifier.testTag(CHOICE_SOURCE_NAME_TAG), color = MenuInk, fontSize = if (small) 11.sp else 12.sp,
        lineHeight = if (small) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/**
 * STK-044 (owner 2026-11-05): where the choice comes from, at the right of every Automatum panel and target bar: its card,
 * small (an ability as its Stack ability token, STK-046); holding it inspects it (TBL-104) through [inspector]; a tap flashes it on the
 * battlefield while it is there (STK-262).
 */
@Composable
fun ChoiceSource(card: ChoiceCardData, inspector: ChoiceInspector, modifier: Modifier = Modifier) {
    val locate = LocalBoardLocate.current
    ChoiceCardFace(card, modifier.testTag(CHOICE_SOURCE_TAG)
        .choiceCardGestures(card.key, tap = { locate.flashOnBattlefield(card.cardId, "the source of a panel") },
            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
}

/**
 * The head of an Automatum panel (STK-044): its [title], saying only what the choice is ("Scry 2", "Choose a target · 2"),
 * the lines [below] it, then at the right [trailing] (a count) and the choice's [source] ([ChoiceSource]), when it has one.
 */
@Composable
fun ChoiceHead(title: String, source: ChoiceCardData?, inspector: ChoiceInspector,
    trailing: @Composable RowScope.() -> Unit = {}, titleLines: Int = Int.MAX_VALUE, below: @Composable ColumnScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A cost in the title ("Pay {2}{G}") shows its symbols (STK-030)
            CardText(title, Modifier.semantics { heading() }, style = androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                maxLines = titleLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            below()
        }
        trailing()
        if (source != null) ChoiceSource(source, inspector)
    }
}

