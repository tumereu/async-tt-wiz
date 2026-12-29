package org.asyncttwiz.android

import arcanum.api.Mechanic
import arcanum.engine.change.Change
import arcanum.engine.state.GameObject
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import org.asyncttwiz.protocol.game.GameEvent

/**
 * HIS-244, HIS-254, HIS-062 (problem reports CEAT8F, 2R59LS): every object that left in the loaded events, as it was when it
 * left: a game log line names a target or a mana source as it was at its event however long ago, after the engine has
 * forgotten its last known information (it keeps this and the last turn's); and every spell or ability put on the Stack, as
 * it was when it left (fault PHKN2U: a trigger targeted turns ago). An object that existed at an event and has left
 * since left in a later event, and every later event is loaded, so its record is here. So is who controlled what another
 * player has gained control of since ([controllerAt]). Built in one pass over the events ([of]), no replay (owner rule: no
 * full-history rebuild).
 */
class Departed private constructor(private val entries: Map<ObjectId, Entry>,
    private val items: Map<ObjectId, StackItem> = emptyMap(), private val events: List<GameEvent> = emptyList(),
    private val taken: Map<ObjectId, List<Taken>> = emptyMap(), private val seenBefore: Map<ObjectId, ObjectSnapshot> = emptyMap()) {
    /** [obj] as it left (or as it was created, when no later event saw it leave), [seen] what everyone could see of it then
     * (D33), [event] the event it left in. */
    class Entry(val obj: GameObject, val seen: ObjectSnapshot?, val event: String) {
        /** Its name as it was (after layers when [seen] has it), or null. */
        val name: String? get() = seen?.characteristics?.name?.takeIf { it.isNotEmpty() }
            ?: obj.definition?.faces?.getOrNull(obj.face)?.name?.takeIf { it.isNotEmpty() }
    }

    /** [id]'s record, or null. */
    operator fun get(id: ObjectId): Entry? = entries[id]

    val size: Int get() = entries.size

    /** HIS-244 (fault PHKN2U): the spell or ability [id] on the Stack as it was when it last left it (else as it was put there),
     * or null: a log line names an ability targeted long ago by its source. */
    fun item(id: ObjectId): StackItem? = items[id]

    /** HIS-246, HIS-254 (faults XHRUM5, 2CYVZ5): [id] as a spell or ability of the loaded events kept it (its source, what it refers to), or
     * null: for an object that left before those events (a delayed trigger's spell, CR 603.7d). */
    fun snapshot(id: ObjectId): ObjectSnapshot? = seenBefore[id]

    /** In the loaded event number [at] another player gained control of an object that was [from]'s until then. */
    private class Taken(val at: Int, val from: PlayerId)

    /** HIS-244, CR 613.1b, 112.2 (push review 2026-12-24): who controlled the permanent or spell [id] at [event], when another player gained
     * control of it in that event or in a later one; null when none did: whoever controls it now, or did as it left. */
    fun controllerAt(id: ObjectId, event: String): PlayerId? {
        val since = taken[id] ?: return null
        val at = events.indexOfFirst { it.id == event }
        return if (at < 0) null else since.firstOrNull { it.at >= at }?.from
    }

    companion object {
        /** No events: nothing departed known (a text made without the loaded events, as a test's). */
        val NONE = Departed(emptyMap())

        /** The objects that left in [events] (oldest first): each as it left; one only created there as it was created. */
        fun of(events: List<GameEvent>): Departed {
            if (events.isEmpty()) return NONE
            val left = HashMap<ObjectId, Entry>()
            val created = HashMap<ObjectId, Entry>()
            val items = HashMap<ObjectId, StackItem>()
            val taken = HashMap<ObjectId, MutableList<Taken>>()
            val gained = HashMap<ObjectId, PlayerId>()
            val snapshots = HashMap<ObjectId, ObjectSnapshot>()
            fun keep(item: StackItem) { items[item.id] = item; item.snapshots.forEach { snapshots[it.id] = it } }
            for ((at, e) in events.withIndex()) for (c in e.engine?.changes.orEmpty()) when (c) {
                is Change.ZoneChange -> c.moves.forEach { m -> left[m.before.id] = Entry(m.before, m.seen, e.id) }
                is Change.Removed -> c.objects.forEach { p -> left[p.obj.id] = Entry(p.obj, null, e.id) }
                is Change.Created -> c.objects.forEach { p -> created[p.obj.id] = Entry(p.obj, null, e.id) }
                is Change.StackItemAdded -> keep(c.item)
                is Change.StackItemRemoved -> keep(c.item)
                is Change.ControlStart -> c.before?.player?.let { from -> if (from != c.after?.player) taken.getOrPut(c.id) { ArrayList() } += Taken(at, from) }
                // A spell's controller changes with the effect itself (CR 112.2); a permanent's is noticed after it (ControlStart)
                is Change.EffectAdded -> if (c.effect.mechanics.any { it is Mechanic.ControlledBy }) for (id in c.effect.locked.orEmpty()) {
                    val spell = items[id] ?: continue
                    taken.getOrPut(id) { ArrayList() } += Taken(at, gained.put(id, c.effect.controller) ?: spell.controller)
                }
                else -> {}
            }
            for ((id, entry) in created) left.getOrPut(id) { entry }
            return Departed(left, items, events, taken, snapshots)
        }
    }
}
