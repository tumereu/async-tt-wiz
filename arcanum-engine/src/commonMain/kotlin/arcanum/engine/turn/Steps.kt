package arcanum.engine.turn

import arcanum.engine.state.withStatus
import arcanum.engine.state.deathtouchDamage
import arcanum.engine.state.goadedBy
import arcanum.engine.state.heldPhasedOut
import arcanum.engine.state.heldPhasedOutWhile
import arcanum.engine.state.phasedOutIndirectly
import arcanum.engine.state.phasedOutUnder
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Perform
import arcanum.engine.Progress
import arcanum.engine.casting.Snapshot
import arcanum.engine.casting.decisionId
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.combat.Combat
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.TurnAction
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState

/**
 * Steps and turns (CR 500–514): ending a step (mana empties, CR 500.4, 106.4; "until end of combat" ends, CR 511.2–3),
 * beginning the next (effects lasting until it end, CR 500.4) with its turn-based actions (CR 703): untap (CR 502),
 * draw (CR 504, not on the starting player's first turn when [GameState.skipFirstDraw], CR 103.8a), the combat steps
 * ([Combat]) and cleanup (CR 514). Steps without priority (untap, cleanup) go straight on to the next. A new turn goes to
 * the next player still in the game, or to whoever takes an extra turn (CR 500.7, 101.4).
 */
internal object Steps {
    val ORDER: List<TurnStep> = listOf(
        TurnStep.Untap, TurnStep.Upkeep, TurnStep.Draw, TurnStep.PrecombatMain, TurnStep.BeginningOfCombat,
        TurnStep.DeclareAttackers, TurnStep.DeclareBlockers, TurnStep.CombatDamage, TurnStep.EndOfCombat,
        TurnStep.PostcombatMain, TurnStep.End, TurnStep.Cleanup,
    )

    /** The steps of the beginning phase (CR 501.1). */
    private val BEGINNING: Set<TurnStep> = setOf(TurnStep.Untap, TurnStep.Upkeep, TurnStep.Draw)

    /** The steps of the combat phase (CR 506.1). */
    private val COMBAT: Set<TurnStep> = setOf(TurnStep.BeginningOfCombat, TurnStep.DeclareAttackers, TurnStep.DeclareBlockers,
        TurnStep.CombatDamage, TurnStep.EndOfCombat)

    /** What a step's turn-based actions lead to. */
    private sealed interface Next {
        data object Priority : Next
        data object GoOn : Next
        data class Wait(val progress: Progress.Waiting) : Next
    }

    /** All players passed with an empty Stack: the step ends and the game goes on to the next step in which players
     * get priority, or to a decision a turn-based action needs (CR 500.2). [afterPriority]: players had priority in this
     * step, so a cleanup step is followed by another one (CR 514.3a). */
    fun endStep(recorder: Recorder, afterPriority: Boolean = true): Progress {
        var again = afterPriority && recorder.state.turn.step == TurnStep.Cleanup
        while (true) {
            leave(recorder)
            val next = if (again) TurnStep.Cleanup else following(recorder)
            again = false
            if (next == null) beginTurn(recorder) else begin(recorder, next)
            when (val n = turnBasedActions(recorder)) {
                Next.Priority -> return Progress.Done
                is Next.Wait -> return n.progress
                Next.GoOn -> Unit
            }
        }
    }

    // reaudit cr 01
    /** The step to begin after the one that just ended (null: the next turn): an additional step (CR 500.9) or phase (CR 500.8), else
     * the turn's own order. A step the active player skips is passed over as though it didn't exist (CR 500.11, 614.10), an additional
     * one too; an additional phase that is only a skipped step passes with it (CR 500.10). */
    private fun following(recorder: Recorder): TurnStep? {
        var guard = 64
        while (guard-- > 0) {
            val step = afterStep(recorder)
            if (step != null) {
                if (step !in skippedSteps(recorder.state, recorder.state.turn.active)) return step
                skip(recorder, recorder.state.turn.active, step)
                continue
            }
            val phase = afterPhase(recorder) ?: return passTo(recorder)
            if (phase !in skippedSteps(recorder.state, recorder.state.turn.active)) return phase
            skip(recorder, recorder.state.turn.active, phase)
            // An additional beginning phase whose untap step is skipped goes on with its next step that isn't
            if (!recorder.state.turn.lonePhase) passTo(recorder, from = phase)?.takeIf { it in BEGINNING }?.let { return it }
        }
        return passTo(recorder)
    }

    /** The steps [player] skips ("Skip your untap step.", CR 500.11, 614.10; rna chunk 07b: "That player skips their next untap step."). */
    private fun skippedSteps(s: GameState, player: PlayerId): Set<TurnStep> =
        Snapshot(s).view.players[player]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.SkipStep)?.step }.toSet()

    /** rna chunk 07b: [nextStep] as the game moves on to it: each step passed over is skipped ([skip]). */
    private fun passTo(recorder: Recorder, from: TurnStep = recorder.state.turn.step, player: PlayerId = recorder.state.turn.active): TurnStep? {
        val passed = mutableListOf<TurnStep>()
        return nextStep(recorder.state, from, player, passed).also { passed.forEach { step -> skip(recorder, player, step) } }
    }

    /** rna chunk 07b: [player] skips [step] now: one effect that skips only their next such step ("That player skips their next untap step", an
     * effect with uses) is used up by it, the oldest first, also while a skip of every such step ("Skip your untap step.") applies: each effect
     * that skips a next occurrence waits for an occurrence it skips, so two of them skip two (CR 614.10a; using one up is never worse for that
     * player, CR 616.1). */
    private fun skip(recorder: Recorder, player: PlayerId, step: TurnStep) {
        val used = Snapshot(recorder.state).view.players[player]?.mechanics.orEmpty()
            .filter { (it.mechanic as? Mechanic.SkipStep)?.step == step }
            .mapNotNull { m -> m.effect?.let { recorder.state.effects[it] } }
            .filter { it.usesLeft != null }.minByOrNull { it.timestamp } ?: return
        val left = used.usesLeft ?: return
        recorder.record(if (left <= 1) Change.EffectRemoved(used, listOf(Meaning.ShieldUsed)) else Change.EffectUpdated(used, used.copy(usesLeft = left - 1)))
    }

    // fin
    /** CR 500.9: an additional step added right after the step that just ended ("an additional end step after this step"). */
    private fun afterStep(recorder: Recorder): TurnStep? {
        val s = recorder.state
        val extra = s.turn.extraSteps.firstOrNull() ?: return null
        recorder.record(Changes.step(s, s.turn.copy(extraSteps = s.turn.extraSteps.drop(1))))
        return extra
    }

    /**
     * CR 725.1d: an effect ended the turn: the current step and phase end, everything is removed from combat, and the game skips straight to
     * the cleanup step (its "at the beginning of the end step" abilities don't trigger, 725.1e). Additional steps and phases still to come are
     * dropped with the rest of the turn.
     */
    fun endTheTurn(recorder: Recorder): Progress {
        val s = recorder.state
        recorder.record(Changes.step(s, s.turn.copy(endingTurn = false, extraSteps = emptyList(), extraPhases = emptyList(), extraPhaseKeys = emptyList(), phaseKey = null,
            resumeAt = null, lonePhase = false)))
        recorder.state.combat?.let { recorder.record(Change.Combat(it, null, listOf(Meaning.CombatEnded))) }
        // reaudit cr 09, CR 725.1d, 511.2: ended during combat, the combat phase ends with its step
        leave(recorder, combatEnds = s.turn.step in COMBAT)
        begin(recorder, TurnStep.Cleanup)
        return when (val n = turnBasedActions(recorder)) {
            Next.Priority -> Progress.Done
            is Next.Wait -> n.progress
            Next.GoOn -> endStep(recorder, afterPriority = false)
        }
    }

    // gtc
    /**
     * CR 500.8: as a phase ends (the end of combat step, a main phase, the beginning phase's last step), an additional phase begins: the
     * first still to come; once they are all over, the turn's own order goes on where it was left. Null: no additional phase now.
     */
    private fun afterPhase(recorder: Recorder): TurnStep? {
        val s = recorder.state
        val step = s.turn.step
        // mh3: the beginning phase ends after its draw step, or after its last step when the next is skipped (CR 501.1); otj: CR 500.10,
        // 500.11: an additional upkeep or draw step made after a phase is the only step of its phase
        val beginningEnds = step in BEGINNING && nextStep(s) !in BEGINNING
        if (step != TurnStep.EndOfCombat && step != TurnStep.PrecombatMain && step != TurnStep.PostcombatMain && !beginningEnds && !s.turn.lonePhase) return null
        val extra = s.turn.extraPhases.firstOrNull()
        if (extra != null) {
            // rna chunk 07b: the steps the turn's order passes over until it resumes are skipped now
            val resume = s.turn.resumeAt ?: passTo(recorder)
            val lone = extra == TurnStep.Upkeep || extra == TurnStep.Draw
            // znr: the phase beginning takes its name, if it has one (a delayed trigger "at the beginning of that combat" waits for it)
            recorder.record(Changes.step(s, s.turn.copy(extraPhases = s.turn.extraPhases.drop(1), extraPhaseKeys = s.turn.extraPhaseKeys.drop(1),
                phaseKey = s.turn.extraPhaseKeys.firstOrNull(), resumeAt = resume, lonePhase = lone)))
            return extra
        }
        val resume = s.turn.resumeAt ?: return null
        recorder.record(Changes.step(s, s.turn.copy(resumeAt = null, lonePhase = false, phaseKey = null)))
        return resume
    }

    /** The step after [from] in the turn of [player] (null: the next turn), skipping the declare blockers and combat damage steps
     * when no creature was declared as an attacker or put onto the battlefield attacking (CR 508.8; reaudit cr 01: also when they have
     * since left combat, they happen), adding a second combat damage step after a first-strike one (CR 510.4), and skipping steps
     * [player] skips; cr 29: also the draw step of the starting player's first turn in a two-player game (CR 103.8a: that turn, number [turn],
     * has none, CR 500.11; an effect skipping their next one waits for another, so it isn't among the [passed]), but not an additional one. */
    private fun nextStep(s: GameState, from: TurnStep = s.turn.step, player: PlayerId = s.turn.active, passed: MutableList<TurnStep>? = null, turn: Int = s.turn.number): TurnStep? {
        var step: TurnStep? = from
        val skipped = skippedSteps(s, player)
        while (true) {
            step = when (step) {
                TurnStep.Cleanup -> return null
                TurnStep.DeclareAttackers ->
                    if (s.combat?.attackers.isNullOrEmpty() && s.combat?.hadAttackers != true) TurnStep.EndOfCombat else TurnStep.DeclareBlockers
                TurnStep.CombatDamage -> if (s.combat?.firstStrikeStep == true && step == from) TurnStep.CombatDamage else TurnStep.EndOfCombat
                else -> ORDER[ORDER.indexOf(step) + 1]
            }
            if (step == TurnStep.Draw && s.hasNoDrawStep(turn)) continue
            if (step !in skipped || step == TurnStep.Cleanup) return step
            if (passed != null && step != null) passed += step
        }
    }

    /** The current step ends: mana empties (CR 500.4, 106.4), effects through this step end, combat ends after the
     * end of combat step (CR 511.3); [combatEnds]: the combat phase ends with it, the end of combat step's or a step the turn ended in
     * (CR 725.1d), and "until end of combat" effects and mana kept until then end (CR 511.2, 500.5a). */
    private fun leave(recorder: Recorder, combatEnds: Boolean = recorder.state.turn.step == TurnStep.EndOfCombat) {
        val s = recorder.state
        val step = s.turn.step
        val view = Snapshot(s).view
        s.players.forEach { p ->
            // tla: mana kept "until end of combat" is lost as the end of combat step ends (CR 702.189a); players that keep unspent mana of
            // some colours keep it (CR 106.4); unspent mana that becomes a colour instead of being lost stays, that colour (614.1a)
            val mechanics = view.players[p.id]?.mechanics.orEmpty().map { it.mechanic }
            val keptColors = mechanics.filterIsInstance<arcanum.api.Mechanic.KeepsUnspentMana>().flatMap { it.colors }.toSet()
            val becomes = mechanics.filterIsInstance<arcanum.api.Mechanic.UnspentManaBecomes>().lastOrNull()?.color
            fun keeps(u: arcanum.engine.state.ManaUnit) = (u.keptUntil != null && !(step == TurnStep.Cleanup && u.keptUntil == Duration.EndOfTurn) &&
                !(combatEnds && u.keptUntil == Duration.EndOfCombat)) || (u.color != null && u.color in keptColors)
            val kept = p.manaPool.mapNotNull { u -> if (keeps(u)) u else becomes?.let {
                u.copy(color = it, keptUntil = null, words = if (u.keptUntil == null) u.words else u.words.filterNot { w -> "lose this mana" in w })
            } }
            if (kept != p.manaPool) recorder.record(Changes.manaPool(s, p.id, kept, listOf(Meaning.ManaEmptied)))
        }
        // the step's player read with the effect's own names (exert: "its controller's next untap step", CR 701.43a)
        // snc fixes: an effect made during this very step lasts through the next such step, not this one ("attacks during its controller's
        // next combat phase if able", made during that player's declare attackers step, CR 508.1d, 611.2a)
        val events = s.eventsOf(s.turn.number)
        val began = events.indexOfLast { it is Change.Step && it.after.step == step && it.before.step != step }
        val madeThisStep = events.drop(began + 1).filterIsInstance<Change.EffectAdded>().map { it.effect.id }.toSet()
        // afr chunk 10: "this creature" in the step's player is the effect's source ("tap it and up to one target creature … They don't untap
        // during their controllers' next untap steps", CR 502.3)
        endEffectsNamed(recorder, except = madeThisStep) { d, you, names, source ->
            d is Duration.ThroughNextStep && d.step == step && whose(recorder.state, d.whose, you, names, source)
        }
        if (combatEnds) {
            // CR 511.2: "until end of combat" effects end; CR 511.3: everything is removed from combat
            endEffects(recorder) { d, _ -> d == Duration.EndOfCombat }
            // cr 47, CR 725.1d, 500.5: a combat phase that ended before its declare attackers step was that player's next combat phase all the same
            // ("attacks during its controller's next combat phase if able"), but for what was made during it
            if (step == TurnStep.BeginningOfCombat) endEffectsNamed(recorder, except = madeThisStep) { d, you, names, source ->
                d is Duration.ThroughNextStep && d.step == TurnStep.DeclareAttackers && whose(recorder.state, d.whose, you, names, source)
            }
            if (recorder.state.combat != null) recorder.record(Change.Combat(recorder.state.combat, null, listOf(Meaning.CombatEnded)))
            // cr 20, CR 724.2: a control of the player during their next combat phase was for this one, not an additional one later (CR 500.8)
            val turn = recorder.state.turn
            val controls = turn.controls
            if (controls.any { it.combatOnly }) recorder.record(Changes.step(recorder.state, turn.withControls(controls.filterNot { it.combatOnly })))
        }
    }

    /** Whether the active player is one of [players] for the effect's controller. */
    private fun whose(s: GameState, players: Players, you: PlayerId, names: arcanum.engine.state.Bindings, source: arcanum.engine.state.ObjectId?): Boolean =
        s.turn.active in Snapshot(s).evaluator(you, self = source, names = names).players(players)

    private fun begin(recorder: Recorder, step: TurnStep) {
        val s = recorder.state
        // reaudit cr 17, CR 702.30a: control that changed during the untap step changed before the upkeep began
        if (step == TurnStep.Upkeep) arcanum.engine.sba.ControlChanges.notice(recorder)
        // cr 20, CR 724.2: as a combat phase begins, the controls of the active player for their next one made during this turn apply
        val combatBegins = step in COMBAT && (s.turn.step !in COMBAT || s.turn.step == TurnStep.EndOfCombat)
        val (forCombat, waiting) = s.turn.controlNext.partition { combatBegins && it.combatOnly && it.player == s.turn.active }
        val turn = if (forCombat.isEmpty()) s.turn else s.turn.withControls(s.turn.controls + forCombat).copy(controlNext = waiting)
        recorder.record(Changes.step(s, turn.begun(step), listOf(Meaning.StepBegan)))
        // CR 500.4: effects that last until this step end as it begins
        endEffects(recorder) { d, you -> d is Duration.UntilStep && d.step == step && untilStepMatches(recorder.state, d, you) }
    }

    private fun untilStepMatches(s: GameState, d: Duration.UntilStep, you: PlayerId): Boolean =
        Snapshot(s).evaluator(you).matches(d.whose, s.turn.active)

    /** A new turn: the first extra turn, or the next player in turn order (CR 500.1, 500.7), from its untap step unless its player
     * skips that (CR 500.11). */
    private fun beginTurn(recorder: Recorder) {
        val s = recorder.state
        // reaudit cr 01: CR 500.7: extra turns come directly after the turn they were added after; once they are over, the turn order
        // goes on from the last turn that wasn't an extra turn
        val orderFrom = s.turn.orderFrom ?: s.turn.active
        // sos: skipped turns are passed over (CR 614.10); each skip is used up by the turn it replaces, reaudit cr 01: an extra turn
        // included, the first that player would take (614.10a)
        var skipped = s.turn.skippedTurns
        var extraAt = 0
        // ktk: players who skip every extra turn ("If a player would begin an extra turn, that player skips that turn instead."); a skip of
        // only their next turn waiting too is used up by the same turn, as with steps ([skip], CR 614.10a)
        val skipExtra = if (s.turn.extraTurns.isEmpty()) emptySet() else Snapshot(s).view.players.values
            .filter { p -> p.mechanics.any { it.mechanic == Mechanic.SkipExtraTurns } }.map { it.id }.toSet()
        val leftExtra = mutableListOf<PlayerId>()
        while (extraAt < s.turn.extraTurns.size) {
            val p = s.turn.extraTurns[extraAt]
            if (!s.player(p).lost && p !in skipped && p !in skipExtra) break
            // cr 44, CR 800.4m, 500.7: the extra turn of a player who left would have begun now, unless a skip waited for it (CR 614.10a)
            if (s.player(p).lost && p !in skipped) leftExtra += p
            skipped = skipped - p
            extraAt++
        }
        val extra = s.turn.extraTurns.getOrNull(extraAt)
        var next = extra ?: Priority.nextPlayer(s, orderFrom)
        var guard = s.players.size * (skipped.size + 1)
        while (next in skipped && extra == null && guard-- > 0) {
            skipped = skipped - next
            next = Priority.nextPlayer(s, next)
        }
        val number = s.turn.number + 1
        // CR 724.1, 724.1a, b: control of the player whose turn actually begins applies to it, the last created winning; the
        // control of the turn before ends as this one begins
        // cr 20, CR 724.2: one for the last turn's combat phase that had none goes on waiting
        val (taken, waiting) = (s.turn.controls.filter { it.combatOnly } + s.turn.controlNext).partition { it.player == next }
        // reaudit cr 01: a player who skips their untap step begins the turn with the first step they don't skip (CR 500.11, 614.10;
        // 702.26m: no phasing)
        // rna chunk 07b: the steps passed over are skipped, using up skips of only that player's next such step once the turn has begun (CR 614.10a)
        val passed = mutableListOf<TurnStep>()
        val first = if (TurnStep.Untap !in skippedSteps(s, next)) TurnStep.Untap
            else nextStep(s, from = TurnStep.Untap, player = next, passed = passed.also { it += TurnStep.Untap }, turn = number) ?: TurnStep.Untap
        val turn = TurnState(
            number = number, active = next, step = first,
            turnStarted = s.turn.turnStarted + (next to number),
            previousTurnStarted = s.turn.turnStarted[next]?.let { s.turn.previousTurnStarted + (next to it) } ?: s.turn.previousTurnStarted,
            // inr: "After that turn, that player takes an extra turn": one for each such control of this turn, directly after it (CR 500.7)
            extraTurns = taken.filter { it.thenExtraTurn }.map { next } + s.turn.extraTurns.drop(extraAt + 1),
            // dmr: the names of the extra turns still to come, and of this one
            extraTurnKeys = if (s.turn.extraTurnKeys.isEmpty()) emptyList() else taken.filter { it.thenExtraTurn }.map { null } +
                s.turn.extraTurns.indices.map { s.turn.extraTurnKeys.getOrNull(it) }.drop(extraAt + 1),
            extraTurnKey = if (extra != null) s.turn.extraTurnKeys.getOrNull(extraAt) else null,
            skippedTurns = skipped,
            controlNext = waiting, controlled = taken.lastOrNull(), controlledBefore = taken.dropLast(1),
            orderFrom = if (extra != null) orderFrom else null,
            upkeeps = s.turn.upkeeps,
        ).begun(first)
        // CR 800.4m: players who left and whose turn would have begun now (passed over in turn order, or an extra turn of theirs)
        val passedOver = (leftExtra + if (extra == null) leftPlayersBetween(s, orderFrom, next) else emptyList()).distinct()
        recorder.record(Changes.step(s, turn, listOf(Meaning.TurnBegan, Meaning.StepBegan)))
        passed.forEach { skip(recorder, next, it) }
        // trk: "haven't begun an extra turn this game" (CR 500.7): the extra turn counts as begun with its untap step
        if (extra != null) {
            val before = s.ledgers[next]?.get(arcanum.engine.query.Evaluator.EXTRA_TURN_BEGUN) ?: 0
            recorder.record(Change.Ledger(next, arcanum.engine.query.Evaluator.EXTRA_TURN_BEGUN, before, before + 1))
        }
        // Their effects lasting until their next turn, or until a point in it, end as that turn would have begun
        // reaudit cr 17, CR 702.26n: what phased out under one of them phases in during the next untap step, this turn's or a later one
        if (passedOver.isNotEmpty()) recorder.state.battlefield.toList().forEach { id ->
            val under = recorder.state.obj(id)?.phasedOutUnder?.takeIf { it.player in passedOver && !it.turnPassed } ?: return@forEach
            Changes.status(recorder.state, id, under.key, under.copy(turnPassed = true))?.let(recorder::record)
        }
        passedOver.forEach { left -> endEffects(recorder, onlyController = left) { d, _ -> keyedToYourNextTurn(d) } }
        // cr 32: and those through a step of a player their own names say (exert's, CR 701.43a), whoever controls the effect
        passedOver.forEach { left -> endEffectsNamed(recorder) { d, _, names, _ -> d is Duration.ThroughNextStep &&
            ((d.whose as? Players.Bound)?.let { names.values[it.name] } as? arcanum.engine.state.NamedValue.Players)?.ids == listOf(left) } }
        // "Until your next turn" ends as that player's next turn begins (CR 611.2b); so does their goading (CR 701.15a)
        endEffects(recorder, onlyController = next) { d, _ -> d == Duration.UntilYourNextTurn }
        (passedOver + next).forEach { goader ->
            recorder.state.objects.values.filter { goader in it.goadedBy }.forEach { o ->
                recorder.record(Change.ObjectUpdated(o, (o.goadedBy - goader).let { by -> o.withStatus(arcanum.engine.state.ObjectStatus.Goaded(by).key, arcanum.engine.state.ObjectStatus.Goaded(by).takeIf { by.isNotEmpty() }) }))
            }
        }
        endEffects(recorder) { d, you -> d is Duration.UntilStep && d.step == first && untilStepMatches(recorder.state, d, you) }
    }

    /** cr 32, CR 701.43a: whether [applied], a "doesn't untap" of one of the active player's permanents, is about this untap step: one lasting through a
     * player's next untap step (exert's "during your next untap step") holds only in that player's, not in that of one who controls it since. */
    private fun holdsInUntapStep(s: GameState, applied: arcanum.engine.view.AppliedMechanic): Boolean {
        val e = applied.effect?.let { s.effects[it] } ?: return true
        val d = e.duration as? Duration.ThroughNextStep ?: return true
        return d.step != TurnStep.Untap || whose(s, d.whose, e.controller, e.names, e.source)
    }

    /** The players who left the game seated after [from] and before [to] in turn order: the ones a turn going from
     * [from] to [to] passes over. */
    private fun leftPlayersBetween(s: GameState, from: PlayerId, to: PlayerId): List<PlayerId> {
        val order = s.players.map { it.id }
        val start = order.indexOf(from)
        if (start < 0) return emptyList()
        return (1 until order.size).map { order[(start + it) % order.size] }.takeWhile { it != to }.filter { s.player(it).lost }
    }

    /** Durations that last until their controller's next turn or a point in it (CR 611.2b, 800.4m). */
    private fun keyedToYourNextTurn(d: Duration): Boolean = d == Duration.UntilYourNextTurn || d == Duration.UntilEndOfYourNextTurn ||
        (d is Duration.UntilStep && d.whose == arcanum.api.PlayerFilter.You) ||
        (d is Duration.ThroughNextStep && d.whose == Players.You)

    private fun turnBasedActions(recorder: Recorder): Next {
        val s = recorder.state
        return when (s.turn.step) {
            TurnStep.Untap -> when (val p = untap(recorder, emptyList())) {
                is Progress.Waiting -> Next.Wait(p)
                Progress.Done -> Next.GoOn
            }
            TurnStep.Draw -> {
                // Through the event pipeline, so replacements of draws apply (CR 121.6, 614)
                when (val p = arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.Draw(s.turn.active, 1, also = drawsDuring(s)))) {
                    is Progress.Waiting -> Next.Wait(p)
                    Progress.Done -> Next.Priority
                }
            }
            // CR 715.3b: as the precombat main phase begins, the active player puts a lore counter on each of their Sagas;
            // reaudit cr 01: only those with one or more chapter abilities (CR 505.4, 715.3c)
            TurnStep.PrecombatMain -> {
                val snap = Snapshot(s)
                val sagas = s.phasedIn.filter { id ->
                    val c = snap.view[id]?.characteristics
                    snap.board.controller(id) == s.turn.active && c?.subtypes?.any { it.name == "Saga" } == true &&
                        c.abilities.any { ((it.ability as? arcanum.api.Ability.Triggered)?.trigger is arcanum.api.Trigger.Chapter) }
                }
                if (sagas.isEmpty()) Next.Priority
                else when (val p = arcanum.engine.action.Events.run(recorder,
                    arcanum.engine.action.PlannedEvent.Counters(sagas, arcanum.api.CounterKind.Lore, 1, s.turn.active))) {
                    is Progress.Waiting -> Next.Wait(p)
                    Progress.Done -> Next.Priority
                }
            }
            TurnStep.DeclareAttackers -> { Combat.beginDeclareAttackers(recorder); Next.Priority }
            TurnStep.DeclareBlockers -> { Combat.beginDeclareBlockers(recorder); Next.Priority }
            TurnStep.CombatDamage -> when (val p = Combat.damageStep(recorder)) {
                is Progress.Waiting -> Next.Wait(p)
                Progress.Done -> Next.Priority
            }
            TurnStep.Cleanup -> cleanup(recorder)
            else -> Next.Priority
        }
    }

    /** CR 502.1-3: phasing, then the day/night check, then the active player's permanents untap, except those that don't (a stun counter
     * is removed instead, CR 122.1d), those the active player chooses not to untap ([Mechanic.MayChooseNotToUntap]) and, under an untap
     * limit ([Mechanic.UntapLimit]), those the active player doesn't choose to untap. Other players' permanents that untap during this
     * step too ([Mechanic.UntapsDuringOtherUntapSteps]) aren't in their controller's untap step: only "can't become untapped" and stun
     * counters keep them tapped. A decision stops it, and it is redone from its start with the [answers] so far (D29). */
    private fun untap(recorder: Recorder, answers: List<Answer>): Progress {
        val s = recorder.state
        val active = s.turn.active
        val mark = recorder.changes.size
        val snap = Snapshot(s)
        // CR 502.1, 702.26: phasing; trk: "Permanents can't phase in" (CR 101.2)
        val cantPhaseIn = snap.view.game.rules.any { it.mechanic == arcanum.api.Mechanic.PermanentsCantPhaseIn }
        val phasedIn = mutableListOf<arcanum.engine.state.ObjectId>()
        val phasedOut = mutableListOf<arcanum.engine.state.ObjectId>()
        // cr 45, CR 502.1, 603.8: all of it at the same time
        recorder.atOnce {
            s.battlefield.toList().forEach { id ->
                val o = s.obj(id) ?: return@forEach
                // reaudit cr 01: the player who controlled it as it phased out (CR 502.1, 702.26a), not the one it entered under
                val under = o.phasedOutUnder
                val due = under?.turnPassed == true || (under?.player ?: o.controller ?: o.owner) == active
                // dmu: held out while a player controls an object (CR 611.2b, 702.26b)
                val heldWhile = o.heldPhasedOutWhile?.takeIf { h -> s.obj(h.source)?.let { it.zone == Zone.Battlefield && !it.phasedOut && snap.board.controller(h.source) == h.player } == true }
                // m21: one that phased out indirectly phases in with its permanent, not by itself (CR 702.26g)
                if (o.phasedOut && due && !o.heldPhasedOut /* mh2 */ && heldWhile == null && !o.phasedOutIndirectly &&
                    !arcanum.engine.resolution.Effects.cantPhaseIn(s, id) /* m21 */) {
                    if (cantPhaseIn) return@forEach
                    arcanum.engine.action.Phasing.unattachFromGone(recorder, id)
                    recorder.record(Change.Status(id, StatusFlag.PhasedOut, true, false, listOf(Meaning.PhasedIn)))
                    phasedIn += id
                    if (o.heldPhasedOutWhile != null) arcanum.engine.change.Changes.status(recorder.state, id, "held-phased-out-while", null)?.let(recorder::record)
                    Changes.status(recorder.state, id, arcanum.engine.state.ObjectStatus.PhasedOutUnder.KEY, null)?.let(recorder::record)
                } else if (!o.phasedOut && snap.board.controller(id) == active && hasPhasing(snap, id)) {
                    phasedOut += id
                }
            }
            // CR 702.26a: those with phasing phase out at the same time; m21: what is attached to them with them, indirectly (CR 702.26g-h)
            val indirect = arcanum.engine.action.Phasing.attachedTo(recorder.state, phasedOut)
            (phasedOut - indirect).forEach {
                recorder.record(Change.Status(it, StatusFlag.PhasedOut, false, true, listOf(Meaning.PhasedOut)))
                arcanum.engine.action.Phasing.phasedOutUnder(recorder, it, active)
            }
            arcanum.engine.action.Phasing.phaseOutIndirectly(recorder, indirect)
            arcanum.engine.action.Phasing.phaseInAttached(recorder, phasedIn)
        }
        // reaudit cr 01: CR 502.2, 732.2: second, after phasing, whether day becomes night or night becomes day, in every untap step (an
        // additional one too): by the spells the previous turn's active player cast during that turn
        val act = arcanum.engine.action.Act(recorder, arcanum.engine.action.Asker(answers, decisionId(s, active, "untap-choice").value))
        fun waiting(n: arcanum.engine.action.NeedDecision): Progress {
            recorder.rollback(mark)
            return Progress.Waiting(Pending(n.decision, Continuation.TurnBased(TurnAction.Untap(answers))))
        }
        try {
            // cr 36: with the permanents that transform as it does (CR 702.145b, e), which may ask something ("as this creature transforms into …")
            previousTurnsPlayer(recorder.state)?.let { DayNight.untapCheck(act, it, recorder.state.turn.number - 1) }
        } catch (n: arcanum.engine.action.NeedDecision) {
            return waiting(n)
        }
        val after = Snapshot(recorder.state)
        val untapping = recorder.state.battlefield.toList().filter { id ->
            val o = recorder.state.obj(id) ?: return@filter false
            // CR 502.3: "untaps during each other player's untap step"
            if (!o.tapped || o.phasedOut) return@filter false
            val own = after.board.controller(id) == active
            if (!own && after.view[id]?.has { it == Mechanic.UntapsDuringOtherUntapSteps } != true) return@filter false
            // reaudit cr 01: "doesn't untap during its controller's untap step" doesn't hold another player's permanent in this one
            after.view[id]?.mechanics.orEmpty().none { it.mechanic == Mechanic.CantBecomeUntapped ||
                own && it.mechanic == Mechanic.DoesntUntap && holdsInUntapStep(recorder.state, it) }
        }
        // reaudit cr 01: CR 502.3: the active player determines which of the permanents they control untap; the choices and limits of
        // their untap step are about those
        val own = untapping.filter { after.board.controller(it) == active }
        // cr 08: what replaces each untapping, in the order applied (CR 616.1e, f); null: a stun counter's effect
        val replacedBy = mutableMapOf<arcanum.engine.state.ObjectId, List<arcanum.engine.view.AppliedMechanic?>>()
        val allowed = try {
            // mkm: CR 502.3: the active player determines which permanents untap: "you may choose not to untap this creature"
            val optional = own.filter { id -> after.view[id]?.has { it == Mechanic.MayChooseNotToUntap } == true }
            val kept = if (optional.isEmpty()) emptyList()
                else act.chooseObjects(active, null, optional, 0, optional.size, "Choose the permanents not to untap (CR 502.3)")
            val ownAllowed = untapLimits(act, after, active, own.filter { it !in kept }).toSet()
            untapping.filter { it !in own || it in ownAllowed }.onEach { id ->
                if (id in own) replacedBy[id] = untapReplacements(act, after, active, id)
            }
        } catch (n: arcanum.engine.action.NeedDecision) {
            return waiting(n)
        }
        allowed.forEach { id ->
            val o = recorder.state.obj(id) ?: return@forEach
            // ltr chunk 03: "remove a +1/+1 counter from it instead. If you do, untap it." (CR 614.1a; without one it stays tapped);
            // reaudit cr 01: only "during your untap step"; cr 47: "untap it" is replaced in turn by the next such effect (CR 616.1f)
            for (instead in replacedBy[id].orEmpty()) {
                val kind = (instead?.mechanic as? Mechanic.UntapReplacedByRemovingCounter)?.kind ?: break
                if ((recorder.state.obj(id)?.counters(kind) ?: 0) == 0) return@forEach
                recorder.record(Changes.counters(recorder.state, TargetRef.Object(id), kind, -1))
            }
            if (o.counters(CounterKind.Stun) > 0) {
                recorder.record(Changes.counters(recorder.state, TargetRef.Object(id), CounterKind.Stun, -1))
            } else {
                recorder.record(Changes.tap(recorder.state, id, tapped = false))
            }
        }
        return Progress.Done
    }

    /**
     * cr 08: the effects that replace [id]'s untapping during its controller [active]'s untap step, in the order they are applied: its abilities that
     * remove a counter from it instead and then untap it, each once (CR 614.5, 616.1f), and, as null, its stun counter's (CR 122.1d), which leaves
     * nothing for the others to replace. Its controller chooses which applies next (CR 616.1e) where the order matters: with a stun counter, or when
     * they remove counters of several kinds and there aren't enough of each.
     */
    private fun untapReplacements(act: arcanum.engine.action.Act, snap: Snapshot, active: PlayerId, id: arcanum.engine.state.ObjectId): List<arcanum.engine.view.AppliedMechanic?> {
        val o = act.state.obj(id) ?: return emptyList()
        fun kind(applied: arcanum.engine.view.AppliedMechanic) = (applied.mechanic as Mechanic.UntapReplacedByRemovingCounter).kind
        var left = snap.view[id]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.UntapReplacedByRemovingCounter }
        val stunned = o.counters(CounterKind.Stun) > 0
        val order = mutableListOf<arcanum.engine.view.AppliedMechanic?>()
        while (left.isNotEmpty()) {
            fun remaining(k: CounterKind) = o.counters(k) - order.count { it != null && kind(it) == k }
            // those that remove counters of the same kind are alike
            val each = left.distinctBy(::kind)
            val enough = each.all { a -> remaining(kind(a)) >= left.count { kind(it) == kind(a) } }
            val next = if (!stunned && (each.size == 1 || enough)) left.first() else {
                val ways = listOfNotNull("Remove a stun counter from it instead".takeIf { stunned }).map { null to it } + each.map { a ->
                    a to (arcanum.engine.decision.Texts.of(null, a.origin, snap.view[a.source ?: id]?.characteristics) ?: "Remove another counter from it instead") }
                val options = ways.mapIndexed { i, (a, text) -> ReplacementOption(i, a?.source ?: id, text) }
                val chosen = (act.ask { Decision.ChooseReplacement(it, active, id, options) } as Answer.Replacement).index
                require(chosen in ways.indices) { "Not one of the effects to apply" }
                ways[chosen].first ?: return order + null
            }
            // without such a counter it isn't untapped, and nothing is left to replace
            if (remaining(kind(next)) <= 0) return order + next
            order += next
            left = left - next
        }
        return order
    }

    // mh3 fixes
    /** CR 502.3: of [untapping], those the active player may untap under each untap limit affecting them ("Players can't untap more than one
     * nonbasic land during their untap steps"): where more match a limit than it allows, they choose which, one limit after another. */
    private fun untapLimits(act: arcanum.engine.action.Act, snap: Snapshot, active: PlayerId, untapping: List<arcanum.engine.state.ObjectId>):
        List<arcanum.engine.state.ObjectId> {
        val limits = snap.view.players[active]?.mechanics.orEmpty().filter { it.mechanic is Mechanic.UntapLimit }
        var left = untapping
        limits.forEach { applied ->
            val limit = applied.mechanic as Mechanic.UntapLimit
            val e = snap.evaluator(applied.controller, self = applied.source, names = applied.names)
            val matching = left.filter { e.matches(limit.filter, it) }
            if (matching.size <= limit.max) return@forEach
            val chosen = act.chooseObjects(active, applied.source, matching, limit.max, limit.max, "Choose which untap (CR 502.3)")
            require(chosen.size == limit.max && chosen.all { it in matching }) { "Choose ${limit.max} of them to untap" }
            left = left.filter { it !in matching || it in chosen }
        }
        return left
    }

    /** An answer to the untap step's choice of what untaps (CR 502.3), or of what transforms with day or night in it (CR 502.2): the untap step is redone with it, then the turn goes on. */
    fun resumeUntap(recorder: Recorder, action: TurnAction.Untap, answer: Answer): Progress {
        (untap(recorder, action.answers + answer) as? Progress.Waiting)?.let { return it }
        return endStep(recorder, afterPriority = false)
    }

    // reaudit cr 01
    /** The active player of the turn before this one (CR 502.2): the player whose latest turn, or the one before it, began then. */
    private fun previousTurnsPlayer(s: GameState): PlayerId? {
        val previous = s.turn.number - 1
        if (previous < 1) return null
        return s.players.firstOrNull { s.turn.turnStarted[it.id] == previous }?.id
            ?: s.players.firstOrNull { s.turn.previousTurnStarted[it.id] == previous && s.turn.turnStarted[it.id] == s.turn.number }?.id
    }

    /** CR 702.26a: phasing, the keyword or its meaning. */
    private fun hasPhasing(snap: Snapshot, id: arcanum.engine.state.ObjectId): Boolean =
        snap.view[id]?.characteristics?.hasKeyword(arcanum.api.Keyword.Phasing) == true || snap.view[id]?.has { it == Mechanic.Phasing } == true

    // ---- Cleanup (CR 514)

    /** CR 514.1: the active player discards down to their maximum hand size, then the rest of the cleanup step. */
    private fun cleanup(recorder: Recorder): Next = when (val p = cleanupDiscard(recorder, emptyList())) {
        is Progress.Waiting -> Next.Wait(p)
        Progress.Done -> finishCleanup(recorder)
    }

    /**
     * CR 514.1: the active player chooses the cards over their maximum hand size and discards them as one event through
     * the event pipeline, so replacements apply (madness, CR 702.35a); a decision stops it, and it is redone from its
     * start with the [answers] so far (D29).
     */
    private fun cleanupDiscard(recorder: Recorder, answers: List<Answer>): Progress {
        val s = recorder.state
        val active = s.turn.active
        val excess = s.player(active).hand.size - maxHandSize(s, active)
        if (excess <= 0) return Progress.Done
        val mark = recorder.changes.size
        val act = arcanum.engine.action.Act(recorder, arcanum.engine.action.Asker(answers, decisionId(s, active, "cleanup-discard").value))
        return try {
            val hand = s.player(active).hand
            val chosen = act.chooseObjects(active, null, hand, excess, excess, "Discard down to ${maxHandSize(s, active)} cards (CR 514.1)")
            require(chosen.size == excess && chosen.distinct().size == excess) { "Discard exactly $excess cards from ${active}'s hand" }
            arcanum.engine.action.Actions.discard(act, arcanum.engine.action.Cause(active, null, key = "cleanup:${s.turn.number}"), chosen)
            Progress.Done
        } catch (n: arcanum.engine.action.NeedDecision) {
            recorder.rollback(mark)
            Progress.Waiting(Pending(n.decision, Continuation.TurnBased(TurnAction.CleanupDiscard(answers))))
        }
    }

    /** mid chunk 09: the players who also draw during this draw step ([Mechanic.DrawsDuringDrawSteps], "You draw a card during each
     * opponent's draw step"), in APNAP order, each with how many cards (CR 504.1, 101.4). */
    private fun drawsDuring(s: GameState): List<arcanum.engine.action.ExtraDraw> {
        val snap = Snapshot(s)
        return s.apnap().mapNotNull { player ->
            val count = snap.view.players[player]?.mechanics.orEmpty().sumOf { applied ->
                val m = applied.mechanic as? Mechanic.DrawsDuringDrawSteps ?: return@sumOf 0
                if (snap.evaluator(player, self = applied.source, names = applied.names).matches(m.of, s.turn.active)) m.count else 0
            }
            if (count > 0) arcanum.engine.action.ExtraDraw(player, count) else null
        }
    }

    /** CR 402.2, 613.11: seven, changed by the effects on [player]'s maximum hand size in timestamp order: one that sets it ("is ten", "is equal
     * to …", "no maximum hand size") replaces what the earlier ones made it; a change of no maximum leaves none. */
    fun maxHandSize(s: GameState, player: PlayerId): Int {
        val snap = Snapshot(s)
        return snap.view.players[player]?.mechanics.orEmpty().sortedBy { it.timestamp }.fold(7) { size, applied ->
            when (val m = applied.mechanic) {
                Mechanic.NoMaximumHandSize -> Int.MAX_VALUE
                is Mechanic.MaximumHandSize -> snap.evaluator(applied.controller, self = applied.source, names = applied.names).value(m.value)
                is Mechanic.MaximumHandSizeChange -> if (size == Int.MAX_VALUE) size else size + m.change
                else -> size
            }
        }.coerceAtLeast(0)
    }

    /** An answer to the cleanup discard's decisions: the discard is redone with it, then the rest of the cleanup step. */
    fun resumeCleanup(recorder: Recorder, action: TurnAction.CleanupDiscard, answer: Answer): Progress {
        if (action.answers.isEmpty()) require(answer is Answer.Objects) { "Choose the cards to discard" }
        (cleanupDiscard(recorder, action.answers + answer) as? Progress.Waiting)?.let { return it }
        return when (val next = finishCleanup(recorder)) {
            Next.GoOn -> endStep(recorder, afterPriority = false)
            is Next.Wait -> next.progress
            Next.Priority -> Progress.Done
        }
    }

    /** CR 514.2: damage is removed and "until end of turn" effects end, at once; CR 514.3a: if that leads to
     * state-based actions or triggers, players get priority in this cleanup step and another one follows. */
    private fun finishCleanup(recorder: Recorder): Next {
        val s = recorder.state
        // fin: "Damage isn't removed from this creature during cleanup steps" (CR 514.2)
        val view = Snapshot(s).view
        s.battlefield.toList().forEach { id ->
            val o = s.obj(id) ?: return@forEach
            if (view[id]?.mechanics.orEmpty().any { it.mechanic == arcanum.api.Mechanic.DamageNotRemovedInCleanup }) return@forEach
            if (o.damage != 0 || o.deathtouchDamage) recorder.record(Change.DamageMarked(id, o.damage, 0, o.deathtouchDamage, false))
        }
        endEffects(recorder) { d, _ -> d == Duration.EndOfTurn || d is Duration.DuringPhase }
        endEffects(recorder, onlyController = s.turn.active, createdBefore = s.turn.number) { d, _ -> d == Duration.UntilEndOfYourNextTurn }
        // sos: "until the end of their next turn", for the player named as the effect was created
        // reaudit: "during your next turn" ends as that turn does (CR 611.2a)
        recorder.state.effects.values.toList().filter { (it.duration is Duration.UntilEndOfNextTurnOf || it.duration is Duration.DuringNextTurnOf) &&
            it.createdTurn < s.turn.number }.forEach { e ->
            val players = Snapshot(recorder.state).evaluator(e.controller, e.source, e.names).players(when (val d = e.duration) {
                is Duration.DuringNextTurnOf -> d.players
                else -> (d as Duration.UntilEndOfNextTurnOf).players
            })
            if (s.turn.active in players) recorder.record(Change.EffectRemoved(e))
        }
        // vow: "during that turn" ends as that extra turn does (CR 500.7)
        recorder.state.effects.values.toList().filter { e -> (e.duration as? Duration.DuringTurn)?.let { d ->
            (e.names[d.turn] as? arcanum.engine.state.NamedValue.Name)?.name == s.turn.extraTurnKey } == true && s.turn.extraTurnKey != null }
            .forEach { recorder.record(Change.EffectRemoved(it)) }
        // The marks that last until the end of the turn (saddled, CR 702.171b)
        s.battlefield.forEach { id ->
            s.obj(id)?.marks.orEmpty().filter { arcanum.api.MarkClear.EndOfTurn in arcanum.api.MarkRules.of(it).clears }
                .forEach { recorder.record(Change.Status(id, StatusFlag.Marked(it), true, false)) }
        }
        return cleanupChecks(recorder) { Perform.checks(recorder) }
    }

    /** CR 514.3a: [checks], the cleanup step's: players get priority when a state-based action was performed or a triggered ability put on the Stack. cr 36:
     * not for what is checked with them but is neither (day or night transforming a permanent, CR 702.145c, f). */
    private fun cleanupChecks(recorder: Recorder, checks: () -> Progress): Next {
        val before = recorder.changes.size
        val besides = recorder.besides
        val progress = checks()
        val acted = recorder.changes.size - before > recorder.besides - besides
        return when (progress) {
            is Progress.Waiting -> {
                val waiting = progress.pending.continuation
                Next.Wait(if (acted || waiting !is Continuation.StateBased) progress
                    else Progress.Waiting(progress.pending.copy(continuation = waiting.copy(cleanup = true))))
            }
            Progress.Done -> if (acted) Next.Priority else Next.GoOn
        }
    }

    /** cr 36: an answer to a decision of the cleanup step's checks before any state-based action was performed ([Continuation.StateBased.cleanup]): the
     * checks go on, then the turn, or priority as [cleanupChecks] says. */
    fun resumeCleanupChecks(recorder: Recorder, continuation: Continuation.StateBased, answer: Answer): Progress {
        val next = cleanupChecks(recorder) {
            (arcanum.engine.sba.StateBasedActions.resume(recorder, continuation, answer) as? Progress.Waiting) ?: Perform.checks(recorder)
        }
        return when (next) {
            Next.GoOn -> endStep(recorder, afterPriority = false)
            is Next.Wait -> next.progress
            Next.Priority -> Progress.Done
        }
    }

    // ---- Effects that end with time

    /** Ends effect objects and delayed triggers whose duration [ends] says is over now. */
    private fun endEffects(
        recorder: Recorder, onlyController: PlayerId? = null, createdBefore: Int? = null, ends: (Duration, PlayerId) -> Boolean,
    ) = endEffectsNamed(recorder, onlyController, createdBefore) { d, you, _, _ -> ends(d, you) }

    private fun endEffectsNamed(
        recorder: Recorder, onlyController: PlayerId? = null, createdBefore: Int? = null, except: Set<arcanum.engine.state.EffectId> = emptySet(),
        ends: (Duration, PlayerId, arcanum.engine.state.Bindings, arcanum.engine.state.ObjectId?) -> Boolean,
    ) {
        recorder.state.effects.values.toList().forEach { e: EffectObject ->
            if (onlyController != null && e.controller != onlyController) return@forEach
            if (e.id in except) return@forEach
            if (createdBefore != null && e.createdTurn >= createdBefore) return@forEach
            if (ends(e.duration, e.controller, e.names, e.source)) recorder.record(Change.EffectRemoved(e))
        }
        // fin: control that returns as the effects end is lost before the delayed triggers of the same duration end ("when you lose control
        // of that Equipment this turn", CR 514.2)
        arcanum.engine.sba.ControlChanges.notice(recorder)
        recorder.state.delayedTriggers.values.toList().forEach { t: DelayedTrigger ->
            val d = t.duration ?: return@forEach
            if (onlyController != null && t.controller != onlyController) return@forEach
            if (createdBefore != null && t.createdTurn >= createdBefore) return@forEach
            if (ends(d, t.controller, t.names, t.source)) recorder.record(Change.DelayedTriggerRemoved(t, listOf(Meaning.EffectEnded)))
        }
    }
}
