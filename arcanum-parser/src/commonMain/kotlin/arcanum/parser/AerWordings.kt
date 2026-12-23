package arcanum.parser

/** AER (Aether Revolt) wordings, read by the aer rules in [Sentences]. */
internal object Aer {
    // aer chunk 01: Heart of Kiran, "You may remove a loyalty counter from a planeswalker you control rather than pay Heart of Kiran's crew cost."
    // (keywords that are activated abilities: their cost is an activation cost, CR 118.9, 602.2b)
    val MAY_RATHER_THAN_PAY_KEYWORD_COST = Regex("""You may (.+?) rather than pay (.+)'s (crew|equip|saddle|cycling|reconfigure|fortify) cost\.""")
    // aer chunk 01: Gremlin Infestation, "enchanted artifact's controller" (CR 303.4e, 301.5d)
    private val ATTACHED_CONTROLLER = Regex("""(?:enchanted|equipped) (?:creature|artifact|land|enchantment|planeswalker|permanent)'s controller""")
    object AttachedController { operator fun contains(text: String) = ATTACHED_CONTROLLER.matches(text) }
}
