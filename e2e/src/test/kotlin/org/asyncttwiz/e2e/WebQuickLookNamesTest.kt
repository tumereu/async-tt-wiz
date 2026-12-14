package org.asyncttwiz.e2e

import org.junit.Test
import kotlin.test.assertTrue

/**
 * Automatic fault report NWYSEB (desktop web client, 2026-12-02): the waiting player, while the other player answered their own
 * Buster Sword trigger's choice, rested the pointer on the trigger on the Stack: its quick look said "you (the other player) may
 * cast …" and raised "StackTargetText: player without a name". The quick look built the ability's text without player names.
 */
class WebQuickLookNamesTest : E2e() {
    // STK-220, WEB-026: Alice casts her free Ember Forager on her phone; its enters trigger exiles her top cards to a nonland card and
    // asks her whether she casts it. Bob, waiting in his browser (desktop layout), rests the pointer on her trigger on the Stack:
    // its quick look names her ("the top of your (Alice) library") and the page reports no "player without a name" fault
    @Test fun theQuickLookOfTheOtherPlayersTriggerNamesThem() {
        startGame(TestDeck("Foragers", listOf(TestCards.forager to 20, TestCards.flick to 20)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Forager" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Forager", this)
        waitUntil("Alice asked whether she casts the exiled card") {
            if (alice.stepArrow() == "Resolve" && alice.state.pending?.decision == null) alice.once { alice.tap("Resolve") }
            if (bob.stepArrow() == "Resolve" && bob.state.pending?.decision == null) bob.once { bob.tap("Resolve") }
            // HIS-110: the exile's reveal panels answered with OK
            if (alice.showsRevealOk()) alice.once { alice.revealOk() }
            if (bob.showsRevealOk()) bob.once { bob.revealOk() }
            alice.state.pending?.decision != null && bob.engine { device.session.pending.isEmpty() }
        }
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                web.signIn(bob.account, "/games/${game.id}")
                // Bob waits: no main button, the wait band saying Alice chooses
                val trigger = "div[aria-label*='Triggered ability, Ember Forager']"
                web.waitFor(trigger, 180_000.0)
                web.cursorOver(trigger)
                fun look() = if (web.shows("#quick-look")) web.page.locator("#quick-look").first().textContent().orEmpty() else ""
                waitUntil("the trigger's quick look", timeoutSeconds = 30) { look().contains("may cast", ignoreCase = true) }
                assertTrue("your (${alice.name}) library" in look(), "the quick look names Alice: ${look()}")
                val faults = web.console.filter { "player without a name" in it } + web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebQuickLookNamesTest")
                throw failure
            }
        }
    }
}
