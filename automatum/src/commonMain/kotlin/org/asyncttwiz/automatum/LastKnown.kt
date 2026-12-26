package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Inspect
import arcanum.engine.change.Change
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId

/**
 * What an object that no longer exists may be shown as (I-D27; CR 608.2h last known information): a card that left a public
 * zone face up (a creature that died, its death trigger still to order: problem report 3UE2NW) was seen by everyone as it
 * was there, so it stays shown by what it was; one that left a hidden zone, or face down, stays hidden.
 */
object LastKnown {
    private val PUBLIC = setOf(Zone.Battlefield, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command)

    /** Whether [id], gone from [state], was last in a public zone face up: what it was is public. False while it exists. */
    fun public(state: GameState, id: ObjectId): Boolean {
        if (state.obj(id) != null) return false
        val log = arcanum.engine.Inspect.events(state)
        for (i in log.indices.reversed()) {
            val move = (log[i].change as? Change.ZoneChange)?.moves?.firstOrNull { it.before.id == id } ?: continue
            return move.before.zone in PUBLIC && !move.before.faceDown
        }
        // Removed rather than moved (a token or copy that ceased to exist), or known only from a Stack item's snapshot
        val known = Inspect.lastKnown(state, id) ?: return false
        return known.zone in PUBLIC && known.characteristics?.name != null
    }

    /** Whether [id], an object the step waiting for an answer made before it asked, is public: a creature sacrificed for a spell's
     * cost, offered as the card it now is in the graveyard (CR 400.7, 608.2g). The step is redone with the answer, so [state] holds
     * that card as it was before the step: face up in a public zone, or a face-down permanent or spell, revealed to all players as
     * it left (CR 708.9). False while [id] exists. */
    fun publicBefore(state: GameState, id: ObjectId): Boolean {
        if (id !is ObjectId.Card || state.obj(id) != null) return false
        val before = state.objects.values.firstOrNull { it.card == id.card } ?: return false
        return before.zone in PUBLIC && (!before.faceDown || before.zone == Zone.Battlefield || before.zone == Zone.Stack)
    }
}
