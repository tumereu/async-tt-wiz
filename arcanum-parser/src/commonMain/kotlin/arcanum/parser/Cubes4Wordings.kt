package arcanum.parser

/** The cards of four cubes (cubes4): regular expressions of the wordings read in [Sentences]. */
internal object Cubes4 {
    // cubes4 chunk 01: Desert
    val ACTIVATE_ONLY_DURING_END_OF_COMBAT = Regex("""Activate only during the end of combat step\.""")

    // cubes4 chunk 02: Prismatic Strands
    val PREVENT_ALL_DAMAGE_BY_CHOSEN_COLOR = Regex("""Prevent all (combat )?damage that sources of the color of your choice would deal this turn\.""")
}
