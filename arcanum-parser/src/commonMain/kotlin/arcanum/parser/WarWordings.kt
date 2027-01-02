package arcanum.parser

/** Regular expressions of War of the Spark (war) wordings read in [Sentences]. */
internal object War {
    // war chunk 01: Widespread Brutality: "Amass Zombies 2, then the Army you amassed deals damage equal to its power to each non-Army
    // creature.": both phrases name the Army the amass instruction chose (CR 701.47c)
    val THE_AMASSED_ARMY = Regex("""[Tt]he (?:amassed Army|Army you amassed)""")
    // war chunk 02: Roalesk, Apex Hybrid: "proliferate, then proliferate again." (the same instruction twice)
    val THEN_AGAIN = Regex("""(.+), then (.+) again\.""")
    // war chunk 03: Mizzium Tank: "this Vehicle becomes an artifact creature and gets +1/+1 until end of turn." (both until end of turn)
    val BECOMES_ARTIFACT_CREATURE_AND_UNTIL_EOT = Regex("""(.+?) becomes an artifact creature and (gets .+?) until end of turn\.""")
    // war chunk 03: Domri, Anarch of Bolas: "Creature spells you cast this turn can't be countered."
    val SPELLS_YOU_CAST_THIS_TURN_CANT_BE_COUNTERED = Regex("""(.+? spells) you cast this turn can't be countered\.""")
    // war chunk 03: Ashiok, Dream Render: "Spells and abilities your opponents control can't cause their controller to search their library."
    val OPPONENTS_CANT_CAUSE_OWN_SEARCH = Regex("""Spells and abilities your opponents control can't cause their controller to search their library\.""")
    /** ala chunk 03: Mindlock Orb: whoever controls the spell or ability, and whoever's library (CR 701.23a, 101.2). */
    val CANT_SEARCH_LIBRARIES = Regex("""(Players|Your opponents) can't search libraries\.""")
    // war chunk 03: Bolas's Citadel: "You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life
    // equal to its mana value rather than pay its mana cost."
    val CAST_THIS_WAY_PAY_LIFE = Regex("""(.+?\.) If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost\.""")
    // war chunk 03: Nahiri, Storm of Stone: "During your turn, creatures you control have first strike and equip abilities you activate cost {1}
    // less to activate." (two static abilities under one condition)
    val DURING_YOUR_TURN_TWO = Regex("""During your turn, (.+ and .+)\.""")
    // war chunk 03: Teferi's Time Twist: "If it enters as a creature, it enters with an additional +1/+1 counter on it."
    val IF_IT_ENTERS_AS_WITH_ADDITIONAL = Regex("""If it enters as an? (.+?), it enters with (an|\w+) additional (\S+) counters? on it\.""")
    // war chunk 04: Firemind Vessel, Guild Globe, Interplanar Beacon: "two mana of different colors"
    val MANA_OF_DIFFERENT_COLORS = Regex("""(\w+) mana of different colors""")
    // war chunk 04: Awakening of Vitu-Ghazi: "It becomes a legendary 0/0 Elemental creature with haste named Vitu-Ghazi."
    val BECOMES_LEGENDARY_NAMED = Regex("""(.+?) becomes an? legendary (.+?) named ([A-Z][^.]*)\.""")
    // war chunk 04: Vivien, Champion of the Wilds: "For as long as it remains exiled, you may cast it if it's a creature spell."
    val AS_LONG_AS_EXILED_MAY_CAST_IF = Regex("""For as long as (?:it|that card) remains exiled, you may cast it if it's an? (.+?) spell\.""")
    // war chunk 04: Krenko, Tin Street Kingpin: "Krenko's power"
    val NAMED_POWER_OR_TOUGHNESS = Regex("""(.+?)'s (power|toughness)""")
    // war chunk 04: Command the Dreadhorde: "Choose any number of target creature and/or planeswalker cards in graveyards. Command the Dreadhorde deals
    // damage to you equal to the total mana value of those cards. Put them onto the battlefield under your control."
    val CHOOSE_IN_GRAVEYARDS_DAMAGE_TOTAL_PUT = Regex("""Choose any number of target (.+?) cards in graveyards\. (.+?) deals damage to you equal to the total mana value of those cards\. Put them onto the battlefield under your control\.""")
    // war chunk 04: Deliver Unto Evil: "Choose up to four target cards in your graveyard. If you control a Bolas planeswalker, return those cards to your
    // hand. Otherwise, an opponent chooses two of them. Leave the chosen cards in your graveyard and put the rest into your hand."
    val CHOOSE_IF_RETURN_OTHERWISE_OPPONENT_CHOOSES = Regex("""Choose up to (\w+) target (.+?) in your graveyard\. If (.+?), return those cards to your hand\. Otherwise, an opponent chooses (\w+) of them\. Leave the chosen cards in your graveyard and put the rest into your hand\.""")
    // war chunk 04: a counter holder named one at a time ("a creature you control", "another permanent you control"), not in the plural
    val ONE_HOLDER = Regex("""^(?:a|an|another|target|that|each|enchanted|equipped)\b""")
    // war chunk 04: Jiang Yanggu, Wildcrafter: 'Each creature you control with a +1/+1 counter on it has "{T}: Add one mana of any color."'
    val EACH_HAS_QUOTED = Regex("""Each (.+?) has "(.+)"""")
    // war chunk 04: Gideon's Sacrifice: "the chosen permanent"
    val THE_CHOSEN = Regex("""[Tt]he chosen [a-z]+""")
    // war chunk 05: Devouring Hellion, Rescuer Sphinx: "As this creature enters, you may <action>. If you do, it enters with <counters> on it."
    val AS_ENTERS_MAY_IF_YOU_DO_ENTERS_WITH = Regex("""As (.+?) enters, you may (.+?)\. If you do, (.+?) enters with (an?|twice that many|that many|\w+) (\S+) counters? on it\.""")
    // war chunk 05: Ugin, the Ineffable: "Exile the top card of your library face down and look at it."
    val EXILE_TOP_FACE_DOWN_AND_LOOK = Regex("""Exile the top (?:card|(\w+) cards) of your library face down and look at (?:it|them)\.""")
    // war chunk 05: Ugin, the Ineffable: "When that token leaves the battlefield, put the exiled card into your hand." after creating it
    val WHEN_THAT_TOKEN_LEAVES = Regex("""When that token leaves the battlefield, (.+)""")
    // war chunk 05: The Elderspell: "Put two loyalty counters on it for each planeswalker destroyed this way."
    val FOR_EACH_DESTROYED_THIS_WAY = Regex("""(.+) for each (.+?) destroyed this way\.""")
    // war chunk 05: Sarkhan the Masterless: "each planeswalker you control" as the subject of "becomes"
    val EACH_SUBJECT = Regex("""[Ee]ach (.+)""")
    // war chunk 05: Tamiyo, Collector of Tales: "cards with the chosen name" (a name chosen as the ability resolves)
    val WITH_THE_CHOSEN_NAME = Regex("""(.+?) with the chosen name""")
    // war chunk 05: Narset, Parter of Veils: "Each opponent can't draw more than one card each turn."
    val CANT_DRAW_MORE_THAN_EACH_TURN = Regex("""(Each opponent|Each player|You) can't draw more than (\w+) cards? each turn\.""")
    // war chunk 05: Tamiyo, Collector of Tales: "Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents."
    // war chunk 06: Tezzeret, Master of the Bridge: "Put all artifact cards from among them onto the battlefield." after exiling the top cards
    val PUT_ALL_FROM_AMONG_THEM = Regex("""Put all (.+?) from among them (onto the battlefield|into your hand)\.""")
    // war chunk 06: Price of Betrayal: "artifact, creature, planeswalker, or opponent" (object kinds, then a player)
    val OBJECTS_OR_PLAYER = Regex("""([a-z]+(?:, [a-z]+)*),? or (opponent|player)""")
    // war chunk 06: Storrev, Devkarin Lich: "return to your hand target creature or planeswalker card in your graveyard …" (the object after the
    // destination)
    val RETURN_TO_YOUR_HAND_TARGET = Regex("""Return to your hand target ([^.]+?) in your graveyard( that [^.]+)?\.""")
    // war chunk 06: Gideon's Triumph: "If you control a Gideon planeswalker, that player sacrifices two of those creatures of their choice instead."
    val IF_THAT_PLAYER_SACRIFICES_N_OF_THOSE_INSTEAD = Regex("""If (.+?), that player sacrifices (\w+) of those (?:creatures|permanents) of their choice instead\.""")
    // war chunk 06: Single Combat: "Each player chooses a creature or planeswalker they control, then sacrifices the rest."
    // frf chunk 04a: Archfiend of Depravity: "that player chooses up to two creatures they control, then sacrifices the rest."
    val EACH_CHOOSES_THEN_SACRIFICES_THE_REST = Regex("""(Each opponent|Each player|[Tt]hat player) chooses (an?|up to (\w+)) ([^,]+?) they control,? then sacrifices the rest\.""")
    // war chunk 06: Chandra, Fire Artisan: "one or more loyalty counters are removed from Chandra"
    val COUNTERS_ARE_REMOVED_FROM = Regex("""one or more (\S+) counters are removed from (.+)""")
    // war chunk 06: Nissa's Triumph: "Search your library for up to two basic Forest cards. If you control a Nissa planeswalker, instead search your
    // library for up to three land cards. Reveal those cards, put them into your hand, then shuffle."
    val SEARCH_IF_INSTEAD_SEARCH_REVEAL_HAND = Regex("""Search your library for (?:up to (\w+)|an?) (.+?)\. If (.+?), instead search your library for (?:up to (\w+)|an?) (.+?)\. Reveal (?:those cards|them|it|that card), put (?:them|it) into your hand, then shuffle\.""")
    // war fixes: God-Eternal Kefnet: "You may reveal the first card you draw each turn as you draw it. Whenever you reveal an instant or sorcery
    // card this way, …" (a static ability and the triggered ability linked to it, one paragraph)
    // jou chunk 05: also "Reveal the first card you draw on each of your turns. Whenever you reveal a land card this way, … . Whenever you reveal a nonland card
    // this way, …" (every trigger after it is linked to it)
    val REVEAL_FIRST_DRAW_THEN = Regex("""(You may reveal the first card you draw each turn as you draw it|Reveal the first card you draw on each of your turns)\. (Whenever you reveal .+)""")
    // war fixes: God-Eternal Kefnet's trigger: "you reveal an instant or sorcery card this way"
    val YOU_REVEAL_THIS_WAY = Regex("""you reveal an? (.+?) this way""")
    // war fixes: God-Eternal Kefnet: "copy that card and you may cast the copy." (a copy of the event's card, made where it is)
    val COPY_THAT_CARD_AND_MAY_CAST = Regex("""[Cc]opy that card and you may cast the copy\.""")
    // war fixes: God-Eternal Kefnet: "That copy costs {2} less to cast."
    val THAT_COPY_COSTS_LESS = Regex("""That copy costs ((?:\{[^}]+\})+) less to cast\.""")
    val OPPONENTS_CANT_CAUSE_YOU_TO = Regex("""Spells and abilities your opponents control can't cause you to (discard cards|sacrifice permanents)(?: or (discard cards|sacrifice permanents))?\.""")
}
