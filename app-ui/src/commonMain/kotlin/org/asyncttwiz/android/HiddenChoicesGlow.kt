package org.asyncttwiz.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** TBL-250: the test tag of the glow's count at [side]. */
fun hiddenChoicesTag(side: WindowSide): String = "hidden-choices-" + when (side) {
    WindowSide.Left -> "left"
    WindowSide.Right -> "right"
    WindowSide.Top -> "top"
    WindowSide.Bottom -> "bottom"
}

private val GLOW_SIDES = listOf(WindowSide.Left, WindowSide.Top, WindowSide.Right, WindowSide.Bottom)

/**
 * TBL-250 (owner, 2026-12-24): while some of the cards the viewer can pick now ([picks], by id) lie out of the battlefields' window
 * ([ChoiceWindow]: past the table's edges, under an open panel or the Stack), a violet glow at the window's border on each side toward
 * them, with how many ("+3"); some behind a panel, from each of its edges the table shows beside. Drawn over the table and under its panels; it takes no touches. The camera is read only to work the
 * glows out, so a pan composes this again only as a count or a side changes. [scene]: the table as drawn now; [panels]: where those covering it stand;
 * none while not [shows].
 */
@Composable
fun HiddenChoicesGlow(picks: Set<String>, scene: () -> TableScene?, panels: () -> List<TableBounds>, shows: () -> Boolean) {
    val cards = rememberUpdatedState(picks)
    val now by rememberUpdatedState(scene)
    val over by rememberUpdatedState(panels)
    val on by rememberUpdatedState(shows)
    val glows by remember { derivedStateOf {
        if (cards.value.isEmpty() || !on()) emptyList() else now()?.let { table ->
            ChoiceWindow.of(table, over())?.glows(table.choicePlaces(cards.value)) }.orEmpty()
    } }
    // For a report of a wrong count, once it has stood a moment (a pan passes many)
    val said = glows.joinToString { "${it.count} ${it.side.where}${if (it.around.isEmpty()) "" else " (around the panel: ${it.around.size + it.lines.size} edges)"}" }
    LaunchedEffect(said) {
        delay(500)
        if (said.isNotEmpty()) AppLog.info("table", "Cards to pick out of view: $said (of ${cards.value.size} to pick, " +
            "${over().size} panels over the battlefields)")
    }
    for (side in GLOW_SIDES) key(side) { SideGlow(side, glows.firstOrNull { it.side == side }) }
}

/** The glow at one [side], fading in and out; while it fades out it stays as it was. */
@Composable
private fun SideGlow(side: WindowSide, glow: BorderGlow?) {
    val level = animateFloatAsState(if (glow != null) 1f else 0f, tween(GLOW_FADE_MILLIS), label = "Hidden choices")
    val visible by remember { derivedStateOf { level.value > 0f } }
    val last = remember { arrayOfNulls<BorderGlow>(1) }
    if (glow != null) last[0] = glow
    val shown = last[0]?.takeIf { glow != null || visible } ?: return
    val scale = shown.scale
    Canvas(Modifier.fillMaxSize()) {
        for (line in shown.lines) borderGlow(side, line, level.value, scale)
        for (edge in shown.around) borderGlow(edge.side, edge.line, level.value, scale)
    }
    Text("+${shown.count}", Modifier.layout { measurable, constraints ->
        val pill = measurable.measure(Constraints())
        val x = shown.badge.x.dp.toPx(); val y = shown.badge.y.dp.toPx(); val off = BADGE_OFF.dp.toPx() * scale
        layout(constraints.maxWidth, constraints.maxHeight) {
            pill.place(when (side) {
                WindowSide.Left -> x + off
                WindowSide.Right -> x - off - pill.width
                else -> x - pill.width / 2f
            }.roundToInt(), when (side) {
                WindowSide.Top -> y + off
                WindowSide.Bottom -> y - off - pill.height
                else -> y - pill.height / 2f
            }.roundToInt())
        }
    }.graphicsLayer { alpha = level.value }.testTag(hiddenChoicesTag(side))
        .semantics { contentDescription = "${shown.count} ${if (shown.count == 1) "card" else "cards"} to pick out of view ${side.where}" }
        .background(AutomatumViolet, CircleShape).border(1.dp, Color.White, CircleShape).padding(horizontal = 8.dp * scale, vertical = 1.dp * scale),
        color = Color.White, fontSize = 13.sp * scale, lineHeight = 18.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1)
}

/** How far (dp, × [BorderGlow.scale]) the count lies from the border it is for. */
private const val BADGE_OFF = 5f

/** A glow [level] strong along [line] of the window's border on [side], strongest on the border and gone [ChoiceWindow.GLOW_DEPTH]
 * (× [scale]) into the window. */
private fun DrawScope.borderGlow(side: WindowSide, line: TableBounds, level: Float, scale: Float) {
    val deep = ChoiceWindow.GLOW_DEPTH.dp.toPx() * scale; val edge = 2.dp.toPx() * scale
    val x = line.x.dp.toPx(); val y = line.y.dp.toPx(); val width = line.width.dp.toPx(); val height = line.height.dp.toPx()
    val near = AutomatumViolet.copy(alpha = .62f * level); val mid = AutomatumViolet.copy(alpha = .22f * level); val far = AutomatumViolet.copy(alpha = 0f)
    val out = arrayOf(0f to near, .45f to mid, 1f to far); val into = arrayOf(0f to far, .55f to mid, 1f to near)
    val line2 = AutomatumViolet.copy(alpha = level)
    when (side) {
        WindowSide.Left -> {
            drawRect(Brush.horizontalGradient(*out, startX = x, endX = x + deep), Offset(x, y), Size(deep, height))
            drawRect(line2, Offset(x, y), Size(edge, height))
        }
        WindowSide.Right -> {
            drawRect(Brush.horizontalGradient(*into, startX = x - deep, endX = x), Offset(x - deep, y), Size(deep, height))
            drawRect(line2, Offset(x - edge, y), Size(edge, height))
        }
        WindowSide.Top -> {
            drawRect(Brush.verticalGradient(*out, startY = y, endY = y + deep), Offset(x, y), Size(width, deep))
            drawRect(line2, Offset(x, y), Size(width, edge))
        }
        WindowSide.Bottom -> {
            drawRect(Brush.verticalGradient(*into, startY = y - deep, endY = y), Offset(x, y - deep), Size(width, deep))
            drawRect(line2, Offset(x, y - edge), Size(width, edge))
        }
    }
}
