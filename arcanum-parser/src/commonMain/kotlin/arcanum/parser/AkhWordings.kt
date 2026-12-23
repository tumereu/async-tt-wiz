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
    // akh chunk 04: Vizier of Many Faces: "…, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in
    // addition to its other types." (those only for an embalmed token, CR 702.128b, 707.9b)
    val IF_EMBALMED_EXCEPT = Regex("""if (.+?) was embalmed, (.+)""")
    // akh chunk 04: the copy exceptions "the token has no mana cost" (CR 707.9b, 202.1b) and "it's white" (its only colour, 105.2)
    val HAS_NO_MANA_COST = Regex("""(?:it|the token) has no mana cost""")
    val ITS_ONE_COLOR = Regex("""it's (white|blue|black|red|green)""")
}
