package org.asyncttwiz.android

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.PodGridView as GridViewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PodGridViewTest {
    @get:Rule val compose = createComposeRule()
    private val alice = AccountIdentity("alice", "Alice")
    private val bob = AccountIdentity("bob", "Bob")
    private val cards = List(9) { DraftCopy("copy-$it", "definition-$it") }
    private val definitions = cards.associate { it.definition to CardDefinition("Card ${it.id.last()}", listOf(DefinitionFace("face", "Card ${it.id.last()}"))) }
    private val board = GridPublicBoard("grid-0", 1, cards, alice.accountId, 1, false, cards.map { GridPublicSlot(it) })
    private val mine = GridPrivateView(alice.accountId, emptyList(), board.id, round = 1, rounds = 9)
    /** The live board with [positions], each card in its slot. */
    private fun GridPublicBoard.placed(positions: List<DraftCopy?>) = copy(positions = positions, slots = positions.map { GridPublicSlot(it) })
    private val initial = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), listOf(board), emptyList()), mine)

    private fun show(view: () -> GridViewData = { initial }, busy: () -> Boolean = { false },
        onConfirm: (String, GridLineType, Int) -> Unit = { _, _, _ -> }) {
        compose.setContent { ScreenTheme {
            PodGridView(view(), 18, definitions, listOf(alice, bob), busy(), onConfirm)
        } }
    }

    private fun slot(index: Int) = compose.onNodeWithTag("pod-grid-grid-0-slot-$index")
    private fun assertHighlighted(index: Int, selected: Boolean) = slot(index).assert(
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (selected) "Highlighted" else "Unselected"))

    @Test fun onlyNonemptyLinesAreSelectableAndHighlightUsesRowMajorPositions() {
        val sparse = board.copy(positions = List(9) { if (it == 4) cards[it] else null })
        val rules = PodGridRules(sparse, mine)
        for (type in GridLineType.entries) for (index in -1..3) {
            assertEquals(index == 1, rules.canSelect(GridLine(type, index)))
        }
        val row = GridLine(GridLineType.ROW, 1)
        assertEquals(listOf(3, 4, 5), rules.positions(row))
        assertEquals(listOf(1, 4, 7), rules.positions(GridLine(GridLineType.COLUMN, 1)))
        assertTrue(rules.highlighted(3, row)) // Includes the gap, without awarding it.
        assertFalse(rules.highlighted(0, row))
        assertFalse(rules.highlighted(4, null))
        assertFalse(PodGridRules(sparse.copy(currentPlayer = "bob"), mine).canSelect(row))
        assertFalse(PodGridRules(sparse.copy(id = "later"), mine).canSelect(row))
    }

    // DRF-083
    @Test fun arrowsHighlightLinesAndConfirmSendsGridLineWithoutChangingBoard() {
        var confirmed: Triple<String, GridLineType, Int>? = null
        show(onConfirm = { grid, line, index -> confirmed = Triple(grid, line, index) })
        compose.onNodeWithText("Your pick · Grid 1/18").assertIsDisplayed()
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Select row 2").performClick().assertIsSelected()
        repeat(9) { assertHighlighted(it, it in 3..5) }
        compose.onNodeWithContentDescription("Select column 3").performClick().assertIsSelected()
        repeat(9) { assertHighlighted(it, it % 3 == 2) }
        compose.onNodeWithText("Confirm").assertIsEnabled().performClick()
        assertEquals(Triple("grid-0", GridLineType.COLUMN, 2), confirmed)
        repeat(9) { slot(it).assertExists() }
    }

    // DRF-293, DRF-083 (owner, 2026-11-21): in Grid, with Auto on beside Confirm, tapping a line's arrow takes that line at once,
    // as Confirm would; Auto starts off, and with it off a tap only tints the line
    @Test fun autoTakesTheLineWhoseArrowIsTapped() {
        val confirmed = mutableListOf<Triple<String, GridLineType, Int>>()
        show(onConfirm = { grid, line, index -> confirmed += Triple(grid, line, index) })
        compose.onNodeWithContentDescription("Select row 1").performClick()
        compose.runOnIdle { assertTrue(confirmed.isEmpty(), "Auto off: a tap only selects: $confirmed") }
        compose.onNodeWithTag("pod-pick-autoconfirm").assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertTrue(confirmed.isEmpty(), "turning Auto on over a chosen line sends nothing: $confirmed") }
        compose.onNodeWithTag("pod-grid-confirm").assertIsEnabled()
        compose.onNodeWithContentDescription("Select column 2").performClick()
        compose.runOnIdle { assertEquals(listOf(Triple("grid-0", GridLineType.COLUMN, 1)), confirmed) }
        assertTrue("Autoconfirm on grid 1 (grid-0): column 2 tapped, taking it" in AppLog.text())
    }

    // DRF-293: while a pick is being sent the arrows are off, so Auto sends nothing more
    @Test fun autoSendsNothingWhileBusy() {
        var busy by mutableStateOf(false)
        val confirmed = mutableListOf<Triple<String, GridLineType, Int>>()
        show(busy = { busy }, onConfirm = { grid, line, index -> confirmed += Triple(grid, line, index) })
        compose.onNodeWithTag("pod-pick-autoconfirm").performClick().assertIsOn()
        compose.runOnIdle { busy = true }
        compose.onNodeWithContentDescription("Select row 2").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertTrue(confirmed.isEmpty(), "$confirmed") }
    }

    // DRF-293, DRF-294 (owner, 2026-11-21): the draft's own Auto toggle (kept by the pod screen) is shown and changed through it;
    // Confirm is yellow with its shine while it is on, Auto the narrow tip at its right end, the two filling a full-width row
    @Test fun autoToggleFollowsTheDraftsValue() {
        var auto by mutableStateOf(true)
        val confirmed = mutableListOf<GridLineType>()
        compose.setContent { ScreenTheme {
            PodGridView(initial, 18, definitions, listOf(alice, bob), false, { _, line, _ -> confirmed += line },
                autoconfirm = auto, onAutoconfirm = { auto = it })
        } }
        val row = compose.onNodeWithTag("pod-pick-confirm-row").getUnclippedBoundsInRoot()
        val toggle = compose.onNodeWithTag("pod-pick-autoconfirm").assertIsOn().getUnclippedBoundsInRoot()
        val confirm = compose.onNodeWithTag("pod-grid-confirm").getUnclippedBoundsInRoot()
        assertEquals(row.left, confirm.left)
        assertEquals(row.right, toggle.right)
        assertTrue(confirm.right < toggle.left && toggle.left - confirm.right < 2.dp, "Auto right after Confirm: $confirm, $toggle")
        assertTrue(toggle.right - toggle.left < (row.right - row.left) * .2f, "Auto is narrow: $toggle")
        compose.onNodeWithContentDescription("Select row 3").performClick()
        compose.runOnIdle { assertEquals(listOf(GridLineType.ROW), confirmed) }
        compose.onNodeWithTag("pod-pick-autoconfirm").performClick().assertIsOff()
        compose.runOnIdle { assertFalse(auto) }
        compose.onNodeWithContentDescription("Select row 2").performClick()
        compose.runOnIdle { assertEquals(listOf(GridLineType.ROW), confirmed) }
    }

    @Test fun emptySlotsKeepGeometryAndEmptyLinesHaveDisabledArrows() {
        val positions = cards.mapIndexed { index, copy -> if (index < 3) null else copy }
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = listOf(board.placed(positions)))) })
        compose.onNodeWithContentDescription("Select row 1").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Select row 2").assertIsEnabled()
        compose.onNodeWithContentDescription("Select column 1").assertIsEnabled()
        val empty = slot(0).fetchSemanticsNode().boundsInRoot
        val occupied = slot(3).fetchSemanticsNode().boundsInRoot
        assertEquals(empty.width, occupied.width)
        assertEquals(empty.height, occupied.height)
        compose.onAllNodesWithContentDescription("Empty slot").assertCountEquals(3)
    }

    // DRF-081, DRF-082, DRF-083
    @Test fun yourPickComesFirstThenOtherOpenGridsThenFinishedOnesWithArrowsOnlyOnYourPick() {
        var busy by mutableStateOf(false)
        val later = board.copy(id = "later", number = 2)
        val waiting = board.copy(id = "waiting", number = 3, currentPlayer = "bob")
        val done = board.copy(id = "done", number = 4, positions = List(9) { null }, currentPlayer = null, finished = true,
            slots = List(9) { GridPublicSlot(null) })
        val older = done.copy(id = "older", number = 5)
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = listOf(waiting, later, board),
            finishedGrids = listOf(done, older)), mine = mine.copy(queue = listOf(board.id, later.id))) }, busy = { busy })
        val headers = listOf("Your pick · Grid 1/18", "Your pick next · Grid 2/18", "Waiting for Bob · Grid 3/18",
            "Finished · Grid 4/18", "Finished · Grid 5/18")
        val tops = headers.map { compose.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Select column 3").assertCountEquals(1)
        compose.onNodeWithTag("pod-grid-later-slot-0").assertExists()
        compose.onNodeWithContentDescription("Select row 1").performClick()
        compose.runOnIdle { busy = true }
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Select row 2").assertIsNotEnabled()
        assertHighlighted(3, false)
    }

    // DRF-325 (owner, 2026-11-29: "grids waiting for my opponent render larger"): your pick, your pick next, a grid waiting for
    // Bob, a finished one and both boards of a refilled grid have cards of one size, lined up column by column
    @Test fun everyGridsCardsAreTheSameSize() {
        val refills = List(3) { DraftCopy("refill-$it", "definition-$it") }
        val refilled = board.copy(id = "refilled", number = 5, currentPlayer = "bob", positions = refills + cards.drop(3),
            slots = (refills + cards.drop(3)).mapIndexed { index, copy -> GridPublicSlot(copy, refill = index < 3) })
        val log = listOf(GridPublicPickLog("alice", "refilled", GridLine(GridLineType.ROW, 0), cards.take(3), emptyList()))
        val next = board.copy(id = "next", number = 2)
        val waiting = board.copy(id = "waiting", number = 3, currentPlayer = "bob")
        val done = board.copy(id = "done", number = 4, positions = List(9) { null }, currentPlayer = null, finished = true)
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = listOf(board, next, waiting, refilled), log = log,
            finishedGrids = listOf(done)), mine = mine.copy(queue = listOf(board.id, next.id))) })
        val picking = slot(4).getUnclippedBoundsInRoot()
        listOf("next", "waiting", "done", "refilled", "refilled-stage0").forEach { grid ->
            val other = compose.onNodeWithTag("pod-grid-$grid-slot-4").getUnclippedBoundsInRoot()
            assertEquals(picking.width.value, other.width.value, 0.01f, "card width in $grid")
            assertEquals(picking.height.value, other.height.value, 0.01f, "card height in $grid")
            assertEquals(picking.left.value, other.left.value, 0.01f, "card place in $grid")
        }
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(1)
    }

    /** Alice picked row 1 of grid 1, which went on to Bob; grid 2 is now her pick ([next]), or nothing is ([next] false). */
    private fun afterPick(next: Boolean): GridViewData {
        val picked = board.copy(currentPlayer = "bob", positions = List(3) { null } + cards.drop(3),
            slots = cards.mapIndexed { index, copy -> GridPublicSlot(copy, "alice".takeIf { index < 3 }) })
        val later = board.copy(id = "later", number = 2)
        val log = listOf(GridPublicPickLog("alice", board.id, GridLine(GridLineType.ROW, 0), cards.take(3), emptyList()))
        return initial.copy(publicView = initial.publicView.copy(grids = listOfNotNull(picked, later.takeIf { next }), log = log),
            mine = mine.copy(headGridId = if (next) later.id else null, queue = listOfNotNull(later.id.takeIf { next })))
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    // DRF-295, DRF-326 (owner, 2026-11-21 and 2026-11-29): after your pick, when your next grid is there, it slides up from
    // underneath into the pick spot in PodGridSwapMillis while the grid you picked from slides on to its place below it, nothing
    // jumping; the log says so
    @Test fun theNextGridSlidesUpWhileThePickedOneGoesToItsPlace() {
        var view by mutableStateOf(initial.copy(publicView = initial.publicView.copy(grids = listOf(board, board.copy(id = "later", number = 2))),
            mine = mine.copy(queue = listOf(board.id, "later"))))
        show(view = { view })
        compose.onNodeWithContentDescription("Select row 1").performClick()
        val top = top("Your pick · Grid 1/18")
        val below = top("Your pick next · Grid 2/18")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { view = afterPick(next = true) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        val start = top("Your pick · Grid 2/18")
        assertEquals(below, start, 2f, "the next grid starts where it was")
        assertEquals(top, top("Waiting for Bob · Grid 1/18"), 2f, "the picked grid starts where it was")
        compose.mainClock.advanceTimeBy(PodGridSwapMillis / 2L)
        val middle = top("Your pick · Grid 2/18")
        assertTrue(middle > top && middle < start, "sliding up: $top < $middle < $start")
        val passing = top("Waiting for Bob · Grid 1/18")
        assertTrue(passing > top && passing < below, "the picked grid sliding down: $top < $passing < $below")
        compose.mainClock.advanceTimeBy(PodGridSwapMillis.toLong())
        assertEquals(top, top("Your pick · Grid 2/18"), 1f)
        assertEquals(below, top("Waiting for Bob · Grid 1/18"), 1f, "the picked grid in its place below")
        assertTrue("Grid screen: grid 1 picked: it goes to its place, fading out and back in, as grid 2 slides up into your pick; " +
            "you picked on grid 1: the band and avatars fade in" in AppLog.text(), AppLog.text())
    }

    // DRF-327, DRF-326: no next grid to pick from: the picked grid slides down to its place under the waiting text, which fades in
    @Test fun theLastQueuedPickSlidesDownUnderTheWaitingText() {
        var view by mutableStateOf(initial)
        show(view = { view })
        val top = top("Your pick · Grid 1/18")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { view = afterPick(next = false) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Waiting for other players").assertExists()
        assertEquals(top, top("Waiting for Bob · Grid 1/18"), 2f, "the grid starts where it was")
        compose.mainClock.advanceTimeBy(PodGridSwapMillis * 2L)
        val end = top("Waiting for Bob · Grid 1/18")
        assertTrue(end > top + 10f, "below the waiting text: $top, $end")
        assertTrue(top("Waiting for other players") < end)
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(0)
        compose.onNodeWithTag("pod-grid-grid-0-slot-0").assertExists()
        assertTrue("grid 1 picked, your last queued: it goes to its place as the waiting text fades in" in AppLog.text())
    }

    // DRF-328, DRF-326: a grid reaching your pick slides up into the pick spot while the waiting text fades out where it was
    @Test fun aGridReachingYourPickSlidesUpAsTheWaitingTextFadesOut() {
        val waitingBoard = board.copy(currentPlayer = "bob")
        var view by mutableStateOf(initial.copy(publicView = initial.publicView.copy(grids = listOf(waitingBoard)), mine = mine.copy(headGridId = null)))
        show(view = { view })
        val waitingAt = top("Waiting for Bob · Grid 1/18")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { view = initial }
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("pod-waiting-leaving").assertExists()
        assertEquals(waitingAt, top("Your pick · Grid 1/18"), 2f, "the grid starts where it was")
        compose.mainClock.advanceTimeBy(PodGridSwapMillis * 2L)
        compose.onNodeWithTag("pod-waiting-leaving").assertDoesNotExist()
        assertTrue(top("Your pick · Grid 1/18") < waitingAt - 10f, "risen into the pick spot")
        compose.onNodeWithContentDescription("Select row 1").assertIsEnabled()
    }

    @Test fun waitingShowsAllOpenBoardsReadOnlyWithoutBuildShortcutAndStillPreviews() {
        val waitingBoard = board.copy(currentPlayer = "bob")
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = listOf(waitingBoard, waitingBoard.copy(id = "later", number = 2))),
            mine = mine.copy(headGridId = null)) })
        compose.onNodeWithText("Waiting for other players").assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("Waiting for Bob · Grid 1/18").assertExists()
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(0)
        compose.onNodeWithTag("pod-grid-later-slot-0").assertExists()
        compose.onNodeWithText("Confirm").assertDoesNotExist()
        compose.onNodeWithText("Build").assertDoesNotExist()
        assertHoldPreview(slot(0))
    }

    private fun assertHoldPreview(target: SemanticsNodeInteraction) {
        target.performScrollTo()
        target.performTouchInput { down(center); advanceEventTime(80) }
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithTag("card-inspection").assertDoesNotExist()
        target.performTouchInput { advanceEventTime(80) }
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithTag("card-inspection").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close card inspection").assertDoesNotExist()
        target.performTouchInput { up() }
        compose.onNodeWithTag("card-inspection").assertDoesNotExist()
    }

    // DRF-084
    @Test fun gridUsesInstantReleaseToClosePreviewWithoutSelectingALine() {
        show()
        assertHoldPreview(slot(0))
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
        repeat(9) { assertHighlighted(it, false) }
    }

    // DRF-084
    @Test fun tapOnAGridCardDoesNothing() {
        show()
        slot(4).performClick()
        compose.onNodeWithTag("card-inspection").assertDoesNotExist()
        repeat(9) { assertHighlighted(it, false) }
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
    }

    @Test fun selectionResetsAfterServerRefillEvenIfGridAndPlayerStayTheSame() {
        var view by mutableStateOf(initial)
        show(view = { view })
        compose.onNodeWithContentDescription("Select row 1").performClick()
        compose.runOnIdle { view = view.copy(publicView = view.publicView.copy(grids = listOf(board.placed(cards.reversed())))) }
        compose.onNodeWithText("Confirm").assertIsNotEnabled()
        repeat(9) { assertHighlighted(it, false) }
    }

    @Test fun selectionsInOtherParallelGridsDoNotResetMyHighlight() {
        var view by mutableStateOf(initial)
        show(view = { view })
        compose.onNodeWithContentDescription("Select row 1").performClick()
        compose.runOnIdle { view = view.copy(publicView = view.publicView.copy(log = listOf(
            GridPublicPickLog("bob", "other", GridLine(GridLineType.ROW, 0), cards.take(3), emptyList())))) }
        compose.onNodeWithText("Confirm").assertIsEnabled()
        repeat(9) { assertHighlighted(it, it < 3) }
    }

    // DRF-081, DRF-086
    @Test fun cardsStayInPlaceWithPickersRefillsAndDiscardsInsteadOfATextLog() {
        val slots = cards.mapIndexed { index, copy -> when (index) {
            0, 1, 2 -> GridPublicSlot(copy.copy(id = "new-$index"), if (index == 1) "bob" else null, refill = true)
            4, 7 -> GridPublicSlot(copy, "bob")
            6, 8 -> GridPublicSlot(copy, "alice")
            else -> GridPublicSlot(copy)
        } }
        val done = board.copy(positions = List(9) { null }, currentPlayer = null, finished = true, slots = slots)
        // Alice's row 1 was refilled; Bob's column 2 and Alice's row 3 were picked from the refilled board.
        val log = listOf(GridPublicPickLog("alice", "grid-0", GridLine(GridLineType.ROW, 0), cards.take(3), emptyList()),
            GridPublicPickLog("bob", "grid-0", GridLine(GridLineType.COLUMN, 1), listOf(slots[1].copy!!, cards[4], cards[7]), emptyList()),
            GridPublicPickLog("alice", "grid-0", GridLine(GridLineType.ROW, 2), listOf(cards[6], cards[8]), listOf(cards[3], cards[5])))
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = emptyList(), finishedGrids = listOf(done), log = log),
            mine = mine.copy(headGridId = null)) })
        compose.onNodeWithText("Finished · Grid 1/18").assertExists()
        slot(1).assertContentDescriptionEquals("Card 1, picked by Bob, new")
        slot(0).assertContentDescriptionEquals("Card 0, discarded, new")
        slot(4).assertContentDescriptionEquals("Card 4, picked by Bob")
        slot(8).assertContentDescriptionEquals("Card 8, picked by Alice")
        slot(3).assertContentDescriptionEquals("Card 3, discarded")
        compose.onAllNodesWithText("New").assertCountEquals(3)
        // The board before the refill, above in the same frame: Alice's original row, nothing discarded yet.
        val before = compose.onNodeWithText("Before refill").fetchSemanticsNode().positionInRoot.y
        val after = compose.onNodeWithText("After refill").fetchSemanticsNode().positionInRoot.y
        assertTrue(before < after && after < slot(0).fetchSemanticsNode().positionInRoot.y)
        fun earlier(index: Int) = compose.onNodeWithTag("pod-grid-grid-0-stage0-slot-$index")
        (0..2).forEach { earlier(it).assertContentDescriptionEquals("Card $it, picked by Alice") }
        (3..8).forEach { earlier(it).assertContentDescriptionEquals("Card $it") }
        compose.onNode(hasTestTag("pod-grid-grid-0-group") and hasAnyDescendant(hasTestTag("pod-grid-grid-0-stage0-slot-0")) and
            hasAnyDescendant(hasTestTag("pod-grid-grid-0-slot-0"))).assertExists()
        compose.onNodeWithText("took", substring = true).assertDoesNotExist()
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(0)
        assertHoldPreview(slot(3))
    }

    // DRF-083
    @Test fun selectionDimsOtherLiveCardsButNeverPickedOrDiscardedOnes() {
        val plain = PodGridCell(cards[0], null, false, false)
        assertEquals(1f, podGridArtAlpha(plain, live = true, highlighted = false, selecting = false))
        assertEquals(1f, podGridArtAlpha(plain, live = true, highlighted = true, selecting = true))
        val dimmed = podGridArtAlpha(plain, live = true, highlighted = false, selecting = true)
        val discarded = podGridArtAlpha(plain.copy(discarded = true), live = false, highlighted = false, selecting = true)
        assertTrue(dimmed < 1f && discarded < dimmed)
        assertEquals(1f, podGridArtAlpha(plain.copy(pickedBy = "bob"), live = false, highlighted = false, selecting = true))
    }

    // DRF-083, DRF-086 (owner, 2026-11-19): in the grid you pick from, the cards already taken are dimmed like discarded ones,
    // whether a line is selected or not; in the other grids a taken card keeps its full colour
    @Test fun takenCardsAreDimmedLikeDiscardedOnesInTheGridYouPickFrom() {
        val taken = PodGridCell(cards[0], "bob", false, false)
        val discarded = podGridArtAlpha(PodGridCell(cards[1], null, true, false), live = false, highlighted = false, selecting = false)
        assertEquals(discarded, podGridArtAlpha(taken, live = false, highlighted = false, selecting = false, picking = true))
        assertEquals(discarded, podGridArtAlpha(taken, live = false, highlighted = false, selecting = true, picking = true))
        assertEquals(1f, podGridArtAlpha(PodGridCell(cards[2], null, false, false), live = true, highlighted = false,
            selecting = false, picking = true))
        assertEquals(1f, podGridArtAlpha(taken, live = false, highlighted = false, selecting = false, picking = false))
    }

    // DRF-085
    @Test fun bandsRunAlongEachPickedLineWithEarlierPicksOnTop() {
        fun pick(player: String, line: GridLine) = GridPublicPickLog(player, "grid-0", line, emptyList(), emptyList())
        val picks = listOf(pick("alice", GridLine(GridLineType.ROW, 0)), pick("bob", GridLine(GridLineType.COLUMN, 1)),
            pick("carol", GridLine(GridLineType.ROW, 2)), pick("dave", GridLine(GridLineType.COLUMN, 0)),
            GridPublicPickLog("erin", "grid-0", null, emptyList(), emptyList()))
        // Drawing order, bottom first: where lines cross, the earlier pick lies on top.
        fun players(position: Int) = podGridBands(picks, position).map { it.player }
        assertEquals(listOf("dave", "alice"), players(0))
        assertEquals(listOf("bob", "alice"), players(1))
        assertEquals(listOf("alice"), players(2))
        assertEquals(listOf("dave"), players(3))
        assertEquals(listOf("bob"), players(4))
        assertEquals(emptyList(), players(5))
        assertEquals(listOf("dave", "carol"), players(6))
        assertEquals(listOf("carol", "bob"), players(7))
    }

    // DRF-086
    @Test fun onlyRefilledGridsGetBoardLabels() {
        assertNull(podGridStageLabel(0, 1))
        assertEquals(listOf("Before refill", "After refill"), List(2) { podGridStageLabel(it, 2) })
        assertEquals(listOf("Before refill", "After refill 1", "After refill 2"), List(3) { podGridStageLabel(it, 3) })
    }

    // DRF-086
    @Test fun liveRefilledGridShowsTheEarlierBoardAboveWithArrowsOnlyOnTheCurrentOne() {
        val refills = List(3) { DraftCopy("refill-$it", "definition-$it") }
        val live = board.copy(positions = refills + cards.drop(3),
            slots = (refills + cards.drop(3)).mapIndexed { index, copy -> GridPublicSlot(copy, refill = index < 3) })
        val log = listOf(GridPublicPickLog("bob", "grid-0", GridLine(GridLineType.ROW, 0), cards.take(3), emptyList()))
        val unrefilled = board.copy(id = "plain", number = 2, currentPlayer = "bob")
        show(view = { initial.copy(publicView = initial.publicView.copy(grids = listOf(live, unrefilled), log = log)) })
        compose.onNodeWithText("Before refill").assertExists()
        compose.onNodeWithTag("pod-grid-grid-0-stage0-slot-0").assertContentDescriptionEquals("Card 0, picked by Bob")
        slot(0).assertContentDescriptionEquals("Card 0, new")
        compose.onAllNodesWithContentDescription("Select row 1").assertCountEquals(1)
        compose.onNodeWithContentDescription("Select row 1").performClick()
        repeat(9) { assertHighlighted(it, it < 3) }
        compose.onNodeWithTag("pod-grid-grid-0-stage0-slot-0").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Unselected"))
        // The earlier board lines up with the arrowed one, column by column.
        val earlier = compose.onNodeWithTag("pod-grid-grid-0-stage0-slot-4").getUnclippedBoundsInRoot()
        val current = slot(4).getUnclippedBoundsInRoot()
        assertEquals(current.left, earlier.left)
        assertEquals(current.width, earlier.width)
        // A grid without a refill keeps one board and no labels.
        compose.onAllNodesWithText("After refill").assertCountEquals(1)
        compose.onNodeWithTag("pod-grid-plain-stage0-slot-0").assertDoesNotExist()
    }

    // DRF-085
    @Test fun pickerColoursUseYourTableColourAndDistinctOthers() {
        val colors = podGridColors(listOf("bob", "alice", "carol"), "alice")
        assertEquals(OwnTableColor, colors["alice"])
        assertEquals(OpponentTableColor, colors["bob"])
        assertEquals(3, colors.values.distinct().size)
    }
}
