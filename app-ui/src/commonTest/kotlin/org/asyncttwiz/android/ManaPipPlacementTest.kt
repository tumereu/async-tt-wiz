package org.asyncttwiz.android

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class ManaPipPlacementTest {
    // TBL-246 (fixed along the way, 2026-12-04): on hand and table cards the mana cost symbols' centre sits on the middle of the name's
    // capitals (the card font's cap height 0.711 em above the baseline the name is drawn on) at every Title size, not in the
    // title band's middle, which doesn't follow the text below 1.15× (at 0.75× the symbols sat about 1.1 face units low)
    @Test fun theSymbolsSitOnTheNamesLineAtEveryTitleSize() {
        for (titleScale in listOf(.75f, 1f, 1.5f)) for (tz in listOf(1f, 2.5f)) {
            val font = 7f * titleScale * tz
            val each = font
            val centre = tableManaPipTop(titleScale, tz, each) + each / 2
            val capMiddle = tableTitleBaseline(titleScale, tz) - .711f * font / 2
            assertTrue(abs(centre - capMiddle) < .1f * tz, "Title $titleScale×, scale $tz: symbols' centre $centre, capitals' middle $capMiddle")
        }
        val bandMiddle = cardTitleBand(.75f) / 2
        assertTrue(abs(tableManaPipTop(.75f, 1f, 5.25f) + 5.25f / 2 - bandMiddle) > 1f, "no longer the band's middle at 0.75×")
    }
}
