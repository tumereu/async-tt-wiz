package arcanum.parser

/** Regular expressions of War of the Spark (war) wordings read in [Sentences]. */
internal object War {
    // war chunk 01: Widespread Brutality: "Amass Zombies 2, then the Army you amassed deals damage equal to its power to each non-Army
    // creature.": both phrases name the Army the amass instruction chose (CR 701.47c)
    val THE_AMASSED_ARMY = Regex("""[Tt]he (?:amassed Army|Army you amassed)""")
    // war chunk 02: Roalesk, Apex Hybrid: "proliferate, then proliferate again." (the same instruction twice)
    val THEN_AGAIN = Regex("""(.+), then (.+) again\.""")
}
