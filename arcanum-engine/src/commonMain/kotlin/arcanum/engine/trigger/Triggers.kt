package arcanum.engine.trigger

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.EventRole
import arcanum.api.Mechanic
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.Engine
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.TriggerOption
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.query.ViewBoard
import arcanum.engine.resolution.Casts
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.RoleObjects
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TriggerEvent
import arcanum.engine.state.TurnCount
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Functioning
import arcanum.engine.view.View
import arcanum.engine.view.isInstantOrSorcery
import arcanum.engine.view.keywordOf

/**
 * Triggered abilities (CR 603): which abilities the recorded events trigger (looking back in time for leaves-the-
 * battlefield triggers, CR 603.10), delayed triggers (CR 603.7), state triggers (CR 603.8), and putting them on the
 * Stack in APNAP order with their choices (CR 603.3, [Continuation.PlacingTriggers]). "This turn" questions over the
 * tagged events are [arcanum.engine.query.History].
 *
 * Detection runs as each event is recorded ([Recorder.record]): the abilities that trigger wait in
 * [GameState.triggered] (D42) until the next time a player would get priority.
 */
internal object Triggers {
    /** Events whose triggers are checked on the game as it was just before (CR 603.10a). */
    fun looksBack(change: Change): Boolean = when (change) {
        // Leaving the battlefield, an object all players can see put into a hand or library, and cards leaving a graveyard
        is Change.ZoneChange -> change.moves.any { looksBack(it) || it.from == Zone.Graveyard }
        is Change.Removed -> true
        is Change.Attached -> change.before != null && change.after != change.before
        // cr 63, CR 603.10b: phasing out, not phasing in
        is Change.Status -> change.flag == StatusFlag.PhasedOut && change.after
        // aer chunk 02: a spell being countered (CR 603.10e): judged while it was still on the Stack
        is Change.StackItemRemoved -> Meaning.Countered in change.meanings
        // cr 64: attachments moving together (counters, taps and phasing in at once don't look back)
        is Change.Simultaneous -> change.parts.any { it is Change.Attached && looksBack(it) }
        else -> false
    }

    /** Finds what [change] triggers (CR 603.2) and records it as waiting. [before] is the game just before it, for
     * look-back events; [targeting] as for [Recorder.record]. */
    fun detect(recorder: Recorder, whole: Change, before: GameState?, viewBefore: View? = null, targeting: arcanum.engine.casting.Snapshot? = null) {
        if (whole is Change.TriggersWaiting || whole is Change.DelayedTriggerRemoved || whole is Change.DelayedTriggerAdded) return
        val state = recorder.state
        var now = Engine.view(state)
        // hob backfill: storied gives its designation any time its condition holds, and continuous effects apply again
        // before triggers are looked for (CR 702.195a, c): an event that completes the condition already sees it
        if (recorder.parts == 0 && grantDesignations(recorder, now)) now = Engine.view(state)
        // fra: objects whose entering doesn't cause abilities to trigger (CR 603.2): the event without them
        // eld chunk 05a: a move that looks back (a creature dying) is muted by the effects of just before it, so a creature dying with
        // Hushbringer doesn't trigger abilities either (CR 603.10a)
        val beforeView = before?.let { b -> lazy { viewBefore ?: Engine.view(b) } }
        val sourcesNow = sources(state, now)
        val change = withoutMuted(state, now, whole, beforeView) ?: return stateTriggers(recorder, now, sourcesNow)
        val found = mutableListOf<WaitingTrigger>()
        val seen = mutableSetOf<String>()
        val paired = mutableSetOf<Source>()
        // CR 603.10a: look back for leaving the battlefield and the other look-back events
        if (before != null) {
            val then = beforeView!!.value
            sources(before, then).forEach { s ->
                seen += "${s.id}/${s.origin.key}"
                // cr 06: the parts that don't look back are seen by the abilities that exist just after the event (CR 603.10), so by this
                // one only if it still does (a permanent already there sees another enter as a third one leaves)
                val after = s in sourcesNow
                if (after) paired += s
                found += check(state, ViewBoard(before, then), now, change, s, Seen.Before(after))
            }
        }
        // Objects that didn't exist before the event (they entered with it) trigger as they are now, on the parts of a
        // look-back event that don't look back
        sourcesNow.filter { it !in paired }.forEach { s ->
            val was = before?.obj(s.id)
            val sees = when {
                // ltr chunk 12: a permanent that phased in with the event ("whenever … phases in", CR 702.26c) sees the whole event
                before == null || was?.phasedOut == true -> Seen.Whole
                // cr 06: an object that didn't exist before the event, or an ability the event gave one that was there
                else -> Seen.After
            }
            found += check(state, ViewBoard(state, now), now, change, s, sees, targets = if (targeting == null) null else false)
        }
        // bng sweep, CR 601.2c, 602.2b: what triggers on becoming a target triggered as the targets were chosen: also an ability of a permanent
        // that has been sacrificed since to pay a cost, not one of a permanent that is there only since then
        if (targeting != null && (change as? Change.StackItemAdded)?.item?.targets?.values?.any { it.isNotEmpty() } == true)
            sources(targeting.state, targeting.view).filter { s -> (s.ability.trigger as? Trigger.On)?.events.orEmpty().any { it is arcanum.api.EventPattern.BecomesTarget } }
                .forEach { s -> found += check(targeting.state, ViewBoard(targeting.state, targeting.view), targeting.view, change, s, targets = true) }
        found += discardedFromHand(state, now, change, seen)
        found += leftTheStack(state, now, change, seen)
        found += additional(state, now, change, found, before?.let { b -> ViewBoard(b, beforeView!!.value) })
        // CR 727.2: the initiative's inherent triggered abilities
        found += arcanum.engine.dungeon.Dungeons.inherent(state, now, change)
        // CR 726.2: the monarch's inherent triggered abilities
        found += arcanum.engine.turn.Monarch.inherent(state, change)
        // CR 702.179d: speed's inherent triggered ability
        found += arcanum.engine.turn.Speed.inherent(state, now, change)
        noteDraws(recorder, now, change, sourcesNow)
        val delayedFired = mutableListOf<arcanum.engine.state.DelayedTrigger>()
        delayedNow(state).forEach { dt ->
            val e = Evaluator(ViewBoard(state, now), Context(dt.controller, dt.source, dt.names))
            val instances = instancesOf(e, state, dt.trigger, if (dt.oneShot) EventMatcher.forUntil(change) else change)
            if (instances.isNotEmpty()) {
                // CR 603.7a: its text is the creating ability's words for it (the trigger order and the Stack show it)
                val ability = Ability.Triggered(dt.trigger, dt.instructions, text = dt.text, interveningIf = dt.interveningIf)
                // grn chunk 04: CR 603.4: with an intervening "if" it triggers only if that holds now (checked again as it resolves); its
                // event having happened, it is used up either way (CR 603.7b)
                val holding = instances.filter { instance ->
                    dt.interveningIf?.let { Evaluator(ViewBoard(state, now), Context(dt.controller, dt.source, dt.names, event = instance)).holds(it) } ?: true
                }
                // CR 603.7d, 608.2h: its source as it is now, or as it last existed; what was kept as the ability was created only when
                // the host has dropped the events it left in
                val sourceSeen = dt.source?.let { snapshot(ViewBoard(state, now), it) ?: dt.snapshots.firstOrNull { s -> s.id == it } }
                (if (dt.repeats) holding else holding.take(1)).forEach { instance ->
                    found += WaitingTrigger(dt.controller, ability, null, dt.source, sourceSeen,
                        instance, delayedTrigger = dt.id, names = dt.names, snapshots = dt.snapshots, oneShot = dt.oneShot, delayedSince = dt.timestamp)
                }
                if (!dt.repeats) delayedFired += dt
            }
        }
        if (found.isNotEmpty()) {
            val entering = permanentsEntered(state, now, change)
            addWaiting(recorder, if (entering.isEmpty()) found else found.map { if (causedByAny(it, entering)) it.copy(enteringCaused = true) else it })
        }
        delayedFired.forEach { recorder.record(Change.DelayedTriggerRemoved(it, listOf(Meaning.Triggered))) }
        stateTriggers(recorder, now, sourcesNow)
    }

    /** Says in the host's log ([Recorder.notes]) how each ability that triggers on draws "except the first one they draw in each of their draw
     * steps" took the draw [change] is: spared as that first one, or not (problem report MAAHAX). */
    private fun noteDraws(recorder: Recorder, now: View, change: Change, sources: List<Source>) {
        val draws = (change as? Change.ZoneChange)?.moves.orEmpty().filter { Meaning.Drew in it.meanings }
        if (draws.isEmpty()) return
        val state = recorder.state
        for (s in sources) for (pattern in (s.ability.trigger as? Trigger.On)?.events.orEmpty()) {
            val step = (pattern as? arcanum.api.EventPattern.Draw)?.exceptFirstIn ?: continue
            val e = Evaluator(ViewBoard(state, now), Context(s.controller, s.id))
            for (m in draws) if (e.matches(pattern.players, m.before.owner)) {
                val first = EventMatcher.firstDrawIn(state, step, m.before.owner, m.before.id)
                // The reason first: a host may cut a long line
                recorder.notes += "${now[s.id]?.characteristics?.name} (${s.id}) " + (if (first) "doesn't trigger, the first" else "can trigger, not the first") +
                    " card drawn in the player's own ${step.toString().lowercase()} step (CR 504.1): ${m.before.owner} drew ${m.before.id} in the " +
                    "${state.turn.step} step of ${state.turn.active}'s turn ${state.turn.number}"
            }
        }
    }

    // ogw fix 13
    /** The delayed triggered abilities that can trigger now: those not of another turn or phase (CR 603.7). */
    fun delayedNow(state: GameState): List<arcanum.engine.state.DelayedTrigger> = state.delayedTriggers.values.filter { dt ->
        !(dt.laterTurn && state.turn.number <= dt.createdTurn) && (dt.inTurn == null || state.turn.extraTurnKey == dt.inTurn) && (dt.inPhase == null || state.turn.phaseKey == dt.inPhase)
    }

    /**
     * CR 605.1b, 605.4a: a triggered mana ability (it triggers from tapping for mana, could add mana and has no targets)
     * doesn't wait for the Stack: it resolves right after the mana ability that triggered it, whatever else it does.
     */
    fun resolveManaTriggers(act: Act, colors: List<arcanum.api.Color?> = emptyList()) {
        val recorder = act.recorder
        val waiting = recorder.state.triggered.toList()
        // ogw chunk 07: a permanent whose mana ability made no mana, or none of the type asked for, wasn't tapped for it (CR 106.12a)
        val triggered = waiting.filterIndexed { i, it -> !tappedForNone(act, it, i) }
        val mana = triggered.filter { isManaTrigger(it) }
        if (mana.isEmpty() && triggered.size == waiting.size) return
        recorder.record(Change.TriggersWaiting(waiting, triggered.filterNot { it in mana }))
        // CR 605.4a: a colour they ask is chosen as they resolve: said already in a payment, else asked (the payment redone with the answer, D29)
        act.colorsAhead = colors.toMutableList()
        try {
            // ogw fix 14, CR 603.2h: "triggers only once each turn" counts these too, though they are never put on the Stack
            mana.forEach { t -> if ((t.ability as Ability.Triggered).let { it.perTurn != null || it.once }) t.source?.let { recordTriggerCount(act, it, t.origin) } }
            mana.forEach { t ->
                val ability = t.ability as Ability.Triggered
                if (ability.actionOncePerTurn && actionTaken(recorder.state, t.source, t.origin, t.controller)) return@forEach
                // CR 603.4: an intervening "if" is checked again as it resolves
                if (ability.interveningIf?.let { act.evaluator(Context(t.controller, t.source, t.names, event = t.event, origin = t.origin)).holds(it) } == false) return@forEach
                val scope = arcanum.engine.resolution.Scope(act, arcanum.engine.action.Cause(t.controller, t.source, null,
                    "mana-trigger@${recorder.state.nextTimestamp()}", says = t.ability), t.names, t.event)
                val steps = ability.instructions.steps
                steps.indices.forEach { i ->
                    if (ability.actionOncePerTurn) arcanum.engine.resolution.Resolution.runCounted(scope, steps, i, t.source, t.origin, t.controller) else arcanum.engine.resolution.Steps.run(scope, steps[i])
                }
            }
        } finally {
            act.colorsAhead = null
        }
    }

    /** Whether [t], waiting at [place], waits because a permanent was tapped for mana and the mana ability that tapped it made none, or none of the type [t] asks for ("for {C}", "of the chosen
     * color"): then it doesn't trigger (CR 106.12a: it triggers when that ability "resolves and produces mana or the specified type of mana", known only once it has resolved). */
    private fun tappedForNone(act: Act, t: WaitingTrigger, place: Int): Boolean {
        val taps = ((t.ability as? Ability.Triggered)?.trigger as? Trigger.On)?.events.orEmpty().map { (it as? arcanum.api.EventPattern.Tap)?.takeIf(EventMatcher::forMana) ?: return false }
        val tapped = t.event.objects.firstOrNull { it.role == EventRole.Object }?.ids?.firstOrNull() ?: return false
        val made = act.madeByTapping(tapped) ?: return false
        // One that waited before then is of an earlier tap, judged as that one's mana was made
        if (taps.isEmpty() || place < (act.waitingAsTapped(tapped) ?: return false)) return false
        val e = act.evaluator(Context(t.controller, t.source, t.names, event = t.event))
        return taps.none { tap -> EventMatcher.producing(e, tap).let { wanted -> made.any { wanted == null || it.color in wanted } } }
    }

    private fun isManaTrigger(t: WaitingTrigger): Boolean = (t.ability as? Ability.Triggered)?.let(::isManaTrigger) == true

    /** A triggered mana ability the engine resolves at once (CR 605.1b, 605.4a). */
    fun isManaTrigger(ability: Ability.Triggered): Boolean = ability.instructions.modes == null && ability.isManaAbility()

    /** stx chunk 08: the permanents entering the battlefield in [change], as the abilities that trigger on them ([causedByAny]) were caused by a permanent entering
     * (CR 603.2, as "triggers an additional time" judges it, CR 603.2d). */
    private val PERMANENT_ENTERS = arcanum.api.EventPattern.ZoneChange(arcanum.api.ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent), to = arcanum.api.Zone.Battlefield)
    private fun permanentsEntered(state: GameState, view: View, change: Change): List<TriggerEvent> =
        EventMatcher.instances(Evaluator(ViewBoard(state, view), Context(state.turn.active)), PERMANENT_ENTERS, change)

    // cr 62
    /** CR 603.2d: whether [t] triggered on one of [occurrences] of the same event: what it triggered on is about the same objects, or names none. A permanent leaving
     * with a creature that dies isn't that creature dying. */
    private fun causedByAny(t: WaitingTrigger, occurrences: List<TriggerEvent>): Boolean {
        fun about(e: TriggerEvent) = e.objects.filter { it.role == EventRole.Object || it.role == EventRole.Before || it.role == EventRole.After }.flatMap { it.ids }
        val on = about(t.event).toSet()
        return on.isEmpty() || occurrences.any { o -> about(o).let { ids -> ids.isEmpty() || ids.any { it in on } } }
    }

    /** Puts [triggers] among those waiting to go on the Stack (CR 603.2, 603.3). */
    fun addWaiting(recorder: Recorder, triggers: List<WaitingTrigger>) {
        if (triggers.isEmpty()) return
        val before = recorder.state.triggered.toList()
        val state = recorder.state
        val stamp = state.nextTimestamp()
        // cr 46: one that other abilities may trigger on gets its Stack object's id now, for them to name it by
        val ids = generateSequence(before.size) { it + 1 }.map { ObjectId.StackItem("trigger:$stamp.$it") }.filter { id -> before.none { it.stackId == id } }.iterator()
        val added = triggers.map { t ->
            val named = if (t.stackId == null && (t.enteringCaused || causedByAttack(t))) t.copy(stackId = ids.next()) else t
            if (!untilEvent((t.ability as? Ability.Triggered)?.instructions)) named
            else named.copy(names = t.names.with(TRIGGERED_AT, arcanum.engine.state.NamedValue.Number(state.eventsOf(state.turn.number).size)))
        }
        recorder.record(Change.TriggersWaiting(before, before + added))
        added.forEach { triggered(recorder, it) }
    }

    /** vcube: how many events of the turn had happened as an ability that moves something "until" an event triggered (CR 610.3b). */
    internal const val TRIGGERED_AT = "\$triggered-at"

    /** Whether [instructions] move something until an event ([arcanum.api.Effect.Move.untilEvent]). */
    private fun untilEvent(instructions: arcanum.api.Instructions?): Boolean {
        fun waits(steps: List<arcanum.api.Step>): Boolean = steps.any { s ->
            when (s) {
                is arcanum.api.Step.Do -> (s.effect as? arcanum.api.Effect.Move)?.untilEvent != null
                is arcanum.api.Step.May -> waits(s.steps)
                is arcanum.api.Step.Pay -> waits(s.steps)
                is arcanum.api.Step.Simultaneously -> waits(s.steps)
                is arcanum.api.Step.If -> waits(s.then) || waits(s.otherwise)
                is arcanum.api.Step.ForEach -> waits(s.steps)
                is arcanum.api.Step.Repeat -> waits(s.steps)
                is arcanum.api.Step.RepeatWhile -> waits(s.steps)
                else -> false
            }
        }
        return instructions != null && (waits(instructions.steps) || instructions.modes?.options.orEmpty().any { untilEvent(it.instructions) } ||
            instructions.spliced.any { untilEvent(it) })
    }

    // fra
    /**
     * A card's own "when you discard this card" works from the hand (CR 113.6k): found on the discarded card as it is now,
     * its abilities that work in the hand (those that work where it went were found with the other new objects).
     */
    private fun discardedFromHand(state: GameState, now: View, change: Change, seen: Set<String>): List<WaitingTrigger> =
        (change as? Change.ZoneChange)?.moves.orEmpty().filter { it.from == Zone.Hand && Meaning.Discarded in it.meanings }.flatMap { m ->
            val o = now[m.after.id] ?: return@flatMap emptyList()
            val c = o.characteristics ?: return@flatMap emptyList()
            c.abilities.flatMap { inst ->
                val ability = inst.ability as? Ability.Triggered
                // eld chunk 02: also an ability with other events ("When this creature dies and when you discard this card"): it works in the hand
                // and wherever the card goes only when that zone is one of those it works in (found with the other new objects then)
                val zones = ability?.let { Functioning.zones(it, c.isInstantOrSorcery()) }
                if (ability == null || zones == null || Zone.Hand !in zones || m.to in zones ||
                    "${o.id}/${inst.origin.key}" in seen) emptyList()
                // the event names the card as it was in the hand
                else check(state, ViewBoard(state, now), now, change, Source(m.before.id, o.owner, ability, inst.origin, now.keywordOf(state, inst.origin, c.abilities)))
            }
        }

    /**
     * A spell's own "when this spell is put into a graveyard during its resolution" (haunt, CR 702.55a) works on the Stack (CR 113.6k):
     * found on the card as it is now, its abilities that trigger on itself leaving the Stack, the event naming the spell it was.
     */
    private fun leftTheStack(state: GameState, now: View, change: Change, seen: Set<String>): List<WaitingTrigger> =
        (change as? Change.ZoneChange)?.moves.orEmpty().filter { it.from == Zone.Stack }.flatMap { m ->
            val o = now[m.after.id] ?: return@flatMap emptyList()
            val c = o.characteristics ?: return@flatMap emptyList()
            c.abilities.flatMap { inst ->
                val ability = inst.ability as? Ability.Triggered
                val fromStack = (ability?.trigger as? Trigger.On)?.events.orEmpty().any {
                    it is arcanum.api.EventPattern.ZoneChange && it.from == Zone.Stack && it.objects == arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self)
                }
                if (ability == null || !fromStack || Functioning.zones(ability, c.isInstantOrSorcery()) != setOf(Zone.Stack) ||
                    "${o.id}/${inst.origin.key}" in seen) emptyList()
                else check(state, ViewBoard(state, now), now, change, Source(m.before.id, m.before.controller ?: o.owner, ability, inst.origin, now.keywordOf(state, inst.origin, c.abilities)))
            }
        }

    /** One triggered ability of an object where it functions (CR 113.6); [keyword]: the keyword it is the expansion of, null for any other. */
    private data class Source(
        val id: ObjectId, val controller: PlayerId, val ability: Ability.Triggered, val origin: AbilityOrigin, val keyword: arcanum.api.Keyword?,
    )

    private fun sources(state: GameState, view: View): List<Source> = view.objects.values.flatMap { o ->
        val c = o.characteristics ?: return@flatMap emptyList()
        val obj = o.obj ?: return@flatMap emptyList()
        if (obj.phasedOut) return@flatMap emptyList()
        c.abilities.mapNotNull { instance ->
            val ability = instance.ability as? Ability.Triggered ?: return@mapNotNull null
            // Emblems' abilities work in the command zone (CR 114.4)
            if (o.zone != Zone.Command && o.zone !in Functioning.zones(ability, c.isInstantOrSorcery())) return@mapNotNull null
            // CR 702.21a: a ward ability of an object whose ward "doesn't trigger"
            val expansion = instance.origin as? AbilityOrigin.Expansion
            if (expansion != null && o.mechanics.any { it.mechanic == arcanum.api.Mechanic.WardDoesntTrigger } &&
                c.abilities.any { it.origin == expansion.keyword && it.ability is arcanum.api.Keyword.Ward }) return@mapNotNull null
            Source(o.id, o.controller ?: o.owner, ability, instance.origin, view.keywordOf(state, instance.origin, c.abilities))
        }
    }

    /**
     * Which parts of an event an ability sees, as it existed just before it or exists just after it (CR 603.10): the parts that look
     * back for its trigger ([looksBackFor]) are seen by the abilities of before, the others by those of after.
     */
    private sealed interface Seen {
        /** The event doesn't look back: all of it. */
        data object Whole : Seen
        /** An ability that existed before, judged then: what looks back, and the rest too, judged now, if it still exists ([after]). */
        data class Before(val after: Boolean) : Seen
        /**
         * An ability of an object that didn't exist before the event, or one an object has only since it: what doesn't look back (a card's
         * graveyard ability doesn't see the creatures that died with it, nor its own death; entering the battlefield is seen, CR 603.6a). An
         * ability that triggers on a card put into a graveyard or exile "from anywhere" isn't a leaves-the-battlefield ability (CR 603.6c):
         * only the objects that exist just after the event see it, their own arrival too (CR 603.10).
         */
        data object After : Seen
    }

    /** The boards an ability sees the two parts of an event on ([Seen]): [back] what looks back, [ahead] the rest; null: it doesn't
     * see that part. */
    class Sight(val back: Evaluator?, val ahead: Evaluator?)

    /** The occurrences of [pattern] in [change] as [sight] sees them. */
    private fun occurrences(sight: Sight, pattern: arcanum.api.EventPattern, change: Change, door: Int?): List<TriggerEvent> {
        fun on(e: Evaluator?, part: Change?) = if (e == null || part == null) emptyList() else EventMatcher.instances(e, pattern, part, door = door)
        if (change !is Change.ZoneChange) return if (looksBackFor(pattern, change)) on(sight.back, change) else on(sight.ahead, change)
        val fromAnywhere = pattern is arcanum.api.EventPattern.ZoneChange && EventMatcher.fromAnywhere(pattern)
        // cr 20, CR 603.6c, 731.3, 713.8: the cards of a merged or melded permanent each put into a zone "from anywhere": no look back, each as it is
        // there
        val split = if (pattern is arcanum.api.EventPattern.ZoneChange && EventMatcher.eachCard(pattern)) change.moves.filter { it.parts.isNotEmpty() } else emptyList()
        val cards = split.flatMap { EventMatcher.components(it) }
        val (back, ahead) = change.moves.filter { it !in split }.partition { m -> looksBack(m) && !fromAnywhere || leavesGraveyard(pattern, m) }
        fun part(moves: List<arcanum.engine.change.Move>) = if (moves.size == change.moves.size) change else moves.takeIf { it.isNotEmpty() }?.let { change.copy(moves = it) }
        // cr 50, CR 603.6c, 603.10a: put there from the battlefield, they are seen by the abilities that existed just before, also one that left with them
        if (cards.isNotEmpty() && (pattern as arcanum.api.EventPattern.ZoneChange).from == Zone.Battlefield)
            return on(sight.back, part(back)) + on(sight.back?.let { sight.ahead ?: it }, change.copy(moves = cards)) + on(sight.ahead, part(ahead))
        return on(sight.back, part(back)) + on(sight.ahead, if (cards.isEmpty()) part(ahead) else change.copy(moves = ahead + cards))
    }

    /** An event other than a zone change that looks back for [pattern]: control passing looks back for "loses control of" and "gains
     * control of … from" (CR 603.10d), not for "gains control of" alone. cr 63: an attachment moving to another object looks back for "becomes
     * unattached" (CR 603.10c), not for "becomes attached". */
    private fun looksBackFor(pattern: arcanum.api.EventPattern, change: Change): Boolean = when (change) {
        is Change.Happened -> (pattern as? arcanum.api.EventPattern.ControlChange)?.from != null
        is Change.Attached -> pattern !is arcanum.api.EventPattern.Attach
        is Change.Simultaneous -> change.parts.first() !is Change.Attached || looksBackFor(pattern, change.parts.first())
        else -> true
    }

    /** CR 603.10a: a card leaving a graveyard looks back for an ability that triggers on that (not for one that triggers on it entering
     * the battlefield, CR 603.6a). */
    private fun leavesGraveyard(pattern: arcanum.api.EventPattern, m: arcanum.engine.change.Move): Boolean =
        m.from == Zone.Graveyard && EventMatcher.leavesGraveyard(pattern)

    /** One move that looks back (CR 603.10a): leaving the battlefield, or an object all players can see put into a hand
     * or library. */
    private fun looksBack(m: arcanum.engine.change.Move): Boolean =
        m.from == Zone.Battlefield || ((m.to == Zone.Hand || m.to == Zone.Library) && m.from != Zone.Hand && m.from != Zone.Library)

    /** cr 28, CR 702.154d, 607.2h: whether [change] is [s]'s object enlisting a creature for another of its enlist abilities than the one [s] is of. */
    private fun forOtherEnlist(change: Change, s: Source): Boolean {
        val enlisted = (change as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.Enlisted ?: return false
        // cr 52, CR 607.5: enlist's trigger gained without its static ability ("has all triggered abilities of") is linked to no cost
        if (s.origin is AbilityOrigin.Borrowed && generateSequence<AbilityOrigin>(s.origin) { (it as? AbilityOrigin.Borrowed)?.origin }.last() is AbilityOrigin.Expansion)
            return s.id == enlisted.attacker
        val keyword = (s.origin as? AbilityOrigin.Expansion)?.keyword ?: return false
        return s.id == enlisted.attacker && enlisted.instance != null && keyword.key != enlisted.instance
    }

    /** cr 54, CR 607.2h, 607.5, 702.94a: whether [change] is a reveal [s]'s object made by another ability than the one [s], a "When you reveal … this way", is
     * linked to: another of its keywords (of two miracles), or one of its own where [s] was given to it and the other way round. */
    private fun forOtherReveal(change: Change, s: Source): Boolean {
        val by = (change as? Change.Happened)?.takeIf { it.event is arcanum.engine.change.GameEvent.Revealed }?.by ?: return false
        val revealing = by.ability?.takeIf { by.source == s.id } ?: return false
        if ((s.ability.trigger as? Trigger.On)?.events.orEmpty().none { it is arcanum.api.EventPattern.Reveal && it.thisWay }) return false
        return givenWith(revealing) != givenWith(s.origin)
    }

    /** What an ability from [origin] is linked within (CR 607.1, 607.5): the keyword it is of, what gave it to its object, or the text of its object. */
    private fun givenWith(origin: AbilityOrigin): Any? = when (origin) {
        is AbilityOrigin.Expansion -> origin.keyword
        is AbilityOrigin.FromAbility -> Triple(origin.source, origin.by, origin.mechanic)
        is AbilityOrigin.FromEffect -> origin.effect to origin.mechanic
        is AbilityOrigin.Borrowed -> origin.from
        else -> null
    }

    /** What [change] triggers of [s]. [targets]: only for becoming a target (true) or only for anything else (false); null: for all it triggers on. */
    private fun check(
        state: GameState, board: ViewBoard, now: View, change: Change, s: Source, sees: Seen = Seen.Whole, targets: Boolean? = null,
    ): List<WaitingTrigger> {
        // cr 06: with the granter's or the pair's memory its condition reads too ("a spell of the chosen color", CR 607.2d, 607.5)
        val names = grantedNames(board.state, s.id, s.origin)
        val e = Evaluator(board, Context(s.controller, s.id, names))
        if (forOtherEnlist(change, s) || forOtherReveal(change, s)) return emptyList()
        val seen = withoutMutedFor(state, board, now, change, s) ?: return emptyList()
        val nowBoard = ViewBoard(state, now)
        val lookBack = sees is Seen.Before
        val sight = when (sees) {
            Seen.Whole -> null
            is Seen.Before -> Sight(e, if (sees.after) Evaluator(nowBoard, e.ctx) else null)
            Seen.After -> Sight(null, e)
        }
        val trigger = worksFrom(now, s).let { t ->
            if (targets == null || t !is Trigger.On) t else t.copy(events = t.events.filter { (it is arcanum.api.EventPattern.BecomesTarget) == targets }) }
        val instances = instancesOf(e, board.state, trigger, seen, door = (s.origin.root as? AbilityOrigin.Printed)?.face, sight = sight)
        if (instances.isEmpty()) return emptyList()
        val sourceSeen = if (lookBack) snapshot(board, s.id) else null
        return instances.filter { instance ->
            // Conditions are checked right after the event (CR 603.4); the source may have left (last known information)
            val check = Evaluator(nowBoard, Context(s.controller, s.id, names, event = instance, origin = s.origin))
            (s.ability.triggersOnlyIf?.let { check.holds(it) } ?: true) && (s.ability.interveningIf?.let { check.holds(it) } ?: true)
        }.let { limited(state, board.state, s, it) }.map { instance ->
            WaitingTrigger(s.controller, s.ability, s.origin, s.id, sourceSeen ?: snapshot(nowBoard, s.id), instance, names = names, keyword = s.keyword)
        }
    }

    /**
     * The trigger of [s] with the events that don't work where its object is now dropped (CR 113.6, 113.6k, 702.29c): "whenever you
     * cycle this card or cycle another card while this enchantment is on the battlefield" sees this card cycled from wherever it winds
     * up, but another card cycled only while the object is on the battlefield, not in a hand or graveyard. mh1 sweep: so does every other
     * trigger condition: "When you cast this spell and whenever another creature you control dies" sees a creature die only once the
     * object is on the battlefield, not while it's a spell; "When you discard this card and whenever …" not while it's in the hand. An
     * emblem's abilities work in the command zone (CR 113.6p).
     */
    private fun worksFrom(now: View, s: Source): Trigger {
        val trigger = s.ability.trigger as? Trigger.On ?: return s.ability.trigger
        if (s.ability.functionsIn != null || trigger.events.size < 2) return trigger
        val o = now[s.id] ?: return trigger
        if (o.zone == Zone.Command) return trigger
        val usual = if (o.characteristics?.isInstantOrSorcery() == true) setOf(Zone.Stack) else setOf(Zone.Battlefield)
        val kept = trigger.events.filter { o.zone in Functioning.eventZones(it, usual) }
        return if (kept.size == trigger.events.size) trigger else trigger.copy(events = kept)
    }

    // gtc
    /** The names of the effect that granted a triggered ability ("the encoded card" of cipher, CR 702.99c): the granted
     * ability refers to what the effect bound as it was created. */
    private fun grantedNames(state: GameState, source: ObjectId, origin: AbilityOrigin): arcanum.engine.state.Bindings =
        ((origin as? AbilityOrigin.FromEffect)?.let { state.effects[it.effect]?.names } ?: arcanum.engine.state.Bindings.EMPTY)
            // m21 fixes: a granted ability reads its granter's choices (CR 607.1a, 607.2d)
            .with(arcanum.engine.query.GrantedMemory.names(state, source, origin))

    private fun snapshot(board: ViewBoard, id: ObjectId): ObjectSnapshot? {
        val o = board.state.obj(id) ?: return board.snapshot(id)
        val v = board.view[id]
        return ObjectSnapshot(id, o.owner, v?.controller ?: o.controller, o.zone, v?.characteristics, o.counters, o.damage,
            o.tapped, o.isToken, o.attachedTo, o.cast, o.linked, arcanum.engine.state.snapshotStatuses(o),
            frontFaceCost = arcanum.engine.query.FrontFaces.cost(board.state, o),
            stationsWithToughness = v?.has { it == arcanum.api.Mechanic.StationsWithToughness } == true,
            cantBeCopied = v?.has { it == arcanum.api.Mechanic.CantBeCopied } == true,
            basePower = v?.modifiedBasePower).inCombatOf(board.state)
    }

    /** "Triggers only once each turn" (CR 603.2): counted on the source object per turn number (D41) once put on the
     * Stack, and the instances that triggered and still wait to be put there. cr 62: a source that left in the event is counted as it last was on [seen], the
     * game its ability is judged in (CR 603.10a). */
    private fun limited(state: GameState, seen: GameState, s: Source, instances: List<TriggerEvent>): List<TriggerEvent> {
        // dsk gaps: "Do this only once each turn" (CR 603.2h): only if its controller hasn't taken that action this turn
        if (s.ability.actionOncePerTurn && actionTaken(state, s.id, s.origin, s.controller)) return emptyList()
        // "This ability triggers only once": for as long as the object exists
        if (s.ability.once) {
            val waiting = state.triggered.count { it.source == s.id && it.origin?.key == s.origin.key }
            val placed = (state.obj(s.id) ?: seen.obj(s.id))?.uses?.triggers?.filter { it.key == s.origin.key }?.sumOf { it.count } ?: 0
            return instances.take((1 - placed - waiting).coerceAtLeast(0))
        }
        val limit = s.ability.perTurn ?: return instances
        val waiting = state.triggered.count { it.source == s.id && it.origin?.key == s.origin.key }
        val placed = (state.obj(s.id) ?: seen.obj(s.id))?.uses?.triggers?.firstOrNull { it.key == s.origin.key && it.turn == state.turn.number }?.count ?: 0
        return instances.take((limit - placed - waiting).coerceAtLeast(0))
    }

    // dsk gaps
    /** Whether [player] has taken the action of [source]'s "Do this only once each turn" ability [origin] this turn
     * (CR 603.2h): kept with the player ([takeAction]), so also once the source has left (CR 113.7a). */
    fun actionTaken(state: GameState, source: ObjectId?, origin: AbilityOrigin?, player: PlayerId): Boolean =
        state.ledgers[player]?.get(actionKey(source ?: return false, origin ?: return false)) == state.turn.number

    /** Counts the action of [source]'s "Do this only once each turn" ability [origin] as taken this turn by [player]. */
    fun takeAction(recorder: Recorder, source: ObjectId, origin: AbilityOrigin, player: PlayerId) {
        val key = actionKey(source, origin)
        recorder.record(Change.Ledger(player, key, recorder.state.ledgers[player]?.get(key) ?: 0, recorder.state.turn.number))
    }

    /** The key under which the turn an action of "Do this only once each turn" was last taken in is kept. */
    private fun actionKey(source: ObjectId, origin: AbilityOrigin): String = "\$action:$source:${origin.key}"

    /** The object a damage event of [trigger] was dealt to, when it was dealt to an object rather than a player. */
    private fun damagedObject(trigger: Trigger.On, unit: TriggerEvent): Any? =
        if (trigger.events.all { it is arcanum.api.EventPattern.Damage }) unit.objects.firstOrNull { it.role == EventRole.Object }?.ids else null

    // cr 43
    /** The planeswalker or battle an attack event of [trigger] is on, when it isn't on a player (CR 508.1b). */
    private fun attackedObject(trigger: Trigger.On, unit: TriggerEvent): Any? =
        if (trigger.events.all { it is arcanum.api.EventPattern.Attack }) unit.objects.firstOrNull { it.role == EventRole.Defender }?.ids else null

    /** What a [Trigger.On.batchPerPlayer] batch is about: the planeswalker or battle attacked (an attack's player is the one defending it, so
     * two planeswalkers of one player are two batches, CR 508.3e, 603.2c), else its player, or the object (battle) it was dealt damage to (CR 310.6);
     * vcube chunk 04: for cards put into a library, whose library it is: their owner's, whoever controlled them (CR 400.3). */
    private fun batchKey(e: Evaluator, trigger: Trigger.On, unit: TriggerEvent): Any? = attackedObject(trigger, unit) ?:
        unit.takeIf { trigger.events.all { it is arcanum.api.EventPattern.ZoneChange && it.to == arcanum.api.Zone.Library } }
            ?.objects?.firstOrNull { it.role == EventRole.After }?.ids?.firstNotNullOfOrNull { e.board.state.obj(it)?.owner } ?: unit.players.firstOrNull() ?: damagedObject(trigger, unit)

    // cr 77
    /** Whose event [trigger] counts when it isn't the event's player's ([Trigger.On.nthThisTurn]): the attacking creature's, or that of the source dealing
     * damage ("deals combat damage to a player"; "is dealt damage" is about what is dealt it). Null: the player's. */
    private fun doer(trigger: Trigger.On): EventRole? = when {
        trigger.events.all { it is arcanum.api.EventPattern.Attack } -> EventRole.Object
        trigger.events.all { it is arcanum.api.EventPattern.Damage && it.per != arcanum.api.DamageOccurrence.Recipient } -> EventRole.Source
        else -> null
    }

    private fun TriggerEvent.ids(role: EventRole): List<ObjectId> = objects.filter { it.role == role }.flatMap { it.ids }

    /** The instances of [trigger] in [change] (CR 603.2): one per event, or one per batch ([Trigger.On.oneOrMore], CR
     * 603.2c by wording), the nth this turn only ([Trigger.On.nthThisTurn], counting the same units: earlier instances,
     * or earlier batches, so "one or more cards for the first time each turn" keeps the whole batch); chapter abilities
     * as lore counters pass their numbers (CR 715.2b). */
    fun instancesOf(e: Evaluator, state: GameState, trigger: Trigger, change: Change, door: Int? = null, sight: Sight? = null): List<TriggerEvent> = when (trigger) {
        is Trigger.On -> {
            // cr 52, CR 603.2, 608.2i: an earlier event of the turn counts by what its objects were as it happened ([past])
            val then by lazy { Evaluator(LastKnownBoard(e.board), e.ctx) }
            fun unitsOf(c: Change, sight: Sight?, past: Boolean): List<TriggerEvent> {
                val all = trigger.events.flatMap { p ->
                    val found = if (past) EventMatcher.instances(then, p, c, door = door, history = true)
                        else if (sight == null) EventMatcher.instances(e, p, c, door = door) else occurrences(sight, p, c, door)
                    // gtc: "whenever a +1/+1 counter is put on …" triggers once per counter put (CR 603.2c)
                    // cr 75, CR 122.7: "when the third plan counter is put on …" once, however many were put
                    if (p is arcanum.api.EventPattern.CountersPut && !trigger.oneOrMore && p.reaching == null) found.flatMap { t -> List(t.amount ?: 1) { t.copy(amount = 1) } }
                    else found
                }
                val batches = when {
                    !trigger.oneOrMore -> all
                    all.isEmpty() -> emptyList()
                    // mom: damage to a battle has no player: one batch per battle dealt damage ("to a player or battle", CR 310.6)
                    trigger.batchPerPlayer -> all.groupBy { u -> batchKey(e, trigger, u) }.values.map { batch(it) }
                    else -> listOf(batch(all))
                }
                // hob: "with creatures with total power 12 or greater": only a batch whose objects add up to it (CR 603.2c)
                val total = trigger.batchTotal ?: return batches
                return batches.filter { b ->
                    b.objects.filter { it.role == EventRole.Object }.flatMap { it.ids }.distinct().sumOf { e.property(total.property, it) } >= e.value(total.atLeast)
                }
            }
            fun units(c: Change, sight: Sight? = null, past: Boolean = false): List<TriggerEvent> =
                // snc: counters put at once on several objects or players (one event, CR 122.6) are one batch only for a trigger on
                // "one or more" of them ([Trigger.On.acrossHolders]); "one or more counters are put on a creature" triggers once for
                // each creature they are put on (CR 603.2c); cr 62: permanents tapped, untapped, phasing in or attached at once are one batch
                if (c is Change.Simultaneous && trigger.oneOrMore && !trigger.acrossHolders)
                    c.parts.groupBy { (it as? Change.Counters)?.holder }.values.flatMap { unitsOf(Change.Simultaneous(it), sight, past) }
                else unitsOf(c, sight, past)
            // "during each of your draw steps" ([Trigger.On.during]): only events in that step of the controller's own turn count, and only
            // there it triggers (snc: an opponent's draw step is not one of yours)
            val inStep = trigger.during == null || (state.turn.step == trigger.during && state.turn.active == e.ctx.you)
            val now = if (inStep) units(change, sight) else emptyList()
            val counted = if (now.isEmpty()) now else trigger.nthThisTurn?.let { n ->
                // gtc: the events before this one (the last equal one: two combats can make equal changes)
                val events = state.eventsOf(state.turn.number)
                // snc: counters put at once are logged as their parts: the event begins at the first
                val first = (change as? Change.Simultaneous)?.parts?.firstOrNull() ?: change
                val at = events.indexOfLast { it === first }.takeIf { it >= 0 } ?: events.indexOfLast { it == first }
                var before = if (at >= 0) events.take(at) else events
                // within [during]: counted from the start of this step (its latest beginning: extra combats repeat steps)
                trigger.during?.let { step -> before = EventMatcher.sinceBegan(before, step) }
                val earlier = before.flatMap { units(it, past = true) }
                // hob: for that player ("an opponent draws their second card each turn": each opponent's own draws, CR 603.2)
                // cr 77, CR 603.2: an attack or damage a creature deals is that creature's, whichever player it is on ("whenever this creature attacks for the
                // first time each turn" in another combat phase, against another player)
                fun same(a: TriggerEvent, b: TriggerEvent) = doer(trigger)?.let { role -> a.ids(role) == b.ids(role) } ?: (a.players.firstOrNull() == b.players.firstOrNull())
                // spm: "your first or second card each turn" ([Trigger.On.throughNth]): any of the first n
                fun nth(k: Int) = if (trigger.throughNth) k <= n else k == n
                if (!trigger.oneOrMore) now.filterIndexed { i, unit -> nth(earlier.count { same(it, unit) } + now.take(i).count { same(it, unit) } + 1) }
                // mom: counted per batch key, so each battle dealt damage has its own first time ("to a player or battle", CR 603.2c, 310.6)
                else now.filter { unit ->
                    nth(earlier.count { !trigger.batchPerPlayer || batchKey(e, trigger, it) == batchKey(e, trigger, unit) } + 1)
                }
            } ?: now
            counted.filter {
                val size = it.objects.firstOrNull { o -> o.role == EventRole.Object }?.ids.orEmpty().size
                (trigger.atLeast == null || size >= trigger.atLeast!!) && (trigger.atMost == null || size <= trigger.atMost!!)
            }
        }
        // snc: lore counters put on several Sagas at once, each Saga's own chapters
        is Trigger.Chapter -> (if (change is Change.Simultaneous) change.parts else listOf(change)).flatMap { part -> chapters(e, trigger, part) }
        // State triggers have no event ([stateTriggers], CR 603.8)
        is Trigger.State -> emptyList()
    }

    private fun chapters(e: Evaluator, trigger: Trigger.Chapter, change: Change): List<TriggerEvent> = (change as? Change.Counters)?.let { c ->
            val holder = (c.holder as? TargetRef.Object)?.id ?: return@let null
            if (c.kind != CounterKind.Lore || holder != e.ctx.self) return@let null
            val from = c.before?.count ?: 0
            val to = c.after?.count ?: 0
            // CR 702.155a: read ahead: the turn it entered, only the chapter of exactly its number of lore counters
            // (cr 28: a change of its control isn't entering, so the turn's events say it, not since when its controller has it)
            val readAhead = e.characteristics(holder)?.hasKeyword(arcanum.api.Keyword.ReadAhead) == true && enteredThisTurn(e.board.state, holder)
            trigger.chapters.filter { it in (from + 1)..to && (!readAhead || it == to) }
                .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(holder))), amount = it) }
        }.orEmpty()

    /** Whether the permanent [id] entered the battlefield this turn, as a card or as a token. */
    private fun enteredThisTurn(state: GameState, id: ObjectId): Boolean = state.eventsOf(state.turn.number).any { change ->
        when (change) {
            is Change.ZoneChange -> change.moves.any { it.to == Zone.Battlefield && it.after.id == id }
            is Change.Created -> change.objects.any { it.obj.id == id }
            else -> false
        }
    }

    private fun batch(instances: List<TriggerEvent>): TriggerEvent {
        val roles = instances.flatMap { it.objects }.groupBy { it.role }.map { (role, list) -> RoleObjects(role, list.flatMap { it.ids }.distinct()) }
        // fin: a batch of events without amounts counts its events ("whenever one or more Birds you control attack, look at that many cards")
        return TriggerEvent(roles, instances.flatMap { it.players }.distinct(), instances.mapNotNull { it.amount }.takeIf { it.isNotEmpty() }?.sum()
            ?: instances.size, counterKinds = instances.flatMap { it.counterKinds }.distinct())
    }

    /** fra: [change] without the parts [Mechanic.EventDoesntTrigger] mutes ("Artifacts and creatures entering the battlefield
     * don't cause abilities to trigger"); null when nothing of it is left. */
    private fun withoutMuted(state: GameState, view: View, change: Change, viewBefore: Lazy<View>?): Change? {
        fun muting(v: View) = v.game.rules.filter { val m = it.mechanic; m is Mechanic.EventDoesntTrigger && m.sources == null }
        if (viewBefore == null || change !is Change.ZoneChange || change.moves.none { looksBack(it) }) return withoutMuted(state, view, change, muting(view))
        // eld chunk 05a: "Creatures entering or dying don't cause abilities to trigger": a move that looks back is judged with the effects
        // that existed just before it (CR 603.10a), the others with those of after it; the moved objects are judged as they last existed
        // either way (EventMatcher)
        val then = viewBefore.value
        val (back, ahead) = change.moves.partition { looksBack(it) }
        val keptBack = withoutMuted(state, view, change.copy(moves = back), muting(then)) as Change.ZoneChange?
        val keptAhead = if (ahead.isEmpty()) null else withoutMuted(state, view, change.copy(moves = ahead), muting(view)) as Change.ZoneChange?
        val kept = change.moves.filter { mv -> keptBack?.moves.orEmpty().contains(mv) || keptAhead?.moves.orEmpty().contains(mv) }
        return when {
            kept.size == change.moves.size -> change
            kept.isEmpty() -> null
            else -> change.copy(moves = kept)
        }
    }

    /** one chunk 08: [change] without the parts muted for [s]'s abilities alone ("Permanents entering don't cause abilities of permanents your
     * opponents control to trigger", CR 603.2), [s] as it is on [board]; null when nothing of it is left. */
    private fun withoutMutedFor(state: GameState, board: ViewBoard, view: View, change: Change, s: Source): Change? {
        val scoped = view.game.rules.filter { applied ->
            val sources = (applied.mechanic as? Mechanic.EventDoesntTrigger)?.sources ?: return@filter false
            Evaluator(board, Context(applied.controller, applied.source, applied.names)).matches(sources, s.id)
        }
        return withoutMuted(state, view, change, scoped)
    }

    private fun withoutMuted(state: GameState, view: View, change: Change, muting: List<arcanum.engine.view.AppliedMechanic>): Change? {
        if (muting.isEmpty()) return change
        fun muted(part: Change) = muting.any { applied ->
            val e = Evaluator(ViewBoard(state, view), Context(applied.controller, applied.source, applied.names))
            EventMatcher.instances(e, (applied.mechanic as Mechanic.EventDoesntTrigger).event, part).isNotEmpty()
        }
        // m15 chunk 10: a token enters as it is created (CR 603.6a, 701.7a); only its entering is muted, not "whenever you create a token"
        if (change is Change.Created) return change.copy(objects = change.objects.map { p ->
            if (muted(change.copy(objects = listOf(p)))) p.copy(entersSilently = true) else p
        })
        if (change !is Change.ZoneChange) return change
        val kept = change.moves.filter { mv -> !muted(Change.ZoneChange(listOf(mv))) }
        return when {
            kept.size == change.moves.size -> change
            kept.isEmpty() -> null
            else -> change.copy(moves = kept)
        }
    }

    /** Records the designations [Mechanic.GetsDesignation] gives players who don't have them yet (storied, CR 702.195a);
     * true when one was given. */
    private fun grantDesignations(recorder: Recorder, view: View): Boolean {
        val missing = recorder.state.players.filter { !it.lost }.flatMap { p ->
            view.players[p.id]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.GetsDesignation)?.designation }.distinct()
                .filter { it !in p.designations }.map { p.id to it }
        }
        missing.forEach { (player, designation) -> recorder.record(arcanum.engine.change.Changes.designation(player, designation, true)) }
        return missing.isNotEmpty()
    }

    /** afr chunk 10: "triggers an additional time" for [triggers] that no event caused (room abilities, which trigger as a venture
     * marker moves, CR 309.4c): the copies the rules without an event add (CR 603.2d). */
    fun additionalWithoutEvent(state: GameState, triggers: List<WaitingTrigger>): List<WaitingTrigger> {
        val view = Engine.view(state)
        return view.game.rules.flatMap { applied ->
            val m = applied.mechanic as? Mechanic.TriggersAdditionalTime ?: return@flatMap emptyList()
            if (m.event != null) return@flatMap emptyList()
            val e = Evaluator(ViewBoard(state, view), Context(applied.controller, applied.source, applied.names))
            triggers.filter { t -> t.delayedTrigger == null && t.source != null && e.matches(m.sources, t.source!!) }
        }
    }

    /**
     * "Triggers an additional time" (CR 603.2d). For a look-back event ([then] is the game just before it) the effects that existed then
     * apply too, with the triggering sources judged as they were then (CR 603.10a): a creature dying together with "if a creature dying
     * causes a triggered ability of a permanent you control to trigger" still has the abilities its death triggers, and those of
     * permanents dying with it, trigger an additional time. An effect found both before and after the event applies once.
     */
    private fun additional(state: GameState, view: View, change: Change, found: List<WaitingTrigger>, then: ViewBoard? = null): List<WaitingTrigger> {
        fun applying(board: ViewBoard): List<Pair<Any, List<WaitingTrigger>>> = board.view.game.rules.mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.TriggersAdditionalTime ?: return@mapNotNull null
            val e = Evaluator(board, Context(applied.controller, applied.source, applied.names))
            val causes = m.event?.let { event -> EventMatcher.instances(e, event, change).ifEmpty { return@mapNotNull null } }
            listOf(applied.source, applied.origin, applied.effect, m) to
                // cr 62: and only those that event caused, not what else happened with it
                found.filter { t -> t.delayedTrigger == null && t.source != null && e.matches(m.sources, t.source!!) && (causes == null || causedByAny(t, causes)) }
        }
        val now = applying(ViewBoard(state, view))
        if (then == null) return now.flatMap { it.second }
        val before = applying(then)
        return (before.map { it.first } + now.map { it.first }).distinct().flatMap { key ->
            val seen = before.filter { it.first == key }.flatMap { it.second }
            seen + now.filter { it.first == key }.flatMap { it.second }.filter { t -> seen.none { it === t } }
        }
    }

    // ---- Putting triggered abilities on the Stack (CR 603.3)

    /** Puts the triggered abilities waiting since the last check on the Stack (CR 603.3b); [Progress.Done] when there
     * were none. */
    fun place(recorder: Recorder): Progress = place(recorder, emptyList())

    fun resume(recorder: Recorder, continuation: Continuation.PlacingTriggers, answer: Answer?): Progress =
        place(recorder, continuation.answers + listOfNotNull(answer))

    private fun place(recorder: Recorder, answers: List<Answer>): Progress {
        Engine.view(recorder.state).let { stateTriggers(recorder, it, sources(recorder.state, it)) }
        val waiting = recorder.state.triggered.toList()
        if (waiting.isEmpty()) return Progress.Done
        val mark = recorder.changes.size
        val act = Act(recorder, Asker(answers, arcanum.engine.casting.askerPrefix(recorder.state, "triggers")))
        val placing = Placing()
        return try {
            // CR 610.3: an "until" return not done yet (its event happened outside the event pipeline) happens first;
            // state-based actions are checked again before triggers go on the Stack (Perform.checks goes round)
            if (waiting.any { it.oneShot }) {
                runOneShots(act)
                return Progress.Done
            }
            // cr 20, CR 725.1c, f: while the turn is being ended no triggered ability is put on the Stack: those that trigger wait for the cleanup step
            if (recorder.state.turn.endingTurn) return Progress.Done
            // cr 46: a state trigger waits until it is on the Stack, so that it doesn't trigger again as another is put there (CR 603.8)
            recorder.record(Change.TriggersWaiting(waiting, waiting.filter(::isStateTrigger)))
            // cr 46, CR 603.2: each has triggered: it counts for "only once each turn" for an event of putting another on the Stack
            waiting.filter(::limited).forEach { t -> t.source?.let { recordTriggerCount(act, it, t.origin) } }
            // CR 603.3b: APNAP order: the active player's go on the Stack first, so they resolve last
            fun put(triggers: List<WaitingTrigger>) = act.state.apnap().forEach { player ->
                order(act, player, triggers.filter { it.controller == player }).forEach { push(act, it, placing) }
            }
            // cr 06: a second part follows the first: the abilities that trigger on another ability triggering
            val (second, first) = waiting.partition { onAbilityTriggering(it) }
            put(first)
            put(second)
            Progress.Done
        } catch (n: NeedDecision) {
            recorder.rollback(mark)
            Progress.Waiting(Pending(n.decision, Continuation.PlacingTriggers(waiting, current = placing.current, answers = answers)))
        }
    }

    /**
     * CR 610.3: the second one-shot effects of "until" effects whose event happened (the exiled cards return), done at
     * once without the Stack; those created by one event happen together (CR 610.3d).
     */
    fun runOneShots(act: Act) {
        val waiting = act.state.triggered.toList()
        val due = waiting.filter { it.oneShot }
        if (due.isEmpty()) return
        act.record(Change.TriggersWaiting(waiting, waiting.filterNot { it.oneShot }))
        val batch = mutableListOf<arcanum.engine.resolution.Batched>()
        // the first step returns the cards; the rest ("When an exiled card enters under your control this way", snc) follow the returns
        val steps = due.map { t -> (t.ability as? Ability.Triggered)?.instructions?.steps.orEmpty() }
        val scopes = due.mapIndexed { i, t ->
            val cause = arcanum.engine.action.Cause(t.controller, t.source, key = "until@${act.state.nextTimestamp()}", says = t.ability)
            arcanum.engine.resolution.Scope(act, cause, t.names, t.event, batch = batch).also { scope ->
                arcanum.engine.resolution.Steps.run(scope, steps[i].take(1))
                scope.batch = null
            }
        }
        arcanum.engine.resolution.Steps.flush(act, scopes.first().cause, batch)
        scopes.forEachIndexed { i, scope -> steps[i].drop(1).takeIf { it.isNotEmpty() }?.let { arcanum.engine.resolution.Steps.run(scope, it) } }
    }

    /** Whether [t]'s trigger condition is another ability triggering (CR 603.3b). */
    private fun onAbilityTriggering(t: WaitingTrigger): Boolean =
        ((t.ability as? Ability.Triggered)?.trigger as? Trigger.On)?.events.orEmpty().any { it is arcanum.api.EventPattern.AbilityTriggers }

    /** CR 603.3b: a player with two or more triggers puts them on the Stack in the order they choose (P5: only when the
     * order can matter). */
    private fun order(act: Act, player: PlayerId, mine: List<WaitingTrigger>): List<WaitingTrigger> {
        if (mine.size < 2 || mine.drop(1).all { Interchangeable.are(act, mine.first(), it) }) return mine
        // API review 3: each with its printed text and origin, so two triggers of one source can be told apart; cr 06: and with its
        // event when the same ability triggered on several
        val options = mine.mapIndexed { i, t ->
            TriggerOption(i, t.source, arcanum.engine.decision.Texts.of(t.ability, t.origin, t.sourceSeen?.characteristics), t.origin,
                t.event.takeIf { mine.count { o -> o.ability == t.ability && o.source == t.source } > 1 })
        }
        val order = (act.ask { Decision.OrderTriggers(it, player, null, options) } as Answer.Order).order
        require(order.sorted() == mine.indices.toList()) { "Order every trigger once: $order" }
        return order.map { mine[it] }
    }

    /** CR 603.3d: modes and targets are chosen as it is put on the Stack; without a legal target it is removed. */
    /** The trigger being put on the Stack while its modes, targets or division are chosen, with its choices so far
     * ([Continuation.PlacingTriggers.current]); null while none is (the order of triggers is chosen). */
    private class Placing { var current: Continuation.Announcing? = null }

    private fun push(act: Act, t: WaitingTrigger, placing: Placing) {
        val ability = t.ability as? Ability.Triggered ?: return
        val stackId = t.stackId ?: ObjectId.StackItem("trigger:${act.state.nextTimestamp()}")
        fun announcing(stage: arcanum.engine.decision.AnnounceStage, modes: List<Int>, targets: Map<String, List<TargetRef>>) =
            Continuation.Announcing(t.controller, arcanum.engine.decision.Announced.Trigger(t), stage,
                arcanum.engine.decision.Choices(modes = modes, targets = targets))
        placing.current = announcing(arcanum.engine.decision.AnnounceStage.Modes, emptyList(), emptyMap())
        var chosen: Pair<List<Int>, Map<String, List<TargetRef>>>? = null
        var modesChooser: PlayerId? = null
        val targetPlayers = LinkedHashMap<String, List<PlayerId>>()
        val choices = try {
            Casts.announceOrNull(act, t.controller, t.source, ability.instructions, t.names, stackId, required = true, event = t.event,
                watch = { modes, targets -> chosen = modes to targets }, pendingKind = arcanum.api.AbilityKind.Triggered,
                modesChosenBy = { modesChooser = it }, targetsChosenFor = { slot, players -> targetPlayers[slot] = players })
        } catch (n: NeedDecision) {
            // CR 603.3d: a decision of its modes or targets: what was chosen before it, for the one choosing
            chosen?.let { (modes, targets) -> placing.current = announcing(arcanum.engine.decision.AnnounceStage.Targets, modes, targets.toMap()) }
            throw n
        }
        // CR 603.2, 603.3d: an ability removed for want of a legal choice did trigger: it is counted too
        if (!limited(t)) t.source?.let { recordTriggerCount(act, it, t.origin) }
        if (choices == null) { placing.current = null; return stateTriggerPlaced(act, t) }
        placing.current = announcing(arcanum.engine.decision.AnnounceStage.Divide, choices.first, choices.second)
        val item = StackItem(
            id = stackId, kind = StackItemKind.Triggered, controller = t.controller, source = t.source, ability = ability,
            origin = t.origin, targets = choices.second, targetPlayers = targetPlayers, modes = choices.first, modesChooser = modesChooser.takeIf { choices.first.isNotEmpty() }, names = t.names,
            divided = divide(act, t, ability, choices.first, choices.second),
            snapshots = (listOfNotNull(t.sourceSeen) + t.snapshots).distinctBy { it.id }, event = t.event, delayedTrigger = t.delayedTrigger,
            delayedSince = t.delayedSince,
            timestamp = act.state.nextTimestamp(), keyword = t.keyword,
        )
        placing.current = null
        stateTriggerPlaced(act, t)
        act.record(Change.StackItemAdded(item, act.state.stack.size, listOf(Meaning.Triggered)))
    }

    /** Whether [t] triggers only so many times each turn or once, so that its count matters at once ([place]). */
    private fun limited(t: WaitingTrigger): Boolean = (t.ability as? Ability.Triggered)?.let { it.perTurn != null || it.once } == true

    private fun isStateTrigger(t: WaitingTrigger): Boolean = (t.ability as? Ability.Triggered)?.trigger is Trigger.State

    /** cr 46: takes the state trigger [t] off the waiting list as it is put on the Stack, or removed for want of a legal choice ([place]). */
    private fun stateTriggerPlaced(act: Act, t: WaitingTrigger) {
        if (!isStateTrigger(t)) return
        val waiting = act.state.triggered.toList()
        val i = waiting.indexOf(t)
        if (i >= 0) act.record(Change.TriggersWaiting(waiting, waiting.filterIndexed { at, _ -> at != i }))
    }

    /** tla: whether [t]'s source attacking made it trigger (CR 603.2): "attacking causes a triggered ability of that creature to trigger". */
    private fun causedByAttack(t: WaitingTrigger): Boolean =
        t.source != null && ((t.ability as? Ability.Triggered)?.trigger as? Trigger.On)?.events.orEmpty().any { it is arcanum.api.EventPattern.Attack } &&
            t.event.objects.any { it.role == EventRole.Object && t.source in it.ids }

    /** cr 46: records that [t] triggered, as it does (CR 603.2), for the abilities that trigger on that: "attacking" and, stx chunk 08, "a
     * permanent entering causes a triggered ability to trigger". Its Stack object is only put there later (CR 603.3b), or removed for want of a
     * legal choice (CR 603.3d; then its id is on no zone and an effect on "that ability" finds nothing). */
    private fun triggered(recorder: Recorder, t: WaitingTrigger) {
        val source = t.source ?: return
        recorder.record(Change.Happened(arcanum.engine.change.GameEvent.AbilityTriggered(source, t.stackId ?: return, attack = causedByAttack(t), entering = t.enteringCaused)))
    }

    /** dsk backfill: an amount divided among a triggered ability's targets is divided as it is put on the Stack (CR 603.3d,
     * 601.2d): a single target gets all of it; among two or more, its controller divides it, at least one each. */
    private fun divide(
        act: Act, t: WaitingTrigger, ability: Ability.Triggered, modes: List<Int>, targets: Map<String, List<TargetRef>>,
    ): List<arcanum.engine.state.DividedShare> {
        // CR 700.2d: each slot under its key ("name@position" when an earlier chosen mode used the name), as the targets are kept
        val slots = arcanum.engine.casting.Targets.slots(ability.instructions, modes)
        if (slots.none { it.slot.divided != null }) return emptyList()
        val e = act.evaluator(arcanum.engine.query.Context(t.controller, t.source, t.names, event = t.event))
        return slots.flatMap { slotOf ->
            val slot = slotOf.slot
            val amount = slot.divided?.let { e.value(it) } ?: return@flatMap emptyList()
            val chosen = targets[slotOf.key].orEmpty()
            when (chosen.size) {
                0 -> emptyList()
                1 -> listOf(arcanum.engine.state.DividedShare(slotOf.key, chosen.single(), amount))
                else -> {
                    val shares = (act.ask { Decision.Divide(it, t.controller, t.source, amount, chosen, 1) } as Answer.Division).shares
                    require(shares.sumOf { it.amount } == amount && shares.all { it.amount >= 1 && it.target in chosen }) {
                        "Divide $amount among the targets, at least 1 each"
                    }
                    shares.map { arcanum.engine.state.DividedShare(slotOf.key, it.target, it.amount) }
                }
            }
        }
    }

    private fun recordTriggerCount(act: Act, source: ObjectId, origin: AbilityOrigin?) {
        val key = origin?.key ?: return
        val o = act.state.obj(source) ?: return
        val turn = act.state.turn.number
        val count = (o.uses.triggers.firstOrNull { it.key == key && it.turn == turn }?.count ?: 0) + 1
        val triggers = o.uses.triggers.filterNot { it.key == key && it.turn == turn } + TurnCount(key, turn, count)
        act.record(arcanum.engine.change.Changes.uses(act.state, source, o.uses.copy(triggers = triggers)))
    }

    // cr 45
    /** What only the state after a whole event of several changes ([Recorder.atOnce]) gives or triggers. */
    fun afterAll(recorder: Recorder) {
        var now = Engine.view(recorder.state)
        if (grantDesignations(recorder, now)) now = Engine.view(recorder.state)
        stateTriggers(recorder, now, sources(recorder.state, now))
    }

    /** CR 603.8: a state trigger triggers as soon as its condition is true, also for a moment while something resolves (after each event,
     * [detect]), and again only after it has left the Stack. [sources]: those of [view]. */
    private fun stateTriggers(recorder: Recorder, view: View, sources: List<Source>) {
        // cr 45: not halfway through an event of several changes
        if (recorder.parts > 0) return
        val state = recorder.state
        val found = sources.filter { it.ability.trigger is Trigger.State }.filter { s ->
            val pending = state.triggered.any { it.source == s.id && it.origin == s.origin } ||
                state.stackItems.values.any { it.source == s.id && it.origin == s.origin }
            !pending && Evaluator(ViewBoard(state, view), Context(s.controller, s.id, grantedNames(state, s.id, s.origin))).holds((s.ability.trigger as Trigger.State).condition)
        }.map { s -> WaitingTrigger(s.controller, s.ability, s.origin, s.id, null, TriggerEvent(), names = grantedNames(state, s.id, s.origin), keyword = s.keyword) }
        if (found.isEmpty()) return
        // afr sweep: no event causes a state trigger either, so "triggers an additional time" is checked as for room abilities (CR 603.2d)
        addWaiting(recorder, found + additionalWithoutEvent(state, found))
    }
}
