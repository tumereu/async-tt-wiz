package arcanum.parser

/** Dark Ascension (dka): regular expressions of the wordings read in [Sentences] and [Conditions]. */
internal object Dka {
    // dka chunk 01: "Target player mills X cards. If this spell was cast from a graveyard, that player mills twice that many cards instead."
    val THAT_PLAYER_MILLS_TWICE_THAT_MANY = Regex("""(?:that player|they) mills? twice that many cards""")
    // dka chunk 02: a cast trigger's "each other player may copy that spell and may choose new targets for the copy they control."
    val EACH_MAY_COPY_THAT_SPELL = Regex("""([Ee]ach .+?) may copy that spell and may choose new targets for the copy they control\.""")
    // dka chunk 02: "deals damage to that player equal to the number of Curses attached to them"
    val NUMBER_ATTACHED_TO_THEM = Regex("""the number of (\w+)s attached to them""")
    // dka chunk 02: after "you may look at the top five cards of your library. If you do,"
    val MAY_PUT_FROM_AMONG_REST_BOTTOM = Regex("""You may put an? ([^.,]+?) from among them onto the battlefield, then you put the rest of those cards on the bottom of your library in any order\.""")
    // dka chunk 03: after "you may destroy target artifact": "If that artifact is put into a graveyard this way, this creature deals 3 damage to ..."
    val IF_THAT_IS_PUT_INTO_GRAVEYARD_THIS_WAY = Regex("""If that (\w+) (is put into a graveyard|dies) this way, (.+)""")
    // dka chunk 05b: "you and each permanent you control gain protection from the color of your choice until end of turn."
    val YOU_AND_GAIN_PROTECTION_OF_CHOICE = Regex("""You and (?:each )?([^.,]+? you control) gain protection from the color of your choice until end of turn\.""")
    // dka chunk 06: "Spend this mana only to cast spells with flashback from a graveyard."
    val CAST_SPELLS_FROM_A_GRAVEYARD = Regex("""cast (?:an? )?((?:[a-z ]+ )?spells?(?: with [a-z ]+)?) from a graveyard""")
    // dka chunk 06: after "Counter target spell."
    val MAY_CAST_SHARING_TYPE_FREE = Regex("""You may cast an? (.+?) that shares a card type with it from your hand without paying its mana cost\.""")
    // dka chunk 06: "Target creature an opponent controls deals damage equal to its power to each other creature that player controls, then ..."
    val TARGET_DEALS_TO_EACH_OTHER_THEN_THEY_TO_IT = Regex("""(Target .+? deals damage equal to its power to each other [^,.]+), then each of those creatures deals damage equal to its power to that creature\.""")
    // dka chunk 06: after "You may cast target creature card in a graveyard this turn."
    val WHEN_YOU_CAST_IT_THIS_TURN = Regex("""When you cast (?:it|that card) this turn, (.+)""")
    val GAINS_ACTIVATED_ABILITIES_OF_THAT = Regex("""(.+?) gains all activated abilities of (?:that card|it) until end of turn\.""")
    // dka chunk 06: after "Destroy up to three target creatures and/or other planeswalkers."
    val RETURN_EACH_PUT_INTO_A_GRAVEYARD_THIS_WAY = Regex("""[Rr]eturn each (.*?card) put into a graveyard this way to the battlefield under your control\.""")

    // sweep: what is said of each object an instruction did that to ("Return each card put into a graveyard this way …", "the number of cards milled this way")
    val EACH_DONE_THIS_WAY = Regex("""\b(?:[Ee]ach|[Ee]very|[Aa]ll|number of) [^.]*?\b(exiled|destroyed|milled|sacrificed|discarded|put into (?:a|your|their) graveyards?) this way\b""")
}
