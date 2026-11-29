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

    // DRF-295 (owner, 2026-11-21): the gallery clip: Alice confirms row 2 of grid 1 and, with grid 2 waiting for her, grid 1 fades
    // out while grid 2 slides up from underneath into its place (cards with their named placeholders, so every frame is the same
    // run to run)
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
            "Alice confirmed row 2 of grid 1 with grid 2 waiting for her: grid 1 fades out while grid 2, Bob's column already taken, slides up from underneath into its place, its arrows ready.",
            millis = 1_200L) { at ->
            if (at == 6 * CLIP_STEP_MILLIS) view = after
        }
        compose.onNodeWithText("Your pick · Grid 2/18").assertExists()
        compose.onNodeWithTag("pod-grid-leaving").assertDoesNotExist()
    }
}
