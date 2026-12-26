package arcanum.parser

/** Regular expressions of Amonkhet (akh) wordings read in [Sentences]. */
internal object Akh {
    // akh chunk 02: Combat Celebrant: "untap all other creatures you control and after this phase, there is an additional combat phase." (the
    // instruction, then the phase added, CR 500.8); also with a comma before "and"
    // akh batch check (chunks 01-03): the instruction is one clause, never a sentence before it nor a condition or trigger it begins with: Hellkite
    // Charger's "You may pay {5}{R}{R}. If you do, untap all attacking creatures and after this phase, …" comes here as one sentence, and its
    // "If you do" covers the added phase too (CR 118.12, 608.2c), read by the rule for that sentence, which gives this rule the instruction alone
    val AND_AFTER_THIS_PHASE_ADDITIONAL_COMBAT = Regex("""(?!(?:[Ii]f|[Ww]hen|[Ww]henever) )([^.]+?),? and after this phase, there is an additional combat phase\.""")
    // akh chunk 03: Rags // Riches: "You gain control of those creatures." after "Each opponent chooses a creature they control."
    val GAIN_CONTROL_OF_THOSE = Regex("""You gain control of (?:those (.+)|them)\.""")
    // akh chunk 03: Onward // Victory: the sentence a "where X is its power" ends begins with a target ("Target creature gets +X/+0 …")
    val TARGET_SUBJECT_BEFORE_WHERE_X = Regex("""(?:^|\. )Target [^.]*$""")
    // akh sweep: in a trigger, "another target creature you control gets +X/+0 …, where X is its power" (an object target the X sentence begins with)
    val TARGET_GETS_BEFORE_WHERE_X = Regex("""(?:^|\. )(?:[Uu]ntil end of turn, )?(?:[Uu]p to one )?(?:[Oo]ther |[Aa]nother )?[Tt]arget [^.]*?\bgets \+X/\+[X0][^.]*$""")
    // akh chunk 04: Vizier of Many Faces: "…, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in
    // addition to its other types." (those only for an embalmed token, CR 702.128b, 707.9b)
    val IF_EMBALMED_EXCEPT = Regex("""if (.+?) was embalmed, (.+)""")
    // akh chunk 04: the copy exceptions "the token has no mana cost" (CR 707.9b, 202.1b) and "it's white" (its only colour, 105.2)
    val HAS_NO_MANA_COST = Regex("""(?:it|the token) has no mana cost""")
    val ITS_ONE_COLOR = Regex("""it's (white|blue|black|red|green)""")

    // akh chunk 06: Soul-Scar Mage: "If a source you control would deal noncombat damage to a creature an opponent controls, put that many -1/-1
    // counters on that creature instead."
    val DAMAGE_TO_CREATURE_COUNTERS_INSTEAD = Regex("""If a source you control would deal (noncombat |combat )?damage to (an? .+?), put that many (\S+) counters on that (?:creature|permanent) instead\.""")
    // akh chunk 06: Nissa, Steward of Elements: "They become 5/5 Elemental creatures with flying and haste until end of turn." (the targets before)
    val THEY_BECOME_PT_CREATURES = Regex("""They become (\d+)/(\d+) ((?:[A-Z]\w+ )*)creatures(?: with ([a-z ,]+?))?(?: until (end of turn|your next turn))?\.""")
    // akh chunk 06: Gideon, Martial Paragon: "Those creatures get +1/+1 until end of turn." after "Untap all creatures you control."
    // akh chunk 06: Vizier of Deferment, after "you may exile target creature if it attacked or blocked this turn."
    val RETURN_EXILED_AT_NEXT_END_STEP = Regex("""Return (?:that card|it) to the battlefield under (its owner's|your) control at the beginning of the next end step\.""")
    // akh sweep: "Return that card …" in any form after an exile ("to its owner's hand", "tapped", at once or at the next end step)
    val RETURN_THAT_CARD = Regex("""Return (?:that card|it) (?:to|under) .+\.""")
    // akh sweep: words in a later sentence for the group an earlier instruction acted on
    val THOSE_OR_THEM = Regex("""\b(?:[Tt]hose [a-z]+|[Tt]hey|[Tt]hem)\b""")
    // akh sweep: "other creatures" in a sentence after another one
    val THEN_OTHER_CREATURES = Regex("""\. (?:[^.]*\b)?(?:[Ee]ach other|[Aa]ll other|[Oo]ther) [^.]*\bcreatures?\b""")
    val THOSE_CREATURES_GET = Regex("""Those creatures get ([+-]\d+)/([+-]\d+) until end of turn\.""")
    // akh chunk 06: Vizier of Deferment: "… if it attacked or blocked this turn" (the target the effect names)
    val IT_ATTACKED_OR_BLOCKED_THIS_TURN = Regex("""it (attacked or blocked|attacked|blocked) this turn""")
    // akh chunk 06: Approach of the Second Sun: "this spell was cast from your hand and you've cast another spell named Approach of the Second Sun
    // this game"
    val CAST_FROM_HAND_AND_ANOTHER_NAMED = Regex("""this spell was cast from your hand and you've cast another spell named (.+) this game""")
    // akh chunk 06: Approach of the Second Sun: "put Approach of the Second Sun into its owner's library seventh from the top"
    val PUT_INTO_OWNERS_LIBRARY_FROM_TOP = Regex("""[Pp]ut (.+?) into its owner's library (\w+) from the top\.""")
    // akh chunk 06: New Perspectives: "you may pay {0} rather than pay cycling costs" (after "As long as …,")
    val PAY_RATHER_THAN_CYCLING_COSTS = Regex("""[Yy]ou may pay (\{[^ ]+\}) rather than pay cycling costs\.""")
    // akh chunk 06: Aven Mindcensor: "If an opponent would search a library, that player searches the top four cards of that library instead."
    val WOULD_SEARCH_TOP_INSTEAD = Regex("""If (an opponent|a player) would search a library, that player searches the top (\w+) cards of that library instead\.""")
    // akh chunk 06: Gideon of the Trials: "prevent all damage target permanent would deal" (after "Until your next turn, …" is read as a suffix)
    val PREVENT_ALL_DAMAGE_TARGET_WOULD_DEAL = Regex("""Prevent all (combat )?damage target (.+?) would deal (this turn|until your next turn)\.""")
    // akh chunk 06: Open into Wonder: 'Until end of turn, those creatures gain "…"' (also with the duration last)
    val THOSE_GAIN_QUOTED_UNTIL_EOT = Regex("""Until end of turn, (?:those creatures|they) gain "(.+)"\.?|(?:Those creatures|They) gain "(.+)" until end of turn\.""")
    // akh chunk 06: Watchers of the Dead: "Each opponent chooses two cards in their graveyard and exiles the rest."
    val EACH_CHOOSES_IN_GRAVEYARD_EXILES_REST = Regex("""Each (opponent|player) chooses (\w+) cards in their graveyard and exiles the rest\.""")
    // akh chunk 06: Gideon's Intervention: "Prevent all damage that would be dealt to you and permanents you control by sources with the chosen name."
    val PREVENT_DAMAGE_TO_BY_CHOSEN_NAME = Regex("""Prevent all (combat |noncombat )?damage that would be dealt to (you and )?(.+?) by sources with the chosen name\.""")
    // akh chunk 07: Soulstinger: "<kind> counter on this creature" (what "for each" counts)
    val KIND_COUNTER_ON = Regex("""(\S+) counter on (.+)""")
    // akh chunk 07: Bounty of the Luxa: "If no counters were removed this way, …" (after a removal of counters)
    val IF_NO_COUNTERS_REMOVED_THIS_WAY = Regex("""If no counters were removed this way, (.+)\.""")
}
