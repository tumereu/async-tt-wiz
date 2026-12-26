package org.asyncttwiz.protocol.game

import arcanum.engine.decision.Answer
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.setup.GameResult
import arcanum.engine.state.PlayerId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What only ATW cares about in a game (I-D54 §2), beside the engine's [arcanum.engine.state.GameState]: early answers
 * (I-D33), the shared attack staging and block draft before they are declared,
 * result suggestions, and the game's randomness (I-D56 §9: the game's [secret] and where the current [line] is in its
 * stream). Immutable; only [TableChange]s change it. Each player's play settings (response mode, Autotap) are kept on
 * the server, not here ([PlaySettings], I-D56 §13).
 *
 * Players are the engine's [PlayerId]s; ATW names each player by their account id.
 */
@Serializable
data class TableState(
    /** Early answers by [EarlyAnswer.key] (I-D33). */
    val earlyAnswers: Map<String, EarlyAnswer> = emptyMap(),
    /** The attack being staged before it is declared, shared by both players (owner, 2026-11-03). */
    val attackDraft: List<Attack>? = null,
    /** The blocks being drafted before they are declared, shared by both players. */
    val blockDraft: List<Block>? = null,
    /** A suggested result (draw, or one player's win) waiting for the other player's answer. */
    val suggestion: ResultSuggestion? = null,
    /** TRN-065 (owner, 2026-11-09): the players whose OK stands on the result the rules gave: final once it holds every
     * player. It lives on the line, so anything that takes the result back (an undo, a branch) takes the OKs with it. */
    val resultOks: Set<PlayerId> = emptySet(),
    /** The game's random secret, made by the server when the play starts and held by both devices (I-D27: data a device
     * holds isn't shown): every random answer is worked out from it ([LineRandom]). */
    val secret: String = "",
    /** The line of play the state is on and how many random answers it has used (I-D56 §9). */
    val line: Line = Line(),
)

/**
 * A line of play (I-D56 §9): it starts at the game's start (line 0) and at every branch and rewind, each taking the
 * play's next [number] from one counter (never the parent's line + 1); [drawn] says, per player, how many of their random
 * answers have been made on it so far. Its random answers come from the streams of line [stream]: the k-th random answer
 * of player X comes from H(secret, [stream], X, k) ([LineRandom]): each player's own stream (first turn during mulligans
 * §5). A line that re-randomizes (HIS-042, HIS-192: the game's "Reshuffle libraries on undo" or "on branch" on for it)
 * has a stream of its own ([stream] = [number]: new results); one that doesn't (the switch off, owner 2026-12-05) goes
 * on with the streams of the line it left, where that line was ([drawn] kept), so the same inputs give the same results
 * there, as its libraries keep their order.
 */
@Serializable
data class Line(val number: Int = 0, val drawn: Map<PlayerId, Int> = emptyMap(), val stream: Int = number) {
    /** Whether this line has random streams of its own (it re-randomized as it started). */
    val fresh: Boolean get() = stream == number

    /** How many of [player]'s random answers have been made on this line so far. */
    fun drawn(player: PlayerId): Int = drawn[player] ?: 0

    /** This line after one more random answer of [player]'s. */
    fun next(player: PlayerId): Line = copy(drawn = drawn + (player to drawn(player) + 1))

    /** How many random answers have been made on this line so far, every player's. */
    val total: Int get() = drawn.values.sum()
}

/**
 * A player's own play settings for one game (I-D56 §2, §13), kept on the server for that player and game, never an event
 * or part of the table or engine state. [mode] says where the player's own device stops for them, in live play and in
 * catch-up playback alike (STK-036, HIS-095; set from the quick actions in both); the other player's device learns it too
 * (owner 2026-11-06: [org.asyncttwiz.protocol.EngineSnapshot.modes], [org.asyncttwiz.protocol.EngineUpdate.modes]) and
 * assumes the player's pass wherever it would pass. [assume] says where the other player's passes are assumed at once
 * instead of waiting with Assume (TRN-059, LOB-113, HIS-096). [autotap] pays mana costs with the engine's suggestion
 * (I-D47). [autoplay] holds the answers the player asked to be remembered in this game (owner, 2026-12-06): sent to the
 * other player's device too ([org.asyncttwiz.protocol.EngineSnapshot.autoplays]), never shown there; an account's defaults
 * for new games never hold any. A new game of an account that chose nothing else starts with [NEW_GAMES].
 */
@Serializable
data class PlaySettings(val mode: ResponseMode = ResponseMode.AutoSkip, val assume: AssumeResolves = AssumeResolves.Normal,
    val autotap: Boolean = true, val autoplay: Autoplay = Autoplay(),
    /** Macros (owner 2026-12-06): the macros the player recorded in this game, oldest first; an account's defaults for new
     * games never hold any, and a rematch starts with none. */
    val macros: List<Macro> = emptyList()) {
    /** These settings with [assume] as [value]. */
    fun assuming(value: AssumeResolves): PlaySettings = copy(assume = value)

    companion object {
        /** LOB-113 (owner, 2026-11-09): what a new game starts with until the account chooses otherwise: "No mana". */
        val NEW_GAMES = PlaySettings(assume = AssumeResolves.WhenNoMana)
    }
}

/**
 * One change of a player's [PlaySettings], made by their device on its settings as they are then ([GameDevice.change]): two
 * quick changes (a tap, a hold key, a Remember, a clear) never overwrite each other, as copies of a shown value could.
 */
@Serializable
sealed interface SettingsChange {
    /** The settings after this change of [settings]. */
    fun of(settings: PlaySettings): PlaySettings

    /** The response mode [mode]; with [onlyFrom], only while it is that one (a hold key's release, WEB-031). */
    @Serializable @SerialName("mode")
    data class Mode(val mode: ResponseMode, val onlyFrom: ResponseMode? = null) : SettingsChange {
        override fun of(settings: PlaySettings) = if (onlyFrom != null && settings.mode != onlyFrom) settings else settings.copy(mode = mode)
    }

    /** The next response mode of Control, Normal and Quick (TRN-059's tap). */
    @Serializable @SerialName("next-mode")
    data object NextMode : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(mode = ResponseMode.order.let { it[(it.indexOf(settings.mode) + 1) % it.size] })
    }

    /** The next "Assume resolves" choice (TRN-059's tap). */
    @Serializable @SerialName("next-assume")
    data object NextAssume : SettingsChange {
        override fun of(settings: PlaySettings) = settings.assuming(settings.assume.next)
    }

    /** "Autotap mana" turned over. */
    @Serializable @SerialName("autotap")
    data object ToggleAutotap : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(autotap = !settings.autotap)
    }

    /** Autoplay (owner 2026-12-06): [entry] remembered. */
    @Serializable @SerialName("remember")
    data class Remember(val entry: Remembered) : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(autoplay = settings.autoplay.with(entry))
    }

    /** Macros (owner 2026-12-06): [macro] saved (one with its id changed in its place; the oldest goes past [Macros.MAX_SAVED]). */
    @Serializable @SerialName("save-macro")
    data class SaveMacro(val macro: Macro) : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(macros = if (settings.macros.any { it.id == macro.id })
            settings.macros.map { if (it.id == macro.id) macro else it } else (settings.macros + macro).takeLast(Macros.MAX_SAVED))
    }

    /** Macros: the macro [id] deleted. */
    @Serializable @SerialName("delete-macro")
    data class DeleteMacro(val id: String) : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(macros = settings.macros.filterNot { it.id == id })
    }

    /** Autoplay: [entry] cleared. */
    @Serializable @SerialName("forget")
    data class Forget(val entry: Remembered) : SettingsChange {
        override fun of(settings: PlaySettings) = settings.copy(autoplay = settings.autoplay.without(entry))
    }
}

/** Where a player's device assumes the other player's passes at once (HIS-096) instead of waiting with Assume on the
 * main button (TRN-070), defined from the response modes (owner 2026-11-06): Never and Normal mirror Control and Normal,
 * so they change with them. Whatever the setting, a pass the other player's own response mode would make is assumed too
 * ([GameDevice]). */
@Serializable
sealed interface AssumeResolves {
    /** Never: a wait at every point where they get priority (as Control stops), also at your end step and after your
     * attack. */
    @Serializable @SerialName("never") data object Never : AssumeResolves
    /** Wherever Normal mode would pass, and their pause at your end step and right after your attack (the default). */
    @Serializable @SerialName("normal") data object Normal : AssumeResolves
    /** As [Normal], and at their pauses while the table shows them no untapped mana source, no mana in their pool and no
     * ability they could activate. */
    @Serializable @SerialName("no-mana") data object WhenNoMana : AssumeResolves
    /** Always. */
    @Serializable @SerialName("always") data object Always : AssumeResolves

    /** Never, Normal, When they have no mana, Always: the order a tap on the quick action goes through. */
    val next: AssumeResolves get() = when (this) {
        Never -> Normal
        Normal -> WhenNoMana
        WhenNoMana -> Always
        Always -> Never
    }

    companion object {
        val all: List<AssumeResolves> get() = listOf(Never, Normal, WhenNoMana, Always)
    }
}

/** Where a player's own device (and their playback) stops for them (I-D56 §2). */
@Serializable
sealed interface ResponseMode {
    /** At every point where they get priority; after casting a spell or activating an ability they keep priority. */
    @Serializable @SerialName("full") data object FullControl : ResponseMode
    /** At their stops (their own main phases with an empty Stack) and pauses (STK-036). */
    @Serializable @SerialName("normal") data object Normal : ResponseMode
    /** Normal, but where they can't respond their device passes, and it answers questions with one answer. The default
     * for new games. */
    @Serializable @SerialName("auto-skip") data object AutoSkip : ResponseMode

    companion object {
        /** Control, Normal, Quick: the order a tap on the quick action goes through. */
        val order: List<ResponseMode> get() = listOf(FullControl, Normal, AutoSkip)
    }
}

/**
 * An answer [player] gives early to a decision of theirs that isn't open yet (I-D33), named by [key] (the decision's
 * kind and what it is about, [EarlyAnswer.keyOf]), valid in turn [turn] (null: any) and in the combat damage step
 * [damageStep] of that turn it was given in ([EarlyAnswer.damageStep]; null: given outside a combat damage step, and then
 * valid only outside one). Applied by the device running the step when its decision opens, as an engine-automatic answer
 * (I-D56 §6 c).
 */
@Serializable
data class EarlyAnswer(val player: PlayerId, val key: String, val answer: Answer, val turn: Int? = null, val damageStep: Int? = null) {
    companion object {
        /** The key of an early answer to [decision]: the decision's kind ([arcanum.engine.decision.Decision.kind], written
         * out: a shrunk Android build may name a nested class "Decision$Divide" where the JVM says "Divide", and the device
         * and the server must make the same key), its player and its source. */
        fun keyOf(decision: arcanum.engine.decision.Decision): String =
            "${decision.kind}:${decision.player.value}:${decision.source ?: "-"}"

        /**
         * Which combat damage step of its turn [state] is in, counted from 1, or null outside a combat damage step. CR 510.4:
         * with first or double strike a combat has two combat damage steps, and an additional combat phase (CR 500.8) brings
         * its own: each creature divides its damage anew in each (CR 510.1c), so an early division answers only the step it
         * was given in (review 519b7400ec: one given in the first-strike step was applied again in the regular one).
         */
        fun damageStep(state: arcanum.engine.state.GameState): Int? {
            if (state.turn.step != arcanum.api.TurnStep.CombatDamage) return null
            val turn = state.turn.number
            return arcanum.engine.Inspect.events(state).count { logged ->
                val step = logged.change as? arcanum.engine.change.Change.Step
                logged.turn == turn && step != null && arcanum.engine.change.Meaning.StepBegan in step.meanings &&
                    step.after.step == arcanum.api.TurnStep.CombatDamage
            }.takeIf { it > 0 }
        }
    }
}

/** [by] suggests ending the game with [result] (a draw, or a win of either player), with their optional reason [note]
 * (TRN-046, [org.asyncttwiz.protocol.ResultNotes]); the other player answers. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
data class ResultSuggestion(val by: PlayerId, val result: GameResult,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val note: String = "") {
    init { require(org.asyncttwiz.protocol.ResultNotes.valid(note)) { "Invalid result reason" } }
}

/** One reversible change of the [TableState]: it holds the values before and after, and applies only on a table that
 * holds its before-values (as the engine's changes, D59). */
@Serializable
sealed interface TableChange {
    fun apply(table: TableState): TableState
    fun inverse(): TableChange
    fun revert(table: TableState): TableState = inverse().apply(table)

    @Serializable @SerialName("early-answer")
    data class EarlyAnswered(val key: String, val before: EarlyAnswer?, val after: EarlyAnswer?) : TableChange {
        init { require(after == null || after.key == key) }
        override fun apply(table: TableState): TableState {
            check(table.earlyAnswers[key] == before) { "Early answer $key isn't $before" }
            return table.copy(earlyAnswers = if (after == null) table.earlyAnswers - key else table.earlyAnswers + (key to after))
        }
        override fun inverse() = copy(before = after, after = before)
    }

    @Serializable @SerialName("attack-draft")
    data class AttackDraft(val before: List<Attack>?, val after: List<Attack>?) : TableChange {
        override fun apply(table: TableState): TableState {
            check(table.attackDraft == before) { "The attack draft isn't $before" }
            return table.copy(attackDraft = after)
        }
        override fun inverse() = copy(before = after, after = before)
    }

    @Serializable @SerialName("block-draft")
    data class BlockDraft(val before: List<Block>?, val after: List<Block>?) : TableChange {
        override fun apply(table: TableState): TableState {
            check(table.blockDraft == before) { "The block draft isn't $before" }
            return table.copy(blockDraft = after)
        }
        override fun inverse() = copy(before = after, after = before)
    }

    @Serializable @SerialName("suggestion")
    data class Suggestion(val before: ResultSuggestion?, val after: ResultSuggestion?) : TableChange {
        override fun apply(table: TableState): TableState {
            check(table.suggestion == before) { "The result suggestion isn't $before" }
            return table.copy(suggestion = after)
        }
        override fun inverse() = copy(before = after, after = before)
    }

    /** TRN-065 (owner, 2026-11-09): [player] pressed OK on the result the rules gave ([ok]), or took their OK back. */
    @Serializable @SerialName("result-ok")
    data class ResultOk(val player: PlayerId, val ok: Boolean) : TableChange {
        override fun apply(table: TableState): TableState {
            check((player in table.resultOks) != ok) { "The result's OK of $player is already $ok" }
            return table.copy(resultOks = if (ok) table.resultOks + player else table.resultOks - player)
        }
        override fun inverse() = copy(ok = !ok)
    }

    /** The [TableState.line] moves (I-D56 §9): random answers were made on it, or a new line started. Made by an
     * [EventBuilder] itself, never sent by a device. */
    @Serializable @SerialName("line")
    data class LineMoved(val before: Line, val after: Line) : TableChange {
        override fun apply(table: TableState): TableState {
            check(table.line == before) { "The line isn't $before" }
            return table.copy(line = after)
        }
        override fun inverse() = copy(before = after, after = before)
    }

    /**
     * SYS-215: the server's admin took the game back from the event [from] to the event this one is made on, whose turn and step are [turn] and [step],
     * because of [reason] (kept for whoever looks into the game, shown nowhere). It changes nothing on the table: the event holding it is the game's
     * record of it, by [AUTHOR], with the start of its new line. Never made by a player's device.
     */
    @Serializable @SerialName("admin-rewind")
    data class AdminRewind(val from: String, val turn: Int, val step: arcanum.api.TurnStep, val reason: String) : TableChange {
        override fun apply(table: TableState): TableState = table
        override fun inverse() = this

        companion object {
            /** The author of the admin's events and who an admin's rewind is by: no player's account. */
            const val AUTHOR = "00000000-0000-0000-0000-000000000000"
        }
    }
}
