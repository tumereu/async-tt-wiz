package arcanum.parser

/** BFZ (Battle for Zendikar) wordings, read by the bfz rules in [Sentences]. */
internal object Bfz {
    // bfz chunk 01: Cryptic Cruiser, "Put a card an opponent owns from exile into that player's graveyard"; Ulamog's Nullifier, "put two cards your
    // opponents own from exile into their owners' graveyards" (each may be another opponent's)
    val PUT_OPPONENTS_FROM_EXILE_COST = Regex("""Put (?:(an? .+?) an opponent owns from exile into that player's graveyard|(\w+ .+?) your opponents own from exile into their owners' graveyards)""")
    // bfz chunk 01: Serpentine Spike, "deals 2 damage to target creature, 3 damage to another target creature, and 4 damage to a third target creature";
    // also "1 damage to any target, 2 damage to another target, and 3 damage to a third target"
    val DEALS_TO_THREE_TARGETS = Regex("""(.+?) deals (\d+) damage to (any target|target .+?), (\d+) damage to another target( .+?)?, and (\d+) damage to a third target( .+?)?\.""")
    // bfz chunk 01: Transgress the Mind, "You choose a card from it with mana value 3 or greater and exile that card."
    val YOU_CHOOSE_FROM_IT_AND_EXILE = Regex("""(You choose an? .+? from it with .+?) and exile (?:that card|it)\.""")
    // bfz chunk 01: Unnatural Aggression, "If the creature an opponent controls would die this turn, exile it instead."
    val IF_THE_TARGET_WOULD_DIE_THIS_TURN = Regex("""If the (.+?) would die this turn, exile it instead\.""")
    // bfz chunk 02: Akoum Hellkite and its cycle, "that land is a Mountain" in a landfall trigger
    // bfz sweep: "that land was a Swamp", "that land was nonbasic" (as it last existed, CR 608.2h)
    val THAT_LAND_IS = Regex("""that land (is|isn't|was|wasn't) (?:an? )?(.+)""")
    // bfz sweep: "Whenever a creature you control enters, if that creature is a Goblin, …"
    val THAT_ENTERED_IS = Regex("""that (land|creature) (is|isn't) (?:an? )?(.+)""")
    // bfz chunk 02: Emeria Shepherd, "you may return that nonland permanent card to the battlefield instead" after "return target nonland permanent
    // card from your graveyard to your hand"
    val RETURN_THAT_CARD_TO_BATTLEFIELD = Regex("""Return that (?:(.+) )?card to the battlefield( tapped)?\.""")
    // bfz chunk 02: "If that land is a Plains, you may return that nonland permanent card to the battlefield instead."
    val IF_YOU_MAY_INSTEAD = Regex("""If ([^.]+?), you may ([^.]+) instead\.""")
    // bfz chunk 04: Munda, Ambush Leader, "you may look at the top four cards of your library. If you do, …"
    val LOOK_AT_THE_TOP = Regex("""Look at the top (?:card|\w+ cards) of your library""")
    // bfz chunk 04: "Reveal any number of Ally cards from among them, then put those cards on top of your library in any order and the rest on the
    // bottom in any order."
    // bfz chunk 06: Fertile Thicket, "Reveal up to one basic land card from among them, then put that card on top of your library and the rest …"
    val REVEAL_ANY_NUMBER_ON_TOP_REST_BOTTOM = Regex("""Reveal (?:any number of|up to (\w+)) (.+?) cards? from among them, then put (?:those cards|that card) on top of your library(?: in any order)? and the rest on the bottom(?: of your library)? in (any|a random) order\.""")
    // bfz chunk 06: Void Winnower, "Your opponents can't block with creatures with even mana values."
    val PLAYERS_CANT_BLOCK_WITH = Regex("""(You|Players|Your opponents|Each opponent) can't (block|attack|attack or block) with (.+)\.""")
    // bfz chunk 06: Bane of Bala Ged, "defending player exiles two permanents they control."
    val PLAYER_EXILES_THEY_CONTROL = Regex("""(Defending player|That player) exiles (an?|\w+) (.+?) they control(?: of their choice)?\.""")
    // bfz chunk 06: Oblivion Sower, "you may put any number of land cards that player owns from exile onto the battlefield under your control."
    val PUT_ANY_NUMBER_PLAYER_OWNS_FROM_EXILE = Regex("""You may put any number of (.+? cards) that player owns from exile onto the battlefield( tapped)? under your control\.""")
}
