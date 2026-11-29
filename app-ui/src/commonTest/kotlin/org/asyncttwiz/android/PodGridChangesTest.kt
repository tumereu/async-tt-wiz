package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.PodGridView as GridViewData
import kotlin.test.Test
import kotlin.test.assertEquals

/** DRF-326: the Grid screen's transitions between two views of a draft, which it animates and logs. */
class PodGridChangesTest {
    private val cards = List(9) { DraftCopy("c$it", "d$it") }
    private fun grid(number: Int, current: String?, finished: Boolean = false, refilled: Boolean = false) =
        GridPublicBoard("g$number", number, if (finished) List(9) { null } else cards, current, 1, finished,
            cards.mapIndexed { index, copy -> GridPublicSlot(copy, refill = refilled && index < 3) })
    private fun pick(player: String, number: Int, row: Int = 0) =
        GridPublicPickLog(player, "g$number", GridLine(GridLineType.ROW, row), cards.take(3), emptyList())
    private fun view(open: List<GridPublicBoard>, head: Int?, log: List<GridPublicPickLog> = emptyList(),
        finished: List<GridPublicBoard> = emptyList()) = GridViewData(
        GridPublicView(1, 6, false, listOf("alice", "bob", "carol"), open, log, finished),
        GridPrivateView("alice", emptyList(), head?.let { "g$it" }, queue = listOfNotNull(head?.let { "g$it" }), round = 1, rounds = 6))

    // DRF-295: your pick taken with a next grid queued: it goes to its place as the next rises into the pick spot
    @Test fun aPickWithTheNextGridQueued() {
        val before = view(listOf(grid(1, "alice"), grid(2, "alice")), head = 1)
        val after = view(listOf(grid(1, "bob"), grid(2, "alice")), head = 2, log = listOf(pick("alice", 1)))
        assertEquals(listOf(PodGridChange.PickTaken(1, next = 2), PodGridChange.Picked(1, "alice")), podGridChanges(before, after))
    }

    // DRF-327: the last grid queued for you: no next, the waiting text fades in
    @Test fun aPickOfTheLastQueuedGrid() {
        val before = view(listOf(grid(1, "alice"), grid(2, "bob")), head = 1)
        val after = view(listOf(grid(1, "bob"), grid(2, "bob")), head = null, log = listOf(pick("alice", 1)))
        assertEquals(listOf(PodGridChange.PickTaken(1, next = null), PodGridChange.Picked(1, "alice")), podGridChanges(before, after))
    }

    // DRF-328, DRF-329: a grid reaching your pick while you wait, with the pick that sent it to you
    @Test fun aGridReachingYourPick() {
        val before = view(listOf(grid(1, "bob")), head = null)
        val after = view(listOf(grid(1, "alice")), head = 1, log = listOf(pick("bob", 1)))
        assertEquals(listOf(PodGridChange.PickReached(1), PodGridChange.Picked(1, "bob")), podGridChanges(before, after))
    }

    // DRF-329: another player's pick on a grid you see; the same view again changes nothing
    @Test fun anotherPlayersPick() {
        val before = view(listOf(grid(1, "alice"), grid(2, "bob")), head = 1, log = listOf(pick("carol", 2)))
        val after = view(listOf(grid(1, "alice"), grid(2, "carol")), head = 1, log = listOf(pick("carol", 2), pick("bob", 2, row = 1)))
        assertEquals(listOf(PodGridChange.Picked(2, "bob")), podGridChanges(before, after))
        assertEquals(emptyList(), podGridChanges(after, after))
    }

    // DRF-330: the first pick of a grid for three refills its line: an After refill board
    @Test fun aRefill() {
        val before = view(listOf(grid(1, "alice"), grid(2, "bob")), head = 1)
        val after = view(listOf(grid(1, "alice"), grid(2, "carol", refilled = true)), head = 1, log = listOf(pick("bob", 2)))
        assertEquals(listOf(PodGridChange.Picked(2, "bob"), PodGridChange.Refilled(2)), podGridChanges(before, after))
    }

    // DRF-331, DRF-332: the last pick of a grid finishes it; a new round's grids open with it
    @Test fun aGridFinishingAndANewRoundOpening() {
        val before = view(listOf(grid(1, "carol")), head = null, log = listOf(pick("alice", 1), pick("bob", 1, row = 1)))
        val after = view(listOf(grid(3, "bob"), grid(2, "alice")), head = 2,
            log = before.publicView.log + pick("carol", 1, row = 2) + pick("bob", 3), finished = listOf(grid(1, null, finished = true)))
        assertEquals(listOf(PodGridChange.PickReached(2), PodGridChange.Opened(2), PodGridChange.Opened(3),
            PodGridChange.Picked(1, "carol"), PodGridChange.Finished(1)), podGridChanges(before, after))
    }

    // DRF-326: what the log says of each
    @Test fun theLogTellsEachChange() {
        val names: (String) -> String = { if (it == "alice") "you" else it.replaceFirstChar(Char::uppercase) }
        assertEquals("grid 1 picked: it goes to its place, fading out and back in, as grid 2 slides up into your pick",
            PodGridChange.PickTaken(1, 2).describe(names))
        assertEquals("grid 1 picked, your last queued: it goes to its place as the waiting text fades in",
            PodGridChange.PickTaken(1, null).describe(names))
        assertEquals("Bob picked on grid 2: the band and avatars fade in", PodGridChange.Picked(2, "bob").describe(names))
    }
}
