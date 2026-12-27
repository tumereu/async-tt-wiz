package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TBL-250, TBL-251, SYS-212, SYS-213 (owner, 2026-12-24): the battlefields' window: on which borders cards to pick glow out of view, how many each, and
 * where "Pan to show choices" pans the table to. */
class ChoiceWindowTest {
    /** 400 dp wide, from y 100 to y 600. */
    private val room = TableBounds(0f, 100f, 400f, 500f)
    private fun card(id: String, x: Float, y: Float) = ChoicePlaces(id, listOf(TableBounds(x, y, 28f, 40f)))
    private fun ChoiceWindow.counts(vararg cards: ChoicePlaces) = glows(cards.toList()).associate { it.side to it.count }

    // TBL-250
    @Test fun cardsOutOfViewCountAtTheBorderTheyLiePast() {
        val counts = ChoiceWindow(room).counts(card("seen", 200f, 300f), card("left", -60f, 300f), card("right", 420f, 300f),
            card("further right", 460f, 200f), card("above", 100f, 40f), card("below", 100f, 620f))
        assertEquals(mapOf<WindowSide, Int>(WindowSide.Left to 1, WindowSide.Right to 2, WindowSide.Top to 1, WindowSide.Bottom to 1), counts)
        assertEquals(emptyMap(), ChoiceWindow(room).counts(card("seen", 200f, 300f)), "nothing out of view, no glow")
    }

    // TBL-251: a card of which half shows is in view
    @Test fun aCardIsInViewWhileHalfOfItIs() {
        assertEquals(emptyMap(), ChoiceWindow(room).counts(card("half", -14f, 300f)))
        assertEquals(mapOf<WindowSide, Int>(WindowSide.Left to 1), ChoiceWindow(room).counts(card("less", -15f, 300f)))
    }

    // TBL-250, TBL-251: an open panel's top edge is the window's bottom border; hidden with its eye, the window is the whole table
    @Test fun anOpenPanelsTopEdgeIsTheBottomBorder() {
        val lands = arrayOf(card("a", 50f, 500f), card("b", 100f, 500f), card("c", 150f, 500f))
        val glow = ChoiceWindow(room, TableBounds(0f, 450f, 400f, 150f)).glows(lands.toList() + card("seen", 50f, 200f)).single()
        assertEquals(BorderGlow(WindowSide.Bottom, 3, listOf(TableBounds(0f, 450f, 400f, 0f)), TablePoint(200f, 450f)), glow)
        assertEquals(emptyMap(), ChoiceWindow(room).counts(*lands), "with the panel hidden they are in view")
        val below = ChoiceWindow(room).glows(listOf(card("below", 50f, 640f))).single()
        assertEquals(listOf(TableBounds(0f, 600f, 400f, 0f)), below.lines, "with the panel hidden the border is the table's own")
    }

    // TBL-250, TBL-251: in landscape a panel is narrower than the table: the border under it is its top edge, beside it the table's own
    @Test fun aNarrowPanelStepsTheBottomBorder() {
        val window = ChoiceWindow(TableBounds(0f, 50f, 900f, 300f), TableBounds(0f, 250f, 420f, 100f), cardHeight = 40f)
        val under = TableBounds(0f, 250f, 420f, 0f); val beside = TableBounds(420f, 350f, 480f, 0f)
        assertEquals(listOf(under), window.glows(listOf(card("under", 100f, 280f))).single().lines)
        assertEquals(listOf(beside), window.glows(listOf(card("below", 600f, 360f))).single().lines)
        val both = window.glows(listOf(card("under", 100f, 280f), card("below", 600f, 360f), card("below too", 700f, 360f))).single()
        val edge = PanelEdge(WindowSide.Left, TableBounds(420f, 250f, 0f, 100f))
        assertEquals(BorderGlow(WindowSide.Bottom, 3, listOf(under, beside), beside.center, around = listOf(edge)), both, "one count for the side, where most lie")
    }

    // TBL-250 (owner, 2026-12-25): cards behind a panel that leaves the table free beside it glow from each of its sides, but where the
    // Stack lies on one; a panel as wide as the table has only its top edge, and cards past the table's own border none of a panel's
    @Test fun thePanelGlowsOnEverySideTheTableShowsBeside() {
        val room = TableBounds(0f, 50f, 1100f, 700f)
        val strip = TableBounds(240f, 440f, 640f, 310f)
        val under = card("under", 500f, 600f)
        fun sides(window: ChoiceWindow, vararg cards: ChoicePlaces) = window.glows(cards.toList()).single().around
        val left = PanelEdge(WindowSide.Right, TableBounds(240f, 440f, 0f, 310f)); val right = PanelEdge(WindowSide.Left, TableBounds(880f, 440f, 0f, 310f))
        assertEquals(listOf(left, right), sides(ChoiceWindow(room, strip), under))
        assertEquals(listOf(left, right.copy(line = TableBounds(880f, 540f, 0f, 210f))),
            sides(ChoiceWindow(room, strip, covers = listOf(TableBounds(890f, 440f, 100f, 100f))), under), "the Stack beside it stays free")
        assertEquals(listOf(left.copy(line = TableBounds(240f, 440f, 0f, 200f)), right.copy(line = TableBounds(880f, 440f, 0f, 200f)),
            PanelEdge(WindowSide.Top, TableBounds(240f, 640f, 640f, 0f))), sides(ChoiceWindow(room, strip.copy(height = 200f)), under), "standing clear of the bottom")
        assertEquals(emptyList(), sides(ChoiceWindow(room, strip.copy(x = 0f, width = 1100f)), under))
        assertEquals(emptyList(), sides(ChoiceWindow(room, strip), card("below the panel", 500f, 760f)))
        assertEquals(emptyList(), sides(ChoiceWindow(room, strip), card("below the table", 100f, 760f)))
    }

    // TBL-250, WEB-080 (owner, 2026-12-27): under a centred overlay, which stands clear of every border, cards it covers glow from each of its sides; those
    // past the table's own bottom border from that border, also right below the panel; a card between the panel and the border is in view
    @Test fun aCentredPanelLeavesTheTablesOwnBottomBorder() {
        val room = TableBounds(0f, 0f, 1100f, 700f)
        val window = ChoiceWindow(room, TableBounds(300f, 200f, 500f, 300f))
        val covered = card("covered", 500f, 300f); val below = card("below", 500f, 720f)
        val sides = listOf(WindowSide.Right, WindowSide.Left, WindowSide.Top)
        assertEquals(emptyMap(), window.counts(card("under it", 500f, 600f)))
        window.glows(listOf(covered)).single().let { glow ->
            assertEquals(listOf(TableBounds(300f, 200f, 500f, 0f)), glow.lines)
            assertEquals(sides, glow.around.map { it.side })
        }
        window.glows(listOf(below)).single().let { glow ->
            assertEquals(WindowSide.Bottom to listOf(TableBounds(300f, 700f, 500f, 0f)), glow.side to glow.lines)
            assertEquals(emptyList(), glow.around)
        }
        window.glows(listOf(covered, below)).single().let { glow ->
            assertEquals(2 to 2, glow.count to glow.lines.size)
            assertEquals(sides, glow.around.map { it.side })
        }
    }

    // TBL-250, TBL-251: a tall panel in landscape, with less than a card's room above it, stands beside the window
    @Test fun aTallNarrowPanelsRightEdgeIsTheLeftBorder() {
        val window = ChoiceWindow(TableBounds(0f, 50f, 900f, 300f), TableBounds(0f, 60f, 420f, 290f), cardHeight = 40f)
        val glow = window.glows(listOf(card("under", 100f, 280f), card("seen", 500f, 200f))).single()
        assertEquals(BorderGlow(WindowSide.Left, 1, listOf(TableBounds(420f, 50f, 0f, 300f)), TablePoint(420f, 200f)), glow)
    }

    // TBL-250, TBL-251: a card under the Stack is out of view, at the border next to it; the glow leaves the Stack free
    @Test fun aCardUnderTheStackCountsAtTheBorderBesideIt() {
        val window = ChoiceWindow(room, covers = listOf(TableBounds(340f, 300f, 60f, 90f)))
        val glow = window.glows(listOf(card("under", 350f, 320f))).single()
        assertEquals(WindowSide.Right, glow.side)
        assertEquals(listOf(TableBounds(400f, 100f, 0f, 200f), TableBounds(400f, 390f, 0f, 210f)), glow.lines)
        assertEquals(TablePoint(400f, 495f), glow.badge)
    }

    // TBL-251: a card fighting is drawn in the combat band too: seen there it is in view
    @Test fun aCardDrawnTwiceIsInViewWhereEitherShows() {
        val twice = ChoicePlaces("fighter", listOf(TableBounds(100f, 700f, 28f, 40f), TableBounds(100f, 300f, 28f, 40f)))
        assertEquals(emptyMap(), ChoiceWindow(room).counts(twice))
        val gone = ChoicePlaces("fighter", listOf(TableBounds(100f, 700f, 28f, 40f), TableBounds(-40f, 300f, 28f, 40f)))
        assertEquals(mapOf<WindowSide, Int>(WindowSide.Left to 1), ChoiceWindow(room).counts(gone), "once, where it lies nearest")
    }

    // TBL-250, TBL-251
    @Test fun aPanelLeavingTheWindowNoHeightLeavesNoGlow() {
        assertEquals(emptyMap(), ChoiceWindow(room, TableBounds(0f, 110f, 400f, 490f)).counts(card("a", 50f, 500f)))
    }

    // TBL-250, TBL-168: on the desktop table the glow is drawn as much larger as its panels are, and reaches as much deeper
    @Test fun aLargerGlowReachesDeeperAndNeedsItsRoom() {
        val panel = TableBounds(0f, 130f, 400f, 470f)
        val under = listOf(card("a", 50f, 500f))
        assertEquals(1f, ChoiceWindow(room, panel).glows(under).single().scale)
        assertEquals(emptyList(), ChoiceWindow(room, panel, scale = DesktopTable.UI_SCALE).glows(under), "30 dp above the panel are too few")
        assertEquals(DesktopTable.UI_SCALE, ChoiceWindow(room, panel.copy(y = 135f), scale = DesktopTable.UI_SCALE).glows(under).single().scale)
    }

    /** Both players' two lands and three creatures, at the left of their rows, on the real table's layout; in landscape zoomed out to show
     * every row. */
    private val table = LiveTableFixture.play(hand = 3)
    private fun field(player: String) = cardsIn(player, PlayZone.BATTLEFIELD)
    private fun cardsIn(player: String, zone: PlayZone) =
        table.board.cards.filter { it.containerId == TableFixture.container(player, zone) }.map { it.id }.toSet()

    // TBL-250, TBL-251: only cards on the battlefields count (a hand card, a player or a pile is never out of their view), on the real table's
    // layouts, with a panel docked on your hand row; in landscape it stands at the left, 420 dp wide
    @Test fun onTheRealTableAPanelHidesYourCardsUnderIt() {
        val others = cardsIn("a", PlayZone.HAND) + "a" + "b"
        for (landscape in listOf(false, true)) {
            val scene = TableFixture.scene(table, landscape, TableLayoutState(camera = TableCamera(zoom = if (landscape) .8f else 1f)))
            val all = scene.choicePlaces(field("a") + field("b") + others)
            assertEquals(field("a") + field("b"), all.map { it.card }.toSet(), "landscape=$landscape")
            assertEquals(emptyList(), assertNotNull(ChoiceWindow.of(scene, emptyList())).glows(all), "all in view, landscape=$landscape")
            val dock = assertNotNull(handRow(scene, "a")).y
            val top = scene.items.filter { it.battlefieldCard && it.owner == "a" }.minOf { it.bounds.y }
            val window = assertNotNull(ChoiceWindow.of(scene, listOf(TableBounds(0f, top, if (landscape) 420f else 412f, dock - top))))
            val glow = window.glows(all).single()
            assertEquals(WindowSide.Bottom to 5, glow.side to glow.count, "landscape=$landscape: yours under the panel")
            assertEquals(top, glow.badge.y)
        }
    }

    // --- SYS-212: where the table pans to

    /** The table's content is wide and high enough to pan 400 dp each way; at the camera (0, 0) it lies as it is. */
    private val world = TableWorld(room, TableBounds(-400f, -400f, 1200f, 1300f))
    private val panel = TableBounds(0f, 450f, 400f, 150f)
    private fun ChoiceWindow.pan(vararg cards: ChoicePlaces, world: TableWorld = this@ChoiceWindowTest.world, camera: TableCamera = TableCamera()) =
        cameraShowing(cards.toList(), world, camera)
    /** Whether [this] shows in [window] once the table has panned from [from] to [to]. */
    private fun ChoicePlaces.shows(window: ChoiceWindow, to: TableCamera, from: TableCamera = TableCamera()) =
        window.shows(moved((from.x - to.x) * from.zoom, (from.y - to.y) * from.zoom))

    // SYS-212, SYS-213: the smallest pan that brings them all in, whole and clear of the border, the visible ones staying
    @Test fun theSmallestPanBringsTheHiddenCardsIntoView() {
        val to = ChoiceWindow(room, panel).pan(card("a", 50f, 480f), card("b", 100f, 480f), card("seen", 200f, 300f))
        assertEquals(TableCamera(0f, 480f + 40f + ChoiceWindow.MARGIN - 450f), to)
    }

    // SYS-212
    @Test fun nothingHiddenPansNothing() {
        assertNull(ChoiceWindow(room, panel).pan(card("seen", 200f, 300f)))
        assertNull(ChoiceWindow(room, panel).pan())
    }

    // SYS-212: a card in view now is never pushed out of it, even where that shows a hidden one only in part, or not at all
    @Test fun aCardInViewStaysInView() {
        val window = ChoiceWindow(room, panel)
        val seen = card("seen", 200f, 110f); val near = card("near", 50f, 440f)
        val to = assertNotNull(window.pan(seen, near))
        assertTrue(seen.shows(window, to) && near.shows(window, to), "$to")
        assertTrue(to.y < 11f, "no further than it takes: $to")
        assertNull(window.pan(seen, card("far", 50f, 560f)), "it could only come in with the other going")
        assertNotNull(window.pan(card("far", 50f, 560f)), "alone it comes in")
    }

    // SYS-212, SYS-213: with hidden cards on both sides, more than fit, the side with more of them wins; as many on each, the nearer
    @Test fun asManyAsCanBeAreShown() {
        val window = ChoiceWindow(room)
        val left = arrayOf(card("l1", -60f, 300f), card("l2", -100f, 300f))
        assertEquals(TableCamera(-100f - ChoiceWindow.MARGIN), window.pan(*left, card("r1", 430f, 300f)))
        assertEquals(TableCamera(430f + 28f + ChoiceWindow.MARGIN - 400f), window.pan(card("l2", -100f, 300f), card("r1", 430f, 300f)))
    }

    // SYS-213, TBL-015, SYS-150: within the usual bounds and an open panel's room
    @Test fun thePanStaysWithinTheTablesBounds() {
        val small = TableWorld(room, TableBounds(0f, 0f, 400f, 500f))
        val land = card("land", 100f, 540f)
        val window = ChoiceWindow(room, panel)
        assertNull(window.pan(land, world = small), "no room to pan without the panel's")
        val roomy = small.withBottomInset(150f)
        val to = assertNotNull(window.pan(land, world = roomy))
        assertEquals(TableCamera(0f, 540f + 40f + ChoiceWindow.MARGIN - 450f), to)
        assertEquals(roomy.clamp(to), to)
        // Where the bounds end before the card is whole, as far as they go
        val tight = small.withBottomInset(120f)
        assertEquals(TableCamera(0f, 120f), window.pan(land, world = tight))
    }

    // SYS-213: the zoom stays as it is
    @Test fun theZoomStays() {
        val camera = TableCamera(10f, 20f, 1.5f)
        val to = assertNotNull(ChoiceWindow(room, panel).pan(card("a", 50f, 480f), camera = camera))
        assertEquals(1.5f, to.zoom)
        assertEquals(10f, to.x, .01f)
        assertEquals(20f + 76f / 1.5f, to.y, .01f)
    }

    // SYS-212, SYS-213, TBL-251: out from under the Stack the shortest way
    @Test fun aCardUnderTheStackComesOutFromUnderIt() {
        val window = ChoiceWindow(room, covers = listOf(TableBounds(340f, 300f, 60f, 90f)))
        assertEquals(TableCamera(350f + 28f + ChoiceWindow.MARGIN - 340f), window.pan(card("under", 350f, 320f)))
    }

    // SYS-212, SYS-213, SYS-150: on the real table's layouts, your cards under a panel on your hand row (zoomed in, also past the table's left edge) come
    // into view above it, within the bounds with the panel's room
    @Test fun onTheRealTableYourCardsComeUpAboveThePanel() {
        val mine = field("a")
        for (landscape in listOf(false, true)) for (zoom in listOf(1f, 1.5f)) {
            fun scene(camera: TableCamera) = TableFixture.scene(table, landscape, TableLayoutState(camera = camera))
            val before = scene(TableCamera(zoom = zoom))
            val dock = assertNotNull(handRow(before, "a")).y
            // As high as your front row at least, so it covers your cards
            val height = maxOf(120f, dock - before.items.filter { it.battlefieldCard && it.owner == "a" }.minOf { it.bounds.y })
            val panel = TableBounds(0f, dock - height, if (landscape) 420f else 412f, height)
            val window = assertNotNull(ChoiceWindow.of(before, listOf(panel)))
            assertEquals(5, window.hidden(before.choicePlaces(mine)).values.sumOf { it.size }, "all out of view, landscape=$landscape at $zoom")
            val bounds = assertNotNull(before.world).withBottomInset(height)
            val to = assertNotNull(window.cameraShowing(before.choicePlaces(mine), bounds, before.camera), "landscape=$landscape at $zoom")
            assertEquals(bounds.clamp(to), to)
            val after = scene(to)
            assertEquals(emptyMap(), assertNotNull(ChoiceWindow.of(after, listOf(panel))).hidden(after.choicePlaces(mine)),
                "all in view after the pan, landscape=$landscape at $zoom")
        }
    }
}
