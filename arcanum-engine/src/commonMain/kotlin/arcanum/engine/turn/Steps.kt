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
    fun endStep(recorder: Recorder, afterPriority: Boolean = true, answers: List<Answer> = emptyList()): Progress {
        var again = afterPriority && recorder.state.turn.step == TurnStep.Cleanup
        var given = answers
        while (true) {
            // cr 54: once, when the step has ended: not while a player is asked what their unspent mana becomes, which ends it again with the answer
            leave(recorder, TurnAction.UnspentMana(given, afterPriority = again))?.let { return it }
            atOnce(recorder)
            given = emptyList()
            if (again) begin(recorder, TurnStep.Cleanup) else moveOn(recorder)?.let { return it }
            again = false
            when (val n = turnBasedActions(recorder)) {
                Next.Priority -> return Progress.Done
                is Next.Wait -> return n.progress
                Next.GoOn -> Unit
            }
        }
    }

    /** An [answer] to what unspent mana becomes (CR 616.1): the end of the step, or of the turn, is redone with it. Null: a player left the game. */
    fun resumeUnspentMana(recorder: Recorder, action: TurnAction.UnspentMana, answer: Answer?): Progress {
        val answers = action.answers + listOfNotNull(answer)
        return if (action.endingTurn) endTheTurn(recorder, answers) else endStep(recorder, action.afterPriority, answers)
    }

    /** cr 54, CR 702.145c, f: what the end of an effect with the step leaves with the wrong face up for day or night transforms before anything else begins;
     * one that asks something as it does waits for the check of state-based actions. */
    private fun atOnce(recorder: Recorder) {
        val mark = recorder.changes.size
        try {
            DayNight.atOnce(arcanum.engine.action.Act(recorder, arcanum.engine.action.Asker.NONE))
        } catch (n: arcanum.engine.action.NeedDecision) {
            recorder.rollback(mark)
        }
    }

    // ktk fixes
    /**
     * The next step or turn begins, now that the step under way is over ([leave]). Where effects with different outcomes would skip the same
     * step or turn ([Skips]) a player chooses: the game waits as the step ended, and this is redone from its start with the [action]'s answers
     * so far (D29). Skips of the steps a new turn begins without are settled once it has begun, when what holds during that turn holds (control
     * of its player, CR 724.1): [TurnAction.Skip.passed]. Null: it has begun, its turn-based actions still to do.
     */
    private fun moveOn(recorder: Recorder, action: TurnAction.Skip = TurnAction.Skip()): Progress.Waiting? {
        val mark = recorder.changes.size
        val s = recorder.state
        val skips = Skips(arcanum.engine.action.Act(recorder, arcanum.engine.action.Asker(action.answers, decisionId(s, s.turn.active, "skip").value)))
        val passed = try {
            if (action.passed.isNotEmpty()) {
                action.passed.forEach { skips.step(s.turn.active, it) }
                emptyList()
            } else when (val next = following(recorder, skips)) {
                null -> beginTurn(recorder, skips)
                else -> { begin(recorder, next); emptyList() }
            }
        } catch (n: arcanum.engine.action.NeedDecision) {
            recorder.rollback(mark)
            return Progress.Waiting(Pending(n.decision, Continuation.TurnBased(action)))
        }
        return if (passed.isEmpty()) null else moveOn(recorder, TurnAction.Skip(passed = passed))
    }

    /** An [answer] to which effect skips a turn or step (CR 616.1): moving on is redone with it, then the turn goes on. Null: a player left the
     * game with the question open, so it is asked anew, if it still is one (CR 800.4a: their effects are gone, and they take no turns). */
    fun resumeSkip(recorder: Recorder, action: TurnAction.Skip, answer: Answer?): Progress =
        moveOn(recorder, action.copy(answers = if (answer == null) emptyList() else action.answers + answer)) ?: goOn(recorder)

    /** A step has begun: its turn-based actions, then the game goes on to where players get priority or a decision is needed. */
    private fun goOn(recorder: Recorder): Progress = when (val n = turnBasedActions(recorder)) {
        Next.Priority -> Progress.Done
        is Next.Wait -> n.progress
        Next.GoOn -> endStep(recorder, afterPriority = false)
    }

    /**
     * What is used up as turns and steps are skipped while the game moves on (CR 614.10). An effect that skips each of a player's turns or steps
     * and one that skips only their next one can't both be satisfied by the same occurrence: the player whose turn or step it is chooses which
     * applies (CR 616.1, 616.1e), and a skip of the next one that isn't chosen waits for a later one (614.10a). Effects with the same outcome are one
     * option, and a question with one option isn't asked. A player who chose to keep theirs isn't asked again about the next occurrence skipped
     * without anything between them: applying it to the first gave the same.
     */
    private class Skips(private val act: arcanum.engine.action.Act) {
        private val keepsSteps = mutableSetOf<TurnStep>()
        private val keepsTurns = mutableSetOf<PlayerId>()

        /** [player] skips [step] now. rna chunk 07b: one effect that skips only their next such step ("That player skips their next untap step", an
         * effect with uses) is used up by it, the oldest of those alike, unless the player has a skip of every such step applied. m12: at the beginning
         * of combat step a combat phase skipped whole is skipped by an effect that skips those ([Mechanic.SkipCombatPhase]): a skip of that step waits. */
        fun step(player: PlayerId, step: TurnStep) {
            val s = act.state
            if (s.player(player).lost) return
            val all = act.view().players[player]?.mechanics.orEmpty()
            val combat = if (step == TurnStep.BeginningOfCombat) all.filter { it.mechanic == Mechanic.SkipCombatPhase } else emptyList()
            val skipping = combat.ifEmpty { all.filter { (it.mechanic as? Mechanic.SkipStep)?.step == step } }
            val words = if (combat.isEmpty()) words(step) else "combat phase"
            val each = skipping.filter { m -> m.effect?.let { s.effects[it] }?.usesLeft == null }.minByOrNull { it.timestamp }
            if (each != null && step in keepsSteps) return
            // Skips of the next one that last alike are the same: whichever is used up, as many are left
            val next = skipping.mapNotNull { m -> m.effect?.let { s.effects[it] } }.distinctBy { it.id }.filter { it.usesLeft != null }.sortedBy { it.timestamp }
                .groupBy { e -> listOf(e.mechanics, e.lockedPlayers, e.duration) +
                    if (e.duration == Duration.Indefinitely) emptyList() else listOf(e.controller, e.source, e.names, e.createdTurn) }.values.toList()
            if (next.isEmpty()) return
            val options = listOfNotNull(each?.let { option(act, it, "Skip your $words") }) + next.map { alike ->
                val many = alike.sumOf { it.usesLeft ?: 0 }
                alike.first().source to if (many == 1) "Skip your next $words" else "Skip your next $many ${words}s"
            }
            val chosen = choose(player, options) - if (each == null) 0 else 1
            if (chosen < 0) { keepsSteps += step; return }
            val used = next[chosen].first()
            val left = used.usesLeft ?: return
            act.record(if (left <= 1) Change.EffectRemoved(used, listOf(Meaning.ShieldUsed)) else Change.EffectUpdated(used, used.copy(usesLeft = left - 1)))
        }

        /** Whether the extra turn [player] would begin, skipped by [each] ("If a player would begin an extra turn, that player skips that turn
         * instead."), is skipped by one of the skips of only their next turn waiting instead: [waiting], what each of them came from. */
        fun turnUsesNext(player: PlayerId, each: arcanum.engine.view.AppliedMechanic, waiting: List<arcanum.engine.state.ObjectId?>): Boolean {
            if (waiting.isEmpty() || player in keepsTurns) return false
            val next = waiting.first() to if (waiting.size == 1) "Skip your next turn" else "Skip your next ${waiting.size} turns"
            return (choose(player, listOf(option(act, each, "Skip each extra turn"), next)) == 1).also { if (!it) keepsTurns += player }
        }

        private fun choose(player: PlayerId, options: List<Pair<arcanum.engine.state.ObjectId?, String>>): Int = choose(act, player, options)

        private fun words(step: TurnStep): String = when (step) {
            TurnStep.PrecombatMain -> "precombat main phase"
            TurnStep.PostcombatMain -> "postcombat main phase"
            TurnStep.BeginningOfCombat -> "beginning of combat step"
            TurnStep.DeclareAttackers -> "declare attackers step"
            TurnStep.DeclareBlockers -> "declare blockers step"
            TurnStep.CombatDamage -> "combat damage step"
            TurnStep.EndOfCombat -> "end of combat step"
            TurnStep.Untap -> "untap step"
            TurnStep.Upkeep -> "upkeep step"
            TurnStep.Draw -> "draw step"
            TurnStep.End -> "end step"
            TurnStep.Cleanup -> "cleanup step"
        }
    }

    /** The source and words of the replacement [m]: its printed text, or [plain] words where there is none. */
    private fun option(act: arcanum.engine.action.Act, m: arcanum.engine.view.AppliedMechanic, plain: String): Pair<arcanum.engine.state.ObjectId?, String> {
        val source = m.source ?: m.effect?.let { act.state.effects[it] }?.source
        return source to (arcanum.engine.decision.Texts.of(null, m.origin, m.source?.let { act.view()[it]?.characteristics }) ?: plain)
    }

    /** CR 616.1e: the index of the one of [options] (source and words) that [player] has applied. */
    private fun choose(act: arcanum.engine.action.Act, player: PlayerId, options: List<Pair<arcanum.engine.state.ObjectId?, String>>): Int = if (options.size < 2) 0 else
        (act.ask { id -> Decision.ChooseReplacement(id, player, null, options.mapIndexed { i, (source, text) -> ReplacementOption(i, source, text) }) }
            as Answer.Replacement).index

    // reaudit cr 01
    /** The step to begin after the one that just ended (null: the next turn): an additional step (CR 500.9) or phase (CR 500.8), else
     * the turn's own order. A step the active player skips is passed over as though it didn't exist (CR 500.11, 614.10), an additional
     * one too; an additional phase that is only a skipped step passes with it (CR 500.10). */
    private fun following(recorder: Recorder, skips: Skips): TurnStep? {
        var guard = 64
        while (guard-- > 0) {
            val step = afterStep(recorder)
            if (step != null) {
                if (step !in skippedSteps(recorder.state, recorder.state.turn.active)) return step
                skips.step(recorder.state.turn.active, step)
                continue
            }
            val phase = afterPhase(recorder, skips) ?: return if (recorder.state.turn.pastEnding && phaseEnds(recorder.state)) null else passTo(recorder, skips)
            if (phase !in skippedSteps(recorder.state, recorder.state.turn.active)) return phase
            val whole = phase == TurnStep.BeginningOfCombat && skipsCombat(recorder.state, recorder.state.turn.active)
            skips.step(recorder.state.turn.active, phase)
            // An additional beginning phase whose untap step is skipped goes on with its next step that isn't
            if (!recorder.state.turn.lonePhase && !whole) passTo(recorder, skips, from = phase)?.takeIf { it in BEGINNING }?.let { return it }
        }
        return if (recorder.state.turn.pastEnding && phaseEnds(recorder.state)) null else passTo(recorder, skips)
    }

    /** The steps [player] skips ("Skip your untap step.", CR 500.11, 614.10; rna chunk 07b: "That player skips their next untap step."); m12: the beginning
     * of combat step stands for a combat phase they skip whole ([skipsCombat]). */
    private fun skippedSteps(s: GameState, player: PlayerId): Set<TurnStep> =
        Snapshot(s).view.players[player]?.mechanics.orEmpty().mapNotNull { m -> (m.mechanic as? Mechanic.SkipStep)?.step
            ?: TurnStep.BeginningOfCombat.takeIf { m.mechanic == Mechanic.SkipCombatPhase } }.toSet()

    // m12
    /** Whether [player] skips a combat phase that would begin now, with all its steps ("skips their next combat phase", CR 500.11, 506.1, 614.10). */
    private fun skipsCombat(s: GameState, player: PlayerId): Boolean =
        Snapshot(s).view.players[player]?.mechanics.orEmpty().any { it.mechanic == Mechanic.SkipCombatPhase }

    /** rna chunk 07b: [nextStep] as the game moves on to it: each step passed over is skipped ([Skips.step]). */
    private fun passTo(recorder: Recorder, skips: Skips, from: TurnStep = recorder.state.turn.step, player: PlayerId = recorder.state.turn.active): TurnStep? {
        val passed = mutableListOf<TurnStep>()
        return nextStep(recorder.state, from, player, passed).also { passed.forEach { step -> skips.step(player, step) } }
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
    fun endTheTurn(recorder: Recorder, answers: List<Answer> = emptyList()): Progress {
        val s = recorder.state
        val mark = recorder.changes.size
        recorder.record(Changes.step(s, s.turn.copy(endingTurn = false, extraSteps = emptyList(), extraPhases = emptyList(), extraPhaseKeys = emptyList(), phaseKey = null,
            resumeAt = null, lonePhase = false, pastEnding = false)))
        recorder.state.combat?.let { recorder.record(Change.Combat(it, null, listOf(Meaning.CombatEnded))) }
        // reaudit cr 09, CR 725.1d, 511.2: ended during combat, the combat phase ends with its step
        leave(recorder, TurnAction.UnspentMana(answers, endingTurn = true), combatEnds = s.turn.step in COMBAT)?.let { recorder.rollback(mark); return it }
        // jou fixes, CR 702.145c, f: "until end of combat" and what lasted through this step ended with it here too
        atOnce(recorder)
        begin(recorder, TurnStep.Cleanup)
        return goOn(recorder)
    }

    // gtc
    /** Whether the phase under way ends with the step under way: the end of combat step, a main phase, the beginning phase's last step, cr 61: the ending phase's
     * cleanup step ([endStep] asks only once no other one follows it, CR 514.3a). */
    private fun phaseEnds(s: GameState): Boolean = when (val step = s.turn.step) {
        TurnStep.EndOfCombat, TurnStep.PrecombatMain, TurnStep.PostcombatMain, TurnStep.Cleanup -> true
        // mh3: the beginning phase ends after its draw step, or after its last step when the next is skipped (CR 501.1); otj: CR 500.10,
        // 500.11: an additional upkeep or draw step made after a phase is the only step of its phase
        else -> s.turn.lonePhase || step in BEGINNING && nextStep(s) !in BEGINNING
    }

    /**
     * CR 500.8: as a phase ends ([phaseEnds]), an additional phase begins: the first still to come; once they are all over, the turn's own order goes on where it
     * was left. Null: no additional phase now. cr 61: one added after the ending phase begins before the next turn does, and the turn is over after it
     * ([TurnState.pastEnding]).
     */
    private fun afterPhase(recorder: Recorder, skips: Skips): TurnStep? {
        val s = recorder.state
        if (!phaseEnds(s)) return null
        val extra = s.turn.extraPhases.firstOrNull()
        if (extra != null) {
            val past = s.turn.pastEnding || s.turn.step == TurnStep.Cleanup
            val resume = if (past) null else s.turn.resumeAt ?: resumeAfter(recorder, skips)
            val lone = extra == TurnStep.Upkeep || extra == TurnStep.Draw
            // znr: the phase beginning takes its name, if it has one (a delayed trigger "at the beginning of that combat" waits for it)
            recorder.record(Changes.step(s, s.turn.copy(extraPhases = s.turn.extraPhases.drop(1), extraPhaseKeys = s.turn.extraPhaseKeys.drop(1),
                phaseKey = s.turn.extraPhaseKeys.firstOrNull(), resumeAt = resume, lonePhase = lone, pastEnding = past)))
            return extra
        }
        val resume = s.turn.resumeAt ?: return null
        recorder.record(Changes.step(s, s.turn.copy(resumeAt = null, lonePhase = false, phaseKey = null)))
        // m12: a step or phase where the order resumes may be skipped ([resumeAfter]): then the order goes on after it
        val player = s.turn.active
        if (resume !in skippedSteps(recorder.state, player)) return resume
        val from = if (resume == TurnStep.BeginningOfCombat && skipsCombat(recorder.state, player)) TurnStep.EndOfCombat else resume
        skips.step(player, resume)
        return passTo(recorder, skips, from = from)
    }

    // m12
    /** Where the turn's own order goes on once the additional phases beginning now are over (CR 500.8). The steps of the beginning phase under way that are
     * passed over are skipped now (rna chunk 07b); those after the phase under way come after the additional phases, so a skip of only the next one is
     * left for whichever comes first (CR 614.10a): an additional combat phase, not the turn's own after it. */
    private fun resumeAfter(recorder: Recorder, skips: Skips): TurnStep? {
        val s = recorder.state
        val passed = mutableListOf<TurnStep>()
        val next = nextStep(s, passed = passed)
        val now = if (s.turn.step in BEGINNING) passed.takeWhile { it in BEGINNING } else emptyList()
        now.forEach { skips.step(s.turn.active, it) }
        return passed.getOrNull(now.size) ?: next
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
            // m12, CR 506.1: all the steps of a combat phase skipped whole
            if (step == TurnStep.BeginningOfCombat && skipsCombat(s, player)) step = TurnStep.EndOfCombat
        }
    }

    /** The current step ends: mana empties (CR 500.4, 106.4), effects through this step end, combat ends after the
     * end of combat step (CR 511.3); [combatEnds]: the combat phase ends with it, the end of combat step's or a step the turn ended in
     * (CR 725.1d), and "until end of combat" effects and mana kept until then end (CR 511.2, 500.5a). jou chunk 05: a player for whom several effects
     * say what the mana they would lose becomes instead chooses one of the outcomes for all of it, in turn order (CR 616.1e, 101.4): the question not
     * answered in [action] yet, asked before anything is done. */
    private fun leave(recorder: Recorder, action: TurnAction.UnspentMana, combatEnds: Boolean = recorder.state.turn.step == TurnStep.EndOfCombat): Progress.Waiting? {
        val s = recorder.state
        val step = s.turn.step
        val act = arcanum.engine.action.Act(recorder, arcanum.engine.action.Asker(action.answers, decisionId(s, s.turn.active, "mana").value))
        val view = Snapshot(s).view
        val pools = mutableListOf<Pair<PlayerId, List<arcanum.engine.state.ManaUnit>>>()
        for (p in s.apnap().map { s.player(it) } + s.players.filter { it.lost }) {
            if (p.manaPool.isEmpty()) continue
            // tla: mana kept "until end of combat" is lost as the end of combat step ends (CR 702.189a); players that keep unspent mana of
            // some colours keep it (CR 106.4); unspent mana that becomes a colour instead of being lost stays, that colour (614.1a)
            val mechanics = view.players[p.id]?.mechanics.orEmpty()
            val keptColors = mechanics.mapNotNull { it.mechanic as? Mechanic.KeepsUnspentMana }.flatMap { it.colors }.toSet()
            fun keeps(u: arcanum.engine.state.ManaUnit) = (u.keptUntil != null && !(step == TurnStep.Cleanup && u.keptUntil == Duration.EndOfTurn) &&
                !(combatEnds && u.keptUntil == Duration.EndOfCombat)) || (u.color != null && u.color in keptColors)
            val outcomes = if (p.lost || p.manaPool.all(::keeps)) emptyList() else mechanics.filter { it.mechanic is Mechanic.UnspentManaBecomes }.distinctBy { it.mechanic }
            val becomes = try {
                outcomes.getOrNull(choose(act, p.id, outcomes.map { m ->
                    option(act, m, "Unspent mana becomes ${(m.mechanic as Mechanic.UnspentManaBecomes).color?.toString()?.lowercase() ?: "colorless"}")
                }))?.mechanic as? Mechanic.UnspentManaBecomes
            } catch (n: arcanum.engine.action.NeedDecision) {
                return Progress.Waiting(Pending(n.decision, Continuation.TurnBased(action)))
            }
            pools += p.id to p.manaPool.mapNotNull { u -> if (keeps(u)) u else becomes?.let {
                u.copy(color = it.color, keptUntil = null, words = if (u.keptUntil == null) u.words else u.words.filterNot { w -> "lose this mana" in w })
            } }
        }
        for ((player, kept) in pools) if (kept != s.player(player).manaPool) recorder.record(Changes.manaPool(recorder.state, player, kept, listOf(Meaning.ManaEmptied)))
        // the step's player read with the effect's own names (exert: "its controller's next untap step", CR 701.43a)
        // snc fixes: an effect made during this very step lasts through the next such step, not this one ("attacks during its controller's
        // next combat phase if able", made during that player's declare attackers step, CR 508.1d, 611.2a)
        val madeThisStep = arcanum.engine.trigger.EventMatcher.sinceBegan(s.eventsOf(s.turn.number), step).filterIsInstance<Change.EffectAdded>().map { it.effect.id }.toSet()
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
        return null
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
        arcanum.engine.action.Knowledge.endForecast(recorder, step)
        // CR 500.4: effects that last until this step end as it begins
        endEffects(recorder) { d, you -> d is Duration.UntilStep && d.step == step && untilStepMatches(recorder.state, d, you) }
    }

    private fun untilStepMatches(s: GameState, d: Duration.UntilStep, you: PlayerId): Boolean =
        Snapshot(s).evaluator(you).matches(d.whose, s.turn.active)

    /** A new turn: the first extra turn, or the next player in turn order (CR 500.1, 500.7), from its untap step unless its player
     * skips that (CR 500.11). Returns the steps passed over before the one it begins with, for [Skips.step]. */
    private fun beginTurn(recorder: Recorder, skips: Skips): List<TurnStep> {
        if (recorder.state.turn.pastEnding) endPastEnding(recorder)
        val s = recorder.state
        // reaudit cr 01: CR 500.7: extra turns come directly after the turn they were added after; once they are over, the turn order
        // goes on from the last turn that wasn't an extra turn
        val orderFrom = s.turn.orderFrom ?: s.turn.active
        // sos: skipped turns are passed over (CR 614.10); each skip is used up by the turn it replaces, reaudit cr 01: an extra turn
        // included, the first that player would take (614.10a)
        // ktk fixes: with what each skip came from
        var skipped = s.turn.skippedTurns.mapIndexed { i, p -> p to s.turn.skippedTurnSources.getOrNull(i) }
        fun waiting(p: PlayerId) = skipped.filter { it.first == p }.map { it.second }
        fun useUp(p: PlayerId) { skipped = skipped - skipped.first { it.first == p } }
        var extraAt = 0
        // ktk: players who skip every extra turn ("If a player would begin an extra turn, that player skips that turn instead."); where a skip
        // of only their next turn waits too, that player chooses which of them skips it (CR 616.1, 614.10a)
        val skipExtra = if (s.turn.extraTurns.isEmpty()) emptyMap() else Snapshot(s).view.players.values
            .mapNotNull { p -> p.mechanics.filter { it.mechanic == Mechanic.SkipExtraTurns }.minByOrNull { it.timestamp }?.let { p.id to it } }.toMap()
        val leftExtra = mutableListOf<PlayerId>()
        while (extraAt < s.turn.extraTurns.size) {
            val p = s.turn.extraTurns[extraAt]
            if (s.player(p).lost) {
                // cr 44, CR 800.4m, 500.7: the extra turn of a player who left would have begun now, unless a skip waited for it (CR 614.10a)
                if (waiting(p).isEmpty()) leftExtra += p else useUp(p)
            } else {
                val each = skipExtra[p]
                val next = waiting(p)
                if (each == null && next.isEmpty()) break
                if (each == null || skips.turnUsesNext(p, each, next)) useUp(p)
            }
            extraAt++
        }
        val extra = s.turn.extraTurns.getOrNull(extraAt)
        var next = extra ?: Priority.nextPlayer(s, orderFrom)
        var guard = s.players.size * (skipped.size + 1)
        while (extra == null && waiting(next).isNotEmpty() && guard-- > 0) {
            useUp(next)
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
            skippedTurns = skipped.map { it.first }, skippedTurnSources = skipped.map { it.second },
            controlNext = waiting, controlled = taken.lastOrNull(), controlledBefore = taken.dropLast(1),
            orderFrom = if (extra != null) orderFrom else null,
            upkeeps = s.turn.upkeeps,
            turnsBegun = s.turn.turnsBegunWith(next, number, s.players.map { it.id }),
        )
        // CR 800.4m: players who left and whose turn would have begun now (passed over in turn order, or an extra turn of theirs)
        val passedOver = (leftExtra + if (extra == null) leftPlayersBetween(s, orderFrom, next) else emptyList()).distinct()
        // cr 57, CR 500.11, 611.2b: with the untap step skipped, what ends as the turn begins has ended before its first step begins (below)
        val stepLater = first != TurnStep.Untap
        recorder.record(Changes.step(s, turn, listOfNotNull(Meaning.TurnBegan, Meaning.StepBegan.takeIf { !stepLater })))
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
        if (stepLater) {
            // CR 702.30a: control that returned as the turn began changed before the upkeep did
            arcanum.engine.sba.ControlChanges.notice(recorder)
            recorder.record(Changes.step(recorder.state, recorder.state.turn.begun(first), listOf(Meaning.StepBegan)))
        }
        arcanum.engine.action.Knowledge.endForecast(recorder, first)
        endEffects(recorder) { d, you -> d is Duration.UntilStep && d.step == first && untilStepMatches(recorder.state, d, you) }
        return passed
    }

    /** cr 32, CR 701.43a: whether [applied], a "doesn't untap" of one of the active player's permanents, is about this untap step: one lasting through a
     * player's next untap step (exert's "during your next untap step") holds only in that player's, not in that of one who controls it since. */
    private fun holdsInUntapStep(s: GameState, applied: arcanum.engine.view.AppliedMechanic): Boolean {
        val e = applied.effect?.let { s.effects[it] } ?: return true
        val d = e.duration as? Duration.ThroughNextStep ?: return true
        return d.step != TurnStep.Untap || whose(s, d.whose, e.controller, e.names, e.source)
    }

    // cr 53
    /** Whether [applied], a "doesn't untap", is about the next untap step of a player it names, not about its controller's each time. */
    private fun namesUntapStep(s: GameState, applied: arcanum.engine.view.AppliedMechanic): Boolean =
        (applied.effect?.let { s.effects[it] }?.duration as? Duration.ThroughNextStep)?.step == TurnStep.Untap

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
                val heldWhile = arcanum.engine.action.Phasing.heldWhile(s, snap.board, id)
                // m21: one that phased out indirectly phases in with its permanent, not by itself (CR 702.26g)
                if (o.phasedOut && due && !o.heldPhasedOut /* mh2 */ && !heldWhile && !o.phasedOutIndirectly &&
                    !arcanum.engine.resolution.Effects.cantPhaseIn(s, id) /* m21 */) {
                    if (cantPhaseIn) return@forEach
                    arcanum.engine.action.Phasing.unattachFromGone(recorder, id)
                    recorder.record(Change.Status(id, StatusFlag.PhasedOut, true, false, listOf(Meaning.PhasedIn)))
                    phasedIn += id
                    if (o.heldPhasedOutWhile != null) arcanum.engine.change.Changes.status(recorder.state, id, arcanum.engine.state.ObjectStatus.HeldPhasedOutWhile.KEY, null)?.let(recorder::record)
                    Changes.status(recorder.state, id, arcanum.engine.state.ObjectStatus.PhasedOutUnder.KEY, null)?.let(recorder::record)
                    arcanum.engine.action.Phasing.seenAs(recorder, id, null)
                } else if (!o.phasedOut && snap.board.controller(id) == active && hasPhasing(snap, id)) {
                    phasedOut += id
                }
            }
            // CR 702.26a: those with phasing phase out at the same time; m21: what is attached to them with them, indirectly (CR 702.26g-h)
            val indirect = arcanum.engine.action.Phasing.attachedTo(recorder.state, phasedOut)
            val seen = (phasedOut + indirect).associateWith { snap.snapshot(it) } // cr 67
            (phasedOut - indirect).forEach {
                recorder.record(Change.Status(it, StatusFlag.PhasedOut, false, true, listOf(Meaning.PhasedOut)))
                arcanum.engine.action.Phasing.phasedOutUnder(recorder, it, active)
                arcanum.engine.action.Phasing.seenAs(recorder, it, seen[it])
            }
            arcanum.engine.action.Phasing.phaseOutIndirectly(recorder, indirect, seen)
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
            // cr 54, CR 702.145c, f: what phased in with the wrong face up for day or night transforms at once
            DayNight.atOnce(act)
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
            // reaudit cr 01: "doesn't untap during its controller's untap step" doesn't hold another player's permanent in this one;
            // cr 53, CR 701.43a: "during your next untap step" (exert's) does, whoever controls the permanent by then
            after.view[id]?.mechanics.orEmpty().none { it.mechanic == Mechanic.CantBecomeUntapped ||
                it.mechanic == Mechanic.DoesntUntap && (own || namesUntapStep(recorder.state, it)) && holdsInUntapStep(recorder.state, it) }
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
        // cr 62, CR 502.3, 603.2c: they untap simultaneously, as one event
        recorder.countersTogether { recorder.tapsTogether { allowed.forEach { id ->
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
        } } }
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
    fun resumeUntap(recorder: Recorder, action: TurnAction.Untap, answer: Answer?): Progress {
        (untap(recorder, action.answers + listOfNotNull(answer)) as? Progress.Waiting)?.let { return it }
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
    fun resumeCleanup(recorder: Recorder, action: TurnAction.CleanupDiscard, answer: Answer?): Progress {
        if (answer != null && action.answers.isEmpty()) require(answer is Answer.Objects) { "Choose the cards to discard" }
        (cleanupDiscard(recorder, action.answers + listOfNotNull(answer)) as? Progress.Waiting)?.let { return it }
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
        endWithTurn(recorder)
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
        // ktk sweep: and what waits only until then ("at the beginning of the next turn's upkeep", CR 603.7b, 614.10a)
        recorder.state.delayedTriggers.values.toList().filter { it.createdTurn < s.turn.number }.forEach { t ->
            val players = Snapshot(recorder.state).evaluator(t.controller, t.source, t.names).players((t.duration as? Duration.UntilEndOfNextTurnOf ?: return@forEach).players)
            if (s.turn.active in players) recorder.record(Change.DelayedTriggerRemoved(t, listOf(Meaning.EffectEnded)))
        }
        // vow: "during that turn" ends as that extra turn does (CR 500.7)
        recorder.state.effects.values.toList().filter { e -> (e.duration as? Duration.DuringTurn)?.let { d ->
            (e.names[d.turn] as? arcanum.engine.state.NamedValue.Name)?.name == s.turn.extraTurnKey } == true && s.turn.extraTurnKey != null }
            .forEach { recorder.record(Change.EffectRemoved(it)) }
        endMarksOfTurn(recorder)
        return cleanupChecks(recorder) { Perform.checks(recorder) }
    }

    /** "Until end of turn" and "this turn" effects end (CR 514.2). */
    private fun endWithTurn(recorder: Recorder) = endEffects(recorder) { d, _ -> d == Duration.EndOfTurn || d is Duration.DuringPhase }

    /** The marks that last until the end of the turn (saddled, CR 702.171b) end. */
    private fun endMarksOfTurn(recorder: Recorder) {
        val s = recorder.state
        s.battlefield.forEach { id ->
            s.obj(id)?.marks.orEmpty().filter { arcanum.api.MarkClear.EndOfTurn in arcanum.api.MarkRules.of(it).clears }
                .forEach { recorder.record(Change.Status(id, StatusFlag.Marked(it), true, false)) }
        }
    }

    // cr 61
    /** The turn is over after phases that followed its cleanup step ([TurnState.pastEnding]): what was to last until the end of the turn and was made in them ends with
     * it (CR 611.2a). No other cleanup step comes, so damage stays (CR 120.6). */
    private fun endPastEnding(recorder: Recorder) {
        endWithTurn(recorder)
        endMarksOfTurn(recorder)
        recorder.state.players.toList().forEach { p ->
            val kept = p.manaPool.filter { it.keptUntil != Duration.EndOfTurn }
            if (kept.size < p.manaPool.size) recorder.record(Changes.manaPool(recorder.state, p.id, kept, listOf(Meaning.ManaEmptied)))
        }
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
    fun resumeCleanupChecks(recorder: Recorder, continuation: Continuation.StateBased, answer: Answer?): Progress {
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
