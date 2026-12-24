package org.asyncttwiz.android

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SYS-212, SYS-213, SYS-214 (owner, 2026-12-24): "Pan to show choices": when the table pans by itself, when it pans back, and how your own moves win. */
class ChoicePanTest {
    private val start = TableCamera(10f, 20f)
    private val first = TableCamera(10f, 90f)
    private val second = TableCamera(60f, 90f)

    // SYS-212, SYS-213, SYS-214: a pan as the choice opens and as its cards change, none back between them; back to before the first once it closes
    @Test fun itPansForEachStepAndBackOnceTheChoiceCloses() {
        val pan = ChoicePan()
        assertNull(pan.step(null, emptySet(), start) { error("nothing to look for") })
        assertEquals(TablePan.Show(first), pan.step("cast", setOf("a", "b"), start) { first })
        assertNull(pan.step("cast", setOf("a", "b"), first) { error("looked for already") }, "the same cards: nothing more")
        assertNull(pan.step("cast", emptySet(), first) { null }, "its next step isn't worked out yet: it stays")
        assertEquals(TablePan.Show(second), pan.step("cast", setOf("c"), first) { second })
        assertEquals(TablePan.Back(start), pan.step(null, emptySet(), second) { error("nothing to look for") })
        assertNull(pan.step(null, emptySet(), start) { error("nothing to look for") }, "once")
    }

    // SYS-212, SYS-214
    @Test fun withEverythingInViewNothingPansNorBack() {
        val pan = ChoicePan()
        assertNull(pan.step("cast", setOf("a"), start) { null })
        assertNull(pan.step(null, emptySet(), start) { null })
    }

    // SYS-214: once you move the table yourself it pans no more for that choice, and not back; the next choice starts from there
    @Test fun yourOwnPanWins() {
        val pan = ChoicePan()
        pan.step("cast", setOf("a"), start) { first }
        pan.moved(); pan.moved()
        val mine = TableCamera(-40f, 0f)
        assertNull(pan.step("cast", setOf("b"), mine) { error("no more pans for it") })
        assertNull(pan.step(null, emptySet(), mine) { null }, "not back")
        assertEquals(TablePan.Show(second), pan.step("another", setOf("c"), mine) { second })
        assertEquals(TablePan.Back(mine), pan.step(null, emptySet(), second) { null })
    }

    // SYS-214: moved before the table ever panned for the choice, your pan wins just the same
    @Test fun yourOwnPanBeforeAnyOfItsPansWins() {
        val pan = ChoicePan()
        pan.step("cast", setOf("a"), start) { null }
        pan.moved()
        assertNull(pan.step("cast", setOf("b"), start) { error("no more pans for it") })
        assertNull(pan.step(null, emptySet(), start) { null })
        // With no choice open your pans are nobody's business
        pan.moved()
        assertEquals(TablePan.Show(first), pan.step("another", setOf("a"), start) { first })
    }

    // SYS-214: a choice following at once (one trigger's targets, then the next's) goes back to where you had the table before both
    @Test fun aChoiceFollowingAtOnceKeepsWhereToGoBackTo() {
        val pan = ChoicePan()
        pan.step("trigger 1", setOf("a"), start) { first }
        assertEquals(TablePan.Show(second), pan.step("trigger 2", setOf("a"), first) { second }, "the same cards, but another choice")
        assertEquals(TablePan.Back(start), pan.step(null, emptySet(), second) { null })
    }

    // SYS-214: a choice opening while the table still pans back goes back to the same place: it is taken as where the table is going
    @Test fun aChoiceOpeningDuringThePanBackGoesBackToTheSamePlace() {
        val table = Table(world, first)
        table.gestures.glideTo(first, TableCamera(8f, 18f), start, 100)
        table.frames(5, 0)
        assertTrue(table.cameras.last() != start, "on its way")
        val pan = ChoicePan()
        assertEquals(TablePan.Show(second), pan.step("trigger", setOf("b"), assertNotNull(table.gestures.headingEnd)) { second })
        assertEquals(TablePan.Back(start), pan.step(null, emptySet(), second) { null })
    }

    // SYS-212, SYS-214: turned off, nothing is remembered: the table stays where it is
    @Test fun turnedOffItForgets() {
        val pan = ChoicePan()
        pan.step("cast", setOf("a"), start) { first }
        pan.forget()
        assertNull(pan.step(null, emptySet(), first) { null })
    }

    // --- The table's own pan, among the gestures

    private val world = TableWorld(TableBounds(0f, 0f, 400f, 400f), TableBounds(-400f, -400f, 1200f, 1200f))
    private class Table(world: TableWorld, camera: TableCamera = TableCamera()) {
        val events = mutableListOf<TableIntent>()
        var moves = 0
        val gestures = TableGestureCoordinator(events::add).also { g ->
            g.onNavigate = { moves++ }
            g.update(TableScene(emptyList(), emptyList(), world = world, camera = camera), true)
        }
        val cameras get() = events.filterIsInstance<TableIntent.Camera>().map { it.camera }
        /** [count] frames 10 ms apart from [time] on; the time of the next. */
        fun frames(count: Int, time: Long, held: Boolean = false): Long { repeat(count) { gestures.glide(time + it * 10L, held) }; return time + count * 10L }
    }

    // SYS-213, TBL-038: it slows down towards where it goes, never past it, and ends there; nobody moved the table
    @Test fun theTableGlidesToWhereItPans() {
        val table = Table(world)
        table.gestures.glideTo(TableCamera(), TableCamera(0f, 100f), TableCamera(0f, 100f), 100)
        assertEquals(TableCamera(0f, 100f), table.gestures.heading)
        table.frames(30, 5_000)
        val ys = table.cameras.map { it.y }
        assertEquals(100f, ys.last())
        assertEquals(ys.sorted(), ys)
        val steps = (listOf(0f) + ys).zipWithNext { a, b -> b - a }
        assertTrue(steps.zipWithNext().all { (a, b) -> b <= a + .01f }, "slowing down: $steps")
        assertFalse(table.gestures.gliding)
        assertNull(table.gestures.heading)
        assertEquals(table.cameras.last(), table.gestures.glidedTo)
        assertEquals(0, table.moves)
    }

    // SYS-213, SYS-214: a finger down stops it where it is; a tap lets it go on to the end
    @Test fun aTapOnlyHoldsItWhileTheFingerIsDown() {
        val table = Table(world)
        table.gestures.glideTo(TableCamera(), TableCamera(0f, 100f), TableCamera(0f, 100f), 100)
        var time = table.frames(5, 0)
        val count = table.cameras.size
        assertTrue(count > 0)
        table.gestures.down(TablePoint(200f, 200f), 60)
        time = table.frames(20, time)
        assertEquals(count, table.cameras.size, "still under the finger")
        table.gestures.up(TablePoint(200f, 200f), 100)
        table.frames(30, time)
        assertEquals(TableCamera(0f, 100f), table.cameras.last())
        assertEquals(0, table.moves)
    }

    // SYS-214: your own pan wins at once, from where the table is
    @Test fun yourPanEndsItWhereItIs() {
        val table = Table(world)
        table.gestures.glideTo(TableCamera(), TableCamera(0f, 100f), TableCamera(0f, 100f), 100)
        val time = table.frames(6, 0)
        val at = table.cameras.last()
        assertTrue(at.y > 0f && at.y < 100f, "$at")
        table.gestures.down(TablePoint(200f, 200f), 60); table.gestures.move(TablePoint(230f, 200f), 80)
        assertEquals(at.x - 30f, table.cameras.last().x, .01f)
        assertEquals(at.y, table.cameras.last().y, .01f)
        table.gestures.up(TablePoint(230f, 200f), 90)
        val count = table.cameras.size
        table.frames(30, time)
        assertEquals(count, table.cameras.size, "it doesn't go on")
        assertTrue(table.moves > 0)
        // So does a zoom or a fit
        table.gestures.glideTo(table.cameras.last(), TableCamera(), TableCamera(), 100)
        table.gestures.fit()
        assertFalse(table.gestures.gliding)
    }

    // SYS-213, TBL-038: it waits for cards in flight, and until they have lain still for a few frames
    @Test fun itWaitsWhileCardsFly() {
        val table = Table(world)
        table.gestures.glideTo(TableCamera(), TableCamera(0f, 100f), TableCamera(0f, 100f), 100)
        var time = table.frames(5, 0)
        val count = table.cameras.size
        time = table.frames(40, time, held = true)
        time = table.frames(2, time)
        time = table.frames(5, time, held = true)
        assertEquals(count, table.cameras.size, "nor in the moment between two boards")
        val before = table.cameras.last().y
        table.frames(6, time)
        assertTrue(table.cameras.last().y in before..99f, "on from where it was: ${table.cameras.last()}")
        table.frames(30, time + 60)
        assertEquals(TableCamera(0f, 100f), table.cameras.last())
    }

    // SYS-214, TBL-121: a table you never moved is left as one: in landscape it still opens on the whole table
    @Test fun goingBackLeavesAnUntouchedTableUntouched() {
        val table = Table(world, TableCamera(0f, 100f, .8f))
        table.gestures.glideTo(TableCamera(0f, 100f, .8f), TableCamera(0f, 5f, .8f), TableCamera(), 100)
        table.frames(5, 0)
        assertTrue(table.cameras.all { it.zoom == .8f })
        // The table made anew meanwhile: it is there at once
        table.gestures.finishGlide()
        assertEquals(TableCamera(), table.cameras.last())
        assertFalse(table.gestures.gliding)
    }

    // SYS-213, TBL-038, TBL-040: a board coming while the table pans by itself animates its cards; the pan's own steps, and any move of
    // yours, jump as before
    @Test fun aBoardComingWhileTheTablePansStillAnimates() {
        val scene = TableScene(emptyList(), emptyList())
        val board = Any(); val next = Any()
        fun laid(camera: TableCamera, inputs: Any) = LaidScene(scene, TableLayoutState(camera = camera), 412.dp to 820.dp, inputs)
        fun step(camera: TableCamera, inputs: Any, glided: Boolean) = LaidBefore(laid(TableCamera(), board)).next(laid(camera, inputs), glided)
        val moved = TableCamera(0f, 8f)
        step(moved, board, glided = true).let { assertTrue(it.navigation && it.cameraOnly, "a step of the pan alone") }
        step(moved, next, glided = true).let { assertFalse(it.navigation || it.cameraOnly || it.raiseOnly, "a board with it") }
        step(moved, next, glided = false).let { assertTrue(it.navigation, "a board with your own pan") }
        step(TableCamera(), next, glided = false).let { assertFalse(it.navigation, "a board alone") }
    }

    // TBL-251, SYS-150, WEB-019: the open panels as the window follows them: hidden with its eye one covers nothing, though the table still pans by its height
    // (SYS-150); a centred overlay takes the table's input while it shows (WEB-019)
    @Test fun openPanelsTellWhereTheyStand() {
        val panels = DockedPanels()
        val bar = DockedPanel(panels)
        assertTrue(panels.open.isEmpty())
        bar.hidden(false)
        assertTrue(panels.open.isEmpty(), "not measured yet")
        val at = TableBounds(0f, 500f, 412f, 100f)
        bar.stands(at)
        assertEquals(listOf(at), panels.covering)
        bar.hidden(true); bar.stands(TableBounds(0f, 548f, 412f, 52f))
        assertEquals(emptyList(), panels.covering)
        assertEquals(1, panels.open.size, "still open")
        assertEquals(52f, panels.height)
        bar.hidden(false); bar.stands(at)
        val overlay = DockedPanel(panels)
        overlay.overlay(blocks = true)
        assertTrue(panels.blocking)
        overlay.overlay(blocks = false)
        assertFalse(panels.blocking)
        overlay.closed(); bar.closed(); bar.hidden(false)
        assertTrue(panels.open.isEmpty(), "gone, whatever its content still says as it leaves")
        assertEquals(0f, panels.height)
    }
}
