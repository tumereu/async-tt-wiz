package arcanum.parser

/** Regular expressions of Adventures in the Forgotten Realms (afr) wordings read in [Sentences]. */
internal object Afr {
    // afr chunk 01: "For each opponent, you create a 2/2 black Zombie creature token unless that player sacrifices a creature of their choice."
    val FOR_EACH_UNLESS = Regex("""[Ff]or each (opponent|player), (.+?) unless (?:that player|they) (.+)\.""")
    // afr chunk 01: "up to one target creature becomes a Bird with base power and toughness 1/1 and flying until end of turn."
    val BECOMES_SUBTYPE_BASE_PT_UNTIL_EOT = Regex("""((?:[Uu]p to one )?(?:[Oo]ther )?[Tt]arget .+?) becomes an? ([A-Z]\w+(?: [A-Z]\w+)*) with base power and toughness (\d+)/(\d+)(?: and ([a-z, ]+?))? until end of turn\.""")
    // afr chunk 01: "Each opponent can't venture into the dungeon more than once each turn."
    val CANT_VENTURE_MORE_THAN_ONCE = Regex("""(Each opponent|Each player|You) can't venture into the dungeon more than once each turn\.""")
}
