package arcanum.engine.resolution

import arcanum.api.CardType
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.query.Lki
import arcanum.engine.state.Bindings
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.View

/** cr 08: the objects a player may choose as a source of damage because something waiting refers to them (CR 609.7a). */
internal object Referred {
    /**
     * The objects the spells and abilities on the Stack refer to (an ability's source, targets, the objects of its event and of its costs and
     * choices), and those the prevention and replacement effects waiting to apply and the delayed triggers waiting to trigger do, each once:
     * the ones in a public zone, and the ones that left the zone they were in, as they last existed there. What is face down or in a hidden
     * zone isn't among them: nobody could say which it is.
     */
    fun objects(state: GameState): List<ObjectId> {
        val stack = state.stackItems.values.flatMap { item ->
            listOfNotNull(item.source) + item.targets.values.flatten().filterIsInstance<TargetRef.Object>().map { it.id } +
                item.event?.objects.orEmpty().flatMap { it.ids } + named(item.names)
        }
        val effects = state.effects.values.filter { e -> e.mechanics.any { it is Mechanic.Prevention || it is Mechanic.Replacement } }
            .flatMap { listOfNotNull(it.source) + it.locked.orEmpty() + named(it.names) }
        val delayed = state.delayedTriggers.values.flatMap { listOfNotNull(it.source) + named(it.names) }
        return (stack + effects + delayed).distinct().filter { it is ObjectId.Card && it !in state.stackItems && known(state, it) }
    }

    private fun named(names: Bindings): List<ObjectId> = names.values.values.flatMap { v ->
        when (v) {
            is NamedValue.Objects -> v.ids
            is NamedValue.Targets -> v.refs.filterIsInstance<TargetRef.Object>().map { it.id }
            else -> emptyList()
        }
    }

    private fun known(state: GameState, id: ObjectId): Boolean {
        state.obj(id)?.let { return it.zone != Zone.Hand && it.zone != Zone.Library && !it.faceDown }
        val then = Lki.find(state, id) ?: return false
        return then.zone != Zone.Hand && then.zone != Zone.Library && then.characteristics?.name != null
    }

    /** The permanent the permanent spell [id] on the Stack becomes when it resolves (CR 608.3); null for anything else. */
    fun becomes(state: GameState, view: View, id: ObjectId): ObjectId? = (id as? ObjectId.Card)
        ?.takeIf { state.obj(it)?.zone == Zone.Stack && view[it]?.characteristics?.types.orEmpty().none { t -> t == CardType.Instant || t == CardType.Sorcery } }?.next()
}
