package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-25 (CR 404.3): Alice's deck has a card that reads a graveyard's order (an Ember Exhumation), so when her Ember Reckoning
 * destroys two creatures of hers and two of Bob's, each of them orders their own, on their own phone, in the default response mode; her
 * Exhumation then returns the one she put on top.
 */
class GraveyardOrderTest : E2e() {
    private fun E2ePlayer.graveyard(of: E2ePlayer = this) = state.player(of.me).graveyard.reversed().map { cardName(state, it).toString() }

    /** [player], asked to order their graveyard, drags [card] to the top row and taps OK. */
    private fun puts(player: E2ePlayer, card: String, other: String) {
        waitUntil("${player.name} ordering their graveyard") {
            (player.state.pending?.decision as? Decision.ChooseObjects)?.let { it.orders && it.player == player.me } == true &&
                player.shows(hasText("Order graveyard") and isHeading())
        }
        assertEquals(2, player.nodes(hasContentDescription("Drag to reorder")).fetchSemanticsNodes().size, "a row for each of their own cards")
        val (row, below) = "$card: $card" to "$other: $other"
        if (player.rowTop(row) > player.rowTop(below)) {
            inputClockCaughtUp()
            dragRowUp(player, row)
        }
        waitUntil("$card at the top") { player.rowTop(row) < player.rowTop(below) }
        player.text("OK").performClick()
    }

    // STK-289, STK-290, ZON-030, CR 404.2, 404.3
    @Test fun bothOrderTheirGraveyardsAndTheTopCreatureReturns() {
        val creatures = listOf(TestCards.quadBeast to 12, TestCards.oneType to 12)
        startGame(TestDeck("Exhumations", creatures + listOf(TestCards.reckoning to 8, TestCards.exhumation to 8)),
            TestDeck("Beasts", creatures + listOf(TestCards.mountain to 16)), bobStarts = true,
            deal = { a, b -> listOf("Quad Beast", "Lone Goat").all { it in hand(a) && it in hand(b) } && "Ember Reckoning" in hand(a) && "Ember Exhumation" in hand(a) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        assertTrue(bob.state.arrangesGraveyards, "asked in this game, Bob's deck without such a card")
        fun plays(player: E2ePlayer, other: E2ePlayer, card: String) {
            player.playFromHand(card, this)
            waitUntil("$card on ${player.name}'s battlefield", along = listOf(other)) {
                player.field(card, player.me).size == 1 && player.inOwnMain() && player.engine { device.session.pending.isEmpty() }
            }
        }
        for (card in listOf("Quad Beast", "Lone Goat")) plays(bob, alice, card)
        waitUntil("Alice's Main 1", along = listOf(bob, alice)) { alice.inOwnMain() }
        for (card in listOf("Quad Beast", "Lone Goat")) plays(alice, bob, card)
        alice.playFromHand("Ember Reckoning", this)
        // CR 101.4: whose turn it is first; the other way round from what the cards would do by themselves for one of them, either way
        puts(alice, "Quad Beast", "Lone Goat")
        puts(bob, "Lone Goat", "Quad Beast")
        waitUntil("the creatures in the graveyards as ordered, on both phones", along = listOf(bob)) {
            listOf(alice, bob).all { it.graveyard(alice) == listOf("Ember Reckoning", "Quad Beast", "Lone Goat") &&
                it.graveyard(bob) == listOf("Lone Goat", "Quad Beast") } && alice.inOwnMain()
        }
        alice.playFromHand("Ember Exhumation", this)
        waitUntil("her top creature back", along = listOf(bob)) { alice.field("Quad Beast", alice.me).size == 1 && alice.inOwnMain() }
        assertTrue(alice.field("Lone Goat", alice.me).isEmpty())
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
