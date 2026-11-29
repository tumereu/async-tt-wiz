package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Playtest Q's independent review (2026-11-29), item 4: the death's marker ends with its flight everywhere. */
class DeathMarkerEndTest {
    // TBL-125 (review 4): a dead card arriving in an open Graveyard panel (the same card, drawn there) isn't left red
    @Test fun theDeathMarkerEndsWithItsFlight() {
        val field = TableBounds(100f, 300f, 28f, 40f)
        val card = TableItem("card/x", field, "Card", "", owner = "b", zone = PlayZone.BATTLEFIELD, kind = TableItemKind.CARD, cardId = "x")
        val inPanel = card.copy(bounds = TableBounds(40f, 600f, 28f, 40f), zone = PlayZone.GRAVEYARD, viewport = "cardPanel/grave")
        val animation = HistorySceneAnimation(TableScene(listOf(card), emptyList()))
        assertTrue(animation.retarget(TableScene(listOf(inPanel), emptyList()), 1f, dying = setOf("x")))
        assertTrue(animation.frame(.6f).single().item.dying > 0f, "marked on its way")
        val landed = animation.frame(1f).single()
        assertEquals(inPanel.bounds, landed.bounds)
        assertEquals(0f, landed.item.dying, "no longer red once it has landed")
    }
}
