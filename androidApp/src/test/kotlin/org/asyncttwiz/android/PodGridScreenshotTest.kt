package org.asyncttwiz.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.junit4.v2.createComposeRule
import coil3.asImage
import coil3.memory.MemoryCache
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.PodGridView as GridViewData
import org.asyncttwiz.storage.ArtworkReference
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Grid cards with (fake, card-proportioned) artwork: selection tint/dim, pick bands, a refilled grid's boards and discards. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h2000dp-port-xhdpi")
class PodGridScreenshotTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val alice = AccountIdentity("alice", "Alice")
    private val bob = AccountIdentity("bob", "Bob")
    private val carol = AccountIdentity("carol", "Carol")
    /** Nine dealt cards, then three refill cards. */
    private val all = List(12) { DraftCopy("copy-$it", "definition-$it") }
    private val cards = all.take(9)
    private val refills = all.drop(9)
    private val definitions = all.associate {
        val number = it.id.substringAfter("copy-")
        it.definition to CardDefinition("Card $number", listOf(DefinitionFace("face", "Card $number", scryfallId = "print-$number")))
    }
    private val palette = listOf(0xff8a3b2e, 0xff2e6b8a, 0xff3f7d3a, 0xff7a5a2a, 0xff5b3f8a, 0xff2a7a72, 0xff8a2e5e, 0xff6b6b2e,
        0xff3b4f8a, 0xff4f6b2e, 0xff8a6b2e, 0xff2e4f6b).map { it.toInt() }
    private val service by lazy { CardArtworkService(RuntimeEnvironment.getApplication(), temporary.newFolder()) }

    @After fun uninstall() { installArtwork(null); service.close() }

    private fun installArtwork(value: CardArtworkService?) {
        val provider = PublicArtwork::class.java.getDeclaredField("provider").apply { isAccessible = true }.get(PublicArtwork)
        provider.javaClass.getDeclaredField("service").apply { isAccessible = true }.set(provider, value)
    }

    private fun line(type: GridLineType, index: Int) = GridLine(type, index)

    /**
     * Three players. Live grid 1: Bob took row 1, which was refilled, then Carol took column 2; now Alice picks. Finished
     * grid 2 (no refill shown): Bob took column 2, then Alice row 3, so Bob's band lies over Alice's where they cross.
     */
    private fun view(): GridViewData {
        val board = refills + cards.drop(3)
        val live = GridPublicBoard("grid-0", 1, board.mapIndexed { index, copy -> copy.takeIf { index % 3 != 1 } }, alice.accountId, 1, false,
            slots = board.mapIndexed { index, copy -> GridPublicSlot(copy, "carol".takeIf { index % 3 == 1 }, refill = index < 3) })
        val done = GridPublicBoard("done", 2, List(9) { null }, null, 1, finished = true, slots = cards.mapIndexed { index, copy ->
            GridPublicSlot(copy, when (index) { 1, 4, 7 -> "bob"; 6, 8 -> "alice"; else -> null })
        })
        val log = listOf(GridPublicPickLog("bob", "grid-0", line(GridLineType.ROW, 0), cards.take(3), emptyList()),
            GridPublicPickLog("carol", "grid-0", line(GridLineType.COLUMN, 1), listOf(refills[1], cards[4], cards[7]), emptyList()),
            GridPublicPickLog("bob", "done", line(GridLineType.COLUMN, 1), listOf(cards[1], cards[4], cards[7]), emptyList()),
            GridPublicPickLog("alice", "done", line(GridLineType.ROW, 2), listOf(cards[6], cards[8]), listOf(cards[0], cards[2], cards[3], cards[5])))
        return GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob", "carol"), listOf(live), log, finishedGrids = listOf(done)),
            GridPrivateView(alice.accountId, emptyList(), live.id, round = 1, rounds = 9))
    }

    private fun cardBitmap(width: Int, height: Int, color: Int): Bitmap {
        // Decoded card art keeps the printed 488×680 proportions inside the requested box.
        val w = minOf(width, (height * 488f / 680f).toInt()).coerceAtLeast(1)
        val h = minOf(height, (width * 680f / 488f).toInt()).coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xff111111.toInt())
            val paint = Paint().apply { this.color = color }
            val inset = w * .05f
            canvas.drawRect(inset, inset, w - inset, h - inset, paint)
            // Printed layout: name bar with name and mana cost on top, art box below it.
            paint.color = 0xffd8d0b8.toInt()
            canvas.drawRect(inset * 1.4f, h * .045f, w - inset * 1.4f, h * .105f, paint)
            paint.color = 0xff222222.toInt()
            canvas.drawRect(inset * 2, h * .065f, w * .55f, h * .085f, paint)
            repeat(2) { canvas.drawCircle(w - inset * 2.6f - it * w * .07f, h * .075f, w * .028f, paint) }
            PlaceholderArtwork.drawArt(canvas, RectF(inset * 1.4f, h * .115f, w - inset * 1.4f, h * .55f))
        }
    }

    // DRF-085, DRF-086
    @Test fun selectedRowAndColumnWithPickedAndDiscardedCards() {
        var generation by mutableIntStateOf(0)
        installArtwork(service)
        compose.setContent { ScreenTheme { NoRipples {
            key(generation) { PodGridView(view(), 18, definitions, listOf(alice, bob, carol), false, { _, _, _ -> }) }
        } } }
        // Seed decoded artwork at each slot's exact decode box, then remount so every card loads it at once.
        val boards = mapOf("grid-0-stage0" to cards, "grid-0" to refills + cards.drop(3), "done" to cards)
        for ((grid, copies) in boards) copies.forEachIndexed { index, copy ->
            val size = compose.onNodeWithTag("pod-grid-$grid-slot-$index").fetchSemanticsNode().size
            val number = all.indexOf(copy)
            val reference = ArtworkReference("print-$number", 0, "normal", null, null)
            service.loader.memoryCache!![MemoryCache.Key(CardArtworkRequest(reference, size.width, size.height).key)] =
                MemoryCache.Value(cardBitmap(size.width, size.height, palette[number]).asImage())
        }
        compose.runOnIdle { generation++ }
        compose.waitUntil(5_000) {
            compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)).fetchSemanticsNodes().size == 27
        }
        compose.mainClock.advanceTimeBy(500)
        val directory = File("$SCREENSHOTS").also { it.mkdirs() }
        compose.waitForIdle()
        val rootFile = File(directory, "pod-grid-none.png")
        compose.onRoot().captureShot(rootFile.path, "Grid draft for three, Alice to pick, nothing selected: live grid (refilled row, " +
            "Carol's column taken) above a finished grid with crossing pick bands.")
        // Bands frame each picked line: just left of a card is its band colour. Where Bob's column 2 crosses Alice's
        // later row 3, Bob's earlier band lies on top.
        val root = ImageIO.read(rootFile)
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val colors = podGridColors(listOf("alice", "bob", "carol"), "alice")
        fun leftOf(tag: String): Int {
            val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            return root.getRGB((bounds.left - 3 * density).toInt(), bounds.center.y.toInt())
        }
        assertEquals(colors.getValue("bob").toArgb(), leftOf("pod-grid-grid-0-stage0-slot-0"))
        assertEquals(colors.getValue("carol").toArgb(), leftOf("pod-grid-grid-0-slot-4"))
        assertEquals(colors.getValue("bob").toArgb(), leftOf("pod-grid-done-slot-7"))
        assertEquals(colors.getValue("alice").toArgb(), leftOf("pod-grid-done-slot-6"))
        assertTrue(leftOf("pod-grid-grid-0-slot-0") != colors.getValue("bob").toArgb()) // the refilled row has no band
        // DRF-083: a card already taken in the grid Alice picks from is dimmed like a discarded one
        val slotFile = File(directory, "pod-grid-slot.png")
        compose.onNodeWithTag("pod-grid-grid-0-slot-4").captureShot(slotFile.path,
            "Close-up of one live Grid draft card Carol took, dimmed in the grid Alice picks from and framed tightly by her pick band colour.")
        // The frame hugs the art: right inside the 1dp border at the top and bottom edge is card, not slot background
        // (an untaken card, at full colour).
        val image = compose.onNodeWithTag("pod-grid-grid-0-slot-0").captureToImage().asAndroidBitmap()
        val border = (1 * RuntimeEnvironment.getApplication().resources.displayMetrics.density).toInt()
        listOf(border + 1, image.height - border - 2).forEach { y ->
            assertEquals(0xff111111.toInt(), image.getPixel(image.width / 2, y), "pixel at y=$y of ${image.height}")
        }
        // DRF-085: the picker badge sits in the card's top left corner, over the name.
        val slot = compose.onNodeWithTag("pod-grid-grid-0-slot-1").fetchSemanticsNode().boundsInRoot
        val badge = compose.onNodeWithTag("pod-grid-grid-0-picker-1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(slot.topLeft, badge.topLeft, "badge $badge in slot $slot")
        compose.onNodeWithContentDescription("Select row 3").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onRoot().captureShot(File(directory, "pod-grid-row.png").path,
            "Three-player Grid draft after Alice taps to select row 3 of the live grid.")
        compose.onNodeWithContentDescription("Select column 3").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onRoot().captureShot(File(directory, "pod-grid-column.png").path,
            "Three-player Grid draft after Alice selects row 3 of the live grid, then taps to select column 3.")
    }

    /** Two players: Alice took row 2 of grid 1, now Bob's; grid 2 waits for Bob, or with [bobPicked] Bob took its column 1 and
     * it is Alice's pick. */
    private fun waitingForBob(bobPicked: Boolean): GridViewData {
        val second = List(9) { DraftCopy("next-$it", "definition-${(it + 3) % 12}") }
        val first = GridPublicBoard("grid-1", 1, cards.mapIndexed { index, copy -> copy.takeIf { index / 3 != 1 } }, bob.accountId, 1, false,
            slots = cards.mapIndexed { index, copy -> GridPublicSlot(copy, "alice".takeIf { index / 3 == 1 }) })
        val next = GridPublicBoard("grid-2", 2, second.mapIndexed { index, copy -> copy.takeIf { !bobPicked || index % 3 != 0 } },
            if (bobPicked) alice.accountId else bob.accountId, 1, false,
            slots = second.mapIndexed { index, copy -> GridPublicSlot(copy, "bob".takeIf { bobPicked && index % 3 == 0 }) })
        val log = listOfNotNull(GridPublicPickLog("alice", "grid-1", line(GridLineType.ROW, 1), cards.slice(3..5), emptyList()),
            GridPublicPickLog("bob", "grid-2", line(GridLineType.COLUMN, 0), listOf(second[0], second[3], second[6]), emptyList())
                .takeIf { bobPicked })
        return GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), listOf(first, next), log),
            GridPrivateView(alice.accountId, emptyList(), next.id.takeIf { bobPicked }, queue = listOfNotNull(next.id.takeIf { bobPicked }),
                round = 1, rounds = 9))
    }

    // DRF-325 (owner, 2026-11-29: "grids waiting for my opponent render larger"): the gallery sequence: Alice waits with both grids
    // waiting for Bob; Bob takes column 1 of grid 2 and it becomes her pick, its cards the same size, only its arrows gained
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun aWaitingGridBecomesYourPickAtTheSameSize() {
        var view by mutableStateOf(waitingForBob(bobPicked = false))
        compose.setContent { ScreenTheme { NoRipples { PodGridView(view, 18, definitions, listOf(alice, bob), false, { _, _, _ -> }) } } }
        compose.waitForIdle()
        val waiting = compose.onNodeWithTag("pod-grid-grid-2-slot-4").getUnclippedBoundsInRoot()
        compose.onRoot().captureShot("$SCREENSHOTS/draft/grid-same-size-waiting.png",
            "Grid draft for two, Alice waiting: grid 1 (her row 2 taken) and grid 2 both wait for Bob, their cards the size of a " +
                "grid you pick from, blank room where the arrows would be.")
        view = waitingForBob(bobPicked = true)
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        val picking = compose.onNodeWithTag("pod-grid-grid-2-slot-4").getUnclippedBoundsInRoot()
        assertEquals(waiting.width.value, picking.width.value, .01f)
        assertEquals(waiting.height.value, picking.height.value, .01f)
        compose.onRoot().captureShot("$SCREENSHOTS/draft/grid-same-size-pick.png",
            "Bob took column 1 of grid 2, which is now Alice's pick at the top: its cards the same size as while it waited, " +
                "only its arrows gained.")
    }

    // DRF-295, DRF-326 (owner, 2026-11-21 and 2026-11-29): the gallery clip: Alice confirms row 2 of grid 1 and, with grid 2
    // waiting for her, grid 2 slides up from underneath into the pick spot while grid 1 fades out over it, slides to its place
    // below and fades back in (cards with their named placeholders, so every frame is the same run to run)
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfTheNextGridSlidingUp() {
        val second = List(9) { DraftCopy("next-$it", "definition-${(it + 3) % 12}") }
        val first = GridPublicBoard("grid-1", 1, cards, alice.accountId, 1, false, slots = cards.map { GridPublicSlot(it) })
        // Bob took column 1 of grid 2 before; now it waits for Alice
        val next = GridPublicBoard("grid-2", 2, second.mapIndexed { index, copy -> copy.takeIf { index % 3 != 0 } }, alice.accountId, 1, false,
            slots = second.mapIndexed { index, copy -> GridPublicSlot(copy, "bob".takeIf { index % 3 == 0 }) })
        val bobsPick = GridPublicPickLog("bob", "grid-2", line(GridLineType.COLUMN, 0), listOf(second[0], second[3], second[6]), emptyList())
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), listOf(first, next), listOf(bobsPick)),
            GridPrivateView(alice.accountId, emptyList(), first.id, queue = listOf(first.id, next.id), round = 1, rounds = 9))
        val taken = first.copy(currentPlayer = bob.accountId, positions = cards.mapIndexed { index, copy -> copy.takeIf { index / 3 != 1 } },
            slots = cards.mapIndexed { index, copy -> GridPublicSlot(copy, "alice".takeIf { index / 3 == 1 }) })
        val alicesPick = GridPublicPickLog("alice", "grid-1", line(GridLineType.ROW, 1), cards.slice(3..5), emptyList())
        val after = GridViewData(before.publicView.copy(grids = listOf(taken, next), log = listOf(bobsPick, alicesPick)),
            before.mine.copy(headGridId = next.id, queue = listOf(next.id)))
        var view by mutableStateOf(before)
        compose.setContent { ScreenTheme { NoRipples { PodGridView(view, 18, definitions, listOf(alice, bob), false, { _, _, _ -> }) } } }
        compose.onNodeWithContentDescription("Select row 2").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.captureClip("$SCREENSHOTS/clips/grid-next-slides-up.webp",
            "Alice confirmed row 2 of grid 1 with grid 2 waiting for her: grid 2, Bob's column already taken, slides up from " +
                "underneath into the pick spot, its arrows fading in, while grid 1 fades out over it, slides on to its place below " +
                "and fades back in there with her band (choice: it fades back in over the last third of the move).",
            millis = 1_200L) { at ->
            if (at == 6 * CLIP_STEP_MILLIS) view = after
        }
        compose.onNodeWithText("Your pick · Grid 2/18").assertExists()
        compose.onNodeWithText("Waiting for Bob · Grid 1/18").assertExists()
    }

    /** Plays [after] on the Grid screen showing [before] as the gallery clip [name] (a key animation, from a step before it),
     * after [prepare] (a selection, say) and settles. */
    private fun clip(name: String, caption: String, before: GridViewData, after: GridViewData, players: List<AccountIdentity> = listOf(alice, bob),
        prepare: () -> Unit = {}) {
        var view by mutableStateOf(before)
        compose.setContent { ScreenTheme { NoRipples { PodGridView(view, 18, definitions, players, false, { _, _, _ -> }) } } }
        prepare()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.captureClip("$SCREENSHOTS/clips/$name.webp", caption, millis = 1_200L) { at ->
            if (at == CLIP_LEAD_MILLIS) view = after
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun board(id: String, number: Int, copies: List<DraftCopy>, current: String?, taken: Map<Int, String> = emptyMap(),
        refill: Set<Int> = emptySet(), finished: Boolean = false) =
        GridPublicBoard(id, number, if (finished) List(9) { null } else copies.mapIndexed { index, copy -> copy.takeIf { index !in taken } },
            current, 1, finished, slots = copies.mapIndexed { index, copy -> GridPublicSlot(copy, taken[index], refill = index in refill) })
    private fun copies(prefix: String, shift: Int) = List(9) { DraftCopy("$prefix-$it", "definition-${(it + shift) % 12}") }
    private fun rowOf(index: Int) = (0..2).associate { index * 3 + it to "" }
    private fun columnOf(index: Int) = (0..2).associate { it * 3 + index to "" }
    private fun Map<Int, String>.by(player: String) = mapValues { player }

    // DRF-327 (owner, 2026-11-29: "when you pick the final grid pick that's queued for you, it doesn't fade/slide animate
    // prettily"): Alice confirms row 2 of grid 1, her last queued grid; grid 2 waits for Bob
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfTheLastQueuedPick() {
        val first = board("grid-1", 1, cards, alice.accountId)
        val second = board("grid-2", 2, copies("next", 3), bob.accountId)
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), listOf(first, second), emptyList()),
            GridPrivateView(alice.accountId, emptyList(), first.id, queue = listOf(first.id), round = 1, rounds = 9))
        val after = GridViewData(before.publicView.copy(grids = listOf(board("grid-1", 1, cards, bob.accountId, rowOf(1).by("alice")), second),
            log = listOf(GridPublicPickLog("alice", "grid-1", line(GridLineType.ROW, 1), cards.slice(3..5), emptyList()))),
            before.mine.copy(headGridId = null, queue = emptyList()))
        clip("grid-last-pick", "Alice confirmed row 2 of grid 1, the last grid queued for her: the grid slides down to its place " +
            "as the waiting text fades in above, its arrows and Confirm fading away, her band fading in on the row (choice: it stays " +
            "in full view as it slides).", before, after) {
            compose.onNodeWithContentDescription("Select row 2").performClick()
        }
        compose.onNodeWithTag("pod-waiting").assertExists()
        compose.onNodeWithText("Waiting for Bob · Grid 1/18").assertExists()
        compose.onNodeWithText("Waiting for Bob · Grid 2/18").assertExists()
        compose.onNodeWithText("Confirm").assertDoesNotExist()
    }

    // DRF-328: Alice waits; Bob takes column 1 of grid 2, which slides up into her pick spot
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfAGridReachingYourPick() {
        clip("grid-reaches-pick", "Alice waits; Bob takes column 1 of grid 2: it slides up into her pick spot past grid 1 as the " +
            "waiting text fades out, its arrows and Confirm fading in, Bob's band and avatars fading in (choice: the waiting text " +
            "fades where it was, over the rising grid).", waitingForBob(bobPicked = false), waitingForBob(bobPicked = true))
        compose.onNodeWithText("Your pick · Grid 2/18").assertExists()
        compose.onNodeWithTag("pod-waiting-leaving").assertDoesNotExist()
    }

    // DRF-329: Alice picks from grid 1; Bob takes column 3 of grid 2, which comes to her next
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfAnotherPlayersPick() {
        val second = copies("next", 3)
        val first = board("grid-1", 1, cards, alice.accountId)
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), listOf(first, board("grid-2", 2, second, bob.accountId)),
            emptyList()), GridPrivateView(alice.accountId, emptyList(), first.id, queue = listOf(first.id), round = 1, rounds = 9))
        val after = GridViewData(before.publicView.copy(grids = listOf(first, board("grid-2", 2, second, alice.accountId, columnOf(2).by("bob"))),
            log = listOf(GridPublicPickLog("bob", "grid-2", line(GridLineType.COLUMN, 2), listOf(second[2], second[5], second[8]),
                emptyList()))), before.mine.copy(queue = listOf(first.id, "grid-2")))
        clip("grid-other-pick", "Alice picks from grid 1; Bob takes column 3 of grid 2: his band and avatars fade in on it and its " +
            "header fades from \"Waiting for Bob\" to \"Your pick next\" (choice: the taken cards keep their full colour, as in any " +
            "grid but the one you pick from).", before, after)
        compose.onNodeWithText("Your pick next · Grid 2/18").assertExists()
    }

    // DRF-330: three players; Bob makes the first pick of grid 2, whose row is refilled
    @Test @Config(qualifiers = "w412dp-h1700dp-port-xhdpi") fun clipOfARefill() {
        val second = copies("next", 3)
        val first = board("grid-1", 1, cards, alice.accountId)
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob", "carol"),
            listOf(first, board("grid-2", 2, second, bob.accountId)), emptyList()),
            GridPrivateView(alice.accountId, emptyList(), first.id, queue = listOf(first.id), round = 1, rounds = 9))
        val refilled = refills + second.drop(3)
        val after = GridViewData(before.publicView.copy(grids = listOf(first, board("grid-2", 2, refilled, carol.accountId, refill = setOf(0, 1, 2)))
            , log = listOf(GridPublicPickLog("bob", "grid-2", line(GridLineType.ROW, 0), second.take(3), emptyList()))), before.mine)
        clip("grid-refill", "Three players: Bob takes row 1 of grid 2, which is refilled: the board slides down under its new " +
            "\"Before refill\" label with Bob's band fading in, and the After refill board fades in under it, the frame with it " +
            "(choice: the labels and frame fade in with it).", before, after, listOf(alice, bob, carol))
        compose.onNodeWithText("Before refill").assertExists()
        compose.onNodeWithText("Waiting for Carol · Grid 2/18").assertExists()
    }

    // DRF-331: Bob makes the last pick of grid 1, which slides into the finished grids below grid 3
    @Test @Config(qualifiers = "w412dp-h1700dp-port-xhdpi") fun clipOfAGridFinishing() {
        val second = copies("next", 3)
        val third = copies("third", 6)
        val mine = board("grid-2", 2, second, alice.accountId)
        val other = board("grid-3", 3, third, bob.accountId)
        val alices = GridPublicPickLog("alice", "grid-1", line(GridLineType.ROW, 1), cards.slice(3..5), emptyList())
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"),
            listOf(board("grid-1", 1, cards, bob.accountId, rowOf(1).by("alice")), mine, other), listOf(alices)),
            GridPrivateView(alice.accountId, emptyList(), mine.id, queue = listOf(mine.id), round = 1, rounds = 9))
        val bobs = GridPublicPickLog("bob", "grid-1", line(GridLineType.COLUMN, 0), listOf(cards[0], cards[6]),
            listOf(cards[1], cards[2], cards[7], cards[8]))
        val after = GridViewData(before.publicView.copy(grids = listOf(mine, other), log = listOf(alices, bobs),
            finishedGrids = listOf(board("grid-1", 1, cards, null, rowOf(1).by("alice") + mapOf(0 to "bob", 6 to "bob"), finished = true))),
            before.mine)
        clip("grid-finishes", "Bob takes column 1 of grid 1, its last pick: it slides down into the finished grids below grid 3, " +
            "which slides up, its header fading to \"Finished\", Bob's band fading in and the discarded cards dimming.", before, after)
        compose.onNodeWithText("Finished · Grid 1/18").assertExists()
    }

    // DRF-332: Alice waits after round 1; round 2's grids open, grid 3 her pick
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfANewRoundOpening() {
        val done = board("grid-1", 1, cards, null, rowOf(1).by("alice") + mapOf(0 to "bob", 6 to "bob"), finished = true)
        val log = listOf(GridPublicPickLog("alice", "grid-1", line(GridLineType.ROW, 1), cards.slice(3..5), emptyList()),
            GridPublicPickLog("bob", "grid-1", line(GridLineType.COLUMN, 0), listOf(cards[0], cards[6]), emptyList()))
        val before = GridViewData(GridPublicView(1, 9, false, listOf("alice", "bob"), emptyList(), log, finishedGrids = listOf(done)),
            GridPrivateView(alice.accountId, emptyList(), null, round = 1, rounds = 9))
        val opened = board("grid-3", 3, copies("third", 6), alice.accountId)
        val waiting = board("grid-4", 4, copies("fourth", 9), bob.accountId)
        val after = GridViewData(before.publicView.copy(round = 2, grids = listOf(opened, waiting)),
            before.mine.copy(headGridId = opened.id, queue = listOf(opened.id), round = 2))
        clip("grid-new-round", "Round 2 opens while Alice waits: its grids fade in at the top, grid 3 her pick, as the waiting text " +
            "fades out and finished grid 1 slides down below them.", before, after)
        compose.onNodeWithText("Your pick · Grid 3/18").assertExists()
    }

    // DRF-083 (owner, 2026-11-29: "your current active selection is quite dim"): the gallery picture: grid 2 is Alice's pick with
    // Bob's column 1 taken, grid 1 below with Alice's own row 2 taken; she selects row 3: a band in her table colour behind it,
    // wider than a pick's band, its arrow lit, its cards at full brightness, the other live cards slightly dimmed
    @Test @Config(qualifiers = "w412dp-h1200dp-port-xhdpi") fun theSelectedLineStandsOut() {
        compose.setContent { ScreenTheme { NoRipples {
            PodGridView(waitingForBob(bobPicked = true), 18, definitions, listOf(alice, bob), false, { _, _, _ -> })
        } } }
        compose.waitForIdle()
        fun selectedCard() = compose.onNodeWithTag("pod-grid-grid-2-slot-7").captureToImage().asAndroidBitmap()
        val unselected = selectedCard()
        compose.onNodeWithContentDescription("Select row 3").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        // No tint over the selected cards: a selected card looks as it did before
        val selected = selectedCard()
        listOf(selected.width / 2 to selected.height / 2, selected.width / 2 to selected.height / 5).forEach { (x, y) ->
            assertEquals(unselected.getPixel(x, y), selected.getPixel(x, y), "pixel $x,$y of the selected card")
        }
        val file = File("$SCREENSHOTS/draft/grid-selected-line.png")
        compose.onRoot().captureShot(file.path, "Grid draft for two after Alice taps row 3's arrow on grid 2, her pick: a band in her " +
            "table colour lies behind the row, wider than a pick's band, its arrow lit, the row's cards at full brightness and the " +
            "other live cards slightly dimmed; Bob's column 1 and, on grid 1 below, her own row 2 show as picks' bands (choice: the " +
            "band runs from the arrow to past the last card, and the arrow is white and bold).")
        val shot = ImageIO.read(file)
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val own = podGridColors(listOf("alice", "bob"), "alice").getValue("alice").toArgb()
        val card = compose.onNodeWithTag("pod-grid-grid-2-slot-7").fetchSemanticsNode().boundsInRoot
        // The band shows around the selected cards: above and below a card, further out than a pick's band reaches
        listOf(card.top - (PodGridBandWidth.value + 2) * density, card.bottom + (PodGridBandWidth.value + 2) * density).forEach { y ->
            assertEquals(own, shot.getRGB(card.center.x.toInt(), y.toInt()), "band at y=$y around $card")
        }
    }

    // DRF-083, DRF-326: the gallery clip: Alice selects row 3, then column 2: the band fades in, then fades from the row to the column
    @Test @Config(qualifiers = "w412dp-h892dp-port-xhdpi") fun clipOfTheSelectionBand() {
        compose.setContent { ScreenTheme { NoRipples {
            PodGridView(waitingForBob(bobPicked = true), 18, definitions, listOf(alice, bob), false, { _, _, _ -> })
        } } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.captureClip("$SCREENSHOTS/clips/grid-selection.webp", "Alice taps row 3's arrow on her pick: the band fades in behind " +
            "the row as the other cards dim; then she taps column 2's: the band fades from the row to the column (choice: it fades " +
            "over rather than sliding, as a row can't slide into a column).", millis = 1_700L) { at ->
            if (at == CLIP_LEAD_MILLIS) compose.onNodeWithContentDescription("Select row 3").performClick()
            if (at == CLIP_LEAD_MILLIS + 20 * CLIP_STEP_MILLIS) compose.onNodeWithContentDescription("Select column 2").performClick()
        }
    }
}
