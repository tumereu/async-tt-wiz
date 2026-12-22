package arcanum.parser

/** XLN (Ixalan) wordings, read by the xln rules in [Sentences]. */
internal object Xln {
    // xln chunk 02: Trove of Temptation, "Each opponent must attack you or a planeswalker you control with at least one creature each combat if
    // able." (a requirement on each opponent, CR 508.1d)
    val MUST_ATTACK_WITH_AT_LEAST_ONE_CREATURE =
        Regex("""Each opponent must attack you(?: or an? (planeswalker you control))? with at least one creature each combat if able\.""")
}
