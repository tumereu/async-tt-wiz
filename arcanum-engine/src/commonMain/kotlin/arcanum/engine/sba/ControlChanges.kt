package arcanum.engine.sba

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Recorder
import arcanum.engine.state.ControlSince
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.casting.Snapshot

/**
 * fin: control of a permanent changing hands (CR 613.1b). Continuous effects change control without an event of their own, so the
 * change is noticed when the game is next checked (with the state-based actions, and as effects end in the cleanup step): the permanent's
 * [arcanum.engine.state.GameObject.controlSince] moves to its new controller (CR 302.6: they haven't controlled it continuously) and a
 * [GameEvent.ControlChanged] is recorded for "whenever … comes under an opponent's control" and "when you lose control of …".
 */
internal object ControlChanges {
    fun notice(recorder: Recorder) {
        val state = recorder.state
        val view = Snapshot(state).view
        val changed = state.battlefield.toList().mapNotNull { id ->
            val o = state.obj(id)?.takeIf { it.zone == Zone.Battlefield && !it.phasedOut } ?: return@mapNotNull null
            val since = o.controlSince ?: return@mapNotNull null
            val now = view[id]?.controller ?: return@mapNotNull null
            if (now == since.player) null else Triple(id, since, now)
        }
        if (changed.isEmpty()) return
        val before = justBefore(state, changed.associate { (id, since) -> id to since.player })
        changed.forEach { (id, since, now) ->
            recorder.record(Change.ControlStart(id, since, ControlSince(now, state.turn.number)))
            recorder.record(Change.Happened(GameEvent.ControlChanged(id, since.player, now)), before)
        }
    }

    /** cr 06: [state] with the permanents of [controllers] still controlled as they were: the abilities that trigger on a player losing
     * control of an object or an opponent gaining control of it from them look back in time (CR 603.10d), so the permanent's own such
     * ability is its former controller's. */
    private fun justBefore(state: GameState, controllers: Map<ObjectId, PlayerId>): GameState = state.deepCopy().also { then ->
        controllers.forEach { (id, player) ->
            then.apply(Change.EffectAdded(EffectObject(EffectId("control-before:$id"), listOf(Mechanic.ControlledBy(Players.You)), affects = null,
                locked = listOf(id), source = null, controller = player, timestamp = state.nextTimestamp(), createdTurn = state.turn.number,
                duration = Duration.Indefinitely)))
        }
    }
}
