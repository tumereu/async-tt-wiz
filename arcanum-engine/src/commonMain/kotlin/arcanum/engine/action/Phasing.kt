package arcanum.engine.action

import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Recorder
import arcanum.engine.state.GameState
import arcanum.engine.change.Meaning
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.heldPhasedOutWhile
import arcanum.engine.state.phasedOutIndirectly

/** Phasing out and in of what is attached to a phasing permanent (CR 702.26g–h). */
internal object Phasing {
    /** The phased-in Auras, Equipment and Fortifications attached to [hosts], and to those in turn: they phase out with them, indirectly
     * (CR 702.26g); one that would phase out both ways phases out only indirectly (CR 702.26h). */
    fun attachedTo(state: GameState, hosts: Collection<ObjectId>): Set<ObjectId> {
        val found = mutableSetOf<ObjectId>()
        var frontier = hosts.toSet()
        while (frontier.isNotEmpty()) {
            frontier = state.battlefield.filter { id ->
                val o = state.obj(id) ?: return@filter false
                id !in found && !o.phasedOut && (o.attachedTo as? TargetRef.Object)?.id in frontier
            }.toSet()
            found += frontier
        }
        return found
    }

    // reaudit cr 01
    /** [id] has just phased out directly under [player]'s control: it phases in during that player's untap step (CR 502.1, 702.26a). */
    fun phasedOutUnder(recorder: Recorder, id: ObjectId, player: arcanum.engine.state.PlayerId) {
        val status = ObjectStatus.PhasedOutUnder(player)
        Changes.status(recorder.state, id, status.key, status)?.let(recorder::record)
    }

    // cr 67
    /** [id] has just phased out, last seen as [seen] (CR 608.2h, 702.26b), or, with null, is phasing in and is what it is again. */
    fun seenAs(recorder: Recorder, id: ObjectId, seen: arcanum.engine.state.ObjectSnapshot?) {
        Changes.status(recorder.state, id, ObjectStatus.PhasedOutAs.KEY, seen?.let { ObjectStatus.PhasedOutAs(it) })?.let(recorder::record)
    }

    // cr 49
    /** Whether [id] can't phase in for as long as a player controls an object (CR 611.2b, 702.26f): while that one is phased in under their control. Once it
     * isn't, the effect has ended, and its status is taken off with the next check ([arcanum.engine.sba.StateBasedActions]). */
    fun heldWhile(state: GameState, board: arcanum.engine.query.Board, id: ObjectId): Boolean {
        val held = state.obj(id)?.heldPhasedOutWhile ?: return false
        val source = state.obj(held.source) ?: return false
        return source.zone == Zone.Battlefield && !source.phasedOut && board.controller(held.source) == held.player
    }

    // reaudit cr 17
    /** [id], phased out directly, is about to phase in: what it was attached to as it phased out is no longer in the same zone, or that player
     * has left the game, so it phases in unattached (CR 702.26i). Done while it is still phased out: nothing triggers (CR 702.26j,
     * [arcanum.engine.trigger.EventMatcher]). */
    fun unattachFromGone(recorder: Recorder, id: ObjectId) {
        val s = recorder.state
        val o = s.obj(id) ?: return
        val there = when (val host = o.attachedTo ?: return) {
            is TargetRef.Object -> s.obj(host.id) != null
            is TargetRef.Player -> !s.player(host.id).lost
        }
        if (there) return
        recorder.record(Change.Attached(id, o.attachedTo, null, o.timestamp, o.timestamp))
        // cr 44, CR 702.103g: a bestowed Aura that phases in unattached ceases to be bestowed
        arcanum.engine.sba.StateBasedActions.Bestow.cease(recorder, id)
    }

    /** [indirect] phase out with the permanents they are attached to (CR 702.26g), last [seen] so before any of them phased out. */
    fun phaseOutIndirectly(recorder: Recorder, indirect: Collection<ObjectId>, seen: Map<ObjectId, arcanum.engine.state.ObjectSnapshot?>) = indirect.forEach { id ->
        val o = recorder.state.obj(id)?.takeIf { !it.phasedOut && it.zone == Zone.Battlefield } ?: return@forEach
        recorder.record(Change.Status(id, StatusFlag.PhasedOut, o.phasedOut, true, listOf(Meaning.PhasedOut)))
        Changes.status(recorder.state, id, ObjectStatus.PhasedOutIndirectly.key, ObjectStatus.PhasedOutIndirectly)?.let(recorder::record)
        seenAs(recorder, id, seen[id])
    }

    /** What phased out indirectly with [hosts], now phasing in: it phases in along with them, still attached (CR 702.26g). Then the prepared
     * ones among them get new copies of their prepare spells (cr 15, CR 723.3c). */
    fun phaseInAttached(recorder: Recorder, hosts: Collection<ObjectId>) {
        val all = hosts.toMutableList()
        var frontier = hosts.toSet()
        while (frontier.isNotEmpty()) {
            val s = recorder.state
            frontier = s.battlefield.filter { id ->
                val o = s.obj(id) ?: return@filter false
                o.phasedOut && o.phasedOutIndirectly && (o.attachedTo as? TargetRef.Object)?.id in frontier
            }.toSet()
            frontier.forEach { id ->
                recorder.record(Change.Status(id, StatusFlag.PhasedOut, true, false, listOf(Meaning.PhasedIn)))
                Changes.status(recorder.state, id, ObjectStatus.PhasedOutIndirectly.key, null)?.let(recorder::record)
                seenAs(recorder, id, null)
            }
            all += frontier
        }
        arcanum.engine.prepare.Prepare.phasedIn(recorder, all)
    }
}
