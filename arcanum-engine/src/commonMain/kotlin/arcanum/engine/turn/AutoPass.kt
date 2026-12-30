package arcanum.engine.turn

import arcanum.api.Zone
import arcanum.engine.Options
import arcanum.engine.PassCheck
import arcanum.engine.action.Knowledge
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Snapshot
import arcanum.engine.input.Input
import arcanum.engine.setup.GameEnd
import arcanum.engine.setup.started
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId

/**
 * [arcanum.engine.Host.shouldPassFor] (I-D3, I-D18): whether a host passes priority for a player at once because they
 * can't do anything with it (CR 117.3). The engine itself never passes for anyone; a host asks this after every
 * outcome and performs [Input.PassPriority] while it is true.
 */
internal object AutoPass {
    fun shouldPass(state: GameState, player: PlayerId, view: arcanum.engine.view.View? = null, prefs: arcanum.engine.Preferences = arcanum.engine.Preferences()): Boolean =
        check(state, player, view, prefs).asSet

    /** [shouldPass] with the deciding player's setting as it is ([PassCheck.asSet]) and with [player]'s own "Skip when I
     * have no choice" on ([PassCheck.ownSkipOn]): one search of the options for both, on one view of [state] ([view] when
     * the caller has it). */
    fun check(state: GameState, player: PlayerId, view: arcanum.engine.view.View? = null, prefs: arcanum.engine.Preferences = arcanum.engine.Preferences()): PassCheck {
        if (GameEnd.over(state) || !state.started || state.pending != null || state.priority.holder != player) return PassCheck.NONE
        state.players.firstOrNull { it.id == player }?.takeUnless { it.lost } ?: return PassCheck.NONE
        val snap = Options.snapshot(state, view, prefs)
        // Nothing but passing: playing mana abilities alone does nothing at priority (the mana empties, CR 106.4)
        if (Options.any(state, player, snap.view, prefs) { it !is Input.PassPriority && !manaAbility(snap, it) }) return PassCheck.NONE
        // Cards only they may see that could let them act: a card in hand, a face-down permanent to turn face up
        // (CR 702.37e), a card they may look at and play; not cards outside the game (a revealed companion is public)
        // (ktk fixes 3: nor a card lying under another of a merged permanent, which does nothing by itself, CR 731.2e)
        val hidden = Knowledge.privateTo(state, snap.view, player).filter { id -> state.obj(id)?.let { it.zone != Zone.Outside } == true }
        // CR 724.5: a controlled player's priority is passed the way their controller would have it
        val decider = Control.decider(state, player)
        val setting = prefs.skipsWhenNoChoice(decider)
        return PassCheck(setting || hidden.isEmpty(), decider == player || setting || hidden.isEmpty())
    }

    private fun manaAbility(snap: Snapshot, input: Input): Boolean {
        val activate = input as? Input.Activate ?: return false
        return Legality.instance(snap, activate.source, activate.ability)?.ability?.let { Legality.isManaAbility(it) } == true
    }
}
