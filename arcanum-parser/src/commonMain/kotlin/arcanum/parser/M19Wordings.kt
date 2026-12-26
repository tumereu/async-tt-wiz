package arcanum.parser

/** Regular expressions of Core Set 2019 (m19) wordings read in [Sentences]. */
internal object M19 {
    // m19 chunk 01: Chromium, the Mutable: "becomes a Human with base power and toughness 1/1, loses all abilities, and gains hexproof"
    const val LOSES_ALL_ABILITIES_AND_GAINS = ", loses all abilities, and gains "
    // m19 chunk 01: Liliana, Untouched by Death: "You may cast Zombie spells from your graveyard this turn." (any number of them, CR 611.2c)
    val MAY_CAST_SPELLS_FROM_YOUR_GRAVEYARD_THIS_TURN = Regex("""You may cast (?:(.+?) )?spells from your graveyard this turn\.""")
    // m19 chunk 01: Detection Tower: "Until end of turn, your opponents and creatures your opponents control with hexproof can be the targets of
    // spells and abilities you control as though they didn't have hexproof."
    val UNTIL_EOT_OPPONENTS_AND_TARGETABLE_DESPITE_HEXPROOF = Regex(
        """Until end of turn, your opponents and (.+?) with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof\.""")
    // m19 chunk 01: Tezzeret, Cruel Machinist: "They're 5/5 artifact creatures." after putting cards onto the battlefield face down (CR 708.2)
    val THEYRE_PT_CREATURES = Regex("""They're (\d+)/(\d+) ((?:artifact |enchantment )*)creatures\.""")
    // m19 chunk 02: Ursine Champion: "This creature gets +3/+3 and becomes a Bear Berserker until end of turn." (its creature types replaced,
    // CR 205.1a)
    val GETS_AND_BECOMES_UNTIL_EOT = Regex("""(.+?) gets ([+-]\d+)/([+-]\d+) and becomes an? ((?:[A-Z]\w+ )*[A-Z]\w+) until end of turn\.""")
    // m19 chunk 02: Skyrider Patrol: "put a +1/+1 counter on another target creature you control, and that creature gains flying until end of turn."
    val AND_THAT_CREATURE = Regex("""(.+?), and that creature (.+)\.""")
    // m19 chunk 02, along the way: Conqueror's Galleon: "exile it at end of combat, then return it to the battlefield transformed under your
    // control." (both when the delayed trigger resolves, CR 603.7)
    val AT_NEXT_STEP_THEN = Regex("""(.+?) at (the beginning of the next end step|end of combat), then (.+)\.""")
    // m19 chunk 02: Isareth the Awakener: "If that creature would leave the battlefield, exile it instead of putting it anywhere else." (CR 614.1a)
    val IF_THAT_WOULD_LEAVE_EXILE_INSTEAD = Regex("""If (that creature|it) would leave the battlefield, exile it instead of putting it anywhere else\.""")
    // m19 chunk 02: Vivien's Invocation: "… When a creature is put onto the battlefield this way, it deals damage equal to its power to …" (CR 603.12)
    val WHEN_PUT_ONTO_BATTLEFIELD_THIS_WAY = Regex("""(.+\.) When an? (\w+) is put onto the battlefield this way, (.+)""")
    // m19 chunk 02: Vaevictis Asmadi: "Those players sacrifice those permanents." (each the target chosen for them, CR 701.21a)
    val THOSE_PLAYERS_SACRIFICE_THOSE = Regex("""Those players sacrifice those (permanents|creatures)\.""")
    // m19 chunk 02: Vaevictis Asmadi: "Each player who sacrificed a permanent this way reveals the top card of their library, then puts it onto the
    // battlefield if it's a permanent card."
    val EACH_WHO_SACRIFICED_REVEALS_TOP_PUTS_IF = Regex(
        """Each player who sacrificed an? (.+?) this way reveals the top card of their library, then puts it onto the battlefield if it's an? (.+?)\.""")
    // m19 chunk 02: Suncleanser: "It can't have counters put on it for as long as this creature remains on the battlefield." and "That player can't
    // get counters for as long as …" (CR 122.1, 611.2b)
    val CANT_HAVE_COUNTERS_FOR_AS_LONG_AS = Regex("""(It|That creature|That player) can't (have counters put on it|get counters) for as long as (.+?) remains on the battlefield\.""")
    // m19 chunk 02: Suncleanser: "Target opponent loses all counters." (every counter of every kind, CR 122.1)
    val TARGET_LOSES_ALL_COUNTERS = Regex("""Target (opponent|player) loses all counters\.""")
    // m19 chunk 02: Runic Armasaur: "an opponent activates an ability of a creature or land that isn't a mana ability" (CR 605.1a, 602.2)
    // akh chunk 07: Harsh Mentor: also "an ability of an artifact, creature, or land on the battlefield, if it isn't a mana ability" (whether an
    // ability is a mana ability can't change once it is activated, so the intervening if is part of the event, CR 603.4, 605.1a)
    val ACTIVATES_NON_MANA_ABILITY = Regex("""(you activate|an opponent activates) an ability(?: of (.+?))?(?: on the battlefield)?(?: that isn't a mana ability|, if it isn't a mana ability)""")
    // m19 chunk 02: Phylactery Lich: "Put a phylactery counter on an artifact you control." (one chosen, untargeted)
    val PUT_COUNTER_ON_A = Regex("""Put an? (\S+) counter on an? (.+?)\.""")
}
