package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-29 (Postmortem Professor: "{1}{B}, Exile an instant or sorcery card from your graveyard: Return this card
 * from your graveyard to the battlefield."): once the card to exile was picked in the cast panel, the other cards it could exile
 * disappeared, so the pick could be neither seen among them nor changed.
 */
class PicksStayShownTest : E2e() {
    private val inPanel = hasAnyAncestor(hasContentDescription("Cast panel"))

    // STK-231, STK-187, ZON-105: Alice's Grave Lecturer in her graveyard beside an Ember Flick and an Ember Glint: she activates it
    // from her hand row, picks the Flick to exile, and the Glint is still shown, unpicked; a tap on it takes it instead
    @Test fun theOtherCardsStayShownAfterAPick() {
        startGame(TestDeck("Lecturer", listOf(TestCards.mountain to 16, TestCards.lecturer to 8, TestCards.flick to 8, TestCards.glint to 8)),
            TestDeck.glimmers(), deal = { a, _ -> listOf("Mountain", "Grave Lecturer", "Ember Flick", "Ember Glint").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain", along = listOf(bob)) { alice.field("Mountain").size == 1 && alice.inOwnMain() }
        alice.playFromHand("Grave Lecturer", this)
        aliceResolves("the Lecturer on the battlefield") { alice.field("Grave Lecturer").isNotEmpty() }
        // The Flick at her own Lecturer: both go to her graveyard
        alice.playFromHand("Ember Flick", this)
        waitUntil("Alice's target bar or the Flick cast: ${alice.screen()}", along = listOf(bob)) {
            alice.shows(hasContentDescription("Choose targets")) || alice.state.stack.isNotEmpty()
        }
        if (alice.shows(hasContentDescription("Choose targets"))) alice.battlefieldCard("Grave Lecturer").performClick()
        aliceResolves("the Lecturer died") { alice.field("Grave Lecturer").isEmpty() }
        alice.playFromHand("Ember Glint", this)
        val graveyard = { alice.state.player(alice.me).graveyard }
        aliceResolves("the Glint in her graveyard") { alice.named(graveyard(), "Ember Glint").size == 1 }
        val lecturer = "Grave Lecturer, owner ${alice.name}, untapped, Creature, 1/1, from graveyard"
        waitUntil("the Lecturer in her hand row: ${alice.screen()}") { alice.shows(hasContentDescription(lecturer)) && alice.settled(this) }
        alice.described(lecturer).performClick()
        val ability = hasContentDescription("Way Activate {R}")
        waitUntil("the Lecturer raised with its chip: ${alice.screen()}") { alice.raisedInHand() == "Grave Lecturer" && alice.shows(ability) }
        alice.node(ability).performClick()
        waitUntil("the cost's cards in the cast panel: ${alice.screen()}") {
            alice.shows(hasContentDescription("Ember Flick") and inPanel) && alice.shows(hasContentDescription("Ember Glint") and inPanel)
        }
        alice.nodes(hasContentDescription("Ember Flick") and inPanel)[0].performClick()
        waitUntil("the Flick picked: ${alice.screen()}") { alice.shows(hasContentDescription("Ember Flick, chosen") and inPanel) }
        // Castability works out what can still be picked after the tap: the Glint must still be there once it has
        waitUntil("Alice's table settled") { alice.settled(this) }
        assertTrue(alice.shows(hasContentDescription("Ember Glint") and inPanel), "the Glint still shown beside the pick: ${alice.screen()}")
        alice.nodes(hasContentDescription("Ember Glint") and inPanel)[0].performClick()
        waitUntil("the Glint picked instead: ${alice.screen()}") {
            alice.shows(hasContentDescription("Ember Glint, chosen") and inPanel) && alice.shows(hasContentDescription("Ember Flick") and inPanel)
        }
        assertFalse(alice.refusalSeen, "no refusal or shake: ${alice.shownTexts}")
    }

    // STK-231, CR 601.2g, 601.2h: an artifact sacrificed for the mana can be exiled for the same spell's cost: with nothing else in the graveyard it pays for both at once; with an earlier
    // spell there the cast panel asks once the mana is paid, the artifact among the cards
    @Test fun anArtifactSacrificedForTheManaIsAmongTheCardsToExile() {
        startGame(TestDeck("Tolls", listOf(TestCards.pearl to 20, TestCards.graveToll to 20)), TestDeck.glimmers(),
            deal = { a, _ -> hand(a).count { it == "Ember Pearl" } >= 2 && hand(a).count { it == "Ember Grave Toll" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        repeat(2) { n ->
            alice.playFromHand("Ember Pearl", this)
            aliceResolves("${n + 1} Pearls: ${alice.screen()}") { alice.field("Ember Pearl").size == n + 1 }
        }
        val graveyard = { alice.state.player(alice.me).graveyard }
        alice.playFromHand("Ember Grave Toll", this)
        aliceResolves("3 life for the first Toll: ${alice.screen()}") { alice.state.player(alice.me).life == 23 }
        assertTrue(alice.named(graveyard(), "Ember Pearl").isEmpty() && alice.field("Ember Pearl").size == 1, "the first Pearl paid and was exiled")
        alice.playFromHand("Ember Grave Toll", this)
        val cast = hasClickAction() and hasAnyDescendant(hasText("Cast"))
        val inPanelPearl = hasContentDescription("Ember Pearl") and inPanel
        waitUntil("the cards to exile in the cast panel: ${alice.screen()}", along = listOf(bob)) {
            if (!alice.shows(inPanelPearl) && alice.shows(cast and isEnabled())) alice.once { alice.nodes(cast and isEnabled())[0].performClick() }
            alice.shows(inPanelPearl) && alice.shows(hasContentDescription("Ember Grave Toll") and inPanel)
        }
        alice.nodes(inPanelPearl)[0].performClick()
        waitUntil("the Pearl picked: ${alice.screen()}") { alice.shows(hasContentDescription("Ember Pearl, chosen") and inPanel) && alice.settled(this) }
        alice.nodes(cast and isEnabled())[0].performClick()
        aliceResolves("3 life for the second: ${alice.screen()}") { alice.state.player(alice.me).life == 26 }
        assertTrue(alice.named(graveyard(), "Ember Pearl").isEmpty() && alice.named(graveyard(), "Ember Grave Toll").size == 2, "the Pearl was exiled, the Tolls stay")
        assertFalse(alice.refusalSeen, "no refusal or shake: ${alice.shownTexts}")
    }

    /** Alice plays on to her Main 1 with an empty Stack, tapping Resolve where her phone stops. */
    private fun aliceResolves(what: String, done: () -> Boolean) = waitUntil(what, along = listOf(bob)) {
        if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
        done() && alice.state.stack.isEmpty() && alice.inOwnMain()
    }
}
