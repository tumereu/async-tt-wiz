package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertTrue

/**
 * TBL-249 (problem report FGB6Z9, owner 2026-12-12: the manual era's coin chip back): a coin flipped in an event the table shows
 * is a chip in the flipper's colour, centred in their field, saying who flipped and how it came out, then it fades out.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CoinFlipScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val f = TableStatesFixture

    /** Alice's table with [flip] shown [after] ms ago. */
    private fun table(flip: CoinFlip, after: Long, name: String, caption: String) {
        var time = 0L
        val changes = TableChanges { time }
        val toolkit = TableToolkitController(f.a, { engineTableBoard(f.initial, f.a) }, { true }, { _, _ -> true })
        compose.setContent {
            MaterialTheme {
                EngineFixtureTable(f.initial, f.a) {
                    Box(Modifier.fillMaxSize()) {
                        TableSurface(f.game, engineTableBoard(f.initial, f.a), f.a, false, Modifier.fillMaxSize(), connected = true,
                            onIntent = toolkit::handle, toolkit = toolkit,
                            runtime = TableRuntimeHooks(navigation = {}, chat = {}, history = {}, undo = { true }, controlsConnected = true,
                                changes = changes))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { changes.flipped(listOf(flip)) }
        // The chip composed and its clock started (it reads the table's clock as it starts)
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        time = after
        compose.mainClock.advanceTimeBy(after); compose.waitForIdle()
        val file = File("$SCREENSHOTS/engine/$name.png")
        requireNotNull(file.parentFile).mkdirs()
        compose.onRoot().captureShot(file.path, caption)
    }

    // TBL-249: the other player's lost flip: a red chip with a coin in the middle of Bob's field, "Bob lost"
    @Test fun theOtherPlayersLostFlip() {
        table(CoinFlip(f.b, false), 500, "coin-flip-lost",
            "Bob's coin flip shown on Alice's table half a second ago: a red chip with a coin in the middle of his field, \"Bob lost\"")
        compose.onNode(hasTestTag(COIN_CHIP_TAG) and hasContentDescription("Bob lost")).assertIsDisplayed()
        val chip = compose.onNode(hasTestTag(COIN_CHIP_TAG)).fetchSemanticsNode().boundsInRoot
        val scene = TablePresentation.scene(f.game, engineTableBoard(f.initial, f.a), f.a, 412f, 892f, false)
        val field = scene.fields.single { it.owner == f.b }.bounds
        assertTrue(chip.center.y in field.y..field.bottom && kotlin.math.abs(chip.center.x - field.center.x) < 2f,
            "centred in Bob's field $field: $chip")
    }

    // TBL-249: your own won flip, a green chip in your field, "You won", fading out at the end of its time
    @Test fun yourWonFlipFadingOut() {
        table(CoinFlip(f.a, true), TableChanges.COIN_HOLD_MS + 250, "coin-flip-won",
            "Alice's own coin flip, 2.75 s after it was shown: a green chip with a coin in the middle of her field, \"You won\", half faded out")
        compose.onNode(hasTestTag(COIN_CHIP_TAG) and hasContentDescription("You won")).assertExists()
        compose.mainClock.advanceTimeBy(TableChanges.COIN_WINDOW_MS); compose.waitForIdle()
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        compose.onNode(hasTestTag(COIN_CHIP_TAG)).assertDoesNotExist()
    }
}
