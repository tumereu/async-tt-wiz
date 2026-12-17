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

    // CMB-104, CMB-105 (owner, 2026-12-14): "While declaring attackers" and "Icons and words" by default (named so, owner, 2026-12-17), in both layouts
    @Test fun theDefaults() {
        assertEquals(KeywordBadgeShowing.WhileDeclaringAttackers, KeywordBadgeShowing.DEFAULT)
        assertEquals(BadgeStyle.IconsAndWords, BadgeStyle.DEFAULT)
        for (appearance in listOf(CardAppearance(), PhoneCardAppearance, DesktopCardAppearance)) {
            assertEquals(KeywordBadgeShowing.WhileDeclaringAttackers, appearance.keywordBadges)
            assertEquals(BadgeStyle.IconsAndWords, appearance.badgeStyle)
        }
        assertEquals(listOf("While declaring attackers", "Always"), KeywordBadgeShowing.all.map { it.label })
        assertEquals(listOf("Icons and words", "Icons"), BadgeStyle.all.map { it.label })
        assertEquals(KeywordBadgeShowing.Always, KeywordBadgeShowing.byId(KeywordBadgeShowing.Always.id))
        assertEquals(KeywordBadgeShowing.DEFAULT, KeywordBadgeShowing.byId(null))
        assertEquals(BadgeStyle.Icons, BadgeStyle.byId(BadgeStyle.Icons.id))
        assertEquals(BadgeStyle.DEFAULT, BadgeStyle.byId("unknown"))
    }

    // CMB-065, CMB-105 (owner, 2026-12-15): a tapped card (drawn sideways, 42 × 30) has badges of the same size as an untapped one
    // of the same size (30 × 42): the size comes from the card's own width, never from its drawn bounds
    @Test fun tappedAndUntappedCardsHaveTheSameBadgeSize() {
        val untapped = KeywordBadgeSize.cardWidth(30f, 42f)
        val tapped = KeywordBadgeSize.cardWidth(42f, 30f)
        assertEquals(30f, untapped)
        assertEquals(untapped, tapped)
        assertEquals(KeywordBadgeSize.scale(untapped), KeywordBadgeSize.scale(tapped))
        for (words in listOf("flying", "first strike", "ward {2}", "indestructible"))
            assertEquals(KeywordBadgeSize.wordText(words, untapped), KeywordBadgeSize.wordText(words, tapped), words)
    }

    // CMB-065 (owner, 2026-12-15): full size on a card 44 dp wide or wider, smaller with a smaller card; a word badge's words shrink
    // further where they don't fit beside its icon, never below the smallest text
    @Test fun badgesScaleWithTheCardsOwnWidth() {
        assertEquals(1f, KeywordBadgeSize.scale(44f))
        assertEquals(1f, KeywordBadgeSize.scale(80f))
        assertEquals(.5f, KeywordBadgeSize.scale(22f))
        assertEquals(.25f, KeywordBadgeSize.scale(4f))
        assertEquals(KeywordBadgeSize.TEXT, KeywordBadgeSize.wordText("flying", 60f))
        assertTrue(KeywordBadgeSize.wordText("indestructible", 30f) < KeywordBadgeSize.TEXT * KeywordBadgeSize.scale(30f), "shrunk to fit")
        assertEquals(KeywordBadgeSize.MIN_TEXT, KeywordBadgeSize.wordText("indestructible", 4f), "then clipped")
    }

    // CMB-065 (owner, 2026-12-15): icon badges sit side by side as many as fit, wrapping onto more rows; at least one in a row
    @Test fun iconBadgesWrapOntoRows() {
        // Full size: 13 dp icons with 1 dp gaps, so three fit in 41 dp and four need 55
        assertEquals(3, KeywordBadgeSize.iconsPerRow(41f, 44f))
        assertEquals(3, KeywordBadgeSize.iconsPerRow(54f, 44f))
        assertEquals(4, KeywordBadgeSize.iconsPerRow(55f, 44f))
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7)), KeywordBadgeSize.iconRows(listOf(1, 2, 3, 4, 5, 6, 7), 44f, 44f))
        assertEquals(1, KeywordBadgeSize.iconsPerRow(2f, 44f))
        // A tapped card's icons are the same size as an untapped one's; its wider drawn width fits more of them side by side
        assertEquals(3, KeywordBadgeSize.iconsPerRow(30f, KeywordBadgeSize.cardWidth(30f, 42f)))
        assertEquals(4, KeywordBadgeSize.iconsPerRow(42f, KeywordBadgeSize.cardWidth(42f, 30f)))
    }
}
