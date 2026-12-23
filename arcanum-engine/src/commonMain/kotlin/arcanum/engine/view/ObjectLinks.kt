package arcanum.engine.view

import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One kind of link the rules keep between an object and others ([ObjectView.links]), seen from the object: each kind has its
 * other way, which the linked objects' views carry.
 */
@Serializable
sealed interface LinkKind {
    /** Its linked abilities' memory under [key] names the linked objects (CR 607.2a): the cards exiled "with" it, its imprinted
     * or hideaway card, the cards used to craft it, a chosen object ("chosen" keys); the key is the card memory's own (a keyword's
     * id for the keyword table's memories). */
    @Serializable @SerialName("remembers") data class Remembers(val key: String) : LinkKind

    /** The linked objects remember it under [key] ([Remembers] the other way). */
    @Serializable @SerialName("remembered-by") data class RememberedBy(val key: String) : LinkKind

    /** The linked objects were exiled until it leaves the battlefield (CR 610.3): they return when it does; [phasedOut]: they
     * phased out until then instead (CR 702.26). */
    @Serializable @SerialName("holds") data class Holds(val phasedOut: Boolean = false) : LinkKind

    /** It was exiled (or [phasedOut]) until the linked objects leave the battlefield ([Holds] the other way). */
    @Serializable @SerialName("held-by") data class HeldBy(val phasedOut: Boolean = false) : LinkKind

    /** It haunts the linked creature (CR 702.55b). */
    @Serializable @SerialName("haunts") data object Haunts : LinkKind

    /** The linked cards haunt it ([Haunts] the other way). */
    @Serializable @SerialName("haunted-by") data object HauntedBy : LinkKind

    /** It is paired with the linked creature by soulbond (CR 702.95b); each of the pair has this link. */
    @Serializable @SerialName("paired-with") data object PairedWith : LinkKind
}

/** A link of [kind] from an object to [objects], each an object that exists now, in the order the rules state keeps them. */
@Serializable
data class ObjectLink(val kind: LinkKind, val objects: List<ObjectId>)

/**
 * The links the rules state keeps between objects, both ways, for [ObjectView.links]: the card memory of linked abilities
 * ([arcanum.engine.state.GameObject.linked], CR 607.2a; haunt's under its keyword's id, CR 702.55b), the "until it leaves the
 * battlefield" returns waiting as one-shot delayed triggers (CR 610.3) and soulbond pairs (CR 702.95b). Only objects that exist
 * now are linked: a card that left its zone is a new object (CR 400.7), no longer linked.
 */
internal object ObjectLinks {
    fun of(state: GameState): Map<ObjectId, List<ObjectLink>> {
        val links = LinkedHashMap<ObjectId, LinkedHashMap<LinkKind, MutableList<ObjectId>>>()
        fun link(from: ObjectId, kind: LinkKind, to: List<ObjectId>) {
            if (to.isEmpty()) return
            val objects = links.getOrPut(from) { LinkedHashMap() }.getOrPut(kind) { mutableListOf() }
            to.forEach { if (it !in objects) objects += it }
        }
        fun existing(ids: List<ObjectId>, self: ObjectId?) = ids.filter { it != self && state.obj(it) != null }
        for (o in state.objects.values) {
            for ((kept, value) in o.linked.values) {
                val key = arcanum.engine.query.GrantedMemory.plainKey(kept)
                if (key.startsWith("$") || value !is NamedValue.Objects) continue
                val ids = existing(value.ids, o.id)
                if (key == arcanum.api.Keyword.Haunt.id) {
                    link(o.id, LinkKind.Haunts, ids)
                    ids.forEach { link(it, LinkKind.HauntedBy, listOf(o.id)) }
                } else {
                    link(o.id, LinkKind.Remembers(key), ids)
                    ids.forEach { link(it, LinkKind.RememberedBy(key), listOf(o.id)) }
                }
            }
            for (status in o.statuses) if (status is ObjectStatus.PairedWith) link(o.id, LinkKind.PairedWith, existing(listOf(status.other), o.id))
        }
        for (delayed in state.delayedTriggers.values) {
            if (!delayed.oneShot) continue
            val sources = (delayed.names[arcanum.engine.resolution.Effects.UNTIL_SOURCE] as? NamedValue.Objects)?.ids ?: continue
            val held = (delayed.names[arcanum.engine.resolution.Effects.UNTIL_RETURNED] as? NamedValue.Objects)?.ids ?: continue
            val phasedOut = delayed.instructions.steps.any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.PhaseIn }
            val from = existing(sources, null)
            val to = existing(held, null)
            if (from.isEmpty() || to.isEmpty()) continue
            from.forEach { link(it, LinkKind.Holds(phasedOut), to) }
            to.forEach { link(it, LinkKind.HeldBy(phasedOut), from) }
        }
        return links.mapValues { (_, kinds) -> kinds.map { (kind, objects) -> ObjectLink(kind, objects) } }
    }
}
