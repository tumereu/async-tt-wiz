package arcanum.parser

/** Shadows over Innistrad (soi) chunk 07: regular expressions of the wordings read in [Sentences]. */
internal object Soi07 {
    // Not Forgotten: "Put target card from a graveyard on your choice of the top or bottom of its owner's library."
    val PUT_TARGET_ON_YOUR_CHOICE_OF_TOP_OR_BOTTOM = Regex("""Put target (.+?) on your choice of the top or bottom of its owner's library\.""")
    // Engulf the Shore: "Return to their owners' hands all creatures with toughness less than or equal to the number of Islands you control."
    val RETURN_TO_OWNERS_HANDS_ALL = Regex("""Return to their owners' hands all (.+)\.""")
    // Sin Prodder: "Any opponent may have you put that card into your graveyard."
    val ANY_OPPONENT_MAY_HAVE_YOU = Regex("""[Aa]ny opponent may have you (.+)\.""")
    /** The outcome of the choice above, and the opponent who made it. */
    const val HAD_YOU = "had you"
    const val PAYER = "payer"
    val IF_A_PLAYER_DOES = Regex("""If a player does, (.+)\.""")
    // Creeping Dread: "Each opponent who discarded a card that shares a card type with the card you discarded loses 3 life." after "each player discards a
    // card."
    val EACH_OPPONENT_SHARING_TYPE_WITH_YOUR_DISCARD_LOSES =
        Regex("""Each opponent who discarded a card that shares a card type with the card you discarded loses (\d+) life\.""")
}
