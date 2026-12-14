package org.asyncttwiz.android

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import org.asyncttwiz.automatum.FrameTint

/**
 * TBL-245 (owner, 2026-11-29): the faint tints of the app's card frame ([FrameTint]): light enough that every text drawn on the
 * frame (the name, entered this turn's blue, the P/T in each of its colours, the type icons) reads nearly as on white: each keeps
 * at least 84% of its contrast on white ([CardTints.contrast]).
 */
object CardTints {
    /** Nearly white, not cream: a yellowish white read as gold on phone screens (owner, 2026-12-01). */
    val White = Color(0xfffcfcfa)
    val Blue = Color(0xffe9f3fd)
    val Black = Color(0xffefecf0)
    val Red = Color(0xfffeede6)
    val Green = Color(0xffe9f7ed)
    val Gold = Color(0xfffcf1cc)
    val Silver = Color(0xffecf1f6)

    /** The tint of colour [letter] (W U B R G). */
    fun of(letter: Char): Color = when (letter) {
        'W' -> White
        'U' -> Blue
        'B' -> Black
        'R' -> Red
        'G' -> Green
        else -> Silver
    }

    /** The colours [tint]'s frame is drawn in: one, or a gradient's two from left to right. */
    fun colors(tint: FrameTint): List<Color> = when (tint) {
        is FrameTint.Mono -> listOf(of(tint.color))
        is FrameTint.Pair -> listOf(of(tint.first), of(tint.second))
        FrameTint.Gold -> listOf(Gold)
        FrameTint.Colorless -> listOf(Silver)
    }

    /** How a frame of [tint] is filled across [width] px (null [tint]: white, a card Automatum gives no values); a gradient's two
     * colours hold their own fifth at each edge, as a dual frame's do. */
    fun brush(tint: FrameTint?, width: Float): Brush {
        val colors = tint?.let(::colors) ?: return SolidColor(Color.White)
        return if (colors.size == 1) SolidColor(colors.single())
            else Brush.horizontalGradient(.2f to colors[0], .8f to colors[1], startX = 0f, endX = width)
    }

    /** The contrast ratio of [ink] on [background] (WCAG 2), from 1 to 21. */
    fun contrast(ink: Color, background: Color): Float {
        fun luminance(c: Color): Float {
            fun channel(v: Float) = if (v <= .03928f) v / 12.92f else kotlin.math.exp(2.4f * kotlin.math.ln((v + .055f) / 1.055f))
            return .2126f * channel(c.red) + .7152f * channel(c.green) + .0722f * channel(c.blue)
        }
        val a = luminance(ink); val b = luminance(background)
        return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
    }

    /** Every tint a frame can take. */
    val all: List<Color> get() = listOf(White, Blue, Black, Red, Green, Gold, Silver)
}
