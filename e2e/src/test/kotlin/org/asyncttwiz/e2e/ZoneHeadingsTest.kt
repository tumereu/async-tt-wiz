package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report 39RUB9 (0.3.10, Agonizing Remorse): "panel doesnt tell what are hand cards here". Alice mills Bob with a free Ember
 * Erosion and casts an Ember Remorse ("You choose a nonland card from it or a card from their graveyard"): her panel, and Bob's of her
 * choice, have a heading per zone.
 */
class ZoneHeadingsTest : E2e() {
    private val inChoice = hasAnyAncestor(hasContentDescription("Automatum choice"))

    // STK-285, STK-224, STK-244: Bob's hand and graveyard each under a heading, the Mountain of his hand that can't be chosen dimmed in the
    // hand's row, no "Other cards"; Bob's own panel says "Your hand" and "Your graveyard"; the Cub picked from his hand is exiled
    @Test fun cardsOfTwoZonesAreUnderAHeadingEach() {
        startGame(TestDeck("Remorses", listOf(TestCards.mountain to 10, TestCards.remorse to 15, TestCards.erosion to 15)),
            TestDeck("Cubs", listOf(TestCards.mountain to 20, TestCards.cub to 20)),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, b -> "Ember Remorse" in hand(a) && "Ember Erosion" in hand(a) && "Mountain" in hand(b) && "Ember Cub" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Ember Erosion", this)
        waitUntil("Bob's three cards milled", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.stack.isEmpty() && alice.state.player(bob.me).graveyard.size == 3 && alice.inOwnMain()
        }
        alice.playFromHand("Ember Remorse", this)
        waitUntil("Alice's choice") {
            if (alice.shows(hasText("Choose target opponent") and isHeading()))
                alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.pending?.decision is Decision.ChooseObjects && alice.shows(hasContentDescription("Ember Cub") and inChoice)
        }
        val hand = alice.state.player(bob.me).hand.size
        assertTrue(alice.shows(hasText("${bob.name}'s hand") and isHeading()), alice.screen())
        assertTrue(alice.shows(hasText("${bob.name}'s graveyard") and isHeading()), alice.screen())
        assertTrue(alice.shows(hasContentDescription("${bob.name}'s hand, $hand")), "his whole hand under its heading: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("${bob.name}'s graveyard, 3")), alice.screen())
        assertFalse(alice.shows(hasText("Other cards")), "no row of other cards: ${alice.screen()}")
        waitUntil("Bob's panel of her choice") { bob.shows(hasText("Your hand") and isHeading()) }
        assertTrue(bob.shows(hasText("Your graveyard") and isHeading()), bob.screen())
        val inHand = hasAnyAncestor(hasContentDescription("${bob.name}'s hand, $hand"))
        alice.nodes(hasContentDescription("Ember Cub") and inHand)[0].performClick()
        waitUntil("the Cub picked") { alice.shows(hasContentDescription("Ember Cub, chosen") and inHand) }
        alice.text("OK").performClick()
        waitUntil("the Cub of his hand exiled") {
            alice.state.player(bob.me).hand.size == hand - 1 && alice.state.player(bob.me).graveyard.size == 3 && alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal")
    }
}
