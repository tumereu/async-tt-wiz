package arcanum.parser

/** Regular expressions of Kaldheim (khm) wordings read in [Sentences]. */
internal object Khm {
    // khm chunk 01: "Foretelling cards from your hand costs {1} less and can be done on any player's turn." (CR 702.143a, 601.2f)
    val FORETELLING_COSTS_LESS = Regex("""Foretelling cards from your hand costs (\{\d+\}) less( and can be done on any player's turn)?\.""")
    // khm chunk 01: "At the beginning of your upkeep, … This ability triggers only if Quakebringer is on the battlefield or if Quakebringer is in
    // your graveyard and you control a Giant." (CR 113.6, 603.2)
    val TRIGGERS_ONLY_IF_HERE_OR_IN_GRAVEYARD = Regex("""(.+?\.) This ability triggers only if (.+?) is on the battlefield or if (.+?) is in your graveyard and (.+)\.""")
    // khm chunk 01: "you may exile any number of non-Angel creatures you control until this creature leaves the battlefield." (CR 610.3)
    val MAY_EXILE_ANY_NUMBER_UNTIL_LEAVES = Regex("""(?:[Yy]ou may e|E)xile any number of (.+?) until (.+?) leaves the battlefield\.""")
    // khm chunk 01: "If fewer than two cards were discarded this way, you draw cards equal to the difference."
    val FEWER_DISCARDED_DRAW_DIFFERENCE = Regex("""If fewer than (\w+) cards were discarded this way, you draw cards equal to the difference\.""")
    // khm chunk 01: "Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of
    // the chosen creature." (CR 614.1c, 616.1, 707.2)
    val CHOOSE_TARGET_NEXT_ENTER_AS_COPIES = Regex("""Choose target (.+?)\. The next time one or more (.+?) enter this turn, they enter as copies of the chosen (\w+)\.""")
}
