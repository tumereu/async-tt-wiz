package arcanum.parser

/** Regular expressions of Kaldheim (khm) wordings read in [Sentences]. */
internal object Khm {
    // khm chunk 01: "Foretelling cards from your hand costs {1} less and can be done on any player's turn." (CR 702.143a, 601.2f)
    val FORETELLING_COSTS_LESS = Regex("""Foretelling cards from your hand costs (\{\d+\}) less( and can be done on any player's turn)?\.""")
    // khm chunk 01: "At the beginning of your upkeep, … This ability triggers only if Quakebringer is on the battlefield or if Quakebringer is in
    // your graveyard and you control a Giant." (CR 113.6, 603.2)
    val TRIGGERS_ONLY_IF_HERE_OR_IN_GRAVEYARD = Regex("""(.+?\.) This ability triggers only if (.+?) is on the battlefield or if (.+?) is in your graveyard and (.+)\.""")
    // khm chunk 01: "you may exile any number of non-Angel creatures you control until this creature leaves the battlefield." (CR 610.3)
    val MAY_EXILE_ANY_NUMBER_UNTIL_LEAVES = Regex("""(?:[Yy]ou may e|E)xile any number of (.+?) until (.+?) leaves the battlefield\.""")
    // khm chunk 01: "If fewer than two cards were discarded this way, you draw cards equal to the difference."
    val FEWER_DISCARDED_DRAW_DIFFERENCE = Regex("""If fewer than (\w+) cards were discarded this way, you draw cards equal to the difference\.""")
    // khm chunk 01: "Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of
    // the chosen creature." (CR 614.1c, 616.1, 707.2)
    val CHOOSE_TARGET_NEXT_ENTER_AS_COPIES = Regex("""Choose target (.+?)\. The next time one or more (.+?) enter this turn, they enter as copies of the chosen (\w+)\.""")
    // khm chunk 02: "Boast abilities you activate cost {1} less to activate for each Dragon you control." (CR 702.142, 601.2f, 602.2b)
    val LABEL_ABILITIES_COST_LESS_FOR_EACH = Regex("""(\w+) abilities you activate cost (\{\d+\}) less to activate for each (.+?)\.""")
    // khm chunk 02: "You may have Arni's base power become 1 plus the greatest power among other creatures you control until end of turn." (CR 613.4b)
    val MAY_HAVE_BASE_POWER_BECOME_PLUS_GREATEST = Regex("""[Yy]ou may have (.+?)'s base power become (\d+) plus the greatest power among (.+?) until end of turn\.""")
    // khm chunk 02: "Target player searches their library for a card, then shuffles and puts that card on top." (CR 701.23, 701.24, 401.1)
    val TARGET_PLAYER_SEARCHES_TOP = Regex("""Target player searches their library for (.+?), then shuffles and puts (?:it|that card) on top\.""")
    // khm chunk 03: "Enchanted creature gets +2/+2, has reach, and is every creature type." (layers 4, 6, 7c; CR 702.73, 613.4c)
    val ATTACHED_GETS_HAS_EVERY_TYPE = Regex("""Enchanted creature gets ([+-]\d+)/([+-]\d+), has ([a-z ,]+?), and is every creature type\.""")
    // khm chunk 03: "Enchanted land is snow." (a supertype added, CR 205.4a, 613.1d)
    val ENCHANTED_IS_SUPERTYPE = Regex("""Enchanted (land|creature|permanent|artifact) is (snow|legendary)\.""")
    // khm chunk 03: "Enchanted creature has base power 0 and has "<quoted ability>"" (layers 7b and 6, CR 613.4b, 613.1f)
    val ENCHANTED_HAS_BASE_POWER_AND_QUOTED = Regex("""Enchanted (creature) has base (power|toughness) (\d+) and has "(.+)"""")
    // khm chunk 04: "you may attach target Aura or Equipment attached to a creature you control to target creature you control." (CR 701.3, 303.4, 301.5)
    val MAY_ATTACH_TARGET_ATTACHMENT_TO_TARGET = Regex("""[Yy]ou may attach target Aura or Equipment attached to (an? .+?) to target (.+?)\.""")
    // khm chunk 04: "you may search your library, hand, and/or graveyard for a Rune card and put it onto the battlefield attached to this Equipment.
    // If you search your library this way, shuffle." (CR 701.23, 303.4, 301.5)
    val MAY_SEARCH_PUT_ATTACHED_SHUFFLE = Regex("""[Yy]ou may search your library, hand, and/or graveyard for (an? .+?) and put it onto the battlefield attached to (.+?)\. If you search your library this way, shuffle\.""")
    // khm chunk 04: "Toralf deals damage equal to the excess to any target other than that permanent." (the excess is the trigger's amount, CR 120.4a)
    val DEALS_EXCESS_TO_ANY_OTHER_THAN_THAT = Regex("""(.+?) deals damage equal to the excess to any target other than that (?:permanent|creature)\.""")
    // khm chunk 04: "Equipped creature gets +3/+0 as long as it's legendary." (a bonus while the attached creature has a quality, CR 613.4c, 301.5)
    val ATTACHED_GETS_AS_LONG_AS_ITS = Regex("""(?:Equipped|Enchanted) creature gets ([+-]\d+)/([+-]\d+) as long as it's (legendary|an? .+?|[a-z]+)\.""")
    // khm chunk 05: "you control three or more creatures that share a creature type" (the most creatures with one type in common, CR 205.3m)
    val CONTROL_N_SHARE_CREATURE_TYPE = Regex("""you control (\w+) or more (.+?) that share a creature type""")
    // khm chunk 05: "it targets one or more other permanents you control" (of the spell that triggered it, CR 115.1)
    val IT_TARGETS_ONE_OR_MORE_OTHER = Regex("""it targets one or more other (.+)""")
    // khm chunk 05: "create a token that's a copy of one of those permanents" (chosen as it resolves, CR 707.2)
    val COPY_OF_ONE_OF_THOSE = Regex("""[Cc]reate a token that's a copy of one of those permanents\.""")
    // khm chunk 05: "a spell or ability an opponent controls causes you to discard this card" (CR 701.9)
    val OPPONENT_CAUSES_YOU_DISCARD = Regex("""a spell or ability an opponent controls causes you to discard (.+)""")
    // khm chunk 05: "You may have Moritte enter as a copy of a permanent you control, except it's legendary and snow in addition to its other types
    // and, if it's a creature, it enters with two additional +1/+1 counters on it and has changeling." (CR 707.9b, 614.1c)
    val MAY_ENTER_AS_COPY_EXCEPT_SUPERTYPES_IF_CREATURE = Regex("""You may have (.+?) enter as a copy of an? (.+?), except it's ([a-z]+) and ([a-z]+) in addition to its other types and, if it's an? (\w+), it enters with (\w+) additional (\S+) counters on it and has (\w+)\.""")
}
