package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.HistoryIcon
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.Executor
import kotlin.test.assertEquals

/**
 * HIS-253, HIS-254, HIS-091 (owner 2026-11-29): the game log says what was chosen as a spell was cast and what paid it, and a
 * land tapped on its own says its mana; the same long text in the event chip (HIS-075) and the timeline's hold (HIS-061).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class GameLogChoicesTest {
    @get:Rule val compose = createComposeRule()

    /** Alice casts Ember Blaze with X = 1, kicked, sacrificing her Ash Pup, at Bob's Ember Cub, paid with a Mountain, a Forest and
     * a Treasure; then taps her other Forest on its own; then casts Ember Toll, paying 2 life and discarding Ember Spare. */
    private fun played(): CastLogFixture {
        val f = CastLogFixture()
        f.cast(f.blaze, TargetRef.Object(f.cub), sources = listOf(f.mountain, f.forest, f.treasure)) { d ->
            if (d is Decision.ChooseObjects) Answer.Objects(listOf(f.pup)) else null
        }
        f.activate(f.otherForest)
        return f
    }

    // HIS-253, HIS-254, HIS-091, HIS-240, HIS-246: the gallery's game log
    @Test fun theLogSaysTheChoicesAndWhatPaid() {
        val f = played()
        val lines = f.log()
        assertEquals(listOf("You cast Ember Blaze (X = 1) targeting Bob's Ember Cub · kicked · sacrificed Ash Pup", "You tapped Forest for {G}"),
            lines.map { it.pieces.plain() })
        compose.setContent { MaterialTheme { NoRipples { GameLogPanel(lines, "alice", {}, {}) } } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Paid with Mountain, Forest and a Treasure").assertExists()
        // HIS-246 (owner 2026-11-29: "Drop duplicates for sacrifice, life pay etc"): the sacrifice the line says isn't repeated under it
        // HIS-254: nor the Treasure its mana ability sacrificed, which the "Paid with" line names
        assertEquals(listOf("Paid with Mountain, Forest and a Treasure"), f.under(f.events.first()))
        captureShot("$SCREENSHOTS/history/game-log-choices.png",
            "Alice's game log after she cast Ember Blaze with X = 1, kicked, sacrificing her Ash Pup, at Bob's Ember Cub, and then tapped her other Forest on its own: the cast's line says \"(X = 1)\" after the name and \"· kicked · sacrificed Ash Pup\" after the target, under it \"Paid with Mountain, Forest and a Treasure\" (choice: the token by its kind, \"a Treasure\"), but no \"Treasure Token died\" or \"Ash Pup died\" (the lines say they were spent), then \"You tapped Forest for {G}\" with the green mana symbol.")
    }

    // HIS-253, HIS-075 (owner 2026-11-29: if it gets too long for the chip, ask): the cast's whole text in the event chip, two lines
    @Test fun theChipWithTheLongText() {
        val f = played()
        val text = f.text(f.events.first())
        val feed = EventTextFeed(Executor { it.run() }, { it() })
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { Box(Modifier.fillMaxSize()) { EventTextOverlay(feed, pauseMillis = 60_000) } } }
        compose.runOnIdle { feed.post("blaze", text); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("event-text").assertContentDescriptionEquals(text)
        captureShot("$SCREENSHOTS/history/event-chip-choices.png",
            "The event text chip at the top of the table with the cast's whole text, \"You cast Ember Blaze (X = 1) targeting Bob's Ember Cub · kicked · sacrificed Ash Pup\", on its two lines (question for the owner: is this too long for the chip?).")
    }

    // HIS-253, HIS-061, HIS-011: the same text in the bubble of a held timeline event
    @Test fun theTimelineHoldWithTheLongText() {
        val f = played()
        val text = f.text(f.events.first())
        val events = listOf(HistoryTimelineEvent("root", HistoryIcon.FLAG, "The game began", null),
            HistoryTimelineEvent("blaze", HistoryIcon.LAYERS, text, "alice"))
        compose.setContent { MaterialTheme { HistoryTimeline(events, "root", "alice", {}, {}) } }
        val event = compose.onNode(hasContentDescription(text) and hasClickAction(), useUnmergedTree = true)
        event.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithText(text).assertIsDisplayed()
        captureShot("$SCREENSHOTS/history/timeline-hold-choices.png",
            "Alice holds the Ember Blaze event on the timeline: its bubble (at most 240 dp wide) shows the cast's whole text over several lines (question for the owner: is this too long for the bubble?).")
        event.performTouchInput { up() }
    }
}
