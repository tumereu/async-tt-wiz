package arcanum.parser

import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Value

/** HOU (Hour of Devastation) wordings, read by the hou rules in [Sentences] and [HouPhrases]. */
internal object Hou {
    // hou chunk 06: Solemnity, "Players can't get counters." / "Counters can't be put on artifacts, creatures, enchantments, or lands."
    val PLAYERS_CANT_GET_COUNTERS = Regex("""Players can't get counters\.""")
    val COUNTERS_CANT_BE_PUT_ON = Regex("""Counters can't be put on (.+)\.""")
    // hou chunk 06: Hazoret's Undying Fury, "Shuffle your library, then exile the top four cards." (the top cards of that library)
    val SHUFFLE_THEN_TOP_CARDS = Regex("""(Shuffle your library, then \w+ the top (?:\w+ cards|card))\.""")
    // hou chunk 06: Hazoret's Undying Fury, "Lands you control don't untap during your next untap step."
    val YOU_CONTROL_DONT_UNTAP_DURING_YOUR_NEXT = Regex("""(.+?) you control (?:don't|doesn't) untap during your next untap step\.""")
    // hou chunk 06: Endless Sands, "Return each creature card exiled with this land to the battlefield under its owner's control."
    val RETURN_EACH_EXILED_WITH_UNDER_OWNERS = Regex("""Return each (.+?) exiled with (.+?) to the battlefield under its owner's control\.""")
    // hou chunk 06: Torment of Hailfire, "Repeat the following process X times. Each opponent loses 3 life unless …"
    val REPEAT_THE_FOLLOWING_PROCESS = Regex("""Repeat the following process (X|\w+) times\. ([^.]+\.)""")
    // hou chunk 06: Hour of Eternity, "For each card exiled this way, create a token that's a copy of that card, …" (each card in turn)
    val THAT_CARD = Regex("""\bthat card\b""")
    // hou fixes: "For each creature put onto the battlefield this way, create a Monster Role token attached to it."
    val FOR_EACH_PUT_ONTO_BATTLEFIELD = Regex("""For each ([\w -]+?) put onto the battlefield this way, (.+)""")
    // hou chunk 06: Gideon's Defeat, "white creature that's attacking or blocking": not part of the target's name
    val THATS_STATUS_SUFFIX = Regex(""" that's (?:attacking or blocking|attacking|blocking|tapped|untapped)$""")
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
    // hou chunk 07: Nissa's Encouragement, "Search your library and graveyard for a card named Forest, a card named Brambleweft Behemoth, and a card
    // named Nissa, Genesis Mage. Reveal those cards, put them into your hand, then shuffle."; the names split at ", a card named" / ", and a card
    // named" (a name may hold a comma: "Nissa, Genesis Mage")
    val SEARCH_FOR_NAMED_CARDS_REVEAL_HAND = Regex("""Search your library( and graveyard)? for (a card named .+?)\. Reveal those cards, put them into your hand, then shuffle\.""")
    val A_CARD_NAMED_SEPARATOR = Regex(""",? (?:and )?a card named """)
    // hou chunk 07: Nissa, Genesis Mage, "Untap up to two target creatures and up to two target lands." (the part after the first "target")
    val AND_UP_TO_N_TARGET = Regex("""(.+?) and up to (\w+) target (.+)""")
}

internal object HouPhrases {
    // hou chunk 06: Gideon's Defeat, "white creature that's attacking or blocking"; Abandoned Sarcophagus, "spells that have a cycling ability"
    private val THATS_STATUS = Regex("""(.+?) that's (attacking or blocking|attacking|blocking|tapped|untapped)""")
    private val THAT_HAS_A_KEYWORD_ABILITY = Regex("""(.+?) that (?:has|have) an? ([a-z]+) ability""")
    // hou chunk 07: Imminent Doom, "you cast a spell with mana value equal to the number of doom counters on this enchantment"; Chalice of the
    // Void, "a player casts a spell with mana value equal to the number of charge counters on this artifact"
    private val CASTS_WITH_MANA_VALUE_EQUAL_TO_COUNTERS =
        Regex("""(you|a player|an opponent) casts? an? (?:(.+?) )?spell with mana value equal to the number of (\S+) counters on (.+)""")

    /** hou chunk 07: a cast of a spell whose mana value equals the number of counters of a kind on this object as it is cast (CR 601.2i, 603.2; X
     * counted on the Stack, CR 202.3e); [self]: this object's names. Null when [text] isn't such an event. */
    fun event(text: String, self: Set<String>): EventPattern? {
        CASTS_WITH_MANA_VALUE_EQUAL_TO_COUNTERS.matchEntire(text)?.takeIf { it.groupValues[4] in self }?.let { m ->
            val kind = Counters.kind(m.groupValues[3]) ?: return null
            val spell = if (m.groupValues[2].isEmpty()) ObjectFilter.Category(ObjectCategory.Spell) else Filters.spellKind(m.groupValues[2]) ?: return null
            val by = when (m.groupValues[1]) { "you" -> PlayerFilter.You; "an opponent" -> PlayerFilter.Opponent; else -> PlayerFilter.Any }
            return EventPattern.Cast(Filters.all(spell, ObjectFilter.ManaValue(Comparison.Equal, Value.Of(NumericProperty.Counters(kind), Objects.Self, Combine.Single))), by)
        }
        return null
    }

    fun noun(phrase: String): ObjectFilter? {
        // hou chunk 06: the status read as it is before the noun ("attacking or blocking white creature", CR 508.1k, 509.1g)
        THATS_STATUS.matchEntire(phrase)?.let { m -> Filters.noun("${m.groupValues[2]} ${m.groupValues[1]}")?.let { return it } }
        // hou chunk 06: a keyword ability the object has, as "with a cycling ability" (it exists in every zone, CR 702.29b)
        THAT_HAS_A_KEYWORD_ABILITY.matchEntire(phrase)?.let { m -> Filters.noun("${m.groupValues[1]} with a ${m.groupValues[2]} ability")?.let { return it } }
        return null
    }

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
