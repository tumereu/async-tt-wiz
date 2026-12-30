package arcanum.parser

/** THS (Theros) wordings, read by the ths rules in [Sentences]. */
internal object Ths {
    // ths chunk 05: "For each creature exiled this way, its controller draws a card." after the exile or destruction
    val FOR_EACH_GONE_THIS_WAY_ITS_PLAYER = Regex("""For each (.+?) (exiled|destroyed) this way, (its (?:controller|owner) .+)""")
    // how the instruction of a "for each <object>" names that object
    val ITS_PLAYER = Regex("""\b[Ii]ts (?:controller|owner)\b""")
    val ITS_CONTROLLER = Regex("""\b[Ii]ts controller\b""")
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
    val CONTROLLER_OF_TARGET_COPIES_IT = Regex("""The controller of target (.+?) copies it\. That player may choose new targets for the copy\.""")
}
