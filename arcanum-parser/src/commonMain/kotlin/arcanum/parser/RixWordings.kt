package arcanum.parser

/** RIX (Rivals of Ixalan) wordings, read by the rix rules in [Sentences]. */
internal object Rix {
    // rix chunk 01: Timestream Navigator, "{2}{U}{U}, {T}, Put this creature on the bottom of its owner's library: …" (a cost moving this
    // permanent, CR 601.2h, 401.4)
    val PUT_ON_BOTTOM_OF_OWNERS_LIBRARY_COST = Regex("""Put (.+?) on the bottom of its owner's library""")
    // rix chunk 01: Radiant Destiny, "Creatures you control of the chosen type get +1/+1. As long as you have the city's blessing, they also have
    // vigilance."
    val GET_AS_LONG_AS_THEY_ALSO_HAVE = Regex("""(.+?) (get [+-]\d+/[+-]\d+)\. As long as (.+?), they also have (.+)\.""")
    // rix chunk 01: Tilonalli's Summoner, "At the beginning of the next end step, exile those tokens unless you have the city's blessing."
    val AT_NEXT_END_STEP_THOSE_TOKENS = Regex("""At the beginning of the next end step, (exile|sacrifice) (it|them|that token|those tokens)(?: unless (.+))?\.""")
    val THOSE_TOKENS_WORD = Regex("""\b(?:[Tt]hose tokens|[Tt]hat token)\b""")
    // rix chunk 02: Golden Guardian, "When this creature dies this turn, return it to the battlefield transformed under your control." (a delayed
    // trigger the ability makes)
    val WHEN_SELF_DIES_THIS_TURN = Regex("""When (.+?) dies this turn, (.+)""")
    // rix chunk 02: Cherished Hatchling, "you may cast Dinosaur spells this turn as though they had flash, and whenever you cast a Dinosaur spell
    // this turn, it gains "When this creature enters, you may have it fight another target creature.""
    val MAY_CAST_AS_THOUGH_FLASH_AND_WHENEVER = Regex("""[Yy]ou may cast (.+?) this turn as though they had flash, and whenever (.+?) this turn, (.+)""")
    // rix chunk 02: 'it gains "…"' in a cast trigger: the spell
    val SPELL_GAINS_QUOTED = Regex("""(?:It|That spell) gains "(.+)"\.?""")
    // rix chunk 02: Protean Raider, "If you attacked this turn, you may have this creature enter as a copy of any creature on the battlefield."
    val IF_CONDITION_MAY_ENTER_AS_COPY = Regex("""If (.+?), (you may have .+? enter (?:tapped )?as a copy of .+)""")
    // rix chunk 03: Azor's Gateway, "cards with five or more different mana values are exiled with Azor's Gateway" (each mana value once, CR 202.3,
    // 607.2a)
    val DIFFERENT_MANA_VALUES_EXILED_WITH = Regex("""cards with (\w+) or more different mana values are exiled with (.+)""")
    // rix chunk 03: Hadana's Climb, "that creature has three or more +1/+1 counters on it"
    val IT_HAS_N_OR_MORE_COUNTERS = Regex("""that creature has (\w+) or more (\S+) counters on it""")
    // rix chunk 03: Profane Procession, "Then if there are three or more cards exiled with Profane Procession, transform it." ("it" is the
    // object the condition names)
    val IF_NAMING_SELF_TRANSFORM_IT = Regex("""(?:Then )?[Ii]f (.+?), transform it\.""")
    // rix chunk 03: Metzali, Tower of Triumph, "Choose a creature at random that attacked this turn."
    val CHOOSE_AT_RANDOM_THAT = Regex("""Choose an? (\w+) at random (that .+)\.""")
    // rix chunk 03: Charging Tuskodon, "If this creature would deal combat damage to a player, it deals double that damage to that player instead."
    val SELF_WOULD_DEAL_COMBAT_DAMAGE_TO_PLAYER_DOUBLE = Regex("""If (.+?) would deal combat damage to a player, it deals double that damage to that player instead\.""")
    // rix chunk 03: Angrath, the Flame-Chained, "Sacrifice it at the beginning of the next end step if it has mana value 3 or less."
    val TRAILING_IF_IT_HAS = Regex("""([A-Z].+?) if it has (power|toughness|mana value) (\d+) or (less|greater)\.""")
    // rix chunk 03: Angrath, the Flame-Chained, "Each opponent loses life equal to the number of cards in their graveyard." (each their own)
    val EACH_LOSES_LIFE_EQUAL_TO_THEIR = Regex("""(Each opponent|Each player) loses life equal to the number of (.+?) in their (graveyard|hand|library)\.""")
    // rix chunk 03: Release to the Wind, "For as long as that card remains exiled, its owner may cast it without paying its mana cost." after an exile
    val AS_LONG_AS_EXILED_OWNER_MAY_CAST = Regex("""For as long as (?:that card|it) remains exiled, its owner may (cast|play) it( without paying its mana cost)?\.""")
    // rix chunk 03: The Immortal Sun, "Players can't activate planeswalkers' loyalty abilities." (CR 606.3)
    val CANT_ACTIVATE_LOYALTY = Regex("""(Players|Your opponents) can't activate planeswalkers' loyalty abilities\.""")
    // rix chunk 03: Sphinx's Decree, "Each opponent can't cast instant or sorcery spells during that player's next turn."
    val CANT_CAST_DURING_NEXT_TURN = Regex("""(Each opponent|Each player|Target opponent|Target player) can't cast (.+?) during (?:that player's|their) next turn\.""")
    // rix chunk 03: Mastermind's Acquisition, "Put a card you own from outside the game into your hand." (CR 400.11)
    val PUT_FROM_OUTSIDE_INTO_HAND = Regex("""Put an? (.+?) you own from outside the game into your hand\.""")
    // rix chunk 03: Angrath, Minotaur Pirate, "Angrath deals 1 damage to target opponent or planeswalker and each creature that player or that
    // planeswalker's controller controls."
    val DEALS_TO_OPPONENT_OR_PW_AND_EACH = Regex("""(.+?) deals (\d+) damage to target ((?:opponent|player) or planeswalker) and each (.+?) that player or that planeswalker's controller controls\.""")
    // rix chunk 03: Angrath, Minotaur Pirate, "Destroy all creatures target opponent controls."
    val DESTROY_ALL_TARGET_CONTROLS = Regex("""Destroy all (.+?) target (opponent|player) controls\.""")
    // rix chunk 03: Angrath, Minotaur Pirate, "Angrath deals damage to that player equal to their total power." after destroying them
    val DEALS_TO_THAT_PLAYER_THEIR_TOTAL_POWER = Regex("""(.+?) deals damage to that player equal to their total power\.""")
    // rix chunk 03: Form of the Dinosaur, "that creature deals damage equal to its power to you"
    val THAT_CREATURE_DEALS_POWER_TO_YOU = Regex("""[Tt]hat creature deals damage equal to its power to you\.?""")
    // rix chunk 03: Induced Amnesia, "target player exiles all cards from their hand face down, then draws that many cards."
    val EXILES_HAND_FACE_DOWN_THEN_DRAWS = Regex("""[Tt]arget player exiles all cards from their hand( face down)?, then draws that many cards\.""")
    // rix chunk 03: Induced Amnesia, "return the exiled cards to their owner's hand." (the cards its linked ability exiled, CR 607.2a)
    val RETURN_THE_EXILED_CARDS_TO_HAND = Regex("""[Rr]eturn the exiled cards to their owner's hand\.""")
    // rix chunk 03: Silent Gravestone, "Exile this artifact and all cards from all graveyards."
    val EXILE_SELF_AND = Regex("""Exile (.+?) and (all cards from all graveyards)\.""")
    // rix chunk 03: Bishop of Binding, "the power of the exiled card"
    val THE_POWER_OF_THE_EXILED_CARD = Regex("""the (power|toughness|mana value) of the exiled card""")
    // rix chunk 03: Blood Sun, "All lands lose all abilities except mana abilities." (CR 605.1a, 613.1f)
    val LOSE_ALL_ABILITIES_EXCEPT_MANA = Regex("""All (.+?) lose all abilities except mana abilities\.""")
    // rix chunk 03: Crafty Cutpurse, "each token that would be created under an opponent's control this turn is created under your control instead."
    val TOKENS_CREATED_UNDER_YOUR_CONTROL_INSTEAD = Regex("""[Ee]ach token that would be created under an opponent's control this turn is created under your control instead\.""")

    // rix sweep: a payment offered with X ("you may pay {X}. If you do", "pay X life", "sacrifice X lands"), CR 107.3f, 118.12
    val MAY_PAY_X = Regex("""pay \{X|\bmay (?:pay|sacrifice|discard|remove|exile|tap|return) (?:(?!target)[^.])*?\bX\b[^.]*\. (?:If|When) you do\b""")
    // rix sweep: X in a cost the permanent spell may be cast with, besides its mana cost (CR 107.3a, 107.3m)
    val CASTING_COST_X = Regex("""(?m)^(?:Kicker|Multikicker|Bestow|Evoke|Dash|Escape|Flashback|Mutate|Blitz|Emerge|Spectacle|Madness|Miracle|Warp|Offspring)\b[^(\n]*(?:\{X|\bX\b)|""" +
        """As an additional cost to cast this spell, [^.\n]*\bX\b|\bX\b[^.\n]* rather than pay this spell's mana cost""")
    // rix sweep: a morph, megamorph or disguise cost with X (CR 702.37f, 702.168e)
    val TURN_UP_COST_X = Regex("""(?m)^(?:Morph|Megamorph|Disguise)\b[^(\n]*(?:\{X|\bX\b)""")
    // rix sweep: a cycling or typecycling cost with X (CR 702.29a, 107.3a)
    val CYCLING_COST_X = Regex("""(?mi)^[\w ]*cycling\b[^(\n]*(?:\{X|\bX\b)""")
    // rix sweep: "the exiled card(s)" as a reference to another ability's exile (CR 607.2a), and an instruction to exile
    val THE_EXILED_CARDS = Regex("""\b[Tt]he exiled cards?\b""")
    val EXILES = Regex("""\b[Ee]xiles? """)
}
