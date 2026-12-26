package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Problem report PPNPF6 (0.3.10): "using the effect of Frost Augur does not show me the card when the card is not a snow card". Alice's
 * free Ember Augur looks at her top card and asks about it only when it's a creature card: a Mountain now shows in a panel of hers.
 */
class LibraryLookTest : E2e() {
    private val title = "You look at the top card of your library"

    private fun start(top: String) {
        startGame(TestDeck("Augurs", listOf(TestCards.mountain to 14, TestCards.augur to 13, TestCards.cub to 13)), TestDeck.thirds(),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> "Ember Augur" in hand(a) && library(a).first() == top })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
    }

    private fun aliceCasts(what: String, done: () -> Boolean) {
        alice.playFromHand("Ember Augur", this)
        waitUntil(what) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            done()
        }
    }

    // ZON-144: the top card is a Mountain, so nothing is asked: the panel shows it to Alice until her OK, and Bob gets no panel
    @Test fun aCardNothingIsAskedAboutShowsInAPanelToItsLookerAlone() {
        start("Mountain")
        aliceCasts("Alice's panel of the look") { alice.showsText(title) }
        val look = assertNotNull(alice.shown.reveal)
        assertEquals(listOf("Mountain"), look.cards.map { c -> cardName(alice.state, alice.state.objects.values.first { it.card == c }.id) })
        assertTrue(alice.shows(hasContentDescription("Mountain", substring = true) and hasAnyAncestor(hasContentDescription("Reveal"))), alice.screen())
        waitUntil("the Augur resolved on Bob's table") { bob.state.stack.isEmpty() && !bob.shown.behind && bob.state.player(alice.me).graveyard.size == 1 }
        assertNull(bob.shown.reveal, "nothing of it on Bob's phone")
        alice.tap("OK")
        waitUntil("Alice's panel closed") { alice.shown.reveal == null && !alice.showsText(title) }
        assertEquals("Mountain", cardName(alice.state, alice.state.player(alice.me).library.first()), "still on top")
        assertTrue(alice.engine { device.recentRecord(40) }.any { "library look open" in it }, "why the panel opened is recorded")
    }

    // ZON-144, STK-030: the top card is an Ember Cub: her "you may" shows it, and no panel of the look comes beside or after it
    @Test fun aCardTheYouMayAsksAboutShowsOnlyThere() {
        start("Ember Cub")
        aliceCasts("Alice's question about the Cub") { alice.state.pending?.decision is Decision.May && alice.showsText("No") }
        assertTrue(alice.shows(hasContentDescription("Ember Cub", substring = true) and hasAnyAncestor(hasContentDescription("Automatum choice"))), alice.screen())
        assertNull(alice.shown.reveal, "no panel beside the question")
        alice.text("No").performClick()
        waitUntil("the Augur resolved") { alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() } }
        assertNull(alice.shown.reveal, "nor after it")
        assertFalse(alice.showsText(title))
    }
}
