package arcanum.parser

/** Magic 2015 (m15): regular expressions of the wordings read in [Sentences]. */
internal object M15 {
    // m15 chunk 02: Spectra Ward: "Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras."
    val EFFECT_DOESNT_REMOVE_AURAS = Regex("""(.+\.) This effect doesn't remove Auras\.""")

    // m15 chunk 03: Avarice Amulet: "target opponent gains control of this Equipment."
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
}
