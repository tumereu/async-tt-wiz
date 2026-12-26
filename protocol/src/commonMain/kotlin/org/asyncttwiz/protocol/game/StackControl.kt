package org.asyncttwiz.protocol.game

import arcanum.api.Mechanic
import arcanum.engine.Engine
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItemKind
import arcanum.engine.view.View

/** Who controls what is on the Stack now: whose spell or ability the stops, the table and its texts take it for. */
object StackControl {
    /**
     * STK-171, STK-220 (CR 112.2, 109.5; push review 2026-12-24): the controller of [id] on [state]'s Stack: a spell's, or a copy of a spell's, is
     * the player who put it there unless an effect gave another player control of it (CR 613.1b); an ability's stays the player who activated it
     * or whose source triggered (CR 113.8). [view], [state]'s own, is asked for only when such an effect is there. Null when nothing controls [id].
     */
    fun of(state: GameState, id: ObjectId, view: () -> View? = { Engine.view(state) }): PlayerId? {
        val item = state.stackItems[id] ?: return state.obj(id)?.controller
        val spell = item.kind == StackItemKind.Spell || item.kind is StackItemKind.SpellCopy
        val taken = spell && state.effects.values.any { e -> e.locked?.contains(id) != false && e.mechanics.any { it is Mechanic.ControlledBy } }
        return if (taken) view()?.get(id)?.controller ?: item.controller else item.controller
    }
}
