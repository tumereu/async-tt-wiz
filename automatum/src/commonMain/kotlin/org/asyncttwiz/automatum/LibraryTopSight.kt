package org.asyncttwiz.automatum

import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.change.Change
import arcanum.engine.decision.Continuation
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.view.AppliedMechanic
import arcanum.engine.view.View

/**
 * ZON-143 (problem report 22C24A, CR 401.5): which libraries' top cards a viewer may look at now: an ability says "you may look
 * at the top card of your library any time", or the top card is played revealed. The engine says what a player may see
 * ([arcanum.engine.Host.visible]), a library's new top card only once the spell or ability that changed it has been cast or
 * activated (CR 401.5); this picks the libraries' top cards out of it for the board ([EngineProjection]) and says why for the
 * app log ([describe]).
 */
object LibraryTopSight {
    /** The top card of [player]'s library when it is in [visible] (what the viewer may see), else null. */
    fun top(state: GameState, visible: Set<ObjectId>, player: String?): ObjectId? {
        val library = state.players.firstOrNull { it.id.value == player }?.library ?: return null
        return library.firstOrNull()?.takeIf { it in visible }
    }

    /**
     * One line for the app log: for each player's library, whether [viewer]'s board shows its top card (by name and id), withholds
     * it while a spell is being cast or an ability activated ([withheld]) or hides it, and the abilities in force that let a player
     * look at their library's top card or at that card ([Mechanic.MayLookAt]: their sources by name, "revealed" when everyone may),
     * or that none does. [visible]: what [viewer] may see in [state] ([arcanum.engine.Host.visible]).
     */
    fun describe(state: GameState, view: View?, visible: Set<ObjectId>, viewer: String): String {
        val held by lazy { withheld(state, view, visible, viewer) }
        return state.players.joinToString("; ") { p ->
            val top = p.library.firstOrNull() ?: return@joinToString "${p.id.value}'s library empty"
            val name = state.obj(top)?.definition?.faces?.firstOrNull()?.name ?: "?"
            val shown = when {
                top in visible -> "$name (${(top as? ObjectId.Card)?.card?.value}) shown face up to $viewer"
                top in held -> "$name (${(top as? ObjectId.Card)?.card?.value}) withheld from $viewer: " +
                    "the library changed while a spell is being cast or an ability activated (CR 401.5)"
                else -> "hidden from $viewer"
            }
            val abilities = view?.let { v ->
                v.players[p.id]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.MayLookAt }.map { named(state, v, it) } +
                    v.objects[top]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.MayLookAt }.map { named(state, v, it) }
            }.orEmpty()
            "${p.id.value}'s top card $shown; " +
                if (abilities.isEmpty()) "no look-at ability in force" else "look-at abilities: ${abilities.joinToString()}"
        }
    }

    /**
     * CR 401.5: the libraries' top cards [viewer] doesn't see ([visible]) though an ability lets them look at their library's top
     * card (or it is played revealed), as the library changed while a spell is being cast or an ability activated (a Bird cast
     * from the top under Traveling Chocobo's permission): the engine shows the new top card once the spell has become cast
     * (CR 601.2i) or the ability activated. For the log only, and worked out only while the announcement in progress
     * ([Continuation.Announcing]) moved a card from or to a library or reordered one: what the engine would show [viewer] of
     * [state] without that announcement.
     */
    private fun withheld(state: GameState, view: View?, visible: Set<ObjectId>, viewer: String): Set<ObjectId> {
        val open = state.pending?.continuation as? Continuation.Announcing ?: return emptySet()
        val changed = HashSet<PlayerId>()
        for (made in open.made) when (made) {
            is Change.ZoneChange -> for (move in made.moves)
                if (move.before.zone == Zone.Library || move.after.zone == Zone.Library) changed += move.before.owner
            is Change.Reorder -> if (made.zone == Zone.Library) made.owner?.let(changed::add)
            else -> {}
        }
        val tops = changed.mapNotNull { p -> state.players.firstOrNull { it.id == p }?.library?.firstOrNull() }.filter { it !in visible }
        if (tops.isEmpty()) return emptySet()
        // The pending decision is all that differs, so [view] is that state's view too
        val without = state.deepCopy().also { it.apply(Change.PendingSet(it.pending, null)) }
        val seen = Host.visible(without, PlayerId(viewer), view ?: Engine.view(without))
        return tops.filterTo(HashSet()) { it in seen }
    }

    /** A look-at ability by its source's name, its controller and whether it reveals to everyone. */
    private fun named(state: GameState, view: View, applied: AppliedMechanic): String {
        val source = applied.source?.let { s -> view.objects[s]?.name ?: state.obj(s)?.definition?.faces?.firstOrNull()?.name } ?: "an effect"
        val reveal = (applied.mechanic as? Mechanic.MayLookAt)?.reveal == true
        return "$source of ${applied.controller.value}${if (reveal) " (revealed to all)" else ""}"
    }
}
