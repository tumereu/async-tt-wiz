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
}
