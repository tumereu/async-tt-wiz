package org.asyncttwiz.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import org.asyncttwiz.protocol.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TableLayoutScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(landscape: Boolean, populated: Boolean,
        counterOwners: Set<String> = if (populated) setOf("a", "b") else emptySet()) {
        val initial = if (populated) LiveTableFixture.play() else TableFixture.play(library = 0)
        val stackCard = initial.board.cards.firstOrNull { it.containerId == "a/HAND" }
        val exileCard = initial.board.cards.firstOrNull { it.containerId == "b/LIBRARY" }
        val transfers = if (populated) mapOf(stackCard!!.id to "stack", exileCard!!.id to "b/EXILE") else emptyMap()
        val play = initial.copy(board = initial.board.copy(
            players = initial.board.players.map { player -> player.copy(life = if (player.accountId == "a") "-105" else "120",
                counters = if (player.accountId in counterOwners) CounterColor.entries.associateWith { color -> when (color) {
                    CounterColor.RED -> "-2"; CounterColor.BLUE -> "3"; CounterColor.GREEN -> "";
                    CounterColor.YELLOW -> "12"; CounterColor.PURPLE -> "X"; CounterColor.GRAY -> "0"
                } } else mapOf(CounterColor.RED to "0", CounterColor.BLUE to "")) },
            cards = initial.board.cards.map { card -> transfers[card.id]?.let { card.copy(containerId = it, covered = false) } ?: card },
            containers = initial.board.containers.map { c -> c.copy(cards = c.cards.filterNot { it in transfers } +
                transfers.filterValues { it == c.id }.keys) }))
        val toolkit = TableToolkitController("a", { engineTableBoard(play, "a") }, { true }, { _, _ -> true })
        compose.setContent {
            MaterialTheme {
                EngineFixtureTable(play, "a") {
                    TableSurface(LiveTableFixture.game, engineTableBoard(play, "a"), "a", landscape, Modifier.fillMaxSize(),
                        connected = true, onIntent = toolkit::handle, toolkit = toolkit,
                        runtime = TableRuntimeHooks(navigation = {}, chat = {}, history = {}))
                }
            }
        }
        compose.waitForIdle()
        val counterSuffix = counterOwners.singleOrNull()?.let { "-counters-$it" }.orEmpty()
        val output = File("$SCREENSHOTS/layout-${if (populated) "populated" else "empty"}-${if (landscape) "landscape" else "portrait"}$counterSuffix.png")
        output.parentFile!!.mkdirs()
        val counters = when (counterOwners) {
            setOf("a", "b") -> "both players' counters set"
            setOf("a") -> "only your counters set"
            setOf("b") -> "only the opponent's counters set"
            else -> "counters zero or blank"
        }
        val contents = if (populated) "mid-game, with a card on the Stack and one in the opponent's exile" else "with no cards anywhere"
        // TBL-009: landscape's rows in the bars
        compose.onRoot().captureShot(output.path, if (landscape) "Landscape table layout $contents: the opponent's life " +
            "square (120), library, graveyard and exile in the top bar after the turn header, before their hand; yours (life " +
            "-105) at the left end of the bottom bar, then your hand in the bar, then the quick actions; the battlefields across " +
            "the whole width and the height between the bars, and the Stack at the right edge."
            else "Portrait table layout $contents, each player's empty Temp 1 showing, your life -105, opponent's 120, $counters.")
        val image = ImageIO.read(output)
        assertEquals(if (landscape) 892 else 412, image.width)
        assertEquals(if (landscape) 412 else 892, image.height)
        // as the table screen lays it out (TBL-121)
        val scene = TablePresentation.scene(LiveTableFixture.game, engineTableBoard(play, "a"), "a", image.width.toFloat(), image.height.toFloat(), landscape,
            landscapeHome = true, appearance = PhoneCardAppearance)
        assertRenderedLandsBands(image, scene, "a")
        val region = scene.stackRegion!!
        assertEquals(0xff2a1740.toInt(), image.getRGB((region.x + 2).toInt(), region.center.y.toInt()))
        assertEquals(0xffeee3f5.toInt(), image.getRGB(region.center.x.toInt(), (region.y + 8).toInt()))
        val stack = scene.items.single { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE }
        compose.onNodeWithContentDescription(stack.label).assertIsDisplayed().assertHasClickAction()
        if (!landscape) {
            assertEquals(image.height / 2f, region.center.y)
            assertEquals(image.height / 2f, stack.bounds.center.y)
            assertEquals(image.width.toFloat(), region.right)
            val topArea = scene.viewports.singleOrNull { it.id == "counters/b" }
                ?: scene.viewports.single { it.id == "dock/b" }
            // ZON-001, ZON-125: the other player's hand is a fan in their row; the battlefields start under it
            assertEquals(scene.world!!.viewport.y, topArea.bounds.bottom)
            assertTrue(scene.items.single { it.id == "b/HAND" }.bounds.bottom <= topArea.bounds.bottom)
            assertEquals(scene.items.single { it.id == "a/HAND" }.bounds.bottom, scene.viewports.single { it.id == "dock/a" }.bounds.y)
            assertTrue(scene.items.filter { it.kind == TableItemKind.LIFE ||
                it.zone in listOf(PlayZone.LIBRARY, PlayZone.GRAVEYARD, PlayZone.EXILE) }
                .flatMap { it.visible }.all { it.intersection(region) == null })
            if (!populated) {
                // The empty Stack still has its purple slot outline, not just its badge.
                assertTrue((stack.bounds.x.toInt() until stack.bounds.right.toInt()).any { x ->
                    (stack.bounds.y.toInt() until stack.bounds.bottom.toInt()).any { y ->
                        val pixel = image.getRGB(x, y)
                        val r = pixel shr 16 and 255; val g = pixel shr 8 and 255; val b = pixel and 255
                        // Fractional dp anchors antialias the purple stroke into its tint.
                        r < 200 && g < r && b > r
                    }
                })
            }
        }
        // White life glyphs must be centered, not anchored to the right edge (including minus signs).
        for (life in scene.items.filter { it.kind == TableItemKind.LIFE }) {
            val b = life.bounds
            val pixels = (b.x.toInt() until b.right.toInt()).flatMap { x ->
                (b.y.toInt() until b.bottom.toInt()).filter { y -> image.getRGB(x, y) == 0xffffffff.toInt() }.map { y -> x to y }
            }
            assertTrue(pixels.isNotEmpty())
            assertEquals(b.center.x, (pixels.minOf { it.first } + pixels.maxOf { it.first }) / 2f, 2f)
            assertEquals(b.center.y, (pixels.minOf { it.second } + pixels.maxOf { it.second }) / 2f, 3f)
        }
    }

    // TBL-009
    @Test fun emptyPortrait() = capture(false, false)
    @Test fun populatedPortrait() = capture(false, true)
    @Test fun emptyPortraitOwnCountersOnly() = capture(false, false, setOf("a"))
    @Test fun emptyPortraitOpponentCountersOnly() = capture(false, false, setOf("b"))
    @Test fun populatedPortraitOwnCountersOnly() = capture(false, true, setOf("a"))
    @Test fun populatedPortraitOpponentCountersOnly() = capture(false, true, setOf("b"))
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun emptyLandscape() = capture(true, false)
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun populatedLandscape() = capture(true, true)
}
