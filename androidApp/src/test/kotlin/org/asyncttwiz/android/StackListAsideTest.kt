package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * STK-262, STK-018 (push review 2026-12-24): the Stack list fades aside while the source of a tapped entry flashes on the battlefield, about
 * 1.3 seconds: it isn't there for a tap meanwhile, and it comes back only once the last flash asked for has ended.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class StackListAsideTest {
    @get:Rule val compose = createComposeRule()

    private val f = TableStatesFixture
    private val board = tableBoard(f.combat())
    private val scene = TablePresentation.scene(f.game, board, f.a, 412f, 892f, false)
    private val frame = mutableStateOf(TableRenderFrame(scene, emptyMap()))
    private val locate = BoardLocate()

    /** [millis] go by, the clock standing otherwise: in steps, what changed told to the composition before each, as on a phone. */
    private fun pass(millis: Int) = repeat(millis / 50) {
        compose.runOnIdle { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(50)
    }

    // STK-262, STK-018: a tap where a row was, or beside the list, does nothing while the list is aside: no other card flashes, the list
    // stays open and the table takes no press; back in view, a tap beside it closes it as ever
    @Test fun theStackListTakesNoTapWhileItIsAside() {
        val open = mutableStateOf(true)
        val table = mutableListOf<Offset>()
        // With the table's own relay of presses outside a popup ([tableRingRelay])
        val relay = TableTapRelay({ _, _ -> false }, { p, _ -> table += p }, { _, _ -> }, {})
        compose.setContent { MaterialTheme {
            CompositionLocalProvider(LocalBoardLocate provides locate, LocalTableTapRelay provides relay) {
                Box(Modifier.fillMaxSize().tableRingRelay(relay).semantics { contentDescription = "Table" }) {
                    ObjectLocateGlow(scene, emptySet(), locate, frame)
                    if (open.value) ManageStackDialog(board, f.a, { open.value = false })
                }
            }
        } }
        // A press right after a popup opens is ignored (CardRingInputGuard)
        compose.mainClock.advanceTimeBy(600)
        compose.mainClock.autoAdvance = false
        val entry = compose.onNodeWithText("Top ·", substring = true)
        val row = entry.fetchSemanticsNode().boundsInRoot.center
        entry.performClick()
        pass(300)
        val flashing = assertNotNull(locate.blinking, "the ability's source flashes")
        assertTrue(locate.peeking, "the list is aside")
        fun tap(at: Offset) {
            compose.onNodeWithContentDescription("Table").performTouchInput { click(at) }
            pass(100)
        }
        val beside = Offset(206f, 880f)
        tap(row)
        assertEquals(flashing, locate.blinking, "no row takes the tap")
        tap(beside)
        assertTrue(table.isEmpty(), "nor does the table: $table")
        pass(1_500)
        assertFalse(locate.peeking)
        assertTrue(open.value, "the list is still open")
        compose.onNodeWithText("Stack · 2").assertIsDisplayed()
        tap(beside)
        pass(300)
        assertFalse(open.value, "back in view, a tap beside it closes it")
        assertEquals(listOf(beside), table, "and goes to the table")
    }

    // STK-262, STK-255: a second flash asked for during the first keeps the panel aside until the second ends (the first one, replaced, ends at
    // once and brought it back in the middle of the second)
    @Test fun aSecondFlashKeepsThePanelAsideUntilItEnds() {
        val card = f.source(f.a, "1/2").id
        compose.mainClock.autoAdvance = false
        compose.setContent { ObjectLocateGlow(scene, emptySet(), locate, frame) }
        pass(100)
        compose.runOnIdle { locate.blink(card, "a row") }
        pass(700)
        assertTrue(locate.peeking)
        compose.runOnIdle { locate.blink(card, "another row") }
        pass(100)
        assertTrue(locate.peeking, "the second flash has begun")
        pass(900)
        assertTrue(locate.peeking, "still flashing")
        pass(500)
        assertFalse(locate.peeking, "the second has ended")
    }
}
