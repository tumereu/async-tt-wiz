package org.asyncttwiz.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.NativeTextPaint
import org.asyncttwiz.appui.drawNativeText
import org.asyncttwiz.appui.toRadians

val LocalTableChanges = staticCompositionLocalOf<TableChanges?> { null }

/** [active]'s clock (0 to 1 over [TableChanges.WINDOW_MS]), expiring it at the end. */
@Composable
internal fun changeProgress(changes: TableChanges, active: ActiveTableChange): State<Float> {
    val progress = remember(active.change.key) { Animatable(1f) }
    LaunchedEffect(active.serial) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(TableChanges.WINDOW_MS.toInt(), easing = LinearEasing))
        changes.expire(active.change.key, active.serial)
    }
    return progress.asState()
}

/** The small affected control observes its own clock only in draw, not in parent composition. */
@Composable
fun Modifier.tableChangeFlash(changes: TableChanges?, key: TableChangeKey): Modifier {
    val active = changes?.active?.get(key) ?: return this
    val progress = changeProgress(changes, active)
    return drawWithContent {
        drawContent()
        drawRect(Color(0xffffce56).copy(alpha = flashAlpha(progress.value)))
    }
}

private fun flashAlpha(progress: Float) = ((1f - progress * 3f).coerceAtLeast(0f) * .65f)

fun tableChangeTagAlpha(progress: Float): Float =
    ((1f - progress) * TableChanges.WINDOW_MS / (TableChanges.WINDOW_MS - TableChanges.HOLD_MS)).coerceIn(0f, 1f)

val TableChangeTagFill = Color(0xff202a2e)

fun tableChangeTagInk(fill: Color): Color =
    if ((fill.luminance() + .05f) / .05f > 1.05f / (fill.luminance() + .05f)) Color.Black else Color.White

/** Resolve the recorded card/occurrence identity, not its source or a container's top card.
 * Both lookups use the rendered frame's index; buried/offscreen entries never get a stand-in. */
private fun changeCard(id: String, item: (String) -> TableItem?) =
    item("card/$id") ?: item("stackDrawing/$id")

fun tableChangeTarget(key: TableChangeKey, item: (String) -> TableItem?): TableItem? {
    val shown = when (key.kind) {
        TableChangeKind.LIFE -> item("life/${key.target}")
        // Every counter keeps its slot (an outline when empty) in both orientations; HIS-285: a typed counter's chip lies by the
        // life square ([tableChangeChip])
        TableChangeKind.PLAYER_COUNTER -> if (key.color == null) item("life/${key.target}") else item("counter/${key.target}/${key.color}")
        // HIS-286: by the player's life square
        TableChangeKind.PLAYER_STATE -> item("life/${key.target}")
        // HIS-286: the table's centre, no item's
        TableChangeKind.DAY_NIGHT -> null
        else -> changeCard(key.target, item)
    } ?: return null
    // HIS-112: a special action's flash also shows on a card it left face down (a foretold card)
    return shown.takeIf { it.visible.isNotEmpty() && (!it.covered || key.kind == TableChangeKind.OWNER || key.kind == TableChangeKind.SPECIAL) }
}

/**
 * HIS-285, HIS-286: where a player's change of [key] (a counter's, a state's) shows on their life item [life]: the round state chip
 * that says it ("Poison 3" for the counter "poison", "Monarch"; a counter fallen to 0 its chip at 0 while the change shows, owner
 * 2026-12-17), the "+N" chip standing for it when it is left out, else null (the life square itself).
 */
fun tableChangeChip(key: TableChangeKey, life: TableItem): TableBounds? {
    val name = key.name ?: return null
    fun says(chip: org.asyncttwiz.automatum.StateChip) = chip.label.equals(name, ignoreCase = true) ||
        key.kind == TableChangeKind.PLAYER_COUNTER && org.asyncttwiz.automatum.PlayerStates.saysCounter(chip.label, name)
    return (life.stateChips.firstOrNull { it.chip?.let(::says) == true } ?: life.stateChips.firstOrNull { it.hidden.any(::says) })?.bounds
}

/** HIS-285: where the bubble of a card's counter [name] lies on [card] (face units, [CounterBubbles.slots]), null when it has none;
 * [textWidth] as there. Its last counter removed (owner, 2026-12-15): where it was among the bubbles [before] the change
 * ([TableChange.bubblesBefore]). */
fun tableChangeBubble(card: TableItem, name: String, valueScale: Float, textWidth: (String) -> Float,
    before: List<Pair<String, Int>>? = null): TableBounds? {
    val artBottom = 40f - maxOf(10f, 7f * valueScale + 3f)
    val at = card.counterBubbles.indexOfFirst { it.name == name }
    if (at >= 0) return CounterBubbles.slots(card.counterBubbles, valueScale, artBottom, textWidth)[at]
    val was = before?.indexOfFirst { it.first == name }?.takeIf { it >= 0 } ?: return null
    return CounterBubbles.slots(before.map { org.asyncttwiz.automatum.ShownCounter(null, it.first, it.second) }, valueScale,
        artBottom, textWidth)[was]
}

/** HIS-031 (owner, 2026-12-15): which side of what it points at a change chip lies on. */
sealed interface ChangeChipSide {
    /** Right of it, on the left when there is no room on the right (a card's chips). */
    data object Right : ChangeChipSide
    /** Left of it, on the right when there is no room on the left (a player's chips by the life square, HIS-285, HIS-286). */
    data object Left : ChangeChipSide
    /** With its top left corner at [x], [y], without a wedge (a life tag, HIS-031). */
    data class At(val x: Float, val y: Float) : ChangeChipSide
}

/** A change chip to place (screen dp): [width] × [height], beside [target] on [side] and pointing at its height [y], with a wedge
 * unless [wedge] is false; chips of one [group] (what they show on) never cover each other. */
data class ChangeChipAsk(val group: String, val target: TableBounds, val y: Float, val width: Float, val height: Float,
    val side: ChangeChipSide, val wedge: Boolean = true)

/** Where a change chip lies: its body [bounds] and its wedge's point [tip] (null: none), on the side of the body it is on. */
data class ChangeChipPlace(val bounds: TableBounds, val tip: TablePoint?)

/** HIS-031 (owner, 2026-12-15): the gap between a chip's wedge point and its target, how far the wedge reaches out of the chip,
 * half its base's height, and the gap between a chip without a wedge (P/T's) and its card (screen dp). */
const val CHANGE_CHIP_GAP = 1.5f
const val CHANGE_CHIP_WEDGE = 5f
const val CHANGE_CHIP_WEDGE_HALF = 5f
const val CHANGE_CHIP_PLAIN_GAP = 3f

/**
 * HIS-031, HIS-284, HIS-285, HIS-286 (owner, 2026-12-15): where each of [asks] lies within [area] (the visible table): beside its
 * target on its own side when it fits there, else on the other side when it fits there; a side where the chip or its wedge would
 * cover one of the table's floating [controls] (the Stack, the day or night chip) has no room either. A group's chips take their
 * heights from the top down, each moved below an earlier one it would cover, the group moved up together when that leaves [area].
 * The wedge points at the asked height, as far as the chip's own height reaches.
 */
fun placeChangeChips(asks: List<ChangeChipAsk>, area: TableBounds, controls: List<TableBounds> = emptyList()): List<ChangeChipPlace> {
    fun fitX(x: Float, width: Float) = x.coerceIn(area.x, maxOf(area.x, area.right - width))
    fun fitY(y: Float, height: Float) = y.coerceIn(area.y, maxOf(area.y, area.bottom - height))
    val right = BooleanArray(asks.size)
    val xs = FloatArray(asks.size)
    val tops = FloatArray(asks.size)
    asks.forEachIndexed { i, ask ->
        when (val side = ask.side) {
            is ChangeChipSide.At -> { xs[i] = fitX(side.x, ask.width); tops[i] = fitY(side.y, ask.height) }
            else -> {
                val reach = if (ask.wedge) CHANGE_CHIP_GAP + CHANGE_CHIP_WEDGE else CHANGE_CHIP_PLAIN_GAP
                val rightX = ask.target.right + reach
                val leftX = ask.target.x - reach - ask.width
                // The chip with its wedge, from the target's edge out
                fun free(x: Float, width: Float) = TableBounds(x, ask.y - ask.height / 2, width, ask.height)
                    .let { span -> controls.none { it.intersection(span) != null } }
                val rightFits = rightX + ask.width <= area.right && free(ask.target.right, rightX + ask.width - ask.target.right)
                val leftFits = leftX >= area.x && free(leftX, ask.target.x - leftX)
                right[i] = if (side == ChangeChipSide.Right) rightFits || !leftFits else !leftFits && rightFits
                xs[i] = fitX(if (right[i]) rightX else leftX, ask.width)
                tops[i] = ask.y - ask.height / 2
            }
        }
    }
    val beside = asks.indices.filter { asks[it].side !is ChangeChipSide.At }
    for ((_, group) in beside.groupBy { asks[it].group }) {
        val placed = mutableListOf<Int>()
        for (i in group.sortedBy { asks[it].y }) {
            val ask = asks[i]
            while (true) {
                tops[i] = placed.filter { j -> xs[j] < xs[i] + ask.width && xs[i] < xs[j] + asks[j].width &&
                    tops[i] < tops[j] + asks[j].height + 1f && tops[j] < tops[i] + ask.height + 1f }
                    .maxOfOrNull { j -> tops[j] + asks[j].height + 1f } ?: break
            }
            placed += i
        }
        val over = group.maxOf { tops[it] + asks[it].height } - area.bottom
        for (i in group) tops[i] = fitY(tops[i] - over.coerceAtLeast(0f), asks[i].height)
    }
    return asks.mapIndexed { i, ask ->
        val bounds = TableBounds(xs[i], tops[i], ask.width, ask.height)
        val tip = if (ask.side is ChangeChipSide.At || !ask.wedge) null else TablePoint(
            if (right[i]) bounds.x - CHANGE_CHIP_WEDGE else bounds.right + CHANGE_CHIP_WEDGE, ask.y.coerceIn(bounds.y, bounds.bottom))
        ChangeChipPlace(bounds, tip)
    }
}

fun tableChangeLinkAnchors(change: TableChange, item: (String) -> TableItem?): Pair<TablePoint, TablePoint>? {
    fun endpoint(e: LinkEndpoint) = (if (e.kind == LinkEndpointKind.CARD) changeCard(e.id, item)
        else item("life/${e.id}"))?.visibleAnchor
    val first = change.link?.first?.let(::endpoint)
        ?: change.projectionLink?.first?.let { changeCard(it, item)?.visibleAnchor } ?: return null
    val second = change.link?.second?.let(::endpoint)
        ?: change.projectionLink?.second?.let { changeCard(it, item)?.visibleAnchor } ?: return null
    return first to second
}

/** The order the overlay draws [active] changes in, the later one over the earlier where they overlap (a card's P/T flash and
 * its pulse): the order they began ([ActiveTableChange.serial]). Never the map's own order, which follows its keys' hashes and
 * so the run (an enum's hash is its identity). The step button's flash is drawn by the button itself. */
fun tableChangeDrawOrder(active: Collection<ActiveTableChange>): List<ActiveTableChange> =
    active.filter { it.change.key.kind != TableChangeKind.STEP }.sortedBy { it.serial }

/** Independent clocks per changed value. No input modifiers and no board/frame diff. */
@Composable
fun TableChangeOverlay(changes: TableChanges?, viewer: String, appearance: CardAppearance,
    item: (String) -> TableItem?, controls: List<TableBounds> = emptyList()) {
    if (changes == null) return
    val effects = tableChangeDrawOrder(changes.active.values).map { active ->
        key(active.change.key) { active to changeProgress(changes, active) }
    }
    for ((active, progress) in effects) key(active.change.key) { TableElementChange(active, progress, viewer, appearance, item) }
    // All chips must be above ALL value flashes, not just their own. In particular a small card's P/T flash must never tint a
    // neighbouring counter's chip; and they are placed together, so a card's chips never cover each other.
    TableChangeChips(effects, appearance, item, controls)
}

/** What a change points at on the screen (dp): its [shown] item ([bounds] its bounds), the changed value's [slot] there, unturned
 * ([card]: the card's face, [rotation] its turn about its centre, [origin] its unturned face's top left, [z] dp per face unit), [gone]: a counter's bubble no longer drawn (HIS-285). */
private class ChangeSpot(val shown: TableItem, val slot: TableBounds, val card: Boolean, val rotation: Float, val z: Float,
    val origin: TablePoint, val gone: Boolean = false) {
    val bounds get() = shown.bounds
    /** [p], a point of the unturned card, where the card shows it. */
    fun turned(p: TablePoint): TablePoint {
        if (!card) return p
        val radians = toRadians(rotation.toDouble())
        val c = bounds.center
        val dx = p.x - c.x; val dy = p.y - c.y
        return TablePoint(c.x + (dx * kotlin.math.cos(radians) - dy * kotlin.math.sin(radians)).toFloat(),
            c.y + (dx * kotlin.math.sin(radians) + dy * kotlin.math.cos(radians)).toFloat())
    }
}

/** Where [change] shows, null for one shown elsewhere or not at all; [bubbleText] measures a counter bubble's text (face units). */
private fun changeSpot(change: TableChange, appearance: CardAppearance, item: (String) -> TableItem?,
    bubbleText: (String) -> Float): ChangeSpot? {
    val key = change.key
    when (key.kind) {
        TableChangeKind.FACE -> return null // Existing scene flip owns the transform.
        TableChangeKind.DIES -> return null // TBL-038: the scene draws the death's marker on the card itself.
        TableChangeKind.DAY_NIGHT, TableChangeKind.LINK -> return null // Drawn by themselves
        TableChangeKind.NOTE -> return null // I-D52: notes aren't shown
        else -> {}
    }
    val shown = tableChangeTarget(key, item) ?: return null
    val b = shown.bounds
    val transform = shown.faceTransform()
    val card = shown.kind == TableItemKind.CARD
    val z = if (card) transform.width / 28f else 1f
    val origin = if (card) TablePoint(b.center.x - transform.width / 2, b.center.y - transform.height / 2) else TablePoint(b.x, b.y)
    val valueScale = appearance.text(CardTextScalePart.VALUES)
    fun local(r: TableBounds) = TableBounds(origin.x + r.x * z, origin.y + r.y * z, r.width * z, r.height * z)
    fun spot(slot: TableBounds, gone: Boolean = false) = ChangeSpot(shown, slot, card, transform.rotation, z, origin, gone)
    return when (key.kind) {
        TableChangeKind.CORNER -> {
            val height = maxOf(10f, 7f * valueScale + 3f)
            spot(local(TableBounds(1f, 40f - height, 26f, height)))
        }
        // HIS-285: a counter's bubble on the card's art (where it was when its last counter went); I-D52: colour counters (without a
        // name) aren't shown
        TableChangeKind.COUNTER -> {
            val name = key.name ?: return null
            if (!card) return null
            val drawn = shown.counterBubbles.any { it.name == name }
            spot(local(tableChangeBubble(shown, name, valueScale, bubbleText, change.bubblesBefore) ?: return null), gone = !drawn)
        }
        // HIS-284: a state word's chip, beside the card; I-D52: text marks without words aren't shown
        TableChangeKind.TEXT_MARK -> if (change.text == null || !card) null else spot(b)
        TableChangeKind.PLAYER_COUNTER, TableChangeKind.PLAYER_STATE -> spot(if (key.name == null) b else tableChangeChip(key, shown) ?: b)
        else -> spot(b)
    }
}

/** HIS-031, HIS-284, HIS-285, HIS-286 (owner, 2026-12-15): what [spot]'s chip of [width] × [height] asks for: a card's chips beside
 * it, the right by default, pointing at the height of what changed (a state word at the card's middle, a counter at its bubble's,
 * P/T at the corner's, without a wedge); a player's chip left of their state chip that says it, pointing at it; a life tag (and a
 * player's counter without a chip) standing on the life square's top right corner as before. */
private fun changeChipAsk(kind: TableChangeKind, spot: ChangeSpot, width: Float, height: Float): ChangeChipAsk {
    val b = spot.bounds
    val slot = spot.slot
    val group = spot.shown.id
    if (!spot.card) return when {
        (kind == TableChangeKind.PLAYER_COUNTER || kind == TableChangeKind.PLAYER_STATE) && slot != b ->
            ChangeChipAsk(group, slot, slot.center.y, width, height, ChangeChipSide.Left)
        else -> ChangeChipAsk(group, slot, slot.y, width, height, ChangeChipSide.At(slot.right - width / 2, slot.y - height / 2))
    }
    return when (kind) {
        TableChangeKind.CORNER -> ChangeChipAsk(group, b, spot.turned(TablePoint(slot.right, slot.center.y)).y, width, height,
            ChangeChipSide.Right, wedge = false)
        TableChangeKind.COUNTER -> ChangeChipAsk(group, b, spot.turned(slot.center).y, width, height, ChangeChipSide.Right)
        else -> ChangeChipAsk(group, b, b.center.y, width, height, ChangeChipSide.Right)
    }
}

/** What [change]'s chip of [width] × [height] (dp) asks for ([placeChangeChips]), null for one shown elsewhere (day or night) or not
 * at all; [bubbleText] measures a counter bubble's text (face units). */
fun tableChangeChipAsk(change: TableChange, appearance: CardAppearance, item: (String) -> TableItem?, width: Float, height: Float,
    bubbleText: (String) -> Float): ChangeChipAsk? =
    changeSpot(change, appearance, item, bubbleText)?.let { changeChipAsk(change.key.kind, it, width, height) }

@Composable
private fun TableElementChange(active: ActiveTableChange, progress: State<Float>, viewer: String,
    appearance: CardAppearance, item: (String) -> TableItem?) {
        val key = active.change.key
        if (key.kind == TableChangeKind.FACE) return // Existing scene flip owns the transform.
        if (key.kind == TableChangeKind.DIES) return // TBL-038: the scene draws the death's marker on the card itself.
        // HIS-284: a state's chip in words is the cue itself: no flash under it; HIS-286: day or night only its chip
        if (key.kind == TableChangeKind.TEXT_MARK || key.kind == TableChangeKind.PLAYER_STATE || key.kind == TableChangeKind.DAY_NIGHT) return
        val paint = remember { NativeTextPaint().apply { isFakeBoldText = true } }
        Canvas(Modifier.fillMaxSize()) {
            val t = progress.value
            val fade = (1f - t).coerceIn(0f, 1f)
            val change = active.change
            fun point(p: TablePoint) = Offset(p.x * density, p.y * density)
            fun rect(b: TableBounds, color: Color, border: Boolean = false, radius: Float = 2f) {
                drawRoundRect(color, point(TablePoint(b.x, b.y)), Size(b.width * density, b.height * density),
                    CornerRadius(radius * density), style = if (border) Stroke(3f * density) else androidx.compose.ui.graphics.drawscope.Fill)
             }
             if (key.kind == TableChangeKind.LINK) {
                 tableChangeLinkAnchors(change, item)?.let { (first, second) ->
                    drawLine(Color(0xffffce56).copy(alpha = .25f * fade), point(first), point(second), 10f * density)
                    drawLine(Color(0xffffbd36).copy(alpha = fade), point(first), point(second), 3f * density)
                }
                return@Canvas
            }
            val valueScale = appearance.text(CardTextScalePart.VALUES)
            val spot = changeSpot(change, appearance, item) {
                paint.textSize = CounterBubbles.height(valueScale) * .7f * density
                paint.measureText(it) / density
            } ?: return@Canvas
            // HIS-285: a counter's bubble gone with its last counter has nothing to flash
            if (spot.gone) return@Canvas
            val shown = spot.shown
            val color = if ((change.owner ?: shown.owner) == viewer) OwnTableColor else OpponentTableColor
            val b = spot.bounds
            val slot = spot.slot
            for (fragment in shown.visible) clipRect(fragment.x * density, fragment.y * density, fragment.right * density, fragment.bottom * density) {
                rotate(if (spot.card) spot.rotation else 0f, point(b.center)) {
                    if (key.kind == TableChangeKind.OWNER || key.kind == TableChangeKind.UNLOCK || key.kind == TableChangeKind.SPECIAL) {
                        val pulse = fade * (.4f + .6f * kotlin.math.abs(kotlin.math.cos(t * 3 * kotlin.math.PI)).toFloat())
                        rect(TableBounds(spot.origin.x, spot.origin.y, 28f * spot.z, 40f * spot.z), color.copy(alpha = pulse), border = true)
                    } else {
                        // A bright pulse over the value, even on a white card; not just an ink hue change. Round on a counter's
                        // bubble or chip (HIS-285).
                        val round = key.kind == TableChangeKind.COUNTER || key.kind == TableChangeKind.PLAYER_COUNTER && slot != b
                        rect(slot, Color(0xffffce56).copy(alpha = flashAlpha(t)), radius = if (round) slot.height / 2 else 2f)
                    }
                }
            }
        }
}

/**
 * HIS-031, HIS-284, HIS-285, HIS-286: every change's chip ([ActiveTableChange.tag]), screen-space above all cards and flashes,
 * upright, placed together ([placeChangeChips]); each pops when its value changes (playtest Q: "+1", then "+2"), growing about its
 * middle, its wedge's point staying where it points, and fades out.
 */
@Composable
private fun TableChangeChips(effects: List<Pair<ActiveTableChange, State<Float>>>, appearance: CardAppearance,
    item: (String) -> TableItem?, controls: List<TableBounds>) {
    if (effects.none { it.first.tag.isNotEmpty() }) return
    val paint = remember { NativeTextPaint().apply { isFakeBoldText = true } }
    Canvas(Modifier.fillMaxSize()) {
        val valueScale = appearance.text(CardTextScalePart.VALUES)
        val asks = mutableListOf<ChangeChipAsk>()
        val shownChips = mutableListOf<Triple<ActiveTableChange, Float, Float>>() // the change, its progress, its text size (px)
        for ((active, progress) in effects) {
            if (active.tag.isEmpty()) continue
            val kind = active.change.key.kind
            // HIS-286: the day or night begun, in the table's centre
            val (ask, textSize) = if (kind == TableChangeKind.DAY_NIGHT) {
                val textSize = 13.sp.toPx()
                val (width, height) = chipSize(paint, textSize, active.tag)
                ChangeChipAsk("table", TableBounds(0f, 0f, 0f, 0f), 0f, width, height,
                    ChangeChipSide.At(size.width / density / 2 - width / 2, size.height / density / 2 - height / 2)) to textSize
            } else {
                val spot = changeSpot(active.change, appearance, item) {
                    paint.textSize = CounterBubbles.height(valueScale) * .7f * density
                    paint.measureText(it) / density
                } ?: continue
                val textSize = maxOf(11.sp.toPx(), if (spot.card) 7f * spot.z * valueScale * density else 0f)
                val (width, height) = chipSize(paint, textSize, active.tag)
                changeChipAsk(kind, spot, width, height) to textSize
            }
            asks += ask
            shownChips += Triple(active, progress.value, textSize)
        }
        val area = TableBounds(2f, 48f, size.width / density - 4f, size.height / density - 50f)
        placeChangeChips(asks, area, controls).forEachIndexed { i, place ->
            val (active, t, textSize) = shownChips[i]
            changeChip(paint, active.tag, place, textSize, TableChanges.tagScale(t), tableChangeTagAlpha(t))
        }
    }
}

/** A chip's width and height (dp) for [text] at [textSize] (px). */
private fun DrawScope.chipSize(paint: NativeTextPaint, textSize: Float, text: String): Pair<Float, Float> {
    paint.textSize = textSize
    return (paint.measureText(text) / density + 10f) to ((paint.fontMetrics().bottom - paint.fontMetrics().top) / density + 4f)
}

/** One chip: a dark pill [pop] times its size about its middle, its wedge reaching out to [ChangeChipPlace.tip], [text] on it. */
private fun DrawScope.changeChip(paint: NativeTextPaint, text: String, place: ChangeChipPlace, textSize: Float, pop: Float, alpha: Float) {
    val b = place.bounds
    val chip = TableBounds(b.x + b.width * (1f - pop) / 2, b.y + b.height * (1f - pop) / 2, b.width * pop, b.height * pop)
    val d = density
    val pill = Path().apply { addRoundRect(RoundRect(chip.x * d, chip.y * d, chip.right * d, chip.bottom * d, CornerRadius(chip.height * d / 2))) }
    val shape = place.tip?.let { tip ->
        // The wedge's base lies inside the pill's round end, about its middle, so it grows out of the end
        val onLeft = tip.x < chip.x
        val baseX = if (onLeft) chip.x + 3f * pop else chip.right - 3f * pop
        val middle = chip.center.y
        val wedge = Path().apply {
            moveTo(baseX * d, (middle - CHANGE_CHIP_WEDGE_HALF * pop) * d)
            lineTo(tip.x * d, tip.y * d)
            lineTo(baseX * d, (middle + CHANGE_CHIP_WEDGE_HALF * pop) * d)
            close()
        }
        Path().apply { op(pill, wedge, PathOperation.Union) }
    } ?: pill
    val fill = TableChangeTagFill
    drawPath(shape, fill.copy(alpha = alpha))
    paint.textSize = textSize * pop
    paint.color = tableChangeTagInk(fill).toArgb(); paint.alpha = (alpha * 255).toInt()
    drawNativeText(text, (chip.x + 5f * pop) * d, (chip.y + chip.height / 2) * d - (paint.fontMetrics().top + paint.fontMetrics().bottom) / 2, paint)
}
