package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The target bar's sentence (STK-047, STK-142, STK-144): always whole (owner, 2026-12-29, problem report 883YZA). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TargetBarSentenceTest {
    @get:Rule val compose = createComposeRule()
    private val short = "Storm Spark deals 3 damage to any target."
    private val long = "Ember Cascade deals 3 damage to any target. (" + "On and on, as the longest printed reminders do, ".repeat(12) + "it goes.)"

    private fun bar(line: String) = compose.setContent {
        ScreenTheme { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AutomatumDockBar("Choose targets", eye = true) { TargetBarTitle("Choose any target", line) }
        } }
    }
    private fun sentence(line: String) = compose.onNodeWithContentDescription("Question: $line", useUnmergedTree = true)

    // STK-047, STK-144: a sentence that fits takes no taps
    @Test fun aSentenceThatFitsTakesNoTaps() {
        bar(short)
        compose.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("Question: $short")), useUnmergedTree = true).assertDoesNotExist()
    }

    // STK-047, STK-142, STK-144 (owner, 2026-12-29, problem report 883YZA: "never cut the text"): a long sentence shows whole at once, with
    // nothing to tap
    @Test fun aLongSentenceShowsWhole() {
        bar(long)
        val shown = sentence(long).fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        shown.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
        assertTrue(layouts.single().lineCount > 4 && !layouts.single().hasVisualOverflow, "whole: ${layouts.single().lineCount} lines")
        // 13 sp a line at 1 px a dp
        assertEquals(layouts.single().lineCount * 13f, shown.boundsInRoot.height, 2f, "every line in the bar")
        compose.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("Question: $long")), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/choice-source/target-bar-whole-sentence.png", "A spell with a long sentence: the target bar above the hand " +
            "shows all of it at once under Choose any target, with the eye at its left.")
    }
}
