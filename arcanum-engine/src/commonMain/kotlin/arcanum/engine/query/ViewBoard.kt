package arcanum.engine.query

import arcanum.engine.change.Change
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.phasedOutAs
import arcanum.engine.view.Characteristics
import arcanum.engine.view.View

/**
 * The board as the final [View] sees it, for flows that read the game after continuous effects (resolution,
 * triggers, state-based actions). An object that has left its zone reads as its last known information (CR 608.2h). cr 67: so does a phased-out
 * permanent, treated as though it doesn't exist (CR 702.26b): as it was when it phased out.
 */
internal class ViewBoard(override val state: GameState, val view: View, override val changingZones: Set<ObjectId> = emptySet()) : Board {
    private fun phasedOutAs(id: ObjectId): ObjectSnapshot? = state.obj(id)?.phasedOutAs

    override fun characteristics(id: ObjectId): Characteristics? =
        phasedOutAs(id)?.let { return it.characteristics } ?: view[id]?.characteristics ?: if (state.obj(id) == null) snapshot(id)?.characteristics else null

    override fun controller(id: ObjectId): PlayerId? {
        phasedOutAs(id)?.let { return it.controller ?: it.owner }
        view[id]?.let { return it.controller ?: it.owner }
        state.stackItems[id]?.let { return it.controller }
        return snapshot(id)?.let { it.controller ?: it.owner }
    }
    override fun createdBy(id: ObjectId): ObjectId? = view[id]?.copiable?.createdBy ?: super.createdBy(id)
    override fun hasMechanic(id: ObjectId, mechanic: (arcanum.api.Mechanic) -> Boolean): Boolean =
        phasedOutAs(id)?.ruledBy(mechanic) ?: if (state.obj(id) == null && view[id] == null) snapshot(id)?.ruledBy(mechanic) == true else view[id]?.has(mechanic) == true
    override fun appliedMechanicsOf(id: ObjectId): List<arcanum.engine.view.AppliedMechanic> = view[id]?.mechanics.orEmpty()
    override fun appliedMechanicsOf(player: PlayerId): List<arcanum.engine.view.AppliedMechanic> = view.players[player]?.mechanics.orEmpty()
    // cr 61: of one that left, as it last was there (CR 608.2h)
    override fun basePower(id: ObjectId): Int? = phasedOutAs(id)?.let { return it.basePower } ?: view[id]?.basePower ?: if (state.obj(id) == null && view[id] == null) snapshot(id)?.basePower else null
    override fun devotionAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance> = view.devotionAbilities[id].orEmpty()
}

/** Last known information (CR 608.2h, 603.10): what an object was as it left its zone, read from the tagged events
 * (D33) and the snapshots Stack items, effect objects and delayed triggers keep (D21). */
internal object Lki {
    fun find(state: GameState, id: ObjectId): ObjectSnapshot? {
        if (state.obj(id) != null) return null
        paidCard(state, id)?.let { return it }
        for (i in state.log.indices.reversed()) {
            when (val change = state.log[i].change) {
                is Change.ZoneChange -> change.moves.firstOrNull { it.before.id == id }?.let { m ->
                    return m.seen ?: ObjectSnapshot(m.before.id, m.before.owner, m.before.controller, m.before.zone, printed(m.before),
                        m.before.counters, m.before.damage, m.before.tapped, m.before.isToken, m.before.attachedTo, m.before.cast, m.before.linked,
                        arcanum.engine.state.snapshotStatuses(m.before), marks = m.before.marks, frontFaceCost = FrontFaces.cost(state, m.before))
                }
                is Change.Removed -> change.objects.firstOrNull { it.obj.id == id }?.let { p ->
                    val o = p.obj
                    return ObjectSnapshot(o.id, o.owner, o.controller, o.zone, printed(o), o.counters, o.damage, o.tapped, o.isToken,
                        o.attachedTo, o.cast, o.linked, arcanum.engine.state.snapshotStatuses(o), marks = o.marks, frontFaceCost = FrontFaces.cost(state, o))
                }
                // khm sweep: a copy of a spell that has ceased to exist, as it last was on the Stack ("if a spell you controlled dealt damage
                // to it this turn", CR 707.10a, 608.2h)
                is Change.StackItemRemoved -> change.item.takeIf { it.id == id && it.kind is arcanum.engine.state.StackItemKind.SpellCopy }?.let { item ->
                    return change.seen ?: copyAsPut(item)
                }
                else -> Unit
            }
        }
        state.stackItems.values.forEach { item -> item.snapshots.firstOrNull { it.id == id }?.let { return it } }
        state.delayedTriggers.values.forEach { d -> d.snapshots.firstOrNull { it.id == id }?.let { return it } }
        return null
    }

    // cr 48
    /** [item], a copy of a spell, as it was put on the Stack: under who put it there, with its copiable values. */
    private fun copyAsPut(item: arcanum.engine.state.StackItem) = ObjectSnapshot(item.id, item.controller, item.controller, arcanum.api.Zone.Stack,
        arcanum.engine.view.Copiable.ofCopyThatLeft(item), cast = item.cast)

    /** [item], a copy of a spell about to leave the Stack in [state], as it is there after continuous effects (CR 608.2h); null when that is what
     * [item] itself says. */
    fun copyLeaving(state: GameState, item: arcanum.engine.state.StackItem): ObjectSnapshot? {
        val now = arcanum.engine.view.Layers.view(state)[item.id] ?: return null
        val put = copyAsPut(item)
        return put.copy(controller = now.controller ?: item.controller, characteristics = now.characteristics).takeIf { it != put }
    }

    /** frf chunk 02: the card [id] was as it left its zone to pay for a spell on the Stack, or for the permanent that spell became
     * ([arcanum.engine.state.CastFacts.paidWithThen]); null for anything else. It never reads the log. */
    fun paidCard(state: GameState, id: ObjectId): ObjectSnapshot? {
        fun of(facts: arcanum.engine.state.CastFacts?) = facts?.paidWithThen?.firstOrNull { it.id == id }
        return state.battlefield.firstNotNullOfOrNull { of(state.obj(it)?.cast) }
            ?: state.stack.firstNotNullOfOrNull { of(state.obj(it)?.cast) ?: of(state.stackItems[it]?.cast) }
    }

    /** khm sweep: the Stack item [id] was as it left the Stack, once it has (a spell countered before a "copy that spell" trigger
     * resolves is copied as it last existed, CR 608.2h, 707.10); null otherwise. */
    fun stackItem(state: GameState, id: ObjectId): arcanum.engine.state.StackItem? {
        if (id in state.stackItems) return null
        for (i in state.log.indices.reversed()) {
            val change = state.log[i].change as? Change.StackItemRemoved ?: continue
            if (change.item.id == id) return change.item
        }
        return null
    }

    /** The zone change by which [id] left its zone (CR 400.7), once it has; null otherwise. */
    fun move(state: GameState, id: ObjectId): arcanum.engine.change.Move? {
        if (state.obj(id) != null) return null
        for (i in state.log.indices.reversed()) {
            val change = state.log[i].change as? Change.ZoneChange ?: continue
            change.moves.firstOrNull { it.before.id == id }?.let { return it }
        }
        return null
    }

    /**
     * The new object [id] became by its last zone change (CR 400.7), when it went to a public zone and is still there
     * ("this card" in the graveyard for an ability that triggered as it died, CR 603.6e); null otherwise.
     */
    fun newObject(state: GameState, id: ObjectId): ObjectId? {
        if (state.obj(id) != null) return null
        for (i in state.log.indices.reversed()) {
            val change = state.log[i].change as? Change.ZoneChange ?: continue
            val m = change.moves.firstOrNull { it.before.id == id } ?: continue
            val public = m.to != arcanum.api.Zone.Hand && m.to != arcanum.api.Zone.Library
            return m.after.id.takeIf { public && state.obj(it)?.zone == m.to }
        }
        return null
    }

    /** cr 04: [newObject], with the other cards a merged or melded permanent became (CR 713.8c, 731.3c: an effect that finds it finds them all). */
    fun newObjects(state: GameState, id: ObjectId): List<ObjectId> {
        val now = newObject(state, id) ?: return emptyList()
        return listOf(now) + move(state, id)?.parts.orEmpty().map { it.obj }.filter { state.obj(it.id)?.zone == it.zone }.map { it.id }
    }

    /** What [id] remembered (D41) as it last existed, once it has left its zone. */
    fun memory(state: GameState, id: ObjectId): arcanum.engine.state.Bindings? {
        for (i in state.log.indices.reversed()) {
            val change = state.log[i].change as? Change.ZoneChange ?: continue
            change.moves.firstOrNull { it.before.id == id }?.let { return it.before.linked }
        }
        return null
    }

    /** The printed characteristics of [o] (no continuous effects): the fallback when a move kept no snapshot. */
    fun printed(o: arcanum.engine.state.GameObject): Characteristics? {
        val face = o.definition.faces.getOrNull(o.face) ?: return null
        return arcanum.engine.view.Copiable.initial(o, listOf(arcanum.engine.view.IndexedFace(o.face, face)), null)
    }
}
