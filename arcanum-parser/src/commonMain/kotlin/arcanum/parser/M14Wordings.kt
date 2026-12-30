package arcanum.parser

/** Magic 2014 (m14): regular expressions of the wordings read in [Sentences]. */
internal object M14 {
    // m14 chunk 02: Fiendslayer Paladin: "This creature can't be the target of black or red spells your opponents control."
    val CANT_BE_TARGET_OF_SPELLS = Regex("""(.+?) can't be the target of (.+? spells(?: your opponents control)?)\.""")

    // m14 chunk 02: Ajani's Chosen: "If that enchantment is an Aura, you may attach it to the token."
    val IF_THAT_IS_MAY_ATTACH_TO_THE_TOKEN = Regex("""If that \w+ is an? (\w+), you may attach it to the token\.""")

    // m14 chunk 02: Elite Arcanist: "{X}, {T}: … X is the mana value of the exiled card."
    val X_IS_AT_THE_END = Regex(""" X is ([^.]+)\.$""")
}
