package arcanum.engine.trigger

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.ObjectFilter
import arcanum.engine.action.Act
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Context
import arcanum.engine.query.Lki
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.TriggerEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * cr 06: whether the order of two waiting triggers can't matter, so their controller isn't asked for it (CR 603.3b, P5): the same ability of
 * the same source, whose instructions read nothing of the event ("you gain 1 life"), or only what is the same in both events, and that
 * refer to the same objects or to tokens alike ("return that card" of two creatures that died are two different abilities to order).
 */
internal object Interchangeable {
    /** vcube chunk 01: the monarch dealt combat damage by several creatures one player controls (CR 726.2): whichever resolves first, that player
     * becomes the monarch. */
    private fun samePlayerBecomesMonarch(act: Act, a: WaitingTrigger, b: WaitingTrigger): Boolean {
        if (a.origin != arcanum.engine.turn.Monarch.RULE || a.origin != b.origin || a.ability != b.ability) return false
        fun controllers(t: WaitingTrigger) = t.event.objects.flatMap { it.ids }.map { act.controllerOf(it) }
        return controllers(a).let { null !in it && it == controllers(b) }
    }

    fun are(act: Act, a: WaitingTrigger, b: WaitingTrigger): Boolean {
        if (samePlayerBecomesMonarch(act, a, b)) return true
        if (a.ability != b.ability || a.source != b.source) return false
        if (a.names == b.names && a.event == b.event) return true
        val ability = a.ability as? Ability.Triggered ?: return false
        val read = mutableSetOf<String>()
        val history = mutableSetOf<JsonObject>()
        collect(json.encodeToJsonElement(Instructions.serializer(), ability.instructions), read, history)
        ability.interveningIf?.let { collect(json.encodeToJsonElement(Condition.serializer(), it), read, history) }
        val tokens = Alike(act, a, combat = read.any { type -> COMBAT.any { it in type } }, history.map { json.decodeFromJsonElement(ObjectFilter.serializer(), it) })
        return sameNames(tokens, a.names, b.names) && sameEvent(tokens, read, a.event, b.event)
    }

    /** What the types that read an object's part in the combat have in their names ("attacked-by", "defending-player-of", "blocked-by"). */
    private val COMBAT = listOf("attack", "defend", "block")

    /** emn fixes: the filters that ask what happened to an object or what it did ("if it attacked this turn"), which its snapshot doesn't show. */
    private val HISTORY = setOf("this-turn", "this-combat", "crewed-this-turn", "crewed-by", "saddled-this-turn", "summoning-sick", "has-dealt-damage", "has-dealt-combat-damage")

    private fun sameEvent(tokens: Alike, read: Set<String>, a: TriggerEvent, b: TriggerEvent): Boolean {
        if (a == b) return true
        fun ids(e: TriggerEvent, role: EventRole) = e.objects.filter { it.role == role }.flatMap { it.ids }
        return (a.objects + b.objects).map { it.role }.distinct().all { role ->
            role(role) !in read || sameObjects(tokens, ids(a, role), ids(b, role))
        } && ("event-player" !in read || a.players == b.players) &&
            ("event-controller" !in read || a.controllers == b.controllers) &&
            ("event-amount" !in read || a.amount == b.amount) &&
            ("event-x" !in read || a.x == b.x) &&
            ("highest-event-roll" !in read || a.rolls == b.rolls) &&
            ("put-event-counter-kinds" !in read || a.counterKinds == b.counterKinds)
    }

    /** The parts of an event [element] reads, by their type's name; an object's with its role ([role]); and the [HISTORY] filters in it. */
    private fun collect(element: JsonElement, found: MutableSet<String>, history: MutableSet<JsonObject>) {
        when (element) {
            is JsonObject -> {
                val type = (element["type"] as? JsonPrimitive)?.content
                if (type == "event") found += "event ${element["role"]}" else if (type != null) found += type
                if (type in HISTORY) history += element
                element.values.forEach { collect(it, found, history) }
            }
            is JsonArray -> element.forEach { collect(it, found, history) }
            is JsonPrimitive -> {}
        }
    }

    private fun role(role: EventRole): String = "event ${json.encodeToJsonElement(EventRole.serializer(), role)}"

    private fun sameNames(tokens: Alike, a: Bindings, b: Bindings): Boolean = a == b || a.values.keys == b.values.keys &&
        a.values.all { (name, value) ->
            val other = b[name]
            value == other || value is NamedValue.Objects && other is NamedValue.Objects && sameObjects(tokens, value.ids, other.ids)
        }

    private fun sameObjects(tokens: Alike, a: List<ObjectId>, b: List<ObjectId>): Boolean =
        a == b || a.size == b.size && a.zip(b).all { (x, y) -> x == y || tokens.are(x, y) }

    /**
     * Two tokens nothing tells apart (two of a kind that entered or died together), so an ability about one is as good as about the other: each as it is or last was, itself
     * and its times left out. emn fixes: an ability has the timestamp of the object it is printed on (CR 613.7d) and a counter that of its putting, which only
     * order what applies to the one token: its characteristics show that. With [combat], for a text that reads what one attacks or blocks, their parts in the combat too:
     * tokens attacking different players differ. Each of [history], what the text asks of the past, must hold for both or for neither: a token that attacked this
     * turn and one that didn't differ in "if it attacked this turn".
     */
    private class Alike(val act: Act, trigger: WaitingTrigger, val combat: Boolean, val history: List<ObjectFilter>) {
        private val evaluator by lazy { act.evaluator(Context(you = trigger.controller, self = trigger.source)) }

        fun are(x: ObjectId, y: ObjectId): Boolean {
            val a = seen(x) ?: return false
            val b = seen(y) ?: return false
            return (a.copy(id = y) == b || a.characteristics?.name == b.characteristics?.name && timeless(a) == timeless(b)) &&
                (!combat || combatPart(x) == combatPart(y)) && history.all { evaluator.matches(it, x) == evaluator.matches(it, y) }
        }

        // cr 48: a merged permanent is of the cards in it too, whichever component makes it a token (CR 731.2d, 731.3)
        private fun seen(id: ObjectId): ObjectSnapshot? = (act.snapshot(id) ?: Lki.find(act.state, id))
            ?.takeIf { it.token && (act.state.obj(id) ?: Lki.move(act.state, id)?.before)?.merged != true }
            // soi fixes: whether it blocked or was blocked tells two tokens apart only for a text that reads it
            ?.let { if (combat) it else it.withoutBlocks() }

        private fun timeless(seen: ObjectSnapshot): JsonElement {
            val own = json.encodeToJsonElement(ObjectId.serializer(), seen.id)
            fun rewrite(e: JsonElement): JsonElement = when (e) {
                is JsonObject -> JsonObject(e.filterKeys { it != "timestamp" }.mapValues { rewrite(it.value) })
                is JsonArray -> JsonArray(e.map(::rewrite))
                is JsonPrimitive -> if (e == own) SELF else e
            }
            return rewrite(json.encodeToJsonElement(ObjectSnapshot.serializer(), seen))
        }

        /** What [id] attacks, or attacked before it was removed from combat (CR 508.5), what it blocks and what blocks it. */
        private fun combatPart(id: ObjectId): List<Any?> {
            val now = act.state.combat ?: return emptyList()
            val attacks = now.attackers.firstOrNull { it.id == id } ?: evaluator.attackedBefore(id)
            return listOf(attacks?.let { listOf(it.target, it.blocked, it.targetRemoved, it.band, it.defender, it.targetController, it.atPlaneswalker, it.atBattle) },
                now.blockers.firstOrNull { it.id == id }?.attackers, now.blockers.filter { id in it.attackers }.map { it.id })
        }
    }

    private val SELF = JsonPrimitive("self")

    private val json = Json { encodeDefaults = false }
}
