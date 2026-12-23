package arcanum.parser

/** Regular expressions of Amonkhet (akh) wordings read in [Sentences]. */
internal object Akh {
    // akh chunk 02: Combat Celebrant: "untap all other creatures you control and after this phase, there is an additional combat phase." (the
    // instruction, then the phase added, CR 500.8); also with a comma before "and"
    val AND_AFTER_THIS_PHASE_ADDITIONAL_COMBAT = Regex("""(.+?),? and after this phase, there is an additional combat phase\.""")
}
