package arcanum.parser

/** Regular expressions of Throne of Eldraine (eld) wordings read in [Sentences]. */
internal object Eld {
    // eld chunk 04a: Wicked Guardian: "deal 2 damage to another creature you control" (one object, chosen as it resolves; not a target, not each)
    val A_NOUN = Regex("""(a|an|another) (?!target\b|player\b|opponent\b|other target\b)(.+)""")
    // eld chunk 04a: Sundering Stroke: "If at least seven red mana was spent to cast this spell, instead …" (settled as it was cast, CR 601.2h)
    val MANA_SPENT_INSTEAD = Regex("""If (at least \w+ (?:\w+ )?mana (?:of the same color )?was spent to cast this spell), instead (.+)\.""")
    // eld chunk 04a: Doom Foretold: "they discard a card, they lose 2 life, …, then you sacrifice this enchantment" (instructions in order)
    val INSTRUCTION_LIST = Regex(""",? then |,? and |, """)
    // eld chunk 04b: Command Tower, Arcane Signet: "Add one mana of any color in your commander's color identity." (CR 903.4f)
    val ADD_MANA_COMMANDER_IDENTITY = Regex("""[Aa]dd (\w+) mana of any color in your commander's color identity\.""")
    // eld chunk 04b: Irencrag Feat: "You can cast only one more spell this turn." (counted from as it resolves, CR 608.2h)
    val CAN_CAST_ONLY_N_MORE = Regex("""You can cast only (\w+) more spells? this turn\.""")
    // eld chunk 04b: Fires of Invention: "You can cast spells only during your turn and you can cast no more than two spells each turn." (CR 101.2)
    val CAST_LIMITS = Regex("""You can cast (spells only during your turn|no more than \w+ spells? each turn)(?: and you can cast (no more than \w+ spells? each turn))?\.""")
    val NO_MORE_THAN_EACH_TURN = Regex("""no more than (\w+) spells? each turn""")
    // eld chunk 04b: Fires of Invention: "You may cast spells with mana value less than or equal to … without paying their mana costs." (from
    // any zone its controller may cast them from: an alternative cost, CR 118.9)
    val MAY_CAST_WITHOUT_PAYING_THEIR = Regex("""You may cast (spells(?: with .+?)?) without paying their mana costs\.""")
    // eld chunk 04c: Specter's Shriek: "If you do, that player exiles that card." (the card chosen from the revealed hand)
    val THAT_PLAYER_EXILES_THAT_CARD = Regex("""That player exiles (?:that card|it)\.""")
    // eld chunk 04c: Memory Theft: "You may put a card that has an Adventure that player owns from exile into that player's graveyard."
    val MAY_PUT_THAT_PLAYER_OWNS_FROM_EXILE_INTO_GRAVEYARD = Regex("""You may put an? (.+?) that player owns from exile into that player's graveyard\.""")
    // eld chunk 04c: Opportunistic Dragon: "choose target Human or artifact an opponent controls. For as long as this creature remains on the
    // battlefield, gain control of that permanent, it loses all abilities, and it can't attack or block."
    val CHOOSE_TARGET_FOR_AS_LONG_AS_REMAINS = Regex("""Choose target (.+?)\. For as long as (.+?) remains on the battlefield, (.+)\.""")
    // eld chunk 04c: Outlaws' Merriment: "At the beginning of your upkeep, choose one at random. Create a red and white creature token with those
    // characteristics." and its "• 3/1 Human Warrior with trample and haste." lines
    val CHOOSE_AT_RANDOM_CREATE_WITH_THOSE_CHARACTERISTICS = Regex("""(.+?), choose one at random\. Create an? ((?:white|blue|black|red|green|colorless)(?:(?:,| and|, and) (?:white|blue|black|red|green))*) creature token with those characteristics\.""")
    val CHARACTERISTICS_MODE = Regex("""(\d+/\d+) ([A-Z]\w*(?: [A-Z]\w*)*)( with .+)?""")
    // eld chunk 05a: Robber of the Rich: "Whenever this creature attacks, if defending player has more cards in hand than you, exile the top card of
    // their library. During any turn you attacked with a Rogue, you may cast that card and you may spend mana as though it were mana of any color to
    // cast that spell."
    val EXILE_TOP_OF_DEFENDING_LIBRARY = Regex("""[Ee]xile the top card of (?:their|defending player's) library\.""")
    val DURING_TURN_ATTACKED_WITH_MAY_CAST_SPEND = Regex("""During any turn you attacked with an? (.+?), you may cast that card and you may spend mana as though it were mana of any color to cast that spell\.""")
    // eld chunk 05a: Blow Your House Down: "Up to three target creatures can't block this turn. Destroy any of them that are Walls."
    val DESTROY_ANY_OF_THEM_THAT_ARE = Regex("""Destroy any of them that are (.+)\.""")
    val THAT_PERMANENT = Regex("""\bthat (?:permanent|creature|artifact)\b""")
    // eld chunk 05b: Wishful Merfolk: "becomes a Human" as one of several timed predicates ("loses defender and becomes a Human until end of turn")
    val BECOMES_SUBTYPE = Regex("""becomes an? ([A-Z]\w+)""")
    // eld chunk 05b: Witch's Vengeance: "Creatures of the creature type of your choice get -3/-3 until end of turn." (chosen as it resolves)
    val OF_THE_CREATURE_TYPE_OF_YOUR_CHOICE = Regex("""(.+?) of the creature type of your choice (.+)""")
    // eld chunk 05b: Yorvo: "Then if that creature's power is greater than Yorvo's power, …" (the creature that entered, compared as it resolves)
    val THAT_CREATURES_NUMBER_THAN = Regex("""that creature's (power|toughness) is (greater|less) than (.+?)'s \1""")
    // eld chunk 05b: Yorvo: "put another +1/+1 counter on Yorvo" (one more counter)
    val PUT_ANOTHER_COUNTER = Regex("""[Pp]ut another (\S+ counter on .+)""")
    val NAMES_IT = Regex("""\b(?:it|its|that)\b""")
    // eld chunk 06b: Happily Ever After: "if there are five colors among …, there are six or more card types among …, and your life total is …, you
    // win the game" (an intervening if of several conditions, CR 603.4)
    val INTERVENING_IF_LIST = Regex("""if ((?:[^,]+, )+and [^,]+), (?!non)(.+)""")
    val LIST_COMMA = Regex(""", and |, """)
}
