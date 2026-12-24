package arcanum.parser

/** GRN (Guilds of Ravnica) wordings, read by the grn rules in [Sentences]. */
internal object Grn {
    // grn chunk 04: Justice Strike, "Target creature deals damage to itself equal to its power." (the creature is the source, CR 120.3)
    val TARGET_DEALS_DAMAGE_TO_ITSELF = Regex("""Target (.+?) deals damage to itself equal to its power\.""")
    // grn chunk 04: Invert, "Switch the power and toughness of each of up to two target creatures until end of turn." (CR 613.4d)
    val SWITCH_PT_OF_EACH_UNTIL_EOT = Regex("""Switch the power and toughness of each of up to (\w+) target (.+?) until end of turn\.""")
    // grn chunk 04: Experimental Frenzy, "You can't play lands or cast spells from your hand." (CR 101.2, 305.2)
    val CANT_PLAY_LANDS_OR_CAST_FROM_HAND = Regex("""You can't play lands or cast spells from your hand\.""")
    // grn chunk 04: Book Devourer, "you may discard all the cards in your hand. If you do, draw that many cards."
    val MAY_DISCARD_HAND_DRAW_THAT_MANY = Regex("""[Yy]ou may discard all the cards in your hand\. If you do, draw that many cards\.""")
    // grn chunk 04: Underrealm Lich, "If you would draw a card, instead look at the top three cards of your library, then …" (CR 614.1a)
    val IF_YOU_WOULD_DRAW_INSTEAD_FIRST = Regex("""If you would draw a card, instead (.+?)\.(?: (.+))?""")
    // grn chunk 04: Thief of Sanity, "look at the top three cards of that player's library, exile one of them face down, then put the rest into
    // their graveyard." (CR 406.3)
    val LOOK_AT_TOP_EXILE_FACE_DOWN_REST_GRAVEYARD = Regex("""[Ll]ook at the top (\w+) cards of that player's library, exile (\w+) of them face down, then put the rest into their graveyard\.""")
    // grn chunk 04: Etrata, "exile target creature that player controls and put a hit counter on that card." (the exiled card, CR 400.7, 122.1)
    val EXILE_TARGET_AND_PUT_COUNTER_ON_THAT_CARD = Regex("""[Ee]xile (target .+?) and put an? (\S+) counter on that card\.""")
    // grn chunk 04: Etrata, "That player loses the game if they own three or more exiled cards with hit counters on them." (CR 104.3e)
    val LOSES_IF_OWNS_EXILED_WITH_COUNTERS = Regex("""That player loses the game if they own (\w+) or more exiled cards with (\S+) counters on them\.""")
    // grn chunk 04: Vraska, Regal Gorgon, "For each creature card in your graveyard, put a +1/+1 counter on each creature you control."
    val FOR_EACH_OBJECT = Regex("""For each (.+?), (.+)\.""")
    // grn chunk 04: Mnemonic Betrayal, "You may cast spells from among those cards this turn, and mana of any type can be spent to cast them."
    // rix chunk 02: Dead Man's Chest, also "… for as long as they remain exiled, …"
    val MAY_CAST_FROM_AMONG_THIS_TURN_ANY_MANA = Regex("""You may cast spells from among those cards (this turn|for as long as they remain exiled), and mana of any type can be spent to cast them\.""")
    // grn chunk 04: Mnemonic Betrayal, "At the beginning of the next end step, if any of those cards remain exiled, return them to their owners'
    // graveyards." (CR 603.7, 400.7)
    val AT_NEXT_END_STEP_RETURN_STILL_EXILED_TO_GRAVEYARDS =
        Regex("""At the beginning of the next end step, if any of those cards remain exiled, return them to their owners' graveyards\.""")
    // grn chunk 04: Guildmages' Forum, "{1}, {T}: Add one mana of any color. If that mana is spent on a multicolored creature spell, that creature
    // enters with an additional +1/+1 counter on it." (CR 106.6, 614.1c)
    val ADD_IF_SPENT_ON_ENTERS_WITH_COUNTER =
        Regex("""([^.:]+: Add [^.]+\.) If that mana is spent on an? (.+? spell), that creature enters with an additional (\S+) counter on it\.""")
    // grn chunk 04: Enhanced Surveillance, "You may look at an additional two cards each time you surveil." (CR 701.25a, 614.1a)
    val MAY_LOOK_AT_ADDITIONAL_EACH_TIME_YOU_SURVEIL = Regex("""You may look at an additional (\w+) cards each time you surveil\.""")
    // grn chunk 04: Pelt Collector, "if that creature's power is greater than this creature's" (the other creature of "enters or dies")
    val THAT_CREATURES_NUMBER_THAN_SELFS = Regex("""that creature's (power|toughness) is (greater|less) than (.+?)'s(?: \1)?""")
    // grn chunk 04: Ral's Staticaster, "this creature gets +1/+0 for each card in your hand until end of turn." (the current template of "gets
    // +1/+0 until end of turn for each …")
    val GETS_FOR_EACH_UNTIL_EOT = Regex("""(.+?) gets ([+-]\d+/[+-]\d+) for each (.+?) until end of turn\.""")
    // grn chunk 04: Attendant of Vraska, "you gain life equal to this creature's power." (this object's number)
    val GAIN_LIFE_EQUAL_TO_SELFS = Regex("""[Yy]ou gain life equal to (.+?'s (?:power|toughness))\.""")
    // grn chunk 04: Chance for Glory, "Creatures you control gain indestructible." (no duration, CR 611.2a)
    val GROUP_GAINS_WITHOUT_DURATION = Regex("""([A-Z][^.]*?) gain ([a-z][a-z ,]*)\.""")
    // grn chunk 04: Kraul Harpooner, "This creature gets +X/+0 until end of turn, then you may have this creature fight that creature." (after
    // "choose up to one target creature …")
    val THEN_MAY_HAVE_FIGHT_THAT_CREATURE = Regex("""(.+?), then you may have (.+?) fight that creature\.""")
    // grn chunk 04: Underrealm Lich, "look at the top three cards of your library, then put one into your hand and the rest into your graveyard."
    val LOOK_AT_TOP_PUT_IN_HAND_REST_GRAVEYARD = Regex("""[Ll]ook at the top (\w+) cards of your library, then put (\w+) into your hand and the rest into your graveyard\.""")
    // grn chunk 04: Charnel Troll, "exile a creature card from your graveyard. If you do, put a +1/+1 counter on this creature. Otherwise, sacrifice it."
    val EXILE_FROM_GRAVEYARD_IF_YOU_DO_OTHERWISE = Regex("""([Ee]xile an? [^.]+? from your graveyard)\. If you do, ([^.]+)\. Otherwise, ([^.]+)\.""")
    // grn fixes: Beamsplitter Mage, "if you control one or more other creatures that spell could target" (a cast trigger's intervening if)
    val YOU_CONTROL_N_THAT_SPELL_COULD_TARGET = Regex("""you control (\w+) or more (.+?) that spell could target""")
    // grn fixes: Beamsplitter Mage, "choose one of those creatures." (of the objects the intervening if counts)
    val CHOOSE_ONE_OF_THOSE = Regex("""[Cc]hoose one of those (\w+)\.""")
    // grn fixes: Beamsplitter Mage, "The copy targets the chosen creature." (after "Copy that spell.")
    val COPY_TARGETS_THE_CHOSEN = Regex("""The copy targets the chosen (\w+)\.""")
}
