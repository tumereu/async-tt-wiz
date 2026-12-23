package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.api.TurnStep
import org.asyncttwiz.android.BadgeStyle
import org.asyncttwiz.android.CardAppearancePreferences
import org.asyncttwiz.android.OutsideCombatBadges
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-23: Settings → Table → "Keyword badges" has "Outside combat" (Off by default) and "In combat" (Icons and words by
 * default). Alice chooses Icons outside combat: in Bob's first main phase his Cinder Lark (flying, haste) shows its flying icon on
 * her table, without the word; from his declaration of attackers the badge shows the word too, and once his combat is over (he
 * attacks with nothing) the icon alone again.
 */
class KeywordBadgesSettingTest : E2e() {
    private val combat = setOf(TurnStep.DeclareAttackers, TurnStep.DeclareBlockers, TurnStep.CombatDamage, TurnStep.EndOfCombat)

    // CMB-104, CMB-105, CMB-064, CMB-103: Alice's "Outside combat" Icons: Bob's Lark shows the flying icon alone in his main phase;
    // in his combat it shows "In combat"'s Icons and words; after it the icon alone again
    @Test fun outsideCombatIconsThenInCombatIconsAndWords() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        preferences.badgesOutsideCombat(OutsideCombatBadges.DEFAULT)
        preferences.badgesInCombat(BadgeStyle.IN_COMBAT_DEFAULT)
        try {
            startGame(TestDeck.larks(), TestDeck.larks(), bobStarts = true,
                deal = { _, b -> "Mountain" in hand(b) && "Cinder Lark" in hand(b) })
            waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-SETTINGS")) }
            alice.tagged("menu-SETTINGS").performClick()
            waitUntil("Keyword badges in Alice's settings") { alice.shows(hasTestTag("keyword-badges-outside-combat-icons")) }
            alice.tagged("keyword-badges-outside-combat-icons").performScrollTo().performClick()
            waitUntil("Icons outside combat kept on the device") { preferences.read().badgesOutsideCombat == BadgeStyle.Icons }
            assertEquals(BadgeStyle.IconsAndWords, preferences.read().badgesInCombat, "Icons and words in combat, the default")
            alice.activity.onBackPressedDispatcher.onBackPressed()
            bothOpen()
            alice.tap("Keep")
            bob.tap("Keep")
            waitUntil("Bob's first Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.number == 1 }
            assertTrue(!alice.shows(hasContentDescription("flying")), "no creature yet: ${alice.screen()}")
            bob.playFromHand("Mountain", this)
            waitUntil("Bob's Mountain on the battlefield", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
            bob.playFromHand("Cinder Lark", this)
            waitUntil("Bob's Lark on the battlefield", along = listOf(alice)) { bob.field("Cinder Lark").isNotEmpty() && bob.inOwnMain() }
            // From here Bob acts only as the test says: playing along he would end his turn in his main phase (playAlong); Alice
            // plays along, passing where she gets priority in his turn
            waitUntil("Bob's Lark on Alice's table", along = listOf(alice)) { alice.field("Cinder Lark", bob.me).size == 1 }
            val field = alice.battlefieldBounds(bob)
            // The Lark's flying badge on Bob's battlefield, and whether it shows the word (Icons and words) or the icon alone
            fun badge() = alice.nodes(hasContentDescription("flying")).fetchSemanticsNodes().singleOrNull()?.takeIf { field.contains(it.boundsInRoot.center) }
            fun word() = alice.shows(hasText("flying"))
            waitUntil("Bob's Lark showing its flying icon in his main phase: ${alice.screen()}") { badge() != null }
            assertTrue(!word(), "the icon alone outside combat: ${alice.screen()}")
            bob.tap("To combat")
            waitUntil("Bob's Lark showing the flying icon and word on Alice's table as he declares attackers: ${alice.screen()}", along = listOf(alice)) {
                alice.state.turn.step == TurnStep.DeclareAttackers && badge() != null && word()
            }
            bob.declare("No attack", this)
            waitUntil("Bob's combat over on Alice's table, his Lark's flying icon alone again: ${alice.screen()}", along = listOf(alice)) {
                // Bob goes on from his combat where his table holds in it (a stop, or its end of combat step)
                if (bob.status is GameDevice.Status.Stopped || bob.state.turn.step == TurnStep.EndOfCombat)
                    bob.once { bob.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let(bob::tap) }
                alice.state.turn.step !in combat && badge() != null && !word()
            }
            assertTrue(!alice.refusalSeen, "no refusal")
        } finally {
            preferences.badgesOutsideCombat(OutsideCombatBadges.DEFAULT)
            preferences.badgesInCombat(BadgeStyle.IN_COMBAT_DEFAULT)
        }
    }
}
