package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.input.Input
import arcanum.engine.setup.started
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId

/** Whose move a game is (I-D54: from the engine's state, not ATW's model): the lobby's "your move" and notifications. */
object Attention {
    /**
     * The player the game waits for in [state]: who makes the open decision, holds priority, or declares attackers or
     * blockers ([Host.decider] of them, CR 724); null once the game is over or before it has started.
     */
    fun of(state: GameState): PlayerId? {
        if (Engine.result(state) != null) return null
        state.pending?.let { return Host.decider(state, it.decision.player) }
        state.priority.holder?.let { return Host.decider(state, it) }
        if (!state.started) return null
        return state.players.firstOrNull { p -> !p.lost && declarations(state, p.id).isNotEmpty() }?.let { Host.decider(state, it.id) }
    }

    /** The declarations of attackers or blockers [player] chooses from now: their own, or those of the player whose they are to choose
     * ([Host.decider]; CMB-108: "you choose how those creatures block"); empty when none is awaited or another player chooses it. */
    fun declarationsBy(state: GameState, player: PlayerId): List<Input> =
        state.players.filter { !it.lost }.flatMap { p ->
            declarations(state, p.id).let { all -> if (all.isNotEmpty() && Host.decider(state, p.id) == player) all else emptyList() } }

    /** Who chooses [player]'s blocks now when they don't themselves (CMB-108), or null. */
    fun blocksChosenFor(state: GameState, player: PlayerId): PlayerId? =
        Host.decider(state, player).takeIf { it != player && declarations(state, player).any { d -> d is Input.DeclareBlockers } }

    /** Whether a declaration of attackers or blockers by [player]'s creatures is awaited, whoever makes it. */
    fun declares(state: GameState, player: PlayerId): Boolean = state.priority.holder == null && declarations(state, player).isNotEmpty()

    private fun declarations(state: GameState, player: PlayerId): List<Input> =
        Engine.options(state, player, EnginePreferences.of(state)).filter { it is Input.DeclareAttackers || it is Input.DeclareBlockers }
}
