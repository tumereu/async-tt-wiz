package arcanum.engine.soulbond

import arcanum.engine.state.status
import arcanum.api.CardType
import arcanum.api.Zone
import arcanum.engine.action.Act
import arcanum.engine.change.Change
import arcanum.engine.change.Recorder
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.view.Layers

/**
 * Pairing (soulbond, CR 702.95): two creatures are paired while both stay creatures on the battlefield under the control of the
 * player who paired them, and neither is phased out (702.26b, f). Each keeps its partner and that player as its
 * [arcanum.engine.state.ObjectStatus.PairedWith]; [unpairWhatEnded] unpairs them right after the event that ends it (702.95e).
 */
internal object Soulbond {
    /** The creature [id] is paired with, while the pairing lasts. */
    fun partner(state: GameState, id: ObjectId): ObjectId? {
        val o = state.obj(id) ?: return null
        if (o.zone != Zone.Battlefield || o.phasedOut) return null
        val other = o.statuses.status<arcanum.engine.state.ObjectStatus.PairedWith>()?.other ?: return null
        val p = state.obj(other)?.takeIf { it.zone == Zone.Battlefield && !it.phasedOut } ?: return null
        return other.takeIf { p.statuses.status<arcanum.engine.state.ObjectStatus.PairedWith>()?.other == id }
    }

    /** CR 702.95a, c, d: [player] pairs [first] with one of [candidates] (chosen when there are several); nothing when either isn't a
     * creature on the battlefield under [player]'s control or is paired already. */
    fun pair(act: Act, player: PlayerId, source: ObjectId?, first: ObjectId, candidates: List<ObjectId>) {
        val view = act.view()
        fun pairable(id: ObjectId) = act.state.obj(id)?.zone == Zone.Battlefield && view[id]?.controller == player &&
            view[id]?.characteristics?.isType(CardType.Creature) == true && partner(act.state, id) == null
        if (!pairable(first)) return
        val options = candidates.filter { it != first && pairable(it) }
        val second = act.chooseObjects(player, source, options, 1, 1, "Pair with").firstOrNull() ?: return
        listOf(first to second, second to first).forEach { (a, b) ->
            val before = act.state.objOrThrow(a).statuses.status<arcanum.engine.state.ObjectStatus.PairedWith>()
            val after = arcanum.engine.state.ObjectStatus.PairedWith(b, player)
            if (before != after) act.record(Change.ObjectStatusChanged(a, before, after))
        }
    }

    /** CR 702.95e, 702.26f: a pair whose creatures aren't both phased-in creatures on the battlefield under the pairing player's control is
     * unpaired. Run after every event ([Recorder.record]), so nothing later in the same resolution sees the old pair, and with the
     * state-based actions, after changes made by hand (D42). */
    fun unpairWhatEnded(recorder: Recorder) {
        val state = recorder.state
        val paired = state.battlefield.filter { pairing(state, it) != null }
        if (paired.isEmpty()) return
        val view = Layers.view(state)
        fun belongs(id: ObjectId, by: PlayerId?) =
            view[id]?.controller == by && view[id]?.characteristics?.isType(CardType.Creature) == true
        // judged together before any is unpaired: the pairing may itself be what makes one a creature
        paired.filterNot { id ->
            val by = pairing(state, id)?.by
            partner(state, id)?.let { belongs(id, by) && belongs(it, by) } == true
        }.forEach { id -> recorder.record(Change.ObjectStatusChanged(id, pairing(state, id), null)) }
    }

    private fun pairing(state: GameState, id: ObjectId) = state.obj(id)?.statuses?.status<arcanum.engine.state.ObjectStatus.PairedWith>()
}
