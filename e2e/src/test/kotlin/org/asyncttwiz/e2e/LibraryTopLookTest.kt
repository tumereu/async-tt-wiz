package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Owner's playgroup problem report 22C24A (prod 0.3.5, 2026-11-29): "i drew a card, now im not allowed to see top card of
 * library ? cards read like i should be but app wont show". With Traveling Chocobo out ("You may look at the top card of your
 * library any time") the app showed the library's top card only while it was a card she could play from there (her hand
 * row's, ZON-105); after a draw the new top card, a card of another kind, was nowhere. Alice casts an Ember Lookout (a free
 * Bird with that wording which connives as it enters: draw, then discard): while she chooses her discard, her Library shows
 * its new top card face up; Bob's table never shows it.
 */
class LibraryTopLookTest : E2e() {
    private fun library(owner: E2ePlayer) = hasContentDescription("${owner.name} library,", substring = true)
    private fun topCard(name: String) = hasContentDescription(", top card $name", substring = true)

    // ZON-143, ZON-012, CR 401.5 (report 22C24A): the Lookout's controller sees the top card of her library after the draw,
    // while her discard choice is pending; the other player doesn't
    @Test fun theNewTopCardShowsAfterADrawWhileAChoiceIsPending() {
        startGame(TestDeck.lookouts(), TestDeck.lookouts(), deal = { a, _ -> "Ember Lookout" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        assertFalse(alice.shows(library(alice) and topCard("")), "no top card shown before the Lookout: ${alice.screen()}")
        alice.playFromHand("Ember Lookout", this)
        waitUntil("Alice's discard choice", along = listOf(bob)) {
            alice.state.pending?.decision is Decision.ChooseObjects && alice.current() && bob.state.pending != null
        }
        assertIs<Decision.ChooseObjects>(alice.state.pending?.decision)
        val state = alice.state
        val top = cardName(state, state.player(alice.me).library.first())
        waitUntil("Alice's Library showing its new top card, $top") { alice.shows(library(alice) and topCard("$top")) }
        assertFalse(bob.shows(library(alice) and topCard("")), "hidden from Bob: ${bob.screen()}")
        assertTrue(alice.shows(library(bob)) && !alice.shows(library(bob) and topCard("")), "Bob's Library stays covered for Alice")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} / ${bob.shownTexts}")
    }
}
