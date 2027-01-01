package org.asyncttwiz.protocol.game

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ManaPaymentWay
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.change.CausedBy
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.ModeOption
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.TriggerOption
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameState
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.asyncttwiz.protocol.GameWire
import org.asyncttwiz.protocol.TurnPosition

/**
 * Macros (owner, 2026-12-06): a recorded round of the player's own actions, repeated. In the rules a repeat is a shortcut
 * (CR 733.2a): "this sequence of actions, N times", assuming the other players pass at every point of every round as premoves
 * do (I-D57). A [Macro] is the player's own inputs of one round ([MacroStep]), each object they name with a [Qualifier]
 * saying how later rounds choose it; saved in the player's [PlaySettings] for the game (a rematch starts with none). [open] (owner, 2026-12-24):
 * the choices the player hasn't yet said what they mean by: they are asked before it is repeated.
 */
@Serializable
data class Macro(val id: String, val steps: List<MacroStep>, val open: List<MacroAsk> = emptyList())

/**
 * How a later round chooses an object a step named (spec point 3). Objects change identity as they change zones (CR 400.7), so
 * "the same one" follows the card, not the object; a token that left the battlefield ceases to exist (CR 704.5d).
 */
@Serializable
sealed interface Qualifier {
    /** "Exactly this one": that very card, through its zone changes (a persist creature returned, a land sacrificed and returned,
     * an artifact recycled through the graveyard; CR 400.7), or that token while it exists (CR 704.5d). [id]: as recorded. */
    @Serializable @SerialName("exact") data class ThisExact(val id: ObjectId) : Qualifier
    /** "Made this round": of the objects named [name] (any, with no name) that entered a zone after step [step]'s input and before
     * the next step's, in the order they appeared, the [nth] from 0 (a token it created, a card it returned), in the same round. [place], from 0, tells it to the player: which of
     * those the step as they count them made ([Macros.number]: what the passes after it let resolve is its too). */
    @Serializable @SerialName("made") data class MadeThisRound(val step: Int, val nth: Int, val name: String = "", val place: Int = nth) : Qualifier
    /** "As chosen in step N": what the choice [slot] of step [step] came to in the same round: a division goes to the targets just
     * chosen for the same spell or ability (CR 601.2c, 601.2d), nothing is chosen anew. */
    @Serializable @SerialName("as-chosen") data class AsChosen(val step: Int, val slot: Int) : Qualifier
    /** "The [rank]th newest": among the objects named [name] that fit (any that fit, with no name), by when they entered their
     * zone (their timestamps, CR 613.7), the last one first (owner, 2026-12-23: "kth newest copy"). */
    @Serializable @SerialName("newest") data class Newest(val rank: Int = 1, val name: String = "") : Qualifier
    /** "The [rank]th oldest": likewise, the first to enter its zone first (owner, 2026-12-23: "pth oldest copy"). */
    @Serializable @SerialName("oldest") data class Oldest(val rank: Int = 1, val name: String = "") : Qualifier
    /** "Any <name>": any object with that name, cards and tokens alike (the first that fits, as the game lists them). */
    @Serializable @SerialName("named") data class Named(val name: String) : Qualifier
    /** "Anything that fits": the first legal one as the game lists them (the same on every device); for a mana payment the game's
     * suggested payment. */
    @Serializable @SerialName("any") data object AnyFits : Qualifier
    /** "The same answer": a mode, a yes or no, a number, an option or a payment answered as recorded. */
    @Serializable @SerialName("same") data object SameAnswer : Qualifier
}

/**
 * One object a recorded step named: [recorded] as it was, how later rounds choose it ([qualifier]), its [name], the ATW card id
 * to draw it by ([card]; a token's is its engine card id, drawn from its definition), whether it is a [token]. What else it
 * was then says how it may be chosen: [made], the step of this round that made it; [newest] and [oldest], its place among the
 * [copies] of that name there were to choose from (from 1; null where copies have no order to see, as in a hand); [yours], the
 * player controlled it. [asks] (owner, 2026-12-23): it could be meant in several ways, so the player is asked which: a token,
 * or a card with another copy to choose beside it. [existed]: it was there before the round. [secret]: another player couldn't
 * see it as it was chosen (a card in a hand, a face-down one), so no reason they read names it ([MacroCause]).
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
    @SerialName("differs") val asks: Boolean = false,
    val newest: Int? = null,
    val oldest: Int? = null,
    val copies: Int = 1,
    val yours: Boolean = true,
    val secret: Boolean = false,
) {
    /** The ways a later round may choose it that pick it now, the likelier first ("Exactly this one" for a token too: once it has
     * left the battlefield it is gone, CR 704.5d, and the repeat stops there). */
    val choices: List<Qualifier> get() = listOfNotNull(made, newest?.let { Qualifier.Newest(it, name) }, oldest?.let { Qualifier.Oldest(it, name) },
        Qualifier.ThisExact(recorded), Qualifier.Named(name).takeIf { name.isNotEmpty() }, Qualifier.AnyFits)
}

/**
 * Objects of one name that a step chose together, answered together (owner, 2026-12-23): the places of their [slots] in the
 * step's, their [name], how many [copies] there were to choose from, whether the player is asked what they mean ([asks]), and the
 * [readings]: the ways a later round may choose them, each one qualifier per slot.
 */
data class MacroPick(val slots: List<Int>, val name: String, val copies: Int, val asks: Boolean, val readings: List<List<Qualifier>>)

/**
 * One of the player's own inputs in a recorded round: [input] as recorded (its object ids and its decision's id those of the
 * recorded round), [kind] what it is ("Pass", "Cast", "Activate", "PlayLand", "Attack", "Block", or the kind of the decision it
 * answers, [Decision.kind]), each object id in it ([slots], in the order [Macros.objectIds] reads them) and, for an answer
 * that isn't only objects, how its value is answered ([answer]: "The same answer"; a mana payment "Anything that fits",
 * the game's suggestion, or "The same answer"). [text]: the step in a few words. [left]: how many objects more than as the round's
 * first step was made the Stack held when the player's next step came, for the last step as the recording ended ([Macros.waiting]): a
 * later round lets what lies there beyond that resolve before the next step. [before], of the first step: likewise how many more than as
 * the recording began the Stack held as it was made. [idle]: a pass made with nothing on the Stack; any other
 * let something resolve, and is left out where nothing is there to. [asked]: the question it answered, for a later round to know it
 * again. [did]: what the places in its answer stood for, in the answer's order, so the same are found wherever the game lists them
 * then (the triggers ordered, the modes, the effect applied first, the mana spent from the pool); of an activation the ability's
 * words, of a cast another card allowed that card's name. [came]: the turn steps that began since the player's step before it (CR 500.1),
 * the first step's after the one the recording began in; [went], of the last step: those that began after it until the recording ended. A
 * later round goes through the same ones, whoever could do what in them, so each step is made where it was. [ends], of the last step: the
 * question to the player the recording ended at, where a round ends too. [price]: what a payment of mana took from the player. [mana]: a mana
 * ability activated on its own, for a payment after it.
 */
@Serializable
data class MacroStep(
    val input: Input,
    val kind: String,
    val slots: List<MacroSlot> = emptyList(),
    val answer: Qualifier? = null,
    val text: String = "",
    val left: Int = 0,
    val before: Int = 0,
    val idle: Boolean = false,
    val asked: MacroQuestion? = null,
    val did: List<String> = emptyList(),
    val came: List<TurnStep> = emptyList(),
    val went: List<TurnStep> = emptyList(),
    val ends: MacroQuestion? = null,
    val price: MacroPrice = MacroPrice(),
    val mana: Boolean = false,
) {
    /** What it chose, by name (a mana payment's sources are the game's suggestion; a division's targets were chosen before it; an object
     * named twice in the step is chosen once). */
    val picks: List<MacroPick> get() = if (kind == "ManaPayment") emptyList() else slots.indices.filter { slots[it].qualifier !is Qualifier.AsChosen }.distinctBy { slots[it].recorded }
        .groupBy { slots[it].name to slots[it].yours }.values.map { places ->
            val members = places.map { slots[it] }
            fun all(of: (MacroSlot) -> Qualifier?): List<Qualifier>? = members.map { of(it) ?: return null }
            MacroPick(places, members.first().name, members.maxOf { it.copies }, members.any { it.asks }, listOfNotNull(
                all { it.made }, all { m -> m.newest?.let { Qualifier.Newest(it, m.name) } }, all { m -> m.oldest?.let { Qualifier.Oldest(it, m.name) } },
                all { Qualifier.ThisExact(it.recorded) }, all { m -> Qualifier.Named(m.name).takeIf { m.name.isNotEmpty() } }, all { Qualifier.AnyFits }))
        }

    /** The qualifiers its [answer] chip offers (none when it has none). */
    val answerChoices: List<Qualifier> get() = when {
        answer == null -> emptyList()
        kind == "ManaPayment" -> listOf(Qualifier.AnyFits, Qualifier.SameAnswer)
        else -> listOf(Qualifier.SameAnswer)
    }
}

/**
 * What paying mana took from the player beside what was tapped for it: [life] paid or lost, [energy] paid, [counters] taken off, [cards] used up
 * (sacrificed, exiled, discarded, returned to a hand), by name. A later round that autotaps never takes more (owner, 2026-12-24).
 */
@Serializable
data class MacroPrice(val life: Int = 0, val energy: Int = 0, val counters: Int = 0, val cards: List<String> = emptyList())

/** A question of the game as a later round knows it again: what asks it, by [name], and its [words] with those of the ability asking it, as a
 * card may have several ("" where there are none). Of which effect applies first, asked of each object they apply to (CR 616.1): that object's
 * [name] and [card], and the effects' words. */
@Serializable
data class MacroQuestion(val name: String, val words: String = "", val card: String? = null)

/**
 * What every event of a repeat carries (spec points 8, 9): the repeat it belongs to ([run]), the macro's [steps], the rounds
 * asked for ([rounds], at most [Macros.MAX_ROUNDS]) and the [round] the event is part of. The last event of the repeat says how
 * it ended ([end]), when that was known as it was made. [first] (owner, 2026-12-23): the repeat's first event assumed about its
 * player (one per other player): their playback always stops there, where they are told of the repeat. [macro]: the id of the saved macro repeated.
 */
@Serializable
data class MacroMark(val run: String, val steps: Int, val rounds: Int, val round: Int, val end: MacroEnd? = null,
    val first: Boolean = false, val macro: String? = null)

/** How a repeat ended. */
@Serializable
sealed interface MacroEnd {
    /** Every round asked for was made. */
    @Serializable @SerialName("done") data object Done : MacroEnd
    /** It stopped before the next round, which would have differed, or by hand: [cause]; [reason] the same in plain words without
     * names, for the logs. */
    @Serializable @SerialName("stopped") data class Stopped(val reason: String, val cause: MacroCause? = null) : MacroEnd
}

/**
 * Why a repeat stopped, or couldn't begin, in parts (owner, 2026-12-23: each player reads it in their own words, [Macros.why]): the
 * [step] of the macro it is about and what was in the way. The step is counted as the player counts them ([Macros.counted]: no pass is one; from 0; null, or below
 * 0 for a pass before the first: none to name).
 */
@Serializable
sealed interface MacroCause {
    val step: Int? get() = null

    /** The very [what] chosen is gone (a token that left the battlefield, CR 704.5d). */
    @Serializable @SerialName("gone") data class Gone(override val step: Int, val what: String) : MacroCause
    /** Nothing is there that [by] could choose ("no 2nd newest Thopter Token"). */
    @Serializable @SerialName("none") data class NoneToChoose(override val step: Int, val by: Qualifier) : MacroCause
    /** [what] is there but can't be chosen, or done with ([doing]: the step's kind). */
    @Serializable @SerialName("unusable") data class Unusable(override val step: Int, val what: String, val doing: String) : MacroCause
    /** Two choices of the step come to the same [what]. */
    @Serializable @SerialName("twice") data class Twice(override val step: Int, val what: String) : MacroCause
    /** There isn't the mana any more for [what] ("Opal Crane's ability"; empty: a card another player couldn't see as it was chosen). */
    @Serializable @SerialName("unpayable") data class Unpayable(override val step: Int, val what: String = "") : MacroCause
    /** Autotapped, its mana would take [cost] from the player ("2 life", "Treasure Token"), more than it did in the recorded round ([MacroPrice]). */
    @Serializable @SerialName("costlier") data class Costlier(override val step: Int, val cost: String) : MacroCause
    /** The rules don't allow [doing] (the step's words) now. */
    @Serializable @SerialName("refused") data class NotAllowed(override val step: Int, val doing: String) : MacroCause
    /** The game asks [asked] where the recorded round had another question, or none: at the step, or [after] it (the last). */
    @Serializable @SerialName("asked") data class NewQuestion(override val step: Int, val asked: String, val after: Boolean = false) : MacroCause
    /** The game asks [asked] as in the recorded round, but what was answered then isn't among its choices now. */
    @Serializable @SerialName("other-choices") data class OtherChoices(override val step: Int, val asked: String) : MacroCause
    /** The game doesn't ask what the step answers ([doing], the step's words). */
    @Serializable @SerialName("not-asked") data class NoQuestion(override val step: Int, val doing: String) : MacroCause
    /** After the step, [player], who doesn't repeat it, would have a choice to make: a macro makes nobody else's (owner, 2026-12-12). */
    @Serializable @SerialName("their-choice") data class TheirChoice(override val step: Int?, val player: PlayerId) : MacroCause
    /** After the step the game would wait for [player]: their pass can't be assumed. */
    @Serializable @SerialName("their-move") data class TheirMove(override val step: Int?, val player: PlayerId) : MacroCause
    /** It would show a hidden card, or a random result, while [player] may still respond (TRN-067). */
    @Serializable @SerialName("hidden") data class Hidden(override val step: Int, val player: PlayerId) : MacroCause
    /** After the step the game would go on to [to], the round's other steps still to make. */
    @Serializable @SerialName("went-on") data class WentOn(override val step: Int?, val to: TurnPosition) : MacroCause
    /** The recorded round began in [from], and a round would begin in [to], where its first step has no place. */
    @Serializable @SerialName("elsewhere") data class Elsewhere(val from: TurnPosition, val to: TurnPosition) : MacroCause
    /** After the step [loser], who repeats it, would lose the game (null: it would be a draw). A round that wins it is made (owner, 2026-12-24). */
    @Serializable @SerialName("game-end") data class GameEnds(override val step: Int?, val loser: PlayerId?) : MacroCause
    /** The game is over. */
    @Serializable @SerialName("game-over") data object GameOver : MacroCause
    /** After the step a card would be named that isn't loaded on the player's device. */
    @Serializable @SerialName("not-loaded") data class NotLoaded(override val step: Int?) : MacroCause
    /** One round takes more than the game works out at once. */
    @Serializable @SerialName("endless") data object Endless : MacroCause
    /** [player] stopped it by hand. */
    @Serializable @SerialName("by-hand") data class ByHand(val player: PlayerId) : MacroCause
    /** [player] did something else. */
    @Serializable @SerialName("acted") data class Acted(val player: PlayerId) : MacroCause
    /** [player]'s undo (null: something else) took rounds of it back. */
    @Serializable @SerialName("taken-back") data class TakenBack(val player: PlayerId?) : MacroCause
    /** [player] responded inside it while it went on, and that response was undone since. */
    @Serializable @SerialName("interrupted") data class Interrupted(val player: PlayerId) : MacroCause
    /** A round couldn't be worked out or made (a fault, logged). */
    @Serializable @SerialName("failed") data object Failed : MacroCause
    /** The game was loaded again in the middle of it. */
    @Serializable @SerialName("reloaded") data object Reloaded : MacroCause
    /** It can't begin: events of the game are still to be shown. */
    @Serializable @SerialName("behind") data object Behind : MacroCause
    /** It can't begin: an undo request waits for its answer. */
    @Serializable @SerialName("request") data object RequestOpen : MacroCause
    /** It can't begin: something the player began is still open. */
    @Serializable @SerialName("drafting") data object Drafting : MacroCause
    /** It can't begin: another repeat, or a recording, goes on. */
    @Serializable @SerialName("busy") data object Busy : MacroCause
}

/** What the player asks of macros (Table actions, the recording band, the review panel, the playback band). */
@Serializable
sealed interface MacroCommand {
    /** Table actions → Record macro: a recording starts at the shown point. */
    @Serializable @SerialName("record") data object Record : MacroCommand
    /** The recording band's Stop: the macro is saved as it is, the choices still to be said with it, and its review opens (owner, 2026-12-24). */
    @Serializable @SerialName("stop-recording") data object StopRecording : MacroCommand
    /** The review closed; its macro stays saved. */
    @Serializable @SerialName("close-review") data object CloseReview : MacroCommand
    /** The player's answer to what they mean (while recording, or on a chip of the review): step [step]'s [slots] choose by
     * [qualifiers], one each; no slots: its answer by the one qualifier. */
    @Serializable @SerialName("qualifier") data class SetQualifier(val step: Int, val slots: List<Int>, val qualifiers: List<Qualifier>) : MacroCommand
    /** Table actions → Macros: the saved macro [id] opened for review, its meanings still changeable. */
    @Serializable @SerialName("review") data class Review(val id: String) : MacroCommand
    /** The review's "Repeat ×N": the macro is repeated [rounds] times, or the review says why it can't begin. */
    @Serializable @SerialName("repeat") data class Repeat(val rounds: Int) : MacroCommand
    /** Table actions → Macros: the saved macro [id] repeated [rounds] times; with choices still to be said its review opens first. */
    @Serializable @SerialName("repeat-saved") data class RepeatSaved(val id: String, val rounds: Int) : MacroCommand
    /** The own band's "Repeat N more" after another player responded inside the repeat: the rounds left of it ([MacroRunShown.rest]) are made. */
    @Serializable @SerialName("repeat-rest") data object RepeatRest : MacroCommand
    /** Table actions → Macros: the saved macro [id] deleted. */
    @Serializable @SerialName("delete") data class Delete(val id: String) : MacroCommand
    /** The own band's Stop (no more rounds are made) and its Close, and that of what the player is told ([MacroShown.notice]). */
    @Serializable @SerialName("stop-run") data object StopRun : MacroCommand
    /** The other player's repeat: "Skip N" ([rounds] rounds on, to the same point there) or "Skip to end" (null). */
    @Serializable @SerialName("skip") data class Skip(val rounds: Int?) : MacroCommand
}

/** What the table shows of macros now (from the device). */
@Serializable
data class MacroShown(
    /** The recording going on ([MacroDraft.reviewing] false), or a macro under review (true). */
    val recording: MacroDraft? = null,
    /** The player's own repeat, going on or ended. */
    val run: MacroRunShown? = null,
    /** The other player's repeat being played back. */
    val playback: MacroPlayback? = null,
    /** Something the player is told of their macros, until they close it. */
    val notice: MacroNotice? = null,
    /** A macro is recorded or repeated on another device of the player's (or was here, before the app was closed): this one is in Control until they act here
     * ([GameDevice.askedElsewhere]). */
    val elsewhere: Boolean = false,
)

/**
 * A round being recorded or a macro under review: its [steps] so far, each with its meanings. [ask]: what the player is asked now;
 * [tooLong]: more than a macro holds ([Macros.MAX_STEPS], [Macros.MAX_SLOTS]); [refused]: why its next round couldn't be made here now, checked as the review opens and after
 * each change (owner, 2026-12-24); [saved]: the macro under review (its id), null for a recording; [rounds]: how many Table actions' Macros asked for, whose Repeat
 * opened the review (null: none).
 */
@Serializable
data class MacroDraft(val steps: List<MacroStep>, val reviewing: Boolean, val ask: MacroAsk? = null, val tooLong: Boolean = false,
    val refused: MacroCause? = null, val saved: String? = null, val rounds: Int? = null)

/** "Which one do you mean each round?" (owner, 2026-12-23): the choice of step [step] in its [slots] ([MacroStep.picks]); [more]
 * such questions wait after it. */
@Serializable
data class MacroAsk(val step: Int, val slots: List<Int>, val more: Int = 0)

/**
 * The player's own repeat: a [steps]-step macro, [rounds] asked, at [round]; once it [ended], how, [round] then the rounds made
 * (null: it goes on). [answeredBy]: the other player who responded inside it afterwards or meanwhile, in round [round]: the rounds
 * after it are gone. [rest] (owner, 2026-12-24): how many rounds "Repeat N more" makes, offered once that response is dealt with and its round finished.
 */
@Serializable
data class MacroRunShown(val steps: Int, val rounds: Int, val round: Int, val ended: MacroEnd? = null, val answeredBy: PlayerId? = null, val rest: Int? = null)

/** What the player is told of their macros outside a repeat ([Macros.said]). */
@Serializable
sealed interface MacroNotice {
    /** The recording is dropped: the point it began at was taken back. */
    @Serializable @SerialName("dropped") data object Dropped : MacroNotice
    /** The recording is dropped: it held no step of the player's. */
    @Serializable @SerialName("empty") data object Empty : MacroNotice
    /** The recording is dropped: its round holds more than a macro may. */
    @Serializable @SerialName("too-long") data object TooLong : MacroNotice
    /** No recording can begin, for [cause]. */
    @Serializable @SerialName("cant-record") data class CantRecord(val cause: MacroCause) : MacroNotice
    /** A saved macro couldn't begin, for [cause]. */
    @Serializable @SerialName("cant-repeat") data class CantRepeat(val cause: MacroCause) : MacroNotice
}

/** The other player's repeat as this player goes through it: [run] ([MacroMark.run]) by [author] (an account), a [steps]-step macro
 * ×[rounds], at [round]; [skipping]: a skip goes on once more of its rounds arrive (or a reveal on the way is closed); [more]: rounds that came
 * are still to show (something to skip). */
@Serializable
data class MacroPlayback(val author: String, val run: String, val steps: Int, val rounds: Int, val round: Int, val skipping: Boolean = false,
    val more: Boolean = true)

/** A macro as its player reads it (owner, 2026-12-24): their actions and choices are its steps; the passes between two of them are one line saying what they let happen. */
sealed interface MacroLine {
    /** The step at [index], the [number]th the player counts. */
    data class Step(val index: Int, val number: Int, val step: MacroStep) : MacroLine
    /** Passes: "Opal Altar's ability resolves". */
    data class Passes(val text: String) : MacroLine
}

/** How macros are recorded and their steps worked out (owner, 2026-12-06), the same on every device. */
object Macros {
    /** The most rounds one repeat makes (spec point 10). */
    const val MAX_ROUNDS = 200
    /** The most steps a macro holds, as the player counts them ([count]). */
    const val MAX_STEPS = 64
    /** The most inputs it holds, the passes between its steps with them. */
    const val MAX_INPUTS = 256
    /** The most objects a macro's steps name in all, the places in their answers ([MacroStep.did]) and the turn steps between them counted. */
    const val MAX_SLOTS = 2048
    /** The most macros a game keeps for a player (the oldest goes). */
    const val MAX_SAVED = 20
    /** The longest text a macro or a mark holds. */
    const val MAX_TEXT = 300
    /** How a pass is put in words ([MacroStep.text]), what it lets resolve between them. */
    private const val PASS = "Pass: "
    private const val RESOLVES = " resolves"
    private const val FACE_DOWN = "Cast a card face down"
    /** How many copies of a card are tried for why none of them can be used. */
    private const val MAX_TRIED = 8

    // ---- Object ids in inputs

    /** Each object id [input] names, in order (an object named twice counts twice): the step's slots. Of a cast, an activation or a land
     * played only the card or the source: what allows it (a permission's card, the effect granting an ability) is found again with it
     * ([nearness]), never chosen. */
    fun objectIds(input: Input): List<ObjectId> {
        actedWith(input)?.let { return listOf(it) }
        val out = mutableListOf<ObjectId>()
        walk(GameWire.json.encodeToJsonElement(Input.serializer(), input)) { id -> out += id; null }
        return out
    }

    /** The card cast or played, or the source activated, by [input]; null for any other input. */
    private fun actedWith(input: Input): ObjectId? = when (input) {
        is Input.Cast -> input.card
        is Input.Activate -> input.source
        is Input.PlayLand -> input.card
        else -> null
    }

    /** [input] (no action of [actedWith]) with its object ids replaced by [ids] (in [objectIds]' order) and, for an answer, its decision by
     * [decision]. */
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

    /** The turn steps that begin in [changes], in order (CR 500.1). */
    fun begun(changes: List<Change>): List<TurnStep> =
        changes.mapNotNull { (it as? Change.Step)?.takeIf { step -> Meaning.StepBegan in step.meanings }?.after?.step }

    /**
     * How many turn steps are still to begin before a later round, come by [now], is where the recorded one came by [way]: 0 there, less than 0
     * beyond it, null where the two went different ways. Either main phase stands for the other: a round begun in the first goes on in an
     * additional one (CR 505.1a).
     */
    fun ahead(way: List<TurnStep>, now: List<TurnStep>): Int? = (way.size - now.size).takeIf { way.zip(now).all { (then, at) -> alike(then, at) } }

    /** [ahead] of a round without a step yet, in the turn step [at]: it may begin anywhere on the [way] by which the recorded one came to its first step. */
    fun ahead(way: List<TurnStep>, at: TurnStep): Int? = way.indexOfLast { alike(it, at) }.takeIf { it >= 0 }?.let { way.lastIndex - it }

    private fun alike(a: TurnStep, b: TurnStep): Boolean = a == b || main(a) && main(b)

    private fun main(step: TurnStep): Boolean = step == TurnStep.PrecombatMain || step == TurnStep.PostcombatMain

    /** Whether [step] is of a combat phase, after which a main phase comes (CR 505.1, 506.1). */
    fun combat(step: TurnStep): Boolean = when (step) {
        TurnStep.BeginningOfCombat, TurnStep.DeclareAttackers, TurnStep.DeclareBlockers, TurnStep.CombatDamage, TurnStep.EndOfCombat -> true
        else -> false
    }

    /** Whether the recorded round of [steps] went on in the turn after its first step (it had a combat phase in it): a later one then begins where it did. */
    fun turns(steps: List<MacroStep>): Boolean = steps.drop(1).any { it.came.isNotEmpty() } || steps.lastOrNull()?.went.orEmpty().isNotEmpty()

    // ---- The steps as the player counts them (owner, 2026-12-24)

    /** Whether the step is only a pass: no step of its own for the player, unless the round holds nothing else. */
    private fun pass(step: MacroStep): Boolean = step.input is Input.PassPriority

    /** How many steps the player counts in [steps]: their actions and choices; of passes alone, those. */
    fun count(steps: List<MacroStep>): Int = steps.count { !pass(it) }.let { if (it == 0) steps.size else it }

    /** The number of the step at [index] of [steps] as the player counts them; a pass has that of the step before it (0: none is). */
    fun number(steps: List<MacroStep>, index: Int): Int = if (steps.all(::pass)) index + 1 else steps.take(index + 1).count { !pass(it) }

    /** [steps] as the player reads them. */
    fun lines(steps: List<MacroStep>): List<MacroLine> {
        val alone = steps.all(::pass)
        val out = mutableListOf<MacroLine>()
        var from = 0
        for ((i, step) in steps.withIndex()) if (alone || !pass(step)) {
            if (from < i) out += MacroLine.Passes(passed(steps.subList(from, i)))
            out += MacroLine.Step(i, number(steps, i), step)
            from = i + 1
        }
        if (from < steps.size) out += MacroLine.Passes(passed(steps.subList(from, steps.size)))
        return out
    }

    /** What the [passes], made one after another, let happen: "Opal Altar's ability resolves", "Opal Carver's ability ×2 and Opal Piper's ability resolve", "The turn goes on". */
    fun passed(passes: List<MacroStep>): String {
        /** [steps] with those that come together under [of]. */
        fun <T> runs(steps: List<T>, of: (T) -> Any?): List<List<T>> {
            val out = mutableListOf<MutableList<T>>()
            for (step in steps) out.lastOrNull()?.takeIf { of(it.first()) == of(step) }?.add(step) ?: out.add(mutableListOf(step))
            return out
        }
        return runs(passes) { it.idle }.joinToString(", then ") { together ->
            if (together.first().idle) "the turn goes on"
            else listed(runs(together.map { it.text.removePrefix(PASS).removeSuffix(RESOLVES) }) { it }.map { if (it.size == 1) it.first() else "${it.first()} ×${it.size}" }) +
                if (together.size == 1) RESOLVES else " resolve"
        }.replaceFirstChar { it.uppercase() }
    }

    /** [cause] of a round of [steps], its step's place there turned into the one the player counts ([MacroCause.step]): every reason a player reads is this one. */
    fun counted(cause: MacroCause, steps: List<MacroStep>): MacroCause {
        fun at(index: Int) = number(steps, index) - 1
        fun of(index: Int?) = index?.let(::at)
        return when (cause) {
            is MacroCause.Gone -> cause.copy(step = at(cause.step))
            is MacroCause.NoneToChoose -> cause.copy(step = at(cause.step), by = cause.by.let { if (it is Qualifier.MadeThisRound) it.copy(step = at(it.step)) else it })
            is MacroCause.Unusable -> cause.copy(step = at(cause.step))
            is MacroCause.Twice -> cause.copy(step = at(cause.step))
            is MacroCause.Unpayable -> cause.copy(step = at(cause.step))
            is MacroCause.Costlier -> cause.copy(step = at(cause.step))
            // A pass is called what the player reads of it
            is MacroCause.NotAllowed -> cause.copy(step = at(cause.step), doing = steps.getOrNull(cause.step)?.takeIf { pass(it) && cause.doing == it.text }?.let { passed(listOf(it)) } ?: cause.doing)
            is MacroCause.NewQuestion -> cause.copy(step = at(cause.step))
            is MacroCause.OtherChoices -> cause.copy(step = at(cause.step))
            is MacroCause.NoQuestion -> cause.copy(step = at(cause.step))
            is MacroCause.TheirChoice -> cause.copy(step = of(cause.step))
            is MacroCause.TheirMove -> cause.copy(step = of(cause.step))
            is MacroCause.Hidden -> cause.copy(step = at(cause.step))
            is MacroCause.WentOn -> cause.copy(step = of(cause.step))
            is MacroCause.GameEnds -> cause.copy(step = of(cause.step))
            is MacroCause.NotLoaded -> cause.copy(step = of(cause.step))
            is MacroCause.Elsewhere, MacroCause.GameOver, MacroCause.Endless, is MacroCause.ByHand, is MacroCause.Acted, is MacroCause.TakenBack, is MacroCause.Interrupted,
            MacroCause.Failed, MacroCause.Reloaded, MacroCause.Behind, MacroCause.RequestOpen, MacroCause.Drafting, MacroCause.Busy -> cause
        }
    }

    // ---- A round cut short (owner, 2026-12-24)

    /** Whether [input] is something the player does, no answer and no pass. */
    fun action(input: Input): Boolean = actedWith(input) != null || input is Input.DeclareAttackers || input is Input.DeclareBlockers

    /** The places of the actions among [steps]. */
    fun actions(steps: List<MacroStep>): List<Int> = steps.indices.filter { action(steps[it].input) }

    /** Which of a round's actions still to do, at the places [left] of [steps], finish it: mana may be tapped in any way or by the payment itself, so it is none of them, unless
     * the round does nothing else. */
    fun toFinish(steps: List<MacroStep>, left: List<Int>): List<Int> = if (actions(steps).all { steps[it].mana }) left else left.filterNot { steps[it].mana }

    /**
     * What is still to do of a round of [steps] that another player's response cut short: the actions at the places [left], each taken off once the player [me] does the
     * same, in any order, whatever else they do. Read event by event ([add]) from the state the round was cut at ([m], used up).
     */
    class Finishing(private val m: GameModel, private val steps: List<MacroStep>, left: List<Int>, private val me: PlayerId) {
        private val open = left.toMutableList()
        /** The places of the actions still to do. */
        val left: List<Int> get() = open

        fun add(event: GameEvent) {
            for (step in event.engine?.steps.orEmpty()) {
                val input = step.input
                if (input != null && step.assumedBy == null && open.isNotEmpty() && action(input) && own(m, input, me))
                    open.indexOfFirst { does(steps[it], input) }.takeIf { it >= 0 }?.let { open.removeAt(it) }
                m.changing()
                step.changes.forEach { m.engine.apply(it) }
            }
            for (change in event.table) m.applyTable(change)
            m.afterEvent()
        }

        /** Whether [input] does what [step] did: the same action, with a card of the same name where the step doesn't take anything that fits. */
        private fun does(step: MacroStep, input: Input): Boolean {
            if (kindOf(step.input) != kindOf(input)) return false
            val with = actedWith(input) ?: return true
            return nearness(step.input, step.did, input, m) != null &&
                step.slots.firstOrNull()?.let { it.qualifier == Qualifier.AnyFits || it.name == nameOf(m, with) } != false
        }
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
        // An ability by what has it; a spell is its own source, and has no name while face down (CR 708.2a)
        s.stackItems[id]?.takeIf { it.source != id }?.let { item -> return item.source?.let { nameOf(model, it) }?.takeIf { it.isNotEmpty() }?.let { "$it's ability" } ?: "an ability" }
        return arcanum.engine.Inspect.lastKnown(s, id)?.characteristics?.name ?: ""
    }

    /** When [id] entered its zone on [state] (CR 613.7), for the newest and the oldest: its timestamp, a Stack item's place. */
    private fun entered(state: GameState, id: ObjectId): Long =
        state.obj(id)?.timestamp ?: state.stack.indexOf(id).toLong().takeIf { it >= 0 } ?: Long.MIN_VALUE

    // ---- Recording

    /**
     * Reads a round being recorded as it is played, event by event ([add]), from the state it began at ([m], used up): [steps] are
     * the player [me]'s own inputs: each one they decided (not a random answer, a forced pass or the host's loop input; their pass the
     * other player's device assumed for them counts, HIS-232, and so does an answer they gave early), with its slots: how later rounds
     * choose an object is settled only where it can be meant in one way ("Exactly this one"; "Made this round" for what is never
     * the same twice, as an ability on the Stack), else the player is asked ([MacroSlot.asks]). Values are "The same answer", a mana
     * payment "Anything that fits".
     */
    class Recorder(private val m: GameModel, private val me: PlayerId) {
        private val before = m.engine.objects.keys.mapNotNull { (it as? ObjectId.Card)?.card }.toSet()
        private val stackBefore = m.engine.stackItems.keys.toSet()
        private val made = mutableListOf<MutableList<ObjectId>>()
        private val read = mutableListOf<MacroStep>()
        private val start = waiting(m.engine, me)
        /** What lay on the Stack as the first step was made ([MacroStep.left]). */
        private var base = start
        /** The turn steps begun since the last step read ([MacroStep.came]). */
        private val went = mutableListOf(m.engine.turn.step)
        val steps: List<MacroStep> get() = if (read.isEmpty()) emptyList() else read.dropLast(1) + read.last().copy(left = left(), went = went.toList(), ends = ends())

        /** The player's own inputs past what a macro holds ([MAX_STEPS], [MAX_INPUTS], [MAX_SLOTS]): the round is too long. */
        var over = 0
            private set
        private var named = 0

        fun add(event: GameEvent) {
            event.engine?.steps.orEmpty().forEach(::follow)
            for (change in event.table) m.applyTable(change)
            m.afterEvent()
        }

        private fun follow(step: EngineStep) {
            val input = step.input
            // The other player's device's assumption of the player's own pass is theirs too (HIS-232): a step of the round
            if (input != null && step.assumedBy != me && own(m, input, me)) {
                if (read.isEmpty()) base = waiting(m.engine, me)
                val next = if (over == 0 && read.size < MAX_INPUTS) stepOf(m, input, me, made, before, stackBefore, read).copy(came = went.toList(), before = if (read.isEmpty()) base - start else 0,
                    price = m.engine.pending?.decision?.let { price(input, step.changes, it.player).first } ?: MacroPrice()).let { if (faceDown(input, step.changes)) it.copy(text = FACE_DOWN) else it }
                    else null
                if (next != null && named + size(next) <= MAX_SLOTS && count(read + next) <= MAX_STEPS) {
                    if (read.isNotEmpty()) read[read.lastIndex] = read.last().copy(left = left())
                    read += next
                    named += size(next)
                    made += mutableListOf<ObjectId>()
                    went.clear()
                } else over++
            }
            m.changing()
            step.changes.forEach { m.engine.apply(it) }
            went += begun(step.changes)
            made.lastOrNull()?.let { list -> newObjects(step.changes).forEach { if (it !in list) list += it } }
        }

        /** Whether [input] cast its card face down, as its [changes] put it on the Stack (CR 708.4): the other players never saw which card, so nothing they read of the step names it. */
        private fun faceDown(input: Input, changes: List<Change>): Boolean = input is Input.Cast &&
            changes.any { c -> c is Change.ZoneChange && c.moves.any { it.before.id == input.card && it.after.faceDown } }

        /** [MacroStep.left] of the last step read, as the Stack is now. */
        private fun left(): Int = waiting(m.engine, me) - base

        /** [MacroStep.ends]: the question that waits for the player now. */
        private fun ends(): MacroQuestion? = m.engine.pending?.decision?.takeIf { it !is Decision.Random && it !is Decision.NamedCard && Host.decider(m.engine, it.player) == me }
            ?.let { question(m, it) }

        /** Whether the player will be asked what they mean by a choice in [steps], engine steps made after all that was read. */
        fun asks(steps: List<EngineStep>): Boolean {
            if (over > 0 || read.size >= MAX_INPUTS || count(read) >= MAX_STEPS) return false
            val next = Recorder(m.copy(), me)
            steps.forEach(next::follow)
            return next.read.any { step -> step.picks.any { it.asks } }
        }
    }

    /** How many objects of the Stack a pass of [me]'s is still to let resolve: not the top one where they have passed over it already, in
     * the passes made in succession (CR 117.4), nor the one that asks something as it resolves (CR 608.2d). */
    fun waiting(s: GameState, me: PlayerId): Int {
        val passed = s.pending == null && s.stack.isNotEmpty() &&
            s.priority.holder?.let { holder -> s.playersFrom(holder).takeLast(s.priority.passes).any { Host.decider(s, it) == me } } == true
        val resolving = (s.pending?.continuation as? Continuation.Resolving)?.let { it.item in s.stack } == true
        return s.stack.size - if (passed || resolving) 1 else 0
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
        // An answer they gave early is their choice as any other (owner, 2026-12-24); only a pass nobody could avoid isn't theirs
        return !(input is Input.PassPriority && Stops.forcedPass(model, player))
    }

    /** How much of [MAX_SLOTS] [step] takes. */
    private fun size(step: MacroStep): Int = step.slots.size + step.did.size + step.came.size + step.went.size + step.price.cards.size

    /** The step [input] of [me]'s is on [m] (before it), after the round's [earlier] steps, which [made] these. */
    private fun stepOf(m: GameModel, input: Input, me: PlayerId, made: List<List<ObjectId>>, before: Set<arcanum.engine.state.CardId>,
        stackBefore: Set<ObjectId>, earlier: List<MacroStep>): MacroStep {
        val s = m.engine
        val d = (input as? Input.Answer)?.let { s.pending?.decision }
        val did = did(m, input, d)
        val targeted = if (d is Decision.Divide) targeted(earlier, sourceOf(m, d)) else emptyMap()
        val ids = objectIds(input)
        val names = ids.map { nameOf(m, it) }
        val seenBy = if (ids.isEmpty()) emptyList() else s.players.filter { it.id != me }.map { Host.visible(s, it.id, m.view()) }
        // The objects of one name on one side are chosen together
        val stood = HashMap<ObjectId, Places>()
        if (d !is Decision.ManaPayment) for ((i, id) in ids.withIndex()) if (id !in stood && id !in targeted)
            stood += places(m, input, did, i, ids.filterIndexed { j, other -> names[j] == names[i] && (sideOf(m, other) == me) == (sideOf(m, id) == me) }.distinct(), me)
        val slots = ids.mapIndexed { i, id ->
            val existed = when (id) { is ObjectId.Card -> id.card in before; is ObjectId.StackItem -> id in stackBefore }
            val madeBy = made.withIndex().lastOrNull { id in it.value }?.let { (k, list) ->
                // The passes after a step are counted with it, so what they let be made before is too
                fun number(step: Int) = earlier.take(step + 1).count { !pass(it) }
                val sooner = (0 until k).filter { number(it) == number(k) }.sumOf { j -> made[j].count { nameOf(m, it) == names[i] } }
                list.filter { nameOf(m, it) == names[i] }.indexOf(id).let { Qualifier.MadeThisRound(k, it, names[i], place = sooner + it) } }
            val at = stood[id]
            MacroSlot(id, targeted[id] ?: if (existed || madeBy == null) Qualifier.ThisExact(id) else madeBy, names[i], (id as? ObjectId.Card)?.card?.value,
                s.obj(id)?.token == true, madeBy, existed, at?.asks == true, at?.newest, at?.oldest, at?.copies ?: 1,
                sideOf(m, id) == me, secret = s.obj(id) != null && seenBy.any { id !in it })
        }
        val answer: Qualifier? = when {
            d is Decision.ManaPayment -> Qualifier.AnyFits
            input is Input.Answer && valueAnswer(input.answer) -> Qualifier.SameAnswer
            else -> null
        }
        return MacroStep(input, d?.kind ?: kindOf(input), slots, answer, textOf(m, input, d), idle = input is Input.PassPriority && s.stack.isEmpty(),
            asked = d?.let { question(m, it) }, did = did, mana = input is Input.Activate &&
                m.view()[input.source]?.characteristics?.abilities.orEmpty().any { it.origin == input.ability && it.ability.isManaAbility() })
    }

    /** The targets just chosen for [source]'s spell or ability, by the answers right before in [earlier] (CR 601.2c): a division goes to them. */
    private fun targeted(earlier: List<MacroStep>, source: String): Map<ObjectId, Qualifier> {
        val out = HashMap<ObjectId, Qualifier>()
        for (k in earlier.indices.reversed()) {
            if (earlier[k].input !is Input.Answer) break
            if (earlier[k].kind == "Targets" && earlier[k].asked?.name == source) earlier[k].slots.forEachIndexed { j, slot ->
                if (slot.recorded !in out) out[slot.recorded] = Qualifier.AsChosen(k, j) }
        }
        return out
    }

    // ---- The same again (STK-251): questions, abilities and places in a list known by what they are

    /** The question [d] on [m] as a later round knows it again ([MacroQuestion]). */
    private fun question(m: GameModel, d: Decision): MacroQuestion = MacroQuestion(sourceOf(m, d), (when (d) {
        is Decision.May -> unnamed(d.text, sourceOf(m, d))
        is Decision.ChooseObjects -> unnamed(d.text, sourceOf(m, d))
        is Decision.ChooseOption -> unnamed(d.text.orEmpty(), sourceOf(m, d))
        is Decision.Announce -> d.name
        is Decision.Targets -> d.slot
        is Decision.LegendRule -> d.name
        is Decision.ChooseReplacement -> d.options.map { effectWords(m, it) }.sorted().joinToString("; ")
        else -> ""
    } + "\t" + asker(m)).trim().take(MAX_TEXT), if (d is Decision.ChooseReplacement) (d.source as? ObjectId.Card)?.card?.value else null)

    /** The words of the ability whose question waits on [m], its own or the keyword's it comes from; "" for a rule's, and where neither is known (its place on its card says
     * nothing of another card's). */
    private fun asker(m: GameModel): String {
        fun words(ability: Ability?, source: ObjectId?, origin: AbilityOrigin?): String =
            (wordsOf(ability)?.let { unnamed(it, source?.let { id -> nameOf(m, id) }.orEmpty()) } ?: source?.let { id -> origin?.let { abilityWords(m, id, it) } }).orEmpty()
        fun announced(what: Announced?): String = when (what) {
            is Announced.Ability -> words(what.ability, what.source, what.origin)
            is Announced.Trigger -> what.trigger.let { words(it.ability, it.source, it.origin) }
            is Announced.Spell, null -> ""
        }
        return when (val c = m.engine.pending?.continuation) {
            is Continuation.Announcing -> announced(c.what)
            is Continuation.PlacingTriggers -> announced(c.current?.what)
            is Continuation.Resolving -> (m.engine.stackItems[c.item] ?: c.left)?.let { words(it.ability, it.source, it.origin) }.orEmpty()
            else -> ""
        }
    }

    /**
     * Whether [d] on [model] is the question [step] answers. Which of several effects applies first is asked of each object they apply to, in an order that may differ (CR 616.1):
     * the answer is for the card it was given for, for others of its name if the recorded round answered alike for all of those, and for any if it did so for all.
     */
    private fun asks(step: MacroStep, model: GameModel, d: Decision, round: Round): Boolean {
        if (d.kind != step.kind) return false
        val then = step.asked ?: return true
        val now = question(model, d)
        if (d !is Decision.ChooseReplacement) return round.same(then, now)
        return now.words == then.words && (now.card != null && now.card == then.card || round.same(then, now) && round.alike(step, then.name) || round.alike(step, null))
    }

    /** What [ability] says, or null. */
    private fun wordsOf(ability: Ability?): String? = when (ability) {
        is Ability.Activated -> ability.text
        is Ability.Triggered -> ability.text
        is Ability.Spell -> ability.text
        is Ability.SpecialAction -> ability.text
        is Keyword -> ability.text
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() }

    /** [words] of an ability of the card [name] without its name, whole or short ("When Opal Queen dies" of Opal Queen, the First): the same ability of another card says its own. */
    private fun unnamed(words: String, name: String): String =
        listOf(name, name.substringBefore(',')).filter { it.isNotEmpty() }.fold(words) { said, own -> said.replace(own, "~") }

    private fun sourceOf(m: GameModel, d: Decision): String = d.source?.let { nameOf(m, m.engine.stackItems[it]?.source ?: it) }.orEmpty().take(MAX_TEXT)

    /** [MacroStep.did] of [input], which answers [d] or acts on [m]. */
    private fun did(m: GameModel, input: Input, d: Decision?): List<String> = when (input) {
        is Input.Activate -> listOfNotNull(abilityWords(m, input.source, input.ability))
        is Input.Cast -> listOfNotNull(input.way.permission?.source?.takeIf { it != input.card }?.let { nameOf(m, it).take(MAX_TEXT) })
        is Input.Answer -> input.answer.let { a -> when {
            d is Decision.OrderTriggers && a is Answer.Order -> a.order.map { i -> d.triggers.firstOrNull { it.index == i }?.let { triggerWords(m, it) }.orEmpty() }
            d is Decision.Modes && a is Answer.Modes -> a.chosen.map { i -> d.options.firstOrNull { it.index == i }?.let(::modeWords).orEmpty() }
            d is Decision.ChooseReplacement && a is Answer.Replacement -> d.options.filter { it.index == a.index }.map { effectWords(m, it) }
            d is Decision.ManaPayment && a is Answer.ManaPayment -> m.engine.player(d.player).manaPool.let { pool ->
                a.uses.filterIsInstance<ManaUse.Pool>().map { use -> pool.getOrNull(use.index)?.let(::manaWords).orEmpty() } }
            else -> emptyList()
        } }
        else -> emptyList()
    }

    /**
     * The recorded answer [a] to [d] on [model], its places in the game's lists those where what they stood for ([did]) is listed now: the same
     * abilities in the same order (CR 603.3b; those of what stands in another's place in [round] in its), the same modes, the same effect, mana
     * alike; null when that isn't there.
     */
    private fun placed(a: Answer, did: List<String>, d: Decision, model: GameModel, round: Round): Answer? = when {
        a is Answer.Order && d is Decision.OrderTriggers -> d.triggers.map { triggerWords(model, it) }.let { now ->
            sameOrder(did, now) ?: sameOrder(did.map(::ability), now.map(::ability)) ?: sameOrder(did.map(::ability), now.map { round.asThen(ability(it)) })
        }?.let { order -> Answer.Order(order.map { d.triggers[it].index }) }
        a is Answer.Modes && d is Decision.Modes -> if (did.size != a.chosen.size) null
            else did.mapNotNull { words -> d.options.firstOrNull { modeWords(it) == words }?.index }.takeIf { it.size == did.size }?.let { Answer.Modes(it) }
        a is Answer.Replacement && d is Decision.ChooseReplacement -> d.options.firstOrNull { effectWords(model, it) == did.singleOrNull() }?.let { Answer.Replacement(it.index) }
        a is Answer.ManaPayment && d is Decision.ManaPayment -> {
            val pool = model.engine.player(d.player).manaPool.map(::manaWords)
            val spent = mutableSetOf<Int>()
            val wanted = did.iterator()
            val uses = a.uses.map { use -> if (use !is ManaUse.Pool) use else {
                val words = if (wanted.hasNext()) wanted.next() else null
                pool.indices.firstOrNull { it !in spent && pool[it] == words }?.let { spent += it; ManaUse.Pool(it) } } }
            if (null in uses) null else a.copy(uses = uses.filterNotNull())
        }
        else -> a
    }

    /** The places in [now] of the triggers in the order [recorded] had them: the same ones each in its place; where there are more or fewer
     * of them than then, those alike together in the recorded order. Null when one wasn't among the recorded, or those alike weren't
     * together there. */
    internal fun sameOrder(recorded: List<String>, now: List<String>): List<Int>? {
        val left = now.indices.toMutableList()
        val same = recorded.map { words -> left.firstOrNull { now[it] == words }?.also { left.remove(it) } }
        if (left.isEmpty() && null !in same) return same.filterNotNull()
        val groups = recorded.filterIndexed { i, words -> i == 0 || recorded[i - 1] != words }
        if (groups.distinct().size != groups.size || now.any { it !in groups }) return null
        return now.indices.sortedBy { groups.indexOf(now[it]) }
    }

    /** What [t] is: its source's name and its ability's words, before them, set off by a tab, what it triggered on where one ability did so
     * several times ([TriggerOption.event]; cut short where they are many, so the ability's words always fit). */
    private fun triggerWords(m: GameModel, t: TriggerOption): String = t.source?.let { nameOf(m, it) }.orEmpty().let { name ->
        (t.event?.objects.orEmpty().flatMap { it.ids }.joinToString { nameOf(m, it) }.take(MAX_TEXT / 3) + "\t" + name + ": " +
            unnamed((t.text ?: t.origin?.let(::place)).orEmpty(), name)).take(MAX_TEXT) }

    /** The part of [triggerWords] that says the ability. */
    private fun ability(words: String): String = words.substringAfter('\t')

    private fun modeWords(o: ModeOption): String = (o.text ?: "mode ${o.index + 1}").take(MAX_TEXT)

    private fun effectWords(m: GameModel, o: ReplacementOption): String = "${o.source?.let { nameOf(m, it) }.orEmpty()}: ${o.text.orEmpty()}".take(MAX_TEXT)

    private fun manaWords(unit: ManaUnit): String = (listOf(unit.color?.toString() ?: "colorless") + listOfNotNull("snow".takeIf { unit.snow }) +
        unit.words.ifEmpty { if (unit.hasRiders) listOf("restricted") else emptyList() }).joinToString().take(MAX_TEXT)

    /** The words of ability [origin] of [source] on [m], as that is there or last was ("{T}: Add {C}."; a keyword's its own, "Equip {2}"), without its name; null where it has
     * none. */
    private fun abilityWords(m: GameModel, source: ObjectId, origin: AbilityOrigin): String? {
        val all = (m.view()[source]?.characteristics ?: arcanum.engine.Inspect.lastKnown(m.engine, source)?.characteristics)?.abilities.orEmpty()
        fun words(at: AbilityOrigin): String? = wordsOf(all.firstOrNull { it.origin == at }?.ability)
        return (words(origin) ?: (origin as? AbilityOrigin.Expansion)?.let { x -> words(x.keyword)?.let { "$it (${x.index + 1})" } })
            ?.let { unnamed(it, nameOf(m, source)) }?.take(MAX_TEXT)
    }

    /** Where on its object the ability at [origin] is, without the object or effect it is had from, which may be another each round (CR 400.7). */
    private fun place(origin: AbilityOrigin): String = when (origin) {
        is AbilityOrigin.Expansion -> "${place(origin.keyword)}/${origin.index}"
        is AbilityOrigin.FromEffect -> "effect/${origin.mechanic}.${origin.index}"
        is AbilityOrigin.FromAbility -> "by ${place(origin.by)}/${origin.mechanic}.${origin.index}"
        is AbilityOrigin.Borrowed -> "borrowed ${place(origin.origin)}"
        else -> origin.key
    }

    /**
     * How near [option] on [model] comes to what [recorded] did, told by [did] ([MacroStep.did]): 0 the very same; else the same ability of
     * another object, or the same way of casting where what allows it is new, as it is each time the card changes zones (CR 400.7: its own
     * "you may cast this card from your graveyard", an effect made anew each round) or another card alike; null: another ability or way.
     */
    private fun nearness(recorded: Input, did: List<String>, option: Input, model: GameModel): Int? = when {
        recorded is Input.PlayLand && option is Input.PlayLand -> if (option.face == recorded.face) 0 else null
        recorded is Input.Activate && option is Input.Activate -> {
            val words = did.firstOrNull()
            when {
                // CR 118.9b: for the same cost, where a free one may be paid too
                !sameCost(recorded, option, model) -> null
                words != null && abilityWords(model, option.source, option.ability) != words -> null
                option.ability == recorded.ability -> 0
                words != null || place(option.ability) == place(recorded.ability) -> 1
                else -> null
            }
        }
        recorded is Input.Cast && option is Input.Cast -> {
            val then = recorded.way
            val now = option.way
            val by = then.permission
            val from = now.permission
            when {
                now == then -> 0
                now.face != then.face || now.fused != then.fused || now.alternative?.let(::place) != then.alternative?.let(::place) -> null
                by == null || from == null -> if (by == from) 1 else null
                (from.effect == null) != (by.effect == null) || from.ability?.let(::place) != by.ability?.let(::place) -> null
                (from.source == option.card) != (by.source == recorded.card) -> null
                from.source == option.card || by.source?.let { current(model.engine, it) } == from.source -> 1
                from.source?.let { nameOf(model, it) }.orEmpty().take(MAX_TEXT) == did.firstOrNull().orEmpty() -> 2
                else -> null
            }
        }
        else -> null
    }

    /** Whether [option] on [model] pays the cost [recorded] did: the one it named ([Input.Activate.paying]), or its ability's own. */
    private fun sameCost(recorded: Input.Activate, option: Input.Activate, model: GameModel): Boolean {
        if (recorded.paying == null && option.paying == null) return true
        val ability = model.view()[option.source]?.characteristics?.abilities.orEmpty().firstOrNull { it.origin == option.ability }?.ability
        val own = ((ability as? arcanum.api.Ability.Activated)?.cost ?: (ability as? arcanum.api.Ability.SpecialAction)?.cost)?.parts
        return (recorded.paying?.parts ?: own) == (option.paying?.parts ?: own)
    }

    /** The player [me]'s options on [model] that do what [recorded] did, as the game lists them, with how near each comes ([nearness]). */
    private fun actions(recorded: Input, did: List<String>, model: GameModel, me: PlayerId): List<Pair<Input, Int>> =
        if (actedWith(recorded) == null) emptyList() else Engine.options(model.engine, me, model.keptView(), EnginePreferences.of(model.engine))
            .mapNotNull { option -> nearness(recorded, did, option, model)?.let { option to it } }

    /** Where a chosen object stood among the copies there were to choose from. */
    private class Places(val newest: Int?, val oldest: Int?, val copies: Int, val asks: Boolean)

    /**
     * The places of [chosen] (objects of one name [input] names together, slot [slot] the first) among the copies of that name on
     * their side it could have named: from the newest and from the oldest (CR 613.7), copies alike in everything ([AlikeCards])
     * taken for each other, so one tapped out of a pile of three alike counts as the newest and as the oldest. No places where
     * copies have no order a player sees (a hand, a library, a card without a name).
     */
    private fun places(m: GameModel, input: Input, did: List<String>, slot: Int, chosen: List<ObjectId>, me: PlayerId): Map<ObjectId, Places> {
        val s = m.engine
        val first = chosen.first()
        val name = nameOf(m, first)
        val zone = s.obj(first)?.zone
        val token = s.obj(first)?.token == true
        // The player's options are read only when there is another copy at all
        val around = if (s.stackItems.containsKey(first)) s.stackItems.keys.toList() else s.objects.values.filter { it.zone == zone }.map { it.id }
        val copies = if (around.none { it !in chosen && nameOf(m, it) == name }) chosen
            else (copiesOf(m, name, sideOf(m, first) == me, candidates(input, slot, m, me) { actions(input, did, m, me) }.orEmpty(), me) + chosen).distinct()
        val asks = token || copies.any { it !in chosen }
        val ordered = name.isNotEmpty() && zone != Zone.Hand && zone != Zone.Library
        if (!ordered) return chosen.associateWith { Places(null, null, copies.size, asks) }
        val judged = if (copies.size > 1) AlikeCards.of(s, copies) else null
        fun alike(id: ObjectId): Any = judged?.invoke(id) ?: id
        val oldestFirst = byAge(s, copies)
        fun ranks(order: List<ObjectId>): Map<ObjectId, Int> {
            val free = order.indices.toMutableList()
            return chosen.associateWith { id -> free.first { alike(order[it]) == alike(id) }.also { free.remove(it) } + 1 }
        }
        val newest = ranks(oldestFirst.asReversed())
        val oldest = ranks(oldestFirst)
        return chosen.associateWith { Places(newest[it], oldest[it], copies.size, asks) }
    }

    /** Whose [id] is on [m]: its controller, or its owner where nothing has a controller (CR 108.4). */
    private fun sideOf(m: GameModel, id: ObjectId): PlayerId? =
        m.engine.stackItems[id]?.let { StackControl.of(m.engine, id) { m.view() } } ?: m.view()[id]?.let { it.controller ?: it.owner } ?: m.engine.obj(id)?.owner

    /** Those of [ids] named [name] (any, with no name) on the same side: [yours] the player [me]'s, else other players'. A copy
     * is never looked for on the other side than the one chosen in the recorded round. */
    private fun copiesOf(m: GameModel, name: String, yours: Boolean, ids: List<ObjectId>, me: PlayerId): List<ObjectId> =
        ids.filter { (name.isEmpty() || nameOf(m, it) == name) && (sideOf(m, it) == me) == yours }

    /** [ids] by when they entered their zone, the first first (made at once: as the game lists them, the same on every device). */
    private fun byAge(state: GameState, ids: List<ObjectId>): List<ObjectId> {
        val listed = (state.battlefield + state.stack).withIndex().associate { (i, id) -> id to i }
        return ids.sortedWith(compareBy({ entered(state, it) }, { listed[it] ?: Int.MAX_VALUE }, { it.toString() }))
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

    /** What a step does, in a few words (its cards are drawn beside them): what is cast or activated, what a choice was asked for,
     * what a pass lets happen. */
    private fun textOf(m: GameModel, input: Input, d: Decision?): String = when (input) {
        is Input.PassPriority -> m.engine.stack.lastOrNull()?.let { PASS + nameOf(m, it).ifEmpty { if (m.engine.obj(it)?.faceDown == true) "a face-down spell" else "the top of the Stack" } + RESOLVES } ?: "Pass, nothing on the Stack"
        is Input.Cast -> "Cast ${nameOf(m, input.card)}"
        is Input.Activate -> "Activate ${nameOf(m, input.source)}"
        is Input.PlayLand -> "Play ${nameOf(m, input.card)}"
        is Input.DeclareAttackers -> if (input.attacks.isEmpty()) "Attack with nothing" else "Attack"
        is Input.DeclareBlockers -> if (input.blocks.isEmpty()) "Block with nothing" else "Block"
        is Input.Answer -> {
            val from = d?.source?.let { nameOf(m, it) }?.takeIf { it.isNotEmpty() }?.let { " for $it" }.orEmpty()
            val a = input.answer
            when (d) {
                is Decision.ChooseObjects -> d.text
                is Decision.Targets -> (a as? Answer.Targets)?.chosen?.size.let { n -> if (n == 1) "Choose a target$from" else if (n == 0) "Choose no target$from" else "Choose targets$from" }
                is Decision.May -> "${d.text.trimEnd().removeSuffix(".")}: ${if ((a as? Answer.YesNo)?.yes == true) "Yes" else "No"}"
                is Decision.ManaPayment -> "Pay ${d.cost}"
                is Decision.ChooseOption -> (d.text?.trimEnd()?.removeSuffix(".")?.let { "$it: " } ?: "Choose ") + "“${(a as? Answer.Option)?.chosen}”"
                is Decision.Modes -> (a as? Answer.Modes)?.chosen.orEmpty().let { chosen -> "Choose$from: " +
                    chosen.joinToString(" and ") { i -> d.options.firstOrNull { it.index == i }?.text?.trimEnd()?.removeSuffix(".") ?: "mode ${i + 1}" } }
                is Decision.Announce -> "${d.name} = ${(a as? Answer.Number)?.value}$from"
                is Decision.ChooseNumber -> "Choose ${(a as? Answer.Number)?.value}$from"
                is Decision.ChooseColor -> "Choose ${if (a is Answer.Colorless) "colorless" else (a as? Answer.ColorChoice)?.color.toString().lowercase()}$from"
                is Decision.ChooseColors -> "Choose ${listed((a as? Answer.Colors)?.chosen.orEmpty().map { it.toString().lowercase() })}$from"
                is Decision.ChooseSubtype -> "Choose ${(a as? Answer.SubtypeChoice)?.subtype}$from"
                is Decision.ChooseCardType -> "Choose ${(a as? Answer.CardTypeChoice)?.cardType.toString().lowercase()}$from"
                is Decision.ChooseCardName -> "Name ${(a as? Answer.CardName)?.name}$from"
                is Decision.ChoosePlayer -> "Choose a player$from"
                is Decision.Divide -> "Divide ${d.amount}$from" + (a as? Answer.Division)?.shares?.takeIf { it.isNotEmpty() }?.let { all -> ": " + listed(all.map { "${it.amount}" }) }.orEmpty()
                // The last put on the Stack resolves first (CR 405.5, 603.3b)
                is Decision.OrderTriggers -> (a as? Answer.Order)?.order.orEmpty().asReversed()
                    .mapNotNull { i -> d.triggers.firstOrNull { it.index == i }?.source?.let { nameOf(m, it) }?.takeIf { it.isNotEmpty() } }
                    .let { by -> "Order the triggers" + if (by.size < 2) "" else ": ${by.first()} resolves first, then " + by.drop(1).joinToString(", then ") }
                is Decision.ChooseReplacement -> "Choose which effect applies first" + (a as? Answer.Replacement)?.let { r ->
                    d.options.firstOrNull { it.index == r.index }?.source?.let { nameOf(m, it) }?.takeIf { it.isNotEmpty() }?.let { ": $it" } }.orEmpty()
                is Decision.LegendRule -> "Keep one ${d.name} (the legend rule)"
                // A question without words of its own here, by its kind
                else -> (d?.kind?.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Answer") + from
            }
        }
        else -> kindOf(input)
    }.take(MAX_TEXT)

    /** What the game asks with [d], as a stop's reason says it ("“Sacrifice a creature”", "targets for Opal Mender"), naming nothing [round] hides. */
    private fun asked(m: GameModel, d: Decision, round: Round): String {
        val from = told(m, d.source, round).let { if (it.isEmpty()) "" else " for $it" }
        fun quoted(text: String) = if (round.tells(text)) "a choice$from" else "“${text.trimEnd().removeSuffix(".")}”"
        return when (d) {
            is Decision.ChooseObjects -> quoted(d.text)
            is Decision.May -> quoted(d.text)
            is Decision.Targets -> "targets$from"
            is Decision.Modes -> "modes$from"
            is Decision.ManaPayment -> "a payment of ${d.cost}$from"
            is Decision.Announce -> "${d.name}$from"
            is Decision.OrderTriggers -> "the order of triggers"
            is Decision.LegendRule -> if (d.among.any { round.hides(m.engine, it) }) "which permanent to keep" else "which ${d.name} to keep"
            is Decision.ChooseReplacement -> "which effect applies first$from"
            is Decision.Divide -> "a division$from"
            else -> "a choice$from"
        }.take(MAX_TEXT)
    }

    /** [id]'s name on [m] as a stop's reason may say it: "" where [round] hides it. */
    private fun told(m: GameModel, id: ObjectId?, round: Round): String = id?.takeIf { !round.hides(m.engine, it) }?.let { nameOf(m, it) }.orEmpty()

    /** The question [d] on [m] as why the round stops at step [index], or [after] it: the recorded round had another there, or none. */
    fun newQuestion(index: Int, m: GameModel, d: Decision, round: Round, after: Boolean = false): MacroCause = MacroCause.NewQuestion(index, asked(m, d, round), after)

    /** Whether [step] answers the question [d] on [m], after the steps of [round]. */
    fun answers(step: MacroStep, m: GameModel, d: Decision, round: Round): Boolean = step.input is Input.Answer && asks(step, m, d, round)

    /** Whether a round of [steps] ends at the question [d] on [m], asked after its last step: the one the recording ended at, or the one the next round begins with
     * (a recording stopped before that came again, the other player still to pass, doesn't know it). */
    fun endsAt(steps: List<MacroStep>, m: GameModel, d: Decision, round: Round): Boolean =
        steps.last().ends?.let { round.same(it, question(m, d)) } == true || beginsAt(steps, m, d, round) != null

    /** The step of [steps] a round that begins at the question [d] on [m] begins with: the first, or the first after the passes that let the question come, which were made
     * before it. Null: the round doesn't begin with that question. */
    fun beginsAt(steps: List<MacroStep>, m: GameModel, d: Decision, round: Round): Int? =
        steps.takeWhile { it.input is Input.PassPriority && !it.idle }.size.takeIf { n -> steps.getOrNull(n)?.let { it.asked != null && asks(it, m, d, round) } == true }

    /** What [step] does, as a stop's reason says it: "" where the game's own words for it name a card [round] hides ("Splice Opal Thread onto it: No"). */
    fun doing(step: MacroStep, round: Round): String = step.text.takeUnless { step.kind in QUOTED && round.tells(it) }.orEmpty()

    /** The questions a step tells of in the game's words, which may name a card. */
    private val QUOTED = setOf("May", "ChooseObjects", "ChooseOption")

    /** The payment [d] on [m] can't be made at step [index]. */
    private fun unpaid(index: Int, m: GameModel, d: Decision, round: Round): MacroCause = MacroCause.Unpayable(index, told(m, d.source, round).let { name ->
        if (name.isNotEmpty() && (m.engine.pending?.continuation as? Continuation.Announcing)?.what is Announced.Ability) "$name's ability" else name })

    // ---- What a payment takes (owner, 2026-12-24)

    /**
     * What the mana payment [input] took from [payer] beside what was tapped, and the cards it used up, read from the [changes] of its engine step;
     * nothing for any other input. Up to where the mana is spent they are the payment's own (CR 601.2g before 601.2h: the rest of the cost comes
     * after it), but for what the spell or ability that asks it did before as it resolves ([CausedBy.item]): what its mana abilities cost ([CausedBy] says nothing of a
     * cost) and did ("deals 1 damage to you"), life for Phyrexian mana.
     */
    private fun price(input: Input, changes: List<Change>, payer: PlayerId): Pair<MacroPrice, List<Move>> {
        val uses = ((input as? Input.Answer)?.answer as? Answer.ManaPayment)?.uses ?: return MacroPrice() to emptyList()
        val sources = uses.filterIsInstance<ManaUse.Ability>().map { it.source }.toSet()
        fun its(by: CausedBy?) = by == null || by.item == null && by.source in sources
        val spent = changes.indexOfLast { it is Change.ManaPool && it.player == payer && Meaning.ManaSpent in it.meanings }
        // Paid without any mana: 2 life for each symbol paid so (CR 107.4f)
        var life = if (spent < 0) 2 * uses.count { it is ManaUse.Life } else 0
        var energy = 0
        var counters = 0
        val used = mutableListOf<Move>()
        for (change in changes.take(spent + 1)) when (change) {
            is Change.Life -> if (change.player == payer && its(change.by)) life += maxOf(0, change.before - change.after)
            is Change.Counters -> if (its(change.by)) {
                val off = maxOf(0, (change.before?.count ?: 0) - (change.after?.count ?: 0))
                if (change.holder is TargetRef.Player && change.kind == CounterKind.Energy) energy += off else counters += off
            }
            // A spell cast by the very effect that has it paid went to the Stack before (its step is redone from its start)
            is Change.ZoneChange -> if (its(change.by)) used += change.moves.filter { it.after.zone != Zone.Stack }
            else -> {}
        }
        // CR 702.66a: delve's cards pay some of the mana, exiled after the rest of it is spent
        val delved = uses.filterIsInstance<ManaUse.Special>().filter { it.way == ManaPaymentWay.ExileFromGraveyard }.flatMap { it.objects }.toSet()
        used += changes.drop(spent + 1).filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.filter { it.before.id in delved }
        return MacroPrice(life, energy, counters, used.map(::leftAs)) to used
    }

    /** The name [move]'s object left with, or "". */
    private fun leftAs(move: Move): String =
        (move.seen?.characteristics?.name ?: move.before.definition.faces.getOrNull(move.before.face)?.name).orEmpty().take(MAX_TEXT)

    /**
     * Why the autotapped payment [input] of step [index] ([step]), just made on [m] by [changes], stops the round: it took more from
     * [payer] than the recorded one ([MacroStep.price]), or used up something else; null: it didn't.
     */
    fun costlier(index: Int, step: MacroStep, input: Input, changes: List<Change>, payer: PlayerId, m: GameModel, round: Round): MacroCause? {
        val then = step.price
        val (now, used) = price(input, changes, payer)
        val known = then.cards.groupingBy { it }.eachCount()
        val more = used.groupBy(::leftAs).filter { (name, all) -> all.size > (known[name] ?: 0) }.values.flatten()
        // Nothing of it was made: a card the other players couldn't see before is named to nobody
        val cards = more.groupBy { if (round.hides(m.engine, it.before.id)) "" else leftAs(it) }.map { (name, all) -> when {
            name.isEmpty() -> if (all.size == 1) "a card" else "${all.size} cards"
            all.size == 1 -> name
            else -> "$name ×${all.size}"
        } }
        val cost = cards + listOfNotNull("${now.life} life".takeIf { now.life > then.life }, "${now.energy} energy".takeIf { now.energy > then.energy },
            (if (now.counters == 1) "a counter" else "${now.counters} counters").takeIf { now.counters > then.counters })
        return if (cost.isEmpty()) null else MacroCause.Costlier(index, listed(cost).take(MAX_TEXT))
    }

    // ---- Working a step out in a later round

    /** What a step's object choice came to. */
    sealed interface Picked {
        data class Object(val id: ObjectId) : Picked
        data class Failed(val why: MacroCause) : Picked
    }

    /** What a step came to in a later round: the [Made.input] to make, naming these [Made.chosen] (one per slot), or a stop ([Failed.why]). */
    sealed interface Resolution {
        data class Made(val input: Input, val chosen: List<ObjectId> = emptyList()) : Resolution
        data class Failed(val why: MacroCause) : Resolution
    }

    /** A round of [steps] to work out from [m] on. All players read why it stops though it isn't made: a card one of them can't see now, in a hand or a library, is named in no
     * reason (STK-252). */
    fun round(m: GameModel, steps: List<MacroStep>): Round {
        val seen = m.engine.players.map { Host.visible(m.engine, it.id, m.view()) }
        val hidden = m.engine.objects.values.filter { o -> seen.any { o.id !in it } }
        return Round(steps, hidden.map { it.card }.toSet()) { hidden.flatMap { o -> o.definition.faces.map { it.name } }.filter { it.isNotEmpty() }.toSet() }
    }

    /** A round of the recorded [steps] being worked out, as far as it is ([next], a step at a time, one left out included): what each step [made]
     * ([Qualifier.MadeThisRound]) and [chose] ([Qualifier.AsChosen], one object per slot). [hidden]: the cards some player couldn't see as it
     * began, [names] theirs. */
    class Round(private val steps: List<MacroStep>, private val hidden: Set<CardId>, names: () -> Set<String>) {
        private val names by lazy(names)
        val made = mutableListOf<MutableList<ObjectId>>()
        val chose = mutableListOf<List<ObjectId>>()
        /** The names of what "anything that fits" chose in the place of something of another name, by that name. */
        private val stands = HashMap<String, MutableSet<String>>()

        fun next(chosen: List<ObjectId> = emptyList()) {
            made += mutableListOf<ObjectId>()
            chose += chosen
        }

        /** Whether [id] on [s] is a card some player couldn't see as the round began, or an ability of one. */
        internal fun hides(s: GameState, id: ObjectId): Boolean = (id as? ObjectId.Card)?.let { it.card in hidden } == true ||
            s.stackItems[id]?.source?.let { it != id && hides(s, it) } == true

        /** Whether [words] name such a card ("Splice X onto it?", "Cast X without paying its mana cost?" of one in the library). */
        internal fun tells(words: String): Boolean = names.any { it in words }

        /** Whether the recorded round answered the question of [step], asked of several objects, alike for all of them ([name]: for all so named). */
        internal fun alike(step: MacroStep, name: String?): Boolean =
            steps.filter { it.kind == step.kind && it.asked?.words == step.asked?.words && (name == null || it.asked?.name == name) }.all { it.did == step.did }

        internal fun stands(now: String, then: String) { if (now != then) stands.getOrPut(then) { mutableSetOf() } += now }

        /** An ability's [words], begun with the name of what has it, as the one in whose place that stands this round has them. */
        internal fun asThen(words: String): String = stands.entries.firstNotNullOfOrNull { (then, now) ->
            now.firstOrNull { words.startsWith("$it: ") }?.let { "$then: " + words.removePrefix("$it: ") } } ?: words

        /** Whether [now] is the question asked [then]: the same words, of the same name or of what stands in its place this round. */
        internal fun same(then: MacroQuestion, now: MacroQuestion): Boolean = now.words == then.words &&
            (now.name == then.name || now.name.isEmpty() || then.name.isEmpty() || now.name in stands[then.name].orEmpty())
    }

    /**
     * Step [index] ([step]) of a later round on [model] (the state where the player [me] acts next), after the steps of [round]: the
     * input it makes, or why the round differs (spec point 6: a different or new question, an object its qualifier can't choose, a
     * cost no longer payable; the engine's own refusal comes when it is made).
     */
    fun resolve(step: MacroStep, index: Int, model: GameModel, me: PlayerId, round: Round): Resolution {
        val s = model.engine
        val d = s.pending?.decision
        val recorded = step.input
        if (recorded is Input.Answer) {
            if (d == null) return Resolution.Failed(MacroCause.NoQuestion(index, doing(step, round)))
            if (!asks(step, model, d, round)) return Resolution.Failed(newQuestion(index, model, d, round))
        } else if (d != null) return Resolution.Failed(newQuestion(index, model, d, round))
        if (recorded is Input.PassPriority) return Resolution.Made(Input.PassPriority(s.priority.holder ?: me))
        if (d is Decision.ManaPayment && step.answer != Qualifier.SameAnswer) {
            if (d.suggestion.isEmpty()) return Resolution.Failed(unpaid(index, model, d, round))
            return Resolution.Made(Input.Answer(d.id, Answer.ManaPayment(d.suggestion)))
        }
        val same by lazy { actions(recorded, step.did, model, me) }
        // The choices that name one object first, then those that take any copy or anything left; an object the step names twice
        // is chosen once
        val chosen = HashMap<ObjectId, ObjectId>()
        val firsts = step.slots.indices.distinctBy { step.slots[it].recorded }
        for (i in firsts.sortedBy { step.slots[it].qualifier.let { q -> if (q is Qualifier.Named || q == Qualifier.AnyFits) 1 else 0 } }) {
            when (val p = pick(step, index, i, model, me, round, chosen.values.toSet()) { candidates(recorded, i, model, me) { same } }) {
                is Picked.Object -> {
                    chosen[step.slots[i].recorded] = p.id
                    round.stands(nameOf(model, p.id), step.slots[i].name)
                }
                is Picked.Failed -> return Resolution.Failed(p.why)
            }
        }
        val ids = step.slots.map { chosen.getValue(it.recorded) }
        // An action is the player's own option now, the likest there is: what allows it may be new since (CR 400.7, [nearness])
        if (actedWith(recorded) != null) return same.filter { actedWith(it.first) == ids.first() }.minByOrNull { it.second }
            ?.let { Resolution.Made(it.first, ids) } ?: Resolution.Failed(MacroCause.NotAllowed(index, step.text))
        val input = substitute(recorded, ids, d?.id)
        if (input !is Input.Answer || d == null) return Resolution.Made(input, ids)
        return placed(input.answer, step.did, d, model, round)?.let { Resolution.Made(input.copy(answer = it), ids) } ?: Resolution.Failed(
            if (d is Decision.ManaPayment) unpaid(index, model, d, round) else MacroCause.OtherChoices(index, asked(model, d, round)))
    }

    /**
     * The objects slot [slot] of [recorded] may choose on [model] (null: the step doesn't list them, the engine judges): an answer's
     * from its decision's options, an action's object (its card or source) from those of the player's options that do the same
     * ([actions]), an attack's or a block's from the creatures that could be named there.
     */
    private fun candidates(recorded: Input, slot: Int, model: GameModel, me: PlayerId, same: () -> List<Pair<Input, Int>>): List<ObjectId>? {
        val s = model.engine
        if (recorded is Input.Answer) return when (val d = s.pending?.decision) {
            is Decision.Targets -> d.options.filterIsInstance<TargetRef.Object>().map { it.id }
            is Decision.ChooseObjects -> d.options
            is Decision.LegendRule -> d.among
            is Decision.Divide -> d.among.filterIsInstance<TargetRef.Object>().map { it.id }
            else -> null
        }
        fun creatures(ready: Boolean) = s.battlefield.filter { id ->
            val v = model.view()[id]
            v?.controller == me && v.characteristics?.isType(CardType.Creature) == true && s.obj(id)?.tapped == false &&
                (!ready || !v.summoningSick || v.has { it == Mechanic.IgnoresSummoningSickness })
        }
        // Those the game takes alone first (CR 508.1c, 702.3b: a creature with defender can't attack), then those it might take with others
        // CMB-108: the blocks they choose for another player too
        fun offered(ids: (Input) -> List<ObjectId>) = (Engine.options(s, me, model.keptView(), EnginePreferences.of(s)) + Attention.declarationsBy(s, me)).flatMap(ids)
        when (recorded) {
            is Input.DeclareAttackers -> return objectIds(recorded).getOrNull(slot)?.let { id ->
                if (recorded.attacks.any { it.attacker == id })
                    (offered { (it as? Input.DeclareAttackers)?.attacks.orEmpty().map { a -> a.attacker } } + creatures(ready = true)).distinct()
                else if (recorded.attacks.any { id in it.enlisted }) creatures(ready = false) else null }
            is Input.DeclareBlockers -> return objectIds(recorded).getOrNull(slot)?.let { id ->
                if (recorded.blocks.any { it.blocker == id })
                    (offered { (it as? Input.DeclareBlockers)?.blocks.orEmpty().map { b -> b.blocker } } + creatures(ready = false)).distinct()
                else s.combat?.attackers?.map { it.id } }
            else -> {}
        }
        if (slot != 0 || actedWith(recorded) == null) return null
        return same().mapNotNull { actedWith(it.first) }.distinct()
    }

    /** The object slot [i] of [step] (the macro's [index]th) chooses on [model] by its qualifier, after the steps of [round], none of
     * [taken] (what the step's other choices came to); [candidates]: those it may be. */
    private fun pick(step: MacroStep, index: Int, i: Int, model: GameModel, me: PlayerId, round: Round, taken: Set<ObjectId>,
        candidates: () -> List<ObjectId>?): Picked {
        val s = model.engine
        val slot = step.slots[i]
        val qualifier = slot.qualifier
        // A stop's reason is read by the other players too: a card they couldn't see as it was chosen isn't named in it
        val known = slot.name.takeIf { it.isNotEmpty() && !slot.secret }
        val what = known ?: "card"
        val cands by lazy(candidates)
        fun fits(id: ObjectId) = cands?.contains(id) != false
        // CR 601.2h, CR 602.2b: a cast or an activation the game doesn't offer only for its mana is told so
        fun unpayable(id: ObjectId): Boolean {
            val input = if (i > 0) return false else when (val r = step.input) {
                // The ability as it is there now, one given anew each round too
                is Input.Activate -> r.copy(source = id, ability = model.view()[id]?.characteristics?.abilities.orEmpty()
                    .mapNotNull { a -> nearness(r, step.did, r.copy(source = id, ability = a.origin), model)?.let { a.origin to it } }.minByOrNull { it.second }?.first ?: r.ability)
                // Its own permission ("you may cast this card from your graveyard") is the card's as it is now
                is Input.Cast -> r.copy(card = id, way = r.way.permission?.takeIf { it.source == r.card }?.let { r.way.copy(permission = it.copy(source = id)) } ?: r.way)
                else -> return false
            }
            return CastScreen.leftOut(s, input, model.view(), EnginePreferences.of(s)) == CastScreen.MANA_UNPAYABLE
        }
        val noMana = MacroCause.Unpayable(index, known?.let { if (step.input is Input.Activate) "$it's ability" else it }.orEmpty())
        fun none(): Picked = Picked.Failed(
            if (copiesOf(model, slot.name, slot.yours, s.objects.keys.toList(), me).take(MAX_TRIED).any(::unpayable)) noMana
            else MacroCause.NoneToChoose(index, if (slot.secret) nameless(qualifier) else qualifier))
        fun these(id: ObjectId): Picked = when {
            !fits(id) -> Picked.Failed(if (unpayable(id)) noMana else MacroCause.Unusable(index, known ?: "the card", step.kind))
            id in taken -> Picked.Failed(MacroCause.Twice(index, what))
            else -> Picked.Object(id)
        }
        fun ranked(rank: Int, name: String, newest: Boolean): Picked {
            val pool = copiesOf(model, name, slot.yours, cands ?: return none(), me)
            val oldestFirst = byAge(s, pool)
            return (if (newest) oldestFirst.asReversed() else oldestFirst).getOrNull(rank - 1)?.let(::these) ?: none()
        }
        return when (qualifier) {
            // CR 400.7, CR 704.5d: the card's object now, wherever it went; a token that left the battlefield is gone
            is Qualifier.ThisExact -> current(s, qualifier.id)?.let(::these) ?: Picked.Failed(MacroCause.Gone(index, what))
            is Qualifier.MadeThisRound -> {
                val id = round.made.getOrNull(qualifier.step)?.filter { qualifier.name.isEmpty() || nameOf(model, it) == qualifier.name }?.getOrNull(qualifier.nth)
                    ?: return none()
                if (exists(s, id)) these(id) else Picked.Failed(MacroCause.Gone(index, what))
            }
            is Qualifier.AsChosen -> round.chose.getOrNull(qualifier.step)?.getOrNull(qualifier.slot)?.let(::these) ?: none()
            is Qualifier.Newest -> ranked(qualifier.rank, qualifier.name, newest = true)
            is Qualifier.Oldest -> ranked(qualifier.rank, qualifier.name, newest = false)
            is Qualifier.Named -> {
                val pool = cands ?: (s.objects.keys + s.stackItems.keys).toList()
                copiesOf(model, qualifier.name, slot.yours, pool, me).firstOrNull { it !in taken }?.let { Picked.Object(it) } ?: none()
            }
            Qualifier.AnyFits -> cands?.firstOrNull { it !in taken }?.let { Picked.Object(it) } ?: none()
            Qualifier.SameAnswer -> current(s, slot.recorded)?.let(::these) ?: Picked.Failed(MacroCause.Gone(index, what))
        }
    }

    // ---- Words and checks

    /** A qualifier of one of [steps] as its chip says it, for one object. */
    fun label(q: Qualifier, steps: List<MacroStep> = emptyList()): String = label(listOf(q), steps)

    /** One reading of a choice of one of [steps] as the question and its chip say it: how a later round chooses the objects chosen together, by
     * [qualifiers], one each ([MacroPick.readings]): "The 2nd newest", "The 3 oldest", "The 1st made this round, by step 2". */
    fun label(qualifiers: List<Qualifier>, steps: List<MacroStep> = emptyList()): String {
        val n = qualifiers.size
        return when (val q = qualifiers.first()) {
            is Qualifier.ThisExact -> if (n == 1) "Exactly this one" else "Exactly these $n"
            is Qualifier.MadeThisRound -> {
                // What a pass let resolve is made by the step before it; by a pass before the first step, only this round. Always which of
                // them, also of a single one (owner, 2026-12-25)
                val made = qualifiers.filterIsInstance<Qualifier.MadeThisRound>().groupBy { number(steps, it.step) }.toList().sortedBy { it.first }
                    .map { (step, of) -> "the ${listed(of.map { it.place }.sorted().map { ordinal(it + 1) })}" to step }
                val (which, by) = made.first()
                "The ${which.removePrefix("the ")} made this round" + (if (by > 0) ", by step $by" else "") +
                    made.drop(1).let { more -> if (more.isEmpty()) "" else ", and " + listed(more.map { (others, step) -> "$others by step $step" }) }
            }
            is Qualifier.AsChosen -> "As chosen in step ${number(steps, q.step)}"
            is Qualifier.Newest -> ranked(qualifiers.map { (it as? Qualifier.Newest)?.rank ?: 1 }, "newest")
            is Qualifier.Oldest -> ranked(qualifiers.map { (it as? Qualifier.Oldest)?.rank ?: 1 }, "oldest")
            is Qualifier.Named -> if (n == 1) "Any ${q.name}" else "Any $n named ${q.name}"
            Qualifier.AnyFits -> if (n == 1) "Anything that fits" else "Any $n that fit"
            Qualifier.SameAnswer -> "The same answer"
        }
    }

    /** How [step]'s answer is given again, as its chip says it: a payment autotapped, or from the same sources. */
    fun answerLabel(step: MacroStep, q: Qualifier): String = when {
        step.kind != "ManaPayment" -> label(q)
        q == Qualifier.SameAnswer -> "The same sources"
        else -> "Autotap mana"
    }

    /** "The newest", "The 2nd newest", "The 3 newest", "The newest and the 3rd newest". */
    private fun ranked(ranks: List<Int>, word: String): String = ranks.sorted().let { r ->
        if (r.size > 1 && r == (1..r.size).toList()) "The ${r.size} $word"
        else listed(r.map { if (it == 1) "the $word" else "the ${ordinal(it)} $word" }).replaceFirstChar { it.uppercase() }
    }

    private fun listed(words: List<String>): String = if (words.size < 2) words.joinToString() else words.dropLast(1).joinToString(", ") + " and " + words.last()

    private fun ordinal(n: Int): String = "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

    /**
     * Why a repeat stopped or can't begin, in plain words ([cause]) as [viewer] reads it: "you" for them, [name]'s words for another
     * player; its step first ("step 3, …") unless [step] is false.
     */
    fun why(cause: MacroCause, viewer: PlayerId?, step: Boolean = true, name: (PlayerId) -> String): String {
        fun who(p: PlayerId) = if (p == viewer) "you" else name(p)
        val text = when (cause) {
            is MacroCause.Gone -> "the ${cause.what} is gone"
            is MacroCause.NoneToChoose -> when (val q = cause.by) {
                is Qualifier.MadeThisRound -> (if (q.step >= 0) "step ${q.step + 1}" else "the round") + " made no ${q.name.ifEmpty { "such card" }} to choose this time"
                is Qualifier.Newest -> "there is no ${if (q.rank > 1) "${ordinal(q.rank)} newest " else ""}${q.name.ifEmpty { "card" }} to choose"
                is Qualifier.Oldest -> "there is no ${if (q.rank > 1) "${ordinal(q.rank)} oldest " else ""}${q.name.ifEmpty { "card" }} to choose"
                is Qualifier.Named -> "there is no ${q.name.ifEmpty { "such card" }} to choose"
                else -> "there is nothing to choose"
            }
            is MacroCause.Unusable -> when (cause.doing) {
                "Activate" -> "${cause.what}'s ability can't be activated"
                "Cast" -> "${cause.what} can't be cast"
                "PlayLand" -> "${cause.what} can't be played"
                "Attack" -> "${cause.what} can't attack"
                "Block" -> "${cause.what} can't block"
                else -> "${cause.what} can't be chosen"
            }
            is MacroCause.Twice -> "it would choose the same ${cause.what} twice"
            is MacroCause.Unpayable -> "not enough mana" + (if (cause.what.isEmpty()) "" else " for ${cause.what}")
            is MacroCause.Costlier -> "paying the mana would cost ${cause.cost} this time"
            is MacroCause.NotAllowed -> if (cause.doing.isEmpty()) "it isn't possible this time" else "“${cause.doing}” isn't possible"
            is MacroCause.NewQuestion -> "the game asks for ${cause.asked} at this point, which it didn't in the recorded round"
            is MacroCause.OtherChoices -> "the game offers other choices for ${cause.asked} than in the recorded round"
            is MacroCause.NoQuestion -> "the game doesn't ask for ${if (cause.doing.isEmpty()) "it" else "“${cause.doing}”"} this time"
            is MacroCause.TheirChoice -> "${who(cause.player)} would have a choice to make"
            is MacroCause.TheirMove -> "it would be ${if (cause.player == viewer) "your" else "${name(cause.player)}'s"} move"
            is MacroCause.Hidden -> "it would reveal something while ${who(cause.player)} can still respond"
            is MacroCause.WentOn -> "the game would go on to the next step (${cause.to.label})"
            is MacroCause.Elsewhere -> "a round begins in ${cause.from.label}, and this is ${cause.to.label}"
            is MacroCause.GameEnds -> cause.loser?.let { "${who(it)} would lose the game" } ?: "the game would end in a draw"
            MacroCause.GameOver -> "the game is over"
            is MacroCause.NotLoaded -> "a card would be named that isn't loaded"
            MacroCause.Endless -> "one round doesn't come to an end"
            is MacroCause.ByHand -> "${who(cause.player)} stopped it"
            is MacroCause.Acted -> "${who(cause.player)} did something else"
            is MacroCause.TakenBack -> cause.player?.let { "${who(it)} undid part of it" } ?: "part of it was taken back"
            is MacroCause.Interrupted -> "${who(cause.player)} responded, and that was undone"
            MacroCause.Failed -> "a round couldn't be worked out"
            MacroCause.Reloaded -> "the game was loaded again"
            MacroCause.Behind -> "there is more of the game to watch first"
            MacroCause.RequestOpen -> "an undo request waits for its answer"
            MacroCause.Drafting -> "something you began is still open"
            MacroCause.Busy -> "another macro is going on"
        }
        val after = when (cause) {
            is MacroCause.TheirChoice, is MacroCause.TheirMove, is MacroCause.WentOn, is MacroCause.GameEnds, is MacroCause.NotLoaded -> "after "
            is MacroCause.NewQuestion -> if (cause.after) "after " else ""
            else -> ""
        }
        return (cause.step?.takeIf { step && it >= 0 }?.let { "${after}step ${it + 1}, " } ?: "") + text
    }

    /** [cause] for the logs, without names. */
    fun plain(cause: MacroCause): String = why(cause, null) { "the player ${it.value.take(8)}" }.take(MAX_TEXT)

    /** What [notice] tells the player [viewer]. */
    fun said(notice: MacroNotice, viewer: PlayerId?, name: (PlayerId) -> String): String = when (notice) {
        MacroNotice.Dropped -> "Recording ended: the point it began at was taken back"
        MacroNotice.Empty -> "Nothing recorded: you did nothing in between"
        MacroNotice.TooLong -> "Nothing recorded: the round is too long (a macro holds at most $MAX_STEPS steps)"
        is MacroNotice.CantRecord -> "Can't record now: ${why(notice.cause, viewer, name = name)}"
        is MacroNotice.CantRepeat -> "Can't repeat it now: ${why(notice.cause, viewer, name = name)}"
    }

    /** How the player's own repeat [run] ended, for its band, or null while it goes on. */
    fun ended(run: MacroRunShown, viewer: PlayerId?, name: (PlayerId) -> String): String? = when {
        run.answeredBy != null -> "${if (run.answeredBy == viewer) "You" else name(run.answeredBy)} responded in round ${run.round} of ${run.rounds}"
        else -> ended(run.ended, run.round, run.rounds, viewer, name)
    }

    /** [step] as its own player reads it: what it does and, of a choice, what was chosen ("Sacrifice Thopter Token", "Choose a target for Opal
     * Lens: Bob"), a player by [name]. */
    fun words(step: MacroStep, name: (PlayerId) -> String): String {
        val said = step.text.trimEnd().removeSuffix(".")
        val answer = (step.input as? Input.Answer)?.answer
        val chosen = when (val input = step.input) {
            is Input.DeclareAttackers -> input.attacks.map { it.attacker }
            is Input.DeclareBlockers -> input.blocks.map { it.blocker }
            else -> if (answer is Answer.Objects || answer is Answer.Targets || answer is Answer.Player) objectIds(input) else return said
        }
        val players = (answer as? Answer.Targets)?.chosen.orEmpty().filterIsInstance<TargetRef.Player>().map { name(it.id) } +
            listOfNotNull((answer as? Answer.Player)?.let { name(it.player) })
        val objects = step.slots.distinctBy { it.recorded }.filter { it.recorded in chosen }.groupBy { it.name.ifEmpty { "a card without a name" } }
            .map { (named, all) -> if (all.size > 1) "$named ×${all.size}" else named }
        val all = (players + objects).joinToString()
        return when {
            all.isEmpty() -> if (answer is Answer.Objects) "$said: nothing" else said
            answer == null -> "$said with $all"
            // A cost's choice is asked for by its verb alone ("Sacrifice")
            ' ' in said -> "$said: $all"
            else -> "$said $all"
        }
    }

    /** For the logs: a macro's steps in a line each. */
    fun describe(macro: Macro): String = macro.steps.withIndex().joinToString("; ") { (i, s) ->
        numbered(macro.steps, i) + " ${s.text}" + s.slots.joinToString("") { " [${it.name} ${it.recorded}: ${label(it.qualifier, macro.steps)}${if (it.asks) " (asked)" else ""}]" } +
            (s.answer?.let { " {${answerLabel(s, it)}}" } ?: "") + (if (s.price != MacroPrice()) " (took ${s.price})" else "") + (if (s.came.size > (if (i == 0) 1 else 0)) " (come by ${s.came.joinToString()})" else "") +
            (if (s.went.isNotEmpty()) " (then ${s.went.joinToString()})" else "") + (s.ends?.let { " (ends asked: ${it.name} ${it.words})" } ?: "")
    }

    /** For the logs: the step at [index] of [steps] by its number, a pass by that of the step before it ("3", "3+pass"). */
    fun numbered(steps: List<MacroStep>, index: Int): String = "${number(steps, index)}" + if (steps.getOrNull(index)?.let(::pass) == true && !steps.all(::pass)) "+pass" else ""

    /** Why [macro] can't be saved (too many steps or objects, a text too long), or null. */
    fun problem(macro: Macro): String? = when {
        macro.steps.isEmpty() -> "A macro without steps"
        macro.steps.size > MAX_INPUTS || count(macro.steps) > MAX_STEPS -> "More than $MAX_STEPS steps, or $MAX_INPUTS with the passes"
        macro.open.size > MAX_SLOTS || macro.open.any { ask -> macro.steps.getOrNull(ask.step)?.picks?.any { it.slots == ask.slots } != true } -> "A question about a choice no step makes"
        macro.id.length > 64 -> "An id too long"
        macro.steps.sumOf { size(it) } > MAX_SLOTS -> "Steps naming more than $MAX_SLOTS objects"
        macro.steps.any { s -> s.text.length > MAX_TEXT || s.slots.any { it.name.length > MAX_TEXT || nameIn(it.qualifier).length > MAX_TEXT } ||
            s.did.any { it.length > MAX_TEXT } || s.price.cards.any { it.length > MAX_TEXT } || listOfNotNull(s.asked, s.ends).any { it.name.length > MAX_TEXT || it.words.length > MAX_TEXT } } -> "A text too long"
        macro.steps.any { s -> s.slots.any { slot -> slot.qualifier.let { (it as? Qualifier.Newest)?.rank ?: (it as? Qualifier.Oldest)?.rank ?: 1 } < 1 } } -> "A place before the first"
        else -> null
    }

    private fun nameless(q: Qualifier): Qualifier = when (q) {
        is Qualifier.Named -> q.copy(name = "")
        is Qualifier.Newest -> q.copy(name = "")
        is Qualifier.Oldest -> q.copy(name = "")
        is Qualifier.MadeThisRound -> q.copy(name = "")
        else -> q
    }

    private fun nameIn(q: Qualifier): String = when (q) {
        is Qualifier.Named -> q.name
        is Qualifier.Newest -> q.name
        is Qualifier.Oldest -> q.name
        is Qualifier.MadeThisRound -> q.name
        else -> ""
    }

    /** Why [settings]' macros can't be kept (too many, one of them broken), or null. */
    fun problem(settings: PlaySettings): String? =
        if (settings.macros.size > MAX_SAVED) "More than $MAX_SAVED macros" else settings.macros.firstNotNullOfOrNull { problem(it) }

    /** Why [mark] can't be on an event (spec point 10: at most [MAX_ROUNDS] rounds), or null. */
    fun problem(mark: MacroMark): String? = when {
        mark.run.isEmpty() || mark.run.length > 64 -> "A repeat id empty or too long"
        mark.rounds !in 1..MAX_ROUNDS -> "A repeat of ${mark.rounds} rounds (at most $MAX_ROUNDS)"
        // A stop told on an event of its own (by hand, or not foreseen on the round before it) counts the rounds made
        mark.round !in (if (mark.end is MacroEnd.Stopped) 0 else 1)..mark.rounds -> "Round ${mark.round} of ${mark.rounds}"
        mark.steps !in 1..MAX_STEPS -> "A macro of ${mark.steps} steps"
        mark.macro.orEmpty().length > 64 -> "A macro id too long"
        (mark.end as? MacroEnd.Stopped)?.reason?.length ?: 0 > MAX_TEXT -> "A reason too long"
        else -> null
    }

    /** "a 6-step macro", "an 8-step macro": [steps] with its article, as the band and the game log say it. */
    fun sized(steps: Int): String = "${if (steps == 8 || steps == 11 || steps == 18 || steps.toString().startsWith("8")) "an" else "a"} $steps-step macro"

    /** The game log's words for how a repeat ended, on its last event's [mark], as [viewer] reads them, or null while it goes on. */
    fun ended(mark: MacroMark, viewer: PlayerId?, name: (PlayerId) -> String): String? = ended(mark.end, mark.round, mark.rounds, viewer, name)

    private fun ended(end: MacroEnd?, round: Int, rounds: Int, viewer: PlayerId?, name: (PlayerId) -> String): String? = when (end) {
        null -> null
        MacroEnd.Done -> "Repeated $rounds ${if (rounds == 1) "time" else "times"}"
        is MacroEnd.Stopped -> "Stopped after $round of $rounds: ${end.cause?.let { why(it, viewer, name = name) } ?: end.reason}"
    }
}
