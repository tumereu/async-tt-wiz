package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Plan 2026-12-04 item A (found in code review): the chosen modes of a spell were done in the order they were tapped, not the
 * order the card prints them (CR 700.2d, 608.2c).
 */
class ModeOrderTest : E2e() {
    private fun description(player: E2ePlayer, tag: String): String? = player.nodes(hasTestTag(tag)).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    // STK-040, CR 700.2d, 608.2c: Alice taps Ember Twinning's "Draw two cards." first, then its life mode, and casts it: the engine keeps
    // the modes in printed order, Bob's Stack line lists the life mode first, and the life she gains is her hand before the draw
    @Test fun modesTappedOutOfOrderAreDoneInPrintedOrder() {
        startGame(TestDeck("Twinnings", listOf(TestCards.mountain to 20, TestCards.twinning to 20)), TestDeck.glimmers(),
            bobSettings = PlaySettings(mode = ResponseMode.Normal), deal = { a, _ -> "Ember Twinning" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        val life = alice.state.player(alice.me).life
        alice.playFromHand("Ember Twinning", this)
        val draw = "Draw two cards."
        val gain = "You gain life equal to the number of cards in your hand."
        waitUntil("the Twinning's modes: ${alice.screen()}") { alice.showsText(draw) && alice.showsText(gain) }
        for (mode in listOf(draw, gain)) {
            alice.node(hasClickAction() and hasAnyDescendant(hasText(mode))).performClick()
            waitUntil("\"$mode\" chosen: ${alice.screen()}") { alice.shows(isSelected() and hasAnyDescendant(hasText(mode))) }
        }
        waitUntil("Cast usable: ${alice.screen()}") { alice.shows(hasTestTag("main-button") and hasContentDescription("Cast") and isEnabled()) }
        alice.tap("Cast")
        waitUntil("Bob holding priority over the Twinning") {
            bob.status == GameDevice.Status.YourMove && bob.state.stack.size == 1 && bob.state.priority.holder == bob.me
        }
        assertEquals(listOf(0, 1), bob.state.stackItems.values.single().modes, "kept in printed order")
        val hand = alice.state.player(alice.me).hand.size
        waitUntil("the line on Bob's table") { description(bob, "stack-line") != null }
        val line = description(bob, "stack-line")!!
        assertTrue(line.indexOf("life") in 0 until line.indexOf("draw"), "the life mode listed first: $line")
        bob.tap("Resolve")
        waitUntil("the Twinning resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() }
        assertEquals(life + hand, alice.state.player(alice.me).life, "life equal to the hand before the draw")
        assertEquals(hand + 2, alice.state.player(alice.me).hand.size)
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
