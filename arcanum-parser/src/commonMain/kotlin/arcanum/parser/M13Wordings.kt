package arcanum.parser

/** Magic 2013 (m13): regular expressions of the wordings read in [Sentences] and [Conditions]. */
internal object M13 {
    // m13 chunk 02a: Vampire Nocturnus, "the top card of your library is black"; Mul Daya Channelers, "the top card of your library is a creature card"
    val TOP_CARD_OF_YOUR_LIBRARY_IS = Regex("""the top card of your library is (?:an? )?(.+)""")

    // m13 chunk 02b: Wit's End: "Target player discards their hand."
    val TARGET_DISCARDS_HAND = Regex("""Target (player|opponent) discards (?:their hand|all the cards in their hand)\.""")
    // m13 chunk 02b: Touch of the Eternal: "count the number of permanents you control. Your life total becomes that number."
    val COUNT_THEN_LIFE_BECOMES_THAT_NUMBER = Regex("""Count (the number of [^.]+)\. Your life total becomes that number\.""")
    // m13 chunk 02b: Stuffy Doll: "As this creature enters, choose a player."
    val AS_ENTERS_CHOOSE_PLAYER = Regex("""As [^.]+ enters, choose (?:a player|an opponent)\.""")

    // m13 chunk 03a: Xathrid Gorgon: "It gains defender and becomes a colorless artifact in addition to its other types."
    val GAINS_AND_BECOMES_COLORLESS_TYPE_IN_ADDITION =
        Regex("""(?:It|That creature) gains ([a-z ,]+?) and becomes a colorless (artifact|enchantment) in addition to its other types\.""")
    // m13 chunk 03a: Akroma's Memorial: "have ... and protection from black and from red" (two protection abilities, CR 702.16g)
    val PROTECTION_FROM_COLOR_AND_FROM_COLOR = Regex("""protection from (white|blue|black|red|green) and from (white|blue|black|red|green)""")
}
