package org.asyncttwiz.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** TBL-249: the test tag of a coin chip. */
const val COIN_CHIP_TAG = "coin-chip"

/** TBL-249: a coin chip's own clock: the ms since it began, run to [TableChanges.COIN_WINDOW_MS], then it ends itself. Read only in
 * the layer, never by the board's composition. */
@Composable
private fun coinClock(changes: TableChanges, active: ActiveCoinFlip): State<Float> {
    val elapsed = remember(active.serial) { Animatable(changes.elapsed(active.started).toFloat()) }
    LaunchedEffect(active.serial) {
        val age = changes.elapsed(active.started).coerceAtMost(TableChanges.COIN_WINDOW_MS)
        elapsed.snapTo(age.toFloat())
        elapsed.animateTo(TableChanges.COIN_WINDOW_MS.toFloat(), tween((TableChanges.COIN_WINDOW_MS - age).toInt(), easing = LinearEasing))
        changes.expireCoin(active.serial)
    }
    return elapsed.asState()
}

/**
 * TBL-249 (problem report FGB6Z9, owner 2026-12-12: the manual era's coin chip back): each coin flipped in an event the table
 * shows is a player-coloured chip with a coin, centred in the flipper's field, saying who flipped and how it came out ("Bob
 * lost", "You won"); it shows for [TableChanges.COIN_HOLD_MS], then fades out. Several at once stack in a column, as many as
 * the field fits (the newest). Purely visual: no pointer handlers.
 */
@Composable
fun CoinFlipChips(changes: TableChanges?, viewer: String, scene: TableScene, names: Map<String, String>) {
    if (changes == null || changes.coins.isEmpty()) return
    val chips = changes.coins.values.sortedBy { it.serial }.map { active ->
        key(active.serial) { active to coinClock(changes, active) }
    }
    for (field in scene.fields) {
        val shown = chips.filter { it.first.flip.player == field.owner }
            .takeLast((field.bounds.height / 56f).toInt().coerceAtLeast(1))
        if (shown.isEmpty()) continue
        Column(Modifier.offset(field.bounds.x.dp, field.bounds.y.dp).size(field.bounds.width.dp, field.bounds.height.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            for ((active, elapsed) in shown) key(active.serial) {
                CoinChip(coinChipText(active.flip, viewer, names), active.flip.player == viewer) { TableChanges.coinAlpha(elapsed.value) }
            }
        }
    }
}

/** TBL-249: one coin chip: the coin and [text] in the flipper's colour ([own]: the viewer's), at [alpha]. */
@Composable
fun CoinChip(text: String, own: Boolean, alpha: () -> Float = { 1f }) {
    val fill = if (own) OwnTableColor else OpponentTableColor
    val ink = tableChangeTagInk(fill)
    Row(Modifier.graphicsLayer { this.alpha = alpha() }
        .background(fill, RoundedCornerShape(12.dp))
        .testTag(COIN_CHIP_TAG).clearAndSetSemantics { contentDescription = text }
        .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.size(32.dp)) {
            val stroke = Stroke(2.dp.toPx())
            drawCircle(ink, size.minDimension / 2 - stroke.width, style = stroke)
            drawCircle(ink, size.minDimension / 2 - 6.dp.toPx(), style = stroke)
        }
        Text(text, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
