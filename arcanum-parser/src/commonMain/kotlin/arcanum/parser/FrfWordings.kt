package arcanum.parser

/** Fate Reforged (frf): regular expressions of the wordings read in [Sentences]. */
internal object Frf {
    // frf chunk 01: Cloudform: "it becomes an Aura with enchant creature."
    val BECOMES_AN_AURA = Regex("""(.+?) becomes an Aura with (enchant [^".]+)\.""")
    // frf chunk 01: Write into Being, after "Look at the top two cards of your library.": "Manifest one of those cards, then put the other on the top
    // or bottom of your library."
    val MANIFEST_ONE_PUT_OTHER_TOP_OR_BOTTOM = Regex("""[Mm]anifest one of (?:those cards|them), then put the other on the top or bottom of your library\.""")
}
