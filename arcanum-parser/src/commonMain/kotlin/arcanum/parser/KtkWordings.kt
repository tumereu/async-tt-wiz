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

    // ktk chunk 05: Ugin's Nexus: "If a player would begin an extra turn, that player skips that turn instead."
    val WOULD_BEGIN_EXTRA_TURN_SKIPS = Regex("""If (you|a player|an opponent) would begin an extra turn, (?:you skip|that player skips) that turn instead\.""")
    // Ugin's Nexus: "If Ugin's Nexus would be put into a graveyard from the battlefield, instead exile it and take an extra turn after this one."
    val WOULD_GO_TO_GRAVEYARD_INSTEAD_EXILE_AND = Regex("""If (.+?) would be put into a graveyard from the battlefield, instead exile it and (.+)\.""")
    // Lens of Clarity: "You may look at the top card of your library and at face-down creatures you don't control any time."
    val MAY_LOOK_AT_BOTH_ANY_TIME = Regex("""You may look at (.+?) and at (.+) any time\.""")
    // Smoke Teller: "Look at target face-down creature."
    val LOOK_AT_TARGET_FACE_DOWN = Regex("""Look at target (face-down .+)\.""")
    // Deflecting Palm
    val NEXT_TIME_SOURCE_OF_CHOICE_PREVENT_DEALS = Regex("""The next time a source of your choice would deal damage to you this turn, prevent that damage\. If damage is prevented this way, (.+?) deals that much damage to that source's controller\.""")
    // Kheru Lich Lord: "you may pay {2}{B}. If you do, return a creature card at random from your graveyard to the battlefield. It gains …. Exile that card …"
    val MAY_PAY_IF_YOU_DO_RETURN_AT_RANDOM =
        Regex("""[Yy]ou may pay ((?:\{[^}]+\})+)\. If you do, (return an? [^.]+ at random from your graveyard to the battlefield\.) (.+)""")
    // Kheru Lich Lord: "Exile that card at the beginning of your next end step."
    val DO_AT_YOUR_NEXT_END_STEP = Regex("""(.+) at the beginning of your next end step\.""")
    // Meandering Towershell: "Return it to the battlefield under your control tapped and attacking at the beginning of the declare attackers step on your next turn."
    val DO_AT_STEP_ON_YOUR_NEXT_TURN = Regex("""(.+) at the beginning of the (declare attackers|end) step on your next turn\.""")
    // ktk chunk 05r: Duneblast: "Choose up to one creature. Destroy the rest."
    val CHOOSE_UP_TO_DESTROY_THE_REST = Regex("""Choose up to (\w+) ([^.]+)\. Destroy the rest\.""")
    // End Hostilities: "Destroy all creatures and all permanents attached to creatures."
    val DESTROY_ALL_AND_ALL_ATTACHED_TO = Regex("""Destroy all (.+?) and all (.+?) attached to (.+)\.""")
    // Incremental Growth: "Put a +1/+1 counter on target creature, two +1/+1 counters on another target creature, and three +1/+1 counters on a third target creature."
    val PUT_COUNTERS_ON_THREE_TARGETS =
        Regex("""Put (\w+) (\S+) counters? on target ([^,]+), (\w+) (\S+) counters? on another target ([^,]+), and (\w+) (\S+) counters? on a third target ([^,]+)\.""")
    // Burn Away: "exile its controller's graveyard."
    val EXILE_ITS_PLAYERS_GRAVEYARD = Regex("""Exile (its controller|its owner)'s graveyard\.""")
    val RETURN_IT_TAPPED_AND_ATTACKING = Regex("""Return (?:it|that card) to the battlefield under your control tapped and attacking\.""")
}
