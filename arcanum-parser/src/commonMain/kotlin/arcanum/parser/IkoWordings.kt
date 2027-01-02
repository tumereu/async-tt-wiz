package arcanum.parser

import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Value

/** Regular expressions of Ikoria: Lair of Behemoths (iko) wordings read in [Sentences]. */
internal object Iko {
    // iko chunk 10: Solid Footing: "As long as enchanted creature has vigilance, it assigns combat damage equal to its toughness rather than its
    // power.": the condition's subject is the enchanted creature, so "it" is that creature, not the Aura (CR 303.4, 301.5)
    val ATTACHED_SUBJECT = Regex("""(?:Equipped|Enchanted) (?:creature|permanent)""")
    // iko sweep: any condition about the attached object ("is tapped", "has a +1/+1 counter on it", "'s power is 4 or greater")
    val ATTACHED_CONDITION = Regex("""(equipped|enchanted) (creature|permanent)\b.+""")
    // iko sweep: "blocking it" and "it gets/deals … other …" in a trigger about another object (Sentences.itsOfTheTriggerObject)
    val BLOCKING_IT = Regex("""\bblocking it\b""")
    val IT_THEN_OTHER = Regex("""^[Ii]t (?:gets|deals)\b[^.]*\bother\b""")
    // iko sweep: a reflexive trigger's text whose subject is "it" (Sentences, Blb.DO_THEN_WHEN_YOU_DO)
    // iko fixes: Kusari-Gama: "this Equipment deals that much damage to each other creature …": "other" isn't about the Equipment (CR 608.2c)
    val ATTACHMENT_THEN_OTHER_CREATURE = Regex("""^this (?:Equipment|Aura)\b[^.]*\beach other creature\b""", RegexOption.IGNORE_CASE)
    val IT_FIRST = Regex("""^[Ii]t\b""")
    // iko sweep: a condition that begins with "it", "its" or "it's": after an attached subject, about the attached object
    val IT_AT_START = Regex("""^it(?:s|'s)?\b""")
    // iko chunk 01: Yidaro, Wandering Monster: "When you cycle this card, shuffle it into your library from your graveyard. If you've cycled a card
    // named Yidaro, Wandering Monster four or more times this game, put it onto the battlefield from your graveyard instead."
    val CYCLED_SHUFFLE_OR_PUT_ONTO_BATTLEFIELD = Regex("""Shuffle it into your library from your graveyard\. If you've cycled a card named (.+?) (\w+) or more times this game, put it onto the battlefield from your graveyard instead\.""")
    // iko chunk 01: Unpredictable Cyclone
    val CYCLING_WOULD_DRAW_INSTEAD_EXILE_UNTIL_SHARES = Regex("""If a cycling ability of (another )?(.+?) would cause you to draw a card, instead exile cards from the top of your library until you exile a card that shares a card type with the cycled card\. You may cast that card without paying its mana cost\. Then put the exiled cards that weren't cast this way on the bottom of your library in a random order\.""")
    // iko chunk 02: Illuna, Apex of Wishes
    // iko chunk 03: Zirda, the Dawnwaker
    val ABILITIES_YOU_ACTIVATE_COST_LESS = Regex("""Abilities you activate( that aren't mana abilities)? cost (\{\d+\}) less to activate\.( This effect can't reduce the mana in that cost to less than one mana\.)?""")
    // iko chunk 03: Yorion, Sky Nomad
    val EXILE_ANY_NUMBER_RETURN_AT_NEXT_END = Regex("""[Ee]xile any number of (.+?)\. Return those cards to the battlefield at the beginning of the next end step\.""")
    val PUT_IT_ONTO_BATTLEFIELD_OR_INTO_HAND = Regex("""Put (?:it|that card) onto the battlefield or into your hand\.""")
    // iko chunk 04: Death's Oasis: "Then return a creature card with lesser mana value than the creature that died from your graveyard to your hand."
    val RETURN_WITH_LESSER_MANA_VALUE_THAN_TO_HAND = Regex("""(?:Then )?[Rr]eturn an? (.+?) with lesser mana value than (.+?) from your graveyard to your hand\.""")
    // iko chunk 04: Mythos of Illuna: the intervening "if it's a creature"
    val ITS_A_TYPE = Regex("""it's an? (artifact|creature|enchantment|land|planeswalker|battle)""")
    // iko chunk 04: Mythos of Snapdax: "<each player chooses …>. If {B}{R} was spent to cast this spell, you choose the permanents for each player instead."
    val YOU_CHOOSE_FOR_EACH_PLAYER_INSTEAD = Regex("""(.+?)\. If (.+?), you choose the permanents for each player instead\.""")
    // iko chunk 04: Ram Through: "<damage>. If the creature you control has trample, excess damage is dealt to that creature's controller instead."
    val IF_HAS_KEYWORD_EXCESS_TO_CONTROLLER = Regex("""(.+?)\. If (the .+?|it) has ([a-z ]+), excess damage is dealt to that creature's controller instead\.""")
    // iko chunk 04: Stormwild Capridor: "If noncombat damage would be dealt to this creature, prevent that damage. Put a +1/+1 counter on this creature
    // for each 1 damage prevented this way."
    val NONCOMBAT_DAMAGE_WOULD_BE_DEALT = Regex("""^If (noncombat|combat) damage would be dealt to """)
    val PUT_COUNTER_FOR_EACH_DAMAGE_PREVENTED = Regex("""[Pp]ut an? (\S+) counter on (.+?) for each 1 damage prevented this way""")
    // ala chunk 02a: Immortal Coil: "… prevent that damage. Exile a card from your graveyard for each 1 damage prevented this way."
    val EXILE_FROM_GRAVEYARD_FOR_EACH_DAMAGE_PREVENTED = Regex("""[Ee]xile an? ((?:.+? )?card) from your graveyard for each 1 damage prevented this way""")
    // iko chunk 05a: Cunning Nightbonder
    val COST_LESS_AND_CANT_BE_COUNTERED = Regex("""(?:(.+?) )?[Ss]pells((?: with| without) [a-z ]+?)? you cast cost ((?:\{[^}]+\})+) less to cast and can't be countered\.""")
    // iko chunk 05a: Crystalline Giant
    val CHOOSE_COUNTER_KIND_AT_RANDOM_IT_DOESNT_HAVE = Regex("""[Cc]hoose a kind of counter at random that (.+?) doesn't have on it from among (.+?)\. Put a counter of that kind on (.+?)\.""")
    // iko chunk 05a: Titans' Nest
    val ADD_MANA_ONLY_FOR_A_SPELL_THAT = Regex("""Add (.+)\. Spend this mana only to cast an? (spell (?:that's|with|without) .+)\.""")
    // iko chunk 05a: Pollywog Symbiote
    val EACH_SPELL_COSTS_LESS_IF_IT_HAS = Regex("""Each (.+?) spell you cast costs ((?:\{[^}]+\})+) less to cast if it has ([a-z]+)\.""")
    // iko chunk 05b: Grimdancer
    val EXILE_TOP_N_THOSE_GAIN_MAY_CAST_AS_LONG_AS = Regex("""Exile the top (\w+) cards of your library\. (\w+) cards exiled this way gain "You may cast this card from exile as long as (.+?)\."""")
    val LETHAL_DAMAGE_BY_POWER = Regex("""Lethal damage dealt to (.+?) is determined by their power rather than their toughness\.""")
    val ENTERS_WITH_CHOICE_OF_DIFFERENT_COUNTERS = Regex("""(.+) enters with your choice of (\w+) different counters on it from among (.+)\.""")
    // iko chunk 06b: Swallow Whole: "Put a +1/+1 counter on the creature tapped to pay this spell's additional cost."
    val PUT_COUNTER_ON_TAPPED_FOR_ADDITIONAL_COST = Regex("""Put (a|an|one|two|three) (first strike|double strike|\S+) counters? on the (?:creature|permanent) tapped to pay this spell's additional cost\.""")
    // iko chunk 13
    val EXILE_COPY_EXCEPT_PT_IT_GAINS_UNTIL_NEXT_TURN =
        Regex("""(Exile target .+? from your graveyard\.) Create a token that's a copy of that card, except it's (\d+)/(\d+)\. It gains (\w+) until your next turn\.""")
    // iko chunk 06c
    val DEFENDING_PLAYER_SACRIFICES = Regex("""[Dd]efending player sacrifices an? (.+?)(?: of their choice)?( that's blocking it)?\.""")
    val SEARCH_DIFFERENT_NAMES_EXILE_OPPONENT_CHOOSES_CAST_OTHERS = Regex("""Search your library for up to (\w+) (.+?) cards with different names and exile them\. An opponent chooses (\w+) of those cards\. Shuffle (?:that card|those cards) into your library\. You may cast the other cards without paying their mana costs\.(?: (.+))?""")
    // iko chunk 06b: Vivien, Monsters' Advocate: "Put your choice of a reach counter, a vigilance counter, or a trample counter on it."
    val PUT_CHOICE_OF_COUNTERS_ON_IT = Regex("""[Pp]ut your choice of ((?:an? (?:first strike|double strike|\S+) counter, )*an? (?:first strike|double strike|\S+) counter,? or an? (?:first strike|double strike|\S+) counter) on it\.""")
}

/** iko: nouns of Ikoria wordings, tried first by [Filters]. */
internal object IkoPhrases {
    // iko chunk 05a: Titans' Nest: "a spell that's one or more colors without {X} in its mana cost" (CR 107.3, 202.1)
    private val OR_ALTERNATIVE = Regex(""".+ or (?:an? )?\w+ (?:cards?|spells?|permanents?)""")
    private val WITH_X_IN_MANA_COST = Regex("""(.+?) (with|without) \{X\} in (?:its|their) mana costs?""")

    // iko chunk 05b: Charge of the Forever-Beast: "the revealed card's power" (the card a cost or effect revealed, bound as "revealed")
    private val REVEALED_CARDS_NUMBER = Regex("""the revealed card's (power|toughness|mana value)""")

    /** "the revealed card's power": the card revealed before, as it is now (the spell's own additional cost names it, CR 601.2h). */
    fun value(text: String): Value? = REVEALED_CARDS_NUMBER.matchEntire(text)?.let { m ->
        Value.Of(Dmr.property(m.groupValues[1]), Objects.Bound("revealed"), arcanum.api.Combine.Single)
    }

    fun noun(phrase: String): ObjectFilter? {
        // "a land card or an instant card with {X} …": the qualifier belongs to the last alternative only, read where "or" lists are
        WITH_X_IN_MANA_COST.matchEntire(phrase)?.takeIf { !OR_ALTERNATIVE.matches(it.groupValues[1]) }?.let { m ->
            val x = if (m.groupValues[2] == "with") ObjectFilter.XInManaCost else ObjectFilter.Not(ObjectFilter.XInManaCost)
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, x)
        }
        return null
    }
}
