package arcanum.parser

import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Value

/** HOU (Hour of Devastation) wordings, read by the hou rules in [Sentences] and [HouPhrases]. */
internal object Hou {
    // hou chunk 01: Hollow One, "the number of cards you've cycled or discarded this turn" (also without "cycled or")
    val CARDS_DISCARDED_THIS_TURN = Regex("""the number of cards you've (?:cycled or )?discarded this turn""")
    // hou chunk 01: Imaginary Threats, "creatures target opponent controls" (a noun with its player target)
    val TARGET_PLAYER_CONTROLS = Regex("""(.+?) target (opponent|player) controls""")
    // hou chunk 01: Imaginary Threats, "During that player's next untap step, creatures they control don't untap."
    val DURING_THAT_PLAYERS_NEXT_UNTAP_DONT_UNTAP = Regex("""During that player's next untap step, (.+?) they control (?:don't|doesn't) untap\.""")
    // hou chunk 03: Refuse, "Refuse deals damage to target spell's controller equal to that spell's mana value."
    val DEALS_DAMAGE_TO_TARGETS_CONTROLLER_EQUAL = Regex("""(.+?) deals damage to target (spell|creature|permanent)'s controller equal to that \2's (mana value|power|toughness)\.""")
    // hou chunk 04: Fraying Sanity, "enchanted player mills X cards, where X is the number of cards put into their graveyard from anywhere this
    // turn." ("their": the player who mills)
    val MILLS_X_PUT_INTO_THEIR_GRAVEYARD = Regex("""(.+?) mills X cards, where X is the number of (.+?) (?:that were )?put into their graveyard from (anywhere|the battlefield) this turn\.""")
    // hou chunk 04: Overwhelming Splendor, "Enchanted player can't activate abilities that aren't mana abilities or loyalty abilities."
    val CANT_ACTIVATE_NON_MANA = Regex("""(.+?) can't activate abilities that aren't mana abilities( or loyalty abilities)?\.""")
    // hou chunk 05: Liliana's Defeat, "her controller" (a planeswalker named by a pronoun: "its")
    val HER_OR_HIS_AT_START = Regex("""^(?:her|his) """)
    // hou chunk 05: Tenacious Hunter, "a creature has a -1/-1 counter on it" (a condition about any such object)
    val A_NOUN_HAS_A_COUNTER = Regex("""an? (.+?) has (an? \S+ counter) on it""")
    // hou chunk 05: Earthshaker Khenra, "this creature's power" as the number of a filter ("target creature with power less than or equal to …")
    val THIS_OBJECTS_NUMBER = Regex("""this (creature|permanent)'s (power|toughness|mana value)""")
    // hou chunk 05: Nicol Bolas, God-Pharaoh, "Until end of turn, you may cast that card without paying its mana cost." after an exile until
    val UNTIL_EOT_MAY_CAST_THAT_CARD_FREE = Regex("""Until end of turn, you may cast that card without paying its mana cost\.""")
    // hou chunk 05: Hour of Glory, "If that creature was a God, its controller reveals their hand and exiles all cards from it with the same name as
    // that creature." after an exile of a target
    val IF_WAS_CONTROLLER_REVEALS_EXILES_SAME_NAME = Regex("""If that (creature|permanent) was an? (.+?), its controller reveals their hand and exiles all cards from it with the same name as that \1\.""")
}

internal object HouPhrases {
    fun value(text: String): Value? {
        // hou chunk 01: Hollow One, "the number of cards you've cycled or discarded this turn": cycling a card discards it (CR 702.29a, 702.29c),
        // so these are the cards you've discarded this turn, a cycled card once (CR 702.29d)
        if (Hou.CARDS_DISCARDED_THIS_TURN.matches(text))
            return Value.EventsThisTurn(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You), Measure.Objects)
        return null
    }

    /** hou chunk 05: Earthshaker Khenra, "this creature's power" in a filter's number: this object's (as it last existed once it has left, CR
     * 113.7a, 608.2h), never the tested object's; null when [text] isn't such a number. */
    fun selfNumber(text: String): Value? {
        val m = Hou.THIS_OBJECTS_NUMBER.matchEntire(text) ?: return null
        return Value.Of(Dmr.property(m.groupValues[2]), Objects.Self, Combine.Single)
    }

    fun condition(text: String): Condition? {
        // hou chunk 05: Tenacious Hunter, "a creature has a -1/-1 counter on it": any such permanent on the battlefield, whoever controls it, this
        // one included, checked continuously (CR 611.3a, 122.1)
        Hou.A_NOUN_HAS_A_COUNTER.matchEntire(text)?.let { m ->
            return Condition.Exists(Filters.noun("${m.groupValues[1]} that has ${m.groupValues[2]} on it") ?: return null, atLeast = 1)
        }
        return null
    }
}
