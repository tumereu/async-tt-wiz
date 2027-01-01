package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * ZON-127 (owner, 2026-12-01; bug found 2026-11-25): a spell that only looks at a player's hand opened no panel. Now the looker gets a
 * panel titled "You look at Bob's hand" with his cards and OK, and the hand's owner one titled "Alice looks at your hand".
 */
class HandLookTest : E2e() {
    // ZON-127, HIS-110, TRN-114: Alice casts an Ember Glance ("Look at target player's hand.") at Bob: her panel names his hand, his
    // names her; each player's OK closes their own
    @Test fun lookingAtAHandOpensAPanelForBothPlayers() {
        startGame(TestDeck("Glances", listOf(TestCards.mountain to 20, TestCards.glance to 20)), TestDeck.thirds(),
            deal = { a, _ -> "Ember Glance" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Glance", this)
        waitUntil("Alice's target bar") { alice.shows(hasText("Choose target player") and isHeading()) }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        // Bob doesn't play along: that would press his panel's OK before both are looked at (his phone passes by itself)
        waitUntil("the look's panel on both tables") {
            alice.showsText("You look at ${bob.name}'s hand") && bob.showsText("${alice.name} looks at your hand")
        }
        val look = assertNotNull(alice.shown.reveal, "Alice's panel is the look")
        assertNotNull(look.looked, "a look, not a reveal")
        for (player in listOf(alice, bob)) {
            player.tap("OK")
            waitUntil("${player.name}'s panel closed") { player.shown.reveal == null }
        }
        assertNull(alice.shown.reveal)
    }
}
