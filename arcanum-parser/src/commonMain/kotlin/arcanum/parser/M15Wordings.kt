package arcanum.parser

/** Magic 2015 (m15): regular expressions of the wordings read in [Sentences]. */
internal object M15 {
    // m15 chunk 02: Spectra Ward: "Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras."
    val EFFECT_DOESNT_REMOVE_AURAS = Regex("""(.+\.) This effect doesn't remove Auras\.""")

    // m15 chunk 03: Avarice Amulet: "target opponent gains control of this Equipment."; Humble Defector (frf): "Target opponent gains control of this creature."
    val TARGET_PLAYER_GAINS_CONTROL_OF_THIS = Regex("""([Tt]arget (?:opponent|player)) gains control of (.+)\.""")

    // m15 chunk 03: Haunted Plate Mail: "Until end of turn, this permanent becomes a 4/4 Spirit artifact creature that's no longer an Equipment."
    val BECOMES_NO_LONGER_A = Regex("""(.+ becomes? .+) that's no longer an? (\w+)\.""")

    // m15 chunk 03: Indulgent Tormentor: "draw a card unless target opponent sacrifices a creature of their choice or pays 3 life."
    val UNLESS_TARGET_PLAYER = Regex("""(.+?) unless target (opponent|player) (.+)\.""")

    // m15 chunk 03: Glacial Crasher: "there is a Mountain on the battlefield"
    val THERE_IS_ON_THE_BATTLEFIELD = Regex("""there is an? (.+) on the battlefield""")

    // m15 chunk 03: Might Makes Right: "you control each creature on the battlefield with the greatest power"
    val CONTROL_EACH_WITH_THE_GREATEST = Regex("""you control each (\w+) on the battlefield with the greatest (power|toughness|mana value)""")

    // m15 chunk 03: Chandra, Pyromaster: "Choose an instant or sorcery card exiled this way and copy it three times."
    val CHOOSE_EXILED_CARD_AND_COPY = Regex("""Choose an? (.+? card) exiled this way and copy it(?: (\w+) times)?\.""")

    // m15 chunk 03: Master of Predicaments: "choose a card in your hand. That player guesses whether the card's mana value is greater than 4. If the
    // player guessed wrong, you may cast the card without paying its mana cost."
    val CHOOSE_CARD_GUESS_MANA_VALUE = Regex("""[Cc]hoose an? ((?:.+ )?card) in your hand\. That player guesses whether the card's mana value is """ +
        """(greater|less) than (\d+)\. If the player guessed wrong, you may cast the card without paying its mana cost\.""")

    // m15 chunk 04: Kurkesh, Onakke Ancient: "Whenever you activate an ability of an artifact, if it isn't a mana ability, ..."
    val IF_NOT_A_MANA_ABILITY = Regex("""if it isn't a mana ability, (.+)""")

    // m15 chunk 04: In Garruk's Wake: "Destroy all creatures you don't control and all planeswalkers you don't control."
    val DESTROY_ALL_AND_ALL = Regex("""Destroy all (.+?) and all (.+)\.""")

    // m15 chunk 04: The Chain Veil: "if you didn't activate a loyalty ability of a planeswalker this turn"
    val DIDNT_ACTIVATE_LOYALTY_ABILITY = Regex("""you didn't activate a loyalty ability(?: of an? (.+))? this turn""")

    // m15 chunk 04: The Chain Veil
    val ACTIVATE_LOYALTY_ONCE_MORE = Regex("""For each (.+), you may activate one of its loyalty abilities once this turn as though none of its loyalty """ +
        """abilities have been activated this turn\.""")

    // m15 chunk 04: Aetherspouts: "For each attacking creature, its owner puts it on their choice of the top or bottom of their library."
    val EACH_OWNER_PUTS_TOP_OR_BOTTOM = Regex("""For each (.+), its owner puts it on their choice of the top or bottom of their library\.""")

    // m15 chunk 04: Staff of the Death Magus: "you cast a black spell or a Swamp you control enters"
    val CAST_OR_ENTERS = Regex("""(you cast an? \S+ spell) or (an? .+ you control enters)""")

    // m15 chunk 04: Phytotitan: "return it to the battlefield tapped under its owner's control at the beginning of their next upkeep."
    val RETURN_AT_OWNERS_NEXT_UPKEEP = Regex("""[Rr]eturn (it|that card) to the battlefield( tapped)? under its owner's control at the beginning of their next upkeep\.""")

    // m15 chunk 04: Nissa, Worldwaker: "Those lands become 4/4 Elemental creatures with trample." after a search that put them onto the battlefield
    val THOSE_LANDS_BECOME = Regex("""Those lands become (\d+)/(\d+) ((?:[A-Z]\w+ )*)creatures(?: with ([a-z ,]+?))?\.""")
}
