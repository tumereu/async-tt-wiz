package org.asyncttwiz.android

import arcanum.engine.change.Change
import arcanum.engine.state.GameObject
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.StackItem
import org.asyncttwiz.protocol.game.GameEvent

/**
 * HIS-244, HIS-254, HIS-062 (problem reports CEAT8F, 2R59LS): every object that left in the loaded events, as it was when it
 * left: a game log line names a target or a mana source as it was at its event however long ago, after the engine has
 * forgotten its last known information (it keeps this and the last turn's); and every spell or ability put on the Stack, as
 * it was when it left (fault PHKN2U: a trigger targeted turns ago). An object that existed at an event and has left
 * since left in a later event, and every later event is loaded, so its record is here. Built in one pass over the events
 * ([of]), no replay (owner rule: no full-history rebuild).
 */
class Departed private constructor(private val entries: Map<ObjectId, Entry>,
    private val items: Map<ObjectId, StackItem> = emptyMap()) {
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

    companion object {
        /** No events: nothing departed known (a text made without the loaded events, as a test's). */
        val NONE = Departed(emptyMap())

        /** The objects that left in [events] (oldest first): each as it left; one only created there as it was created. */
        fun of(events: List<GameEvent>): Departed {
            if (events.isEmpty()) return NONE
            val left = HashMap<ObjectId, Entry>()
            val created = HashMap<ObjectId, Entry>()
            val items = HashMap<ObjectId, StackItem>()
            for (e in events) for (c in e.engine?.changes.orEmpty()) when (c) {
                is Change.ZoneChange -> c.moves.forEach { m -> left[m.before.id] = Entry(m.before, m.seen, e.id) }
                is Change.Removed -> c.objects.forEach { p -> left[p.obj.id] = Entry(p.obj, null, e.id) }
                is Change.Created -> c.objects.forEach { p -> created[p.obj.id] = Entry(p.obj, null, e.id) }
                is Change.StackItemAdded -> items[c.item.id] = c.item
                is Change.StackItemRemoved -> items[c.item.id] = c.item
                else -> {}
            }
            for ((id, entry) in created) left.getOrPut(id) { entry }
            return Departed(left, items)
        }
    }
}
