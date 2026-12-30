package arcanum.parser

/** Regular expressions of Born of the Gods (bng) wordings read in [Sentences]. */
internal object Bng {
    // bng chunk 01: "That permanent is an enchantment in addition to its other types." (Arbiter of the Ideal)
    val THAT_PERMANENT_IS_ALSO = Regex("""That permanent is an? (artifact|creature|enchantment|land) in addition to its other types\.""")
}
