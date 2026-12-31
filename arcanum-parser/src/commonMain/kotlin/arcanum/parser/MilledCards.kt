package arcanum.parser

import arcanum.api.Ability
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Value
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * "Mill a card. If it's a land card, …" where a replacement made it several cards ("they mill twice that many cards instead"): what asks about "the" card
 * gets an answer from each of them (CR 701.17d). A condition is true if one of the answers is, and what it then does with the card it does with each card it
 * is true for; a number is all of theirs added up. Each wording's rule reads one card ([Condition.ObjectMatches], [Combine.Single]); this looks at the
 * parsed ability, so none of them has to know what "it" is.
 */
// cr 65
internal object MilledCards {
    /** [ability] with what it asks about the one card it mills asked of every card milled. [text]: its printed text. */
    fun placed(ability: Ability, text: String): Ability {
        if (!MILL.containsMatchIn(text)) return ability
        val encoded = json(Ability.serializer(), ability)
        val names = mutableSetOf<String>()
        named(encoded, names)
        val asked = names.fold(encoded) { e, name -> asked(e, json(Objects.serializer(), Objects.Bound(name))) }
        return if (asked == encoded) ability else JSON.decodeFromJsonElement(Ability.serializer(), asked)
    }

    /** The names [e]'s instructions to mill one card give it. */
    private fun named(e: JsonElement, into: MutableSet<String>) {
        when (e) {
            is JsonObject -> {
                if (e.type == "mill" && e["count"] == ONE) (e["postBind"] as? JsonPrimitive)?.let { into += it.content }
                e.values.forEach { named(it, into) }
            }
            is JsonArray -> e.forEach { named(it, into) }
            else -> Unit
        }
    }

    private fun asked(e: JsonElement, card: JsonElement): JsonElement = when (e) {
        is JsonArray -> JsonArray(e.map { asked(it, card) })
        is JsonObject -> {
            val quality = if (e.type == "if") quality(e.getValue("condition"), card) else null
            val inner = JsonObject(e.mapValues { (_, v) -> asked(v, card) })
            when {
                quality != null -> JsonObject(inner + ("then" to those(inner.getValue("then"), card, json(Objects.serializer(), Objects.Where(objects(card), quality)))))
                e.type == "of" && e["objects"] == card && e["how"] == SINGLE -> JsonObject(inner + ("how" to TOTAL))
                else -> quality(e, card)?.let { any(card, it) } ?: inner
            }
        }
        else -> e
    }

    /** What the condition [e] asks of [card] alone; null: it is another condition. */
    private fun quality(e: JsonElement, card: JsonElement): ObjectFilter? {
        if ((e as? JsonObject)?.type !in CONDITIONS || !holds(e, card)) return null
        return when (val condition = JSON.decodeFromJsonElement(Condition.serializer(), e)) {
            is Condition.ObjectMatches -> condition.filter.takeIf { condition.objects == objects(card) }
            is Condition.Not -> quality(json(Condition.serializer(), condition.condition), card)?.let { ObjectFilter.Not(it) }
            is Condition.Compare -> (condition.left as? Value.Of)?.takeIf { it.objects == objects(card) && it.how == Combine.Single }?.let {
                when (it.property) {
                    NumericProperty.ManaValue -> ObjectFilter.ManaValue(condition.comparison, condition.right)
                    NumericProperty.Power -> ObjectFilter.Power(condition.comparison, condition.right)
                    NumericProperty.Toughness -> ObjectFilter.Toughness(condition.comparison, condition.right)
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun any(card: JsonElement, quality: ObjectFilter): JsonElement = json(Condition.serializer(),
        Condition.Compare(Value.Count(Objects.Where(objects(card), quality)), Comparison.AtLeast, Value.Fixed(1)))

    /** [e] with [those] in the place of [card], except where it is already narrowed. */
    private fun those(e: JsonElement, card: JsonElement, those: JsonElement): JsonElement = when {
        e == card -> those
        e is JsonObject -> JsonObject(e.mapValues { (_, v) -> those(v, card, those) })
        e is JsonArray -> JsonArray(e.map { those(it, card, those) })
        else -> e
    }

    private fun holds(e: JsonElement, card: JsonElement): Boolean = e == card || when (e) {
        is JsonObject -> e.values.any { holds(it, card) }
        is JsonArray -> e.any { holds(it, card) }
        else -> false
    }

    private fun objects(card: JsonElement): Objects = JSON.decodeFromJsonElement(Objects.serializer(), card)
    private fun <T> json(serializer: KSerializer<T>, value: T): JsonElement = JSON.encodeToJsonElement(serializer, value)
    private val JsonObject.type: String? get() = (this["type"] as? JsonPrimitive)?.content

    private val MILL = Regex("""\bmills?\b""", RegexOption.IGNORE_CASE)
    private val JSON = Json
    private val CONDITIONS = setOf("object-is", "not", "compare")
    private val ONE = json(Value.serializer(), Value.Fixed(1))
    private val SINGLE = json(Combine.serializer(), Combine.Single)
    private val TOTAL = json(Combine.serializer(), Combine.Total)
}
