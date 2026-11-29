package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Owner 2026-11-29: the game log says what was chosen as a spell was cast and what paid its mana; a cost another permanent gives
 * the spell is named short on its cast chip.
 */
class LogChoicesTest : E2e() {
    // ZON-108, HIS-253, HIS-254, HIS-246: with Vahor's Ember Defiler out, Alice's Ember Whelp has the chip "Cast paying 2 life" {1}; its tap
    // casts it paying 2 life, her Mountain paying the {1}: both logs say "· paid 2 life" after the cast and "Paid with Mountain"
    // under it, and no "paid 2 life (18)" line repeating it (HIS-246, owner 2026-11-29: "Drop duplicates")
    @Test fun aGrantedCostsChipAndTheCastsLogLines() {
        startGame(TestDeck("Defiler", listOf(TestCards.mountain to 20, TestCards.defiler to 10, TestCards.whelp to 10)), TestDeck.glimmers(),
            deal = { a, _ -> listOf("Mountain", "Vahor's Ember Defiler", "Ember Whelp").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain", along = listOf(bob)) { alice.field("Mountain").size == 1 && alice.inOwnMain() }
        alice.playFromHand("Vahor's Ember Defiler", this)
        aliceResolves("the Defiler on the battlefield") { alice.field("Vahor's Ember Defiler").isNotEmpty() }
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.handCard("Ember Whelp").performClick()
        val chip = hasContentDescription("Way Cast paying 2 life {1}")
        waitUntil("the Whelp raised with the Defiler's chip: ${alice.screen()}") { alice.raisedInHand() == "Ember Whelp" && alice.shows(chip) }
        alice.node(chip).performClick()
        aliceResolves("the Whelp on the battlefield") { alice.field("Ember Whelp").isNotEmpty() }
        assertEquals(18, alice.state.player(alice.me).life, "she paid 2 life")
        waitUntil("Bob's table settled", along = listOf(alice)) { bob.field("Ember Whelp", owner = alice.me).isNotEmpty() && bob.settled(this) }
        fun under(rows: List<String>, line: String): List<String> =
            rows.dropWhile { it != line }.drop(1).takeWhile { it.startsWith("  ") }.map { it.trim() }
        alice.openGameLog(this)
        waitUntil("the cast in Alice's log: ${alice.gameLogRows()}") { "You cast Ember Whelp · paid 2 life" in alice.gameLogRows() }
        assertEquals(listOf("Paid with Mountain"), under(alice.gameLogRows(), "You cast Ember Whelp · paid 2 life"))
        bob.openGameLog(this)
        val bobs = "${alice.name} cast Ember Whelp · paid 2 life"
        waitUntil("the cast in Bob's log: ${bob.gameLogRows()}") { bobs in bob.gameLogRows() }
        assertEquals(listOf("Paid with Mountain"), under(bob.gameLogRows(), bobs))
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    /** Alice plays on to her Main 1 with an empty Stack, tapping Resolve where her phone stops. */
    private fun aliceResolves(what: String, done: () -> Boolean) = waitUntil(what, along = listOf(bob)) {
        if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
        done() && alice.state.stack.isEmpty() && alice.inOwnMain()
    }
}
