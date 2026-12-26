package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.engine.Host
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STK-292 (owner, 2026-12-25), CR 701.23d, 401.4: Alice's Ember Winnowing: she picks five cards of her library and graveyard in one panel, drags one
 * of them to the top, and they are her library; everything else is exiled and half her life is gone. Bob never learns the cards of her library.
 */
class SearchBothZonesTest : E2e() {
    private fun E2ePlayer.names(ids: List<arcanum.engine.state.ObjectId>) = ids.map { cardName(state, it).toString() }

    // STK-292, STK-286, STK-183, HIS-062, HIS-233
    @Test fun fiveCardsOfBothZonesBecomeTheLibrary() {
        startGame(TestDeck("Winnowings", listOf(TestCards.mountain to 12, TestCards.reckoning to 10, TestCards.winnowing to 9, TestCards.cub to 9)),
            TestDeck.glimmers(), deal = { a, _ -> "Ember Reckoning" in hand(a) && "Ember Winnowing" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        // A card in her graveyard: a board wipe with nothing on the battlefield
        alice.playFromHand("Ember Reckoning", this)
        waitUntil("her Reckoning in the graveyard", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.stack.isEmpty() && alice.state.player(alice.me).graveyard.size == 1 && alice.inOwnMain()
        }
        alice.playFromHand("Ember Winnowing", this)
        waitUntil("her search", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            alice.state.pending?.decision is Decision.ChooseObjects && alice.shows(hasText("Your graveyard") and isHeading())
        }
        assertTrue(alice.shows(hasText("Your library") and isHeading()), alice.screen())
        val library = alice.state.player(alice.me).library.size
        fun pick(name: String, zone: String) {
            alice.nodes(hasContentDescription(name) and hasAnyAncestor(hasContentDescription(zone)))[0].performScrollTo().performClick()
            waitUntil("$name picked") { alice.shows(hasContentDescription("$name, chosen") and hasAnyAncestor(hasContentDescription(zone))) }
        }
        repeat(2) { pick("Mountain", "Your library, $library") }
        repeat(2) { pick("Ember Cub", "Your library, $library") }
        pick("Ember Reckoning", "Your graveyard, 1")
        alice.text("OK").performClick()
        waitUntil("the order of the five") { alice.shows(hasText("Order library") and isHeading()) }
        assertEquals(library - 4, alice.state.exile.size, "the rest exiled")
        assertEquals(5, alice.nodes(hasContentDescription("Drag to reorder")).fetchSemanticsNodes().size, "a row for each card")
        val row = "Ember Reckoning: Destroy all creatures."
        repeat(4) { i ->
            inputClockCaughtUp()
            val before = alice.rowTop(row)
            dragRowUp(alice, row)
            waitUntil("the Reckoning ${i + 1} up") { alice.rowTop(row) < before }
        }
        alice.text("OK").performClick()
        waitUntil("the Winnowing resolved") { alice.state.pending == null && alice.state.stack.isEmpty() && alice.state.player(alice.me).library.size == 5 }
        assertEquals(listOf("Ember Reckoning", "Mountain", "Mountain", "Ember Cub", "Ember Cub"), alice.names(alice.state.player(alice.me).library))
        assertEquals(10, alice.state.player(alice.me).life)
        assertEquals(listOf("Ember Winnowing"), alice.names(alice.state.player(alice.me).graveyard))
        // Bob's phone: the panel of the exiled cards, then the same board; none of her library's cards is his to see
        waitUntil("Bob's phone after it") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            if (bob.shows(androidx.compose.ui.test.hasTestTag("main-button") and hasContentDescription("OK")))
                bob.once { bob.node(androidx.compose.ui.test.hasTestTag("main-button")).performClick() }
            bob.state.player(alice.me).library.size == 5 && bob.state.pending == null
        }
        assertTrue(Host.visible(bob.state, bob.me).none { it in bob.state.player(alice.me).library })
        bob.openGameLog(this)
        waitUntil("Bob's log of her picks: ${bob.gameLogLines()}") {
            bob.gameLogLines().any { "chose Ember Reckoning in ${alice.name}'s graveyard and 4 cards in ${alice.name}'s library" in it } }
        assertTrue(bob.gameLogLines().any { "${alice.name} ordered the cards" in it }, "${bob.gameLogLines()}")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
