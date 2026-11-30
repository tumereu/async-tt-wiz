package org.asyncttwiz.automatum

import arcanum.api.Mechanic
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.view.AppliedMechanic
import arcanum.engine.view.View

/**
 * ZON-143 (problem report 22C24A, CR 401.5): which libraries' top cards a viewer may look at now: an ability says "you may look
 * at the top card of your library any time", or the top card is played revealed. The engine says what a player may see
 * ([arcanum.engine.Host.visible]); this picks the libraries' top cards out of it for the board ([EngineProjection]) and says
 * why for the app log ([describe]).
 */
object LibraryTopSight {
    /** The top card of [player]'s library when it is in [visible] (what the viewer may see), else null. */
    fun top(state: GameState, visible: Set<ObjectId>, player: String?): ObjectId? {
        val library = state.players.firstOrNull { it.id.value == player }?.library ?: return null
        return library.firstOrNull()?.takeIf { it in visible }
    }

    /**
     * One line for the app log: for each player's library, whether [viewer]'s board shows its top card (by name and id) or hides
     * it, and the abilities in force that let a player look at their library's top card or at that card ([Mechanic.MayLookAt]:
     * their sources by name, "revealed" when everyone may), or that none does.
     */
    fun describe(state: GameState, view: View?, visible: Set<ObjectId>, viewer: String): String =
        state.players.joinToString("; ") { p ->
            val top = p.library.firstOrNull() ?: return@joinToString "${p.id.value}'s library empty"
            val name = state.obj(top)?.definition?.faces?.firstOrNull()?.name ?: "?"
            val shown = if (top in visible) "$name (${(top as? ObjectId.Card)?.card?.value}) shown face up to $viewer" else "hidden from $viewer"
            val abilities = view?.let { v ->
                v.players[p.id]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.MayLookAt }.map { named(state, v, it) } +
                    v.objects[top]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.MayLookAt }.map { named(state, v, it) }
            }.orEmpty()
            "${p.id.value}'s top card $shown; " +
                if (abilities.isEmpty()) "no look-at ability in force" else "look-at abilities: ${abilities.joinToString()}"
        }

    /** A look-at ability by its source's name, its controller and whether it reveals to everyone. */
    private fun named(state: GameState, view: View, applied: AppliedMechanic): String {
        val source = applied.source?.let { s -> view.objects[s]?.name ?: state.obj(s)?.definition?.faces?.firstOrNull()?.name } ?: "an effect"
        val reveal = (applied.mechanic as? Mechanic.MayLookAt)?.reveal == true
        return "$source of ${applied.controller.value}${if (reveal) " (revealed to all)" else ""}"
    }
}
