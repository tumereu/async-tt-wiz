package arcanum.parser

/** Regular expressions of Ravnica Allegiance (rna) wordings read in [Sentences]. */
internal object Rna {
    // rna chunk 01: Knight of Sorrows: "can block an additional creature each combat" / "an additional seven creatures" as a static predicate,
    // and "can block an additional creature this turn" with the duration cut off (CR 509.1a)
    val CAN_BLOCK_ADDITIONAL = Regex("""can block an additional (?:creature|(\S+) creatures)(?: each combat)?""")
    // rna chunk 01: Tithe Taker: "Abilities your opponents activate cost {1} more to activate unless they're mana abilities." (the ability's
    // controller is the player who activated it, CR 602.2a; CR 601.2f, 605.1a)
    val ABILITIES_COST_TO_ACTIVATE = Regex("""(Activated abilities|Abilities (you|your opponents) activate) cost ((?:\{[^}]+\})+) (more|less) to activate( unless they're mana abilities)?\.""")
    // rna chunk 01: Tithe Taker: "Spells your opponents cast cost {1} more to cast and abilities your opponents activate cost {1} more to activate
    // unless they're mana abilities." (one static ability with both cost changes)
    val CAST_AND_ACTIVATE_COSTS = Regex("""(.+? cost (?:\{[^}]+\})+ (?:more|less) to cast) and ((?:activated )?abilities .+ to activate(?: unless they're mana abilities)?)\.""")
    // rna chunk 04: Incubation Druid: "add three mana of that type" after "Add one mana of any type that … could produce" (CR 106.7)
    val ADD_N_MANA_OF_THAT_TYPE = Regex("""add (\w+) mana of that type""")
    // rna chunk 06a: Amplifire: "Until your next turn, this creature's base power becomes twice that card's power and its base toughness becomes
    // twice that card's toughness." after a reveal until (layer 7b)
    val UNTIL_NEXT_TURN_BASE_POWER_AND_BASE_TOUGHNESS = Regex("""Until your next turn, (.+?)'s base power becomes (.+?) and its base toughness becomes (.+?)\.""")
    // rna chunk 06a: Amplifire: "Put the revealed cards on the bottom of your library in a random order." after a reveal until
    val PUT_REVEALED_ON_BOTTOM_RANDOM = Regex("""Put the revealed cards on the bottom of your library in a random order\.""")
    // rna chunk 06a: Rumbling Ruin: "count the number of +1/+1 counters on creatures you control. Creatures your opponents control with power less
    // than or equal to that number can't block this turn."
    val COUNT_THEN_AT_MOST_THAT_NUMBER_CANT_BLOCK = Regex("""[Cc]ount the number of (.+?)\. (.+?) with (power|toughness) less than or equal to that number can't block this turn\.""")
}
