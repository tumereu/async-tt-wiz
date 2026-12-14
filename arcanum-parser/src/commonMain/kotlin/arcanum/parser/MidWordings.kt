package arcanum.parser

/** Regular expressions of Innistrad: Midnight Hunt (mid) wordings read in [Sentences]. */
internal object Mid {
    // mid chunk 01: "Remove X loyalty counters from among planeswalkers you control" (in a keyword's cost)
    val REMOVE_X_COUNTERS_FROM_AMONG = Regex("""Remove X (\S+) counters from among (.+)""")
    // mid chunk 01: "Tap up to one target creature you don't control, and that creature doesn't untap during its controller's next untap step."
    val AND_DOESNT_UNTAP_NEXT = Regex("""(.+?), and (?:that creature|it) doesn't untap during its controller's next untap step\.""")
    // mid chunk 01: "Light Up the Night deals X damage to any target. It deals X plus 1 damage instead if that target is a creature or planeswalker."
    val DEALS_TO_ANY_INSTEAD_IF_THAT_TARGET_IS = Regex("""(.+?) deals (\d+|X) damage to any target\. It deals (\d+|X plus \d+) damage instead if that target is an? (.+)\.""")
    // mid chunk 01: Siphon Insight
    val LOOK_OPPONENT_EXILE_ONE_FACE_DOWN_OTHER_BOTTOM_MAY_PLAY = Regex("""Look at the top two cards of target opponent's library\. Exile one of them face down and put the other on the bottom of that library\. You may play the exiled card for as long as it remains exiled, and you may spend mana as though it were mana of any color to cast that spell\.""")
    // mid chunk 01: Wake to Slaughter, and the sentences after it
    val CHOOSE_UP_TO_TWO_OPPONENT_CHOOSES_HAND_OTHER_BATTLEFIELD = Regex("""Choose up to two target (.+?) in your graveyard\. An opponent chooses one of them\. Return that card to your hand\. Return the other to the battlefield under your control\.(?: (.+))?""")
    // mid chunk 02: Arlinn, the Pack's Hope: "Until your next turn, you may cast creature spells as though they had flash, and each creature you control enters …"
    val UNTIL_YOUR_NEXT_TURN_AND = Regex("""Until your next turn, (.+, and .+)\.""")
    // mid chunk 02: "each creature blocking it gets -1/-1 until end of turn." (in "Whenever this creature becomes blocked")
    val EACH_BLOCKING_IT = Regex("""[Ee]ach (.+?) blocking it (.+)""")
    // mid chunk 02: "attach it to a player." (Curse of Leeches, as it transforms)
    val ATTACH_IT_TO_A_PLAYER = Regex("""[Aa]ttach (it|this permanent) to a player\.""")
    // mid chunk 02: "For each creature card exiled this way, each opponent loses 1 life and you gain 1 life."
    // znr chunk 07b: also "For each land sacrificed this way, draw a card."
    val FOR_EACH_EXILED_THIS_WAY = Regex("""For each (.+?) (exiled|sacrificed) this way, (.+)""")
    // mid chunk 03: Sungold Sentinel, after "Choose a color."
    val SELF_GAINS_HEXPROOF_FROM_CHOSEN_AND_UNBLOCKABLE = Regex("""(This \w+) gains hexproof from that color until end of turn and can't be blocked by (\w+) of that color this turn\.""")
    // mid chunk 05: "enchanted player casts a spell other than the first spell they cast each turn or copies a spell" (Curse of Shaken Faith)
    val ENCHANTED_PLAYER_CASTS_OTHER_THAN_FIRST_OR_COPIES = Regex("""enchanted player casts a spell other than the first spell they cast each turn or copies a spell""")
    // mid chunk 05: Curse of Surveillance
    val ANY_NUMBER_OF_OTHER_PLAYERS_DRAW_FOR_EACH_ATTACHED = Regex("""[Aa]ny number of target players other than that player each draw cards equal to the number of (\w+)s attached to that player\.""")
    // mid chunk 05: Vengeful Strangler: "return it to the battlefield transformed under your control attached to target creature or planeswalker an opponent controls."
    val RETURN_IT_TRANSFORMED_ATTACHED_TO_TARGET = Regex("""[Rr]eturn it to the battlefield transformed under your control attached to target (.+)\.""")
    // mid chunk 05: Strangling Grasp
    val ENCHANTED_CONTROLLER_SACRIFICES_THEN_LOSES_LIFE = Regex("""[Ee]nchanted (?:permanent|creature)'s controller sacrifices an? (.+?) of their choice, then that player loses (\d+) life\.""")
    // mid chunk 05: "Whenever enchanted player casts a spell with the chosen name"
    val ENCHANTED_PLAYER_CASTS_SPELL_WITH_CHOSEN_NAME = Regex("""enchanted player casts a spell with the chosen name""")
    // mid chunk 06: Hostile Hostel's Creeping Inn: "where X is the number of creature cards exiled with this creature"
    val NUMBER_OF_CARDS_EXILED_WITH = Regex("""the number of (.+?) cards exiled with (this \w+|it)""")
    // mid chunk 06: Smoldering Egg: "put a number of ember counters on this creature equal to the amount of mana spent to cast that spell."
    val PUT_NUMBER_OF_COUNTERS_EQUAL_TO = Regex("""[Pp]ut a number of (\S+) counters on (.+?) equal to (.+)\.""")
    // mid chunk 06: "Then if this creature has seven or more ember counters on it, remove them and transform this creature."
    val THEN_IF_HAS_COUNTERS_REMOVE_THEM_AND = Regex("""Then if (this \w+|it) has (.+? counters) on it, remove (?:them|those counters|all of them) and (.+)\.""") // khm chunk 11: "all of them"
    // mid chunk 07: "If it's neither day nor night, it becomes day as this creature enters." (Brimstone Vandal)
    val IF_AS_SELF_ENTERS = Regex("""If (.+?), (.+?) as (.+) enters\.""")
    // mid chunk 07: "Whenever day becomes night or night becomes day"
    val DAY_BECOMES_NIGHT = Regex("""(day becomes night|night becomes day)(?: or (day becomes night|night becomes day))?""")
    // mid chunk 08: "If a player is dealt damage this way, scry 1." (Play with Fire)
    // mid chunk 09: also "If a Werewolf is dealt damage this way, destroy it." (Silver Bolt)
    val IF_A_PLAYER_IS_DEALT_DAMAGE_THIS_WAY = Regex("""If an? (.+?) is dealt damage this way, (.+)""")
    // mid chunk 08: "Add {C}. Spend this mana only to cast a spell from your graveyard." (Lord of the Forsaken)
    val ADD_MANA_ONLY_SPELL_FROM_YOUR_GRAVEYARD = Regex("""Add (.+)\. Spend this mana only to cast (?:an? )?(\w+ )?spells? from your graveyard\.""")
    // mid chunk 08: Olag, Ludevic's Hubris: "it becomes a copy of a creature card exiled with it, except …"
    val BECOMES_COPY_OF_CARD_EXILED_WITH_EXCEPT = Regex("""(It|.+?) becomes a copy of an? (.+?) exiled with (?:it|this \w+), except (.+)\.""")
    // mid chunk 08: "it's a legendary blue and black Zombie in addition to its other colors and types" (a copy exception)
    val COPY_EXCEPT_LEGENDARY_COLORS_SUBTYPE_IN_ADDITION = Regex("""it's an? (legendary )?([a-z]+(?: and [a-z]+)*) ([A-Z]\w+(?: [A-Z]\w+)*) in addition to its other colors and types""")
    // mid chunk 09: Rem Karolus: "If a spell would deal damage to you or another permanent you control, prevent that damage."
    val IF_SOURCE_WOULD_DEAL_DAMAGE_PREVENT = Regex("""If an? (.+?) would deal (combat |noncombat |)damage to (.+), prevent that damage\.""")
    // mid chunk 09: Sigarda's Splendor: "note your life total" (as it enters, and "Then note your life total.")
    val NOTE_YOUR_LIFE_TOTAL = Regex("""(?:Then )?[Nn]ote your life total\.""")
    // mid chunk 09: "your life total is greater than or equal to the last noted life total for this enchantment"
    val LIFE_TOTAL_COMPARED_TO_NOTED = Regex("""your life total is (greater than or equal to|less than or equal to|greater than|less than) the last noted life total for (this \w+)""")
    // mid chunk 09: Moonveil Regent: "draw a card for each of that spell's colors" (in a cast trigger)
    val DRAW_FOR_EACH_OF_THAT_SPELLS_COLORS = Regex("""[Dd]raw a card for each of that spell's colors\.""")
    // mid chunk 09: Florian, Voldaren Scion: "Look at the top X cards of your library. Exile one of those cards and put the rest on the bottom of
    // your library in a random order. You may play the exiled card this turn."
    val LOOK_EXILE_ONE_REST_BOTTOM_MAY_PLAY = Regex("""Look at the top (\w+) cards of your library\. Exile one of (?:them|those cards) and put the rest on the bottom of your library in (a random|any) order\. (You may play (?:the exiled card|that card|it) this turn\.)""")
    // mid chunk 09: Teferi, Who Slows the Sunset: "Choose up to one target artifact, up to one target creature, and up to one target land. Untap the
    // chosen permanents you control. Tap the chosen permanents you don't control. …"
    val CHOOSE_UP_TO_ONE_TARGET_EACH = Regex("""Choose ((?:up to one target [a-z]+, )+and up to one target [a-z]+)\. (.+)""")
    val TAP_OR_UNTAP_THE_CHOSEN = Regex("""(Untap|Tap) the chosen permanents you (don't )?control\.""")
    // mid chunk 09: Adeline: "for each opponent, create a 1/1 white Human creature token that's tapped and attacking that player or a planeswalker
    // they control"
    val FOR_EACH_OPPONENT_CREATE_ATTACKING_THAT_PLAYER = Regex("""[Ff]or each opponent, create (.+?) that's tapped and attacking that player or a planeswalker they control\.""")
    // mid chunk 09: Teferi's emblem: "You draw a card during each opponent's draw step."
    val DRAW_DURING_EACH_DRAW_STEP = Regex("""You draw (a card|\w+ cards) during each (opponent|other player|player)'s draw step\.?""")
    // mid chunk 09: Katilda: "one mana of any of this creature's colors"
    val MANA_OF_ANY_OF_SELF_COLORS = Regex("""(\w+) mana of any of (.+?)(?:'s)? colors""")
    // mid chunk 10: the Adversaries: "you may pay {2}{R} any number of times. When you pay this cost one or more times, …"
    // znr chunk 07: also "you may pay any amount of {R}. When you do, …" (paying {R} any number of times, 0 is not paying)
    val PAY_ANY_NUMBER_OF_TIMES_WHEN_YOU_PAY = Regex("""[Yy]ou may pay (?:((?:\{[^}]+\})+) any number of times\. When you pay this cost one or more times|any amount of (\{[WUBRGC]\})\. When you do), (.+)""")
    // mid chunk 10: Primal Adversary: "up to that many target lands you control become 3/3 Wolf creatures with haste that are still lands."
    val BECOME_PT_CREATURES_THAT_ARE_STILL = Regex("""(.+?) become (\d+/\d+ (?:[A-Z][a-z]+ )*)creatures( with .+?)? that are still (\w+)\.""")
    // mid chunk 10: Gisa: "put all creature cards exiled with Gisa onto the battlefield under your control."
    val PUT_ALL_EXILED_WITH_ONTO_BATTLEFIELD = Regex("""[Pp]ut all (.+?) exiled with (.+?) onto the battlefield under your control\.""")
    // mid chunk 10: "They gain decayed." after cards were put onto the battlefield
    val THEY_GAIN = Regex("""They gain (.+)\.""")
    // mid chunk 10: Old Stickfingers
    val REVEAL_UNTIL_N_PUT_ALL_INTO_GRAVEYARD_REST_BOTTOM = Regex("""[Rr]eveal cards from the top of your library until you reveal (\w+) (.+?) cards\. Put all \2 cards revealed this way into your graveyard, then put the rest on the bottom of your library in a random order\.""")
    // mid chunk 10: Unblinking Observer: "Spend this mana only to pay a disturb cost or cast an instant or sorcery spell."
    val PAY_KEYWORD_COST_OR = Regex("""pay an? (\w+) cost or (cast .+)""")
    // mid fixes: Enduring Angel: "If your life total would be reduced to 0 or less, instead transform this creature and your life total becomes 3."
    val LIFE_TOTAL_WOULD_BE_REDUCED_INSTEAD = Regex("""If (your|an opponent's|a player's) life total would be reduced to (\d+) or less, instead (.+)""")
    // mid fixes: "Then if this creature didn't transform this way, you lose the game."
    val IF_DIDNT_TRANSFORM_THIS_WAY = Regex("""(?:Then )?[Ii]f (.+?) didn't transform this way, (.+)""")
    // mid fixes: "transform this creature and your life total becomes 3"
    val TRANSFORM_AND = Regex("""(Transform (?:this \w+|it)) and (.+)\.""")
}
