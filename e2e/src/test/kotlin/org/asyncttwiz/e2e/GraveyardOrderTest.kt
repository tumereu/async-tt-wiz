package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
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
 * destroys two creatures of hers and two of Bob's, each of them orders their own, on their own phone, on the screen cards put into a library are ordered on, in the default response mode; her
 * Exhumation then returns the one she put on top.
 */
class GraveyardOrderTest : E2e() {
    private fun E2ePlayer.graveyard(of: E2ePlayer = this) = state.player(of.me).graveyard.reversed().map { cardName(state, it).toString() }

    /** The card named [card] in the panel's area [area]. */
    private fun inArea(area: String, card: String) = hasContentDescription(card, substring = true) and hasAnyAncestor(hasContentDescription("$area area"))

    /** [player], asked to order their graveyard on the one-area screen, taps [cards] in order (the first goes on top) and OK. */
    private fun puts(player: E2ePlayer, vararg cards: String) {
        waitUntil("${player.name} ordering their graveyard") {
            (player.state.pending?.decision as? Decision.ChooseObjects)?.let { it.orders && it.player == player.me } == true &&
                player.shows(hasText("Order graveyard") and isHeading()) && player.showsText("Graveyard · ${cards.size}")
        }
        for (card in cards) player.nodes(inArea("Graveyard", card))[0].performClick()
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
        // Alice plays along only in Bob's turn: in her own she would pass her Main 1 where the wait doesn't see it
        waitUntil("Alice's Main 1", along = listOf(bob)) {
            if (alice.state.turn.active != alice.me) alice.playAlong()
            alice.inOwnMain()
        }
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

    // STK-289, STK-054, STK-043, CR 404.3, 601.2h, 701.25a (owner, 2026-12-27): surveil's Graveyard and a cost's Discard are ordered in their own panels:
    // no question follows and the graveyard has the cards as numbered
    @Test fun surveilAndDiscardOrderTheirCardsInTheirPanels() {
        startGame(TestDeck("Surveys", listOf(TestCards.quadBeast to 10, TestCards.oneType to 10, TestCards.survey to 8, TestCards.tithe to 8,
            TestCards.exhumation to 4)), deal = { a, _ -> listOf("Ember Survey", "Ember Tithe", "Quad Beast", "Lone Goat").all { it in hand(a) } &&
                listOf("Quad Beast", "Lone Goat").all { it in library(a).take(3) } })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Ember Survey", this)
        waitUntil("the surveil's panel", along = listOf(bob)) { alice.showsText("Graveyard · 0") && alice.showsText("Top · 3") }
        for ((n, card) in listOf("Lone Goat", "Quad Beast").withIndex()) {
            alice.nodes(inArea("Top", card))[0].performClick()
            waitUntil("$card in Graveyard") { alice.showsText("Graveyard · ${n + 1}") }
        }
        alice.text("OK").performClick()
        waitUntil("both in the graveyard as ordered, on both phones, nothing more asked", along = listOf(bob)) {
            listOf(alice, bob).all { it.graveyard(alice) == listOf("Ember Survey", "Lone Goat", "Quad Beast") } && alice.inOwnMain()
        }
        alice.playFromHand("Ember Tithe", this)
        waitUntil("the discard's panel") { alice.showsText("Discard · 0") }
        for ((n, card) in listOf("Quad Beast", "Lone Goat").withIndex()) {
            alice.nodes(inArea("Hand", card))[0].performClick()
            waitUntil("$card in Discard") { alice.showsText("Discard · ${n + 1}") }
        }
        alice.tap("Cast")
        waitUntil("discarded as ordered, on both phones, nothing more asked", along = listOf(bob)) {
            listOf(alice, bob).all { it.graveyard(alice).take(3) == listOf("Ember Tithe", "Quad Beast", "Lone Goat") } && alice.inOwnMain()
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
