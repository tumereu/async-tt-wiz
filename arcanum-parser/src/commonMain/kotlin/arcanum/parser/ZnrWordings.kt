package arcanum.parser

/** Regular expressions of Zendikar Rising (znr) wordings read in [Sentences]. */
internal object Znr {
    // znr chunk 01: Inscription of Insight: "Target player creates an X/X blue Illusion creature token, where X is the number of cards in their hand."
    val TARGET_PLAYER_CREATES_X_TOKEN_HAND = Regex("""Target (player|opponent) creates (an X/X .+? tokens?), where X is the number of cards in their hand\.""")
    // znr chunk 01: Jace, Mirror Mage: a copy exception "its starting loyalty is 1" (CR 707.9b, 306.5b)
    val STARTING_LOYALTY_IS = Regex("""its starting loyalty is (\d+)""")
    // znr chunk 01: Jace, Mirror Mage: "Remove a number of loyalty counters equal to that card's mana value from Jace."
    val REMOVE_NUMBER_OF_COUNTERS_EQUAL = Regex("""Remove a number of (\S+) counters equal to (.+?) from (.+)\.""")
    // znr chunk 01: Myriad Construct: "If this creature was kicked, it enters with a +1/+1 counter on it for each nonbasic land your opponents control."
    val IF_IT_ENTERS_WITH_COUNTER_FOR_EACH = Regex("""If (.+?), it enters with an? (\S+) counter on it for each (.+)\.""")
    // znr chunk 01: Reclaim the Wastes: "If this spell was kicked, search your library for two basic land cards instead of one."
    val IF_SEARCH_FOR_N_INSTEAD_OF_ONE = Regex("""If (.+?), search your library for (\w+) (.+?) instead of one\.""")
    // znr chunk 01: Scourge of the Skyclaves: "… power and toughness are each equal to 20 minus the highest life total among players."
    val PT_EACH_EQUAL_TO_N_MINUS = Regex("""(.+)'s power and toughness are each equal to (\d+) minus (.+)\.""")
    // znr chunk 01: Skyclave Shade: "you may cast it from your graveyard this turn." (the card the trigger works from)
    val MAY_CAST_IT_FROM_GRAVEYARD_THIS_TURN = Regex("""[Yy]ou may cast (it|this card) from your graveyard this turn\.""")
    // znr chunk 01: Tajuru Paragon: "Tajuru Paragon is also a Cleric, Rogue, Warrior, and Wizard."
    val IS_ALSO_SUBTYPES = Regex("""(.+?) is also an? ([A-Z][A-Za-z, ]+)\.""")
    // znr chunk 01: Tajuru Paragon: "You may put a card that shares a creature type with it from among them into your hand." (it: this creature)
    val SHARES_WITH_IT = Regex("""(.+ that shares an? (?:color|card type|creature type) with) it( .+)""")
    // znr chunk 02: Moraug: the body after "if it's your main phase,"
    val ADDITIONAL_COMBAT_THEN_UNTAP_AT_ITS_BEGINNING = Regex("""[Tt]here(?: is|'s) an additional combat phase after this phase\. At the beginning of that combat, untap all creatures you control\.""")
    // znr chunk 02: Omnath, Locus of Creation: "Omnath deals 4 damage to each opponent and each planeswalker you don't control."
    // znr chunk 03: Base Camp: "cast a Cleric, Rogue, Warrior, or Wizard spell or to activate an ability of a Cleric, Rogue, Warrior, or Wizard"
    val CAST_SPELL_OR_ACTIVATE_ABILITY_OF_SAME = Regex("""cast an? (.+?) spell or (?:to )?activate an ability of an? (.+?)(?: source)?""")
    // znr chunk 03: Thwart the Grave: "Return target creature card and up to one target … creature card from your graveyard to the battlefield."
    val RETURN_TARGETS_FROM_YOUR_GRAVEYARD = Regex("""Return ((?:up to one )?target .+?) from your graveyard to (your hand|the battlefield)\.""")
    val TARGET_LIST_ITEM = Regex("""(?:, and |, | and )(?=(?:up to one )?target )""")
    // znr chunk 04: Relic Axe: "Equipped creature gets +1/+1. If it's a Warrior, it gets +2/+1 instead."
    val GETS_IF_ITS_A_IT_GETS_INSTEAD = Regex("""(.+?) (gets [^.]+)\. If it's an? ([^,.]+), it (gets [^.]+) instead\.""")
    // znr chunk 04: Lithoform Blight: 'Enchanted land loses all land types and abilities and has "{T}: Add {C}" and "{T}, Pay 1 life: Add one mana of any color."'
    // m19 chunk 01: Alpine Moon: 'Lands your opponents control with the chosen name lose all land types and abilities, and they gain "{T}: Add one
    // mana of any color."'
    val ATTACHED_LOSES_LAND_TYPES_AND_ABILITIES_HAS = Regex("""(?:(Enchanted|Equipped) (land|permanent) loses|(Lands .+?) lose) all land types and abilities(?: and has|, and they gain) ("[^"]+"(?:,? (?:and )?"[^"]+")*)\.?""")
    val QUOTED = Regex(""""([^"]+)"""")
    // znr chunk 04: Anticognition: "Counter target creature or planeswalker spell unless its controller pays {2}. If an opponent has eight or more
    // cards in their graveyard, instead counter that spell, then scry 2."
    // dtk chunk 07: also "counter that spell instead." alone (Silumgar's Scorn)
    val COUNTER_UNLESS_PAYS_IF_INSTEAD_COUNTER_THEN = Regex("""Counter target (.+?) unless its controller pays (\{[^}]+\})\. If (.+?), (?:instead counter that spell, then (.+)|counter that spell instead)\.""")
    // znr chunk 04: Inscription of Abundance: "Target player gains X life, where X is the greatest power among creatures they control."
    val TARGET_PLAYER_GAINS_X_GREATEST_AMONG_THEY_CONTROL = Regex("""Target (player|opponent) gains X life, where X is the greatest (power|toughness) among (.+?) they control\.""")
    // znr chunk 05: Lullmage's Domination: "a creature whose controller has eight or more cards in their graveyard"
    val WHOSE_CONTROLLER_HAS_CARDS_IN_GRAVEYARD = Regex("""(.+?) whose controller has (\w+) or more cards in their graveyard""")
    // znr chunk 05: Oblivion's Hunger: "Draw a card if that creature has a +1/+1 counter on it."
    val IT_HAS_COUNTER_ON_IT = Regex("""(?:that creature|it) has an? (?:(\S+) )?counter on it""")
    // znr chunk 05: Nimble Trapfinder: 'creatures you control gain "Whenever this creature deals combat damage to a player, draw a card" until end of turn.'
    val GAIN_QUOTED_UNTIL_EOT = Regex("""(.+?) gain "([^"]+)" until end of turn\.""")
    // znr chunk 05: Relic Amulet: "Remove all charge counters from this artifact" (a cost)
    val REMOVE_ALL_COUNTERS_FROM = Regex("""Remove all (\S+) counters from (.+)""")
    // znr chunk 05: Nahiri, Heir of the Ancients: "You may attach an Equipment you control to it." after creating a token
    val MAY_ATTACH_YOU_CONTROL_TO_IT = Regex("""You may attach an? (.+?) you control to it\.""")
    // znr chunk 05: Malakir Rebirth: 'Until end of turn, that creature gains "When this creature dies, …"'
    val UNTIL_EOT_THAT_CREATURE_GAINS_QUOTED = Regex("""Until end of turn, (?:that creature|it) gains ("[^"]+"(?: and "[^"]+")*)\.?""")
    // znr chunk 05: Zareth San: "Put this card from your hand onto the battlefield tapped and attacking."
    // frf chunk 04b: Torrent Elemental: "Put this card from exile onto the battlefield tapped."
    val PUT_THIS_CARD_FROM_YOUR_HAND = Regex("""Put this card from (your hand|exile) onto the battlefield( tapped)?( and attacking)?\.""")
    // znr chunk 05: Zareth San: "put target permanent card from that player's graveyard onto the battlefield under your control."
    val PUT_TARGET_FROM_THAT_PLAYERS_GRAVEYARD = Regex("""[Pp]ut (up to one )?target (.+?) from that player's graveyard onto the battlefield under your control\.""")
    // znr chunk 05: Drana, the Last Bloodchief: "defending player chooses a nonlegendary creature card in your graveyard." and "The creature is a Vampire
    // in addition to its other types."
    val DEFENDING_PLAYER_CHOOSES_IN_YOUR_GRAVEYARD = Regex("""[Dd]efending player chooses an? (.+?) in your graveyard\.""")
    val THE_CREATURE_IS_SUBTYPE_IN_ADDITION = Regex("""The creature is an? ([A-Z]\w+) in addition to its other types\.""")
    // znr chunk 05: Kargan Intimidator: "Target creature becomes a Coward until end of turn."
    val TARGET_BECOMES_SUBTYPE_UNTIL_EOT = Regex("""[Tt]arget (.+?) becomes an? ([A-Z]\w+) until end of turn\.""")
    // znr chunk 06: Shadows' Verdict: "Exile all creatures and planeswalkers with mana value 3 or less from the battlefield and all creature and
    // planeswalker cards with mana value 3 or less from all graveyards."
    val EXILE_ALL_FROM_BATTLEFIELD_AND_GRAVEYARDS = Regex("""Exile all (.+?) from the battlefield and all (.+?) from all graveyards\.""")
    // znr chunk 06: Iridescent Hornbeetle: "for each +1/+1 counter you've put on creatures under your control this turn"
    val COUNTER_YOUVE_PUT_ON_THIS_TURN = Regex("""(\S+) counter you've put on (.+?)(?: under your control)? this turn""")
    // znr chunk 06: Shatterskull Smashing: "If X is 6 or more, Shatterskull Smashing deals twice X damage divided as you choose among them instead."
    // soi chunk 04: Avacyn's Judgment: "If this spell's madness cost was paid, it deals X damage divided as you choose among those permanents and/or
    // players instead."
    val IF_DEALS_DIVIDED_AMONG_THEM_INSTEAD = Regex("""If (.+?), (.+?) deals (twice X|X|\d+) damage divided as you choose among (?:them|those [a-z/ ]+) instead\.""")
    // znr chunk 07
    val EACH_PLAYER_SELF_ATTACKED_THIS_TURN_LOSES = Regex("""[Ee]ach player (.+?) attacked this turn loses the game\.""")
    val RETURN_ANY_NUMBER_DIFFERENT_MANA_VALUES = Regex("""Return from your graveyard to the battlefield any number of target (.+?) that each have a different mana value (X|\d+) or less\.""")
    // znr chunk 07b: Yasharn: "search your library for a basic Forest card and a basic Plains card, reveal those cards, put them into your hand, then
    // shuffle."
    val SEARCH_FOR_TWO_CARDS = Regex("""[Ss]earch your library for (an? .+? card) and (an? .+? card), reveal those cards, put them into your hand, then shuffle\.""")
    // znr chunk 07b: Nahiri's Lithoforming: "Sacrifice X lands.", "You may play X additional lands this turn.", "Lands you control enter tapped this turn."
    val SACRIFICE_N = Regex("""Sacrifice (X|\w+) (.+?s)\.""")
    val MAY_PLAY_N_ADDITIONAL_LANDS = Regex("""You may play (X|\w+) additional lands this turn\.""")
    val ENTER_TAPPED_THIS_TURN = Regex("""(.+?) enter tapped this turn\.""")
    // znr chunk 07b: Akiri: "You may unattach an Equipment from a creature you control."
    val MAY_UNATTACH_FROM_IF_YOU_DO = Regex("""You may unattach an? (\w+) from (an? .+?)\. If you do, (.+)""")
    val RETURN_UP_TO_N_TO_THEIR_OWNERS_HAND = Regex("""[Rr]eturn up to (\w+) (.+? you control) to their owner's hand\.""")
    val IF_THAT_CARD_HAS_MV_ENTERS_WITH_ADDITIONAL = Regex("""(.+? onto the battlefield\.) If that card has mana value (\d+) or less, it enters with (\w+) additional (\S+) counters on it\. (.+)""")
    val DEALS_TO_EACH_OPPONENT_AND_PLANESWALKER_YOU_DONT_CONTROL = Regex("""(.+?) deals (\d+) damage to each opponent and each planeswalker you don't control\.""")
}

/** Zendikar Rising (znr) values and conditions read in [Values] and [Conditions]. */
internal object ZnrPhrases {
    fun value(text: String): arcanum.api.Value? = when (text) {
        // znr chunk 03: "the number of creatures in your party" (CR 700.8a)
        "the number of creatures in your party" -> arcanum.api.Value.PartySize(arcanum.api.Players.You)
        // znr chunk 07: "the number of card types among cards in your opponents' graveyards" (CR 205.2a)
        else -> CARD_TYPES_AMONG_CARDS_IN.matchEntire(text)?.let { m ->
            arcanum.api.Value.CountDistinct(Filters.objects(m.groupValues[1]) ?: return null, arcanum.api.SharedQuality.CardType)
        }
    }

    private val CARD_TYPES_AMONG_CARDS_IN = Regex("""the number of card types among (cards in your opponents' graveyards)""")

    fun condition(text: String): arcanum.api.Condition? = when (text) {
        // znr chunk 03: "you have a full party" (four creatures in your party, CR 700.8c)
        "you have a full party" -> arcanum.api.Condition.Compare(arcanum.api.Value.PartySize(arcanum.api.Players.You), arcanum.api.Comparison.AtLeast,
            arcanum.api.Value.Fixed(4))
        else -> thatPlayerHadAnotherEnter(text)
    }

    // znr chunk 07: "that player had another land enter the battlefield under their control this turn", in a trigger on an object entering: "another"
    // is other than the event's object, "that player" the event's player (its controller, CR 603.4)
    private val THAT_PLAYER_HAD_ANOTHER_ENTER = Regex("""that player had another (.+?) enter the battlefield under their control this turn""")

    private fun thatPlayerHadAnotherEnter(text: String): arcanum.api.Condition? {
        val m = THAT_PLAYER_HAD_ANOTHER_ENTER.matchEntire(text) ?: return null
        val noun = Filters.noun(m.groupValues[1]) ?: return null
        return arcanum.api.Condition.HappenedThisTurn(arcanum.api.EventPattern.ZoneChange(Filters.all(
            arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Is(arcanum.api.Objects.EventObject(arcanum.api.EventRole.After))), noun,
            arcanum.api.ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.Is(arcanum.api.Players.EventPlayer))), to = arcanum.api.Zone.Battlefield),
            atLeast = 1, measure = arcanum.api.Measure.Objects)
    }
}
