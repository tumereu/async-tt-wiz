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
    // rna chunk 06b: Awaken the Erstwhile: "Each player discards all the cards in their hand, then creates that many 2/2 black Zombie creature tokens."
    val EACH_PLAYER_DISCARDS_HAND_CREATES_THAT_MANY = Regex("""Each player discards all the cards in their hand, then creates that many (.+? tokens?)\.""")
    // rna chunk 06b: Captive Audience: "This enchantment enters under the control of an opponent of your choice." (CR 614.12a, 616.1b)
    val ENTERS_UNDER_CONTROL_OF_CHOSEN_OPPONENT = Regex("""(.+?) enters under the control of an opponent of your choice\.""")
    // rna chunk 06b: Rakdos, the Showstopper: "flip a coin for each creature that isn't a Demon, Devil, or Imp. Destroy each creature whose coin comes
    // up tails." (CR 705.2: nobody calls these flips)
    val FLIP_FOR_EACH_DESTROY_WHOSE_COIN = Regex("""[Ff]lip a coin for each (.+?)\. Destroy each (\w+) whose coin comes up (heads|tails)\.""")
    // rna chunk 06b: Hydroid Krasis: "you gain half X life and draw half X cards. Round down each time." (CR 107.1a)
    val GAIN_HALF_X_DRAW_HALF_X_ROUND = Regex("""[Yy]ou gain half X life and draw half X cards\. Round (down|up) each time\.""")
    // rna chunk 06b: Lumbering Battlement: "for each card exiled with it" (CR 607.2a)
    val CARD_EXILED_WITH = Regex("""card exiled with (.+)""")
    // rna chunk 07a: Verity Circle: "becomes tapped, if it isn't being declared as an attacker, …" (CR 508.1f, 603.4)
    val IF_NOT_DECLARED_AS_ATTACKER = Regex("""if it isn't being declared as an attacker, (.+)""")
    // rna chunk 07a: Mirror March: "flip a coin until you lose a flip." then "For each flip you won, <instruction>." (CR 705)
    val FLIP_UNTIL_YOU_LOSE = Regex("""[Ff]lip a coin until you lose a flip\.""")
    val FOR_EACH_FLIP_YOU_WON = Regex("""For each flip you (?:won|win), (.+)\.""")
    // rna chunk 07a: Mirror March: "Those tokens gain haste." / "Exile them at the beginning of the next end step." after creating them
    val THOSE_TOKENS_GAIN = Regex("""Those tokens gain ([a-z ,]+)\.""")
    // rna chunk 07a: Biomancer's Familiar: "The next time target creature adapts this turn, it adapts as though it had no +1/+1 counters on it."
    // (CR 701.46a)
    val NEXT_TIME_ADAPTS_AS_THOUGH_NO_COUNTERS = Regex("""The next time (target .+?) adapts this turn, it adapts as though it had no \+1/\+1 counters on it\.""")
    // rna chunk 07a: Galloping Lizrog: "you may remove any number of +1/+1 counters from among creatures you control. If you do, put twice that many
    // +1/+1 counters on this creature." (CR 608.2d)
    val MAY_REMOVE_ANY_NUMBER_FROM_AMONG_IF_YOU_DO = Regex("""[Yy]ou may remove any number of (\S+) counters from among (.+?)\. If you do, (.+)""")
    val PUT_TWICE_THAT_MANY_COUNTERS = Regex("""Put twice that many (\S+) counters on (.+)\.""")
    // rna chunk 07b: Dovin, Architect of Law: "That player skips their next untap step." (CR 614.10, 614.10a)
    val SKIPS_NEXT_STEP = Regex("""(That player|Target player|Target opponent|Each opponent) skips their next (untap step|upkeep step|draw step|combat phase)\.""") // m12 chunk 04b: "combat phase"
}
