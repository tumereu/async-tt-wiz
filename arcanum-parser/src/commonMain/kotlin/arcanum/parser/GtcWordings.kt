package arcanum.parser

/** Regular expressions of the Gatecrash (gtc) and Dragon's Maze (dgm) wordings read in [Sentences]. */
internal object Gtc {
    // gtc chunk 01: "[subject] gain(s) …/get(s) …/can't … until end of turn and … this turn."
    val TIMED_PREDICATES = Regex("""(.+?) ((?:gains?|gets?|can't|can|loses?) .+ (?:until end of turn|this turn)(?: as though it didn't have defender)?)\.""")
    // dmu chunk 05: also a list ("gains haste, can attack as though it didn't have defender, and assigns combat damage …")
    val PREDICATE_AND = Regex(""",? and (?=(?:gains?|gets?|can't|can|loses?|assigns|becomes) )|, (?=(?:gains?|gets?|can't|can|loses?|assigns|becomes) )""")
    val TIMING = Regex("""(.+?) (?:until end of turn|this turn)( as though it didn't have defender)?""")
    val GAIN_KEYWORDS = Regex("""gains? (.+)""")
    val LOSE_KEYWORD = Regex("""loses? ([a-z]+(?: [a-z]+)?)""") // mkm chunk 09
    // lci chunk 04: also "gets an additional +2/+2" (one more modification of its own, CR 613.4c)
    val GET_PT = Regex("""gets? (?:an additional )?([+-](?:\d+|X))/([+-](?:\d+|X))""")
    val CANT_BE_BLOCKED_BY = Regex("""can't be blocked by (.+)""")
    // thb chunk 08b: Serpent of Yawning Depths, "can't be blocked except by Krakens, Leviathans, Octopuses, and Serpents"
    val CANT_BE_BLOCKED_EXCEPT_BY = Regex("""can't be blocked except by (.+)""")
    val CAN_BLOCK_ONLY = Regex("""can block only (.+)""")

    // one-shot effects
    val REGENERATE = Regex("""Regenerate (.+)\.""")
    // m21 chunk 03b: also "… dealt this turn to Dogs you control" (the duration first)
    // jou chunk 05: also "to this creature by target creature this turn" (the source before the duration)
    val PREVENT_ALL_DAMAGE_TO = Regex("""Prevent all (combat )?damage that would be dealt (?:to (.+?)(?: by (target [^.]+?))? this turn(?: by (.+))?|this turn to (.+))\.""")
    // iko chunk 06b: also all damage, "Prevent all damage that would be dealt this turn by creatures your opponents control."
    val PREVENT_ALL_COMBAT_DAMAGE_BY = Regex("""Prevent all (combat )?damage that would be dealt (?:this turn by (.+)|by (.+) this turn)\.""") // m15 chunk 04: "by ... this turn"
    val RETURN_ALL_TO_HAND = Regex("""Return all (.+) to their owners?'s? hands?\.""")
    val EXILE_ALL = Regex("""Exile all (.+)\.""")
    val DRAW_CARDS_EQUAL_TO = Regex("""Draw cards equal to (.+)\.""")
    // vcube chunk 07: also "Untap X target lands."
    val TAP_X_TARGETS = Regex("""(Tap|Untap) X target (.+)\.""")
    // vow chunk 08: also "Target creature doesn't untap during its controller's next untap step."
    // akh chunk 03: also "Up to three target lands don't untap during their controller's next untap step."; aer chunk 02, emn chunk 03: "That land"
    val DOESNT_UNTAP_NEXT = Regex("""(That creature|That permanent|That land|The chosen creature|It|Those creatures|They|[Tt]arget [a-z]+(?: [a-z]+)*?|Up to (\w+) target ([a-z]+(?: [a-z]+)*?)) (?:doesn't|don't) untap during (?:its|their) (?:controller's next untap step|controllers' next untap steps)\.""")
    val CONTROLLER_CREATES = Regex("""(?:That creature's|Its) (controller|owner) creates (.+)\.""")
    val MOVE_COUNTER = Regex("""Move (a|an|one|two|all) (?:(\S+) )?counters? from (.+) onto (.+)\.""") // mh3 chunk 11: "a counter" (any kind); iko chunk 05b: "all counters"
    val PUT_ON_TOP = Regex("""Put ((?:up to one )?target .+) on top of its owner's library\.""") // rna chunk 07a: up to one
    val REVEAL_UNTIL_INTO_GRAVEYARD = Regex("""(Target player|target player|Each opponent|each opponent|That player|that player) reveals cards from the top of their library until they reveal (a|an|X|two|three|four|five) (.+?) cards?, then puts (?:those cards|all cards revealed this way) into their graveyard\.""")
    val ITS_CONTROLLER_LOSES = Regex("""Its controller loses (\d+) life\.""")
    val ADD_ADDITIONAL = Regex("""Add an additional (\{.\})\.""")
    val TARGET_PLAYER_SACRIFICES = Regex("""(Target player|Target opponent|That player) sacrifices (?!all )(.+?)(?: of their choice)?(?:, then gains life equal to that creature's (toughness))?\.""") // inr chunk 09: the player chooses either way, CR 701.21a
    val ITS_CONTROLLER_MILLS_EQUAL = Regex("""Its controller mills cards equal to that creature's (power|toughness)\.""")
    val EXILE_TOP_THEN_PUT_ONTO_BATTLEFIELD = Regex("""Exile the top (\w+) cards of (that player's|your) library, then put an? (.+?) card from among them onto the battlefield under your control\.""")
    val REMOVE_A_COUNTER_FROM = Regex("""Remove a counter from (target .+)\.""")
    val PLAYER_ACTIONS = Regex("""(Target player) ((?:[^,]+, )+)then (.+)\.""")
    // inr chunk 09: that permanent; neo chunk 07: also "Tap that creature."
    val UNTAP_THAT = Regex("""(Untap|Tap) (that creature|that permanent|those creatures)\.""")
    val DEALS_N_DAMAGE = Regex("""(.+?) deals (\d+|X) damage to (.+)\.""")
    val DEALS_DAMAGE_TO_EQUAL = Regex("""(.+?) deals damage to (.+?) equal to (.+)\.""")
    val DEALS_DAMAGE_SAME_NAME = Regex("""(.+?) deals (\d+) damage to target (.+?) and each other (.+?) with the same name as that \w+\.""")
    val GAIN_CONTROL_OF_ALL = Regex("""Gain control of all (.+)\.""")
    // afr chunk 10: also "Up to one target creature blocks it this combat if able." (the attacker of the event)
    // iko chunk 01: also "Up to one other target creature blocks it this turn if able."
    val BLOCKS_IF_ABLE = Regex("""((?:[Uu]p to one (?:other )?)?[Tt]arget .+?|That creature) (blocks|attacks or blocks|attacks)( that \w+| it| this creature| you)? this (turn|combat) if able\.""")
    // ktk chunk 05r: also "Put two +1/+1 counters on …"
    val PUT_COUNTER_AND_UNTAP = Regex("""Put (\w+) (\S+) counters? on (target .+?) and untap it\.""")
    val PUT_COUNTER_ON_ATTACHED = Regex("""Put an? (\S+) counter on (?:enchanted|equipped) creature\.""")
    val CHOOSE_TARGET = Regex("""Choose target (.+)\.""")
    val GAIN_LIFE_POWER_PLUS_TOUGHNESS = Regex("""You gain life equal to that creature's power plus its toughness\.""")

    val REVEALS_THAT_MANY_FROM_HAND = Regex("""Target opponent reveals that many cards from their hand\.""")
    // mid chunk 02: also "Until your next turn, each …"
    val THIS_TURN_ENTERS_WITH_ADDITIONAL = Regex("""(This turn|Until your next turn), each (.+) enters with an additional (\S+) counter on it\.""")
    val MOVE_ANY_NUMBER_OF_COUNTERS = Regex("""Move (any number of|an?) (\S+) counters? from target (.+?) onto another target (.+?) with the same controller\.""") // rvr chunk 04: a
    val REMOVE_COUNTERS_COST = Regex("""Remove (one or more|a|an|\w+) (\S+) counters? from (.+)""")
    val ADD_MANA_FOR_EACH_COUNTER = Regex("""Add (\{.\} for each \S+ counter on .+)\.""")
    val MANA_FOR_EACH_COUNTER = Regex("""(\{.\}) for each (\S+) counter on (.+)""")

    val STILL_A = Regex("""(?:It's|He's|She's) still an? (?:[A-Z]\w+ )?(?:land|planeswalker|artifact)\.""")
    val CHOOSE_KEYWORD = Regex("""Choose ([a-z ]+(?:, [a-z ]+)*,? or [a-z ]+)\.""")
    val GAIN_THAT_ABILITY = Regex("""(.+) gain that ability until end of turn\.""")
    // rvr chunk 03: also "Until your next turn, "; mom chunk 07: also "… until your next turn" (Wrenn and Realmbreaker)
    val BECOMES = Regex("""(Until end of turn, |Until your next turn, )?(.+?) becomes (an? .+?)(?: and gains (.+?))?( until end of turn| until your next turn)?( and can't be blocked this turn)?\.""")
    val BECOMES_DESCRIPTION = Regex("""an? (?:legendary )?(?:(\d+|X)/(\d+|X) )?(?:((?:white|blue|black|red|green)(?: and (?:white|blue|black|red|green))?) )?((?:[A-Z][a-z]+ )*)(artifact creature|creature)(?: with (.+))?""")
    val PT_EACH_EQUAL = Regex("""power and toughness each equal to (.+)""")
    val COUNTERS_ON_SELF = Regex("""the number of (\S+) counters on (?:him|her|it|this creature|this permanent)""")
    val PUT_COUNTER_FOR_EACH = Regex("""Put an? (\S+) counter on (.+?) for each (.+)\.""")
    val TARGET_OPPONENT_CONTROLS = Regex("""(.+) target opponent controls""")
    // mkm fix: "For each other player" is every player but you, not only opponents (a teammate is another player, CR 102.3, 810)
    val FOR_EACH_OPPONENT = Regex("""For each (opponent|other player), (.+)""")
    val PRIMORDIAL_EXILE_GAIN_LIFE = Regex("""exile up to one target (.+?) that player controls and that player gains life equal to its power\.""")
    val PRIMORDIAL_CAST = Regex("""you may cast up to one target (.+?) from that player's graveyard without paying its mana cost\.""")
    val PRIMORDIAL_PUT_ONTO_BATTLEFIELD = Regex("""you may put up to one target (.+?) from that player's graveyard onto the battlefield under your control\.""")
    // trk chunk 11: "… that player controls with mana value 3 or less until end of turn"
    val PRIMORDIAL_GAIN_CONTROL = Regex("""gain control of up to one target (.+?) that player controls( with .+?)? until end of turn\.""")
    val PRIMORDIAL_DESTROY = Regex("""destroy target (.+?) that player controls\.""")
    val SEARCH_UP_TO_X_DESTROYED = Regex("""Search your library for up to X (.+?) cards?, where X is the number of permanents destroyed this way, put those cards onto the battlefield tapped, then shuffle\.""")

    val YOUR_NTH_SPELL_EACH_TURN = Regex("""you cast your (\w+) (?:(.+?) )?spell (?:each|in a) turn""") // xln chunk 03: "your third spell in a turn"
    val GETS_FOR_EACH_BLOCKED = Regex("""It gets \+(\d+)/\+(\d+) until end of turn for each creature it's blocking\.""")

    val SHUFFLE_SELF_AND_TARGETS = Regex("""Shuffle (.+?) and up to (\w+) target (.+?) from a single graveyard into their owners' libraries\.""")

    val PLAYERS_DEALT_DAMAGE_CANT_CAST = Regex("""Players dealt damage this way can't cast (.+?) spells this turn\.""")
    // afr chunk 10: also "Return all cards exiled with this artifact to their owner's hand."
    // afr chunk 11: also "… to their owner's hand and you lose that much life."
    val RETURN_A_CARD_EXILED_WITH = Regex("""Return (a card|all cards) exiled with (.+?) to (?:its|their) owner's hand( and you lose that much life)?\.""")
    // khm chunk 07: also "Put all cards of the chosen type revealed this way into your hand and the rest on the bottom of your library in any order."
    // war chunk 05: also "from among them" (Tamiyo, Collector of Tales)
    val PUT_REVEALED_INTO_HAND_REST_GRAVEYARD = Regex("""Put all (.+?) (?:revealed this way|from among them) into your hand and the rest (into your graveyard|on the bottom of your library in any order)\.""")
    val SELF_GAINS_PROTECTION_OF_CHOICE = Regex("""(.+) gains protection from the color of your choice until end of turn\.""")
    // ogw chunk 01: also of several tokens ("They have …", "Those tokens have …")
    val IT_HAS_QUOTED = Regex("""(?:It has|They have|The tokens have|Those tokens have) (?:([a-z][a-z ,]*?),? and )?"(.+)"\.?""") // pcube chunk 02: keywords first
    val RETURN_A_CARD_NAMED = Regex("""Return a card named (.+) from your graveyard to the battlefield\.""")
    val LOOK_AT_TOP_OF_TARGET_PLAYERS = Regex("""Look at the top (\w+) cards of target player's library\. Put one back and the rest into that player's graveyard\.""")
    val RETURN_THEN_THAT_PLAYER_DISCARDS = Regex("""Return target (.+?) to its owner's hand, then that player discards a card\.""")
    val IF_ITS_A_MAY_REVEAL_INTO_HAND = Regex("""If it's an? (.+?), you may reveal it and put it into your hand\.""")
    val FIGHTS_ANOTHER_TARGET = Regex("""Target (.+?) fights another target (.+)\.""")
    // woe chunk 07: also "up to one target …"
    val THAT_CREATURE_FIGHTS_TARGET = Regex("""That creature fights (up to one )?target (.+)\.""")
    val WHENEVER_THIS_TURN = Regex("""Whenever (.+?) this turn, (.+)""")
    val MAY_BECOME_COPY_EXCEPT = Regex("""You may have (.+?) become a copy of that card, except (.+)\.""")
    val BECOMES_COPY_OF_TARGET_EXCEPT = Regex("""(.+?) becomes a copy of target (.+?), except (.+)\.""")
    val CREATE_X_TOKEN_THAT_SPELL = Regex("""(Create an X/X .+? token), where X is that spell's mana value\.""")
    val RETURN_TARGET_AND_AURAS = Regex("""Return (another )?target (.+?) and (?:all|each) (.+?) attached to it to their (?:owner's hand|owners' hands)\.""") // mh3 chunk 12: another; m20 chunk 03b: each, owners' hands
    val DESTROY_AND_LOSE_LIFE_EQUAL = Regex("""Destroy target (.+?) and you lose life equal to its (power|toughness)\.""")
    val ITS_CONTROLLER_MILLS = Regex("""Its controller mills (\w+) cards\.""")
    val SEARCH_N_AND_REVEAL = Regex("""Search your library for (\w+) (.+?) cards and reveal them\.""")
    val IF_DIFFERENT_NAMES_RANDOM_INTO_HAND = Regex("""If you reveal (\w+) cards with different names, choose one of them at random and put that card into your hand\.""")
    // snc chunk 05: also "{7}: Hold for Ransom's controller sacrifices it and draws a card." (granted by an Aura: its controller sacrifices it)
    val AURAS_CONTROLLER_SACRIFICES_DRAWS = Regex("""(.+?)'s controller sacrifices it(?:, then| and) draws (\w+) cards?\.""")
    val IF_ITS_A_MAY_CAST_FREE = Regex("""If it's an? (.+?), you may cast it without paying its mana cost\.""")
    val IF_ITS_A_MAY_PUT_AND_RETURN_SELF = Regex("""If it's an? (.+?), you may put it onto the battlefield and return (.+?) to its owner's hand\.""")
    val HAVE_BASE_PT_UNTIL_EOT = Regex("""(.+) have base power and toughness (X|\d+)/(X|\d+) until end of turn\.""")
    val DEALS_THAT_MUCH_DAMAGE = Regex("""(.+?) deals that much damage to (.+)\.""")
    val EXCEPT_NAME_IS = Regex("""its name is (.+?), (?=it's|and it has|it has)""")
    val EXCEPT_IT_HAS = Regex("""(?:and )?it has (.+)$""")

    val LOSES_THAT_MUCH_LIFE = Regex("""(Each opponent|Target player|You) loses? that much life\.""")
    val MAY_EXILE_RETURN_NEXT_UPKEEP = Regex("""You may exile (.+?)\. If you do, return it to the battlefield under its owner's control at the beginning of your next upkeep\.""")
    val ONLY_OPPONENTS_MAY_ACTIVATE = Regex(""" ?Only your opponents may activate this ability( and only as a sorcery)?\.""") // stx chunk 06: and only as a sorcery
    val ABILITY_OF_IS_ACTIVATED_NOT_MANA = Regex("""an ability of (.+) is activated, if it isn't a mana ability""")

    val LOOK_REVEAL_UP_TO_BOTTOM = Regex("""Look at the top (\w+) cards of your library\. You may reveal up to (\w+) (.+?) cards from among them and put the revealed cards into your hand\. Put the rest on the bottom of your library in any order\.""")
    val EXILE_ALL_FROM_TARGET_PLAYERS_GRAVEYARD = Regex("""Exile all (.+?) cards from target player's graveyard\.""")
    val GAIN_LIFE_FOR_EACH_EXILED = Regex("""You gain (\d+) life for each card exiled this way\.""")
    val LOSES_LIFE_THEN_REVEALS_RANDOM = Regex("""Target opponent loses (\d+) life, then reveals a card at random from their hand\.""")
    val DEALS_N_AND_N = Regex("""(.+?) deals (\d+) damage to (target .+?) and (\d+) damage to ((?:up to one )?target .+)\.""") // rvr chunk 04: up to one
    // mid chunk 02: also "Another target … fights target …"
    val TARGET_FIGHTS_TARGET = Regex("""(Another target|Target) (.+?) fights target (.+)\.""")
    val DEALS_DAMAGE_EQUAL_DISCARDED_TO_THAT = Regex("""(.+?) deals damage equal to the discarded card's mana value to that permanent or player\.""")
    val ATTACKS_OR_BLOCKS_AND_CANT = Regex("""Up to one target creature attacks or blocks this combat if able and up to one target creature can't attack or block this combat\.""")
    val IF_ITS_A_PUT_ONTO_BATTLEFIELD_OTHERWISE_HAND = Regex("""If it's an? (.+?), put it onto the battlefield\. Otherwise, put it into your hand\.""")
    val EACH_OPPONENT_LOSES_TWO_TIMES_X = Regex("""Each opponent loses two times X life\.""")
    val UNTIL_EOT_BECOMES_WITH_BASE = Regex("""Until end of turn, (target|each) (.+?) (becomes .+|loses all abilities and becomes .+)\.""")
    val BECOMES_COLOR_TYPE_BASE = Regex("""becomes an? ((?:white|blue|black|red|green)(?: and (?:white|blue|black|red|green))?) ([A-Z]\w+(?: [A-Z]\w+)*) with base power and toughness (\d+)/(\d+)""") // dtk chunk 08a: several subtypes
    val THAT_CREATURE_GETS_MINUS_FOR_EACH = Regex("""That creature gets (?:an additional )?-(\d+)/-(\d+) until end of turn for each (.+?) card in your graveyard\.""")
    val MAY_SWITCH_PT = Regex("""You may switch (.+?)'s power and toughness until end of turn\.""")
    val PUT_N_COUNTERS_ON_ATTACHED = Regex("""Put (two|three|four) (\S+) counters on enchanted creature\.""")
    val RETURN_AT_NEXT_COMBAT_WITH_HASTE = Regex("""At the beginning of the next combat, return those cards to the battlefield under their owner's control and those creatures gain haste until end of turn\.""")
    val EXILE_ALL_POSTBIND = Regex("""Exile all (creatures you control)\.""")
    // mid fixes: also "Your life total becomes 3."; xln chunk 02: also "Target player's life total becomes 1."
    // m13 chunk 03a: also "Each player's life total becomes 1."
    val LIFE_TOTAL_BECOMES = Regex("""(That player's|Your|Target player's|Target opponent's|Each player's|Each opponent's) life total becomes (\d+)\.""")
    val ASSIGNS_NO_COMBAT_DAMAGE = Regex("""(.+) assigns no combat damage this combat\.""")
    val DEALS_DAMAGE_EQUAL_POWER_RETURNED = Regex("""(.+?) deals damage to (any target) equal to the power of the card returned this way\.""")
    val NEXT_FIRST_MAIN_ADD_X = Regex("""At the beginning of your next first main phase, add X mana in any combination of colors, where X is that spell's mana value\.""")
    val FLIP_COINS_EXTRA_TURNS = Regex("""Flip (\w+) coins\. Take an extra turn after this one for each coin that comes up heads\.""")
    val CHOOSE_UP_TO_X_FROM_IT_EXILE = Regex("""You choose up to X (.+?) cards from it and exile them\.""")
    val FIGHTS_TARGET_AT_RANDOM = Regex("""(.+?) fights target (.+?) chosen at random\.""")
    // dom chunk 03: also "Until your next turn, creatures you control gain "{T}: Add one mana of any color.""
    val UNTIL_EOT_GAIN_QUOTED = Regex("""Until (end of turn|your next turn), (.+?) gain "(.+)"\.?""")
    val CREATE_TOKENS_LIST = Regex("""Create (an? .+ token(?: with [a-z ]+)?(?:,? (?:and )?an? .+ token(?: with [a-z ]+)?)+)\.""")
    val DOUBLE_COUNTERS_ON_TARGET = Regex("""Double the number of each kind of counter on target (.+)\.""")
    val ALL_ABLE_TO_BLOCK_DO_SO = Regex("""All creatures able to block (?:target (.+?)|(it)) this turn do so\.""") // m19 chunk 01: it
    val EACH_PLAYER_SACRIFICES_LIST = Regex("""Each (player|opponent) sacrifices (.+?) of their choice\.""") // aer chunk 02: each opponent
    val PUT_X_COUNTERS_POWER_OF_EXILED = Regex("""Put X (\S+) counters on target (.+?), where X is the power of the card you exiled\.""")
    // grn chunk 03: also "… to target player." (Gravitic Punch; a player, opponent, or player-or-planeswalker/battle target as [gtcRecipients] reads it)
    val TARGET_DEALS_DAMAGE_EQUAL_POWER = Regex("""Target (.+?) deals damage equal to its power to (any (?:other )?target|target (?:player|opponent)(?: or (?:planeswalker|battle))?)\.""")
    // hou chunk 04: also "from it", "from that creature" and from this object ("target" kept in the second group)
    val REMOVE_ALL_COUNTERS_FROM_TARGET = Regex("""Remove all (\S+) counters from (.+)\.""")
    val UNTAP_EACH = Regex("""Untap each (.+)\.""")
    val TARGET_PLAYER_DRAWS_AND_LOSES = Regex("""Target player draws (\w+) cards and loses (\d+) life\.""")
    // rvr chunk 03: also "the number of cards that player owns in exile"
    val DEALS_DAMAGE_TO_PLAYER_EQUAL_HAND = Regex("""(.+?) deals damage to target player equal to the number of cards (in that player's hand|that player owns in exile)\.""")
    val WIN_IF_DIFFERENT_NAMES = Regex("""If you control (\w+) or more (\w+)s with different names, you win the game\.""")
    val PUT_ALL_EXILED_WITH_ON_BOTTOM = Regex("""They put all cards exiled with (.+?) on the bottom of their library in a random order\.""")
    val WOULD_DRAW_WHILE_NO_CARDS = Regex("""If you would draw a card while you have no cards in hand, instead (.+)\.""")
    val AS_LONG_AS_LIFE = Regex("""As long as you have (\d+) or more life and an opponent has (\d+) or less life, (.+?) ((?:gets|has) .+)\.""")
    /** "Spells with the chosen name you cast cost {2} less to cast.", "Spells with the chosen name cost {3} more to cast." (mh3: anyone's),
     * "Spells your opponents cast with the chosen name cost {2} more to cast." (dmu chunk 05),
     * "Spells with the chosen name enchanted player casts cost {2} more to cast." (mid chunk 05) */
    val CHOSEN_NAME_COSTS_LESS = Regex("""Spells (?:with the chosen name( you cast| enchanted player casts)?|(your opponents) cast with the chosen name) cost (\{\d+\}) (less|more) to cast\.""")
    val PREVENT_ALL_DAMAGE_TO_STATIC = Regex("""Prevent all damage that would be dealt to (.+)\.""")
    val CAN_ONLY_ATTACK_ALONE = Regex("""(.+) can only attack alone\.""")
    val ENTER_AS_COPY_EXCEPT_HAS_QUOTED = Regex("""You may have (.+?) enter as a copy of (?:any|an?) (.+?), except it has "(.+)"\.?""")
    // inr chunk 09: madness; otj fixes: plot, "The top card of your library has plot."; mh3 chunk 07: emerge
    val CARDS_HAVE_SCAVENGE = Regex("""(Each .+?|The top card of your library) has (scavenge|madness|plot|emerge)\. The \2 cost is equal to its mana cost\.""")
    // hou chunk 04: also "this creature attacks and isn't blocked" (whatever it attacks, CR 509.3g)
    val ATTACKS_A_PLAYER_AND_ISNT_BLOCKED = Regex("""(.+) attacks( a player)? and isn't blocked""")
    val A_CREATURE_BLOCKS = Regex("""an? (.+) blocks""")
    val PLAYER_CASTS_FROM_HAND = Regex("""a player casts a spell from their hand""")
    // mid chunk 10: also "you cast a spell from your graveyard" (in "When this enchantment enters and whenever …")
    val YOU_CAST_FROM_YOUR_LIBRARY = Regex("""you cast an? (?:(.+) )?spell from your (library|graveyard)""")

    val RETURN_SELF_TO_HAND_COST = Regex("""Return (.+) to its owner's hand""")
    val EXILE_SELF_COST = Regex("""Exile (.+)""")
    val MILL_COST = Regex("""Mill (\w+) cards?""")

    // woe chunk 04: the end optional; one chunk 02: also "any number of"
    val MAY_REVEAL_UP_TO_FROM_AMONG = Regex("""You may reveal (?:up to (\w+)|any number of) (.+?) cards from among them( and put (?:the revealed cards|them) into your hand)?\.""") // afr chunk 02: "put them"
    // rvr chunk 05: also "You may pay 2 life." (Savra, Queen of the Golgari)
    val MAY_PAY_MANA_IF_YOU_DO = Regex("""You may pay ((?:\{[^}]+\})+|\d+ life)\. If you do, (.+)""")
    val DEALS_DAMAGE_TO_ANY_TARGET_AT_RANDOM = Regex("""(.+?) deals (\d+) damage to any target chosen at random\.""")
    val DETAIN_EACH = Regex("""Detain each (.+)\.""")
    val FLIP_N_COINS = Regex("""Flip (\w+) coins\.""")
    // lci chunk 05: also several subtypes and "artifact creature" ("a white Gnome Soldier artifact creature token")
    val CREATE_STAR_TOKEN_WITH_QUOTED = Regex("""[Cc]reate an? ((?:white|blue|black|red|green)(?: and (?:white|blue|black|red|green))?) ([A-Z]\w+(?: [A-Z]\w+)*) ((?:artifact )?creature) token with (?:([a-z, ]+?) and )?"(.+)"\.?""")
    // neo chunk 10: also "an opponent casts an artifact, instant, or sorcery spell"
    val OPPONENT_CASTS = Regex("""an opponent casts an? ((?:[a-z]+,? )*)spell""")

    val RETURN_SELF_TO_YOUR_HAND = Regex("""Return (.+) to your hand\.""")

    val IT_GAINS_UNTIL_EOT = Regex("""It gains ([a-z ,]+) until end of turn\.""")

    // static abilities
    val OTHERS_ENTER_TAPPED = Regex("""(.+) enter tapped\.""")
    val ENCHANTED_HAS_QUOTED = Regex("""Enchanted (land|creature|permanent|artifact) has "(.+)"""")
    val CAN_BLOCK_ANY_NUMBER = Regex("""(.+) can block any number of creatures\.""")
    val ARE_THE_CHOSEN_TYPE = Regex("""(.+) are the chosen type in addition to their other types\.""")
    val AS_ENTERS_CHOOSE_BASIC_LAND_TYPE = Regex("""As (.+) enters, choose a basic land type\.""")
    // isd chunk 03: also "Creatures enchanted player controls attack each combat if able." (CR 508.1d)
    // rna chunk 01: also "can block ..." ("This creature can block an additional creature each combat.", CR 509.1a)
    val HAS_PREDICATES = Regex("""(.+?) ((?:has|have|gets?|can't|can block|attacks? each combat) .+)\.""")
    val STATIC_PREDICATE_AND = Regex(""",? and (?=(?:has|have|gets?|can't|can block|attacks?|its) )""")
    val HAVE_KEYWORDS = Regex("""(?:has|have) (.+)""")
    val GETS_MINUS_X_CONTROLLERS_GRAVEYARD = Regex("""(.+) gets ([+-])X/\2(X|0), where X is the number of (?:(.+?) )?cards? in (its controller's|your) graveyard\.""")
    val GETS_FOR_EACH = Regex("""(.+) gets \+(\d+)/\+(\d+) for each (.+)\.""")
    val PREVENT_DAMAGE_TO_SELF_BY_BLOCKERS = Regex("""Prevent all combat damage that would be dealt to (.+) by creatures blocking it\.""")
    val BLOCKING_OR_BLOCKED_BY_HAVE = Regex("""Creatures blocking or blocked by (.+) have (.+)\.""")
    val TARGETABLE_DESPITE_HEXPROOF = Regex("""(.+) with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof\.""")
    val MAY_LOOK_AT_EXILED_WITH = Regex("""You may look at cards exiled with (.+)\.""")
    val MAY_PLAY_EXILED_WITH = Regex("""You may (play lands and cast spells from among|play lands from among|play|cast spells from among) cards exiled with ([^.]+)\.( You can't cast more than one spell this way each turn\.)?""") // dom: cast; dtk: lands only, one spell a turn
    val ENTERS_WITH_X_COUNTERS = Regex("""(.+) enters with X (\S+) counters on it, where X is (.+)\.""")
    val OTHERS_ENTER_WITH_COUNTERS_EQUAL_AND_AS = Regex("""(Each other .+) enters with a number of additional (\S+) counters on it equal to (.+?) and as an? (\w+) in addition to its other types\.""")
}
