package arcanum.parser

/** Dark Ascension (dka): regular expressions of the wordings read in [Sentences] and [Conditions]. */
internal object Dka {
    // dka chunk 01: "Target player mills X cards. If this spell was cast from a graveyard, that player mills twice that many cards instead."
    val THAT_PLAYER_MILLS_TWICE_THAT_MANY = Regex("""(?:that player|they) mills? twice that many cards""")
    // dka chunk 02: a cast trigger's "each other player may copy that spell and may choose new targets for the copy they control."
    val EACH_MAY_COPY_THAT_SPELL = Regex("""([Ee]ach .+?) may copy that spell and may choose new targets for the copy they control\.""")
    // dka chunk 02: "deals damage to that player equal to the number of Curses attached to them"
    val NUMBER_ATTACHED_TO_THEM = Regex("""the number of (\w+)s attached to them""")
}
