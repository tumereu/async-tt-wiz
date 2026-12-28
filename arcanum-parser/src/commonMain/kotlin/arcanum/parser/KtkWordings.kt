package arcanum.parser

/** Khans of Tarkir (ktk): regular expressions of the wordings read in [Sentences]. */
internal object Ktk {
    // ktk chunk 02: Savage Punch, after "Target creature you control fights …": "The creature you control gets +2/+2 until end of turn before it fights
    // if you control a creature with power 4 or greater."
    val BEFORE_IT_FIGHTS_IF = Regex("""(The .+?) before it fights if (.+)\.""")

    // ktk chunk 04: Ghostfire Blade: "This Equipment's equip ability costs {2} less to activate if it targets a colorless creature."
    val SELF_KEYWORD_ABILITY_COSTS_LESS_IF_TARGETS = Regex("""(.+?)'s (\w+) ability costs ((?:\{[^}]+\})+) less to activate if it targets an? (.+)\.""")
    // Herald of Anafenza: "Whenever you activate this creature's outlast ability, …"
    val YOU_ACTIVATE_SELF_KEYWORD_ABILITY = Regex("""you activate (.+?)'s (\w+) ability""")
    // Rite of the Serpent: "If that creature had a +1/+1 counter on it, create a 1/1 green Snake creature token."
    val IF_THAT_HAD_A_COUNTER = Regex("""If that (\w+) had an? (\S+) counter on it, (.+)""")
    // Narset, Enlightened Master: "Until end of turn, you may cast noncreature spells from among those cards without paying their mana costs."
    val UNTIL_EOT_MAY_CAST_KIND_FROM_AMONG = Regex("""Until end of turn, (you may cast .+ spells from among (?:them|those cards))( without paying their mana costs)?\.""")
    // Anafenza, the Foremost
    val WOULD_DIE_OR_CARD_TO_OPPONENTS_GRAVEYARD_EXILE = Regex("""If an? (.+?) would die or an? (.+? card) not on the battlefield would be put into an opponent's graveyard, exile that card instead\.""")
}
