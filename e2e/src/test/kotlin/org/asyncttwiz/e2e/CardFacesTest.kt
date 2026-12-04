package org.asyncttwiz.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.CardAppearancePreferences
import org.asyncttwiz.android.CardManaCost
import org.asyncttwiz.android.CardManaPipMiss
import org.asyncttwiz.android.MANA_COSTS_TAG
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.android.ChoiceCardValues
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest, 2026-11-29 (TBL-239, TBL-246, TBL-247): the cards of a choice panel show the battlefield's bottom row, their
 * type icons and P/T, and, with "Show mana costs" on (on by default again since 2026-12-04), the mana cost symbols in their name row.
 */
class CardFacesTest : E2e() {
    private val inHandArea = hasAnyAncestor(hasContentDescription("Hand area"))

    /** Alice casts her free Cog Reverie: the panel to discard two of her cards opens. */
    private fun toTheDiscardPanel() {
        startGame(TestDeck("Reveries", listOf(TestCards.mountain to 20, TestCards.reverie to 10, TestCards.cub to 10)),
            aliceSettings = PlaySettings(mode = ResponseMode.AutoSkip),
            deal = { a, _ -> "Cog Reverie" in hand(a) && "Ember Cub" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Cog Reverie", this)
        // With no artifact card in her hand the engine asks the two cards to discard at once (no "Discard an artifact card?")
        waitUntil("the discard panel", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            if (alice.state.pending?.decision is Decision.May && alice.showsText("No")) alice.once { alice.text("No").performClick() }
            alice.showsText("Discard · 0")
        }
    }

    // TBL-239, TBL-246 (owner, 2026-11-29): the discard panel's Ember Cub shows its creature icon and its P/T 2/1 on its bottom row,
    // and, with "Show mana costs" on, its mana cost; its Mountain its land icon and no mana cost
    @Test fun aDiscardPanelsCardShowsItsTypeAndPowerAndToughness() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        preferences.manaCosts(true)
        try {
            toTheDiscardPanel()
            val cub = hasContentDescription("Ember Cub") and inHandArea
            waitUntil("the Cub's bottom row in the panel: ${alice.screen()}") {
                alice.shows(cub and SemanticsMatcher.expectValue(ChoiceCardValues, "Creature, 2/1"))
            }
            kotlin.test.assertTrue(alice.shows(cub and SemanticsMatcher.expectValue(CardManaCost, "{R}")), "its mana cost: ${alice.screen()}")
            val mountain = hasContentDescription("Mountain") and inHandArea
            kotlin.test.assertTrue(alice.shows(mountain and SemanticsMatcher.expectValue(ChoiceCardValues, "Land")), "the land's icon")
            assertFalse(alice.shows(mountain and SemanticsMatcher.keyIsDefined(CardManaCost)), "a land has no mana cost")
        } finally {
            preferences.manaCosts(true)
        }
    }

    // TBL-247 (owner, 2026-11-30; on by default 2026-12-04): "Show mana costs" is on by default: the discard panel's Cub shows its
    // cost. In Settings Alice turns it off; back at her table no card shows a mana cost, the bottom rows stay
    @Test fun showManaCostsIsOnByDefaultAndTurnedOffInSettings() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        toTheDiscardPanel()
        val cub = hasContentDescription("Ember Cub") and inHandArea
        waitUntil("the Cub's mana cost in the panel by default: ${alice.screen()}") {
            alice.shows(cub and SemanticsMatcher.expectValue(CardManaCost, "{R}"))
        }
        alice.auth.navigate(ShellDestination.SETTINGS)
        waitUntil("Alice's \"Show mana costs\", on") { alice.shows(hasTestTag(MANA_COSTS_TAG) and isOn()) }
        alice.tagged(MANA_COSTS_TAG).performScrollTo().performClick()
        waitUntil("\"Show mana costs\" off and saved") { !preferences.read().manaCosts }
        alice.auth.navigate(ShellDestination.MENU)
        alice.openGame(game, this)
        waitUntil("the Cub's bottom row without a mana cost: ${alice.screen()}") {
            alice.shows(cub and SemanticsMatcher.expectValue(ChoiceCardValues, "Creature, 2/1")) && !alice.shows(SemanticsMatcher.keyIsDefined(CardManaCost))
        }
    }

    // TBL-034, TBL-035, TBL-247 (owner, 2026-12-04): a fresh install starts with the new card defaults: Alice's hand card shows its
    // mana cost, and Settings shows "Customize per area" on with Hand at 1.25×, "Customize per text" on with Title at 0.75×, and
    // "Show mana costs" on
    @Test fun aFreshInstallStartsWithTheNewCardDefaults() {
        startGame(TestDeck("Cubs", listOf(TestCards.mountain to 20, TestCards.cub to 20)), deal = { a, _ -> "Ember Cub" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("the Cub in Alice's hand with its mana cost: ${alice.screen()}") {
            alice.shows(hasContentDescription("Ember Cub", substring = true) and SemanticsMatcher.expectValue(CardManaCost, "{R}"))
        }
        alice.auth.navigate(ShellDestination.SETTINGS)
        waitUntil("Alice's card settings") { alice.shows(hasTestTag(MANA_COSTS_TAG)) }
        // Each customize switch shows its sliders only while on
        assertTrue(alice.shows(hasTestTag("card-size-HAND")) && alice.shows(hasTestTag("card-text-TITLE")), "both customize switches on: ${alice.screen()}")
        assertTrue(alice.shows(hasTestTag("card-size-HAND-value") and (hasText("1.25×") or hasAnyDescendant(hasText("1.25×")))), "Hand 1.25×: ${alice.screen()}")
        assertTrue(alice.shows(hasTestTag("card-text-TITLE-value") and (hasText("0.75×") or hasAnyDescendant(hasText("0.75×")))), "Title 0.75×: ${alice.screen()}")
        assertTrue(alice.shows(hasTestTag(MANA_COSTS_TAG) and isOn()), "Show mana costs on")
    }

    // TBL-246 (fixed 2026-12-04; owner: the symbols sat off the name's line): at the default Title 0.75× the discard panel's Cub has
    // its mana cost symbols centred on the middle of its name's capitals, as laid out
    @Test fun manaSymbolsSitOnTheNamesLine() {
        CardAppearancePreferences(AppPlatform.current).setText(.75f, org.asyncttwiz.android.CardTextScalePart.TITLE)
        toTheDiscardPanel()
        val cub = hasContentDescription("Ember Cub") and inHandArea
        waitUntil("the Cub's symbols laid out in the panel: ${alice.screen()}") { alice.shows(cub and SemanticsMatcher.keyIsDefined(CardManaPipMiss)) }
        val miss = alice.nodes(cub and SemanticsMatcher.keyIsDefined(CardManaPipMiss)).fetchSemanticsNodes().first().config[CardManaPipMiss]
        assertTrue(kotlin.math.abs(miss) < .5f, "the symbols' centre $miss dp from the capitals' middle")
    }
}
