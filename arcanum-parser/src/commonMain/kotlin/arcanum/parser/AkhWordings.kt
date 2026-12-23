package arcanum.parser

/** Regular expressions of Amonkhet (akh) wordings read in [Sentences]. */
internal object Akh {
    // akh chunk 02: Combat Celebrant: "untap all other creatures you control and after this phase, there is an additional combat phase." (the
    // instruction, then the phase added, CR 500.8); also with a comma before "and"
    val AND_AFTER_THIS_PHASE_ADDITIONAL_COMBAT = Regex("""(.+?),? and after this phase, there is an additional combat phase\.""")
    // akh chunk 03: Rags // Riches: "You gain control of those creatures." after "Each opponent chooses a creature they control."
    val GAIN_CONTROL_OF_THOSE = Regex("""You gain control of (?:those (.+)|them)\.""")
    // akh chunk 03: Onward // Victory: the sentence a "where X is its power" ends begins with a target ("Target creature gets +X/+0 …")
    val TARGET_SUBJECT_BEFORE_WHERE_X = Regex("""(?:^|\. )Target [^.]*$""")
}
