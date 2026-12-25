package arcanum.engine.trigger

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.engine.action.Act
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Lki
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TriggerEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * cr 06: whether the order of two waiting triggers can't matter, so their controller isn't asked for it (CR 603.3b, P5): the same ability of
 * the same source, whose instructions read nothing of the event ("you gain 1 life"), or only what is the same in both events, and that
 * refer to the same objects ("return that card" of two creatures that died are two different abilities to order).
 */
internal object Interchangeable {
    fun are(act: Act, a: WaitingTrigger, b: WaitingTrigger): Boolean = samePlayerBecomesMonarch(act, a, b) ||
        a.ability == b.ability && a.source == b.source && sameNames(act, a.names, b.names) &&
            (a.event == b.event || sameEvent(act, a.ability as? Ability.Triggered ?: return false, a.event, b.event))

    /** vcube chunk 01: the monarch dealt combat damage by several creatures one player controls (CR 726.2): whichever resolves first, that player
     * becomes the monarch. */
    private fun samePlayerBecomesMonarch(act: Act, a: WaitingTrigger, b: WaitingTrigger): Boolean {
        if (a.origin != arcanum.engine.turn.Monarch.RULE || a.origin != b.origin || a.ability != b.ability) return false
        fun controllers(t: WaitingTrigger) = t.event.objects.flatMap { it.ids }.map { act.controllerOf(it) }
        return controllers(a).let { null !in it && it == controllers(b) }
    }

    private fun sameEvent(act: Act, ability: Ability.Triggered, a: TriggerEvent, b: TriggerEvent): Boolean {
        val read = mutableSetOf<String>()
        collect(json.encodeToJsonElement(Instructions.serializer(), ability.instructions), read)
        ability.interveningIf?.let { collect(json.encodeToJsonElement(Condition.serializer(), it), read) }
        fun ids(e: TriggerEvent, role: EventRole) = e.objects.filter { it.role == role }.flatMap { it.ids }
        return (a.objects + b.objects).map { it.role }.distinct().all { role ->
            role(role) !in read || sameObjects(act, ids(a, role), ids(b, role))
        } && ("event-player" !in read || a.players == b.players) &&
            ("event-amount" !in read || a.amount == b.amount) &&
            ("event-x" !in read || a.x == b.x) &&
            ("highest-event-roll" !in read || a.rolls == b.rolls) &&
            ("put-event-counter-kinds" !in read || a.counterKinds == b.counterKinds)
    }

    /** The parts of an event [element] reads, by their type's name; an object's with its role ([role]). */
    private fun collect(element: JsonElement, found: MutableSet<String>) {
        when (element) {
            is JsonObject -> {
                val type = (element["type"] as? JsonPrimitive)?.content
                if (type == "event") found += "event ${element["role"]}" else if (type != null) found += type
                element.values.forEach { collect(it, found) }
            }
            is JsonArray -> element.forEach { collect(it, found) }
            is JsonPrimitive -> {}
        }
    }

    private fun role(role: EventRole): String = "event ${json.encodeToJsonElement(EventRole.serializer(), role)}"

    private fun sameNames(act: Act, a: Bindings, b: Bindings): Boolean = a == b || a.values.keys == b.values.keys &&
        a.values.all { (name, value) ->
            val other = b[name]
            value == other || value is NamedValue.Objects && other is NamedValue.Objects && sameObjects(act, value.ids, other.ids)
        }

    private fun sameObjects(act: Act, a: List<ObjectId>, b: List<ObjectId>): Boolean =
        a == b || a.size == b.size && a.zip(b).all { (x, y) -> x == y || alike(act, x, y) }

    /** Two tokens nothing tells apart (two of a kind that entered or died together), so an ability about one is as good as about the other. */
    private fun alike(act: Act, x: ObjectId, y: ObjectId): Boolean {
        fun seen(id: ObjectId) = (act.snapshot(id) ?: Lki.find(act.state, id))?.takeIf { it.token }?.copy(id = x)
        return seen(x)?.let { it == seen(y) } == true
    }

    private val json = Json { encodeDefaults = false }
}
