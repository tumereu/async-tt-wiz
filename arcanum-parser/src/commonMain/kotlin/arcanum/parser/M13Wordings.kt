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

    // m13 chunk 03b: Void Stalker: "Put this creature and target creature on top of their owners' libraries, then those players shuffle their libraries."
    val PUT_SELF_AND_TARGET_ON_LIBRARIES_SHUFFLED =
        Regex("""Put (.+?) and target (.+?) on top of their owners' libraries, then those players shuffle(?: their libraries)?\.""")
    // m13 chunk 03b: Gem of Becoming: "Search your library for an Island card, a Swamp card, and a Mountain card. Reveal those cards, put them into your hand, …"
    val SEARCH_FOR_EACH_REVEAL_INTO_HAND = Regex("""[Ss]earch your library for (an? [^,.]+? card(?:, an? [^,.]+? card)+, and an? [^,.]+? card)\. """ +
        """Reveal those cards, put them into your hand, then shuffle\.""")
    val COMMA_AND_LIST = Regex(""", (?:and )?""")
    // m13 chunk 03b: Mwonvuli Beast Tracker: "search your library for a creature card with … and reveal it. Shuffle and put that card on top."
    val SEARCH_AND_REVEAL_SHUFFLE_TO_TOP = Regex("""[Ss]earch your library for (an? [^.]+?) and reveal it\. Shuffle and put (?:that card|it) on top\.""")

    // m13 sweep: "[A], then [B] if [condition]."
    val THEN_ONE_IF = Regex("""((?:(?! if )[^"])+?), then ([^",]+ if (?!able\b|possible\b)[^",]+\.)""")

    // m13 fixes: what, beside "it", names the object a trigger is about: "its", "that creature" (not "that many", "that player")
    val NAMES_TRIGGER_OBJECT = Regex("""\b(?:[Ii]ts\b|[Tt]hat (?!(?:many|much|player|opponent)\b))""")
    // m13 fixes: "If it was a Goblin, …" asks about an object as it was, the one a trigger saw
    val ASKS_WHAT_IT_WAS = Regex("""\b[Ii]t (?:was|wasn't|had|didn't)\b""")
    val QUOTED = Regex(""""[^"]*"""")
}
