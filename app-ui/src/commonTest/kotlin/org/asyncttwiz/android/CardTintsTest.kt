package org.asyncttwiz.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import org.asyncttwiz.appui.NativeColors
import org.asyncttwiz.automatum.FrameTint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** TBL-245 (owner, 2026-11-29): the frame's faint tints, readable as white is. */
class CardTintsTest {
    // TBL-245: every text drawn on the frame keeps at least 84% of its contrast on white, on every tint
    @Test fun everyTextStaysReadableOnEveryTint() {
        val inks = mapOf("name" to Color(NativeColors.DKGRAY), "entered this turn" to Color(EnteredThisTurnTitleColor),
            "raised P/T" to Color(RaisedPowerToughnessColor), "lowered P/T" to Color(LoweredPowerToughnessColor),
            "changed P/T" to Color(ChangedPowerToughnessColor), "type icons" to CardTypeIcons.Ink, "panel name" to MenuInk)
        for (tint in CardTints.all) for ((what, ink) in inks) {
            val ratio = CardTints.contrast(ink, tint) / CardTints.contrast(ink, Color.White)
            assertTrue(ratio >= .84f, "$what on $tint keeps ${ratio * 100}% of its contrast on white")
        }
    }

    // TBL-245: mono its colour, a hybrid or dual land a gradient of its two, gold, silver, and white without values
    @Test fun eachTintKindIsDrawnInItsColours() {
        assertEquals(listOf(CardTints.Green), CardTints.colors(FrameTint.Mono('G')))
        assertEquals(listOf(CardTints.Red, CardTints.White), CardTints.colors(FrameTint.Pair('R', 'W')))
        assertEquals(listOf(CardTints.Gold), CardTints.colors(FrameTint.Gold))
        assertEquals(listOf(CardTints.Silver), CardTints.colors(FrameTint.Colorless))
        assertEquals(SolidColor(Color.White), CardTints.brush(null, 100f))
        assertEquals(SolidColor(CardTints.Blue), CardTints.brush(FrameTint.Mono('U'), 100f))
        assertTrue(CardTints.brush(FrameTint.Pair('G', 'U'), 100f) !is SolidColor, "a gradient")
        assertEquals(7, CardTints.all.toSet().size, "every tint its own")
    }

    // TBL-245: a white card's tint is white, not cream that reads as gold on a phone (owner, 2026-12-01)
    @Test fun whiteIsNotYellowish() {
        val w = CardTints.White
        assertTrue(maxOf(w.red, w.green, w.blue) - minOf(w.red, w.green, w.blue) <= 2f / 255f, "white's channels within 2 of each other")
    }

    // TBL-246: a mana cost's symbols, the generic part one number, hybrid one symbol
    @Test fun aManaCostsSymbols() {
        assertEquals(listOf("2", "W/U", "X", "G"), manaCostTokens("{2}{W/U}{X}{G}"))
        assertEquals(emptyList(), manaCostTokens(""))
    }
}
