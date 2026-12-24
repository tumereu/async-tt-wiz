package org.asyncttwiz.android

import org.asyncttwiz.automatum.CombatChoices
import org.asyncttwiz.automatum.CombatShown
import org.asyncttwiz.automatum.ComputedCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.asyncttwiz.protocol.TurnPosition
import org.asyncttwiz.protocol.TurnState

/** Which keyword badges a creature shows, where and in which style (CMB-064, CMB-103, CMB-104, CMB-105). */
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

    // CMB-107 (owner, 2026-12-24): while attackers (blockers) are declared, a creature that must attack (block) says so until it is among them;
    // none does once the declaration may be made, as when only one of them can attack; outside a declaration none does
    @Test fun aCreatureThatMustAttackOrBlockSaysSoUntilItIsDeclared() {
        fun shown(attackers: Boolean, refused: String? = "Ember Cub must attack if able.") =
            CombatShown(CombatChoices("alice", attackers, must = setOf("cub", "hound")), draftRefusal = refused)
        val attack = KeywordBadges.MUST_ATTACK
        assertEquals(mapOf("cub" to attack, "hound" to attack), KeywordBadges.must(shown(attackers = true), emptySet()))
        assertEquals("must attack", attack.words)
        assertEquals(mapOf("hound" to attack), KeywordBadges.must(shown(attackers = true), setOf("cub")))
        assertEquals(emptyMap(), KeywordBadges.must(shown(attackers = true, refused = null), setOf("cub")), "only one can attack")
        assertEquals(mapOf("cub" to KeywordBadges.MUST_BLOCK), KeywordBadges.must(shown(attackers = false), setOf("hound")))
        assertEquals("must block", KeywordBadges.MUST_BLOCK.words)
        assertEquals(emptyMap(), KeywordBadges.must(CombatShown.NONE, emptySet()))
    }

    // CMB-064, CMB-104 (owner, 2026-12-23): in combat every creature on both battlefields in the "In combat" style; outside it every
    // creature in the "Outside combat" one, none with Off; never a noncreature, nor a closed group's card under its top
    @Test fun whichBattlefieldCreaturesShowBadgesInWhichStyle() {
        val off = OutsideCombatBadges.Off
        val icons = BadgeStyle.Icons
        val words = BadgeStyle.IconsAndWords
        assertEquals(words, KeywordBadges.onBattlefield(off, words, inCombat = true, creature = true, groupTop = true))
        assertEquals(icons, KeywordBadges.onBattlefield(off, icons, inCombat = true, creature = true, groupTop = true))
        assertEquals(icons, KeywordBadges.onBattlefield(words, icons, inCombat = true, creature = true, groupTop = true), "the in-combat style")
        assertNull(KeywordBadges.onBattlefield(off, words, inCombat = false, creature = true, groupTop = true), "Off outside combat")
        assertEquals(icons, KeywordBadges.onBattlefield(icons, words, inCombat = false, creature = true, groupTop = true))
        assertEquals(words, KeywordBadges.onBattlefield(words, icons, inCombat = false, creature = true, groupTop = true))
        for (inCombat in listOf(true, false)) {
            assertNull(KeywordBadges.onBattlefield(words, words, inCombat, creature = false, groupTop = true), "not a creature")
            assertNull(KeywordBadges.onBattlefield(words, words, inCombat, creature = true, groupTop = false), "under a closed group's top")
        }
    }

    // CMB-064 (owner, 2026-12-23): in combat from the declaration of attackers until the combat ends (its end of combat step included),
    // whoever attacks; not at the beginning of combat, nor in the main phases
    @Test fun inCombatFromTheDeclarationOfAttackersUntilTheCombatEnds() {
        fun at(position: TurnPosition, active: String = "a") = KeywordBadges.inCombat(TurnState(active, "3", position.phase, position.step))
        val combat = listOf(TurnPosition.DECLARE_ATTACKERS, TurnPosition.DECLARE_BLOCKERS, TurnPosition.FIRST_STRIKE_DAMAGE,
            TurnPosition.COMBAT_DAMAGE, TurnPosition.END_COMBAT)
        for (position in TurnPosition.entries) for (active in listOf("a", "b"))
            assertEquals(position in combat, at(position, active), "$position, $active's turn")
    }

    // CMB-104, CMB-105 (owner, 2026-12-23): "Outside combat" Off and "In combat" Icons and words by default, in both layouts; "Outside
    // combat" offers Off, Icons and Icons and words, "In combat" Icons and Icons and words
    @Test fun theDefaults() {
        assertEquals(OutsideCombatBadges.Off, OutsideCombatBadges.DEFAULT)
        assertEquals(BadgeStyle.IconsAndWords, BadgeStyle.IN_COMBAT_DEFAULT)
        for (appearance in listOf(CardAppearance(), PhoneCardAppearance, DesktopCardAppearance)) {
            assertEquals(OutsideCombatBadges.Off, appearance.badgesOutsideCombat)
            assertEquals(BadgeStyle.IconsAndWords, appearance.badgesInCombat)
        }
        assertEquals(listOf("Off", "Icons", "Icons and words"), OutsideCombatBadges.all.map { it.label })
        assertEquals(listOf("Icons", "Icons and words"), BadgeStyle.all.map { it.label })
        assertEquals(BadgeStyle.Icons, OutsideCombatBadges.byId(BadgeStyle.Icons.id))
        assertEquals(BadgeStyle.IconsAndWords, OutsideCombatBadges.byId(BadgeStyle.IconsAndWords.id))
        assertEquals(OutsideCombatBadges.DEFAULT, OutsideCombatBadges.byId(null))
        assertEquals(BadgeStyle.Icons, BadgeStyle.byId(BadgeStyle.Icons.id))
        assertEquals(BadgeStyle.IN_COMBAT_DEFAULT, BadgeStyle.byId(OutsideCombatBadges.Off.id), "no Off in combat")
        assertEquals(BadgeStyle.IN_COMBAT_DEFAULT, BadgeStyle.byId("unknown"))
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
