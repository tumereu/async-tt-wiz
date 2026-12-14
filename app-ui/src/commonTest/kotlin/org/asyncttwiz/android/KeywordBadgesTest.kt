package org.asyncttwiz.android

import org.asyncttwiz.automatum.ComputedCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which keyword badges a creature shows, and where (CMB-064, CMB-103, CMB-104, CMB-105). */
class KeywordBadgesTest {
    private fun card(vararg keywords: String, wards: List<String> = emptyList()) =
        ComputedCard("c", 1, 1, 1, 1, keywords = keywords.toList(), wards = wards)

    // CMB-103 (owner, 2026-12-14): the nine combat keywords and haste, hexproof, ward, indestructible and defender, in this order
    @Test fun theKeywordsWithBadges() {
        assertEquals(listOf("Flying", "Reach", "Menace", "Trample", "First strike", "Double strike", "Deathtouch", "Lifelink", "Vigilance",
            "Haste", "Hexproof", "Ward", "Indestructible", "Defender"), KeywordBadges.KEYWORDS)
    }

    // CMB-103: the keywords Automatum works out, each once, in the list's order; others (flash, prowess) have none
    @Test fun aCreaturesBadgesAreItsKeywordsNow() {
        val badges = KeywordBadges.of(card("Defender", "Flash", "Flying", "Prowess", "Haste", "Flying", "Hexproof", "Indestructible"))
        assertEquals(listOf("flying", "haste", "hexproof", "indestructible", "defender"), badges.map { it.words })
        assertEquals(listOf("Flying", "Haste", "Hexproof", "Indestructible", "Defender"), badges.map { it.keyword })
        assertEquals(emptyList(), KeywordBadges.of(null))
        assertEquals(emptyList(), KeywordBadges.of(card("Flash")))
    }

    // CMB-103: a ward with a mana cost carries it ("ward {2}"), one badge for each different ward; another cost says just "ward"
    @Test fun aWardsBadgeCarriesItsManaCost() {
        assertEquals(listOf("ward {2}"), KeywordBadges.of(card("Ward", wards = listOf("Ward {2}"))).map { it.words })
        assertEquals(listOf("ward {1}", "ward"), KeywordBadges.of(card("Ward", "Ward", wards = listOf("Ward {1}", "Ward"))).map { it.words })
        assertEquals(listOf("ward"), KeywordBadges.of(card("Ward")).map { it.words })
        assertTrue(KeywordBadges.of(card("Ward", wards = listOf("Ward {2}"))).all { it.keyword == "Ward" })
    }

    // CMB-064, CMB-104: by default only the other player's creatures, while you declare attackers; with Always every creature on both
    // battlefields, at any time; never a noncreature, nor a closed group's card under its top
    @Test fun whichBattlefieldCreaturesShowBadges() {
        val declaring = KeywordBadgeShowing.WhileDeclaringAttackers
        val always = KeywordBadgeShowing.Always
        assertTrue(KeywordBadges.onBattlefield(declaring, declaringAttackers = true, theirs = true, creature = true, groupTop = true))
        assertFalse(KeywordBadges.onBattlefield(declaring, declaringAttackers = true, theirs = false, creature = true, groupTop = true), "your own")
        assertFalse(KeywordBadges.onBattlefield(declaring, declaringAttackers = false, theirs = true, creature = true, groupTop = true), "not declaring")
        for (theirs in listOf(true, false)) for (declaringAttackers in listOf(true, false))
            assertTrue(KeywordBadges.onBattlefield(always, declaringAttackers, theirs, creature = true, groupTop = true), "always: $theirs $declaringAttackers")
        assertFalse(KeywordBadges.onBattlefield(always, true, true, creature = false, groupTop = true), "not a creature")
        assertFalse(KeywordBadges.onBattlefield(always, true, true, creature = true, groupTop = false), "under a closed group's top")
    }

    // CMB-104, CMB-105 (owner, 2026-12-14): "While declaring attackers" and "Words" by default, in both layouts
    @Test fun theDefaults() {
        assertEquals(KeywordBadgeShowing.WhileDeclaringAttackers, KeywordBadgeShowing.DEFAULT)
        assertEquals(BadgeStyle.Words, BadgeStyle.DEFAULT)
        for (appearance in listOf(CardAppearance(), PhoneCardAppearance, DesktopCardAppearance)) {
            assertEquals(KeywordBadgeShowing.WhileDeclaringAttackers, appearance.keywordBadges)
            assertEquals(BadgeStyle.Words, appearance.badgeStyle)
        }
        assertEquals(listOf("While declaring attackers", "Always"), KeywordBadgeShowing.all.map { it.label })
        assertEquals(listOf("Words", "Icons"), BadgeStyle.all.map { it.label })
        assertEquals(KeywordBadgeShowing.Always, KeywordBadgeShowing.byId(KeywordBadgeShowing.Always.id))
        assertEquals(KeywordBadgeShowing.DEFAULT, KeywordBadgeShowing.byId(null))
        assertEquals(BadgeStyle.Icons, BadgeStyle.byId(BadgeStyle.Icons.id))
        assertEquals(BadgeStyle.DEFAULT, BadgeStyle.byId("unknown"))
    }
}
