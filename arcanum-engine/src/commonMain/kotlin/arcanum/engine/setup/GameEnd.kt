package arcanum.engine.setup

import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mergedBelow
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Outcome
import arcanum.engine.Perform
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.action.PlannedEvent
import arcanum.engine.casting.Casting
import arcanum.engine.casting.Snapshot
import arcanum.engine.casting.madeSince
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.combat.Combat
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.TurnAction
import arcanum.engine.input.Input
import arcanum.engine.resolution.Resolution
import arcanum.engine.state.CombatState
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PriorityState
import arcanum.engine.trigger.Triggers
import arcanum.engine.turn.Priority
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How a game ended (CR 104.1). */
@Serializable
sealed interface GameResult {
    /** [winner] is the only player left (CR 104.2a). */
    @Serializable @SerialName("won") data class Won(val winner: PlayerId) : GameResult

    /** Every remaining player lost at once (CR 104.4a), or left together in a loop of mandatory actions (CR 104.4b,
     * [arcanum.engine.input.Input.MandatoryLoop]). */
    @Serializable @SerialName("draw") data object Draw : GameResult
}

/**
 * How the game ended, or null while it goes on: a game of two or more players ends when one player is left, who wins
 * (CR 104.2a), or when the last players lose at once, a draw (CR 104.4a). Worked out from who has lost, so undoing a
 * loss undoes the end. Once it is set, [arcanum.engine.Engine.options] are empty and [arcanum.engine.Engine.perform]
 * accepts nothing.
 */
val GameState.result: GameResult?
    get() {
        if (players.size < 2) return null
        val left = players.filterNot { it.lost }
        return when (left.size) {
            0 -> GameResult.Draw
            1 -> GameResult.Won(left.single().id)
            else -> null
        }
    }

/**
 * The end of a game (CR 104) and players leaving it (CR 800.4): conceding, a game that ended, and a player who lost in
 * a game that goes on.
 */
internal object GameEnd {
    fun over(s: GameState): Boolean = s.result != null

    /** The game ended (CR 104.1): nobody has priority any more; an open decision is dropped. What is still face down on the battlefield, the
     * Stack and in the command zone, and the foretold cards, are revealed to all players (cr 04, CR 708.9, 702.106e, 702.143f). */
    fun close(recorder: Recorder) {
        val s = recorder.state
        s.players.forEach { revealFaceDown(recorder, it.id) }
        if (s.pending != null) recorder.record(Changes.pending(s, null))
        if (s.priority.holder != null || s.priority.passes != 0) recorder.record(Changes.priority(s, PriorityState(null), emptyList()))
    }

    /**
     * [Input.Concede] (CR 104.3a): the player leaves the game at once and loses, at any time, also while a decision is
     * open. Their own open cast or activation is cancelled first (CR 601.2); a decision of the game's setup is asked
     * again without them; any other open decision stays open. If the game goes on, the player leaves it (CR 800.4a) and
     * the game continues: state-based actions, triggers and priority as after any action (CR 117.5).
     */
    fun concede(state: GameState, input: Input.Concede, prefs: arcanum.engine.Preferences = arcanum.engine.Preferences()): Outcome {
        val recorder = Recorder(state.deepCopy(), prefs = prefs)
        arcanum.engine.Perform.countInput(recorder)
        val s = recorder.state
        val player = input.player
        require(!s.player(player).lost) { "$player has left the game already" }
        val open = s.pending
        var keep = open
        if (open != null) {
            recorder.record(Changes.pending(s, null))
            val c = open.continuation
            if (c is Continuation.Announcing && c.player == player) {
                Casting.cancel(recorder, c, player)
                keep = null
            }
        }
        // jou fixes 3: what an open flow has done already and redoes with its answers is taken back first: it is redone without the player who leaves
        val undone = keep?.continuation?.let { c -> when (c) {
            is Continuation.Announcing -> c.made.takeLast(c.choices.paying?.kept ?: 0)
            is Continuation.Resolving -> c.kept
            else -> emptyList()
        } }.orEmpty()
        if (undone.isNotEmpty()) {
            undone.asReversed().forEach { recorder.record(Change.Reverted(it)) }
            keep = keep!!.copy(continuation = when (val c = keep.continuation) {
                is Continuation.Announcing -> c.copy(made = c.made.dropLast(undone.size))
                is Continuation.Resolving -> c.copy(kept = emptyList(), keptFrom = 0)
                else -> c
            })
        }
        val resolving = (keep?.continuation as? Continuation.Resolving)?.takeIf { it.left == null }?.let { s.stackItems[it.item] }
        val from = recorder.changes.size
        concedes(recorder, player)
        if (over(s)) {
            close(recorder)
            return Outcome(recorder.changes.toList(), null)
        }
        keep = when (val c = keep?.continuation) {
            // cr 94: taking the cast back takes this back first (the changes come off last first), so it is among what the cast made
            is Continuation.Announcing -> keep.copy(continuation = c.copy(made = c.made + recorder.madeSince(from), left = c.left + player))
            // cr 94, CR 608.2m, 800.4a: what has started to resolve and leaves the Stack with them resolves fully, as it last existed there
            is Continuation.Resolving -> if (resolving == null || resolving.id in s.stackItems) keep else keep.copy(continuation = c.copy(left = resolving))
            else -> keep
        }
        val setup = keep?.continuation as? Continuation.Setup
        val skip = (keep?.continuation as? Continuation.TurnBased)?.action as? arcanum.engine.decision.TurnAction.Skip
        val progress: Progress = when {
            setup != null -> Setup.run(recorder, setup.stage, setup.options, emptyList())
            // CR 800.4f: another player's cast asked them to pay part of it (assist): their part isn't paid; the cast goes on with
            // its next question (the caster paying the rest), asked anew, so a payment is never handed to another player
            // cr 71: also when the caster is paying the rest already: they are to pay their part now too
            // cr 94: so does any other cast, with what there is now to choose from
            keep?.continuation is Continuation.Announcing -> sameQuestion(Casting.goOn(recorder, keep.continuation as Continuation.Announcing), keep)
            // ktk fixes: which effect skips a turn or step: the player who left takes none, and their effects are gone (CR 800.4a), so asked anew
            skip != null -> arcanum.engine.turn.Steps.resumeSkip(recorder, skip, null)
            // cr 49, CR 800.4a: a flow that is redone from the answers given so far is redone at once without the player who left: it asks what is
            // still to be decided, by whom and among what there is now; what others answered stands
            keep != null && stillOpen(s, keep.continuation) && redone(keep.continuation) -> {
                untilReturns(recorder)
                val c = answered(keep.continuation, given(state, open!!.continuation, prefs))
                sameQuestion(Perform.resume(recorder, c, null), keep)
            }
            keep != null && stillOpen(s, keep.continuation) -> {
                // CR 800.4g, h: their open decision goes to whoever decides it now
                val d = keep.decision
                val asked = when (val r = LeftPlayers.redirect(s, d)) {
                    is LeftPlayers.Redirect.To -> keep.copy(decision = LeftPlayers.reassigned(d, d.id, r.player))
                    is LeftPlayers.Redirect.ChosenBy -> keep.copy(decision = arcanum.engine.decision.Decision.ChoosePlayer(d.id, r.chooser, d.source, r.options))
                    else -> keep
                }
                recorder.record(Changes.pending(s, asked))
                return Outcome(recorder.changes.toList(), asked)
            }
            else -> Progress.Done
        }
        val final = if (progress is Progress.Done) Perform.afterAction(recorder) else progress
        if (over(s)) {
            close(recorder)
            return Outcome(recorder.changes.toList(), null)
        }
        val waiting = (final as? Progress.Waiting)?.pending
        if (waiting != null) recorder.record(Changes.pending(s, waiting))
        return Outcome(recorder.changes.toList(), waiting)
    }

    // cr 94
    /** [player] concedes the game, loses it and, if it goes on, leaves it (CR 104.3a, 800.4a). */
    fun concedes(recorder: Recorder, player: PlayerId) {
        recorder.record(Change.Happened(GameEvent.Conceded(player)))
        recorder.record(Change.Lost(player, null, LossReason.Conceded))
        if (!over(recorder.state)) leave(recorder, player)
    }

    /** [now], what a flow asks as it is asked anew after a player left: the same question as [before] is the same decision. */
    private fun sameQuestion(now: Progress, before: arcanum.engine.Pending): Progress {
        val asks = (now as? Progress.Waiting)?.pending ?: return now
        return if (LeftPlayers.reassigned(asks.decision, before.decision.id, asks.decision.player) != before.decision) now
            else Progress.Waiting(asks.copy(decision = before.decision))
    }

    /**
     * [Input.AgreedResult]: the players still in the game end it as they agreed, at once (CR 104.1). An open decision is
     * dropped, an open cast or activation cancelled first (CR 601.2). A draw: every remaining player leaves together
     * (CR 104.4i, 104.4a); a win: every other remaining player concedes (CR 104.3a), so the winner is the only one left
     * (CR 104.2a).
     */
    fun agree(state: GameState, input: Input.AgreedResult, prefs: arcanum.engine.Preferences = arcanum.engine.Preferences()): Outcome {
        val recorder = Recorder(state.deepCopy(), prefs = prefs)
        arcanum.engine.Perform.countInput(recorder)
        val s = recorder.state
        require(s.players.size >= 2) { "A game of one player has no result to agree on" }
        val left = s.players.filterNot { it.lost }.map { it.id }
        val result = input.result
        if (result is GameResult.Won) require(result.winner in left) { "${result.winner} isn't in the game" }
        s.pending?.let { open ->
            recorder.record(Changes.pending(s, null))
            (open.continuation as? Continuation.Announcing)?.let { Casting.cancel(recorder, it, it.player) }
        }
        recorder.record(Change.Happened(GameEvent.ResultAgreed(result)))
        val leaving = if (result is GameResult.Won) left - result.winner else left
        leaving.forEach { player ->
            if (result is GameResult.Won) recorder.record(Change.Happened(GameEvent.Conceded(player)))
            recorder.record(Change.Lost(player, null, LossReason.Agreed))
        }
        close(recorder)
        return Outcome(recorder.changes.toList(), null)
    }

    // cr 49
    /** Whether [c] keeps the answers given so far and is redone from its start with them (D29), or can assign what is left anew. */
    private fun redone(c: Continuation): Boolean = when (c) {
        is Continuation.Resolving, is Continuation.PlacingTriggers, is Continuation.StateBased, is Continuation.TurnBased, is Continuation.Event -> true
        is Continuation.Announcing, is Continuation.Setup, is Continuation.Loop -> false
    }

    /** The questions the flow [c], waiting in [state], has asked and their answers: it is redone there once more to see them. */
    private fun given(state: GameState, c: Continuation, prefs: arcanum.engine.Preferences): List<Answer> {
        val answers = when (c) {
            is Continuation.Resolving -> c.answers
            is Continuation.PlacingTriggers -> c.answers
            is Continuation.StateBased -> c.answers
            is Continuation.Event -> c.answers
            is Continuation.TurnBased -> when (val a = c.action) {
                is TurnAction.CleanupDiscard -> a.answers
                is TurnAction.Untap -> a.answers
                is TurnAction.UnspentMana -> a.answers
                is TurnAction.CombatDamage, is TurnAction.Skip -> emptyList()
            }
            is Continuation.Announcing, is Continuation.Setup, is Continuation.Loop -> emptyList()
        }
        if (answers.isEmpty()) return emptyList()
        val asked = mutableListOf<Answer.Given>()
        val before = Recorder(state.deepCopy(), prefs = prefs)
        before.record(Changes.pending(before.state, null))
        before.asked = asked
        Perform.resume(before, c, null)
        return asked
    }

    /** [c] with the answers [given]. */
    private fun answered(c: Continuation, given: List<Answer>): Continuation = when (c) {
        is Continuation.Resolving -> c.copy(answers = given)
        is Continuation.PlacingTriggers -> c.copy(answers = given)
        is Continuation.StateBased -> c.copy(answers = given)
        is Continuation.Event -> c.copy(answers = given)
        is Continuation.TurnBased -> when (val a = c.action) {
            is TurnAction.CleanupDiscard -> c.copy(action = a.copy(answers = given))
            is TurnAction.Untap -> c.copy(action = a.copy(answers = given))
            is TurnAction.UnspentMana -> c.copy(action = a.copy(answers = given))
            is TurnAction.CombatDamage, is TurnAction.Skip -> c
        }
        is Continuation.Announcing, is Continuation.Setup, is Continuation.Loop -> c
    }

    /** CR 610.3: what was exiled "until" something of the player who left did so returns at once, before what is waiting goes on. One that asks
     * something as it enters returns as the flow goes on ([Resolution.run], [arcanum.engine.trigger.Triggers.place]). */
    private fun untilReturns(recorder: Recorder) {
        if (recorder.state.triggered.none { it.oneShot }) return
        val mark = recorder.changes.size
        try {
            Triggers.runOneShots(Act(recorder, Asker.NONE))
        } catch (n: NeedDecision) {
            recorder.rollback(mark)
        }
    }

    /** An open flow can go on unless the player who left was declaring attackers or blockers (paying for them) or saying which effect they play a land with.
     * What is resolving goes on without its Stack item (CR 608.2m). */
    private fun stillOpen(s: GameState, c: Continuation): Boolean = when (c) {
        is Continuation.Event -> (c.planned as? PlannedEvent.DeclareAttackers ?: c.planned as? PlannedEvent.DeclareBlockers ?: c.planned as? PlannedEvent.PlayLand)
            ?.let { !s.player(it.controller).lost } ?: true
        else -> true
    }

    /**
     * Players who lost in a game that goes on leave it (CR 800.4a): checked with the state-based actions. One who left already may be left
     * controlling an object as the effect giving another player control of it ends: it is exiled (CR 800.4c), and nothing else of leaving
     * happens again.
     */
    fun leaveLost(recorder: Recorder) {
        val s = recorder.state
        if (over(s)) return
        s.players.filter { it.lost && inGame(s, it.id) }.map { it.id }.forEach { p ->
            if (s.priority.holder == p || owned(s, p).isNotEmpty()) leave(recorder, p)
            // cr 49, CR 800.4c, 514.3a: that exile is no state-based action, so on its own it gives nobody priority in the cleanup step
            else recorder.besides { endWhatIsTheirs(recorder, p) }
        }
    }

    private fun owned(s: GameState, p: PlayerId): List<ObjectId> = s.objects.values.filter { it.owner == p && it.zone != Zone.Outside }.map { it.id }

    private fun inGame(s: GameState, p: PlayerId): Boolean =
        s.priority.holder == p || owned(s, p).isNotEmpty() || s.stackItems.values.any { it.id is ObjectId.StackItem && it.controller == p } ||
            s.triggered.any { it.controller == p && !it.oneShot } || s.delayedTriggers.values.any { it.controller == p && !it.oneShot } ||
            Snapshot(s).let { snap -> givingControl(snap, p).isNotEmpty() || controlled(snap, p).isNotEmpty() }

    /** The permanents and the spells that are cards [p] controls. cr 42, CR 112.2, 800.4a: not a spell another player gained control of, though [p] cast it.
     * (Abilities and copies of spells are gone with the player who put them on the Stack, whoever controls them: a copy is theirs, CR 707.10.) */
    private fun controlled(snap: Snapshot, p: PlayerId): List<ObjectId> =
        (snap.state.battlefield + snap.state.stack.filter { it is ObjectId.Card }).filter { snap.board.controller(it) == p }

    /** The effects that give [p] control of objects, whoever made them (CR 800.4a). */
    private fun givingControl(snap: Snapshot, p: PlayerId): List<EffectObject> = snap.state.effects.values.filter { e ->
        e.mechanics.any { m -> m is Mechanic.ControlledBy && p in snap.evaluator(e.controller, self = e.source, names = e.names).players(m.players) }
    }

    /**
     * [player] leaves the game (CR 800.4a): effects giving them control end, whoever made them, and those they made giving others control go
     * on; every object they own leaves the game (to outside the game; their tokens then cease to exist, CR 704.5d); their abilities and
     * copies on the Stack cease to exist; what they still control is exiled. Their waiting and delayed triggers are dropped (CR 800.4d), but
     * not the second one-shot effect of an "until" (CR 610.3): it is no triggered ability, and what they exiled "until" something of theirs
     * left returns. Priority they held passes to the next player (CR 800.4a); passes made so far keep counting, theirs aside. An active
     * player's turn goes on without them (CR 800.4j). The initiative they had passes on (CR 727.4); their face-down permanents, spells and
     * conspiracies and their foretold cards are revealed (CR 708.9, 702.106e, 702.143f).
     */
    fun leave(recorder: Recorder, player: PlayerId) {
        endWhatIsTheirs(recorder, player)
        val s = recorder.state
        val p = s.priority
        val holder = p.holder ?: return
        val after = if (holder == player) {
            // The players who passed before them still passed in succession, short of everyone left
            PriorityState(Priority.nextPlayer(s, player), p.passes.coerceAtMost(s.playersFrom(holder).size - 1))
        } else {
            p.copy(passes = p.passes - if (player in passedBefore(s, holder, p.passes, player)) 1 else 0)
        }
        if (after != p) recorder.record(Changes.priority(s, after, if (after.holder != holder) listOf(Meaning.PriorityGranted) else emptyList()))
    }

    /** [leave] but for the priority: what [player], who has lost, has in the game leaves it or ends. */
    private fun endWhatIsTheirs(recorder: Recorder, player: PlayerId) {
        val s = recorder.state
        // cr 94, CR 800.4a, 603.10a: what they own leaves as the effects giving them control end, so what looks back at it sees the game before either
        // (as long as those who are leaving still controlled it: nothing is controlled by a player who has lost, CR 800.4b)
        val before = s.deepCopy().also { then -> s.players.filter { it.lost && (it.id == player || inGame(s, it.id)) }.forEach { then.apply(Change.Lost(it.id, it.loss, null)) } }
        givingControl(Snapshot(s), player).forEach { recorder.record(Change.EffectRemoved(it)) }
        s.delayedTriggers.values.filter { it.controller == player && !it.oneShot }
            .forEach { recorder.record(Change.DelayedTriggerRemoved(it, listOf(Meaning.EffectEnded))) }
        passDesignations(recorder, player)
        // Their abilities and copies of spells on the Stack cease to exist
        s.stack.filter { it is ObjectId.StackItem && s.stackItems[it]?.controller == player }.reversed().forEach { id ->
            recorder.record(Change.StackItemRemoved(s.stackItems.getValue(id), s.stack.indexOf(id)))
        }
        // CR 708.9: their face-down permanents and spells are revealed to all players; CR 702.106e: so are their face-down
        // conspiracies in the command zone; cr 36, CR 702.143f: and their foretold cards
        revealFaceDown(recorder, player)
        // Every object they own leaves the game
        val owned = owned(s, player)
        removeSpells(recorder, owned)
        if (owned.isNotEmpty()) recorder.record(seenIn(Recorder(before), Changes.move(s, owned, Zone.Outside)), justBefore = before)
        // What they still control is exiled
        val controlled = controlled(Snapshot(s), player)
        removeSpells(recorder, controlled)
        if (controlled.isNotEmpty()) recorder.record(seenIn(recorder, Changes.move(s, controlled, Zone.Exile)))
        // cr 44, CR 701.3d, 702.103f: what was bestowed on those is a creature again at once
        arcanum.engine.sba.StateBasedActions.Bestow.hostsLeft(recorder, owned + controlled)
        // CR 800.4d: their triggered abilities aren't put on the Stack
        val triggers = s.triggered.filter { it.controller != player || it.oneShot }
        if (triggers.size != s.triggered.size) recorder.record(Change.TriggersWaiting(s.triggered.toList(), triggers))
        // Combat goes on without what left
        s.combat?.let { c ->
            val after = c.copy(
                attackers = c.attackers.filter { s.obj(it.id) != null },
                blockers = c.blockers.filter { s.obj(it.id) != null }.map { b -> b.copy(attackers = b.attackers.filter { s.obj(it) != null }) },
                firstStrikers = c.firstStrikers?.filter { s.obj(it) != null },
            )
            if (after != c) recorder.record(Change.Combat(c, after))
        }
        Combat.defenderLeft(recorder)
        // CR 800.4j: an active player who left declares no attackers
        if (s.turn.active == player && s.turn.step == TurnStep.DeclareAttackers && !s.attackersDeclared) {
            recorder.record(Change.Combat(s.combat, s.combat?.copy(undeclared = false) ?: CombatState(), listOf(Meaning.AttackersDeclared)))
        }
    }

    // cr 94
    /** [change] with what each permanent and spell it moves was in the game of [then], its controller too (CR 608.2h). */
    private fun seenIn(then: Recorder, change: Change.ZoneChange): Change.ZoneChange {
        val act = Act(then, Asker.NONE)
        return change.copy(moves = change.moves.map { m -> if (m.from == Zone.Battlefield || m.from == Zone.Stack) m.copy(seen = act.snapshot(m.before.id)) else m })
    }

    /** [owner]'s face-down permanents, spells and conspiracies, and foretold cards still face down in exile, are revealed to all players (CR 708.9,
     * 702.106e, 702.143f). */
    private fun revealFaceDown(recorder: Recorder, owner: PlayerId) {
        // ktk fixes 3, CR 708.9: the face-down components of merged permanents too, under a face-up card as well
        val faceDown = recorder.state.objects.values.filter { (it.zone == Zone.Battlefield ||
            it.zone == Zone.Stack || it.zone == Zone.Command || it.zone == Zone.Exile && arcanum.api.ObjectMark.Foretold in it.marks) }
            .flatMap { o -> val theirs = (o.mergedAbove + o.mergedBelow).associate { it.id to it.owner }
                o.faceDownCards.filter { (theirs[it] ?: o.owner) == owner } }
        if (faceDown.isNotEmpty()) recorder.record(Change.Happened(GameEvent.Revealed(owner, faceDown)))
    }

    /** CR 726.4, 727.4: when [player], leaving, is the monarch or has the initiative, the active player becomes the monarch or takes the
     * initiative at the same time; if the active player is leaving too or has left, the next player in turn order after them does. Taking the
     * initiative is a [GameEvent.TookInitiative] (its venture into Undercity triggers, CR 727.2). */
    private fun passDesignations(recorder: Recorder, player: PlayerId) {
        for (designation in listOf(arcanum.api.Designation.Monarch, arcanum.api.Designation.Initiative)) {
            val s = recorder.state
            if (designation !in s.player(player).designations) continue
            recorder.record(arcanum.engine.change.Changes.designation(player, designation, false))
            // cr 20, CR 800.4j: the next player in turn order is counted from the active player, who is leaving or gone
            val next = s.turn.active.takeIf { it != player && !s.player(it).lost } ?: Priority.nextPlayer(s, s.turn.active)
            if (next == player) continue
            recorder.record(arcanum.engine.change.Changes.designation(next, designation, true))
            if (designation == arcanum.api.Designation.Initiative) recorder.record(Change.Happened(GameEvent.TookInitiative(next)))
        }
    }

    /** The [passes] players who passed in succession before [holder], counted among the players still in the game and
     * [leaving] (CR 117.3d). */
    private fun passedBefore(s: GameState, holder: PlayerId, passes: Int, leaving: PlayerId): List<PlayerId> {
        val ids = s.players.filter { !it.lost || it.id == leaving }.map { it.id }
        val at = ids.indexOf(holder)
        if (at < 0 || ids.isEmpty()) return emptyList()
        return (1..passes.coerceAtMost(ids.size - 1)).map { ids[((at - it) % ids.size + ids.size) % ids.size] }
    }

    /** Spells among [ids] stop being on the Stack as their cards leave it. */
    private fun removeSpells(recorder: Recorder, ids: List<ObjectId>) {
        ids.filter { recorder.state.obj(it)?.zone == Zone.Stack }.forEach { id ->
            recorder.state.stackItems[id]?.let { recorder.record(Change.StackItemRemoved(it, null)) }
        }
    }
}
