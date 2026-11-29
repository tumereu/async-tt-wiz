package org.asyncttwiz.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import org.asyncttwiz.storage.ArtworkReference

/** One picture of a hold-to-inspect view (TBL-104): a card's face, a covered card, or a Stack ability's tile. */
sealed interface InspectTile {
    val key: String

    /** One physical picture of a card: [reference] (null: the placeholder card), turned [degrees] clockwise; game cards
     * carry their [owner]'s frame, and the holder's own face-down card is dimmed with "Face down" (TBL-109). [name] is
     * the name its printing shows; a printing that gives the card another name carries the card's [oracleName] too
     * (TBL-138), labelled on the picture. */
    data class Face(override val key: String, val reference: ArtworkReference?, val name: String, val degrees: Int = 0,
        val owner: Color? = null, val token: Boolean = false, val projection: Boolean = false,
        val faceDown: Boolean = false, val oracleName: String? = null) : InspectTile

    /** A card the viewer may not see, or whose card data is missing: a card-shaped tile with [text]. */
    data class Covered(override val key: String, val text: String) : InspectTile

    /** STK-050: a triggered or activated ability on the Stack: a dark rounded panel with the source's [art] and under it
     * the source's name, the ability's text and [details] (its chosen modes and targets), outlined in its controller's
     * colour ([own]). [text]: its text with its targets named in place, each in its controller's colour (owner
     * 2026-11-07), shown instead of the ability's printed text. */
    data class Ability(override val key: String, val ability: StackAbilityShown, val details: List<String>,
        val own: Boolean, val art: ArtworkReference? = null, val text: List<Pair<String, Color?>>? = null) : InspectTile

    /** TRN-053 (owner gallery review 2026-11-06): an emblem: a dark rounded panel as an ability's, with the emblem's [art]
     * (an emblem icon without one), "Emblem" and its rules [text], outlined in its owner's colour ([own]). */
    data class Emblem(override val key: String, val text: String, val art: ArtworkReference?, val own: Boolean) : InspectTile

    /** TRN-133 (owner 2026-11-21, E7): a player's state (TRN-072): a dark rounded panel as an emblem's, with the state's [glyph]
     * large in its picture band, its [name], the [words] that say more where its chip's do ("Speed 2", "Ring 2/4") and its
     * [explanation] (TBL-132), outlined in its player's colour ([own]). */
    data class State(override val key: String, val glyph: org.asyncttwiz.automatum.StateGlyph, val name: String, val words: String?,
        val explanation: String?, val own: Boolean) : InspectTile
}

/**
 * The physical pictures of [card] (TBL-106), the face it shows ([shown]) first: one per side of a double-faced card
 * (transform, modal, meld, battle, double-faced token), one for a card whose parts share one printed image (split,
 * adventure, flip, aftermath, Room). A flip card on its flipped half ([flipped]) is turned upside down.
 */
fun inspectFaces(card: InspectedCard, shown: Int = 0, flipped: Boolean = false, key: String = "",
    owner: Color? = null, token: Boolean = false, projection: Boolean = false, faceDown: Boolean = false): List<InspectTile.Face> {
    val physical = podPreviewFaces(card.definition)
    val start = shown.takeIf { it in physical } ?: physical.firstOrNull() ?: return emptyList()
    return (listOf(start) + (physical - start)).map { index ->
        val orientation = card.orientation(index)
        val degrees = if (physical.size == 1 && flipped && orientation.alternate != null) orientation.alternate else orientation.degrees
        // TBL-138: a printing under another name shows that name, with the Oracle name beside it
        val name = if (physical.size == 1) card.definition.shownName else card.definition.faces[index].shownName
        val oracle = if (physical.size == 1) card.definition.name else card.definition.faces[index].name
        InspectTile.Face("$key/$index", card.artwork[index], name, degrees, owner, token, projection, faceDown,
            oracle.takeIf { it != name })
    }
}

/** Every hold-to-inspect view (TBL-104, SYS-049): shown while a finger holds a card, closed by its release. It covers
 * the whole window wherever it is opened from (a card on the table, in a panel or in a list). */
@Composable
fun InspectPopup(tiles: List<InspectTile>, scroll: ScrollState) = InspectPopup(listOf(InspectGroup("card", tiles)), scroll)

/** [InspectPopup] of several cards ([groups]), each with what changed on it; [swipe]: its pinned mode, when it has one;
 * [linked]: what holding a linked card inspects (TBL-241). */
@Composable
fun InspectPopup(groups: List<InspectGroup>, scroll: ScrollState, swipe: InspectSwipe? = null, linked: ChoiceInspector? = null) {
    Popup(WindowOrigin, properties = PopupProperties(focusable = false)) { InspectContent(groups, scroll, swipe, linked) }
}

/** Places a popup at the window's top left corner, whatever its anchor. */
private object WindowOrigin : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset = IntOffset.Zero
}

/**
 * A line of Inspect under (in landscape: beside) an inspected card (TBL-104, owner 2026-11-06): one thing changed on or
 * added to it ("+1/+1 counter ×2", "+3/+3 until end of turn", "Attached to Ember Cub", "Target: Bob"); [source] names
 * what an effect comes from, shown only on request in pinned mode.
 */
data class InspectChange(val text: String, val source: String? = null)

/** One card in Inspect: its pictures ([tiles]: a card's faces, or an ability's tile) kept together, then its [changes], the
 * cards linked to it ([links], TBL-241) and its rules [reminders] (TBL-209). */
data class InspectGroup(val key: String, val tiles: List<InspectTile>, val changes: List<InspectChange> = emptyList(),
    val reminders: List<arcanum.api.RulesGlossary.Entry> = emptyList(), val links: List<InspectLink> = emptyList())

/** TBL-241, TBL-242: one section of the cards linked to an inspected card: its [title] ("Exiled with it", "Exiled by Banisher
 * Cub until it leaves the battlefield") and the [cards], drawn as small cards (a card the viewer may not see a card back). */
data class InspectLink(val title: String, val cards: List<ChoiceCardData>)

@Composable
fun InspectContent(tiles: List<InspectTile>, scroll: ScrollState) = InspectContent(listOf(InspectGroup("card", tiles)), scroll)

/**
 * Inspect (TBL-104): the cards' pictures over the dimmed screen, each the size of a card filling the screen, in portrait
 * one under another with each card's changes under it, in landscape side by side with them beside it; a thin line
 * separates cards (a card's faces stay together). [scroll] follows the holding finger. With [swipe] (pinned mode) a drag
 * to the left shrinks the cards and slides the changes next to them, and a close button comes in at the top right. [linked]:
 * what holding one of the cards linked to them inspects (TBL-241).
 */
@Composable
fun InspectContent(groups: List<InspectGroup>, scroll: ScrollState, swipe: InspectSwipe? = null, linked: ChoiceInspector? = null) =
    CompositionLocalProvider(LocalLinkedInspector provides linked) { InspectLayout(groups, scroll, swipe) }

/** What holding a linked card in Inspect inspects (TBL-241); null where nothing does. */
private val LocalLinkedInspector = androidx.compose.runtime.staticCompositionLocalOf<ChoiceInspector?> { null }

@Composable
private fun InspectLayout(groups: List<InspectGroup>, scroll: ScrollState, swipe: InspectSwipe?) {
    val pinned = swipe?.pinned == true
    val progress by animateFloatAsState(swipe?.let { if (it.pinned) 1f else it.progress } ?: 0f,
        if (pinned) tween(200) else snap(), label = "inspect pin")
    val desktop = LocalAppLayout.current == AppLayout.Desktop
    // TBL-210: where nothing can tap a rules reminder (no pinned mode, the desktop layout) each shows its explanation
    val explained = swipe == null || desktop
    // WEB-024: on the desktop layout a click on a pinned Inspect closes it (a click outside the card)
    val clickCloses = swipe != null && pinned && desktop
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f + .2f * progress)).testTag("card-inspection")
        .then(if (clickCloses) Modifier.pointerInput(swipe) {
            detectTapGestures { AppLog.info("table", "Pinned Inspect closed by a click"); swipe?.close() }
        } else Modifier)
        .then(if (desktop) Modifier.inspectWheel(scroll, groups.size) else Modifier)
        .semantics { paneTitle = "Card inspection" }, contentAlignment = Alignment.Center) {
        val landscape = maxWidth > maxHeight
        val room = DpSize(maxWidth - 16.dp, maxHeight - 16.dp)
        // TBL-131: pinned, the cards end a little from the left edge
        val content = Modifier.padding(start = 8.dp * progress).semantics { contentDescription = "Card inspection content" }
        // Pinned, the close button keeps its own room at the top
        val buttonRoom = CLOSE_BUTTON_ROOM * progress
        // TBL-131: the cards slide to the left edge as the swipe goes on, their changes right of them
        val toStart = androidx.compose.ui.BiasAlignment(-progress, 0f)
        // WEB-024 (owner playtest 2026-11-15: "should be top down and scrollable"): on the desktop layout several cards lie one
        // under another, each with its changes beside it, a little smaller than the window so the next shows, and the mouse
        // wheel scrolls them, with Alt or Shift held too
        if (desktop) Column(content.align(toStart).padding(top = buttonRoom).heightIn(max = room.height - buttonRoom)
            .verticalScroll(scroll).testTag(INSPECT_LIST_TAG),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = androidx.compose.ui.BiasAlignment.Horizontal(-progress)) {
            val cardsRoom = DpSize(room.width, (room.height - buttonRoom) * if (groups.size > 1) DESKTOP_LIST_SHARE else 1f)
            groups.forEachIndexed { index, group ->
                key(group.key) {
                    if (index > 0) GroupSeparator(Modifier.padding(vertical = 4.dp).height(1.dp).width(room.width * .8f))
                    val changesWidth = if (progress > 0f) pinnedChangesWidth(listOf(group), cardsRoom, room.width) else SIDE_CHANGES_WIDTH
                    LandscapeGroup(group, cardsRoom, changesWidth, pinned, progress, explained)
                }
            }
        } else if (landscape) Row(content.align(toStart).padding(top = buttonRoom).widthIn(max = room.width).horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val cardsRoom = DpSize(room.width, room.height - buttonRoom)
            // TBL-131 (owner playtest 2026-11-07): from the swipe's start the changes have their pinned width, so their
            // blocks keep the layout they end with instead of wrapping again when it is pinned
            val changesWidth = if (progress > 0f) pinnedChangesWidth(groups, DpSize(room.width, room.height - CLOSE_BUTTON_ROOM), room.width)
                else SIDE_CHANGES_WIDTH
            groups.forEachIndexed { index, group ->
                key(group.key) {
                    if (index > 0) GroupSeparator(Modifier.padding(horizontal = 4.dp).width(1.dp).height(cardsRoom.height * .7f))
                    LandscapeGroup(group, cardsRoom, changesWidth, pinned, progress, explained)
                }
            }
        } else Column(content.align(toStart).heightIn(max = room.height).verticalScroll(scroll).padding(top = buttonRoom),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = androidx.compose.ui.BiasAlignment.Horizontal(-progress)) {
            groups.forEachIndexed { index, group ->
                key(group.key) {
                    // TBL-131 (owner playtest 2026-11-07): pinned and on the way there the line spans the whole width
                    if (index > 0) GroupSeparator(Modifier.padding(vertical = 4.dp).height(1.dp)
                        .width(if (progress > 0f) room.width else room.width * .8f))
                    PortraitGroup(group, room, progress, pinned, explained)
                }
            }
        }
        // TBL-131 (owner playtest 2026-11-07): where it can be pinned, faint ‹‹ ›› marks at the side edges hint at the
        // sideways drag; they fade out as it goes
        if (swipe != null && !pinned) {
            val hint = Modifier.graphicsLayer { alpha = 1f - progress }.testTag(INSPECT_PIN_HINT_TAG)
            PinHint("‹‹", hint.align(Alignment.CenterStart).padding(start = 6.dp))
            PinHint("››", hint.align(Alignment.CenterEnd).padding(end = 6.dp))
        }
        if (swipe != null && progress > 0f && !swipe.keyHeld) InspectCloseButton(swipe::close, Modifier.align(Alignment.TopEnd).padding(12.dp)
            .graphicsLayer { alpha = progress; scaleX = .6f + .4f * progress; scaleY = .6f + .4f * progress })
    }
}

/** The test tag of the desktop layout's Inspect list (WEB-024). */
const val INSPECT_LIST_TAG = "inspect-list"

/** WEB-024: on the desktop layout several cards in Inspect are this share of the window's height, so the next one shows. */
private const val DESKTOP_LIST_SHARE = .8f

/** WEB-024: how far (dp) one wheel step scrolls the desktop layout's Inspect. */
private const val INSPECT_WHEEL_STEP = 60f

/**
 * WEB-024 (owner playtest 2026-11-15: "scrollable, preferably even whilst held"): the mouse wheel scrolls the desktop layout's
 * Inspect up and down ([scroll]), whatever modifier is held (Shift's turn of the wheel, sideways in the browser, counts as up
 * and down); the page keeps the browser's own Alt+wheel (history) and Shift+wheel off the table (jsGuardTablePage). Logged
 * once per Inspect of [cards] cards.
 */
private fun Modifier.inspectWheel(scroll: ScrollState, cards: Int): Modifier = pointerInput(scroll) {
    var logged = false
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (event.type != androidx.compose.ui.input.pointer.PointerEventType.Scroll) continue
            val delta = event.changes.firstOrNull()?.scrollDelta ?: continue
            val steps = (if (delta.y != 0f) delta.y else delta.x).coerceIn(-4f, 4f)
            val moved = scroll.dispatchRawDelta(steps * INSPECT_WHEEL_STEP.dp.toPx())
            if (!logged) {
                logged = true
                AppLog.info("table", "Inspect of $cards cards scrolled by the wheel (${if (moved == 0f) "at its end" else "moved"}, " +
                    "${scroll.value}/${scroll.maxValue} px)")
            }
            event.changes.forEach { it.consume() }
        }
    }
}

/** The test tag of pinned Inspect's side hints (TBL-131). */
const val INSPECT_PIN_HINT_TAG = "inspect-pin-hint"

/** One of the faint marks at the side edges of an Inspect that can be pinned (TBL-131). */
@Composable
private fun PinHint(text: String, modifier: Modifier) {
    Text(text, modifier, color = Color.White.copy(alpha = .4f), fontSize = 22.sp)
}

/** The room pinned Inspect keeps above the cards for its close button. */
private val CLOSE_BUTTON_ROOM = 60.dp

/** The test tag of a change's block in pinned Inspect (TBL-131). */
const val INSPECT_CHANGE_BLOCK_TAG = "inspect-change-block"

/** The test tag of the line between two cards in Inspect. */
const val INSPECT_SEPARATOR_TAG = "inspect-separator"

/** The thin line between two cards in Inspect (owner 2026-11-06). */
@Composable
private fun GroupSeparator(modifier: Modifier) {
    Box(modifier.background(Color.White.copy(alpha = .55f)).testTag(INSPECT_SEPARATOR_TAG))
}

/** In pinned mode the cards take this share of the width, their changes the rest (owner 2026-11-06). */
private const val PINNED_CARD_SHARE = .56f

/** In landscape a card's changes sit beside it, this wide. */
private val SIDE_CHANGES_WIDTH = 220.dp
/** Pinned landscape Inspect narrows the changes down to this, wrapping their lines, to keep them on the screen. */
private val MIN_SIDE_CHANGES_WIDTH = 120.dp

/**
 * Pinned landscape Inspect: how wide each card's changes may be so that the row of [groups] fits [width] (TBL-131: the
 * lines wrap rather than run off the screen); never wider than [SIDE_CHANGES_WIDTH] or narrower than
 * [MIN_SIDE_CHANGES_WIDTH] (then the row scrolls).
 */
fun pinnedChangesWidth(groups: List<InspectGroup>, room: DpSize, width: Dp): Dp {
    val panels = groups.count { it.side }
    if (panels == 0) return SIDE_CHANGES_WIDTH
    val gap = 8.dp
    // The pictures and the gaps between everything in the row (a separator is 1 dp with 4 dp on each side)
    val fixed = groups.fold(0.dp) { total, group -> total + group.tiles.fold(0.dp) { sum, tile -> sum + inspectTileSize(tile, room).width } +
        gap * (group.tiles.size - 1 + if (group.side) 1 else 0) } + (gap * 2 + 9.dp) * (groups.size - 1)
    return ((width - fixed) / panels).coerceIn(MIN_SIDE_CHANGES_WIDTH, SIDE_CHANGES_WIDTH)
}

/** Whether a card in landscape Inspect has something beside its pictures: changes, linked cards (TBL-241) or rules reminders
 * (TBL-209). */
private val InspectGroup.side: Boolean get() = changes.isNotEmpty() || reminders.isNotEmpty() || links.isNotEmpty()

/**
 * A card in portrait Inspect: its pictures, then its changes and its rules reminders (TBL-209) under them. At [progress] of the pinned swipe the pictures
 * shrink towards [PINNED_CARD_SHARE] of the width while the changes fold away under them and slide in beside them.
 */
@Composable
private fun PortraitGroup(group: InspectGroup, room: DpSize, progress: Float, pinned: Boolean, explained: Boolean) {
    val gap = 12.dp
    val pinnedCards = room.width * PINNED_CARD_SHARE
    val beside = room.width - pinnedCards - gap
    val cardsRoom = DpSize(room.width - (room.width - pinnedCards) * progress, room.height)
    val width = group.tiles.maxOfOrNull { inspectTileSize(it, cardsRoom).width } ?: cardsRoom.width
    Row(verticalAlignment = Alignment.Top) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // TBL-131: shrinking draws the picture already loaded at its full size scaled down, so it never loads again
            group.tiles.forEach { tile ->
                key(tile.key) {
                    val full = inspectTileSize(tile, room)
                    InspectTileView(tile, room, modifier = Modifier.scaledTo(inspectTileSize(tile, cardsRoom).width / full.width))
                }
            }
            if (group.changes.isNotEmpty() && progress < .5f) {
                val left = 1f - progress * 2f
                ChangesPanel(group.changes, false, Modifier.width(width).folded(left).graphicsLayer { alpha = left })
            }
            // TBL-241: the linked cards and TBL-209: the rules reminders stay under the card, pinned too, where taps and holds reach
            // them (TBL-210)
            LinksPanel(group.links, Modifier.width(width))
            RulesReminders(group.reminders, explained, pinned, Modifier.width(width))
        }
        // TBL-131: beside the card, each change its own block; an unchanged card says "No changes", faded
        if (progress > 0f) Box(Modifier.width((beside + gap) * progress).clipToBounds()) {
            val sliding = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = gap).width(beside)
                .graphicsLayer { alpha = progress; translationX = (1f - progress) * 32.dp.toPx() }
            if (group.changes.isNotEmpty()) ChangeBlocks(group.changes, pinned, sliding)
            else NoChanges(sliding.height(width * 1.4f))
        }
    }
}

/** Lays this out drawn at [scale] of its own size, from its top left: what it shows is measured (and loaded) once. */
private fun Modifier.scaledTo(scale: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val s = scale.coerceIn(.05f, 1f)
    layout((placeable.width * s).roundToInt(), (placeable.height * s).roundToInt()) {
        placeable.placeWithLayer(0, 0) { scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    }
}

/** TBL-131: pinned Inspect's changes, each its own dark rounded block, a little smaller than the panel's lines;
 * [interactive]: tapping or holding one with a source shows where it comes from. */
@Composable
private fun ChangeBlocks(changes: List<InspectChange>, interactive: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.semantics { contentDescription = "Card changes" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        changes.forEach { change ->
            Box(Modifier.testTag(INSPECT_CHANGE_BLOCK_TAG).clip(RoundedCornerShape(10.dp)).background(InspectChangesColor)
                .padding(horizontal = 12.dp, vertical = 7.dp)) {
                // TBL-131 (owner playtest 2026-11-07): laid out as pinned from the swipe's start; taps work once pinned
                ChangeLine(change, interactive, 13.sp, 17.sp, pinnedLayout = true)
            }
        }
    }
}

/** TBL-131: an unchanged card's pinned Inspect: a faded "No changes" in the middle of the room beside it. */
@Composable
private fun NoChanges(modifier: Modifier) {
    Box(modifier.semantics { contentDescription = "No changes" }, contentAlignment = Alignment.Center) {
        Text("No changes", color = Color.White.copy(alpha = .45f), fontSize = 14.sp)
    }
}

/** A card in landscape Inspect: its pictures side by side, its changes and its rules reminders (TBL-209) beside them,
 * [changesWidth] wide. */
@Composable
private fun LandscapeGroup(group: InspectGroup, room: DpSize, changesWidth: Dp, pinned: Boolean, progress: Float, explained: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        group.tiles.forEach { tile -> key(tile.key) { InspectTileView(tile, room, fit = true) } }
        // TBL-131: pinned (and on the way there), each change its own block; an unchanged card says "No changes", faded
        when {
            group.changes.isNotEmpty() -> Column(Modifier.align(Alignment.Top).width(changesWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (progress > 0f) ChangeBlocks(group.changes, pinned, Modifier.fillMaxWidth())
                else ChangesPanel(group.changes, false, Modifier.fillMaxWidth())
                LinksPanel(group.links, Modifier.fillMaxWidth())
                RulesReminders(group.reminders, explained, pinned)
            }
            // TBL-209, TBL-241: an unchanged card's linked cards and reminders in the middle of the room beside it, under "No changes"
            // when pinned
            group.reminders.isNotEmpty() || group.links.isNotEmpty() -> Column(Modifier.width(changesWidth).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                if (progress > 0f) NoChanges(Modifier.fillMaxWidth().graphicsLayer { alpha = progress })
                LinksPanel(group.links, Modifier.fillMaxWidth())
                RulesReminders(group.reminders, explained, pinned)
            }
            progress > 0f -> NoChanges(Modifier.width(changesWidth).fillMaxHeight().graphicsLayer { alpha = progress })
        }
    }
}

/** The test tag of a linked card's section in Inspect (TBL-241). */
const val INSPECT_LINK_TAG = "inspect-link"

/**
 * TBL-241, TBL-242: the cards linked to an inspected card, one dark rounded panel per section: its title, then its cards as
 * small cards ([ChoiceCardFace], a card the viewer may not see a card back); holding one inspects it on top of this Inspect
 * ([LocalLinkedInspector]) where a finger or the pointer can reach it (pinned Inspect).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinksPanel(links: List<InspectLink>, modifier: Modifier = Modifier) {
    if (links.isEmpty()) return
    val inspector = LocalLinkedInspector.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        links.forEach { link ->
            Column(Modifier.fillMaxWidth().testTag(INSPECT_LINK_TAG).semantics { contentDescription = "Linked cards: ${link.title}" }
                .clip(RoundedCornerShape(12.dp)).background(InspectChangesColor).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CardText(link.title, color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp, lineHeight = 17.sp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    link.cards.forEach { card ->
                        key(card.key) {
                            ChoiceCardFace(card, if (inspector == null) Modifier else Modifier.choiceCardGestures(card.key, tap = {},
                                hold = { holding ->
                                    if (holding) AppLog.info("inspect", "Linked card held in Inspect (${link.title}): ${card.cardId} " +
                                        if (card.shown) card.name else "covered")
                                    inspector.hold(card, holding)
                                }, moved = inspector::moved), small = true)
                        }
                    }
                }
            }
        }
    }
}

/** Lays this out [share] of its height tall (0: folded away), from its top. */
private fun Modifier.folded(share: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height * share.coerceIn(0f, 1f)).roundToInt()) { placeable.place(0, 0) }
}

/** What changed on a card, one line each, on a dark rounded panel; [interactive] (pinned): tapping or holding a line
 * with a source shows where it comes from. */
@Composable
private fun ChangesPanel(changes: List<InspectChange>, interactive: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.semantics { contentDescription = "Card changes" }.clip(RoundedCornerShape(12.dp)).background(InspectChangesColor)
        .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        changes.forEach { change -> ChangeLine(change, interactive) }
    }
}

@Composable
private fun ChangeLine(change: InspectChange, interactive: Boolean, size: androidx.compose.ui.unit.TextUnit = 15.sp,
    lineHeight: androidx.compose.ui.unit.TextUnit = 20.sp, pinnedLayout: Boolean = interactive) {
    var open by remember(change) { mutableStateOf(false) }
    var pressed by remember(change) { mutableStateOf(false) }
    // WEB-024 (owner playtest 2026-11-15): on the desktop layout, where nothing clicks a change, its source always shows
    val always = LocalAppLayout.current == AppLayout.Desktop
    val source = change.source.takeIf { pinnedLayout || always }
    // TBL-132 (owner gallery review 2026-11-06): a line naming a keyword ("Flying", "+3/+3, trample until end of turn")
    // explains it too; WEB-024 (owner 2026-11-15): on the desktop layout always, under the line with its source
    val explained = if (pinnedLayout || always) remember(change.text) { arcanum.api.RulesGlossary.named(change.text) } else emptyList()
    val tappable = source != null || explained.isNotEmpty()
    Column(if (!tappable) Modifier else Modifier.fillMaxWidth().then(if (!interactive || always) Modifier else Modifier.pointerInput(change) {
        detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }, onTap = { open = !open })
    })) {
        CardText(change.text, color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = lineHeight))
        if (always || interactive && (open || pressed)) {
            if (source != null) Text("From $source", color = InspectSourceColor, fontSize = 13.sp, lineHeight = 17.sp)
            if (explained.isNotEmpty()) Column(Modifier.padding(top = 4.dp).semantics { contentDescription = "Rule explanation" },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                explained.forEach { RuleExplanationText(it, InspectExplanationColor) }
            }
        }
    }
}

/** The ink of a rule explanation under a change line (TBL-132). */
private val InspectExplanationColor = Color(0xffe2dcf5)

/** Pinned Inspect's close button, at the top right. */
@Composable
private fun InspectCloseButton(close: () -> Unit, modifier: Modifier) {
    Surface(onClick = close, modifier = modifier.size(44.dp).semantics { contentDescription = "Close inspection" },
        shape = CircleShape, color = Color.White, contentColor = MenuInk, shadowElevation = 6.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) }
    }
}

/** The changes panel's dark fill and the colour of an effect's source in it. */
private val InspectChangesColor = Color(0xf21d1f25)
private val InspectSourceColor = Color(0xffc9b8ff)

/** A tile's size within [room]: an upright card as large as fits; a card printed sideways turned and no taller than
 * an upright inspected card (TBL-108). */
fun inspectTileSize(tile: InspectTile, room: DpSize): DpSize =
    if (tile is InspectTile.Face && tile.degrees % 180 != 0) inspectedArtworkSize(true, room.width, room.height)
    else minOf(room.width, room.height / 1.4f).let { DpSize(it, it * 1.4f) }

@Composable
internal fun InspectTileView(tile: InspectTile, room: DpSize, fit: Boolean = false, modifier: Modifier = Modifier) {
    val size = inspectTileSize(tile, room)
    when (tile) {
        is InspectTile.Face -> InspectFaceView(tile, size, modifier)
        is InspectTile.Covered -> Surface(modifier.size(size).semantics { contentDescription = tile.text },
            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
            Box(Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                Text(tile.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        is InspectTile.Ability -> AbilityTile(tile, size, fit, modifier)
        is InspectTile.Emblem -> EmblemTile(tile, size, fit, modifier)
        is InspectTile.State -> StateTile(tile, size, fit, modifier)
    }
}

/** TRN-133: a player's state in Inspect, laid out as an emblem's tile ([EmblemTile]): its glyph large in the picture band, then
 * its name, its words where they say more, and its explanation. */
@Composable
private fun StateTile(tile: InspectTile.State, size: DpSize, fit: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val artHeight = size.width / EMBLEM_ART_RATIO
    val bounded = if (fit) Modifier.heightIn(max = size.height) else Modifier
    Box(modifier.width(size.width).then(bounded).clip(shape).background(AbilityTokenColor)
        .border(2.dp, if (tile.own) OwnTableColor else OpponentTableColor, shape)
        .semantics { contentDescription = "Player state: " + listOfNotNull(tile.name, tile.words).joinToString(", ") }) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxWidth().then(bounded)) {
                Box(Modifier.fillMaxWidth().then(if (fit) Modifier.weight(1f, fill = false) else Modifier).height(artHeight)
                    .background(AbilityTokenArtColor), contentAlignment = Alignment.Center) {
                    // The chip's glyph, a third of the band high (a chip draws its icon 15 dp at scale 1)
                    StateGlyphView(tile.glyph, artHeight.value / 3 / 15f, Color.White.copy(alpha = .85f))
                }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tile.name, style = MaterialTheme.typography.labelLarge)
                    tile.words?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    tile.explanation?.let { CardText(it, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}

/** TRN-053: an emblem in Inspect, laid out as an ability's tile ([AbilityTile]): its art (or the emblem icon), then
 * "Emblem" and its whole rules text. */
@Composable
private fun EmblemTile(tile: InspectTile.Emblem, size: DpSize, fit: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val density = LocalDensity.current
    // An emblem is a line or two of text: a lower picture band than an ability's keeps several on the screen at once
    val artHeight = size.width / EMBLEM_ART_RATIO
    val bounded = if (fit) Modifier.heightIn(max = size.height) else Modifier
    Box(modifier.width(size.width).then(bounded).clip(shape).background(AbilityTokenColor)
        .border(2.dp, if (tile.own) OwnTableColor else OpponentTableColor, shape)
        .semantics { contentDescription = "Emblem: ${tile.text}" }) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxWidth().then(bounded)) {
                Box(Modifier.fillMaxWidth().then(if (fit) Modifier.weight(1f, fill = false) else Modifier).height(artHeight)
                    .background(AbilityTokenArtColor), contentAlignment = Alignment.Center) {
                    if (tile.art != null) CardArtwork(tile.art, "", with(density) { size.width.roundToPx() }.coerceIn(1, 4096),
                        with(density) { artHeight.roundToPx() }.coerceIn(1, 4096), Modifier.fillMaxSize(), crop = true,
                        placeholder = { EmblemIcon(Modifier.size(artHeight / 3), Color.White.copy(alpha = .7f)) })
                    else EmblemIcon(Modifier.size(artHeight / 3), Color.White.copy(alpha = .7f))
                }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Emblem", style = MaterialTheme.typography.labelLarge)
                    CardText(tile.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
fun InspectFaceView(tile: InspectTile.Face, size: DpSize, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val (width, height) = size
    Box(modifier.size(width, height).semantics { contentDescription = "Card image: ${tile.name}" }) {
        CardArtwork(tile.reference?.copy(size = "large"), tile.name,
            with(density) { width.roundToPx() }.coerceIn(1, 4096), with(density) { height.roundToPx() }.coerceIn(1, 4096),
            Modifier.requiredSize(width, height)
                // TBL-104 (owner 2026-11-07): Inspect shows the whole printed card with normal card corners, a token too;
                // only the table cuts a token's corners (TBL-018)
                .then(if (tile.owner != null) Modifier.cardFrame(false, tile.owner, tile.projection) else Modifier),
            placeholder = { InspectFacePlaceholder(tile.reference, tile.name) },
            previewReference = tile.reference?.copy(size = "normal"), degrees = tile.degrees)
        // Section 3.9: a card Automatum can't play yet (a token is no card of a deck)
        if (!tile.token) CardSupportMark(tile.reference?.printing, Modifier.matchParentSize())
        // The holder's own face-down card: the front stays readable but is plainly marked.
        if (tile.faceDown) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
            Text("Face down", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        }
        tile.oracleName?.let { OracleNameLabel(it, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 10.dp)) }
    }
}

/** The test tag of the Oracle name's label on an inspected picture (TBL-138). */
const val INSPECT_ORACLE_NAME_TAG = "inspect-oracle-name"

/**
 * TBL-138: on the picture of a printing that gives the card another name (in Inspect and the web quick look), a dark
 * rounded label at its bottom, over the collector line: "Oracle name: " and the card's own name, the one the rules know.
 */
@Composable
private fun OracleNameLabel(oracleName: String, modifier: Modifier) {
    Box(modifier.testTag(INSPECT_ORACLE_NAME_TAG).clip(RoundedCornerShape(8.dp)).background(InspectChangesColor)
        .padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text("Oracle name: $oracleName", color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
    }
}

/** A face whose picture isn't downloaded: the placeholder card with its name and the download state (LOB-099). */
@Composable
private fun InspectFacePlaceholder(reference: ArtworkReference?, name: String) {
    Surface(Modifier.fillMaxSize(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (reference?.printing != null || reference?.customUrl != null) InspectorArtworkPlaceholder(reference, name)
        }
    }
}

/** STK-050: an ability on the Stack as a dark rounded panel as wide as an inspected card and as tall as its content (never
 * card-shaped): the source's art crop only (no border, title or text box; owner 2026-11-06), then the kind chip with
 * "Triggered ability" (or "Activated ability"), the source's name, the ability's text and what was chosen for it, outlined
 * in the controller's colour. Taller than the screen it scrolls with the rest (TBL-127); where it can't ([fit]: side by
 * side in landscape) the art gives way first. */
@Composable
private fun AbilityTile(tile: InspectTile.Ability, size: DpSize, fit: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val density = LocalDensity.current
    val artHeight = size.width / ABILITY_ART_RATIO
    val bounded = if (fit) Modifier.heightIn(max = size.height) else Modifier
    Box(modifier.width(size.width).then(bounded).clip(shape).background(AbilityTokenColor)
        .border(2.dp, if (tile.own) OwnTableColor else OpponentTableColor, shape)
        .semantics { contentDescription = "${tile.ability.shownKind} of ${tile.ability.source}" }) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxWidth().then(bounded)) {
                Box(Modifier.fillMaxWidth().then(if (fit) Modifier.weight(1f, fill = false) else Modifier).height(artHeight)
                    .background(AbilityTokenArtColor)
                    .semantics { contentDescription = "Art of ${tile.ability.source}" }) {
                    CardArtwork(tile.art, "", with(density) { size.width.roundToPx() }.coerceIn(1, 4096),
                        with(density) { artHeight.roundToPx() }.coerceIn(1, 4096), Modifier.fillMaxSize(), crop = true,
                        placeholder = {})
                }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AbilityKindChip(tile.ability, 24.dp)
                        // D7: a copy reads as one, with the copy marker
                        if (tile.ability.copy) CopyMarker(24.dp)
                        Text(tile.ability.shownKind, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(tile.ability.source, style = MaterialTheme.typography.titleLarge)
                    if (tile.text != null) CardText(tile.text, style = MaterialTheme.typography.bodyLarge)
                    else if (tile.ability.text.isNotEmpty()) CardText(tile.ability.text, style = MaterialTheme.typography.bodyLarge)
                    tile.details.forEach { CardText(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

/** An emblem's picture band in Inspect (TRN-053): its width to height. */
private const val EMBLEM_ART_RATIO = 2.6f

/** The source's art in an ability's Inspect panel (STK-050): an art crop's width to height. */
private const val ABILITY_ART_RATIO = 1.37f

/** The fallback tile of a card without card data: its [name] on the placeholder card. */
fun placeholderFace(key: String, name: String): InspectTile.Face = InspectTile.Face(key, null, name)

/** Hold-to-inspect of a card outside a game ([card] null: no card data, [fallback] names it). */
fun inspectTiles(card: InspectedCard?, fallback: String): List<InspectTile> =
    card?.let { inspectFaces(it) }?.takeIf { it.isNotEmpty() } ?: listOf(placeholderFace("card", fallback))
