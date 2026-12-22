package arcanum.parser

/** XLN (Ixalan) wordings, read by the xln rules in [Sentences]. */
internal object Xln {
    // xln chunk 02: Trove of Temptation, "Each opponent must attack you or a planeswalker you control with at least one creature each combat if
    // able." (a requirement on each opponent, CR 508.1d)
    val MUST_ATTACK_WITH_AT_LEAST_ONE_CREATURE =
        Regex("""Each opponent must attack you(?: or an? (planeswalker you control))? with at least one creature each combat if able\.""")
    // xln chunk 03: Primal Amulet, "Then if there are four or more charge counters on it, you may remove those counters and transform it." (every
    // counter of that kind on it, CR 122.1, 608.2c)
    val IF_N_COUNTERS_REMOVE_THOSE_AND = Regex("""(?:Then if|If) there are (\w+) or more (\S+) counters on (.+?), (you may )?remove those counters and (.+)\.""")
    // xln chunk 03: Spires of Orazca, "Untap target attacking creature an opponent controls and remove it from combat."; Stunning Strike, "tap
    // enchanted creature and remove it from combat." ("it" is the creature tapped or untapped, CR 506.4)
    val TAP_AND_REMOVE_IT_FROM_COMBAT = Regex("""([Tt]ap|[Uu]ntap) (.+?) and remove it from combat\.""")
    // xln chunk 03: Ashes of the Abhorrent, "Players can't cast spells from graveyards or activate abilities of cards in graveyards." (CR 101.2, 602.5)
    val CANT_CAST_OR_ACTIVATE_ABILITIES_OF = Regex("""(Players|Your opponents) can't cast (.+?) or activate abilities of (.+)\.""")
    // xln chunk 03: Kopala, "Abilities your opponents activate that target a Merfolk you control cost {2} more to activate." (CR 601.2f, 602.2b)
    val OPPONENTS_ABILITIES_TARGETING_COST_MORE = Regex("""Abilities your opponents activate that target (.+?) cost ((?:\{[^}]+\})+) more to activate\.""")
    // xln chunk 03: Rowdy Crew, "If two cards that share a card type are discarded this way, put two +1/+1 counters on this creature." (CR 608.2c)
    val IF_TWO_DISCARDED_SHARE = Regex("""If two cards that share a (card type|color) (?:are|were) discarded this way, (.+)""")
}
