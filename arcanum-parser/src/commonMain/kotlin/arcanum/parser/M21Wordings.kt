package arcanum.parser

/** Regular expressions of Core Set 2021 (m21) wordings read in [Sentences]. */
internal object M21 {
    // m21 chunk 02: Chandra, Flame's Catalyst: "Until end of turn, you may cast spells from your hand without paying their mana costs." (read as
    // "… until end of turn.")
    val MAY_CAST_FROM_HAND_FREE_UNTIL_EOT = Regex("""You may cast spells from your hand without paying their mana costs until end of turn\.""")
    // m21 chunk 02: Kitesail Freebooter: "Exile that card until this creature leaves the battlefield." (after "You choose … from it.")
    val EXILE_THAT_CARD_UNTIL_LEAVES = Regex("""Exile that card until (.+) leaves the battlefield\.""")
    // m21 chunk 02: Chandra, Heart of Fire: "Search your graveyard and library for any number of red instant and/or sorcery cards, exile them, then
    // shuffle."
    val SEARCH_GRAVEYARD_AND_LIBRARY_ANY_EXILE = Regex("""Search your graveyard and library for any number of (.+?), exile them, then shuffle\.""")
    // m21 chunk 02: Containment Priest: "If a nontoken creature would enter and it wasn't cast, exile it instead."
    val WOULD_ENTER_NOT_CAST_EXILE_INSTEAD = Regex("""If an? (.+?) would enter and it wasn't cast, exile it instead\.""")
    // m21 chunk 02: Conspicuous Snoop: "As long as the top card of your library is a Goblin card, this creature has all activated abilities of that card."
    val TOP_CARD_IS_HAS_ITS_ACTIVATED_ABILITIES = Regex("""As long as the top card of your library is an? (.+?), (.+) has all activated abilities of that card\.""")
    // m21 chunk 02: Teferi, Master of Time: "You may activate loyalty abilities of Teferi on any player's turn any time you could cast an instant."
    val MAY_ACTIVATE_OWN_LOYALTY_AT_INSTANT_SPEED = Regex("""You may activate loyalty abilities of (.+) on any player's turn any time you could cast an instant\.""")
    // m21 chunk 03a: Gadrak: "for each nontoken creature that died this turn" (also "… that died under your control this turn")
    val THAT_DIED_THIS_TURN = Regex("""(.+?) that died( under your control)? this turn""")
    // m21 chunk 03a: Ugin, the Spirit Dragon: "Exile each permanent with mana value X or less that's one or more colors."
    val EXILE_EACH = Regex("""Exile each (.+)\.""")
    // m21 chunk 03a: Peer into the Abyss
    val DRAWS_HALF_LIBRARY_LOSES_HALF_LIFE = Regex("""Target (player|opponent) draws cards equal to half the number of cards in their library and loses half their life\. Round (up|down) each time\.""")
    // m21 chunk 03b: Liliana, Death Mage: "for each creature card in their graveyard" (the player the sentence names)
    val IN_THEIR_ZONE = Regex("""(.+?) in their (graveyard|hand)""")
    // m21 chunk 03b: Teferi, Timeless Voyager: "Each creature target opponent controls phases out."
    val EACH_TARGET_PLAYER_CONTROLS_PHASES_OUT = Regex("""Each (.+?) target (player|opponent) controls phases out\.""")
    // m21 chunk 03b: Teferi, Timeless Voyager: "Until the end of your next turn, they can't phase in."
    val THEY_CANT_PHASE_IN_UNTIL = Regex("""(?:Until (.+?), they can't phase in|They can't phase in until (.+?))\.""")
    // m21 chunk 04a: Basri's Aegis: "You may search your library and/or graveyard for a card named Basri, Devoted Paladin, reveal it, and put it into
    // your hand." (the shuffle in the next sentence)
    val SEARCH_LIBRARY_AND_OR_GRAVEYARD_REVEAL_HAND = Regex("""Search your library and/or graveyard for an? (.+?), reveal it, and put it into your hand\.""")
    // m21 chunk 04a: Alpine Houndmaster: "search your library for a card named Alpine Watchdog and/or a card named Igneous Cur, reveal them, put them
    // into your hand, then shuffle."
    val SEARCH_NAMED_AND_OR_NAMED_REVEAL_HAND = Regex("""Search your library for (a card named .+? and/or a card named .+?), reveal them, put them into your hand, then shuffle\.""")
    // m21 chunk 04a: Transmogrify: "That player puts that card onto the battlefield, then shuffles the rest into their library." (after revealing until); dtk chunk 06: also "The player puts …"
    // m21 chunk 04b: Chrome Replicator: "you control two or more nonland, nontoken permanents with the same name as one another"; aer chunk 01:
    // Mechanized Production: "you control eight or more artifacts with the same name as one another"
    val CONTROL_WITH_SAME_NAME = Regex("""you control (\w+) or more (.+?) with the same name as one another""")
    val PUTS_THAT_CARD_ONTO_BATTLEFIELD_SHUFFLES_REST = Regex("""(?:That|The) player puts that card onto the battlefield, then shuffles the rest into their library\.""")
}
