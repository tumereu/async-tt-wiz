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
    // stx chunk 03: Kasmina, Enigma Sage: "Each other planeswalker you control has the loyalty abilities of Kasmina."
    val HAS_THE_LOYALTY_ABILITIES_OF = Regex("""(.+?) ha(?:s|ve) the loyalty abilities of (.+?)\.""")
    // stx chunk 03: Multiple Choice: "If X is 4 or more, do all of the above."
    val IF_X_AT_LEAST_ALL_OF_THE_ABOVE = Regex("""If X is (\d+) or more, do all of the above\.""")
    // stx chunk 03: Ingenious Mastery
    val IF_THE_COST_WAS_PAID_OTHERWISE = Regex("""If the ((?:\{[^}]+\})+) cost was paid, (.+?)\. If that cost wasn't paid, (.+)\.""")
    val AN_OPPONENT_CREATES_AND_THEY = Regex("""[Aa]n opponent creates (.+ tokens?) and they (scry|surveil) (\w+)\.""")
    // stx chunk 03: Multiple Choice
    val MAY_CHOOSE_A_PLAYER_THEY = Regex("""(?:If (.+?), )?[Yy]ou may choose a player\. They (.+)""")
    val X_IS = Regex("""X is (\d+)""")
    // stx chunk 04: Pestilent Cauldron: "Each opponent mills cards equal to the amount of life you gained this turn."
    val EACH_OPPONENT_MILLS_EQUAL_TO = Regex("""[Ee]ach opponent mills cards equal to (.+)\.""")
    // stx chunk 04: Exponential Growth: "Until end of turn, double target creature's power X times."
    val DOUBLE_POWER_N_TIMES = Regex("""(?:Until end of turn, d|D)ouble (.+?)'s power (X|\w+) times(?: until end of turn)?\.""")
    // stx chunk 04: Tanazir Quandrix: "you may have the base power and toughness of other creatures you control become equal to Tanazir Quandrix's
    // power and toughness until end of turn."
    val MAY_HAVE_BASE_PT_OF_BECOME_EQUAL = Regex("""[Yy]ou may have the base power and toughness of (.+?) become equal to (.+?)'s power and toughness until end of turn\.""")
}
