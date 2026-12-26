package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import arcanum.api.Color
import arcanum.engine.Engine
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * TBL-254 (owner, 2026-12-25; Painter's Servant's wording): Alice casts an Ember Cub, then an Ember Tinter, and picks blue as it enters. Both
 * phones read "Blue" on the Tinter, and Inspect names the added colour on her Cub, on both, and on a card of her hand.
 */
class EveryCardColoredTest : E2e() {
    // TBL-254, TBL-104
    @Test fun everyCardIsTheChosenColourToo() {
        startGame(TestDeck("Tinters", listOf(TestCards.mountain to 14, TestCards.tinter to 13, TestCards.cub to 13)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Tinter" in hand(a) && "Ember Cub" in hand(a) && "Mountain" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("her Mountain", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Cub", this)
        waitUntil("her Cub", along = listOf(bob)) { alice.field("Ember Cub").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Tinter", this)
        val blue = hasClickAction() and hasAnyDescendant(hasText("Blue"))
        waitUntil("the colour picker: ${alice.screen()}", along = listOf(bob)) { alice.shows(blue) }
        alice.node(blue).performClick()
        waitUntil("the Tinter: ${alice.screen()}", along = listOf(bob)) {
            alice.field("Ember Tinter").isNotEmpty() && alice.state.pending == null && alice.inOwnMain()
        }
        val cub = alice.field("Ember Cub").single()
        assertTrue(Color.Blue in Engine.view(alice.state)[cub]!!.characteristics!!.colors)
        val tinter = hasContentDescription("Ember Tinter, owner ${alice.name}, ", substring = true) and hasContentDescription(", Blue", substring = true)
        waitUntil("Alice's chip") { alice.shows(tinter) }
        waitUntil("Bob's chip", along = listOf(alice)) {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.shows(tinter)
        }
        val had = Engine.view(alice.state)[cub]!!.coloredWithAll!!.otherwise
        assertEquals(listOf(Color.Red), had, "the test's Cub is a red card")
        for (player in listOf(alice, bob)) holding(player.battlefieldCard("Ember Cub", owner = alice)) {
            assertTrue(player.showsText("Red, also blue: Ember Tinter"), "Inspect of the Cub: ${player.screen()}")
        }
        val held = alice.state.player(alice.me).hand.map { cardName(alice.state, it).toString() }.first { it == "Mountain" || it == "Ember Tinter" || it == "Ember Cub" }
        holding(alice.handCard(held)) {
            assertTrue(alice.showsText("lso blue: Ember Tinter", substring = true), "Inspect of $held in her hand: ${alice.screen()}")
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
