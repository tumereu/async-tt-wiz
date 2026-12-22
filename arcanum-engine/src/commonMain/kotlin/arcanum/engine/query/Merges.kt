package arcanum.engine.query

import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.status

/** cr 04: the cards a merged or melded permanent became as it left the battlefield (CR 713.8, 731.3), told by [ObjectStatus.ComponentOf]. */
internal object Merges {
    /** [ids] with the cards one permanent became together as one unit, its own card first: one object that moved (CR 713.8e). */
    fun units(state: GameState, ids: List<ObjectId>): List<List<ObjectId>> {
        val mains = ids.associateWith { id -> state.obj(id)?.statuses?.status<ObjectStatus.ComponentOf>()?.main?.takeIf { it in ids } }
        return ids.filter { mains[it] == null }.map { main -> listOf(main) + ids.filter { mains[it] == main } }
    }
}
