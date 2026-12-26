package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import arcanum.api.Color
import arcanum.engine.Engine
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * STK-263 (owner, 2026-12-23): several different colours are one choice in one picker. "Add two mana of different colors" asked its
 * two colours one after the other, and "the color or colors of your choice" first how many and then each colour. STK-287 (owner,
 * 2026-12-23): "any type ... could produce" offers colourless after the colours in the same picker.
 */
class ColourPickerTest : E2e() {
    /** Taps the colour [name] in the open picker; it shows as on. */
    private fun E2ePlayer.pickColour(name: String) {
        node(hasClickAction() and hasAnyDescendant(hasText(name))).performClick()
        waitUntil("$name on: ${screen()}") { shows(isSelected() and hasAnyDescendant(hasText(name))) }
    }

    /** Alice plays [card] from her hand, on the server before going on. */
    private fun plays(card: String) {
        val before = alice.field(card).size
        alice.playFromHand(card, this)
        waitUntil("$card on Alice's battlefield", along = listOf(bob)) {
            alice.field(card).size == before + 1 && alice.inOwnMain() && alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() }
        }
    }

    private fun E2ePlayer.mainButton(label: String) = shows(hasTestTag("main-button") and hasContentDescription(label) and isEnabled())

    // STK-263, CR 106.1a, 605.3a: Alice taps her Ember Pairstone for mana on its own: one panel asks both colours, Activate waiting for the
    // second; Red and Green tapped on, Activate adds one red and one green mana to her pool
    @Test fun twoManaOfDifferentColoursArePickedTogether() {
        startGame(TestDeck("Pairstones", listOf(TestCards.mountain to 20, TestCards.pairstone to 20)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Pairstone" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        plays("Ember Pairstone")
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.battlefieldCard("Ember Pairstone").performClick()
        // The activation's cast panel (TBL-122): its question's words name its main button
        waitUntil("one picker for both colours: ${alice.screen()}") {
            alice.showsText("Choose two colours") && alice.showsText("Tap two different colours, then Activate.")
        }
        alice.pickColour("Red")
        assertFalse(alice.mainButton("Activate"), "one colour isn't enough: ${alice.screen()}")
        alice.pickColour("Green")
        waitUntil("Activate usable: ${alice.screen()}") { alice.mainButton("Activate") }
        alice.tap("Activate")
        waitUntil("a red and a green mana in Alice's pool", along = listOf(bob)) {
            alice.state.player(alice.me).manaPool.mapNotNull { it.color }.sortedBy { it.symbol } == listOf(Color.Green, Color.Red) &&
                alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(1, alice.field("Ember Pairstone").count { alice.state.obj(it)?.tapped == true })
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-263, CR 105.1, 105.3: Alice's Ember Dyestone makes her Ember Cub the colours she picks as its ability resolves, in one panel:
    // OK waits for a colour; White and Blue tapped on, OK makes the Cub white and blue
    @Test fun oneOrMoreColoursArePickedTogether() {
        startGame(TestDeck("Dyestones", listOf(TestCards.mountain to 14, TestCards.dyestone to 13, TestCards.cub to 13)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Dyestone" in hand(a) && "Ember Cub" in hand(a) && "Mountain" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        plays("Mountain")
        plays("Ember Cub")
        plays("Ember Dyestone")
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.battlefieldCard("Ember Dyestone").performClick()
        waitUntil("the Dyestone's target: ${alice.screen()}") { alice.shows(hasContentDescription("Choose targets")) }
        alice.battlefieldCard("Ember Cub").performClick()
        waitUntil("the picker as the ability resolves: ${alice.screen()}", along = listOf(bob)) {
            alice.shows(hasText("Choose one or more colours") and isHeading())
        }
        assertFalse(alice.mainButton("OK"), "no colour isn't a choice: ${alice.screen()}")
        alice.pickColour("White")
        alice.pickColour("Blue")
        waitUntil("OK usable: ${alice.screen()}") { alice.mainButton("OK") }
        alice.tap("OK")
        val cub = alice.field("Ember Cub").single()
        waitUntil("the Cub white and blue", along = listOf(bob)) {
            Engine.view(alice.state)[cub]?.characteristics?.colors?.toSet() == setOf(Color.White, Color.Blue) && alice.state.stack.isEmpty()
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-287 (owner, 2026-12-23), CR 106.7: Alice taps her Ember Mirrorstone with her Ashen Flats (which makes {C} or {R}) out: the
    // picker offers Red and then the {C} button, Colorless; picking it adds one colourless mana to her pool
    @Test fun colorlessIsATypeALandCouldProduce() {
        startGame(TestDeck("Mirrorstones", listOf(TestCards.ashFlats to 20, TestCards.mirrorstone to 20)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Mirrorstone" in hand(a) && "Ashen Flats" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        plays("Ashen Flats")
        plays("Ember Mirrorstone")
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.battlefieldCard("Ember Mirrorstone").performClick()
        waitUntil("the picker with Red and Colorless: ${alice.screen()}") {
            alice.shows(hasClickAction() and hasAnyDescendant(hasText("Red"))) && alice.shows(hasClickAction() and hasAnyDescendant(hasText("Colorless")))
        }
        // Only the types the Flats could produce: no other colour
        for (other in listOf("White", "Blue", "Black", "Green"))
            assertFalse(alice.shows(hasClickAction() and hasAnyDescendant(hasText(other))), "no $other: ${alice.screen()}")
        alice.node(hasClickAction() and hasAnyDescendant(hasText("Colorless"))).performClick()
        waitUntil("a colourless mana in Alice's pool", along = listOf(bob)) {
            alice.state.player(alice.me).manaPool.map { it.color } == listOf<Color?>(null) && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(1, alice.field("Ember Mirrorstone").count { alice.state.obj(it)?.tapped == true })
        assertEquals(0, alice.field("Ashen Flats").count { alice.state.obj(it)?.tapped == true })
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
