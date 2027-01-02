package arcanum.parser

/** Wordings first read for the Peasant Cube (pcube) set work. */
internal object Pcube {
    // pcube chunk 02: Heirloom Blade, "a creature card that shares a creature type with it" (read where "it" is known: `Sentences.nounIn`)
    val SHARES_WITH_IT = Regex("""(.+?) that shares a (creature type|color|card type) with it""")
    // pcube chunk 02: Curse of Disturbance, after "create a 2/2 black Zombie creature token."
    val EACH_OPPONENT_ATTACKING_DOES_THE_SAME = Regex("""Each opponent attacking that player does the same\.""")
    // pcube chunk 03: Start the TARDIS, after "Surveil 2, then draw a card."
    const val YOU_MAY_PLANESWALK = "You may planeswalk."
    // pcube chunk 04: General Marhault Elsdragon, "it gets +3/+3 until end of turn for each creature blocking it"
    val BLOCKING_IT = Regex("""(.+) blocking it""")
    // pcube chunk 04: in "on target creature equal to its power": a number that may be the target's
    val ITS_OR_THAT = Regex("""\b(?:its|that)\b""")
}
