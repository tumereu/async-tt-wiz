package org.asyncttwiz.android

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** WEB-144: how far past a bright card's edges the dimming keeps off, so the amber outline of one paying (STK-024) is bright whole (dp). */
private const val BRIGHT_REACH = 7f
/** The rounding of a bright card's opening (dp). */
private const val BRIGHT_CORNER = 8f

/**
 * WEB-144 (owner, 2026-12-24): what a centred overlay's dimming on the desktop table leaves bright and clickable: the cards that can pay the
 * payment it shows, where they are drawn now ([table], a moving one too), and the corner chips of those paying (STK-024), by their item as
 * last laid out ([chip]). Main thread.
 */
@Stable
class PromptOpenings(private val table: () -> TableScene?) {
    private val chips = mutableStateMapOf<String, TableBounds>()
    /** The table as it is drawn now; null before it is. */
    val scene: TableScene? get() = table()
    /** Whether an overlay dims the table now: no quick look shows under it (WEB-026). */
    var dimming by mutableStateOf(false)

    /** The corner chip of the paying [item] lies at [bounds]; null: it shows none any more. */
    fun chip(item: String, bounds: TableBounds?) {
        if (bounds == null) chips.remove(item) else if (chips[item] != bounds) chips[item] = bounds
    }

    /** The openings for the battlefield cards [lit] (card ids). */
    fun of(lit: Set<String>): DimOpenings =
        (if (lit.isEmpty()) null else table())?.let { DimOpenings.of(it, lit, chips) } ?: DimOpenings.NONE
}

/** The desktop table's [PromptOpenings]; null elsewhere. */
val LocalPromptOpenings = staticCompositionLocalOf<PromptOpenings?> { null }

/**
 * WEB-144: the openings in an overlay's dimming (table dp). [touch]: where a click goes through to the table, exactly what is seen of the
 * cards, so never one lying over them; [bright]: what isn't dimmed, with the cards' outlines, each with its rounding.
 */
data class DimOpenings(val touch: List<TableBounds>, val bright: List<Pair<TableBounds, Float>>) {
    val none: Boolean get() = touch.isEmpty()

    /** [size] (px), a part of the dimming lying at [x], [y] (dp) on the table, without the places clicks go through. */
    fun blocked(x: Float, y: Float, size: Size, density: Float): Path = without(size, touch.map { it to 0f }, x, y, density)
    /** The same without what stays bright. */
    fun shaded(x: Float, y: Float, size: Size, density: Float): Path = without(size, bright, x, y, density)

    private fun without(size: Size, places: List<Pair<TableBounds, Float>>, x: Float, y: Float, density: Float): Path {
        val whole = Path().apply { addRect(Rect(Offset.Zero, size)) }
        if (places.isEmpty()) return whole
        val open = Path()
        for ((b, corner) in places) open.addRoundRect(RoundRect((b.x - x) * density, (b.y - y) * density, (b.right - x) * density,
            (b.bottom - y) * density, CornerRadius(corner * density)))
        return Path.combine(PathOperation.Difference, whole, open)
    }

    companion object {
        val NONE = DimOpenings(emptyList(), emptyList())

        fun of(scene: TableScene, lit: Set<String>, chips: Map<String, TableBounds>): DimOpenings {
            val touch = mutableListOf<TableBounds>()
            val bright = mutableListOf<Pair<TableBounds, Float>>()
            for (item in scene.items) {
                if (!item.battlefieldCard || item.leaving || item.cardId !in lit) continue
                chips[item.id]?.let { touch += it; bright += it to BRIGHT_CORNER }
                touch += item.visible
                val b = item.bounds
                if (item.visible.singleOrNull() == b) bright += b.reaching(b) to BRIGHT_CORNER
                // Partly covered: past its own edges only, never over what covers it
                else item.visible.forEach { bright += it.reaching(b) to 0f }
            }
            return if (touch.isEmpty()) NONE else DimOpenings(touch, bright)
        }

        /** This part of the card at [card], [BRIGHT_REACH] larger on the sides that are the card's own edges. */
        private fun TableBounds.reaching(card: TableBounds): TableBounds {
            val left = if (x <= card.x) x - BRIGHT_REACH else x
            val top = if (y <= card.y) y - BRIGHT_REACH else y
            val right = if (right >= card.right) right + BRIGHT_REACH else right
            val bottom = if (bottom >= card.bottom) bottom + BRIGHT_REACH else bottom
            return TableBounds(left, top, right - left, bottom - top)
        }
    }
}

/** The shape of a part of the dimming that takes the clicks: [path] of its size (px). */
class DimShape(private val path: (Size) -> Path) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(path(size))
}
