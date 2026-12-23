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
    // rix chunk 02: Golden Guardian, "When this creature dies this turn, return it to the battlefield transformed under your control." (a delayed
    // trigger the ability makes)
    val WHEN_SELF_DIES_THIS_TURN = Regex("""When (.+?) dies this turn, (.+)""")
    // rix chunk 02: Cherished Hatchling, "you may cast Dinosaur spells this turn as though they had flash, and whenever you cast a Dinosaur spell
    // this turn, it gains "When this creature enters, you may have it fight another target creature.""
    val MAY_CAST_AS_THOUGH_FLASH_AND_WHENEVER = Regex("""[Yy]ou may cast (.+?) this turn as though they had flash, and whenever (.+?) this turn, (.+)""")
    // rix chunk 02: 'it gains "…"' in a cast trigger: the spell
    val SPELL_GAINS_QUOTED = Regex("""(?:It|That spell) gains "(.+)"\.?""")
    // rix chunk 02: Protean Raider, "If you attacked this turn, you may have this creature enter as a copy of any creature on the battlefield."
    val IF_CONDITION_MAY_ENTER_AS_COPY = Regex("""If (.+?), (you may have .+? enter (?:tapped )?as a copy of .+)""")
}
