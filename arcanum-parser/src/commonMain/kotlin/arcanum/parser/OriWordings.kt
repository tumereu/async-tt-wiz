package arcanum.parser

/** Magic Origins (ori): regular expressions of the wordings read in [Sentences]. */
internal object Ori {
    // ori chunk 01: spell mastery (an ability word, CR 207.2c), "If …, you may do more of what the paragraph before did"
    // Gather the Pack: "put up to two creature cards from among the revealed cards into your hand instead of one."
    val IF_PUT_UP_TO_N_INSTEAD_OF_ONE = Regex("""If (.+?), put up to (\w+) (.+? cards) from among the revealed cards into your hand instead of one\.""")
    // Nissa's Pilgrimage: "search your library for up to three basic Forest cards instead of two."
    val IF_SEARCH_FOR_UP_TO_N_INSTEAD = Regex("""If (.+?), search your library for up to (\w+) (.+? cards) instead of (\w+)\.""")
    // Talent of the Telepath: "you may cast up to two instant and/or sorcery spells from among the revealed cards instead of one."
    val IF_MAY_CAST_UP_TO_N_INSTEAD_OF_ONE = Regex("""If (.+?), you may cast up to (\w+) (.+?) spells from among the revealed cards instead of one\.""")
    // Necromantic Summons: "that creature enters with two additional +1/+1 counters on it."
    val IF_THAT_CREATURE_ENTERS_WITH_ADDITIONAL = Regex("""If (.+?), that creature enters with (\w+) additional (\S+) counters? on it\.""")
    // Psychic Rebuttal: "you may copy the spell countered this way."
    val IF_MAY_COPY_COUNTERED = Regex("""If (.+?), you may copy the spell countered this way\.""")
    // Talent of the Telepath: "You may cast an instant or sorcery spell from among them without paying its mana cost." (one, CR 608.2g)
    val MAY_CAST_ONE_FROM_AMONG_FREE = Regex("""You may cast an? (.+?) spell from among them without paying its mana cost\.""")
    // Ravaging Blaze: "[this] also deals X damage to that creature's controller."
    val ALSO_DEALS_TO_THAT_CONTROLLER = Regex("""(.+?) also deals (\d+|X) damage to that (creature|permanent)'s controller\.""")
    // Animist's Awakening: "untap those lands."
    val UNTAP_THOSE = Regex("""Untap those (\w+)s\.""")
}
