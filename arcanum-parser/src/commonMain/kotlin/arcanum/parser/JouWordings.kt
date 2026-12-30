package arcanum.parser

/** JOU (Journey into Nyx) wordings, read by the jou rules in [Sentences]. */
internal object Jou {
    // jou chunk 01: "Exile any number of target creatures and all Auras attached to them."
    val EXILE_TARGETS_AND_ATTACHED = Regex("""Exile ((?:any number of|up to \w+|two|three) target .+?) and all (\w+) attached to them\.""")
    // jou chunk 01: "Any number of target creatures you control each become a copy of that creature until end of turn." (the one chosen before)
    val TARGETS_EACH_BECOME_COPY = Regex("""((?:Any number of|Up to \w+|Two|Three) target .+?) each become a copy of that (?:creature|permanent) until end of turn\.""")
}
