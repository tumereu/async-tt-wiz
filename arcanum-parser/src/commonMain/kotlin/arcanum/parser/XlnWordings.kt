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
    // xln chunk 04: Steadfast Armasaur, "This creature deals damage equal to its toughness to target creature blocking or blocked by it." ("it" is
    // the damage source, this creature, CR 509.1h)
    val DEALS_TO_TARGET_BLOCKING_OR_BLOCKED_BY_IT = Regex("""(.+?) deals (.+?) to target (.+?) blocking or blocked by it\.""")
    // xln chunk 04: Grim Captain's Call, "Return a Pirate card from your graveyard to your hand, then do the same for Vampire, Dinosaur, and
    // Merfolk." (the same instruction once more for each type named, in that order, CR 608.2c)
    val THEN_DO_THE_SAME_FOR = Regex("""(.+? an? )([A-Z][\w-]*)( card .+?), then do the same for (.+)\.""")
    // xln chunk 04: Jace, Ingenious Mind-Mage, "Gain control of up to three target creatures." (no duration: for the rest of the game, CR 613.1b)
    val GAIN_CONTROL_OF_UP_TO = Regex("""[Gg]ain control of (up to \w+ target .+)\.""")
    // xln chunk 04: Axis of Mortality, "you may have two target players exchange life totals." (CR 701.12c)
    val TWO_TARGET_PLAYERS_EXCHANGE_LIFE = Regex("""([Yy]ou may have )?[Tt]wo target players exchange life totals\.""")
    // xln chunk 04: River Heralds' Boon, "Put a +1/+1 counter on target creature and a +1/+1 counter on up to one target Merfolk." (two
    // instances of "target", CR 115.3)
    val PUT_COUNTER_ON_AND_COUNTER_ON = Regex("""[Pp]ut (an? \S+ counter) on ((?:up to \w+ )?target .+?) and (an? \S+ counter) on ((?:up to \w+ )?target .+?)\.""")
    // xln chunk 04: Sword-Point Diplomacy, "For each of those cards, put that card into your hand unless any opponent pays 3 life." (CR 118.12a)
    val FOR_EACH_OF_THOSE_CARDS_UNLESS_ANY_PAYS = Regex("""For each of those cards, (.+) unless any (opponent|player) pays (.+)\.""")
    // xln chunk 04: Sunbird's Invocation, "You may cast a spell with mana value X or less from among cards revealed this way without paying its
    // mana cost." (CR 601.3e, 608.2g)
    val MAY_CAST_FROM_AMONG_REVEALED_FREE = Regex("""You may cast (a spell|an? .+? spell)( with mana value \w+ or less)? from among cards revealed this way without paying its mana cost\.""")
    // xln chunk 04: Boneyard Parley, "Put all cards from the pile of your choice onto the battlefield under your control and the rest into their
    // owners' graveyards." after an opponent separated them (CR 700.3)
    val PILE_OF_YOUR_CHOICE_ONTO_BATTLEFIELD = Regex("""Put all cards from the pile of your choice onto the battlefield under your control and the rest into their owners' graveyards\.""")
}
