package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Decision
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.setup.GameResult
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.cardsSeen
import arcanum.engine.turn.LoopKey
import org.asyncttwiz.protocol.EngineRewindRequest
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.EngineUpdate
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.GameAction
import org.asyncttwiz.protocol.replaceEach

/**
 * The device core of a game played on engine state (I-D56 §4–§11, step B): what one player's device does with its
 * [GameSession], without the visual UI. Everything it sends is a [GameAction] in [take]'s outbox; everything the server
 * says comes in through [revision] (accepted events and what else changed) and [refused].
 *
 * - **Playback** (§7): events past the local head are buffered and shown one at a time ([step], paced by the UI);
 *   playback stops before an assumed input about the player where their current response mode stops (HIS-095, owner
 *   2026-11-06: the same value as live play's, [PlaySettings.mode]) ([Status.Stopped], [NextStop.stopsAt]), and at the
 *   assumption that took the place of a move of theirs lost in a race ([lateAnswerAt]): the table is live there, and
 *   their answer ([act]) confirms the assumption (its first input the
 *   same, [Acceptance.confirms]: the rest is their next action after it) or branches the game (anything else, a new
 *   line). Elsewhere showing the assumed pass confirms it. Coming back with the other player's events buffered starts
 *   with playback paused ([Status.CatchUp], [play]); the opening (mulligans) is never played back: its events show at
 *   once, up to a stop (§29.1).
 * - **Local-head reports** ([GameAction.EngineSeen]) go out throttled, at once where playback stops or reaches the head.
 * - **The device's own passes** (§6, §7): at the head, where the player gets priority and their mode doesn't stop
 *   there (or an "End turn" goes on), the device passes for them; such passes after the player's own input fold into its
 *   event, as do engine-automatic answers ([WhoActs.automaticAnswer], public forced passes). Under Auto-skip it also
 *   answers questions with only one answer. A new response mode ([settings]) applies from the next point on: the stop
 *   the player stands at, live or in playback, stays until they answer it ([keptAt], owner 2026-11-07).
 * - **Assume or wait** (§3, §4) at the other player's points: engine-automatic answers at once; their pass assumed at
 *   once where the other player's own response mode would pass it ([opponentMode], their Quick judged on their real
 *   hand; owner 2026-11-06) or, at a point the player began ([pointOwner]: the last real input since the step began was
 *   theirs; owner 2026-11-07), where their Assume setting assumes it, else a wait with Assume, whether they
 *   are online or away (HIS-096: presence never decides it); never at their
 *   own main phase; blockers a wait with Assume blockers ([assume]); anything else a real wait, the opening keep
 *   included (TRN-027: never assumed). An assumption whose outcome would show the player a hidden card, or a random
 *   result (whether it would show one can't be told before the result), is not sent (the information rule, §5): a
 *   wait with no button.
 * - **Branches and rewinds** (§8, §10): when the server's main line changes behind the shown state, the device goes
 *   back to the point and says so ([Note.Branched], [Note.TakenBack]); events on the discarded line are gone.
 * - **Undo** ([undo]): free undo is sent at once, else the caller opens the request dialog ([requestUndo]); the other
 *   player answers ([answerRequest], [requestPreview]); while a request is open the game is frozen for both (no inputs
 *   but a concession; playback goes on). An Undo tapped while the player's own action is still on its way waits for it,
 *   then takes it back ([undoTap]).
 * - **Table-only events** ([table]) are made at the head while they apply there, re-made after a stale refusal, else
 *   dropped; staging behind the head stays on the device. Early answers only at the head. A waiting suggestion locks
 *   every other game action once the shown state includes it (TRN-049). The other player's table-only events never
 *   make the player's own events or open draft stale ([GameSession.received]).
 * - **Refusals and drafts:** a refused action of the player's own is told ([Note.Refused]; the device's own passes and
 *   assumptions refused in the expected races are not); a draft dropped because the main line changed under it is told
 *   once ([Note.Refused] with [DRAFT_DROPPED]) and [send] then answers "noDraft".
 *
 * Times are the caller's ([advance], [take] take `now` in milliseconds), so simulations are deterministic.
 */
class GameDevice(
    val session: GameSession,
    settings: PlaySettings,
    localHeads: Map<PlayerId, String>,
    lines: Int,
    request: EngineRewindRequest?,
    private val ids: () -> String,
) {
    val me: PlayerId get() = session.me
    /** What the player sees ([GameSession.model]). */
    val model: GameModel get() = session.model
    /** The other player (two players, I-D56). */
    val opponent: PlayerId = session.model.engine.players.first { it.id != session.me }.id

    /** The player's own settings for this game (I-D56 §13). */
    var settings: PlaySettings = settings
        private set

    /** The other player's current response mode (owner 2026-11-06), as the server last said ([modes]) or their latest
     * event recorded it: the device assumes their pass wherever it would pass. Until known (the server always says it),
     * Normal: nothing assumed beyond what Normal mode passes, and nothing judged on their hand. */
    var opponentMode: ResponseMode = ResponseMode.Normal
        private set

    /** Each player's current response mode by account, as the server says it ([EngineSnapshot.modes], [EngineUpdate.modes]):
     * the other player's is [opponentMode]. */
    fun modes(modes: Map<String, ResponseMode>) {
        modes[opponent.value]?.takeIf { it != opponentMode }?.let { remember("their response mode now ${it::class.simpleName}"); opponentMode = it }
    }

    /** The other player's current "Assume resolves" setting (owner 2026-11-10), as the server last said ([assumes]): at a
     * point they began, where their device assumes this player's pass, the game doesn't wait for this player ([move]).
     * Null until known: no such point is judged by it. */
    var opponentAssume: AssumeResolves? = null
        private set

    /** Each player's current "Assume resolves" setting by account, as the server says it ([EngineSnapshot.assumes],
     * [EngineUpdate.assumes]): the other player's is [opponentAssume]. */
    fun assumes(assumes: Map<String, AssumeResolves>) {
        assumes[opponent.value]?.takeIf { it != opponentAssume }?.let { remember("their Assume resolves now ${it::class.simpleName}"); opponentAssume = it }
    }

    /** The other player's autoplay (owner 2026-12-06), as the server last said ([autoplays]): this device gives their
     * remembered answers for them ([Autoplays.answer]) while they aren't in Control ([opponentMode]), never showing them. */
    var opponentAutoplay: Autoplay = Autoplay()
        private set

    /** Each player's autoplay by account, as the server says it ([EngineSnapshot.autoplays], [EngineUpdate.autoplays]): the
     * other player's is [opponentAutoplay]. */
    fun autoplays(autoplays: Map<String, Autoplay>) {
        autoplays[opponent.value]?.takeIf { it != opponentAutoplay }?.let {
            for (line in Autoplays.changes(opponentAutoplay, it)) remember("their autoplay: $line")
            opponentAutoplay = it
            reveals.clear()
        }
        // The player's own, as remembered or cleared on another device of theirs (the server's is the one that counts). While
        // a change of this device's own is on its way, an update made before the server took it still holds the list before
        // it: that one is passed over (it would undo the change here until the server's answer came, merge gate 2026-12-06),
        // and the update holding the list this device sent answers it
        val own = autoplays[me.value] ?: return
        val answered = autoplaySent.lastIndexOf(own)
        if (answered >= 0) { repeat(answered + 1) { autoplaySent.removeAt(0) }; if (own == settings.autoplay) return }
        else if (autoplaySent.isNotEmpty()) { if (own != settings.autoplay) remember("own autoplay from the server passed over: ${autoplaySent.size} change(s) of this device's on their way"); return }
        if (own == settings.autoplay) return
        for (line in Autoplays.changes(settings.autoplay, own)) remember("own autoplay from the server: $line").also { autoplayAnswers?.invoke("own autoplay from the server: $line") }
        settings = settings.copy(autoplay = own)
        reveals.clear()
    }

    /** The player's own autoplay lists this device sent and the server hasn't yet answered with, oldest first ([autoplays]). */
    private val autoplaySent = mutableListOf<Autoplay>()

    /** The game's assume reveal settings (LOB-135), as the caller last said ([assumeReveals]): the cards the information
     * rule lets through, in this player's assumptions and own actions alike. Until told, nothing ([AssumeReveals.NONE]). */
    var assumeReveals: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE
        private set

    /** The game's assume reveal settings changed (its summary, set by the host): they apply to the points not yet made. */
    fun assumeReveals(value: org.asyncttwiz.protocol.AssumeReveals) {
        if (value == assumeReveals) return
        remember("game settings now: library ${value.library}, hands ${value.hands}, undo past passes needs a request ${value.undoPastPasses}, " +
            "reshuffle on undo ${value.reshuffleOnUndo}, on branch ${value.reshuffleOnBranch}")
        assumeReveals = value
        reveals.clear()
    }

    /** Each player's local head as the server last said. */
    val localHeads: Map<PlayerId, String> get() = heads.toMap()
    private val heads = localHeads.toMutableMap()

    /** The play's line counter: a branch starts line [lines] + 1. */
    var lines: Int = lines
        private set

    /** HIS-042 (owner 2026-11-26): the line counter's line is a branch's (HIS-194: the server took a re-made line back), not an
     * undo's: when it is due at the head, the game's "Reshuffle libraries on branch" decides its reshuffle, else "on undo". */
    var lineBranch: Boolean = false
        private set

    /** The open undo request, if any: the game is frozen while it is (§10). */
    var request: EngineRewindRequest? = request
        private set

    /** Set when the device can't follow the server exactly: the caller loads the game again ([load]). */
    var needsReload: Boolean = false
        private set

    /** HIS-106: the main line's events after the branch point when [load] opened the game where the player left it on a
     * line another player's branch discarded; the caller receives them ([revision]) once the player tapped the centre text there. */
    var branchOnLoad: List<GameEvent> = emptyList()

    /** HIS-108: when [load] opened the game where the player left it before the other player's undo took it back, the
     * undo as its revision brings it (with [branchOnLoad] as the events re-added after its point): the caller receives
     * it ([revision]) once the player tapped the centre text there. */
    var undoOnLoad: EngineUpdate? = null

    /** HIS-111, HIS-099 (owner 2026-11-07): the main line before the session's, loaded from the server on demand
     * ([addPage]), and the states beyond what going back from the shown state reaches; null on a device made without a
     * codec (tests), which then reaches only its session's line. */
    var older: OlderHistory? = null
    /** The game's root (before its first event): nothing is older ([EngineSnapshot.rootId]). */
    var rootId: String? = null

    /** HIS-108: the other player's undo of events the player had been shown went back to their local head: the device
     * reports that head once even though the server has it, which tells the server the undo was shown. */
    private var undoShown = false

    /** Whether playback waits, paused, for the player's Play before it starts ([play] ends it; §29.1). Past the opening
     * only: the opening shows at once ([opening]); any submission of the player's ends it. */
    var catchUp: Boolean = session.buffered.any { it.author != session.me.value && !okOnly(it) }
        private set

    /**
     * HIS-106, HIS-108 (owner 2026-11-07): the caller holds back what the server sent (a branch or the other player's
     * undo that takes back what the player had seen, found on their return or on opening the game) until the player
     * taps the centre text: meanwhile the table stays exactly as they left it, so the device stays where it was too: it
     * stands at the catch-up's pause ([Status.CatchUp]), makes nothing of its own, takes no action of the player's but a
     * concession and reports no local head (the line it holds is no longer the server's).
     */
    var holding: Boolean = false

    /**
     * The measuring clock (nanoseconds; SYS-030): when set, the time the information rule's
     * work takes (§5: the state kept from before an event and the checks of what it would show this player) adds up in
     * [informationNanos]. Null (the default, and on the server): nothing is measured.
     */
    var clock: (() -> Long)? = null

    /** TRN-057, STK-053 (reports P2XUER, 3WWPA8): told when the device itself makes a pass of its player's at their own main
     * phase, which only a press of theirs may do: a press lost in a race being made again (SYS-011), or anything else (a
     * fault). An End turn going on isn't told: its press is logged, and passing there is what it does. The host logs it. */
    var ownMainPass: ((why: String) -> Unit)? = null

    /** TRN-057, TRN-168 (problem report UJP7DE): told when an End turn begins, ends before its turn does (the other player's action:
     * a spell, an ability, a land or an attack; or taken back by an undo or a branch) and when a change of the line leaves it going on, so the app log says
     * why the device passed (or stopped passing) the player's priority. The host logs it. */
    var endTurnSaid: ((line: String) -> Unit)? = null

    /** SYS-063 (problem report DH9MW5): told whether Quick answers a decision by itself (its player's, or the other player's
     * on Quick) and why, once per judgement. The host logs it. */
    var quickAnswers: ((line: String) -> Unit)? = null

    /** Autoplay (owner 2026-12-06): told when this device gives a remembered answer (the player's own, or the other player's
     * for them) or leaves one unused in Control, once per judgement. The host logs it. */
    var autoplayAnswers: ((line: String) -> Unit)? = null

    /** The information rule's time so far, in nanoseconds, while [clock] is set (the caller takes differences). */
    var informationNanos: Long = 0L
        private set

    /** [work], the information rule's, timed into [informationNanos] while [clock] is set (once when nested). */
    private inline fun <T> informationRule(work: () -> T): T {
        val clock = clock?.takeIf { !informing } ?: return work()
        val start = clock()
        informing = true
        try { return work() } finally { informing = false; informationNanos += clock() - start }
    }
    private var informing = false

    private var now = 0L
    private var endTurn: Int? = null
    /**
     * TRN-017, STK-029, TRN-070 (owner 2026-11-07): the Resolve chain a hold of Resolve or of a Stack wait's Assume began
     * ([startChain]): at the head the device presses Resolve at each of the player's priority points and Assume at each
     * of the other player's (where the information rule allows it: a greyed Assume ends it), whatever the player's
     * response mode, until the Stack is empty, a decision of the player's, a reveal stop (HIS-110), the player's own
     * action, or the other player's real input arriving ([opponentInputs]): that input is never passed over.
     */
    private var chain = false

    /** Counts the other player's real inputs this device received (their own events with an engine input, never an
     * assumption, nor their same event that took the place of this device's own, SYS-077): a Resolve chain begins only
     * when none arrived since its hold was pressed ([startChain]). */
    var opponentInputs: Int = 0
        private set

    /** Whether a Resolve chain goes on ([chain]). */
    val chaining: Boolean get() = chain
    /** Where the End turn going on ([endTurn]) was tapped, and the first event it made (null until it makes one): a
     * branch or a rewind that takes it back ends it ([endTurnTakenBack]). */
    private var endTurnAt: String? = null
    private var endTurnFirst: String? = null
    /** TRN-168: the turn of the End turn the other player's action ended, and that action's event: at the head the End turn
     * is over at once, but playback behind it still passes the player's priority at the points before it ([endTurnPasses]). */
    private var endTurnShown: Pair<Int, String>? = null
    /** What the information rule holds back of an input at a point ("tip:input"; null: nothing), worked out once. */
    private val reveals = mutableMapOf<String, Held?>()
    private val retry = mutableListOf<Retry>()
    /** The player's own opening declarations (Keep, Mulligan, a bottom choice) the server took the other player's
     * declaration before (both declare at the same time, TRN-027): made again on it ([redeclare]). */
    private val redeclaring = mutableListOf<arcanum.engine.decision.Answer>()
    /** The event those declarations were made on: they wait for the other player's event after it (a refusal can come
     * before it). */
    private var redeclareAfter: String? = null
    /** The events of those declarations: their "stale" refusal, still to come, isn't told. */
    private val redeclared = mutableSetOf<String>()
    /** The player's own inputs (and table changes) of each of their recent events, as their action made them, before
     * what followed by itself: made again when the server took the other player's event first ([lostMoves]). */
    private val made = LinkedHashMap<String, Pair<List<Input>, List<TableChange>>>()
    /** The first input the device folded by itself into each of the player's recent actions, right after what they made
     * ([finish], [pressedInAction]). */
    private val foldedPress = LinkedHashMap<String, Input>()
    /** The player's own moves the server took the other player's event before, in order, to be made again on it when
     * the same decision still waits for them there ([remake]). */
    private val remaking = mutableListOf<Lost>()
    /** The events of those moves: their "stale" refusal isn't told ([remake] tells it when it can't make one again). */
    private val lost = mutableSetOf<String>()
    private val confirming = mutableSetOf<String>()
    /** Owner 2026-11-07 (SYS-077): the device's own recent events whose place the other player's same event took
     * ([GameSession.Received.Adopted]), to that event's id. */
    private val adopted = LinkedHashMap<String, String>()

    /** The event that took the place of the device's own event [id] (the same event, made by the other player's device:
     * the board on it is the board on [id], SYS-009), or null. */
    fun adoptedAs(id: String): String? = adopted[id]
    /** The submissions made by the player's own actions (a refusal of one is told, even "stale"). */
    private val byPlayer = mutableSetOf<String>()
    /** Who made this device's own recent events (I-D56 §10, report C9PVLM): true for the player's own action (an End
     * turn's first pass included), false for the device's automatic steps; Undo goes back past the automatic ones. */
    private val origins = LinkedHashMap<String, Boolean>()
    /** This device's recent assumptions made by a press of Assume ([assume]), not by itself ([pressedByItself]). */
    private val assumeTaps = LinkedHashSet<String>()
    /** An End turn waits for its first event: the player's action. */
    private var endTurnMade = false
    /** The head a free undo of this player's landed on: the device makes none of their own inputs there by itself
     * (their mode's passes would carry the game straight past the point again); they act there themselves ([held]). */
    private var holdAt: String? = null
    /** STK-036, HIS-095 (owner 2026-11-07, report WDKHSB): the point (the shown tip) where the player stood at a stop of
     * theirs when they changed their response mode ([settings]): the new mode applies only from the next point on, so
     * there the device makes none of their passes or one-answer answers by itself, and playback stays stopped before the
     * other player's assumption about them made there, whatever the new mode says. Their answer moves the tip on. */
    private var keptAt: String? = null
    /** HIS-107 (owner problem report 2026-11-05): an Undo tapped while something of the player's was still on its way
     * ([undoTap]): the event of the action it takes back. Meanwhile the device makes nothing of its own. */
    private var queuedUndo: String? = null
    /** The targets of the player's own undos shown on this device before the server's rewind came ([undoLocally]), in
     * the order they were sent. */
    private val localUndos = mutableListOf<String>()
    /** The target of an undo of the player's on its way to the server whose effect this device couldn't show at once ([undoLocally]): another tap for the same asks for
     * nothing more, so it takes back nothing a second time (HIS-297: the other player's line may stand again after it by then). */
    private var undoing: String? = null
    private val outbox = mutableListOf<GameAction>()
    private val notes = mutableListOf<Note>()
    private var reported: String? = null
    private var reportedAt = Long.MIN_VALUE / 2
    /** The report the server refused last ([refused]): [reported] stays it until a revision says it must go again ([reportAgain]). */
    private var reportRefused: String? = null
    private val record = ArrayDeque<String>()

    private class Retry(val table: List<TableChange>, val parent: String)

    // ---- What the player sees

    /** Where the game is for this player. */
    sealed interface Status {
        /** The device can't follow the server: load the game again. */
        data object Reload : Status
        /** Coming back with the other player's events unseen: the catch-up screen, then [play]. */
        data object CatchUp : Status
        /** Playback: [next] is shown next ([step]). */
        data class Playing(val next: GameEvent) : Status
        /** Playback stopped at [event], the other player's assumption of [assumed] for this player: the table is live
         * before it, and the player's answer confirms or branches. [paused]: it stops there only because the player paused
         * playback ([pausing], §27), not by their response mode. */
        data class Stopped(val event: GameEvent, val assumed: Input, val paused: Boolean = false) : Status
        /** A draft is open (a flow of the player's own). */
        data object Drafting : Status
        /** The game waits for this player at the head. */
        data object YourMove : Status
        /** Waiting for the other player: [reason] for the waiting bar, [offer] its Assume button (null: none). */
        data class Waiting(val reason: Wait, val offer: Offer? = null) : Status
        /** The game's [result] (from the shown state): [confirmable] while this player may press OK on it (TRN-065: from
         * the moment it shows, however far the other player has seen); [final] once both OKs stand, or after a concession or
         * an accepted suggestion. [ending]: how it ended; [endedBy]: the player whose own action made it final (the conceder,
         * the player who accepted), who has seen it already (they go on without a second OK); [ownOk]: this player's OK
         * stands, and may be taken back ([takeBackResult]) until it is final. */
        data class Over(val result: GameResult, val confirmable: Boolean, val final: Boolean,
            val ending: org.asyncttwiz.protocol.MatchEnding = org.asyncttwiz.protocol.MatchEnding.ByRules,
            val endedBy: PlayerId? = null, val ownOk: Boolean = false) : Status
        /** Nothing to do (before the game starts). */
        data object Idle : Status
    }

    /** What the information rule holds back (TRN-067, TRN-160, owner 2026-12-05): its texts say which. */
    @kotlinx.serialization.Serializable sealed interface Held {
        /** A card the player couldn't see. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("cards") data object Cards : Held
        /** A random result a branch wouldn't work out again (the game's "Reshuffle libraries on branch" off). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("random") data object Random : Held
        /** Both at once. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("both") data object Both : Held

        companion object {
            /** What is held back with [cards] and [random], or null for nothing. */
            fun of(cards: Boolean, random: Boolean): Held? = when {
                cards && random -> Both
                cards -> Cards
                random -> Random
                else -> null
            }
        }
    }

    /** Why the device waits for the other player (the waiting bar, §14). */
    @kotlinx.serialization.Serializable sealed interface Wait {
        /** They may respond to [to], on top of the Stack (yours, or their own while they hold priority over it). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("respond") data class Respond(val to: ObjectId) : Wait
        /** They may act at their priority in [step] with nothing of yours on top of the Stack (a pause, such as after their
         * blocks, or any point where your Assume setting and their mode don't assume their pass, HIS-096). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("may-act") data class MayAct(val step: TurnStep) : Wait
        /** They are declaring blockers. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("blockers") data object Blockers : Wait
        /** They are choosing how this player's creatures block (CMB-108). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("your-blocks") data object YourBlocks : Wait
        /** They control this player's turn (TRN-174, CR 724.1), or only its combat phase ([combat], CR 724.2): they make every decision in it. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("controlled") data class Controlled(val combat: Boolean) : Wait
        /** They are deciding on a mulligan. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("keep") data object Keep : Wait
        /** They are choosing ([source]: the card it comes from, null when this player can't see it). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("choosing") data class Choosing(val source: ObjectId?) : Wait
        /** Their own main phase, or their declaration of attackers: their turn to act. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("their-turn") data object TheirTurn : Wait
        /** Going on would show you what the information rule holds back (§5, TRN-067, TRN-160): [held] says what, hidden
         * cards or a random result a branch wouldn't work out again (the game's "Reshuffle libraries on branch" off). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("held-back") data class HeldBack(val held: Held = Held.Cards) : Wait
        /** Your own events wait for the server. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("sending") data object Sending : Wait
        /** An undo request is open. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("request") data object Request : Wait
        /** A result suggestion waits for an answer (TRN-049). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("suggestion") data object Suggestion : Wait
    }

    /** The waiting bar's Assume buttons (§4). */
    @kotlinx.serialization.Serializable sealed interface Offer {
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("resolves") data object AssumeResolves : Offer
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("blockers") data object AssumeBlockers : Offer
        /** HIS-096, TRN-070: the other player's opening keep (with its stand-in bottom choice when one is owed), only by a press. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("keep") data object AssumeKeep : Offer
    }

    /** Something to tell the player once. */
    sealed interface Note {
        /** [by] answered differently than assumed ([discarded]'s first event): what you had been shown after it was
         * taken back ([takenBack]), and of it your own actions ([actions], HIS-097: as Undo counts them, an End turn's
         * first pass included; never your device's own passes and assumptions). */
        data class Branched(val by: PlayerId, val discarded: GameEvent, val takenBack: List<GameEvent>,
            val actions: List<GameEvent> = emptyList()) : Note
        /** [by] took the main line back past what you were shown ([takenBack]). */
        data class TakenBack(val by: PlayerId, val takenBack: List<GameEvent>) : Note
        /** Taking back to [target] needs the other player's approval (an undo request). */
        data class RequestNeeded(val target: String) : Note
        /** The server refused something for [reason]; [on] is the object the refused action was made on (the card cast or
         * played, the source activated, [madeOn]), null for one made on the main button (a pass, a declaration, an
         * answer). */
        data class Refused(val reason: String, val on: ObjectId? = null) : Note
    }

    /** What an action of the player's did. */
    sealed interface Acted {
        /** Sent: [event] is the device's own (pending, shown at once unless made at the head while behind). */
        data class Sent(val event: GameEvent) : Acted
        /** The answer confirmed the other player's assumption: playback goes on past it. */
        data object Confirmed : Acted
        /** Staging behind the head: kept on the device, sent only as the declaration itself (§6). */
        data object Kept : Acted
        /** Made and shown on the host's device while its event is still being finished there (SYS-025: a host that
         * shows the action at [act]'s performed point answers this; a later refusal is told as a note). */
        data object Made : Acted
        /** Not done, for [reason] ([REVEALS_HIDDEN]: wait for the other player to catch up). */
        data class Refused(val reason: String) : Acted
    }

    /**
     * The response mode this device acts in: the player's own ([PlaySettings.mode]), but Control while they record a macro (owner,
     * 2026-12-24): every point where they could act waits for them and every choice is theirs to make, so whatever the round holds is a
     * step they made (STK-277). What they set stays as it is and counts again once the recording ends. So does another device of theirs with the game open
     * ([askedElsewhere]): it leaves every point to them too.
     */
    val mode: ResponseMode get() = if (recording != null || askedElsewhere) ResponseMode.FullControl else settings.mode

    /** Whether the player is asked every choice (STK-277) for a macro recorded or repeated on another device of theirs, or here before the app was closed: until
     * their next action here, or on that device once it is done. */
    val askedElsewhere: Boolean get() = !askedHere && me in model.engine.askedEveryChoice
    /** Whether it is this device that has the player asked every choice, by a macro recorded or repeated on it ([open]); kept for as long as they are. */
    private var askedHere = false

    /** The other player's response mode on [s]: Control too while they are asked every choice, as they record or repeat a macro (STK-277). */
    private fun theirMode(s: GameState): ResponseMode = Stops.mode(s, opponent, opponentMode)

    /** Where the game is for this player now. */
    val status: Status get() {
        if (needsReload) return Status.Reload
        if (holding) return Status.CatchUp
        if (session.drafting) return Status.Drafting
        controlledNow()?.let { return Status.Waiting(Wait.Controlled(it.combatOnly)) }
        if (session.behind) {
            val next = session.buffered.first()
            val decision = stopAt(next, mode)
            // HIS-094, HIS-095 (owner playtest 2026-11-06): playback standing at a decision of the player's own has nothing
            // to watch before it: leaving the app, coming back or loading the game again never pauses it for the centre
            // text there ("has made moves"), whatever of the other player's follows; the stop shows, live
            // HIS-110, HIS-112: an open reveal panel or a play shown holds playback where it is (the centre text waits
            // until it is dismissed or done)
            if (catchUp && !opening && decision == null && !viewHolds()) return Status.CatchUp
            val stop = if (pausing) stopAt(next) else decision
            return stop?.let { Status.Stopped(next, it, paused = decision == null) } ?: Status.Playing(next)
        }
        val s = model.engine
        Engine.result(s)?.let { return Status.Over(it, confirmable(), final(), ending(s, it), endedBy(), me in model.table.resultOks) }
        if (requestHolds) return Status.Waiting(Wait.Request)
        if (locked) return Status.Waiting(Wait.Suggestion)
        // Worked out once per point (the searches below don't run again while nothing they read changed)
        val key = pointKey()
        headStatus?.let { (at, status) -> if (key.same(at)) return status }
        pointsWorkedOut++
        val who = Attention.of(s)
        val status = when {
            who == null -> Status.Idle
            who == me || declares(s) -> Status.YourMove
            else -> when (val point = point(s)) {
                is Point.Wait -> Status.Waiting(point.reason, point.offer)
                else -> Status.Waiting(Wait.Sending)
            }
        }
        headStatus = key to status
        return status
    }

    /**
     * TRN-174 (owner, 2026-12-31, CR 724): the control of this player's turn (or combat) that the game is in, while they wait for its end: the shown
     * point is in it and so is the main line's head. Playback holds there, so they are shown the whole of it once it is over ([step]); before that
     * only where they are asked something themselves: the game's result, an undo request or a result suggestion of the other player's.
     */
    fun controlledNow(): arcanum.engine.state.PlayerControl? {
        val now = model.engine.control?.takeIf { it.player == me } ?: return null
        if (!session.behind) return now.takeIf { Engine.result(model.engine) == null && model.table.suggestion == null }.also { saidControl(it, "at the head") }
        if (request?.by.let { it != null && it != me.value }) return null.also { saidControl(null, "an undo request of the other player's is open") }
        if (session.drafting) return now
        val key = session.localHead to session.head
        controlMemo?.takeIf { it.first == key }?.let { return it.second }
        val head = session.headModel()
        val why = when {
            Engine.result(head.engine) != null -> "the game is over at the head"
            head.table.suggestion != null -> "a result suggestion is open at the head"
            head.engine.turn.number != model.engine.turn.number || head.engine.control != now -> "the control is over at the head"
            else -> null
        }
        val held = now.takeIf { why == null }
        saidControl(held, why ?: "${session.buffered.size} event(s) of it received")
        controlMemo = key to held
        return held
    }

    /** [controlledNow] worked out last while behind: the local head and head, and the answer. */
    private var controlMemo: Pair<Pair<String, String>, arcanum.engine.state.PlayerControl?>? = null
    /** Whether this player was last said to wait for the end of a control of theirs. */
    private var controlSaid: Boolean? = null

    private fun saidControl(held: arcanum.engine.state.PlayerControl?, why: String) {
        if (controlSaid == (held != null)) return
        controlSaid = held != null
        remember(if (held != null) "${held.controller.value.take(8)} controls this player's ${if (held.combatOnly) "combat" else "turn"} ${model.engine.turn.number}: " +
            "playback holds at ${session.localHead.take(8)} until it is over ($why)" else "the controlled turn plays back from ${session.localHead.take(8)}: $why")
    }

    /**
     * TRN-172, TRN-173 (CR 724.5): whose side this player's table shows: the player whose turn they control, and while they choose another player's
     * blocks (CMB-108) that player; their own side whenever the game really stops for a decision of their own (a pass their device makes by itself
     * doesn't). While a flow of theirs is open the side stays.
     */
    val seat: PlayerId get() {
        if (session.drafting) return seatShown
        val status = status
        val side = seatAt(model.engine, status, status == Status.YourMove && ownStepComes())
        if (side != seatShown) {
            val s = model.engine
            remember("table turns to ${side.value.take(8)}'s side (was ${seatShown.value.take(8)}'s) at ${session.tip.take(8)}, turn ${s.turn.number} ${s.turn.step}: " +
                "${s.control ?: "nobody controlled"}, asks ${askedOn(s)?.value?.take(8)}, status ${status::class.simpleName}")
            seatShown = side
        }
        return side
    }

    /** [seat] at another point with the state [s] and [status] there (where the view comes to rest); [stepComes]: the device makes this player's next step itself. */
    fun seatAt(s: GameState, status: Status, stepComes: Boolean = false): PlayerId {
        if (Engine.result(s) != null) return me
        val controlled = s.control?.takeIf { it.controller == me }?.player
        val asked = if (status == Status.YourMove || status is Status.Stopped) askedOn(s) else null
        return when {
            controlled == null -> asked?.takeIf { it != me && Attention.blocksChosenFor(s, it) == me } ?: me
            asked == me && !stepComes -> me
            else -> controlled
        }
    }

    /** The player [s] asks something: of the open decision, with priority, or whose creatures attack or block next. */
    private fun askedOn(s: GameState): PlayerId? =
        s.pending?.decision?.player ?: s.priority.holder ?: s.players.firstOrNull { p -> Attention.declares(s, p.id) }?.id

    private var seatShown: PlayerId = session.me

    /** Whether this player makes [player]'s decisions on [s]: their own, or those of a player they control. */
    private fun decides(s: GameState, player: PlayerId): Boolean = Host.decider(s, player) == me

    /**
     * What the device's decisions at the head read besides the engine state at the tip (the
     * tip names it: the state at an event is the same however it was reached, and nothing is decided while a draft is
     * open; its open decision is compared too, by identity, as a cheap guard against a state changed in place): the table
     * state (the other player's table-only events slip in under the device's own pending events without moving the tip),
     * the player's settings and the response mode the device acts in, the other player's response mode, the game's assume reveal
     * settings, an End turn going on and the head a free undo held at. While none of it changes, the status at the head ([status]) and the device's own step
     * there ([automaticStep]) stay the same, so each is worked out once per point: a tick at an unchanged point does no
     * engine search.
     */
    private class PointKey(val tip: String, val pending: Any?, val table: TableState, val settings: PlaySettings, val mode: ResponseMode,
        val endTurn: Int?, val holdAt: String?, val opponentMode: ResponseMode, val reveals: org.asyncttwiz.protocol.AssumeReveals,
        val chain: Boolean) {
        fun same(other: PointKey?): Boolean = other != null && tip == other.tip && pending === other.pending && table === other.table &&
            settings == other.settings && mode == other.mode && endTurn == other.endTurn && holdAt == other.holdAt && opponentMode == other.opponentMode &&
            reveals == other.reveals && chain == other.chain
    }

    private fun pointKey() = PointKey(session.tip, model.engine.pending, model.table, settings, mode, endTurn, holdAt, opponentMode, assumeReveals, chain)

    /** The status at the head worked out last, with its point ([PointKey]). */
    private var headStatus: Pair<PointKey, Status>? = null
    /** The point where the device's own step was last found to make nothing ([automaticStep]). */
    private var idleAt: PointKey? = null

    /** Tests and measurements: how many times the status at the head or the device's own step
     * there was worked out anew (each may search the engine's options); a tick at an unchanged point adds none. */
    var pointsWorkedOut: Int = 0
        private set

    /** Whether this player may declare their opening mulligan or bottom choice now, while the other player's is the
     * open one (simultaneous mulligans in any order, I-D54 §8). */
    private fun declares(s: GameState): Boolean = NextStop.declares(s, me)

    /**
     * Whose move the game is for this player (TRN-058, I-D57): the player the game really waits for, as the server keeps
     * it for the game list and notifications ([NextStop.waitsFor], `engine_seat.waited`), worked out on the main line's
     * head as this device knows it (its own pending events included): the other player than the asker of an open undo
     * request or result suggestion; else, at a result, this player until their OK stands on it, then the other player
     * while theirs doesn't (TRN-065); else this player when the head is their decision or opening declaration, the other
     * player when it is theirs. So a decision stop of this player's behind the head, while the other player plays on
     * assumptions about them, is the other player's move. Null when the game waits for nobody (both OKs stand on a result,
     * or before the start). A draft of the player's own at the head is their move.
     */
    val move: PlayerId? get() = moveAndWhy().first

    /** [move] with the rule that decided it, in words (owner 2026-11-10: every change of the move colour is logged with
     * its reason). */
    fun moveAndWhy(): Pair<PlayerId?, String> {
        val atHead = moveAtHead()
        if (atHead == null) {
            val (raw, waits) = headWaits()
            // No settled head seen yet (the game just opened mid-chain): the head's own
            val kept = settledMove ?: return raw to "$waits (nothing settled yet)"
            return kept.move to "$waits, not settled (made by itself next): kept ${kept.move?.value?.take(8)}"
        }
        settledMove = Kept(atHead.first)
        return atHead
    }

    /** The move last worked out on a settled head ([moveAtHead]), kept while the head isn't settled. */
    private class Kept(val move: PlayerId?)
    private var settledMove: Kept? = null

    /**
     * [move] on the head with why, or null when the head isn't settled: the game doesn't really wait there, the next step
     * is made by itself (owner playtest 2026-11-10: the move colour flipped back and forth). The other player's device
     * sends what it makes one event at a time, so while those events reach this device (playback behind them, or a board
     * published before this device's own steps followed its action) the head passes through points where the player who
     * holds priority is passed for by their own mode, or assumed about; the move there is neither's.
     */
    private fun moveAtHead(): Pair<PlayerId?, String>? {
        request?.let { return (if (it.by == me.value) opponent else me) to "undo request by ${it.by.take(8)}" }
        // The player's own flow at the head (a cast, a declaration being made)
        if (session.drafting && !session.behind) return me to "own draft at the head"
        val facts = headFacts() ?: return me to "no head facts"
        facts.suggestedBy?.let { return (if (it == me) opponent else me) to "result suggestion by ${it.value.take(8)}" }
        if (facts.result) return (if (me !in facts.resultOks) me else opponent.takeIf { it !in facts.resultOks }) to "result, OKs ${facts.resultOks.map { it.value.take(8) }}"
        if (session.drafting) return headWaits(facts)
        return if (settledAtHead()) headWaits(facts) else null
    }

    private fun headWaits(facts: HeadFacts? = headFacts()): Pair<PlayerId?, String> {
        facts ?: return me to "no head facts"
        val waits = "head ${facts.head.take(8)} waits for ${facts.waiting.map { it.value.take(8) }}"
        return (if (me in facts.waiting) me else opponent.takeIf { it in facts.waiting }) to waits
    }

    /** [settledAtHead] worked out last: at the shown point ([PointKey]) or, while playback is behind, at the head. */
    private var settledShown: Pair<PointKey, Boolean>? = null
    private data class HeadKey(val head: String, val settings: PlaySettings, val mode: ResponseMode, val opponentMode: ResponseMode, val endTurn: Int?,
        val chain: Boolean, val holdAt: String?, val opponentAssume: AssumeResolves?)
    private var settledHead: Pair<HeadKey, Boolean>? = null

    /**
     * Owner playtest 2026-11-10: whether the game really waits at the main line's head as this device knows it (its own
     * pending events included): nothing there is made by itself next, neither the player's own pass or answer by their
     * response mode (or an End turn, a Resolve chain) nor an automatic answer or an assumption of the other player's
     * (their mode passes, this player's Assume setting, a forced pass), nor, while playback is behind, the other player's
     * device's assumption of this player's pass by its own Assume setting ([assumedByThem]). Whether this device could make
     * that step now (playback behind, a play shown) doesn't matter. Worked out once per point.
     */
    private fun settledAtHead(): Boolean {
        if (!session.behind) {
            val key = pointKey()
            if (key.same(idleAt)) return true
            settledShown?.takeIf { key.same(it.first) }?.let { return it.second }
            return !makesItself(model, session.tip).also { settledShown = key to !it }
        }
        val key = HeadKey(session.head, settings, mode, opponentMode, endTurn, chain, holdAt, opponentAssume)
        settledHead?.takeIf { it.first == key }?.let { return it.second }
        val settled = runCatching { !makesItself(session.headModel(), session.head) }.getOrDefault(true)
        settledHead = key to settled
        return settled
    }

    /**
     * Owner playtest 2026-11-10: whether this player's priority on [s] (state [m], the main line's head while playback is
     * behind it), where their own mode stops, is a point the other player began at which the other player's device
     * assumes their pass by its own "Assume resolves" setting ([opponentAssume], HIS-096: there their setting counts, never
     * at this player's own main phase). That device sends its events one at a time, so its assumption is on its way: the
     * game doesn't wait for this player there. Only while playback is behind the head: at the head this player's device
     * stops there for them, and the move follows it (the other device may still wait, its Assume greyed, TRN-071).
     */
    private fun assumedByThem(s: GameState, m: GameModel): Boolean {
        val setting = opponentAssume ?: return false
        if (s.pending != null || s.priority.holder != me || Stops.stop(s, me)) return false
        if (pointOwner(session.events + session.pending, s) != opponent) return false
        return settingAssumes(setting, s, me, opponent) { noMana(s, me, m) }
    }

    /** Whether the device's own step at [at] (state [m]) would be made by itself ([decideStep] without making it). */
    private fun makesItself(m: GameModel, at: String): Boolean {
        val s = m.engine
        if (Engine.result(s) != null) return false
        val who = Attention.of(s) ?: return false
        if (who == me || NextStop.declares(s, me)) {
            if (at == session.tip && held()) return false
            val input = own(s, m, at) ?: return m !== model && assumedByThem(s, m)
            return reveals["$at:$input"] == null
        }
        return when (val point = point(s, m)) {
            is Point.Automatic, is Point.Assume -> true
            is Point.Wait -> chain && point.offer == Offer.AssumeResolves && point.input != null
        }
    }

    /** What the main line's head says about whose move it is ([move]): its open result suggestion's author, whether it
     * holds the game's result, the players whose decision or opening declaration it is. */
    private class HeadFacts(val head: String, val suggestedBy: PlayerId?, val result: Boolean, val waiting: Set<PlayerId>,
        val resultOks: Set<PlayerId>)
    private var behindFacts: HeadFacts? = null

    /** [HeadFacts] of the head: of the shown state at the head, else of the head's state worked out once per head (the
     * last worked out while a draft behind the head is open). */
    private fun headFacts(): HeadFacts? {
        fun of(head: String, m: GameModel) = HeadFacts(head, m.table.suggestion?.by, Engine.result(m.engine) != null,
            Attention.of(m.engine).let { who -> players.filter { it == who || NextStop.declares(m.engine, it) }.toSet() }, m.table.resultOks)
        if (!session.behind) return of(session.tip, model)
        behindFacts?.takeIf { it.head == session.head }?.let { return it }
        if (session.drafting) return behindFacts
        return of(session.head, session.headModel()).also { behindFacts = it }
    }

    /** A waiting suggestion in the shown state locks every other game action (TRN-049, I-D56 §11). */
    val locked: Boolean get() = model.table.suggestion != null

    /** Whether the line is tentative: an assumption of this player's isn't confirmed yet (§2). */
    fun tentative(): Boolean {
        val after = heads[opponent]?.let(session::after) ?: session.events
        return (after + session.pending).any { it.assumed?.assumedBy == me }
    }

    /** The assumer's indicator (§14): [assumed] unconfirmed assumptions, [since] events since the first; null when
     * there are none. */
    @kotlinx.serialization.Serializable data class Indicator(val assumed: Int, val since: Int)

    fun indicator(): Indicator? {
        val after = (heads[opponent]?.let(session::after) ?: session.events) + session.pending
        val first = after.indexOfFirst { it.assumed?.assumedBy == me }
        if (first < 0) return null
        return Indicator(after.count { it.assumed?.assumedBy == me }, after.size - first - 1)
    }

    /** Where the other player is ([OpponentAt.turn], [OpponentAt.step], whose turn it is) when they are behind this player. */
    @kotlinx.serialization.Serializable data class OpponentAt(val turn: Int, val step: arcanum.api.TurnStep, val active: PlayerId)

    private var opponentAtKey: Pair<String, String>? = null
    private var opponentAtCached: OpponentAt? = null

    /**
     * TRN-066 (owner, 2026-11-09): where the other player is when they are behind this player, who went ahead on assumptions
     * about them not yet confirmed: the board at their local head as the server last said; null when they aren't behind
     * (or their head isn't on this line, or too far back to reach exactly). Worked out once per pair of heads.
     */
    fun opponentAt(): OpponentAt? {
        val head = heads[opponent] ?: return null
        if (indicator() == null) return null
        val at = session.indexOf(head) ?: return null
        val local = session.indexOf(session.localHead) ?: return null
        if (at >= local) return null
        val key = head to session.localHead
        if (key != opponentAtKey) {
            opponentAtKey = key
            // Still in the opening (before turn 1: "turn 0") says nothing of where they are
            opponentAtCached = runCatching { session.stateAt(head) }.getOrNull()?.engine?.turn?.takeIf { it.number >= 1 }
                ?.let { OpponentAt(it.number, it.step, it.active) }
            remember("the other player behind, at ${head.take(8)}: $opponentAtCached")
        }
        return opponentAtCached
    }

    /** Whether [event], an assumed input, is confirmed: the other player's local head is past it (§2). */
    fun confirmed(event: GameEvent): Boolean {
        val about = event.assumed?.let { Acceptance.assumedAbout(it, event, players) } ?: return true
        val head = if (about == me) session.localHead else heads[about] ?: return false
        val at = session.indexOf(event.id) ?: return true
        val seen = session.indexOf(head) ?: return true
        return seen >= at
    }

    private val players: List<PlayerId> get() = model.engine.players.map { it.id }

    // ---- Playback

    /** Ends the catch-up pause: playback starts. */
    fun play() {
        if (catchUp) remember("catch-up: play, ${session.buffered.size} to show from ${session.localHead.take(8)}, ${viewState()}")
        left = false
        catchUp = false
        // Macros: a skip kept over a load ([carryMacros]) goes on with the playback
        skipOn()
    }

    /** HIS-006: the player entered timeline mode while playback ran: it waits paused ([Status.CatchUp]) until [play]. */
    fun holdPlayback() {
        endSkip("timeline mode")
        if (session.behind && !opening && status is Status.Playing) { catchUp = true; remember("catch-up: held (timeline), ${viewState()}") }
    }

    /**
     * HIS-035 (owner playtest 2026-11-05): the player left the app. Playback pauses at the shown point at once, and what
     * arrives meanwhile waits: coming back with the other player's events past the local head starts paused
     * ([Status.CatchUp]) until [play], as a fresh load does; [returned] ends it when there is nothing to catch up on.
     */
    fun away() { endSkip("you left the game"); left = true; catchUp = true; remember("catch-up: away, ${viewState()}") }

    /** Whether the player is [away] (until they are back, [returned], or let it play on, [play]). */
    var left = false
        private set

    /** The player is back and the device has everything the server had: with nothing of the other player's past the
     * local head the game is live again (HIS-006); else it stays paused for Play. */
    fun returned() {
        left = false
        if (session.buffered.none { it.author != session.me.value && !okOnly(it) }) catchUp = false
        remember("catch-up: back, ${if (catchUp) "paused for Play" else "live"}, ${viewState()}")
    }

    /**
     * Problem report QVERHX: where playback and the view stand, for the record and the problem report: the status (what
     * the main button can hold follows from it: Your move, Drafting and a stop show it; playback, the catch-up's pause
     * and a wait don't), what holds the view (an open reveal, a play shown, a combat's hold), the catch-up pause and a
     * pause of the player's, and how many events wait past the local head.
     */
    fun viewState(): String {
        val s = status
        val what = when (s) {
            is Status.Playing -> "playing, next ${s.next.id.take(8)}"
            is Status.Stopped -> "stopped before ${s.event.id.take(8)} (assumed ${s.assumed::class.simpleName}${if (s.paused) ", paused" else ""})"
            is Status.Waiting -> "waiting: ${s.reason}${s.offer?.let { ", offer $it" } ?: ""}"
            else -> s::class.simpleName ?: "?"
        }
        syncReveals()
        val holds = revealsOpen.map { "reveal ${it.event.take(8)}" } + showsOpen.map { m -> when (m) {
            is PlayShow -> "play ${m.kind::class.simpleName} ${m.event.take(8)}"
            is CombatHold -> "combat ${m.label}"
        } }
        return "status $what, main button ${if (s == Status.YourMove || s == Status.Drafting || s is Status.Stopped) "shown" else "none"}, " +
            "move ${move?.value?.take(8)}, holds $holds, catch-up $catchUp, playback paused by a tap $pausing, buffered ${session.buffered.size}, ${where()}"
    }

    /** Why [step] last showed nothing while events waited (the record says each reason once, until playback moves on). */
    private var heldWhy: String? = null

    private fun playbackHeld(why: String?) {
        if (why == heldWhy) return
        heldWhy = why
        if (why != null) remember("playback holds before ${session.buffered.firstOrNull()?.id?.take(8)}: $why")
    }

    /** TRN-065: whether [event] only says a player pressed OK on the result or took it back: nothing to watch. */
    private fun okOnly(event: GameEvent): Boolean = event.engine == null && event.table.isNotEmpty() && event.table.all { it is TableChange.ResultOk }

    /** TRN-065: the other player's OK on the result, or its take-back, next in line: shown at once, whatever else waits (no
     * playback, no pause, no catch-up: the result's dialog stays as it is, with their word in it). */
    private fun showResultOks() {
        var shown = false
        while (!needsReload && !holding && !session.drafting && session.pending.isEmpty() && session.behind && okOnly(session.buffered.first())) {
            val event = session.showNext()
            remember("result OK of ${event.author} shown: ${event.table}")
            shown = true
        }
        if (shown && !session.behind) { pausing = false; catchUp = false }
    }

    /**
     * TRN-065 (owner, 2026-11-09): the other player's concession or accepted suggestion ended the game while this player
     * stands at the table, and they stay there until their own OK. Nothing more can be made on the game, so what they
     * hadn't watched yet shows at once (no stops: they could no longer answer one), the result's dialog next; no play shown
     * stands in front of it. A reveal panel does (HIS-110: only the player's own OK closes it), one per reveal, in order.
     * Whether the device could do it (else the game goes to its lobby at once).
     */
    fun showToTheEnd(): Boolean {
        if (needsReload || holding) return false
        session.abandon()
        checkDraft()
        catchUp = false
        pausing = false
        endChain("game over")
        if (session.pending.isNotEmpty()) return false
        while (session.behind) session.showNext()
        syncReveals()
        showsOpen.clear()
        remember("to the end: ${where()}, reveals open ${revealsOpen.size}")
        return Engine.result(model.engine) != null
    }

    /** Whether the shown state is in the opening (mulligans, turn 0): never played back (§29.1). */
    private val opening: Boolean get() = model.engine.turn.number == 0

    /**
     * The player paused playback (HIS-095, a tap on the table): it goes on to the next point where Full control would stop
     * (an assumption about them where they could have acted) and stops there ([Status.Stopped.paused]); their answer
     * there, or playing again, ends the pause. Personal: nothing is sent.
     */
    var pausing: Boolean = false
        set(value) { field = value && session.behind }

    /**
     * Shows the next buffered event unless playback stops before it: the event shown, or null. In the opening (§29.1)
     * every event up to the first turn, a stop or the head shows at once: the last of them is answered.
     */
    fun step(): GameEvent? {
        if (!session.behind) { playbackHeld(null); return null }
        if (needsReload || holding || (catchUp && !opening) || session.drafting) {
            playbackHeld(when { needsReload -> "reload"; holding -> "take-back held"; session.drafting -> "own draft open"; else -> "catch-up pause" })
            return null
        }
        if (viewHolds()) { playbackHeld("view held: ${viewState()}"); return null }
        if (controlledNow() != null) { playbackHeld("the other player controls this turn (TRN-174)"); return null }
        stopAt(session.buffered.first())?.let { playbackHeld("decision stop at the assumed $it (mode $mode${if (pausing) ", paused" else ""}), main button shown"); return null }
        playbackHeld(null)
        var shown: GameEvent
        do shown = session.showNext() while (opening && session.behind && !viewHolds() && stopAt(session.buffered.first()) == null)
        showResultOks()
        if (!session.behind) { pausing = false; catchUp = false }
        return shown
    }

    // ---- Reveal stops (HIS-110)

    /**
     * HIS-110 (owner 2026-11-09): cards revealed in the shown event [event], by the other player or by this one ([by]):
     * [cards] in the order revealed, and what revealed them, [source] (the card of the spell or ability, null when none is
     * known) and its [sourceName] then. Each reveal is one panel; while one is open ([reveal]) playback holds the events
     * after it, as at a playback stop, until the player dismisses it ([dismissReveal]). The player's own choice among cards
     * they already see isn't one for them ([ownRevealSeen]). Personal: nothing is sent, the other player's phone never
     * waits, and the device still makes its own steps at the head.
     */
    @kotlinx.serialization.Serializable data class Reveal(val event: String, val by: PlayerId, val cards: List<arcanum.engine.state.CardId>,
        val source: arcanum.engine.state.CardId?, val sourceName: String?,
        /** HIS-114: not a reveal but [cards] leaving a public pile for a hidden zone, moved by [by]; null for a reveal. */
        val left: LeftPile? = null,
        /** HIS-233: not a reveal but [cards] exiled face up from [LibraryExile.owner]'s library by [by]; null otherwise. */
        val exiled: LibraryExile? = null,
        /** STK-181 (owner 2026-11-25): the spell or ability that made it, as it was on the Stack, for its text under the title;
         * null when none did (a cost) or it isn't known. */
        val item: arcanum.engine.state.StackItem? = null,
        /** ZON-127 (owner, 2026-12-01), ZON-144 (or of a library), ZON-145 (or face-down permanents): not a reveal but [by] looking at [cards] in
         * [Look.owner]'s hand ("Look at target player's hand."): shown to the looker and the hand's owner only; null otherwise. */
        val looked: Look? = null,
        /** HIS-110, HIS-233 (problem report E9UCDK, 2026-12-03): the reveal's place among the panels of its [event] that open,
         * from 0 in the order they open: one event can hold several (Etali: one panel per library). */
        val index: Int = 0,
        /** STK-241 (owner, 2026-12-06): not a plain reveal but a choice from among a group of cards ([cards]: the whole group),
         * shown to its chooser when they weren't asked it and to every other player who may see the cards; null otherwise. */
        val choice: GroupChoice? = null,
        /** STK-245 (owner, 2026-12-06): the cards of [cards] picked at random right after ("discard a card at random"), drawn with
         * a border of their own; empty when none was. */
        val random: List<arcanum.engine.state.CardId> = emptyList(),
        /** STK-257 (owner, 2026-12-15, problem report 6QKG9L): not a reveal but every object's answer to a question asked once per
         * object, shown to each player who didn't answer them all ([cards]: the objects' cards, [by]: the first chooser); null otherwise. */
        val answers: PerObjectAnswers? = null,
        /** STK-291 (owner, 2026-12-25): not a reveal but the votes of a finished vote (CR 701.38; [cards]: those voted for, [by]: the
         * first voter), shown to each player but the one who voted last; null otherwise. */
        val votes: VoteResult? = null,
        /** Owner, 2026-12-29: [by]'s companion revealed as the game started (CR 103.2b), shown to the other player only. */
        val companion: Boolean = false,
        /** STK-297: not a reveal but every player's piles and which one of each was picked at random (CR 700.3; [cards]: the piles', [by]: the
         * first of the players), shown to every player; null otherwise. */
        val piles: PilePicks? = null) {
        /** HIS-110 (E9UCDK): what tells this panel apart from every other: its [event] and [index] in it. */
        val key: String get() = "$event#$index"

        /** Owner, 2026-12-29: whether this is a companion's panel [viewer] is shown: the other player's (their own they chose with their Ready). */
        fun companionNews(viewer: PlayerId): Boolean = companion && by != viewer
    }

    /**
     * STK-241..STK-244 (owner, 2026-12-06, prod report 5HZ5J7): a choice from among a group of cards just revealed, looked at,
     * exiled or milled ([Decision.ChooseObjects.among]) as a panel shows it ([Reveal.choice]): [chooser] chose among [options]
     * (the group's other cards are the rest of [Reveal.cards]); [text], [min] and [max] are the choice as it was or would have been
     * asked. [chosen] is the answer, null while it isn't made; [forced]: made without asking, the one legal combination
     * (CR 609.3, [arcanum.engine.change.GameEvent.ChosenWithoutAsking]); [quick]: answered for the chooser (by Quick, SYS-063, on
     * their device or the other player's); [decision]: the open decision whose answer a later event brings (an asked choice
     * shown to another player before it is answered).
     */
    @kotlinx.serialization.Serializable data class GroupChoice(val chooser: PlayerId, val options: List<arcanum.engine.state.CardId>,
        val text: String, val min: Int, val max: Int?, val chosen: List<arcanum.engine.state.CardId>? = null,
        val forced: Boolean = false, val quick: Boolean = false, val decision: String? = null,
        /** STK-244: shown in the place of a reveal of its cards (its panel is titled by that reveal, [Reveal.by] the revealing player). */
        val merged: Boolean = false,
        /** STK-286 (problem report 39RUB9): where each card of the group lay as the choice was made; empty when that isn't known. */
        val places: List<CardPlace> = emptyList()) {
        /** How it was answered, in words for the log. */
        val how: String get() = when {
            chosen == null -> "not answered yet"
            forced -> if (chosen.isEmpty()) "nothing could be chosen" else "the one legal combination, chosen without asking (CR 609.3)"
            quick -> "answered for the chooser (Quick)"
            else -> "answered by the chooser"
        }
    }

    /** STK-286: a card of a choice's group, its [zone] and whose card it is ([GroupChoice.places]). */
    @kotlinx.serialization.Serializable data class CardPlace(val card: arcanum.engine.state.CardId, val zone: arcanum.api.Zone, val owner: PlayerId)

    /** ZON-127 (owner, 2026-12-01), ZON-144 (problem report PPNPF6): [Reveal.by] looked at cards in [owner]'s hand or library, or at
     * face-down permanents [owner] controlled (ZON-145), by their [zone], privately ([Reveal.looked]); [top]: a library's top cards. */
    @kotlinx.serialization.Serializable data class Look(val owner: PlayerId, val zone: arcanum.api.Zone = arcanum.api.Zone.Hand, val top: Boolean = false)

    /**
     * HIS-233 (owner 2026-11-19, N18, problem report MDLPM7): cards exiled face up from [owner]'s library ("exile the top N",
     * "exile cards from the top until …"), shown to every player as a reveal is ([Reveal.exiled]), the mover too: they leave a
     * hidden zone for a public one, so nobody saw them before.
     */
    @kotlinx.serialization.Serializable data class LibraryExile(val owner: PlayerId)

    /**
     * HIS-114 (owner playtest 2026-11-09): cards that left [owner]'s public pile [from] (a graveyard, or exile face up) for
     * [to], a hidden zone (a hand, a library), shown to the other player as a reveal is ([Reveal.left]): only the cards
     * that left the pile, nothing else of the zone they went to.
     */
    @kotlinx.serialization.Serializable data class LeftPile(val from: arcanum.api.Zone, val to: arcanum.api.Zone, val owner: PlayerId)

    /** HIS-110: the reveal panel open now (the oldest not dismissed), or null. STK-244: a choice's with its answer once made. */
    val reveal: Reveal? get() { syncReveals(); return revealsOpen.firstOrNull()?.let(::withAnswer) }

    /** HIS-110: every reveal not dismissed yet, oldest first (one panel each, in order). */
    val openReveals: List<Reveal> get() { syncReveals(); return revealsOpen.map(::withAnswer) }

    /** HIS-110: the player dismissed the open reveal panel (the one of [event] when given, the [index]th of its panels
     * ([Reveal.index], problem report E9UCDK: an event can hold several), else the oldest; when the other player's same event
     * took the place of the player's own meanwhile, SYS-077, that one): the next one opens, or playback goes on. True when it
     * was open. */
    fun dismissReveal(event: String? = null, index: Int = 0): Boolean {
        syncReveals()
        val ids = listOfNotNull(event, event?.let(::adoptedAs), event?.let(::madeAgainAs))
        val at = if (event == null) 0.takeIf { revealsOpen.isNotEmpty() }
            else revealsOpen.indexOfFirst { it.event in ids && it.index == index }.takeIf { it >= 0 }
        if (at == null) {
            remember("reveal dismissal in ${event ?: "the oldest"} (panel ${index + 1} of the event): none open, open ${revealsOpen.map { it.key }}")
            return false
        }
        val gone = revealsOpen.removeAt(at)
        if (session.events.any { it.id == gone.event && it.macro != null }) revealsAgain += gone.key
        // STK-244: a choice panel dismissed with its answer shown: the move that answer makes shows nothing more (HIS-114)
        withAnswer(gone).choice?.takeIf { it.chosen != null }?.decision?.let { d ->
            answersSeen += d
            if (answersSeen.size > 32) answersSeen.remove(answersSeen.first())
            remember("choice panel ${gone.key} dismissed with its answer shown (decision $d)")
        }
        remember("reveal dismissed in ${gone.event}, panel ${gone.index + 1} of the event; " +
            "${revealsOpen.count { it.event == gone.event }} more of it open, ${revealsOpen.size} open in all")
        // Macros: a skip that waited for it goes on
        skipOn()
        return true
    }

    /**
     * HIS-110 (full e2e run 2026-11-09): the player's own event [mine] gave its place to the other player's same event [theirs]
     * ([GameSession.Received.Adopted]: the same board): what it showed is what [theirs] shows, so what the player saw of it
     * and what they dismissed stands: nothing asks them twice, and what is open stays open, now of [theirs].
     */
    private fun adoptMoments(mine: String, theirs: String) {
        if (!revealsSeen.remove(mine)) return
        revealsSeen += theirs
        revealsOpen.replaceEach { if (it.event == mine) it.copy(event = theirs) else it }
        showsOpen.replaceEach { moment -> if (moment.event != mine) moment else when (moment) {
            is PlayShow -> moment.copy(event = theirs)
            is CombatHold -> moment.copy(event = theirs)
        }.also { remember("${if (it is CombatHold) "combat ${it.label}" else "play shown in ${theirs.take(8)}"} goes on, now of their same event (was ${mine.take(8)})") } }
        if (revealsTip == mine) revealsTip = theirs
    }

    /**
     * HIS-110: this device replaces [old] while the player stays in the game (the game loaded again): a panel is closed only
     * by their OK or by its reveal being taken back, so what they dismissed stays dismissed and what is open stays open, when
     * its event is on this line (past the local head, it opens as playback reaches it).
     */
    /**
     * HIS-006 (merge gate 2026-11-20, CoreLoopTest: Alice's turn played back a second time): the game loaded again while the
     * table was live, at the server's local head of this player, which can lag behind what [old] had already shown (its
     * reports refused, or not sent yet, when the device's own events lost a race). The main-line events up to [old]'s local
     * head show again at once, opening no reveal, play shown or combat hold (they were shown before), so they don't play
     * back a second time. Returns how many. Macros (owner 2026-12-23): not when the player went back inside the other player's repeat
     * on another device meanwhile (the server's local head is before the one [old] knew, with nothing but the repeat between): this
     * one stays there with them.
     */
    fun showAlreadySeen(old: GameDevice): Int {
        val upTo = session.indexOf(old.session.localHead) ?: return 0
        val known = old.heads[me]?.let(session::indexOf) ?: -1
        val from = session.indexOf(session.localHead) ?: -1
        if (known > from && StepBack.refusal(session.events.subList(from + 1, known + 1), me) == null) {
            macroLog("loaded again at ${session.localHead.take(8)}, ${known - from} events before the local head the device knew (${old.heads[me]?.take(8)}): this player " +
                "went back inside the other player's repeat on another device, what was shown since isn't shown again (it stood at ${old.session.localHead.take(8)})")
            leapt = true
            return 0
        }
        var shown = 0
        while (session.behind && !session.drafting && session.pending.isEmpty() && (session.indexOf(session.localHead) ?: -1) < upTo) {
            session.showNext()
            shown++
        }
        if (shown == 0) return 0
        val local = session.indexOf(session.localHead) ?: -1
        session.events.take(local + 1).mapTo(revealsSeen) { it.id }
        revealsTip = session.tip
        if (session.buffered.none { it.author != session.me.value && !okOnly(it) }) catchUp = false
        remember("loaded again: $shown events this device had shown shown again at once, ${viewState()}")
        return shown
    }

    /** HIS-297: events of this player's own after the point the game opened at are there only on a line that stands again, as they made it before an answer the
     * other player took back since: seen, they show at once. */
    private fun showOwn() {
        if (opening) return
        val last = session.buffered.lastOrNull { e -> e.author == me.value && e.engine?.steps.orEmpty().any { it.input != null } } ?: return
        val from = session.localHead
        var shown = 0
        while (session.localHead != last.id) { session.showNext(); shown++ }
        session.events.take((session.indexOf(session.localHead) ?: -1) + 1).mapTo(revealsSeen) { it.id }
        revealsTip = session.tip
        remember("loaded at ${from.take(8)} with own events after it, on a line that stands again: $shown events shown at once, up to ${last.id.take(8)}")
    }

    fun carryReveals(old: GameDevice) {
        old.syncReveals()
        syncReveals()
        val local = session.indexOf(session.localHead) ?: -1
        val shown = (session.events.take(local + 1) + session.pending).mapTo(HashSet()) { it.id }
        shown += session.lineStart
        revealsSeen += old.revealsSeen
        for (reveal in old.revealsOpen) {
            if (reveal.event in shown) { if (reveal !in revealsOpen) revealsOpen += reveal }
            else revealsSeen -= reveal.event
        }
        remember("loaded again: reveals still open ${revealsOpen.map { it.event }}")
    }

    private val revealsOpen = ArrayList<Reveal>()
    /** The shown events already looked at for reveals (those shown before the device was made count as looked at). */
    private val revealsSeen = HashSet<String>()
    /** HIS-297: the events taken back while a panel of theirs was open: it opens again if their line stands again ([standAgain]). */
    private val revealsCut = LinkedHashSet<String>()
    /** HIS-154, HIS-193: what was still open of an event this player had seen when the line was made again with it ([keepSeen]), by
     * the event made from it: its [panels] by their place in the event, and how many of its [holds] (plays shown, combat holds). */
    private class StillOpen(val panels: Set<Int>, val holds: Int)
    private val stillOpen = HashMap<String, StillOpen>()
    /** The events of this player's line made again ([keepSeen]), by the old event, to the one made from it. */
    private val madeAgain = HashMap<String, String>()

    /** The event now on the line that was made again from [id] (from one made from it, after several), or null. */
    private fun madeAgainAs(id: String): String? = generateSequence(madeAgain[id]) { madeAgain[it] }.lastOrNull()

    /**
     * HIS-154, HIS-193: this player's line was made again ([events], each from its [GameEvent.carriedFrom]): what stands wasn't
     * taken back, so what they closed of it stays closed and only what was still open opens, on the events made again; the
     * other events' panels (their companion, say) open as ever.
     */
    private fun keepSeen(events: List<GameEvent>) {
        for (e in events) {
            val old = e.carriedFrom ?: continue
            madeAgain[old] = e.id
            if (old !in revealsSeen) continue
            val open = StillOpen(revealsOpen.filter { it.event == old }.mapTo(HashSet()) { it.index }, showsOpen.count { it.event == old })
            stillOpen[e.id] = open
            if (open.panels.isNotEmpty() || open.holds > 0)
                remember("made again ${old.take(8)}→${e.id.take(8)}: still open of it panels ${open.panels.map { it + 1 }}, holds ${open.holds}")
        }
    }

    /** The tip [syncReveals] last looked at: the shown line is the same while the tip is (each event names its parent). */
    private var revealsTip: String? = null
    /** The panels ([Reveal.key]) of other players' repeats the player closed: shown again after they went back inside the repeat
     * ([stepBack]), those events open none of them again. */
    private val revealsAgain = HashSet<String>()

    init {
        // A game opened (or loaded again) opens no panel for what was shown before
        showResultOks()
        val local = session.indexOf(session.localHead) ?: -1
        session.events.take(local + 1).mapTo(revealsSeen) { it.id }
        revealsTip = session.tip
    }

    /** Whether an open reveal panel holds playback (HIS-110). */
    private fun revealHolds(): Boolean { syncReveals(); return revealsOpen.isNotEmpty() }

    /** Whether an open reveal panel (HIS-110) or a play shown (HIS-112) holds the view where it is. */
    private fun viewHolds(): Boolean { syncReveals(); return revealsOpen.isNotEmpty() || showsOpen.isNotEmpty() }

    /**
     * HIS-110, HIS-112: brings the open reveals and plays shown in line with the shown line (the main line up to the
     * local head, then the device's own pending events): one whose event was taken back (an undo, a branch, a rewind, a
     * refusal) closes, and the events newly shown since add the reveals and the plays shown in them, in order.
     */
    private fun syncReveals() {
        val tip = session.tip
        if (tip == revealsTip || session.drafting) return
        revealsTip = tip
        val local = session.indexOf(session.localHead) ?: -1
        val events = session.events
        val line = events.subList(0, local + 1) + session.pending
        if (revealsOpen.isNotEmpty() || showsOpen.isNotEmpty()) {
            val ids = line.mapTo(HashSet()) { it.id }
            // The event the session's line starts after is on the line too (a game loaded at it, HIS-110)
            ids += session.lineStart
            val gone = revealsOpen.filter { it.event !in ids }
            revealsOpen.removeAll(gone)
            gone.forEach { revealsSeen.remove(it.event); revealsCut += it.event; remember("reveal closed, taken back: ${it.event}") }
            val goneShows = showsOpen.filter { it.event !in ids }
            showsOpen.removeAll(goneShows)
            goneShows.forEach { revealsSeen.remove(it.event) }
            // HIS-112 (prod report 3LL6UZ, 2026-11-16: a play shown stayed in the middle after the board went past it): a play
            // shown whose entry has left the Stack on the board shown now (resolved, countered: what showed it moved on, say
            // on another device of the player's) is done; a special action (never on the Stack) once the line went on past its
            // event
            val left = showsOpen.filter { it is PlayShow && if (it.kind == PlayKind.Special) it.event != tip else it.entry !in model.engine.stack }
            if (left.isNotEmpty()) {
                showsOpen.removeAll(left)
                remember("plays shown closed, their entries left the Stack at ${tip?.take(8)}: ${left.map { it.event.take(8) }}, holds left ${showsOpen.size}")
            }
        }
        val fresh = ArrayList<GameEvent>()
        for (i in line.indices.reversed()) {
            val e = line[i]
            if (e.id in revealsSeen) break
            fresh += e
        }
        for (e in fresh.asReversed()) {
            revealsSeen += e.id
            // HIS-110, HIS-233 (problem report E9UCDK): each panel of the event has its own place in it, so one OK closes one
            var opened = 0
            // Macros (owner 2026-12-23): a panel closed before the view went back inside a repeat doesn't open a second time
            // HIS-154: nor one closed on the event this one was made again from ([keepSeen])
            val kept = stillOpen.remove(e.id)
            fun openPanel(r: Reveal) { r.copy(index = opened++).let {
                if (kept != null && it.index !in kept.panels) remember("panel $opened of ${e.id.take(8)} stays closed: the player closed it before the line was made again")
                else if (it.key !in revealsAgain) revealsOpen += it
            } }
            val hands = { id: ObjectId -> model.engine.objects[id]?.takeIf { it.zone == arcanum.api.Zone.Hand }?.owner }
            val looks = cardLooks(line, e)
            val plain = revealsIn(e, { id -> stackItemOf(id, e, line) }, hands, { looks[it].orEmpty() })
            // HIS-282 (problem report SG6MC4): a decision left open with the reveals its step made on the way to it
            e.engine?.changes.orEmpty().forEach { c ->
                val waits = (c as? arcanum.engine.change.Change.PendingSet)?.after?.takeIf { it.reveals.isNotEmpty() && it.decision.id != c.before?.decision?.id }
                if (waits != null) remember("choice ${waits.decision.id.value} (${waits.decision.kind}) of ${waits.decision.player.value.take(8)} waits in " +
                    "${e.id.take(8)} with its step's reveals ${waits.reveals.map { r -> (r.event as? arcanum.engine.change.GameEvent.Revealed)?.ids }} by " +
                    "${waits.reveals.firstOrNull()?.by?.name}: those its question doesn't draw shown as reveals before it")
            }
            // STK-241..STK-245 (owner, 2026-12-06): the choices from among a group of cards in the event take the place of the reveal
            // panels of their cards
            val choices = choicesIn(e, line)
            val placed = choicePanels(e, plain, choices)
            for (r in placed) if (r.choice != null) {
                openPanel(r)
                remember("choice panel open (panel $opened of the event): ${choiceSaid(r)}")
            } else if (r.looked?.zone == arcanum.api.Zone.Library) {
                // ZON-144 (problem report PPNPF6): a look at cards of a library shows to the looker alone, unless a question of theirs shows them
                val what = "${r.by.value.take(8)} looked at ${if (r.looked.top) "the top of " else ""}${r.looked.owner.value.take(8)}'s library ${r.cards.map { it.value }} " +
                    "by ${r.sourceName ?: r.source?.value?.take(8)} in ${e.id}"
                val seenIn = ownRevealSeen(line, e, r)
                if (seenIn != null) remember("own look shows nothing new, no panel: $what, $seenIn")
                else { openPanel(r); remember("library look open: $what") }
            } else if (r.looked?.zone == arcanum.api.Zone.Battlefield) {
                // ZON-145: a look at a face-down permanent shows to the looker alone (CR 701.20e), unless they may see it anyway (CR 708.5)
                val what = "${r.by.value.take(8)} looked at ${r.looked.owner.value.take(8)}'s face-down ${r.cards.map { it.value }} " +
                    "by ${r.sourceName ?: r.source?.value?.take(8)} in ${e.id}"
                val seenIn = ownRevealSeen(line, e, r)
                if (seenIn != null) remember("own look shows nothing new, no panel: $what, $seenIn")
                else { openPanel(r); remember("face-down look open: $what") }
            } else if (r.looked != null) {
                // ZON-127 (owner, 2026-12-01): a look at a hand shows to the looker (unless a choice of theirs shows those cards)
                // and the hand's owner only
                val what = "${r.by.value.take(8)} looked at ${r.looked.owner.value.take(8)}'s hand ${r.cards.map { it.value }} by ${r.sourceName ?: r.source?.value?.take(8)} in ${e.id}"
                val seenIn = if (e.decidedBy(me, r.by)) ownRevealSeen(line, e, r) else null
                when {
                    !e.decidedBy(me, r.by) && r.looked.owner != me -> remember("look at another player's hand, not this player's: $what")
                    seenIn != null -> remember("own look shows nothing new, no panel: $what, $seenIn")
                    else -> { openPanel(r); remember("hand look open: $what") }
                }
            } else if (r.left != null) {
                // HIS-114: the other player's move out of a public pile into a zone hidden from this player
                val what = "${r.by.value.take(8)} moved ${r.cards.map { it.value }} from ${r.left.owner.value.take(8)}'s ${r.left.from} to ${r.left.to} by ${r.sourceName} in ${e.id}"
                if (e.decidedBy(me, r.by)) remember("own pile move, nothing shown: $what")
                else if (r.left.to == arcanum.api.Zone.Hand && r.left.owner == me) remember("pile move into this player's own hand, nothing shown: $what")
                else { openPanel(r); remember("pile move open (left a public pile for a hidden zone): $what") }
            } else if (r.companion) {
                val what = "${r.by.value.take(8)}'s companion ${r.cards.map { it.value }} in ${e.id}"
                if (r.companionNews(me)) { openPanel(r); remember("companion panel open: $what") }
                else remember("companion, no panel for this player: $what")
            } else {
                val seenIn = if (!e.decidedBy(me, r.by)) null else ownRevealSeen(line, e, r)
                if (seenIn == null) {
                    openPanel(r)
                    remember("reveal open (panel $opened of the event): ${r.by.value.take(8)} ${if (r.exiled != null) "exiled from ${r.exiled.owner.value.take(8)}'s library" else "revealed"} " +
                        "${r.cards.map { it.value }} by ${r.sourceName} in ${e.id}")
                } else remember("own ${if (r.exiled != null) "library exile" else "reveal"} in ${e.id} shows nothing new, no panel: ${r.cards.map { it.value }} by " +
                    "${r.sourceName}, $seenIn")
            }
            // STK-257 (owner, 2026-12-15, problem report 6QKG9L): a question asked once per object answered to its end: its answers in a
            // panel of their own for every player who didn't give them all
            for (ended in PerObjectSteps.endedIn(e)) {
                val r = perObjectPanel(e, line, ended)
                val rows = ended.answers.rows.joinToString { row -> "${row.decision.player.value.take(8)} about ${row.about}" +
                    "${if (row.secret) " (secret)" else ""}: ${row.answer.toString().take(60)}${if (row.sacrificed) ", sacrificed" else ""}" }
                if (ended.answers.rows.all { e.decidedBy(me, it.decision.player) }) remember("per-object answers in ${e.id} all this player's own, no panel: $rows")
                else { openPanel(r); remember("per-object answers open (panel $opened of the event) by ${r.sourceName ?: r.source?.value?.take(8)}: $rows") }
            }
            // STK-291 (owner, 2026-12-25): a vote finished: its votes, for every player but the last voter, who saw them all as they voted
            for (result in VoteResult.endedIn(e)) {
                val votes = result.votes.joinToString { "${it.voter.value.take(8)} for ${it.choice}" }
                if (VoteResult.gaveLast(e, result, me)) { remember("votes finished in ${e.id.take(8)}, this player voted last, no panel: $votes"); continue }
                val item = result.item?.let { stackItemOf(it, e, line) }
                val source = item?.let { it.source?.takeIf { _ -> it.id is ObjectId.StackItem } ?: it.id }
                openPanel(Reveal(e.id, result.votes.first().voter, result.cards, (source as? ObjectId.Card)?.card, null, item = item, votes = result))
                remember("votes panel open (panel $opened of the event) by ${result.item}: $votes")
            }
            // STK-297: piles picked at random: everyone sees each player's piles and the pick
            for (picks in PilePicks.madeIn(e)) {
                val item = picks.item?.let { stackItemOf(it, e, line) }
                val source = item?.let { it.source?.takeIf { _ -> it.id is ObjectId.StackItem } ?: it.id }
                openPanel(Reveal(e.id, picks.picks.first().separated.player, picks.cards, (source as? ObjectId.Card)?.card, null, item = item, piles = picks))
                remember("piles panel open (panel $opened of the event) by ${picks.item}: ${picks.said}")
            }
            // Macros: this player's own repeat holds no view of theirs; the other player's shows its plays as in normal play
            if (showPlays && (e.macro == null || e.author != me.value)) momentsIn(e, me).let { all ->
                val moments = if (kept == null) all else all.takeLast(kept.holds)
                if (moments.isNotEmpty()) {
                    showsOpen += moments
                    remember("view holds open in ${e.id.take(8)}: ${moments.map { m -> when (m) {
                        is CombatHold -> "combat ${m.kind::class.simpleName} ${m.index + 1}"
                        is PlayShow -> if (m.kind == PlayKind.Special) "special action ${m.ability?.key} of ${m.entry}"
                            else "${m.kind::class.simpleName} play ${m.entry} by ${m.by.value.take(8)} (card ${m.card?.value?.take(8)})"
                    } }}")
                }
                // HIS-112 (owner playtest 2026-11-29: an Equip the other player didn't see happen): each activation of the other
                // player's in the event, with the play shown for it or none
                val activations = e.engine?.steps.orEmpty().mapNotNull { (it.input as? Input.Activate)?.takeIf { a -> a.player != me } }
                if (activations.isNotEmpty()) remember("activations of the other player in ${e.id.take(8)}: " + activations.joinToString { a ->
                    val shown = moments.filterIsInstance<PlayShow>().firstOrNull { it.entry == a.source || it.card == (a.source as? ObjectId.Card)?.card }
                    "${a.ability.key} of ${a.source} " + (shown?.let { "shown as ${it.kind::class.simpleName} ${it.entry}" }
                        ?: "with no play shown (a mana ability, or none put on the Stack)")
                })
            }
        }
    }

    /** STK-257: the panel of [ended]'s answers in [event] on the shown [line]: titled by its first chooser and the spell or ability that
     * asked ([Reveal.item], its card the source). */
    private fun perObjectPanel(event: GameEvent, line: List<GameEvent>, ended: PerObjectSteps.Ended): Reveal {
        val item = ended.item?.let { stackItemOf(it, event, line) }
        val source = item?.let { it.source?.takeIf { _ -> it.id is ObjectId.StackItem } ?: it.id }
        return Reveal(event.id, ended.answers.rows.first().decision.player, ended.answers.rows.flatMap { it.cards }.distinct(),
            (source as? ObjectId.Card)?.card, null, item = item, answers = ended.answers)
    }

    /**
     * STK-181 (owner 2026-11-25): the Stack item [id] that made a reveal in [event] on the shown [line], as it was: in [event]'s
     * changes (it resolved there), on the Stack at the head (it still resolves), else as the line put it there; null when none of
     * them has it (logged).
     */
    private fun stackItemOf(id: ObjectId, event: GameEvent, line: List<GameEvent>): arcanum.engine.state.StackItem? {
        stackItemIn(event, id)?.let { return it }
        model.engine.stackItems[id]?.let { return it }
        val at = line.indexOfFirst { it.id == event.id }.takeIf { it >= 0 } ?: line.size
        for (i in (at - 1) downTo 0) stackItemIn(line[i], id)?.let { return it }
        remember("reveal in ${event.id}: its Stack item $id isn't known, no text for it")
        return null
    }

    /**
     * HIS-110 (owner 2026-11-09), HIS-155: where the player's own reveal [reveal] in [event], on the shown [line], is no news to
     * them, so that it opens no panel of theirs: all of its cards they could see before [event] or were shown in a decision of
     * theirs in it (a search's choice, cards revealed and then chosen among, also the decision [event] leaves open); null when
     * it is news and stops them too. Owner 2026-11-21: a choice among cards revealed, looked at or exiled face up shows the
     * group's cards it can't choose with it ([Decision.ChooseObjects.others]), so those count as shown in it: one panel, the
     * choice's. Their own choice among cards they already see isn't a reveal, and nothing asks them twice.
     */
    private fun ownRevealSeen(line: List<GameEvent>, event: GameEvent, reveal: Reveal): String? {
        val at = line.indexOfFirst { it.id == event.id }
        if (at < 0) return null
        val before = model.copy()
        for (i in line.lastIndex downTo at) before.revert(line[i])
        if (before.stale) return null
        fun cards(ids: Collection<ObjectId>) = ids.mapNotNullTo(HashSet()) { (it as? ObjectId.Card)?.card }
        val seen = before.engine.cardsSeen(Host.visible(before.engine, me)).toHashSet()
        val state = before.engine
        val choices = ArrayList<String>()
        fun offered() {
            // ZON-144: a "you may" draws the cards its resolution has named (STK-030: "If it's a snow card, you may reveal it"). HIS-155: one
            // they looked at by themselves they have seen when their yes reveals it; one revealed to all still opens its panel (HIS-282)
            (state.pending?.decision as? Decision.May)?.takeIf { decides(state, it.player) }?.let { may ->
                val resolving = generateSequence(state.pending?.continuation) { it.then }
                    .filterIsInstance<arcanum.engine.decision.Continuation.Resolving>().toList()
                val named = cards(if (reveal.looked == null) resolving.flatMap { r -> r.shown.filter { it.to == may.player }.flatMap { it.ids } }
                    else may.about + resolving.flatMap { it.names.values.values }.filterIsInstance<arcanum.engine.state.NamedValue.Objects>().flatMap { it.ids })
                if (reveal.cards.any { it in named && it !in seen } && choices.none { it.startsWith(may.id.value) }) choices += "${may.id.value} (a you may about it)"
                seen += named
            }
            val d = (state.pending?.decision as? Decision.ChooseObjects)?.takeIf { decides(state, it.player) } ?: return
            val shown = cards(d.options + d.others)
            if (reveal.cards.any { it in shown && it !in seen } && choices.none { it.startsWith(d.id.value) })
                choices += "${d.id.value} (${d.options.size} to choose, ${d.others.size} beside them)"
            seen += shown
        }
        for (step in event.engine?.steps.orEmpty()) {
            offered()
            step.changes.forEach { state.apply(it) }
        }
        offered()
        if (reveal.cards.any { it !in seen }) return null
        return if (choices.isEmpty()) "all seen before" else "shown in the choice ${choices.joinToString()}"
    }

    /** ZON-144, ZON-145: a [look] at a library's cards or a player's face-down permanents, those [cards], and the spell or ability whose
     * instruction made it ([item], the one resolving then). */
    class CardLook internal constructor(internal val look: Look, internal val cards: List<ObjectId>, internal val item: arcanum.engine.state.StackItem?)

    /**
     * ZON-144 (problem report PPNPF6): the looks at cards of one library this player made in [event] on the shown [line], by their change
     * ([arcanum.engine.change.Change.Shown.look]), each with whose library it was and whether they were its top cards as they were looked at.
     * ZON-145: and those at face-down permanents, one for each player who controlled some of them then.
     */
    private fun cardLooks(line: List<GameEvent>, event: GameEvent): Map<arcanum.engine.change.Change.Shown, List<CardLook>> {
        val mine = event.engine?.changes.orEmpty().filterIsInstance<arcanum.engine.change.Change.Shown>().filter { it.look && it.to == me }
        if (mine.isEmpty()) return emptyMap()
        val at = line.indexOfFirst { it.id == event.id }
        val before = model.copy()
        if (at >= 0) for (i in line.lastIndex downTo at) before.revert(line[i])
        if (at < 0 || before.stale) {
            remember("looks in ${event.id}: the state before it couldn't be worked out, no panel for ${mine.map { it.ids }}")
            return emptyMap()
        }
        val state = before.engine
        val found = HashMap<arcanum.engine.change.Change.Shown, List<CardLook>>()
        for (change in event.engine?.changes.orEmpty()) {
            if (change is arcanum.engine.change.Change.Shown && change in mine) {
                val owner = state.players.firstOrNull { p -> change.ids.all { it in p.library } }
                val item = state.stack.lastOrNull()?.let { state.stackItems[it] }
                if (owner != null) found[change] = listOf(CardLook(Look(owner.id, arcanum.api.Zone.Library,
                    owner.library.take(change.ids.size).toSet() == change.ids.toSet()), change.ids, item))
                else change.ids.mapNotNull { state.obj(it) }.filter { it.zone == arcanum.api.Zone.Battlefield && it.faceDown }.groupBy { it.heldBy }
                    .map { (holder, looked) -> CardLook(Look(holder, arcanum.api.Zone.Battlefield), looked.map { it.id }, item) }
                    .takeIf { it.isNotEmpty() }?.let { found[change] = it }
            }
            state.apply(change)
        }
        return found
    }

    // ---- Choices from among a group of cards (STK-241..STK-245)

    /**
     * STK-241..STK-245 (owner, 2026-12-06): a choice from among a group of cards found in an event by [choicesIn]: its [choice] (with
     * the answer when the event holds it), the group's [cards] (the cards that could be chosen first), what made it ([source],
     * [sourceName], [item]), whether the event [opened] it (made without asking, or its decision opened there; false: an asked one
     * only answered there), whether this player [seen] every card of the group by the end of the event, and the cards of the group
     * picked at [random] in the event after the choice.
     */
    private data class FoundChoice(val choice: GroupChoice, val cards: List<arcanum.engine.state.CardId>, val source: arcanum.engine.state.CardId?,
        val sourceName: String?, val item: arcanum.engine.state.StackItem?, val opened: Boolean, val seen: Boolean,
        val random: List<arcanum.engine.state.CardId>, val answeredBy: Answered?)

    /** How an asked choice found answered in an event was answered: by the chooser's own tap, or for them ([quick]). */
    private data class Answered(val quick: Boolean, val why: String)

    /** STK-242: the events in which this device answered a question of its player's by itself (Quick, SYS-063), as a point of its
     * own: the panel of a choice from among a group of cards answered so opens for the chooser. */
    private val autoAnswered = LinkedHashSet<String>()

    /** STK-244: the decisions whose answer this player saw in an open choice panel before they dismissed it: the pile move that
     * answer makes then opens no panel of its own (HIS-114), the choice's panel having shown it. */
    private val answersSeen = LinkedHashSet<String>()

    private fun cardsOf(ids: Collection<ObjectId>): List<arcanum.engine.state.CardId> = ids.mapNotNull { (it as? ObjectId.Card)?.card }.distinct()

    /** STK-245: the cards [step] picked at random from among more ("discard a card at random"); a random order of all of them (the
     * rest put on the bottom in a random order) or a shuffle is no pick. */
    private fun randomPicked(step: EngineStep): List<arcanum.engine.state.CardId> {
        val a = step.input as? Input.Answer ?: return emptyList()
        val chosen = (a.answer as? arcanum.engine.decision.Answer.RandomObjects)?.chosen ?: return emptyList()
        val kind = (step.changes.firstNotNullOfOrNull { c ->
            (c as? arcanum.engine.change.Change.PendingSet)?.before?.decision?.takeIf { it.id == a.decision }
        } as? Decision.Random)?.what as? arcanum.engine.decision.RandomKind.Objects ?: return emptyList()
        if (kind.library.isNotEmpty() || chosen.size >= kind.among.size) return emptyList()
        return cardsOf(chosen)
    }

    /** STK-241: the choice from among a group of cards [d] is, or null. */
    private fun groupChoice(d: Decision?): Decision.ChooseObjects? = (d as? Decision.ChooseObjects)?.takeIf { it.among }

    /**
     * STK-241..STK-245 (owner, 2026-12-06): the choices from among a group of cards in [event] on the shown [line], in order: each
     * made without asking ([arcanum.engine.change.GameEvent.ChosenWithoutAsking]), each asked whose decision opened in it, each
     * asked one opened before and answered in it; with the cards picked at random after each, and whether this player may see
     * every card of its group ([FoundChoice.seen]: seen before the event or shown by it).
     */
    private fun choicesIn(event: GameEvent, line: List<GameEvent>): List<FoundChoice> {
        val steps = event.engine?.steps.orEmpty()
        val relevant = steps.any { step -> step.changes.any { c ->
            ((c as? arcanum.engine.change.Change.Happened)?.event is arcanum.engine.change.GameEvent.ChosenWithoutAsking) ||
                (c is arcanum.engine.change.Change.PendingSet && (groupChoice(c.after?.decision) != null || groupChoice(c.before?.decision) != null))
        } }
        if (!relevant) return emptyList()
        val at = line.indexOfFirst { it.id == event.id }
        if (at < 0) return emptyList()
        val before = model.copy()
        for (i in line.lastIndex downTo at) before.revert(line[i])
        val stale = before.stale
        val seen = if (stale) emptySet() else
            before.engine.cardsSeen(Host.visible(before.engine, me)) + Host.revealed(before.engine, event.engine?.changes.orEmpty(), me)
        val state = before.engine
        val randoms = steps.mapIndexedNotNull { i, step -> randomPicked(step).takeIf { it.isNotEmpty() }?.let { i to it } }
        fun randomAfter(i: Int, group: List<arcanum.engine.state.CardId>) = randoms.filter { it.first > i }.flatMap { it.second }.filter { it in group }.distinct()
        val firstInput = steps.indexOfFirst { it.input != null }
        // STK-286: where the cards lie at that moment
        fun placesOf(ids: List<ObjectId>): List<CardPlace> = if (stale) emptyList() else ids.mapNotNull { id ->
            state.obj(id)?.let { o -> CardPlace(o.card, o.zone, o.owner) } }
        val found = ArrayList<FoundChoice>()
        for ((i, step) in steps.withIndex()) {
            // An asked choice answered in this step
            val input = step.input as? Input.Answer
            val answered = input?.let { a -> step.changes.firstNotNullOfOrNull { c ->
                (c as? arcanum.engine.change.Change.PendingSet)?.before?.decision?.takeIf { it.id == a.decision }
            } }?.let(::groupChoice)
            if (answered != null && input != null) {
                val chosen = cardsOf((input.answer as? arcanum.engine.decision.Answer.Objects)?.chosen.orEmpty())
                val how = when {
                    i != firstInput -> Answered(true, "answered in the event after its first input (folded: Quick, SYS-063)")
                    event.author != answered.player.value -> Answered(true, "answered by the other player's device (their Quick, SYS-063)")
                    event.id in autoAnswered -> Answered(true, "answered by this device by itself (Quick, SYS-063)")
                    else -> Answered(false, "the chooser's own answer")
                }
                val opened = found.indexOfFirst { it.choice.decision == answered.id.value && it.choice.chosen == null }
                val group = cardsOf(answered.options + answered.others)
                if (opened >= 0) found[opened] = found[opened].let { f ->
                    f.copy(choice = f.choice.copy(chosen = chosen, quick = how.quick), random = randomAfter(i, group), answeredBy = how)
                }
                else found += FoundChoice(GroupChoice(answered.player, cardsOf(answered.options), answered.text, answered.min, answered.max,
                    chosen, quick = how.quick, decision = answered.id.value, places = placesOf(answered.options + answered.others)), group, (answered.source as? ObjectId.Card)?.card, null,
                    state.stack.lastOrNull()?.let { state.stackItems[it] }, opened = false, seen = group.all { it in seen },
                    random = randomAfter(i, group), answeredBy = how)
            }
            for (c in step.changes) {
                val forced = (c as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.ChosenWithoutAsking
                if (forced != null) {
                    val group = cardsOf(forced.options + forced.others)
                    found += FoundChoice(GroupChoice(forced.player, cardsOf(forced.options), forced.text, forced.chosen.size, forced.chosen.size,
                        cardsOf(forced.chosen), forced = true, places = placesOf(forced.options + forced.others)), group, (c.by?.source as? ObjectId.Card)?.card, c.by?.name,
                        c.by?.item?.let { stackItemOf(it, event, line) } ?: state.stack.lastOrNull()?.let { state.stackItems[it] },
                        opened = true, seen = group.all { it in seen }, random = randomAfter(i, group), answeredBy = null)
                }
                val opening = (c as? arcanum.engine.change.Change.PendingSet)?.takeIf { it.before?.decision?.id != it.after?.decision?.id }
                    ?.after?.decision?.let(::groupChoice)
                if (opening != null) {
                    val group = cardsOf(opening.options + opening.others)
                    found += FoundChoice(GroupChoice(opening.player, cardsOf(opening.options), opening.text, opening.min, opening.max,
                        decision = opening.id.value, places = placesOf(opening.options + opening.others)), group, (opening.source as? ObjectId.Card)?.card, null,
                        state.stack.lastOrNull()?.let { state.stackItems[it] }, opened = true, seen = group.all { it in seen },
                        random = emptyList(), answeredBy = null)
                }
                if (!stale) runCatching { state.apply(c) }
            }
        }
        if (stale) remember("choices in ${event.id}: the state before it couldn't be worked out, nothing counted as seen")
        return found
    }

    /**
     * STK-241..STK-245 (owner, 2026-12-06): the panels [event] opens for this player, in order: its plain reveals ([plain]) with the
     * choices from among a group of cards ([choices]) in the place of the reveals of their cards. The chooser gets their choice's
     * panel when they weren't asked it (made without asking, or answered for them by Quick), never as well as the reveal of its
     * cards (STK-225: their asked choice is their one panel for them); every other player who may see every card of the group gets
     * it in the place of their reveal of those cards, the answer shown once it is made. A move out of a public pile that a choice
     * panel showed as its answer opens no panel of its own (HIS-114). Plain reveals carry the cards picked at random after them.
     */
    private fun choicePanels(event: GameEvent, plain: List<Reveal>, choices: List<FoundChoice>): List<Reveal> {
        val randoms = event.engine?.steps.orEmpty().flatMap(::randomPicked)
        val reveals = plain.map { r -> r.copy(random = randoms.filter { it in r.cards }.distinct()) }.toMutableList()
        if (choices.isEmpty()) return reveals
        val out = ArrayList<Reveal>()
        val placedAt = HashMap<Int, MutableList<Reveal>>()
        val after = ArrayList<Reveal>()
        val answeredHere = HashSet<arcanum.engine.state.CardId>()
        for (c in choices) {
            val group = c.cards.toSet()
            val merged = reveals.withIndex().filter { (_, r) -> r.left == null && r.cards.isNotEmpty() && group.containsAll(r.cards) }
            val mine = event.decidedBy(me, c.choice.chooser)
            val what = "${if (mine) "own" else "${c.choice.chooser.value.take(8)}'s"} choice in ${event.id} from among ${c.cards.map { it.value }} " +
                "(${c.choice.options.size} could be chosen), ${c.choice.how}${c.answeredBy?.let { ": ${it.why}" } ?: ""}"
            fun close() = merged.forEach { reveals[it.index] = it.value.copy(cards = emptyList()) }
            // The resolution redone after an asked choice's answer (D29) shows or reveals its group's cards again: no news to a player
            // who saw them in a panel of the choice (problem found by the e2e flow: a second look panel of the revealed hand)
            if (!c.opened && (mine || c.seen) && merged.isNotEmpty()) {
                close()
                remember("$what: the reveals of its cards again in its answer's event closed: ${merged.map { it.value.cards.map { x -> x.value } }}")
            }
            when {
                // STK-242: answered for the chooser after it was asked (Quick): their panel opens where the answer was made
                mine && !c.opened && c.choice.quick -> Unit
                mine && !c.opened -> { remember("$what: no panel, the chooser answered it in its own panel"); continue }
                mine && (c.choice.forced || c.choice.quick) -> Unit
                // STK-225: the chooser's asked choice is their one panel for its cards
                mine -> { close(); remember("$what: no panel but the choice's own (STK-225); reveals of its cards closed: ${merged.map { it.value.cards.map { x -> x.value } }}"); continue }
                // STK-244: the other players' panel opened where the choice was; an answer only fills it in
                !c.opened -> continue
                !c.seen -> { remember("$what: not every card of the group is this player's to see, no choice panel"); continue }
            }
            close()
            c.choice.chosen?.let { answeredHere += it }
            val base = merged.firstOrNull()?.value
            val panel = Reveal(event.id, base?.by ?: c.choice.chooser, c.cards, base?.source ?: c.source, base?.sourceName ?: c.sourceName,
                left = base?.left, exiled = base?.exiled, item = base?.item ?: c.item, looked = base?.looked, choice = c.choice.copy(merged = base != null),
                random = c.random)
            if (base != null) placedAt.getOrPut(merged.first().index) { ArrayList() } += panel else after += panel
        }
        for ((i, r) in reveals.withIndex()) {
            placedAt[i]?.let { out += it }
            if (r.cards.isEmpty()) continue
            // HIS-114: the move a choice panel showed as its answer opens none of its own
            val shownAnswer = r.left != null && (r.cards.all { it in answeredHere } || answeredHereBefore(r))
            if (shownAnswer) { remember("pile move in ${event.id} of ${r.cards.map { it.value }}: a choice panel showed it as its answer, no panel"); continue }
            out += r
        }
        return out + after
    }

    /** HIS-114, STK-244: whether [r]'s cards leaving a public pile are the answer a choice panel of this player's showed before they
     * dismissed it ([answersSeen]). */
    private fun answeredHereBefore(r: Reveal): Boolean {
        if (answersSeen.isEmpty()) return false
        val line = session.shownView()
        val e = line.lastOrNull { it.id == r.event } ?: return false
        return e.engine?.steps.orEmpty().any { step ->
            val a = step.input as? Input.Answer ?: return@any false
            a.decision.value in answersSeen && cardsOf((a.answer as? arcanum.engine.decision.Answer.Objects)?.chosen.orEmpty()).containsAll(r.cards)
        }
    }

    /** STK-241..STK-245: what a choice panel [r] shows, for the device's record. */
    private fun choiceSaid(r: Reveal): String {
        val c = r.choice ?: return "no choice"
        return "${c.chooser.value.take(8)}'s choice \"${c.text.take(80)}\" by ${r.sourceName ?: r.source?.value?.take(8)} in ${r.event}: " +
            "could be chosen ${c.options.map { it.value }}, other cards ${(r.cards - c.options.toSet()).map { it.value }}, " +
            "chosen ${c.chosen?.map { it.value } ?: "not yet"} (${c.how})" + (if (r.random.isEmpty()) "" else ", at random ${r.random.map { it.value }}") +
            (if (c.chooser == me) ", this player's own" else ", shown to this player as another who may see the cards") +
            (r.exiled?.let { ", in the place of the exile from ${it.owner.value.take(8)}'s library" } ?: r.looked?.let { ", in the place of the look at a hand" }
                ?: if (r.by != c.chooser) ", in the place of ${r.by.value.take(8)}'s reveal" else "")
    }

    /** STK-244: [r] with its choice's answer once a later event brings it (an asked choice shown to another player): the answer and
     * the cards picked at random right after it in that event; [r] itself otherwise. Worked out once per line ([answerKey]). */
    private fun withAnswer(r: Reveal): Reveal {
        val c = r.choice ?: return r
        val decision = c.decision ?: return r
        if (c.chosen != null) return r
        val key = "${session.head}/${session.tip}/${r.key}"
        answerCache[key]?.let { return it }
        val later = (session.after(r.event) ?: session.pending.dropWhile { it.id != r.event }.drop(1)) +
            (if (session.after(r.event) != null) session.pending else emptyList())
        var answered = r
        search@ for (e in later) {
            val steps = e.engine?.steps.orEmpty()
            for ((i, step) in steps.withIndex()) {
                val a = step.input as? Input.Answer ?: continue
                if (a.decision.value != decision) continue
                val chosen = cardsOf((a.answer as? arcanum.engine.decision.Answer.Objects)?.chosen.orEmpty())
                val random = steps.drop(i + 1).flatMap(::randomPicked).filter { it in r.cards }.distinct()
                answered = r.copy(choice = c.copy(chosen = chosen, quick = e.author != c.chooser.value || i != steps.indexOfFirst { it.input != null } ||
                    e.id in autoAnswered), random = random)
                remember("choice panel ${r.key}: the answer came in ${e.id}${if (e in session.buffered) " (received, not shown yet)" else ""}: ${choiceSaid(answered)}")
                break@search
            }
        }
        if (answerCache.size > 16) answerCache.clear()
        answerCache[key] = answered
        return answered
    }

    /** [withAnswer]'s results by line and panel. */
    private val answerCache = HashMap<String, Reveal>()

    // ---- Plays shown (HIS-112)

    /**
     * HIS-112 (owner 2026-11-07, MTG Arena as the reference): a Stack entry put on the Stack in the shown event [event]
     * that this player's table shows large in the middle for a moment before it moves to the Stack: the other player's
     * spells cast, abilities activated and triggers, and this player's own triggers (never their own casts or
     * activations). [by] controls it, [entry] is the engine's object for it on the Stack (the spell's card object, else its
     * Stack item), [kind] how it got there, [card] the spell's card or the ability's source card (null when it has none),
     * [from] the zone a spell was cast from (HIS-112, owner 2026-11-12: it flies in from there; null for an ability, whose
     * source card is where the table shows it).
     * HIS-112 (owner, 2026-11-20): a special action of the other player's ([PlayKind.Special], CR 116.2: unlocking a door,
     * turning a card face up, foretelling, plotting, suspending …) shows the same way, though it never goes on the Stack: then
     * [entry] is the object it was taken from, [card] that object's card and [ability] which special action it was.
     * STK-022 (owner playtest 2026-12-14): an ability with no source at all, one the rules give a player (speed's increase, CR
     * 702.179d; the initiative's, CR 727.2), carries its origin as [ability], which names it ("Speed's ability") when its entry
     * is no longer on the board the play is shown on.
     * While one is open ([show]) the view holds where it is, as at a reveal: the events after it wait and the device makes
     * none of its own; the table ends it ([dismissShow]) when its time is up or the player taps it. Personal: nothing is
     * sent, and the game never waits for it on the other player's phone.
     */
    @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("play") data class PlayShow(override val event: String, val by: PlayerId, val entry: ObjectId, val kind: PlayKind,
        val card: arcanum.engine.state.CardId?, val from: arcanum.api.Zone? = null,
        val ability: arcanum.engine.view.AbilityOrigin? = null, override val made: String = event) : ViewMoment {
        /** Whichever player's event it now is of ([ViewMoment.made]). */
        override fun equals(other: Any?): Boolean = other is PlayShow && made == other.made && by == other.by && entry == other.entry && kind == other.kind &&
            card == other.card && from == other.from && ability == other.ability
        override fun hashCode(): Int = 31 * made.hashCode() + entry.hashCode()
    }

    /**
     * A moment of the shown event [event] that holds this player's view until it is done (HIS-112, HIS-113). [made]: the event it
     * came with, this device's own when the other player's same event has taken its place since ([adoptMoments]). It is still the
     * same moment then, equal to what it was (SYS-134, push review 2026-12-24: the table started a play over, or took a combat's hold for
     * the next one's, once [event] had changed), so what times or draws it just goes on.
     */
    @kotlinx.serialization.Serializable sealed interface ViewMoment { val event: String; val made: String }

    /**
     * HIS-113 (owner, 2026-11-08, 2026-11-25): a combat holds this player's view as a play shown does, for the same time
     * ([showPlays]), whoever's combat it is, live and in catch-up playback: on the damage (each combat damage step that deals
     * any). Declaring attackers holds nothing. The table ends it ([dismissCombatHold]) when its time is up. Personal: nothing is
     * sent, and the game never waits for it.
     * [index]: its place among the combat holds of [event] (from 0): with first strike, one event has two combat damage steps
     * (CR 510.4), and each one's hold is a hold of its own (problem report R37TFU: two equal holds were one to the table, which
     * never timed the second and froze the view on it).
     */
    @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("combat") data class CombatHold(override val event: String, val kind: CombatMoment,
        val index: Int = 0, override val made: String = event) : ViewMoment {
        /** For the log: "Damage 2 in 9f5c7d3f" (its place counted from 1). */
        val label: String get() = "${kind::class.simpleName} ${index + 1} in ${event.take(8)}"
        /** Whichever player's event it now is of ([ViewMoment.made]). */
        override fun equals(other: Any?): Boolean = other is CombatHold && made == other.made && kind == other.kind && index == other.index
        override fun hashCode(): Int = 31 * made.hashCode() + index
    }

    /** What a combat holds the view on (HIS-113). */
    @kotlinx.serialization.Serializable sealed interface CombatMoment {
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("damage") data object Damage : CombatMoment
    }

    /** How a shown play got onto the Stack (HIS-112). */
    @kotlinx.serialization.Serializable sealed interface PlayKind {
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("cast") data object Cast : PlayKind
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("activated") data object Activated : PlayKind
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("triggered") data object Triggered : PlayKind
        /** D6 (owner 2026-11-19): a copy of a spell or ability put on the Stack by something resolving (CR 707.10), shown to every
         * player, flying in from the copier ([PlayShow.card]). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("copied") data object Copied : PlayKind
        /** HIS-112 (owner, 2026-11-20): a special action (CR 116.2), which doesn't use the Stack: it flies back into its own
         * card instead, and the card flashes. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("special") data object Special : PlayKind
    }

    /** "Create a copy of the card with the chosen name" (CR 707.12): the player's device answers the engine's
     * [Decision.NamedCard] of their own with the card from its card records, as it answers the randomness. None until the app
     * gives them: the decision then waits. */
    var namedCards: NamedCards = NamedCards.NONE

    /** The answer to [d], the player's own [Decision.NamedCard], from [namedCards]; null (logged) when they have no such card. */
    private fun namedCard(d: Decision.NamedCard): Input.Answer? {
        val definition = runCatching { namedCards.definition(d.name) }.onFailure { remember("named card ${d.name}: the records failed: $it") }.getOrNull()
        if (definition == null) {
            remember("named card ${d.name}: none in the card records, ${d.kind} ${d.id.value} waits")
            return null
        }
        remember("named card ${d.name}: answered from the card records")
        return Input.Answer(d.id, arcanum.engine.decision.Answer.NamedCard(definition))
    }

    /**
     * HIS-112: whether plays are shown at all (the player's "Show the other player's plays" time is above 0). Off (the
     * default: simulations and the server never show any), the events shown open none; turned off, the open ones close.
     */
    var showPlays: Boolean = false
        set(value) {
            syncReveals()
            field = value
            if (!value) showsOpen.clear()
        }

    /** HIS-112: the play shown now (the oldest moment not done, when it is a play), or null; never while a reveal panel is
     * open (HIS-110 first). */
    val show: PlayShow? get() { syncReveals(); return if (revealsOpen.isNotEmpty()) null else showsOpen.firstOrNull() as? PlayShow }

    /** HIS-113: the combat moment holding the view now (the oldest moment not done, when it is one), or null; never while a
     * reveal panel is open. */
    val combatHold: CombatHold? get() { syncReveals(); return if (revealsOpen.isNotEmpty()) null else showsOpen.firstOrNull() as? CombatHold }

    /** HIS-112: every play not shown to its end yet, oldest first. */
    val openShows: List<PlayShow> get() { syncReveals(); return showsOpen.filterIsInstance<PlayShow>() }

    /** HIS-112, HIS-113: every play shown and combat moment not done yet, oldest first ([show] or [combatHold] the first);
     * none while a reveal panel is open (HIS-110 first). */
    val openMoments: List<ViewMoment> get() { syncReveals(); return if (revealsOpen.isNotEmpty()) emptyList() else showsOpen.toList() }

    /** HIS-112: the event of the last play done ([dismissShow]): playback lets the next event follow it at once (the show
     * took the playback delay's place, HIS-021). */
    var showDone: String? = null
        private set

    /**
     * HIS-112: a play shown is done (its time is up, or the player tapped it): the next one shows, or the view goes on.
     * [which]: that play, while it is still open among the plays shown first, those put on the Stack in the same event as
     * the oldest (owner 2026-11-12: they fly in together and show the first put on the Stack first, HIS-134, though one may end in any order; a play taken back
     * meanwhile is gone already); null: the oldest. True when one ended.
     */
    fun dismissShow(which: PlayShow? = null): Boolean {
        val open = show ?: return false
        val at = if (which == null) 0 else showsOpen.indexOf(which)
        if (at < 0 || showsOpen.subList(0, at).any { it !is PlayShow || it.event != open.event }) return false
        val done = showsOpen.removeAt(at)
        showDone = done.event
        remember("play shown done in ${done.event.take(8)}${if (at > 0) " ($at after the oldest of its event)" else ""}, holds left ${showsOpen.size}")
        return true
    }

    /** HIS-113: the combat moment holding the view now is done (its time is up, or the player tapped the table): the next
     * moment comes, or the view goes on. [which]: only when it is still the one. True when one ended. */
    fun dismissCombatHold(which: CombatHold? = null): Boolean {
        val open = combatHold ?: return false
        if (which != null && which != open) return false
        showsOpen.removeAt(0)
        showDone = open.event
        remember("combat hold done: ${open.label}, holds left ${showsOpen.size}" +
            ((showsOpen.firstOrNull() as? CombatHold)?.let { ", next ${it.label}" } ?: ""))
        return true
    }

    private val showsOpen = ArrayList<ViewMoment>()

    /** Whether a play shown holds the view (HIS-112). */
    private fun showHolds(): Boolean { syncReveals(); return showsOpen.isNotEmpty() }

    /**
     * HIS-095 (§29.2, smoke 2026-11-04): the other player's passes reaching a device that showed everything before them (its
     * live game at the head) show at once instead of playing back: events that are only priority passes (what they led to
     * included, such as a spell resolving), with no table change and nowhere playback would stop before them. Never while
     * catching up, drafting or with the device's own events pending, nor in a turn of this player's that another one controls
     * (TRN-174: an End turn there is only passes). True when it showed any.
     */
    fun showPasses(): Boolean {
        var shown = false
        while (!needsReload && !catchUp && !session.drafting && session.pending.isEmpty() && session.behind && !viewHolds() && controlledNow() == null) {
            val next = session.buffered.first()
            if (!passesOnly(next) || stopAt(next) != null) break
            session.showNext()
            shown = true
        }
        if (shown && !session.behind) pausing = false
        return shown
    }

    private fun passesOnly(event: GameEvent): Boolean {
        val steps = event.engine?.steps ?: return false
        return event.table.isEmpty() && steps.any { it.input != null } && steps.all { it.input == null || it.input is Input.PassPriority }
    }

    /** Plays on at once to the next decision point, never past it (tests and simulations). */
    fun playToStop(): List<GameEvent> {
        catchUp = false
        pausing = false
        return generateSequence { step() }.toList()
    }

    /** The assumed input of [event] where this player's playback stops before it under [mode] (HIS-095: their current
     * response mode, [GameDevice.mode]), else null (§7); while paused ([pausing]) wherever Full control stops (§27); and
     * always at the assumption that took the place of a move of theirs lost in a race ([lateAnswerAt]). */
    private fun stopAt(event: GameEvent, mode: ResponseMode = if (pausing) ResponseMode.FullControl else this.mode,
        /** The state before [event]: the shown one, or one worked out ahead of it ([rest]). */
        s: GameState = model.engine): Input? {
        val step = event.assumed ?: return null
        if (step.assumedBy == me || Acceptance.assumedAbout(step, event, players) != me) return null
        if (remaking.isNotEmpty() && event.id == lateAnswerAt()) return step.input
        // Macros (owner 2026-12-23): the other player's repeat always stops this player at its first point of theirs, where they are
        // told of it, and where a skip or an Undo inside it left them ([holdAt]); its other points stop them as in normal play
        // (an End turn tapped at that very point goes on from it)
        if (event.macro != null && event.author != me.value &&
            (event.macro.first && (endTurn == null || endTurnAt != event.parentId) || holdsAt(event.parentId))) return step.input
        // TRN-017 (owner 2026-11-07): a Resolve chain presses Resolve there: the other player's assumption of that press
        // over the Stack shows (and so is confirmed) instead of stopping
        if (chain && !pausing && step.input is Input.PassPriority && s.stack.isNotEmpty()) return null
        // The stop the player stood at when they changed their mode stays until they answer it ([keptAt])
        if (keeps(event.parentId)) return step.input
        // HIS-058, TRN-057: an End turn passes the player's priority, so the other player's assumption of that pass shows (and
        // so is confirmed) instead of stopping, in every response mode, up to the other player's action that ended it
        // (TRN-168); a pause of the player's still stops
        if (step.input is Input.PassPriority && !(pausing && mode == ResponseMode.FullControl) && endTurnPasses(event, s)) return null
        // HIS-198: after a free undo the device passes nothing for the player where they landed until they act, so the other
        // player's assumption about them made there again stops whatever their mode
        if (holdsAt(event.parentId)) {
            if (heldStopTold != event.id) {
                heldStopTold = event.id
                remember("holding at ${holdAt?.take(8)}: their assumption ${event.id.take(8)} about you (${step.input}) stops whatever your mode (HIS-198)")
            }
            return step.input
        }
        return step.input?.takeIf { NextStop.stopsAt(s, it, me, mode) }
    }

    /** The event whose stop at the undo's point [stopAt] last told the record of (once per event). */
    private var heldStopTold: String? = null

    /** Whether [at] is still a free undo's point ([holdAt]): it, or an event after it with only table-only events between
     * them, on the line or pending (as [keeps] reads [keptAt]). */
    private fun holdsAt(at: String): Boolean {
        val hold = holdAt ?: return false
        if (at == hold) return true
        val after = (session.after(hold) ?: return false) + session.pending
        val upTo = after.indexOfFirst { it.id == at }.takeIf { it >= 0 } ?: return false
        return after.subList(0, upTo + 1).all { e -> e.engine?.steps.orEmpty().none { it.input != null } }
    }

    /** HIS-058, TRN-168: whether the End turn of [s]'s turn passes the player's priority at [event] in playback: going on, or
     * ended by a later event of the other player's not shown yet ([endTurnShown]). */
    private fun endTurnPasses(event: GameEvent, s: GameState): Boolean {
        if (endTurn == s.turn.number) return true
        val (turn, until) = endTurnShown ?: return false
        if (turn != s.turn.number) return false
        val at = session.indexOf(event.id) ?: return false
        val end = session.indexOf(until) ?: return false
        return at < end
    }

    // ---- Where the view comes to rest (TRN-163 to TRN-166)

    /**
     * TRN-163, TRN-164 (owner 2026-11-19): where this player's view comes to rest once what it still waits on is skipped, while
     * playback is behind the head: [at] is the event it would stand at, [model] the state there (a copy) and [status] what the
     * player is offered there: the stop playback would make before the next event ([stopAt]: their response mode, a pause of
     * theirs, a kept stop, the late answer), or at the head their move, the wait for the other player ([point]) or nothing to
     * press ([Wait.Sending]: a step made by itself comes first, TRN-119; the result, [Status.Idle]). Engine thread.
     */
    class Rest(val at: String, val status: Status, val model: GameModel,
        /** TRN-166, TRN-119 (owner 2026-12-04, DE-2): an event shown on the way there opens a reveal panel (HIS-110): the skip
         * stops at it, so the main button shows Skip rather than the press here. */
        val revealOnWay: Boolean = false)

    /**
     * TRN-163, TRN-164: where the view would come to rest ([Rest]) when it isn't the shown point: playback behind the head and
     * not standing at its stop already; null otherwise (and while a take-back is held, a draft or the device's own events are
     * open, in the opening, which is never played back). A reveal on the way isn't foreseen: the skip stops at its panel
     * ([skipToRest]). Worked out anew whenever the shown point or a setting it reads changed, and on from where it was when the line
     * only grew. Inside another player's repeat of a macro only the round shown and the next one are judged: the later ones are alike
     * (CR 733.2a), so what stops this player is foreseen a round ahead (playback itself judges every point).
     */
    fun rest(): Rest? {
        if (!session.behind || needsReload || holding || session.drafting || session.pending.isNotEmpty() || opening || controlledNow() != null) return null
        val repeat = nextOfRepeat()?.macro
        val read = listOf(session.lineStart, settings, mode, pausing, chain, endTurn, endTurnShown, opponentMode, opponentAssume, request, holdAt,
            remaking.size, repeat?.run, repeat?.round)
        val tip = session.tip
        val now = session.indexOf(tip) ?: -1
        val was = restMemo?.takeIf { it.read == read && (it.from == tip || (session.indexOf(it.from) ?: Int.MAX_VALUE) <= now) }
        val ahead = was?.rest?.takeIf { (session.indexOf(it.at) ?: -1) > now }
        if (was != null && was.head == session.head) {
            if (was.from == tip) return was.rest
            // Playback stepping toward the same rest point keeps it (the events up to it and their stops are the same)
            if (ahead != null) { restMemo = RestMemo(was.head, read, ahead, tip); return ahead }
        }
        fun kept(rest: Rest?): Rest? = rest.also { restMemo = RestMemo(session.head, read, it, tip) }
        if (stopAt(session.ahead.first()) != null) return kept(null)
        // The line only grew: the events up to the rest point worked out last are the same (a reveal among them may be shown by now)
        val on = ahead?.takeIf { !it.revealOnWay }
        val m = (on?.model ?: model).copy()
        var at = on?.at ?: tip
        var reveal = false
        for (next in session.events.drop((session.indexOf(at) ?: now) + 1)) {
            val alike = repeat != null && !pausing && next.macro?.run == repeat.run && next.macro.round > repeat.round + 1
            val decision = if (alike) null else stopAt(next, mode, m.engine)
            val stop = if (pausing) stopAt(next, s = m.engine) else decision
            if (stop != null) return kept(Rest(at, Status.Stopped(next, stop, paused = decision == null), m, reveal))
            m.apply(next)
            at = next.id
            // DE-2: a reveal of the other player's on the way (an own one may show nothing new: counted too, the skip then
            // simply goes on)
            if (!reveal) reveal = runCatching { revealsIn(next).any { it.by != me || it.looked != null } }.getOrDefault(false)
        }
        return kept(Rest(at, restAtHead(m), m, reveal))
    }

    /** [rest] worked out last: the head and what else it read ([read]), the rest point, and the shown point it was worked out at ([from]). */
    private class RestMemo(val head: String, val read: List<Any?>, val rest: Rest?, val from: String)
    private var restMemo: RestMemo? = null

    /** TRN-164: what the player is offered at the head reached ahead of the shown point, state [m] (the head's part of [status]). */
    private fun restAtHead(m: GameModel): Status {
        val s = m.engine
        // TRN-119: a step made by itself comes first there (the player's own pass by their mode, an assumption): nothing to press
        // there itself; what waits where those steps land is the landing's ([landing])
        if (Engine.result(s) == null && request == null && m.table.suggestion == null && Attention.of(s) != null &&
            runCatching { makesItself(m, session.head) }.getOrDefault(false)) return Status.Waiting(Wait.Sending)
        return statusAt(m)
    }

    /** TRN-164, TRN-119: what the player is offered at a point ahead of the shown one, state [m], where nothing is made by itself
     * next: the result, an open request or suggestion, their move, or the wait for the other player ([point]). */
    private fun statusAt(m: GameModel): Status {
        val s = m.engine
        if (Engine.result(s) != null) return Status.Idle
        if (request != null) return Status.Waiting(Wait.Request)
        if (m.table.suggestion != null) return Status.Waiting(Wait.Suggestion)
        val who = Attention.of(s) ?: return Status.Idle
        if (who == me || declares(s)) return Status.YourMove
        return when (val point = point(s, m)) {
            is Point.Wait -> Status.Waiting(point.reason, point.offer)
            else -> Status.Waiting(Wait.Sending)
        }
    }

    /**
     * TRN-165 (owner 2026-11-19): the player pressed the main button while their view still waited on something: every play
     * shown and combat hold ends, the catch-up's pause ends, and playback shows at once every event up to where the view comes
     * to rest ([rest]): its next stop, an open reveal (HIS-110: a reveal is never passed unseen, its panel opens) or the head,
     * opening no play shown or combat hold for what it passes. Personal: nothing is sent. Returns what it did, for the log.
     */
    fun skipToRest(): String {
        syncReveals()
        val ended = showsOpen.size
        showsOpen.clear()
        val paused = catchUp && session.behind
        if (!holding) catchUp = false
        var shown = 0
        while (session.behind && !needsReload && !holding && !session.drafting && session.pending.isEmpty() && revealsOpen.isEmpty()) {
            if (stopAt(session.buffered.first()) != null || controlledNow() != null) break
            session.showNext()
            shown++
            // What the skipped events would show (their plays, their combat) isn't shown; their reveals are
            syncReveals()
            showsOpen.clear()
        }
        showResultOks()
        if (!session.behind) { pausing = false; catchUp = false }
        val what = "skipped to rest: $ended view holds ended, ${if (paused) "the catch-up's pause ended, " else ""}$shown events " +
            "shown at once${if (revealsOpen.isNotEmpty()) ", stopped at a reveal" else ""}; ${viewState()}"
        remember(what)
        return what
    }


    // ---- Where the device's own steps land (TRN-119, owner 2026-12-04)

    /**
     * TRN-119, TRN-163, TRN-164 (owner 2026-12-04): where the steps this device would make by itself from a point land: the
     * player's passes by their response mode, an End turn or a Resolve chain going on, automatic answers and assumptions of the
     * other player's passes. [At]: the first point where nothing is made by itself, with what the player is offered there;
     * [Unknown]: the device can't tell in advance (a random result on the way, the information rule holding a step back, the
     * engine refusing one, the game ending, or more than [MAX_LANDING_STEPS] steps).
     */
    sealed interface Landing {
        /** The landing [rest] after [steps] steps made by itself. */
        class At(val rest: Rest, val steps: Int) : Landing
        /** Can't be foreseen, for [why]. */
        class Unknown(val why: String) : Landing
    }

    /**
     * TRN-119: [Landing] from the head ([from] null: the shown point, the model the device stands on, a draft of the player's own
     * action included) or from the rest point [from] ahead of it ([rest], playback behind). Only foreseen: nothing is made or sent,
     * and the device's record is untouched. Worked out once per point (engine thread); each result is logged ([landingSaid]).
     */
    fun landing(from: Rest? = null): Landing {
        val key = if (from == null && !session.drafting) pointKey() else null
        landingMemo?.let { (k, f, was) -> if (from != null && f === from || key != null && k != null && f == null && key.same(k)) return was }
        val start = clock?.invoke()
        landingsWorkedOut++
        val found = if (from != null) foresee(from.model, from.at, behind = true) else foresee(model, session.tip, behind = false)
        if (from != null || key != null) landingMemo = Triple(key, from, found)
        val ms = start?.let { s -> clock?.invoke()?.let { (it - s) / 1_000_000 } }
        landingSaid?.invoke("Landing of the device's own steps from ${if (from != null) "the rest point ${from.at.take(8)}" else
            "${session.tip.take(8)}${if (session.drafting) " (own action's draft)" else ""}"}: " + when (found) {
            is Landing.At -> { val s = found.rest.model.engine
                "${found.steps} steps, lands at turn ${s.turn.number} ${s.turn.step} (stack ${s.stack.size}, priority " +
                    "${s.priority.holder?.value?.take(8)}, decision ${s.pending?.decision?.kind}), ${found.rest.status}" }
            is Landing.Unknown -> "can't be foreseen: ${found.why}"
        } + (ms?.let { ", $it ms" } ?: ""))
        return found
    }

    /** The [landing] worked out last: its point (null when from a rest point or a draft), the rest point it began at, the result. */
    private var landingMemo: Triple<PointKey?, Rest?, Landing>? = null

    /** Tests and measurements: how many landings were worked out anew ([landing]). */
    var landingsWorkedOut: Int = 0
        private set

    /** Tests: the steps a [landing] follows before it says it can't foresee it ([MAX_LANDING_STEPS]). */
    var landingStepCap: Int = MAX_LANDING_STEPS

    /** TRN-119: each [landing] worked out, in words (the host logs it). */
    var landingSaid: ((line: String) -> Unit)? = null

    /** Whether a [landing] is being worked out: what it would remember happened in no game ([remember]). */
    private var simulating = false

    /** [landing] from [start] at [startAt] (a copy is stepped on); [behind]: a rest point ahead of the shown one, where the other
     * player's device's assumption of this player's pass counts too ([assumedByThem], as [makesItself] there). */
    private fun foresee(start: GameModel, startAt: String, behind: Boolean): Landing {
        val m = runCatching { start.copy() }.getOrElse { return Landing.Unknown("the state can't be copied: ${it.message}") }
        var at = startAt
        var chainOn = chain
        // As the device reads it before each step it makes ([make], [act]): once a step assumed the other player's input, the
        // line is tentative, and the information rule judges every later step, the player's own and automatic answers too
        var tentative = tentative()
        // DE-2: a reveal panel the steps on the way would open (the same filter as [rest]'s)
        var reveal = false
        simulating = true
        try {
            for (step in 0 until landingStepCap) {
                fun land(status: Status = statusAt(m)) = Landing.At(Rest(at, status, m, reveal), step)
                val s = m.engine
                if (Engine.result(s) != null) return Landing.Unknown("the game ends")
                if (s.pending?.decision is Decision.Random) return Landing.Unknown("a random result")
                if (chainOn && chainEnds(s, m) != null) chainOn = false
                val who = Attention.of(s) ?: return land()
                var assumed = false
                val mine = who == me || declares(s)
                val input: Input = if (mine) {
                    if (step == 0 && at == session.tip && held()) return land()
                    own(s, m, at, chainOn) ?: (if (behind && assumedByThem(s, m)) Input.PassPriority(me) else null)
                        ?: return land()
                } else when (val point = point(s, m)) {
                    is Point.Automatic -> point.input
                    is Point.Assume -> point.input.also { assumed = true }
                    is Point.Wait -> if (chainOn && point.offer == Offer.AssumeResolves && point.input != null) point.input.also { assumed = true }
                        else return land(if (request != null || m.table.suggestion != null) statusAt(m) else waitShown(point, m))
                }
                // The device's own step at the head it already found the information rule holds back ([decideStep]): it stops there
                if (mine && step == 0 && start === model && reveals["${session.tip}:$input"] != null) return land()
                val before = if (assumed || tentative) informationRule { InformationRule.Before.of(m) } else null
                val builder = EventBuilder(m, LANDING_EVENT, at, me.value)
                try { builder.perform(input, assumedBy = if (assumed) me else null) }
                catch (e: RuntimeException) { return Landing.Unknown("the engine refuses $input: ${e.message}") }
                val held = before?.let { shownBy(it, builder, m) }
                if (held != null) {
                    builder.abandon()
                    return when {
                        // The player's own pass held back: their device stops before it, the player holding priority ([fold])
                        mine -> land()
                        // An assumption held back: the wait with its Assume greyed (TRN-071)
                        assumed -> land(Status.Waiting(Wait.HeldBack(held)))
                        // The other player's one answer held back: left to them, their choice awaited
                        else -> land(Status.Waiting(Wait.Choosing(s.pending?.decision?.source?.takeIf { it in m.visible(me) })))
                    }
                }
                if (!reveal) reveal = runCatching { revealsIn(builder.provisional()).any { it.by != me || it.looked != null } }.getOrDefault(false)
                if (assumed) tentative = true
                at = "$startAt$LANDING_EVENT${step + 1}"
            }
            return Landing.Unknown("more than $landingStepCap steps")
        } catch (e: RuntimeException) {
            return Landing.Unknown("failed: ${e.message}")
        } finally { simulating = false }
    }

    /** Whether what [builder] made on [m] from [before] would show this player something the information rule holds back. */
    private fun shownBy(before: InformationRule.Before, builder: EventBuilder, m: GameModel): Held? = informationRule {
        held(InformationRule.revealing(before, builder.changes, me, m.view(), assumeReveals).isNotEmpty(), before, builder)
    }

    /**
     * TRN-067, TRN-160 (owner 2026-12-05): what the information rule holds back of what [builder] made on [before], with
     * [cards] (it shows a hidden card): a random result while the game's "Reshuffle libraries on branch" is off, any result
     * players see ([InformationRule.holdsRandom]: a branch would give the same one); with it on none (a branch works it out
     * again, HIS-192). Where some outcome of a random result would show a hidden card it counts as showing hidden cards
     * ([InformationRule.otherOutcomes]), with the switch on or off: neither the hold-back nor its words ever tell how a coin
     * will land; too many outcomes to try hold back as a random result (never a reason that isn't so). Null: nothing.
     */
    private fun held(cards: Boolean, before: InformationRule.Before, builder: EventBuilder): Held? {
        val steps = builder.engineSteps
        val outcomes = InformationRule.otherOutcomes(before, steps, me, assumeReveals, outcomeCap)
        val random = outcomes is InformationRule.Outcomes.Unknown || InformationRule.holdsRandom(steps, before.state, me, assumeReveals)
        return Held.of(cards || outcomes is InformationRule.Outcomes.Cards, random)
    }

    /** How many outcomes of one random result the information rule tries at most ([InformationRule.otherOutcomes]; tests lower it). */
    var outcomeCap = InformationRule.OUTCOME_CAP

    /**
     * TRN-071: the status a landing at the other player's wait [point] (state [m]) shows: as [point] at the head, whose Assume is
     * greyed where assuming their pass would show this player a hidden card, or a random result held back ([Wait.HeldBack], [revealing], [held]):
     * probed here on a copy, the pass and the random answers after it.
     */
    private fun waitShown(point: Point.Wait, m: GameModel): Status {
        val pass = point.input
        if (point.offer != Offer.AssumeResolves || pass == null) return Status.Waiting(point.reason, point.offer)
        val shows = runCatching {
            val probe = m.copy()
            val before = informationRule { InformationRule.Before.of(probe) }
            val builder = EventBuilder(probe, LANDING_EVENT, LANDING_EVENT, me.value)
            builder.perform(pass, assumedBy = me)
            builder.answerRandoms()
            shownBy(before, builder, probe)
        }.getOrNull()
        return if (shows != null) Status.Waiting(Wait.HeldBack(shows)) else Status.Waiting(point.reason, point.offer)
    }

    // ---- The device's own steps

    /**
     * Makes the events the device makes by itself at the head (its player's passes by their mode, engine-automatic
     * answers, assumptions), until the game waits for a player or the server, and re-makes table-only events refused as
     * stale. [now]: the time.
     */
    fun advance(now: Long) {
        this.now = now
        macroBudget = MACRO_ROUNDS_PER_ADVANCE
        // HIS-095 (prod report 3UQ9DY): a pause of playback ends once nothing waits to be played back, however the head was
        // reached
        if (pausing && !session.behind) { pausing = false; remember("playback pause ended: nothing left to play back") }
        settleQueuedUndo()
        retryTable()
        redeclare()
        steps()
        // The player's own moves lost in a race, compared where the device's own steps leave them, then what follows them
        if (remake()) steps()
    }

    private fun steps() { repeat(MAX_AUTOMATIC_EVENTS) { if (!automaticStep()) return } }

    private fun automaticStep(): Boolean {
        if (needsReload || holding || session.drafting || session.behind || requestHolds || locked || queuedUndo != null) return false
        // HIS-112: while a play is shown the board stays where it is: the device's own steps (its passes, its assumptions)
        // wait until it is done, so a spell shown isn't resolved under it by this device (the other player's device goes
        // on as ever)
        // Macros (owner 2026-12-06): a repeat going on makes its rounds (view holds don't keep it: its events open none)
        endUntold?.let { tellEnd(it) }
        macroStep()?.let { return it }
        if (showHolds() || insideRepeat() || asking()) return false
        // Nothing to make here was already found at this point (no search again while it lasts)
        val key = pointKey()
        if (key.same(idleAt)) return false
        pointsWorkedOut++
        return decideStep().also { made -> if (!made) idleAt = key }
    }

    /**
     * TRN-063, STK-029 (owner playtest 2026-11-12): whether only a view hold (a play shown or a combat's hold, HIS-112,
     * HIS-113) keeps this player's device from making a step of their own at the head now: their pass by their response
     * mode, an End turn or a Resolve chain going on, an automatic answer. The main button then shows no press meanwhile:
     * the device makes it itself once the hold is done. Worked out once per point while a hold lasts.
     */
    val ownStepHeld: Boolean get() = showHolds() && ownStepComes()

    /**
     * TRN-063, TRN-119 (owner, 2026-11-17): whether the device's next own step at the head ([automaticStep]) is a step of this
     * player's own (their pass by their response mode, an End turn or a Resolve chain going on, an automatic answer), view
     * holds aside: once a hold is done ([ownStepHeld]) or, on the board of the player's own action published before the
     * device's steps after it are made (an Assume's, a Resolve's), at once. The main button shows no press meanwhile.
     */
    val ownStepNext: Boolean get() = ownStepComes()

    /** [ownStepHeld] without the view hold: worked out once per point. */
    private fun ownStepComes(): Boolean {
        if (needsReload || holding || session.drafting || session.behind || requestHolds || locked || queuedUndo != null) return false
        if (run != null) return true
        if (insideRepeat() || asking()) return false
        val key = pointKey()
        stepHeldAt?.let { (at, held) -> if (key.same(at)) return held }
        val s = model.engine
        val held = Engine.result(s) == null && Attention.of(s).let { who -> who != null && (who == me || declares(s)) } &&
            !held() && ownAt(s, key)?.let { input -> reveals["${session.tip}:$input"] == null } == true
        stepHeldAt = key to held
        return held
    }

    /** [own] at the head's point [key], worked out once there: [ownStepComes] and the step made there next ([decideStep]) ask
     * the same (the engine work count, EngineWorkCountTest: the second search it cost). */
    private fun ownAt(s: GameState, key: PointKey = pointKey()): Input? {
        ownFound?.let { (at, input) -> if (key.same(at)) return input }
        return own(s).also { ownFound = key to it }
    }

    /** [own] at its point, worked out last ([ownAt]). */
    private var ownFound: Pair<PointKey, Input?>? = null

    /** [ownStepComes] at its point, worked out last. */
    private var stepHeldAt: Pair<PointKey, Boolean>? = null

    /**
     * TRN-063, STK-029, SYS-025 (owner, 2026-11-16): at the player's own action's performed point ([act]'s performed: its
     * event still open), whether the first thing folded into it next ([fold]) is a pass of theirs: by their response mode,
     * an End turn going on, or one they can't avoid. The action's own board, shown there before that pass is made, then
     * holds no press on the main button (it said "Resolve" for a few ms before the device passed by itself). The pass check
     * it may need is the one [fold] reads right after (kept with the state); after the player's own spell or ability their
     * mode's pass needs none.
     */
    fun ownPassFollows(): Boolean {
        val s = model.engine
        if (Engine.result(s) != null || s.pending?.decision != null) return false
        val holder = s.priority.holder ?: return false
        if (Host.decider(s, holder) != me || asksAbout(session.drafted)) return false
        if (endTurn == s.turn.number) return true
        val check by lazy { model.passCheck(holder) }
        return (Stops.passes(mode, s, holder) { check.ownSkipOn } && !actedInStep(s, holder)) ||
            (check.asSet && !Stops.stop(s, holder))
    }

    /**
     * STK-261, SYS-025 (problem report 6NTXY5): at the player's own action's performed point ([act]'s performed: its event
     * still open), what answers the player's own open question first among what is folded into it next ([fold]), in words:
     * their early answer (I-D33), their remembered answer (Autoplay) or, on Quick, its only answer; null when they answer it
     * themselves, or no question of theirs is open. The action's own board, shown there before that answer is made, then opens
     * no panel for it (a remembered order of triggers flashed open for 30–81 ms after a land play). The judgements are the ones
     * [fold] makes right after, said once in the device's record.
     */
    fun ownAnswerFollows(): String? {
        val s = model.engine
        if (Engine.result(s) != null) return null
        val d = s.pending?.decision ?: return null
        if (d is Decision.Random || d is Decision.NamedCard || Host.decider(s, d.player) != me) return null
        return when {
            WhoActs.automaticAnswer(model, d) != null -> "their early answer"
            ownAutoplay(model, d) != null -> "their remembered answer (Autoplay)"
            oneAnswer(s, d) != null -> "its only answer (Quick)"
            else -> null
        }
    }

    /** [automaticStep] worked out: whether the device made its own step at the head. */
    private fun decideStep(): Boolean {
        val s = model.engine
        if (Engine.result(s) != null) return false
        if (chain) chainEnds(s)?.let(::endChain)
        val who = Attention.of(s) ?: return false
        if (who == me || declares(s)) {
            if (held()) return false
            val input = ownAt(s) ?: return false
            if (reveals["${session.tip}:$input"] != null) { endChain("press would show hidden cards or a random result held back"); return false }
            if (input is Input.PassPriority && Stops.stop(s, input.player) && endTurn != s.turn.number) ownMainPass?.invoke("by itself")
            // Spec rule 6 (owner 2026-11-06): the device's own pass is exactly a press of Resolve or the step arrow
            return (act(input, emptyList(), { null }, null, automatic = true) is Acted.Sent).also { made ->
                if (!made) endChain("press not made")
                // STK-242: an answer the device gave by itself, so a choice from among a group of cards answered so opens its panel
                else if (input is Input.Answer) {
                    autoAnswered += session.tip
                    if (autoAnswered.size > 64) autoAnswered.remove(autoAnswered.first())
                }
            }
        }
        return when (val point = point(s)) {
            is Point.Automatic -> {
                if (s.pending?.decision?.let { Host.decider(s, it.player) } == opponent)
                    remember("answering ${opponent.value.take(8)}'s one-answer question for them (their Quick, SYS-063): ${point.input}")
                make(point.input, assumed = false) is Acted.Sent
            }
            // ... and its assumption exactly a press of Assume
            is Point.Assume -> assumed(point.input) is Acted.Sent
            // TRN-017, TRN-070: a Resolve chain presses the wait's Assume; a wait without it (greyed: the information rule,
            // TRN-071; or the other player's own decision) ends the chain
            is Point.Wait -> if (chain && point.offer == Offer.AssumeResolves && point.input != null) assumed(point.input) is Acted.Sent
                else { if (chain) endChain("wait ${point.reason}"); false }
        }
    }

    /**
     * TRN-017, STK-029, TRN-070 (owner 2026-11-07): the hold of Resolve, or of a Stack wait's Assume, pressed as its tap
     * when the other player's real inputs this device had received were [since] ([opponentInputs]): the Resolve chain
     * begins ([chain]), unless their input arrived meanwhile or the Stack is empty. Whether it began.
     */
    fun startChain(since: Int): Boolean {
        if (since != opponentInputs || needsReload || model.engine.stack.isEmpty()) return false
        endSkip("you pressed Resolve")
        chain = true
        holdAt = null
        remember("chain")
        return true
    }

    /** Ends a Resolve chain going on, for [why] (the device's record). */
    fun endChain(why: String) {
        if (!chain) return
        chain = false
        remember("chain ends: $why")
    }

    /** Why a Resolve chain going on ends on [s] at the head, or null: the Stack empty, a decision of the player's (not
     * answered by the engine itself), or the other player's reveal panel open (HIS-110). */
    private fun chainEnds(s: GameState, m: GameModel = model): String? {
        if (s.stack.isEmpty()) return "stack empty"
        if (reveal != null) return "reveal"
        val d = s.pending?.decision
        if (d != null && d !is Decision.Random && Host.decider(s, d.player) == me && WhoActs.automaticAnswer(m, d) == null &&
            ownAutoplay(m, d) == null) return "decision"
        return null
    }

    /** Ends the turn for this player (TRN-057): their device passes their priority until the turn ends, declaring no
     * attackers, or until the other player does anything but pass in it ([endTurnInterrupted], TRN-168); the
     * other player's points are assumed, automatic or waited for as usual. */
    fun endTurn(now: Long) {
        endChain("end turn")
        endSkip("you ended your turn")
        goesOnFrom("End turn")
        stopRun(MacroCause.Acted(me))
        endTurn = model.engine.turn.number
        endTurnAt = session.tip
        endTurnFirst = null
        endTurnShown = null
        endTurnMade = true
        holdAt = null
        endTurnSaid?.invoke("begins at ${session.tip.take(8)} (turn ${model.engine.turn.number} ${model.engine.turn.step}): the device passes the player's priority until the turn ends")
        advance(now)
        endTurnMade = false
    }

    /**
     * HIS-097, HIS-084: the main line changed after [at] (a branch there, a rewind to it). An End turn going on was taken
     * back with it when the point it was tapped at is gone or is [at] itself, or its own first event is gone: it ends, so
     * the device passes nothing more for it on the new line (before, it carried the new line to the end of the turn by
     * itself, with the player's later actions "taken back"). A change after its start leaves it going on, as live, unless
     * it is the other player's spell or ability ([endTurnInterrupted], TRN-168: that ends it, live or as a branch).
     */
    private fun endTurnTakenBack(at: String) {
        if (endTurn == null) return
        fun gone(id: String) = !session.knows(id) && session.pending.none { it.id == id }
        val tapped = endTurnAt
        if (tapped != null && !gone(tapped) && tapped != at && endTurnFirst?.let(::gone) != true) {
            endTurnSaid?.invoke("goes on (turn $endTurn): the line changed after ${at.take(8)}, after its start at ${tapped.take(8)}")
            return
        }
        endTurnSaid?.invoke("taken back (turn $endTurn): the line changed after ${at.take(8)}, tapped at ${tapped?.take(8)}")
        endTurn = null; endTurnAt = null; endTurnFirst = null
    }

    /**
     * TRN-168, CR 733.2b, CR 733.2c (owner problem report UJP7DE; owner 2026-11-27): the other player's real [event] did
     * anything but pass at their priority in the turn of an End turn going on, whoever's turn it is: cast a spell, activated
     * an ability (mana abilities and special actions included), played a land, or declared attackers (then the player
     * blocks and gets their priority as usual). They shortened the shortcut there, so it is over and the player answers it
     * themselves (before, the device passed their priority over that spell, and over it again each time it was taken back
     * and cast anew, so they could never respond). Their passes, an attack with nothing, and their answers inside what was
     * already going on leave it.
     */
    private fun endTurnInterrupted(event: GameEvent) {
        val turn = endTurn ?: return
        val acted = event.engine?.steps.orEmpty().mapNotNull { it.input }.firstOrNull { input ->
            when (input) {
                is Input.Cast -> input.player == opponent
                is Input.Activate -> input.player == opponent
                is Input.PlayLand -> input.player == opponent
                is Input.DeclareAttackers -> input.player == opponent && input.attacks.isNotEmpty()
                else -> false
            }
        } ?: return
        endTurn = null; endTurnAt = null; endTurnFirst = null; endTurnShown = turn to event.id
        val what = when (acted) {
            is Input.Cast -> "cast ${acted.card}"
            is Input.Activate -> "activated ${acted.source}"
            is Input.PlayLand -> "played the land ${acted.card}"
            else -> "attacked with ${(acted as Input.DeclareAttackers).attacks.map { it.attacker }}"
        }
        remember("End turn of turn $turn ends: ${opponent.value.take(8)} $what in ${event.id}" +
            if (session.behind) "; playback behind it still passes for the player before it" else "")
        // An End turn of an earlier turn passes nothing any more: only that one's end is news for the log
        if (turn == model.engine.turn.number)
            endTurnSaid?.invoke("ends: the other player $what in ${event.id.take(8)} (turn $turn): the player answers it themselves")
    }

    /** The End turn's first event among [dropped] (the server took another event first; it goes on as SYS-076 says): no
     * longer its first event. */
    private fun endTurnDropped(dropped: List<GameEvent>) {
        if (endTurnFirst != null && dropped.any { it.id == endTurnFirst }) endTurnFirst = null
    }

    /** The player's own input the device makes at the head by itself, or null (§6, §7). [m]: the state there (the shown
     * one, else the main line's head while playback is behind it, [settledAtHead]), [at] the event it is at. */
    private fun own(s: GameState, m: GameModel = model, at: String = session.tip, chainOn: Boolean = chain): Input? {
        val d = s.pending?.decision
        if (d != null) {
            if (d is Decision.Random || Host.decider(s, d.player) != me) return null
            if (d is Decision.NamedCard) return namedCard(d)
            return WhoActs.automaticAnswer(m, d) ?: (ownAutoplay(m, d) ?: oneAnswer(s, d, m))?.takeIf { !keeps(at) }
        }
        val holder = s.priority.holder
        if (holder != null) {
            // An End turn going on passes whatever they could do: no search of their options
            if (endTurn == s.turn.number) return Input.PassPriority(holder)
            // TRN-017: so does a Resolve chain, over the Stack ([chainEnds] ends it once the Stack is empty)
            if (chainOn) return Input.PassPriority(holder)
            // The stop they stood at when they changed their mode waits for their answer ([keptAt])
            if (keeps(at)) return null
            // One search of the player's options answers both (the engine's own pass and their mode's)
            val check = m.passCheck(holder)
            if (check.asSet && !Stops.stop(s, holder)) return Input.PassPriority(holder)
            if (!modePasses(s, holder, check)) return null
            // STK-213 (owner 2026-11-19, item dea2ae3ac4): after their own cast or activation in this step, the device passes
            // for them only over what they put on top of the Stack; once it has resolved, their next pass here is their press
            return Input.PassPriority(holder).takeIf { !actedInStep(s, holder) }
        }
        if (endTurn == s.turn.number && decides(s, s.turn.active))
            return Engine.options(s, s.turn.active, m.keptView(), EnginePreferences.of(s)).firstOrNull { it is Input.DeclareAttackers && it.attacks.isEmpty() }
        return null
    }

    /** Under Auto-skip, the only answer to [d] (§2). The order of triggers only when every order ends the same (STK-185, owner
     * 2026-12-23: [TriggerOrders]). Never a selection up to a total (CR 701.59a): the engine lists a working sample of them, and
     * which cards go is theirs to confirm. SYS-209: a mana payment of several ways only with Autotap on (its suggestion). */
    private fun oneAnswer(s: GameState, d: Decision, m: GameModel = model): Input? =
        if (mode != ResponseMode.AutoSkip) null else quickJudged(m, d, "the player's own", autotap = settings.autotap)

    /**
     * SYS-063, item a819b9ffdd (owner 2026-11-19): the only answer to the other player's [d] on [m] while their response mode is
     * Quick ([opponentMode]): this device answers it for them as their own Quick would, the cards only they see judged too
     * (held, never shown), so their wait goes; null otherwise. On a tentative line the information rule still holds: an answer
     * whose outcome would show this player a card it holds back (a discarded card, unless the game allows hands, LOB-135) is
     * refused once ([make]: remembered) and left to their own device.
     */
    private fun theirOneAnswer(d: Decision, m: GameModel = model): Input.Answer? {
        if (theirMode(m.engine) != ResponseMode.AutoSkip || Host.decider(m.engine, d.player) != opponent) return null
        return quickJudged(m, d, "the other player's")
    }

    /**
     * [WhoActs.quickJudged] of [whose] decision [d] on [m], said once per judgement in the device's record and to [quickAnswers]
     * (problem report DH9MW5: whether Quick answers a choice by itself, and why).
     */
    private fun quickJudged(m: GameModel, d: Decision, whose: String, autotap: Boolean = false): Input.Answer? {
        val judged = WhoActs.quickJudged(m, d, autotap)
        if (simulating) return judged.answer
        val line = "Quick ${if (judged.answer != null) "answers" else "leaves"} $whose ${d.kind} ${d.id.value}: ${judged.why}" +
            (judged.answer?.let { " (${it.answer})" } ?: "")
        if (line != quickSaid) {
            quickSaid = line
            remember(line)
            quickAnswers?.invoke(line)
        }
        return judged.answer
    }

    /** The judgement [quickJudged] said last. */
    private var quickSaid: String? = null

    /** The players on Quick as this device knows (itself, and the other player's [opponentMode]): any device may answer their
     * one-answer questions (SYS-063). */
    private fun quickPlayers(): Set<PlayerId> = setOfNotNull(me.takeIf { mode == ResponseMode.AutoSkip },
        opponent.takeIf { opponentMode == ResponseMode.AutoSkip })

    /** Each player's autoplay as this device counts it (owner 2026-12-06: none of a player in Control, SYS-071): its own
     * [PlaySettings.autoplay] and [opponentAutoplay]. */
    private fun autoplayPlayers(): Map<PlayerId, Autoplay> =
        Autoplays.counted(mapOf(me to (mode to settings.autoplay), opponent to (opponentMode to opponentAutoplay)))

    /** Autoplay (owner 2026-12-06): the player's own remembered answer to their [d] on [m], or null (none, or in Control). */
    private fun ownAutoplay(m: GameModel, d: Decision): Input.Answer? = autoplayed(m, d, me, mode, settings.autoplay, "the player's own")

    /** Autoplay (owner 2026-12-06): the other player's remembered answer to their [d] on [m], which this device gives for them
     * (their own answer, as the device running the step), or null (none, or they are in Control). */
    private fun theirAutoplay(d: Decision, m: GameModel = model): Input.Answer? {
        if (Host.decider(m.engine, d.player) != opponent) return null
        return autoplayed(m, d, opponent, theirMode(m.engine), opponentAutoplay, "the other player's")
    }

    /** [Autoplays.answer] of [player]'s [autoplay] for [d] on [m] (none in Control), said once per judgement in the device's
     * record and to [autoplayAnswers]: what was remembered and which question it answered, or why it stays unused. */
    private fun autoplayed(m: GameModel, d: Decision, player: PlayerId, mode: ResponseMode, autoplay: Autoplay, whose: String): Input.Answer? {
        if (d.player != player || (d !is Decision.May && d !is Decision.OrderTriggers) || autoplay.isEmpty) return null
        val found = Autoplays.answer(m, d, autoplay)
        if (found != null && mode == ResponseMode.FullControl) {
            if (!simulating) autoplaySaid("Autoplay leaves $whose ${d.kind} ${d.id.value} to them: Control asks (remembered ${Autoplays.describe(found.second)})")
            return null
        }
        if (found == null) return null
        // Problem report YHQ8WZ: where it was answered (the shown point or a board ahead of it, the turn and step)
        if (!simulating) autoplaySaid("Autoplay ${if (player == me) "answers" else "assumes"} $whose ${d.kind} ${d.id.value} on ${me.value.take(8)}'s device with ${found.first.answer}: " +
            "remembered ${Autoplays.describe(found.second)}; on turn ${m.engine.turn.number} ${m.engine.turn.step} (stack ${m.engine.stack.size}), " +
            if (m === model) "the shown point ${session.tip.take(8)}" else "a board ahead of the shown ${session.tip.take(8)}")
        return found.first
    }

    /** The judgement [autoplaySaid] said last. */
    private var autoplayLine: String? = null

    private fun autoplaySaid(line: String) {
        if (line == autoplayLine) return
        autoplayLine = line
        remember(line)
        autoplayAnswers?.invoke(line)
    }

    /**
     * STK-213 (owner 2026-11-19, item dea2ae3ac4): whether [player] cast a spell or activated an ability in the current step on
     * the line up to the tip ([actedInStep] of the companion), while nothing of theirs is on top of the Stack ([s]): then
     * their mode passes nothing for them in this step (a second trick after a pump), neither on their own device nor as the
     * other player's device assumes their pass by it; with their own spell or ability on top their device still passes it
     * on to the other player as before (TRN-119). An End turn or a Resolve chain still passes. Steps where they did nothing
     * are passed by their mode as before.
     */
    private fun actedInStep(s: GameState, player: PlayerId, building: EventBuilder? = null): Boolean {
        val top = s.stack.lastOrNull()
        if (top != null && StackControl.of(s, top) == player) return false
        return actedInStep(session.events + session.pending, player, building?.engineSteps.orEmpty(), player.value.takeIf { building != null && decides(s, player) })
    }

    /** Whether this player's device passes for [player] (theirs to decide) on [s] by their mode (§2, [Stops.passes]: never
     * at their own main phases, owner smoke 2026-11-04, STK-036) or an End turn. */
    private fun modePasses(s: GameState, player: PlayerId, check: arcanum.engine.PassCheck? = null): Boolean {
        if (endTurn == s.turn.number) return true
        return Stops.passes(mode, s, player) { check?.ownSkipOn ?: NextStop.passesWithOwnCards(s, player) }
    }

    /** What the device does at the other player's point (§4). */
    private sealed interface Point {
        data class Automatic(val input: Input) : Point
        data class Assume(val input: Input) : Point
        data class Wait(val reason: GameDevice.Wait, val offer: Offer? = null, val input: Input? = null) : Point
    }

    /** The point the wait for blocks chosen for this player (CMB-108) was last said at in the device's record. */
    private var blocksWaitSaid: String? = null

    /** [m]: the state at the point (the shown one, else the main line's head while playback is behind it, [settledAtHead]: there
     * the information rule's probe, which works at the tip, isn't made). */
    private fun point(s: GameState, m: GameModel = model): Point {
        // TRN-174: in a turn of this player's that another one controls their device makes nothing, not even what nobody decides
        s.control?.takeIf { it.player == me }?.let { return Point.Wait(Wait.Controlled(it.combatOnly)) }
        val d = s.pending?.decision
        if (d != null) {
            if (d !is Decision.Random) WhoActs.automaticAnswer(m, d)?.let { return Point.Automatic(it) }
            // Autoplay (owner 2026-12-06): their remembered answer, assumed for them while they aren't in Control (an assumption,
            // so their playback in Control stops there and may branch, HIS-095), unless it would show what the information rule
            // holds back
            if (d !is Decision.Random) theirAutoplay(d, m)?.takeIf { assumable(it, m) && (m !== model || revealing(it) == null) }
                ?.let { return Point.Assume(it) }
            // SYS-063 (owner 2026-11-19): their one-answer question while they are on Quick
            if (d !is Decision.Random) theirOneAnswer(d, m)?.takeIf { m !== model || reveals["${session.tip}:$it"] == null }
                ?.let { return Point.Automatic(it) }
            // TRN-027, HIS-096 (owner, 2026-11-15): the other player's opening keep is assumed only by a press of Premove turn 1
            // (never by the phone itself), once this player's own opening is done
            Reapply.assumedKeep(s, me)?.let { keep -> return Point.Wait(Wait.Keep, Offer.AssumeKeep.takeIf { assumable(keep, m) }, keep) }
            if (Engine.options(s, d.player, m.keptView(), EnginePreferences.of(s)).any { keep(it) }) return Point.Wait(Wait.Keep)
            return Point.Wait(Wait.Choosing(d.source?.takeIf { it in m.visible(me) }))
        }
        val holder = s.priority.holder
        if (holder != null) {
            if (Stops.forcedPass(m, holder)) return Point.Automatic(Input.PassPriority(holder))
            val pass = Input.PassPriority(holder)
            if (Stops.stop(s, holder) || !assumable(pass, m)) return Point.Wait(Wait.TheirTurn)
            if (m === model) revealing(pass)?.let { return Point.Wait(Wait.HeldBack(it)) }
            // HIS-096 (owner, 2026-11-05): never the other player's presence
            if (assumesAtOnce(s, holder, m)) return Point.Assume(pass)
            val top = s.stack.lastOrNull()
            val reason = if (top != null) Wait.Respond(top) else Wait.MayAct(s.turn.step)
            return Point.Wait(reason, Offer.AssumeResolves, pass)
        }
        // CMB-108: they choose this player's blocks: theirs to make, nothing to assume
        Attention.blocksChosenFor(s, me)?.let { chooser ->
            if (m === model && blocksWaitSaid != session.tip) {
                blocksWaitSaid = session.tip
                remember("blocks of ${me.value.take(8)} on turn ${s.turn.number} are ${chooser.value.take(8)}'s to choose: waiting for them")
            }
            return Point.Wait(Wait.YourBlocks)
        }
        val blocks = Engine.options(s, opponent, m.keptView(), EnginePreferences.of(s)).filterIsInstance<Input.DeclareBlockers>()
        if (blocks.isNotEmpty()) {
            val none = Input.DeclareBlockers(opponent, emptyList())
            if (!assumable(none, m)) return Point.Wait(Wait.Blockers)
            // CMB-040: assumed only from the Assume blockers screen the player opens
            return Point.Wait(Wait.Blockers, Offer.AssumeBlockers, none)
        }
        return Point.Wait(Wait.TheirTurn)
    }

    /**
     * HIS-096 (owner 2026-11-06, 2026-11-07): whether [holder]'s pass on [s] (their priority, not at their own main phase)
     * is assumed at once. Always where [holder]'s own response mode would pass it ([opponentMode]: their Quick judged on
     * their real hand, information they give out by choosing Quick); at a point this player began ([pointOwner] on the
     * line up to the head), also where this player's Assume setting assumes it ([settingAssumes]). At a point [holder]
     * began, the setting doesn't count: where their mode stops, the device waits for them.
     */
    private fun assumesAtOnce(s: GameState, holder: PlayerId, m: GameModel = model): Boolean {
        if (Stops.passes(theirMode(s), s, holder) { m.passCheck(holder).ownSkipOn } && !actedInStep(s, holder)) return true
        if (pointOwner(session.events + session.pending, s) != me) return false
        return settingAssumes(settings.assume, s, holder, me) { noMana(s, holder, m) }
    }

    /** Whether [holder] has no mana on [s] as this player's table shows it: nothing in their mana pool and nothing they
     * could activate (no untapped mana source, mana abilities being activations too, and no other ability usable now).
     * The cards in their hand are hidden and don't count. */
    private fun noMana(s: GameState, holder: PlayerId, m: GameModel = model): Boolean =
        s.player(holder).manaPool.isEmpty() && Engine.options(s, holder, m.keptView(), EnginePreferences.of(s)).none { it is Input.Activate }

    private fun keep(input: Input): Boolean = when (input) {
        is Input.SetupAnswer -> input.player == opponent && input.answer == arcanum.engine.decision.Answer.Option("Keep")
        is Input.Answer -> input.answer == arcanum.engine.decision.Answer.Option("Keep")
        else -> false
    }

    /** Whether this player may assume [input] of the other player's here (§3: the server's own rules). */
    private fun assumable(input: Input, m: GameModel = model): Boolean =
        try { WhoActs.kind(m, input, me, assumed = true, autoplay = autoplayPlayers()) is WhoActs.Kind.Assumed } catch (_: Refusal) { false }

    /** What assuming [input] at the tip would show this player that the information rule holds back (§5), or null: its
     * whole outcome, up to the next decision. Worked out once per point (the probe is taken back). */
    private fun revealing(input: Input): Held? {
        val key = "${session.tip}:$input"
        if (key in reveals) return reveals[key]
        if (reveals.size > MAX_PROBES) reveals.clear()
        val shows = informationRule {
            val before = InformationRule.Before.of(model)
            val builder = open()
            try {
                builder.perform(input, assumedBy = me)
                builder.answerRandoms()
                fold(builder, own = false)
                shows(before, builder)
            } catch (_: RuntimeException) {
                null
            } finally {
                session.abandon()
            }
        }
        reveals[key] = shows
        return shows
    }

    // ---- The player's actions

    /**
     * The player's own [input] (and [follow]'s further inputs of their flow, then [table] changes) as one acting point:
     * at the head, or at a decision stop: there the same input as assumed confirms it ([Acceptance.confirms], the server's
     * rule) and what [follow] gives after it is the player's next action, made after the confirmed event (at the head, or
     * at the next assumption about them: confirming or branching it in turn); any other input branches with a new line.
     * A concession at any time (behind the head: a branch, §11).
     *
     * [performed] (SYS-025): called once the player's inputs are made at the head, before what follows by itself is folded
     * in, when what is made so far shows this player nothing the information rule holds back: the model already shows
     * the action, so a host may show it before the event is finished. The player's own passes that follow stop before
     * one that would show a hidden card (the player then holds priority, as their device's own steps do, §5), so after
     * it only what the engine does by itself (a forced pass, an automatic answer) showing a hidden card, or an engine
     * failure, refuses the action (problem report N7FU6Y).
     */
    fun act(input: Input, table: List<TableChange> = emptyList(), performed: (() -> Unit)? = null,
        follow: (GameModel) -> Input? = { null }): Acted = act(input, table, follow, null, performed).also { refusedHere("act", it, input) }

    /** The record says why the player's own action was refused here, what it was and what was open (report DH3QX6). */
    private fun refusedHere(what: String, acted: Acted, input: Input?) {
        if (acted !is Acted.Refused) return
        remember("$what refused: ${acted.reason}")
        remember("$what refused at ${where()}, open ${openDecision()}, input $input")
    }

    /** The open decision in a word and its id, with the cards a choice of objects offers, for the record. */
    private fun openDecision(): String = model.engine.pending?.decision?.let { d ->
        "${d.kind} ${d.id.value}" + ((d as? arcanum.engine.decision.Decision.ChooseObjects)?.options?.let { " $it" } ?: "")
    } ?: "none"

    /** An undo request for the record: by whom, to where; never the player's message, which may hold anything. */
    private fun asked(r: EngineRewindRequest?) = r?.let { "by ${it.by} to ${it.target}" } ?: "none"

    /** Where the device's line stands, in short ids, for the record's lines about going back. */
    private fun where() = "tip ${session.tip.take(8)}, head ${session.head.take(8)}, local ${session.localHead.take(8)}, " +
        "pending ${session.pending.size}, line ${model.table.line.number}/$lines"

    /** [automatic]: the device's own pass or answer for the player (§6), made exactly as their press is (spec rule 6, owner
     * 2026-11-06); only who made it differs: its loss in a race goes quietly (SYS-012) and Undo goes back past it. */
    private fun act(input: Input, table: List<TableChange>, follow: (GameModel) -> Input?, replay: ArrayDeque<Input>?,
        performed: (() -> Unit)? = null, automatic: Boolean = false): Acted {
        if (!automatic) { endChain("own action"); endSkip("you acted") }
        refusal(input)?.let { return Acted.Refused(it) }
        if (!automatic) stopRun(MacroCause.Acted(me))
        if (!session.behind) return make(input, assumed = false, follow = follow, table = table, player = !automatic, performed = performed)
        val stop = status as? Status.Stopped
        // An answer of the player's own ends a pause (§27): playback goes on by their mode after it
        pausing = false
        if (stop != null && Acceptance.confirms(input, stop.assumed)) return confirmThen(input, table, follow, replay)
        if (stop == null && input !is Input.Concede) return Acted.Refused("playback")
        // HIS-115: another opening answer at the other player's assumed keep re-applies their line on it: on the same line
        if (stop != null && input !is Input.Concede && Reapply.opening(stop.event, model.engine)) {
            remember("opening answer $input at the assumed ${stop.assumed}: re-applies their line")
            return make(input, assumed = false, follow = follow, table = table, player = true, reapplies = true)
        }
        return make(input, assumed = false, follow = follow, table = table, newLine = lines + 1, player = true)
    }

    /** Confirms the assumption at the stop with [input], then makes what [follow] gives next and [table] (I-D56 §8:
     * "a confirmation followed by new input"). [replay]: [follow]'s queue, when it replays a draft's inputs (the confirmed
     * event's own automatic answers are skipped in it). A declaration's end of its staging among [table] is made at the
     * head after the confirmation ([endStaging]). */
    private fun confirmThen(input: Input, table: List<TableChange>, follow: (GameModel) -> Input?, replay: ArrayDeque<Input>?): Acted {
        val event = session.buffered.first()
        confirm(input)
        if (replay != null) for (folded in event.engine?.steps.orEmpty().drop(1).mapNotNull { it.input })
            if (replay.firstOrNull() == folded) replay.removeAt(0)
        var acted: Acted = Acted.Confirmed
        val next = follow(model)
        if (next != null) acted = goOn(next, follow, replay)
        val (ends, rest) = table.partition(::endsStaging)
        if (rest.isNotEmpty() && acted !is Acted.Refused) {
            val target = if (session.behind) session.headModel() else model
            val again = rebase(target, rest) ?: return Acted.Refused("inapplicable")
            this.table(again).let { if (acted == Acted.Confirmed) acted = it }
        }
        if (ends.isNotEmpty() && acted !is Acted.Refused) endStaging(ends)
        return acted
    }

    /** Whether [change] ends the attack or block staging (a declaration's, I-D54 §8). */
    private fun endsStaging(change: TableChange): Boolean =
        change is TableChange.AttackDraft && change.after == null || change is TableChange.BlockDraft && change.after == null

    /**
     * Follow-up to problem reports WCRF3Q, R8XVPA: a declaration confirmed at a decision stop ends its shared staging in an
     * event of its own at the head (the confirming answer must be the input alone, §8), so no staging is left on the table
     * for a later combat: the staging as it stands at the head ([ends] rebased), nothing when none is left there.
     */
    private fun endStaging(ends: List<TableChange>) {
        val at = if (session.behind) session.headModel() else model
        val again = rebase(at, ends).orEmpty().filterNot { c ->
            c is TableChange.AttackDraft && c.before == null || c is TableChange.BlockDraft && c.before == null }
        remember("declaration at a stop ends the staging at the head: ${again.ifEmpty { "none left" }}")
        if (again.isEmpty()) return
        if (!session.behind) { table(again); return }
        atHead(at, again)
    }

    /** The player's next [input] after a confirmation: at the head, or at the next assumption about them (whatever
     * their mode: an answer that differs from it is a branch). */
    private fun goOn(input: Input, follow: (GameModel) -> Input?, replay: ArrayDeque<Input>?): Acted {
        // HIS-210: the confirmation reached the point an open undo request was asked from: nothing more until it is answered
        if (requestHolds) return Acted.Refused(REWIND_REQUESTED).also { remember("after the confirmation the undo request ${asked(request)} holds: $input not made") }
        if (!session.behind) return make(input, assumed = false, follow = follow, player = true)
        val assumed = assumedAboutMe(session.buffered.first()) ?: return Acted.Refused("playback")
        if (Acceptance.confirms(input, assumed)) return confirmThen(input, emptyList(), follow, replay)
        return make(input, assumed = false, follow = follow, newLine = lines + 1, player = true)
    }

    /** The assumed input of [event] when it is the other player's assumption about this player, else null. */
    private fun assumedAboutMe(event: GameEvent): Input? {
        val step = event.assumed ?: return null
        if (step.assumedBy == me || Acceptance.assumedAbout(step, event, players) != me) return null
        return step.input
    }

    /**
     * HIS-210, HIS-251 (owner 2026-12-12, problem report FRY44N): whether the open undo request holds this player now. The
     * request is a move at the tip of the requester's line, asked from their local head: it holds the requester from the
     * start, and the other player once their view has reached that point (everything before it shown, the assumed answers
     * about them among it confirmed). Before it they go on as without it: playback runs, and their answer at a stop at an
     * assumption about them is taken (the same answer moves them toward the request; a different one branches, and the
     * request goes with the discarded line: the server's [Acceptance.beforeRequest]). The point unknown to this device: not
     * reached while events are still to show or own events are on their way (a branch past it: the server's answer says
     * whether the request still stands), else reached. The request dialog shows by the same rule. Logged on each change.
     */
    fun requestReached(): Boolean {
        val r = request ?: return false.also { loggedReach = null }
        val from = heads[PlayerId(r.by)]
        val at = from?.let { session.indexOf(it) }
        val seen = session.indexOf(session.localHead) ?: -1
        val (reached, why) = when {
            r.by == me.value -> true to "this player's own request"
            from == null -> true to "the requester's head unknown"
            at == null && (session.behind || session.pending.isNotEmpty()) -> false to
                "the point ${from.take(8)} not on this device's line, ${session.buffered.size} event(s) to show, ${session.pending.size} own on their way"
            at == null -> true to "the point ${from.take(8)} not on this device's line, everything shown"
            at > seen -> false to "${at - seen} event(s) short of the point ${from.take(8)}"
            else -> true to "the view at the point ${from.take(8)} or past it"
        }
        val key = "${r.by}/${r.target}/$from/$reached"
        if (key != loggedReach) {
            loggedReach = key
            remember("undo request ${asked(r)} ${if (reached) "reached" else "not reached yet"}: $why (${where()})")
        }
        return reached
    }

    /** [requestReached]'s request and verdict as logged last. */
    private var loggedReach: String? = null

    /** An open undo request that holds this player now ([requestReached]); one not reached yet is invisible to their moves. */
    private val requestHolds: Boolean get() = request != null && requestReached()

    /**
     * HIS-210 (owner 2026-12-12): where this player's own undo branches while the other player's open undo request is ahead
     * of them: the first assumption about them still to show, when the point the request was asked from lies at or after it
     * (the server's [Acceptance.undoBranch], by the same rule); null when it isn't so (no request, their own, reached, or not
     * past such an assumption: the request holds their undo as ever). The undo is a move at their tip that differs from what
     * the requester assumed: that line goes (with the request) whatever becomes of the undo, and whether the undo needs a
     * request is judged without it ([undoLine]).
     */
    fun ownUndoBranch(): GameEvent? {
        val r = request ?: return null
        if (r.by == me.value || session.pending.isNotEmpty() || requestReached()) return null
        val point = heads[PlayerId(r.by)] ?: return null
        val buffered = session.buffered
        val at = buffered.indexOfFirst { e -> assumedAboutMe(e) != null }
        if (at < 0 || buffered.drop(at).none { it.id == point }) return null
        return buffered[at]
    }

    /** Whether the open undo request holds this player's own undo back: it does unless the undo branches ([ownUndoBranch]). */
    private fun requestHoldsUndo(): Boolean {
        val r = request ?: return false
        val branch = ownUndoBranch()
        if (branch != null) remember("undo request ${asked(r)} not reached: this player's own undo branches at the assumption " +
            "${branch.id.take(8)} about them (assumed ${branch.assumed?.input}), the line from it goes with the request (${where()})")
        return branch == null
    }

    /**
     * The main line's events after [target] that an undo to it takes back, as judged ([Rewind.judge]): [lineAfter], cut at
     * the event where the undo branches past the other player's request ([ownUndoBranch]): that line goes anyway, so the
     * requester's moves on it never make the undo a request (owner 2026-12-12: "we can accept bob losing their premoves").
     */
    fun undoLine(target: String): List<GameEvent>? {
        val after = lineAfter(target) ?: return null
        val branch = ownUndoBranch() ?: return after
        val at = after.indexOfFirst { it.id == branch.id }
        return if (at < 0) after else after.subList(0, at)
    }

    /** Why the player can't act now, or null. */
    private fun refusal(input: Input?): String? = when {
        needsReload -> "reload"
        holding && input !is Input.Concede -> "playback"
        session.drafting -> "drafting"
        input is Input.Concede -> null
        requestHolds -> REWIND_REQUESTED.also { remember("held back by the undo request ${asked(request)}: ${input ?: "a draft"} at ${where()}") }
        locked && input !is Input.AgreedResult -> "suggestion"
        else -> null.also { if (request != null) remember("undo request ${asked(request)} not reached: ${input ?: "a draft"} taken at ${where()}") }
    }

    /** The player's answer equal to the assumed input at their stop: sent (the server confirms it, I-D56 §8), and
     * playback goes on past it. */
    private fun confirm(input: Input) {
        goesOnFrom("Resolve")
        val submission = Submission(ids(), session.localHead, listOf(Act.Perform(input)))
        confirming += submission.id
        send(GameAction.Submit(submission))
        session.showNext()
        pausing = false
    }

    /**
     * Opens a draft for a flow of the player's own (a cast with its choices): at the head, or at a decision stop (on the
     * main line as it is there: [send] confirms the assumption when its first input is the assumed one and makes the
     * rest after it, else sends it as a branch with a new line); null when the player can't act now. The caller
     * performs the flow's inputs on it, then [send]s or [abandon]s. A draft the main line drops under it (a branch, a
     * rewind, another event at the head that doesn't commute with it) is gone: told once, and [send] answers "noDraft".
     */
    fun begin(): EventBuilder? {
        endChain("own action")
        endSkip("you acted")
        if (refusal(null) != null) return null
        stopRun(MacroCause.Acted(me))
        val stop = if (session.behind) status as? Status.Stopped ?: return null else null
        draftBefore = informationRule { if (tentative()) InformationRule.Before.of(model) else null }
        val builder = open()
        openDraft = builder
        draftStop = stop
        return builder
    }

    /** Sends the open draft with what follows it by itself (the player's passes by their mode, automatic answers). */
    fun send(): Acted = sendDraft().also { refusedHere("draft", it, null) }

    private fun sendDraft(): Acted {
        val builder = openDraft ?: return Acted.Refused("noDraft")
        if (builder.finished || !session.drafting) { dropDraft(); return Acted.Refused("noDraft") }
        if (needsReload) { abandon(); return Acted.Refused("reload") }
        val stop = draftStop ?: return finish(builder, own = true, before = draftBefore, player = true)
        // At a decision stop: the same rule as the server's (confirm, then the rest), else a branch made again with
        // its new line first
        val inputs = builder.playerInputs
        val table = builder.tableChanges
        abandon()
        val first = inputs.firstOrNull() ?: return if (table.isEmpty()) Acted.Refused("empty") else this.table(table)
        val replay = ArrayDeque(inputs.drop(1))
        if (session.buffered.firstOrNull()?.id != stop.event.id) return Acted.Refused("playback")
        return act(first, table, { replay.removeFirstOrNull() }, replay)
    }

    /** Takes the open draft back. */
    fun abandon() {
        session.abandon()
        openDraft = null; draftStop = null; draftBefore = null
    }

    /** The open draft is gone from the session (the main line changed under it): forgotten, and told once. */
    private fun dropDraft() {
        if (openDraft == null) return
        openDraft = null; draftStop = null; draftBefore = null
        note(Note.Refused(DRAFT_DROPPED))
    }

    private fun checkDraft() { val open = openDraft; if (open != null && (open.finished || !session.drafting)) dropDraft() }

    private var openDraft: EventBuilder? = null
    private var draftStop: Status.Stopped? = null
    private var draftBefore: InformationRule.Before? = null

    /** Opens a draft at the tip: starting [newLine] (a branch), or the line a rewind left due at the head (§9); [reapplies]:
     * an opening answer at the other player's assumed keep, sent behind the head on the same line (HIS-115). */
    private fun open(newLine: Int? = null, reapplies: Boolean = false): EventBuilder {
        val line = newLine ?: if (session.behind) null else Rewind.lineDue(model, lines)
        // HIS-042 (owner 2026-11-26): a branch's line reshuffles with the game's "on branch" switch, the due one with its kind's
        val branch = newLine != null || lineBranch
        val reshuffle = assumeReveals.reshuffles(branch)
        return session.begin(ids(), line, reapplies, reshuffle).also { builder ->
            // STK-277: while they record or repeat a macro the game asks this player every choice, as this event's first input is made
            builder.everyChoice = everyChoice || run != null
            if (builder.everyChoice == true) askedHere = true
            // HIS-042: what a new line's reshuffle moved, and what it was made under (report DH3QX6)
            if (line != null) remember("line $line starts (${if (branch) "a branch's" else "an undo's"}, " +
                "${if (reshuffle) "reshuffling" else "the libraries kept: the game's switch is off"}): cards moved per library " + builder.changes
                .filterIsInstance<arcanum.engine.change.Change.Reorder>().map { c -> c.before.indices.count { c.before[it] != c.after[it] } } +
                " at ${where()}, open ${openDecision()}")
        }
    }

    /** Makes [input] (assumed: the other player's, §3) as an event at the tip, or at the local head with [newLine]. */
    private fun make(input: Input, assumed: Boolean, follow: (GameModel) -> Input? = { null }, table: List<TableChange> = emptyList(),
        newLine: Int? = null, player: Boolean = false, performed: (() -> Unit)? = null, reapplies: Boolean = false): Acted {
        // The server's rules (§6): the player's own inputs (or engine-automatic answers), the other player's only assumed
        try {
            val kind = WhoActs.kind(model, input, me, assumed, quickPlayers(), autoplayPlayers())
            if (kind == WhoActs.Kind.Random) return Acted.Refused("Not the player's input")
        } catch (e: Refusal) { return Acted.Refused(e.reason) }
        val before = informationRule { if (assumed || tentative()) InformationRule.Before.of(model) else null }
        // HIS-101: the player's own press leaving their main phase (their device's own passes there are an End turn's); a
        // move made again after a lost race (SYS-077) comes here as a press too, and keeps its mark
        val press = model.engine.turn.step.takeIf { player && !assumed && input is Input.PassPriority && decides(model.engine, input.player) &&
            model.engine.pending == null && Stops.stop(model.engine, input.player) }?.let { if (it == arcanum.api.TurnStep.PrecombatMain) MainPress.ToCombat else MainPress.ToEndStep }
        val builder = open(newLine, reapplies)
        try {
            // Inputs worked out on the board shown answer the same decisions after a new line's reorder (problem report
            // GXKJSE: a decision's id doesn't read the libraries' order)
            fun made(input: Input, assumedBy: PlayerId?) {
                builder.perform(input, assumedBy = assumedBy)
                builder.answerRandoms()
            }
            made(input, if (assumed) me else null)
            if (!assumed) while (true) made(follow(model) ?: break, null)
            table.forEach(builder::table)
        } catch (e: RuntimeException) {
            session.abandon()
            return Acted.Refused(e.message ?: "refusedByEngine")
        }
        // SYS-025: what is made so far may be shown now, unless it alone would show this player something the information
        // rule holds back (then the whole event is refused, before anything shows). What follows by itself can't refuse
        // it by that rule any more: the player's own passes stop before one that would show something ([fold])
        if (performed != null && (before == null || shows(before, builder) == null)) performed()
        return finish(builder, own = !assumed, before = before, player = player, press = press)
    }

    /** Folds what follows by itself into [builder]'s event and sends it, unless it would show this player a hidden card
     * or a random result held back ([held]) while [before] is given (the state before it: their line is tentative, or the event assumes):
     * then the draft is taken back unsent (§5). [player]: made by the player's own action (a refusal is told). [press]:
     * the main button press leaving their main phase it records ([GameEvent.press]; an End turn's first pass records its own). */
    private fun finish(builder: EventBuilder, own: Boolean, before: InformationRule.Before?, player: Boolean = false,
        press: MainPress? = null): Acted {
        val inputs = if (player) builder.playerInputs to builder.tableChanges else null
        val madeSoFar = builder.inputs.size
        try { fold(builder, own, guard = before) } catch (e: RuntimeException) { abandon(); return Acted.Refused(e.message ?: "refusedByEngine") }
        // I-D56 §5: while the line is tentative (or this assumes), nothing may show this player a hidden card
        val held = before?.let { shows(it, builder) }
        if (before != null && held != null) {
            val first = builder.inputs.firstOrNull()
            // Problem report KZBKLR: what the rule held back, for the refusal's log line
            heldBack = heldBackOf(before, builder).also { remember("information rule held back $first ($held): $it") }
            abandon()
            reveals["${session.tip}:$first"] = held
            return Acted.Refused(refusalOf(held))
        }
        // TRN-067 (owner 2026-12-05): a random result let through on a tentative line, for the problem report
        if (before != null) builder.engineSteps.let { steps ->
            val answers = steps.mapNotNull { (it.input as? Input.Answer)?.takeIf { a -> a.answer is arcanum.engine.decision.Answer.CoinFlip ||
                a.answer is arcanum.engine.decision.Answer.DieRolls || a.answer is arcanum.engine.decision.Answer.RandomObjects } }
            if (answers.isNotEmpty() && InformationRule.randomResult(steps, before.state, me, assumeReveals))
                remember("information rule let random results through on a tentative line (line ${model.table.line.number}, stream " +
                    "${model.table.line.stream}): ${answers.joinToString { "${it.decision.value}=${it.answer}" }}; a branch works them out again")
        }
        openDraft = null; draftStop = null; draftBefore = null
        // Each event records the response mode it was made under; an assumption the other player's (owner 2026-11-06)
        builder.mode = if (own) mode else theirMode(model.engine)
        val first = builder.inputs.firstOrNull()
        fun made(player: PlayerId) = player == me || player == builder.decidedFor
        val ended = own && endTurnMade && ((first as? Input.PassPriority)?.let { made(it.player) } == true || (first as? Input.DeclareAttackers)?.let { made(it.player) } == true)
        // HIS-101: only an End turn's first pass records it; one that begins with a declaration is a real input as it is
        builder.press = if (ended && first is Input.PassPriority) MainPress.EndTurn else press
        val folded = builder.inputs.getOrNull(madeSoFar)
        val event = session.sendEvent()
        // For the problem report: what the player wasn't asked or offered, and why. Not for a repeat's events ([MacroMark]), whose rounds would say the same over and over
        builder.notes.forEach { remember("engine, by itself in ${event.id}: $it") }
        if (player) byPlayer += event.id
        if (player && folded != null) {
            foldedPress[event.id] = folded
            if (foldedPress.size > MAX_ORIGINS) foldedPress.remove(foldedPress.keys.first())
        }
        if (inputs != null && inputs.first.isNotEmpty()) {
            made[event.id] = inputs
            if (made.size > MAX_ORIGINS) made.remove(made.keys.first())
        }
        if (own) {
            origins[event.id] = player || ended
            if (ended) { endTurnMade = false; endTurnFirst = event.id }
            if (origins.size > MAX_ORIGINS) origins.remove(origins.keys.first())
        }
        send(GameAction.Submit(session.submission(event)))
        return Acted.Sent(event)
    }

    /**
     * Whether what [builder] made on [before] would show this player something the information rule holds back (§5): a
     * hidden card ([InformationRule.revealing]), or a random result while branches don't work them out again
     * ([held]; any outcome of it that would show a hidden card too, so nothing tells the result before it happens).
     */
    /** What the information rule held back of the player's last action it refused ([REVEALS_HIDDEN]): the cards it would have
     * shown them, whether a random result, and the random decisions answered; null before any. For the refusal's log line. */
    var heldBack: String? = null
        private set

    private fun heldBackOf(before: InformationRule.Before, builder: EventBuilder): String = informationRule {
        val cards = InformationRule.revealing(before, builder.changes, me, model.view(), assumeReveals)
        val random = InformationRule.holdsRandom(builder.engineSteps, before.state, me, assumeReveals).let { held ->
            if (held) "true (\"Reshuffle libraries on branch\" off)"
            else when (val o = InformationRule.otherOutcomes(before, builder.engineSteps, me, assumeReveals, outcomeCap)) {
                InformationRule.Outcomes.Nothing -> "false"
                is InformationRule.Outcomes.Cards -> "an outcome shows cards: ${o.why}"
                is InformationRule.Outcomes.Unknown -> "true (${o.why})"
            } }
        val randoms = builder.engineSteps.mapNotNull { step -> (step.input as? Input.Answer)?.takeIf { it.answer is arcanum.engine.decision.Answer.RandomObjects ||
            it.answer is arcanum.engine.decision.Answer.CoinFlip || it.answer is arcanum.engine.decision.Answer.DieRolls }?.decision?.value }
        "cards ${cards.map { it.value }}, random result $random (random answers $randoms)"
    }

    private fun shows(before: InformationRule.Before, builder: EventBuilder): Held? = informationRule {
        // The model is [before] with the builder's changes made (its builders are on it): its kept view is the after view
        held(InformationRule.revealing(before, builder.changes, me, model.view(), assumeReveals).isNotEmpty(), before, builder)
    }

    /**
     * Folds what follows the event's input by itself into it (I-D35, §6): random answers, engine-automatic answers,
     * public forced passes of either player, and with [own] the player's own passes by their mode and (Auto-skip) their
     * one-answer questions. Stops at anything else, at the game's end, after a whole round of turns at the next stop,
     * at a loop of the player's own yields, and turns a loop of forced passes into the engine's loop choice (CR 104.4b).
     * With [guard] (the state before the event, on a tentative line) it also stops before a pass of the player's own that
     * would show them something the information rule holds back (§5): the pass is taken back and the player holds
     * priority there, as their device's own steps leave it ([automaticStep]), instead of the whole action being refused.
     * STK-268 (owner, 2026-12-23): nothing of the player's own is folded in after a choice they are asked about ([asksAbout]).
     */
    private fun fold(builder: EventBuilder, own: Boolean, guard: InformationRule.Before? = null) {
        var asked: Boolean? = null
        fun waits(): Boolean = asked ?: asksAbout(builder.engineSteps).also { asked = it }
        val start = model.engine.turn.number
        val forcedSeen = mutableSetOf<LoopKey>()
        val yielded = mutableSetOf<LoopKey>()
        repeat(MAX_FOLDED) {
            val s = model.engine
            if (Engine.result(s) != null) return
            val d = s.pending?.decision
            if (d != null) {
                if (d is Decision.Random) { builder.answerRandoms(); return@repeat }
                // The player's own copy of a named card is answered with their input's event, as the randomness is (CR 707.12)
                if (d is Decision.NamedCard) {
                    builder.perform((if (own && Host.decider(s, d.player) == me) namedCard(d) else null) ?: return)
                    return@repeat
                }
                val answer = WhoActs.automaticAnswer(model, d)
                    ?: if (own && Host.decider(s, d.player) == me && !waits()) ownAutoplay(model, d) ?: oneAnswer(s, d) else null
                if (answer == null) {
                    // SYS-063 (owner 2026-11-19): the other player's one-answer question while they are on Quick, unless what it
                    // shows is what the information rule holds back on a tentative line (their remembered answer, Autoplay, is an
                    // assumption: its own event, made at the next point)
                    val theirs = (if (Host.decider(s, d.player) == opponent) theirOneAnswer(d) else null) ?: return
                    val mark = builder.mark()
                    builder.perform(theirs)
                    builder.answerRandoms()
                    if (guard != null && shows(guard, builder) != null) { builder.takeBack(mark); return }
                    remember("answered ${opponent.value.take(8)}'s one-answer question for them in the event (their Quick, SYS-063): $theirs")
                    return@repeat
                }
                builder.perform(answer)
                asked = null
                return@repeat
            }
            val holder = s.priority.holder ?: return
            val mine = Host.decider(s, holder) == me
            // After an assumed input only engine-automatic answers fold: the player's own inputs are their own event
            if (mine && (!own || waits())) return
            // One search of the holder's options answers both the forced pass and their own mode's (playtest 2026-11-04),
            // kept with the state (the device's next point there reads it again)
            val check = model.passCheck(holder)
            val forced = check.asSet && !Stops.stop(s, holder)
            // STK-213: not after their own cast or activation in this step once nothing of theirs is on top
            val yields = mine && !forced && modePasses(s, holder, check) && !actedInStep(s, holder, builder)
            if (!forced && !yields) return
            if (s.turn.number >= start + 2 && Stops.stop(s, s.turn.active)) return
            // TRN-060 (CR 104.4b): a pass nobody could avoid is a forced one, or the player's own where they can do nothing
            // but pass: what they hold can't stop the loop (a hand of only lands, owner 2026-11-05)
            val unavoidable = forced || (yields && check.ownSkipOn)
            val key = if (yields || s.stack.isNotEmpty() && unavoidable) Host.loopKey(s) else null
            if (!unavoidable) forcedSeen.clear()
            else if (key != null && s.stack.isNotEmpty() && !forcedSeen.add(key)) {
                builder.perform(Input.MandatoryLoop)
                return@repeat
            }
            if (yields && key != null && !yielded.add(key)) return
            val mark = builder.mark()
            builder.perform(Input.PassPriority(holder))
            builder.answerRandoms()
            if (yields && guard != null && shows(guard, builder) != null) {
                builder.takeBack(mark)
                return
            }
        }
    }

    /** Assumes the other player's answer offered on the waiting bar (§4): their pass, or [blocks] (the
     * Assume blockers screen's, "No blocks" when empty). */
    fun assume(blocks: List<Block> = emptyList()): Acted {
        endChain("own action")
        refusal(null)?.let { return Acted.Refused(it) }
        if (session.behind) return Acted.Refused("playback")
        val point = point(model.engine) as? Point.Wait ?: return Acted.Refused("noOffer")
        if (point.offer == Offer.AssumeKeep) return assumeKeep()
        val input = when (point.offer) {
            null -> return Acted.Refused("noOffer")
            Offer.AssumeBlockers -> Input.DeclareBlockers(opponent, blocks)
            else -> point.input ?: return Acted.Refused("noOffer").also {
                Faults.report("GameDevice", "assume offer without an input", mapOf("offer" to point.offer.toString(), "wait" to point.reason.toString()))
            }
        }
        return assumed(input).also { acted ->
            if (acted !is Acted.Sent) return@also
            assumeTaps += acted.event.id
            if (assumeTaps.size > MAX_ORIGINS) assumeTaps.remove(assumeTaps.first())
        }
    }

    /**
     * HIS-096, TRN-070: a press of Premove turn 1: the other player's opening keep assumed, with the stand-in choice of the
     * cards their last mulligan owes to the bottom first when one is owed ([Reapply.assumedKeep]: each its own event). Never
     * made by the device itself; after a re-apply the server makes it again with the line (HIS-115).
     */
    private fun assumeKeep(): Acted {
        var acted: Acted = Acted.Refused("noOffer")
        repeat(2) {
            val input = Reapply.assumedKeep(model.engine, me)?.takeIf { assumable(it) } ?: return acted
            remember("assume keep: $input")
            acted = assumed(input)
            val sent = acted as? Acted.Sent ?: return acted
            assumeTaps += sent.event.id
            if (assumeTaps.size > MAX_ORIGINS) assumeTaps.remove(assumeTaps.first())
        }
        return acted
    }

    /** Assumes the other player's [input] at the head (§3): a press of Assume and the device's own assumption alike (spec
     * rule 6, owner 2026-11-06); the event records the other player's response mode. */
    private fun assumed(input: Input): Acted = make(input, assumed = true)

    /**
     * Table-only [changes] (placing your own cards, early answers, suggestions, confirming the result): made at the head
     * while they apply there (§6), shown at once when the player is at the head, else when playback reaches them;
     * staging (the attack and block drafts) behind the head stays on the device ([Acted.Kept]).
     */
    fun table(changes: List<TableChange>): Acted {
        endChain("own action")
        if (needsReload) return Acted.Refused("reload")
        if (holding) return Acted.Refused("playback")
        if (requestHolds) return Acted.Refused(REWIND_REQUESTED)
        if (locked && changes.any { it !is TableChange.Suggestion && it !is TableChange.ResultOk }) return Acted.Refused("suggestion")
        if (session.behind && changes.any { it is TableChange.AttackDraft || it is TableChange.BlockDraft }) return Acted.Kept
        if (session.behind && changes.any { it is TableChange.EarlyAnswered }) return Acted.Refused("behind")
        if (session.drafting) return Acted.Refused("drafting")
        if (!session.behind) {
            val builder = open()
            builder.mode = mode
            try { changes.forEach(builder::table) } catch (e: RuntimeException) { session.abandon(); return Acted.Refused("inapplicable") }
            val event = session.sendEvent()
            send(GameAction.Submit(Submission.of(event)))
            return Acted.Sent(event)
        }
        // Made at the head, with the values there as the before-values (the player sees the board at their local head)
        val model = session.headModel()
        val again = rebase(model, changes)
        if (again == null) return Acted.Refused("inapplicable")
        return atHead(model, again)
    }

    /** Table-only [changes] made as an event at the head, whose model is [model] (their before-values its own), while the
     * player is behind it. */
    private fun atHead(model: GameModel, changes: List<TableChange>): Acted {
        val builder = EventBuilder(model, ids(), session.head, me.value)
        builder.mode = mode
        Rewind.lineDue(model, lines)?.let { builder.startLine(it, assumeReveals.reshuffles(lineBranch)) }
        try { changes.forEach(builder::table) } catch (e: RuntimeException) { return Acted.Refused("inapplicable") }
        val event = builder.build()
        send(GameAction.Submit(Submission.of(event)))
        return Acted.Sent(event)
    }

    /** Whether a staging among [changes] (an attack or block draft) is of a declaration [model]'s game still awaits (as
     * the table stages only those): a staging lost in a race and made again after its declaration (made again first,
     * [remake]) stages nothing. */
    private fun staging(model: GameModel, changes: List<TableChange>): Boolean {
        val drafts = changes.filter { it is TableChange.AttackDraft && it.after != null || it is TableChange.BlockDraft && it.after != null }
        if (drafts.isEmpty()) return true
        val s = model.engine
        val options = runCatching { s.players.flatMap { Engine.options(s, it.id, EnginePreferences.of(s)) } }.getOrDefault(emptyList())
        return drafts.all { c ->
            if (c is TableChange.AttackDraft) options.any { it is Input.DeclareAttackers } else options.any { it is Input.DeclareBlockers }
        }
    }

    private fun retryTable() {
        if (retry.isEmpty() || session.drafting || needsReload) return
        val ready = retry.filter { it.parent != session.head }
        retry.removeAll(ready)
        for (r in ready) {
            val at = if (session.behind) session.headModel() else model.copy()
            val fixed = rebase(at, r.table) ?: continue
            if (staging(at, fixed)) table(fixed)
        }
    }

    /** [changes] made again on [model]'s table: each with the value there as its before-value, or null when one no
     * longer applies (an early answer's decision gone: its before-value is whatever is there now). */
    private fun rebase(model: GameModel, changes: List<TableChange>): List<TableChange>? = changes.map { c ->
        val t = model.table
        when (c) {
            is TableChange.EarlyAnswered -> c.copy(before = t.earlyAnswers[c.key])
            is TableChange.AttackDraft -> c.copy(before = t.attackDraft)
            is TableChange.BlockDraft -> c.copy(before = t.blockDraft)
            is TableChange.Suggestion -> if (t.suggestion != c.before) return null else c
            is TableChange.ResultOk -> if ((c.player in t.resultOks) == c.ok) return null else c
            is TableChange.LineMoved, is TableChange.AdminRewind -> return null
        }
    }

    /** Concedes (CR 104.3a): at any time; behind the head a branch at the local head (§11). */
    fun concede(): Acted = act(Input.Concede(me))

    /** Suggests ending the game with [result] (TRN-046) and the optional reason [note], at the head. */
    fun suggest(result: GameResult, note: String = ""): Acted =
        table(listOf(TableChange.Suggestion(model.table.suggestion, ResultSuggestion(me, result, note))))

    /** Answers the other player's waiting suggestion: [accept] agrees the result (an engine input), else declines it. */
    fun answerSuggestion(accept: Boolean): Acted {
        val s = model.table.suggestion ?: return Acted.Refused("noSuggestion")
        val clear = listOf(TableChange.Suggestion(s, null))
        return if (accept) act(Input.AgreedResult(s.result), table = clear) else table(clear)
    }

    /**
     * TRN-065 (owner, 2026-11-09): the player's OK on the result the engine reports, whenever it shows to them, however
     * far the other player has seen: the player stays at the table until the other player's OK makes it final.
     */
    fun confirmResult(): Acted {
        val over = status as? Status.Over ?: return Acted.Refused("noResult")
        if (!over.confirmable) return Acted.Refused("noOkToGive")
        remember("result OK pressed at ${where()}, ok so far ${model.table.resultOks.map { it.value }}")
        return table(listOf(TableChange.ResultOk(me, true)))
    }

    /** TRN-065: the player's OK taken back, while the result isn't final (the other player's OK hasn't come). */
    fun takeBackResult(): Acted {
        val over = status as? Status.Over ?: return Acted.Refused("noResult")
        if (!over.ownOk || over.final) return Acted.Refused("noOkToTakeBack")
        remember("result OK taken back at ${where()}, ok so far ${model.table.resultOks.map { it.value }}")
        return table(listOf(TableChange.ResultOk(me, false)))
    }

    /** An early answer of the player's own (I-D33), only while their local head is the head (§6). */
    fun earlyAnswer(key: String, answer: EarlyAnswer?): Acted {
        if (session.behind) return Acted.Refused("behind")
        return table(listOf(TableChange.EarlyAnswered(key, model.table.earlyAnswers[key], answer)))
    }

    /**
     * The player's private settings for this game (§7): they apply to the points not yet played back. A new response
     * mode applies from the next point on (owner 2026-11-07, report WDKHSB): where the player stands at a stop of theirs
     * (live, or a playback stop their mode made), it stays until they answer it ([keptAt]), never passed by itself.
     */
    fun settings(new: PlaySettings) {
        if (new == settings) return
        sentSettings.addLast(new to settings)
        if (new.autoplay != settings.autoplay) { autoplaySent += new.autoplay; while (autoplaySent.size > MAX_SENT_SETTINGS) autoplaySent.removeAt(0) }
        while (sentSettings.size > MAX_SENT_SETTINGS) sentSettings.removeAt(0)
        if (new.mode != settings.mode) keepStop()
        // Autoplay (owner 2026-12-06): what was remembered or cleared, for a report of this game
        for (line in Autoplays.changes(settings.autoplay, new.autoplay)) remember("own autoplay: $line").also { autoplayAnswers?.invoke("own autoplay: $line") }
        settings = new
        reveals.clear()
        send(GameAction.EngineSettings(new))
    }

    /** The response mode is about to change ([settings], the end of a recording): the stop the player stands at stays until they answer it. */
    private fun keepStop() {
        when (val now = status) {
            is Status.Stopped -> if (!now.paused) keptAt = session.tip
            Status.YourMove -> keptAt = session.tip
            else -> {}
        }
    }

    /**
     * [change] made on the player's settings as they are now ([SettingsChange]): two quick changes never overwrite each
     * other, whatever the table has shown meanwhile.
     */
    fun change(change: SettingsChange) {
        val new = change.of(settings)
        remember("settings change ${change::class.simpleName}${if (new == settings) ": nothing changes" else ""}")
        settings(new)
    }

    /** The settings sent and not yet answered by a later change, each with the settings before it: a refused one is taken back. */
    private val sentSettings = ArrayDeque<Pair<PlaySettings, PlaySettings>>()

    // ---- Undo and rewinds (§10)

    /** What an undo would do. */
    @kotlinx.serialization.Serializable sealed interface Undo {
        /** Sent: the server takes the line back to [target]. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("free") data class Free(val target: String) : Undo
        /** Needs the other player's approval ([reason]): the caller opens the request dialog with [target] chosen. */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("request") data class Request(val target: String, val reason: String) : Undo
        /** Nothing to undo now ([reason]). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("unavailable") data class Unavailable(val reason: String) : Undo
        /** Waits for the player's own action [event] (and whatever else of theirs is on its way) to reach the server,
         * then takes it back ([undoTap]). */
        @kotlinx.serialization.Serializable @kotlinx.serialization.SerialName("queued") data class Queued(val event: String) : Undo
    }

    /** The point just before the player's latest own real input shown (their later assumed inputs go with it): never
     * the device's automatic steps (its passes by the player's mode, engine-automatic answers it made) nor a rewind's
     * line start, so a second Undo goes on back past the player's previous action (report C9PVLM). Passes are implied
     * (§29.2): a pass is never the target, the player's own included, except the first pass of an End turn and a press
     * leaving their own main phase ([undoPoint], HIS-101). */
    fun undoTarget(): String? {
        if (holding) return null
        return aim()?.target
    }

    /** The queued Undo's mark when it is worked out as the tap's own once the player's events are in ([tappedUndo]). */
    private val AIM_QUEUED = "(the tap's own point)"

    /** HIS-273: the turn-based actions Undo midway goes back before ([UndoEntries]): all of them. */
    private val midway: Set<EntryStep> = setOf(EntryStep.Attackers, EntryStep.Blockers, EntryStep.Damage, EntryStep.Cleanup, EntryStep.Untap)

    /** Where Undo goes now ([target]) and why ([why], for the record); [stepBack]: only this player's view goes there, back
     * inside another player's repeat ([stepBack]). */
    private class Aim(val target: String, val why: String, val stepBack: Boolean = false)

    private var aimMemo: Pair<List<Any?>, Aim?>? = null
    private var entriesMemo: Pair<List<Any?>, Map<String, EntryStep>>? = null
    /** The fault of a midway undo without its entry, told once per point. */
    private var aimFaultTold: List<Any?>? = null

    /**
     * HIS-084, HIS-273: Undo's target from the local head: the entry's parent when the player is midway through a turn-based
     * action of theirs (the state at their local head awaits it, or their latest Undo point is part of it, [UndoEntries]);
     * else just before their latest Undo point. Worked out once per point (it is published with every board); it records
     * nothing itself.
     */
    private fun aim(): Aim? {
        val decision = model.engine.pending?.decision?.id
        val older = olderEvents
        val key = listOf(session.localHead, session.head, session.tip, session.pending.size, decision, model.table.line.number,
            older.size, older.firstOrNull()?.id, steppedFrom.size)
        aimMemo?.let { (k, a) -> if (k == key) return a }
        val result = stepBackAim() ?: shownLine()?.let { shownEvents ->
            // Fault SGR8DR: the entry of a midway undo may lie before the device's own line, in the older history it holds: the
            // search runs over both (the plain point stays on the shown line)
            val events = joined(older, shownEvents)
            val shown = events.size - 1
            val latest = shownEvents.indexOfLast(::undoPoint).let { if (it < 0) -1 else it + older.size }
            val plain = events.getOrNull(latest)?.let { Aim(it.parentId, "your ${pointKind(it)}") }
            // The state at the tip: the local head with the player's own events still on their way (their staging, their pass)
            val awaited = UndoEntries.awaited(model.engine, me)?.takeIf { it in midway }
            val grouped = events.getOrNull(latest)?.let { UndoEntries.groupOf(it, me, ::realInput) }?.takeIf { it in midway }
            // Macros (owner 2026-12-06, spec point 8): Undo takes back a whole repeat as one step, to where it began
            val repeat = events.getOrNull(latest)?.takeIf { it.author == me.value }?.macro
            when {
                repeat != null -> repeatAim(repeat)
                awaited != null -> midwayAim(events, UndoEntries.runStart(events, shown, awaited, me, ::realInput, ::undoPoint, awaited = true), awaited, plain,
                    "the state awaits your $awaited", key)
                grouped != null -> midwayAim(events, UndoEntries.runStart(events, latest, grouped, me, ::realInput, ::undoPoint), grouped, plain,
                    "your latest point ${events[latest].id.take(8)} is part of your $grouped", key)
                else -> plain
            }
        }
        aimMemo = key to result
        return result
    }

    /** The line shown to the player: the main line up to their local head, then their own events on their way (a view). */
    private fun shownLine(): List<GameEvent>? = session.shownView().takeIf { it.isNotEmpty() }

    /** [a] then [b], as a view without a copy. */
    private fun joined(a: List<GameEvent>, b: List<GameEvent>): List<GameEvent> = if (a.isEmpty()) b else object : AbstractList<GameEvent>() {
        override val size: Int get() = a.size + b.size
        override fun get(index: Int): GameEvent = if (index < a.size) a[index] else b[index - a.size]
    }

    /** The aim of a midway undo for [step] whose group starts at index [start] of [events] (none of it yet: past the end). */
    private fun midwayAim(events: List<GameEvent>, start: Int, step: EntryStep, plain: Aim?, why: String, key: List<Any?>): Aim? {
        val count = events.drop(start).groupingBy { e ->
            val input = e.engine?.steps?.firstNotNullOfOrNull { it.input }
            when {
                UndoEntries.groupOf(e, me, ::realInput) == null -> "other"
                input == null -> "staging"
                input is Input.Answer -> "cost or choice answers"
                else -> "declaration"
            }
        }.eachCount().filterKeys { it != "other" }
        val goes = "midway ($why): ${count.entries.joinToString { "${it.value} ${it.key}" }.ifEmpty { "nothing made yet" }} go with it"
        return when (val found = UndoEntries.entry(events, start, step, me, ::undoPoint)) {
            is UndoEntries.Found.At -> Aim(found.entry.event.parentId, "${found.entry.kind}; $goes")
            is UndoEntries.Found.None -> {
                val fallback = events.getOrNull(start)?.let { Aim(it.parentId, "the start of your $step ${it.id.take(8)}") } ?: plain
                if (aimFaultTold != key) {
                    aimFaultTold = key
                    if (found.fault) Faults.report("GameDevice", "undo midway without an entry", mapOf("step" to step.toString(), "why" to found.why,
                        "fallback" to (fallback?.target ?: "none"), "local" to session.localHead))
                    // Fault SGR8DR: no fault (the entry lies before the events held, or the pass was folded): Undo goes to the start
                    // of the step's action
                    else remember("undo midway for your $step found no entry in the ${events.size} event(s) searched (${olderEvents.size} " +
                        "older, line from ${session.lineStart.take(8)}, local head ${session.localHead.take(8)}): ${found.why}; " +
                        "goes to ${fallback?.target?.take(8) ?: "nothing"} instead (${fallback?.why ?: "no point of yours"})")
                }
                fallback?.let { Aim(it.target, "midway but no entry found: fell back to ${it.target.take(8)} (${it.why}), why: ${found.why}; $goes") }
            }
        }
    }

    /** HIS-281: where Undo goes from any event of the player's own repeat ([mark]): to where it began. */
    private fun repeatAim(mark: MacroMark) = Aim(mark.run, "your macro repeat after ${mark.run.take(8)} (its round ${mark.round} of ${mark.rounds}, " +
        "${mark.steps} steps): taken back whole")

    /** What Undo point [e] is, for the record. */
    private fun pointKind(e: GameEvent): String = if (assumedBlocks(e)) "assumed blocks ${e.id.take(8)} for " +
        "${(e.assumed?.input as? Input.DeclareBlockers)?.player?.value?.take(8)}: back to placing them" else e.press?.let { "press $it ${e.id.take(8)}" }
        ?: "action ${e.engine?.steps?.firstNotNullOfOrNull { it.input }?.toString()?.substringBefore('(') ?: "table-only"} ${e.id.take(8)}"

    /** Where Undo goes for the player's own Undo point [event] on the line [line] (the queued and sent Undo, HIS-107): just
     * before it, or, when it is part of a turn-based action of theirs, before its entry (HIS-273), with why. */
    private fun targetFor(event: GameEvent, line: List<GameEvent>): Aim {
        // HIS-281: an event of the player's own repeat goes with the whole of it, also while its last ones are still being sent
        event.macro?.takeIf { event.author == me.value }?.let { return repeatAim(it) }
        val step = UndoEntries.groupOf(event, me, ::realInput)?.takeIf { it in midway } ?: return Aim(event.parentId, "your ${pointKind(event)}")
        val at = line.indexOfFirst { it.id == event.id }.takeIf { it >= 0 } ?: return Aim(event.parentId, "your ${pointKind(event)} (not on the line)")
        return midwayAim(line, UndoEntries.runStart(line, at, step, me, ::realInput, ::undoPoint), step, Aim(event.parentId, "your ${pointKind(event)}"),
            "your queued point ${event.id.take(8)} is part of your $step", listOf("queued", event.id)) ?: Aim(event.parentId, "your ${pointKind(event)}")
    }

    /** HIS-099, HIS-119: the passes on the shown line (older history included, the player's own events on their way too) that
     * took the player into a step where their turn-based action followed ([UndoEntries.entriesOf]): timeline events of theirs,
     * with its step. Worked out near what changed only (owner rule: games reach 10k+ events, [UndoEntries.Incremental]). */
    fun entries(): Map<String, EntryStep> {
        val key = listOf(olderEvents.size, olderEvents.firstOrNull()?.id, session.localHead, session.head, session.tip, session.pending.size,
            model.engine.pending?.decision?.id, model.table.line.number)
        entriesMemo?.let { (k, e) -> if (k == key) return e }
        val line = joined(olderEvents, shownLine() ?: emptyList())
        val result = entriesKept.of(line, me, ::realInput, ::undoPoint, midway, UndoEntries.awaited(model.engine, me))
        entriesMemo = key to result
        return result
    }

    /** [entries] worked out for the new events only. */
    private val entriesKept = UndoEntries.Incremental()

    /** HIS-084, HIS-101: whether Undo goes back to just before [e]: one of the player's own real inputs, or their press
     * leaving their own main phase, as the record says ([GameEvent.press]). (A branch's note names only the real inputs,
     * HIS-097.) */
    private fun undoPoint(e: GameEvent): Boolean = realInput(e) || (e.author == me.value && e.press != null) || assumedBlocks(e)

    /** HIS-276 (owner 2026-12-04): whether [e] is the player's own assumption of another player's blocks (Assume blockers): an
     * Undo point of theirs, going back to placing them. */
    private fun assumedBlocks(e: GameEvent): Boolean {
        val step = e.assumed ?: return false
        val input = step.input
        return e.author == me.value && step.assumedBy == me && input is Input.DeclareBlockers && input.player != me
    }

    /** Whether [e] is one of this player's own real inputs (an action of theirs, or a table-only event of theirs). A pass is
     * one only as the first of an End turn, as the record says ([GameEvent.press]). Other events made before this device
     * was loaded are judged by their input: the player's own inputs for the other player there are taken as automatic. */
    private fun realInput(e: GameEvent): Boolean {
        if (e.author != me.value || e.assumed != null) return false
        val input = e.engine?.steps?.firstNotNullOfOrNull { it.input }
        // TRN-065, HIS-084: an OK on the result isn't an action Undo goes back to: it goes with the result
        if (input == null) return e.table.any { it !is TableChange.LineMoved && it !is TableChange.ResultOk }
        if (input is Input.PassPriority) return e.press == MainPress.EndTurn
        // The game's first event is the server's start, never a player's action, though it carries the author whose Ready
        // started the game: a game loaded from before it holds it on the line, and Undo went back to the root (refused)
        if (input is Input.StartGame) return false
        origins[e.id]?.let { return it }
        return when (input) {
            is Input.PlayLand -> e.decidedBy(me, input.player)
            is Input.Cast -> e.decidedBy(me, input.player)
            is Input.Activate -> e.decidedBy(me, input.player)
            // A declaration is only ever made by who decides it ([WhoActs]), for another player too (CMB-108: blocks chosen for them)
            is Input.DeclareAttackers, is Input.DeclareBlockers -> true
            is Input.SetupAnswer -> input.player == me
            else -> true
        }
    }

    /** Undo to [target] (by default [undoTarget]): sent when free, else [Undo.Request]. A free undo ends the player's
     * moves waiting to be made again after a lost race ([remake]) and table changes waiting to be re-made: they were made
     * on the line it takes back. */
    fun undo(target: String? = undoTarget(), why: String? = null): Undo {
        val from = where()
        // Macros (spec point 8): an Undo ends a repeat going on (the line it would go on from is taken back)
        undoEndsRun(target)
        recording?.let { macroLog("Undo during a recording begun after ${it.start.take(8)} (target ${target?.take(8)})") }
        undoWhy = null
        val aimed = why ?: aimMemo?.second?.takeIf { it.target == target }?.why ?: "a point the player chose in the Undo dialog"
        return undoTo(target).also { remember("undo asked to $target ($aimed) from $from: $it") }
    }

    /** An Undo ([target], null: the button's tap) ends a repeat going on: no more rounds are made. */
    private fun undoEndsRun(target: String?) {
        val r = run ?: return
        macroLog("Undo during the repeat after ${r.from.take(8)} at round ${r.round}/${r.rounds} (target ${target?.take(8) ?: "worked out as it is made"})")
        endRun(stopped(MacroCause.ByHand(me)))
    }

    private fun undoTo(target: String?): Undo {
        endChain("undo")
        if (holding) return Undo.Unavailable("playback")
        // TRN-065: a final result ended the game: nothing goes back any more
        if (isFinal()) return Undo.Unavailable("final")
        if (target == null) return Undo.Unavailable("nothing")
        // Macros (owner 2026-12-23): inside the other player's repeat only this player's view goes back, asking nobody
        stepBackTo(target)?.let { return stepBack(it) }
        if (requestHoldsUndo()) return Undo.Unavailable(REWIND_REQUESTED)
        if (session.drafting || session.pending.isNotEmpty()) return Undo.Unavailable("sending")
        if (onItsWay(target)) return Undo.Queued(target)
        endSkip("you undid")
        val after = undoLine(target) ?: return Undo.Request(target, "unknown")
        if (after.isEmpty()) return Undo.Unavailable("nothing")
        val at = (reach(target) as? Reach.State)?.model ?: return Undo.Request(target, "unknown")
        val verdict = judged(at, target, after)
        if (verdict.reason != null) return Undo.Request(target, verdict.reason)
        forgetRemakes()
        send(GameAction.EngineRewind(target))
        // HIS-210 (owner 2026-12-12): a free undo past the other player's request not reached yet takes it away with the line
        request?.takeIf { it.by != me.value }?.let { r ->
            remember("undo to ${target.take(8)} is free and branches before the undo request ${asked(r)} was reached: the request goes with the " +
                "line from ${ownUndoBranch()?.id?.take(8)} (${where()})")
            request = null
        }
        undoLocally(target)
        return Undo.Free(target)
    }

    /** Why the latest undo this device worked out was free or a request ([Rewind.Verdict.why]: the events after its
     * point, whose, which counted and why; owner rule 2026-11-09, problem report VXSGKH), for the app log; null before
     * any. Also in the device's record. */
    var undoWhy: String? = null
        private set

    /** [Rewind.judge] of undoing to [target] from [at] (the state there, used up) with the main line's events [after]
     * it, remembered ([undoWhy]); the other player's passes count while the game's setting says so (N15, LOB-135). */
    private fun judged(at: GameModel, target: String, after: List<GameEvent>): Rewind.Verdict =
        Rewind.judge(at, target, after, me, heads.filterKeys { it != me }.values.toList(), assumeReveals.undoPastPasses, confirmedHead()).also {
            undoWhy = it.why
            remember("undo to $target judged: ${it.why}")
        }

    /**
     * HIS-202 (owner 2026-12-05, Q C): how far the player has confirmed the other player's assumptions about them, for judging
     * an undo: the further of this device's local head and the one the server holds for the player (another device of
     * theirs may have shown more), so this device never calls free what the server, judging from its own, refuses.
     */
    fun confirmedHead(): String {
        val local = session.localHead
        val server = heads[me] ?: return local
        val l = session.indexOf(local) ?: return local
        val r = session.indexOf(server) ?: return local
        return if (r > l) server else local
    }

    /**
     * SYS-025 (owner, 2026-11-08): the player's own free undo to [target], sent, shown at once as every own action is:
     * the session takes back what the server's rewind will ([GameSession.undoLocally]); the device then waits for the
     * player at [target] (§10). The rewind, when it comes, finds it done ([revision]); refused, the game loads again.
     */
    private fun undoLocally(target: String) {
        when (val r = session.undoLocally(target)) {
            null -> { undoing = target; remember("undo to $target shown when the server's rewind comes") }
            GameSession.Received.Reload -> { needsReload = true; remember("reload at own undo to $target: ${followed()}") }
            is GameSession.Received.Changed -> {
                r.dropped.forEach { byPlayer.remove(it.id) }
                localUndos += target
                // The rewind starts a new line, counted as the server will count it (§9): the next event starts it
                lines++; lineBranch = false
                endTurnTakenBack(target)
                repeatCut(r.discarded + r.dropped, me)
                holdAt = session.head
                remember("undo to $target shown: ${r.discarded.size} taken back, ${r.dropped.size} pending")
            }
            else -> {}
        }
    }

    /** Whether the player's undo to [target] is on its way already with nothing shown of it yet ([undoing]). */
    private fun onItsWay(target: String): Boolean = (undoing == target).also {
        if (it) remember("undo to $target is on its way already, not shown yet: not asked again (${where()})") }

    /**
     * The Undo button's tap (HIS-084, HIS-107): [undo] back to just before the player's latest own action. While
     * something of theirs is still on its way to the server (their action's event, their device's own steps after it, a
     * move waiting to be made again after a lost race, SYS-077), the undo waits for it instead ([Undo.Queued]; owner
     * problem report 2026-11-05: an Undo right after Attack was refused): it takes back the action the player last made
     * when they tapped, by its event, never one made or arriving after the tap; the device makes nothing of its own
     * meanwhile. Once everything of theirs is in, the undo is made ([settleQueuedUndo]): free at once, else
     * [Note.RequestNeeded] (the Undo dialog with that point chosen). A move still waiting to be made again is simply not
     * made again.
     */
    fun undoTap(): Undo {
        val from = where()
        undoWhy = null
        return tappedUndo().also { remember("undo tapped from $from: $it") }
    }

    private fun tappedUndo(): Undo {
        endChain("undo")
        if (holding) return Undo.Unavailable("playback")
        if (isFinal()) return Undo.Unavailable("final")
        if (requestHoldsUndo()) return Undo.Unavailable(REWIND_REQUESTED)
        if (session.drafting) return Undo.Unavailable("drafting")
        if (session.pending.isEmpty() && remaking.isEmpty()) return undo()
        endSkip("you undid")
        undoEndsRun(null)
        sentUndo()?.let { return it }
        // HIS-273: nothing of the player's on its way is an Undo point (their pass into a step where their turn-based action
        // is asked, To blockers, say): where Undo goes is worked out as the tap's own ([aim]) once it is all in
        if (remaking.isEmpty() && session.pending.none(::undoPoint)) {
            remember("undo queued: worked out once the player's ${session.pending.size} event(s) on their way are in (none an Undo point)")
            queuedUndo = AIM_QUEUED
            settleQueuedUndo()
            return Undo.Queued(AIM_QUEUED)
        }
        val shown = session.indexOf(session.localHead) ?: -1
        val latest = session.pending.lastOrNull(::undoPoint)?.id ?: remaking.lastOrNull()?.event
            ?: session.events.take(shown + 1).lastOrNull(::undoPoint)?.id ?: return Undo.Unavailable("nothing")
        remember("undo queued after $latest")
        queuedUndo = latest
        settleQueuedUndo()
        return Undo.Queued(latest)
    }

    /**
     * SYS-025 (owner, 2026-11-08): the Undo button's tap while the player's latest own action (and their device's own
     * steps after it) is still on its way to the server: when that action was made on the shown head and the undo is free
     * now, the rewind goes out right behind it (the server makes them in order) and the undone board shows at once
     * ([undoLocally]), as every own action does. Null when it isn't so: the undo waits for it instead ([Undo.Queued]).
     */
    private fun sentUndo(): Undo? {
        if (remaking.isNotEmpty() || session.behind) return null
        val latest = session.pending.lastOrNull(::undoPoint) ?: return null
        // HIS-273: part of a turn-based action of theirs: its entry is further back; the undo waits for it ([settleQueuedUndo])
        if (UndoEntries.groupOf(latest, me, ::realInput) in midway) return null
        // HIS-281: an event of the player's own repeat goes with the whole of it
        val target = latest.macro?.run ?: latest.parentId
        if (target != session.localHead) return null
        if (onItsWay(target)) return Undo.Queued(target)
        val after = (lineAfter(target) ?: return null) + session.pending
        val at = (reach(target) as? Reach.State)?.model ?: return null
        if (judged(at, target, after).reason != null) return null
        forgetRemakes()
        send(GameAction.EngineRewind(target))
        undoLocally(target)
        return Undo.Free(target)
    }

    /**
     * The queued Undo ([undoTap]) made once nothing of the player's is on its way any more: the line taken back to just
     * before its action's event (wherever the line went meanwhile: the other player's later input makes it a request, the
     * Undo dialog), or, when the action is a move waiting to be made again ([remake]), that move and those after it not
     * made again. An action that is gone (refused, taken back) leaves nothing to undo: it ends quietly (its refusal was
     * told).
     */
    private fun settleQueuedUndo() {
        val id = queuedUndo ?: return
        if (needsReload) { queuedUndo = null; return }
        val lost = remaking.indexOfFirst { it.event == id }
        if (lost >= 0) {
            remember("undo: ${remaking.size - lost} move(s) not made again")
            repeat(remaking.size - lost) { remaking.removeAt(remaking.lastIndex) }
            queuedUndo = null
            return
        }
        if (session.pending.isNotEmpty() || session.drafting || request != null && ownUndoBranch() == null) return
        queuedUndo = null
        if (id == AIM_QUEUED) {
            val aim = aim()
            remember("undo queued after the player's own steps goes to ${aim?.target}: ${aim?.why ?: "nothing to undo"}")
            when (val undo = undo(aim?.target, aim?.why)) {
                is Undo.Request -> note(Note.RequestNeeded(undo.target))
                else -> remember("undo queued: $undo")
            }
            return
        }
        val line = session.events
        val event = line.firstOrNull { it.id == id } ?: run { remember("undo queued: $id gone"); return }
        // Fault SGR8DR: its entry may lie in the older history held
        val aim = targetFor(event, joined(olderEvents, line))
        remember("undo queued after $id goes to ${aim.target}: ${aim.why}")
        when (val undo = undo(aim.target, aim.why)) {
            is Undo.Request -> note(Note.RequestNeeded(undo.target))
            else -> remember("undo queued: $undo")
        }
    }

    /** The player's moves waiting to be made again ([remake]) and table changes waiting to be re-made ([retryTable])
     * are dropped: their line is being taken back. */
    private fun forgetRemakes() {
        if (remaking.isNotEmpty()) remember("undo: ${remaking.size} move(s) not made again")
        remaking.clear()
        retry.clear()
    }

    /** Whether [at] is still the point [keptAt] names: it, or an event after it with only table-only events (card places,
     * early answers, staging of either player) between them, on the line or pending. */
    private fun keeps(at: String): Boolean {
        val kept = keptAt ?: return false
        if (at == kept) return true
        val after = (session.after(kept) ?: return false) + session.pending
        val upTo = after.indexOfFirst { it.id == at }.takeIf { it >= 0 } ?: return false
        return after.subList(0, upTo + 1).all { e -> e.engine?.steps.orEmpty().none { it.input != null } }
    }

    /** Whether the device holds at a free undo's point ([holdAt]): only table-only events (the other player's card places
     * or early answers, the player's own) came after it, on the line or pending; any input there ends the hold. */
    private fun held(): Boolean {
        val at = holdAt ?: return false
        if (at == session.tip) return true
        val after = (session.after(at) ?: return false) + session.pending
        return after.all { e -> e.engine?.steps.orEmpty().none { it.input != null } }
    }

    /** Asks the other player to approve taking the line back to just after [target], with [message]. */
    fun requestUndo(target: String, message: String = "") {
        remember("undo request asked to $target from ${where()}" + (ownUndoBranch()?.let { b -> "; it branches before the open undo request " +
            "${asked(request)} was reached: the line from the assumption ${b.id.take(8)} about this player (assumed ${b.assumed?.input}) goes with " +
            "that request at once, and this one is open instead (HIS-210)" } ?: ""))
        send(GameAction.EngineRequestRewind(target, message))
    }

    /** The other player's request answered: [accept] takes the line back, else it closes. */
    fun answerRequest(accept: Boolean) {
        remember("undo request answered ${if (accept) "yes" else "no"}: ${asked(request)} at ${where()}")
        send(GameAction.EngineAnswerRewind(accept))
    }

    /** Takes the player's own open request back: once; nothing when no request of theirs is open or their cancel of it is
     * already on its way (problem report J6HPKA: a second tap while the first was on its way was refused as a fault). */
    fun cancelRequest() {
        val r = request
        if (r == null || r.by != me.value || cancelling == r) {
            remember("undo request cancel not sent: ${if (r == null || r.by != me.value) "no request of this player's open (${asked(r)})" else "its cancel is on its way"}")
            return
        }
        cancelling = r
        remember("undo request cancelled: ${asked(r)} at ${where()}")
        send(GameAction.EngineCancelRewind)
    }

    /** The open request whose cancel this device sent ([cancelRequest]); forgotten when the request changes. */
    private var cancelling: EngineRewindRequest? = null

    /** What the request dialog shows the player asked (§10): the board at the target when they have seen it, else at
     * their local head with [unseen] ("and actions you haven't seen yet"); never how many events go. */
    data class Preview(val board: GameModel, val unseen: Boolean, val message: String)

    fun requestPreview(): Preview? {
        val r = request?.takeIf { it.by != me.value } ?: return null
        if (session.drafting) return null
        val target = session.indexOf(r.target)
        val local = session.indexOf(session.localHead) ?: return null
        // HIS-005: a point before this device's line is before its local head too: its board from older history (none
        // until its page is in, [requestNeeds])
        if (target == null && older != null) {
            val old = (reach(r.target) as? Reach.State)?.model ?: return null
            return Preview(old, false, r.message)
        }
        val board = if (target != null && target <= local) when (val at = reach(r.target)) {
            is Reach.State -> at.model
            is Reach.Needs -> return null
            Reach.Unknown -> null
        } else null
        return Preview(board ?: session.stateAt(session.localHead) ?: return null, board == null, r.message)
    }

    /** The page of older history the open undo request's preview needs ([requestPreview]), or null: the next older page
     * while its target is before what this device holds, or the page ending at it when its state needs one. */
    fun requestNeeds(): String? {
        val r = request?.takeIf { it.by != me.value } ?: return null
        if (session.drafting) return null
        if (!session.knows(r.target) && older?.holds(r.target) != true) return olderThrough()
        return (reach(r.target) as? Reach.Needs)?.through
    }

    // ---- The server

    /**
     * An engine revision: its accepted [events] in order ([org.asyncttwiz.protocol.GameRevision.engineEvent] and
     * [EngineUpdate.events]) and [update]: a rewind's target, the local heads, the line counter, the open request.
     */
    fun revision(events: List<GameEvent>, update: EngineUpdate?) {
        remember("in ${events.joinToString(",") { it.id }}${update?.target?.let { " rewind $it" } ?: ""}${update?.confirmed?.let { " confirmed $it" } ?: ""}")
        if (needsReload) return
        if (update != null && update.lines > lines) { lines = update.lines; lineBranch = update.lineBranch }
        val target = update?.target
        var elsewhere: GameEvent? = null
        if (update?.reload == true) {
            needsReload = true
            remember("reload at the rewind to $target by ${update.rewoundBy}: the line that stands again is too long to send (${where()})")
            return
        }
        if (target != null) {
            val by = update?.rewoundBy ?: events.firstOrNull()?.author
            // TRN-017: a rewind changes the line under a Resolve chain: it ends
            endChain("rewind")
            // SYS-025: the player's own undo this device showed already ([undoLocally]): nothing more to take back
            val own = by == me.value && localUndos.firstOrNull() == target
            if (own) localUndos.removeAt(0)
            if (by == me.value && undoing == target) undoing = null
            // HIS-297: the line their answer had left stands again after it
            val again = Rewind.standsAgain(events)
            if (own && events.isEmpty() && (localUndos.isNotEmpty() || session.head == target)) {
                remember("own undo to $target already shown")
                if (localUndos.isEmpty()) session.undone()
            }
            else if (own && again && localUndos.isNotEmpty()) {
                session.ignore(events)
                remember("own undo to $target already shown, and gone back past since (to ${localUndos.last().take(8)}): the line standing again there " +
                    "(${events.size} events) isn't followed")
            }
            // HIS-115: their rewind inside their opening re-applied this player's line resting on the assumed keep about them
            else if (by != null && rewoundReapplying(target, PlayerId(by), events)) {}
            else {
                // What the line standing again shares with this one after the target, the passes up to the answer taken back, stays as it is
                val same = if (again && by != me.value) session.after(target)?.let { Rewind.shared(it, events) } ?: 0 else 0
                val at = if (same == 0) target else events[same - 1].id
                val was = session.localHead
                when (val r = session.rewound(at, events.drop(same))) {
                    GameSession.Received.Reload -> { needsReload = true; remember("reload at rewind $target: ${followed()}") }
                    is GameSession.Received.Changed -> {
                        remember("rewind to $target by $by: taken back ${r.takenBack.map { it.id.take(8) }}, " +
                            "discarded ${r.discarded.size}, own pending dropped ${r.dropped.size}")
                        if (again) remember("the line their answer had left stands again after ${at.take(8)} ($same of its events shared): " +
                            "${events.size - same} events, ${events.first().id.take(8)} to ${events.last().id.take(8)}")
                        remember("rewind done, now ${where()}, open ${openDecision()}")
                        if (r.takenBack.isNotEmpty() && by != me.value && by != null) {
                            note(Note.TakenBack(PlayerId(by), r.takenBack))
                            undoShown = true
                        }
                        // An End turn begun since the undo was shown goes on over the line that stands again, up to what the other player did in it (TRN-168)
                        if (!own) endTurnTakenBack(at)
                        else if (again) events.filter { it.author == opponent.value && it.assumed == null }.forEach(::endTurnInterrupted)
                        skipCut(r.discarded, "an undo took the repeat back")
                        if (by == me.value) {
                            // What an undo shown at once took back is gone already ([undoTo]): what waits to be made again was done since
                            if (!own) forgetRemakes()
                            // What they did there since, while the undo was on its way, was made with nothing after the point: it is their answer to
                            // the other player's assumption there, or that assumption's own input
                            if (again) { endTurnDropped(r.dropped); lostMoves(r.dropped) { it in byPlayer } }
                        } else if (again) standAgain(at, was, animated = r.takenBack.isNotEmpty())
                        repeatCut(r.discarded + r.dropped, PlayerId(by ?: me.value))
                    }
                    else -> {}
                }
            }
            // The player's own undo lands where they act next: their device waits for them there (§10); what it took back
            // isn't made again
            // (an own undo's rewind that comes after they went back further inside a repeat leaves them there)
            if (by != me.value || steppingBack.isEmpty()) holdAt = if (by != me.value) null else if (again) target else session.head
            if (by == me.value && !again && !own) forgetRemakes()
        } else if (reapplied(events)) {
            // HIS-115, HIS-116: handled
        } else for (event in events) {
            val r = session.received(event)
            if (madeElsewhere(event) && (r is GameSession.Received.Applied || r is GameSession.Received.Changed)) elsewhere = event
            // TRN-017 (owner 2026-11-07): the other player's real input ends a Resolve chain at once, so the chain never
            // presses over it: the device's next step sees it first (their same event taking the place of this device's
            // own, SYS-077, is that press, not a new input)
            if (event.author == opponent.value && event.assumed == null && event.engine?.steps.orEmpty().any { it.input != null } &&
                (r is GameSession.Received.Applied || r is GameSession.Received.Changed)) {
                opponentInputs++
                endChain("their input ${event.id}")
                endTurnInterrupted(event)
            }
            when (r) {
                GameSession.Received.Reload -> { needsReload = true; remember("reload at ${event.id} on ${event.parentId}: ${followed()}"); break }
                is GameSession.Received.Changed -> {
                    if (r.takenBack.isNotEmpty() && r.discarded.isNotEmpty())
                        note(Note.Branched(PlayerId(event.author), r.discarded.first(), r.takenBack, r.takenBack.filter(::realInput)))
                    endTurnTakenBack(event.parentId)
                    skipCut(r.discarded, "the line branched inside the repeat")
                    repeatCut(r.discarded + r.dropped, PlayerId(event.author), answer = event, unsent = r.dropped)
                }
                is GameSession.Received.Applied -> {
                    endTurnDropped(r.dropped)
                    if (!lostOpening(r.dropped)) lostMoves(r.dropped) { it in byPlayer }
                    // Once it is known which moves are made again: a recording keeps what was said of those
                    repeatCut(r.dropped, PlayerId(event.author), answer = event, unsent = r.dropped)
                }
                // Owner 2026-11-07 (SYS-077): the other player's event is the device's own pending one but for who made it
                // (their assumption of this answer, or their own answer this device assumed): it takes its place, the board
                // and anything open on it untouched; the server drops the pending event as its duplicate
                is GameSession.Received.Adopted -> {
                    remember("adopted ${event.id} for ${r.mine.id}" + (r.mine.everyChoice?.let { on -> ", which had said that every choice is ${if (on) "" else "no longer "}asked: " +
                        (session.pending.firstOrNull { it.everyChoice == on }?.let { "${it.id.take(8)}, made on it, says so now" } ?: "their next event says so") } ?: "") +
                        (event.everyChoice?.let { on -> ", which says that the other player is ${if (on) "" else "no longer "}asked every choice" } ?: ""))
                    adoptMoments(r.mine.id, event.id)
                    byPlayer.remove(r.mine.id)
                    if (endTurnFirst == r.mine.id) endTurnFirst = event.id
                    adopted[r.mine.id] = event.id
                    if (adopted.size > MAX_ORIGINS) adopted.remove(adopted.keys.first())
                }
                else -> {}
            }
        }
        // The other player's mode as their latest own event recorded it, then as the server says it now (owner 2026-11-06)
        for (event in events) if (event.author == opponent.value && event.assumed == null) event.mode?.let { opponentMode = it }
        update?.modes?.let(::modes)
        update?.assumes?.let(::assumes)
        update?.autoplays?.let(::autoplays)
        if (update != null) {
            // What the server says of this player while a step back of theirs is on its way is older than their view ([stepBack])
            for ((account, head) in update.localHeads) if (account != me.value || steppingBack.isEmpty()) heads[PlayerId(account)] = head
            update.steppedBack?.let { by -> steppedBack(PlayerId(by), update.localHeads[by]) }
            reportAgain()
            if (request != update.rewindRequest) remember("undo request now: ${asked(update.rewindRequest)} (was ${asked(request)})")
            request = update.rewindRequest
            if (cancelling != request) cancelling = null
            // The server confirmed where this device branched: it can't follow (the rules agree, so only after a fault)
            // (one confirmed before a step back of the player's own still on its way is where they branched after it)
            if (steppingBack.isEmpty() && update.confirmed?.let(session::supersedes) == true) { needsReload = true; remember("reload: ${update.confirmed} superseded") }
        }
        events.forEach { byPlayer.remove(it.id) }
        elsewhere?.let(::actedElsewhere)
        checkDraft()
        if (needsReload) return
        followServer()
        showResultOks()
        skipOn()
        trim()
        settleQueuedUndo()
    }

    /** Whether the player made [event], an input, on another device of theirs: what is made on this one is in [origins]. */
    private fun madeElsewhere(event: GameEvent): Boolean =
        event.author == me.value && event.assumed == null && event.id !in origins && event.engine?.steps.orEmpty().any { it.input != null }

    /** STK-277: the player made [event] on another device of theirs: where every choice is asked of them from here on, it is for a macro recorded or repeated there, not here ([askedHere]). It
     * stays this device's as long as they act only here, though the other player's response ends it: their rounds may stand again, with it (HIS-297). */
    private fun actedElsewhere(event: GameEvent) {
        if (!askedHere) return
        askedHere = false
        if (askedElsewhere) macroLog("every choice is asked for another device of the player's from ${event.id.take(8)} on: Control here too until it ends (set: ${settings.mode::class.simpleName})")
    }

    /**
     * HIS-297 (owner, 2026-12-24): the other player took back the answer that had taken this player's line back, which stands again after [base]:
     * what this player had seen of it shows again at once, up to their own last event of it, or to [was], where they stood, when that is further on. It opens
     * nothing a second time but a panel the answer had closed; what comes after plays as anything new.
     */
    private fun standAgain(base: String, was: String, animated: Boolean) {
        syncReveals()
        val upTo = Rewind.standsAt(me, was, base, session.buffered)
        var shown = 0
        if (session.buffered.any { it.id == upTo }) while (session.localHead != upTo) {
            val next = session.showNext()
            shown++
            // What it showed was seen before
            if (next.id !in revealsCut) { revealsSeen += next.id; revealsTip = session.tip } else syncReveals()
        }
        revealsCut.clear()
        if (!session.behind) pausing = false
        if (!left && catchUp && session.buffered.none { it.author != me.value && !okOnly(it) }) catchUp = false
        // The undo itself animates once from the board it took back to the one shown now; with nothing of it shown, there is nothing to animate
        if (shown > 0 && !animated) leapt = true
        remember("what this player had seen of the line that stands again shows at once: $shown events after ${base.take(8)}, up to ${upTo.take(8)}, " +
            "${session.buffered.size} more to show, ${viewState()}")
    }

    /**
     * HIS-115, HIS-116: whether [events] are the server's re-apply of this player's line on the other player's opening move
     * (its first event, made on an earlier event of the line, without a new line, where this player's assumption followed),
     * and if so follows it: the shown state goes to the event made from the one it was on, without a take-back of what
     * stands and without a note (HIS-193; owner, 2026-12-29); what was taken back goes back as a branch
     * ([Note.Branched]). This player's moves on their way meanwhile are made again on the re-made events when they still
     * apply there (the same decision), else dropped with the usual note. Logged in full.
     */
    private fun reapplied(events: List<GameEvent>): Boolean {
        val first = events.firstOrNull() ?: return false
        if (first.author == me.value || first.startsLine != null || session.knows(first.id)) return false
        val at = session.indexOf(first.parentId) ?: return false
        if (first.parentId == session.head) return false
        val next = session.events.getOrNull(at + 1) ?: return false
        if (next.assumed?.assumedBy != me) return false
        return followReapply(first.parentId, events, PlayerId(first.author), first)
    }

    /**
     * HIS-115 (first turn during mulligans §3.6): whether the other player's rewind to [target] ([by], with its new
     * [events]) re-applied this player's line, which rested on their assumed keep about [by] after their opening events the
     * rewind took back ([Rewind.reapplies] on this device's line; the server marks the events made again,
     * [GameEvent.carriedFrom]); if so it is followed as any re-apply ([followReapply]): what stands doesn't go back, what
     * doesn't is taken back as a branch ("<name> responded — your Ember Echo was taken back"). A rewind that made nothing
     * again is an ordinary one.
     */
    private fun rewoundReapplying(target: String, by: PlayerId, events: List<GameEvent>): Boolean {
        if (by == me || events.none { it.carriedFrom != null }) return false
        val after = session.after(target) ?: return false
        if (session.drafting) session.abandon()
        val at = session.stateAt(target)?.let { Rewind.reapplies(it, after, by) } ?: return false
        remember("rewind to ${target.take(8)} by ${by.value.take(8)} took back their ${at} opening event(s) and re-applied this player's line")
        return followReapply(target, events, by, null)
    }

    /**
     * Follows the server's re-apply of this player's line after [parent] ([events]: the other player's opening move [first],
     * or with none their rewind's events, then the events made again): see [reapplied] and [rewoundReapplying].
     */
    private fun followReapply(parent: String, events: List<GameEvent>, by: PlayerId, first: GameEvent?): Boolean {
        // The moves of this player's own on their way, carried to the re-made events (the board they were made on, by place)
        val pending = session.pending.filter { it.id in made && it.author == me.value && it.assumed == null }
        val madeOn = pending.firstOrNull()?.let { p -> session.pending.firstOrNull()?.let { session.stateAt(p.parentId) } }
        val before = where()
        // What this player has open and closed of the old line, before it goes (HIS-154)
        syncReveals()
        val r = session.reapplied(parent, events)
        if (r == null) { needsReload = true; remember("reload at re-apply by ${by.value.take(8)} on $parent: ${followed()}"); return true }
        val again = events.filter { it.carriedFrom != null || it.assumed != null }
        remember("re-apply by ${by.value.take(8)}: ${first?.let { "${it.id.take(8)} (${it.engine?.steps?.firstNotNullOfOrNull { s -> s.input }})" } ?: "their rewind"} on " +
            "${parent.take(8)}, ${again.size} made again (${again.joinToString { "${it.carriedFrom?.take(8) ?: "-"}→${it.id.take(8)}" }}), " +
            "was $before, now ${where()}, head carried ${r.carried}, taken back ${r.takenBack.map { it.id.take(8) }}, own pending dropped ${r.dropped.size}")
        keepSeen(events)
        // What the old events were for this device, the new ones are
        for (e in events) {
            val old = e.carriedFrom ?: continue
            origins[old]?.let { origins[e.id] = it }
            made[old]?.let { made[e.id] = it }
            foldedPress[old]?.let { foldedPress[e.id] = it }
            if (old in assumeTaps) assumeTaps += e.id
            if (endTurnFirst == old) endTurnFirst = e.id
            if (endTurnAt == old) endTurnAt = e.id
        }
        opponentInputs++
        endChain("their input ${first?.id ?: "rewind to $parent"}")
        // Their own opening events a rewind took back aren't this player's to be told about as taken back
        // (nor, with the event this player was on made again, an assumption of theirs the other player's own answer took the place of: a stand-in
        // bottom choice, no companion)
        val takenBack = if (r.carried) emptyList() else r.takenBack.filter { first != null || it.author != by.value }
        if (takenBack.isNotEmpty()) note(Note.Branched(by, r.discarded.first(), takenBack, takenBack.filter(::realInput)))
        endTurnTakenBack(parent)
        // §3.5: the player's moves on their way, made again on the board now when the same decision waits there, by place
        if (madeOn != null) {
            val keyOld = Host.loopKey(madeOn.engine, me)
            val keyNew = Host.loopKey(model.engine, me)
            for (p in pending) {
                val (inputs, table) = made.getValue(p.id)
                val carried = inputs.map { Reapply.carry(it, keyOld, madeOn.engine.pending?.decision, keyNew, model.engine.pending?.decision) }
                if (carried.any { it.input == null } || keyOld != keyNew) {
                    remember("re-apply: own move ${inputs.firstOrNull()} on its way no longer applies: " +
                        (carried.firstNotNullOfOrNull { it.why } ?: "the position it was made on differs as this player could tell"))
                    note(Note.Refused("stale"))
                    break
                }
                lost += p.id
                remaking += Lost(p.id, "", model.engine.deepCopy(), carried.mapNotNull { it.input }, table, first = false)
                remember("re-apply: own move ${inputs.firstOrNull()} on its way made again on ${session.tip.take(8)}")
                break
            }
        }
        return true
    }

    /** The server refused [action] for [reason]. */
    fun refused(action: GameAction, reason: String) {
        remember("refused ${action::class.simpleName} ${(action as? GameAction.Submit)?.submission?.id ?: (action as? GameAction.EngineSeen)?.eventId
            ?: (action as? GameAction.EngineRewind)?.target ?: (action as? GameAction.EngineRequestRewind)?.target
            ?: (action as? GameAction.EngineStepBack)?.eventId} $reason")
        when (action) {
            is GameAction.Submit -> {
                val submission = action.submission
                if (confirming.remove(submission.id)) return
                // SYS-025: an event the player's own undo took back already; the server's answer to the undo follows
                if (session.ghost(submission.id)) return
                val mine = byPlayer.remove(submission.id)
                val refused = session.refused(submission.id)
                if (refused == GameSession.Received.Reload) { needsReload = true; remember("reload at refused ${submission.id}: ${followed()}") }
                if (refused is GameSession.Received.Applied) endTurnDropped(refused.dropped)
                // "newLine": made on a point the other player's assumption about the player follows, without a new line
                // (sent before it reached the device): lost in the same race, answered at that assumption ([remake])
                // Autoplay (owner 2026-12-06): an assumption of the other player's remembered answer made on an old copy of
                // their autoplay; the server's update brings the new one
                if (reason == Authority.AUTOPLAY_CHANGED) remember("assumption of their remembered answer refused: their autoplay changed; waiting for the update")
                val race = reason == "stale" || reason == "newLine" || reason == Authority.AUTOPLAY_CHANGED
                val again = race &&
                    ((refused is GameSession.Received.Applied && (lostOpening(refused.dropped) ||
                        lostMoves(refused.dropped) { it == submission.id && mine || it in byPlayer })) ||
                        submission.id in redeclared || submission.id in lost)
                redeclared.remove(submission.id)
                lost.remove(submission.id)
                if (submission.acts.isEmpty() && reason == "stale") retry += Retry(submission.table, submission.parentId)
                // The player's own action is never dropped silently (an opening declaration is made again instead); the
                // device's own passes and assumptions lost in the expected races are (I-D56 §8)
                else if ((!race || mine) && !again) note(Note.Refused(reason,
                    madeOn(submission.acts.mapNotNull { (it as? Act.Perform)?.takeIf { p -> !p.assumed }?.input })))
                checkDraft()
            }
            is GameAction.EngineRewind -> {
                if (undoing == action.target) undoing = null
                // SYS-025: an undo this device showed already isn't the server's: the game loads again
                if (localUndos.remove(action.target)) { needsReload = true; localUndos.clear(); remember("reload: own undo to ${action.target} refused, $reason") }
                // The player stands there and nothing of theirs is after it: the undo was made already, or what it was to take back never reached the server
                if (reason == "noChange") remember("own undo to ${action.target}: nothing of the player's is left there to take back")
                else note(if (reason == "requestNeeded") Note.RequestNeeded(action.target) else Note.Refused(reason))
            }
            is GameAction.EngineStepBack -> {
                steppingBack.remove(action.eventId)
                // Its place left the line meanwhile (an undo, a branch): the view followed that already
                if (!session.knows(action.eventId)) macroLog("step back to ${action.eventId.take(8)} refused ($reason): its place is gone from the line (${where()})")
                else { needsReload = true; macroLog("reload: step back to ${action.eventId.take(8)} refused, $reason (${where()})") }
                note(Note.Refused(reason))
            }
            // The player's seat isn't before it there. A refusal changes nothing on the server and brings no revision, so
            // sending it again by itself would only repeat at the speed of the network ([reportAgain] says when it goes again)
            is GameAction.EngineSeen -> if (reported == action.eventId) reportRefused = action.eventId
            // A refused settings change is taken back on the device, so its later changes aren't made on it
            is GameAction.EngineSettings -> {
                val sent = sentSettings.lastOrNull { it.first == action.settings }
                if (sent != null && settings == sent.first) {
                    remember("settings refused ($reason): back to the settings before"); settings = sent.second
                    for (line in Autoplays.changes(sent.first.autoplay, sent.second.autoplay)) autoplayAnswers?.invoke("own autoplay back after a refusal: $line")
                }
                sentSettings.removeAll { it.first == action.settings }
                autoplaySent.remove(action.settings.autoplay)
                note(Note.Refused(reason))
            }
            // J6HPKA: a cancel the server finds nothing to cancel for (the request was closed already: answered, cancelled from
            // this device a moment before, or gone with a branch) did what it was for
            GameAction.EngineCancelRewind -> {
                cancelling = null
                if (reason == "inapplicable") remember("undo request cancel found no request open: already closed, nothing to tell")
                else note(Note.Refused(reason))
            }
            else -> note(Note.Refused(reason))
        }
        settleQueuedUndo()
    }

    /**
     * The player's own opening declarations among [dropped] (their own events the server didn't take: the other player's
     * declaration came first, both declaring at the same time, TRN-027), kept to be made again on it ([redeclare]); the
     * events after the first that isn't one are lost as any dropped events are. Whether any were kept.
     */
    private fun lostOpening(dropped: List<GameEvent>): Boolean {
        // The model is back at the point the first of them was made on
        if (dropped.isEmpty() || model.engine.turn.number != 0) return false
        val kept = dropped.asSequence().map { e ->
            val input = e.engine?.steps?.firstNotNullOfOrNull { it.input }
            e to if (e.author != me.value || e.assumed != null) null
            else when (input) {
                is Input.SetupAnswer -> input.answer.takeIf { input.player == me }
                is Input.Answer -> input.answer
                else -> null
            }
        }.takeWhile { it.second != null }.toList()
        if (kept.isNotEmpty() && redeclaring.isEmpty()) redeclareAfter = dropped.first().parentId
        // TRN-027 (merge gate 2026-11-21): which declarations lost the race and wait to be made again, after which event
        if (kept.isNotEmpty()) remember("opening lost the race on ${dropped.first().parentId}: ${kept.map { "${it.first.id} ${it.second}" }} " +
            "made again after $redeclareAfter, ${dropped.size - kept.size} other dropped")
        redeclaring += kept.mapNotNull { it.second }
        kept.forEach { redeclared += it.first.id }
        if (redeclared.size > MAX_ORIGINS) redeclared.clear()
        return kept.isNotEmpty()
    }

    /** A move of the player's own ([inputs], [table]) made on [madeOn] (the engine state shown when they made it) on
     * [parent], which the server didn't take: another event came first. [first]: made right on [parent], the point where
     * the server took the other player's event instead. */
    private class Lost(val event: String, val parent: String, val madeOn: GameState, val inputs: List<Input>, val table: List<TableChange>,
        val first: Boolean)

    /**
     * Owner, 2026-11-04 (SYS-011): the player's own moves among [dropped] (their events the server didn't take because the
     * other player's event came first; [mine]: made by the player's action, by event id) past the opening, each with the
     * state it was made on, kept to be made again on the other player's event when the same decision still waits for the
     * player there ([remake]). The device's own steps and assumptions among them are lost as before. Whether any were kept.
     */
    private fun lostMoves(dropped: List<GameEvent>, mine: (String) -> Boolean): Boolean {
        // The model is back at the point the first of them was made on
        val own = dropped.filter { e -> e.author == me.value && e.assumed == null && mine(e.id) && e.id in made }
        if (own.isEmpty()) return false
        val walk = model.copy()
        var kept = false
        for (e in dropped) {
            // Opening declarations are [lostOpening]'s
            if (e in own && walk.engine.turn.number != 0) {
                val (inputs, table) = made.getValue(e.id)
                remaking += Lost(e.id, dropped.first().parentId, walk.engine.deepCopy(), inputs, table, first = e === dropped.first())
                lost += e.id
                kept = true
            }
            try { walk.apply(e) } catch (_: IllegalStateException) { break }
        }
        if (lost.size > MAX_ORIGINS) lost.clear()
        return kept
    }

    /**
     * Makes the player's own moves the server took the other player's event before ([lostMoves]) again, once that event
     * is in and shown: each on the board now when it is still the same decision as where they made it
     * ([sameDecision]), as if just tapped; otherwise it isn't taken and the player is told (SYS-012's note), and the rest
     * (made on it) are dropped with it.
     */
    private fun remake(): Boolean {
        if (remaking.isEmpty() || needsReload || session.drafting || requestHolds || queuedUndo != null) return false
        val first = remaking.first()
        // Spec rule 6 (owner 2026-11-06): the event the server took instead is the other player's device assuming the
        // player's answer there (a press of Assume): the player is still at that decision, and the move is their answer to
        // it, made at the stop there ([lateAnswerAt]): the same answer confirms the assumption, anything else (a second
        // spell while holding priority in Control) branches (HIS-097)
        var answered = false
        val late = lateAnswerAt()
        if (late != null && session.buffered.none { it.id == late }) {
            // HIS-297: the view went past it already: the server took the move as the answer it assumed (a pass made right after an undo, before the
            // line it brought back was here), or the player answered there on another device
            remaking.removeAt(0)
            if (!assumedAlready(first.parent, first.inputs)) {
                remember("remake dropped: ${first.inputs.firstOrNull()} at $late, already answered${if (remaking.isEmpty()) "" else ", ${remaking.size} more with it"}")
                note(Note.Refused("stale"))
                remaking.clear()
            } else remember("remake ${first.inputs.firstOrNull()}: the server took it as the answer assumed in $late")
            return false
        }
        if (late != null) {
            // Wait for playback to reach it
            if (!session.behind || session.buffered.first().id != late) return false
            remember("remake ${first.inputs.firstOrNull()}: answers the assumption $late")
            val again = remade(first)
            remaking.removeAt(0)
            if (again !is Acted.Sent && again !is Acted.Confirmed) {
                note(Note.Refused("stale"))
                if (remaking.isNotEmpty()) remember("remake dropped ${remaking.size} more")
                remaking.clear()
                return false
            }
            if (remaking.isEmpty()) return true
            answered = true
        }
        // Wait for the event the server took instead (a refusal can come before it) and for it to be shown; also while the
        // point the moves were made after is still one of the device's own events on its way (a refusal can come before
        // its confirmation too): compared on the board there, before the other player's event, they were dropped.
        // Except (e2e CombatHoldTest, 2026-11-10) where that point is the other player's event that took the place of the
        // device's own one (SYS-077, [adopted]): the moves were sent on the device's own event, which the server refused
        // in the race, so the event the server took instead is that one, here and shown; nothing else is coming for them
        else if ((session.head == first.parent && first.parent !in adopted.values) || session.behind ||
            session.pending.any { it.id == first.parent }) return false
        if (!answered && session.head == first.parent) remember("remake on ${first.parent.take(8)}, which took the place of the device's own event")
        val moves = remaking.toList()
        remaking.clear()
        for ((n, move) in moves.withIndex()) {
            // Each later move is compared where the device's own steps after the one before leave it, as they did on the
            // line it was made on (the other player's passes it assumed, the player's own passes by their mode): a pass
            // To combat and the attack after it are both made again (e2e DamageDivisionTest)
            if (n > 0 || answered) steps()
            val again = if (!sameDecision(move.madeOn, model.engine)) null else {
                remember("remake ${move.inputs.firstOrNull()}")
                remade(move)
            }
            if (again !is Acted.Sent) {
                note(Note.Refused("stale"))
                if (moves.size > n + 1) remember("remake dropped ${moves.size - n - 1} more")
                return n > 0 || answered
            }
        }
        return true
    }

    /** [move] made again on the board now, as if just tapped: its table changes on the table now (a declaration ends the
     * staging as it stands here; the staging, an event of its own lost with it, may not be made again yet: then there is
     * nothing to end); null when one no longer applies. */
    private fun remade(move: Lost): Acted? {
        val table = rebase(model, move.table)?.filterNot { c ->
            c is TableChange.AttackDraft && c.before == c.after || c is TableChange.BlockDraft && c.before == c.after
        } ?: return null
        val rest = ArrayDeque(move.inputs.drop(1))
        (move.inputs.first() as? Input.PassPriority)?.let { pass ->
            if (Stops.stop(model.engine, pass.player)) ownMainPass?.invoke("a press lost in a race, made again")
        }
        return act(move.inputs.first(), table, { rest.removeFirstOrNull() }, null)
    }

    /**
     * Spec rule 6 (owner 2026-11-06): when the first of the player's moves lost in a race ([remaking]) was made right on the
     * point where the server took the other player's assumption about them instead (their device's automatic Assume), that
     * assumption: playback stops there whatever the player's mode ([stopAt]), and the move is made there as their answer
     * ([remake]). Null otherwise.
     */
    private fun lateAnswerAt(): String? {
        val first = remaking.firstOrNull()?.takeIf { it.first } ?: return null
        val next = session.after(first.parent)?.firstOrNull() ?: return null
        return next.id.takeIf { assumedAboutMe(next) != null && next.author == opponent.value }
    }

    /**
     * SYS-077: whether the main line's event right after [parent] is the other player's device's assumption (HIS-096) of
     * [inputs], the player's own one-input answer there (the same input, [Acceptance.same]): what the player meant to do
     * there is done.
     */
    fun assumedAlready(parent: String, inputs: List<Input>): Boolean {
        val input = inputs.singleOrNull() ?: return false
        val next = session.after(parent)?.firstOrNull() ?: return false
        val step = next.assumed ?: return false
        if (next.author != opponent.value || step.assumedBy != opponent || Acceptance.assumedAbout(step, next, players) != me) return false
        return step.input?.let { Acceptance.same(it, input) } == true
    }

    /**
     * HIS-109, SYS-012 (owner problem report E48RDE): whether this device's event right after [parent] on its line (its
     * pending events first, then the main line) is its own automatic press of [input], made by itself: the player's pass
     * by their mode, or its assumption of the other player's answer (never one a tap of theirs made, SYS-011's quick second
     * tap). A tap made on the board at [parent] whose input is that one is the same press, already made there: nothing
     * more to make or tell. Only the event right after [parent] counts, so such a tap never acts at a later point (the
     * next Stack item).
     */
    fun pressedByItself(parent: String, input: Input): Boolean {
        // [parent] itself may be an event of the device's whose place the other player's same event took (SYS-077)
        val at = adoptedAs(parent) ?: parent
        val next = session.pending.firstOrNull { it.parentId == at } ?: session.after(at)?.firstOrNull() ?: return false
        if (next.author != me.value) return false
        val step = next.engine?.steps?.firstOrNull { it.input != null } ?: return false
        val automatic = when (step.assumedBy) {
            null -> origins[next.id] == false
            me -> next.id !in assumeTaps
            else -> false
        }
        return automatic && step.input?.let { Acceptance.same(it, input) } == true
    }

    /**
     * HIS-109, SYS-012 (a full e2e run, 2026-11-08): [pressedByItself] for a tap on the board of the player's own action
     * shown at its performed point (SYS-025), standing on [parent]: whether the first thing the device folded into that
     * action's event by itself is [input]. That is the very press the board offered, already made there. Only for such a
     * board: on the board before the action, the same input meant something else (a pass instead of the action).
     */
    fun pressedInAction(parent: String, input: Input): Boolean {
        val at = adoptedAs(parent) ?: parent
        // The other player's table-only events may have slipped in under the action (they commute)
        val line = session.after(at)?.plus(session.pending) ?: session.pending.dropWhile { it.id != at }.drop(1)
        val action = line.firstOrNull { e -> e.engine?.steps.orEmpty().any { it.input != null } } ?: return false
        return foldedPress[action.id]?.let { Acceptance.same(it, input) } == true
    }

    /**
     * Makes the player's opening declarations the server took the other player's before ([lostOpening]) again: the other
     * player's opening declarations shown at once (both declare at the same time, nothing to play back), then each of
     * the player's own made on them as if just tapped (at a stop where the other player assumed it, it confirms it).
     * Waits for the event the server took instead (made again on the same event, it would only be refused again). When
     * the opening no longer asks it (or it is refused) it isn't taken, and the player is told (SYS-012's note).
     */
    private fun redeclare() {
        if (redeclaring.isEmpty() || needsReload || session.drafting || requestHolds) return
        if (session.head == redeclareAfter) return
        while (session.behind && !catchUp && model.engine.turn.number == 0 && stopAt(session.buffered.first()) == null) session.showNext()
        if (session.behind && status !is Status.Stopped) return
        val answers = redeclaring.toList()
        redeclaring.clear()
        for (answer in answers) {
            val input = openingInput(answer)
            remember("redeclare $answer${if (input == null) ": no longer asked" else ""}")
            val acted = input?.let { act(it) }
            // TRN-027 (merge gate 2026-11-21): what the declaration made again was made on, for the problem report
            remember("redeclared $answer: ${(acted as? Acted.Sent)?.event?.let { "sent ${it.id} on ${it.parentId}" } ?: acted}")
            if (acted !is Acted.Sent && acted !is Acted.Confirmed) { note(Note.Refused("stale")); return }
        }
    }

    /** The input declaring the player's own opening [answer] now: the answer to the open decision when it is theirs,
     * else their declaration ahead of it ([Input.SetupAnswer]); null outside the opening or when neither is listed. */
    fun openingInput(answer: arcanum.engine.decision.Answer): Input? {
        val s = model.engine
        if (s.turn.number != 0) return null
        val d = s.pending?.decision
        if (d != null && Host.decider(s, d.player) == me) return Input.Answer(d.id, answer)
        return Input.SetupAnswer(me, answer).takeIf { Engine.options(s, me, EnginePreferences.of(s)).any { it is Input.SetupAnswer && it.player == me } }
    }

    /** The server moved this player's local head ahead of the shown state (a rewind, or a confirmation it took): the
     * device shows up to it. */
    private fun followServer() {
        val server = heads[me] ?: return
        val at = session.indexOf(server) ?: return
        var followed = 0
        while (session.behind && (session.indexOf(session.localHead) ?: Int.MAX_VALUE) < at && !session.drafting) {
            session.showNext()
            catchUp = false
            followed++
        }
        if (followed == 0) return
        // HIS-112, HIS-113, HIS-095 (prod reports 3LL6UZ, 3UQ9DY, 2026-11-16: the player went on in the game on their phone
        // too): what this device held its view on (a play shown, a combat's hold) or paused playback for was watched and
        // answered on another device of the player's: it holds the view no more, and the pause ends
        syncReveals()
        if (showsOpen.isNotEmpty()) {
            remember("view holds closed, the server moved this player's head on by $followed events (another device of theirs): " +
                showsOpen.map { it.event.take(8) })
            showsOpen.clear()
        }
        if (pausing) { pausing = false; remember("playback pause ended: the server moved this player's head on by $followed events") }
    }

    /** Forgets events well before both local heads (the device keeps [KEPT_EVENTS] of them for undo and previews); once
     * older history was loaded ([older]) they join it instead, so what was reached stays reachable. */
    private fun trim() {
        // HIS-110: never past an open reveal's event: a panel is closed only by its OK or by the reveal being taken back
        // Macros (owner 2026-12-23): nor past what either player may still go back over inside a repeat ([StepBack])
        val line = session.events
        val repeats = listOf(me to session.localHead, opponent to heads[opponent]).mapNotNull { (who, head) ->
            val at = head?.let(session::indexOf) ?: return@mapNotNull null
            StepBack.reach(line.subList(0, at + 1), who).takeIf { it > 0 }?.let { at - it }
        }
        val earliest = ((listOfNotNull(session.localHead, heads[opponent]) + revealsOpen.map { it.event }).mapNotNull(session::indexOf) + repeats)
            .minOrNull() ?: return
        val cut = earliest - KEPT_EVENTS
        if (cut < 0) return
        val from = session.lineStart
        val moved = session.events.take(cut + 1)
        session.trim(session.events[cut].id)
        older?.let { o ->
            val held = o.events.size
            o.trimmed(from, moved)
            // HIS-111: what the trim did to the older history loaded (a first page on its way joins the line through these)
            if (held > 0 || o.waitingTrimmed > 0) remember("trimmed ${moved.size} events, line start ${from.take(8)} → " +
                "${session.lineStart.take(8)}: older history " +
                if (held > 0) "$held → ${o.events.size} events" else "waits for its first page with ${o.waitingTrimmed} trimmed")
        }
    }

    // ---- Older history (HIS-111, HIS-099: the timeline and Undo reach the game's first event)

    /** What [reach] finds for a main-line event. */
    sealed interface Reach {
        /** The state there (a copy: the shown state is unchanged). */
        data class State(val model: GameModel) : Reach
        /** Known, but its state needs the page of older history ending at [through] ([addPage]). */
        data class Needs(val through: String) : Reach
        /** Not an event of the main line this device holds (or a draft is open). */
        data object Unknown : Reach
    }

    /** The main line this device holds before its session's line ([OlderHistory.events]), oldest first. */
    val olderEvents: List<GameEvent> get() = older?.events.orEmpty()

    /** Whether [olderEvents] begin with the game's first event (nothing older to load). */
    val olderComplete: Boolean get() = older?.complete == true || session.lineStart == rootId

    /** The event the next older page of the main line ends at, or null when there is nothing older (or no [older]). */
    fun olderThrough(): String? = older?.asking(session.lineStart, rootId)

    /** Takes in the server's [page] of older history ([OlderHistory.add]); false when it doesn't fit. */
    fun addPage(page: org.asyncttwiz.protocol.EngineHistoryPage): Boolean {
        val before = older?.events?.size ?: 0
        val ok = older?.add(page, session.lineStart, rootId) == true
        val now = older?.events?.size ?: 0
        // HIS-111: whether it joined the line (the timeline and the Undo dialog show it) or is kept for states only
        remember("older page to ${page.through}: " + when {
            !ok -> "refused"
            now > before -> "taken, older history $before → $now events" +
                (older?.joined?.takeIf { it > 0 && before == 0 }?.let { ", joined through $it trimmed meanwhile" } ?: "")
            else -> "taken, kept for states only (line start ${session.lineStart.take(8)})"
        })
        return ok
    }

    /**
     * The state at main-line event [id] for timeline mode and the Undo dialog: going back from the shown state when that
     * is exact ([GameSession.stateAt]), else from a page of older history ([OlderHistory.stateAt]: a checkpoint and at
     * most a page of events), never from the game's start.
     */
    fun reach(id: String): Reach {
        if (session.drafting) return Reach.Unknown
        if (session.knows(id)) session.stateAt(id)?.let { return Reach.State(it) }
        else if (older?.holds(id) != true) return Reach.Unknown
        val h = older ?: return Reach.Unknown
        if (id == rootId) return Reach.Unknown
        return h.stateAt(id)?.let { Reach.State(it) } ?: Reach.Needs(id)
    }

    /** The main-line events after [target] up to the head, from [olderEvents] on when it is one of them; null when
     * [target] isn't known. */
    fun lineAfter(target: String): List<GameEvent>? {
        session.after(target)?.let { return it }
        val held = olderEvents
        val at = held.indexOfFirst { it.id == target }
        if (at < 0) return null
        return held.subList(at + 1, held.size) + session.events
    }

    /** HIS-084: after the player's own undo to a point before this device's line (a reload brought it here), the device
     * passes nothing for them at the head until they act, as after any undo of theirs. */
    fun holdAtHead() { holdAt = session.localHead }

    /** What the device sends now (drained): its actions in order, and a local-head report when the shown head moved
     * (at once where playback stops or reaches the head, else at most every [SEEN_EVERY_MS]). */
    fun take(now: Long): List<GameAction> {
        this.now = now
        report(now, urgent = !session.behind || status is Status.Stopped)
        return outbox.toList().also { outbox.clear() }
    }

    /** Reports the shown head when it is ahead of the server's (throttled unless [urgent]). */
    private fun report(now: Long, urgent: Boolean) {
        if (holding) return
        val local = session.localHead
        val server = heads[me]
        // The server's head on one of the device's own events still pending is past anything shown
        val ahead = server == null || (session.pending.none { it.id == server } &&
            (session.indexOf(local) ?: -1) > (session.indexOf(server) ?: -1))
        if (undoShown) {
            undoShown = false
            if (local == server) {
                remember("out EngineSeen $local (undo shown)")
                outbox += GameAction.EngineSeen(local)
                reported = local; reportedAt = now
                return
            }
        }
        if (local != reported && local != server && ahead && (urgent || now - reportedAt >= SEEN_EVERY_MS)) {
            remember("out EngineSeen $local")
            outbox += GameAction.EngineSeen(local, from = server)
            reported = local; reportedAt = now
        }
    }

    /** A refused report goes again on the server's word only: a revision since says the player's seat is still before it
     * (its event has reached the server's line since). Only a revision does this and a refused report makes none, so it
     * can't feed itself. */
    private fun reportAgain() {
        val refused = reportRefused ?: return
        val seat = heads[me]?.let(session::indexOf) ?: return
        val at = session.indexOf(refused) ?: return
        if (seat < at && reported == refused) { reported = null; reportRefused = null }
    }

    /** What happened that the player is told once (drained). */
    fun notes(): List<Note> = notes.toList().also { notes.clear() }

    private fun send(action: GameAction) {
        // The server takes assumptions only from a local head it knows (I-D56 §6, §11): the shown head's report goes first
        // (an undo is judged from there too: what of the line the player has been shown)
        if (action is GameAction.Submit || action is GameAction.EngineRewind) report(now, urgent = true)
        if (action is GameAction.Submit) catchUp = false
        remember("out ${action::class.simpleName}${(action as? GameAction.Submit)?.submission?.let { " ${it.id} on ${it.parentId}" }
            ?: (action as? GameAction.EngineRewind)?.let { " ${it.target}" } ?: (action as? GameAction.EngineRequestRewind)?.let { " ${it.target}" }
            ?: (action as? GameAction.EngineStepBack)?.let { " ${it.eventId}" }
            ?: (action as? GameAction.EngineAnswerRewind)?.let { " ${it.accept}" } ?: ""}")
        outbox += action
    }

    private fun note(note: Note) {
        remember("note ${note::class.simpleName}" + when (note) {
            is Note.Refused -> " ${note.reason}"
            is Note.RequestNeeded -> " ${note.target}"
            is Note.TakenBack -> " by ${note.by.value}: ${note.takenBack.size} events"
            is Note.Branched -> " by ${note.by.value}: ${note.takenBack.size} events"
        })
        notes += note
    }

    private fun confirmable(): Boolean = !final() && me !in model.table.resultOks

    /** TRN-065: the result is final: both OKs stand on what the rules gave, or a player's own action ended the game. */
    private fun final(): Boolean = endedBy() != null || players.all { it in model.table.resultOks }

    /** Whether the shown state is a final result. */
    private fun isFinal(): Boolean = Engine.result(model.engine) != null && final()

    /** The concession on the line, if any; the player's own still on its way counts (TRN-065, owner 2026-11-09: their table
     * shows them waiting for the other player's OK at once, never an OK of their own to press). */
    private fun concession(): PlayerId? = (session.events + session.pending)
        .firstNotNullOfOrNull { e -> e.engine?.steps.orEmpty().firstNotNullOfOrNull { (it.input as? Input.Concede)?.player } }

    /** The event accepting the other player's suggestion (TRN-047), if any; the player's own still on its way counts. */
    private fun agreement(): GameEvent? =
        (session.events + session.pending).lastOrNull { e -> e.engine?.steps.orEmpty().any { it.input is Input.AgreedResult } }

    /** TRN-065 (owner 2026-11-07): who made the result final by their own action: the conceder, or the player who accepted a
     * suggestion (it ends the game at once, as a concession does). */
    private fun endedBy(): PlayerId? = concession() ?: agreement()?.let { PlayerId(it.author) }

    /** How the game reported [result] on [s] ended (LOB-126's endings). */
    private fun ending(s: GameState, result: GameResult): org.asyncttwiz.protocol.MatchEnding {
        concession()?.let { return org.asyncttwiz.protocol.MatchEnding.Conceded(it.value) }
        agreement()?.let { e -> return org.asyncttwiz.protocol.MatchEnding.Agreed(
            e.table.firstNotNullOfOrNull { (it as? TableChange.Suggestion)?.before?.note }.orEmpty()) }
        if (result is GameResult.Draw) return org.asyncttwiz.protocol.MatchEnding.Draw(
            loop = s.players.any { it.loss == arcanum.engine.setup.LossReason.Loop })
        return org.asyncttwiz.protocol.MatchEnding.ByRules
    }

    // ---- Reproduction (I-D43)

    /** Where the device's line stands, for the record of a reload. */
    private fun followed() = "head ${session.head}, tip ${session.tip}, pending ${session.pending.map { it.id }}, behind ${session.behind}"

    /** The last [count] entries of the device's record (what it sent, received and did), for the app log. */
    fun recentRecord(count: Int): List<String> = record.takeLast(count)

    private fun remember(entry: String) {
        // TRN-119: what a landing's simulation would remember happened in no game (its own line says what it found)
        if (simulating) return
        record.addLast(entry.take(MAX_ENTRY))
        while (record.size > MAX_RECORD) record.removeAt(0)
    }

    // ---- Macros (owner 2026-12-06, 2026-12-23; docs/features/priority-and-choices.md "Macros", history.md, undo.md)

    /**
     * A recording going on: begun after event [start] on [model] (a copy of the state there). [events]: those read so far into
     * [recorder], in order (kept here: the line may be trimmed, or loaded again from a later point). [said]: what the player said
     * they mean by a step's choices ([MacroAsk]), by the step's place and only while that step is the very input it was said of
     * (a step taken back takes it along: made again, it is asked about again, STK-268).
     */
    private class Recording(var start: String, val model: GameModel) {
        val events = mutableListOf<GameEvent>()
        var recorder: Macros.Recorder? = null
        val said = HashMap<Int, Said>()
    }

    /** What the player said of [input]'s choices: a qualifier by slot (−1: its answer). */
    private class Said(val input: Input, val slots: Map<Int, Qualifier>)

    /** The macro under review, a saved one (a round just recorded is saved as its review opens), its changes saved as they are made. [rounds]: how many Table actions' Macros
     * asked for, whose Repeat opened it at the choices still to be said. */
    private class Reviewed(val macro: Macro, val rounds: Int? = null)

    private var recording: Recording? = null
    private var review: Reviewed? = null
    /** Whether the game asks the player every choice of theirs as they act next (STK-277: they record a macro); what a table works out ahead of that asks alike
     * ([EngineView.acting]). */
    val everyChoice: Boolean get() = recording != null
    /** What the player is told of their macros, until they close it. */
    private var macroNotice: MacroNotice? = null
    private var draftMemo: Pair<String, MacroDraft>? = null

    /**
     * A repeat going on (spec points 6, 7): [macro] ×[rounds], begun after event [from] (every event it makes carries it as its
     * mark's run, [MacroMark.run]: Undo goes back there, spec point 8). [round] is the round to make next, whole (a repeat never
     * waits inside a round: owner, 2026-12-12); [at] the tip after the run's last event (what came after it is the other
     * player's passes taking the place of its assumptions of them). [ahead]: the next round worked out already (as the run
     * looked ahead to mark its stop), valid while the tip is [aheadAt].
     */
    private class Run(val macro: Macro, val rounds: Int, val from: String) {
        var round = 1
        /** The other players told of the repeat already, at its first event assumed about them ([MacroMark.first]). */
        val told = mutableSetOf<PlayerId>()
        var at: String = from
        var events = 0
        var ahead: Plan? = null
        var aheadAt: String? = null
        /** The line [ahead]'s first event starts ([plan]'s due), when one was due. */
        var aheadDue: Int? = null
        var started = 0L
    }

    /** The player's own repeat of [macro] over, for its band until they close it: the marks' [run], [made] rounds made and how it [end]ed; [answer]: another player's
     * response inside it, in round [made]. [rest]: what is left of it after that (owner, 2026-12-24). */
    private class Ended(val macro: Macro, val run: String, val rounds: Int, val made: Int, val end: MacroEnd, val answer: Response? = null, val rest: RoundsLeft? = null)

    /** [by] responded inside the player's repeat with [event], at the shown event [at]; the first of the repeat's events the server hadn't taken by then was of round
     * [unsentRound] (null: it had them all). */
    private class Response(val by: PlayerId, val event: String, val at: String, val unsentRound: Int?)

    /** The [rounds] left of a repeat of [macro] (STK-252) once its round [round], cut short at the shown event [at] ([from]: the state there, for the player [me]), is
     * finished: of its steps, those at the places [actions] were still to do; [stack]: how much may lie on the Stack then ([Macros.waiting]), as at the round's end (null:
     * unknown). */
    private class RoundsLeft(val rounds: Int, val round: Int, val at: String, private val from: GameModel, private val macro: Macro, private val actions: List<Int>, val stack: Int?,
        private val me: PlayerId) {
        private var finishing = begin()
        private var read = at
        private fun begin() = Macros.Finishing(from.copy(), macro.steps, actions, me)

        /** The places of the round's actions still to do, read event by event as the shown [line] (after event [start]) grows; null when the point it was cut at left it. */
        fun left(line: List<GameEvent>, start: String): List<Int>? {
            fun after(id: String): Int? = if (id == start) 0 else line.indexOfLast { it.id == id }.takeIf { it >= 0 }?.plus(1)
            // What was read last was taken back since: read again from the point the round was cut at
            val next = after(read) ?: (after(at) ?: return null).also { finishing = begin(); read = at }
            for (event in line.subList(next, line.size)) { finishing.add(event); read = event.id }
            return finishing.left
        }
    }

    private var run: Run? = null
    /** The player's own repeats over, each as it ended, by their marks' run: another player may still respond in one whose band is closed, or in one before the last ([repeatCut]). */
    private val ran = LinkedHashMap<String, Ended>()
    /** Which of [ran] the own band tells of, until the player closes it. */
    private var toldRun: String? = null
    /** How a repeat ended, as the own band tells it. */
    private var runEnded: Ended?
        get() = toldRun?.let(ran::get)
        set(ended) {
            toldRun = ended?.run
            if (ended != null) keep(ended)
        }

    private fun keep(ended: Ended) {
        ran.remove(ended.run)
        ran[ended.run] = ended
        if (ran.size > MAX_RAN) ran.remove(ran.keys.first())
    }

    private fun forget(run: String) {
        ran.remove(run)
        if (toldRun == run) toldRun = null
    }

    /** What an event of the player's repeat [run] of [macro] ×[rounds] carries in round [round]. */
    private fun markOf(macro: Macro, run: String, rounds: Int, round: Int, end: MacroEnd? = null, first: Boolean = false) =
        MacroMark(run, Macros.count(macro.steps), rounds, round, end, first, macro.id)

    /** The end of the player's own repeat still to be told in the game log (HIS-280): the game was loaded again in the middle of it. */
    private var endUntold: MacroMark? = null
    /** How many rounds of a repeat one [advance] still makes (the board is published between). */
    private var macroBudget = 0
    /** Macros: told each macro line of the record (recording, qualifiers, each round tried, applied or stopped and why, skips,
     * steps back, an undo of a repeat). The host logs it. */
    var macroSaid: ((line: String) -> Unit)? = null

    private fun macroLog(line: String) {
        remember("macro: $line")
        macroSaid?.invoke(line)
    }

    /** Tests and measurements: how many events repeats made on this device. */
    var macroEvents: Int = 0
        private set

    /** What the table shows of macros now ([MacroShown]), or null for nothing. */
    fun macroShown(): MacroShown? {
        val draft = recording?.let(::draft) ?: review?.let { r ->
            MacroDraft(r.macro.steps, true, askedNow(r.macro.open), refused = if (r.macro.open.isEmpty()) cantNow(r.macro) else null, saved = r.macro.id, rounds = r.rounds) }
        val own = run?.let { MacroRunShown(Macros.count(it.macro.steps), it.rounds, it.round) }
            ?: runEnded?.let { MacroRunShown(Macros.count(it.macro.steps), it.rounds, it.made, it.end, it.answer?.by, restNow()) }
        val playback = macroPlayback()
        val notice = macroNotice
        return if (draft == null && own == null && playback == null && notice == null && !askedElsewhere) null else MacroShown(draft, own, playback, notice, askedElsewhere)
    }

    // ---- The other player's repeat (owner 2026-12-23): told of at its first point, skipped N rounds at a time, gone back in

    /** The other player's repeat this player stands in: the one its next event to show belongs to, or, everything shown, the
     * one a skip still waits for more rounds of. */
    private fun macroPlayback(): MacroPlayback? {
        val next = nextOfRepeat()
        val mark = next?.macro
        if (next != null && mark != null) return MacroPlayback(next.author, mark.run, mark.steps, mark.rounds, mark.round, skipping = skipGoal != null)
        // Everything that came is shown: told of while a skip waits for more rounds, or where the player is asked something meanwhile
        val last = insideRepeatAt()?.takeIf { skipGoal != null || Attention.of(model.engine) == me } ?: return null
        return last.macro?.let { MacroPlayback(last.author, it.run, it.steps, it.rounds, it.round, skipping = skipGoal != null, more = false) }
    }

    /** The other player's repeat this player stands in with everything of it shown that came, while it goes on: its last event, or null.
     * The rounds still to come bring this player's passes, so their device makes none by itself there and the player is told of the
     * repeat at its first point (their own press stays theirs to make). */
    private fun insideRepeatAt(): GameEvent? = if (session.behind) null else session.shownView().lastOrNull { it.engine != null || it.macro != null }
        ?.takeIf { it.macro != null && it.macro.end == null && it.author != me.value }

    private fun insideRepeat(): Boolean = insideRepeatAt() != null

    /** The next event to show when it is part of another player's repeat (table-only events before it looked past), or null. */
    private fun nextOfRepeat(): GameEvent? = session.ahead.firstOrNull { it.engine != null || it.macro != null }
        ?.takeIf { it.macro != null && it.author != me.value }

    /** Where this player pressed Resolve or a skip inside other players' repeats (their local head then), oldest first: Undo goes
     * back to the latest of them ([stepBackAim]). Kept on the device only. */
    private val steppedFrom = ArrayList<String>()

    /** The steps back sent and not answered yet, oldest first ([stepBack]). */
    private val steppingBack = mutableListOf<String>()

    /**
     * Where a skip of the other player's repeat [run] lands: the same place of the round, [asked] rounds on: before the
     * [point]th (from 0) event of round [round] assumed about this player, or, where no such point follows in the round it was
     * pressed in, before the round's [event]th event. [round] null: the repeat's end. [from]: the local head it was pressed at.
     */
    private class SkipGoal(val run: String, val asked: Int?, val round: Int?, val point: Int?, val event: Int, val from: String, val fromRound: Int)

    /** The skip going on, until it lands: over more rounds as they arrive, and past a reveal once it is closed. */
    private var skipGoal: SkipGoal? = null

    /** Whether the board shown last came from a skip or a step back, not from playback ([jumped]). */
    private var leapt = false

    /** Whether the view leapt since this was asked last (a skip going on, a step back): the host shows the new board without
     * animating what lies between. */
    fun jumped(): Boolean = leapt.also { leapt = false }

    /** The player goes on from the point they stand at ([how]: Resolve or a skip): inside another player's repeat, Undo comes back
     * here. */
    private fun goesOnFrom(how: String) {
        val next = nextOfRepeat() ?: return
        val at = session.localHead
        val here = session.indexOf(at) ?: -1
        steppedFrom.removeAll { (session.indexOf(it) ?: Int.MAX_VALUE) >= here }
        steppedFrom += at
        if (steppedFrom.size > MAX_STEPPED) steppedFrom.removeAt(0)
        if (holdAt == at) holdAt = null
        macroLog("$how at round ${next.macro?.round}/${next.macro?.rounds} of their repeat after ${next.macro?.run?.take(8)}: goes on from ${at.take(8)}, " +
            "Undo comes back here (${steppedFrom.size} such points)")
    }

    /** Ends a skip still going on, for [why]. */
    private fun endSkip(why: String) {
        val goal = skipGoal ?: return
        skipGoal = null
        macroLog("skip from round ${goal.fromRound} of the repeat after ${goal.run.take(8)} ends at ${session.localHead.take(8)}: $why")
    }

    /** Events left the line ([gone]), for [why]: a skip over their repeat ends. One made again from the same place has the same id (the
     * event it begins after), and is another repeat: this player is told of it at its first point. */
    private fun skipCut(gone: List<GameEvent>, why: String) {
        val goal = skipGoal ?: return
        if (gone.any { it.macro?.run == goal.run }) endSkip(why)
    }

    /** How many of its round's events assumed about this player, and how many of its events, come before [event] of a repeat; and
     * whether one assumed about them comes at or after it in the round. */
    private class Place(val points: Int, val events: Int, val follows: Boolean)

    private fun placeOf(event: GameEvent): Place {
        val mark = event.macro
        val line = session.events
        val at = line.indexOfFirst { it.id == event.id }
        fun round(e: GameEvent) = e.engine == null || e.macro?.run == mark?.run && e.macro?.round == mark?.round
        val before = line.subList(0, at).asReversed().takeWhile(::round).filter { it.engine != null }
        return Place(before.count { assumedAboutMe(it) != null }, before.size,
            line.subList(at, line.size).asSequence().takeWhile(::round).any { assumedAboutMe(it) != null })
    }

    /** "Skip N" ([rounds] rounds on) or "Skip to end" (null) of the other player's repeat ([SkipGoal]). Personal: nothing is sent but
     * how far the player is shown. */
    private fun skipMacro(rounds: Int?): Boolean {
        fun no(why: String): Boolean { macroLog("skip ${rounds ?: "to the end"} refused: $why (${where()})"); return false }
        if (rounds != null && rounds !in 1..Macros.MAX_ROUNDS) return no("1 to ${Macros.MAX_ROUNDS} rounds")
        if (needsReload || holding || session.drafting || session.pending.isNotEmpty()) return no("not now: ${viewState()}")
        val next = nextOfRepeat() ?: return no("no repeat of the other player's here")
        val mark = next.macro ?: return no("no repeat here")
        endChain("skip")
        endSkip("another skip")
        goesOnFrom(if (rounds == null) "Skip to end" else "Skip $rounds")
        val place = placeOf(next)
        val round = rounds?.let { mark.round + it }?.takeIf { it <= mark.rounds }
        skipGoal = SkipGoal(mark.run, rounds, round, place.points.takeIf { place.follows }, place.events, session.localHead, mark.round)
        macroLog("skip ${rounds?.let { "$it rounds" } ?: "to the end"} of their repeat after ${mark.run.take(8)} asked at ${session.localHead.take(8)}, round " +
            "${mark.round}/${mark.rounds}: to " + (round?.let { "round $it, " + if (place.follows) "point ${place.points + 1} of this player's in it" else "event ${place.events + 1} of it" }
                ?: "its end"))
        catchUp = false
        pausing = false
        syncReveals()
        showsOpen.clear()
        skipOn()
        return true
    }

    /** Whether the skip [goal] has landed with [next] the event to show next: why, for the log, or null. */
    private fun landed(goal: SkipGoal, next: GameEvent): String? {
        val mark = next.macro?.takeIf { it.run == goal.run }
            ?: return if (next.engine == null) null else "the repeat is over, ${next.id.take(8)} isn't part of it"
        val round = goal.round ?: return null
        if (mark.round != round) return if (mark.round > round) "round $round is over" else null
        val here = placeOf(next)
        return if (goal.point != null) "round $round, the same point".takeIf { assumedAboutMe(next) != null && here.points >= goal.point }
            else "round $round, the same place".takeIf { here.events >= goal.event }
    }

    /** Goes on with the skip going on, if any: every event up to where it lands shown at once, a reveal panel on the way first
     * (HIS-110: none is passed unseen). It waits when more of the repeat's rounds have still to come. */
    private fun skipOn() {
        val goal = skipGoal ?: return
        if (needsReload || holding || catchUp || session.drafting || session.pending.isNotEmpty()) return
        var shown = 0
        var why: String? = null
        syncReveals()
        while (why == null && revealsOpen.isEmpty()) {
            val next = session.ahead.firstOrNull() ?: break
            why = landed(goal, next)
            if (why != null) break
            session.showNext()
            shown++
            syncReveals()
            // What the skipped events would show (their plays, their combat) isn't shown; their reveals are
            showsOpen.clear()
            if (next.macro?.run == goal.run && next.macro.end != null) why = "the repeat's end"
            else if (Engine.result(model.engine) != null) why = "the game's result"
        }
        if (shown > 0) leapt = true
        if (why != null) {
            skipGoal = null
            // It lands at the player's own point: they are asked there whatever their response mode
            if (nextOfRepeat()?.let(::assumedAboutMe) != null) holdAt = session.localHead
            showResultOks()
        }
        if (shown > 0 || why != null) macroLog("skip from round ${goal.fromRound} of the repeat after ${goal.run.take(8)}: $shown events shown at once, " +
            (why?.let { "landed at ${session.localHead.take(8)} ($it)" } ?: if (revealsOpen.isNotEmpty()) "waits for a reveal panel's OK" else "waits for more rounds") +
            ", now ${nextOfRepeat()?.macro?.let { "round ${it.round}/${it.rounds}" } ?: "past the repeat"}; ${viewState()}")
        if (!session.behind) { pausing = false; catchUp = false }
    }

    /**
     * Where Undo goes inside another player's repeat, while that is free ([StepBack]): the latest point this player pressed
     * Resolve or a skip at, or, with none known on this device (the game was opened again), the point of theirs before the one
     * they stand at; null outside a repeat and at its first point.
     */
    private fun stepBackAim(): Aim? {
        if (session.pending.isNotEmpty() || session.drafting) return null
        val shown = session.shownView()
        val reach = StepBack.reach(shown, me)
        if (reach == 0) return null
        // What they put on the table after all of it (a suggestion, an early answer) is their latest action: Undo takes that back first
        if (!session.behind && shown.asReversed().takeWhile { it.macro == null }.any(::undoPoint)) return null
        val from = shown.size - reach
        val pressed = steppedFrom.lastOrNull { id -> (session.indexOf(id) ?: return@lastOrNull false) in from - 1 until shown.size - 1 }
        if (pressed != null) return Aim(pressed, "back inside the other player's repeat, to where you last pressed Resolve or a skip", stepBack = true)
        val point = (shown.size - 1 downTo from).firstOrNull { shown[it].macro != null && assumedAboutMe(shown[it]) != null } ?: return null
        return Aim(shown[point].parentId, "back inside the other player's repeat, to your point before this one (round ${shown[point].macro?.round})", stepBack = true)
    }

    /** The step back to [target], Undo's own point or one chosen in the Undo dialog, when all shown after it is another player's
     * repeat ([StepBack]); else null (the undo rules decide). */
    private fun stepBackTo(target: String): Aim? {
        aim()?.takeIf { it.stepBack && it.target == target }?.let { return it }
        if (session.pending.isNotEmpty() || session.drafting) return null
        val shown = session.shownView()
        val at = session.indexOf(target) ?: return null
        if (at + 1 > shown.size || StepBack.refusal(shown.subList(at + 1, shown.size), me) != null) return null
        return Aim(target, "back inside the other player's repeat, to a point chosen in the Undo dialog", stepBack = true)
    }

    /** Whether an Undo to [target] only takes this player's view back inside another player's repeat ([stepBack]): free, and the game
     * itself stays as it is. */
    fun stepsBack(target: String): Boolean = stepBackTo(target) != null

    /**
     * Macros (owner 2026-12-23): the player's Undo inside another player's repeat: only their view goes back to [aim]'s point
     * ([GameSession.stepBack]), at once and asking nobody; the server moves their local head back with it
     * ([GameAction.EngineStepBack]), the line stays, and they stand at their decision there again whatever their response mode.
     */
    private fun stepBack(aim: Aim): Undo {
        val target = aim.target
        fun no(why: String, reason: String): Undo { macroLog("step back to ${target.take(8)} refused: $why (${where()})"); return Undo.Unavailable(reason) }
        if (requestHolds) return no("an undo request is open", REWIND_REQUESTED)
        if (session.drafting || session.pending.isNotEmpty()) return no("own events on their way", "sending")
        val shown = session.shownView()
        val at = session.indexOf(target) ?: return no("not on this device's line", "nothing")
        StepBack.refusal(shown.subList(at + 1, shown.size), me)?.let { return no(it, "nothing") }
        endSkip("you went back")
        val from = where()
        val local = session.localHead
        // The server must know they were shown this far before it takes them back
        report(now, urgent = true)
        // TRN-137, HIS-200: their OK on the result goes with it, as with any Undo past it, and so does their open suggestion: the game can't end
        // while they look at the repeat again
        val head = session.headModel()
        val standing = StepBack.standing(head.table, me)
        if (standing.isNotEmpty()) {
            val made = atHead(head, standing)
            if (made !is Acted.Sent) return no("what they put on the table can't be taken back ($standing): $made", "nothing")
            macroLog("taken back first, with the step back to ${target.take(8)}: $standing, by ${made.event.id.take(8)} on ${made.event.parentId.take(8)}")
        }
        send(GameAction.EngineStepBack(target))
        steppingBack += target
        heads[me] = target
        val back = goBackTo(target)
        macroLog("Undo inside the repeat, from ${local.take(8)} to ${target.take(8)} (${aim.why}): " +
            (back?.let { "${it.size} events go back over, rounds ${it.last { e -> e.macro != null }.macro?.round} to ${it.first { e -> e.macro != null }.macro?.round}" }
                ?: "can't go back exactly here, the game loads again") + "; was $from, now ${where()}")
        return Undo.Free(target)
    }

    /** The view goes back to [target] (a step back of this player's, here or on another device of theirs): the events gone back
     * over, or null when this device can't follow (it loads the game again). They show again as they did, but for the reveal
     * panels closed already. */
    private fun goBackTo(target: String): List<GameEvent>? {
        // Everything shown so far looked at first: what goes back isn't looked at any more
        syncReveals()
        val back = session.stepBack(target)
        if (back == null) { needsReload = true; return null }
        // TRN-057: an End turn (a Resolve chain) of theirs would pass the very points they went back to look at
        endChain("you went back inside the other player's repeat")
        if (endTurn != null || endTurnShown != null) {
            endTurnSaid?.invoke("ends (turn ${endTurn ?: endTurnShown?.first}): the player went back inside the other player's repeat to ${target.take(8)}")
            endTurn = null; endTurnAt = null; endTurnFirst = null; endTurnShown = null
        }
        val ids = back.mapTo(HashSet()) { it.id }
        revealsSeen -= ids
        revealsOpen.removeAll { it.event in ids }
        showsOpen.clear()
        revealsTip = session.tip
        reported = null; reportRefused = null
        catchUp = false
        leapt = true
        // Their decision there stops them whatever their mode; a place between two of them plays on to the next, and stops there
        if (nextOfRepeat()?.let(::assumedAboutMe) != null) holdAt = target else pausing = true
        return back
    }

    /** The server moved [player]'s local head back inside a repeat ([GameAction.EngineStepBack]) to [head]. */
    private fun steppedBack(player: PlayerId, head: String?) {
        if (player != me) { macroLog("the other player went back inside the repeat to ${head?.take(8)}, round ${session.after(head ?: "")?.firstNotNullOfOrNull { it.macro }?.round}"); return }
        if (head == null) return
        if (steppingBack.isNotEmpty()) {
            // This device's own, as shown here already; one of another device of theirs meanwhile gives way to it
            if (steppingBack.first() == head) steppingBack.removeAt(0)
            if (steppingBack.isEmpty()) heads[me] = head
            macroLog("step back to ${head.take(8)} is on the server, ${steppingBack.size} more on their way (${where()})")
            return
        }
        val at = session.indexOf(head)
        val local = session.indexOf(session.localHead) ?: -1
        if (at != null && at >= local || session.drafting || session.pending.isNotEmpty()) {
            macroLog("this player went back to ${head.take(8)} on another device: not followed here (${where()})")
            return
        }
        endSkip("you went back on another device")
        val back = if (at == null) null.also { needsReload = true } else goBackTo(head)
        macroLog("this player went back to ${head.take(8)} on another device: " + (back?.let { "followed over ${it.size} events" } ?: "the game loads again") + " (${where()})")
    }

    /** This device replaces [old] while the player stays in the game (the game loaded again): their recording, the macro they review and what
     * they are told stay (a repeat of theirs going on ends); where they pressed Resolve or a skip inside another player's
     * repeat stays known, and a skip going on goes on. */
    fun carryMacros(old: GameDevice) {
        // STK-277: every choice is still asked for this device unless the player acted on another one meanwhile. One asleep for long hears of that only here, by what the line holds past what it had;
        // where it is sent nothing that reaches back so far, nobody can tell, and it leaves every point to them
        val had = (old.session.events + old.session.pending).mapTo(HashSet()) { it.id }.also { it += old.session.lineStart }
        val line = session.events
        val since = if (session.lineStart in had || line.any { it.id in had }) line.takeLastWhile { it.id !in had } else null
        askedHere = old.askedHere && (old.recording != null || since != null && since.none(old::madeElsewhere))
        if (old.askedHere && askedElsewhere) macroLog("every choice is asked for another device of the player's in the game loaded again: Control here too until it ends (" +
            (since?.first(old::madeElsewhere)?.let { "${it.id.take(8)} was made there" } ?: "the line sent begins at ${session.lineStart.take(8)}, past all this device had") + ")")
        macroNotice = old.macroNotice
        review = old.review
        ran.putAll(old.ran)
        toldRun = old.toldRun
        recording = old.recording?.also { rec ->
            macroLog("the recording begun after ${rec.start.take(8)} goes on in the game loaded again: ${rec.events.size} events read, the last " +
                "${(rec.events.lastOrNull()?.id ?: rec.start).take(8)} (${where()}, line from ${session.lineStart.take(8)})")
        }
        endUntold = old.endUntold
        old.run?.let { r ->
            val last = session.shownView().lastOrNull { it.macro?.run == r.from && it.author == me.value }
            // A round whose last events never reached the server isn't counted
            val cut = last != null && old.session.shownView().let { line -> line.getOrNull(line.indexOfFirst { it.id == last.id } + 1) }
                ?.macro?.let { it.run == r.from && it.round == last.macro?.round } == true
            val made = last?.macro?.round?.let { if (cut) it - 1 else it }
            val end = stopped(MacroCause.Reloaded)
            if (made != null) {
                runEnded = Ended(r.macro, r.from, r.rounds, made, end)
                endUntold = markOf(r.macro, r.from, r.rounds, made, end)
            }
            macroLog("the repeat after ${r.from.take(8)} at round ${r.round}/${r.rounds} ends as the game was loaded again: ${made ?: "no"} rounds of it on the line" +
                (if (cut) " and part of the next" else ""))
        }
        // HIS-297: the response inside it was taken back while the game was loaded again
        answerGone()
        steppedFrom += old.steppedFrom.filter { session.knows(it) }
        revealsAgain += old.revealsAgain
        old.holdAt?.takeIf { it == session.localHead && nextOfRepeat() != null }?.let { holdAt = it }
        // The skip goes on over the same repeat, also with nothing new of it come: the last event of it shown is still on the line (a repeat made
        // again from the same place has the same id, [skipCut])
        skipGoal = old.skipGoal?.takeIf { goal ->
            val seen = old.session.shownView().lastOrNull { it.macro?.run == goal.run }?.id ?: goal.from
            session.knows(seen) && (nextOfRepeat() ?: insideRepeatAt())?.macro?.run == goal.run
        }
        if (steppedFrom.isNotEmpty() || old.skipGoal != null) macroLog("loaded again inside the other player's repeat: ${steppedFrom.size} points to go back to kept" +
            (if (skipGoal != null) ", the skip goes on" else if (old.skipGoal != null) ", the skip ends: its repeat is over or was taken back" else "") + " (${where()})")
        skipOn()
    }

    /** The player's macro [command]: whether it did something (a refusal is logged with why, and told where the player asked). */
    fun macro(command: MacroCommand): Boolean {
        fun no(why: String): Boolean { macroLog("${command::class.simpleName} refused: $why"); return false }
        /** The Repeat asked for can't begin for [cause]: the review it was asked in says so already ([cantNow]), else the band does. */
        fun cant(cause: MacroCause, detail: String? = null): Boolean {
            if (review == null || command !is MacroCommand.Repeat) macroNotice = MacroNotice.CantRepeat(cause)
            return no(Macros.plain(cause) + (detail?.let { " ($it)" } ?: "") + "; nothing of it made (${where()})")
        }
        when (command) {
            MacroCommand.Record -> {
                notNow()?.let { cause ->
                    macroNotice = MacroNotice.CantRecord(cause)
                    return no("${Macros.plain(cause)} (${where()})")
                }
                if (review != null) closeReview()
                // Control from here on: nothing goes on passing for them (STK-277)
                endChain("a recording begins")
                endSkip("you began a recording")
                endTurn?.let { turn ->
                    endTurn = null; endTurnAt = null; endTurnFirst = null; endTurnShown = null
                    endTurnSaid?.invoke("ends (turn $turn): the player records a macro from ${session.tip.take(8)}")
                    macroLog("the End turn of turn $turn ends: the recording begins")
                }
                recording = Recording(session.tip, model.copy())
                runEnded = null
                macroNotice = null
                draftMemo = null
                macroLog("recording begins after ${session.tip.take(8)} (turn ${model.engine.turn.number} ${model.engine.turn.step}, ${where()}); " +
                    "Control and every choice asked until it ends (set: ${settings.mode::class.simpleName})")
            }
            MacroCommand.StopRecording -> {
                val rec = recording ?: return no("no recording")
                // Its start taken back: dropped, and told
                val draft = draft(rec) ?: return true
                val open = unsaid(rec, draft.steps)
                endRecording()
                val notice = if (draft.tooLong) MacroNotice.TooLong else if (draft.steps.isEmpty()) MacroNotice.Empty else null
                if (notice != null) {
                    macroNotice = notice
                    macroLog("recording stopped at ${session.tip.take(8)} and dropped: ${notice::class.simpleName}, ${draft.steps.size} steps")
                    return true
                }
                val macro = Macro(ids(), draft.steps, open)
                review = Reviewed(macro)
                // Kept from here on, however the review is left: the app may be closed with it open (STK-249)
                change(SettingsChange.SaveMacro(macro))
                macroLog("recording stopped at ${session.tip.take(8)}: ${Macros.count(draft.steps)} steps (${draft.steps.size} with the passes), ${open.size} choices still " +
                    "to say what is meant; saved as macro ${macro.id.take(8)} and opened for review: ${Macros.describe(macro)}")
            }
            MacroCommand.CloseReview -> if (review == null) return no("no macro under review") else closeReview()
            is MacroCommand.SetQualifier -> {
                val rec = recording
                val under = review
                val steps = (if (rec != null) draft(rec)?.steps else under?.macro?.steps) ?: return no("nothing recorded or under review")
                val step = steps.getOrNull(command.step) ?: return no("no step ${command.step + 1}")
                val answer = command.slots.isEmpty()
                val wanted = if (answer) 1 else command.slots.size
                if (command.qualifiers.size != wanted) return no("${command.qualifiers.size} qualifiers for ${command.slots.size} choices")
                val said = if (answer) mapOf(-1 to command.qualifiers.single()) else command.slots.zip(command.qualifiers).toMap()
                for ((slot, q) in said) {
                    val offered = if (slot < 0) step.answerChoices else step.slots.getOrNull(slot)?.choices.orEmpty()
                    if (q !in offered) return no("${Macros.label(q)} isn't offered at step ${command.step + 1} choice $slot")
                }
                macroLog("step ${Macros.numbered(steps, command.step)} (${step.text}) " + (if (answer) "answer: ${step.answer?.let { Macros.answerLabel(step, it) }}" else step.slots[command.slots.first()].let { slot ->
                    "choice of ${slot.name} ×${command.slots.size} (of ${slot.copies}): ${Macros.label(command.slots.map { step.slots[it].qualifier }, steps)}" }) +
                    " → ${Macros.label(command.qualifiers, steps)}")
                if (rec != null) {
                    rec.said[command.step] = Said(step.input, rec.said[command.step]?.takeIf { it.input == step.input }?.slots.orEmpty() + said)
                    draftMemo = null
                } else if (under != null) {
                    val changed = under.macro.copy(steps = steps.mapIndexed { i, st -> if (i == command.step) st.said(said) else st },
                        open = under.macro.open.filterNot { it.step == command.step && said.keys.containsAll(it.slots) })
                    review = Reviewed(changed, under.rounds)
                    change(SettingsChange.SaveMacro(changed))
                }
            }
            is MacroCommand.Review -> {
                if (recording != null) return no("a recording goes on")
                val macro = settings.macros.firstOrNull { it.id == command.id } ?: return no("no macro ${command.id}")
                if (review != null) closeReview()
                openReview(macro, "to look at it")
            }
            is MacroCommand.Repeat -> {
                if (command.rounds !in 1..Macros.MAX_ROUNDS) return no("1 to ${Macros.MAX_ROUNDS} rounds")
                val under = review ?: return no("no macro under review")
                if (under.macro.open.isNotEmpty()) return no("${under.macro.open.size} choices are still to be said")
                return startRun(under.macro, command.rounds, ::cant) { review = null }
            }
            is MacroCommand.RepeatSaved -> {
                if (command.rounds !in 1..Macros.MAX_ROUNDS) return no("1 to ${Macros.MAX_ROUNDS} rounds")
                val macro = settings.macros.firstOrNull { it.id == command.id } ?: return no("no macro ${command.id}")
                if (recording != null) return cant(MacroCause.Busy)
                if (review != null) closeReview()
                if (macro.open.isNotEmpty()) {
                    openReview(macro, "${macro.open.size} choices are to be said before it is repeated ×${command.rounds}", command.rounds)
                    return true
                }
                return startRun(macro, command.rounds, ::cant)
            }
            MacroCommand.RepeatRest -> {
                val ended = runEnded ?: return no("no repeat")
                val rounds = restNow() ?: return no("nothing left to repeat now ($restTold)")
                macroLog("the $rounds rounds left of the repeat after ${ended.run.take(8)} (${ended.rounds} rounds, ${ended.answer?.by?.value?.take(8) ?: "someone"} responded in it) follow")
                return startRun(ended.macro, rounds, ::cant)
            }
            is MacroCommand.Delete -> {
                if (settings.macros.none { it.id == command.id }) return no("no macro ${command.id}")
                if (review?.macro?.id == command.id) review = null
                change(SettingsChange.DeleteMacro(command.id))
                macroLog("macro ${command.id.take(8)} deleted")
            }
            MacroCommand.StopRun -> {
                // What the player is told stands before their repeat's band: its Close closes it alone
                val notice = macroNotice
                if (notice != null) {
                    macroNotice = null
                    macroLog("notice closed: ${notice::class.simpleName}" + if (run != null) ", the repeat goes on" else if (runEnded != null) ", the repeat's band is back" else "")
                    return true
                }
                if (run != null) { stopRun(MacroCause.ByHand(me)); return true }
                if (runEnded == null) return no("no repeat")
                runEnded = null
            }
            is MacroCommand.Skip -> return skipMacro(command.rounds)
        }
        return true
    }

    /** The recording going on, if any, is over: the device acts in the response mode the player set again, from their next point on. */
    private fun endRecording() {
        if (recording == null) return
        if (settings.mode != ResponseMode.FullControl) {
            keepStop()
            macroLog("${settings.mode::class.simpleName} counts again from the next point on" + (keptAt?.takeIf { it == session.tip }?.let { ": the player's stop at ${it.take(8)} stays theirs" } ?: ""))
        }
        recording = null
        draftMemo = null
    }

    /** The review closes: its macro stays saved as it is, its open questions with it (owner, 2026-12-24). */
    private fun closeReview() {
        val under = review ?: return
        review = null
        macroLog("review of macro ${under.macro.id.take(8)} closed, ${under.macro.open.size} choices still to be said in it")
    }

    /** The saved [macro] opened for review, for [why]; [rounds]: how many were asked for. */
    private fun openReview(macro: Macro, why: String, rounds: Int? = null) {
        review = Reviewed(macro, rounds)
        macroLog("the saved macro ${macro.id.take(8)} opened for review ($why): ${Macros.describe(macro)}")
    }

    /**
     * Why the next round of [macro] can't be made here now, or null (owner, 2026-12-24: the review says so at once, and "Repeat N more" is offered only where it can be):
     * the round worked out whole on a copy, once per point and setting.
     */
    private fun cantNow(macro: Macro): MacroCause? {
        notNow()?.let { return it }
        val due = Rewind.lineDue(model, lines)
        val key = listOf(session.tip, due, settings, opponentMode, opponentAutoplay, assumeReveals, tentative())
        if (cantAt != key) { cantAt = key; cantMemo.clear() }
        if (macro in cantMemo) return cantMemo[macro]
        val worked = runCatching { plan(model.copy(), macro, due, tentative()) }
            .onFailure { Faults.report("GameDevice", "macro round couldn't be worked out", mapOf("round" to "looked at only", "error" to it.toString())) }.getOrNull()
        val cause = if (worked == null) MacroCause.Failed else (worked.end as? RoundEnd.Stop)?.why
        macroLog("a round of ${macro.id.take(8)} here: ${(worked?.end as? RoundEnd.Stop)?.said ?: if (cause == null) "it can be made" else Macros.plain(cause)} (${where()})")
        cantMemo[macro] = cause
        return cause
    }

    /** What [cantNow] found of each macro at the point and with the settings [cantAt]. */
    private val cantMemo = HashMap<Macro, MacroCause?>()
    private var cantAt: List<Any?>? = null

    /**
     * STK-252 (owner, 2026-12-24): how many rounds "Repeat N more" makes here: those left of the player's repeat another player responded in, once that response is dealt with
     * (no spell or ability of another player's on the Stack), the round it cut is finished (the actions it still held done since, in any order, and no more on the Stack
     * than as a round ends) and the next one can be made. Null until then; why not, told the log once each.
     */
    private fun restNow(): Int? {
        val ended = runEnded ?: return null
        val rest = ended.rest ?: return null
        val left = if (notNow() != null) emptyList() else try { rest.left(session.shownView(), session.lineStart) } catch (e: RuntimeException) {
            Faults.report("GameDevice", "what is left of a cut round couldn't be read", mapOf("round" to "${rest.round}/${ended.rounds}", "error" to e.toString()))
            runEnded = Ended(ended.macro, ended.run, ended.rounds, ended.made, ended.end, ended.answer)
            return null
        }
        val s = model.engine
        val why = notNow()?.let(Macros::plain) ?: when {
            left == null -> "the point the round was cut at is gone"
            left.isNotEmpty() -> "round ${rest.round} still has ${left.joinToString { "step ${Macros.numbered(ended.macro.steps, it)} (${ended.macro.steps[it].text})" }}"
            s.stack.any { id -> s.stackItems[id]?.let { StackControl.of(s, id) != me && it.kind !is StackItemKind.Triggered } == true } -> "a spell or ability of another player's is on the Stack"
            rest.stack != null && Macros.waiting(s, me) > rest.stack -> "${Macros.waiting(s, me)} objects on the Stack, ${rest.stack} as the round ends"
            Attention.of(s) != me -> "the game waits for another player"
            else -> cantNow(ended.macro)?.let(Macros::plain)
        }
        val said = why ?: "${rest.rounds} more can be repeated"
        if (restTold != said) { restTold = said; macroLog("the rest of the repeat after ${ended.run.take(8)}: $said (${where()})") }
        return if (why == null) rest.rounds else null
    }

    private var restTold: String? = null

    /** Why no recording or repeat can begin here now, or null. */
    private fun notNow(): MacroCause? = when {
        recording != null || run != null -> MacroCause.Busy
        session.drafting -> MacroCause.Drafting
        needsReload || holding || session.behind -> MacroCause.Behind
        requestHolds -> MacroCause.RequestOpen
        else -> null
    }

    /** [this] step with what the player [said] of its choices (−1: its answer). */
    private fun MacroStep.said(said: Map<Int, Qualifier>): MacroStep = copy(answer = answer?.let { said[-1] ?: it },
        slots = slots.mapIndexed { i, slot -> said[i]?.let { slot.copy(qualifier = it) } ?: slot })

    /**
     * The round recorded so far, each step with what the player said they mean, and what they are asked now. Read event by event as
     * the line grows; null when its start left the line (an undo or a branch took it back: the recording is dropped, and the
     * player told).
     */
    private fun draft(rec: Recording): MacroDraft? {
        val line = session.shownView()
        val tip = line.lastOrNull()?.id ?: session.lineStart
        draftMemo?.let { (at, d) -> if (at == tip) return d }
        fun drop(why: String): MacroDraft? {
            // As with any change of the response mode, a point of theirs they stand at stays theirs to answer ([keepStop])
            if (Attention.of(model.engine) == me) keptAt = session.tip
            recording = null
            draftMemo = null
            macroNotice = MacroNotice.Dropped
            macroLog("recording begun after ${rec.start.take(8)} dropped: $why (${where()}, line from ${session.lineStart.take(8)})")
            return null
        }
        fun after(id: String): Int = if (id == session.lineStart) 0 else line.indexOfLast { it.id == id }.let { if (it < 0) -1 else it + 1 }
        // The last event read that still stands, and where the line goes on after it
        var stands = rec.events.size
        var next: Int
        while (true) {
            next = after(if (stands == 0) rec.start else rec.events[stands - 1].id)
            if (next >= 0 || stands == 0) break
            stands--
        }
        if (next < 0) {
            // SYS-077: the other player's own same event took the place of the one it began after, the board as it was
            val same = adoptedAs(rec.start) ?: return drop("its start left the line")
            next = after(same)
            if (next < 0) return drop("its start, become ${same.take(8)}, left the line")
            macroLog("recording begun after ${rec.start.take(8)}: that became the other player's same ${same.take(8)} (SYS-077)")
            rec.start = same
        }
        val gone = rec.events.drop(stands).map { it.id }
        try {
            val going = rec.recorder?.takeIf { stands == rec.events.size }
            rec.recorder = null
            val reader = going ?: Macros.Recorder(rec.model.copy(), me).also { again ->
                if (rec.events.isNotEmpty()) macroLog("recording read again from its start: ${rec.events.size - stands} of ${rec.events.size} events left the line")
                while (rec.events.size > stands) rec.events.removeAt(rec.events.lastIndex)
                rec.events.forEach(again::add)
            }
            for (e in line.subList(next, line.size).toList()) { reader.add(e); rec.events += e }
            rec.recorder = reader
        } catch (e: RuntimeException) {
            Faults.report("GameDevice", "a recorded round couldn't be read", mapOf("start" to rec.start, "error" to e.toString()))
            return drop("it couldn't be read ($e)")
        }
        val reader = rec.recorder ?: return null
        // What was said of a step taken back goes with it, unless their device makes it again by itself (lost in a race, SYS-011)
        val said = rec.said.keys.filter { it >= reader.steps.size }
        if (gone.isNotEmpty() && said.isNotEmpty()) {
            val again = gone.any { id -> id in lost || remaking.any { it.event == id } }
            macroLog("step(s) ${said.joinToString { "${it + 1}" }} left the line: what was said of them " + if (again) "stays, as they are made again (SYS-011)" else "is forgotten")
            if (!again) said.forEach { rec.said.remove(it) }
        }
        val steps = reader.steps.mapIndexed { i, step -> rec.said[i]?.takeIf { it.input == step.input }?.let { step.said(it.slots) } ?: step }
        val ask = askedNow(unsaid(rec, steps))
        if (ask != null && draftMemo?.second?.ask != ask) steps[ask.step].let { step -> macroLog("asked what is meant at step ${Macros.numbered(steps, ask.step)} (${step.text}): " +
            "${step.slots[ask.slots.first()].name} ×${ask.slots.size} of ${step.slots[ask.slots.first()].copies}: " +
            step.picks.first { it.slots == ask.slots }.readings.joinToString { Macros.label(it, steps) }) }
        return MacroDraft(steps, reviewing = false, ask, tooLong = reader.over > 0).also { draftMemo = tip to it }
    }

    /** What the player is still to say they mean in the recorded [steps]: the choices that can be meant in several ways
     * ([MacroPick.asks]) and weren't answered. */
    private fun unsaid(rec: Recording, steps: List<MacroStep>): List<MacroAsk> = steps.withIndex().flatMap { (i, step) ->
        val said = rec.said[i]?.takeIf { it.input == step.input }?.slots.orEmpty()
        step.picks.filter { pick -> pick.asks && pick.slots.any { it !in said } }.map { MacroAsk(i, it.slots) }
    }

    /** The question asked now of the [open] ones. */
    private fun askedNow(open: List<MacroAsk>): MacroAsk? = open.firstOrNull()?.copy(more = open.size - 1)

    /** Whether the player is asked what they mean by a choice just recorded: their device makes nothing by itself meanwhile (their
     * own actions, Undo and Stop recording stay theirs to make). */
    private fun asking(): Boolean = recording?.let(::draft)?.ask != null

    /** [asking], or whether they will be asked once the event being made, [made] its engine steps so far, is one of the round. */
    private fun asksAbout(made: List<EngineStep>): Boolean {
        val rec = recording ?: return false
        return draft(rec)?.ask != null || rec.recorder?.asks(made) == true
    }

    /**
     * Starts repeating [macro] ×[rounds] at the head (spec point 6), after [begins], when its next round can be made (owner,
     * 2026-12-23): else [cant] is told why, and nothing is made, saved or put in the log.
     */
    private fun startRun(macro: Macro, rounds: Int, cant: (MacroCause, String?) -> Boolean, begins: () -> Unit = {}): Boolean {
        notNow()?.let { return cant(it, null) }
        val due = Rewind.lineDue(model, lines)
        val first = runCatching { plan(model.copy(), macro, due, tentative()) }.getOrElse { e ->
            Faults.report("GameDevice", "macro round couldn't be worked out", mapOf("round" to "1/$rounds", "error" to e.toString()))
            return cant(MacroCause.Failed, "$e")
        }
        (first.end as? RoundEnd.Stop)?.let { return cant(it.why, "the first round, worked out to step ${Macros.numbered(macro.steps, it.step)} of ${Macros.count(macro.steps)}${it.log?.let { l -> ", $l" } ?: ""}") }
        begins()
        endChain("macro")
        endSkip("your own repeat")
        holdAt = null
        runEnded = null
        // One begun at the same place before has the same id
        forget(session.tip)
        macroNotice = null
        run = Run(macro, rounds, session.tip).also { it.started = clock?.invoke() ?: 0L; it.ahead = first; it.aheadAt = session.tip; it.aheadDue = due }
        macroLog("repeat of ${macro.id.take(8)} ×$rounds begins after ${session.tip.take(8)} (turn ${model.engine.turn.number} ${model.engine.turn.step}): " +
            Macros.describe(macro))
        return true
    }

    /** A repeat's end for [cause], with its words for the logs. */
    private fun stopped(cause: MacroCause) = MacroEnd.Stopped(Macros.plain(cause), cause)

    /** Ends the repeat going on, as [end] says; the rounds made are those before the one it was at that are still on the line (all of
     * them when done). */
    private fun endRun(end: MacroEnd) {
        val r = run ?: return
        run = null
        val stands = session.shownView().lastOrNull { it.macro?.run == r.from && it.author == me.value }?.macro?.round ?: 0
        val made = if (end == MacroEnd.Done) r.rounds else minOf(r.round - 1, stands)
        runEnded = Ended(r.macro, r.from, r.rounds, made, end)
        val ms = clock?.invoke()?.let { (it - r.started) / 1_000_000 }
        macroLog("repeat after ${r.from.take(8)} ends: " + (if (end is MacroEnd.Stopped) "stopped after $made of ${r.rounds}, ${end.reason}" else "repeated $made times") +
            "; ${r.events} events made${ms?.let { ", $it ms" }.orEmpty()} (${where()})")
    }

    /** The player ends their repeat going on for [cause] (Stop, an action of theirs, End turn): the game log says so on an event of its
     * own (HIS-280), when rounds were made and one can be made here. */
    private fun stopRun(cause: MacroCause) {
        val r = run ?: return
        val end = stopped(cause)
        endRun(end)
        val why = if (r.events == 0) "no round made" else if (needsReload || holding || session.drafting || session.behind || requestHolds) "not at the head" else
            makePlanned(Planned(assumed = false), markOf(r.macro, r.from, r.rounds, r.round - 1, end))
        if (why != null) macroLog("the stop has no event of its own: $why (${where()})")
    }

    /** The end of a repeat no event on the line tells ([mark]: the game was loaded again in the middle of it, or another player took back what had ended it) told in the
     * game log, while nothing came after it. */
    private fun tellEnd(mark: MacroMark) {
        endUntold = null
        val last = session.shownView().lastOrNull { it.engine != null || it.macro != null }?.macro
        val why = if (last == null || last.run != mark.run || last.end != null) "the game went on" else makePlanned(Planned(assumed = false), mark)
        macroLog("the end of the repeat after ${mark.run.take(8)}, after round ${mark.round}: ${why?.let { "not told ($it)" } ?: "told"} (${where()})")
    }

    /** The marks of the events of the player's own repeats among [events]. */
    private fun ownMarks(events: List<GameEvent>): List<MacroMark> = events.mapNotNull { e -> e.macro?.takeIf { e.author == me.value } }

    /**
     * Events of the player's own repeats left the line ([gone], the last ones [unsent]: the server hadn't taken them): [by] responded inside the first of them (with
     * [answer]), or an undo of [by]'s took them back. The band says so (owner, 2026-12-23), after a response also where the player had closed it or had made another repeat
     * since, or goes when nothing of the repeat is left. A recording going on is read at once: a step made again in the place of one of [gone] is a new one, asked about
     * anew (STK-268).
     */
    private fun repeatCut(gone: List<GameEvent>, by: PlayerId, answer: GameEvent? = null, unsent: List<GameEvent> = emptyList()) {
        if (gone.isNotEmpty()) recording?.let(::draft)
        if (answer == null) answerGone()
        val cut = ownMarks(gone)
        val mark = cut.firstOrNull() ?: return
        // SYS-215: the server's admin is no player to name
        val admin = by.value == TableChange.AdminRewind.AUTHOR
        val takenBack = MacroCause.TakenBack(by.takeUnless { admin })
        run?.takeIf { r -> cut.any { it.run == r.from } }?.let { endRun(stopped(if (answer != null) MacroCause.Acted(by) else if (admin) takenBack else MacroCause.ByHand(by))) }
        val stands = ownMarks(session.shownView())
        val left = stands.lastOrNull { it.run == mark.run }
        macroLog("${cut.count { it.run == mark.run }} events of the repeat after ${mark.run.take(8)} left the line, from round ${mark.round}/${mark.rounds} on: " +
            (if (answer != null) "${by.value.take(8)} responded there" else "an undo by ${by.value.take(8)}") + "; ${left?.let { "it stands up to round ${it.round}" } ?: "nothing of it left"}" +
            (cut.map { it.run }.distinct().size - 1).let { if (it > 0) ", $it later repeats gone with it" else "" } + " (${where()})")
        // A later repeat the band told of went with it
        if (toldRun != mark.run && stands.none { it.run == toldRun }) toldRun = null
        val ended = ran[mark.run] ?: if (answer == null) null else endedBefore(cut.last { it.run == mark.run })
        when {
            ended == null -> {}
            answer != null -> {
                // Stopped by the player themselves, no more of it was wanted than was made
                val wanted = when ((ended.end as? MacroEnd.Stopped)?.cause) { MacroCause.ByHand(me), MacroCause.Acted(me) -> ended.made; else -> ended.rounds }
                runEnded = Ended(ended.macro, ended.run, ended.rounds, mark.round, ended.end,
                    Response(by, answer.id, answer.parentId, ownMarks(unsent).firstOrNull { it.run == mark.run }?.round),
                    rest(ended.macro, mark.run, wanted, mark.round, answer.parentId))
                // An answer to something before it began: nothing of it is there to tell of
                if (left == null && answer.parentId != mark.run) toldRun = null
            }
            left == null -> forget(mark.run)
            else -> {
                val now = Ended(ended.macro, ended.run, ended.rounds, left.round, stopped(takenBack))
                if (toldRun == mark.run) runEnded = now else keep(now)
            }
        }
    }

    /** The player's repeat over before the game was opened on this device, [mark] its last event's, or null where its macro isn't in their list any more. */
    private fun endedBefore(mark: MacroMark): Ended? {
        val macro = settings.macros.firstOrNull { it.id == mark.macro }
        macroLog("the repeat after ${mark.run.take(8)} was made before the game was opened here: " + if (macro == null) "its macro ${mark.macro?.take(8)} isn't in the list any more" else "macro ${macro.id.take(8)}")
        return macro?.let { Ended(it, mark.run, mark.rounds, mark.round, mark.end ?: MacroEnd.Done) }
    }

    /** How many actions of the player's the shown line holds of round [round] of their repeat [run]. */
    private fun actionsMade(run: String, round: Int): Int = session.shownView()
        .filter { it.macro?.run == run && it.macro.round == round && it.author == me.value && it.assumed == null }
        .sumOf { e -> e.engine?.steps.orEmpty().count { s -> s.input?.let(Macros::action) == true } }

    /** What is left of the player's repeat [run] of [macro] ×[rounds] after its round [round], cut short at the shown event [at], or null for nothing. */
    private fun rest(macro: Macro, run: String, rounds: Int, round: Int, at: String): RoundsLeft? {
        val first = session.shownView().firstOrNull { it.macro?.run == run && it.macro.round == round && it.author == me.value }
        val more = rounds - round + if (first == null) 1 else 0
        if (more < 1) return null
        val from = session.stateAt(at) ?: return null.also { macroLog("nothing more of the repeat after ${run.take(8)} is offered: the state at ${at.take(8)} isn't here") }
        // A round it had not begun has nothing to finish; else what lay on the Stack as it began, and how much more its last step leaves there
        val stack = if (first == null) Macros.waiting(from.engine, me)
            else session.stateAt(first.parentId)?.let { Macros.waiting(it.engine, me) + macro.steps.first().before + macro.steps.last().left }
        // It was made in order: what the line holds of it are its first actions
        val left = if (first == null) emptyList() else Macros.actions(macro.steps).drop(actionsMade(run, round)).let { Macros.toFinish(macro.steps, it) }
        macroLog("$more rounds left of the repeat after ${run.take(8)} once round $round is finished: ${left.size} actions still to do" +
            (if (first == null) " (it hadn't begun)" else "") + ", at most ${stack ?: "any number"} on the Stack")
        return RoundsLeft(more, round, at, from, macro, left, stack, me)
    }

    /**
     * HIS-297 (owner, 2026-12-24): the response that had cut the player's repeat is no longer on the line. Where its rounds stand again, the band says how the repeat ended as
     * it had before; where the response had come while it went on, that it was interrupted, and the game log is told so (the others' devices would wait for its next
     * rounds). Where they are gone for good, the band says how many stand. The rounds left can be repeated either way.
     */
    private fun answerGone() {
        val gone = ran.values.filter { it.answer != null && it.run != run?.from && !session.knows(it.answer.event) }
        for (ended in gone) answerGone(ended, ended.answer ?: continue)
        // Of several that stand again the band tells of the last, as it did before
        if (gone.any { it.run == toldRun }) ownMarks(session.shownView()).lastOrNull()?.run?.takeIf { it in ran }?.let { toldRun = it }
    }

    private fun answerGone(ended: Ended, answer: Response) {
        val line = session.shownView()
        // The point it was made at went too: whoever took that back is told of ([repeatCut])
        val at = if (answer.at == session.lineStart) -1 else line.indexOfLast { it.id == answer.at }.takeIf { it >= 0 } ?: return
        val lastAt = line.indexOfLast { it.macro?.run == ended.run && it.author == me.value }
        val mark = line.getOrNull(lastAt)?.macro
        val interrupted = stopped(MacroCause.Interrupted(answer.by))
        val now = when {
            mark == null -> null
            lastAt <= at -> Ended(ended.macro, ended.run, ended.rounds, ended.made - 1, interrupted, rest = ended.rest)
            mark.end != null -> Ended(ended.macro, ended.run, ended.rounds, mark.round, mark.end)
            // Of the round it was at some events may never have reached the server
            else -> (mark.round == answer.unsentRound).let { part ->
                Ended(ended.macro, ended.run, ended.rounds, if (part) mark.round - 1 else mark.round, interrupted,
                    rest = rest(ended.macro, ended.run, ended.rounds, mark.round, line[lastAt].id))
            }
        }
        restTold = null
        if (now != null) runEnded = now else forget(ended.run)
        if (now != null && now.end == interrupted) endUntold = markOf(now.macro, now.run, now.rounds, now.made, interrupted)
        macroLog("the response of ${answer.by.value.take(8)} in round ${ended.made}/${ended.rounds} of the repeat after ${ended.run.take(8)} left the line: " + when {
            now == null -> "nothing of the repeat is left"
            lastAt <= at -> "its later rounds are gone, ${now.made} stand"
            else -> "its rounds stand again up to round ${mark?.round}, " + (if (mark?.end != null) "ended as before" else "${now.made} whole")
        } + " (${where()})")
    }

    /**
     * The repeat's next round at the head (spec points 6, 7), as one of the device's own steps: null when there is none now (no
     * repeat: the device's usual steps go on), else whether it made one. Each round is worked out on a copy first and made whole
     * only when every step works; the next one is worked out ahead, so the round before a stop carries the stop's reason. A
     * repeat never waits inside a round (owner, 2026-12-12): where a round would, it stops before it ([plan]).
     */
    private fun macroStep(): Boolean? {
        val r = run ?: return null
        fun known(id: String) = session.knows(id) || session.pending.any { it.id == id }
        if (!known(r.at)) {
            // SYS-077: the other player's own same event took the place of the run's last one (their pass for its assumption of it)
            val adoptedBy = adoptedAs(r.at)?.takeIf(::known)
            if (adoptedBy == null) {
                endRun(stopped(MacroCause.TakenBack(null)))
                return null
            }
            macroLog("round ${r.round}/${r.rounds}: its last event ${r.at.take(8)} became the other player's same ${adoptedBy.take(8)} (SYS-077)")
            r.at = adoptedBy
        }
        if (session.tip != r.at) {
            // What came after its last event: the other player's passes taking the place of its assumptions of them (SYS-077)
            val line = session.shownView()
            val after = line.drop(line.indexOfFirst { it.id == r.at } + 1)
            val acted = after.firstOrNull { e -> e.author == opponent.value && e.assumed == null &&
                e.engine?.steps.orEmpty().any { s -> s.input != null && s.input !is Input.Answer && s.input !is Input.PassPriority } }
            if (acted != null) {
                endRun(stopped(MacroCause.Acted(PlayerId(acted.author))))
                return null
            }
            macroLog("round ${r.round}/${r.rounds}: ${after.size} event(s) of passes or answers came after its last one: it goes on from them")
            r.at = session.tip
            r.ahead = null
        }
        if (macroBudget <= 0) return false
        macroBudget--
        val due = if (session.behind) null else Rewind.lineDue(model, lines)
        val plan = r.ahead?.takeIf { r.aheadAt == session.tip && r.aheadDue == due }
            ?: runCatching { plan(model.copy(), r.macro, due, tentative()) }.getOrElse { e ->
                Faults.report("GameDevice", "macro round couldn't be worked out", mapOf("round" to "${r.round}/${r.rounds}", "error" to e.toString()))
                endRun(stopped(MacroCause.Failed))
                return false
            }
        r.ahead = null
        when (val end = plan.end) {
            is RoundEnd.Stop -> {
                macroLog("round ${r.round}/${r.rounds} stops before it is made: ${end.said} (worked out to step ${Macros.numbered(r.macro.steps, end.step)} of " +
                    "${Macros.count(r.macro.steps)}; nothing of it made)")
                endRun(stopped(end.why))
                // No round made: nothing for the game log, the band says why it can't begin
                if (r.events == 0) {
                    runEnded = null
                    macroNotice = MacroNotice.CantRepeat(end.why)
                    return false
                }
                // HIS-280: the game log says why on an event of its own (the stop wasn't foreseen as the round before it was made)
                val mark = markOf(r.macro, r.from, r.rounds, r.round - 1, stopped(end.why))
                makePlanned(Planned(assumed = false), mark)?.let { macroLog("the stop's own event couldn't be made: $it") }
                return false
            }
            RoundEnd.Done -> {
                // The next round worked out ahead: a round that would differ is told on this round's last event (the game log)
                val next = if (r.round < r.rounds) runCatching { plan(plan.model, r.macro, null, plan.tentative) }
                    .onFailure { macroLog("round ${r.round + 1}/${r.rounds} couldn't be worked out ahead: $it") }.getOrNull() else null
                val stopAhead = next?.end as? RoundEnd.Stop
                val mark = when {
                    r.round >= r.rounds -> MacroEnd.Done
                    stopAhead != null -> stopped(stopAhead.why)
                    else -> null
                }
                if (!apply(r, plan.events, mark)) return false
                val inputs = plan.events.sumOf { it.inputs.size }
                // A long round counts as several: the board is shown, and Stop heard, in between
                macroBudget -= inputs / MACRO_ROUND_INPUTS
                macroLog("round ${r.round}/${r.rounds}: ${plan.events.size} events ($inputs inputs) made; next " +
                    when {
                        next == null -> "none (the last)"
                        stopAhead != null -> "round ${r.round + 1} would stop (worked out to step ${Macros.numbered(r.macro.steps, stopAhead.step)}): ${stopAhead.said}"
                        else -> "fits"
                    })
                when (mark) {
                    MacroEnd.Done -> { endRun(MacroEnd.Done); return true }
                    is MacroEnd.Stopped -> { r.round++; endRun(mark); return true }
                    null -> {}
                }
                r.round++
                r.at = session.tip
                r.ahead = next
                r.aheadAt = session.tip
                r.aheadDue = null
                return true
            }
        }
    }

    /** Makes [events] of the repeat [r] at the head (each as worked out: the engine is deterministic, the random answers the
     * line's), [end] on the last; whether all were made (else the repeat ends). */
    private fun apply(r: Run, events: List<Planned>, end: MacroEnd?): Boolean {
        for ((i, planned) in events.withIndex()) {
            val about = planned.inputs.firstOrNull()?.takeIf { planned.assumed }?.let { WhoActs.playerOf(model.engine, it) }
            val mark = markOf(r.macro, r.from, r.rounds, r.round, end.takeIf { i == events.lastIndex },
                first = about != null && r.told.add(about))
            val why = makePlanned(planned, mark)
            if (why != null) {
                macroLog("round ${r.round}/${r.rounds}: event ${i + 1} of ${events.size} (${planned.inputs}) couldn't be made: $why")
                stopRun(MacroCause.Failed)
                return false
            }
            r.events++
            macroEvents++
        }
        return true
    }

    /** Makes [planned] as an event at the tip with [mark] and sends it; why not, or null. */
    private fun makePlanned(planned: Planned, mark: MacroMark): String? {
        val before = informationRule { if (planned.assumed || tentative()) InformationRule.Before.of(model) else null }
        val builder = open()
        try {
            builder.answerRandoms()
            for ((i, input) in planned.inputs.withIndex()) {
                builder.perform(input, assumedBy = if (planned.assumed && i == 0) me else null)
                builder.answerRandoms()
            }
        } catch (e: RuntimeException) {
            session.abandon()
            return "refused by the engine: ${e.message}"
        }
        if (before != null && shows(before, builder) != null) { session.abandon(); return "it would show a card held back" }
        builder.mode = if (planned.assumed) theirMode(model.engine) else mode
        builder.macro = mark
        val event = session.sendEvent()
        if (!planned.assumed) {
            origins[event.id] = true
            if (origins.size > MAX_ORIGINS) origins.remove(origins.keys.first())
        }
        send(GameAction.Submit(session.submission(event)))
        return null
    }

    /** One event of a round: its inputs in order (the line's random answers after each are made again with it); [assumed]: it
     * begins with the other player's input, assumed by this player. */
    private class Planned(val assumed: Boolean, val inputs: MutableList<Input> = mutableListOf())

    /** How working a round out ended. */
    private sealed interface RoundEnd {
        data object Done : RoundEnd
        /** The round can't be made as recorded, now or by waiting: the repeat stops before it (spec point 6; owner, 2026-12-12:
         * a repeat runs deterministically, so where a round would wait it stops). [step]: the step it was worked out to; [log]:
         * more of it for the logs. */
        data class Stop(val why: MacroCause, val step: Int, val log: String? = null) : RoundEnd {
            val said: String get() = Macros.plain(why) + (log?.let { " ($it)" } ?: "")
        }
    }

    /** A round worked out: its [events] up to [end], the state after them ([model]) and whether the line is tentative there. */
    private class Plan(val events: List<Planned>, val end: RoundEnd, val model: GameModel, val tentative: Boolean)

    /**
     * Works out a round of [macro] on [m] (a copy, used up): the player's steps by their qualifiers ([Macros.resolve]); the other
     * player's passes assumed wherever they may be (CR 733.2a, as premoves), forced passes made for them; engine-automatic
     * answers and the line's random answers as ever. Each event checked by the information rule while the line is (or becomes)
     * tentative. Anything the round would wait for stops it (owner, 2026-12-12: a macro automates the player's own actions):
     * any question of the other player's (even one their remembered answers or Quick would answer), a pass of theirs that
     * can't be assumed, a step the information rule holds back. [due]: the line the first event starts.
     */
    private fun plan(m: GameModel, macro: Macro, due: Int?, tentative0: Boolean): Plan {
        val steps = macro.steps
        val round = Macros.round(m, steps)
        var step = 0
        // How many steps it made (those that have nothing to do this time are left out)
        var made = 0
        /** What lies on the Stack under the round where its step to make comes: what [MacroStep.left] counts from. */
        fun under(): Int = Macros.waiting(m.engine, me) - (if (step == 0) 0 else steps[step - 1].left)
        // As the first step is made ([mine]); until then the recorded round's by how the Stack was as it began
        var base = Macros.waiting(m.engine, me) + steps.first().before
        // Whether the recorded round went on in the turn; the turn steps begun since the step before ([MacroStep.came])
        val turns = Macros.turns(steps)
        val came = mutableListOf(m.engine.turn.step)
        val events = mutableListOf<Planned>()
        var tentative = tentative0
        var open: OpenEvent? = null
        var line = due
        var random = false
        /** Ends the open event: built, or (the information rule holds it back) taken back whole, its steps with it. */
        fun close(): Boolean {
            val o = open ?: return true
            open = null
            if (o.before != null && shownBy(o.before, o.builder, m) != null) {
                o.builder.abandon()
                step = o.step
                return false
            }
            o.builder.build()
            events += o.planned
            if (o.planned.assumed) tentative = true
            return true
        }
        /** The last step made, for a stop's reason (null: none yet). */
        fun last(): Int? = (step - 1).takeIf { it >= 0 }
        fun stop(why: MacroCause, log: String? = null): Plan {
            open?.builder?.abandon().also { open = null }
            return Plan(events, RoundEnd.Stop(Macros.counted(why, steps), step, listOfNotNull(log, "after a random result".takeIf { random }).joinToString().ifEmpty { null }), m, tentative)
        }
        // TRN-067: the information rule holds a step back (the open event is taken back, [step] with it)
        fun held() = stop(MacroCause.Hidden(step.coerceAtMost(steps.lastIndex), opponent))
        fun done(): Plan = when {
            !close() -> held()
            // Every step was left out (a pass over what isn't there this time): nothing would be repeated
            made == 0 -> stop(MacroCause.NotAllowed(0, Macros.doing(steps.first(), round)), "no step of the round has anything to do")
            else -> Plan(events, RoundEnd.Done, m, tentative)
        }
        /** Begins an event ([assumed]: the other player's input first) after ending the open one; false when the information
         * rule held that one back. */
        fun begin(assumed: Boolean): OpenEvent? {
            if (!close()) return null
            // The state before the event, a new line's reorder included in what it judges (as the device's own events are, [make])
            val before = if (assumed || tentative) informationRule { InformationRule.Before.of(m) } else null
            val b = EventBuilder(m, "~macro", "~macro", me.value)
            line?.let { b.startLine(it, assumeReveals.reshuffles(lineBranch)); line = null }
            // STK-277: every choice asked, as in the recorded round
            b.everyChoice = true
            return OpenEvent(b, Planned(assumed), before, step).also { open = it }
        }
        /** The turn steps by which the recorded round came to the step to make, or to its end. */
        fun way(): List<TurnStep> = if (step < steps.size) steps[step].came else steps.last().went
        /** The round doesn't come to where the recorded one was; one without a step yet has begun somewhere else in the turn. */
        fun wentOn(s: GameState): Plan {
            val from = steps.first().came.lastOrNull()?.takeIf { step == 0 }
            return stop(if (from != null) MacroCause.Elsewhere(ResumePoints.position(from), ResumePoints.position(s.turn.step))
                else MacroCause.WentOn(last(), ResumePoints.position(s.turn.step)), "turn steps $came, recorded ${way()}")
        }
        /** What [b] made from its engine step [from] on: the objects of the step before, the turn steps begun. */
        fun follow(b: EventBuilder, from: Int) {
            val changes = b.engineSteps.drop(from).flatMap { it.changes }
            round.made.lastOrNull()?.let { list -> Macros.newObjects(changes).forEach { if (it !in list) list += it } }
            came += Macros.begun(changes)
        }
        /** The open event to add the player's own or an automatic input to (a new one after an assumed input when [own]). */
        fun ownEvent(own: Boolean): OpenEvent? = open?.takeIf { !own || !it.planned.assumed } ?: begin(false)
        fun perform(o: OpenEvent, input: Input, assumed: Boolean): String? {
            val b = o.builder
            val mark = b.mark()
            val from0 = b.engineSteps.size
            try {
                b.perform(input, assumedBy = if (assumed) me else null)
                val k = b.engineSteps.size
                b.answerRandoms()
                if (b.engineSteps.size > k) random = true
            } catch (e: RuntimeException) { b.takeBack(mark); return e.message ?: "refused" }
            o.planned.inputs += input
            follow(b, from0)
            return null
        }
        /** The player's own step at their decision or priority: null to go on, else how the round ends. */
        fun mine(): Plan? {
            if (step >= steps.size) return done()
            val s = steps[step]
            if (made == 0) base = under()
            when (val r = Macros.resolve(s, step, m, me, round)) {
                is Macros.Resolution.Failed -> return stop(r.why)
                is Macros.Resolution.Made -> {
                    val o = ownEvent(own = true) ?: return held()
                    val from = o.builder.engineSteps.size
                    val payment = m.engine.pending?.decision as? Decision.ManaPayment
                    round.next(r.chosen)
                    came.clear()
                    perform(o, r.input, false)?.let { return stop(MacroCause.NotAllowed(step, Macros.doing(s, round)), "${r.input}: $it") }
                    // Owner, 2026-12-24: autotapped anew each round, but never taking more from the player than the recorded payment took
                    if (payment != null && s.answer != Qualifier.SameAnswer) {
                        val changes = o.builder.engineSteps.drop(from).firstOrNull { it.input != null }?.changes.orEmpty()
                        Macros.costlier(step, s, r.input, changes, payment.player, m, round)?.let { return stop(it, "recorded ${s.price}, autotapped ${r.input}") }
                    }
                    step++
                    made++
                    return null
                }
            }
        }
        /** The game is over on [s], or over for this player (CR 800.4a): the round is made up to there (owner, 2026-12-24), unless they would lose by
         * it, or nobody would win; with nothing of it made yet there is no round any more. */
        fun over(s: GameState): Plan {
            val result = Engine.result(s)
            if (made == 0 && events.isEmpty() && open == null) return stop(MacroCause.GameOver, "$result")
            // CR 104.4a: every player losing at once is a draw
            val lost = result != GameResult.Draw && (s.player(me).lost || result is GameResult.Won && result.winner != me)
            if (lost || result !is GameResult.Won) return stop(MacroCause.GameEnds(last(), me.takeIf { lost }), "$result")
            return if (close()) Plan(events, RoundEnd.Done, m, tentative) else held()
        }
        var n = 0
        while (true) {
            if (++n > MAX_ROUND_INPUTS) return stop(MacroCause.Endless, "more than $MAX_ROUND_INPUTS inputs in one round")
            val s = m.engine
            if (Engine.result(s) != null || s.player(me).lost) return over(s)
            val d = s.pending?.decision
            if (d != null) {
                if (d is Decision.Random) {
                    val o = ownEvent(own = false) ?: return held()
                    val from = o.builder.engineSteps.size
                    o.builder.answerRandoms()
                    follow(o.builder, from)
                    random = true
                    continue
                }
                if (d is Decision.NamedCard) {
                    val named = (if (Host.decider(s, d.player) == me) namedCard(d) else null)
                        ?: return stop(MacroCause.NotLoaded(last()), "$d")
                    val o = ownEvent(own = true) ?: return held()
                    perform(o, named, false)?.let { return stop(MacroCause.Failed, "$named: $it") }
                    continue
                }
                if (Host.decider(s, d.player) == me) {
                    // The recorded round passed first to let its question come: here that was done before the round began
                    if (made == 0 && step == 0) repeat(Macros.beginsAt(steps, m, d, round) ?: 0) { round.next(); came.clear(); step++ }
                    if (if (step < steps.size) !Macros.answers(steps[step], m, d, round) else !Macros.endsAt(steps, m, d, round)) {
                        // Another question than the recorded round's: one they answered before it came, or one with a single possible answer, leaves
                        // them nothing to decide (a payment does: it takes something from them; so does the only way left to pay a cost that the game asks
                        // about all the same, STK-283)
                        val pays = d is Decision.ManaPayment || d is Decision.ChooseOption && d.unpayable.isNotEmpty()
                        val only = WhoActs.automaticAnswer(m, d) ?: (if (pays) null else WhoActs.quickAnswer(m, d))
                            ?: return stop(Macros.newQuestion(minOf(step, steps.lastIndex), m, d, round, after = step >= steps.size))
                        val o = ownEvent(own = true) ?: return held()
                        perform(o, only, false)?.let { return stop(MacroCause.Failed, "$only: $it") }
                        continue
                    }
                    mine()?.let { return it }
                    continue
                }
                WhoActs.automaticAnswer(m, d)?.let { a ->
                    val o = ownEvent(own = false) ?: return held()
                    perform(o, a, false)?.let { return stop(MacroCause.Failed, "$a: $it") }
                    continue
                }
                // Owner, 2026-12-12: the other player's decisions are left out of macros, so their question stops the round
                return stop(MacroCause.TheirChoice(last(), Host.decider(s, d.player)), "${d.kind} ${d.id.value}")
            }
            val holder = s.priority.holder
            val next = steps.getOrNull(step)?.input
            val declares = next is Input.DeclareAttackers || next is Input.DeclareBlockers
            // How many turn steps the recorded round went through from here to the step to make, or to its end (null: it went another way)
            val ahead = if (step == 0) Macros.ahead(way(), s.turn.step) else Macros.ahead(way(), came)
            if (holder == null) {
                if (step >= steps.size && ahead != null && ahead <= 0) return done()
                // CR 508.1, 509.1: attackers or blockers are awaited. The player's own are a step of theirs; the other player's blocks are theirs
                // to choose, as any question
                val awaited = s.players.firstNotNullOfOrNull { p -> Engine.options(s, p.id, m.keptView(), EnginePreferences.of(s))
                    .firstOrNull { it is Input.DeclareAttackers || it is Input.DeclareBlockers }?.let { Host.decider(s, p.id) to it } }
                if (awaited != null && awaited.first != me) return stop(MacroCause.TheirChoice(last(), awaited.first), "attackers or blockers, ${s.turn.step}")
                if (awaited == null || declares && step > 0 && ahead != 0 || !declares && step == 0 && ahead == null) return wentOn(s)
                if (!declares) return stop(MacroCause.NewQuestion(minOf(step, steps.lastIndex), if (awaited.second is Input.DeclareAttackers) "attackers" else "blockers",
                    after = step >= steps.size), "turn steps $came, recorded ${way()}")
                mine()?.let { return it }
                continue
            }
            if (Host.decider(s, holder) == me) {
                // The round goes through the turn steps of the recorded one ([MacroStep.came]) and by the Stack as it had it
                // ([MacroStep.left]), whoever could do what at each pass there and here (a forced pass is no step, STK-246): what lies on the
                // Stack beyond it resolves before the next step, all of it before a pass that was made with nothing there, and a question still
                // to come over the Stack is let come (the one the round begins with from all that lies there)
                val more = s.stack.size - base - (if (step == 0) 0 else steps[step - 1].left)
                val over = s.stack.isNotEmpty() && (more > 0 || next is Input.Answer && (made == 0 || s.stack.size > base) || next is Input.PassPriority && steps[step].idle)
                // Whether the round's first step has its place in the turn: the recorded one went on in the turn from there, or it is the turn's own
                // (an attack, blocks, a pass with nothing on the Stack)
                val bound = step > 0 || turns || declares || next is Input.PassPriority && steps[0].idle
                val passes = when {
                    // Any other is made where the round begins, wherever the recording was begun, or where they can first do something
                    !bound && next !is Input.Answer -> if (s.stack.isNotEmpty()) over else ahead != 0 && Stops.forcedPass(m, holder)
                    // Never by itself past their own main phase, where the recorded round had a step (their pass there is one)
                    ahead != null && ahead > 0 -> if (Stops.stop(s, holder)) return wentOn(s) else true
                    ahead == 0 || ahead != null && step >= steps.size || !bound && s.stack.isNotEmpty() -> over
                    step > 0 -> return wentOn(s)
                    // A round begun elsewhere in the turn goes on to where the recorded one began: while they can do nothing, over what lies on the Stack,
                    // to the attack or the blocks it begins with (CR 507.2, 508.2), or out of the combat phase the round before ended in
                    Stops.forcedPass(m, holder) -> true
                    !bound -> false
                    s.stack.isNotEmpty() || turns && Macros.combat(s.turn.step) || next is Input.DeclareAttackers && s.turn.step == TurnStep.BeginningOfCombat ||
                        next is Input.DeclareBlockers && s.turn.step == TurnStep.DeclareAttackers -> true
                    else -> return wentOn(s)
                }
                if (passes) {
                    val o = ownEvent(own = true) ?: return held()
                    perform(o, Input.PassPriority(holder), false)?.let { return stop(MacroCause.Failed, "the player's pass: $it") }
                    continue
                }
                // A pass over something that isn't there this time: made, it would let something else resolve or move the game on
                val nothingThere = next is Input.PassPriority && !steps[step].idle && (more < 0 || s.stack.isEmpty())
                // Attacking with nothing where nothing could attack this time: the game didn't ask (CR 508.8)
                if (nothingThere || next is Input.DeclareAttackers && next.attacks.isEmpty()) { round.next(); came.clear(); step++; continue }
                mine()?.let { return it }
                continue
            }
            if (Stops.forcedPass(m, holder)) {
                val o = ownEvent(own = false) ?: return held()
                perform(o, Input.PassPriority(holder), false)?.let { return stop(MacroCause.Failed, "a forced pass: $it") }
                continue
            }
            // CR 733.2a, I-D57: the other player's pass assumed, as a premove's
            val pass = Input.PassPriority(holder)
            if (!assumable(pass, m)) return stop(MacroCause.TheirMove(last(), Host.decider(s, holder)))
            val o = begin(true) ?: return held()
            perform(o, pass, true)?.let { return stop(MacroCause.TheirMove(last(), Host.decider(s, holder)), it) }
        }
    }

    /** The event a round being worked out has open: its [builder], what it makes ([planned]), the state before it when the
     * information rule judges it ([before]), and the round's [step] when it began (taken back with it). */
    private class OpenEvent(val builder: EventBuilder, val planned: Planned, val before: InformationRule.Before?, val step: Int)

    /** The device's reproduction bundle (I-D43) on the engine-state model, with [codec] (the game's definitions). */
    fun repro(codec: EngineJson): GameRepro {
        val base = if (session.drafting) null else session.stateAt(session.lineStart)
        return GameRepro(me = me.value, definitions = codec.encodeDefinitions(), lineStart = session.lineStart,
            base = base?.let(codec::encodeModel), events = session.events.map(codec::encodeEvent),
            pending = session.pending.map(codec::encodeEvent), localHead = session.localHead,
            localHeads = heads.mapKeys { it.key.value }, lines = lines, settings = settings, log = record.toList(),
            autoplays = mapOf(opponent.value to opponentAutoplay))
    }

    companion object {
        /** Local-head reports while playback runs go out at most this often. */
        const val SEEN_EVERY_MS = 2_000L
        /** The refusal of an input that would show the player hidden cards while their line is tentative (§5). */
        const val REVEALS_HIDDEN = Authority.REVEALS_HIDDEN
        /** The refusal of an input that would show the player a random result the information rule holds back (TRN-067: the
         * game's "Reshuffle libraries on branch" off), or both that and hidden cards. */
        const val REVEALS_RANDOM = "revealsRandom"
        const val REVEALS_HIDDEN_OR_RANDOM = "revealsHiddenOrRandom"

        /** The refusal of an input the information rule holds back for [held]. */
        fun refusalOf(held: Held): String = when (held) {
            Held.Cards -> REVEALS_HIDDEN
            Held.Random -> REVEALS_RANDOM
            Held.Both -> REVEALS_HIDDEN_OR_RANDOM
        }

        /** What the information rule held back of a refused input ([refusalOf]), or null for any other refusal. */
        fun heldOf(refusal: String?): Held? = when (refusal) {
            REVEALS_HIDDEN -> Held.Cards
            REVEALS_RANDOM -> Held.Random
            REVEALS_HIDDEN_OR_RANDOM -> Held.Both
            else -> null
        }
        const val REWIND_REQUESTED = "rewindRequested"
        /** The note of a draft the main line dropped under it (a branch, a rewind, another event at the head). */
        const val DRAFT_DROPPED = "draftDropped"

        /** The object an action of [inputs] was made on, by its first input: the card cast or played, the source
         * activated; null for anything made on the main button (a pass, a declaration, an answer). */
        fun madeOn(inputs: List<Input>): ObjectId? = when (val first = inputs.firstOrNull()) {
            is Input.Cast -> first.card
            is Input.PlayLand -> first.card
            is Input.Activate -> first.source
            else -> null
        }
        /** Events a device keeps before the earlier local head (undo targets and request previews further back come
         * from the server). */
        const val KEPT_EVENTS = 64
        private const val MAX_ORIGINS = 256
        /** Macros: how many points inside other players' repeats Undo can go back to ([steppedFrom]). */
        private const val MAX_STEPPED = 2000
        /** How many of the player's repeats over are kept ([ran]). */
        private const val MAX_RAN = 20
        private const val MAX_AUTOMATIC_EVENTS = 200
        /** Macros: the inputs one round is worked out to at most: twenty creatures' triggers a few times over are some hundreds. */
        private const val MAX_ROUND_INPUTS = 1000
        /** Macros: the rounds of a repeat one [advance] makes at most (the board is published between, so its band counts on), one of more than
         * [MACRO_ROUND_INPUTS] inputs counted as several. */
        const val MACRO_ROUNDS_PER_ADVANCE = 20
        private const val MACRO_ROUND_INPUTS = 20
        /** TRN-119 (owner 2026-12-04): how many steps made by itself a [landing] follows before it says it can't foresee it. */
        const val MAX_LANDING_STEPS = 16
        /** The id a [landing]'s points are named by after its first step (no event of the game: foreseen only). */
        const val LANDING_EVENT = "~landing"
        private const val MAX_FOLDED = 500
        /** How many entries the device's record keeps (the bundle's [GameRepro.log]; a report's bound drops its oldest first). */
        const val MAX_RECORD = 4000
        private const val MAX_ENTRY = 300
        /** The most settings changes [sentSettings] keeps to take back. */
        private const val MAX_SENT_SETTINGS = 8
        private const val MAX_PROBES = 64

        /**
         * SYS-011 (owner, 2026-11-04): whether an own action tapped on the board [seen] is still the same decision on
         * [now], the board the device has moved on to (the other player's event arrived, an assumption was confirmed),
         * so it is made there instead of refused. The same when nothing the game state holds differs: the same input
         * count (no input in between), turn and step, priority (its holder and the passes in a row), open decision (its
         * id names what is asked, of whom, after how many inputs) and its options, Stack, combat, every object (zones,
         * what is known of hidden cards, targets) and player; only what no decision depends on may differ (stable
         * decision identity, owner 2026-11-05): the record of what happened ([arcanum.engine.Inspect.events]), the timestamp counter and
         * the order of the libraries' unknown parts (a new line's reshuffle, §9; the places a player knows are compared).
         * Any other change (a new Stack object, another step, a chosen target gone, a hidden card shown) is a different
         * decision: the player never saw that point.
         */
        fun sameDecision(seen: GameState, now: GameState): Boolean = seen === now || sameDecisionPoint(seen, now)

        /**
         * HIS-096, TRN-070 (owner 2026-11-06): whether the Assume [setting] of [me] assumes [holder]'s pass on [s] (their
         * priority, never at their own main phase), defined from the response modes, so it changes with them: Never at no
         * point (as Control stops everywhere); Normal wherever Normal mode would pass ([Stops.passes]), and at their pause
         * at [me]'s end step and right after [me]'s attack (nothing of [me]'s follows before their next real answer, so it
         * never takes anything back); When they have no mana as Normal and also while [noMana]; Always at every point.
         * Whatever the setting, the device also assumes a pass [holder]'s own response mode would make ([GameDevice]); the
         * setting counts only at points [me] began ([pointOwner], owner 2026-11-07).
         */
        fun settingAssumes(setting: AssumeResolves, s: GameState, holder: PlayerId, me: PlayerId, noMana: () -> Boolean): Boolean {
            fun normal() = Stops.passes(ResponseMode.Normal, s, holder) { false } || (s.stack.isEmpty() && s.turn.active == me &&
                (s.turn.step == TurnStep.End || s.turn.step == TurnStep.DeclareAttackers))
            return when (setting) {
                AssumeResolves.Never -> false
                AssumeResolves.Normal -> normal()
                AssumeResolves.WhenNoMana -> normal() || noMana()
                AssumeResolves.Always -> true
            }
        }

        /**
         * HIS-096 (owner 2026-11-07): who began the point at [state], the end of [line] (the main line's events up to it,
         * oldest first): the player who made the last real input since the step began. A real input is a cast, a land
         * played, an activation, a declaration of attackers or blockers (an empty one too) or an answer to a decision;
         * an assumed one (assumed blocks) is the input of the player who assumed it; never a pass, a random answer or an
         * engine-automatic answer one device made for the other player. Whose turn it is and who controls the top of the
         * Stack don't matter. With no real input since the step began (a beginning-of-step trigger), or none on [line]
         * (its older events trimmed), the active player.
         */
        fun pointOwner(line: List<GameEvent>, state: GameState): PlayerId {
            for (event in line.asReversed()) {
                val steps = event.engine?.steps ?: continue
                for (step in steps.asReversed()) {
                    // The step began after this step's input (its changes follow it): nothing later was a real input
                    if (step.changes.any { it is arcanum.engine.change.Change.Step && (it.before.step != it.after.step ||
                            it.before.number != it.after.number) }) return state.turn.active
                    val input = step.input ?: continue
                    realInputBy(event, step, input)?.let { return it }
                }
            }
            return state.turn.active
        }

        /**
         * STK-213: whether [player] cast a spell or activated an ability of their own (their real input, not assumed) since the
         * current step began, on [line] up to its last event: the newest events first, until the step's beginning (a step
         * change among an event's changes) or [ACTED_LOOKBACK] events.
         */
        fun actedInStep(line: List<GameEvent>, player: PlayerId, building: List<EngineStep> = emptyList(), builder: String? = null): Boolean {
            /** True: acted; false: the step began; null: nothing in [steps] decides it. */
            fun scan(steps: List<EngineStep>, author: String?): Boolean? {
                for (step in steps.asReversed()) {
                    if (step.changes.any { it is arcanum.engine.change.Change.Step && (it.before.step != it.after.step ||
                            it.before.number != it.after.number) }) return false
                    val input = step.input ?: continue
                    val by = when (input) { is Input.Cast -> input.player; is Input.Activate -> input.player; else -> null } ?: continue
                    if (by == player && step.assumedBy == null && author == player.value) return true
                }
                return null
            }
            scan(building, builder)?.let { return it }
            for ((n, event) in line.asReversed().withIndex()) {
                if (n >= ACTED_LOOKBACK) return false
                // TRN-172: what the player controlling them did for them is theirs here
                scan(event.engine?.steps ?: continue, if (event.decidedFor == player) player.value else event.author)?.let { return it }
            }
            return false
        }

        /** How far back [actedInStep] looks: a step holds few events. */
        private const val ACTED_LOOKBACK = 200

        /** The player whose real input [input] (of [step] in [event]) is ([pointOwner]), or null when it is none. */
        private fun realInputBy(event: GameEvent, step: EngineStep, input: Input): PlayerId? {
            val player = when (input) {
                is Input.Cast -> input.player
                is Input.PlayLand -> input.player
                is Input.Activate -> input.player
                // CMB-108: whoever chose it, for another player too
                is Input.DeclareAttackers, is Input.DeclareBlockers -> PlayerId(event.author)
                is Input.SetupAnswer -> input.player
                // The decision it answered, as the step's first change of the open decision records it
                is Input.Answer -> step.changes.firstNotNullOfOrNull { change ->
                    (change as? arcanum.engine.change.Change.PendingSet)?.before?.decision?.takeIf { it.id == input.decision }
                }?.takeIf { it !is Decision.Random }?.player
                else -> null
            } ?: return null
            // An assumed input (assumed blocks) began the point for the player who pressed Assume: the other player did
            // nothing there. Else only the author's own counts (an answer made by a device for the other player is
            // engine-automatic: it decides nothing)
            // TRN-172: what a player did for one they control counts as their own
            return step.assumedBy ?: PlayerId(event.author).takeIf { it == player || event.decidedFor == player }
        }

        /**
         * HIS-110: the reveals in [event] ([arcanum.engine.change.GameEvent.Revealed]: shown to every player, CR 701.20), one
         * per reveal in order, with what made each: the source the change carries (a spell's or ability's instructions), else
         * the card cast or the ability's source of the step's input (a cost). HIS-114: with them, in the same order, the
         * cards that left a public pile for a hidden zone ([leftPiles]), whoever moved them (the caller tells them apart).
         */
        fun revealsIn(event: GameEvent, items: (ObjectId) -> arcanum.engine.state.StackItem? = { stackItemIn(event, it) },
            /** ZON-127: whose hand the card is in (now), null when it is in none, for the looks at a hand ([handLooks]). */
            handOwner: (ObjectId) -> PlayerId? = { null },
            /** ZON-144, ZON-145: the looks at a library or face-down permanents to open, by their change ([cardLooks]). */
            cardLooks: (arcanum.engine.change.Change.Shown) -> List<CardLook> = { emptyList() }): List<Reveal> {
            val all = event.engine?.steps.orEmpty().flatMap { step ->
                // HIS-282 (problem report SG6MC4): the cards revealed by the step of a decision answered in this step: the step redone
                // with its answer reveals them again, already shown where the decision opened
                val carried = HashSet<ObjectId>()
                step.changes.flatMap { change ->
                    if (change is arcanum.engine.change.Change.ZoneChange) leftPiles(event, step, change, items) + libraryExiles(event, step, change, items)
                    else if (change is arcanum.engine.change.Change.PendingSet) pendingReveals(event, step, change, carried, items)
                    else revealOf(event, step, change, items)?.takeIf { r -> !carriedReveal(change, carried) }?.let(::listOf)
                        ?: handLook(event, step, change, handOwner)?.let(::listOf) ?: lookReveals(event, change, cardLooks)
                }
            }
            // HIS-233: a card the event also revealed ("reveal cards until …, exile them") shows once, in its reveal
            val revealed = all.filter { it.left == null && it.exiled == null }.flatMap { it.cards }.toSet()
            if (revealed.isEmpty()) return all
            return all.mapNotNull { r -> if (r.exiled == null) r else r.copy(cards = r.cards - revealed).takeIf { it.cards.isNotEmpty() } }
        }

        /**
         * HIS-234 (owner 2026-11-19, N18): what an event's text adds for the cards [event] exiled face up from a library, one line
         * per library, from [viewer]'s side ([names] by account): "Exiled from Bob's library: Plains, Mountain", "Exiled from your
         * library: …". The cards are public once there, so every player reads them (HIS-062). Empty when it exiled none.
         */
        fun libraryExileTexts(event: GameEvent, viewer: String, names: Map<String, String>): List<String> {
            val moves = event.engine?.changes.orEmpty().filterIsInstance<arcanum.engine.change.Change.ZoneChange>().flatMap { it.moves }
                .filter { it.from == arcanum.api.Zone.Library && it.to == arcanum.api.Zone.Exile && !it.after.faceDown && !it.before.token }
            return moves.groupBy { it.before.owner }.map { (owner, ms) ->
                val whose = if (owner.value == viewer) "your" else "${names[owner.value] ?: "the other player"}'s"
                "Exiled from $whose library: " + ms.joinToString { m -> m.after.definition?.faces?.getOrNull(m.after.face)?.name ?: "a card" }
            }
        }

        /**
         * HIS-233 (owner 2026-11-19, N18): the cards [change] of [step] in [event] exiled face up from a library, one [Reveal] per
         * player who moved them and library owner, with [Reveal.exiled]. Who moved them as [leftPiles] says. Tokens are left out.
         */
        private fun libraryExiles(event: GameEvent, step: EngineStep, change: arcanum.engine.change.Change.ZoneChange,
            items: (ObjectId) -> arcanum.engine.state.StackItem?): List<Reveal> {
            val inputPlayer = when (val input = step.input) {
                is Input.Cast -> input.player
                is Input.Activate -> input.player
                else -> null
            }
            return change.moves.filter { m -> m.from == arcanum.api.Zone.Library && m.to == arcanum.api.Zone.Exile && !m.after.faceDown && !m.before.token }
                .groupBy { m -> (change.by?.controller ?: inputPlayer ?: m.before.owner) to m.before.owner }
                .map { (key, moves) ->
                    Reveal(event.id, key.first, moves.map { it.before.card }.distinct(), sourceOf(step, change.by), change.by?.name, exiled = LibraryExile(key.second),
                        item = change.by?.item?.let(items))
                }
        }

        /**
         * ZON-127 (owner, 2026-12-01: "Look at target player's hand" opened no panel): the look [change] of [step] in [event] is at
         * cards in another player's hand, or null: a private [arcanum.engine.change.Change.Shown] to the looker of cards that were in
         * a hand not theirs (in it still, [handOwner], or moved out of it by the event). What made it is the spell or ability that
         * resolved in that step.
         */
        private fun handLook(event: GameEvent, step: EngineStep, change: arcanum.engine.change.Change, handOwner: (ObjectId) -> PlayerId?): Reveal? {
            val shown = change as? arcanum.engine.change.Change.Shown ?: return null
            val looker = shown.to ?: return null
            val moved = event.engine?.changes.orEmpty().filterIsInstance<arcanum.engine.change.Change.ZoneChange>().flatMap { it.moves }
                .filter { it.from == arcanum.api.Zone.Hand }.associate { it.before.id to it.before.owner }
            val byOwner = shown.ids.mapNotNull { id -> (moved[id] ?: handOwner(id))?.takeIf { it != looker }?.let { it to id } }
            val owner = byOwner.map { it.first }.distinct().singleOrNull() ?: return null
            val cards = byOwner.mapNotNull { (it.second as? ObjectId.Card)?.card }.distinct()
            if (cards.isEmpty()) return null
            val item = step.changes.filterIsInstance<arcanum.engine.change.Change.StackItemRemoved>().lastOrNull()?.item
            return Reveal(event.id, looker, cards, (item?.source as? ObjectId.Card)?.card, null, item = item, looked = Look(owner))
        }

        /** ZON-144 (problem report PPNPF6, Frost Augur), ZON-145 (Smoke Teller): the looks [change] in [event] is at cards of a library or at
         * face-down permanents ([looks]); empty when it is none. */
        private fun lookReveals(event: GameEvent, change: arcanum.engine.change.Change,
            looks: (arcanum.engine.change.Change.Shown) -> List<CardLook>): List<Reveal> {
            val shown = change as? arcanum.engine.change.Change.Shown ?: return emptyList()
            val looker = shown.to ?: return emptyList()
            return looks(shown).map { found ->
                val source = found.item?.let { it.source ?: it.id }
                Reveal(event.id, looker, found.cards.mapNotNull { (it as? ObjectId.Card)?.card }.distinct(), (source as? ObjectId.Card)?.card, null,
                    item = found.item, looked = found.look)
            }
        }

        /**
         * HIS-282 (problem report SG6MC4, 2026-12-12): the reveals the step waiting on the decision [change] opens made on its way to
         * it ([arcanum.engine.Pending.reveals], CR 701.20a: "reveal the top card … you may put it into your graveyard"), shown
         * where the decision opens, before its answer; those of a decision it answers or replaces are added to [carried].
         */
        private fun pendingReveals(event: GameEvent, step: EngineStep, change: arcanum.engine.change.Change.PendingSet, carried: MutableSet<ObjectId>,
            items: (ObjectId) -> arcanum.engine.state.StackItem?): List<Reveal> {
            val before = change.before
            val after = change.after
            if (before != null && before.decision.id != after?.decision?.id) carried += shownWhileWaiting(before).flatMap(::revealedIds)
            if (after == null || after.decision.id == before?.decision?.id) return emptyList()
            return shownWhileWaiting(after).mapNotNull { happened ->
                if (carriedReveal(happened, carried)) null else revealOf(event, step, happened, items)
            }.also { opened -> if (opened.isNotEmpty()) carried += shownWhileWaiting(after).flatMap(::revealedIds) }
        }

        /**
         * HIS-282, STK-225, STK-229: the reveals of [pending]'s step that open panels while it waits: not those whose cards its question
         * draws itself (a choice among the revealed cards, STK-241..STK-245; the face-up pile of a pile choice, STK-229): those show in
         * the question's own panel, and the reveal made again with its answer shows as it did before.
         */
        private fun shownWhileWaiting(pending: arcanum.engine.Pending): List<arcanum.engine.change.Change.Happened> {
            val drawn: Set<ObjectId> = when (val d = pending.decision) {
                is Decision.ChooseObjects -> (d.options + d.others).toSet()
                is Decision.ChooseOption -> d.piles?.let { it.first + if (it.secondFaceDown) emptyList() else it.second }.orEmpty().toSet()
                else -> emptySet()
            }
            return pending.reveals.filter { r -> revealedIds(r).none { it in drawn } }
        }

        private fun revealedIds(change: arcanum.engine.change.Change.Happened): List<ObjectId> =
            (change.event as? arcanum.engine.change.GameEvent.Revealed)?.ids.orEmpty()

        /** HIS-282: [change] reveals only cards [carried] already showed (a waiting step's reveal, made again as it is redone). */
        private fun carriedReveal(change: arcanum.engine.change.Change, carried: Set<ObjectId>): Boolean {
            val ids = ((change as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.Revealed)?.ids ?: return false
            return ids.isNotEmpty() && carried.containsAll(ids)
        }

        /** Owner, 2026-12-29: whether the event [start] a game starts with tells [viewer] of a companion ([Reveal.companionNews]): their view
         * then begins before it, so their device shows it to them as any event they haven't seen. */
        fun startsWithNews(start: GameEvent, viewer: PlayerId): Boolean = revealsIn(start).any { it.companionNews(viewer) }

        /** HIS-110: the reveal [change] of [step] in [event] is, or null. HIS-303: without the cards everyone saw in a public zone right before. */
        private fun revealOf(event: GameEvent, step: EngineStep, change: arcanum.engine.change.Change, items: (ObjectId) -> arcanum.engine.state.StackItem?): Reveal? {
            val happened = change as? arcanum.engine.change.Change.Happened ?: return null
            val revealed = happened.event as? arcanum.engine.change.GameEvent.Revealed ?: return null
            val cards = (revealed.ids - revealed.public.toSet()).mapNotNull { (it as? ObjectId.Card)?.card }.distinct()
            if (cards.isEmpty()) return null
            // CR 103.2b: the step that reveals a companion marks it so
            val companion = step.changes.any { c -> c is arcanum.engine.change.Change.ObjectStatusChanged &&
                c.after == arcanum.engine.state.ObjectStatus.RevealedCompanion && c.id in revealed.ids }
            return Reveal(event.id, revealed.player, cards, sourceOf(step, happened.by), happened.by?.name, item = happened.by?.item?.let(items), companion = companion)
        }

        /** STK-181: the Stack item [id] as [event]'s changes have it (put on the Stack, changed or removed there), or null. */
        fun stackItemIn(event: GameEvent, id: ObjectId): arcanum.engine.state.StackItem? =
            event.engine?.changes.orEmpty().asReversed().firstNotNullOfOrNull { c ->
                when (c) {
                    is arcanum.engine.change.Change.StackItemAdded -> c.item.takeIf { it.id == id }
                    is arcanum.engine.change.Change.StackItemRemoved -> c.item.takeIf { it.id == id }
                    is arcanum.engine.change.Change.StackItemUpdated -> c.after.takeIf { it.id == id }
                    else -> null
                }
            }

        /** What made a change of [step] that says [by]: its source card, else the card cast or the ability's source of the
         * step's input (a cost); null when none is a card. */
        private fun sourceOf(step: EngineStep, by: arcanum.engine.change.CausedBy?): arcanum.engine.state.CardId? {
            val source = by?.source ?: when (val input = step.input) {
                is Input.Cast -> input.card
                is Input.Activate -> input.source
                else -> null
            }
            return (source as? ObjectId.Card)?.card
        }

        /**
         * HIS-114 (owner playtest 2026-11-09): the cards [change] of [step] in [event] moved out of a public pile (a graveyard,
         * or exile face up) into a hidden zone (a hand, a library), one [Reveal] per player who moved them, pile and zone,
         * with [Reveal.left]. Who moved them: the controller of what made the move, else the player of the step's input
         * (a cost), else the card's owner. Tokens are left out (they cease to exist there). Cards put into a library are listed by
         * name: its owner doesn't reveal the order they went in (HIS-062, CR 401.4; push review 2026-12-24).
         */
        private fun leftPiles(event: GameEvent, step: EngineStep, change: arcanum.engine.change.Change.ZoneChange,
            items: (ObjectId) -> arcanum.engine.state.StackItem?): List<Reveal> {
            val inputPlayer = when (val input = step.input) {
                is Input.Cast -> input.player
                is Input.Activate -> input.player
                else -> null
            }
            return change.moves.filter { m ->
                (m.from == arcanum.api.Zone.Graveyard || m.from == arcanum.api.Zone.Exile) && !m.before.faceDown && !m.before.token &&
                    (m.to == arcanum.api.Zone.Hand || m.to == arcanum.api.Zone.Library)
            }.groupBy { m -> Triple(change.by?.controller ?: inputPlayer ?: m.before.owner, m.from to m.to, m.after.owner) }
                .map { (key, moves) ->
                    val (mover, zones, owner) = key
                    val listed = if (zones.second != arcanum.api.Zone.Library) moves
                        else moves.sortedWith(compareBy({ it.before.definition.faces.first().name }, { it.before.card.value }))
                    Reveal(event.id, mover, listed.map { it.before.card }.distinct(), sourceOf(step, change.by), change.by?.name,
                        LeftPile(zones.first, zones.second, owner), item = change.by?.item?.let(items))
                }
        }

        /**
         * HIS-112: the plays [viewer]'s table shows of [event], in the order they were put on the Stack: every spell cast,
         * ability activated (mana abilities never use the Stack) and trigger of the other player's, and [viewer]'s own
         * triggers; and every copy of a spell or ability, whoever's (D6, owner 2026-11-19), flying in from what copied it; and
         * every special action of the other player's (owner, 2026-11-20: [PlayKind.Special], in its step's place).
         */
        fun showsIn(event: GameEvent, viewer: PlayerId): List<PlayShow> = momentsIn(event, viewer).filterIsInstance<PlayShow>()

        /**
         * HIS-112, HIS-113: what holds [viewer]'s view in [event], in the order it happened: the plays shown ([showsIn]) and
         * each combat damage step that deals damage (owner 2026-11-25: declaring attackers holds nothing).
         */
        fun momentsIn(event: GameEvent, viewer: PlayerId): List<ViewMoment> {
            val moments = ArrayList<ViewMoment>()
            var damageStep = false
            // Problem report R37TFU: each combat damage step's hold its own (first strike's, then the regular one, CR 510.4)
            var holds = 0
            // HIS-112 (owner 2026-11-12): where each spell was cast from, for its flight in
            val castFrom = HashMap<ObjectId, arcanum.api.Zone>()
            // D6: what copied each copy, for its flight in
            val copiers = event.engine?.changes.orEmpty().mapNotNull { (it as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.Copied }
                .associate { it.copy to it.by }
            // HIS-112 (owner, 2026-11-20): the activations that were special actions: never put on the Stack, so no activation
            // was recorded for them (CR 116.2; mana abilities record theirs, CR 605)
            val activated = event.engine?.changes.orEmpty().mapNotNullTo(HashSet()) {
                ((it as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.Activated)?.let { a -> a.source to a.ability }
            }
            val stacked = event.engine?.changes.orEmpty().mapNotNullTo(HashSet()) { c ->
                (c as? arcanum.engine.change.Change.StackItemAdded)?.takeIf { arcanum.engine.change.Meaning.Activated in it.meanings }?.item?.source
            }
            for (step in event.engine?.steps.orEmpty()) {
                val input = step.input as? Input.Activate
                if (input != null && !event.decidedBy(viewer, input.player) && (input.source to input.ability.key) !in activated && input.source !in stacked)
                    moments += PlayShow(event.id, input.player, input.source, PlayKind.Special, (input.source as? ObjectId.Card)?.card, ability = input.ability)
                for (change in step.changes) when (change) {
                    is arcanum.engine.change.Change.ZoneChange -> for (move in change.moves) if (move.to == arcanum.api.Zone.Stack)
                        castFrom[move.after.id] = move.from
                    is arcanum.engine.change.Change.StackItemAdded -> showOf(event, change, viewer, castFrom, copiers)?.let(moments::add)
                    is arcanum.engine.change.Change.Step -> damageStep = change.after.step == arcanum.api.TurnStep.CombatDamage
                    is arcanum.engine.change.Change.Damage -> if (damageStep && change.dealt.isNotEmpty()) {
                        moments += CombatHold(event.id, CombatMoment.Damage, holds++)
                        damageStep = false
                    }
                    else -> {}
                }
            }
            return moments
        }

        private fun showOf(event: GameEvent, added: arcanum.engine.change.Change.StackItemAdded, viewer: PlayerId,
            castFrom: Map<ObjectId, arcanum.api.Zone>?, copiers: Map<ObjectId, ObjectId?>): PlayShow? {
            if (arcanum.engine.change.Meaning.Copied in added.meanings)
                return PlayShow(event.id, added.item.controller, added.item.id, PlayKind.Copied, (copiers[added.item.id] as? ObjectId.Card)?.card,
                    ability = sourceless(added.item))
            val kind = when {
                arcanum.engine.change.Meaning.Cast in added.meanings -> PlayKind.Cast
                arcanum.engine.change.Meaning.Activated in added.meanings -> PlayKind.Activated
                arcanum.engine.change.Meaning.Triggered in added.meanings -> PlayKind.Triggered
                else -> return null
            }
            val item = added.item
            if (event.decidedBy(viewer, item.controller) && kind != PlayKind.Triggered) return null
            val card = (item.id as? ObjectId.Card)?.card ?: (item.source as? ObjectId.Card)?.card
            return PlayShow(event.id, item.controller, item.id, kind, card, if (kind == PlayKind.Cast) castFrom?.get(item.id) else null,
                ability = sourceless(item))
        }

        /** STK-022: the origin of [item] when it is an ability with no source (a rule's, CR 702.179d, 727.2), else null. */
        private fun sourceless(item: arcanum.engine.state.StackItem): arcanum.engine.view.AbilityOrigin? =
            item.origin.takeIf { item.source == null && (item.kind is arcanum.engine.state.StackItemKind.Triggered ||
                item.kind is arcanum.engine.state.StackItemKind.Activated) }

        /** Whether [a] and [b] are equal but for what never makes a decision another ([sameDecision]): the logged events, the
         * timestamp counter and the order of the libraries ([Host.samePosition]). */
        private fun sameDecisionPoint(a: GameState, b: GameState): Boolean = Host.samePosition(a, b)

        /**
         * SYS-011 (smoke 2026-11-04): whether End turn tapped on the board [seen] still ends the same turn on [now], the
         * board the device has moved on to: End turn may be made at any priority of the player's own turn, so the board
         * having moved on within it by [me]'s own device (its passes and steps after their earlier action, their own
         * triggers) is the same decision. Both [me]'s turn, the same turn, and every Stack object on [now] already on
         * [seen] or [me]'s own; another turn, or the other player's spell or ability they never saw, is not. Or
         * [sameDecision].
         */
        fun sameEndTurn(seen: GameState, now: GameState, me: PlayerId): Boolean = sameDecision(seen, now) ||
            (Host.decider(seen, seen.turn.active) == me && Host.decider(now, now.turn.active) == me && seen.turn.number == now.turn.number &&
                now.stack.all { it in seen.stack || StackControl.of(now, it).let { c -> c == me || c != null && Host.decider(now, c) == me } })

        /**
         * TRN-027, SYS-135 (merge gate 2026-11-21, e2e CatchUpPlaybackTest): whether [me]'s opening declaration (Keep, Mulligan,
         * the cards a mulligan puts on the bottom) tapped on the board [seen] is still the same decision on [now], the board
         * the device has moved on to: each player's mulligans are their own and both declare at the same time, so the other
         * player's declarations in between (their keep arriving, the device making [me]'s own lost declaration again on it)
         * don't change it. Both in the opening with [me]'s own declaration open on each, and [me]'s opening where it was: the
         * same cards (their library in any order), the same mulligans taken, a bottom choice owed on both or neither. Or
         * [sameDecision].
         */
        fun sameOpening(seen: GameState, now: GameState, me: PlayerId): Boolean = sameDecision(seen, now) ||
            openingOf(seen, me)?.let { it == openingOf(now, me) } == true

        /** [me]'s own opening on [s] as [sameOpening] compares it, or null when [s] asks nothing of [me]'s opening now. */
        private fun openingOf(s: GameState, me: PlayerId): Any? {
            if (s.turn.number != 0) return null
            val pending = s.pending ?: return null
            val stage = (pending.continuation as? arcanum.engine.decision.Continuation.Setup)?.stage as? arcanum.engine.setup.SetupStage.Declare
                ?: return null
            val m = stage.mulligans
            if (me in m.kept) return null
            val open = Host.decider(s, pending.decision.player) == me ||
                Engine.options(s, me, EnginePreferences.of(s)).any { it is Input.SetupAnswer && it.player == me }
            if (!open) return null
            val player = s.player(me).let { it.copy(library = it.library.sortedBy(ObjectId::toString)) }
            return listOf(player, m.taken[me] ?: 0, me in m.taking, me in m.companions)
        }

        /** A device for [me] from the server's [snapshot] (and the codec of the game's definitions), at their local head
         * with the events past it buffered. With [takenBack] (HIS-106), when another player's branch took the player's
         * local head back ([EngineSnapshot.takenBack]), it is instead where they left it, on the discarded line, and the
         * main line's events after the branch point wait in [branchOnLoad] for the caller to receive as a revision (the
         * branch then shows as it does live: the take-back with its note, then the other player's new events). HIS-108:
         * likewise where the other player's undo took the player's local head back ([EngineSnapshot.undoneBy]): the undo
         * waits in [undoOnLoad], the events re-added after its point in [branchOnLoad]. */
        fun load(snapshot: EngineSnapshot, me: PlayerId, takenBack: Boolean = false, ids: () -> String): Pair<GameDevice, EngineJson> {
            val codec = EngineJson(EngineJson.decodeDefinitions(snapshot.definitions))
            val baseId = snapshot.baseId ?: snapshot.headId
            val base = codec.decodeModel(snapshot.base ?: snapshot.state)
            val events = snapshot.events.map(codec::decodeEvent)
            val heads = snapshot.localHeads.mapKeys { PlayerId(it.key) }
            val local = heads[me]?.takeIf { it == baseId || events.any { e -> e.id == it } } ?: snapshot.headId
            fun device(session: GameSession) =
                GameDevice(session, snapshot.settings ?: PlaySettings(), heads, snapshot.lines, snapshot.rewindRequest, ids)
                    .also { it.modes(snapshot.modes); it.assumes(snapshot.assumes); it.autoplays(snapshot.autoplays); it.older = OlderHistory(codec); it.rootId = snapshot.rootId
                        it.lineBranch = snapshot.lineBranch }
            val gone = if (takenBack) snapshot.takenBack.map(codec::decodeEvent) else emptyList()
            if (gone.isNotEmpty() && gone.first().parentId == local) {
                val at = if (local == baseId) 0 else events.indexOfFirst { it.id == local } + 1
                return device(GameSession(base, baseId, events.take(at) + gone, gone.last().id, me)).also {
                    it.branchOnLoad = events.drop(at)
                    if (snapshot.undoneBy != null) it.undoOnLoad = EngineUpdate(target = local, localHeads = snapshot.localHeads,
                        lines = snapshot.lines, rewindRequest = snapshot.rewindRequest, rewoundBy = snapshot.undoneBy, modes = snapshot.modes,
                        lineBranch = snapshot.lineBranch)
                } to codec
            }
            return device(GameSession(base, baseId, events, local, me)).also { it.showOwn() } to codec
        }
    }
}
