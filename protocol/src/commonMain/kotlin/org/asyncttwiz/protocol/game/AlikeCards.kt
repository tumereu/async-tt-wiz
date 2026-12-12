package org.asyncttwiz.protocol.game

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.view.ObjectView
import arcanum.engine.view.View
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * SYS-208 (owner, 2026-12-12: alike means identical in everything the rules may care about): which of [candidates] on [state] are
 * alike, so that a choice among them counts as one answer. Two cards are alike only when swapping them would go unnoticed by the
 * rules: the state with the two exchanged everywhere it names them (their objects, and every effect, Stack item, trigger, combat,
 * attachment, linked memory, pending choice, mana and logged event of the turns the rules may still ask about that names either)
 * is the state itself, and so are the two as the view sees them (their characteristics after every continuous effect). That covers
 * what the objects hold (summoning sickness, CR 302.6; uses of "only once each turn", CR 602.5b; counters, damage, statuses) and
 * everything held elsewhere that points at one of them (an Aura attached to it, an "until end of turn" effect on it, attacking or
 * blocking, a target of a spell, a delayed trigger naming it, "exiled with", what happened to it this turn). The comparison is
 * generic: the state's own serialized form, walked whole, so a place added to the state later is compared too.
 *
 * Timestamps (CR 613.7): the objects' own are not compared, since they are always different and order nothing but the effects of the
 * objects' own static abilities (CR 613.7a). Where those effects apply to the object itself, the order shows in its characteristics,
 * which are compared; where a static ability of one functions where it is and affects anything else, its place among other effects
 * can't be told from the two alone, so such cards are never alike. Also not compared: the timestamps and zone positions inside
 * logged events, the order of a list (the cards' places in a zone, the order of what happened at once) and the order of logged
 * events within a turn (what happened to each, and in which turn, is compared). The invoked key of a card is the first card found
 * alike to it, else the card itself; [apart] says why cards that look alike are not, for the device's record.
 */
internal class AlikeCards(private val state: GameState, candidates: Collection<ObjectId>) : (ObjectId) -> Any {
    private val reps = mutableMapOf<ObjectId, ObjectId>()
    private val notes = mutableListOf<String>()

    /** Why cards of the same name and visible state were found not alike, a few words each (at most [NOTES]). */
    val apart: List<String> get() = notes

    init {
        val named = candidates.distinct().filterIsInstance<ObjectId.Card>().filter { state.obj(it) != null }
            .groupBy { state.objOrThrow(it).let { o -> o.definition to o.face } }.values.filter { it.size > 1 }
        val groups = named.flatMap { same ->
            val bySurface = same.groupBy { surface(it) }
            if (bySurface.size > 1 && notes.size < NOTES) {
                val (one, other) = bySurface.keys.take(2)
                notes += "${name(same.first())} ${bySurface.getValue(one).first()} not alike ${bySurface.getValue(other).first()}: " +
                    one.keys.filter { one[it] != other[it] }.joinToString(", ")
            }
            bySurface.values.filter { it.size > 1 }
        }
        if (groups.isNotEmpty()) {
            val units = StateUnits(state)
            val view by lazy { Engine.view(state) }
            val statics by lazy { groups.flatten().filter { staticOnOthers(view, it) }.toSet() }
            for (group in groups) {
                val found = mutableListOf<ObjectId.Card>()
                for (id in group) {
                    var why: String? = null
                    val rep = found.firstOrNull { r ->
                        why = units.apart(r, id)
                            ?: "a static ability affecting others (timestamps, CR 613.7a)".takeIf { r in statics || id in statics }
                            ?: viewApart(view, r, id)
                        why == null
                    }
                    if (rep != null) reps[id] = rep
                    else {
                        if (found.isNotEmpty() && notes.size < NOTES) notes += "${name(id)} $id not alike ${found.first()}: $why"
                        found += id
                    }
                }
            }
        }
    }

    override fun invoke(id: ObjectId): Any = reps[id] ?: id

    private fun name(id: ObjectId): String = state.obj(id)?.definition?.faces?.firstOrNull()?.name ?: "?"

    /** What any two alike cards share as they are, a quick first sort before the whole comparison. */
    private fun surface(id: ObjectId): Map<String, Any?> = state.objOrThrow(id).let { o ->
        mapOf("zone" to o.zone, "owner" to o.owner, "controller" to o.controller, "token" to o.token, "tapped" to o.tapped,
            "face down" to o.faceDown, "phased out" to o.phasedOut, "marks" to o.marks, "counters" to o.counters.map { it.kind to it.count },
            "damage" to o.damage, "controlled since" to o.controlSince, "linked" to o.linked, "cast" to o.cast, "statuses" to o.statuses)
    }

    /** Whether [id] has a static ability that functions where it is and affects anything but itself: its own timestamp orders
     * that ability's effects among others' (CR 613.7a). */
    private fun staticOnOthers(view: View, id: ObjectId): Boolean {
        val zone = state.objOrThrow(id).zone
        return view[id]?.characteristics?.abilities.orEmpty().any { a ->
            val static = a.ability as? Ability.Static
            static != null && (zone == Zone.Battlefield || static.functionsIn?.contains(zone) == true) &&
                static.affects != Affected.Objects(arcanum.api.Objects.Self)
        }
    }

    /** Why [a] and [b] differ as the view sees them (their characteristics and the rules applied to them, timestamps aside), or null. */
    private fun viewApart(view: View, a: ObjectId.Card, b: ObjectId.Card): String? {
        fun seen(id: ObjectId): JsonElement? = view[id]?.let { v ->
            Swapped.strip(JsonObject(EngineJson.json.encodeToJsonElement(ObjectView.serializer(), v).let { it as JsonObject } - "obj"))
        }
        val sa = seen(a) ?: return "not in the view"
        val sb = seen(b) ?: return "not in the view"
        return if (Swapped.canon(Swapped.swap(sa, a, b)) == Swapped.canon(sb)) null else "their characteristics or rules differ"
    }

    private companion object {
        const val NOTES = 3
    }
}

/**
 * [state] serialized and cut into units for [apart]: each object, Stack item, effect, delayed trigger, player and logged event its
 * own unit, every other part of the state one unit (the open decision left out: it is the choice being judged); card definitions
 * are written as references.
 */
private class StateUnits(state: GameState) {
    private class Unit(val label: String, val element: JsonElement, val names: Set<String>)

    private val definitions = mutableMapOf<JsonElement, Int>()
    private val units = mutableListOf<Unit>()

    init {
        val json = EngineJson.json.encodeToJsonElement(GameState.serializer(), state) as JsonObject
        for ((key, value) in json) when {
            key in PER_ENTRY && value is JsonObject -> for ((k, v) in value) add(key, JsonArray(listOf(JsonPrimitive(key), JsonPrimitive(k), v)))
            key == LOG && value is JsonArray -> value.forEach { entry -> add("$key ${turnOf(entry)}", logged(entry)) }
            key == PENDING && value is JsonObject -> add(key, JsonArray(listOf(JsonPrimitive(key), JsonObject(value - DECISION))))
            value is JsonArray -> value.forEach { add(key, JsonArray(listOf(JsonPrimitive(key), it))) }
            else -> add(key, JsonArray(listOf(JsonPrimitive(key), value)))
        }
    }

    private fun add(label: String, element: JsonElement) {
        val names = mutableSetOf<String>()
        val compact = compact(element, names)
        units += Unit(label, compact, names)
    }

    /** [element] with definitions as references, its strings collected in [names] (a card object's id by its card). */
    private fun compact(element: JsonElement, names: MutableSet<String>): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (k, v) ->
            names += Swapped.cardOf(k) ?: k
            if (k == DEFINITION && v is JsonObject) JsonPrimitive("def#" + definitions.getOrPut(v) { definitions.size }) else compact(v, names)
        })
        is JsonArray -> JsonArray(element.map { compact(it, names) })
        is JsonPrimitive -> element.also { if (it.isString) names += Swapped.cardOf(it.content) ?: it.content }
        JsonNull -> element
    }

    /** A logged event as compared: its turn and its change, without timestamps and zone positions. */
    private fun logged(entry: JsonElement): JsonElement = JsonArray(listOf(JsonPrimitive(LOG), Swapped.strip(entry)))

    private fun turnOf(entry: JsonElement): String = "turn " + ((entry as? JsonObject)?.get("turn")?.jsonPrimitive?.content ?: "?")

    /**
     * Why [a] and [b] can be told apart, as the unit that tells them (the objects themselves, or where else the state names one of
     * them), or null when the state with them swapped is the same state: their own timestamps aside (see [AlikeCards]).
     */
    fun apart(a: ObjectId.Card, b: ObjectId.Card): String? {
        val touched = units.filter { a.card.value in it.names || b.card.value in it.names }
        val before = mutableMapOf<String, Int>()
        for (u in touched) {
            val c = Swapped.canon(own(u.element, a, b))
            before[c] = (before[c] ?: 0) + 1
        }
        for (u in touched) {
            val c = Swapped.canon(own(Swapped.swap(u.element, a, b), a, b))
            val n = before[c] ?: 0
            if (n == 0) return if (u.label == OBJECTS && (unitKey(u) == a.toKey() || unitKey(u) == b.toKey())) "their own state differs"
                else "named apart in ${u.label}"
            before[c] = n - 1
        }
        return null
    }

    private fun unitKey(u: Unit): String? = ((u.element as? JsonArray)?.getOrNull(1) as? JsonPrimitive)?.content

    private fun ObjectId.Card.toKey(): String = "c:${card.value}#$zoneChanges"

    /** An object unit of [a] or [b] without its own timestamps (the object's and its counters'). */
    private fun own(element: JsonElement, a: ObjectId.Card, b: ObjectId.Card): JsonElement {
        val parts = element as? JsonArray ?: return element
        if (parts.size != 3 || (parts[0] as? JsonPrimitive)?.content != OBJECTS) return element
        val key = (parts[1] as? JsonPrimitive)?.content
        if (key != a.toKey() && key != b.toKey()) return element
        val o = parts[2] as? JsonObject ?: return element
        val counters = (o[COUNTERS] as? JsonArray)?.let { list -> JsonArray(list.map { c -> (c as? JsonObject)?.let { JsonObject(it - TIMESTAMP) } ?: c }) }
        val stripped = (o - TIMESTAMP).let { if (counters != null) it + (COUNTERS to counters) else it }
        return JsonArray(listOf(parts[0], parts[1], JsonObject(stripped)))
    }

    private companion object {
        const val DEFINITION = "definition"
        const val OBJECTS = "objects"
        const val LOG = "log"
        /** The open decision is the choice being judged: its options, and hints such as Autotap's suggestion, name the cards. */
        const val PENDING = "pending"
        const val DECISION = "decision"
        const val TIMESTAMP = "timestamp"
        const val COUNTERS = "counters"
        val PER_ENTRY = setOf(OBJECTS, "stackItems", "effects", "delayedTriggers")
    }
}

/** JSON of the state as [AlikeCards] compares it. */
private object Swapped {
    private val UNCOMPARED = setOf("timestamp", "fromIndex", "toIndex")

    /** [element] without timestamps and zone positions (a move's, and a placed object's `index`). */
    fun strip(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.filterKeys { it !in UNCOMPARED && !(it == "index" && "obj" in element) }.mapValues { strip(it.value) })
        is JsonArray -> JsonArray(element.map(::strip))
        else -> element
    }

    /** [element] with the cards of [a] and [b] exchanged: every object id of either (the other's zone change count as far from its
     * current object's) and the card ids themselves. */
    fun swap(element: JsonElement, a: ObjectId.Card, b: ObjectId.Card): JsonElement {
        val ka = a.card.value
        val kb = b.card.value
        val shift = b.zoneChanges - a.zoneChanges
        fun text(s: String): String {
            if (s == ka) return kb
            if (s == kb) return ka
            val card = cardOf(s) ?: return s
            val n = s.substring(s.lastIndexOf('#') + 1).toIntOrNull() ?: return s
            return when (card) {
                ka -> "c:$kb#${n + shift}"
                kb -> "c:$ka#${n - shift}"
                else -> s
            }
        }
        fun walk(e: JsonElement): JsonElement = when (e) {
            is JsonObject -> JsonObject(e.entries.associate { (k, v) -> text(k) to walk(v) })
            is JsonArray -> JsonArray(e.map(::walk))
            is JsonPrimitive -> if (e.isString) JsonPrimitive(text(e.content)) else e
            JsonNull -> e
        }
        return walk(element)
    }

    /** [element] as text with every list's and object's entries in a fixed order, so the order of a list is not compared. */
    fun canon(element: JsonElement): String = when (element) {
        is JsonObject -> element.entries.map { (k, v) -> JsonPrimitive(k).toString() + ":" + canon(v) }.sorted().joinToString(",", "{", "}")
        is JsonArray -> element.map(::canon).sorted().joinToString(",", "[", "]")
        else -> element.toString()
    }

    /** The card of an object id's text (`c:<card>#<n>`), or null. */
    fun cardOf(s: String): String? {
        if (!s.startsWith("c:")) return null
        val hash = s.lastIndexOf('#')
        return if (hash > 2) s.substring(2, hash) else null
    }
}
