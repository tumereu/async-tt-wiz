package arcanum.parser

/** KLD (Kaladesh) wordings, read by the kld rules in [Sentences]. */
internal object Kld {
    // kld chunk 01: Cultivator of Blades, "you may have other attacking creatures get +X/+X until end of turn" (a group's change, if its
    // controller chooses it as the ability resolves, CR 608.2d)
    val YOU_MAY_HAVE_GROUP_GET_OR_GAIN = Regex("""[Yy]ou may have (.+?) (get|gain) (.+)\.""")
    /** A subject that names a target, a single object or a player, not a group ("target creature", "it", "that player"). */
    val NOT_A_GROUP = Regex("""\btarget\b|^(?:it|them|that|this|those|these|enchanted|equipped|each|an?|up to)\b""")
    // kld chunk 03: Captured by the Consulate, "change the target to enchanted creature if able." (the spell of a cast trigger)
    val CHANGE_THE_TARGET_TO_IF_ABLE = Regex("""[Cc]hange the target to (.+?) if able\.""")
    // kld chunk 03: Insidious Will, "You may choose new targets for target spell."
    val MAY_CHOOSE_NEW_TARGETS_FOR_TARGET = Regex("""You may choose new targets for target (.+)\.""")
    // kld chunk 03: Noxious Gearhulk, "you may destroy another target creature. If a creature is destroyed this way, you gain life equal to its
    // toughness."
    val MAY_DESTROY_IF_DESTROYED = Regex("""[Yy]ou may destroy (another )?target (.+?)\. If an? (\w+) (?:is|was) destroyed this way, (.+)""")
    // kld chunk 03: Combustible Gearhulk, "… you mill three cards, then this creature deals damage to that player equal to the total mana value of
    // those cards."
    val DEALS_TO_THAT_PLAYER_TOTAL_OF_THOSE = Regex("""(.+?) deals damage to that player equal to the total mana value of those cards\.""")
    // kld chunk 03: Confiscation Coup, "… You get {E}{E}{E}{E}, then you may pay an amount of {E} equal to that permanent's mana value. If you do,
    // gain control of it."
    val GET_ENERGY_THEN_MAY_PAY_IF_YOU_DO = Regex("""(.+?\. )?(You get (?:\{E\})+), then (you may pay an amount of \{E\} equal to [^.]+\. If you do, .+)""")
    // kld chunk 03: Die Young, "The creature gets -1/-1 until end of turn for each {E} paid this way."
    val THE_CREATURE_GETS_FOR_EACH_PAID = Regex("""(?:The|That) creature gets ([+-]\d+)/([+-]\d+) until end of turn for each (\{E\} paid this way)\.""")
    // kld chunk 03: Spark of Creativity, "You may have Spark of Creativity deal damage to that creature equal to the exiled card's mana value."
    val EXILED_CARDS_NUMBER = Regex("""the exiled card's (mana value|power|toughness)""")
    val YOU_MAY_HAVE_SELF_DEAL_DAMAGE_TO_THAT = Regex("""You may have (.+?) deal damage to (that creature) equal to (.+)\.""")
    // kld chunk 03: Spark of Creativity, "If you don't, you may play that card until end of turn."; Rashmi, "If you don't cast it, put it into
    // your hand."
    val IF_YOU_DONT = Regex("""If you don't(?: (cast) (?:it|that card))?, (.+)""")
    // kld chunk 03: Rashmi, "You may cast it without paying its mana cost if it's a spell with lesser mana value." (than the spell cast)
    val MAY_CAST_IT_FREE_IF_LESSER = Regex("""You may cast (?:it|that card) without paying its mana cost if it's a spell with lesser mana value\.""")
    // kld chunk 03: Depala, "…, put all Dwarf and Vehicle cards from among them into your hand, then put the rest on the bottom of your library in a
    // random order."
    val PUT_THE_REST_ON_THE_BOTTOM_RANDOM = Regex("""Put the rest on the bottom of your library in a random order\.""")
    // kld chunk 03: Dovin Baan, "Until your next turn, up to one target creature gets -3/-0 and its activated abilities can't be activated." (read as
    // "… until your next turn.")
    // kld chunk 03: Depala, "Each Vehicle you control gets +1/+1 as long as it's a creature." (each one while it is one)
    val EACH_GETS_AS_LONG_AS_ITS = Regex("""Each (.+?) gets ([+-]\d+)/([+-]\d+) as long as it's (an? .+)\.""")
    val TARGET_GETS_AND_CANT_BE_ACTIVATED = Regex("""(Up to one target|Target) (.+?) gets ([+-]\d+)/([+-]\d+) and its activated abilities can't be activated (until end of turn|until your next turn)\.""")
    // kld chunk 04: Aetherborn Marauder, "move any number of +1/+1 counters from other permanents you control onto this creature." (from each of
    // those permanents, as many as you choose)
    val MOVE_ANY_NUMBER_FROM_GROUP_ONTO = Regex("""[Mm]ove any number of (\S+) counters from (other .+?) onto (.+?)\.""")
    // kld chunk 04: Midnight Oil, "Your maximum hand size is equal to the number of hour counters on this enchantment."
    val MAXIMUM_HAND_SIZE_EQUAL_TO = Regex("""Your maximum hand size is equal to (.+)\.""")
    // kld chunk 04: Dubious Challenge, "Look at the top ten cards of your library, exile up to two creature cards from among them, then shuffle.
    // Target opponent may choose one of the exiled cards and put it onto the battlefield under their control. Put the rest onto the battlefield
    // under your control."
    val LOOK_EXILE_UP_TO_OPPONENT_MAY_TAKE_ONE = Regex("""Look at the top (\w+) cards of your library, exile up to (\w+) (.+?) from among them, then shuffle\. Target opponent may choose one of the exiled cards and put it onto the battlefield under their control\. Put the rest onto the battlefield under your control\.""")
    // kld chunk 04: Madcap Experiment, "Reveal cards from the top of your library until you reveal an artifact card. Put that card onto the
    // battlefield and the rest on the bottom of your library in a random order. Madcap Experiment deals damage to you equal to the number of cards
    // revealed this way."
    val REVEAL_UNTIL_THEN_DAMAGE_EQUAL_TO_REVEALED = Regex("""(Reveal cards from the top of your library until [^.]+\. [^.]+\.) (.+?) deals damage to you equal to the number of cards revealed this way\.""")
    // kld chunk 04: Aether Tradewinds, "Return target permanent you control and target permanent you don't control to their owners' hands."
    val RETURN_TARGET_AND_TARGET_TO_HANDS = Regex("""Return target (.+?) and target (.+?) to their owners' hands\.""")
    // kld chunk 04: Aetherworks Marvel, "a permanent you control is put into a graveyard" (with no zone named: only a permanent is one, so from the
    // battlefield, CR 110.1)
    val PUT_INTO_A_GRAVEYARD = Regex("""(an? .+?) is put into a graveyard""")
    /** A subject that can only be a permanent: "permanent", or one controlled ("a creature you control", CR 108.4, 110.1); not a
     *  spell, which is controlled on the Stack ("a spell you control", CR 112.1). */
    val ONLY_A_PERMANENT = Regex("""^(?!.*\bspells?\b)(?:.*\bpermanent\b(?! cards?\b)|.* (?:you control|an opponent controls|you don't control)$)""")
}
