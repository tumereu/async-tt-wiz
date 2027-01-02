package arcanum.parser

import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.RecipientFilter
import arcanum.api.Value

/** Magic Origins (ori): regular expressions of the wordings read in [Sentences]. */
internal object Ori {
    // ori chunk 01: spell mastery (an ability word, CR 207.2c), "If …, you may do more of what the paragraph before did"
    // Gather the Pack: "put up to two creature cards from among the revealed cards into your hand instead of one."
    // ktk chunk 02: See the Unwritten: "you may put two creature cards onto the battlefield instead of one." (up to that many, as "you may put a …")
    val IF_PUT_UP_TO_N_INSTEAD_OF_ONE = Regex(
        """If (.+?), (?:put up to|you may put) (\w+) (.+? cards)(?: from among the revealed cards)? (into your hand|onto the battlefield) instead of one\.""")
    // Nissa's Pilgrimage: "search your library for up to three basic Forest cards instead of two."
    val IF_SEARCH_FOR_UP_TO_N_INSTEAD = Regex("""If (.+?), search your library for up to (\w+) (.+? cards) instead of (\w+)\.""")
    // Talent of the Telepath: "you may cast up to two instant and/or sorcery spells from among the revealed cards instead of one."
    val IF_MAY_CAST_UP_TO_N_INSTEAD_OF_ONE = Regex("""If (.+?), you may cast up to (\w+) (.+?) spells from among the revealed cards instead of one\.""")
    // Necromantic Summons: "that creature enters with two additional +1/+1 counters on it."
    val IF_THAT_CREATURE_ENTERS_WITH_ADDITIONAL = Regex("""If (.+?), that creature enters with (\w+) additional (\S+) counters? on it\.""")
    // Psychic Rebuttal: "you may copy the spell countered this way."
    val IF_MAY_COPY_COUNTERED = Regex("""If (.+?), you may copy the spell countered this way\.""")
    // Talent of the Telepath: "You may cast an instant or sorcery spell from among them without paying its mana cost." (one, CR 608.2g)
    // m13 chunk 02b: Mindclaw Shaman: "... from among those cards ..." (a revealed hand)
    val MAY_CAST_ONE_FROM_AMONG_FREE = Regex("""You may cast an? (.+?) spell from among (?:them|those cards) without paying its mana cost\.""")
    // Ravaging Blaze: "[this] also deals X damage to that creature's controller."
    val ALSO_DEALS_TO_THAT_CONTROLLER = Regex("""(.+?)(?: also)? deals (\d+|X) damage to that (\w+)'s controller\.""")
    // Animist's Awakening: "untap those lands."
    val UNTAP_THOSE = Regex("""Untap those (\w+)s\.""")

    // ori chunk 03: conditions, mill and the planeswalkers of the transform cycle
    // Tainted Remedy: "If an opponent would gain life, that player loses that much life instead."
    val WOULD_GAIN_LIFE_LOSES_INSTEAD = Regex("""If (you|an opponent|a player) would gain life, (you lose|that player loses|they lose) that much life instead\.""")
    // Starfield of Nyx: "each other non-Aura enchantment you control is a creature in addition to its other types and has base power and base toughness …"
    val EACH_IS_CREATURE_WITH_MANA_VALUE_PT = Regex(
        """[Ee]ach (other )?(.+?) is a creature in addition to its other types and has base power and base toughness each equal to its mana value\.""")
    // Gideon, Battle-Forged: "Up to one target creature an opponent controls attacks Gideon during its controller's next turn if able."
    val ATTACKS_SELF_DURING_NEXT_TURN = Regex("""(.+?) attacks (.+?) during its controller's next turn if able\.""")
    // m12 chunk 03a: Gideon Jura: "During target opponent's next turn, creatures that player controls attack Gideon Jura if able."
    val DURING_TARGETS_NEXT_TURN_CREATURES_ATTACK_SELF =
        Regex("""During target (opponent|player)'s next turn, (.+?) that player controls attack (.+?) if able\.""")
    // Liliana, Heretical Healer: "exile Liliana, Heretical Healer, then return her to the battlefield transformed …. If you do, create a 2/2 …."
    val EXILE_THEN_RETURN_IF_YOU_DO = Regex("""([Ee]xile .+?, then return (?:it|him|her) to the battlefield[^.]*)\. If you do, (.+)""")
    // Chandra, Roaring Flame: 'Each player dealt damage this way gets an emblem with "…"'
    val EACH_PLAYER_DEALT_DAMAGE_GETS_EMBLEM = Regex("""Each player dealt damage this way gets an emblem with "(.+)"\.?""")

    // ori chunk 04
    // Graveblade Marauder: "that player loses life equal to the number of creature cards in your graveyard."
    val THAT_PLAYER_LOSES_LIFE_EQUAL_TO = Regex("""That player loses life equal to ([^.]+)\.""")
    // Touch of Moonglove: "Whenever a creature dealt damage by that creature dies this turn, its controller loses 2 life."
    val WHENEVER_DEALT_DAMAGE_BY_THAT_DIES_THIS_TURN = Regex("""Whenever an? (.+?) dealt damage by that creature dies this turn, (.+)""")
    // The Great Aurora: "Each player shuffles all cards from their hand and all permanents they own into their library, then draws that many cards."
    const val EACH_SHUFFLES_HAND_AND_PERMANENTS_DRAWS =
        "Each player shuffles all cards from their hand and all permanents they own into their library, then draws that many cards."
    // The Great Aurora: "Each player may put any number of land cards from their hand onto the battlefield."
    val EACH_PLAYER_MAY_PUT_ANY_NUMBER = Regex("""Each player may put any number of (.+? cards) from their hand onto the battlefield\.""")
    // Tragic Arrogance: "For each player, you choose from among the permanents that player controls an artifact, a creature, …, and a planeswalker.
    // Then each player sacrifices all other nonland permanents they control."
    val YOU_CHOOSE_TYPES_FOR_EACH_PLAYER_SACRIFICE_OTHERS = Regex("""For each player, you choose from among the (\w+)s that player controls """ +
        """((?:an? \w+, )+and an? \w+)\. Then each player sacrifices all other (.+?)s they control\.""")
    // Alhammarret, High Arbiter: "As Alhammarret enters, each opponent reveals their hand. You choose the name of a nonland card revealed this way."
    val AS_ENTERS_OPPONENTS_REVEAL_HANDS_CHOOSE_NAME = Regex(
        """As (.+?) enters, each opponent reveals their hand\. (You choose|Choose) (the name of an? (.+? card) revealed this way\.)""")
}

/** ori: phrases read by [Phrases]. */
internal object OriPhrases {
    // Chandra, Fire of Kaladesh: "Chandra has dealt 3 or more damage this turn"
    private val HAS_DEALT_DAMAGE = Regex("""(.+?) has dealt (\w+) or more damage this turn""")
    // Kytheon, Hero of Akros: "Kytheon and at least two other creatures attacked this combat"
    private val SELF_AND_OTHERS_ATTACKED = Regex("""(.+?) and at least (\w+) other (.+?) attacked this combat""")
    // Gilt-Leaf Winnower: "non-Elf creature whose power and toughness aren't equal"
    private val POWER_AND_TOUGHNESS_EQUAL = Regex("""(.+?) whose power and toughness (are|aren't) equal""")

    fun condition(text: String, self: Set<String>): Condition? {
        // All the damage it dealt, to whatever it was dealt, added up (CR 120.1)
        HAS_DEALT_DAMAGE.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { m ->
            val n = m.groupValues[2].toIntOrNull() ?: Numbers.count(m.groupValues[2]) ?: return null
            return Condition.HappenedThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), atLeast = n, measure = Measure.Amount)
        }
        // Declared as attackers in this combat, whatever has become of the others since (CR 508.1k, 506.4)
        SELF_AND_OTHERS_ATTACKED.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { m ->
            val n = Numbers.count(m.groupValues[2]) ?: return null
            val others = Filters.noun(m.groupValues[3]) ?: Filters.noun(m.groupValues[3].removeSuffix("s")) ?: return null
            return Condition.And(listOf(Condition.ObjectMatches(Objects.Self, ObjectFilter.AttackedThisCombat), Condition.HappenedThisCombat(
                EventPattern.Attack(Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), others)), atLeast = n, measure = Measure.Objects)))
        }
        return null
    }

    fun noun(phrase: String): ObjectFilter? = POWER_AND_TOUGHNESS_EQUAL.matchEntire(phrase)?.let { m ->
        val equal = ObjectFilter.Power(Comparison.Equal, Value.Of(NumericProperty.Toughness, Objects.Tested, Combine.Single))
        Filters.all(Filters.noun(m.groupValues[1]) ?: return null, if (m.groupValues[2] == "are") equal else ObjectFilter.Not(equal))
    }
}
