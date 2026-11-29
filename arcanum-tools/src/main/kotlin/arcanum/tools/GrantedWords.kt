package arcanum.tools

import arcanum.api.CardDefinition
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The kinds of ability that show their own printed words (a keyword has its own). */
private val WORDED = setOf("spell", "activated", "triggered", "static", "special-action")
/** The parts only an ability has. */
private val ABILITY_PARTS = setOf("instructions", "mechanics", "trigger", "cost")

/**
 * The abilities inside [definition]'s abilities (one an Equipment grants in quotes, a token's, an emblem's) that have no words
 * of their own: a host shows them by a stand-in ("Ability", "Triggered ability"), an error to players. Each as where it sits
 * (the keys down to it) and the printed line of the ability holding it.
 */
internal fun wordlessAbilities(definition: CardDefinition): List<String> {
    val found = ArrayList<String>()
    for (ability in definition.faces.flatMap { it.abilities }) {
        val root = abilityJson(ability)
        val line = ((root as? JsonObject)?.get("text") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: root.typeOrNull()
        fun walk(e: JsonElement, path: List<String>) {
            when (e) {
                is JsonObject -> {
                    // An ability, not a selector of the same name (a card category "spell", an ability kind "activated")
                    if (path.isNotEmpty() && e.typeOrNull() in WORDED && e.keys.any { it in ABILITY_PARTS } && "text" !in e)
                        found += "${e.typeOrNull()} ability without words at ${path.joinToString(" > ")}, in: $line"
                    e.forEach { (k, v) -> walk(v, path + listOfNotNull(e.typeOrNull()?.takeIf { k == "abilities" }, k)) }
                }
                is JsonArray -> e.forEach { walk(it, path) }
                else -> Unit
            }
        }
        walk(root, emptyList())
    }
    return found
}
