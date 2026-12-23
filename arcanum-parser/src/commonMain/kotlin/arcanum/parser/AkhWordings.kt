package arcanum.parser

/** Regular expressions of Amonkhet (akh) wordings read in [Sentences]. */
internal object Akh {
    // akh chunk 02: Combat Celebrant: "untap all other creatures you control and after this phase, there is an additional combat phase." (the
    // instruction, then the phase added, CR 500.8); also with a comma before "and"
    // akh batch check (chunks 01-03): the instruction is one clause, never a sentence before it nor a condition or trigger it begins with: Hellkite
    // Charger's "You may pay {5}{R}{R}. If you do, untap all attacking creatures and after this phase, …" comes here as one sentence, and its
    // "If you do" covers the added phase too (CR 118.12, 608.2c), read by the rule for that sentence, which gives this rule the instruction alone
    val AND_AFTER_THIS_PHASE_ADDITIONAL_COMBAT = Regex("""(?!(?:[Ii]f|[Ww]hen|[Ww]henever) )([^.]+?),? and after this phase, there is an additional combat phase\.""")
    // akh chunk 03: Rags // Riches: "You gain control of those creatures." after "Each opponent chooses a creature they control."
    val GAIN_CONTROL_OF_THOSE = Regex("""You gain control of (?:those (.+)|them)\.""")
    // akh chunk 03: Onward // Victory: the sentence a "where X is its power" ends begins with a target ("Target creature gets +X/+0 …")
    val TARGET_SUBJECT_BEFORE_WHERE_X = Regex("""(?:^|\. )Target [^.]*$""")
}
