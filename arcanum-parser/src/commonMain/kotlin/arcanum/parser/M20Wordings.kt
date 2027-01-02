package arcanum.parser

/** Regular expressions of Core Set 2020 (m20) wordings read in [Sentences]. */
internal object M20 {
    // m20 chunk 02a: Blightbeetle: "Creatures your opponents control can't have +1/+1 counters put on them." (CR 122.1, 101.2)
    val CANT_HAVE_COUNTERS_PUT_ON_THEM = Regex("""(.+?) can't have (?:(\S+) )?counters put on them\.""")
    // m20 chunk 02a: Veil of Summer: "Spells you control can't be countered this turn." (CR 101.2, 611.2c)
    val CANT_BE_COUNTERED_THIS_TURN = Regex("""(.+?) can't be countered this turn\.""")
    // m20 chunk 02b: Diviner's Lockbox: "If that card has the chosen name" after "Choose a card name, then reveal the top card of your library."
    val HAS_THE_CHOSEN_NAME = Regex("""(?:that card|it) has the chosen name""")
    // m20 chunk 02b: Flood of Tears: "If you return four or more nontoken permanents you control this way, you may put ..." after a return to hand
    val IF_YOU_RETURN_N_OR_MORE_THIS_WAY = Regex("""If you return (\w+) or more (.+?) this way, (.+)\.""")
    // m20 chunk 02b: Kethis: 'Until end of turn, each legendary card in your graveyard gains "You may play this card from your graveyard."'
    val UNTIL_EOT_EACH_CARD_IN_GRAVEYARD_GAINS = Regex("""Until end of turn, each (.+?) card in your graveyard gains "(.+?)"\.?""")
    // m20 chunk 02b: Scheming Symmetry: "Choose two target players." / "Each of them searches their library for a card, then shuffles and puts
    // that card on top."
    val CHOOSE_N_TARGET_PLAYERS = Regex("""Choose (\w+) target players\.""")
    val EACH_OF_THEM_SEARCHES_TOP = Regex("""Each of them searches their library for (.+?), then shuffles and puts (?:it|that card) on top\.""")
    // m20 chunk 02b: Thunderkin Awakener: "choose target Elemental creature card in your graveyard with toughness less than this creature's
    // toughness." / "Return that card to the battlefield tapped and attacking."
    val CHOOSE_TARGET_WITH_NUMBER_THAN = Regex("""[Cc]hoose target (.+?) with (power|toughness|mana value) (less|greater) than (.+)\.""")
    val RETURN_THAT_CARD_TAPPED_AND_ATTACKING = Regex("""Return that card to the battlefield tapped and attacking\.""")
    // m20 chunk 02b: Mu Yanling: "gets -2/-0 and loses flying" as the predicates of "Up to one target creature ... until your next turn"
    val GETS_AND_LOSES_KEYWORD = Regex("""gets \S+ and loses [a-z]+""")
    // m20 chunk 03a: Embodiment of Agonies: "for each different mana cost among nonland cards in your graveyard"
    val DIFFERENT_MANA_COST_AMONG = Regex("""different mana cost among (.+)""")
    // m20 chunk 03a: Angelic Guardian: "they gain indestructible until end of turn." in a "one or more creatures attack" trigger
    val THEY_GAIN_UNTIL_EOT = Regex("""(?:They|Those creatures) gain (.+?) until end of turn\.""")
    // m20 chunk 03a: Scorch Spitter: "it deals 1 damage to the player or planeswalker it's attacking." in an attack trigger
    // rna chunk 06a: also "… that creature is attacking" (Cavalcade of Calamity) and in a becomes-blocked trigger (Rakdos Roustabout)
    val DEALS_TO_PLAYER_OR_PLANESWALKER_ATTACKED = Regex("""(.+?) deals (\d+) damage to the player or planeswalker (?:it's|that creature is) attacking\.""")
    // m20 chunk 03a: Ajani, Strength of the Pride: "exile Ajani and each artifact and creature your opponents control."
    val EXILE_SELF_AND_EACH = Regex("""[Ee]xile (.+?) and each (.+)\.""")
    // m20 chunk 03a: Thought Distortion: "Exile all noncreature, nonland cards from that player's hand and graveyard."
    val EXILE_ALL_FROM_THAT_PLAYERS_HAND_AND_GRAVEYARD = Regex("""Exile all (.+?) cards from that player's hand and graveyard\.""")
    // m20 chunk 03b: Loxodon Lifechanter: "you may have your life total become the total toughness of creatures you control."
    val MAY_HAVE_LIFE_TOTAL_BECOME = Regex("""[Yy]ou may have your life total become (.+)\.""")
    // m20 chunk 03b: Blood for Bones: "Return a creature card from your graveyard to the battlefield, then return another creature card from
    // your graveyard to your hand."
    val RETURN_A_THEN_ANOTHER_FROM_GRAVEYARD = Regex("""Return an? (.+?) card from your graveyard to (the battlefield|your hand), then return another (.+?) card from your graveyard to (the battlefield|your hand)\.""")
    // m20 chunk 03b: Atemsis: "you may reveal your hand."
    val MAY_REVEAL_YOUR_HAND = Regex("""[Yy]ou may reveal your hand\.""")
    // m20 chunk 03b: Atemsis: "If cards with at least six different mana values are revealed this way, that player loses the game."
    val IF_DIFFERENT_MANA_VALUES_REVEALED = Regex("""If cards with at least (\w+) different mana values are revealed this way, (.+)\.""")
    // m20 chunk 03c: Kaalia, Zenith Seeker: "You may reveal an Angel card, a Demon card, and/or a Dragon card from among them and put them into your
    // hand." after looking at the top cards
    val MAY_REVEAL_EACH_OF_FROM_AMONG = Regex("""You may reveal ((?:an? [^,]+? card, )+and/or an? [^,]+? card|an? [^,]+? card and/or an? [^,]+? card) from among them and put (?:them|those cards|the revealed cards) into your hand\.""")
    // m20 chunk 03c: Legion's End: "Then that player reveals their hand and exiles all cards with that name from their hand and graveyard."
    val THAT_PLAYER_REVEALS_EXILES_THAT_NAME = Regex("""(?:Then )?that player reveals their hand and exiles all cards with that name from their hand and graveyard\.""")
    // m20 chunk 03c: Dungeon Geists: "That creature doesn't untap during its controller's untap step for as long as you control this creature."
    // ths chunk 05: "Those creatures don't untap during their controllers' untap steps for as long as you control this creature."
    val DOESNT_UNTAP_AS_LONG_AS_YOU_CONTROL =
        Regex("""(?:(?:That creature|That permanent|It) doesn't untap during its controller's untap step|(?:Those (?:creatures|permanents)|They) don't untap during their controllers' untap steps) for as long as you control (.+)\.""")
    // m20 chunk 03c: Repeated Reverberation: "When you next cast an instant spell, cast a sorcery spell, or activate a loyalty ability this turn, copy
    // that spell or ability twice."
    val WHEN_YOU_NEXT_COPY_SPELL_OR_ABILITY = Regex("""When you next ((?:cast|activate) .+?) this turn, copy that spell or ability( twice)?\.""")
    // m20 chunk 03c: Leyline of Combustion: "you and/or at least one permanent you control becomes the target of a spell or ability an opponent controls"
    val YOU_AND_OR_AT_LEAST_ONE_BECOMES_TARGET = Regex("""you and/or at least one (.+?) becomes the target of (.+)""")
}
