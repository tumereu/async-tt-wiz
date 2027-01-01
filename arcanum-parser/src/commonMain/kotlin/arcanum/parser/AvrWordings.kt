package arcanum.parser

/** Wordings of Avacyn Restored (AVR). */
internal object Avr {
    // chunk 01: Predator's Gambit: what "its" Aura's ability depends on
    val ITS_CONTROLLER_CONTROLS_NO_OTHER = Regex("""its controller controls no other (.+)""")
    // chunk 01: Infinite Reflection
    val ENTERS_ATTACHED_TO = Regex("""(.+) enters attached to an? (.+)""")
    val EACH_BECOMES_COPY_OF_THAT = Regex("""[Ee]ach (other )?(.+?) becomes a copy of (that (?:creature|permanent))\.""")
}
