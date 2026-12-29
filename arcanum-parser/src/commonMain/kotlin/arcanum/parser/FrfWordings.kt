package arcanum.parser

/** Fate Reforged (frf): regular expressions of the wordings read in [Sentences]. */
internal object Frf {
    // frf chunk 01: Cloudform: "it becomes an Aura with enchant creature."
    val BECOMES_AN_AURA = Regex("""(.+?) becomes an Aura with (enchant [^".]+)\.""")
    // frf chunk 01: Write into Being, after "Look at the top two cards of your library.": "Manifest one of those cards, then put the other on the top
    // or bottom of your library."
    val MANIFEST_ONE_PUT_OTHER_TOP_OR_BOTTOM = Regex("""[Mm]anifest one of (?:those cards|them), then put the other on the top or bottom of your library\.""")
    // frf chunk 02: Flamerush Rider: "Exile the token at end of combat."
    val THE_TOKEN_AT_END_OF_COMBAT = Regex("""(Exile|Sacrifice) (?:the|that|those) tokens? at end of combat\.""")
    // frf chunk 02: Soulflayer: "If a creature card with flying was exiled with this creature's delve ability, this creature has flying. The same is true
    // for first strike, …, and vigilance."
    val EXILED_WITH_DELVE_HAS_SAME_FOR = Regex("""If an? (.+?) with ([a-z ]+) was exiled with (.+?)'s delve ability, (.+?) has \2\. The same is true for (.+)\.""")
}
