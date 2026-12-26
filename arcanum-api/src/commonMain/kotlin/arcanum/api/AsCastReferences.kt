package arcanum.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The conditions a card's abilities ask "as it was cast" ([Condition.AsCast]: "if you cast it during your main phase", "if you
 * controlled a Faerie as you cast this spell"), in any nested part: its own abilities and spell text, abilities it grants to other
 * objects or spells ("Creatures you control have \"When this creature enters, if you cast it during your main phase, ...\""), the
 * tokens and emblems it creates, and the expansions of its keyword abilities ([KeywordExpansions.expand]).
 *
 * An engine answers these as a spell's casting finishes (CR 601.2i), so that an ability of the permanent the spell becomes can ask
 * about the spell (CR 400.7d), whether the ability was printed on it, granted to the spell (CR 400.7a, b) or granted to the permanent
 * only later. Like [SubtypeReferences], it walks the definition's JSON form, so it sees every nested part without a visitor per type.
 */
object AsCastReferences {
    private val json = Json
    private val asCastName: String = json.encodeToJsonElement(Condition.serializer(), Condition.AsCast(Condition.And(emptyList())))
        .jsonObject.getValue("type").jsonPrimitive.content

    /** The inner conditions of the [Condition.AsCast] conditions anywhere in [face] ([FaceDefinition.asCastConditions], worked out once
     * per face). */
    fun of(face: FaceDefinition): List<Condition> = face.asCastConditions

    /** Those of every face of [definition]. */
    fun of(definition: CardDefinition): List<Condition> = definition.faces.flatMap { it.asCastConditions }.distinct()

    internal fun ofFace(face: FaceDefinition): List<Condition> {
        val found = LinkedHashSet<Condition>()
        collect(json.encodeToJsonElement(FaceDefinition.serializer(), face), found)
        face.abilities.filterIsInstance<Keyword>().forEach { keyword ->
            KeywordExpansions.expand(keyword)?.forEach { collect(json.encodeToJsonElement(Ability.serializer(), it), found) }
        }
        return found.toList()
    }

    private fun collect(element: JsonElement, found: MutableSet<Condition>) {
        when (element) {
            is JsonArray -> element.forEach { collect(it, found) }
            is JsonObject -> {
                val inner = element["condition"]
                if ((element["type"] as? JsonPrimitive)?.content == asCastName && inner is JsonObject)
                    runCatching { json.decodeFromJsonElement(Condition.serializer(), inner) }.getOrNull()?.let { found += it }
                element.values.forEach { collect(it, found) }
            }
            else -> Unit
        }
    }
}
