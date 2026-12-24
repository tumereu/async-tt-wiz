package arcanum.parser

/** Regular expressions of Shadows over Innistrad (soi) wordings read in [Sentences] and [Values]. */
internal object Soi {
    // soi chunk 01: "Search the graveyard, hand, and library of that spell's controller for any number of cards with the same name as that spell, exile
    // those cards, then that player shuffles." (Invasive Surgery), "Search that player's graveyard, hand, and library for any number of cards with
    // the same name as the exiled card, exile …" (Pick the Brain); also "Search its controller's graveyard, … as that land and exile them.", its
    // shuffle in the next sentence. Not "all cards with the same name": those in the graveyard must be found (CR 701.23b is about hidden zones).
    val SEARCH_ZONES_FOR_SAME_NAME_EXILE = Regex("""Search (?:(its controller|its owner|that player)'s graveyard, hand, and library|the graveyard, hand, and library of (that \w+'s (?:controller|owner)))""" +
        """ for any number of cards with the same name as (the exiled card|that (?:card|spell|permanent|creature|land|artifact|enchantment|planeswalker))""" +
        """(?: and exile them|, exile (?:them|those cards))(, then that player shuffles)?\.""")
    // soi chunk 02: "the total number of cards in all players' hands" (Sage of Ancient Lore), "the number of cards in all graveyards" (Lord of Extinction)
    val CARDS_IN_EVERY_ZONE = Regex("""the (?:total )?number of cards in all (?:players' )?(libraries|hands|graveyards)""")
}
