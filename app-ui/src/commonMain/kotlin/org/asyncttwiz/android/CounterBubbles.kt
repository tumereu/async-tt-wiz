package org.asyncttwiz.android

import androidx.compose.ui.graphics.Color
import arcanum.api.CounterKind
import org.asyncttwiz.automatum.ShownCounter

/**
 * TBL-135 (owner, 2026-11-11: counters as visuals): how a counter's bubble on a card's art looks. Playtesting decides changes,
 * so the whole palette is here, in one place.
 *
 * The common counters have designed colours with just their number, their fills stepping apart in lightness as well as hue
 * (CIE L* about 13, 35, 46, 59, 72, 81, 92), each with ink of at least 4.5:1 contrast on it. Every other counter is one plain
 * white bubble with only its number (owner, 2026-11-12: no initial); no colours are made from names.
 */
object CounterBubbles {
    /** A bubble's [fill], its [edge] and [ink], and the [text] it shows. */
    data class Look(val fill: Color, val edge: Color, val ink: Color, val text: String)

    private val darkInk = Color(0xff1d2326)
    private val lightInk = Color.White
    private val edgeOnColour = Color.White.copy(alpha = .85f)
    private val neutralEdge = Color(0xff6f7679)

    /** The designed colours (fill to ink), darkest first. */
    private val designed: Map<CounterKind, Pair<Color, Color>> = mapOf(
        CounterKind.PowerToughness(-1, -1) to (Color(0xff212121) to lightInk), // L* 13: near black
        CounterKind.Loyalty to (Color(0xff5e35b1) to lightInk), //                 L* 35: deep violet
        CounterKind.PowerToughness(1, 1) to (Color(0xff2e7d32) to lightInk), //   L* 46: green
        CounterKind.Lore to (Color(0xffa1887f) to darkInk), //                     L* 59: parchment brown
        CounterKind.Defense to (Color(0xfff0a04b) to darkInk), //                  L* 72: orange
        CounterKind.Shield to (Color(0xff81d4fa) to darkInk), //                   L* 81: sky blue
        CounterKind.Stun to (Color(0xffffeb3b) to darkInk), //                     L* 92: yellow
    )

    /** How [counter]'s bubble looks. */
    fun look(counter: ShownCounter): Look {
        val colours = counter.kind?.let(designed::get)
        if (colours != null) return Look(colours.first, edgeOnColour, colours.second, counter.count.toString())
        return Look(Color.White, neutralEdge, darkInk, counter.count.toString())
    }

    /** A bubble's height (face units: a card is 28 × 40) with the P/T & counters text [valueScale] times its size (TBL-035). */
    fun height(valueScale: Float): Float = maxOf(7f, 5.5f * valueScale + 1.5f)

    /**
     * Where each of [bubbles] lies on a card (face units): left to right along the art's bottom ([artBottom]), a further row above
     * when they don't fit; [textWidth] is a bubble's text's width in face units at the bubbles' text size (its height × 0.7).
     * The table draws them there, and a counter's delta tag (HIS-285) stands on its bubble.
     */
    fun slots(bubbles: List<ShownCounter>, valueScale: Float, artBottom: Float, textWidth: (String) -> Float): List<TableBounds> {
        val height = height(valueScale)
        var left = 1.5f
        var bottom = artBottom - 1f
        return bubbles.map { counter ->
            val width = maxOf(height, textWidth(look(counter).text) + 3f).coerceAtMost(24f)
            if (left > 1.5f && left + width > 26.5f) { left = 1.5f; bottom -= height + .75f }
            TableBounds(left, bottom - height, width, height).also { left += width + .75f }
        }
    }
}
