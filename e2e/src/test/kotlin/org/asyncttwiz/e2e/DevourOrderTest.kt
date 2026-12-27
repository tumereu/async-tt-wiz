package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Owner, 2026-12-27: Alice casts a creature with devour while her Ember Dozer has her creatures enter tapped: she is asked which applies first, puts devour at
 * the top and sacrifices the Dozer, so her Glutton enters untapped.
 */
class DevourOrderTest : E2e() {
    private fun E2ePlayer.tappedCount(name: String) = field(name).count { state.obj(it)?.tapped == true }

    // STK-293, STK-030, CR 616.1e, f, 702.82a
    @Test fun devouringWhatWouldTapItIsAskedAndSparesIt() {
        startGame(TestDeck("Gluttons", listOf(TestCards.mountain to 10, TestCards.dozer to 15, TestCards.devourer to 15)), TestDeck.glimmers(),
            deal = { a, _ -> listOf("Ember Dozer", "Ember Glutton").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Dozer", this)
        waitUntil("the Dozer on the battlefield", along = listOf(bob)) { alice.field("Ember Dozer").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Glutton", this)
        waitUntil("Alice choosing which applies first: ${alice.screen()}", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.pending?.decision is Decision.ChooseReplacement && alice.shows(hasText("Which applies first") and isHeading())
        }
        val dozer = alice.field("Ember Dozer").single()
        val (tapping, devour) = (alice.state.pending!!.decision as Decision.ChooseReplacement).options.partition { it.source == dozer }
            .let { (a, b) -> "Replacement: ${a.single().text}" to "Replacement: ${b.single().text}" }
        if (alice.rowTop(devour) > alice.rowTop(tapping)) {
            inputClockCaughtUp()
            dragRowUp(alice, devour)
        }
        waitUntil("devour at the top") { alice.rowTop(devour) < alice.rowTop(tapping) }
        alice.text("OK").performClick()
        waitUntil("Alice choosing what to devour: ${alice.screen()}", along = listOf(bob)) { alice.state.pending?.decision is Decision.ChooseObjects && alice.settled(this) }
        alice.battlefieldCard("Ember Dozer").performClick()
        waitUntil("OK usable: ${alice.screen()}") { alice.showsText("OK") }
        alice.text("OK").performClick()
        waitUntil("the Glutton on the battlefield: ${alice.screen()}", along = listOf(bob)) { alice.field("Ember Glutton").size == 1 && alice.inOwnMain() }
        assertEquals(0, alice.tappedCount("Ember Glutton"), "untapped: the Dozer had gone")
        assertEquals(emptyList(), alice.field("Ember Dozer"))
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
