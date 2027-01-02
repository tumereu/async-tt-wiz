package arcanum.parser

/** Regular expressions of Born of the Gods (bng) wordings read in [Sentences]. */
internal object Bng {
    // bng chunk 01: "That permanent is an enchantment in addition to its other types." (Arbiter of the Ideal)
    val THAT_PERMANENT_IS_ALSO = Regex("""That permanent is an? (artifact|creature|enchantment|land) in addition to its other types\.""")
    // bng chunk 02: "This creature and enchanted creature each get +1/+1 for each creature you control and +1/+1 for each Aura you control." (Eidolon of
    // Countless Battles); the second count is optional
    val SELF_AND_ATTACHED_GET_FOR_EACH = Regex("""(.+) and (?:enchanted|equipped) creature each get ([+-]\d+)/([+-]\d+) for each (.+?)(?: and ([+-]\d+)/([+-]\d+) for each (.+))?\.""")
    // bng chunk 03: 'It gains haste and "When this creature dies, return it to its owner's hand."' (Flame-Wreathed Phoenix), no duration
    val IT_GAINS_AND_QUOTED = Regex("""It gains ([a-z ,]+?) and "(.+)"\.?""")
    // bng chunk 04: "spell with the same name as a card exiled with this creature" (Mindreaver)
    val SAME_NAME_AS_EXILED_WITH = Regex("""(.+?) with the same name as a card exiled with (.+)""")
    // bng chunk 05a: "Creatures your opponents control lose flying and can't have or gain flying." (Archetype of Imagination)
    val LOSE_AND_CANT_HAVE = Regex("""(.+) lose ([a-z ]+) and can't have or gain ([a-z ]+)\.""")
    // bng chunk 05a: "This creature has hexproof unless it's attacking or blocking." (Tromokratis)
    val HAS_KEYWORD_UNLESS = Regex("""(.+) has ([a-z ]+) unless (.+)\.""")
    val BLOCKED_ONLY_BY_ALL = Regex("""(.+) can't be blocked unless all creatures defending player controls block (?:it|him|her)\.""")
    // bng chunk 05a: "Creatures with power less than the number of Islands you control can't block this creature." (Kraken of the Straits)
    val CREATURES_CANT_BLOCK_SELF = Regex("""(Creatures .+) can't block (.+)\.""")
    // bng chunk 05a: "create a 1/1 white Cat Soldier creature token with vigilance that's blocking that creature." (Brimaz, King of Oreskos)
    val TOKEN_BLOCKING_THAT_CREATURE = Regex("""([Cc]reate .+? tokens?(?: .+?)?) that(?:'s| are) blocking that creature\.""")
    // bng chunk 05a: Vortex Elemental
    val PUT_SELF_AND_COMBATANTS_ON_LIBRARIES =
        Regex("""Put (.+?) and each (.+?) blocking or blocked by it on top of their owners' libraries, then those players shuffle\.""")
    // bng chunk 05b: "you may exchange control of this creature and that spell." (Perplexing Chimera)
    val EXCHANGE_CONTROL_OF_SELF_AND_THAT_SPELL = Regex("""Exchange control of (.+) and that spell\.""")
    // bng chunk 05c: "Target creature and all other creatures with the same name as that creature get -3/-3 until end of turn." (Bile Blight)
    val TARGET_AND_SAME_NAME_GET =
        Regex("""Target (.+?) and all other (.+?) with the same name as that (?:creature|permanent) get ([+-](?:\d+|X))/([+-](?:\d+|X)) until end of turn\.""")
    // bng chunk 05c: Whims of the Fates
    val EACH_SEPARATES_INTO_THREE_PILES_SACRIFICES_ONE = Regex("""Starting with you, each player separates all (.+?) they control into three piles\. """ +
        """Then each player chooses one of their piles at random and sacrifices those permanents\.""")
    // bng fixes: "put the exiled card into its owner's hand", "put the exiled card on the bottom of its owner's library"; group 1: onto the battlefield
    val MOVES_THE_EXILED_CARD = Regex("""\b(?:[Pp]ut|[Rr]eturn) the exiled card (?:((?:on)?to the battlefield)|into|onto|to|on)\b""")
    val OTHER_OBJECT = Regex("""\b(?:creature|permanent|land|artifact|enchantment|planeswalker|spell|token)s?\b""", RegexOption.IGNORE_CASE)
}
