package arcanum.engine.turn

import arcanum.api.TurnStep
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerControl
import arcanum.engine.state.PlayerId

/**
 * Controlling another player (CR 724): who makes a player's choices and decisions now. The engine keeps each decision and
 * input the controlled player's own ([arcanum.engine.decision.Decision.player], the acting player of an input), so they
 * use only that player's resources (724.5a) and they stay the active player (724.3); the host lets [decider] make them.
 */
internal object Control {
    private val COMBAT = setOf(TurnStep.BeginningOfCombat, TurnStep.DeclareAttackers, TurnStep.DeclareBlockers, TurnStep.CombatDamage,
        TurnStep.EndOfCombat)

    /** The control in force now: the last created of this turn's (CR 724.1, 724.1a) that hasn't ended with its controller leaving the
     * game (CR 800.4a) and, limited to the combat phase (724.2), is in it. A player controlling themselves decides as usual (724.9). */
    fun inForce(state: GameState): PlayerControl? {
        val last = state.turn.controlled ?: return null
        fun inGame(p: PlayerId) = state.players.any { it.id == p && !it.lost }
        return (state.turn.controlledBefore + last).lastOrNull { (!it.combatOnly || state.turn.step in COMBAT) && inGame(it.controller) }
            ?.takeIf { it.player != it.controller && inGame(it.player) }
    }

    /** Who makes [player]'s choices and decisions now (CR 724.5): their controller while controlled, else themselves; a
     * controller goes on making their own too (724.8). */
    fun decider(state: GameState, player: PlayerId): PlayerId = inForce(state)?.takeIf { it.player == player }?.controller ?: player

    /** The player [controller] controls now, if any. */
    fun controlledBy(state: GameState, controller: PlayerId): PlayerId? = inForce(state)?.takeIf { it.controller == controller }?.player
}
