package arcanum.parser

/** Dark Ascension (dka): regular expressions of the wordings read in [Sentences] and [Conditions]. */
internal object Dka {
    // dka chunk 01: "Target player mills X cards. If this spell was cast from a graveyard, that player mills twice that many cards instead."
    val THAT_PLAYER_MILLS_TWICE_THAT_MANY = Regex("""(?:that player|they) mills? twice that many cards""")
}
