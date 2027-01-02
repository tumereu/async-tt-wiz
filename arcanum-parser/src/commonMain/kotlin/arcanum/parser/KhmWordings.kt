package arcanum.parser

import arcanum.api.ObjectFilter

/** Regular expressions of Kaldheim (khm) wordings read in [Sentences]. */
internal object Khm {
    // khm chunk 11: Axgard Armory: "an Aura card and/or an Equipment card" (up to one of each)
    // khm chunk 11: Koll: "it was enchanted or equipped" (a dies trigger's object as it last existed)
    val IT_WAS_ATTACHED = Regex("""it was (enchanted or equipped|equipped or enchanted|enchanted|equipped)""")
    // khm chunk 11: Icebreaker Kraken: "artifacts and creatures target opponent controls don't untap during that player's next untap step."
    val THEY_CONTROL_DONT_UNTAP_DURING_THAT_PLAYERS_NEXT = Regex("""(.+?) target (opponent|player) controls don't untap during (?:that player's|their) next untap step\.""")
    // khm chunk 11: Surtland Flinger: "If the sacrificed creature was a Giant, this creature deals twice that much damage instead."
    val IF_SACRIFICED_WAS_DEALS_TWICE_INSTEAD = Regex("""If the sacrificed (?:creature|permanent) was (.+?), (.+?) deals twice that much damage instead\.""")
    // khm chunk 11: Replicating Ring: 'create eight colorless snow artifact tokens named Replicated Ring with "{T}: Add one mana of any color."'
    val CREATE_N_NAMED_TOKENS_WITH = Regex("""[Cc]reate (\w+) (.+?) tokens named ([A-Z][A-Za-z' ]+) with "(.+)"\.""")
    // khm chunk 11: Kaldring, the Rimestaff
    const val IF_YOU_DO_IT_ENTERS_TAPPED = "If you do, it enters tapped."
    // khm chunk 11: Reckless Crew: "For each of those tokens, you may attach an Equipment you control to it."
    val FOR_EACH_OF_THOSE_TOKENS_MAY_ATTACH = Regex("""For each of those tokens, you may attach an? (.+?) to it\.""")
    // khm chunk 11: Fire Giant's Fury: "<effect on a target>. Whenever it deals combat damage to a player this turn, <sentences>"
    val TARGET_EFFECT_THEN_WHENEVER_IT_DEALS_COMBAT_DAMAGE_THIS_TURN = Regex("""([^.]+?\.) Whenever (?:it|that creature) deals combat damage to a player this turn, (.+)""")
    // khm chunk 11: Tergrid: "an opponent sacrifices a nontoken permanent or discards a permanent card"
    val PLAYER_SACRIFICES_OR_DISCARDS = Regex("""(an opponent|a player|you) (sacrifices? .+?) or (discards? .+)""")
    // khm chunk 11: Tergrid: "you may put that card from a graveyard onto the battlefield under your control" (only from a graveyard)
    val MAY_PUT_THAT_CARD_FROM_A_GRAVEYARD_ONTO_BATTLEFIELD = Regex("""[Yy]ou may put that card from a graveyard onto the battlefield under your control\.""")
    // khm chunk 11: Kardur: "until your next turn, creatures your opponents control attack each combat if able and attack a player other than you if able."
    val UNTIL_NEXT_TURN_ATTACK_EACH_COMBAT_AND_OTHER_THAN_YOU = Regex("""[Uu]ntil your next turn, (.+?) attack each combat if able and attack a player other than you if able\.""")
    // khm chunk 11: Aegar: "a Giant, Wizard, or spell you controlled dealt damage to it this turn"
    val YOU_CONTROLLED_DEALT_DAMAGE_TO_IT_THIS_TURN = Regex("""an? (.+?) you controlled dealt damage to it this turn""")
    val IF_YOU_CONTROLLED_DEALT_DAMAGE_TO_IT_THIS_TURN = Regex("""if (an? [^.]+? you controlled dealt damage to it this turn), (.+)""")
    // khm chunk 11: Burning-Rune Demon
    val MAY_SEARCH_EXACTLY_TWO_DIFFERENT_OPPONENT_CHOOSES = Regex("""[Yy]ou may search your library for exactly (\w+) cards not named (.+?) that have different names\. If you do, reveal those cards\. An opponent chooses one of them\. Put the chosen card into your hand and the other into your graveyard, then shuffle\.""")
    val CARD_AND_OR_CARD = Regex("""an? (.+? card) and/or an? (.+? card)""")
    // khm chunk 01: "Foretelling cards from your hand costs {1} less and can be done on any player's turn." (CR 702.143a, 601.2f)
    val FORETELLING_COSTS_LESS = Regex("""Foretelling cards from your hand costs (\{\d+\}) less( and can be done on any player's turn)?\.""")
    // khm chunk 01: "At the beginning of your upkeep, … This ability triggers only if Quakebringer is on the battlefield or if Quakebringer is in
    // your graveyard and you control a Giant." (CR 113.6, 603.2)
    val TRIGGERS_ONLY_IF_HERE_OR_IN_GRAVEYARD = Regex("""(.+?\.) This ability triggers only if (.+?) is on the battlefield or if (.+?) is in your graveyard and (.+)\.""")
    // khm chunk 01: "you may exile any number of non-Angel creatures you control until this creature leaves the battlefield." (CR 610.3)
    val MAY_EXILE_ANY_NUMBER_UNTIL_LEAVES = Regex("""(?:[Yy]ou may e|[Ee])xile any number of (.+?) until (.+?) leaves the battlefield\.""")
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
    val MAY_SEARCH_PUT_ATTACHED_SHUFFLE = Regex("""[Yy]ou may search your (?:library, hand, and/or graveyard|graveyard, hand, and/or library) for (an? .+?) and put it onto the battlefield attached to (.+?)\. If you search your library this way, shuffle\.""")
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
    // khm chunk 06: "the creature you control gets +1/+0 and gains indestructible until end of turn" (a target named before by its noun)
    val THE_SLOT_GETS_AND_GAINS = Regex("""[Tt]he (.+?) gets ([+-]\d+)/([+-]\d+) and gains ([a-z ,]+) until end of turn\.""")
    // khm chunk 06: Egon: "exile two cards from your graveyard." (CR 609.3)
    val EXILE_N_CARDS_FROM_YOUR_GRAVEYARD = Regex("""[Ee]xile (\w+) cards from your graveyard\.""")
    // khm chunk 06: King Narfi's Betrayal: "Then you may exile a creature or planeswalker card from each graveyard." (CR 404.1, 607.2a)
    val MAY_EXILE_CARD_FROM_EACH_GRAVEYARD = Regex("""(?:Then )?[Yy]ou may exile an? (.+? card) from each graveyard\.""")
    // khm chunk 06: King Narfi's Betrayal: "you may cast spells from among cards exiled with this Saga until end of turn." (CR 607.2a)
    val MAY_CAST_SPELLS_FROM_AMONG_EXILED_WITH_UNTIL_EOT = Regex("""You may cast (?:spells|an? (.+?) spell) from among cards exiled with (.+?)( without paying its mana cost)? until end of turn\.""") // m21 chunk 02: one spell, free
    // khm chunk 06: The Three Seasons: "Choose three cards in each graveyard. Their owners shuffle those cards into their libraries." (CR 400.3, 701.24a)
    // khm chunk 07
    val DEALS_DAMAGE_TO_TARGET_FOR_EACH = Regex("""(.+?) deals (\d+) damage to target (.+?) for each (.+)\.""")
    val CAST_THIS_WAY_EXILE_INSTEAD = Regex("""(.+?\.) If you cast (?:this card|it) this way and it would be put into your graveyard, exile it instead\.""")
    val CHOOSE_CARDS_IN_EACH_GRAVEYARD_OWNERS_SHUFFLE = Regex("""Choose (\w+) cards in each graveyard\. Their owners shuffle those cards into their libraries\.""")
    // khm chunk 08
    val MAY_CAST_FROM_EXILE_OPPONENTS_OWN_WITH_COUNTERS_SNOW = Regex("""You may cast spells from among cards in exile your opponents own with (\S+) counters on them, and you may spend mana from snow sources as though it were mana of any color to cast those spells\.""")
    // khm chunk 08: Ascent of the Worthy: "Until your next turn, all damage that would be dealt to creatures you control is dealt to that creature instead."
    // (reread as "… instead until your next turn."; a redirection, CR 614.1a, 614.9)
    // war chunk 04: Gideon's Sacrifice: "All damage that would be dealt this turn to you and permanents you control is dealt to the chosen permanent
    // instead." (its "(if it's still on the battlefield)" is reminder text)
    val ALL_DAMAGE_DEALT_TO_IS_DEALT_TO_INSTEAD = Regex("""All damage that would be dealt( this turn)? to (.+?) is dealt to (.+?) instead(?: (until your next turn|this turn))?\.""")
    // khm chunk 08: Shackles of Treachery's granted "Whenever this creature deals damage, destroy target Equipment attached to it." (CR 301.5)
    val DESTROY_TARGET_ATTACHED_TO_IT = Regex("""[Dd]estroy target (Equipment|Aura) attached to (it|this creature)\.""")
    // khm chunk 08: Karfell Harbinger: "Spend this mana only to foretell a card from your hand or cast an instant or sorcery spell." (CR 702.143a, 106.6)
    // khm chunk 10: Niko Defies Destiny: "foretell cards or cast spells that have foretell"
    val FORETELL_A_CARD_OR = Regex("""foretell (?:a card from your hand|cards) or (cast .+)""")
    val CAST_SPELLS_THAT_HAVE = Regex("""cast spells (?:that have|with) (\w+)""")
    // khm chunk 08: Valkmira: "If a source an opponent controls would deal damage to you or a permanent you control, prevent 1 of that damage." (CR 615)
    // dom chunk 02: any source and recipient ("If a source would deal damage to equipped creature, prevent 2 of that damage.")
    // rix chunk 03: also "prevent all but 1 of that damage" (Temple Altisaur: of each damage event, all but that much, CR 615.1a)
    val SOURCE_WOULD_DEAL_DAMAGE_PREVENT_N = Regex("""If (an? .+?) would deal (combat )?damage to (.+?), prevent (all but )?(\w+) of that damage(?:, where X is (.+))?\.""")
    // avr chunk 03: Gisela, Blade of Goldnight
    val SOURCE_WOULD_DEAL_DAMAGE_PREVENT_HALF = Regex("""If (an? .+?) would deal (combat )?damage to (.+?), prevent half that damage, rounded (up|down)\.""")
    // khm chunk 08: Valkmira: "counter that spell or ability unless its controller pays {1}." (the spell or ability that targeted, CR 118.12)
    // ogw chunk 02: also "that spell" alone, and any cost ("unless its controller discards a card")
    // akh chunk 04: or plainly, "counter that spell or ability." (CR 701.6a)
    val COUNTER_THAT_SPELL_OR_ABILITY = Regex("""[Cc]ounter that spell(?: or ability)?(?: unless its controller (.+))?\.""")
    // khm chunk 08: Old-Growth Troll: "It's an Aura enchantment with enchant Forest you control and "Enchanted Forest has '{T}: Add {G}{G}' and '…'"" after
    // returning it to the battlefield (CR 303.4f, 205.1a, 613.1d)
    // thb chunk 08a: Bronzehide Lion: '… and "{G}{W}: Enchanted creature gains indestructible until end of turn," and it loses all other abilities.'
    val ITS_AN_AURA_WITH_ENCHANT_AND_QUOTED = Regex("""[Ii]t's an Aura enchantment with (enchant .+?) and "(.+?),?"( and it loses all other abilities)?\.?""")
    val SINGLE_QUOTED = Regex("""'([^']+?)\.?'""")
    // khm chunk 08: Old-Growth Troll's "Enchanted Forest has "{T}: Add {G}{G}." and "…"" (two quoted abilities)
    val ENCHANTED_HAS_TWO_QUOTED = Regex("""Enchanted (land|Forest|Island|Swamp|Mountain|Plains) has "([^"]+)" and "([^"]+)"""")
    // khm chunk 08: The World Tree: "As long as you control six or more lands, lands you control have "{T}: Add one mana of any color."" (CR 611.3a)
    val AS_LONG_AS_LANDS_HAVE_QUOTED = Regex("""As long as (.+?), (lands you control) have "(.+)"""")
    // khm chunk 09: Koma: "Its activated abilities can't be activated this turn." (the object named before; mana abilities too, CR 602.5, 611.2a)
    val ITS_ACTIVATED_ABILITIES_CANT_BE_ACTIVATED = Regex("""(?:Its|Their) activated abilities can't be activated(?: (this turn|until your next turn))?\.""") // m13 chunk 03a: also for good, as a whole sentence
    // khm chunk 09: Open the Omenpaths: "Add two mana of any one color and two mana of any other color." (CR 105.1, 106.1)
    val ADD_MANA_ONE_COLOR_AND_ANOTHER = Regex("""Add (\w+) mana of any one color and (\w+) mana of any other color\.(?: Spend this mana only to (.+)\.)?""")
    // khm chunk 09: Skemfar Shadowsage, Basalt Ravager: "the greatest number of creatures you control that have a creature type in common" (CR 205.3m)
    val GREATEST_NUMBER_THAT_HAVE_TYPE_IN_COMMON = Regex("""the greatest number of (.+?) that have a creature type in common""")
    // khm chunk 09: Waking the Trolls: "If they control fewer lands than you, <effect>." after "Choose target opponent." ("the difference": yours less
    // theirs)
    val IF_THEY_CONTROL_FEWER_THAN_YOU = Regex("""If (?:they control|that player controls) fewer (.+?) than you, (.+)\.""")
    // pcube chunk 05: Sandstone Oracle ("the difference": their cards in hand less yours)
    val CHOOSE_OPPONENT_MORE_CARDS_IN_HAND = Regex("""Choose an opponent\. If that player has more cards in hand than you, (.+)\.""")
    // khm chunk 09: Battle for Bretagard: "Choose any number of artifact tokens and/or creature tokens you control with different names." (CR 201.2)
    val CHOOSE_ANY_NUMBER_WITH_DIFFERENT_NAMES = Regex("""Choose any number of (.+?) with different names\.""")
    // khm chunk 09: Blessing of Frost: "Distribute X +1/+1 counters among any number of creatures you control" (no targets, CR 608.2d)
    val DISTRIBUTE_AMONG_ANY_NUMBER_CHOSEN = Regex("""[Dd]istribute (X|\w+) (\S+) counters among any number of (?!target )(.+?)\.""")
    // khm chunk 09: Sarulf: "you may remove all of them. If you do, <effect>." after "if Sarulf has one or more +1/+1 counters on it" (CR 603.4)
    val MAY_REMOVE_ALL_OF_THEM_IF_YOU_DO = Regex("""[Yy]ou may remove all of them\. If you do, (.+)\.""")
    // khm chunk 09: Sarulf: "with mana value less than or equal to the number of counters removed this way"
    val WITH_MANA_VALUE_AT_MOST_REMOVED = Regex("""(.+?) with mana value less than or equal to the number of counters removed this way""")
    // khm chunk 09: Littjara Mirrorlake: "Create a token that's a copy of target creature you control, except it enters with an additional +1/+1
    // counter on it." (counters it enters with, CR 707.9b, 614.1c)
    val COPY_OF_TARGET_EXCEPT_ENTERS_WITH_ADDITIONAL = Regex("""Create a token that's a copy of target (.+?), except it enters with (an|a|\w+) additional (\S+) counters? on it\.""")
    // khm chunk 09: Svella: "Look at the top four cards of your library. You may cast a spell from among them without paying its mana cost. Put the
    // rest on the bottom of your library in a random order." (CR 601.2, 608.2g)
    val LOOK_MAY_CAST_ONE_FREE_REST_BOTTOM = Regex("""[Ll]ook at the top (\w+) cards of your library\. You may cast (a spell|an? .+? spell) from among them without paying its mana cost\. Put the rest on the bottom of your library in a random order\.""")
    // khm chunk 09: Cinderheart Giant: "it deals 7 damage to a creature an opponent controls chosen at random." (no target, CR 608.2d)
    val DEALS_DAMAGE_TO_ONE_AT_RANDOM = Regex("""(.+?) deals (\d+) damage to an? (?!target )(.+?) chosen at random\.""")
    // khm chunk 09: The Raven's Warning: "look at that player's hand" in a combat damage trigger (the player dealt damage)
    val LOOK_AT_THAT_PLAYERS_HAND = Regex("""[Ll]ook at that player's hand\.?""")
    // khm chunk 09: Fall of the Impostor: "Exile a creature with the greatest power among creatures target opponent controls." (you choose among
    // the tied ones, CR 608.2d)
    val EXILE_GREATEST_AMONG_TARGET_CONTROLS = Regex("""Exile an? (.+?) with the greatest (power|mana value) among (.+?) target (opponent|player) controls\.""")
    // khm chunk 10: Tyrite Sanctum: "Target legendary creature becomes a God in addition to its other types."
    val TARGET_BECOMES_SUBTYPE_IN_ADDITION = Regex("""[Tt]arget (.+?) becomes an? ([A-Z]\w+) in addition to its other types\.""")
    // khm chunk 10: The Bears of Littjara: "Any number of target Shapeshifter creatures you control have base power and toughness 4/4."
    val TARGETS_HAVE_BASE_PT = Regex("""(Any number of|Up to (\w+)|) ?[Tt]arget (.+?) (?:have|has) base power and toughness (\d+)/(\d+)\.""")
    // khm chunk 10: The Bears of Littjara: "Choose up to one target creature or planeswalker. Each creature with power 4 or greater you control deals
    // damage equal to its power to that permanent."
    val CHOOSE_UP_TO_ONE_TARGET_THEN_TO_THAT = Regex("""Choose up to one target (.+?)\. (.+?) to that (?:permanent|creature|planeswalker)\.""")
    // khm chunk 10: Absorb Identity: "You may have Shapeshifters you control become copies of that creature until end of turn."
    val MAY_HAVE_BECOME_COPIES_OF_THAT_UNTIL_EOT = Regex("""You may have (.+?) become copies of that (creature|card) until end of turn\.""") // ogw chunk 02: "that card"
    // khm chunk 10: Kaya the Inexorable's emblem: "you may cast a legendary spell from your hand, from your graveyard, or from among cards you own in
    // exile without paying its mana cost."
    val MAY_CAST_FROM_ZONES_FREE = Regex("""[Yy]ou may cast an? (.+?) spell from (.+?) without paying its mana cost\.""")
    val FROM_ZONES_SPLIT = Regex(""",? or from |, from """)
    // khm chunk 10: Dream Devourer: "Each nonland card in your hand without foretell has foretell. Its foretell cost is equal to its mana cost reduced
    // by {2}."
    // khm fixes: Tibalt's Trickery: "Counter target spell. Choose 1, 2, or 3 at random. Its controller mills that many cards, then exiles cards from the
    // top of their library until they exile a nonland card with a different name than that spell. They may cast that card without paying its mana
    // cost. Then they put the exiled cards on the bottom of their library in a random order."
    // khm fixes: Valki, "Each opponent reveals their hand. For each opponent, exile a creature card they revealed this way until Valki leaves the
    // battlefield."
    val EACH_OPPONENT_REVEALS_FOR_EACH_EXILE_UNTIL = Regex("""Each opponent reveals their hand\. For each opponent, exile an? (.+?) they revealed this way until (.+?) leaves the battlefield\.""")
    // khm fixes: Valki, "Choose a creature card exiled with Valki with mana value X. Valki becomes a copy of that card."
    val CHOOSE_THEN_BECOMES_COPY_OF_THAT_CARD = Regex("""(Choose an? .+?\.) (.+?) becomes a copy of that card\.""")
    val COUNTER_RANDOM_MILL_EXILE_UNTIL_MAY_CAST_REST_BOTTOM = Regex("""(Counter target spell\.) Choose ((?:\d+, )+)or (\d+) at random\. Its controller mills that many cards, then exiles cards from the top of their library until they exile (an? .+?) with a different name than that spell\. They may cast that card without paying its mana cost\. Then they put the exiled cards on the bottom of their library in a random order\.""")
    // khm fixes: Cosima, God of the Voyage: "you may exile Cosima. If you do, it gains "<ability>"" (the exiled card gains it for as long as it is
    // that object, CR 400.7, 611.2c)
    val MAY_EXILE_SELF_IT_GAINS_QUOTED = Regex("""You may exile (.+?)\. If you do, it gains "(.+)"""")
    // khm fixes: Cosima's gained ability: "you may put a voyage counter on it. If you don't, return Cosima to the battlefield with X +1/+1 counters
    // on it and draw X cards, where X is the number of voyage counters on it."
    val MAY_COUNTER_ON_IT_ELSE_RETURN_WITH_X_DRAW_X = Regex("""You may put an? (\w+) counter on it\. If you don't, return (.+?) to the battlefield with X \+1/\+1 counters on it and draw X cards(?:, where X is the number of \1 counters on it)?\.""")
    // khm fixes: The Omenkeel: "that player exiles that many cards from the top of their library. You may play lands from among those cards for as
    // long as they remain exiled."
    val THAT_PLAYER_EXILES_THAT_MANY_MAY_PLAY_LANDS = Regex("""(That player) exiles that many cards from the top of their library\. You may play lands from among those cards for as long as they remain exiled\.""")
    val CARDS_IN_HAND_WITHOUT_HAVE_FORETELL_LESS = Regex("""Each (.+?) in your hand without foretell has foretell\. Its foretell cost is equal to its mana cost reduced by (\{\d+\})\.""")
}

/** Nouns of Kaldheim (khm) wordings read in [Filters.noun]. */
internal object KhmPhrases {
    // khm chunk 10: Narfi: "snow and Zombie creatures you control" (each creature that is snow, a Zombie, or both, CR 205.4a, 205.3m)
    private val SNOW_AND_SUBTYPE = Regex("""snow and ([A-Z][\w-]*) ((?:creatures|permanents)\b.*)""")
    // khm chunk 10: Crippling Fear: "creatures that aren't of the chosen type" (read as "of the chosen type", negated)
    private val THAT_ARENT_OF_THE_CHOSEN_TYPE = Regex("""(.+?) that (?:aren't|isn't) of the chosen type""")

    // khm chunk 10: Weathered Runestone: "nonland permanent cards in graveyards and libraries" (a card in either zone)
    private val IN_GRAVEYARDS_AND_LIBRARIES = Regex("""(.+?) in graveyards and libraries""")

    // khm chunk 11: Frostpyre Arcanist: "instant or sorcery card with the same name as a card in your graveyard" (CR 201.2)
    private val WITH_SAME_NAME_AS = Regex("""(.+?) with the same name as an? (.+)""")
    // khm chunk 11: Pyre of Heroes: "creature card that shares a creature type with the sacrificed creature and has mana value equal to 1 plus that
    // creature's mana value" (the sacrificed creature as it last existed, CR 608.2h, 205.3d)
    private val SHARES_TYPE_WITH_SACRIFICED_AND_MV_PLUS = Regex("""(.+?) that shares a creature type with the sacrificed (\w+) and has mana value equal to (\d+) plus that \w+'s mana value""")

    // khm chunk 17: Resplendent Marshal: "creature you control other than this creature that shares a creature type with the exiled card"
    private val SHARES_TYPE_WITH_THE_EXILED_CARD = Regex("""(.+?) that shares an? (creature type|color|card type) with the exiled card""")

    fun noun(phrase: String): ObjectFilter? {
        SHARES_TYPE_WITH_THE_EXILED_CARD.matchEntire(phrase)?.let { m ->
            val quality = when (m.groupValues[2]) {
                "creature type" -> arcanum.api.SharedQuality.CreatureType
                "color" -> arcanum.api.SharedQuality.Color
                else -> arcanum.api.SharedQuality.CardType
            }
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.Shares(quality, arcanum.api.Objects.Bound("exiled")))
        }
        WITH_SAME_NAME_AS.matchEntire(phrase)?.let { m ->
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.SameNameAs(arcanum.api.Objects.Each(Filters.noun(m.groupValues[2]) ?: return null)))
        }
        SHARES_TYPE_WITH_SACRIFICED_AND_MV_PLUS.matchEntire(phrase)?.let { m ->
            val sacrificed = arcanum.api.Objects.Bound(SACRIFICED)
            val manaValue = arcanum.api.Value.Of(arcanum.api.NumericProperty.ManaValue, sacrificed, arcanum.api.Combine.Single)
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.Shares(arcanum.api.SharedQuality.CreatureType, sacrificed),
                ObjectFilter.ManaValue(arcanum.api.Comparison.Equal, arcanum.api.Value.Sum(listOf(arcanum.api.Value.Fixed(m.groupValues[3].toInt()), manaValue))))
        }
        IN_GRAVEYARDS_AND_LIBRARIES.matchEntire(phrase)?.let { m ->
            val inGraveyards = Filters.noun("${m.groupValues[1]} in graveyards") as? ObjectFilter.And ?: return null
            val graveyard = ObjectFilter.InZone(arcanum.api.Zone.Graveyard)
            if (graveyard !in inGraveyards.all) return null
            return ObjectFilter.And(inGraveyards.all.map { if (it == graveyard) ObjectFilter.Or(listOf(graveyard, ObjectFilter.InZone(arcanum.api.Zone.Library))) else it })
        }
        SNOW_AND_SUBTYPE.matchEntire(phrase)?.takeIf { it.groupValues[1] in RulesWords.subtypes }?.let { m ->
            return Filters.all(Filters.noun(m.groupValues[2]) ?: return null,
                ObjectFilter.Or(listOf(ObjectFilter.Super(arcanum.api.Supertype.Snow), ObjectFilter.Sub(arcanum.api.Subtype(m.groupValues[1])))))
        }
        THAT_ARENT_OF_THE_CHOSEN_TYPE.matchEntire(phrase)?.let { m ->
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.Sub(arcanum.api.SubtypeRef.Remembered("type"))))
        }
        return null
    }
}
