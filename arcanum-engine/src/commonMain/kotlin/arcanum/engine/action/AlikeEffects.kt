package arcanum.engine.action

import arcanum.api.Duration
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * ktk fixes: whether two effects created by spells or abilities (two regeneration shields on one creature, CR 614.8, 701.19a; two "exile it instead")
 * give the same result whichever applies to an event and whichever is left for later, so nobody is asked which does (CR 616.1e). They do when they
 * say the same about the same objects and players: when and by what they were created, and what else their spell or ability named (what was
 * sacrificed for it), count only where something in them may read it.
 */
internal object AlikeEffects {
    /** [sources]: whether what created them is alike in all an effect may read. [amounts]: whether how much is left on each counts ("prevent the next
     * 3 damage", CR 615.7): not when all that could apply are shields alike, where the same is left in all whichever is used up first. */
    fun are(a: EffectObject, b: EffectObject, amounts: Boolean, sources: () -> Boolean): Boolean {
        if (a.id == b.id || (a.usesLeft == null) != (b.usesLeft == null) || (a.amountLeft == null) != (b.amountLeft == null)) return false
        if (amounts && a.amountLeft != b.amountLeft || a.createdTurn != b.createdTurn && a.duration !in ENDING_TOGETHER) return false
        // what the names they use stand for in place of the names: "creature" of one spell and "it" of another may be the same creature
        val one = Read(a)
        val other = Read(b)
        if (one.said != other.said) return false
        val read = one.types + other.types
        if (a.controller != b.controller && !PLAIN.containsAll(read)) return false
        if (read.all { it in PLAIN || it in YOURS }) return true
        // how often this turn the ability had been activated or resolved differs for each effect of one ability, and matters only where it is read
        fun names(e: EffectObject) = if ("ability-uses" in read) e.names.values else e.names.values - USES
        return names(a) == names(b) && sources()
    }

    private val USES = setOf(Evaluator.USES_ACTIVATED, Evaluator.USES_RESOLVED)

    /** What [effect] says ([said]), each name in it replaced by what it stands for, and the kinds of parts it has ([types]). */
    private class Read(private val effect: EffectObject) {
        val types = mutableSetOf<String>()
        val said: JsonElement = read(json.encodeToJsonElement(EffectObject.serializer(), effect.copy(id = arcanum.engine.state.EffectId(""), source = null,
            controller = arcanum.engine.state.PlayerId(""), timestamp = 0, createdTurn = 0, usesLeft = null, amountLeft = null, names = Bindings.EMPTY, text = null)))

        /** [within]: what [element] is, for parts of different kinds stored under one name ("damage" is an event and an effect). */
        private fun read(element: JsonElement, within: String = ""): JsonElement = when (element) {
            is JsonArray -> JsonArray(element.map { read(it) })
            is JsonObject -> {
                val type = (element["type"] as? JsonPrimitive)?.content
                if (type != null) types += within + type
                // what its source remembers, and a choice its controller makes
                if ("remember" in element) types += "remember"
                if ("optional" in element) types += "you"
                // a target or a name that isn't among its names is its source's
                if (type == "target" || type == "bound") (element["slot"] ?: element["name"]).let {
                    if (it !is JsonPrimitive || effect.names[it.content] == null) types += "self" }
                JsonObject(element.mapValues { (key, value) -> if (key == "type") value else read(value, if (key == "effect") "effect " else "") })
            }
            is JsonPrimitive -> if (!element.isString) element
                else effect.names[element.content]?.let { json.encodeToJsonElement(arcanum.engine.state.NamedValue.serializer(), it) } ?: element
        }
    }

    /** Durations that end for both at once, whenever each effect was created. */
    private val ENDING_TOGETHER = setOf(Duration.EndOfTurn, Duration.EndOfCombat, Duration.UntilYourNextTurn, Duration.Indefinitely)

    /** The parts (by the name they are stored under) that read neither the effect's source nor its controller. Any other part may: it only makes
     * effects count as different unless their sources, controllers and names are alike. */
    private val PLAIN = setOf(
        "replacement", "prevention",
        // events
        "destroyed", "zone-change", "damage", "source-and-recipient", "draw", "gain-life", "lose-life",
        // which objects and players
        "any", "and", "or", "not", "is", "target", "bound", "category", "literal", "type", "supertype", "subtype", "color", "colorless", "multicolored", "monocolored",
        "in-zone", "name", "fixed", "power", "toughness", "mana-value",
        "battlefield", "hand", "library", "graveyard", "exile", "stack", "command", "card", "token", "permanent", "spell",
        "artifact", "battle", "creature", "enchantment", "instant", "kindred", "land", "planeswalker", "sorcery", "basic", "legendary", "snow", "world",
        "eq", "ne", "lt", "le", "gt", "ge",
        // what happens instead: regeneration's steps, another destination, none of it, another amount
        "do", "effect remove-damage", "effect tap", "effect remove-from-combat", "destination", "skip", "multiply", "divide", "add",
        "end-of-turn", "end-of-combat", "indefinitely",
    )

    /** The parts that read its controller, "you", but nothing of its source. */
    private val YOURS = setOf("you", "opponent", "controlled-by", "owned-by", "your-next-turn", "end-of-your-next-turn")

    private val json = Json { encodeDefaults = false }
}
