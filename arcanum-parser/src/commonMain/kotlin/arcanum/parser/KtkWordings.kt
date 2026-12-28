package arcanum.parser

/** Khans of Tarkir (ktk): regular expressions of the wordings read in [Sentences]. */
internal object Ktk {
    // ktk chunk 02: Savage Punch, after "Target creature you control fights …": "The creature you control gets +2/+2 until end of turn before it fights
    // if you control a creature with power 4 or greater."
    val BEFORE_IT_FIGHTS_IF = Regex("""(The .+?) before it fights if (.+)\.""")
}
