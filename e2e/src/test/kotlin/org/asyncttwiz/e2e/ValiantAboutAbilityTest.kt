package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Prod fault report PTJWHZ (0.3.4, 2026-11-27): Veteran Guardmouse's Valiant trigger, targeted by Roughshod Duo's triggered
 * ability, asked its scry in a panel "About:" that ability, and named it "An object": an ability on the Stack had no name in
 * the choice panels. It is named as the app names Stack entries elsewhere: "Roughshod Duo's ability".
 */
class ValiantAboutAbilityTest : E2e() {
    // PTJWHZ, STK-030, STK-046: Alice's Ember Cheerer enters and its trigger targets her Ember Squire: the Squire's Valiant
    // trigger asks its scry about "Ember Cheerer's ability", never "An object"
    @Test fun aValiantChoiceNamesTheAbilityThatTargetedIt() {
        startGame(TestDeck("Squires", listOf(TestCards.mountain to 14, TestCards.squire to 13, TestCards.cheerer to 13)), TestDeck.glimmers(),
            deal = { a, _ -> hand(a).let { "Ember Squire" in it && "Ember Cheerer" in it } })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Squire", this)
        waitUntil("the Squire on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Squire").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Cheerer", this)
        waitUntil("the Cheerer's trigger asks its target", along = listOf(bob)) {
            alice.field("Ember Cheerer").isNotEmpty() && alice.state.pending?.decision is arcanum.engine.decision.Decision.Targets
        }
        alice.battlefieldCard("Ember Squire").performClick()
        waitUntil("the Squire's Valiant scry asked", along = listOf(bob)) {
            alice.showsText("About:") && alice.state.pending?.decision?.player == alice.me &&
                alice.state.stack.any { alice.state.stackItems[it]?.source in alice.field("Ember Squire") }
        }
        assertTrue(alice.shows(hasContentDescription("Ember Cheerer's ability", substring = true)),
            "the choice is about the Cheerer's ability: ${alice.screen()}")
        assertFalse(alice.shows(hasText("An object") or hasContentDescription("An object", substring = true)),
            "no stand-in name: ${alice.screen()}")
        assertTrue(org.asyncttwiz.android.AppLog.text().lines().none { "object without a name" in it }, "no fault reported")
    }
}
