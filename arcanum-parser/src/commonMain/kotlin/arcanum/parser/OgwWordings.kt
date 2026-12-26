package arcanum.parser

/** OGW (Oath of the Gatewatch) wordings, read by the ogw rules in [Sentences]. */
internal object Ogw {
    // ogw chunk 01: Dread Defiler, "Exile a creature card from your graveyard: Target opponent loses life equal to the exiled card's power."
    val THE_EXILED_CARD = Regex("""\bthe exiled card\b""")
    // ogw chunk 01: Cultivator Drone, "cast a colorless spell, activate an ability of a colorless permanent, or pay a cost that contains {C}"
    val OR_PAY_A_COST_WITH_COLORLESS = Regex("""(.+?),? or pay a cost that contains \{C\}""")
    // ogw chunk 01: also Eldrazi Temple, "activate abilities of colorless Eldrazi"
    val ACTIVATE_ABILITIES_OF = Regex("""(?:to )?activate (?:an ability of an?|abilities of) (.+)""")
}
