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
}
