package arcanum.parser

/** Regular expressions of Born of the Gods (bng) wordings read in [Sentences]. */
internal object Bng {
    // bng chunk 01: "That permanent is an enchantment in addition to its other types." (Arbiter of the Ideal)
    val THAT_PERMANENT_IS_ALSO = Regex("""That permanent is an? (artifact|creature|enchantment|land) in addition to its other types\.""")
    // bng chunk 02: "This creature and enchanted creature each get +1/+1 for each creature you control and +1/+1 for each Aura you control." (Eidolon of
    // Countless Battles); the second count is optional
    val SELF_AND_ATTACHED_GET_FOR_EACH = Regex("""(.+) and (?:enchanted|equipped) creature each get ([+-]\d+)/([+-]\d+) for each (.+?)(?: and ([+-]\d+)/([+-]\d+) for each (.+))?\.""")
}
