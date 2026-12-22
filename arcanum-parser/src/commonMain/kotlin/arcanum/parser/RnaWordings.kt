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
}
