package arcanum.parser

/** Regular expressions of Core Set 2019 (m19) wordings read in [Sentences]. */
internal object M19 {
    // m19 chunk 01: Sigiled Sword of Valeron: "create a 2/2 white Knight creature token with vigilance that's attacking" (untapped, CR 508.4)
    val THATS_ATTACKING = Regex(""" that(?:'s| are) attacking$""")
    // m19 chunk 01: Chromium, the Mutable: "becomes a Human with base power and toughness 1/1, loses all abilities, and gains hexproof"
    const val LOSES_ALL_ABILITIES_AND_GAINS = ", loses all abilities, and gains "
    // m19 chunk 01: Liliana, Untouched by Death: "You may cast Zombie spells from your graveyard this turn." (any number of them, CR 611.2c)
    val MAY_CAST_SPELLS_FROM_YOUR_GRAVEYARD_THIS_TURN = Regex("""You may cast (?:(.+?) )?spells from your graveyard this turn\.""")
    // m19 chunk 01: Detection Tower: "Until end of turn, your opponents and creatures your opponents control with hexproof can be the targets of
    // spells and abilities you control as though they didn't have hexproof."
    val UNTIL_EOT_OPPONENTS_AND_TARGETABLE_DESPITE_HEXPROOF = Regex(
        """Until end of turn, your opponents and (.+?) with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof\.""")
    // m19 chunk 01: Tezzeret, Cruel Machinist: "They're 5/5 artifact creatures." after putting cards onto the battlefield face down (CR 708.2)
    val THEYRE_PT_CREATURES = Regex("""They're (\d+)/(\d+) ((?:artifact |enchantment )*)creatures\.""")
}
