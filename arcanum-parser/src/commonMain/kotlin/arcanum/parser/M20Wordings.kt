package arcanum.parser

/** Regular expressions of Core Set 2020 (m20) wordings read in [Sentences]. */
internal object M20 {
    // m20 chunk 02a: Gorging Vulture: "You gain 1 life for each creature card milled this way." after a mill (CR 701.17c)
    val GAIN_LIFE_FOR_EACH_MILLED = Regex("""You gain (\d+) life for each (.+?) milled this way\.""")
    // m20 chunk 02a: Blightbeetle: "Creatures your opponents control can't have +1/+1 counters put on them." (CR 122.1, 101.2)
    val CANT_HAVE_COUNTERS_PUT_ON_THEM = Regex("""(.+?) can't have (?:(\S+) )?counters put on them\.""")
    // m20 chunk 02a: Veil of Summer: "Spells you control can't be countered this turn." (CR 101.2, 611.2c)
    val CANT_BE_COUNTERED_THIS_TURN = Regex("""(.+?) can't be countered this turn\.""")
}
