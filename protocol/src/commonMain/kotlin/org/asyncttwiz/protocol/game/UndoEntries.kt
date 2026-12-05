package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.action.PlannedEvent
import arcanum.engine.change.Change
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.TurnAction
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * HIS-273 (owner, 2026-12-04): the turn-based action of a player's that Undo midway goes back before: their declaration of
 * attackers or blockers, their combat damage division, their cleanup discard, their untap choice. Nobody has priority
 * between the step starting and the action, so "just before you began" is the player's last priority before that step.
 */
@Serializable
sealed interface EntryStep {
    @Serializable @SerialName("attackers") data object Attackers : EntryStep
    @Serializable @SerialName("blockers") data object Blockers : EntryStep
    @Serializable @SerialName("damage") data object Damage : EntryStep
    @Serializable @SerialName("cleanup") data object Cleanup : EntryStep
    @Serializable @SerialName("untap") data object Untap : EntryStep
}

/**
 * HIS-273: where Undo goes when the player is midway through a turn-based action of theirs ([EntryStep]), judged from the
 * events of the line (each from the event alone) and the state at their local head.
 *
 * - The **group**: the player's own staging events (table-only, all attack or all block drafts), their declaration, and
 *   their answers to a decision the declaration (its costs) or the turn-based action (damage division, discard, untap
 *   choice) asked. Never trigger orders or targets, resolution choices, early answers or anything automatic (STK-030).
 * - The **entry**: the latest event before the group's first event (or before the local head, when nothing of it is made
 *   yet) whose first input is the player's own pass, whoever made it (them, their device by their mode, the other
 *   player's device assuming it). For attackers only a pass made in Control counts (their beginning of combat stop), else
 *   the search goes on to their "To combat" press. A pass their End turn made never counts: the End turn's start is the
 *   point (TRN-057). When the player's own action comes first, their priority before the step lies in it: the point is
 *   just before it.
 * - Undo's target is the entry's parent.
 */
object UndoEntries {
    /** How far back the search for an entry looks before it gives up (a fault). */
    private const val MAX_SCAN = 400

    /** How far back from the end of a line a new event can still change [entriesOf]'s result (an entry search looks back at
     * most [MAX_SCAN] events): a host works out the entries of the new events only, keeping the ones before. */
    const val STABLE = 2 * MAX_SCAN

    /** Where Undo goes for a player midway: just before [event] ([kind]: what it is, for the logs), for the action [step]. */
    data class Entry(val event: GameEvent, val step: EntryStep, val kind: String)

    /** What the search found: an [Entry], or nothing with [why]; [fault] when the line has no sensible point at all. */
    sealed interface Found {
        data class At(val entry: Entry) : Found
        data class None(val why: String, val fault: Boolean) : Found
    }

    /** The action a decision with [continuation] belongs to, when it is one of a turn-based action's (its top flow only:
     * a trigger placed during it is no part of it, Q4). */
    fun stepOf(continuation: Continuation?): EntryStep? = when (continuation) {
        is Continuation.Event -> when (continuation.planned) {
            is PlannedEvent.DeclareAttackers -> EntryStep.Attackers
            is PlannedEvent.DeclareBlockers -> EntryStep.Blockers
            else -> null
        }
        is Continuation.TurnBased -> when (continuation.action) {
            is TurnAction.CombatDamage -> EntryStep.Damage
            is TurnAction.CleanupDiscard -> EntryStep.Cleanup
            is TurnAction.Untap -> EntryStep.Untap
        }
        else -> null
    }

    /** The turn-based action of [me]'s that [state] (at their local head) awaits, or null. */
    fun awaited(state: GameState, me: PlayerId): EntryStep? {
        val pending = state.pending
        if (pending != null) return if (Host.decider(state, pending.decision.player) == me) stepOf(pending.continuation) else null
        if (state.priority.holder != null || Engine.result(state) != null || state.turn.number <= 0) return null
        val options = runCatching { Engine.options(state, me, EnginePreferences.of(state)) }.getOrDefault(emptyList())
        if (options.any { it is Input.DeclareAttackers && it.player == me }) return EntryStep.Attackers
        if (options.any { it is Input.DeclareBlockers && it.player == me }) return EntryStep.Blockers
        return null
    }

    /** The action [e] is part of when it is in [me]'s group (see above); [real]: whether it is their own real input. */
    fun groupOf(e: GameEvent, me: PlayerId, real: (GameEvent) -> Boolean): EntryStep? {
        if (e.author != me.value || e.assumed != null) return null
        val step = e.engine?.steps?.firstOrNull { it.input != null }
        if (step == null) {
            if (e.table.isEmpty()) return null
            if (e.table.all { it is TableChange.AttackDraft }) return EntryStep.Attackers
            if (e.table.all { it is TableChange.BlockDraft }) return EntryStep.Blockers
            return null
        }
        if (!real(e)) return null
        return when (val input = step.input) {
            is Input.DeclareAttackers -> EntryStep.Attackers.takeIf { input.player == me }
            is Input.DeclareBlockers -> EntryStep.Blockers.takeIf { input.player == me }
            is Input.Answer -> step.changes.firstNotNullOfOrNull { (it as? Change.PendingSet)?.before }
                ?.takeIf { it.decision.player == me }?.let { stepOf(it.continuation) }
            else -> null
        }
    }

    /** Whether [e] took the game into another step (or from the first-strike damage step to the regular one, CR 510.4): a
     * group of the player's on either side of it is another action. */
    private fun movesOn(e: GameEvent): Boolean = e.engine?.changes.orEmpty().any { c ->
        c is Change.Step || c is Change.Combat && c.before?.firstStrikeStep != c.after?.firstStrikeStep }

    /** Whether [e]'s first input is [me]'s pass. */
    fun ownPass(e: GameEvent, me: PlayerId): Boolean =
        e.engine?.steps?.firstNotNullOfOrNull { it.input } == Input.PassPriority(me)

    /**
     * The index of the first event of [me]'s group for [step] that runs back from [from] (inclusive, an index in [events]),
     * past the other player's events and anything not the player's, up to their own pass or own other action; [from] + 1
     * when none of the group is there.
     */
    fun runStart(events: List<GameEvent>, from: Int, step: EntryStep, me: PlayerId, real: (GameEvent) -> Boolean,
        point: (GameEvent) -> Boolean, awaited: Boolean = false): Int {
        var start = from + 1
        var i = from
        while (i >= 0 && from - i < MAX_SCAN) {
            val e = events[i]
            val group = groupOf(e, me, real)
            // A group event that took the game on into another step ended an earlier action (the first-strike division before
            // the regular one)
            if (group == step && (i < from || awaited) && movesOn(e)) break
            if (group == step) start = i
            else if (group != null || ownPass(e, me) || (e.author == me.value && point(e)) || movesOn(e)) break
            i--
        }
        return start
    }

    /**
     * [me]'s entry for [step] before index [start] of [events] (see above): [point] says what is one of the player's Undo
     * points (their real input or press).
     */
    fun entry(events: List<GameEvent>, start: Int, step: EntryStep, me: PlayerId, point: (GameEvent) -> Boolean): Found {
        var i = start - 1
        while (i >= 0 && start - 1 - i < MAX_SCAN) {
            val e = events[i]
            if (ownPass(e, me)) {
                endTurnOf(events, i, me)?.let { return Found.At(Entry(it, step, "your End turn ${it.id.take(8)} under way (TRN-057)")) }
                // Q7: before attackers, only a pass at beginning of combat made in Control is a point; else on to "To combat"
                if (step == EntryStep.Attackers && e.mode != ResponseMode.FullControl && e.press == null) { i--; continue }
                if (e.press != null) return Found.At(Entry(e, step, "your press ${e.press} ${e.id.take(8)}"))
                val by = when {
                    e.assumed != null -> "them, assumed"
                    e.author == me.value -> "you"
                    else -> "them"
                }
                return Found.At(Entry(e, step, "your entry pass ${e.id.take(8)} (authored by $by) into $step"))
            }
            if (e.author == me.value && point(e)) {
                val what = e.press?.let { "your press $it" } ?: "your action ${e.engine?.steps?.firstNotNullOfOrNull { it.input }?.toString()?.substringBefore('(') ?: "table-only"}"
                return Found.At(Entry(e, step, "$what ${e.id.take(8)} (your priority before $step is in it or before it)"))
            }
            if (e.engine?.steps.orEmpty().any { it.input == Input.PassPriority(me) })
                return Found.None("your pass before $step is folded into ${e.id.take(8)} by ${e.author.take(8)} (a pass nobody could avoid)", fault = false)
            i--
        }
        return Found.None("no pass or action of yours in the ${start - 1 - i} event(s) before ${events.getOrNull(start)?.id?.take(8) ?: "the head"}", fault = true)
    }

    /**
     * TRN-057: the first event of [me]'s End turn when their pass at index [at] of [events] is one their End turn made (or
     * its first): the latest own End turn press before it in the same turn, with no own real input and no other player's
     * action ending it (TRN-168) between; else null.
     */
    private fun endTurnOf(events: List<GameEvent>, at: Int, me: PlayerId): GameEvent? {
        var j = at
        while (j >= 0 && at - j < MAX_SCAN) {
            val e = events[j]
            if (e.author == me.value && e.press == MainPress.EndTurn) return e.takeIf { j == at || !turnChanges(e) }
            if (j != at) {
                if (turnChanges(e)) return null
                val inputs = e.engine?.steps.orEmpty().mapNotNull { it.input }
                if (e.author == me.value && e.assumed == null && inputs.any { it !is Input.PassPriority }) return null
                if (e.author == me.value && e.assumed == null && inputs.isEmpty() && e.table.isNotEmpty()) return null
                if (e.author != me.value && e.assumed == null && inputs.any { it is Input.Cast || it is Input.Activate || it is Input.PlayLand ||
                        it is Input.DeclareAttackers && it.attacks.isNotEmpty() }) return null
                if (e.author == me.value && e.press != null) return null
            }
            j--
        }
        return null
    }

    private fun turnChanges(e: GameEvent): Boolean =
        e.engine?.changes.orEmpty().any { it is Change.Step && it.before.number != it.after.number }

    /**
     * HIS-099, HIS-119: [me]'s entry events along [events] (each the pass that took them into a step where their turn-based
     * action of [enabled] followed, by its [EntryStep]), [awaitedAtEnd] the action the state after the last event awaits.
     */
    fun entriesOf(events: List<GameEvent>, me: PlayerId, real: (GameEvent) -> Boolean, point: (GameEvent) -> Boolean,
        enabled: Set<EntryStep>, awaitedAtEnd: EntryStep?): Map<String, EntryStep> {
        val out = HashMap<String, EntryStep>()
        fun add(start: Int, step: EntryStep) {
            val found = entry(events, start, step, me, point) as? Found.At ?: return
            if (ownPass(found.entry.event, me) && found.entry.event.press == null) out[found.entry.event.id] = step
        }
        var i = events.size - 1
        if (awaitedAtEnd != null && awaitedAtEnd in enabled) {
            val start = runStart(events, i, awaitedAtEnd, me, real, point, awaited = true)
            add(start, awaitedAtEnd)
            i = start - 1
        }
        while (i >= 0) {
            val step = groupOf(events[i], me, real)
            if (step != null && step in enabled) {
                val start = runStart(events, i, step, me, real, point)
                add(start, step)
                i = start - 1
            } else i--
        }
        return out
    }
}
