package arcanum.engine.trigger

import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.view.Characteristics
import arcanum.engine.view.Copiable
import arcanum.engine.view.IndexedFace
import arcanum.engine.view.Layers

// cr 46
/**
 * What permanents were as they entered the battlefield: "if a creature entered the battlefield under your control this turn" asks about the event,
 * in which each permanent had the characteristics it had just after it (CR 603.6b, 603.10), not what it has become since or was as it left. An
 * event keeps them ([arcanum.engine.change.Move.entered]) only for a permanent that isn't what is printed on it.
 */
internal object Entered {
    /** [change], just made in [state], saying what the permanents it put onto the battlefield are there. */
    fun told(state: GameState, change: Change): Change = when (change) {
        is Change.ZoneChange -> if (change.moves.none { it.to == Zone.Battlefield && it.from != Zone.Battlefield }) change else {
            val moves = change.moves.map { m ->
                if (m.to != Zone.Battlefield || m.from == Zone.Battlefield) m else there(state, m.after.id)?.let { m.copy(entered = it) } ?: m }
            if (moves.zip(change.moves).all { (a, b) -> a === b }) change else change.copy(moves = moves)
        }
        is Change.Created -> {
            val objects = change.objects.map { p -> if (p.obj.zone != Zone.Battlefield) p else there(state, p.obj.id)?.let { p.copy(entered = it) } ?: p }
            if (objects.zip(change.objects).all { (a, b) -> a === b }) change else change.copy(objects = objects)
        }
        else -> change
    }

    private fun there(state: GameState, id: ObjectId): Characteristics? {
        val o = state.obj(id) ?: return null
        return Layers.view(state)[id]?.characteristics?.takeIf { it != printed(o) }
    }

    /** What is printed on [o]'s face up on the battlefield, or a face-down permanent's values (CR 708.2a). */
    fun printed(o: GameObject): Characteristics? {
        val face = if (o.faceDown) IndexedFace(0, Copiable.faceDown(o)) else IndexedFace(o.face, o.definition.faces.getOrNull(o.face) ?: return null)
        return Copiable.initial(o, listOf(face), o.timestamp)
    }
}
