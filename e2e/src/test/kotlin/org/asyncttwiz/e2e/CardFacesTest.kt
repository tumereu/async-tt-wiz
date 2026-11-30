package org.asyncttwiz.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.CardAppearancePreferences
import org.asyncttwiz.android.CardManaCost
import org.asyncttwiz.android.MANA_COSTS_TAG
import org.asyncttwiz.android.ManaSymbolSize
import org.asyncttwiz.android.manaSymbolSizeTag
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.android.ChoiceCardValues
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Owner playtest, 2026-11-29 (TBL-239, TBL-246, TBL-247, TBL-248): the cards of a choice panel show the battlefield's bottom row,
 * their type icons and P/T, and, with "Show mana costs" on (off by default since 2026-11-30), the mana cost symbols in their name
 * row at the "Mana symbol size".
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
            preferences.manaCosts(false)
        }
    }

    // TBL-247, TBL-248 (owner, 2026-11-30): "Show mana costs" is off by default: neither Alice's hand nor the discard panel shows a
    // mana cost, their bottom rows stay. In Settings she turns it on and picks the Large symbol size; back at her table the panel's
    // Cub shows its cost
    @Test fun showManaCostsIsOffByDefaultAndTurnedOnInSettings() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        try {
            toTheDiscardPanel()
            val cub = hasContentDescription("Ember Cub") and inHandArea
            waitUntil("the Cub's bottom row in the panel: ${alice.screen()}") {
                alice.shows(cub and SemanticsMatcher.expectValue(ChoiceCardValues, "Creature, 2/1"))
            }
            assertFalse(alice.shows(SemanticsMatcher.keyIsDefined(CardManaCost)), "no mana cost anywhere by default: ${alice.screen()}")
            alice.auth.navigate(ShellDestination.SETTINGS)
            waitUntil("Alice's \"Show mana costs\", off") { alice.shows(hasTestTag(MANA_COSTS_TAG) and isOff()) }
            assertFalse(alice.shows(hasTestTag(manaSymbolSizeTag(ManaSymbolSize.Large))), "no symbol size while the costs are off")
            alice.tagged(MANA_COSTS_TAG).performScrollTo().performClick()
            waitUntil("the symbol sizes") { alice.shows(hasTestTag(manaSymbolSizeTag(ManaSymbolSize.Large))) }
            alice.tagged(manaSymbolSizeTag(ManaSymbolSize.Large)).performScrollTo().performClick()
            waitUntil("Large saved") { preferences.read().manaSymbolSize == ManaSymbolSize.Large }
            assertEquals(true, preferences.read().manaCosts)
            alice.auth.navigate(ShellDestination.MENU)
            alice.openGame(game, this)
            waitUntil("the Cub's mana cost in the panel: ${alice.screen()}") { alice.shows(cub and SemanticsMatcher.expectValue(CardManaCost, "{R}")) }
            preferences.manaCosts(false)
            waitUntil("the symbols gone with the switch off") { !alice.shows(SemanticsMatcher.keyIsDefined(CardManaCost)) }
        } finally {
            preferences.manaCosts(false)
            preferences.manaSymbolSize(ManaSymbolSize.Medium)
        }
    }
}
