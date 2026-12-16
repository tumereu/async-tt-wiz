package arcanum.parser

/** Regular expressions of Throne of Eldraine (eld) wordings read in [Sentences]. */
internal object Eld {
    // eld chunk 04a: Wicked Guardian: "deal 2 damage to another creature you control" (one object, chosen as it resolves; not a target, not each)
    val A_NOUN = Regex("""(a|an|another) (?!target\b|player\b|opponent\b|other target\b)(.+)""")
    // eld chunk 04a: Sundering Stroke: "If at least seven red mana was spent to cast this spell, instead …" (settled as it was cast, CR 601.2h)
    val MANA_SPENT_INSTEAD = Regex("""If (at least \w+ (?:\w+ )?mana (?:of the same color )?was spent to cast this spell), instead (.+)\.""")
    // eld chunk 04a: Doom Foretold: "they discard a card, they lose 2 life, …, then you sacrifice this enchantment" (instructions in order)
    val INSTRUCTION_LIST = Regex(""",? then |,? and |, """)
}
