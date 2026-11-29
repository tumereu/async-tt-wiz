package org.asyncttwiz.automatum

import arcanum.engine.change.Change
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel

/**
 * Replays (owner, 2026-11-29): what a finished match's replay shows of the state at one event ([of]): anything at least one
 * player could see at that moment, with no viewer of its own.
 *
 * - [visible]: the union of each player's [arcanum.engine.Host.visible] (both hands from the opening, mulligans and draws,
 *   each player's face-down cards, cards a "you may look at" ability lets one look at), and the cards a player looked at
 *   in that event or are choosing among now (a search, a scry, a look at the top of a library, the cards of a choice among
 *   hidden cards: its [Change.Shown]s and reveals, the waiting choice's cards) while they are still where they were looked at. Library order and cards nobody saw stay
 *   hidden. The table draws these face up from either seat.
 */
class ReplaySight(val visible: Set<ObjectId>) {
    companion object {
        /** The sight of [model], the state right after [event] (null: the state before the game's first event). */
        fun of(model: GameModel, event: GameEvent?): ReplaySight {
            val state = model.engine
            val each = state.players.map { model.visible(it.id) }
            val looked = mutableSetOf<ObjectId>()
            val revealed = mutableSetOf<ObjectId>()
            for (change in event?.engine?.changes.orEmpty()) when (change) {
                is Change.Shown -> (if (change.to == null) revealed else looked) += change.ids
                is Change.Happened -> (change.event as? arcanum.engine.change.GameEvent.Revealed)?.let { revealed += it.ids }
                else -> {}
            }
            // The cards a choice waiting now is among (a scry's or a search's cards: the chooser looks at them meanwhile; the
            // engine records the look itself with the answer)
            (state.pending?.decision as? arcanum.engine.decision.Decision.ChooseObjects)?.let { looked += it.options }
            // Only while they are still where they were seen (a card that moved since is a new object, CR 400.7)
            val present = (looked + revealed).filterTo(mutableSetOf()) { state.obj(it) != null }
            return ReplaySight(each.fold(emptySet<ObjectId>()) { all, seen -> all + seen } + present)
        }
    }
}
