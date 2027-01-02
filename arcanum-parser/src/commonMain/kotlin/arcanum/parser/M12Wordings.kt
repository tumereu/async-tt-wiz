package arcanum.parser

/** Magic 2012 (m12): regular expressions of the wordings read in [Sentences]. */
internal object M12 {
    // m12 chunk 03b: Fireball
    val DIVIDED_EVENLY = Regex("""(.+?) deals (X|\d+) damage divided evenly, rounded down, among any number of targets\.""")

    // m12 chunk 03b: Monomania
    val TARGET_CHOOSES_CARD_DISCARDS_THE_REST = Regex("""Target (player|opponent) chooses a card in their hand and discards the rest\.""")

    // m12 chunk 03b: Scrambleverse
    val EACH_TO_A_RANDOM_PLAYER_UNTAPPED = Regex("""For each (.+?), choose a player at random\. Then each player gains control of each permanent for which they were chosen\. Untap those permanents\.""")

    // m12 chunk 03b: Skinshifter: "{G}: Choose one. Activate only once each turn." before its modes
    val CHOOSE_ACTIVATE_ONCE_EACH_TURN = Regex("""Choose (one|two|three)\. Activate only once each turn\.""")

    // m12 chunk 04b: Autumn's Veil
    val CANT_BE_COUNTERED_BY_THIS_TURN = Regex("""(.+? you control) can't be countered by (.+? spells) this turn(?:, and (.+))?\.""")

    // m12 chunk 04b: Consume Spirit: a spell's own line; an ability's is Mh2.SPEND_ONLY_COLOR_MANA_ON_X
    val SPEND_ONLY_COLOR_MANA_ON_X = Regex("""Spend only (\w+)(?: and/or (\w+))? mana on X\.""")

    // m12 chunk 04b: Arbalest Elite
    val SELF_DOESNT_UNTAP_DURING_YOUR_NEXT = Regex("""(.+?) doesn't untap during your next untap step\.""")

    // m12 chunk 04b: Vengeful Pharaoh
    val DAMAGE_IS_DEALT_TO_YOU_OR = Regex("""(combat )?damage is dealt to you or an? (.+ you control)""")
}
