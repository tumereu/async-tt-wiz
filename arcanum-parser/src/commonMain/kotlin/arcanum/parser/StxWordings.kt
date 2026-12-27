package arcanum.parser

import arcanum.api.Condition
import arcanum.api.Objects

/** Regular expressions of Strixhaven: School of Mages (stx) wordings read in [Sentences]. */
internal object Stx {
    // stx chunk 01: Professor Onyx: "Repeat this process six more times." (the steps before it run once more for each time)
    val REPEAT_PROCESS_MORE_TIMES = Regex("""Repeat this process (\w+) more times\.""")
    // stx chunk 01: Symmetry Sage: "target creature you control has base power 2 until end of turn."
    // dtk chunk 03: also "This creature has base power 8 until end of turn."
    val HAS_BASE_POWER_OR_TOUGHNESS_UNTIL_EOT = Regex("""([Tt]arget .+?|[Tt]his \w+) has base (power|toughness) (\d+) until end of turn\.""")
    // stx chunk 01: Elemental Expressionist: 'Choose target creature you control. Until end of turn, it gains "…" and "…".'
    val CHOOSE_TARGET_UNTIL_EOT_IT_GAINS_QUOTED = Regex("""Choose target (.+?)\. Until end of turn, it gains ("[^"]+"(?: and "[^"]+")*)\.?""")
    val QUOTED = Regex(""""([^"]+)"""")
    // stx chunk 01: "If they don't, they lose 3 life." after "Each opponent may discard a card."
    // stx sweep: any consequence, and "If they do" ("If they don't, you draw a card": once for each opponent who didn't)
    val IF_THEY_DONT_THEY = Regex("""If they (don't|do), (.+)""")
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
    // stx chunk 05: Baleful Mastery: "If the {1}{B} cost was paid, an opponent draws a card."
    val THE_COST_WAS_PAID = Regex("""the ((?:\{[^}]+\})+) cost was paid""")
    // stx chunk 05: Baleful Mastery: "an opponent draws a card." (one opponent you choose as it resolves)
    val AN_OPPONENT_DOES = Regex("""[Aa]n opponent (.+)""")
    // stx chunk 05: Mercurial Transformation: "Until end of turn, target nonland permanent loses all abilities and becomes your choice of a blue Frog
    // creature with base power and toughness 1/1 or a blue Octopus creature with base power and toughness 4/4."
    val UNTIL_EOT_LOSES_ALL_BECOMES_CHOICE = Regex("""Until end of turn, (target .+?) loses all abilities and becomes your choice of (an? .+? creature with base power and toughness \d+/\d+) or (an? .+? creature with base power and toughness \d+/\d+)\.""")
    val COLOR_CREATURE_WITH_BASE = Regex("""an? (white|blue|black|red|green) ([A-Z]\w+) creature with base power and toughness (\d+)/(\d+)""")
    // stx chunk 05: Plargg, Dean of Chaos: "Reveal cards … until you reveal …. You may cast that card without paying its mana cost. Put all revealed
    // cards not cast this way on the bottom of your library in a random order."
    // m19 chunk 02: Chaos Wand: also "Target opponent exiles cards from the top of their library until they exile …. You may cast that card without
    // paying its mana cost. Then put the exiled cards that weren't cast this way on the bottom of that library in a random order."
    val REVEAL_UNTIL_MAY_CAST_REST_BOTTOM = Regex("""(Reveal cards from the top of your library until you reveal .+?\.|Target opponent exiles cards from the top of their library until they exile .+?\.) You may cast that card without paying its mana cost\. (?:Put all revealed cards not cast this way on the bottom of your library|Then put the exiled cards that weren't cast this way on the bottom of that library) in a random order\.""")
    // stx chunk 05: Oriq Loremage: "Search your library for a card, put it into your graveyard, then shuffle. If it's an instant or sorcery card, …"
    val SEARCH_INTO_GRAVEYARD_IF_IT = Regex("""(Search your library for [^.]+?, put (?:it|that card) into your graveyard, then shuffle\.) (If it's [^.]+\.)""")
    // stx chunk 05: Containment Breach: "If its mana value is 2 or less, …" (about the object an earlier sentence acted on)
    val ITS_NUMBER_IS = Regex("""its (power|toughness|mana value) is (\d+) or (greater|less)""")
    // stx chunk 05r: Torrent Sculptor: "half that card's mana value" after an exile that bound the card
    val THAT_CARDS_NUMBER = Regex("""that card's (power|toughness|mana value)""")
    // stx chunk 05r: Torrent Sculptor: "exile an instant or sorcery card from your graveyard." (chosen as it resolves, no target)
    // stx chunk 05r: Mavinda, Students' Advocate
    val IF_THAT_SPELL_DOESNT_TARGET_COSTS_MORE = Regex("""If that spell doesn't target an? (.+?), it costs ((?:\{[^}]+\})+) more to cast this way\.""")
    // stx chunk 05r: Codie, Vociferous Codex
    val YOU_CANT_CAST_KIND_SPELLS = Regex("""You can't cast ([a-z]+ spells)\.""")
    val EXILE_UNTIL_LESSER_MAY_CAST_UNTIL_EOT_REST_BOTTOM = Regex("""Exile cards from the top of your library until you exile an? (.+?) with lesser mana value\. Until end of turn, you may cast that card without paying its mana cost\. Put each other card exiled this way on the bottom of your library in a random order\.""")
    // stx chunk 05r: Codie: "Add {W}{U}{B}{R}{G}. When you next cast a spell this turn, …" (every later sentence is the delayed trigger's)
    val THEN_WHEN_YOU_NEXT_CAST = Regex("""([^."]+\.) (When you next cast an? .+? this turn, .+)""")
    val EXILE_A_FROM_YOUR_GRAVEYARD = Regex("""[Ee]xile an? (.+? card)( at random)? from your graveyard\.""") // stx chunk 06: at random
    // stx chunk 06: Teachings of the Archaics
    val OPPONENT_HAS_AT_LEAST_MORE_CARDS_IN_HAND = Regex("""an opponent has at least (\w+) more cards in hand than you""")
    // stx chunk 06: Double Major
    const val EXCEPT_NOT_LEGENDARY_IF_LEGENDARY = ", except it isn't legendary if the spell is legendary"
    // stx chunk 06: Will, Scholar of Frost
    val FOR_EACH_EXILED_CONTROLLER_CREATES = Regex("""For each (.+?) exiled this way, its controller creates (.+)\.""")
    // stx chunk 06: Shadrix Silverquill
    val MAY_CHOOSE_EACH_MODE_DIFFERENT_PLAYER = Regex("""(?:Whenever|When|At) (.+?), you may choose (\w+)\. Each mode must target a different player\.""")
    // stx chunk 06: Semester's End
    val EXILE_ANY_NUMBER_RETURN_NEXT_END_WITH_COUNTERS = Regex("""Exile any number of target (.+?)\. At the beginning of the next end step, return each of them to the battlefield under its owner's control\. Each of them enters with an additional (\S+) counter on it if it's an? (\w+) and an additional (\S+) counter on it if it's an? (\w+)\.""")
    // stx chunk 06: Academic Probation
    val OPPONENTS_CANT_CAST_CHOSEN_NAME_UNTIL = Regex("""(?:Your o|O)pponents can't cast spells with the chosen name until your next turn\.""")
    // stx chunk 06: Rushed Rebirth
    val SEARCH_LESSER_PUT_ONTO_BATTLEFIELD = Regex("""search your library for an? (.+?) with lesser mana value, put it onto the battlefield( tapped)?, then shuffle\.""")
    // stx chunk 06: Shadrix Silverquill
    val TARGET_PLAYER_PUTS_COUNTER_ON_EACH_THEY_CONTROL = Regex("""Target (player|opponent) puts an? (first strike|double strike|\S+) counter on (each|an?) (.+?) they control\.""") // iko chunk 06b: "a"
    // stx chunk 06: Detention Vortex
    val DESTROY_SELF = Regex("""Destroy (.+?)\.""")
    // stx chunk 06: Academic Probation
    // stx chunk 07: Flunk, "where X is 7 minus the number of cards in that creature's controller's hand"
    val NUMBER_MINUS_VALUE = Regex("""(\w+) minus (.+)""")
    // stx chunk 07: Lisette, "put a +1/+1 counter on each creature you control and those creatures gain trample until end of turn"
    val AND_THOSE_CREATURES_GAIN = Regex("""(.+?) and those creatures gain (.+) until end of turn\.""")
    // stx chunk 07: Search for Blex
    val LOSE_LIFE_FOR_EACH_PUT_INTO_HAND = Regex("""You lose (\w+) life for each card you put into your hand this way\.""")
    // stx chunk 07: Imbraham, "Then you may put a card you own in exile with a study counter on it into your hand."
    val MAY_PUT_YOU_OWN_IN_EXILE_INTO_HAND = Regex("""(?:Then y|Y)ou may put an? (.+? you own in exile(?: with .+?)?) into your hand\.""")
    // stx chunk 07: Explore the Vastlands
    val EACH_PLAYER_LOOKS_MAY_REVEAL_AND_OR = Regex("""Each player looks at the top (\w+) cards of their library and may reveal (an? .+?) and/or (an? .+?) from among them\. Each player puts the cards they revealed this way into their hand and the rest on the bottom of their library in a random order\.(?: (.+))?""")
    // stx chunk 07: Verdant Mastery
    val SEARCH_REVEAL_GIVE_OPPONENT_IF_KEEP_REST_HAND = Regex("""Search your library for up to (\w+) (.+?) and reveal them\. Put (\w+) of them onto the battlefield tapped under an opponent's control if (.+?)\. Put (\w+) of them onto the battlefield tapped under your control and the rest into your hand\. Then shuffle\.""")
    // stx chunk 07: Uvilda
    val LAST_COUNTER_REMOVED_FROM = Regex("""the last (\S+) counter is removed from (.+)""")
    val MAY_CAST_IT_COSTS_LESS = Regex("""[Yy]ou may cast (it|.+?)\. It costs ((?:\{[^}]+\})+) less to cast this way\.""")
    val IT_GAINS_QUOTED = Regex("""It gains ("[^"]+"(?: and "[^"]+")*)\.?""")
    // stx chunk 08: Lukka, "You may discard a card. If you do, draw a card. If a creature card was discarded this way, draw two cards instead."
    val IF_DISCARDED_THIS_WAY_INSTEAD = Regex("""If an? (.+? card) was discarded this way, (.+) instead\.""")
    val DAMAGE_THIS_DEALT_TO_THAT_PLAYER = Regex("""the amount of damage (.+?) dealt to that player""")
    // stx chunk 08: Plumb the Forbidden
    val MAY_SACRIFICE_WHEN_YOU_DO_COPY_FOR_EACH = Regex("""As an additional cost to cast this spell, you may sacrifice one or more (.+?)s\. When you do, copy this spell for each (.+?) sacrificed this way\.""")
    // stx chunk 08: Strict Proctor
    val ENTERING_CAUSES_TRIGGER_COUNTER_UNLESS = Regex("""Whenever an? (.+?) entering causes a triggered ability to trigger, counter that ability unless its controller pays ((?:\{[^}]+\})+)\.""")
    // iko chunk 04: Mythos of Vadrok: "until your next turn, those permanents can't attack or block and their activated abilities can't be activated"
    val UNTIL_YOUR_NEXT_TURN_CANT_ATTACK_BLOCK_ACTIVATE = Regex("""[Uu]ntil your next turn, (it|those permanents|those creatures|target .+?) can't attack or block,? and (?:its|their) activated abilities can't be activated\.""")
}

/** Conditions of Strixhaven: School of Mages (stx) wordings read in [Conditions]. */
internal object StxPhrases {
    fun condition(text: String): Condition? {
        // stx chunk 05: Baleful Mastery: "the {1}{B} cost was paid": the keywordless alternative cost it was cast for (CR 118.9; a copy copies that
        // choice, CR 707.10)
        if (Stx.THE_COST_WAS_PAID.matches(text)) return Condition.Paid(times = 1, of = Objects.Self, alternative = true)
        // stx chunk 07: Uvilda's granted "When the last refine counter is removed from this card, if it's exiled, …" (this card, CR 603.4)
        if (text == "it's exiled") return Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Exile))
        return null
    }
}
