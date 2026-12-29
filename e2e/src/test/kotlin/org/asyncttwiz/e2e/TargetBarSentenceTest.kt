package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, beta9 notes and problem report 883YZA (owner, 2026-12-29: "Lets just never cut the text"): the target bar shows its whole text. */
class TargetBarSentenceTest : E2e() {
    private val sentence = hasContentDescription("Question: ", substring = true)

    // STK-047, STK-142, CR 700.2 (problem report 883YZA: Prismari Command's "Target player" shone past the bar's four lines, under
    // the "…"): Alice casts Cinder Directive choosing its first and third modes; at "Choose target player" the bar shows the whole
    // text, the third mode's words among its lines, nothing to tap open
    @Test fun aModalSpellsLaterModeShowsInTheBar() {
        startGame(TestDeck("Directives", listOf(TestCards.mountain to 20, TestCards.directive to 20)), deal = { a, _ -> "Cinder Directive" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Cinder Directive", this)
        val modes = listOf("Cinder Directive deals 2 damage to any target.", "Target player creates a Treasure token.")
        waitUntil("the Directive's modes: ${alice.screen()}") { modes.all { alice.showsText(it) } }
        for (mode in modes) {
            alice.node(hasClickAction() and hasAnyDescendant(hasText(mode))).performClick()
            waitUntil("\"$mode\" chosen: ${alice.screen()}") { alice.shows(isSelected() and hasAnyDescendant(hasText(mode))) }
        }
        waitUntil("on to its targets: ${alice.screen()}") {
            if (alice.shows(hasTestTag("main-button") and hasContentDescription("Cast") and isEnabled())) alice.once { alice.tap("Cast") }
            alice.shows(hasText("Choose any target") and isHeading())
        }
        val bobsLife = hasContentDescription("${bob.name}, life 20", substring = true)
        alice.node(bobsLife).performClick()
        waitUntil("the Treasure's player asked: ${alice.screen()}") { alice.shows(hasText("Choose target player") and isHeading()) }
        val layouts = mutableListOf<TextLayoutResult>()
        alice.node(sentence).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        val text = layout.layoutInput.text.text
        val phrase = text.indexOf("Target player creates a Treasure token")
        assertTrue(phrase > 0, "the third mode in the bar's text: $text")
        assertFalse(layout.hasVisualOverflow, "nothing cut: ${layout.lineCount} lines of \"$text\"")
        assertTrue(phrase + "Target player".length <= layout.getLineEnd(layout.lineCount - 1, visibleEnd = true), "the phrase picked now is shown")
        assertFalse(alice.shows(hasClickAction() and hasAnyDescendant(sentence)), "the text takes no taps")
        alice.node(hasContentDescription("${alice.name}, life 20", substring = true) and hasClickAction()).performClick()
        waitUntil("the Directive resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.stack.isEmpty() && alice.state.player(bob.me).life == 18 && alice.field("Treasure Token").size == 1
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-047, STK-142, STK-144: a text taller than half the table (no printed card's) scrolls there, whole at once and with nothing to tap,
    // and meanwhile the table's targets take their taps as usual
    @Test fun aTextTallerThanHalfTheTableScrollsAndTheCastGoesOn() {
        startGame(TestDeck.thirds(TestCards.cascade), deal = { a, _ -> "Mountain" in hand(a) && "Ember Cascade" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Cascade", this)
        waitUntil("Alice's target bar") { alice.shows(hasText("Choose any target") and isHeading()) }
        // The test screen is 892 dp at 1 px a dp; the bar adds its title's line
        val shown = alice.node(sentence).fetchSemanticsNode().boundsInRoot.height
        assertTrue(shown in (446f - 1f)..(446f + 1f), "half the table's height: $shown")
        assertTrue(alice.shows(hasScrollAction() and hasAnyDescendant(sentence)), "it scrolls")
        assertFalse(alice.shows(hasClickAction() and hasAnyDescendant(sentence)), "the text takes no taps")
        val bar = alice.described("Choose targets").fetchSemanticsNode().boundsInRoot
        assertTrue(bar.height < 446f + 40f, "the bar is that with its title: $bar")

        // Meanwhile the cast goes on: Bob's life square is the target
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the Cascade resolving at Bob", along = listOf(bob)) { alice.state.player(bob.me).life == 17 }
    }
}
