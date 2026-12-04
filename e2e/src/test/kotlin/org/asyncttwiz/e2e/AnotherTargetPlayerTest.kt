package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Plans 2026-12-04 B and R3 (owner): "Target player … Another target player …" (Cybernetica Datasmith's wording) didn't parse, so such a
 * card was blocked; each "target player" phrase is now its own target, and "another target player" one different from the first.
 */
class AnotherTargetPlayerTest : E2e() {
    // CR 601.2c, 115.3: Alice activates Ember Datalink, picks herself, then Bob as the other target: she draws, he gets the 4/4 Robot
    @Test fun anotherTargetPlayerIsTheOtherPlayer() {
        startGame(TestDeck("Datalinks", listOf(TestCards.datalink to 40)), TestDeck.glimmers(), deal = { a, _ -> "Ember Datalink" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Datalink", this)
        waitUntil("the Datalink on Alice's battlefield", along = listOf(bob)) {
            alice.field("Ember Datalink").size == 1 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        val hand = alice.state.player(alice.me).hand.size
        alice.battlefieldCard("Ember Datalink").performClick()
        waitUntil("Alice asked for the first target: ${alice.screen()}") { alice.shows(hasContentDescription("${alice.name}, life", substring = true)) &&
            alice.state.pending == null && alice.showsText("Choose target player", substring = true) }
        alice.node(hasContentDescription("${alice.name}, life", substring = true)).performClick()
        // The second target: Bob, the only player other than Alice
        waitUntil("Alice asked for the other target: ${alice.screen()}") { alice.showsText("Target player (${alice.name}) draws a card", substring = true) }
        // STK-047 (owner rule, 2026-12-04): the bar asks in the card's own words for the second target, not by its slot's name
        waitUntil("the bar asking for another target player: ${alice.screen()}") {
            alice.shows(hasText("Choose another target player") and isHeading())
        }
        alice.node(hasContentDescription("${bob.name}, life", substring = true)).performClick()
        waitUntil("the ability resolved: Alice drew, Bob has the Robot", along = listOf(bob)) {
            alice.state.stack.isEmpty() && alice.inOwnMain() && alice.state.player(alice.me).hand.size == hand + 1 &&
                alice.state.battlefield.any { alice.state.obj(it)?.let { o -> o.token && o.controller == bob.me } == true }
        }
        assertEquals(1, alice.state.battlefield.count { alice.state.obj(it)?.token == true }, "one Robot")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
