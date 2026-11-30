package arcanum.parser

/** Regular expressions of Strixhaven: School of Mages (stx) wordings read in [Sentences]. */
internal object Stx {
    // stx chunk 01: Professor Onyx: "Repeat this process six more times." (the steps before it run once more for each time)
    val REPEAT_PROCESS_MORE_TIMES = Regex("""Repeat this process (\w+) more times\.""")
    // stx chunk 01: Symmetry Sage: "target creature you control has base power 2 until end of turn."
    val TARGET_HAS_BASE_POWER_OR_TOUGHNESS_UNTIL_EOT = Regex("""([Tt]arget .+?) has base (power|toughness) (\d+) until end of turn\.""")
    // stx chunk 01: Elemental Expressionist: 'Choose target creature you control. Until end of turn, it gains "…" and "…".'
    val CHOOSE_TARGET_UNTIL_EOT_IT_GAINS_QUOTED = Regex("""Choose target (.+?)\. Until end of turn, it gains ("[^"]+"(?: and "[^"]+")*)\.?""")
    val QUOTED = Regex(""""([^"]+)"""")
    // stx chunk 01: "If they don't, they lose 3 life." after "Each opponent may discard a card."
    val IF_THEY_DONT_THEY = Regex("""If they don't, (they .+)""")
    // stx chunk 02: Academic Dispute: "You may have it gain reach until end of turn."
    val MAY_HAVE_IT_GAIN_UNTIL_EOT = Regex("""You may have (?:it|that creature) gain ([a-z ,]+?) until end of turn\.""")
    // stx chunk 02: Retriever Phoenix: "If you would learn, you may instead return this card to the battlefield."
    val IF_YOU_WOULD_MAY_INSTEAD = Regex("""[Ii]f you would (\w+), you may instead (.+?)\.?""")
}
