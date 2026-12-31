package arcanum.parser

/** Magic 2013 (m13): regular expressions of the wordings read in [Sentences] and [Conditions]. */
internal object M13 {
    // m13 chunk 02a: Vampire Nocturnus, "the top card of your library is black"; Mul Daya Channelers, "the top card of your library is a creature card"
    val TOP_CARD_OF_YOUR_LIBRARY_IS = Regex("""the top card of your library is (?:an? )?(.+)""")
}
