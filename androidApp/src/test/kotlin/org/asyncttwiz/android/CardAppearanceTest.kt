package org.asyncttwiz.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.asyncttwiz.protocol.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*
import org.asyncttwiz.appui.AppPlatform

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CardAppearanceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun clear() { context.getSharedPreferences("card-appearance", Context.MODE_PRIVATE).edit().clear().commit() }

    // TBL-034, TBL-035 (owner, 2026-12-04): a fresh install starts with both customize switches on, Hand at 1.25× and Title at
    // 0.75×; moving the main sliders keeps them; switching customize off shows the main sizes, on again starts every one there
    @Test fun defaultsPersistAcrossInstancesAndCustomizationStartsAtMaster() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        assertTrue(preferences.read().customizeAreas)
        assertTrue(preferences.read().customizeText)
        for (area in CardArea.entries) assertEquals(if (area == CardArea.HAND) 1.25f else 1f, preferences.read().size(area))
        for (part in CardTextScalePart.entries) assertEquals(if (part == CardTextScalePart.TITLE) .75f else 1f, preferences.read().text(part))
        preferences.setSize(1.4f); preferences.setText(1.2f)
        assertTrue(preferences.read().customizeAreas, "the main slider keeps the switch")
        assertEquals(1.25f, preferences.read().size(CardArea.HAND))
        assertEquals(1f, preferences.read().size(CardArea.STACK))
        assertEquals(1.4f, preferences.read().battlefield)
        assertEquals(.75f, preferences.read().text(CardTextScalePart.TITLE))
        preferences.setSize(2f, CardArea.HAND); preferences.setText(.6f, CardTextScalePart.TITLE)
        val reopened = CardAppearancePreferences(AppPlatform.current)
        assertEquals(2f, reopened.read().size(CardArea.HAND))
        assertEquals(1f, reopened.read().size(CardArea.STACK))
        assertEquals(.6f, reopened.read().text(CardTextScalePart.TITLE))
        reopened.customizeAreas(false); reopened.customizeText(false)
        for (area in CardArea.entries) assertEquals(1.4f, reopened.read().size(area))
        for (part in CardTextScalePart.entries) assertEquals(1.2f, reopened.read().text(part))
        reopened.customizeAreas(true); reopened.customizeText(true)
        for (area in CardArea.entries) assertEquals(1.4f, reopened.read().size(area))
        for (part in CardTextScalePart.entries) assertEquals(1.2f, reopened.read().text(part))
    }

    // TBL-034, TBL-035, TBL-247 (owner, 2026-12-04): the new defaults hold only for settings the player never changed: an empty store
    // reads Hand 1.25×, Title 0.75× and mana costs on; a player who moved Card size keeps customize off and the hand at their size;
    // one who switched the mana costs off keeps them off; moving Card size on an empty store keeps the hand at 1.25×
    @Test fun theNewDefaultsHoldOnlyForSettingsNeverChanged() {
        val store = context.getSharedPreferences("card-appearance", Context.MODE_PRIVATE)
        val fresh = CardAppearancePreferences(AppPlatform.current).read()
        assertEquals(1.25f, fresh.size(CardArea.HAND))
        assertEquals(.75f, fresh.text(CardTextScalePart.TITLE))
        assertTrue(fresh.manaCosts)
        store.edit().putFloat("size", 1.5f).putBoolean("mana-costs", false).commit()
        val changed = CardAppearancePreferences(AppPlatform.current).read()
        assertFalse(changed.customizeAreas)
        assertEquals(1.5f, changed.size(CardArea.HAND))
        assertFalse(changed.manaCosts)
        assertEquals(.75f, changed.text(CardTextScalePart.TITLE), "the text sizes untouched")
        store.edit().clear().commit()
        CardAppearancePreferences(AppPlatform.current).setSize(1.1f)
        val moved = CardAppearancePreferences(AppPlatform.current).read()
        assertTrue(moved.customizeAreas)
        assertEquals(1.25f, moved.size(CardArea.HAND))
        assertEquals(1.1f, moved.battlefield)
    }

    // TBL-036
    @Test fun changesNotifyOtherInstancesAndBoundsRejectNonfiniteInput() {
        val a = CardAppearancePreferences(AppPlatform.current)
        val b = CardAppearancePreferences(AppPlatform.current)
        var observed = b.read()
        val stop = b.observe { observed = b.read() }
        a.setSize(9f)
        assertEquals(3f, observed.cardSize)
        a.setText(-1f)
        assertEquals(.5f, b.read().textSize)
        a.setText(Float.NaN)
        assertEquals(1f, b.read().textSize)
        stop()
        for (text in listOf("", "NaN", "Infinity", "oops")) assertNull(parseCardScale(text), text)
        assertEquals(.5f, parseCardScale("-1"))
        assertEquals(.5f, parseCardScale("0.499"))
        assertEquals(3f, parseCardScale(" 3.001 "))
        assertEquals(1.234f, parseCardScale("1.234"))
        a.customizeAreas(true); a.customizeText(true)
        for (area in CardArea.entries) { a.setSize(-5f, area); assertEquals(.5f, b.read().size(area))
            a.setSize(9f, area); assertEquals(3f, b.read().size(area)) }
        for (part in CardTextScalePart.entries) { a.setText(-5f, part); assertEquals(.5f, b.read().text(part))
            a.setText(9f, part); assertEquals(3f, b.read().text(part)) }
    }

    // TBL-034
    @Test fun areaSizesAreIndependentOfZoomAndKeepHudRegionsSeparateAtBothExtremes() {
        val f = TableStatesFixture
        val initial = f.combat()
        val library = initial.board.containers.first { it.zone == PlayZone.LIBRARY && it.accountId == f.a }
        val play = initial.copy(board = initial.board.copy(contentsDisplays = listOf(
            ContentsDisplay("sample-panel", f.a, library.id, ContentsSelection.TOP, library.cards.size, false, library.cards))))
        for (landscape in listOf(false, true)) for (scale in listOf(.5f, 3f)) for (zoom in listOf(.65f, 2f)) {
            val width = if (landscape) 892f else 412f
            val height = if (landscape) 412f else 892f
            val appearance = CardAppearance(cardSize = scale, textSize = scale)
            val scene = TablePresentation.scene(f.game, tableBoard(play), f.a, width, height, landscape,
                TableLayoutState(camera = TableCamera(zoom = zoom)), appearance = appearance)
            assertEquals(28f * scale * zoom, scene.cardWidth, .001f)
            assertEquals(40f * scale * zoom, scene.cardHeight, .001f)
            assertTrue((scene.items.map { it.bounds } + scene.viewports.map { it.bounds }).all {
                it.width.isFinite() && it.height.isFinite() && it.width >= 0f && it.height >= 0f })
            assertEquals(scale, scene.appearance.text(CardTextScalePart.TITLE))
            // Landscape Temp piles are fitted into the 48dp counter row instead.
            for (temp in scene.items.filter { landscape && it.temp }) assertTrue(temp.bounds.height <= 44f, temp.id)
            for (item in scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.HAND ||
                    it.kind == TableItemKind.PILE && !(landscape && it.temp) }) {
                // TBL-009, TBL-145: in landscape the piles fit their bar row, at most 32 dp tall, and the Stack the room between the hands
                val barPile = landscape && item.zone != PlayZone.HAND && item.zone != PlayZone.STACK
                val pileScale = if (barPile) minOf(scale, .8f) else scale
                val fan = item.cardTransform
                // ZON-138: your landscape hand's fan keeps the hand's size, its cards partly below the screen's bottom
                val ownFan = landscape && item.zone == PlayZone.HAND && item.owner == f.a && fan != null
                if (ownFan) {
                    assertEquals(28f * scale, fan!!.width, .001f, item.id)
                    assertEquals(40f * scale, fan.height, .001f, item.id)
                } else if (fan != null) {
                    // ZON-001, ZON-125, ZON-126: the other player's hand is a fan in their row (in landscape in their top bar), its cards
                    // the piles' size (in landscape at most the bar row's) times FAN_CARD
                    assertTrue(item.owner != f.a, item.id)
                    val piles = if (landscape) minOf(scale, .8f) else scale
                    assertEquals(28f * piles * TablePresentation.FAN_CARD, fan.width, .001f, item.id)
                    assertEquals(40f * piles * TablePresentation.FAN_CARD, fan.height, .001f, item.id)
                } else if (landscape && item.zone == PlayZone.STACK) {
                    assertTrue(item.bounds.height <= 40f * scale + .001f && item.bounds.height + 24f <= scene.world!!.viewport.height + .001f, item.id)
                    assertEquals(item.bounds.height * .7f, item.bounds.width, .001f, item.id)
                } else {
                    assertEquals(28f * pileScale, item.bounds.width, .001f, item.id)
                    assertEquals(40f * pileScale, item.bounds.height, .001f, item.id)
                }
                val port = scene.viewports.first { it.id == item.viewport }.bounds
                if (ownFan) { if (item.bounds.y < height) assertTrue(item.bounds.y >= port.y, "${item.id}: ${item.bounds} / $port") }
                else assertTrue(item.bounds.y >= port.y && item.bounds.bottom <= port.bottom, "${item.id}: ${item.bounds} / $port")
            }
            val hands = scene.items.filter { it.kind == TableItemKind.HAND }
            for (panel in scene.cardPanels) {
                assertTrue(panel.bounds.right <= width)
                assertTrue(hands.all { it.bounds.intersection(panel.bounds) == null })
                for (row in panel.rows) {
                    assertEquals(28f * scale, row.bounds.width)
                    assertEquals(40f * scale, row.bounds.height)
                }
            }
            val stack = scene.items.single { it.kind == TableItemKind.PILE && it.zone == PlayZone.STACK }
            assertTrue(hands.all { hand -> stack.visible.all { it.intersection(hand.bounds) == null } },
                "Visible Stack fragments must not cover a hand")
        }
    }

}
