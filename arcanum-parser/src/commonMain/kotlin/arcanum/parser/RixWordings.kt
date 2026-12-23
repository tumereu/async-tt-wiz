package arcanum.parser

/** RIX (Rivals of Ixalan) wordings, read by the rix rules in [Sentences]. */
internal object Rix {
    // rix chunk 01: Timestream Navigator, "{2}{U}{U}, {T}, Put this creature on the bottom of its owner's library: …" (a cost moving this
    // permanent, CR 601.2h, 401.4)
    val PUT_ON_BOTTOM_OF_OWNERS_LIBRARY_COST = Regex("""Put (.+?) on the bottom of its owner's library""")
    // rix chunk 01: Radiant Destiny, "Creatures you control of the chosen type get +1/+1. As long as you have the city's blessing, they also have
    // vigilance."
    val GET_AS_LONG_AS_THEY_ALSO_HAVE = Regex("""(.+?) (get [+-]\d+/[+-]\d+)\. As long as (.+?), they also have (.+)\.""")
    // rix chunk 01: Tilonalli's Summoner, "At the beginning of the next end step, exile those tokens unless you have the city's blessing."
    val AT_NEXT_END_STEP_THOSE_TOKENS = Regex("""At the beginning of the next end step, (exile|sacrifice) (it|them|that token|those tokens)(?: unless (.+))?\.""")
    val THOSE_TOKENS_WORD = Regex("""\b(?:[Tt]hose tokens|[Tt]hat token)\b""")
}
