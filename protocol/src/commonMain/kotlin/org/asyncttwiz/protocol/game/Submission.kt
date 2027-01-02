package org.asyncttwiz.protocol.game

import arcanum.api.Zone
import arcanum.engine.CombatDeclarations
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.asyncttwiz.protocol.Faults

/**
 * One acting point as a device sends it (I-D54 §3: inputs, not results): the new event's [id], the event it was made on
 * ([parentId]), what the engine is to do ([acts], in order: a new line's start when it branches, the player's input, the
 * random answers from the line's stream that followed it, engine-automatic answers) and the event's [table] changes. The
 * server makes the event from it ([Authority.make]) on the state at [parentId] and gets the same event the device made,
 * since the engine is deterministic and the random answers come from the line's stream (I-D56 §9).
 */
@Serializable
data class Submission(val id: String, val parentId: String, val acts: List<Act> = emptyList(), val table: List<TableChange> = emptyList(),
    /** The response mode the event records ([GameEvent.mode]). */
    val mode: ResponseMode? = null,
    /** The main button press the event records ([GameEvent.press]). */
    val press: MainPress? = null,
    /** The repeat of a macro the event is part of ([GameEvent.macro]). */
    val macro: MacroMark? = null,
    /** Whether the author is asked every choice of theirs from this event on ([EventBuilder.everyChoice]). */
    val everyChoice: Boolean? = null) {
    companion object {
        /** What a device sends for [event], an event it made itself ([EventBuilder]). */
        fun of(event: GameEvent): Submission = Submission(event.id, event.parentId,
            listOfNotNull(event.startsLine?.let { Act.NewLine(it) }) + event.engine?.steps.orEmpty().mapNotNull { step ->
                step.input?.let { Act.Perform(it, assumed = step.assumedBy != null) }
            }, event.table.filter { it !is TableChange.LineMoved }, event.mode, event.press, event.macro, event.everyChoice)
    }
}

/** One thing a [Submission] asks the engine to do. */
@Serializable
sealed interface Act {
    /** Perform [input] ([Engine.perform]); [assumed]: the other player's input, assumed by the author (I-D56 §3). */
    @Serializable @SerialName("input")
    data class Perform(val input: Input, val assumed: Boolean = false) : Act

    /** The event starts line [number] (I-D56 §9: a branch at a mismatch, §8): the first act of a submission made on an
     * event other than the head; [number] is the play's next line. */
    @Serializable @SerialName("new-line")
    data class NewLine(val number: Int) : Act
}

/** Why a [Submission] was refused: the input or table change it names isn't possible on the state it was made on.
 * [reason] is short and stable ("stale", "revealsHidden", …) or says what the engine refused. */
class Refusal(val reason: String) : RuntimeException(reason) {
    /** The state at hand when [Acceptance] refused (the warm state, moved, or one it loaded), so the server keeps it
     * warm instead of loading a checkpoint for the next request; null when it used none. */
    var state: LiveState? = null
}

/**
 * The server's gate (I-D54 §3): a submission is accepted when every engine input is one the engine accepts on the state
 * (the engine is the only rules check), every input is one its author may make ([WhoActs], I-D56 §6), every random
 * answer is the line's ([LineRandom]) and every table change fits the table and is the author's to make. Always the
 * player's own: conceding (CR 104.3a), early answers, their result suggestion, accepting a result the other player
 * suggested (an [Input.AgreedResult] only answers the other player's [TableState.suggestion] of that result), and
 * their OK on a result the engine reports.
 */
object Authority {
    /**
     * What a submission may do beyond its inputs: [nextLine], the number a new line takes here (null: none may start);
     * [tentative], the author's line is tentative (an assumption of theirs is unconfirmed), so the information rule
     * applies (I-D56 §5).
     */
    data class Rules(val nextLine: Int? = null, val tentative: Boolean = false,
        /** The game's assume reveal settings (LOB-135): the cards the information rule lets through. */
        val reveals: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE,
        /** The players whose response mode is Quick now: any device may answer their one-answer questions ([WhoActs.quickAnswer],
         * SYS-063, owner 2026-11-19). */
        val quick: Set<PlayerId> = emptySet(),
        /** Each player's autoplay as it counts now (owner 2026-12-06: none of a player in Control, [Autoplays.counted]): any
         * device may answer a question it remembers ([WhoActs], [Autoplays.answer]). */
        val autoplay: Map<PlayerId, Autoplay> = emptyMap(),
        /** HIS-042 (owner 2026-11-26): whether the line [nextLine] starts reshuffles the libraries' unknown parts (the
         * game's "Reshuffle libraries on undo" or "on branch", for that kind of line). */
        val reshuffle: Boolean = true)

    /**
     * Makes the event [submission] describes, by [author], on [model] (the state at its parent): on success [model] is
     * the event's state; refused ([Refusal]) it is as it was.
     */
    fun make(model: GameModel, submission: Submission, author: PlayerId, rules: Rules = Rules()): GameEvent {
        val assumes = submission.acts.any { it is Act.Perform && it.assumed }
        var before = if (rules.tentative || assumes) InformationRule.Before.of(model) else null
        val builder = EventBuilder(model, submission.id, submission.parentId, author.value)
        builder.mode = submission.mode
        builder.press = submission.press
        // Macros (owner 2026-12-06): a repeat's mark is checked (at most Macros.MAX_ROUNDS rounds, spec point 10)
        submission.macro?.let { mark -> Macros.problem(mark)?.let { throw Refusal("macro: $it") } }
        builder.macro = submission.macro
        // Theirs to say of themselves: it only asks them more
        builder.everyChoice = submission.everyChoice
        try {
            var performed = 0
            var assumed = false
            val changes = mutableListOf<Change>()
            for ((index, act) in submission.acts.withIndex()) when (act) {
                is Act.NewLine -> {
                    if (index != 0 || rules.nextLine == null) throw Refusal("A line starts only at a branch, as its first act")
                    if (act.number != rules.nextLine) throw Refusal("stale")
                    builder.startLine(act.number, rules.reshuffle)
                    // The checked changes are made on the reordered libraries (the reorder itself shows nobody anything)
                    if (before != null) before = InformationRule.Before.of(model)
                }
                is Act.Perform -> {
                    val kind = WhoActs.kind(model, act.input, author, act.assumed, rules.quick, rules.autoplay)
                    when (kind) {
                        is WhoActs.Kind.Assumed -> if (performed > 0) throw Refusal("An assumed input begins its own event (I-D56 §13)")
                            else assumed = true
                        // Problem report JVPJ8Y: the author's engine-automatic answer (an order-free division of their
                        // attacker's damage after their assumption of the defender's pass) decides nothing: it folds in
                        WhoActs.Kind.Own -> if (assumed && !WhoActs.isAutomaticAnswer(model, act.input))
                            throw Refusal("Assumed and real inputs never share an event (I-D56 §13)")
                        WhoActs.Kind.Automatic, WhoActs.Kind.Random -> {}
                    }
                    if (kind == WhoActs.Kind.Random) {
                        // WhoActs says Random only for an answer to a pending random decision.
                        val d = model.engine.pending?.decision as? Decision.Random
                        val answer = act.input as? Input.Answer
                        if (d == null || answer == null) throw Refusal("A random answer without a random decision").also {
                            Faults.report("Submission", "random answer without a random decision",
                                mapOf("pending" to model.engine.pending?.decision.toString(), "input" to act.input.toString()))
                        }
                        if (answer.answer != builder.randomAnswer(d)) throw Refusal("A random answer that isn't the line's (I-D56 §9)")
                    }
                    try { changes += builder.perform(act.input, assumedBy = if (kind is WhoActs.Kind.Assumed) author else null).changes }
                    catch (e: IllegalArgumentException) { throw Refusal("Refused by the engine: ${e.message}") }
                    catch (e: IllegalStateException) { throw Refusal("Refused by the engine: ${e.message}") }
                    performed++
                }
            }
            for (change in submission.table) {
                allowed(change, author, model, rules)
                try { builder.table(change) } catch (e: IllegalStateException) { throw Refusal("Table change doesn't fit: ${e.message}") }
            }
            // HIS-280: an event of only a repeat's stop (its reason for the game log) is the one event with nothing else in it
            if (builder.empty && (submission.macro?.end !is MacroEnd.Stopped || submission.acts.isNotEmpty())) throw Refusal("An empty submission")
            // I-D56 §5: while the author's line is tentative, nothing may show them a card they couldn't see before
            // The model is the state after [changes] ([before] is after the line's reorder when the event starts one)
            val checked = before
            if (checked != null && InformationRule.revealing(checked, changes, author, model.view(), rules.reveals).isNotEmpty()) throw Refusal(REVEALS_HIDDEN)
            return builder.build()
        } catch (refusal: Refusal) {
            builder.abandon()
            throw refusal
        }
    }

    /** The refusal of an event that would show its author hidden cards while their line is tentative (I-D56 §5). */
    const val REVEALS_HIDDEN = "revealsHidden"

    /** The refusal of an assumption of another player's remembered answer (Autoplay) that isn't theirs now: the author's device
     * held an old copy of their autoplay (it drops it quietly and waits for the server's update). */
    const val AUTOPLAY_CHANGED = "autoplayChanged"

    /** Whether [author] may make [input] on [state] as their own real input ([WhoActs], the result rules), the
     * engine's own check aside: what a device offers its player of [Engine.options]. */
    fun mayMake(state: GameState, input: Input, author: PlayerId, table: TableState = TableState()): Boolean =
        try { WhoActs.kind(GameModel(state, table), input, author, assumed = false) == WhoActs.Kind.Own } catch (_: Refusal) { false }

    private fun allowed(change: TableChange, author: PlayerId, model: GameModel, rules: Rules) {
        val own: PlayerId? = when (change) {
            // CR 724.5: a controlled player's are their controller's to give
            is TableChange.EarlyAnswered -> (change.after ?: change.before)?.player?.let { Host.decider(model.engine, it) }
            // Anyone may take a suggestion back or decline it; only its author makes it
            is TableChange.Suggestion -> change.after?.by
            // TRN-065 (owner, 2026-11-09): whenever the result is there, however far the other player has seen; only your own
            is TableChange.ResultOk -> {
                if (change.ok && Engine.result(model.engine) == null) throw Refusal("No result to press OK on")
                change.player
            }
            is TableChange.LineMoved -> throw Refusal("The line moves only with the event's own random answers")
            is TableChange.AdminRewind -> throw Refusal("Only the server's admin takes a game back this way")
            is TableChange.AttackDraft, is TableChange.BlockDraft -> null
        }
        if (own != null && own != author) throw Refusal("Only $own makes this change")
    }
}

/**
 * Who may submit which input (I-D56 §6), the same rules on the server and the device: a player's own real inputs where
 * they are the decider ([Host.decider], CR 724.5); engine-automatic answers any device may make because they decide
 * nothing for anyone; random answers (the host's, D25); and the other player's input assumed by the author, of the
 * assumable kinds only (§3). Nothing else: no passing, choosing, dividing or declaring for the other player.
 */
object WhoActs {
    sealed interface Kind {
        /** The author's own real input. */
        data object Own : Kind
        /** An engine-automatic answer (§6 a–c): not assumed, never compared, never a branch. */
        data object Automatic : Kind
        /** The answer to the engine's random decision, from the line's stream. */
        data object Random : Kind
        /** [about]'s input, assumed by the author. */
        data class Assumed(val about: PlayerId) : Kind
    }

    /** What [input] by [author] on [model] is, or a [Refusal] saying why they may not make it. [quick]: the players whose
     * response mode is Quick now, whose one-answer questions any device may answer ([quickAnswer]); [autoplay]: each player's
     * autoplay as it counts now, whose remembered answers any device may give ([Autoplays.answer]). */
    fun kind(model: GameModel, input: Input, author: PlayerId, assumed: Boolean, quick: Set<PlayerId> = emptySet(),
        autoplay: Map<PlayerId, Autoplay> = emptyMap()): Kind {
        val state = model.engine
        when (input) {
            is Input.Concede -> return if (input.player == author && !assumed) Kind.Own else throw Refusal("Only ${input.player} concedes for themselves (CR 104.3a)")
            is Input.AgreedResult -> {
                val suggestion = model.table.suggestion
                if (assumed || suggestion == null || suggestion.result != input.result || suggestion.by == author)
                    throw Refusal("A result is agreed by accepting the other player's suggestion of it")
                return Kind.Own
            }
            is Input.StartGame -> throw Refusal("The server starts the game")
            // The host's own input when passes made for players reach the same position again (CR 104.4b)
            Input.MandatoryLoop -> return if (assumed) throw Refusal("Not an assumable input") else Kind.Automatic
            else -> {}
        }
        val decision = (input as? Input.Answer)?.let { a -> state.pending?.decision?.takeIf { it.id == a.decision } }
        if (decision is Decision.Random) return if (assumed) throw Refusal("Not an assumable input") else Kind.Random
        val player = playerOf(state, input) ?: throw Refusal("Refused by the engine: no such decision")
        val decider = Host.decider(state, player)
        if (!assumed) {
            if (decider == author) return Kind.Own
            if (automatic(model, input, player, decision, quick)) return Kind.Automatic
            throw Refusal("Only $decider decides this (I-D56 §6)")
        }
        if (decider == author) throw Refusal("An input of your own isn't assumed")
        assumable(model, input, player, author, autoplay)?.let { throw Refusal(it) }
        return Kind.Assumed(player)
    }

    /** Whose input [input] is by the rules on [state]: its player, or the open decision's. */
    fun playerOf(state: GameState, input: Input): PlayerId? = when (input) {
        is Input.PlayLand -> input.player
        is Input.Cast -> input.player
        is Input.Activate -> input.player
        is Input.PassPriority -> input.player
        is Input.DeclareAttackers -> input.player
        is Input.DeclareBlockers -> input.player
        is Input.Cancel -> input.player
        is Input.Concede -> input.player
        is Input.SetupAnswer -> input.player
        is Input.Answer -> state.pending?.decision?.takeIf { it.id == input.decision }?.player
        else -> null
    }

    /**
     * §6's engine-automatic answers: (a) a pass of a player who could only pass, judged without cards only they can see
     * (the shared state keeps every player's "Skip when I have no choice" off, so [Host.shouldPassFor] is that public
     * judgement), never at their own main phase ([Stops.forcedPass]); (c) the decider's own early answer (I-D33), applied as
     * its decision opens. Choices with one legal answer that depend on nothing hidden the engine makes itself (P5). (b), an
     * order-free division of combat damage answered with the suggestion, is gone: every division the engine asks for is its
     * player's (STK-033, owner 2026-11-19).
     */
    private fun automatic(model: GameModel, input: Input, player: PlayerId, decision: Decision?, quick: Set<PlayerId> = emptySet()): Boolean {
        if (input is Input.PassPriority) return Stops.forcedPass(model, player)
        if (input !is Input.Answer || decision == null || decision.player != player) return false
        if (input == earlyAnswer(model, decision)) return true
        // (d) SYS-063, item a819b9ffdd (owner 2026-11-19): a one-answer question of a player on Quick, answered by any device
        // (its only answer judged with every card, the hidden ones included: phones may hold what they never show). Not of one who records or
        // repeats a macro: they are in Control then (STK-277)
        return player in quick && player !in model.engine.askedEveryChoice && input == quickAnswer(model, decision)
    }

    /**
     * The only answer to [decision] on [model], as Quick answers it for its player (SYS-063), or null: the order of triggers only
     * when every order ends the same ([TriggerOrders], STK-185, owner 2026-12-23: the engine lists one order of the many there are),
     * never a selection up to a total (CR 701.59a: the engine lists a working sample of them, and which cards go is theirs to
     * confirm), nor a random or named-card decision. Judged with every card.
     */
    fun quickAnswer(model: GameModel, decision: Decision): Input.Answer? = quickJudged(model, decision).answer

    /** [quickAnswer] and, in a few words, why [decision] has it or not (the device's record, problem report DH9MW5). */
    data class QuickJudgement(val answer: Input.Answer?, val why: String)

    /**
     * [quickAnswer] with its reason. The engine's list of answers ([Engine.options]) has every answer of most decisions but only
     * a sample of a choice of several (the first ones that work together), so the one answer listed is the only one only when
     * no other is found ([another]). Problem report DH9MW5: after "no" to Thirst for Knowledge's "unless you discard an artifact
     * card" (CR 118.12a), the first two cards of a hand of nine were taken for the only two to discard. With [autotap] (the player's
     * own device, Autotap on: SYS-209) a mana payment is answered with Autotap's suggestion however many ways it has.
     */
    fun quickJudged(model: GameModel, decision: Decision, autotap: Boolean = false): QuickJudgement {
        when {
            decision is Decision.Random || decision is Decision.NamedCard -> return QuickJudgement(null, "the host's to answer")
            // STK-185 (owner, 2026-12-23): the order of triggers only when every order ends the same
            decision is Decision.OrderTriggers -> return TriggerOrders.judged(model, decision)
            decision is Decision.ChooseObjects && decision.total != null ->
                return QuickJudgement(null, "cards picked up to an amount are theirs to confirm (STK-061)")
        }
        val s = model.engine
        if (s.pending?.decision?.id != decision.id) return QuickJudgement(null, "not the open decision")
        val listed = Engine.options(s, decision.player, model.keptView(), EnginePreferences.of(s)).filterIsInstance<Input.Answer>()
            .filter { it.decision == decision.id }
        val alike = (decision as? Decision.ChooseObjects)?.let { alikeFor(s, it.player, it) }
        // STK-289, SYS-063: the engine lists an order's cards once, but every other order is an answer too (CR 401.4, 404.3, 608.2g)
        if (decision is Decision.ChooseObjects && decision.orders && alike != null && decision.options.map { alike(it) }.distinct().size > 1)
            return QuickJudgement(null, "an order of ${decision.options.size} different cards is theirs to choose" + apart(alike))
        val only = listed.singleOrNull() ?: alike?.let { alikeAnswer(it, listed) }
            ?: return QuickJudgement(null, "${listed.size} answers listed" + apart(alike))
        if (autotap && decision is Decision.ManaPayment) return QuickJudgement(only, "Autotap pays it (SYS-209)")
        another(model, decision, only, alike)?.let { return QuickJudgement(null, it) }
        return QuickJudgement(only, "its one answer")
    }

    /**
     * Why [decision] on [model] may have an answer other than [listed], the one the engine lists, or null when it has none: a
     * choice of several where another selection works too (cards alike, the same card in the same state, count as one, SYS-206:
     * "discard two cards" from a hand of Mountains has one answer), a division that can go more than one way (STK-033), a number
     * with more than one value, any creature type or card name.
     */
    private fun another(model: GameModel, decision: Decision, listed: Input.Answer, alike: AlikeCards?): String? = when (decision) {
        is Decision.ChooseObjects -> anotherSelection(model, decision.id, decision.options, decision.min, decision.max,
            (listed.answer as? Answer.Objects)?.chosen, alike ?: alikeFor(model.engine, decision.player, decision)) { Answer.Objects(it) }
            ?.let { it + apart(alike) }
        is Decision.Targets -> anotherSelection(model, decision.id, decision.options, decision.min, decision.max,
            (listed.answer as? Answer.Targets)?.chosen, { it }) { Answer.Targets(it) }
        is Decision.Modes -> {
            val available = decision.options.filter { it.available }.map { it.index }
            if (decision.repeatable && !(available.size <= 1 && decision.min == decision.max)) "modes that may repeat"
            else anotherSelection(model, decision.id, available, decision.min, decision.max, (listed.answer as? Answer.Modes)?.chosen, { it }) {
                Answer.Modes(it)
            }
        }
        is Decision.Divide -> if (decision.among.size <= 1 || decision.amount == decision.minEach * decision.among.size) null
            else "a division that can go more than one way (STK-033)"
        is Decision.ChooseNumber -> if (decision.max == decision.min) null else "a number from ${decision.min} to ${decision.max ?: "any"}"
        is Decision.Announce -> if (decision.max == decision.min) null else "a value from ${decision.min} to ${decision.max ?: "any"}"
        is Decision.ChooseSubtype -> if (decision.among != null) null else "any creature type"
        is Decision.ChooseCardName -> "any card name"
        is Decision.ManaPayment -> anotherPayment(model, decision, listed)
        else -> null
    }

    /** How many other selections [anotherSelection] tries before it takes another one to exist: a choice is taken from its
     * player only with proof that it has one answer. */
    private const val SELECTIONS_TRIED = 64

    /**
     * Why a choice of [min] to [max] of [options] may have an answer other than [chosen], or null: another selection (options
     * told apart by [alike]) that [Engine.perform] takes, of the first [SELECTIONS_TRIED] tried.
     */
    private fun <T> anotherSelection(model: GameModel, decision: arcanum.engine.decision.DecisionId, options: List<T>, min: Int, max: Int?,
        chosen: List<T>?, alike: (T) -> Any, answer: (List<T>) -> Answer): String? {
        if (chosen == null) return "an answer of another kind listed"
        val top = minOf(max ?: options.size, options.size)
        val groups = options.groupBy(alike).values.toList()
        val listedKind = chosen.groupingBy(alike).eachCount()
        var tried = 0
        for (size in min.coerceAtMost(top)..top) for (pick in picks(groups, size)) {
            if (pick.groupingBy(alike).eachCount() == listedKind) continue
            if (tried++ == SELECTIONS_TRIED) return "over $SELECTIONS_TRIED other selections, not all tried"
            val taken = try {
                Engine.perform(model.engine, Input.Answer(decision, answer(pick)), model.keptView(), EnginePreferences.of(model.engine))
                true
            } catch (_: IllegalArgumentException) {
                false
            }
            if (taken) return "another selection works too (${pick.size} of ${options.size})"
        }
        return null
    }

    /** Every selection of [size] from [groups] (options alike in each), one per way of taking so many of each group. */
    private fun <T> picks(groups: List<List<T>>, size: Int, from: Int = 0): Sequence<List<T>> = sequence {
        if (size == 0) { yield(emptyList()); return@sequence }
        if (from == groups.size) return@sequence
        for (n in minOf(size, groups[from].size) downTo 0) picks(groups, size - n, from + 1).forEach { yield(groups[from].take(n) + it) }
    }

    /**
     * SYS-209 (owner 2026-11-26): why the mana payment [decision] may be paid another way than [listed] (Autotap's suggestion), or
     * null when it is the one way: another set of sources (sources alike count as one, [alikeUse]) that [Engine.perform] takes,
     * none of them left over (a set holding a way already found is that way and more), tried smallest first up to
     * [SELECTIONS_TRIED]; an X to choose, or a mana ability whose cost asks a choice, is always another way.
     */
    private fun anotherPayment(model: GameModel, decision: Decision.ManaPayment, listed: Input.Answer): String? {
        val uses = (listed.answer as? Answer.ManaPayment)?.uses ?: return "an answer of another kind listed"
        if (decision.xCost || decision.cost.symbols.any { it is arcanum.api.ManaSymbol.Variable }) return "an X to choose"
        if (decision.costChoices.any { it.options.size > 1 }) return "a mana ability's cost to choose for"
        val sources = AlikeCards.of(model.engine, decision.options.flatMap { use ->
            when (use) {
                is arcanum.engine.decision.ManaUse.Ability -> listOf(use.source)
                is arcanum.engine.decision.ManaUse.Special -> use.objects
                else -> emptyList()
            }
        })
        val kind = { use: arcanum.engine.decision.ManaUse -> alikeUse(model.engine, decision.player, use, sources) }
        val groups = decision.options.groupBy(kind).values.toList()
        val ways = mutableListOf(uses.groupingBy(kind).eachCount())
        fun holdsAWay(counts: Map<Any, Int>) = ways.any { way -> way.all { (k, n) -> (counts[k] ?: 0) >= n } }
        var tried = 0
        for (size in 1..decision.options.size) for (pick in picks(groups, size)) {
            val counts = pick.groupingBy(kind).eachCount()
            if (holdsAWay(counts)) continue
            if (tried++ == SELECTIONS_TRIED) return "over $SELECTIONS_TRIED other payments, not all tried"
            val taken = try {
                Engine.perform(model.engine, Input.Answer(decision.id, Answer.ManaPayment(pick)), model.keptView(), EnginePreferences.of(model.engine))
                true
            } catch (_: IllegalArgumentException) {
                false
            }
            if (taken) return "another way to pay works too (${pick.size} of ${decision.options.size} sources)" + apart(sources)
        }
        return null
    }

    /** What tells the way to pay [use] apart from others for [player] on [state] ([anotherPayment]): alike sources ([alike], the same
     * identity as a choice of cards, SYS-208) making the same mana with the same ability are alike. */
    private fun alikeUse(state: GameState, player: PlayerId, use: arcanum.engine.decision.ManaUse, alike: AlikeCards): Any = when (use) {
        is arcanum.engine.decision.ManaUse.Ability -> listOf(alike(use.source), use.ability, use.color, use.answers, use.triggered)
        is arcanum.engine.decision.ManaUse.Pool -> state.player(player).manaPool.getOrNull(use.index) ?: use
        is arcanum.engine.decision.ManaUse.Special -> listOf(use.way, use.objects.map { alike(it) })
        is arcanum.engine.decision.ManaUse.Life -> use
    }

    /**
     * SYS-208, STK-241 (owner, 2026-12-06): the first of [listed], the engine's answers to the choice of cards [decision], when they are
     * all one answer, their cards alike ([alikeFor]: "choose one" of two identical cards the chooser sees lists both); null otherwise.
     */
    private fun alikeAnswer(kind: (arcanum.engine.state.ObjectId) -> Any, listed: List<Input.Answer>): Input.Answer? {
        if (listed.size < 2) return null
        val picks = listed.map { a -> (a.answer as? Answer.Objects)?.chosen?.groupingBy(kind)?.eachCount() ?: return null }
        return listed.first().takeIf { picks.distinct().size == 1 }
    }

    /**
     * SYS-208 (owner, 2026-12-06: only what the chooser can see makes cards alike): what tells the object [id] apart from others in
     * [chooser]'s choice on [state]: alike cards ([AlikeCards]: identical in everything the rules can tell apart, owner 2026-12-12) where
     * the chooser may see them, else the object itself (a card
     * hidden from them is never alike another, so no answer given for them tells them two hidden cards are the same). The cards of a
     * choice from among a group ([decision], [Decision.ChooseObjects.among]) were shown to its chooser, so they see those too, and
     * who puts cards in order looks at them ([Decision.ChooseObjects.orders]).
     */
    internal fun alikeFor(state: GameState, chooser: arcanum.engine.state.PlayerId, decision: Decision? = null): AlikeCards {
        val choice = decision as? Decision.ChooseObjects
        val group = choice?.takeIf { it.among || it.orders }?.let { it.options + it.others }.orEmpty()
        val seen = arcanum.engine.Host.visible(state, chooser) + group
        return AlikeCards.of(state, (choice?.options ?: seen).filter { it in seen })
    }

    /** SYS-208: why cards of a choice that look alike were found not alike ([AlikeCards.apart]), for the device's record. */
    private fun apart(alike: AlikeCards?): String = alike?.apart?.takeIf { it.isNotEmpty() }?.joinToString("; ", " (", ")").orEmpty()

    /**
     * The engine-automatic answer to the open [decision] on [model] (§6 c), or null: the decider's own early answer to it
     * (I-D33), valid this turn. Any device running the step makes it.
     */
    fun automaticAnswer(model: GameModel, decision: Decision): Input.Answer? = earlyAnswer(model, decision)

    /**
     * Whether [input] is the engine-automatic answer ([automaticAnswer]) to the decision open on [model], whoever decides it.
     * It decides nothing, so it folds into an event that began with an assumed input even when the author is its decider
     * (problem report JVPJ8Y: the attacker's order-free division of combat damage among two blockers, CR 510.1c, right
     * after their assumption of the defender's pass), as the device folds it ([GameDevice]'s fold).
     */
    fun isAutomaticAnswer(model: GameModel, input: Input): Boolean {
        val answer = input as? Input.Answer ?: return false
        val decision = model.engine.pending?.decision?.takeIf { it.id == answer.decision } ?: return false
        return decision !is Decision.Random && automaticAnswer(model, decision) == answer
    }

    /** The decider's early answer to [decision] (I-D33): given for it this turn and, for a combat damage division, in this very
     * combat damage step (CR 510.4, [EarlyAnswer.damageStep]: the next step's division is asked again). */
    private fun earlyAnswer(model: GameModel, decision: Decision): Input.Answer? {
        val key = EarlyAnswer.keyOf(decision)
        val turn = model.engine.turn.number
        val step by lazy { EarlyAnswer.damageStep(model.engine) }
        return model.table.earlyAnswers.values.firstOrNull { early ->
            early.player == decision.player && early.key == key && (early.turn == null || early.turn == turn) && early.damageStep == step
        }?.let { Input.Answer(decision.id, it.answer) }
    }


    /** Why [author] may not assume [input] of [player] here (I-D56 §3), or null: a pass anywhere but at [player]'s stop,
     * blocks without costs to block (CR 509.1d), or the opening keep (HIS-096: by the starting player once their own opening
     * is done; where [player]'s last mulligan still owes cards to the bottom, first its stand-in choice, [Reapply.standIn]). */
    private fun assumable(model: GameModel, input: Input, player: PlayerId, author: PlayerId, autoplay: Map<PlayerId, Autoplay>): String? {
        val state = model.engine
        // Autoplay (owner 2026-12-06): [player]'s remembered answer to their open "you may" or trigger order, which the author's
        // device gives for them as an assumption of their answer (so their Control playback may stop there and branch, HIS-095)
        val d = (input as? Input.Answer)?.let { a -> state.pending?.decision?.takeIf { it.id == a.decision } }
        if (d != null && (d is Decision.May || d is Decision.OrderTriggers) && d.player == player)
            return if (player !in state.askedEveryChoice && Autoplays.answerOf(model, d, autoplay[player]) == input) null else Authority.AUTOPLAY_CHANGED
        return assumable(state, input, player, author)
    }

    private fun assumable(state: GameState, input: Input, player: PlayerId, author: PlayerId): String? = when {
        input is Input.PassPriority -> when {
            state.pending != null || state.priority.holder != player -> "Not an assumable input"
            Stops.stop(state, player) -> "Passing at their own main phase is skipping their turn, not assumed (I-D56 §3)"
            else -> null
        }
        // CMB-108: a player whose blocks another player chooses doesn't make them in their place
        input is Input.DeclareBlockers && player == author -> "Only ${Host.decider(state, player)} chooses these blocks (CR 509.1a)"
        input is Input.DeclareBlockers ->
            if (CombatDeclarations.blockCosts(state, input.blocks).isNotEmpty()) "Blocks with a cost to block aren't assumed (CR 509.1d)" else null
        keep(input) || standIn(state, input) -> when {
            state.turn.number != 0 -> "Not an assumable input"
            state.turn.active != author -> "Only the starting player assumes the other player's keep (I-D56 §3)"
            !logged(state) { it is arcanum.engine.change.GameEvent.Kept && it.player == author } -> "Assume a keep after your own"
            // Their own open opening decision, answered as the assumed keep answers it (HIS-096)
            Reapply.assumedKeep(state, author) != input -> "Not an assumable input"
            else -> null
        }
        else -> "Not an assumable input"
    }

    /** Whether [input] answers a bottom choice of the opening with its stand-in ([Reapply.standIn]). */
    private fun standIn(state: GameState, input: Input): Boolean {
        val answer = (input as? Input.Answer)?.answer as? Answer.Objects ?: return false
        val d = state.pending?.decision?.takeIf { it.id == input.decision } ?: return false
        return Reapply.standIn(state, d) == answer
    }

    private fun keep(input: Input): Boolean = when (input) {
        is Input.SetupAnswer -> input.answer == Answer.Option(KEEP)
        is Input.Answer -> input.answer == Answer.Option(KEEP)
        else -> false
    }

    private fun logged(state: GameState, event: (arcanum.engine.change.GameEvent) -> Boolean): Boolean =
        arcanum.engine.Inspect.events(state).any { ((it.change as? Change.Happened)?.event)?.let(event) == true }

    private const val KEEP = "Keep"
}

/** Stops and pauses (STK-036, I-D56 §2): where a player's own device stops for them. */
object Stops {
    /** [player]'s stop on [state]: their own main phase with an empty Stack (CR 505). */
    fun stop(state: GameState, player: PlayerId): Boolean = state.turn.active == player && state.stack.isEmpty() &&
        (state.turn.step == arcanum.api.TurnStep.PrecombatMain || state.turn.step == arcanum.api.TurnStep.PostcombatMain)

    /** Whether [player]'s pass on [state] is engine-automatic (§6 a): they could only pass ([Host.shouldPassFor], the
     * public judgement), and it isn't their [stop]: their own main phases wait for them even with nothing to do (owner,
     * smoke 2026-11-04: a turn is never passed away without its player, STK-036). */
    fun forcedPass(state: GameState, player: PlayerId, view: arcanum.engine.view.View? = null): Boolean =
        Host.shouldPassFor(state, player, view, EnginePreferences.of(state)) && !stop(state, player)

    /** [forcedPass] on [model]'s engine state, with the pass check it keeps for the state ([GameModel.passCheck]). */
    fun forcedPass(model: GameModel, player: PlayerId): Boolean = model.passCheck(player).asSet && !stop(model.engine, player)

    /**
     * Whether [mode] passes [player]'s priority on [state] (STK-036): never in Control; in Normal wherever it isn't their
     * [stop] or [pause]; in Quick also at a pause where they can't respond ([ownSkipOn]: their own cards judged, asked
     * only there). Their own device passes for them by it, and the other player's device assumes their pass by it. [view]:
     * [state]'s, when the caller has it.
     */
    fun passes(mode: ResponseMode, state: GameState, player: PlayerId, view: arcanum.engine.view.View? = null, ownSkipOn: () -> Boolean): Boolean {
        if (stop(state, player)) return false
        return when (mode) {
            ResponseMode.FullControl -> false
            ResponseMode.Normal -> !pause(state, player, view)
            ResponseMode.AutoSkip -> !pause(state, player, view) || ownSkipOn()
        }
    }

    /** The response mode [player], who [set] one, acts in on [state]: Control while they are asked every choice of theirs (they record a macro or
     * repeat one: owner, 2026-12-24, STK-277). */
    fun mode(state: GameState, player: PlayerId, set: ResponseMode): ResponseMode =
        if (player in state.askedEveryChoice) ResponseMode.FullControl else set

    /** [player]'s pause on [state]: the other player's spell or ability on top of the Stack (whoever controls it now, [StackControl]: CR
     * 112.2), the other player's attack, blocks (both players), the other player's end step, and their end of combat step while
     * [player] can use something only then ([onlyNow], STK-300). [view]: [state]'s, when the caller has it. */
    fun pause(state: GameState, player: PlayerId, view: arcanum.engine.view.View? = null): Boolean {
        val top = state.stack.lastOrNull()
        if (top != null) return StackControl.of(state, top) != player
        val attacking = state.combat?.attackers?.isNotEmpty() == true
        return when (state.turn.step) {
            arcanum.api.TurnStep.DeclareAttackers -> attacking && state.turn.active != player
            arcanum.api.TurnStep.DeclareBlockers -> attacking
            arcanum.api.TurnStep.EndOfCombat -> state.turn.active != player && onlyNow(state, player, view)
            arcanum.api.TurnStep.End -> state.turn.active != player
            else -> false
        }
    }

    /** Whether [player] can now activate an ability of a permanent that can be activated in no other step ("Activate only during the
     * end of combat step", CR 602.5b): its costs can be paid and it has what it needs to target. The options are searched only when
     * a permanent has such an ability. */
    private fun onlyNow(state: GameState, player: PlayerId, view: arcanum.engine.view.View?): Boolean {
        val seen = view ?: arcanum.engine.Engine.view(state)
        val abilities = state.battlefield.flatMap { id ->
            seen[id]?.characteristics?.abilities.orEmpty()
                .filter { a -> (a.ability as? arcanum.api.Ability.Activated)?.rules?.condition?.let { onlyIn(it, state.turn.step) } == true }
                .map { id to it.origin }
        }
        return abilities.isNotEmpty() && arcanum.engine.Engine.options(state, player, seen, EnginePreferences.of(state))
            .any { it is Input.Activate && (it.source to it.ability) in abilities }
    }

    /** Whether [condition] holds in no step but [step]. */
    private fun onlyIn(condition: arcanum.api.Condition, step: arcanum.api.TurnStep): Boolean = when (condition) {
        is arcanum.api.Condition.StepIs -> condition.step == step
        is arcanum.api.Condition.And -> condition.all.any { onlyIn(it, step) }
        else -> false
    }
}

/** A game's state [model] at event [at], kept between submissions (the server keeps active games warm, I-D54 §4). */
class LiveState(val at: String, val model: GameModel)

/**
 * The server's order (I-D54 §3, I-D56 §8): submissions are taken in arrival order. A player adds real inputs only at
 * their local head ([LocalHeads]): a submission at P first moves its author's local head to P (P at or past it on the
 * main line), then
 * - P is the head: appended (a table-only event may be made there by an author who is behind: it doesn't move their
 *   local head, I-D56 §6);
 * - only other table-only events follow P, none touching what the submission's table changes touch ([commutes]): they
 *   decide nothing and the engine state is P's, so the event is made on the head instead (I-D56 §6: they never make an
 *   input stale; the device slips them in under its pending events the same way, [GameSession]);
 * - the next main-line event after P is an assumed input about the author: the same input confirms it ([Confirmed]: the
 *   author's local head moves past it and the submission is dropped as a duplicate); any other input (a mana ability
 *   or special action first included) is a branch: the new event's parent is P, it starts a new line, and the old line
 *   after P is discarded (kept in storage, shown to nobody);
 * - the next main-line event after P is the other player's assumed opening answer about the author (their assumed keep or
 *   its stand-in bottom choice, HIS-096) and the author's answer is another: the submission is made on P without a new
 *   line and the other player's line after P is made again on top of it ([Reapplied], [Reapply], HIS-115): it stands as far
 *   as it comes out the same for them, and from the first event that doesn't the game branches;
 * - the next main-line event after P is the other player's own input that the author's submission assumed for them
 *   (the same event, [duplicate]): their real answer came first, and the submission is dropped as its duplicate too
 *   ([Confirmed]; owner 2026-11-07, SYS-077);
 * - the author's concession at P is a branch too (I-D56 §11: the result never depends on what they haven't seen), its
 *   new line started by the server when the device didn't (a concession made at the device's head while an event was
 *   still on its way to it, CR 104.3a: conceding is taken at any time);
 * - otherwise: `stale`.
 * An assumed input is taken only at its author's own local head (I-D56 §6: never from a player who is behind). A
 * submission dropped as the duplicate of a main-line event ([duplicate]: the same event made on the same board) stands
 * for that event: the author's later submissions made on it are taken on that event instead ([Confirmed.alias], [accept]'s
 * aliases), so a confirmation that crossed the other player's assumption on the wire costs the author nothing (owner
 * 2026-11-07: "if you confirm something that is assumed, that's just a noop").
 * The invariant this keeps: unconfirmed assumptions on the main line are about one player, so there is never more than
 * one tentative line. The state at the parent is [warm]'s when it is there or near ([GameHistory.move]), else a
 * checkpoint and the events after it ([GameHistory.stateAt]).
 */
object Acceptance {
    sealed interface Result
    /** The accepted [event] and the state after it ([live]); [discarded]: the first event of the line it discarded;
     * [authorHead]: the author's local head moves to it (not for a table-only event added at the head while the author
     * is behind: it confirms nothing, I-D56 §6). */
    class Accepted(val event: GameEvent, val live: LiveState, val discarded: String? = null, val authorHead: Boolean = true) : Result
    /** The submission confirmed the assumed input [event] about its author, or was the author's assumption of the other
     * player's own input [event] that came first, and was dropped. [alias]: the submission's id when it was [event]'s
     * [duplicate] (the same event on the same board): the author's later submissions made on it are taken on [event]. */
    class Confirmed(val event: String, val alias: String? = null) : Result
    /**
     * HIS-115: the submission was the author's real opening answer at the other player's assumed opening answer about them
     * ([discarded], the first event of the line it replaces): [event] is made on its parent without a new line, and
     * [reapply]'s events (the other player's line made again on top of it) follow it; [live] is the state after the last of
     * them. When [Reapply.Result.stoppedAt] is set, the rest of the old line was taken back as a branch and a new line is
     * due at the new head (the line counter moves on to [nextLine], [Rewind.lineDue]).
     */
    class Reapplied(val event: GameEvent, val reapply: Reapply.Result, val live: LiveState, val discarded: String, val nextLine: Int) : Result

    /**
     * Accepts [sent] by [author] on the main line ending at [head] with each player's local head [heads] (a player
     * without one is at the root); [nextLine] is the line a branch starts (one past the line counter: while the head's
     * line is behind the counter, after a rewind, an event at the head starts the counter's line, [Rewind.lineDue]); [rewind]: the
     * open undo request (HIS-210): it holds back everything but a concession from where it was asked (the requester's local
     * head, a move at the tip of their line) on, while the author's answer at an unconfirmed assumption about them before
     * that point is taken as without it ([beforeRequest]: confirming moves them toward the request, a different answer
     * branches and the request goes with the discarded line); [aliases]: the author's earlier submissions dropped as duplicates of
     * main-line events, by id ([Confirmed.alias]): a submission made on one is taken on its event; [reveals]: the game's
     * assume reveal settings, the cards the information rule lets through (LOB-135), and its reshuffle switches (HIS-042):
     * a branch's new line reshuffles with "Reshuffle libraries on branch", the line due at the head with the switch of
     * its kind ([lineBranch]: the line counter's line is a branch's, HIS-194, else an undo's). Refused ([Refusal]),
     * or accepted with a new event, [warm] is used up.
     */
    fun accept(history: GameHistory, head: String, warm: LiveState?, sent: Submission, author: PlayerId,
        heads: Map<PlayerId, String>, nextLine: Int, rewind: org.asyncttwiz.protocol.EngineRewindRequest? = null, aliases: Map<String, String> = emptyMap(),
        reveals: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE,
        ids: () -> String = { error("No ids for re-made events") }, quick: Set<PlayerId> = emptySet(), lineBranch: Boolean = false,
        autoplay: Map<PlayerId, Autoplay> = emptyMap()): Result {
        val submission = aliases[sent.parentId]?.let { sent.copy(parentId = it) } ?: sent
        val concession = submission.acts.filterIsInstance<Act.Perform>().firstOrNull()?.input.let { it is Input.Concede && it.player == author }
        var used: LiveState? = null
        try {
            if (rewind != null && !concession && !beforeRequest(history, head, submission, author, heads, rewind)) throw Refusal("rewindRequested")
            if (submission.id == history.store.rootId || history.store.node(submission.id) != null) throw Refusal("Event ${submission.id} exists")
            val own = heads[author] ?: history.store.rootId
            val ahead = MainLine.after(history, head, own) ?: throw Refusal("stale")
            val parent = submission.parentId
            val at = if (parent == own) 0 else ahead.indexOfFirst { it.id == parent } + 1
            if (parent != own && at == 0) throw Refusal("stale")
            // I-D56 §6: assumed inputs only by a player whose own local head is where they are made
            if (submission.acts.any { it is Act.Perform && it.assumed } && parent != own) throw Refusal("stale")
            val rest = ahead.drop(at)
            fun state(id: String): GameModel =
                (if (warm == null) history.stateAt(id) else history.move(warm.model, warm.at, id)).also { used = LiveState(id, it) }
            if (rest.all { commutes(it, submission.table) } && (rest.isEmpty() || submission.acts.firstOrNull() !is Act.NewLine || concession)) {
                // At the head, or made on the head over other table-only events (the same engine state)
                val model = state(head)
                // After a rewind that added no event, the next event at the head starts the new line (§9)
                val due = Rewind.lineDue(model, nextLine - 1)
                val acts = when {
                    due != null && concession -> listOf(Act.NewLine(due)) + submission.acts.filter { it !is Act.NewLine }
                    due != null -> if (submission.acts.firstOrNull() == Act.NewLine(due)) submission.acts else throw Refusal("stale")
                    concession -> submission.acts.filter { it !is Act.NewLine }
                    else -> submission.acts
                }
                if (due == null && acts.firstOrNull() is Act.NewLine) throw Refusal("stale")
                val others = model.engine.players.map { it.id }.filter { it != author }.map { heads[it] ?: history.store.rootId }
                val tentative = others.any { other -> tentativeFor(history, head, other, author) }
                val event = Authority.make(model, submission.copy(parentId = head, acts = acts), author,
                    Authority.Rules(nextLine = due, tentative = tentative, reveals = reveals, quick = quick, autoplay = autoplay, reshuffle = reveals.reshuffles(lineBranch)))
                return Accepted(event, LiveState(event.id, model), authorHead = event.engine?.steps.orEmpty().any { it.input != null } || parent == own)
            }
            val next = rest.first()
            val first = submission.acts.filterIsInstance<Act.Perform>().firstOrNull()
            val assumed = next.assumed
            // An assumed step always has its input ([GameEvent.assumed]), so [about] is set only with it.
            val assumedInput = assumed?.input
            val players = (heads.keys + author).distinct()
            val about = assumed?.let { step -> assumedAbout(step, next, players) }
            // The author's assumption of the other player's input, which that player's own same input came before
            if (first != null && first.assumed && next.assumed == null && next.author != author.value && duplicate(submission, next))
                return Confirmed(next.id, alias = submission.id)
            if (first == null || first.assumed) throw Refusal("stale")
            if (about != author && !concession) throw Refusal("stale")
            if (about == author && !concession && assumedInput != null && confirms(first.input, assumedInput))
                return Confirmed(next.id, alias = submission.id.takeIf { duplicate(submission, next) })
            // HIS-115: another opening answer at the assumed keep (or its stand-in bottom): made on P on the same line, and the
            // other player's line made again on top of it
            var atParent: GameModel? = null
            if (about == author && !concession && assumed?.assumedBy != null) {
                val model = state(parent).also { atParent = it }
                if (Reapply.opening(next, model.engine)) {
                    val oldBase = model.copy()
                    val event = Authority.make(model, submission.copy(acts = submission.acts.filter { it !is Act.NewLine }), author,
                        Authority.Rules(reveals = reveals, quick = quick, autoplay = autoplay))
                    val result = Reapply.run(oldBase, model, event.id, rest, assumed.assumedBy, ids)
                    return Reapplied(event, result, LiveState(result.events.lastOrNull()?.id ?: event.id, model), next.id, nextLine)
                }
            }
            // A branch at the author's local head: a new line, the old line after it discarded. A concession's line is
            // the server's to start when the device didn't (it conceded at what it showed as the head, §11)
            val acts = when {
                concession -> listOf(Act.NewLine(nextLine)) + submission.acts.filter { it !is Act.NewLine }
                submission.acts.firstOrNull() is Act.NewLine -> submission.acts
                else -> throw Refusal("newLine")
            }
            val model = atParent ?: state(parent)
            val event = Authority.make(model, submission.copy(acts = acts), author, Authority.Rules(nextLine = nextLine, reveals = reveals, quick = quick, autoplay = autoplay,
                reshuffle = reveals.reshuffleOnBranch))
            return Accepted(event, LiveState(event.id, model), discarded = next.id)
        } catch (refusal: Refusal) {
            refusal.state = used ?: warm
            throw refusal
        }
    }

    /**
     * HIS-210, HIS-187, HIS-097 (owner 2026-12-12, problem report FRY44N): whether [submission] by [author] is their answer
     * at an unconfirmed assumption about them that comes before the point the open undo [request] was asked from (the
     * requester's local head in [heads]). The request is a move at the tip of the requester's line: it doesn't hold the other
     * player back until they reach it. Such an answer is taken as if no request were open: the same answer confirms the
     * assumption (the player moves on toward the request), a different one branches and the request goes with the line it
     * discards ([requestDiscarded]). The device's rule is the same ([GameDevice.requestReached]). The requester's own
     * submissions and anything made from the request point on are held back as ever.
     */
    fun beforeRequest(history: GameHistory, head: String, submission: Submission, author: PlayerId, heads: Map<PlayerId, String>,
        request: org.asyncttwiz.protocol.EngineRewindRequest): Boolean {
        if (request.by == author.value) return false
        val point = heads[PlayerId(request.by)] ?: return false
        val own = heads[author] ?: history.store.rootId
        val ahead = MainLine.after(history, head, own) ?: return false
        val parent = submission.parentId
        val at = if (parent == own) 0 else ahead.indexOfFirst { it.id == parent } + 1
        if (parent != own && at == 0) return false
        val rest = ahead.drop(at)
        val next = rest.firstOrNull() ?: return false
        val step = next.assumed ?: return false
        if (step.input == null) return false
        val first = submission.acts.filterIsInstance<Act.Perform>().firstOrNull() ?: return false
        if (first.assumed) return false
        if (assumedAbout(step, next, (heads.keys + author).distinct()) != author) return false
        return rest.any { it.id == point }
    }

    /**
     * HIS-210 (owner 2026-12-12): where [author]'s own undo, asked while the other player's open undo [request] is ahead of
     * them, branches: the first unconfirmed assumption about [author] after their local head (in [heads]) on the main line
     * ending at [head], when the point the request was asked from (the requester's local head) lies at or after it; null
     * when it isn't so (their own request, the point not past such an assumption: the request holds their undo as ever).
     * Their undo is a move at their tip that differs from what the requester assumed: the line from this event on goes
     * (the requester's moves built on it with their request) at once, whatever then becomes of the undo, as when they
     * answer that assumption differently ([beforeRequest]). The device's rule is the same ([GameDevice.ownUndoBranch]).
     */
    fun undoBranch(history: GameHistory, head: String, author: PlayerId, heads: Map<PlayerId, String>,
        request: org.asyncttwiz.protocol.EngineRewindRequest): GameEvent? {
        if (request.by == author.value) return null
        val point = heads[PlayerId(request.by)] ?: return null
        val own = heads[author] ?: history.store.rootId
        val ahead = MainLine.after(history, head, own) ?: return null
        val players = (heads.keys + author).distinct()
        val at = ahead.indexOfFirst { e -> e.assumed?.let { s -> s.input != null && s.assumedBy != author && assumedAbout(s, e, players) == author } == true }
        if (at < 0) return null
        return ahead[at].takeIf { ahead.drop(at).any { it.id == point } }
    }

    /** HIS-210: whether the open undo [request] went with the line a branch or a re-apply took off the main line ([gone]: the
     * discarded events' ids): the point it was asked from (the requester's local head in [heads] before it) never comes. */
    fun requestDiscarded(request: org.asyncttwiz.protocol.EngineRewindRequest, heads: Map<PlayerId, String>, gone: Set<String>): Boolean =
        heads[PlayerId(request.by)] in gone || request.target in gone

    /**
     * Whether [event], another event on the main line before a submission lands, lets the submission be made after it
     * as if it weren't there (I-D56 §6): it is table-only (no engine part and no line moved: the engine state is the
     * same) and writes none of the table parts [table] (the submission's table changes) writes. The server makes such a
     * submission on the head ([accept]); a device slips such an event in under its pending events and open draft
     * ([GameSession.received]) by the same rule, so both make the same event.
     */
    fun commutes(event: GameEvent, table: List<TableChange>): Boolean =
        event.engine == null && event.table.none { it is TableChange.LineMoved } &&
            Concerns.tableWrites(event.table).none { it in Concerns.tableWrites(table) }

    /**
     * Whether a player's answer at a decision stop whose first input is [first] confirms the assumed input [assumed]
     * about them (I-D56 §8, §18.7): only the first input is compared (canonically, [same]); what else the answer holds
     * (later inputs, table changes) is the player's next action after the confirmed event, not part of the
     * confirmation. One rule for the server ([accept]) and the device ([GameDevice.act], [GameDevice.send]).
     */
    fun confirms(first: Input, assumed: Input): Boolean = same(first, assumed)

    /**
     * Whether [submission], made on [event]'s parent, is the same event as [event] but for who made it (owner 2026-11-07,
     * SYS-077): the same inputs in the same order (compared canonically, [same]: one side's own input and the other's
     * assumption of it alike), the same new line and the same table changes, so it gives the same board (the engine is
     * deterministic and the random answers are the line's). One rule for the server ([accept]) and the device
     * ([GameSession.received]).
     */
    fun duplicate(submission: Submission, event: GameEvent): Boolean {
        val acts = submission.acts.filterIsInstance<Act.Perform>().map { it.input }
        val inputs = event.engine?.steps.orEmpty().mapNotNull { it.input }
        return acts.size == inputs.size && acts.zip(inputs).all { (a, b) -> same(a, b) } &&
            submission.acts.filterIsInstance<Act.NewLine>().map { it.number } == listOfNotNull(event.startsLine) &&
            submission.table == event.table.filter { it !is TableChange.LineMoved }
    }

    /** Whether the main line after [other]'s local head holds an assumption of [author]'s: [author]'s line is
     * tentative (I-D56 §2). */
    fun tentativeFor(history: GameHistory, head: String, other: String, author: PlayerId): Boolean =
        MainLine.after(history, head, other)?.any { it.assumed?.assumedBy == author } ?: true

    /** Whom the assumed [step] of [event] is about: the input's player, or for an answer the player who isn't its
     * assumer (two players, I-D56). */
    fun assumedAbout(step: EngineStep, event: GameEvent, players: List<PlayerId>): PlayerId? {
        val input = step.input ?: return null
        val named = when (input) {
            is Input.PassPriority -> input.player
            is Input.DeclareBlockers -> input.player
            is Input.SetupAnswer -> input.player
            else -> null
        }
        return named ?: players.firstOrNull { it != step.assumedBy }
    }

    /** The same engine input, compared canonically (blocks as a set, I-D56 §8). */
    fun same(a: Input, b: Input): Boolean = when {
        a is Input.DeclareBlockers && b is Input.DeclareBlockers -> a.player == b.player && a.blocks.toSet() == b.blocks.toSet()
        else -> a == b
    }
}

/** A game's main line (I-D56 §2): the line of events ending at the head. */
object MainLine {
    /** The events after [from] up to [head], oldest first, when [from] is on the main line (the root or an event at or
     * before the head); else null. */
    fun after(history: GameHistory, head: String, from: String): List<GameEvent>? {
        if (from == head) return emptyList()
        val depth = if (from == history.store.rootId) 0 else history.store.node(from)?.depth ?: return null
        // One read of the line however far back [from] is (I-D54 §4: no query per event)
        val nodes = history.store.ancestors(head, depth)
        val last = nodes.lastOrNull() ?: return null
        if (last.depth != depth + 1 || last.event.parentId != from) return null
        return nodes.asReversed().map { it.event }
    }
}

/** The information rule (I-D56 §5): what going on would show a player that they couldn't see. */
object InformationRule {
    /**
     * The cards [changes] (made on [before]) show [viewer] at some moment that weren't visible to them in [before]
     * ([Host.revealed]: compared by card, looks and reveals in passing included), apart from cards of their own library
     * (protected by the reseed, §9) and the cards the game's [allowed] settings let through (LOB-135: the other player's
     * library, their hand; where the card was in [before]).
     */
    fun revealing(before: GameState, changes: List<Change>, viewer: PlayerId,
        allowed: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE): Set<arcanum.engine.state.CardId> =
        revealing(Before(before, null), changes, viewer, null, allowed)

    /** [revealing] on [before] with the views known ([Before.view]; [after]: the view of [before]'s state with [changes]
     * made), so the layers aren't worked out again; null ones are worked out. */
    fun revealing(before: Before, changes: List<Change>, viewer: PlayerId, after: arcanum.engine.view.View?,
        allowed: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE): Set<arcanum.engine.state.CardId> =
        Host.revealed(before.state, changes, viewer, before.view, after).filterTo(mutableSetOf()) { card ->
            before.state.current(card)?.let { !passes(it, viewer, allowed) } ?: true
        }

    /** Whether [card] (where it is before an event) may be shown to [viewer] on a tentative line: a card of their own
     * library always; with [allowed]'s settings, a card of the other player's library or hand (LOB-135). */
    private fun passes(card: arcanum.engine.state.GameObject, viewer: PlayerId, allowed: org.asyncttwiz.protocol.AssumeReveals): Boolean =
        when (card.zone) {
            Zone.Library -> card.owner == viewer || allowed.libraryAllowed
            Zone.Hand -> card.owner != viewer && allowed.hands
            else -> false
        }

    /** The state before an event, kept for the rule's check: a copy of the model's engine state, with its view when the
     * model had it kept (null: worked out if the check needs it). */
    class Before(val state: GameState, val view: arcanum.engine.view.View?) {
        /** [otherOutcomes]' findings on this state, per random step of the event being made (worked out once, however
         * often the growing event is checked again). */
        internal val outcomes = mutableMapOf<String, Outcomes>()

        companion object {
            fun of(model: GameModel): Before = Before(model.engine.deepCopy(), model.keptView())
        }
    }

    /** Whether [event]'s random answers include a result players see (a coin flip, a die roll, a random choice; a
     * shuffle's order is hidden and a new line reshuffles it anyway): something new for undo (HIS-087, HIS-203). */
    fun randomResult(event: GameEvent, before: GameState): Boolean = randomResult(event.engine?.steps.orEmpty(), before)

    /** [randomResult] of the engine [steps] made on [before] (an event being made). With [allowed]'s hands setting
     * (LOB-135), a random pick among cards of a hand other than [viewer]'s (a random discard) isn't one: it shows only
     * cards of that hand, which the setting lets through. */
    fun randomResult(steps: List<EngineStep>, before: GameState, viewer: PlayerId? = null,
        allowed: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE): Boolean =
        randomSteps(steps, before, viewer, allowed).isNotEmpty()

    /**
     * TRN-067, LOB-152 (owner 2026-12-05): whether [steps] (made on [before] on a tentative line) hold back for a random
     * result: only while the game's "Reshuffle libraries on branch" is off ([allowed]). With it on, a branch works random
     * results out again (HIS-192), as it reshuffles the libraries, so a result seen on a line that is discarded is never
     * the one that stands; off, the new line would give the same results, so seeing one would tell what is coming.
     */
    fun holdsRandom(steps: List<EngineStep>, before: GameState, viewer: PlayerId,
        allowed: org.asyncttwiz.protocol.AssumeReveals): Boolean =
        !allowed.reshuffleOnBranch && randomResult(steps, before, viewer, allowed)

    /** The indices in [steps] (made on [before]) of the answers to random decisions whose results players see ([randomResult]). */
    private fun randomSteps(steps: List<EngineStep>, before: GameState, viewer: PlayerId?,
        allowed: org.asyncttwiz.protocol.AssumeReveals): List<Int> {
        if (steps.none { it.input is Input.Answer }) return emptyList()
        val state = before.deepCopy()
        val found = mutableListOf<Int>()
        for ((i, step) in steps.withIndex()) {
            val d = state.pending?.decision as? Decision.Random
            val input = step.input
            if (d != null && input is Input.Answer && input.decision == d.id) {
                val what = d.what
                val shuffle = what is arcanum.engine.decision.RandomKind.Objects && what.library.isNotEmpty()
                val handPick = allowed.hands && viewer != null && what is arcanum.engine.decision.RandomKind.Objects &&
                    what.among.isNotEmpty() && what.among.all { id -> state.obj(id)?.let { it.zone == Zone.Hand && it.owner != viewer } == true }
                if (!shuffle && !handPick && !intoLibrary(what, step.changes)) found += i
            }
            step.changes.forEach { state.apply(it) }
        }
        return found
    }

    /** How many outcomes [otherOutcomes] tries at most per random result before it holds back without knowing. */
    const val OUTCOME_CAP = 64
    /** How many passes one outcome is followed at most. */
    private const val OUTCOME_PASSES = 40

    /** What [otherOutcomes] found. */
    sealed interface Outcomes {
        /** No outcome shows anything held back. */
        data object Nothing : Outcomes
        /** An outcome would show a hidden card ([why], for the log). */
        data class Cards(val why: String) : Outcomes
        /** Too many outcomes to try: held back as a random result, without a false reason ([why], for the log). */
        data class Unknown(val why: String) : Outcomes
    }

    /** How many outcomes [otherOutcomes] has followed to their end (for tests: the cache works it out once). */
    internal var outcomesFollowed = 0L

    /**
     * TRN-067 (owner 2026-12-05; abreview #9, review of fix/coin-flip-assume): whether some outcome of [steps]' random results
     * (made on [before]) would show [viewer] what the information rule holds back ([revealing], with [allowed]), so that the
     * hold-back never depends on how a coin lands (else a greyed Assume, a stop or their words would tell the result before
     * it happens, and a free undo of an earlier action would roll it again on a new line).
     *
     * Every outcome of each random result players see ([randomSteps]), the one made among them, is followed the same way
     * from the state before it, whatever was made after it: the answer, then the random results that follow it (every way
     * each can come out; a full random order, a shuffle's, only one way: it shows no card), and every player's pass while
     * what resolved and what it put on the Stack are still there (the Stack back below the resolving object; a random result
     * outside a resolution: nothing more). A choice ends it, judged by what was shown so far. So which outcome was made
     * never changes what is found. Each random step's finding is kept on [before] ([Before.outcomes]). More than [cap]
     * outcomes of one random result: [Outcomes.Unknown].
     */
    fun otherOutcomes(before: Before, steps: List<EngineStep>, viewer: PlayerId,
        allowed: org.asyncttwiz.protocol.AssumeReveals, cap: Int = OUTCOME_CAP): Outcomes {
        val randoms = randomSteps(steps, before.state, viewer, allowed).toSet()
        if (randoms.isEmpty()) return Outcomes.Nothing
        val state = before.state.deepCopy()
        val made = mutableListOf<Change>()
        for ((i, step) in steps.withIndex()) {
            if (i in randoms) {
                val d = state.pending?.decision as? Decision.Random
                if (d != null) {
                    val found = before.outcomes.getOrPut("$i:${d.id.value}:${made.size}:$cap") {
                        OutcomeProbe(before, viewer, allowed, cap, (state.stack.size - 1).coerceAtLeast(0)).branch(state.deepCopy(), d, made.toList(), emptyList())
                    }
                    if (found != Outcomes.Nothing) return found
                }
            }
            step.changes.forEach { state.apply(it) }
            made += step.changes
        }
        return Outcomes.Nothing
    }

    /** One random result's outcomes followed ([otherOutcomes]): [baseline] the Stack's size below the resolving object. */
    private class OutcomeProbe(val before: Before, val viewer: PlayerId, val allowed: org.asyncttwiz.protocol.AssumeReveals,
        val cap: Int, val baseline: Int) {
        var tried = 0

        /** Every answer to [d] on [s] (made since [before]: [so]), each followed. */
        fun branch(s: GameState, d: Decision.Random, so: List<Change>, path: List<String>): Outcomes {
            val answers = answers(d.what, cap) ?: return Outcomes.Unknown("more than $cap outcomes of ${d.id.value} (${d.what})")
            for (answer in answers) {
                if (++tried > cap) return Outcomes.Unknown("more than $cap outcomes to try")
                val copy = s.deepCopy()
                val outcome = runCatching { Engine.perform(copy, Input.Answer(d.id, answer), EnginePreferences.of(copy)) }.getOrNull() ?: continue
                outcome.changes.forEach { copy.apply(it) }
                val found = follow(copy, so + outcome.changes, path + "${d.id.value}=$answer")
                if (found != Outcomes.Nothing) return found
            }
            return Outcomes.Nothing
        }

        /** [s] on from an answer: the random results after it, every player's pass while the resolution's Stack is there. */
        fun follow(s: GameState, so: List<Change>, path: List<String>): Outcomes {
            val changes = so.toMutableList()
            for (pass in 0 until OUTCOME_PASSES) {
                if (Engine.result(s) != null) break
                val pending = s.pending?.decision
                if (pending is Decision.Random) return branch(s, pending, changes, path)
                if (pending != null || s.stack.size <= baseline) break
                val holder = s.priority.holder ?: break
                val outcome = runCatching { Engine.perform(s, Input.PassPriority(holder), EnginePreferences.of(s)) }.getOrNull() ?: break
                outcome.changes.forEach { s.apply(it) }
                changes += outcome.changes
            }
            outcomesFollowed++
            val shown = revealing(Before(before.state, before.view), changes, viewer, null, allowed)
            return if (shown.isEmpty()) Outcomes.Nothing else Outcomes.Cards("the outcome ${path.joinToString()} would show cards ${shown.map { it.value }}")
        }
    }

    /** Every answer a random decision of [what] may get, or null when there are more than [cap]: a pick in every order it
     * can come out in; a full random order (a shuffle, a random bottom order) only one way, as it shows no card. */
    private fun answers(what: arcanum.engine.decision.RandomKind, cap: Int): List<Answer>? = when (what) {
        arcanum.engine.decision.RandomKind.CoinFlip -> listOf(Answer.CoinFlip(true), Answer.CoinFlip(false))
        is arcanum.engine.decision.RandomKind.Die -> {
            var rolls = listOf(emptyList<Int>())
            repeat(what.count) { if (rolls.size * what.sides > cap) return null; rolls = rolls.flatMap { r -> (1..what.sides).map { r + it } } }
            rolls.map { Answer.DieRolls(it) }
        }
        is arcanum.engine.decision.RandomKind.Objects ->
            if (what.library.isNotEmpty() || what.count >= what.among.size) listOf(Answer.RandomObjects(what.among.take(what.count)))
            else {
                var picks = listOf(emptyList<arcanum.engine.state.ObjectId>())
                repeat(what.count) {
                    picks = picks.flatMap { p -> what.among.filter { it !in p }.map { p + it } }
                    if (picks.size > cap) return null
                }
                picks.map { Answer.RandomObjects(it) }
            }
    }

    /** Problem report KZBKLR: whether [what] only orders cards that its step ([changes]) puts into a library ("Put the rest on
     * the bottom of your library in a random order"): all of them, so nothing is picked, and a library's order is hidden, as a
     * shuffle's is. */
    private fun intoLibrary(what: arcanum.engine.decision.RandomKind, changes: List<Change>): Boolean {
        if (what !is arcanum.engine.decision.RandomKind.Objects || what.among.isEmpty() || what.count != what.among.size) return false
        val moves = changes.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.filter { it.before.id in what.among }
        return moves.map { it.before.id }.toSet() == what.among.toSet() && moves.all { it.to == Zone.Library }
    }
}
