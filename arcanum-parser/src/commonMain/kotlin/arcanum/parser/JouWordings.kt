package arcanum.parser

/** JOU (Journey into Nyx) wordings, read by the jou rules in [Sentences]. */
internal object Jou {
    // jou chunk 01: "Exile any number of target creatures and all Auras attached to them."
    val EXILE_TARGETS_AND_ATTACHED = Regex("""Exile ((?:any number of|up to \w+|two|three) target .+?) and all (\w+) attached to them\.""")
    // jou chunk 01: "Any number of target creatures you control each become a copy of that creature until end of turn." (the one chosen before)
    val TARGETS_EACH_BECOME_COPY = Regex("""((?:Any number of|Up to \w+|Two|Three) target .+?) each become a copy of that (?:creature|permanent) until end of turn\.""")
    // jou chunk 03: "Enchanted creature has double strike as long as it's an enchantment. Otherwise, prevent all damage that would be dealt by enchanted
    // creature." (the second rule in full words, where [Mkm.AS_LONG_AS_ITS_OTHERWISE] says "it")
    val AS_LONG_AS_ITS_OTHERWISE_FULL = Regex("""((?:Enchanted|Equipped) \w+) ((?:gets?|has|have|can't) .+?) as long as it's an? (.+?)\. Otherwise, ((?!it ).+\.)""")
    // jou chunk 03: "its controller adds an additional two mana in any combination of colors." (gtc chunk 10: "... one mana of any color.")
    val ITS_CONTROLLER_ADDS_ADDITIONAL = Regex("""Its controller adds an additional (one mana of any color|\w+ mana in any combination of colors)\.""")
}
