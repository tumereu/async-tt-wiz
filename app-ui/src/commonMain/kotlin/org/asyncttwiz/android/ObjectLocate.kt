package org.asyncttwiz.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity

/**
 * STK-255 (owner, 2026-12-15, problem report 6QKG9L): finding a panel's card on the table: a tap on a row of a per-object panel makes
 * that card blink where the table draws it ([blink]), so its equipment, auras and counters can be seen there. Personal: nothing is sent.
 */
class BoardLocate {
    /** The ATW card blinking, with a count that makes a tap on the same row blink it again; null before any. */
    var blinking: Pair<String, Int>? by mutableStateOf(null)
        private set

    /** Whether the panel the blink was asked from steps aside while the card blinks (the panel covers the player's own battlefield). */
    var peeking: Boolean by mutableStateOf(false)
        internal set

    /** Blinks the card [cardId] on the table ([why]: what asked, for the log), the panel asking stepping aside meanwhile ([peeking]). */
    fun blink(cardId: String, why: String) {
        blinking = cardId to ((blinking?.second ?: 0) + 1)
        peeking = true
        AppLog.info("table", "Locate: $cardId blinks on the table ($why), the panel stepping aside meanwhile")
    }
}

/** The table's [BoardLocate], provided with its panels; null where panels are drawn alone (tests): a tap then blinks nothing. */
val LocalBoardLocate = staticCompositionLocalOf<BoardLocate?> { null }

/**
 * STK-255: the table items that show card [cardId] on [scene]: its card where the table draws it, else the pile holding it (a card
 * sacrificed since is in its owner's graveyard).
 */
fun locateItems(scene: TableScene, cardId: String): List<String> =
    scene.items.filter { it.kind == TableItemKind.CARD && it.cardId == cardId && it.visible.isNotEmpty() }.map { it.id }
        .ifEmpty { scene.items.filter { it.kind == TableItemKind.PILE && cardId in it.cards && it.visible.isNotEmpty() }.map { it.id } }

/**
 * STK-255 (owner, 2026-12-15): over the table, the cards a per-object question of the viewer's asks about now ([current], ATW card
 * ids: a steady violet frame with a light wash, so the object's equipment, auras and counters are seen with it), and the card a row's
 * tap asked to find ([locate]'s blink: a white and violet frame flashing three times, the panel stepping aside meanwhile). Drawn in a layer of its own; [frame] gives each
 * item's place as the table animates.
 */
@Composable
fun ObjectLocateGlow(scene: TableScene, current: Set<String>, locate: BoardLocate?, frame: State<TableRenderFrame>) {
    val blinking = locate?.blinking
    val currentItems = remember(IdentityKey(scene), current) { current.flatMap { locateItems(scene, it) } }
    val blinkItems = remember(IdentityKey(scene), blinking?.first) { blinking?.first?.let { locateItems(scene, it) }.orEmpty() }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(blinking) {
        if (blinking == null) return@LaunchedEffect
        if (blinkItems.isEmpty()) AppLog.info("table", "Locate: ${blinking.first} isn't drawn on the table now: nothing blinks")
        try {
            flash.snapTo(0f)
            // The panel fades aside first (its eye's 180 ms), then the card flashes three times
            flash.animateTo(0f, keyframes {
                durationMillis = LOCATE_ASIDE_MILLIS + LOCATE_BLINK_MILLIS * 3
                0f at LOCATE_ASIDE_MILLIS
                for (i in 0 until 3) {
                    1f at LOCATE_ASIDE_MILLIS + LOCATE_BLINK_MILLIS * i + LOCATE_BLINK_MILLIS / 3
                    0f at LOCATE_ASIDE_MILLIS + LOCATE_BLINK_MILLIS * (i + 1)
                }
            })
        } finally {
            locate?.peeking = false
        }
    }
    if (currentItems.isEmpty() && blinkItems.isEmpty()) return
    val density = LocalDensity.current.density
    val edge = remember(density) { Stroke(2.5f * density) }
    val wide = remember(density) { Stroke(5f * density) }
    Canvas(Modifier.fillMaxSize()) {
        val items = frame.value.items
        val corner = CornerRadius(4 * density)
        for (i in currentItems.indices) {
            val b = items[currentItems[i]]?.bounds ?: continue
            drawRoundRect(AutomatumViolet.copy(alpha = .14f), Offset(b.x * density, b.y * density), Size(b.width * density, b.height * density), corner)
            drawRoundRect(AutomatumViolet, Offset((b.x - 3) * density, (b.y - 3) * density), Size((b.width + 6) * density, (b.height + 6) * density),
                corner, style = edge)
        }
        val f = flash.value
        if (f > 0f) for (i in blinkItems.indices) {
            val b = items[blinkItems[i]]?.bounds ?: continue
            drawRoundRect(Color.White.copy(alpha = .45f * f), Offset(b.x * density, b.y * density), Size(b.width * density, b.height * density), corner)
            drawRoundRect(AutomatumViolet.copy(alpha = f), Offset((b.x - 5) * density, (b.y - 5) * density),
                Size((b.width + 10) * density, (b.height + 10) * density), corner, style = wide)
        }
    }
}

/** STK-255: how long the panel takes to step aside before the card flashes. */
private const val LOCATE_ASIDE_MILLIS = 200

/** STK-255: one of the locate blink's three flashes. */
private const val LOCATE_BLINK_MILLIS = 360
