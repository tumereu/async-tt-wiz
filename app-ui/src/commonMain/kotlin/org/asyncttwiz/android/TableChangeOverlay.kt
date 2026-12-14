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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

@Composable
private fun changeProgress(changes: TableChanges, active: ActiveTableChange): State<Float> {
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
 * that says it ("Poison 3" for the counter "poison", "Monarch"), the "+N" chip standing for it when it is left out, else null (the
 * life square itself: the counter gone to 0).
 */
fun tableChangeChip(key: TableChangeKey, life: TableItem): TableBounds? {
    val name = key.name ?: return null
    fun says(chip: org.asyncttwiz.automatum.StateChip) = chip.label.equals(name, ignoreCase = true) ||
        key.kind == TableChangeKind.PLAYER_COUNTER && chip.label.substringBeforeLast(' ').equals(name, ignoreCase = true)
    return (life.stateChips.firstOrNull { it.chip?.let(::says) == true } ?: life.stateChips.firstOrNull { it.hidden.any(::says) })?.bounds
}

/** HIS-285: where the bubble of a card's counter [name] lies on [card] (face units, [CounterBubbles.slots]), null when it has none;
 * [textWidth] as there. */
fun tableChangeBubble(card: TableItem, name: String, valueScale: Float, textWidth: (String) -> Float): TableBounds? {
    val at = card.counterBubbles.indexOfFirst { it.name == name }.takeIf { it >= 0 } ?: return null
    val artBottom = 40f - maxOf(10f, 7f * valueScale + 3f)
    return CounterBubbles.slots(card.counterBubbles, valueScale, artBottom, textWidth)[at]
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
    item: (String) -> TableItem?) {
    if (changes == null) return
    val effects = tableChangeDrawOrder(changes.active.values).map { active ->
        key(active.change.key) { active to changeProgress(changes, active) }
    }
    // All pills must be above ALL value flashes, not just their own. In particular a small
    // card's P/T flash must never tint a neighbouring counter pill drawn by another node.
    for (tagsOnly in listOf(false, true)) for ((active, progress) in effects) key(tagsOnly, active.change.key) {
        TableElementChange(active, progress, viewer, appearance, item, tagsOnly)
    }
}

@Composable
private fun TableElementChange(active: ActiveTableChange, progress: State<Float>, viewer: String,
    appearance: CardAppearance, item: (String) -> TableItem?, tagsOnly: Boolean) {
        val key = active.change.key
        if (key.kind == TableChangeKind.FACE) return // Existing scene flip owns the transform.
        if (key.kind == TableChangeKind.DIES) return // TBL-038: the scene draws the death's marker on the card itself.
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
            fun tagWidth() = paint.measureText(active.tag) / density + 10f
            fun tagHeight() = (paint.fontMetrics().bottom - paint.fontMetrics().top) / density + 4f
            // HIS-031 (playtest Q): the tag pops each time its value changes ("+1", then "+2"), growing about its centre; its words
            // (HIS-284) the same way. Screen-space, upright, above all cards.
            fun tag(x: Float, y: Float, width: Float, height: Float) {
                 val pop = TableChanges.tagScale(t)
                 val tag = TableBounds(x + width * (1f - pop) / 2, y + height * (1f - pop) / 2, width * pop, height * pop)
                 val fill = TableChangeTagFill
                 val alpha = tableChangeTagAlpha(t)
                 drawRoundRect(fill.copy(alpha = alpha), point(TablePoint(tag.x, tag.y)),
                     Size(tag.width * density, tag.height * density), CornerRadius(tag.height * density / 2))
                 paint.textSize *= pop
                 paint.color = tableChangeTagInk(fill).toArgb(); paint.alpha = (alpha * 255).toInt()
                 drawNativeText(active.tag, (tag.x + 5f * pop) * density,
                    (tag.y + tag.height / 2) * density - (paint.fontMetrics().top + paint.fontMetrics().bottom) / 2, paint)
            }
            // HIS-286: the day or night begun, in the table's centre
            if (key.kind == TableChangeKind.DAY_NIGHT) {
                if (tagsOnly && active.tag.isNotEmpty()) {
                    paint.textSize = 13.sp.toPx()
                    val width = tagWidth(); val height = tagHeight()
                    tag(size.width / density / 2 - width / 2, size.height / density / 2 - height / 2, width, height)
                }
                return@Canvas
            }
             if (key.kind == TableChangeKind.LINK) {
                 if (!tagsOnly) tableChangeLinkAnchors(change, item)?.let { (first, second) ->
                    drawLine(Color(0xffffce56).copy(alpha = .25f * fade), point(first), point(second), 10f * density)
                    drawLine(Color(0xffffbd36).copy(alpha = fade), point(first), point(second), 3f * density)
                }
                return@Canvas
            }
            val shown = tableChangeTarget(key, item) ?: return@Canvas
             val color = if ((change.owner ?: shown.owner) == viewer) OwnTableColor else OpponentTableColor
            val b = shown.bounds
            val transform = shown.faceTransform()
            val card = shown.kind == TableItemKind.CARD
            val z = if (card) transform.width / 28f else 1f
            val origin = if (card) TablePoint(b.center.x - transform.width / 2, b.center.y - transform.height / 2) else TablePoint(b.x, b.y)
            val valueScale = appearance.text(CardTextScalePart.VALUES)
            val noteScale = appearance.text(CardTextScalePart.VALUES)
            fun local(r: TableBounds) = TableBounds(origin.x + r.x * z, origin.y + r.y * z, r.width * z, r.height * z)
            val slot = when (key.kind) {
                 TableChangeKind.CORNER -> {
                     val height = maxOf(10f, 7f * valueScale + 3f)
                     local(TableBounds(1f, 40f - height, 26f, height))
                 }
                // HIS-285: a counter's bubble on the card's art; I-D52: colour counters (without a name) aren't shown
                TableChangeKind.COUNTER -> {
                    val name = key.name ?: return@Canvas
                    if (!card) return@Canvas
                    paint.textSize = CounterBubbles.height(valueScale) * .7f * density
                    local(tableChangeBubble(shown, name, valueScale) { paint.measureText(it) / density } ?: return@Canvas)
                }
                // HIS-284: a state word's chip over the card's top, where the chip of its states lies (TBL-113); I-D52: text marks
                // without words aren't shown
                TableChangeKind.TEXT_MARK -> if (change.text == null || !card) return@Canvas
                    else local(TableBounds(1f, cardTitleBand(appearance.text(CardTextScalePart.TITLE)), 26f, 8f))
                TableChangeKind.PLAYER_COUNTER, TableChangeKind.PLAYER_STATE -> if (key.name == null) b else tableChangeChip(key, shown) ?: b
                // I-D52: notes aren't shown
                TableChangeKind.NOTE -> return@Canvas
                else -> b
            }
            // HIS-284: a state's chip in words is the cue itself: no flash under it
            val words = key.kind == TableChangeKind.TEXT_MARK || key.kind == TableChangeKind.PLAYER_STATE
             if (!tagsOnly && words) return@Canvas
             if (!tagsOnly) {
                 for (fragment in shown.visible) clipRect(fragment.x * density, fragment.y * density, fragment.right * density, fragment.bottom * density) {
                     rotate(if (card) transform.rotation else 0f, point(b.center)) {
                         if (key.kind == TableChangeKind.OWNER || key.kind == TableChangeKind.UNLOCK || key.kind == TableChangeKind.SPECIAL) {
                             val pulse = fade * (.4f + .6f * kotlin.math.abs(kotlin.math.cos(t * 3 * kotlin.math.PI)).toFloat())
                             rect(local(TableBounds(0f, 0f, 28f, 40f)), color.copy(alpha = pulse), border = true)
                         } else {
                             // A bright pulse over the value, even on a white card; not just an ink hue change. Round on a counter's
                             // bubble or chip (HIS-285).
                             val round = key.kind == TableChangeKind.COUNTER || key.kind == TableChangeKind.PLAYER_COUNTER && slot != b
                             rect(slot, Color(0xffffce56).copy(alpha = flashAlpha(t)), radius = if (round) slot.height / 2 else 2f)
                         }
                     }
                 }
                 return@Canvas
             }
            if (active.tag.isNotEmpty()) {
                 // Screen-space sibling above all cards: no card/fragment clip, rotation or hit target.
                 // Keep the anchor attached to the value when the card is tapped, but the tag upright.
                 paint.textSize = maxOf(11.sp.toPx(), if (card) 7f * z * valueScale * density else 0f)
                 val width = tagWidth()
                 val height = tagHeight()
                 val radians = toRadians(transform.rotation.toDouble())
                 // HIS-285: a counter's tag stands on its bubble; HIS-284: a state word's chip is centred over the card's top; the
                 // others right of the value
                 val centred = key.kind == TableChangeKind.COUNTER || key.kind == TableChangeKind.TEXT_MARK
                 val dx = (if (centred) slot.center.x else slot.right) - b.center.x
                 val dy = when (key.kind) {
                     TableChangeKind.CORNER -> slot.bottom
                     TableChangeKind.COUNTER -> slot.y
                     else -> slot.center.y
                 } - b.center.y
                 val anchor = if (card) TablePoint(
                     b.center.x + (dx * kotlin.math.cos(radians) - dy * kotlin.math.sin(radians)).toFloat(),
                     b.center.y + (dx * kotlin.math.sin(radians) + dy * kotlin.math.cos(radians)).toFloat())
                     else TablePoint(slot.right - width / 2, slot.y)
                  val x = (if (card && centred) anchor.x - width / 2 else if (card) maxOf(anchor.x + 3f, b.right + 3f) else anchor.x)
                     .coerceIn(2f, (size.width / density - width - 2f).coerceAtLeast(2f))
                  val tagY = if (card && key.kind == TableChangeKind.COUNTER) anchor.y - height / 2 - 1f else anchor.y
                  val y = (tagY - height / 2)
                     .coerceIn(48f, (size.height / density - height - 2f).coerceAtLeast(48f))
                 tag(x, y, width, height)
            }
        }
}
