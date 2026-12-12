package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.asyncttwiz.protocol.GameWire

/**
 * Macros (owner, 2026-12-06): a recorded round of the player's own actions, repeated. In the rules a repeat is a shortcut
 * (CR 732.2a): "this sequence of actions, N times", assuming the other players pass at every point of every round as premoves
 * do (I-D57). A [Macro] is the player's own inputs of one round ([MacroStep]), each object they name with a [Qualifier]
 * saying how later rounds choose it; saved in the player's [PlaySettings] for the game (a rematch starts with none).
 */
@Serializable
data class Macro(val id: String, val steps: List<MacroStep>)

/**
 * How a later round chooses an object a step named (spec point 3). Objects change identity as they change zones (CR 400.7), so
 * "the same one" follows the card, not the object; a token that left the battlefield ceases to exist (CR 704.5d).
 */
@Serializable
sealed interface Qualifier {
    /** "This exact one": that very card, through its zone changes (a persist creature returned, a land sacrificed and returned,
     * an artifact recycled through the graveyard; CR 400.7), or that token while it exists (CR 704.5d). [id]: as recorded. */
    @Serializable @SerialName("exact") data class ThisExact(val id: ObjectId) : Qualifier
    /** "Made this round": the [nth] object (in the order they appeared) that entered a zone after step [step]'s input and
     * before the next step's (a token it created, a card it returned), in the same round. */
    @Serializable @SerialName("made") data class MadeThisRound(val step: Int, val nth: Int) : Qualifier
    /** "Newest to enter": among the objects that fit, the one that entered its zone last (its timestamp, CR 613.7). */
    @Serializable @SerialName("newest") data object Newest : Qualifier
    /** "Oldest": among the objects that fit, the one that entered its zone first. */
    @Serializable @SerialName("oldest") data object Oldest : Qualifier
    /** "Named <name>": any object with that name, cards and tokens alike (the first that fits, as the game lists them). */
    @Serializable @SerialName("named") data class Named(val name: String) : Qualifier
    /** "Any that fits": the first legal one as the game lists them (the same on every device); for a mana payment the game's
     * suggested payment. */
    @Serializable @SerialName("any") data object AnyFits : Qualifier
    /** "Ask me": the repeat stops at this step each round and the player answers it themselves. */
    @Serializable @SerialName("ask") data object AskMe : Qualifier
    /** "The same answer": a mode, a yes or no, a number, an option or a payment answered as recorded. */
    @Serializable @SerialName("same") data object SameAnswer : Qualifier
}

/**
 * One object a recorded step named: [recorded] as it was, how later rounds choose it ([qualifier]), its [name], the ATW card id
 * to draw it by ([card]; a token's is its engine card id, drawn from its definition), whether it is a [token]. [made]: the step
 * of this round that made it, when one did ("Made this round" offered); [existed]: it was there before the round ("This exact
 * one" offered). [differs]: other qualifiers pick another object at this choice in the recorded round, so the guess is worth a
 * look (spec point 4).
 */
@Serializable
data class MacroSlot(
    val recorded: ObjectId,
    val qualifier: Qualifier,
    val name: String,
    val card: String? = null,
    val token: Boolean = false,
    val made: Qualifier.MadeThisRound? = null,
    val existed: Boolean = true,
    val differs: Boolean = false,
) {
    /** The qualifiers a chip offers for it, as the spec lists them ("This exact one" for a token too: once it has left the
     * battlefield it is gone, CR 704.5d, and the repeat stops there). */
    val choices: List<Qualifier> get() = listOfNotNull(
        Qualifier.ThisExact(recorded), made, Qualifier.Newest, Qualifier.Oldest,
        Qualifier.Named(name).takeIf { name.isNotEmpty() }, Qualifier.AnyFits, Qualifier.AskMe)
}

/**
 * One of the player's own inputs in a recorded round: [input] as recorded (its object ids and its decision's id those of the
 * recorded round), [kind] what it is ("Pass", "Cast", "Activate", "PlayLand", "Attack", "Block", or the kind of the decision it
 * answers, [Decision.kind]), each object id in it ([slots], in the order [Macros.objectIds] reads them) and, for an answer
 * that isn't only objects, how its value is answered ([answer]: "The same answer" or "Ask me"; a mana payment "Any that fits",
 * the game's suggestion, or "The same answer"). [text]: the step in a few words.
 */
@Serializable
data class MacroStep(
    val input: Input,
    val kind: String,
    val slots: List<MacroSlot> = emptyList(),
    val answer: Qualifier? = null,
    val text: String = "",
) {
    /** Whether a later round stops here and asks the player. */
    val asks: Boolean get() = answer == Qualifier.AskMe || slots.any { it.qualifier == Qualifier.AskMe }

    /** The qualifiers its [answer] chip offers (none when it has none). */
    val answerChoices: List<Qualifier> get() = when {
        answer == null -> emptyList()
        kind == "ManaPayment" -> listOf(Qualifier.AnyFits, Qualifier.SameAnswer, Qualifier.AskMe)
        else -> listOf(Qualifier.SameAnswer, Qualifier.AskMe)
    }
}

/**
 * What every event of a repeat carries (spec points 8, 9): the repeat it belongs to ([run]), the macro's [steps], the rounds
 * asked for ([rounds], at most [Macros.MAX_ROUNDS]) and the [round] the event is part of. The last event of the repeat says how
 * it ended ([end]), when that was known as it was made.
 */
@Serializable
data class MacroMark(val run: String, val steps: Int, val rounds: Int, val round: Int, val end: MacroEnd? = null)

/** How a repeat ended. */
@Serializable
sealed interface MacroEnd {
    /** Every round asked for was made. */
    @Serializable @SerialName("done") data object Done : MacroEnd
    /** It stopped before the next round, which would have differed, for [reason] (in plain words, naming the step). */
    @Serializable @SerialName("stopped") data class Stopped(val reason: String) : MacroEnd
}

/** What the player asks of macros (Table actions, the recording band, the review panel, the playback band). */
@Serializable
sealed interface MacroCommand {
    /** Table actions → Record macro: a recording starts at the shown point. */
    @Serializable @SerialName("record") data object Record : MacroCommand
    /** The recording band's Stop: the review opens. */
    @Serializable @SerialName("stop-recording") data object StopRecording : MacroCommand
    /** The review's Cancel (or a recording dropped): nothing is saved; what was played stays played. */
    @Serializable @SerialName("cancel-recording") data object CancelRecording : MacroCommand
    /** A chip changed: step [step]'s slot [slot] (−1: its answer) chooses by [qualifier]. */
    @Serializable @SerialName("qualifier") data class SetQualifier(val step: Int, val slot: Int, val qualifier: Qualifier) : MacroCommand
    /** The review's "Repeat ×N": the macro is saved and repeated [rounds] times. */
    @Serializable @SerialName("repeat") data class Repeat(val rounds: Int) : MacroCommand
    /** Table actions → Macros: the saved macro [id] repeated [rounds] times. */
    @Serializable @SerialName("repeat-saved") data class RepeatSaved(val id: String, val rounds: Int) : MacroCommand
    /** Table actions → Macros: the saved macro [id] deleted. */
    @Serializable @SerialName("delete") data class Delete(val id: String) : MacroCommand
    /** The own repeat band's Stop: no more rounds are made. */
    @Serializable @SerialName("stop-run") data object StopRun : MacroCommand
    /** The playback band's "Stop here": playback stops at the next point inside the other player's repeat where you may act. */
    @Serializable @SerialName("stop-here") data object StopHere : MacroCommand
    /** The playback band's "Skip 10" ([rounds]) or "Skip to end" (null). */
    @Serializable @SerialName("skip") data class Skip(val rounds: Int?) : MacroCommand
}

/** What the table shows of macros now (from the device). */
@Serializable
data class MacroShown(
    /** The recording going on ([MacroDraft.reviewing] false) or under review (true). */
    val recording: MacroDraft? = null,
    /** The player's own repeat going on. */
    val run: MacroRunShown? = null,
    /** The other player's repeat being played back. */
    val playback: MacroPlayback? = null,
)

/** A recorded round's [steps] so far, each with its qualifiers. */
@Serializable
data class MacroDraft(val steps: List<MacroStep>, val reviewing: Boolean)

/** The player's own repeat: a [steps]-step macro, [rounds] asked, at [round]; [waiting]: why it waits (null: it goes on), or once it
 * [ended] how ("Repeated 10 times", "Stopped after 3 of 10: …"), [round] then the rounds made. */
@Serializable
data class MacroRunShown(val steps: Int, val rounds: Int, val round: Int, val waiting: String? = null, val ended: Boolean = false)

/** The other player's repeat played back: by [author] (an account), a [steps]-step macro ×[rounds], at [round]; [stopping]:
 * "Stop here" was pressed and playback stops at the next point inside it. */
@Serializable
data class MacroPlayback(val author: String, val steps: Int, val rounds: Int, val round: Int, val stopping: Boolean = false)

/** How macros are recorded and their steps worked out (owner, 2026-12-06), the same on every device. */
object Macros {
    /** The most rounds one repeat makes (spec point 10). */
    const val MAX_ROUNDS = 200
    /** The most steps a macro holds. */
    const val MAX_STEPS = 64
    /** The most objects one step names. */
    const val MAX_SLOTS = 32
    /** The most macros a game keeps for a player (the oldest goes). */
    const val MAX_SAVED = 20
    /** The longest text a macro or a mark holds. */
    const val MAX_TEXT = 300

    // ---- Object ids in inputs

    /** Each object id [input] names, in order (an object named twice counts twice): the step's slots. */
    fun objectIds(input: Input): List<ObjectId> {
        val out = mutableListOf<ObjectId>()
        walk(GameWire.json.encodeToJsonElement(Input.serializer(), input)) { id -> out += id; null }
        return out
    }

    /** [input] with its object ids replaced by [ids] (in [objectIds]' order) and, for an answer, its decision by [decision]. */
    fun substitute(input: Input, ids: List<ObjectId>, decision: DecisionId?): Input {
        var i = 0
        val json = walk(GameWire.json.encodeToJsonElement(Input.serializer(), input)) { _ ->
            val id = ids.getOrNull(i++) ?: error("Fewer ids than slots")
            GameWire.json.encodeToJsonElement(ObjectId.serializer(), id)
        }
        val made = GameWire.json.decodeFromJsonElement(Input.serializer(), json)
        return if (made is Input.Answer && decision != null) made.copy(decision = decision) else made
    }

    /** Walks [e], handing each object id string to [replace] (null keeps it); a decision's id (key "decision") is no object. */
    private fun walk(e: JsonElement, replace: (ObjectId) -> JsonElement?): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { (k, v) -> if (k == "decision") v else walk(v, replace) })
        is JsonArray -> JsonArray(e.map { walk(it, replace) })
        is JsonPrimitive -> if (e.isString) parseId(e.content)?.let { replace(it) ?: e } ?: e else e
        else -> e
    }

    private fun parseId(text: String): ObjectId? = when {
        text.startsWith("c:") && text.lastIndexOf('#') > 2 ->
            runCatching { GameWire.json.decodeFromJsonElement(ObjectId.serializer(), JsonPrimitive(text)) }.getOrNull()
        text.startsWith("s:") && text.length > 2 -> ObjectId.StackItem(text.substring(2))
        else -> null
    }

    // ---- Objects

    /** The objects that entered a zone in [changes] (a token created, a card moved, an ability put on the Stack), in order. */
    fun newObjects(changes: List<Change>): List<ObjectId> {
        val out = LinkedHashSet<ObjectId>()
        fun add(change: Change) {
            when (change) {
                is Change.ZoneChange -> change.moves.forEach { m -> out += m.after.id; m.parts.forEach { out += it.obj.id } }
                is Change.Created -> change.objects.forEach { out += it.obj.id }
                is Change.StackItemAdded -> out += change.item.id
                is Change.Simultaneous -> change.parts.forEach(::add)
                else -> Unit
            }
        }
        changes.forEach(::add)
        return out.toList()
    }

    /** Whether [id] is an object of [state] now (a card or token in a zone, or an item on the Stack). */
    fun exists(state: GameState, id: ObjectId): Boolean = state.objects.containsKey(id) || state.stackItems.containsKey(id)

    /** The object [id]'s card is now (CR 400.7: a card that changed zones is a new object), or null when it is gone (a token that
     * left the battlefield, CR 704.5d); a Stack item only as itself. */
    fun current(state: GameState, id: ObjectId): ObjectId? = when (id) {
        is ObjectId.Card -> if (state.objects.containsKey(id)) id else state.objects.keys.firstOrNull { it is ObjectId.Card && it.card == id.card }
        is ObjectId.StackItem -> id.takeIf { state.stackItems.containsKey(it) }
    }

    /** [id]'s name on [model] (its last known name once gone), or "". */
    fun nameOf(model: GameModel, id: ObjectId): String {
        val s = model.engine
        model.view()[id]?.characteristics?.name?.takeIf { it.isNotEmpty() }?.let { return it }
        s.stackItems[id]?.let { item -> return item.source?.let { nameOf(model, it) }?.takeIf { it.isNotEmpty() }?.let { "$it's ability" } ?: "an ability" }
        return arcanum.engine.Inspect.lastKnown(s, id)?.characteristics?.name ?: ""
    }

    /** When [id] entered its zone on [state] (CR 613.7), for "Newest" and "Oldest": its timestamp, a Stack item's place. */
    private fun entered(state: GameState, id: ObjectId): Long =
        state.obj(id)?.timestamp ?: state.stack.indexOf(id).toLong().takeIf { it >= 0 } ?: Long.MIN_VALUE

    // ---- Recording

    /**
     * The player [me]'s own steps among [events], played from [start] (the state the recording began at, used up): each input
     * they decided (not a random answer, an engine-automatic answer, a forced pass or the host's loop input; their pass the other
     * player's device assumed for them counts, HIS-232), with its slots'
     * guesses (spec point 3: an object an earlier step made → "Made this round", one there before the round → "This exact
     * one"; values → "The same answer"; a mana payment → "Any that fits"). [marks]: each slot also says whether other qualifiers
     * would choose another object there ([MacroSlot.differs]), which reads the player's options at each action.
     */
    fun record(start: GameModel, events: List<GameEvent>, me: PlayerId, marks: Boolean = false): List<MacroStep> {
        val m = start
        val before = m.engine.objects.keys.mapNotNull { (it as? ObjectId.Card)?.card }.toSet()
        val stackBefore = m.engine.stackItems.keys.toSet()
        val steps = mutableListOf<MacroStep>()
        val made = mutableListOf<MutableList<ObjectId>>()
        for (event in events) {
            for (step in event.engine?.steps.orEmpty()) {
                val input = step.input
                // The other player's device's assumption of the player's own pass is theirs too (HIS-232): a step of the round
                if (input != null && step.assumedBy != me && own(m, input, me) && steps.size < MAX_STEPS) {
                    steps += stepOf(m, input, me, made, before, stackBefore, marks)
                    made += mutableListOf<ObjectId>()
                }
                m.changing()
                step.changes.forEach { m.engine.apply(it) }
                made.lastOrNull()?.let { list -> newObjects(step.changes).forEach { if (it !in list) list += it } }
            }
            for (change in event.table) m.applyTable(change)
            m.afterEvent()
        }
        return steps
    }

    /**
     * [events] played on [model] (used up, the state they were made on) as a round of a repeat goes on after them: how many of
     * [me]'s own decisions they made (the steps they answered: an "Ask me" step's answer and what the player's device folded in
     * after it), with what each step made added to [made] (a new list per own decision, [Qualifier.MadeThisRound]).
     */
    fun follow(model: GameModel, events: List<GameEvent>, me: PlayerId, made: MutableList<MutableList<ObjectId>>): Int {
        var own = 0
        for (event in events) {
            for (step in event.engine?.steps.orEmpty()) {
                val input = step.input
                if (input != null && step.assumedBy != me && own(model, input, me)) { own++; made += mutableListOf<ObjectId>() }
                model.changing()
                step.changes.forEach { model.engine.apply(it) }
                made.lastOrNull()?.let { list -> newObjects(step.changes).forEach { if (it !in list) list += it } }
            }
            for (change in event.table) model.applyTable(change)
            model.afterEvent()
        }
        return own
    }

    /** Whether [input] on [model] (before it) is one of [me]'s own decisions a macro records. */
    fun own(model: GameModel, input: Input, me: PlayerId): Boolean {
        val s = model.engine
        when (input) {
            is Input.Concede, is Input.AgreedResult, is Input.StartGame, is Input.SetupAnswer, Input.MandatoryLoop, is Input.Cancel -> return false
            else -> {}
        }
        val d = s.pending?.decision
        if (input is Input.Answer && (d == null || d.id != input.decision || d is Decision.Random || d is Decision.NamedCard)) return false
        val player = WhoActs.playerOf(s, input) ?: return false
        if (Host.decider(s, player) != me) return false
        if (WhoActs.isAutomaticAnswer(model, input)) return false
        if (input is Input.PassPriority && Stops.forcedPass(model, player)) return false
        return true
    }

    private fun stepOf(m: GameModel, input: Input, me: PlayerId, made: List<List<ObjectId>>, before: Set<arcanum.engine.state.CardId>,
        stackBefore: Set<ObjectId>, marks: Boolean): MacroStep {
        val s = m.engine
        val d = (input as? Input.Answer)?.let { s.pending?.decision }
        val kind = d?.kind ?: kindOf(input)
        val ids = objectIds(input)
        val slots = ids.mapIndexed { i, id ->
            val existed = when (id) { is ObjectId.Card -> id.card in before; is ObjectId.StackItem -> id in stackBefore }
            val madeBy = made.withIndex().lastOrNull { id in it.value }?.let { (k, list) -> Qualifier.MadeThisRound(k, list.indexOf(id)) }
            val guess: Qualifier = if (existed || madeBy == null) Qualifier.ThisExact(id) else madeBy
            val obj = s.obj(id)
            val token = obj?.token == true
            MacroSlot(id, guess, nameOf(m, id), (id as? ObjectId.Card)?.card?.value, token, madeBy, existed)
        }.toMutableList()
        val answer: Qualifier? = when {
            d is Decision.ManaPayment -> Qualifier.AnyFits
            input is Input.Answer && valueAnswer(input.answer) -> Qualifier.SameAnswer
            else -> null
        }
        val step = MacroStep(input, kind, slots, answer, textOf(m, input, d))
        if (!marks || slots.isEmpty() || d is Decision.ManaPayment) return step
        // Spec point 4: a choice other qualifiers would make otherwise stands out
        val marked = slots.mapIndexed { i, slot ->
            val chosen = pick(slot.qualifier, step, i, m, me, made, emptySet())
            val differs = slot.choices.filter { it != slot.qualifier && it != Qualifier.AskMe }.any { q ->
                val other = pick(q, step, i, m, me, made, emptySet())
                other is Picked.Object && chosen is Picked.Object && other.id != chosen.id
            }
            slot.copy(differs = differs)
        }
        return step.copy(slots = marked)
    }

    /** Whether [answer] holds a value (a mode, yes or no, a number, an option) beside or instead of objects. */
    private fun valueAnswer(answer: Answer): Boolean = when (answer) {
        is Answer.Targets, is Answer.Objects, is Answer.Keep -> false
        else -> true
    }

    private fun kindOf(input: Input): String = when (input) {
        is Input.PassPriority -> "Pass"
        is Input.Cast -> "Cast"
        is Input.Activate -> "Activate"
        is Input.PlayLand -> "PlayLand"
        is Input.DeclareAttackers -> "Attack"
        is Input.DeclareBlockers -> "Block"
        else -> "Other"
    }

    private fun textOf(m: GameModel, input: Input, d: Decision?): String = when (input) {
        is Input.PassPriority -> "Pass"
        is Input.Cast -> "Cast ${nameOf(m, input.card)}"
        is Input.Activate -> "Activate ${nameOf(m, input.source)}"
        is Input.PlayLand -> "Play ${nameOf(m, input.card)}"
        is Input.DeclareAttackers -> "Attack"
        is Input.DeclareBlockers -> "Block"
        is Input.Answer -> when (d) {
            is Decision.ChooseObjects -> d.text
            is Decision.Targets -> "Choose targets"
            is Decision.May -> "${d.text.trimEnd().removeSuffix(".")}: ${if ((input.answer as? Answer.YesNo)?.yes == true) "Yes" else "No"}"
            is Decision.ManaPayment -> "Pay ${d.cost}"
            is Decision.ChooseOption -> (input.answer as? Answer.Option)?.chosen ?: "Choose"
            is Decision.Modes -> "Modes ${(input.answer as? Answer.Modes)?.chosen?.map { it + 1 }}"
            is Decision.Announce -> "${d.name} = ${(input.answer as? Answer.Number)?.value}"
            is Decision.ChooseNumber -> "Number ${(input.answer as? Answer.Number)?.value}"
            is Decision.OrderTriggers -> "Order triggers"
            else -> d?.kind ?: "Answer"
        }
        else -> kindOf(input)
    }.take(MAX_TEXT)

    // ---- Working a step out in a later round

    /** What a step's object choice came to. */
    sealed interface Picked {
        data class Object(val id: ObjectId) : Picked
        data class Failed(val why: String) : Picked
        data object Ask : Picked
    }

    /** What a step came to in a later round: the [input] to make, a stop ([why]), or the player asked ([Ask]). */
    sealed interface Resolution {
        data class Made(val input: Input) : Resolution
        data class Failed(val why: String) : Resolution
        data object Ask : Resolution
    }

    /**
     * Step [index] ([step]) of a later round on [model] (the state where the player [me] acts next), with [made] the objects each
     * earlier step of this round made ([Qualifier.MadeThisRound]): the input it makes, or why the round differs (spec point 6: a
     * different or new question, an object its qualifier can't choose, a cost no longer payable; the engine's own refusal comes
     * when it is made).
     */
    fun resolve(step: MacroStep, index: Int, model: GameModel, me: PlayerId, made: List<List<ObjectId>>): Resolution {
        val s = model.engine
        val d = s.pending?.decision
        val recorded = step.input
        if (recorded is Input.Answer) {
            if (d == null) return Resolution.Failed("no question to answer where ${step.text.lowercase()} was")
            if (d.kind != step.kind) return Resolution.Failed("a different question (${d.kind}) where ${step.kind} was asked")
        } else {
            if (d != null) return Resolution.Failed("a new question (${d.kind}) that no step answers")
            if (s.priority.holder != me) return Resolution.Failed("it isn't your priority")
        }
        if (step.asks) return Resolution.Ask
        if (recorded is Input.PassPriority) return Resolution.Made(Input.PassPriority(me))
        if (d is Decision.ManaPayment && step.answer != Qualifier.SameAnswer) {
            if (d.suggestion.isEmpty()) return Resolution.Failed("its cost can no longer be paid")
            return Resolution.Made(Input.Answer(d.id, Answer.ManaPayment(d.suggestion)))
        }
        val taken = mutableSetOf<ObjectId>()
        val ids = step.slots.mapIndexed { i, slot ->
            when (val p = pick(slot.qualifier, step, i, model, me, made, taken)) {
                is Picked.Object -> p.id.also { taken += it }
                is Picked.Failed -> return Resolution.Failed(p.why)
                Picked.Ask -> return Resolution.Ask
            }
        }
        return Resolution.Made(substitute(recorded, ids, d?.id))
    }

    /**
     * The objects slot [slot] of [step] may choose on [model] (null: the step doesn't list them, the engine judges): an answer's
     * from its decision's options, an action's object (its card or source) from the player's options of the same action.
     */
    fun candidates(step: MacroStep, slot: Int, model: GameModel, me: PlayerId): List<ObjectId>? {
        val s = model.engine
        val recorded = step.input
        if (recorded is Input.Answer) return when (val d = s.pending?.decision) {
            is Decision.Targets -> d.options.filterIsInstance<TargetRef.Object>().map { it.id }
            is Decision.ChooseObjects -> d.options
            is Decision.LegendRule -> d.among
            is Decision.Divide -> d.among.filterIsInstance<TargetRef.Object>().map { it.id }
            else -> null
        }
        if (slot != 0) return null
        val options by lazy { Engine.options(s, me, model.keptView(), EnginePreferences.of(s)) }
        return when (recorded) {
            is Input.Activate -> options.filterIsInstance<Input.Activate>().filter { it.ability == recorded.ability }.map { it.source }.distinct()
            is Input.Cast -> options.filterIsInstance<Input.Cast>().filter { it.way == recorded.way }.map { it.card }.distinct()
            is Input.PlayLand -> options.filterIsInstance<Input.PlayLand>().filter { it.face == recorded.face }.map { it.card }.distinct()
            else -> null
        }
    }

    /** The object [qualifier] chooses for slot [i] of [step] on [model], not one of [taken] (an answer naming several). */
    fun pick(qualifier: Qualifier, step: MacroStep, i: Int, model: GameModel, me: PlayerId, made: List<List<ObjectId>>,
        taken: Set<ObjectId>): Picked {
        val s = model.engine
        val slot = step.slots[i]
        // A token's name may already say so ("Thopter Token")
        val what = if (slot.token) "the ${slot.name}" + (if (slot.name.endsWith(" Token")) "" else " token") else slot.name.ifEmpty { "the object" }
        val cands by lazy { candidates(step, i, model, me) }
        fun fits(id: ObjectId) = cands?.contains(id) != false
        // What a refused object says: an action's own words, else a choice's
        val cannot = when (step.input) {
            is Input.Activate -> "$what's ability can't be activated now"
            is Input.Cast -> "$what can't be cast now"
            is Input.PlayLand -> "$what can't be played now"
            else -> "$what can't be chosen"
        }
        return when (qualifier) {
            is Qualifier.ThisExact -> {
                // CR 400.7, CR 704.5d: the card's object now, wherever it went; a token that left the battlefield is gone
                val now = current(s, qualifier.id) ?: return Picked.Failed("$what is gone")
                if (!fits(now)) Picked.Failed(cannot) else Picked.Object(now)
            }
            is Qualifier.MadeThisRound -> {
                val id = made.getOrNull(qualifier.step)?.getOrNull(qualifier.nth)
                    ?: return Picked.Failed("nothing made this round by step ${qualifier.step + 1} to choose")
                if (!exists(s, id)) Picked.Failed("what step ${qualifier.step + 1} made this round is gone")
                else if (!fits(id)) Picked.Failed("what step ${qualifier.step + 1} made this round can't be chosen") else Picked.Object(id)
            }
            Qualifier.Newest, Qualifier.Oldest -> {
                val pool = (cands ?: return Picked.Failed("nothing to choose $what among")).filter { it !in taken }
                val chosen = if (qualifier == Qualifier.Newest) pool.maxByOrNull { entered(s, it) } else pool.minByOrNull { entered(s, it) }
                chosen?.let { Picked.Object(it) } ?: Picked.Failed("nothing fits to choose")
            }
            is Qualifier.Named -> {
                val pool = cands ?: (s.objects.keys + s.stackItems.keys).toList()
                pool.firstOrNull { it !in taken && nameOf(model, it) == qualifier.name }?.let { Picked.Object(it) }
                    ?: Picked.Failed("no ${qualifier.name} to choose")
            }
            Qualifier.AnyFits -> (cands ?: return Picked.Failed("nothing to choose $what among")).firstOrNull { it !in taken }
                ?.let { Picked.Object(it) } ?: Picked.Failed("nothing fits to choose")
            Qualifier.AskMe -> Picked.Ask
            Qualifier.SameAnswer -> current(s, slot.recorded)?.takeIf(::fits)?.let { Picked.Object(it) } ?: Picked.Failed("$what is gone")
        }
    }

    // ---- Words and checks

    /** A qualifier as its chip says it. */
    fun label(q: Qualifier): String = when (q) {
        is Qualifier.ThisExact -> "This exact one"
        is Qualifier.MadeThisRound -> "Made this round"
        Qualifier.Newest -> "Newest to enter"
        Qualifier.Oldest -> "Oldest"
        is Qualifier.Named -> "Named ${q.name}"
        Qualifier.AnyFits -> "Any that fits"
        Qualifier.AskMe -> "Ask me"
        Qualifier.SameAnswer -> "The same answer"
    }

    /** For the logs: a macro's steps in a line each. */
    fun describe(macro: Macro): String = macro.steps.withIndex().joinToString("; ") { (i, s) ->
        "${i + 1} ${s.text}" + s.slots.joinToString("") { " [${it.name} ${it.recorded}: ${label(it.qualifier)}${if (it.differs) " (marked)" else ""}]" } +
            (s.answer?.let { " {${label(it)}}" } ?: "")
    }

    /** Why [macro] can't be saved (too many steps, a text too long), or null. */
    fun problem(macro: Macro): String? = when {
        macro.steps.isEmpty() -> "A macro without steps"
        macro.steps.size > MAX_STEPS -> "More than $MAX_STEPS steps"
        macro.id.length > 64 -> "An id too long"
        macro.steps.any { it.slots.size > MAX_SLOTS } -> "A step naming more than $MAX_SLOTS objects"
        macro.steps.any { s -> s.text.length > MAX_TEXT || s.slots.any { it.name.length > MAX_TEXT || (it.qualifier as? Qualifier.Named)?.name?.length ?: 0 > MAX_TEXT } } -> "A text too long"
        else -> null
    }

    /** Why [settings]' macros can't be kept (too many, one of them broken), or null. */
    fun problem(settings: PlaySettings): String? =
        if (settings.macros.size > MAX_SAVED) "More than $MAX_SAVED macros" else settings.macros.firstNotNullOfOrNull { problem(it) }

    /** Why [mark] can't be on an event (spec point 10: at most [MAX_ROUNDS] rounds), or null. */
    fun problem(mark: MacroMark): String? = when {
        mark.run.isEmpty() || mark.run.length > 64 -> "A repeat id empty or too long"
        mark.rounds !in 1..MAX_ROUNDS -> "A repeat of ${mark.rounds} rounds (at most $MAX_ROUNDS)"
        // A stop told on an event of its own (after a round that waited) counts the rounds made: none, at the first
        mark.round !in (if (mark.end is MacroEnd.Stopped) 0 else 1)..mark.rounds -> "Round ${mark.round} of ${mark.rounds}"
        mark.steps !in 1..MAX_STEPS -> "A macro of ${mark.steps} steps"
        (mark.end as? MacroEnd.Stopped)?.reason?.length ?: 0 > MAX_TEXT -> "A reason too long"
        else -> null
    }

    /** "a 6-step macro", "an 8-step macro": [steps] with its article, as the band and the game log say it. */
    fun sized(steps: Int): String = "${if (steps == 8 || steps == 11 || steps == 18 || steps.toString().startsWith("8")) "an" else "a"} $steps-step macro"

    /** The game log's words for how a repeat [mark] ended (on its last event), or null while it goes on. */
    fun ended(mark: MacroMark): String? = when (val end = mark.end) {
        null -> null
        MacroEnd.Done -> "Repeated ${mark.rounds} ${if (mark.rounds == 1) "time" else "times"}"
        is MacroEnd.Stopped -> "Stopped after ${mark.round} of ${mark.rounds}: ${end.reason}"
    }
}
