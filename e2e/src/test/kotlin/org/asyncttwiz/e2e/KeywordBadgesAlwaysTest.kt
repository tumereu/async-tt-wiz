package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.CardAppearancePreferences
import org.asyncttwiz.android.KeywordBadgeShowing
import org.asyncttwiz.appui.AppPlatform
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-14: Settings → Table → "Keyword badges" Always shows every creature's keyword badges at all times, not only while
 * you declare attackers. Alice chooses Always; in Bob's first main phase his Cinder Lark (flying) shows its badge on her table.
 */
class KeywordBadgesAlwaysTest : E2e() {
    // CMB-104, CMB-103: with Keyword badges Always, Bob's Lark shows its flying badge on Alice's table in his main phase, outside any
    // declaration of attackers
    @Test fun alwaysShowsKeywordBadgesOutsideDeclaringAttackers() {
        val preferences = CardAppearancePreferences(AppPlatform.current)
        preferences.keywordBadges(KeywordBadgeShowing.DEFAULT)
        try {
            startGame(TestDeck.larks(), TestDeck.larks(), bobStarts = true,
                deal = { _, b -> "Mountain" in hand(b) && "Cinder Lark" in hand(b) })
            waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-SETTINGS")) }
            alice.tagged("menu-SETTINGS").performClick()
            waitUntil("Keyword badges in Alice's settings") { alice.shows(hasTestTag("keyword-badges-always")) }
            alice.tagged("keyword-badges-always").performScrollTo().performClick()
            waitUntil("Always kept on the device") { preferences.read().keywordBadges == KeywordBadgeShowing.Always }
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
            waitUntil("Bob's Lark on Alice's table", along = listOf(bob)) { alice.field("Cinder Lark", bob.me).size == 1 }
            val field = alice.battlefieldBounds(bob)
            waitUntil("Bob's Lark showing its flying badge on his battlefield in his main phase: ${alice.screen()}") {
                alice.nodes(hasContentDescription("flying")).fetchSemanticsNodes().singleOrNull()?.let { field.contains(it.boundsInRoot.center) } == true
            }
            assertTrue(alice.state.turn.number == 1, "still Bob's first turn, so Alice declares no attackers: ${alice.state.turn}")
            assertTrue(!alice.refusalSeen, "no refusal")
        } finally {
            preferences.keywordBadges(KeywordBadgeShowing.DEFAULT)
        }
    }
}
