package arcanum.parser

/** EMN (Eldritch Moon) wordings, read by the emn rules in [Sentences] and [IsdPhrases]. */
internal object Emn {
    // emn chunk 02: Slayer's Cleaver, "Equipped creature gets +3/+1 and must be blocked by an Eldrazi if able." (CR 509.1c)
    val MUST_BE_BLOCKED = Regex("""must be blocked(?: by (an? .+))? if able""")
    // emn chunk 02: "As long as equipped creature is attacking, it has first strike and must be blocked by a Dalek if able."
    val AS_LONG_AS_EQUIPPED_CREATURE_ATTACKS = Regex("""As long as equipped creature is attacking, it (.+)\.""")
    // emn chunk 02: Thirsting Axe, "if equipped creature didn't deal combat damage to a creature this turn" (CR 120.2a)
    val DIDNT_DEAL_DAMAGE_THIS_TURN = Regex("""(.+?) didn't deal (combat |noncombat |)damage(?: to (an? .+?))? this turn""")
    // emn chunk 02: Nephalia Academy, "If a spell or ability an opponent controls causes you to discard a card, you may reveal that card and put it on top
    // of your library instead of putting it anywhere else." (CR 614.1a, 701.9c)
    val OPPONENT_CAUSES_DISCARD_ONTO_LIBRARY = Regex("""If a spell or ability an opponent controls causes you to discard an? (.*?)card, (you may )?reveal that card and put it on (top|the bottom) of your library instead of putting it anywhere else\.""")
}
