package org.asyncttwiz.protocol.game

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.change.Change
import arcanum.engine.Host
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId

/**
 * Where a player's playback stops next (I-D56 §7): the first point after their local head where it would stop, worked
 * out with their response mode. Where playback stops and what notifications name come from their local head and
 * this; nothing about the line beyond it. Whose move it is (the game list, the move pill and bar colours, notifications
 * and reminders) is [waitsFor]: the player the game really waits for (TRN-058, I-D57).
 */
object NextStop {
    /** The stop at event [at] (the point the table is live at); [event]: the assumed input about the player that waits
     * there for their answer, null for a real wait at the head. */
    data class Stop(val at: String, val event: String?)

    /**
     * [player]'s next stop: [model] is the state at their local head [localHead] (used up), [after] the main line's
     * events after it. Playback stops at an assumed input about them where [mode] stops (assumed blocks and keeps
     * always), at the game's result until their OK stands on it (it can't be final without it, TRN-065: so it is their
     * move and they are told and reminded), and at the head when the game waits for them there (in the opening also their
     * own mulligan declared alongside the other player's, TRN-027).
     */
    fun of(model: GameModel, localHead: String, after: List<GameEvent>, player: PlayerId, mode: ResponseMode): Stop? {
        var at = localHead
        for (event in after) {
            val step = event.assumed
            val input = step?.input
            // Macros (owner 2026-12-23): another player's repeat always stops the player at its first point of theirs, where they
            // are told of it; the points after it aren't named here: whoever has got past the first is at the table, and up to
            // 200 rounds of them would be worked out again after every event
            if (input != null && step.assumedBy != player && aboutPlayer(model.engine, input, step.assumedBy, player) &&
                (event.macro?.first ?: stopsAt(model.engine, input, player, Stops.mode(model.engine, player, mode)))) return Stop(at, event.id)
            model.apply(event)
            at = event.id
            if (Engine.result(model.engine) != null && player !in model.table.resultOks) return Stop(at, null)
        }
        if (Engine.result(model.engine) != null) return if (player in model.table.resultOks) null else Stop(at, null)
        return if (Attention.of(model.engine) == player || declares(model.engine, player)) Stop(at, null) else null
    }

    /**
     * Whether the game waits for [player] (I-D57, async-play.md §24), with [stop] their next stop: the game can't go on
     * without them, so it is their move (TRN-058: listed and shown as theirs), they are told "Your move" and reminded.
     * (The server also gives the move to the other player than the asker of an open undo request or result suggestion.) That is when [head] (the main line's head) is their
     * decision (their turn's stops, a choice only they make, an information-rule stop, a wait instead of an assumption,
     * or the other player's line running out without them: all leave the head at their decision), their opening
     * declaration, or the game's result they haven't pressed OK on. Not while the other player is still playing on
     * assumptions about them (the head is then the other player's), however the head came about (play, branch, rewind).
     */
    fun waitsFor(head: GameState, player: PlayerId, stop: Stop?): Boolean =
        stop != null && (Engine.result(head) != null || Attention.of(head) == player || declares(head, player))

    /** Whether [player] may declare their opening mulligan (or bottom choice) on [state] while the other player's is
     * the open decision (simultaneous mulligans, I-D54 §8): their move too. */
    fun declares(state: GameState, player: PlayerId): Boolean =
        state.turn.number == 0 && state.pending != null && Engine.options(state, player, EnginePreferences.of(state)).any { it is Input.SetupAnswer && it.player == player }

    private fun aboutPlayer(state: GameState, input: Input, assumer: PlayerId?, player: PlayerId): Boolean =
        (WhoActs.playerOf(state, input) ?: state.players.firstOrNull { it.id != assumer }?.id) == player

    /**
     * Whether [player]'s playback stops at their assumed [input] on [state] in [mode] (I-D56 §7): assumed blocks and
     * keeps always; their remembered answer (Autoplay) only in Control; an assumed pass with Full control always, with Normal at their pauses, with Auto-skip at the pauses
     * where they could respond, judged with their own cards (their device's judgement: "Skip when I have no choice" on).
     */
    fun stopsAt(state: GameState, input: Input, player: PlayerId, mode: ResponseMode): Boolean {
        // Autoplay (owner 2026-12-06, HIS-095): the player's remembered answer to a "you may" or the order of their triggers, given
        // by the other player's device: a stop only in Control, where they may answer otherwise
        if (input is Input.Answer && state.pending?.decision?.let { d -> d.id == input.decision && (d is arcanum.engine.decision.Decision.May ||
                d is arcanum.engine.decision.Decision.OrderTriggers) } == true) return mode == ResponseMode.FullControl
        if (input !is Input.PassPriority) return true
        return when (mode) {
            ResponseMode.FullControl -> true
            ResponseMode.Normal -> Stops.pause(state, player)
            ResponseMode.AutoSkip -> Stops.pause(state, player) && !passesWithOwnCards(state, player)
        }
    }

    /** Whether [player]'s own device passes for them on [state] under Auto-skip: [Host.shouldPassFor] with their
     * "Skip when I have no choice" on (the shared state keeps it off). */
    fun passesWithOwnCards(state: GameState, player: PlayerId): Boolean = Host.passCheck(state, player, EnginePreferences.of(state)).ownSkipOn
}

/**
 * Macros (owner, 2026-12-23): the player another player's repeat is shown to goes back inside it without asking anybody, to
 * find the place they want to respond at. Only their own view (their local head) goes back; the main line stays as it is, so
 * the repeat waits for them there again. Free while everything they go back over is other players' repeats and table-only
 * events: once the player acted themselves, or saw anything else another player did after the repeat, the Undo rules apply as
 * ever ([Rewind]). One rule for the server and the device.
 */
object StepBack {
    /** Whether [player] may go back over [event] ([StepBack]): another player's repeat's, or one with no input of a player's in it (table-only, with the
     * reorder of a new line it may start). */
    fun passes(event: GameEvent, player: PlayerId): Boolean =
        event.engine?.steps.orEmpty().none { it.input != null } || event.macro != null && event.author != player.value

    /** Why [player]'s view can't go back over [between] (the main line's events after the point, up to their local head), or
     * null when it can: naming the event in the way, for the logs. */
    fun refusal(between: List<GameEvent>, player: PlayerId): String? = when {
        between.isEmpty() -> "nothing after it was shown"
        between.none { it.macro != null } -> "no repeat of another player's after it"
        else -> between.lastOrNull { !passes(it, player) }?.let { "${it.id.take(8)} by ${it.author.take(8)} " +
            "(${it.engine?.steps?.firstNotNullOfOrNull { s -> s.input }?.toString()?.substringBefore('(')}) isn't part of another player's repeat" }
    }

    /** The event another player's repeat began after that [player], shown the main line up to [own], may still go back to: their local head is in it, or
     * just past it; null when there is none. A device opening the game is given the line from there. */
    fun start(history: GameHistory, own: String, player: PlayerId): String? {
        val depth = history.store.node(own)?.depth ?: return null
        val mark = history.store.ancestors(own, (depth - GameDevice.KEPT_EVENTS).coerceAtLeast(0)).asSequence().map { it.event }
            .takeWhile { passes(it, player) }.firstNotNullOfOrNull { it.macro } ?: return null
        return mark.run.takeIf { run -> MainLine.after(history, own, run)?.let { refusal(it, player) == null } == true }
    }

    /** What of [player]'s own stands on [table], as the changes taking it back: their OK on the result (TRN-137, HIS-200), their open
     * suggestion of one (TRN-046). Either could end the game while they look at the repeat again, so it goes with the step back: their
     * device takes it back first, and the server refuses a step back while it stands. */
    fun standing(table: TableState, player: PlayerId): List<TableChange> = listOfNotNull(
        TableChange.ResultOk(player, false).takeIf { player in table.resultOks },
        table.suggestion?.takeIf { it.by == player }?.let { TableChange.Suggestion(it, null) })

    /** Whether a report of how far a player was shown ([org.asyncttwiz.protocol.GameAction.EngineSeen]), made while their device knew
     * their local head at [from], is from before they went back: their local head [own] lies before it on the line. */
    fun outdated(history: GameHistory, from: String?, own: String): Boolean =
        from != null && from != own && MainLine.after(history, from, own) != null

    /** How many of [shown]'s last events ([shown]: the main line up to [player]'s local head) they may go back over; 0 when no
     * repeat of another player's is among them. A device keeps these events, and the server sends them. */
    fun reach(shown: List<GameEvent>, player: PlayerId): Int {
        val barred = shown.indexOfLast { !passes(it, player) }
        val first = (barred + 1 until shown.size).firstOrNull { shown[it].macro != null } ?: return 0
        return shown.size - first
    }
}

/**
 * Undo and rewinds (I-D56 §10): taking the main line back to a target is free unless something after it is another
 * player's real input (anything but a pass: their passes never count, whether they tapped them, their device made them or
 * they were assumed and confirmed; owner problem report VXSGKH) other than their table-only events the undo rule lets
 * stand, or showed the player something new; otherwise it needs the other player's approval (an undo request). Every
 * rewind deletes the events after the target and starts a new line (§9). With the game setting "Undo past the other player's
 * passes needs a request" (LOB-135, owner 2026-11-19, N15) their passes count as their real input too.
 */
object Rewind {
    /** Whether a rewind needs a request: [reason] (null: free), with [why], a compact account of the events after the
     * target (whose, which counted and why) for the logs; [at]: the event after the target that makes it a request (HIS-107:
     * the Undo dialog names it), null when free. */
    data class Verdict(val reason: String?, val why: String, val at: GameEvent? = null)

    /**
     * Why rewinding to the point after [target] needs the other player's approval, or null when it is free: [model] is
     * the state at [target] (used up), [after] the main line's events after it, [others] the other players' local
     * heads. With [passes] (the game setting "Undo past the other player's passes needs a request", LOB-135) the other
     * players' passes count as their real input.
     */
    fun requestNeeded(model: GameModel, target: String, after: List<GameEvent>, player: PlayerId, others: List<String>,
        passes: Boolean = false, own: String? = null): String? =
        judge(model, target, after, player, others, passes, own).reason

    /**
     * [requestNeeded] with its account ([Verdict.why]). A rewind of [player]'s inside their opening to before the other
     * player's assumed keep about them ([reapplies]) is judged by the events before that keep alone: the other player's line
     * after it isn't taken back but made again on the point the rewind lands on (HIS-115).
     */
    fun judge(model: GameModel, target: String, after: List<GameEvent>, player: PlayerId, others: List<String>,
        passes: Boolean = false, own: String? = null): Verdict {
        val at = if (model.engine.turn.number == 0) reapplies(model.copy(), after, player) else null
        if (at == null) return judgeAll(model, target, after, player, others, passes, own)
        val before = after.take(at)
        val ids = before.map { it.id }.toSet()
        // A local head on the line made again has seen everything before it
        val seen = others.map { if (it == target || it in ids) it else before.last().id }
        val verdict = judgeAll(model, target, before, player, seen, passes, own)
        return Verdict(verdict.reason, at = verdict.at, why = verdict.why + "; the other player's line of ${after.size - at} event(s) after ${before.last().id.take(8)} " +
            "rests on their assumed keep about you: made again, not taken back (HIS-115)")
    }

    /**
     * HIS-115 (first turn during mulligans §3.6): whether [player]'s rewind to the point [model] is at (used up) re-applies
     * the other player's line instead of taking it back: the index in [after] of the other player's assumed opening answer
     * about [player] (their assumed keep, or its stand-in bottom choice, [Reapply.opening]) that the line rests on, when only
     * [player]'s own events and other players' table-only events come before it (so the other player's own opening, their
     * keep included, isn't taken back) and at least one does; else null: an ordinary rewind.
     */
    fun reapplies(model: GameModel, after: List<GameEvent>, player: PlayerId): Int? {
        if (model.engine.turn.number != 0) return null
        for ((i, event) in after.withIndex()) {
            val by = event.assumed?.assumedBy
            if (by != null) return i.takeIf { i > 0 && by != player && Reapply.opening(event, model.engine) }
            if (event.engine != null && event.author != player.value) return null
            model.apply(event)
        }
        return null
    }

    /**
     * HIS-115: what a rewind of [player]'s to [target] that [reapplies] (at [at]) adds: the other players' table-only events
     * before the assumed keep that may stand ([again], the first starting the new [line]), then the other player's line
     * from the assumed keep made again on top of them ([Reapply.run]: the assumed keep for the opening as it is there, then
     * each event while it comes out the same; the first event made starts [line] when [again] added none). [model] is the
     * state at [target] (used up: it ends as the state after the last event made); [after] the main line's events after
     * [target]. [reshuffle]: the new line reshuffles the libraries (the game's "Reshuffle libraries on undo", HIS-042).
     */
    fun reapply(model: GameModel, target: String, after: List<GameEvent>, at: Int, player: PlayerId, line: Int, ids: () -> String,
        dropped: (GameEvent, String) -> Unit = { _, _ -> }, reshuffle: Boolean = true, added: (GameEvent) -> Unit = {}): Reapplied {
        val before = after.take(at)
        val old = after.drop(at)
        // The state the old line rests on (its base P)
        val oldBase = model.copy().also { m -> before.forEach(m::apply) }
        val standing = again(model, target, before, player, line, ids, dropped, reshuffle, added)
        val base = standing.lastOrNull()?.id ?: target
        val atBase = model.copy()
        val assumer = checkNotNull(old.first().assumed?.assumedBy) { "No assumption at ${old.first().id}" }
        val result = Reapply.run(oldBase, model, base, old, assumer, ids, line = line.takeIf { standing.isEmpty() }, reshuffle = reshuffle)
        return Reapplied(standing, result, base, atBase)
    }

    /** What [reapply] added: [standing] (the other players' table-only events made again first), then [reapply]'s events
     * after [base] (the last of [standing], or the target); [atBase] is the state at [base]. */
    class Reapplied(val standing: List<GameEvent>, val reapply: Reapply.Result, val base: String, val atBase: GameModel)

    private fun judgeAll(model: GameModel, target: String, after: List<GameEvent>, player: PlayerId, others: List<String>,
        passes: Boolean, own: String?): Verdict {
        // The index in [after] of the last event another player has seen (−1: none)
        val seen = others.maxOfOrNull { head -> if (head == target) -1 else after.indexOfFirst { it.id == head } } ?: -1
        // The index in [after] of the player's own local head (−1: at or before the target; unknown: everything confirmed)
        val mine = if (own == null) after.size else if (own == target) -1 else after.indexOfFirst { it.id == own }
        val undone = mutableListOf<GameEvent>()
        var ownCount = 0
        var assumedPasses = 0
        var othersPasses = 0
        var kept = 0
        var yoursAssumed = 0
        var aboutYou = 0
        fun counts() = "yours $ownCount (your assumed passes for them $assumedPasses, your passes they assumed for you $yoursAssumed), " +
            "their unconfirmed assumptions about you $aboutYou, others' passes $othersPasses " +
            "(${if (passes) "counted: the game's setting" else "never counted"}), others' table-only kept $kept"
        fun request(reason: String, event: GameEvent, what: String) = Verdict(reason, at = event, why =
            "request ($reason) at ${event.id.take(8)} by ${event.author.take(8)}: $what; ${after.size} event(s) after ${target.take(8)}, before it ${counts()}")
        for ((i, event) in after.withIndex()) {
            val engine = event.engine
            if (event.author != player.value) {
                if (engine == null) {
                    if (undone.any { Concerns.of(it).blockedBy(Concerns.of(event)) })
                        return request("otherPlayersAction", event, "their table-only event on what the undo takes back")
                    model.apply(event)
                    kept++
                    continue
                }
                // HIS-202 (owner 2026-12-05, Q C): their assumption about your own decision (your blocks, your keep) that you
                // haven't confirmed is yours to answer: it never counts as their input
                val about = event.assumed?.input?.takeIf { it !is Input.PassPriority }?.let { WhoActs.playerOf(model.engine, it) }
                if (about == player && i > mine) {
                    aboutYou++
                    // What their device made after the guess in the same event is judged as ever
                    val first = engine.steps.indexOfFirst { it.input != null }
                    val after = engine.steps.drop(first + 1)
                    if (after.any { it.input != null }) {
                        val state = model.engine.deepCopy()
                        engine.steps.take(first + 1).forEach { step -> step.changes.forEach { state.apply(it) } }
                        othersInput(state, EnginePart(engine.timestampBefore, after), player)?.let {
                            return request("otherPlayersInput", event, "their ${it.toString().substringBefore('(')} after their guess about you")
                        }
                        if (passes && after.any { (it.input as? Input.PassPriority)?.player.let { p -> p != null && p != player } })
                            return request("otherPlayersPass", event, "their pass after their guess about you (the game's setting: passes need a request)")
                    }
                }
                // Owner problem report VXSGKH: their passes (tapped, by their device, assumed and confirmed) never count
                else if (othersInput(model.engine, engine, player) != null) {
                    val input = othersInput(model.engine, engine, player)
                    return request("otherPlayersInput", event, "their ${input.toString().substringBefore('(')}")
                }
                // HIS-232: their assumption of your own pass (every pass in it yours) is your pass, not theirs
                else if (engine.steps.mapNotNull { it.input }.all { it is Input.PassPriority && it.player == player }) {
                    ownCount++
                    yoursAssumed++
                } else {
                    // N15 (owner 2026-11-19): unless the game's setting counts them as their input (LOB-135)
                    if (passes) return request("otherPlayersPass", event, "their pass (the game's setting: passes need a request)")
                    othersPasses++
                }
            } else {
                // Your assumption of another player's real input (a block, a keep) is theirs once they have seen it
                // (their pass too while the game's setting counts their passes, N15)
                val assumed = engine?.steps?.firstNotNullOfOrNull { s -> s.input?.takeIf { s.assumedBy != null && (passes || it !is Input.PassPriority) } }
                if (assumed != null && i <= seen) return request("confirmed", event, "your assumed ${assumed.toString().substringBefore('(')} for them, seen")
                ownCount++
                if (event.assumed?.input is Input.PassPriority) assumedPasses++
            }
            if (engine != null) {
                // Your own library counts here: a draw, a look, a scry, a search are something new; so does what a
                // resolution another player's pass let through shows you
                if (Host.revealed(model.engine, engine.changes, player, model.keptView(), null).isNotEmpty())
                    return request("shown", event, "it showed you a card")
                // A random result seen (a coin, a die, a random choice; any event that made one moved its line, a line's
                // start included, and on a line resting on an assumption too): a rewind's new line may work it out again
                // (HIS-192, while "Reshuffle libraries on undo" is on), so a free undo past it would roll it again (§9, §10).
                // Owner 2026-12-05: a coin flip is like a draw from your library: undoing past it always asks
                if (event.table.any { it is TableChange.LineMoved } && InformationRule.randomResult(event, model.engine))
                    return request("random", event, "a random result (${randomKinds(event)}" +
                        "${if (event.assumed != null || event.engine?.steps?.any { it.assumedBy != null } == true) ", on an assumption" else ""})")
            }
            model.apply(event)
            // A wait for the other player's decision whose source you can't see (§5's hidden-source tell)
            val d = model.engine.pending?.decision
            if (d != null && Host.decider(model.engine, d.player) != player && d.source != null &&
                d.source !in model.visible(player)) return request("hiddenSource", event, "a wait for a choice from a source you can't see")
            undone += event
        }
        return Verdict(null, "free: ${after.size} event(s) after ${target.take(8)}: ${counts()}")
    }

    /** For the undo's log: the kinds of random answers [event] made ("coin true, die [3]"). */
    private fun randomKinds(event: GameEvent): String =
        event.engine?.steps.orEmpty().mapNotNull { (it.input as? arcanum.engine.input.Input.Answer)?.answer }.mapNotNull { a ->
            when (a) {
                is arcanum.engine.decision.Answer.CoinFlip -> "coin ${if (a.won) "won" else "lost"}"
                is arcanum.engine.decision.Answer.DieRolls -> "die ${a.results}"
                is arcanum.engine.decision.Answer.RandomObjects -> "random pick ${a.chosen}"
                else -> null
            }
        }.joinToString().ifEmpty { "random" }

    /**
     * The first input of another player's [engine] part, made on [before], that is neither a pass ([Input.PassPriority],
     * whoever's) nor the host's answer to a random decision (no player's choice; [judge] takes its result as something
     * shown) nor the only answer to a question of [player]'s own, which any device gives while they are on Quick (SYS-063), or null: the part is only passes.
     */
    private fun othersInput(before: GameState, engine: EnginePart, player: PlayerId): Input? {
        val inputs = engine.steps.mapNotNull { it.input }
        inputs.firstOrNull { it !is Input.PassPriority && it !is Input.Answer }?.let { return it }
        if (inputs.none { it is Input.Answer }) return null
        val state = before.deepCopy()
        for (step in engine.steps) {
            val input = step.input
            if (input is Input.Answer) {
                val d = state.pending?.decision?.takeIf { it.id == input.decision } ?: return input
                val theirs = step.assumedBy == null && Host.decider(state, d.player) == player
                if (d !is arcanum.engine.decision.Decision.Random && !theirs) return input
            }
            step.changes.forEach { state.apply(it) }
        }
        return null
    }

    /** HIS-297: what becomes of a line an answer among the events a rewind takes back had left ([standsAgain]). */
    sealed interface Left {
        /** The line that ended at [head] stands again: the event at [at] of those after the target left it. */
        data class Again(val at: Int, val head: String) : Left
        /** It stays away, for [why]. */
        data class Away(val head: String, val why: String) : Left
    }

    /**
     * HIS-297 (owner, 2026-12-24): whether [player]'s rewind to the point [model] is at (used up) takes back only their own answer at an
     * assumption about them and what came of it, so that the line it left stands again: the events after the target are then those up to the
     * answer, on that line too, and the line's own. [after]: the main line's events after the target; [left]: the last event of the line the
     * branch of an event discarded ([Acceptance.Accepted.discarded]), null for any other event. Something else happened where, up to the
     * answer, there is anything but other players' passes (the player's own, assumed), or where, after it, another player did more than pass or
     * arrange cards. Null: nothing after the target had left a line.
     */
    fun standsAgain(model: GameModel, after: List<GameEvent>, player: PlayerId, left: (String) -> String?): Left? {
        val at = after.indexOfFirst { left(it.id) != null }.takeIf { it >= 0 } ?: return null
        val answer = after[at]
        val head = left(answer.id) ?: return null
        fun away(why: String) = Left.Away(head, why)
        if (answer.author != player.value) return away("${answer.author.take(8)}'s answer ${answer.id.take(8)} left it")
        // The opening's answers make the line again instead ([reapplies])
        if (model.engine.turn.number == 0) return away("in the opening")
        for ((i, event) in after.withIndex()) {
            if (event.author == player.value) {
                if (i < at) return away("their own ${event.id.take(8)} before the answer ${answer.id.take(8)} goes too")
            } else event.engine?.let { othersInput(model.engine, it, player) }?.let { input ->
                return away("${event.author.take(8)}'s ${input.toString().substringBefore('(')} (${event.id.take(8)}) " +
                    (if (i < at) "before the answer goes too" else "came after the answer"))
            }
            model.apply(event)
        }
        return Left.Again(at, head)
    }

    /**
     * HIS-297: whether an undo to [target] is one its player made already, asked for twice (a second tap before the first's effect was shown): their local head [own] is at
     * the target, and the first event [after] it is older than the last time the game went back ([lines], the line counter), so it is of the line that undo
     * brought back. Nothing of theirs is there to take back, only the other player's moves. [model]: the state at [target].
     */
    fun madeAlready(model: GameModel, target: String, after: List<GameEvent>, own: String?, lines: Int): Boolean =
        own == target && after.isNotEmpty() && (after.first().startsLine ?: model.table.line.number) < lines

    /** HIS-297: where [player] stands once the line of [events] after [base] stands again, their local head having been [head]: at their own last event of
     * it, as they made it before the answer that left it, or where they were when that is further on; [base] where neither is on it. */
    fun standsAt(player: PlayerId, head: String, base: String, events: List<GameEvent>): String =
        events.getOrNull(maxOf(events.indexOfLast { it.author == player.value }, events.indexOfFirst { it.id == head }))?.id ?: base

    /** HIS-297: how many events the line standing again after a rewind ([events], after its target) begins with that a device had there already
     * ([line]): those up to the answer the rewind took back, which stay as they are. */
    fun shared(line: List<GameEvent>, events: List<GameEvent>): Int = line.zip(events).takeWhile { (had, now) -> had.id == now.id }.size

    /** HIS-297: whether [events], those a rewind left after its target, are a line that stands again ([standsAgain]): it holds inputs, where any
     * other rewind keeps only table changes ([again]) or makes events anew ([GameEvent.carriedFrom], HIS-115). */
    fun standsAgain(events: List<GameEvent>): Boolean =
        events.none { it.carriedFrom != null } && events.any { e -> e.engine?.steps.orEmpty().any { it.input != null } }

    /**
     * HIS-042 (owner 2026-11-19, playtest N4): the players whose library cards the inputs of [events] (the events a rewind
     * takes back) touched: a card drawn, milled, searched for, revealed or looked at where it lies (its place became known),
     * put into a library, a library shuffled or reordered. The rewind's new line reshuffles their libraries' unknown parts, so
     * the next cards drawn may come out differently. A new line's own reshuffle (a step without an input) is no touch: it
     * shows no card.
     */
    fun librariesTouched(events: List<GameEvent>): Set<PlayerId> {
        val touched = LinkedHashSet<PlayerId>()
        for (event in events) for (step in event.engine?.steps.orEmpty()) {
            if (step.input == null) continue
            for (change in step.changes) when (change) {
                is Change.ZoneChange -> for (move in change.moves) {
                    if (move.from == Zone.Library) touched += move.before.owner
                    if (move.to == Zone.Library) touched += move.after.owner
                }
                is Change.Shuffle -> touched += change.player
                is Change.Reorder -> if (change.zone == Zone.Library) change.owner?.let { touched += it }
                is Change.LibraryPlaces -> touched += change.player
                is Change.Happened -> (change.event as? arcanum.engine.change.GameEvent.Searched)?.let { touched += it.library }
                else -> Unit
            }
        }
        return touched
    }

    /** The other players' table-only events among [after] that a rewind by [player] keeps: added again at the new head
     * while they still apply there. */
    fun standing(after: List<GameEvent>, player: PlayerId): List<GameEvent> =
        // TRN-065: an OK stood on the result the rewind takes back: it never stands
        // HIS-280: nor does a repeat's stop told on an event of its own
        after.filter { it.author != player.value && it.engine == null && it.macro == null && it.table.none { c -> c is TableChange.LineMoved || c is TableChange.ResultOk } }

    /**
     * What a rewind by [player] to [target] adds (owner's rule 2026-11-04: an undo only pops events, it adds none of its
     * own): the other players' table-only events among [after] that may stand ([standing]), made again on [model] (the
     * state at [target], moved along) while they still apply, each handed to [added] as it is made. The first of them
     * starts the new [line] (its reshuffle, §9, with [reshuffle]: the game's "Reshuffle libraries on undo", HIS-042); with none, the next event made at [target] starts it ([lineDue]). Combat
     * staging (an attack or block draft, CMB-043) stands only while [model] still awaits the declaration it stages (owner notes
     * 2026-11-14 evening: a rewind back out of the declare attackers step left the attacker's staging on the table for when the
     * game came back there); what doesn't stand is handed to [dropped] with why, for the logs.
     */
    fun again(model: GameModel, target: String, after: List<GameEvent>, player: PlayerId, line: Int, ids: () -> String,
        dropped: (GameEvent, String) -> Unit = { _, _ -> }, reshuffle: Boolean = true, added: (GameEvent) -> Unit): List<GameEvent> {
        val events = mutableListOf<GameEvent>()
        for (kept in standing(after, player)) {
            val (table, out) = kept.table.partition { awaited(model, it) }
            if (out.isNotEmpty()) dropped(kept, "its combat staging (${out.joinToString { if (it is TableChange.AttackDraft) "attackers" else "blockers" }}) stages a " +
                "declaration the game no longer awaits at turn ${model.engine.turn.number} ${model.engine.turn.step}")
            if (table.isEmpty()) continue
            val builder = EventBuilder(model, ids(), events.lastOrNull()?.id ?: target, kept.author)
            if (events.isEmpty()) builder.startLine(line, reshuffle)
            try { table.forEach(builder::table) } catch (_: IllegalStateException) { builder.abandon(); dropped(kept, "it no longer applies"); continue }
            events += builder.build().also(added)
        }
        return events
    }

    /** Whether table change [change] may stand on [model]: an attack or block draft (other than one ending the staging) only
     * while some player may declare attackers (blockers) there; anything else always. */
    private fun awaited(model: GameModel, change: TableChange): Boolean {
        val attacks = change is TableChange.AttackDraft && change.after != null
        val blocks = change is TableChange.BlockDraft && change.after != null
        if (!attacks && !blocks) return true
        val s = model.engine
        val options = runCatching { s.players.flatMap { Engine.options(s, it.id, EnginePreferences.of(s)) } }.getOrDefault(emptyList())
        return if (attacks) options.any { it is Input.DeclareAttackers } else options.any { it is Input.DeclareBlockers }
    }

    /** The line the next event made on [model] (the main line's head) starts, or null: after a rewind that added no
     * event, the line counter ([lines]) is ahead of the head's line, and the new line starts with the next event (§9). */
    fun lineDue(model: GameModel, lines: Int): Int? = lines.takeIf { model.table.line.number < it }

}

/** The point a player would resume a game at, as a notification names it (I-D57): the turn and step of [state], the state
 * at their own local head. */
object ResumePoints {
    fun of(state: GameState, viewer: PlayerId): org.asyncttwiz.protocol.ResumePoint =
        if (state.turn.number == 0) org.asyncttwiz.protocol.ResumePoint(0, false)
        else org.asyncttwiz.protocol.ResumePoint(state.turn.number, state.turn.active == viewer, position(state.turn.step))

    fun position(step: arcanum.api.TurnStep): org.asyncttwiz.protocol.TurnPosition = when (step) {
        arcanum.api.TurnStep.Untap -> org.asyncttwiz.protocol.TurnPosition.UNTAP
        arcanum.api.TurnStep.Upkeep -> org.asyncttwiz.protocol.TurnPosition.UPKEEP
        arcanum.api.TurnStep.Draw -> org.asyncttwiz.protocol.TurnPosition.DRAW
        arcanum.api.TurnStep.PrecombatMain -> org.asyncttwiz.protocol.TurnPosition.PRECOMBAT_MAIN
        arcanum.api.TurnStep.BeginningOfCombat -> org.asyncttwiz.protocol.TurnPosition.BEGIN_COMBAT
        arcanum.api.TurnStep.DeclareAttackers -> org.asyncttwiz.protocol.TurnPosition.DECLARE_ATTACKERS
        arcanum.api.TurnStep.DeclareBlockers -> org.asyncttwiz.protocol.TurnPosition.DECLARE_BLOCKERS
        arcanum.api.TurnStep.CombatDamage -> org.asyncttwiz.protocol.TurnPosition.COMBAT_DAMAGE
        arcanum.api.TurnStep.EndOfCombat -> org.asyncttwiz.protocol.TurnPosition.END_COMBAT
        arcanum.api.TurnStep.PostcombatMain -> org.asyncttwiz.protocol.TurnPosition.POSTCOMBAT_MAIN
        arcanum.api.TurnStep.End -> org.asyncttwiz.protocol.TurnPosition.END_STEP
        arcanum.api.TurnStep.Cleanup -> org.asyncttwiz.protocol.TurnPosition.CLEANUP
    }
}
