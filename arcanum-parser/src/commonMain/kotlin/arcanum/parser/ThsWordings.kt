package arcanum.parser

/** THS (Theros) wordings, read by the ths rules in [Sentences]. */
internal object Ths {
    // ths chunk 05: "For each creature exiled this way, its controller draws a card." after the exile or destruction
    val FOR_EACH_GONE_THIS_WAY_ITS_PLAYER = Regex("""For each (.+?) (exiled|destroyed) this way, ((?:its|that \w+'s) (?:controller|owner) .+)""")
    // how the instruction of a "for each <object>" names that object
    val ITS_PLAYER = Regex("""\b[Ii]ts (?:controller|owner)\b""")
    val ITS_CONTROLLER = Regex("""\b[Ii]ts controller\b""")
    val THAT_ONES_PLAYER = Regex("""\bthat (\w+)'s (controller|owner)\b""")
    val ITS_PLAYER_DOES = Regex("""[Ii]ts (controller|owner) (.+)""")
    val PLAYER_DOES = Regex("""(draw|gain|lose|mill|discard|create)s? ((?:(?!\b(?:they|their|them|you|your)\b).)+)""")
    val THAT_ONE = Regex("""\bthat (\w+)""")
    val IT = Regex("""\b[Ii]ts?\b""")
    val QUOTED = Regex(""""[^"]*"""")
    // "Each of those creatures deals damage equal to its power to ..."
    val OF_THOSE = Regex("""of (?:those creatures|them)""")
    // ths chunk 06a
    val TARGET_FIGHTS_THAT_CREATURE = Regex("""Target (.+?) fights that creature\.""")
    val RETURN_THAT_AND_SACRIFICED_AT_NEXT_UPKEEP = Regex("""Return that card and the sacrificed card to the battlefield under your control at the beginning of your next upkeep\.""")
    // ths chunk 06b
    // cubes4 chunk 07: "to the battlefield" (Bloodbond March)
    val EACH_PLAYER_RETURNS_ALL = Regex("""Each player returns all (.+?) from their graveyard to (their hand|the battlefield)\.""")
    val EACH_PLAYER_TURNS_UP_THEN_PUTS = Regex("""Each player turns face up all cards they own exiled with (.+?), then puts all (.+? cards) among them onto the battlefield\.""")
    // m13 chunk 03a: also "from all hands and graveyards"
    val EXILE_ALL_HANDS_AND_GRAVEYARDS = Regex("""Exile all cards from all (opponents' )?hands and graveyards\.""")
    val YOU_GAIN_LIFE_EQUAL_TO_THAT_CARDS_MANA_VALUE = Regex("""You gain life equal to (?:that card's|the card's|its) mana value\.""")
    val UP_TO_X_TARGETS_GAIN = Regex("""[Uu]p to X target (.+?) (?:each )?gain (.+) until end of turn\.""")
    val CONTROLLER_OF_TARGET_COPIES_IT = Regex("""The controller of target (.+?) copies it\. That player may choose new targets for the copy\.""")
    // ths chunk 06c
    val CANT_ATTACK_DURING_EXTRA_TURNS = Regex("""(.+) can't attack during extra turns\.""")
    val AT_NEXT_END_OF_COMBAT_BLOCKED_BY = Regex("""At this turn's next end of combat, (tap|destroy) (?:each (\S+)|all (\S+)s) that (?:was|were) blocked by """ +
        """(one of those creatures|that creature) this turn( and it doesn't untap during its controller's next untap step)?\.""")
    // ths fixes 2
    val DONT_UNTAP_DURING_CONTROLLERS_NEXT = Regex("""(?:(?:Each|All) )?(.+?) (?:don't untap during their controllers?'s? next untap steps?|doesn't untap during its controller's next untap step)\.""")
    val TRUE_ONLY_NOW = Regex("""\b(?:(?:non)?(?:attacking|blocking)|(?:un)?blocked|this turn|this combat)\b""")
    // ths sweep
    val TAP_EACH_AND_IT = Regex("""((?:Tap|Untap) each [^.,]+?) and it ([^.]+\.)""")
    val TARGET_WORD = Regex("""\btargets?\b""", RegexOption.IGNORE_CASE)
    // words that go on with what was said before: "If you do, ...", "Then ...", "... that card", "... it"
    val REFERS_BACK = Regex("""^(?:If|When|Whenever|Otherwise|Then|At)\b|\b(?:it|its|that|those|them|they|their|this way|instead|new targets)\b""", RegexOption.IGNORE_CASE)
}
