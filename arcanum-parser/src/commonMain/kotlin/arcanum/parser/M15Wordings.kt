package arcanum.parser

/** Magic 2015 (m15): regular expressions of the wordings read in [Sentences]. */
internal object M15 {
    // m15 chunk 02: Spectra Ward: "Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras."
    val EFFECT_DOESNT_REMOVE_AURAS = Regex("""(.+\.) This effect doesn't remove Auras\.""")
}
