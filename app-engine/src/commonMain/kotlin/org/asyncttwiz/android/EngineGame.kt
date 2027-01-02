package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.setup.GameResult
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import org.asyncttwiz.automatum.EngineProjection
import org.asyncttwiz.protocol.AssumeReveals
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.EngineRewindRequest
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.GameAction
import org.asyncttwiz.protocol.GameRevision
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.GameRepro
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.asyncttwiz.protocol.game.Rewind
import org.asyncttwiz.protocol.game.TableChange
import org.asyncttwiz.appui.uptimeMillis
import org.asyncttwiz.appui.isMainThread
import org.asyncttwiz.appui.postToMain
import org.asyncttwiz.appui.postFrameCallback
import kotlin.concurrent.Volatile
import org.asyncttwiz.appui.AtomicReference
import org.asyncttwiz.appui.nanoTime
import org.asyncttwiz.appui.randomUuid

/**
 * Where a game's engine work runs (I-D56 step D2, engine-state-architecture §12 item 11): one engine thread owns every
 * [GameDevice] and does its work in order (the server's events, the device's own steps, the board's projection); the
 * table reads only the snapshots it publishes ([EngineGame.Shown]) on the main thread.
 *
 * Results come back as callbacks (one design on both platforms):
 * [call]'s `done` and [early]'s `released` run on the caller's thread with the engine side's result. Where the engine
 * side can be waited for (Android's engine thread, [BackgroundEngineWorker]; the inline test workers) the caller waits
 * as it always has: the callback runs before [call] or [early] returns, so a caller that reads the result right after
 * the call (the table's press, its note, the board it publishes) has it in the same frame and nothing flickers (SYS-025).
 * A page that can't wait (the browser's, once the device runs in its Web Worker) gets the callback later, on its own
 * thread, in the order of the calls. [await] is the result-returning form, for readers that need it now (a dialog's
 * read of the device, tests): it only works where the callback runs before the call returns.
 */
interface EngineWorker {
    /** Runs [work] on the engine thread, after the work queued before it. */
    fun run(work: () -> Unit)

    /** Runs [work] on the engine thread (inline when already on it), then [done] with its result on the caller's thread:
     * the player's own action, whose local result shows at once (SYS-025). Where the engine thread is waited for, [done]
     * runs before this returns; a failure of [work] is then thrown here and [done] doesn't run. */
    fun <T> call(work: () -> T, done: (T) -> Unit)

    /** Runs [work] on the main thread. */
    fun main(work: () -> Unit)

    /** On the main thread: runs [work] once the main thread's next frame is drawn (the own-action probe, SYS-030); at
     * once by default (tests). */
    fun frame(work: () -> Unit) = main(work)

    /** Runs [work] on the engine thread and runs [released] on the caller's thread once [work] calls its release (or
     * ends): an own action whose board shows before its event is finished (SYS-025). Without a release (null: inline when
     * already on the engine thread, and [call] by default, so tests run it in order) [released] comes after all of it.
     * Where the engine thread is waited for, the caller waits until then and [released] runs before this returns. */
    fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) { call({ work(null) }) { released() } }

    /** Everything inline on the caller's thread (tests and simulations: the same order, synchronously). */
    object Direct : EngineWorker {
        override fun run(work: () -> Unit) = work()
        override fun <T> call(work: () -> T, done: (T) -> Unit) = done(work())
        override fun main(work: () -> Unit) = work()
    }

    companion object {
        /** The app's one engine thread (made on first use), results posted to the main thread ([BackgroundEngineWorker]). */
        val Background: EngineWorker get() = BackgroundEngineWorker
    }
}

/**
 * [EngineWorker.call]'s result, returned: for a reader that needs it now (a dialog's or a route's read of the device,
 * tests and simulations). Only where the engine side answers before the call returns (Android's engine thread, waited
 * for; the inline workers); elsewhere it fails loudly instead of handing out nothing.
 */
fun <T> EngineWorker.await(work: () -> T): T {
    val answer = Answer<T>()
    call(work) { answer.set(it) }
    return answer.get()
}

/** A callback's result caught as it arrives ([await], [EngineGame]'s result-returning own actions). */
class Answer<T> {
    private var value: T? = null
    private var given = false

    /** The callback: the result arrived. */
    fun set(value: T) { this.value = value; given = true }

    /** Whether the result has arrived. */
    val arrived: Boolean get() = given

    /** The result, which must have arrived before the call that asked for it returned. */
    @Suppress("UNCHECKED_CAST")
    fun get(): T {
        check(given) { "The engine side didn't answer before returning: this caller can't wait for it (use the callback form)" }
        return value as T
    }
}

/** The app's one engine thread (made on first use), results posted to the main thread (Android: a JVM thread). */
expect object BackgroundEngineWorker : EngineWorker {
    override fun run(work: () -> Unit)
    override fun <T> call(work: () -> T, done: (T) -> Unit)
    override fun main(work: () -> Unit)
    override fun frame(work: () -> Unit)
    override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit)
}

/** Tests: every [EngineGame.Shown] an engine game publishes (whole boards, not an own action's early one), with its
 * player's account id, on the main thread as it is published: what the table is given, also when several arrive between
 * two frames. */
object EngineShownProbe {
    @Volatile var listener: ((me: String, shown: EngineGame.Shown) -> Unit)? = null

    /** Tests: every [EngineGame.Shown] published, an own action's early board too, with the notes
     * published with it, on the main thread as it is published: what the engine side sends the page. */
    @Volatile var all: ((me: String, shown: EngineGame.Shown, notes: List<GameDevice.Note>) -> Unit)? = null
}

/**
 * One game played on engine state on this device (I-D54 item 2, I-D56 step C): the device core ([GameDevice], which
 * holds the main line, playback, assumptions, undo and requests) and the board the table shows of it ([TableBoard], the
 * render model: [EngineProjection]'s board with the engine state beside it). Everything it sends is in [take]; the
 * server's revisions and refusals come in through [revision] and [refused]. Times are the caller's.
 *
 * Threads (step D2): the device lives on the [worker]'s engine thread; every change there ends by publishing a new
 * [Shown] snapshot, which the main thread reads ([shown], [onShown] tells it a new one is in). The player's own actions
 * wait for their local result on the engine thread; the device's own steps after them, the server's events and the
 * board's projection don't hold the main thread. [device] is the engine thread's only (tests run [EngineWorker.Direct]).
 *
 * [base] is the play as it started (its ids, containers, players and card data), which the server still sends with
 * every head.
 */
class EngineGame(val gameId: String, val me: String, base: PlayState, snapshot: EngineSnapshot,
    private val ids: () -> String = { randomUuid() },
    private val worker: EngineWorker = EngineWorker.Direct, private val onShown: () -> Unit = {},
    /** The own-action probe's clock (SYS-030), in nanoseconds. */
    private val clock: () -> Long = ::nanoTime,
    /** HIS-111, HIS-099: asks the server for the page of the main line ending at an event (older history); its answer
     * (null when it failed) comes off the main thread. Null: none is asked (the device reaches only what it holds). */
    private val pages: ((through: String, done: (org.asyncttwiz.protocol.EngineHistoryPage?) -> Unit) -> Boolean)? = null,
    /** CR 707.12: the cards the device names for the engine ([GameDevice.namedCards]): the phone's card records. */
    private val namedCards: org.asyncttwiz.protocol.game.NamedCards = org.asyncttwiz.protocol.game.NamedCards.NONE,
    /** The page's channel to the engine's Web Worker, where this game's device then lives (every
     * action, server event and read goes there as a request, [RemoteDevice]); null: the device is here, on [worker]'s engine
     * thread (Android, tests, the engine side in the worker itself). */
    device: DeviceChannel? = null) {
    @Volatile var base: PlayState = base
        private set
    /** The device core: on the engine thread only. */
    lateinit var device: GameDevice
        private set
    lateinit var codec: EngineJson
        private set
    /** The revision of the game this device has applied (main thread). */
    var revision: String? = null
    /** The notes waiting to be shown once (§8, §10): the branch note, the take-back note, refusals (main thread). */
    val notes = ArrayDeque<GameDevice.Note>()

    /**
     * What the table shows now, published by the engine thread after each change: the board ([board]) and what the async
     * panels read of the device. Immutable; [engine] is the board's own copy of the engine state.
     */
    class Shown(val version: Long, val board: TableBoard, val status: GameDevice.Status, val locked: Boolean,
        val settings: PlaySettings, val opponent: PlayerId, val behind: Boolean, val tip: String, val localHead: String,
        val drafting: Boolean, val request: EngineRewindRequest?, val indicator: GameDevice.Indicator?, val undoTarget: String?,
        /** The events shown to the player: the main line up to the local head ([held]), then their own pending events. */
        val line: List<GameEvent>, val held: List<GameEvent>, val transition: Transition?, val needsReload: Boolean,
        /** The player paused playback (§27): it goes on to the next point where Full control stops. */
        val pausing: Boolean = false,
        /** HIS-097 (owner playtest 2026-11-05): a branch is being shown: the rewind back to the branch point, then the
         * playback of the other player's new events; it can't be paused, skipped or left until it ends. */
        val takingBack: Boolean = false,
        /** HIS-110: the other player's reveal whose panel is open: playback holds the later events until it is dismissed. */
        val reveal: GameDevice.Reveal? = null,
        /** HIS-111, HIS-099 (owner 2026-11-07): the main line before [line] loaded from the server so far, oldest first
         * ([GameDevice.olderEvents]), and whether it begins with the game's first event. */
        val older: List<GameEvent> = emptyList(), val olderComplete: Boolean = true,
        /** HIS-112: the play shown large on the table now: the view holds until it is done ([dismissShow]). */
        val show: GameDevice.PlayShow? = null,
        /** HIS-112: the event of the last play done: playback goes on after it without the playback delay (HIS-021). */
        val showDone: String? = null,
        /** HIS-106, HIS-108: a take-back waiting for the player's tap on the centre text (the table as they left it). */
        val takeBack: Held? = null,
        /** HIS-106 (owner 2026-11-08): a branch's rewind stopped at the branch point: the catch-up waits paused there with
         * the centre text "<name> responded differently from here · Tap to continue" until the player's tap. */
        val branchStop: Boolean = false,
        /** TRN-074: the newest turn change shown going forward (the table takes each once, also when several boards
         * arrive between two frames). */
        val turnChange: TurnChange? = null,
        /** HIS-113: the combat moment holding the view now ([dismissCombatHold]). */
        val combatHold: GameDevice.CombatHold? = null,
        /** SYS-025: the player's own action shown at its performed point, before what follows by itself is folded into its
         * event ([preview]). */
        val ownActionShown: Boolean = false,
        /** TRN-066 (owner, 2026-11-09): where the other player is while the game waits for them and they are behind this
         * player (who went ahead on assumptions), else null ([GameDevice.opponentAt]). */
        val opponentAt: GameDevice.OpponentAt? = null,
        /** HIS-112, HIS-113: every play shown and combat moment not done yet, oldest first ([show] or [combatHold] the first;
         * none while a reveal panel is open): the table shows the next play the moment the one before lands. */
        val moments: List<GameDevice.ViewMoment> = emptyList(),
        /** TRN-063, STK-029 (owner playtest 2026-11-12): a play shown or a combat's hold is all that keeps the device from a
         * step of the player's own it makes by itself ([GameDevice.ownStepHeld]): the main button shows no press meanwhile. On an
         * own action's early board ([ownActionShown]) also when the device folds the player's own pass in next
         * ([GameDevice.ownPassFollows], owner 2026-11-16). */
        val ownStepHeld: Boolean = false,
        /** TRN-075 (owner playtest 2026-11-29): on the player's move, the device makes their next step itself, whatever holds the
         * view meanwhile ([GameDevice.ownStepNext]: their pass by their response mode, an End turn or a Resolve chain going on):
         * the move isn't passing to them, so no Your move cue. */
        val ownStepComes: Boolean = false,
        /** HIS-112 (owner playtest 2026-11-15, report VSVLSK): on an own action's early board ([ownActionShown]), the plays its
         * event will show that aren't open yet (the player's own triggers its action put on the Stack): their entries stay
         * off the table's board from the first board that has them, so nothing of them shows before their play does. */
        val coming: List<GameDevice.PlayShow> = emptyList(),
        /** [board]'s engine state (every board this game builds has one). */
        val engine: GameState,
        /** TRN-163, TRN-164 (owner 2026-11-19): where the view comes to rest once what it waits on is skipped, while playback is
         * behind the head ([GameDevice.rest]); null while it rests at [board] (what the main button holds comes from [status]). */
        val rest: Rest? = null,
        /** TRN-119, TRN-164 (owner 2026-12-04): while the device is about to make steps of its own (a hold keeps them back, they
         * follow the board of the player's own action, or the rest point ahead is reached only through them), where they land
         * ([GameDevice.landing]): what the player is offered there and its board; null when no such steps come, or when the
         * landing can't be foreseen ([landingUnknown]). */
        val landing: Rest? = null,
        /** TRN-119 (owner 2026-12-04, R1): steps made by itself come, and where they land can't be foreseen: the main button
         * shows Skip. */
        val landingUnknown: Boolean = false,
        /** HIS-251 (owner 2026-11-25): the other player's open undo [request] waits until this view has caught up to where they
         * asked it from: its dialog isn't shown meanwhile. */
        val requestHeld: Boolean = false,
        /** HIS-119, HIS-273 (owner 2026-12-04): the player's passes on [older] and [line] that took them into a step where their
         * turn-based action followed ([GameDevice.entries]): timeline events of theirs ("You went to blockers"). */
        val entries: Map<String, org.asyncttwiz.protocol.game.EntryStep> = emptyMap(),
        /** Macros (owner 2026-12-06): the recording, the player's own repeat and the other player's played back ([GameDevice.macroShown]). */
        val macros: org.asyncttwiz.protocol.game.MacroShown? = null,
        /** STK-247, STK-249, STK-250 (owner, 2026-11-19: a token shown without its picture is an error): the tokens [macros] and the player's saved macros name that aren't on [board] any
         * more, as the table last drew them, by ATW card id: their panels draw what a step chose ([withGone]). */
        val macroTokens: Map<String, GoneToken> = emptyMap(),
        /** TBL-249, HIS-283 (problem report FGB6Z9): the coins flipped in the events shown going forward lately, oldest first, each
         * with its serial (the table begins a chip once for each it hasn't taken yet, also when several boards arrive between two
         * frames or a board corrected after the player's own move lost a race brings the flip again). */
        val coins: List<ShownCoin> = emptyList(),
        /** STK-261, SYS-025 (problem report 6NTXY5): on an own action's early board ([ownActionShown]), the device answers the
         * player's own question open on it by itself next, in the action's event ([GameDevice.ownAnswerFollows]: their
         * remembered answer, Quick's only answer, their early answer): its panel doesn't open for it. */
        val answerFollows: Boolean = false,
        /** HIS-159, HIS-160 (owner, 2026-12-25): the last tap on the centre text the device had taken in when it published this
         * board ([startPlayback]'s number): a board from before the tap doesn't bring the text back. */
        val watched: Int = 0) {
        /** What the engine thread worked out with [board]: its computed card values, the player's
         * hand plays (on an own action's early board right after it is published, before the action's follow-up work,
         * [EngineBoardValues.promisePlays]) and, when first asked, the card menus' plays (on an own action's board with its
         * hand plays), the shared flow and combat. */
        val values: EngineBoardValues? get() = board.values

        /** STK-277: whether a macro is being recorded. */
        val recording: Boolean get() = macros?.recording?.reviewing == false

        /** STK-277: whether the response mode is Control for a macro, recorded here or gone on with on another device of the player's ([GameDevice.askedElsewhere]), whatever they set. */
        val modeHeld: Boolean get() = recording || macros?.elsewhere == true

        /** The response mode the device acts in ([GameDevice.mode]): Control while [modeHeld], else the player's own in [settings]. */
        val mode: ResponseMode get() = if (modeHeld) ResponseMode.FullControl else settings.mode
    }

    /** TRN-163, TRN-164: what the player is offered where the view comes to rest ([status]: a stop, their move, a wait for the
     * other player) and the board there ([board], projected from that point's state). */
    class Rest(val status: GameDevice.Status, val board: TableBoard,
        /** DE-2 (owner 2026-12-04): a reveal panel opens on the way there ([GameDevice.Rest.revealOnWay]). */
        val revealOnWay: Boolean = false)

    /** The last published snapshot (main thread); null until the game first loaded. A plain field no Compose snapshot
     * observes ([UnobservedEngineState]): composable code reads app-ui's observedShown instead. */
    @UnobservedEngineState
    @Volatile var shown: Shown? = null
        private set
    /** What the UI observes of this game (main thread): told each board's [Shown.version] as it is published, and
     * whether older history is on its way ([historyLoadingNow]). The UI keeps them as its own state (app-ui's
     * shownVersion, historyLoading); null until it first asks. */
    var observer: Observer? = null

    /** The UI's own state of this game, kept with it (app-ui's; main thread). */
    var ui: Any? = null

    /** What the UI follows of an engine game as it changes (main thread). */
    interface Observer {
        /** A board was published: [version] its [Shown.version]. */
        fun shown(version: Long)
        /** Whether a page of older history is on its way changed. */
        fun historyLoading(loading: Boolean)
    }
    /** [Shown.version] of the last board published, for the engine side itself. Internal: the UI follows boards by app-ui's
     * shownVersion (snapshot state), never by this plain value, which no composition observes (0.3.1's stalled games). */
    internal val version: Long get() = shown?.version ?: 0L
    @UnobservedEngineState
    val needsReload: Boolean get() = shown?.needsReload == true
    /** The server's snapshot couldn't be loaded (main thread): the game can't be opened on this device. */
    @Volatile var loadFailed = false
        private set

    // ---- Engine thread state
    private var published = 0L
    private var now = 0L
    private var previous: TableBoard? = null
    private val gameLog = GameLog(gameId, arcanum.engine.state.PlayerId(me))
    private var lastTransition: Transition? = null
    private var lastTurnChange: TurnChange? = null

    /** The last [Transition] published (the screen applies each once, by its serial). */
    @UnobservedEngineState
    val transition: Transition? get() = shown?.transition

    /** (Re)loads the game from the server's [snapshot] (a new head, or the device asked to load again). [live]: the open
     * game loading again from its stream (HIS-006: a live table stays live, [GameSession]). */
    fun load(snapshot: EngineSnapshot, base: PlayState = this.base, live: Boolean = false) {
        this.base = base
        replay = snapshot.replay
        remote?.let { r ->
            if (opened) r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Load(it, snapshot, base, live) }
            else { opened = true; r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Open(it, me, base, snapshot, showPlays) } }
            return
        }
        // Whether the app was away when the head came, read here on the calling thread: the app's return can be told before
        // the engine thread gets to this load ([revision] likewise)
        val away = awayPaused
        worker.run {
            // HIS-106, HIS-108: opened for the first time, where another player's branch or undo took back what the player
            // had seen: the table shows where they left it until they tap (the take-back held, [hold]). HIS-205, HIS-191
            // (owner, prod 0.2.1, 2026-11-17: "if an opponent undoes while I'm away the app rewinds instantly"): so does the
            // open game loading again while the app is away (a head past the revisions it received, as a phone back from
            // sleep can get: more revisions than a resubscription replays, or the head read before they were published).
            // Live, a take-back the head brings plays at once, as a live revision's does
            val first = !this::device.isInitialized
            val holdTakeBack = first || away
            // HIS-160 (owner, 2026-12-25): back at the table before everything the server had was in, the player already tapped the
            // centre text: the playback they started goes on over this load (a take-back it brings still waits for their tap)
            val tappedBack = away && !first && !device.left
            AppLog.info("engine", "Game ${gameId.take(8)} ${if (first) "opens" else "loads again"} from head ${snapshot.headId.take(8)}" +
                " (server's local head of this player ${snapshot.localHeads[me]?.take(8)}, window of ${snapshot.events.size} events from " +
                "${if (snapshot.baseId == null) "the head" else if (snapshot.baseId == snapshot.rootId) "the game's start" else snapshot.baseId?.take(8)}, " +
                "${snapshot.takenBack.size} seen events taken back" +
                "${snapshot.undoneBy?.let { " by an undo of $it" } ?: ""}): ${if (holdTakeBack) "a take-back of what the player saw waits " +
                "for their tap (${if (first) "opened" else "the app away"})" else "live, a take-back plays at once"}")
            val (loaded, json) = try { GameDevice.load(snapshot, PlayerId(me), takenBack = holdTakeBack, ids = ids) } catch (failure: Exception) {
                // The table says the game can't be opened instead of waiting for a board that never comes
                AppLog.error("engine", "Engine game failed to load", failure)
                worker.main { loadFailed = true; onShown() }
                return@run
            }
            // A game loaded again (the device couldn't follow the server) replaces the board it showed
            val undone = reloadRewind
            reloadRewind = null
            if (this::device.isInitialized) {
                val old = device.session
                // HIS-005: what was loaded of older history stays (its pages, and the main line up to the new line's start)
                device.older?.let { o -> loaded.older = o.carriedTo(loaded.session.lineStart, device.olderEvents + old.events) }
                // HIS-006 (e2e full run 2026-11-13: a head that overtook revisions while the table was live): loaded again
                // while the table was live (in sight, not away, not in the catch-up's pause or timeline mode, no take-back
                // held), the game stays live: what the server had that the device hadn't shown plays on as it would have,
                // with no centre-text pause. Loaded again while away or paused, the catch-up's pause stays (HIS-033, HIS-035)
                val why = when {
                    !live -> "a load not from the open game's stream (a reopening)"
                    away && !tappedBack -> "the app away"
                    device.holding -> "a take-back held"
                    device.catchUp -> "in the catch-up's pause or timeline mode"
                    else -> null
                }
                loaded.macroSaid = { line -> AppLog.info("macro", gameLog.quickAnswer(loaded.model.engine, line)) }
                // HIS-006 (merge gate 2026-11-20, CoreLoopTest): live, what this device had already shown, which the server's
                // local head of the player may not have reached yet, shows again at once instead of playing back a second time
                if (why == null) loaded.showAlreadySeen(device).takeIf { it > 0 }?.let { n ->
                    AppLog.info("engine", "Loaded again live: the server's local head of this player ${snapshot.localHeads[me]?.take(8)} was " +
                        "behind what the table had shown (${old.localHead.take(8)}): $n events shown again at once, not played back")
                }
                // The game itself went back when an undo or branch took back what was shown, or the main line no longer holds
                // the event the table had shown up to
                takenBack("loaded again from the server's head ${snapshot.headId}", old.tip, old.localHead, loaded.session,
                    rewinding = undone != null || snapshot.undoneBy != null || snapshot.takenBack.isNotEmpty() ||
                        !loaded.session.knows(old.localHead))
                // Why the device couldn't follow (its own record goes with it)
                AppLog.info("engine", "Device record before loading again: ${device.recentRecord(12).joinToString(" | ")}")
                // HIS-110: a reveal is closed only by the player's OK or by being taken back, never by loading again
                loaded.carryReveals(device)
                // The player's recording, review and what they are told of macros, and where they are inside the other player's repeat
                loaded.carryMacros(device)
                AppLog.info("engine", "Loaded again " + if (why == null) "while the table was live: it stays live, " +
                    "${loaded.session.buffered.size} events to show${if (loaded.catchUp) " (no catch-up pause)" else ""}" +
                    (if (tappedBack) ", the app still away but the player tapped to watch since" else "")
                    else "with $why: ${if (loaded.catchUp) "the catch-up pause stays" else "nothing to catch up on"}")
                if (why == null) loaded.play()
            }
            device = loaded; codec = json
            device.clock = clock
            device.namedCards = namedCards
            device.ownMainPass = { why -> AppLog.warn("game", gameLog.ownMainPass(device.model.engine, why)) }
            // STK-289: whether this game's players arrange their graveyards, set at its start
            if (first) AppLog.info("engine", "Game ${gameId.take(8)}: cards going to a graveyard together are " +
                if (device.model.engine.arrangesGraveyards) "ordered by their owner" else "put there as they come, nobody asked")
            device.quickAnswers = { line -> AppLog.info("decision", gameLog.quickAnswer(device.model.engine, line)) }
            // Autoplay (owner 2026-12-06): what was remembered or cleared, and each remembered answer given (or left to Control)
            device.autoplayAnswers = { line -> AppLog.info("decision", gameLog.quickAnswer(device.model.engine, line)) }
            device.endTurnSaid = { line -> AppLog.info("game", gameLog.endTurn(device.model.engine, line)) }
            // Macros (owner 2026-12-06): recording, what the player is asked and means, each round tried, made or stopped and why, skips
            // and steps back in the other player's repeat, undo
            device.macroSaid = { line -> AppLog.info("macro", gameLog.quickAnswer(device.model.engine, line)) }
            // TRN-119 (owner 2026-12-04): where the device's own steps land, once per point
            device.landingSaid = { line -> AppLog.info("game", line) }
            device.showPlays = showPlays
            device.assumeReveals(reveals)
            previous = if (undone != null) previous else null
            this.loaded = undone == null
            // HIS-108, HIS-084 (owner 2026-11-07: undo reaches any point): an undo to a point before this device's line
            // loads the game there; it still animates once from the board before, and after the player's own undo their
            // device passes nothing for them there until they act
            if (undone != null) {
                rewinding = undone
                if (undone.by == me) device.holdAtHead()
            }
            // HIS-106, HIS-108 (owner 2026-11-07): likewise, opened where the other player's branch or undo took the
            // player's line back: the game opens exactly as they left it, nothing moves until they tap the centre text
            // ("<name> responded differently · Tap to watch", "<name> undid moves · Tap to watch"), and the tap plays the
            // take-back as it shows live
            val branch = device.branchOnLoad
            val undo = device.undoOnLoad
            heldRevisions.clear(); heldWork = null
            if (undo != null || branch.isNotEmpty()) {
                device.branchOnLoad = emptyList(); device.undoOnLoad = null
                AppLog.info("engine", "Take-back held on the load: ${if (undo != null) "undo to ${undo.target?.take(8)} by ${undo.rewoundBy}" else "branch"}, " +
                    "the table stays at ${device.session.tip.take(8)}, ${branch.size} events of the main line wait with it")
                hold(Held(undo?.rewoundBy ?: branch.firstOrNull()?.author ?: device.opponent.value, undo = undo != null)) { received(branch, undo) }
            }
            publish()
            rewinding = null
        }
    }

    /** HIS-108: a rewind this device couldn't follow (its point is before the device's line): the game is loaded again
     * ([load]) and the undo animates from the board shown before it (engine thread). */
    private var reloadRewind: Rewinding? = null

    /**
     * HIS-106, HIS-108, HIS-035 (owner 2026-11-07): what waits behind the centre text when the player came back (the app
     * in the background, a notification, the game opened, a cold start) to a branch or to the other player's undo that
     * takes back what they had seen: [by] responded differently, or ([undo]) undid moves. Live (the game open, in sight,
     * at the head) a take-back plays at once instead.
     */
    class Held(val by: String, val undo: Boolean)

    /** The take-back held ([Held]) and everything the server sent after it, in order, received only once the player taps
     * the centre text ([startPlayback]); empty when nothing is held (engine thread). */
    private val heldRevisions = ArrayList<() -> Unit>()
    private var heldWork: Held? = null

    /** HIS-299: what waits first behind the centre text is the admin's rewind itself (nothing the player had seen taken back): said as one, not as
     * the other player's moves. */
    private fun adminRewindNext(): Held? = Held(TableChange.AdminRewind.AUTHOR, undo = true)
        .takeIf { device.status == GameDevice.Status.CatchUp && device.session.buffered.firstOrNull()?.let(EngineEventText::adminRewind) != null }

    /** Holds [what] (and everything after it) until the player's tap: the table stays as they left it (engine thread). */
    private fun hold(kind: Held, work: () -> Unit) {
        if (heldWork == null) heldWork = kind
        heldRevisions += work
        device.holding = true
    }

    /** The player tapped the centre text over a held take-back: the take-back plays (the rewind look, the Rewind pause,
     * the note; an undo's one backward animation), then the other player's new events as catch-up playback with its stops
     * (engine thread). */
    private fun releaseHeld() {
        AppLog.info("game", "Take-back held released by the tap: ${heldWork?.let { "${if (it.undo) "undo" else "branch"} by ${it.by}" }}, " +
            "${heldRevisions.size} revisions play from tip ${device.session.tip.take(8)}")
        val work = heldRevisions.toList()
        heldRevisions.clear(); heldWork = null
        device.holding = false
        device.play()
        for (w in work) w()
        // The other player's new events after an undo play back too (a branch's stops at the branch point first, [received])
        if (!branchStop) device.play()
        publish()
    }

    /**
     * Whether [events] and [update] (a revision) take back what the player had been shown: the other player's branch at
     * an event before the shown tip, or their undo to a point before it. An undo or branch of only events never shown is
     * no take-back (a plain catch-up).
     */
    private fun takesBackShown(events: List<GameEvent>, update: org.asyncttwiz.protocol.EngineUpdate?): Boolean {
        val session = device.session
        val shown = session.indexOf(session.tip) ?: return false
        val target = update?.target
        if (target != null) {
            if (update.rewoundBy == me) return false
            val at = session.indexOf(target) ?: return true
            return at < shown
        }
        val first = events.firstOrNull() ?: return false
        if (first.author == me || first.parentId == session.head) return false
        val at = session.indexOf(first.parentId) ?: return false
        return at < shown
    }

    /** The board the table shows now: the projected state at the local head and the device's own pending events. */
    fun play(): TableBoard = requireNotNull(shown) { "Not loaded yet" }.board

    /** Publishes what changed (engine thread): the board projected anew, the notes drained, then the main thread told;
     * the board published. [timing]: the own action whose board this is (its probe times the building and hears when it
     * is shown); the board's plays are then promised ([EngineBoardValues.promisePlays]): the caller works them out next
     * ([playsOf]). [stepsFollow]: the device's own steps after it are made next ([after]): when the first is a step of the
     * player's own, the main button holds no press on this board ([GameDevice.ownStepNext], TRN-119). */
    private fun publish(drained: List<GameDevice.Note> = emptyList(), timing: OwnActionTiming? = null, stepsFollow: Boolean = false): TableBoard {
        timing?.boardStart = clock()
        val notes = drained + device.notes()
        val status = device.status
        // TRN-063, TRN-119 (owner, 2026-11-17): the board of the player's own action (their Assume, a Resolve tap) published before
        // the device's own steps after it, when the first of them is a step of the player's own (their Quick pass over their
        // own ability next on the Stack): it said "Resolve" for a moment before the device passed by itself
        val stepNext = stepsFollow && status == GameDevice.Status.YourMove && !device.ownStepHeld && device.ownStepNext
        if (stepNext) AppLog.info("game", "Own action's board before the device's own steps: the main button holds no press, the " +
            "player's own step follows by itself (${device.mode::class.simpleName}, stack ${device.model.engine.stack.size})")
        stepAwaited = stepNext
        val attention = attentionOf(status, boardViewer)
        val session = device.session
        val tip = session.tip
        // TRN-058 (I-D57): the move pill and the bar colours show whom the game really waits for, as the game list does
        val play = board(tip, attention, device.move?.value)
        val local = session.indexOf(session.localHead) ?: -1
        val held = session.events.take(local + 1)
        val line = held + session.pending
        // In the browser the board goes to the engine's worker as the events from the one it holds
        // ([BoardLines]): its line is the main line up to the local head and the device's own pending events (its state
        // exactly, with no draft open)
        if (EngineBoundary.remote != null && !session.drafting) play.values?.let { lines.record(it.number, session.lineStart, line) }
        // How the board's state was made, for the page's own copy of it ([ShownEncoder])
        play.values?.origin = org.asyncttwiz.automatum.boundary.StateOrigin.Line(session.lineStart, line, session.draftEvent())
        // The player's hand plays go out with the board (a board published again unchanged keeps them)
        play.values?.boardPlays()
        val before = previous
        // SYS-009, SYS-077 (owner 2026-11-07): the other player's same event that took the place of the board's own pending
        // event is the same board: no transition (nothing moves, flashes or jumps)
        val shownAt = before?.nodeId?.let { device.adoptedAs(it) ?: it }
        if (before == null || shownAt != tip || before.board.turn != play.board.turn)
            transition(before, play, tip, line, attention, device.move?.value)
        previewed = null
        previous = play
        // LOB-089 (report KX8GYS): the log says what the player was shown
        play.engine?.state?.let { state ->
            gameLog.shown(state).forEach { AppLog.info("game", it) }
            // HIS-288 (problem report 6QKG9L): the answers the board's last event gave, before the decision open next
            line.lastOrNull()?.let { gameLog.answers(it, state) }?.let { AppLog.info("decision", it) }
            gameLog.decision(state)?.let { AppLog.info("decision", it) }
            gameLog.chosenBlocks(state)?.let { AppLog.info("combat", it) }
            gameLog.control(state, play.engine?.viewer?.value ?: me)?.let { AppLog.info("game", it) }
            // HIS-110: what a reveal panel shows reaches the report, once per panel
            device.reveal?.takeIf { it != loggedReveal }?.let { loggedReveal = it; AppLog.info("game", gameLog.reveal(state, it)) }
        }
        logStatus(status)
        logMove(play, status)
        // HIS-097: a branch's take-back lasts while its playback does (paused by the app's leaving, until the return)
        if (takingBack && (!session.behind || (status !is GameDevice.Status.Playing && status != GameDevice.Status.CatchUp))) takingBack = false
        // HIS-106 (owner 2026-11-08): the stop at the branch point ends with its paused catch-up; what plays on from there
        // is plain catch-up playback
        if (branchStop && status != GameDevice.Status.CatchUp) { branchStop = false; takingBack = false }
        val engine = play.engine?.state ?: return play.also {
            Faults.report("EngineGame", "board without engine state", mapOf("game" to gameId, "node" to tip))
        }
        val ownStepHeld = status == GameDevice.Status.YourMove && device.ownStepHeld || stepNext
        val deviceRest = device.rest()
        val rest = restShown(deviceRest, device.move?.value)
        // TRN-119, TRN-164 (owner 2026-12-04): where the device's own steps land, from the head (held back, or following the
        // player's own action) or from the rest point ahead when it is reached only through them
        val landing = when {
            ownStepHeld -> device.landing()
            deviceRest != null && rest != null && deviceRest.status == GameDevice.Status.Waiting(GameDevice.Wait.Sending) -> device.landing(deviceRest)
            else -> null
        }
        val landingRest = landingShown(landing, device.move?.value)
        val macros = device.macroShown()
        val shown = Shown(++published, play, status, device.locked, device.settings, device.opponent, session.behind, tip,
            session.localHead, session.drafting, device.request, device.indicator(), device.undoTarget(), line, held, lastTransition,
            device.needsReload, device.pausing, takingBack,
            device.reveal, device.olderEvents, device.olderComplete, device.show, device.showDone, heldWork ?: adminRewindNext(), branchStop, lastTurnChange, device.combatHold,
            opponentAt = if (status is GameDevice.Status.Waiting) device.opponentAt() else null, moments = device.openMoments,
            ownStepHeld = ownStepHeld,
            ownStepComes = status == GameDevice.Status.YourMove && device.ownStepNext, engine = engine,
            rest = rest, landing = landingRest?.copyWith(rest), landingUnknown = landing != null && landingRest == null,
            requestHeld = requestHeldBack(), entries = device.entries(), macros = macros,
            macroTokens = goneTokens(macros, play), coins = coinFeed, watched = watched)
        lastShown = shown
        timing?.let { it.boardEnd = clock(); it.version = shown.version; play.values?.promisePlays() }
        val takenBack = made
        worker.main {
            this.notes.addAll(notes)
            take(takenBack)
            this.shown = shown; observer?.shown(shown.version)
            EngineShownProbe.listener?.invoke(me, shown)
            EngineShownProbe.all?.invoke(me, shown, notes)
            loadFailed = false
            measure(shown, timing)
            onShown()
        }
        return play
    }

    /**
     * Engine thread, right after an own action's board [play] is published with its plays promised ([publish],
     * [preview]), before the action's follow-up work: the player's hand plays and card menus' plays on it worked out
     * (the hand's glow and cost chips need not wait for that work), and the action's probe told they arrived (SYS-030).
     * They are [play]'s own: a board published after it brings its own.
     */
    private fun playsOf(play: TableBoard) {
        val values = play.values ?: return
        values.workPlays()
        worker.main { OwnActionProbes.plays(play.board) }
    }

    /** The last [Shown] published (engine thread). */
    private var lastShown: Shown? = null

    /** TRN-164: the rest point published last and its board (engine thread): the same point keeps its board. */
    private var lastRest: Pair<GameDevice.Rest, Rest>? = null

    /**
     * TRN-163, TRN-164 (owner 2026-11-19): [rest] ([GameDevice.rest]) as the table gets it, with its board projected from the
     * state there (once per point: playback stepping toward the same stop keeps it). Engine thread.
     */
    private fun restShown(rest: GameDevice.Rest?, move: String?): Rest? {
        if (rest == null) { if (lastRest != null) AppLog.info("game", "Rest point: the view rests at the shown point"); lastRest = null; return null }
        lastRest?.let { (was, shown) -> if (was === rest || (was.at == rest.at && was.status == rest.status && was.revealOnWay == rest.revealOnWay)) return shown }
        val board = projected(rest, move) ?: return null
        val s = rest.model.engine
        // TRN-163: what the main button is about to offer while the view still plays toward it reaches the report
        AppLog.info("game", "Rest point ahead of the shown ${device.session.tip.take(8)}: ${rest.at.take(8)} at turn ${s.turn.number} " +
            "${s.turn.step} (stack ${s.stack.size}, priority ${s.priority.holder?.value?.take(8)}), ${restText(rest.status)}" +
            if (rest.revealOnWay) ", a reveal on the way" else "")
        return Rest(rest.status, board, rest.revealOnWay).also { lastRest = rest to it }
    }

    /** [rest]'s board, projected from the state there; null (logged) when it can't be. */
    private fun projected(rest: GameDevice.Rest, move: String?): TableBoard? {
        return runCatching {
            val viewer = if (replay) me else device.seatAt(rest.model.engine, rest.status).value
            val attention = attentionOf(rest.status, viewer)
            table(EngineProjection.project(base, rest.model, viewer, rest.at, attention, staging, tokenArt, pictures, move, makers = makers,
                seen = seenBy(rest.model, viewer)), rest.model, rest.at, viewer)
        }.onFailure { AppLog.warn("game", "Point ahead at ${rest.at.take(8)} not projected: ${it.message}") }.getOrNull()
    }

    /** TRN-119: the landing published last and its board (engine thread): the same landing keeps its board. */

    private var lastLanding: Pair<GameDevice.Landing.At, Rest>? = null

    /**
     * TRN-119 (owner 2026-12-04): [landing] as the table gets it: a known landing with its board projected from the state there
     * (once per landing), else null (none, or it can't be foreseen: [Shown.landingUnknown]). Engine thread.
     */
    private fun landingShown(landing: GameDevice.Landing?, move: String?): Rest? {
        if (landing !is GameDevice.Landing.At) { lastLanding = null; return null }
        lastLanding?.let { (was, shown) -> if (was === landing) return shown }
        val board = projected(landing.rest, move) ?: return null
        return Rest(landing.rest.status, board, landing.rest.revealOnWay).also { lastLanding = landing to it }
    }

    /** A landing [this] reached through the rest point [rest]: a reveal on the way there is on the landing's way too. */
    private fun Rest.copyWith(rest: Rest?): Rest = if (rest?.revealOnWay == true && !revealOnWay) Rest(status, board, true) else this

    private fun restText(status: GameDevice.Status): String = when (status) {
        is GameDevice.Status.Stopped -> "a stop before ${status.event.id.take(8)} (assumed ${status.assumed::class.simpleName}${if (status.paused) ", paused" else ""})"
        is GameDevice.Status.Waiting -> "waiting: ${status.reason}${status.offer?.let { ", offer $it" } ?: ""}"
        else -> status::class.simpleName ?: "?"
    }

    /** TRN-165: the next transition is a jump (the player's skip): nothing animates or flashes for what it passed (engine thread). */
    private var skipping = false

    /** The browser: the line each published board stands on, for its transfer to the engine's worker (engine thread,
     * which is the page's there). */
    private val lines = org.asyncttwiz.automatum.boundary.BoardLines()

    /** What the board built last ([board]) was made from (engine thread). */
    private class Built(val model: GameModel, val changes: Long, val table: org.asyncttwiz.protocol.game.TableState,
        val staging: EngineProjection.Staging?, val tokenArt: org.asyncttwiz.automatum.TokenArt, val base: PlayState, val everyChoice: Boolean, val viewer: String, val play: TableBoard)
    private var built: Built? = null

    /** Tests and measurements: the boards projected from the device's model to publish. */
    var boardsBuilt = 0
        private set

    /**
     * The board to publish on [nodeId] with [attention] and [move], built once: while the model
     * (its engine state, [GameModel.changes], and table state), the staging, the token pictures, the base and whether the player is asked every
     * choice ([GameDevice.everyChoice]) are those of the board built last (an own action's early board published again with its whole outcome when nothing followed
     * it, or a board published again for its status alone), that board is published again with only these fields new;
     * otherwise it is projected anew ([EngineProjection.project], with a snapshot of the state, [table]) with its computed
     * values ([EngineBoardValues], from the model's one view). Engine thread.
     */
    private fun board(nodeId: String, attention: String?, move: String?): TableBoard {
        val model = device.model
        val last = built
        val viewer = boardViewer
        if (last != null && last.viewer == viewer && last.model === model && last.changes == model.changes && last.table === model.table &&
            last.staging === staging && last.tokenArt === tokenArt && last.base === base && last.everyChoice == device.everyChoice) {
            val old = last.play
            if (old.nodeId == nodeId && old.board.attentionHolder == attention && old.board.move == move) return old
            val board = if (old.board.attentionHolder == attention && old.board.move == move) old.board
                else old.board.copy(attentionHolder = attention, move = move)
            return old.with(board, nodeId)
                .also { built = Built(model, last.changes, last.table, last.staging, last.tokenArt, last.base, last.everyChoice, viewer, it) }
        }
        boardsBuilt++
        val sight = sightAt(model, nodeId)
        val play = table(EngineProjection.project(base, model, viewer, nodeId, attention, staging, tokenArt, pictures, move, sight, makers, seenBy(model, viewer)), model, nodeId,
            viewer, sight, device.everyChoice)
        built = Built(model, model.changes, model.table, staging, tokenArt, base, device.everyChoice, viewer, play)
        keepTokens(play)
        return play
    }

    /**
     * The tokens a macro of the player's may name, each as the table last drew it, by ATW card id: a token that has left the battlefield is gone from the game (CR 704.5d), while the recording,
     * its review and the list still show what a step chose (STK-247, STK-249, STK-250). While a macro is recorded every token drawn, any of which its next step may use up; else only those the
     * saved macros name. Known for as long as this game stays open. Engine thread.
     */
    private val tokensDrawn = HashMap<String, GoneToken>()

    /** The gone tokens never drawn since the game was opened, each logged once ([goneTokens]). */
    private val tokensUnknown = HashSet<String>()

    /** Keeps the tokens on [play], a board just projected, that a macro may name ([tokensDrawn]). Engine thread. */
    private fun keepTokens(play: TableBoard) {
        val recording = device.everyChoice
        val named = if (recording) emptySet<String>() else device.settings.macros.flatMapTo(HashSet()) { m -> m.steps.flatMap { s -> s.slots.mapNotNull { it.card } } }
        if (!recording) tokensDrawn.keys.retainAll(named)
        if (!recording && named.isEmpty()) return
        val data = play.definitions.associateBy { it.digest }
        for (card in play.board.cards) if (card.token && !card.covered && (recording || card.id in named))
            data[card.definition]?.let { tokensDrawn[card.id] = GoneToken(card, it, play.values?.computed?.cards?.get(card.id)) }
    }

    /** The tokens [macros] and the saved macros name that aren't on [play] ([Shown.macroTokens]). Engine thread. */
    private fun goneTokens(macros: org.asyncttwiz.protocol.game.MacroShown?, play: TableBoard): Map<String, GoneToken> {
        val named = LinkedHashMap<String, org.asyncttwiz.protocol.game.MacroSlot>()
        for (steps in listOfNotNull(macros?.recording?.steps) + device.settings.macros.map { it.steps })
            for (step in steps) for (slot in step.slots) slot.card?.let { named[it] = slot }
        if (named.isEmpty()) return emptyMap()
        play.board.cards.forEach { named.remove(it.id) }
        val unknown = named.filter { (card, slot) -> slot.token && card !in tokensDrawn && tokensUnknown.add(card) }
        if (unknown.isNotEmpty()) AppLog.info("macro", "Tokens a macro names that are gone, never drawn since the game was opened (another of the name stands for them, else the name alone): " +
            unknown.entries.joinToString { (card, slot) -> "${slot.name} ${card.take(8)}" })
        return named.keys.mapNotNull { tokensDrawn[it] }.associateBy { it.card.id }
    }

    /**
     * The render model of [projected], just projected from [model] on [nodeId] for [viewer]:
     * with a snapshot of the model's engine and table state beside it and its computed values (and later plays) from
     * the model's view and visible set. [everyChoice]: whether the player's own next action is asked every choice, on the board they act on. Engine thread.
     */
    private fun table(projected: EngineProjection.Board, model: GameModel, nodeId: String, viewer: String = me,
        sight: org.asyncttwiz.automatum.ReplaySight? = null, everyChoice: Boolean? = null): TableBoard {
        val visible = sight?.visible ?: runCatching { model.visible(PlayerId(me)) }.getOrDefault(emptySet())
        logLibraryTops(model, viewer, nodeId, visible, sight != null)
        val engine = org.asyncttwiz.protocol.game.EngineView(model.engine, model.table, PlayerId(viewer), visible, everyChoice, PlayerId(me))
        val values = EngineBoardValues.make(projected, gameId, engine.state, viewer, runCatching { model.view() }.getOrNull(), visible, worker,
            engine.table, lines, engine.acting)
        return TableBoard(gameId, base.id, nodeId, projected.board, projected.definitions, engine, values)
    }

    /** ZON-143 (problem report 22C24A): the last line [logLibraryTops] logged for each viewer (and for a replay's sight). */
    private val libraryTopsLogged = HashMap<String, String>()

    /**
     * ZON-143 (problem report 22C24A, CR 401.5): logs what a board made for [viewer] shows of each library's top card and why
     * ([org.asyncttwiz.automatum.LibraryTopSight.describe]) when that changed since the last board made for them. Engine thread.
     */
    private fun logLibraryTops(model: GameModel, viewer: String, nodeId: String, visible: Set<arcanum.engine.state.ObjectId>, replay: Boolean) {
        val line = runCatching {
            org.asyncttwiz.automatum.LibraryTopSight.describe(model.engine, runCatching { model.view() }.getOrNull(), visible, viewer)
        }.getOrElse { "not worked out: ${it::class.simpleName}: ${it.message}" }
        val key = if (replay) "$viewer/replay" else viewer
        if (libraryTopsLogged.put(key, line) != line)
            AppLog.info("game", "Library tops on ${if (replay) "the replay" else "the board"} for $viewer at $nodeId (game $gameId): $line")
    }

    /** [this] board on [nodeId] with [board] (the same engine state and values). */
    private fun TableBoard.with(board: BoardState = this.board, nodeId: String = this.nodeId): TableBoard =
        copy(board = board, nodeId = nodeId)

    /**
     * SYS-025: the board with the player's own action made, while its event is still being finished (what follows by
     * itself folded in): the last published panels with the board projected anew. Engine thread, inside the action; the
     * board after it ([publish]) animates from the board before the action as usual. The board published (its plays
     * promised: the caller works them out next, [playsOf]), or null when none was.
     */
    private fun preview(timing: OwnActionTiming): TableBoard? {
        val last = lastShown ?: return null
        timing.boardStart = clock()
        val attention = attentionOf(last.status, boardViewer)
        // On the board shown before (its node): the table animates it from there, and the panels stay as they were until
        // the action's whole outcome is published (owner playtest 2026-11-04: nothing else flickers)
        val play = board(last.board.nodeId, attention, last.board.board.move)
        play.values?.origin = lineOrigin()
        previewed = play
        previewPt = EngineChanges.powerToughness(device.model)
        val engine = play.engine?.state ?: return null.also {
            Faults.report("EngineGame", "preview board without engine state", mapOf("game" to gameId, "node" to last.board.nodeId))
        }
        // TRN-063, STK-029 (owner, 2026-11-16): when the player's own pass is what the device folds in next (their mode's,
        // after their own cast in Normal or Quick), the main button holds no press on this board: it said "Resolve" here
        // for a few ms before the device passed by itself
        val passFollows = last.status == GameDevice.Status.YourMove && device.ownPassFollows()
        if (passFollows) AppLog.info("game", "Own action's early board: the main button holds no press, the player's own pass follows by itself " +
            "(${device.mode::class.simpleName}, stack ${engine.stack.size})")
        // STK-261 (problem report 6NTXY5): the player's own question the action opened, which the device answers by itself next
        // (their remembered order of triggers after a land play): its panel doesn't open on this board, nor does the main button
        // offer its OK; it flashed open for 30–81 ms before the device answered it
        val answer = device.ownAnswerFollows()
        val answerFollows = answer != null
        if (answer != null) AppLog.info("game", "Own action's early board: the player's own question " +
            "${engine.pending?.decision?.let { "${it::class.simpleName} ${it.id.value}" }} is answered by the device next with $answer: " +
            "its panel stays closed (${device.mode::class.simpleName}, stack ${engine.stack.size})")
        val stepFollows = passFollows || answerFollows && last.status == GameDevice.Status.YourMove
        // TRN-119 (owner 2026-12-04): where that pass or answer and what follows it by itself land, for the main button meanwhile
        val landing = if (stepFollows) device.landing() else null
        val landingRest = landingShown(landing, last.board.board.move)
        val early = earlyLanding(stepFollows, landingRest, landing != null && landingRest == null, last.landing, last.landingUnknown)
        // TBL-125 (owner, 2026-12-01: your own sacrifice as a cost showed no death marker): what the action itself put into a
        // graveyard from the battlefield (a cost paid) shows its death's marker on this board, as on the other player's table
        val died = EngineChanges.died(last.board.board, play.board)
        // TBL-040, TRN-165 (owner report, prod game bb8ece48: a card exiled by the player's own answer jumped there): the board
        // brings a transition of its own on its node, never a jump, so the table animates it from the board drawn whatever
        // stopped the motion there (the main button's skip, a load's jump); the transition shown before was applied already
        val transition = Transition(++transitions, play.nodeId, false,
            died.map { org.asyncttwiz.android.TableChange(org.asyncttwiz.android.TableChangeKey(it, TableChangeKind.DIES)) }, emptySet(),
            emptyList(), emptyList())
        lastTransition = transition
        if (died.isNotEmpty() || last.transition?.jump == true) AppLog.info("game", "Own action's early board: transition ${transition.serial}" +
            (if (last.transition?.jump == true) " after the jump of ${last.transition?.serial}" else "") +
            (if (died.isNotEmpty()) ", death's marker for ${died.joinToString { id -> id.take(8) }}" else ""))
        // Its computed values come with it; its plays right after it, before what follows the action ([playsOf])
        val shown = Shown(++published, play, last.status, last.locked, last.settings, last.opponent, last.behind, last.tip,
            last.localHead, last.drafting, last.request, last.indicator, last.undoTarget, last.line, last.held, transition,
            last.needsReload, last.pausing, last.takingBack, last.reveal, last.older, last.olderComplete, last.show,
            last.showDone, last.takeBack, last.branchStop, last.turnChange, last.combatHold, ownActionShown = true, opponentAt = last.opponentAt, moments = last.moments,
            ownStepHeld = last.ownStepHeld || stepFollows, ownStepComes = last.ownStepComes || stepFollows, coming = comingShows(last.moments),
            engine = engine, landing = early.first, landingUnknown = early.second, requestHeld = last.requestHeld, entries = last.entries, macros = last.macros,
            macroTokens = goneTokens(last.macros, play), coins = last.coins, answerFollows = answerFollows, watched = watched)
        timing.boardEnd = clock(); timing.version = shown.version
        play.values?.promisePlays()
        val takenBack = made
        worker.main {
            take(takenBack)
            this.shown = shown; observer?.shown(shown.version)
            EngineShownProbe.all?.invoke(me, shown, emptyList())
            measure(shown, timing); onShown()
        }
        return play
    }

    /**
     * HIS-112 (owner playtest 2026-11-15, report VSVLSK): the plays shown the own action being made opens once its event is
     * finished (its own triggers put on the Stack so far), but [open] doesn't hold yet: an early board ([preview]) keeps
     * their entries off the table, or the table drew them on the Stack and then took them off as their plays began (which
     * looked like their resolution, and moved the top entry's arrows to the entry under them). Engine thread.
     */
    private fun comingShows(open: List<GameDevice.ViewMoment>): List<GameDevice.PlayShow> {
        if (!device.showPlays) return emptyList()
        val draft = device.session.draftEvent() ?: return emptyList()
        val coming = GameDevice.showsIn(draft, PlayerId(me)).filter { it !in open }
        if (coming.isNotEmpty()) AppLog.info("engine", "Own action's early board: ${coming.size} play(s) its event will show " +
            "kept off the table until shown: ${coming.joinToString { "${it.kind::class.simpleName} ${it.entry}" }}")
        return coming
    }

    /** The line the device's model stands on now (the main line up to the local head, its own pending
     * events, an open draft), for the page's copy of a board's state. Engine thread. */
    private fun lineOrigin(): org.asyncttwiz.automatum.boundary.StateOrigin.Line {
        val session = device.session
        val local = session.indexOf(session.localHead) ?: -1
        return org.asyncttwiz.automatum.boundary.StateOrigin.Line(session.lineStart, session.events.take(local + 1) + session.pending,
            session.draftEvent())
    }

    /** Runs [work] with the device on the engine thread and waits for it (tests; only where the engine side answers before
     * returning, [EngineWorker.await]). */
    fun <T> read(work: (GameDevice) -> T): T = worker.await { work(local("read")) }

    /** [work] with the device on the engine thread, [done] with its result on the caller's thread (on
     * Android before this returns, [EngineWorker.call]; in the browser when the engine side answers). */
    fun <T> read(work: (GameDevice) -> T, done: (T) -> Unit) = worker.call({ work(local("read")) }, done)

    /**
     * What the table animates between the board shown before and [play] (HIS-030, HIS-031): the events that led from
     * one to the other along the line (forward: shown, made or played back; backward: taken back), their change flashes
     * and shuffles, and the event chip's text (HIS-075: the other player's newest event). A load or a reload is a jump:
     * nothing flashes or moves.
     */
    class Transition(val serial: Long, val cursor: String, val jump: Boolean, val changes: List<org.asyncttwiz.android.TableChange>,
        val shuffled: Set<String>, val forward: List<GameEvent>, val backward: List<GameEvent>,
        /** TBL-040 (owner playtest 2026-11-04): the boards in between, in event order, each after a step of the forward
         * events that moved, tapped, made or turned something (the board shown before and the last one left out): the
         * table plays them one after another at the card move speed, so every card goes to its place in its turn. */
        val steps: List<TableBoard> = emptyList(),
        /** §29.4: an undo (a rewind) took back events shown here: who undid, and the first action taken back with the
         * state it was shown on (for its words, "Undid: cast Storm Spark"); an undo has no [steps] (HIS-108: one animation), a branch's take-back flies the cards back
         * step by step (HIS-106). */
        val undone: Undone? = null,
        /** HIS-031 (playtest Q, owner 2026-11-29: every change is seen): the delta tags of [changes] that add up (life, P/T,
         * [EngineChanges.STEPPED]) as each board brings them: index i what step i of [steps] brings over the board before it
         * (index 0 over the board shown before), the last what the board itself brings over the last step; the table shows each
         * as it draws that board, so the tag pops with each change. Empty for a jump or a take-back: [changes] show at once. */
        val stepChanges: List<List<org.asyncttwiz.android.TableChange>> = emptyList(),
        /** TBL-249: on the jump to a board corrected after the player's own move lost a race: the flips shown that the corrected
         * line doesn't make again (their chips end); every other coin chip shows on for its time. Null for any other
         * transition (a load, a reload or a skip ends every chip). */
        val coinsEnded: List<CoinFlip>? = null)

    /** §29.4: what an undo took back of what this player had seen: [by] undid, [event] first (null when unknown). With
     * [branch] (HIS-097) it is a branch's take-back: [by] answered differently than assumed, the note says so. */
    class Undone(val by: String, val event: GameEvent?, val state: arcanum.engine.state.GameState?, val branch: Boolean = false,
        /** HIS-042 (owner 2026-11-19): the players (account ids) whose library cards the events taken back touched. */
        val libraries: Set<String> = emptySet(),
        /** The undo was an undo request's, approved (HIS-099): both players were told of the reshuffle in its dialogs. */
        val requested: Boolean = false,
        /** HIS-273: [event] is the player's own pass that took them into a step where this turn-based action of theirs followed. */
        val entry: org.asyncttwiz.protocol.game.EntryStep? = null)

    /** A rewind arriving (engine thread): who undid (or branched, [branch]), to where, and the line shown before it.
     * [reapplied] (HIS-115): the branch is their opening move (or rewind) making this player's line again, for the log. */
    private class Rewinding(val by: String, val target: String, val line: List<GameEvent>, val state: arcanum.engine.state.GameState?,
        val branch: Boolean = false, val requested: Boolean = false, val reapplied: Boolean = false)
    private var rewinding: Rewinding? = null
    /** SYS-025: the player's own undo just shown on this device, before the server's rewind came ([undo]): its board
     * animates as that rewind's would (engine thread; used by the next transition). */
    private var ownUndo: Rewinding? = null
    /** HIS-097: a branch's take-back is being shown (engine thread; [Shown.takingBack]). */
    private var takingBack = false
    /** HIS-106 (owner 2026-11-08): the take-back stops at the branch point until the player's tap (engine thread;
     * [Shown.branchStop]). */
    private var branchStop = false

    /** The taps on the centre text so far ([startPlayback]; main thread). */
    var watchAsked = 0
        private set
    /** The last of them taken in ([Shown.watched]), and when ([clock]); engine thread. */
    private var watched = 0
    private var watchedAt = 0L

    private var transitions = 0L
    /** TBL-249: the coins flipped in the events shown lately ([Shown.coins]; engine thread) and the serial of the last. */
    private var coinFeed: List<ShownCoin> = emptyList()
    private var coinSerial = 0L
    private var pt: Map<String, Pair<Int, Int>> = emptyMap()
    private var loaded = true
    /** The board [preview] published last (engine thread): the next transition's steps start with it. */
    private var previewed: TableBoard? = null
    /** HIS-031 (playtest Q): [previewed]'s P/T, for its delta tags ([stepChanges]). */
    private var previewPt: Map<String, Pair<Int, Int>>? = null
    /** HIS-031 (playtest Q): the P/T of each board [boardsAlong] made last, for their delta tags ([stepChanges]). */
    private val stepPt = ArrayList<Pair<TableBoard, Map<String, Pair<Int, Int>>>>()
    /** TBL-038 (playtest Q): the cards that died on the way to each board [boardsAlong] made last ([stepChanges]). */
    private val stepDied = ArrayList<Pair<TableBoard, Set<String>>>()

    private fun transition(before: TableBoard?, after: TableBoard, tip: String, line: List<GameEvent>, attention: String?, move: String?) {
        val ptAfter = EngineChanges.powerToughness(device.model)
        val from = before?.nodeId?.let { id -> line.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: if (id == device.session.lineStart) -1 else null }
        val to = line.indexOfFirst { it.id == tip }.takeIf { it >= 0 } ?: if (tip == device.session.lineStart) -1 else null
        val undoing = rewinding ?: ownUndo
        ownUndo = null
        // HIS-292, HIS-294 (owner 2026-12-23): a skip of the other player's repeat, or a step back in it, shows only the board it comes to
        val leapt = device.jumped()
        if (!loaded && !leapt && before != null && from == null) undoing?.let { r -> if (undo(r, before, after, attention, move)) return }
        // TRN-165: the player's skip jumps to where the view comes to rest
        val jump = loaded || skipping || leapt || before == null || from == null || to == null
        val forward = if (!jump && from != null && to != null && to > from) line.subList(from + 1, to + 1).toList() else emptyList()
        val backward = if (!jump && from != null && to != null && to < from) line.subList(to + 1, from + 1).reversed() else emptyList()
        // HIS-284: a take-back shows no chip in words (what it took back isn't news)
        val changes = if (jump || before == null) emptyList() else EngineChanges.between(before, after, pt, ptAfter, forward + backward,
            words = backward.isEmpty())
        // On the transition's node, so the table animates it as one of its steps
        val shownFirst = previewed?.with(nodeId = tip)
        stepPt.clear()
        stepDied.clear()
        val steps = if (jump || forward.isEmpty()) emptyList() else runCatching {
            val base = org.asyncttwiz.automatum.boundary.StateOrigin.Line(device.session.lineStart, line, device.session.draftEvent())
            EngineMotion.trim(motionSteps(forward, tip, attention, move, previewed = shownFirst != null, base = base), before, after, shownFirst)
        }.onFailure { AppLog.info("engine", "No motion steps: ${it.message}") }.getOrDefault(emptyList())
        val stepChanges = if (jump || before == null || backward.isNotEmpty()) emptyList()
            else stepChanges(before, steps, after, ptAfter, shownFirst, EngineChanges.died(forward))
        if (stepChanges.size > 1 && stepChanges.any { it.isNotEmpty() }) AppLog.info("game", "Transition ${transitions + 1}: delta tags by board, " +
            stepChanges.mapIndexed { i, c -> "${if (i < steps.size) "step ${i + 1}" else "the board"}: " +
                c.joinToString { "${it.key.kind.name} ${it.key.target.take(8)}${it.key.name?.let { n -> " $n" } ?: ""} ${it.text ?: it.delta.joinToString("/")}" }.ifEmpty { "none" } }.joinToString("; "))
        else if (stepChanges.any { c -> c.any { it.key.kind == TableChangeKind.DIES } }) AppLog.info("game", "Transition ${transitions + 1}: " +
            "deaths shown with the board itself: ${stepChanges.flatten().filter { it.key.kind == TableChangeKind.DIES }.joinToString { it.key.target.take(8) }}")
        val corrected = if (!loaded && !leapt && before != null && from == null && to != null && undoing == null) corrected(before, line, to) else null
        // TBL-249, HIS-283: after a lost race the flips new to the player, less those of their own events dropped for them (shown
        // already, the same flips made again: their chips show on)
        val correctedFlips = corrected?.let { EngineChanges.correctedFlips(lastShown?.line.orEmpty(), before!!.nodeId, line, it) }
        val transition = Transition(++transitions, tip, jump, changes, if (jump) emptySet() else EngineChanges.shuffled(after, forward),
            forward, backward, steps, stepChanges = stepChanges, coinsEnded = correctedFlips?.ended)
        lastTransition = transition
        // TRN-074 (review 171522fa63-a): the board corrected after the player's own move lost a race is a jump, yet no undo:
        // a turn change among the events new to them shows its banner
        (TurnBanners.of(transition) ?: corrected?.let { events ->
            TurnBanners.corrected(transition.serial, events).also { change ->
                AppLog.info("game", "Board corrected after own events lost a race (shown ${before?.nodeId?.take(8)}, now ${tip.take(8)}): " +
                    "${events.size} events new to the player, ${change?.let { "turn banner for ${it.player.take(8)}" } ?: "no turn change among them"}")
            }
        })?.let { lastTurnChange = it }
        // TBL-249, HIS-283: the coins the events shown flipped
        val flips = if (!jump) forward.flatMap(EngineChanges::coinFlips) else correctedFlips?.fresh.orEmpty()
        if (flips.isNotEmpty()) {
            coinFeed = (coinFeed + flips.map { ShownCoin(++coinSerial, it) }).takeLast(MAX_COIN_FEED)
            AppLog.info("game", "Coin flips shown with transition ${transition.serial}${if (corrected != null) " (a board corrected after a lost race)" else ""}: " +
                flips.joinToString { "${it.player.take(8)} ${if (!it.called) (if (it.won) "heads" else "tails") else if (it.won) "won" else "lost"}" } +
                "; feed up to ${coinSerial}")
        }
        pt = ptAfter
        loaded = false
    }

    /**
     * HIS-031 (playtest Q): what each board of a transition brings of the delta tags that add up ([EngineChanges.STEPPED]): from
     * [before] along [steps] to [after] ([ptAfter] its P/T), each board's P/T as [motionSteps] or [preview] worked it out
     * ([shownFirst]: the action's own board shown at once). The sums are what the transition changed.
     */
    private fun stepChanges(before: TableBoard, steps: List<TableBoard>, after: TableBoard, ptAfter: Map<String, Pair<Int, Int>>,
        shownFirst: TableBoard?, died: Set<String>): List<List<org.asyncttwiz.android.TableChange>> {
        var lastBoard = before
        var lastPt = pt
        // TBL-038: the deaths of each step [boardsAlong] made, those of the steps left out going with the next step kept, the rest
        // with the board itself
        var walked = 0
        val shown = HashSet<String>()
        return (steps + after).map { board ->
            val known = when {
                board === after -> ptAfter
                board === shownFirst -> previewPt
                else -> stepPt.firstOrNull { it.first === board }?.second
            }
            val now = known ?: lastPt
            val at = stepDied.indexOfFirst { it.first === board }
            val deaths = when {
                board === after -> died - shown
                at >= walked -> stepDied.subList(walked, at + 1).flatMapTo(LinkedHashSet()) { it.second }.also { walked = at + 1 }
                else -> emptySet()
            }.filter { it in died && shown.add(it) }
            EngineChanges.between(lastBoard, board, lastPt, now, emptyList()).filter { it.key.kind in EngineChanges.STEPPED }
                .plus(deaths.map { org.asyncttwiz.android.TableChange(org.asyncttwiz.android.TableChangeKey(it, TableChangeKind.DIES)) })
                .also { lastBoard = board; lastPt = now }
        }
    }

    /**
     * TRN-074 (review 171522fa63-a): the events of [line] up to [to] new to the player when the board shown before ([before],
     * off [line]) was their own move that lost a race to the server: the line shown before back to its last event still on
     * [line], every event after that on [line]. Null when [before] isn't on the line shown before or anything but the player's
     * own events was dropped (a branch or rewind of the other player's: their take-back shows instead). Engine thread.
     */
    private fun corrected(before: TableBoard, line: List<GameEvent>, to: Int): List<GameEvent>? {
        val old = lastShown?.line ?: return null
        val at = old.indexOfFirst { it.id == before.nodeId }.takeIf { it >= 0 } ?: return null
        val ids = line.mapTo(HashSet()) { it.id }
        var common = at
        while (common >= 0 && old[common].id !in ids) common--
        val dropped = old.subList(common + 1, at + 1)
        if (dropped.isEmpty() || dropped.any { it.author != me }) return null
        val from = if (common >= 0) line.indexOfFirst { it.id == old[common].id }
            else if (old.first().parentId == device.session.lineStart) -1 else return null
        return line.subList(from + 1, to + 1).toList()
    }

    /**
     * §29.4, HIS-030: an undo that took back events shown here animates backwards once, from the board shown before to the
     * board after (owner, 2026-11-05: no boards in between); a branch's take-back (HIS-106) instead goes back step by step:
     * the boards after each step of the events taken back (as [motionSteps] makes them, from the point gone back to), in
     * reverse order, so the cards fly back the way they came. The transition names who undid and the first action taken
     * back. False when the board shown before isn't on the line shown before (nothing of it was taken back) or the point
     * isn't on it.
     */
    private fun undo(r: Rewinding, before: TableBoard, after: TableBoard, attention: String?, move: String?): Boolean {
        val old = r.line
        val from = old.indexOfFirst { it.id == before.nodeId }.takeIf { it >= 0 } ?: return false
        val to = old.indexOfFirst { it.id == r.target }.takeIf { it >= 0 } ?: if (old.firstOrNull()?.parentId == r.target) -1 else return false
        if (to >= from) return false
        val undone = old.subList(to + 1, from + 1).toList()
        val ptNow = EngineChanges.powerToughness(device.model)
        val changes = EngineChanges.between(before, after, pt, ptNow, undone, words = false)
        // HIS-030 (owner, 2026-11-05): an undo shows its whole result at once and animates once, straight from the board
        // before to the board after, with no boards in between (their step texts, main button and quick actions flickered
        // by); a branch's take-back (HIS-106) still goes back step by step
        val steps = if (!r.branch) emptyList() else runCatching {
            val atTip = device.session.tip == r.target
            val start = (if (atTip) device.model.copy() else device.session.stateAt(r.target)) ?: return@runCatching emptyList()
            if (undone.size > EngineMotion.MAX_EVENTS) return@runCatching emptyList()
            val tables = start.copy().let { t -> undone.map { e -> t.apply(e); t.table } }
            // From the board shown now along the events taken back, for the page's copy of the states
            val base = lineOrigin()
            val boards = boardsAlong(start, undone, tables, after.nodeId, attention, move) { i, applied ->
                if (atTip) org.asyncttwiz.automatum.boundary.StateOrigin.Steps(base, emptyList(), undone, i, applied)
                else org.asyncttwiz.automatum.boundary.StateOrigin.Whole
            }
            EngineMotion.trim(boards.asReversed(), before, after, null)
        }.onFailure { AppLog.info("engine", "No undo motion: ${it.message}") }.getOrDefault(emptyList())
        val first = undone.firstOrNull { !EngineEventText.hidden(it, me) || EngineEventText.pass(it) }
        // HIS-042 (owner 2026-11-19, playtest N4): whose library cards the events taken back touched; a free undo's note says
        // the libraries were reshuffled
        val libraries = if (r.branch) emptySet() else reshuffledBy(undone)
        // Problem report QJL33K: a branch (or a re-apply's take-back) is logged as one, not as an undo
        if (r.branch) AppLog.info("undo", "Branch by ${r.by.take(8)} at ${r.target.take(8)} " +
            "(${if (r.reapplied) "their opening move re-applied" else "a branch"}) shown: ${undone.size} events taken back " +
            "(${undone.joinToString(",") { it.id.take(8) }})")
        else AppLog.info("undo", "Undo by ${r.by.take(8)} to ${r.target.take(8)} shown: ${undone.size} events taken back " +
            "(${undone.joinToString(",") { it.id.take(8) }}), ${if (r.requested) "an approved request" else "free"}, " +
            "libraries touched: ${libraries.joinToString { it.take(8) }.ifEmpty { "none" }}")
        lastTransition = Transition(++transitions, after.nodeId, false, changes, emptySet(), emptyList(), undone.asReversed(), steps,
            Undone(r.by, first, r.state, r.branch, libraries, r.requested,
                first?.let { e -> lastShown?.entries?.get(e.id) }.takeIf { r.by == me }))
        pt = ptNow
        loaded = false
        return true
    }

    /**
     * TBL-040: the boards after each engine step of [forward] (the events that end at the tip) that changed what the
     * table draws ([EngineMotion.objects]), projected on [tip] with the final [attention] and [move] (the bars keep their
     * colour), the last [EngineMotion.MAX_STEPS] at most. Worked out from the tip backwards (each event reverts exactly),
     * then forwards step by step on a copy: nothing is replayed from the line's start (owner rule).
     */
    private fun motionSteps(all: List<GameEvent>, tip: String, attention: String?, move: String?, previewed: Boolean = false,
        base: org.asyncttwiz.automatum.boundary.StateOrigin.Line? = null): List<TableBoard> {
        // A long run of events (a revision with many) shows its last ones step by step, what came before at once
        val forward = all.takeLast(EngineMotion.MAX_EVENTS)
        // HIS-113: a combat's damage shows as a step of its own, even in an event of one step
        if (forward.sumOf { it.engine?.steps?.size ?: 0 } < 2 && forward.none { e ->
                GameDevice.momentsIn(e, PlayerId(me)).any { it is GameDevice.CombatHold && it.kind == GameDevice.CombatMoment.Damage } }) return emptyList()
        val walk = device.model.copy()
        val tables = ArrayList<org.asyncttwiz.protocol.game.TableState>(forward.size)
        for (e in forward.asReversed()) { tables.add(0, walk.table); walk.revert(e) }
        if (walk.stale) return emptyList()
        // HIS-113: a damage dealt in the own action's first step is already in its preview (shown at once): not again
        val back = forward.asReversed().toList()
        return boardsAlong(walk, forward, tables, tip, attention, move, damageFrom = if (previewed) 1 else 0) { i, applied ->
            base?.let { org.asyncttwiz.automatum.boundary.StateOrigin.Steps(it, back, forward, i, applied) }
        }
    }

    /** The boards after each engine step of [forward] from [start] (a copy, used up; [tables]: the table after each
     * event) that changed what the table draws, projected on [tip] with [attention] and [move], the last
     * [EngineMotion.MAX_STEPS] at most. With [damageFrom] (HIS-113, owner playtest 2026-11-09), also the board right after
     * each combat damage step's damage is dealt ([TableBoard.damageDealt]) in the engine steps from that one on (counted
     * from 0), splitting the engine step there: the damage marked and life changed, what follows it (the creatures it
     * destroys dying, triggers) not yet. */
    private fun boardsAlong(start: GameModel, forward: List<GameEvent>, tables: List<org.asyncttwiz.protocol.game.TableState>,
        tip: String, attention: String?, move: String?, damageFrom: Int? = null,
        origin: (index: Int, applied: Int) -> org.asyncttwiz.automatum.boundary.StateOrigin? = { _, _ -> null }): List<TableBoard> {
        val state = start.engine
        var seen = EngineMotion.objects(state)
        // TRN-172: every step from the side the board they lead to is drawn from
        val viewer = if (replay) me else boardViewer
        // Each step's origin (the event it is in and how many of its changes are applied), for the page
        class Step(val play: EngineProjection.Board, val model: GameModel, val dealt: Boolean, val origin: org.asyncttwiz.automatum.boundary.StateOrigin?,
            var died: Set<String>)
        val boards = ArrayList<Step>()
        var applied = 0
        // TBL-038 (playtest Q): the cards that died since the step added last
        val died = LinkedHashSet<String>()
        fun add(i: Int, dealt: Boolean) {
            val model = GameModel(state.deepCopy(), tables[i])
            boards += Step(EngineProjection.project(base, model, viewer, tip, attention, staging, tokenArt, pictures, move, makers = makers, seen = seenBy(model, viewer)), model, dealt, origin(i, applied),
                died.toSet())
            died.clear()
            if (boards.size > EngineMotion.MAX_STEPS) boards.removeAt(0).let { gone -> boards[0].died = gone.died + boards[0].died }
        }
        var stepNumber = 0
        forward.forEachIndexed { i, e ->
            // As GameDevice.momentsIn finds the damage's hold: a damage event in the combat damage step of this event
            var damageStep = false
            applied = 0
            for (step in e.engine?.steps.orEmpty()) {
                val damage = damageFrom != null && stepNumber++ >= damageFrom
                var dealing = false
                for (change in step.changes) {
                    if (dealing && EngineMotion.afterDamage(change)) {
                        dealing = false
                        add(i, dealt = true)
                        seen = EngineMotion.objects(state)
                        AppLog.info("engine", "Combat damage shown as its own step in ${e.id.take(8)}, before what follows it")
                    }
                    state.apply(change)
                    died += EngineChanges.died(change)
                    applied++
                    if (change is arcanum.engine.change.Change.Step) damageStep = change.after.step == arcanum.api.TurnStep.CombatDamage
                    if (change is arcanum.engine.change.Change.Damage && damageStep && change.dealt.isNotEmpty()) { dealing = damage; damageStep = false }
                }
                if (dealing) { add(i, dealt = true); seen = EngineMotion.objects(state); continue }
                val now = EngineMotion.objects(state)
                if (now == seen) continue
                seen = now
                add(i, dealt = false)
            }
        }
        // Each step kept comes with its computed values (from the view its projection worked out)
        stepPt.clear()
        stepDied.clear()
        return boards.map { step ->
            table(step.play, step.model, tip).also { it.values?.origin = step.origin }.let { if (step.dealt) it.copy(damageDealt = true) else it }
                .also { stepPt += it to EngineChanges.powerToughness(step.model); stepDied += it to step.died }
        }
    }

    /** The event [id] among those shown to the player (the timeline's, older history included), or null. */
    fun event(id: String): GameEvent? = shown?.let { s -> s.line.firstOrNull { it.id == id } ?: s.older.firstOrNull { it.id == id } }

    /**
     * Timeline mode (HIS-004, HIS-012): the board at shown event [id] (on the main line up to the local head, or one of the
     * player's own pending events), view-only; null when the device can't reach it exactly (it was trimmed, or a draft
     * is open).
     */
    fun reviewPlay(id: String): TableBoard? = worker.await { reviewBoard(id) }

    /** [reviewPlay] as a callback: [done] gets the board on the caller's thread (on Android before this
     * returns). */
    fun reviewPlay(id: String, done: (TableBoard?) -> Unit) = remote?.run {
        request("review", { org.asyncttwiz.automatum.boundary.DeviceRequest.Review(it, id) }) { done(board((it as? org.asyncttwiz.automatum.boundary.DeviceResult.Board)?.board)) }
    } ?: worker.call({ reviewBoard(id) }, done)

    /** [reviewPlay]'s board on the engine side (the worker's device answering the page). */
    internal fun reviewPlayOn(id: String): TableBoard? = reviewBoard(id)

    /** [reviewPlay]'s board, worked out on the engine thread. */
    private fun reviewBoard(id: String): TableBoard? {
        val session = device.session
        if (session.drafting) return null
        val model = when {
            id == session.tip -> device.model.copy()
            session.pending.any { it.id == id } -> device.model.copy().also { m ->
                for (e in session.pending.asReversed()) { if (e.id == id) break; m.revert(e) }
            }
            // HIS-005: further back from older history (a checkpoint and at most a page of events), once its page is in
            else -> (runCatching { device.reach(id) }.getOrNull() as? GameDevice.Reach.State)?.model
        } ?: return null
        if (model.stale) return null
        val sight = sightAt(model, id)
        // The timeline's boards of a game in play are from the player's own side, with what they could see at the point
        val viewer = if (replay) seat else me
        return table(EngineProjection.project(base, model, viewer, id, null, null, tokenArt, pictures, sight = sight, makers = makers), model, id, viewer, sight)
    }

    // ---- Older history (HIS-111, HIS-099, owner 2026-11-07: the timeline and Undo reach the game's first event)

    /** The pages of older history asked for and not answered yet, by the event each ends at (main thread). */
    private val asked = mutableSetOf<String>()

    /** Whether a page of older history is on its way (main thread; the strip's edge shows it, through [observer]: app-ui's
     * historyLoading, snapshot state). */
    @UnobservedEngineState
    var historyLoadingNow = false
        private set(value) { if (field != value) { field = value; observer?.historyLoading(value) } }

    /** The pages that couldn't be read: not asked again until timeline mode or the Undo dialog opens again
     * ([historyRetry]), so a failing read never loops (main thread). */
    private val failedPages = mutableSetOf<String>()

    /** Timeline mode or the Undo dialog opens: pages that failed before are asked for again when needed (main thread). */
    fun historyRetry() { failedPages.clear() }

    /** Asks for the page of older history ending at [through] unless it is on its way (main thread); the board is
     * published again once it is in. False when none could be asked. */
    private fun ask(through: String?): Boolean {
        if (through == null || through in failedPages) return false
        if (through in asked) return true
        val fetch = pages ?: return false
        asked += through
        historyLoadingNow = true
        // Done once the board with the page is published (its main-thread work queued first), so nothing in between
        // finds the point neither shown nor loading
        AppLog.info("history", "Older history: the page to ${through.take(8)} asked (${shown?.older?.size ?: 0} older events shown)")
        val started = fetch(through) handler@{ page ->
            remote?.let { r ->
                r.request("page", { org.asyncttwiz.automatum.boundary.DeviceRequest.Page(it, through, page) }) { result ->
                    val taken = (result as? org.asyncttwiz.automatum.boundary.DeviceResult.Flag)?.flag == true
                    asked -= through; if (!taken) failedPages += through; historyLoadingNow = asked.isNotEmpty()
                }
                return@handler
            }
            worker.run {
                val held = device.olderEvents.size
                val taken = page != null && device.addPage(page)
                // HIS-111: what came of it (a page kept for states only doesn't show more of the line)
                AppLog.info("history", "Older history: the page to ${through.take(8)} " + when {
                    page == null -> "failed (asked again when timeline mode or the Undo dialog opens again)"
                    !taken -> "refused"
                    else -> "taken, ${page.events.size} events; older history $held → ${device.olderEvents.size} events, " +
                        "complete ${device.olderComplete}, line start ${device.session.lineStart.take(8)}"
                })
                if (taken) publish()
                worker.main { asked -= through; if (!taken) failedPages += through; historyLoadingNow = asked.isNotEmpty() }
            }
        }
        if (!started) { asked -= through; historyLoadingNow = asked.isNotEmpty() }
        return started
    }

    /** The timeline (or the Undo dialog's strip) came near the oldest event the device holds: the next older page is
     * asked for, unless there is nothing older (main thread). */
    fun loadOlder() = remote?.run { request("older", { org.asyncttwiz.automatum.boundary.DeviceRequest.OlderThrough(it) }) { ask(text(it)) } }
        ?: worker.call({ device.olderThrough() }) { ask(it) }

    /** [loadOlder]'s page on the engine side. */
    internal fun olderThroughOn(): String? = device.olderThrough()

    /** The page of older history [pageOn]'s board at [id] needs, on the engine side ([loadFor]). */
    internal fun needsForOn(id: String): String? = (runCatching { device.reach(id) }.getOrNull() as? GameDevice.Reach.Needs)?.through

    /** The page of older history the open undo request's preview needs, on the engine side ([loadForRequest]). */
    internal fun requestNeedsOn(): String? = device.requestNeeds()

    /** The page of older history ending at [through] (null: it failed) taken on the engine side: whether it was. */
    internal fun pageOn(through: String, page: org.asyncttwiz.protocol.EngineHistoryPage?): Boolean {
        val held = device.olderEvents.size
        val taken = page != null && device.addPage(page)
        AppLog.info("history", "Older history: the page to ${through.take(8)} " + when {
            page == null -> "failed (asked again when timeline mode or the Undo dialog opens again)"
            !taken -> "refused"
            else -> "taken, ${page.events.size} events; older history $held → ${device.olderEvents.size} events, " +
                "complete ${device.olderComplete}, line start ${device.session.lineStart.take(8)}"
        })
        if (taken) publish()
        return taken
    }

    /** The board at shown event [id] needs older history ([reviewPlay] and [undoPreview] gave none): its page is asked
     * for (main thread). False when none is needed or can be asked: the point can't be shown. */
    fun loadFor(id: String): Boolean = answered { loadFor(id, it) }

    /** [loadFor] as a callback: [started] gets whether a page was asked for (on Android before this
     * returns). */
    fun loadFor(id: String, started: (Boolean) -> Unit) = remote?.run { request("needs", { org.asyncttwiz.automatum.boundary.DeviceRequest.NeedsFor(it, id) }) { started(ask(text(it))) } } ?:
        worker.call({ (runCatching { device.reach(id) }.getOrNull() as? GameDevice.Reach.Needs)?.through }) { started(ask(it)) }

    /** The open undo request's preview ([GameDevice.requestPreview]): null while it needs older history ([loadForRequest]). */
    fun requestPreview(): GameDevice.Preview? = worker.await { local("requestPreview").requestPreview() }

    /**
     * The incoming undo request's dialog (§10, HIS-099): its message, whether it takes back actions [viewer] hasn't seen,
     * the turn it goes back to and the board there as [viewer] sees it: at [localHead] (their local head) when unseen, else
     * at [target] (the request's). [done] gets it on the caller's thread (on Android before this returns; in
     * the browser when the engine side answers); null while it needs older history ([loadForRequest]).
     */
    fun requestView(viewer: String, localHead: String, target: String, done: (RequestView?) -> Unit) = remote?.run {
        request("requestView", { org.asyncttwiz.automatum.boundary.DeviceRequest.RequestView(it, viewer, localHead, target) }) { result ->
            done((result as? org.asyncttwiz.automatum.boundary.DeviceResult.View)?.let { v -> RequestView(v.message, v.unseen, v.turn, board(v.board),
                v.libraries.toSet()) })
        }
    } ?: worker.call({ requestViewOn(viewer, localHead, target) }, done)

    /** [requestView]'s view, worked out on the engine thread. */
    internal fun requestViewOn(viewer: String, localHead: String, target: String): RequestView? = run {
        device.requestPreview()?.let { p ->
            val at = if (p.unseen) localHead else target
            // The same point's board as long as the request's state is the same one (as the dialog remembered it by it)
            val board = requestBoard?.takeIf { it.model === p.board && it.at == at && it.viewer == viewer }?.board
                ?: runCatching { table(EngineProjection.project(base, p.board, viewer, at, null, null, tokenArt), p.board, at, viewer) }
                    .getOrNull().also { requestBoard = RequestBoard(p.board, at, viewer, it) }
            // HIS-042 (owner 2026-11-19): whose library cards the events the request takes back touched (all of them, also
            // those the viewer hasn't seen yet): the dialog says the libraries reshuffle
            val libraries = device.request?.target?.let { t -> device.lineAfter(t) }?.let { after ->
                reshuffledBy(after) }.orEmpty()
            RequestView(p.message, p.unseen, p.board.engine.turn, board, libraries)
        }
    }

    /** The request dialog's board last made (engine thread). */
    private class RequestBoard(val model: GameModel, val at: String, val viewer: String, val board: TableBoard?)
    private var requestBoard: RequestBoard? = null

    /** [requestView]'s answer: the request's [message], whether it takes back actions the viewer hasn't seen ([unseen]),
     * the [turn] it goes back to and the [board] there (null when it couldn't be made). */
    class RequestView(val message: String, val unseen: Boolean, val turn: arcanum.engine.state.TurnState, val board: TableBoard?,
        /** HIS-042: the players (account ids) whose library cards the events taken back touched: reshuffled by the undo. */
        val libraries: Set<String> = emptySet())

    /** Asks for the older history the open undo request's preview needs, if any (main thread). */
    fun loadForRequest() = remote?.run { request("requestNeeds", { org.asyncttwiz.automatum.boundary.DeviceRequest.RequestNeeds(it) }) { ask(text(it)) } }
        ?: worker.call({ device.requestNeeds() }) { ask(it) }

    /** The board of [model] (the point an undo goes back to) as [viewer] sees it, for a view-only preview. */
    fun preview(model: GameModel, at: String, viewer: String): TableBoard? = worker.await {
        local("preview")
        runCatching { table(EngineProjection.project(base, model, viewer, at, null, null, tokenArt), model, at, viewer) }.getOrNull()
    }

    /** The token pictures for the engine's tokens (SYS-072), from the device's card records. With the device in the
     * engine's worker ([inWorker]) the table sets it on the page, which has no device to publish from (web e2e, 2026-11-13:
     * the table's first composition failed on it): it answers the worker's lookups ([RemoteDevice]), and the worker
     * publishes its boards again with each picture found. */
    var tokenArt: org.asyncttwiz.automatum.TokenArt = org.asyncttwiz.automatum.TokenArt.None
        set(value) {
            if (field === value) return
            field = value
            val r = remote
            if (r != null) r.tokenArtSet() else worker.run { artWaiting = !value.ready(); forgetPlainTokens(); publish() }
        }
    private val pictures = HashMap<arcanum.engine.state.ObjectId, org.asyncttwiz.protocol.SubmittedDefinition>()
    /** What made each token shown in this game, kept after the engine's log forgets it (prod report: a Pest token looked up
     * again two turns on had no maker, and no picture), for its picture ([EngineProjection.project]). */
    private val makers = HashMap<arcanum.engine.state.ObjectId, arcanum.engine.change.CausedBy?>()

    /** Whether [tokenArt] had no card records to look in when last asked ([TokenArt.ready]): the engine's ticks ask again
     * until it has ([tick]). Engine thread. */
    private var artWaiting = false

    /**
     * Owner, desktop playtest 2026-11-15 (problem report VSVLSK, SYS-072): the tokens kept in [pictures] with the plain frame
     * are looked up again with the new [tokenArt]. In the browser the worker's lookups are answered by the page later: a
     * token first projected while its lookup was on its way was kept with the plain frame and stayed blank once the picture
     * was found. On the phone a token drawn before the card records were installed got its picture only when the game was
     * opened again ([artWaiting]). Those with a picture keep it. Whether any was forgotten. Engine thread.
     */
    private fun forgetPlainTokens(): Boolean {
        // SYS-072: a double-faced token with any face still plain too (an Incubator's Phyrexian side)
        val plain = pictures.filterValues { kept -> kept.definition.faces.any { it.scryfallId == null } }.keys
        if (plain.isEmpty()) return false
        pictures.keys.removeAll(plain)
        // The board built last drew them plain: projected anew
        built = null
        AppLog.info("automatum", "Token pictures of ${gameId.take(8)}: ${plain.size} tokens drawn with the plain frame looked up again")
        return true
    }

    /** The player's own staging of a declaration made behind the head (at a decision stop in playback: their lanes and
     * attack choices, CMB-028, CMB-034), shown while the point it was made at lasts and sent only as the declaration itself
     * (I-D56 §12); at the head staging is shared as table changes instead (I-D54 §8, [EngineDrafts]). Engine thread. */
    private var staging: EngineProjection.Staging? = null

    /** Stages [board]'s combat lanes and attack choices (a board the combat controls made from the shown one). */
    fun stage(board: BoardState) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Stage(it, board) } ?: worker.call({
        val records = board.engineRecords.filter { it.kind == org.asyncttwiz.protocol.EngineRecordKind.PreAnswer }
        staging = EngineProjection.Staging(EngineProjection.Staging.keyOf(device.model.engine), board.combat, records)
        publish()
        Unit
    }) {}

    /** Drops the device's own staging: the shared drafts of the table show (I-D54 §8). */
    fun unstage() = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Unstage(it) } ?: worker.call({ if (staging != null) { staging = null; publish() }; Unit }) {}

    /** The player's opening: their mulligan (I-D54 §8: simultaneous mulligans), or null when they can't take one. */
    fun mulligan(): GameDevice.Acted? = answered { mulligan(it) }
    fun mulligan(result: (GameDevice.Acted?) -> Unit) = remote?.run { request("mulligan", { org.asyncttwiz.automatum.boundary.DeviceRequest.Mulligan(it, seen()) }, actedFailed) { result(actedOrNull(it)) } } ?:
        acting(STALE, after = false, same = ::sameOpening, named = "mulligan", result = result) {
        val hand = openingHand()
        val input = setupInput(arcanum.engine.decision.Answer.Option("Mulligan")).takeIf { AutomatumOpening.companionOwed(device.model.engine, me) == null }
        // TRN-062 (problem report 5DDSKK): the opening logged fully, with the cards
        AppLog.info("opening", "Mulligan pressed (${mulligansTaken()} taken before) on $hand: ${if (input == null) "not open" else "sending"}")
        input?.let(::act)?.also { AppLog.info("opening", "Mulligan: ${openingActed(it)}") }
    }

    /** TRN-062 (owner problem report 5DDSKK): the player keeps the hand as it is; the cards a mulligan puts on the bottom
     * were asked right after it ([bottom]), so keeping owes nothing. */
    fun keep(): GameDevice.Acted? = answered { keep(it) }
    fun keep(result: (GameDevice.Acted?) -> Unit) = remote?.run { request("keep", { org.asyncttwiz.automatum.boundary.DeviceRequest.Keep(it, seen()) }, actedFailed) { result(actedOrNull(it)) } } ?:
        acting(STALE, after = false, same = ::sameOpening, named = "keep", result = result) {
        val hand = openingHand()
        val owed = AutomatumOpening.bottomOwed(device.model.engine, me)
        val companion = AutomatumOpening.companionOwed(device.model.engine, me) != null
        val keep = setupInput(arcanum.engine.decision.Answer.Option("Keep")).takeIf { owed == 0 && !companion }
        AppLog.info("opening", "Keep pressed (${mulligansTaken()} mulligans) on $hand: " +
            if (owed > 0) "refused, $owed still to put on the bottom" else if (companion) "refused, the companion is still to be chosen" else if (keep == null) "not open" else "sending")
        keep?.let(::act)?.also { AppLog.info("opening", "Keep: ${openingActed(it)}") }
    }

    /** TRN-062, CR 103.5: the player puts [bottom] (card ids) on the bottom of their library, right after a mulligan (the
     * Keep / Bottom screen, STK-043); null when no bottom is open for them. */
    fun bottom(bottom: List<String>): GameDevice.Acted? = answered { bottom(bottom, it) }
    fun bottom(bottom: List<String>, result: (GameDevice.Acted?) -> Unit) = remote?.run {
        request("bottom", { org.asyncttwiz.automatum.boundary.DeviceRequest.Bottom(it, seen(), bottom) }, actedFailed) { result(actedOrNull(it)) } } ?:
        acting(STALE, after = false, same = ::sameOpening, named = "bottom", result = result) {
        val hand = device.model.engine.player(PlayerId(me)).hand
        val objects = bottom.mapNotNull { id -> hand.firstOrNull { (it as? arcanum.engine.state.ObjectId.Card)?.card?.value == id } }
        val owed = AutomatumOpening.bottomOwed(device.model.engine, me)
        val input = setupInput(arcanum.engine.decision.Answer.Objects(objects)).takeIf { owed > 0 && objects.size == owed }
        AppLog.info("opening", "Bottom OK on ${openingHand()}: ${objects.map(::cardName)} of $owed owed: ${if (input == null) "not open" else "sending"}")
        input?.let(::act)?.also { AppLog.info("opening", "Bottom: ${openingActed(it)}") }
    }

    /** LOB-297, CR 103.2b: the player's companion [card] (its id), or none, chosen first of their own opening; null when they have none to choose. */
    fun companion(card: String?): GameDevice.Acted? = answered { companion(card, it) }
    fun companion(card: String?, result: (GameDevice.Acted?) -> Unit) = remote?.run {
        request("companion", { org.asyncttwiz.automatum.boundary.DeviceRequest.ChooseCompanion(it, seen(), card) }, actedFailed) { result(actedOrNull(it)) } } ?:
        acting(STALE, after = false, same = ::sameOpening, named = "companion", result = result) {
        val question = AutomatumOpening.companionOwed(device.model.engine, me)
        val chosen = question?.options.orEmpty().filter { (it as? arcanum.engine.state.ObjectId.Card)?.card?.value == card }
        val input = setupInput(arcanum.engine.decision.Answer.Objects(chosen)).takeIf { question != null && (card == null || chosen.isNotEmpty()) }
        AppLog.info("opening", "Companion chosen: ${if (card == null) "none" else "${chosen.map(::cardName)} ($card)"} of ${question?.options?.map(::cardName)}, " +
            "failing ${question?.others?.map(::cardName)}: ${if (input == null) "not open" else "sending"}")
        input?.let(::act)?.also { AppLog.info("opening", "Companion: ${openingActed(it)}") }
    }

    /** TRN-027, SYS-135: an opening declaration tapped on a board the device has moved on from is made there while the
     * player's own opening waits there as it was ([GameDevice.sameOpening]: the other player's declarations in between, say
     * their keep arriving and the player's own mulligan made again on it, don't change it). */
    private fun sameOpening(seen: arcanum.engine.state.GameState, now: arcanum.engine.state.GameState) =
        GameDevice.sameOpening(seen, now, PlayerId(me))

    /** An opening declaration's outcome for the log: the event sent, what it was made on (its parent) and its inputs, never
     * its whole changes (a mulligan's random order of the library alone is thousands of characters). */
    private fun openingActed(acted: GameDevice.Acted): String {
        val e = (acted as? GameDevice.Acted.Sent)?.event ?: return acted.toString()
        val inputs = e.engine?.steps.orEmpty().mapNotNull { it.input }.joinToString { input ->
            when (input) {
                is Input.Answer -> "Answer ${input.decision.value} ${(input.answer as? arcanum.engine.decision.Answer.Option)?.chosen ?: input.answer::class.simpleName}"
                is Input.SetupAnswer -> "SetupAnswer ${(input.answer as? arcanum.engine.decision.Answer.Option)?.chosen ?: input.answer::class.simpleName}"
                else -> input::class.simpleName.orEmpty()
            }
        }
        return "sent ${e.id.take(8)} on ${e.parentId.take(8)} (device tip ${device.session.tip.take(8)}, head ${device.session.head.take(8)}): $inputs"
    }

    /** The player's hand by card name, for the opening's log lines (hidden information may be logged). Engine thread. */
    private fun openingHand(): List<String> = device.model.engine.player(PlayerId(me)).hand.map(::cardName)
    private fun cardName(id: arcanum.engine.state.ObjectId): String =
        device.model.engine.obj(id)?.definition?.faces?.firstOrNull()?.name ?: id.toString()
    private fun mulligansTaken(): Int = arcanum.engine.Inspect.events(device.model.engine).count { l -> (l.change as? arcanum.engine.change.Change.Happened)?.event.let {
        it is arcanum.engine.change.GameEvent.Mulliganed && it.player.value == me } }

    /** The input answering the player's own setup decision with [answer]: the open decision when it is theirs, else their
     * declaration ahead of it ([Input.SetupAnswer]); null when the engine lists neither. Engine thread. */
    private fun setupInput(answer: arcanum.engine.decision.Answer): Input? = device.openingInput(answer)

    /** The step arrow's pass: the player's own priority (at a decision stop: their answer to what was assumed). */
    fun pass(): GameDevice.Acted = answered { pass(it) }
    fun pass(result: (GameDevice.Acted) -> Unit) = remote?.run { request("pass", { org.asyncttwiz.automatum.boundary.DeviceRequest.Pass(it, seen()) }, actedFailed) { result(acted(it)) } } ?:
        early("pass", result, done = { seen ->
        val pass = Input.PassPriority(PlayerId(me))
        // SYS-077: tapped as the other player's device assumed this very pass (right after their attack, HIS-096); HIS-109
        // (owner problem report E48RDE): or as the player's own device passed there by itself (the same press)
        // TRN-017: a tap is the player's own action: it ends a Resolve chain going on, also when it is that very press
        // (a full e2e run, 2026-11-08): or on an own action's early board, as the device folded that very pass into its event
        GameDevice.Acted.Confirmed.takeIf { device.assumedAlready(seen.tip, listOf(pass)) || device.pressedByItself(seen.tip, pass) ||
            (seen.ownActionShown && device.pressedInAction(seen.tip, pass)) }
            ?.also { device.endChain("own press") }
    }) { performed ->
        val holder = device.model.engine.priority.holder ?: return@early GameDevice.Acted.Refused("noPriority")
        if (arcanum.engine.Host.decider(device.model.engine, holder).value != me) return@early GameDevice.Acted.Refused("notYours")
        device.act(Input.PassPriority(holder), performed = performed)
    }

    /**
     * TRN-017, STK-029, TRN-070 (owner 2026-11-07): holding Resolve ([pass]) or a Stack wait's Assume ([assume]) is the
     * whole chain: [press] as its tap, then, unless the other player's real input arrived meanwhile, the Resolve chain
     * ([GameDevice.startChain]): the device presses Resolve at each of the player's priority points and Assume at each of
     * the other player's until the Stack is empty, a decision of theirs, a reveal stop, a greyed Assume, their own action
     * or the other player's real input (which it never presses over). What the press did.
     */
    private fun chain(press: (result: (GameDevice.Acted) -> Unit) -> Unit, result: (GameDevice.Acted) -> Unit) =
        worker.call({ device.opponentInputs }) { since ->
            press { acted ->
                if (acted !is GameDevice.Acted.Refused) worker.run {
                    if (!device.startChain(since)) return@run
                    val tip = device.session.tip
                    device.advance(now)
                    val drained = device.notes()
                    if (device.session.tip != tip || drained.isNotEmpty()) publish(drained)
                }
                result(acted)
            }
        }

    /** Holding Resolve (STK-029): the Resolve chain ([chain]). */
    fun holdResolve(): GameDevice.Acted = answered { holdResolve(it) }
    fun holdResolve(result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("holdResolve", { org.asyncttwiz.automatum.boundary.DeviceRequest.HoldResolve(it, seen()) }, actedFailed) { result(acted(it)) } } ?: chain({ pass(it) }, result)

    /** Holding a Stack wait's Assume, "Assume resolves" (TRN-070): the Resolve chain ([chain]). */
    fun holdAssume(): GameDevice.Acted = answered { holdAssume(it) }
    fun holdAssume(result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("holdAssume", { org.asyncttwiz.automatum.boundary.DeviceRequest.HoldAssume(it, seen()) }, actedFailed) { result(acted(it)) } } ?: chain({ assume(result = it) }, result)

    // ---- The server

    /** TRN-065 (owner, 2026-11-09): [message] ended this play while the player stands at the table (the other player's
     * concession or accepted suggestion): what they hadn't watched shows at once and the result's dialog stays until their
     * own OK. [failed] (main thread) when the device can't show it. */
    fun holdEnd(message: GameRevision, failed: () -> Unit) {
        remote?.let { r ->
            revision = message.resultRevision
            r.request("holdEnd", { org.asyncttwiz.automatum.boundary.DeviceRequest.HoldEnd(it, message) }) { if ((it as? org.asyncttwiz.automatum.boundary.DeviceResult.Flag)?.flag != true) failed() }
            return
        }
        revision(message)
        worker.run {
            // TRN-142: the play failed to load (its failure is told by [loadFailed]): nothing to show the end on (engine thread,
            // after the load)
            if (!this::device.isInitialized) {
                AppLog.error("game", "End of game ${gameId.take(8)} can't be shown: the ended play didn't load")
                worker.main(failed)
                return@run
            }
            // TRN-142 (owner, 2026-11-23: the result over the lobby instead of the final board is a fault): opened where the other
            // player's undo or branch took back what the player had seen, the take-back held for their tap ([hold]) kept the
            // device from showing the end; what they hadn't watched shows at once, the take-back with it
            if (heldWork != null) {
                AppLog.info("game", "End of game ${gameId.take(8)}: the take-back held on the load plays at once to show the end " +
                    "(${heldWork?.let { "${if (it.undo) "undo" else "branch"} by ${it.by.take(8)}" }})")
                releaseHeld()
            }
            val shownEnd = device.showToTheEnd()
            if (!shownEnd) AppLog.error("game", "End of game ${gameId.take(8)} can't be shown on its board: reload needed " +
                "${device.needsReload}, take-back held ${device.holding}, own events on their way ${device.session.pending.size}, " +
                "behind ${device.session.behind}, at ${device.session.tip.take(8)} turn ${device.model.engine.turn.number} " +
                "${device.model.engine.turn.step}, result ${arcanum.engine.Engine.result(device.model.engine)}")
            publish()
            if (!shownEnd) worker.main(failed)
        }
    }

    /** An accepted revision of this play: its engine events in order and the rest of what it changed. */
    fun revision(message: GameRevision) {
        val from = revision
        revision = message.resultRevision
        val update = message.engine
        val texts = listOfNotNull(message.engineEvent) + update?.events.orEmpty()
        if (texts.isEmpty() && update == null) return
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Revision(it, message) }; return }
        // HIS-205, HIS-035 (owner, prod 0.2.1, 2026-11-17): whether the app was away when the revision came, read here on the
        // calling thread: the app's return ([returned]) can be told before the engine thread gets to this revision, and the
        // undo it brought then played at once instead of waiting for the tap
        val away = awayPaused
        worker.run {
            val events = texts.map(codec::decodeEvent)
            // HIS-106, HIS-108, HIS-035 (owner 2026-11-07): coming back to a branch or undo of what the player had seen,
            // the table stays as they left it until their tap; what follows it waits with it
            val takesBack = takesBackShown(events, update)
            val kind = if (away && heldWork == null && takesBack)
                Held(update?.rewoundBy ?: events.firstOrNull()?.author ?: device.opponent.value, undo = update?.target != null) else null
            val held = kind ?: heldWork
            // Undo, rewinds and the return are logged in full (AGENTS.md); ordinary live revisions aren't (the log's room)
            if (away || held != null || takesBack || update?.target != null) AppLog.info("engine", "Revision $from → " +
                "${message.resultRevision}: ${events.size} events${events.firstOrNull()?.let { " ${it.id.take(8)}..${events.last().id.take(8)} on ${it.parentId.take(8)}" } ?: ""}" +
                (update?.target?.let { " (rewind to ${it.take(8)} by ${update.rewoundBy})" } ?: "") +
                ", shown tip ${device.session.tip.take(8)}: ${when {
                    kind != null -> "takes back what the player saw while the app is away: held for their tap (${if (kind.undo) "undo" else "branch"} by ${kind.by})"
                    held != null -> "waits behind the take-back already held (${held.by})"
                    takesBack -> "takes back what the player saw, live: plays at once"
                    away -> "the app away, nothing taken back: the catch-up pause keeps it"
                    else -> "live"
                }}")
            if (held != null) {
                hold(held) { received(events, update) }
                publish()
            } else received(events, update)
        }
    }

    /** The server's accepted [events] in order and [update] (engine thread): [revision]'s, or the main line after the
     * branch point when the game opened where a branch took the player's line back ([GameDevice.branchOnLoad]). */
    private fun received(events: List<GameEvent>, update: org.asyncttwiz.protocol.EngineUpdate?) {
        val session = device.session
        val tip = session.tip
        val local = session.localHead
        val head = session.head
        // HIS-095 (§29.2, smoke 2026-11-04): a device that had shown everything (its live game) shows the other
        // player's passes at once instead of playing them back
        val live = !session.behind && !device.catchUp
        // §29.4: an undo animates backwards from the board shown before it; HIS-097 (owner playtest 2026-11-05): so does
        // the other player's branch, back to the branch point, before their new events play back
        val branch = update?.target == null && events.firstOrNull()?.let { it.parentId != head && it.author != me } == true
        // HIS-115: the other player's rewind inside their opening that made this player's line again (events made from
        // theirs): what doesn't stand goes back as a branch's take-back with its note, not as an undo
        val reapplied = update?.target != null && update.rewoundBy != me && events.any { it.carriedFrom != null }
        if (reapplied) AppLog.info("engine", "Rewind to ${update?.target} by ${update?.rewoundBy} re-applies this player's line: " +
            "${events.count { it.carriedFrom != null }} of ${events.size} events made from theirs")
        // HIS-042: a rewind to the open undo request's point is that request's, approved (its dialogs told of the reshuffle)
        val requested = update?.target != null && device.request?.target == update.target
        // HIS-297: their undo of an answer that had taken this player's line back brings the line back: what both share after the point (the passes up to the
        // answer) stays as it is, so the undo shown is the answer's alone
        val stays = update?.target?.takeIf { update.rewoundBy != me && Rewind.standsAgain(events) }?.let { target ->
            val same = session.after(target)?.let { Rewind.shared(it, events) } ?: 0
            AppLog.info("undo", "Undo by ${update.rewoundBy?.take(8)} to ${target.take(8)}: the line their answer had left stands again (${events.size} events up to " +
                "${events.last().id.take(8)}, $same of them on the line shown); shown from ${tip.take(8)}")
            if (same == 0) target else events[same - 1].id
        }
        rewinding = (stays ?: update?.target)?.let { target ->
            lastShown?.let { Rewinding(update?.rewoundBy ?: events.firstOrNull()?.author ?: "", target,
                if (it.line.any { e -> e.id == target || e.parentId == target }) it.line else it.older + it.line, it.engine, branch = reapplied,
                requested = requested, reapplied = reapplied) }
        } ?: events.firstOrNull()?.takeIf { branch }?.let { first ->
            lastShown?.let { Rewinding(first.author, first.parentId, it.line, it.engine, branch = true, reapplied = events.any { e -> e.carriedFrom != null }) }
        }
        val theirs = device.opponentMode to device.opponentAssume
        device.revision(events, update)
        // TRN-059, STK-036 (owner 2026-11-10): the other player's settings as the server says them, at once (a settings-only
        // update carries no event), into the app log when they change
        if (device.opponentMode to device.opponentAssume != theirs) AppLog.info("game", "The other player's settings now: response mode " +
            "${device.opponentMode::class.simpleName}, Assume ${device.opponentAssume?.let { it::class.simpleName }}" +
            (if (events.isEmpty()) " (a settings update, no event)" else " (with events ${events.joinToString(",") { it.id.take(8) }})"))
        if (device.needsReload && update?.target != null) reloadRewind = rewinding
        val drained = device.notes()
        val branched = (branch || reapplied) && device.session.behind && drained.any { it is GameDevice.Note.Branched }
        if (branched) {
            takingBack = true
            // HIS-106: the rewind back to the branch point plays at once: live, or once the player tapped the centre text
            // over it on their return ([releaseHeld])
            device.play()
        }
        // A board already shown taken back by the server's revision (owner, N7FU6Y: one line per take-back)
        if (!onLine(device.adoptedAs(tip) ?: tip)) takenBack(when {
            device.needsReload -> "the server's main line can't be followed (reload)"
            update?.target != null -> "rewind to ${update.target} by ${update.rewoundBy ?: "?"}"
            events.firstOrNull()?.let { it.parentId != head } == true -> "branch by ${events.first().author} at ${events.first().parentId}"
            else -> "own pending events dropped: another event came first"
        } + " (events ${events.joinToString(",") { it.id }})", tip, local,
            rewinding = update?.target != null || events.firstOrNull()?.let { it.parentId != head } == true)
        if (live) device.showPasses()
        device.advance(now)
        // HIS-106 (owner 2026-11-08): the rewind stops at the branch point as playback stops: the other player's new events
        // wait paused for the player's tap on the centre text ("<name> responded differently from here · Tap to
        // continue"); nothing to play after it (or a stop of the player's own there) is no extra stop
        if (branched) {
            device.holdPlayback()
            branchStop = device.status == GameDevice.Status.CatchUp
        }
        publish(drained)
        rewinding = null
    }

    /** The server refused [action] (outcome other than accepted) for [reason]. */
    fun refused(action: GameAction, reason: String?) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Refused(it, action, reason) } ?: worker.run {
        val tip = device.session.tip
        val local = device.session.localHead
        device.refused(action, reason ?: "refused")
        if (device.session.tip != tip) takenBack("server refused ${action::class.simpleName}" +
            ((action as? GameAction.Submit)?.submission?.let { " ${it.id} on ${it.parentId}" } ?: "") + ": ${reason ?: "refused"}", tip, local)
        device.advance(now)
        publish()
    }

    /** LOB-135: the game's assume reveal settings, as its summary last said (main thread). */
    @Volatile private var reveals: AssumeReveals = AssumeReveals.NONE

    /** LOB-135: the game's assume reveal settings changed (its summary): the device's information rule follows them at
     * once, so a wait they now allow goes on (its assumption made) and one they no longer allow waits. */
    fun assumeReveals(value: AssumeReveals) {
        if (value == reveals) return
        reveals = value
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Reveals(it, value) }; return }
        worker.run {
            if (!this::device.isInitialized) return@run
            device.assumeReveals(value)
            device.advance(now)
            publish(device.notes())
        }
    }

    /** The time [now]; makes the device's own steps (passes, assumptions). The other player's presence never decides
     * an assumption (HIS-096). */
    fun tick(now: Long) = remote?.let { r ->
        // The page's card records arrived: the worker's token picture lookups that waited for them are answered
        r.tokenArtSet()
        r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Tick(it, now) }
    } ?: worker.run {
        this.now = now
        val before = device.status
        val tip = device.session.tip
        val request = device.request
        device.advance(now)
        val drained = device.notes()
        // SYS-072: the card records arrived after tokens were drawn without them: those are drawn with their pictures now
        val pictured = artWaiting && tokenArt.ready() && run {
            artWaiting = false
            AppLog.info("automatum", "Token pictures of ${gameId.take(8)}: the card records are here")
            forgetPlainTokens()
        }
        if (pictured || device.status != before || device.session.tip != tip || device.request != request || drained.isNotEmpty()) publish(drained)
    }

    /** TRN-057 (reports P2XUER, 3WWPA8): a press of the main button on [board], which says [label], into the app log (main
     * thread, before the press is acted on). */
    fun logPress(board: TableBoard, label: String, hold: Boolean) {
        val state = board.engine?.state ?: return
        AppLog.info("game", gameLog.press(state, label, hold, shown?.engine))
    }

    /** TRN-063 (owner playtest 2026-11-09): when the last main button press of this game was taken ([SystemClock.uptimeMillis]). */
    @Volatile var lastPressAt: Long = Long.MIN_VALUE / 2; private set

    /** TRN-063 (owner playtest 2026-11-09): whether a main button press at [now] is taken: not when it comes within
     * [MainButtonGuard.MILLIS] of the last one taken (a quick second tap of a double tap; the button may already say something else). */
    fun pressTaken(now: Long = uptimeMillis()): Boolean {
        if (now - lastPressAt < MainButtonGuard.MILLIS) return false
        lastPressAt = now
        return true
    }

    /** LOB-089 (report KX8GYS): the board shown and what the player can do on it, into the app log, just before a problem report. */
    fun logBoard(done: () -> Unit = {}) = remote?.run { request("logBoard", { org.asyncttwiz.automatum.boundary.DeviceRequest.LogBoard(it) }) { done() } } ?: worker.call({ previous?.engine?.state?.let { state ->
        AppLog.info("game", gameLog.board(state, GameLog.options(state, device.me)))
        // Problem report QVERHX: where playback stands and what holds the view (why the main button shows or not)
        AppLog.info("game", "View: ${device.viewState()}")
    }; Unit }) { done() }

    /** Problem report QVERHX: the status last logged ([logStatus]). */
    private var loggedStatus: String? = null

    /**
     * Problem report QVERHX: the status published, once per change, into the app log: a stop (where, the assumed input, the
     * main button shown), playback starting or held (by what: a reveal, a play shown, a combat's hold, the catch-up pause),
     * a wait, Your move. Playback going from one event to the next isn't a change (one line per playback run, not per
     * event). Engine thread.
     */
    /** The move the boards published last showed (TRN-058: the pill, the bars, the field holding it), engine thread. */
    private var loggedMove: String? = null

    /**
     * Owner 2026-11-10 (move colour flicker): every change of the move the published board shows (the move pill, the bar
     * colours, the field holding the move, TRN-006, TRN-013, TRN-058) into the app log, with why: the rule that decided it
     * on which head, the status, the shown tip, the local and main line heads, the device's own events still on their
     * way and the newest event on its line (who made it, whether assumed, its input). Changes only.
     */
    private fun logMove(play: TableBoard, status: GameDevice.Status) {
        val move = play.board.moveHolder
        if (move == loggedMove) return
        val before = loggedMove
        loggedMove = move
        val session = device.session
        val (_, why) = device.moveAndWhy()
        val last = (session.events.lastOrNull().takeIf { session.pending.isEmpty() } ?: session.pending.lastOrNull())?.let { e ->
            "${e.id.take(8)} by ${e.author.take(8)}${if (e.assumed != null) " (assumed by ${e.assumed?.assumedBy?.value?.take(8)})" else ""}: " +
                e.engine?.steps?.mapNotNull { it.input }?.joinToString { it::class.simpleName.orEmpty() }.orEmpty()
        }
        fun who(id: String?) = when (id) { null -> "nobody"; me -> "you"; else -> "them" }
        AppLog.info("game", "Move (seat ${me.take(8)}): ${who(before)} → ${who(move)} (${if (play.board.move == null) "no move: the turn's or attention holder's" else why}); " +
            "status ${status::class.simpleName}, tip ${session.tip.take(8)}, local head ${session.localHead.take(8)}, head ${session.head.take(8)}" +
            (if (session.behind) ", behind" else "") + (if (session.pending.isNotEmpty()) ", ${session.pending.size} own on their way" else "") +
            ", newest $last")
    }

    private fun logStatus(status: GameDevice.Status) {
        val holds = listOfNotNull(device.reveal?.let { "reveal ${it.event.take(8)}" }, device.show?.let { "play ${it.event.take(8)}" },
            device.combatHold?.let { "combat ${it.label}" })
        val line = when (status) {
            is GameDevice.Status.Playing -> "playing" + if (holds.isEmpty()) "" else ", held by $holds before ${status.next.id.take(8)}"
            is GameDevice.Status.Stopped -> "stopped before ${status.event.id.take(8)}, assumed ${status.assumed::class.simpleName}" +
                (if (status.paused) " (paused)" else "") + ", main button shown"
            GameDevice.Status.CatchUp -> "catch-up pause (centre text), ${device.session.buffered.size} to show" + if (holds.isEmpty()) "" else ", holds $holds"
            GameDevice.Status.YourMove -> "your move, main button shown" + if (holds.isEmpty()) "" else ", holds $holds"
            // The table logs the waiting band's words ("Wait: ...")
            is GameDevice.Status.Waiting -> "waiting"
            else -> status::class.simpleName
        }
        if (line == loggedStatus) return
        loggedStatus = line
        // Owner, 2026-12-25 (the centre text back right after the tap): a pause that shows it says how long after the last tap on it
        val centreText = status == GameDevice.Status.CatchUp || (status as? GameDevice.Status.Stopped)?.paused == true
        val sinceTap = if (centreText && watched > 0) ", ${(clock() - watchedAt) / 1_000_000} ms after tap $watched on the centre text started playback" else ""
        if (status !is GameDevice.Status.Waiting) AppLog.info("game", "Status: $line$sinceTap; move ${device.move?.value?.take(8)}, tip ${device.session.tip.take(8)}, head ${device.session.head.take(8)}")
    }

    /** The device's reproduction bundle (I-D43) for a problem report; null while it can't be made. */
    fun repro(): GameRepro? = worker.await { reproNow() }

    /** [repro] as a callback: [done] gets the bundle on the caller's thread (on Android before this
     * returns). */
    fun repro(done: (GameRepro?) -> Unit) = remote?.run { request("repro", { org.asyncttwiz.automatum.boundary.DeviceRequest.Repro(it) }) { done((it as? org.asyncttwiz.automatum.boundary.DeviceResult.Repro)?.repro) } }
        ?: worker.call({ reproNow() }, done)

    /** [repro]'s bundle, made on the engine thread. */
    private fun reproNow(): GameRepro? = runCatching {
        val repro = device.repro(codec)
        val session = device.session
        if (repro.base != null || session.drafting) return@runCatching repro
        // The device can't go back exactly to the start of the line it holds (more than a few turns back): the bundle
        // starts at the earliest event it can reach (reachable events are a suffix of the line: binary search)
        val events = session.events
        var low = 0; var high = events.size - 1; var found: Pair<Int, GameModel>? = null
        while (low <= high) {
            val mid = (low + high) / 2
            val model = session.stateAt(events[mid].id)
            if (model != null) { found = mid to model; high = mid - 1 } else low = mid + 1
        }
        val (at, model) = found ?: return@runCatching repro
        repro.copy(lineStart = events[at].id, base = codec.encodeModel(model), events = events.drop(at + 1).map(codec::encodeEvent))
    }.getOrNull()

    /** What to send now (drained), waiting for the engine thread. */
    fun take(now: Long): List<GameAction> = worker.await { local("take").take(now) }

    /** What to send now (drained), given to [deliver] on the caller's thread (on Android before this
     * returns, as [take] gives it; in the browser when the engine side answers). */
    fun takeNow(now: Long, deliver: (List<GameAction>) -> Unit) = remote?.run { request("take", { org.asyncttwiz.automatum.boundary.DeviceRequest.Take(it, now) }) { deliver(actions(it)) } }
        ?: worker.call({ device.take(now) }, deliver)

    /** What to send now (drained), given to [deliver] on the main thread without waiting for the engine thread. */
    fun take(now: Long, deliver: (List<GameAction>) -> Unit) = remote?.run {
        request("take", { org.asyncttwiz.automatum.boundary.DeviceRequest.Take(it, now) }) { actions(it).takeIf { a -> a.isNotEmpty() }?.let(deliver) } } ?: worker.run {
        val actions = device.take(now)
        if (actions.isNotEmpty()) worker.main { deliver(actions) }
    }

    // ---- The player's actions (each waits for its own local result; the device's steps after it don't hold the caller)

    /** The player's own [inputs] of one flow (a cast with its answers, an answer with its orders, a declaration), as
     * one acting point; the device answers the randomness and makes the passes that follow by itself. */
    fun send(inputs: List<Input>, table: List<TableChange> = emptyList()): GameDevice.Acted = answered { send(inputs, table, it) }
    fun send(inputs: List<Input>, table: List<TableChange> = emptyList(), result: (GameDevice.Acted) -> Unit) {
        if (inputs.isEmpty()) return result(GameDevice.Acted.Refused("nothing"))
        remote?.let { r -> r.request("send", { org.asyncttwiz.automatum.boundary.DeviceRequest.Send(it, seen(), inputs, table) }, r.actedFailed) { result(r.acted(it)) }; return }
        early("send", result, on = GameDevice.madeOn(inputs), inputs = inputs) { performed ->
            val first = inputs.first()
            val rest = inputs.drop(1).iterator()
            // I-D54 §8: a declaration ends the shared staging of it: in the same event at the head and in a branch made at a
            // decision stop; one confirming the assumption at a stop (the answer must be the input alone) ends it in an
            // event of its own at the head (WCRF3Q, R8XVPA: else the staging stayed on the table for a later combat)
            val t = device.model.table
            val clear = listOfNotNull(
                t.attackDraft?.takeIf { inputs.any { it is Input.DeclareAttackers } }?.let { TableChange.AttackDraft(it, null) },
                t.blockDraft?.takeIf { inputs.any { it is Input.DeclareBlockers } }?.let { TableChange.BlockDraft(it, null) })
            if (device.session.behind && clear.isNotEmpty())
                AppLog.info("combat", "Declared behind the head, ending the staging with it: ${clear.joinToString { c ->
                    when (c) { is TableChange.AttackDraft -> "attacks ${c.before}"; is TableChange.BlockDraft -> "blocks ${c.before}"; else -> "$c" } }}")
            device.act(first, table + clear, performed) { if (rest.hasNext()) rest.next() else null }
        }
    }

    /** One input of the player's own (a pass, a keep, a concession). */
    fun act(input: Input): GameDevice.Acted = answered { act(input, it) }
    fun act(input: Input, result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("act", { org.asyncttwiz.automatum.boundary.DeviceRequest.Act(it, seen(), input) }, actedFailed) { result(acted(it)) } } ?:
        early("act", result, on = GameDevice.madeOn(listOf(input))) { performed -> device.act(input, performed = performed) }

    /** The step arrow's End turn (TRN-057): the device passes for the player until the turn ends. SYS-011 (smoke
     * 2026-11-04): tapped on a board the device has moved on from within the player's own turn (its own steps after
     * their previous action), it ends that turn all the same ([GameDevice.sameEndTurn]). */
    fun endTurn(result: (Unit) -> Unit = {}) = remote?.run { request("endTurn", { org.asyncttwiz.automatum.boundary.DeviceRequest.EndTurn(it, seen()) }) { result(Unit) } } ?:
        acting(Unit, "endTurn", same = { seen, moved -> GameDevice.sameEndTurn(seen, moved, PlayerId(me)) }, result = result) { device.endTurn(now) }

    /** The waiting bar's Assume button (§4): the opponent's pass, or [blocks] (the Assume blockers screen's). */
    fun assume(blocks: List<Block> = emptyList()): GameDevice.Acted = answered { assume(blocks, it) }
    fun assume(blocks: List<Block> = emptyList(), result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("assume", { org.asyncttwiz.automatum.boundary.DeviceRequest.Assume(it, seen(), blocks) }, actedFailed) { result(acted(it)) } } ?:
        acting(STALE, "assume", done = { seen ->
            // TRN-017: a tap is the player's own action: it ends a Resolve chain going on, also when it is that very press
            GameDevice.Acted.Confirmed.takeIf { answeredAsAssumed(seen, blocks) }?.also { device.endChain("own press") }
        }, result = result) { device.assume(blocks) }

    /**
     * SYS-012 (analysis 2026-11-05): whether the other player's own answer on the line right after the board [seen] (where
     * the player tapped Assume) is the input that Assume offered there ([blocks]: Assume blockers'): their real answer took
     * its place, as when the device's own assumption loses that race on the server, so the tap goes quietly. HIS-109 (owner
     * problem report E48RDE): so does the device's own assumption of that input made there by itself (the same press): it
     * is never made again at the next point (the next Stack item). Engine thread.
     */
    private fun answeredAsAssumed(seen: Shown, blocks: List<Block>): Boolean {
        val state = seen.board.engine?.state ?: return false
        val offered: Input = when ((seen.status as? GameDevice.Status.Waiting)?.offer) {
            GameDevice.Offer.AssumeResolves -> Input.PassPriority(state.priority.holder ?: return false)
            GameDevice.Offer.AssumeBlockers -> Input.DeclareBlockers(device.opponent, blocks)
            GameDevice.Offer.AssumeKeep -> org.asyncttwiz.protocol.game.Reapply.assumedKeep(state, device.me) ?: return false
            null -> return false
        }
        if (device.pressedByItself(seen.tip, offered)) return true
        val next = device.session.after(seen.tip)?.firstOrNull() ?: return false
        if (next.author != device.opponent.value || next.assumed != null) return false
        val input = next.engine?.steps?.firstNotNullOfOrNull { it.input } ?: return false
        return org.asyncttwiz.protocol.game.Acceptance.same(input, offered)
    }

    fun table(changes: List<TableChange>): GameDevice.Acted = answered { table(changes, it) }
    fun table(changes: List<TableChange>, result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("table", { org.asyncttwiz.automatum.boundary.DeviceRequest.Table(it, seen(), changes) }, actedFailed) { result(acted(it)) } } ?: acting(STALE, "table", result = result) { device.table(changes) }
    /** Conceding is taken at any time (CR 104.3a), whatever the table showed. */
    fun concede(): GameDevice.Acted = answered { concede(it) }
    fun concede(result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("concede", { org.asyncttwiz.automatum.boundary.DeviceRequest.Concede(it, seen()) }, actedFailed) { result(acted(it)) } } ?: worker.call({ device.concede() }) { after(); result(it) }
    fun suggest(result: GameResult, note: String = ""): GameDevice.Acted = answered { suggest(result, note, it) }
    fun suggest(result: GameResult, note: String = "", answer: (GameDevice.Acted) -> Unit) = remote?.run {
        request("suggest", { org.asyncttwiz.automatum.boundary.DeviceRequest.Suggest(it, seen(), result, note) }, actedFailed) { answer(acted(it)) } } ?:
        acting(STALE, result = answer) { device.suggest(result, note) }
    fun answerSuggestion(accept: Boolean): GameDevice.Acted = answered { answerSuggestion(accept, it) }
    fun answerSuggestion(accept: Boolean, result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("answerSuggestion", { org.asyncttwiz.automatum.boundary.DeviceRequest.AnswerSuggestion(it, seen(), accept) }, actedFailed) { result(acted(it)) } } ?: acting(STALE, result = result) { device.answerSuggestion(accept) }
    /** TRN-065: the player's OK on the result the rules gave: they stay here until the other player's makes it final. */
    fun confirmResult(): GameDevice.Acted = answered { confirmResult(it) }
    fun confirmResult(result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("confirmResult", { org.asyncttwiz.automatum.boundary.DeviceRequest.ConfirmResult(it, seen()) }, actedFailed) { result(acted(it)) } } ?: acting(STALE, result = result) { device.confirmResult() }
    /** TRN-065: the player's OK taken back, until it is final. */
    fun takeBackResult(): GameDevice.Acted = answered { takeBackResult(it) }
    fun takeBackResult(result: (GameDevice.Acted) -> Unit) = remote?.run {
        request("takeBackResult", { org.asyncttwiz.automatum.boundary.DeviceRequest.TakeBackResult(it, seen()) }, actedFailed) { result(acted(it)) } } ?: acting(STALE, result = result) { device.takeBackResult() }
    fun settings(settings: PlaySettings) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Settings(it, settings) } ?: worker.call({ device.settings(settings) }) { after() }
    /** Macros (owner 2026-12-06): the player's [command] (Table actions, the recording band, the review panel, the playback band),
     * made where the device is; what it did is in the device's record and the app log ([GameDevice.macroSaid]). */
    fun macro(command: org.asyncttwiz.protocol.game.MacroCommand) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Macro(it, command) }
        ?: worker.call({ device.macro(command) }) { after() }

    /** [change] made where the device is, on its settings as they are then (two quick changes never overwrite each other). */
    fun change(change: org.asyncttwiz.protocol.game.SettingsChange) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.ChangeSettings(it, change) }
        ?: worker.call({ device.change(change) }) { after() }

    /** HIS-035: the app left ([GameDevice.away]): playback pauses at once, and the return starts paused until Play. */
    fun away() {
        awayPaused = true
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Away(it) }; return }
        worker.run {
            device.away()
            AppLog.info("game", "App away: game ${gameId.take(8)} pauses at revision $revision, ${device.viewState()}")
            publish()
        }
    }

    /** HIS-035, HIS-006: back, with everything the server had received ([GameDevice.returned]). */
    fun returned() {
        if (!awayPaused) return
        awayPaused = false
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Returned(it) }; return }
        worker.run {
            val before = device.status
            device.returned()
            AppLog.info("game", "App back with everything the server had: game ${gameId.take(8)} at revision $revision, " +
                (heldWork?.let { "a take-back held for the tap (${if (it.undo) "undo" else "branch"} by ${it.by}, ${heldRevisions.size} revisions), " } ?: "") +
                device.viewState())
            // HIS-106: a branch whose playback the app's leaving paused plays on now, to its end (its stop at the branch
            // point still waits for the tap)
            if (takingBack && !branchStop) device.play()
            if (device.status != before) publish()
        }
    }

    /** HIS-110: the reveal panel logged last. */
    private var loggedReveal: GameDevice.Reveal? = null

    /** HIS-251: the undo request and whether it was held back, as logged last. */
    private var loggedRequest: String? = null

    /**
     * HIS-251 (owner 2026-11-25), HIS-210 (owner 2026-12-12, problem report FRY44N): whether the other player's open undo
     * request is held back from this player: their view hasn't yet reached the point it was asked from (the newest event the
     * requester had then, their local head as the server keeps it; [GameDevice.requestReached]). Playback runs on meanwhile,
     * and a stop at an assumption about this player before that point waits for their answer without the request (never a
     * request "from the future"); skipping the playback shows everything at once, so the request shows then. Each change is
     * logged.
     */
    private fun requestHeldBack(): Boolean {
        val session = device.session
        val request = device.request?.takeIf { it.by != me }
        val from = request?.let { device.localHeads[PlayerId(it.by)] }
        val held = request != null && !device.requestReached()
        val stop = device.status as? GameDevice.Status.Stopped
        val key = request?.let { "${it.by}/${it.target}/${it.message.hashCode()}/$held/${stop?.event?.id}" }
        if (key != loggedRequest) {
            loggedRequest = key
            if (request != null) AppLog.info("undo", "Undo request of ${request.by.take(8)} back to ${request.target.take(8)}" +
                (if (request.message.isNotBlank()) " (\"${request.message.take(80)}\")" else "") + ", asked from ${from?.take(8) ?: "an unknown head"}: " +
                (if (held) "held back, this view at ${session.localHead.take(8)} hasn't reached it (${session.buffered.size} event(s) to show, " +
                    "${session.pending.size} own on their way)" + (stop?.let { s -> "; playback rests at the stop before ${s.event.id.take(8)} " +
                    "(assumed ${s.assumed::class.simpleName}), answered without the request: the same answer goes on toward it, a different one " +
                    "branches and takes it away" } ?: "; playback goes on")
                else "shown, this view at ${session.localHead.take(8)} has caught up to it (reached the point)"))
        }
        return held
    }

    /** Whether the app left since the game was last told it returned (main thread). */
    @Volatile var awayPaused = false
        private set

    /** The centre text "<name> has made moves · Tap to watch" (HIS-094): the catch-up's paused start, or a stop the
     * player's pause made, ends and playback goes on, its first step right away (HIS-023): the first board published
     * after it already shows the next event (owner playtest 2026-11-05: nothing waited for after the tap). Over a held
     * take-back ([Held]) the take-back plays first ([releaseHeld]). Main thread; returns the tap's number: the first board
     * with it ([Shown.watched]) is the first published after the tap was taken in. */
    fun startPlayback(): Int {
        val tap = ++watchAsked
        val at = clock()
        val on = shown?.version
        remote?.let { r ->
            AppLog.info("game", "Tap $tap on the centre text, on board v$on: sent to the worker")
            r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.StartPlayback(it) }
            return tap
        }
        worker.run { playbackTapped(tap, at, on) }
        return tap
    }

    /** Tap [tap] on the centre text, made at [at] on board [on], taken in (engine thread). */
    private fun playbackTapped(tap: Int, at: Long, on: Long?) {
        watched = tap
        watchedAt = clock()
        AppLog.info("game", "Centre text tapped: tap $tap on board v$on, taken in after ${(watchedAt - at) / 1_000_000} ms (the newest board v$published), " +
            "${device.viewState()}${if (heldWork != null) ", a take-back held" else ""}")
        if (heldWork != null) { releaseHeld(); return }
        // HIS-106 (owner 2026-11-08): from the stop at the branch point the other player's new events play back as a plain
        // catch-up, with its stops
        if (branchStop) { branchStop = false; takingBack = false }
        device.play()
        device.pausing = false
        val first = device.step()
        publish()
        if (first != null) afterBoard()
    }

    /**
     * HIS-110: the player dismissed the open reveal panel [reveal] (its OK tapped at [pressedAt], [nanoTime]): the next one
     * opens, or the held events play on. The table has closed the panel already (owner, 2026-11-12: OK dismissed late);
     * how long the engine thread took to get to it and to publish after it reaches the report. [again] (problem report E9UCDK):
     * the table sends it a second time, having seen the panel it closed still open on a board: when it still was open here
     * after the first dismissal, that is a fault (else the first one simply hadn't arrived yet).
     */
    fun dismissReveal(reveal: GameDevice.Reveal, pressedAt: Long, again: Boolean = false) =
        remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.DismissReveal(it, reveal, pressedAt, again) } ?: worker.run {
        val start = clock()
        val done = device.dismissReveal(reveal.event, reveal.index)
        val dismissed = clock()
        if (done) { publish() }
        val published = clock()
        if (done) afterBoard()
        if (again && done) {
            AppLog.error("game", "Reveal held but its panel closed: ${reveal.key} was still open on the device after the table's OK; dismissed again")
            org.asyncttwiz.protocol.Faults.report("EngineTable", "reveal held but its panel closed",
                mapOf("reveal" to reveal.key, "open" to device.openReveals.joinToString { it.key }))
        }
        AppLog.info("game", "Reveal ${if (done) "dismissed" else "already gone"}${if (again) " (sent again by the table)" else ""} in " +
            "${reveal.event.take(8)}, panel ${reveal.index + 1} of the event: the engine thread " +
            "got to it ${(start - pressedAt) / 1_000_000} ms after OK, device ${(dismissed - start) / 1_000_000} ms, board " +
            "${(published - dismissed) / 1_000_000} ms, own steps and board after it ${(clock() - published) / 1_000_000} ms; " +
            "${device.openReveals.size} reveals still open")
    }

    /** HIS-112, HIS-113: whether plays and combat are shown (the player's "Show plays and combat" time is above 0); off until the table
     * says (engine thread's copy for a game loaded again). */
    @Volatile private var showPlays = false

    /** HIS-112: the table shows plays ([on]) or not (0 s): turned off, the one showing ends and the view goes on. */
    fun showPlays(on: Boolean) = remote?.let { r -> if (showPlays != on) { showPlays = on; r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.ShowPlays(it, on) } } } ?: worker.run {
        if (showPlays == on) return@run
        showPlays = on
        if (!this::device.isInitialized) return@run
        val open = device.show != null
        device.showPlays = on
        if (open && !on) { publish(); afterBoard() }
    }

    /** HIS-112: the play shown [show] is done (its time is up, or the player tapped it): the next one shows, or the view
     * goes on. Nothing when it is no longer the one shown (taken back meanwhile). */
    fun dismissShow(show: GameDevice.PlayShow) = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.DismissShow(it, show) } ?: worker.run {
        val start = clock()
        if (!device.dismissShow(show)) return@run
        val stepped = stepsAfterHold()
        val total = (clock() - start) / 1_000_000
        // HIS-112 (owner playtest 2026-11-11): the engine thread's part of a play's end, when slow: the device's own steps
        // the last play let it make (what waited on the Stack resolving by itself) and the board published after them
        if (total >= SLOW_SHOW_MS) AppLog.info("game", "Play shown done in ${show.event.take(8)}: ${total} ms on the engine thread " +
            "(own steps ${stepped / 1_000_000} ms, then the board), ${device.openMoments.size} holds left")
    }

    /** HIS-113: the combat moment [hold] is done (its time is up, or the player tapped the table): the next moment comes, or
     * the view goes on. Nothing when it is no longer the one (taken back meanwhile). */
    fun dismissCombatHold(hold: GameDevice.CombatHold, why: String = "its time") = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.DismissCombatHold(it, hold, why) } ?: worker.run {
        val done = device.dismissCombatHold(hold)
        // Problem report QVERHX: each combat hold's end reaches the report, with what ended it
        AppLog.info("game", "Combat hold ${hold.label} ${if (done) "done" else "already gone"}: $why" +
            if (done) device.combatHold?.let { ", next ${it.label}" }.orEmpty() else "")
        if (done) stepsAfterHold()
    }

    /**
     * HIS-112, HIS-113 with TRN-063 (owner playtest 2026-11-12): a view hold just ended: the device's own steps it held back
     * are made first and the board is published once after them, so no board in between shows the press the device then
     * makes itself (the main button flashing "Resolve"). Returns the nanoseconds the steps took.
     */
    private fun stepsAfterHold(): Long {
        val start = clock()
        val held = device.ownStepHeld
        device.advance(now)
        val steps = clock() - start
        if (held) AppLog.info("game", "View hold done: the device's own step it held made now (${device.session.tip.take(8)})")
        publish(device.notes())
        return steps
    }

    /** HIS-112, HIS-113: every play shown and combat moment ends (timeline mode entered). */
    fun dismissShows() = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.DismissShows(it) } ?: worker.run {
        var any = false
        while (device.dismissShow() || device.dismissCombatHold()) any = true
        if (any) stepsAfterHold()
    }

    /**
     * TRN-165 (owner 2026-11-19): the player pressed the main button ([why]: what it said) while their view still waited on
     * something: every play shown and combat hold ends and playback shows at once everything up to where the view comes to
     * rest ([GameDevice.skipToRest]); the board after it is a jump (nothing animates, flashes or shows a banner for what it
     * passed), with the device's own steps after it made first. [done] runs on the caller's thread with the version of the
     * board published after it (the table acts on that board).
     */
    fun skipToRest(why: String, done: (Long) -> Unit = {}) = remote?.run {
        request("skipToRest", { org.asyncttwiz.automatum.boundary.DeviceRequest.SkipToRest(it, why) }) { done(shown?.version ?: 0L) }
    } ?: worker.call({
        val tip = device.session.tip
        val what = device.skipToRest()
        AppLog.info("game", "Main button press \"$why\" skips what the view waited on: $what")
        skipping = device.session.tip != tip
        try {
            device.advance(now)
            publish(device.notes())
        } finally { skipping = false }
        lastShown?.version ?: 0L
    }) { done(it) }

    /** A tap on the table while playback runs (HIS-095): it goes on to the next point where Full control stops and stops
     * there ([GameDevice.pausing]). */
    fun pause() = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Pause(it) } ?: worker.call({
        device.pausing = true
        AppLog.info("game", "Table tapped during playback: it pauses at the next point with priority" +
            (if (watched > 0) " (${(clock() - watchedAt) / 1_000_000} ms after tap $watched on the centre text started it)" else "") + ", ${device.viewState()}")
        publish(); Unit
    }) {}

    /** Timeline mode entered while playback runs (HIS-006): playback waits paused for the centre text. */
    fun holdPlayback() = remote?.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.HoldPlayback(it) } ?: worker.call({ device.holdPlayback(); publish(); Unit }) {}

    /** Playback: the next buffered event, unless it stops before it. */
    fun step(): GameEvent? = answered { step(it) }
    fun step(result: (GameEvent?) -> Unit) = remote?.run { request("step", { org.asyncttwiz.automatum.boundary.DeviceRequest.Step(it) }) { result(event(it)) } } ?: worker.call({ device.step() }) { if (it != null) after(); result(it) }

    /** Plays on at once to the next stop (tests and simulations). */
    fun playToStop(): List<GameEvent> = worker.await { local("playToStop").playToStop() }.also { after() }

    /**
     * Undo (HIS-084): the button's tap ([GameDevice.undoTap]: right after the player's own action, while it is still being
     * worked out or sent, it waits for it and then takes it back), or the Undo dialog's [target]. SYS-011: tapped on a
     * board the device has moved on from only by the player's own events (their action's whole outcome, their device's
     * own steps after it) and table-only ones, it still takes back what the player last did ([ownSince]); the other
     * player's input in between makes it stale unless the same decision waits there.
     */
    fun undo(target: String? = null): GameDevice.Undo = answered { undo(target, it) }
    fun undo(target: String? = null, result: (GameDevice.Undo) -> Unit) = remote?.run {
        request("undo", { org.asyncttwiz.automatum.boundary.DeviceRequest.Undo(it, seen(), target) }, { org.asyncttwiz.automatum.boundary.DeviceResult.Undo(GameDevice.Undo.Unavailable("failed")) }) { r ->
            val undo = (r as? org.asyncttwiz.automatum.boundary.DeviceResult.Undo)?.undo ?: GameDevice.Undo.Unavailable("failed")
            AppLog.info("undo", "Undo ${if (target == null) "tapped" else "to $target"}: $undo; tip ${shown?.tip} (the device in the worker)")
            result(undo)
        }
    } ?: acting<GameDevice.Undo>(GameDevice.Undo.Unavailable(STALE_REASON), "undo", own = true, result = { undo ->
            AppLog.info("undo", "Undo ${if (target == null) "tapped" else "to $target"}: $undo; tip ${shown?.tip}")
            result(undo)
        }) {
            val before = lastShown
            (if (target == null) device.undoTap() else device.undo(target)).also { undo ->
                // Owner rule 2026-11-09, problem report VXSGKH: why it is free or a request (which events, whose, which counted)
                device.undoWhy?.let { AppLog.info("undo", "Undo ${if (target == null) "tapped" else "to $target"} judged: $it") }
                // SYS-025 (owner, 2026-11-08): a free undo shows at once, animating as the server's rewind would (HIS-030)
                if (undo is GameDevice.Undo.Free && before != null && device.session.tip == undo.target)
                    ownUndo = Rewinding(me, undo.target, if (before.line.any { e -> e.id == undo.target || e.parentId == undo.target })
                        before.line else before.older + before.line, before.engine)
            }
        }

    /** Whether taking the line back to just after [target] needs the other player's approval (§10), worked out as the
     * device's undo does without sending anything; null when nothing would be undone. */
    fun undoNeedsRequest(target: String): Boolean? = worker.await {
        val session = local("undoNeedsRequest").session
        if (session.drafting) return@await null
        // HIS-294: back inside the other player's repeat nobody is asked
        if (device.stepsBack(target)) return@await false
        // HIS-210: judged without the line an undo past the other player's request not reached yet discards anyway
        val after = device.undoLine(target) ?: return@await true
        if (after.isEmpty()) return@await null
        val at = (device.reach(target) as? GameDevice.Reach.State)?.model ?: return@await true
        val others = device.localHeads.filterKeys { it != PlayerId(me) }.values.toList()
        org.asyncttwiz.protocol.game.Rewind.requestNeeded(at, target, after, PlayerId(me), others, device.assumeReveals.undoPastPasses, device.confirmedHead()) != null
    }
    /** HIS-099: the Undo dialog's view of going back to just after [target]: the board there as the player sees it
     * (null when the device can't reach it exactly) and [undoNeedsRequest]'s answer, from one walk back from the shown
     * state ([org.asyncttwiz.protocol.game.GameSession.stateAt]), never a replay from the game's start. */
    class UndoPreview(val board: TableBoard?, val needsRequest: Boolean?,
        /** HIS-005: the point needs older history, asked for ([loadFor]): nothing is worked out until it is in. */
        val loading: Boolean = false,
        /** HIS-042 (owner 2026-11-19): the players (account ids) whose library cards the events undone touched: the undo
         * reshuffles their libraries' unknown parts, so the next cards drawn may change. */
        val libraries: Set<String> = emptySet(),
        /** HIS-107 (problem report JJY3ZY): why it [needsRequest]: the first event after the point that makes it one, or null. */
        val blockedBy: UndoBlock? = null)

    /** HIS-107 (problem report JJY3ZY): why an undo needs the other player's approval: [reason] ([org.asyncttwiz.protocol.game.Rewind]'s
     * code: "otherPlayersInput", "shown", "random", …) at the event [event] (its id) made by [author] (an account id); [why]: the
     * judgement's account, for the log. */
    class UndoBlock(val reason: String, val event: String, val author: String, val why: String)

    fun undoPreview(target: String): UndoPreview = answered { undoPreview(target, it) }

    /** [undoPreview] as a callback: [done] gets it on the caller's thread (on Android before this
     * returns; in the browser when the engine side answers, and the dialog shows it then). */
    fun undoPreview(target: String, done: (UndoPreview) -> Unit) = remote?.run {
        request("undoPreview", { org.asyncttwiz.automatum.boundary.DeviceRequest.UndoPreview(it, target) }) { result ->
            val p = result as? org.asyncttwiz.automatum.boundary.DeviceResult.Preview
            val preview = if (p == null) UndoPreview(null, true) else UndoPreview(board(p.board), p.needsRequest, p.loading, p.libraries.toSet(),
                p.blockedBy?.let { UndoBlock(it.reason, it.event, it.author, it.why) })
            if (!preview.loading) done(preview)
            else loadFor(target) { started -> done(if (started) preview else UndoPreview(null, true)) }
        }
    } ?: worker.call({ undoPreviewOn(target) }) { preview ->
        if (!preview.loading) done(preview)
        else loadFor(target) { started -> done(if (started) preview else UndoPreview(null, true)) }
    }

    /** [undoPreview]'s view, worked out on the engine thread (before any older history is asked for). */
    internal fun undoPreviewOn(target: String): UndoPreview {
        val session = device.session
        if (session.drafting) return UndoPreview(null, null)
        // HIS-210: judged without the line an undo past the other player's request not reached yet discards anyway
        val after = device.undoLine(target) ?: return UndoPreview(null, true)
        val at = when (val reached = runCatching { device.reach(target) }.getOrNull()) {
            is GameDevice.Reach.State -> reached.model
            is GameDevice.Reach.Needs -> return UndoPreview(null, null, loading = true)
            else -> return UndoPreview(null, true)
        }
        val others = device.localHeads.filterKeys { it != PlayerId(me) }.values.toList()
        // HIS-294: back inside the other player's repeat only this player's view goes: nobody is asked, no library touched
        val stepsBack = device.stepsBack(target)
        // The request check plays the later events on its own copy; the board keeps the state at the point
        val verdict = if (after.isEmpty() || stepsBack) null
            else org.asyncttwiz.protocol.game.Rewind.judge(at.copy(), target, after, PlayerId(me), others, device.assumeReveals.undoPastPasses, device.confirmedHead())
        val needs = if (stepsBack) false else verdict?.let { it.reason != null }
        val blocked = verdict?.reason?.let { r -> verdict.at?.let { e -> UndoBlock(r, e.id, e.author, verdict.why) } }
        val board = runCatching { table(EngineProjection.project(base, at, me, target, null, null, tokenArt), at, target) }.getOrNull()
        val libraries = if (stepsBack) emptySet() else reshuffledBy(device.lineAfter(target) ?: after)
        return UndoPreview(board, needs, libraries = libraries, blockedBy = blocked)
    }

    /**
     * HIS-042, HIS-235, HIS-236: the players (account ids) whose libraries an undo taking back [events] reshuffles: those whose
     * library cards they touched, while the game's "Reshuffle libraries on undo" is on (owner 2026-11-26); none while it is
     * off, so no dialog or log says a library reshuffles (engine thread).
     */
    private fun reshuffledBy(events: List<GameEvent>): Set<String> {
        val touched = org.asyncttwiz.protocol.game.Rewind.librariesTouched(events).mapTo(LinkedHashSet()) { it.value }
        if (device.assumeReveals.reshuffleOnUndo || touched.isEmpty()) return touched
        AppLog.info("undo", "Libraries touched by the ${events.size} events an undo takes back (${touched.joinToString { it.take(8) }}) keep " +
            "their order: the game's Reshuffle libraries on undo is off")
        return emptySet()
    }
    fun requestUndo(target: String, message: String) {
        AppLog.info("undo", "Undo request to $target from tip ${shown?.tip}, with a message of ${message.length} characters")
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.RequestUndo(it, target, message) }; return }
        worker.call({ device.requestUndo(target, message) }) { after() }
    }
    fun answerRequest(accept: Boolean) {
        AppLog.info("undo", "Undo request answered: ${if (accept) "accepted" else "denied"}")
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.AnswerRequest(it, accept) }; return }
        worker.call({ device.answerRequest(accept) }) { after() }
    }
    fun cancelRequest() {
        AppLog.info("undo", "Undo request cancelled")
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.CancelRequest(it) }; return }
        worker.call({ device.cancelRequest() }) { after() }
    }

    /**
     * The player's own action, made on the board shown now (called on the main thread; inline in an action already on
     * the engine thread): [work] on the device, waiting for its local result (SYS-025), then [after] unless [after] is
     * false (the action calls another one that does). Switchreview #6, SYS-011: when the engine thread has published a
     * board newer than the one shown (the device's own steps after an earlier action, or a server event, not on screen
     * yet: a second tap made on the old board), [stale] instead, with SYS-012's note, so nothing acts at a point the
     * player never saw; it is made on the newer board when [same] holds for it ([stillSame]): one "same board" rule for
     * every action (owner, 2026-11-05), the casts' and passes' ([GameDevice.sameDecision], the default: Assume, Undo, the
     * table's own actions, an opening declaration too), End turn's own ([GameDevice.sameEndTurn]). Checked once per
     * action: what it does in turn (another action, staging) isn't checked again. A refusal publishes its note with the
     * board (never only queued: the table reads notes when a board arrives).
     * [done]: on a board moved past, what the action answers when what it meant has already happened there (nothing is
     * done or told), else null (refused as stale).
     * [what]: the action's name for the probe (SYS-025, SYS-030, [OwnActionTiming]), which splits its time into its parts;
     * a slow one is logged and, with reports on, recorded like every slow action.
     * [result] gets what the action did, on the caller's thread ([EngineWorker.call]: before this returns on Android),
     * after [after] is queued.
     */
    private fun <T> acting(stale: T, what: String? = null, after: Boolean = true,
        same: (arcanum.engine.state.GameState, arcanum.engine.state.GameState) -> Boolean = GameDevice::sameDecision,
        done: ((Shown) -> T?)? = null, own: Boolean = false,
        /** The action's name in the log lines only, when it has no [what] (no probe of its time). */
        named: String? = null, result: (T) -> Unit, work: () -> T) {
        val board = hostSeen ?: shown
        val seen = board?.version
        var refused = false
        val timing = what?.let(::timing)
        val name = what ?: named ?: "action"
        worker.call({
            timing?.started = clock()
            val info = informationNanos()
            try {
                if (inAction) work()
                else if (seen != null && board != null && seen != published && !unchanged(name, board) &&
                    !(own && ownSince(name, board)) && !stillSame(name, board, same)) {
                    refused = true
                    // What the tap meant already happened on the newer board: nothing to do and nothing to tell
                    done?.invoke(board)?.also { AppLog.info("engine", "Own $name on board v$seen: already done on board v$published") }
                        ?: run { staleBoard(name, seen, board, same); refusedStale(); stale }
                }
                else { inAction = true; try { work() } finally { inAction = false } }
            } finally { timing?.let { it.worked = clock(); it.info = (informationNanos() - info).coerceAtLeast(0) } }
        }) { acted ->
            if (!refused && after) after(timing)
            result(acted)
        }
    }

    /**
     * The player's own action [what] through [GameDevice.act] (SYS-025): like [acting], but the caller waits only until
     * the action is made: its board is published at [GameDevice.act]'s performed point, before what follows by itself
     * is folded into its event (on a phone that can take longer than a frame), and the caller gets [GameDevice.Acted.Made].
     * A refusal after that (what follows by itself would show a hidden card on a tentative line, TRN-067, or an engine
     * failure) is told as a note and the board goes back. Without the performed point (refused before it) it is [acting].
     * [answer] gets what the caller is told ([GameDevice.Acted.Made] at the performed point), on the caller's thread once
     * the engine side released it ([EngineWorker.early]: before this returns on Android).
     */
    private fun early(what: String, answer: (GameDevice.Acted) -> Unit, done: ((Shown) -> GameDevice.Acted?)? = null,
        on: arcanum.engine.state.ObjectId? = null, inputs: List<Input> = emptyList(), work: (performed: () -> Unit) -> GameDevice.Acted) {
        val board = hostSeen ?: shown
        val seen = board?.version
        val timing = timing(what)
        val result = AtomicReference<GameDevice.Acted?>(null)
        worker.early(action@{ release ->
            timing.started = clock()
            val info = informationNanos()
            // HIS-109, SYS-011 (a full e2e run, 2026-11-08): an own action's early board stays the newest published while its
            // event is finished, but the device has moved on from it by then (its passes folded in, the Stack perhaps resolved)
            if (!inAction && seen != null && board != null && (seen != published || previewed != null) && !stillSame(what, board)) {
                // What the tap meant already happened on the newer board ([acting]'s done): nothing to do or tell
                val already = done?.invoke(board)
                if (already != null) {
                    AppLog.info("engine", "Own $what on board v$seen: already done on board v$published")
                    result.set(already)
                    return@action
                }
                staleBoard(what, seen, board)
                result.set(STALE)
                refusedStale()
                return@action
            }
            val outer = !inAction && release != null
            val tip = device.session.tip
            val local = device.session.localHead
            val wasIn = inAction
            inAction = true
            var early = false
            var shownInfo = 0L
            val acted = try {
                work {
                    if (outer && release != null) {
                        timing.worked = clock(); timing.info = (informationNanos() - info).coerceAtLeast(0)
                        val shownBoard = preview(timing)
                        early = shownBoard != null
                        timing.early = early
                        shownInfo = informationNanos()
                        result.set(GameDevice.Acted.Made)
                        try { release() } finally {
                            // Its plays now, before the rest of its event and the device's own steps
                            shownBoard?.let(::playsOf)
                        }
                    }
                }
            } finally { if (!wasIn) inAction = false }
            if (!early) {
                timing.worked = clock(); timing.info = (informationNanos() - info).coerceAtLeast(0); result.set(acted)
                // Report DH3QX6: why nothing went out, and what the player's action was
                if (acted is GameDevice.Acted.Refused) AppLog.info("engine",
                    "Own $what refused: ${acted.reason.take(300)}; tip $tip; open ${device.model.engine.pending?.decision?.id?.value}; inputs ${inputs.toString().take(300)}" +
                        // Problem report KZBKLR: what the information rule held back
                        (if (GameDevice.heldOf(acted.reason) != null) "; held back: ${device.heldBack?.take(300)}" else ""))
            }
            else {
                // The rest of its event, worked out after its board was shown
                timing.boardEnd?.let { timing.after(it, clock(), informationNanos() - shownInfo) }
                    ?: Faults.report("EngineGame", "early board without its end time", mapOf("action" to what))
                if (acted is GameDevice.Acted.Refused) {
                    takenBack("own $what refused on the device after it showed: ${acted.reason}", tip, local)
                    worker.main { notes.add(GameDevice.Note.Refused(acted.reason, on)) }
                }
            }
            after(timing, shownEarly = early)
        }) { answer(result.get() ?: GameDevice.Acted.Refused("failed")) }
    }

    /** Engine thread: whether [id] is still on the line the device shows (the main line it holds, or its own pending). */
    private fun onLine(id: String): Boolean {
        val s = device.session
        return id == s.lineStart || s.indexOf(id) != null || s.pending.any { it.id == id }
    }

    /**
     * Owner, problem report N7FU6Y: one info line in the app log (sent with problem reports) whenever a board already
     * shown is taken back or replaced: [reason] (with the ids involved), the shown tip and local head before ([tip],
     * [local]) and after ([after]). [rewinding]: the game itself went back (an undo or rewind, a branch), not only the
     * device's board corrected ([rewinds]). Engine thread.
     */
    private fun takenBack(reason: String, tip: String, local: String, after: org.asyncttwiz.protocol.game.GameSession = device.session,
        rewinding: Boolean = false) {
        made = TakeBacks(made.all + 1, if (rewinding) made.rewinds + 1 else made.rewinds, "$reason; tip $tip → ${after.tip}")
        AppLog.info("engine", "Shown board taken back: $reason; tip $tip → ${after.tip}, local head $local → ${after.localHead}" +
            if (rewinding) " (the game went back: an undo, rewind or branch)" else " (the board corrected, the game didn't go back)")
        // CMB-043 (owner notes 2026-11-14 evening): the player's own staging made behind the head belongs to the point it was
        // made at; taken back past it, it goes (else it showed again when the game came back to the same step)
        staging?.let { s ->
            staging = null
            AppLog.info("combat", "Own combat staging made behind the head dropped with the take-back: ${s.combat?.pairs?.size ?: 0} pair(s) at ${s.key}")
        }
    }

    /** The take-backs the device has made (engine thread): [all], the [rewinds] of them and the [last]'s words. */
    private class TakeBacks(val all: Long, val rewinds: Long, val last: String)
    private var made = TakeBacks(0, 0, "")

    /** Main thread, with [shown] set: the take-backs made up to that board. Problem report G9GAL7 (owner, 2027-01-01): counted as the device made
     * them, before the board they led to was shown, a cast begun in between on the old board looked begun after the rewind and stayed open. */
    private fun take(made: TakeBacks) { takeBacks = made.all; rewinds = made.rewinds; lastTakeBack = made.last }

    /** STK-025, HIS-099 (owner problem report RC3J4K): how many times a board already shown was taken back ([takenBack]) up to the
     * board shown now: an open cast begun before the latest is dropped (the table went back behind it). Any thread reads. */
    @Volatile var takeBacks = 0L
        private set
    /**
     * STK-025, HIS-099 (owner, 2026-11-23: a "The table changed: cast it again." of your own cast is a fault): of [takeBacks],
     * those where the game itself went back (an undo or rewind, a branch): an open cast begun before the latest is dropped at
     * once. A board only corrected (the device's own events losing a race to the other player's same moves, the game loaded
     * again, an own event refused) leaves the cast to be worked out again on the board now. Any thread reads.
     */
    @Volatile var rewinds = 0L
        private set
    /** The latest take-back's words, from where to where, for the log of what it dropped. */
    @Volatile var lastTakeBack = ""
        private set

    /**
     * An own action [what] tapped on a board older than the one published ([seen]: its version): not taken (SYS-011, SYS-138),
     * the newer board shows. Logged in full (merge gate 2026-11-24, CoreLoopTest's To combat refused at the start of her own
     * turn): what was pressed and on which board (its tip and decision), what the device had then (its tip, local head, the
     * server's head and revision as it knew them, what was still to show, its own events on their way, its decision there),
     * the last take-back of a shown board, and which check refused it. Engine thread.
     */
    private fun staleBoard(what: String, seen: Long, board: Shown? = null,
        same: (arcanum.engine.state.GameState, arcanum.engine.state.GameState) -> Boolean = GameDevice::sameDecision) {
        val s = device.session
        val tapped = board?.board?.engine?.state
        val why = when {
            tapped == null -> "the board tapped on has no engine state"
            s.drafting -> "a draft of the device's own is open"
            s.behind && !board.behind -> "the device is behind what it showed (${s.buffered.size} events to show: " +
                "${s.buffered.joinToString { "${it.id.take(8)} by ${it.author.take(8)}" }}), the board tapped on wasn't"
            !same(tapped, device.model.engine) -> "not the same decision there"
            else -> "the same decision, yet refused"
        }
        AppLog.info("engine", "Own $what not taken: made on board v$seen (tip ${board?.tip?.take(8)}, behind ${board?.behind}, " +
            "${tapped?.let(::decisionText)}), the device had published v$published (tip ${s.tip.take(8)}, local head " +
            "${s.localHead.take(8)}, head ${s.head.take(8)} at revision $revision, behind ${s.behind}, drafting ${s.drafting}, pending " +
            "${s.pending.map { "${it.id.take(8)} on ${it.parentId.take(8)}" }}, ${decisionText(device.model.engine)}); last take-back: " +
            "${made.last.ifEmpty { "none" }}; refused: $why")
    }

    /** Where [s] is and who decides there, for [staleBoard]'s line. */
    private fun decisionText(s: arcanum.engine.state.GameState): String = "turn ${s.turn.number} ${s.turn.step}, priority " +
        "${s.priority.holder?.value?.take(8)}, stack ${s.stack.size}, open ${s.pending?.decision?.let { "${it.kind} of ${it.player.value.take(8)}" }}"

    /** SYS-012 (smoke 2026-11-04): a stale tap's note goes out with a board of its own, so the table, which reads notes
     * when a board arrives, tells it at once (never left queued until something else changes). Engine thread. */
    private fun refusedStale() = publish(listOf(GameDevice.Note.Refused(STALE_REASON)))

    /**
     * Owner, 2026-11-04 (SYS-011): an own action [what] tapped on [board], older than the one published, is made on the
     * device's board now when the same decision still waits for the player there ([GameDevice.sameDecision]: e.g. the
     * other player's pass arrived for the one assumed, or an event that changed nothing in the game); the action then
     * acts on the newer board, where the engine checks it again (SYS-057). Engine thread.
     */
    private fun stillSame(what: String, board: Shown?,
        same: (arcanum.engine.state.GameState, arcanum.engine.state.GameState) -> Boolean = GameDevice::sameDecision): Boolean {
        val seen = board?.board?.engine?.state ?: return false
        // The other player's events arrived but aren't shown yet (the device is behind where the board tapped on was live):
        // the game moved on in a way the player never saw
        if (device.session.drafting || (device.session.behind && !board.behind) || !same(seen, device.model.engine)) return false
        AppLog.info("engine", "Own $what made on board v$published (tip ${device.session.tip.take(8)}): the same decision as on " +
            "board v${board.version} (tip ${board.tip.take(8)}) it was tapped on")
        return true
    }

    /**
     * SYS-011 (analysis 2026-11-05): whether the board published since [board] (the one the action was tapped on) shows the
     * same game: the same engine and table state, only published again (the server confirming the player's own event, a
     * status or token picture change). Such a board was never "moved past", so the action is made at once, before any
     * sameness check ([stillSame]; before, an Assume tapped while the server's confirmation of the player's attack arrived
     * was refused with SYS-012's note). Engine thread.
     */
    private fun unchanged(what: String, board: Shown?): Boolean {
        val engine = board?.board?.engine ?: return false
        if (lastShown?.board?.engine !== engine || device.session.drafting) return false
        AppLog.info("engine", "Own $what made on board v$published: nothing changed since board v${board.version} it was tapped on")
        return true
    }

    /**
     * HIS-084, SYS-011 (owner problem report 2026-11-05): whether everything on the device's line after the tip of [board]
     * (the one the action was tapped on) is the player's own (their actions and their device's own steps and assumptions)
     * or table-only: an Undo tapped there (right after Attack, while the attack's outcome was still being published) still
     * means the player's latest action, so it is made. Engine thread.
     */
    private fun ownSince(what: String, board: Shown?): Boolean {
        val tip = board?.tip ?: return false
        val s = device.session
        if (s.drafting) return false
        val line = s.events + s.pending
        val at = if (tip == s.lineStart) -1 else line.indexOfFirst { it.id == tip }.takeIf { it >= 0 } ?: return false
        if (!line.drop(at + 1).all { e -> e.author == me || e.engine?.steps.orEmpty().none { it.input != null } }) return false
        AppLog.info("engine", "Own $what made on board v$published: only the player's own and table-only events since board v${board.version}")
        return true
    }

    /** Engine thread: an action is being worked out ([acting]). */
    private var inAction = false

    /**
     * The table's own changes the player's controls make ([EngineRoutes.local]): a card moved on its own battlefield (its
     * place, TBL-012), the combat staging, attack choices and early answers (CMB-028, CMB-034, I-D33), worked out on the
     * board the player acted on ([play]: the table's; null on the engine side in the browser's worker, which takes the board
     * the page showed, [hostSeen]) and shared as table changes at the head (I-D54 §8); at a decision stop behind it they stay
     * on the device and go out only as the declaration (I-D56 §12). Not on a board the device has moved on from
     * (switchreview #6, [acting]'s rule). [result]: whether it was taken. With the device in the worker
     * it goes there as a request ([org.asyncttwiz.automatum.boundary.DeviceRequest.Staging]), answered after the boards it
     * publishes.
     */
    fun stageOwn(play: TableBoard?, actions: List<org.asyncttwiz.protocol.PlayAction>, requestId: String?, result: (Boolean) -> Unit) {
        remote?.let { r ->
            r.request("staging", { org.asyncttwiz.automatum.boundary.DeviceRequest.Staging(it, seen(), actions, requestId) },
                { org.asyncttwiz.automatum.boundary.DeviceResult.Flag(false) }) { result((it as? org.asyncttwiz.automatum.boundary.DeviceResult.Flag)?.flag == true) }
            return
        }
        val on = play ?: (hostSeen ?: shown)?.board ?: run {
            AppLog.warn("engine", "Own staging with no board shown: refused"); result(false); return
        }
        acting(false, after = false, result = result) { staged(on, actions, requestId) }
    }

    /** Engine thread: [stageOwn]'s work on [play]. */
    private fun staged(play: TableBoard, actions: List<org.asyncttwiz.protocol.PlayAction>, requestId: String?): Boolean {
        var staged: BoardState? = null
        // TRN-172, CMB-108: as the player whose side the board is drawn from
        val viewer = play.engine?.viewer?.value ?: me
        for ((index, action) in actions.withIndex()) {
            when {
                action is org.asyncttwiz.protocol.PlayAction.Combat ||
                    (action is org.asyncttwiz.protocol.PlayAction.Mtg && action.action is org.asyncttwiz.protocol.MtgAction.SetRecord) -> {
                    val on = staged ?: play.board
                    // Each as the member of the batch the table worked it out as (its request id): a Place names the
                    // combat area its Open made (problem report XGN86Q: staging the first attacker was refused). Worked out on
                    // the board shown
                    val id = requestId?.let { org.asyncttwiz.protocol.CommandIds.uuidV5(it, "member/$index") } ?: DeviceRandom.uuid()
                    staged = try { EngineStaging.apply(on, play.definitions, viewer, action, id) } catch (_: IllegalArgumentException) {
                        AppLog.info("engine", "Own staging refused: ${action::class.simpleName} on board v${(hostSeen ?: shown)?.version}")
                        return false
                    }
                }
                else -> return false
            }
        }
        staged?.let { board ->
            // I-D54 §8: the staging and the attack choices are shared as table changes at the head; at a decision stop
            // behind it (playing back assumed blocks) they stay on the device and go out only as the declaration (§12)
            val drafts = org.asyncttwiz.automatum.EngineDrafts.changes(device.model, board, viewer)
            val acted = if (drafts.isEmpty()) null else table(drafts)
            if (device.session.behind || acted == GameDevice.Acted.Kept) stage(board)
            else if (acted is GameDevice.Acted.Refused) return false
            else unstage()
        }
        return true
    }

    /** An own action's result returned, for callers that read it at once (tests, simulations, nested actions on the
     * engine thread): only where the engine side answers before the call returns ([EngineWorker.await]). */
    private inline fun <T> answered(ask: (result: (T) -> Unit) -> Unit): T = Answer<T>().also { answer -> ask(answer::set) }.get()

    /** After the player's own action, on the engine thread without holding the caller: its own board first (SYS-025: the
     * action shows at once, not after the steps that follow it), then the device's own steps (passes, assumptions) and,
     * if they changed anything, the board again. [timing]: the action's probe (SYS-030), told once its board is shown. */
    private fun after(timing: OwnActionTiming? = null, shownEarly: Boolean = false) = worker.run {
        // Owner playtest 2026-11-04: an action already shown at its performed point ([preview]) publishes once, with what
        // follows it by itself: its outcome on the way (the waiting bar, the bars' colour, the move pill) never flashes
        if (shownEarly) {
            val start = clock()
            val info = informationNanos()
            device.advance(now)
            publish(device.notes())
            if (timing != null) { timing.after(start, clock(), informationNanos() - info); afterDone(timing) }
            return@run
        }
        val shownBoard = publish(timing = timing, stepsFollow = true)
        val info = informationNanos()
        try {
            // Its plays now, before the device's own steps
            if (timing != null) playsOf(shownBoard)
            afterBoard()
        } finally {
            timing?.let { t ->
                t.boardEnd?.let { t.after(it, clock(), informationNanos() - info) }
                    ?: Faults.report("EngineGame", "board shown without its end time", emptyMap())
                afterDone(t)
            }
        }
    }

    /** [after] the board of an own action not shown early: the device's own steps, and the board again when they changed
     * anything, or when that board held the main button for a step of the player's own that wasn't made ([stepAwaited]).
     * Engine thread. */
    private fun afterBoard() {
        val tip = device.session.tip
        val status = device.status
        val request = device.request
        val pending = device.session.pending.size
        val awaited = stepAwaited
        device.advance(now)
        val drained = device.notes()
        val changed = device.session.tip != tip || device.status != status || device.request != request || device.session.pending.size != pending
        if (awaited && !changed) AppLog.warn("game", "The player's own step the main button waited for wasn't made by the device: board published again")
        if (changed || drained.isNotEmpty() || awaited) publish(drained)
    }

    /** TRN-119: the board published last holds the main button for the device's own step after the player's action
     * ([publish]'s stepsFollow). Engine thread. */
    private var stepAwaited = false

    // ---- The own-action probe (SYS-025, SYS-030)

    /** A new own action [what]'s probe, asked for now. */
    private fun timing(what: String) = OwnActionTiming(what, clock,
        EngineDiagnostics.begin(gameId, "engine:$what", 0)?.also { it.submitted(null, predicted = true) })

    /** Engine thread: [timing]'s work after its board is done; the main thread checks whether every part is in. */
    private fun afterDone(timing: OwnActionTiming) {
        timing.afterDone()
        worker.main { arrived(timing) }
    }

    /** The own action measured now, waiting for the parts after its board (main thread). */
    private var measuring: OwnActionTiming? = null

    /**
     * Main thread, [shown] just set: the boards from an action's own one on count for its computed values; [timing]'s own
     * board (the first) is shown now: its time to its board is known (the probe, the recorder), the next frame is
     * awaited, and an older action still waiting is reported with the parts it has.
     */
    private fun measure(shown: Shown, timing: OwnActionTiming?) {
        if (timing != null && timing !== measuring && !timing.reported) {
            measuring?.let(::report)
            measuring = timing
            OwnActionProbes.add(timing, ::arrived)
            timing.trace?.finish()
            val parts = timing.parts()
            probe?.invoke(timing.what, nanos(parts[OwnActionTiming.WAIT]),
                nanos(parts[OwnActionTiming.ENGINE]) + nanos(parts[OwnActionTiming.INFO]), nanos(parts[OwnActionTiming.BOARD]))
            worker.frame { timing.frame = clock(); arrived(timing) }
        }
        measuring?.boards?.add(shown.board.board)
    }

    /** Main thread: a part of [timing]'s arrived; reported once every part is in. */
    private fun arrived(timing: OwnActionTiming) { if (timing.complete) report(timing) }

    /**
     * Main thread: [timing]'s parts, once (every part in, or a newer action's board came first): in the app log (and so
     * in problem reports) for every own action in test and debug builds, and in others when slow (over SYS-025's 20 ms to
     * its board); and to the recorder's sample (SYS-030: recorded and uploaded when slow, with reports on).
     */
    private fun report(timing: OwnActionTiming) {
        if (timing.reported) return
        timing.reported = true
        OwnActionProbes.remove(timing)
        if (measuring === timing) measuring = null
        val parts = timing.parts()
        val line = timing.line(parts)
        // Test and debug builds log every own action in the app log, so a problem report carries a whole sample, not
        // only the slow ones; every line reads alike (smoke 2026-11-05: a search for "Own action" missed the slow ones,
        // then logged as "Slow own action"), its totalMs telling a slow one
        val slow = (parts[OwnActionTiming.TOTAL] ?: 0.0) > SLOW_MS
        if (slow || EngineDiagnostics.alwaysOn) AppLog.info("engine", "$OWN_ACTION$line")
        timing.trace?.parts(parts)
        measured?.invoke(timing)
    }

    private fun nanos(ms: Double?): Long = ((ms ?: 0.0) * 1e6).toLong()

    /** Engine thread: the device's information-rule time so far ([GameDevice.informationNanos]; 0 before the first load). */
    private fun informationNanos(): Long = if (this::device.isInitialized) device.informationNanos else 0L

    /** Tests and measurements: each own action's wait for the engine thread, its work and its board, in nanoseconds,
     * told when its board is shown. */
    var probe: ((what: String, waited: Long, acted: Long, board: Long) -> Unit)? = null

    /** Tests and measurements: each own action's probe once reported, with every part that arrived (main thread). */
    var measured: ((OwnActionTiming) -> Unit)? = null

    // ---- the device in the engine's Web Worker

    /** The device in the worker (the page's side of it), or null: the device is here. */
    private val remote: RemoteDevice? = device?.open(this, snapshot)
    /** Whether the worker's device was opened ([load]'s first call opens it, later ones load it again). */
    private var opened = false

    /** Whether this game's device lives in the engine's Web Worker (its [device] isn't here). */
    val inWorker: Boolean get() = remote != null

    /** The engine side in the worker: the board the page showed when the player acted ([DeviceHost]), which an own action
     * is checked against instead of the newest published ([acting], [early]); null: the newest (Android: the main thread's). */
    internal var hostSeen: Shown? = null

    /** The cards the device names for the engine, as the page's card records find them ([RemoteDevice]'s lookups). */
    internal val namedCardsOnPage: org.asyncttwiz.protocol.game.NamedCards get() = namedCards

    /** The version of the board shown now, which an own action is made on (the worker checks it, SYS-011). */
    private fun seen(): Long? = shown?.version

    /** The device here, for what only works beside it ([read], the result-returning reads): fails loudly when the device is in
     * the worker. */
    private fun local(what: String): GameDevice {
        check(remote == null) { "$what reads the device, which is in the engine's worker: use the request's callback form" }
        return device
    }

    /** The page (main thread): a board the worker's device published, with the notes published with it, and its take-back
     * count. */
    internal fun remotePublished(shown: Shown, notes: List<GameDevice.Note>, takeBacks: Long, lastTakeBack: String, rewinds: Long) {
        this.notes.addAll(notes)
        this.takeBacks = takeBacks
        this.rewinds = rewinds
        this.lastTakeBack = lastTakeBack
        this.shown = shown
        observer?.shown(shown.version)
        EngineShownProbe.listener?.invoke(me, shown)
        EngineShownProbe.all?.invoke(me, shown, notes)
        loadFailed = false
        onShown()
    }

    /** The page (main thread): the worker's device couldn't load the game. */
    internal fun remoteLoadFailed() { loadFailed = true; onShown() }

    /** The page closes the game: its device in the worker is forgotten (nothing here when the device is here). */
    fun close() { remote?.close() }

    /** A step of a cast flow session, worked out in the worker beside the device ([CastSessions] there);
     * [done] gets its answer on the page's thread (a dropped cast when the game closes first). */
    fun castStep(request: org.asyncttwiz.automatum.boundary.CastRequest, done: (org.asyncttwiz.automatum.boundary.CastAnswer) -> Unit) {
        val r = checkNotNull(remote) { "Cast steps go to the worker only when the device is there" }
        r.request("cast ${request.op::class.simpleName}", { org.asyncttwiz.automatum.boundary.DeviceRequest.Cast(it, request) },
            { org.asyncttwiz.automatum.boundary.DeviceResult.Cast(org.asyncttwiz.automatum.boundary.CastAnswer.Drop(CastSessions.FAILED)) }) { result ->
            done((result as? org.asyncttwiz.automatum.boundary.DeviceResult.Cast)?.answer
                ?: org.asyncttwiz.automatum.boundary.CastAnswer.Drop(CastSessions.FAILED))
        }
    }

    /** A step of a board's shared-flow session, worked out in the worker beside the device ([SharedSessions]
     * there); [done] gets its answer on the page's thread (a refusal when the game closes first). */
    fun sharedStep(request: org.asyncttwiz.automatum.boundary.SharedRequest, done: (org.asyncttwiz.automatum.boundary.SharedAnswer) -> Unit) {
        val r = checkNotNull(remote) { "Shared-flow steps go to the worker only when the device is there" }
        val failed = org.asyncttwiz.automatum.boundary.SharedAnswer.Refuse(SharedSessions.CANT_GO_ON)
        r.request("shared ${request.op::class.simpleName}", { org.asyncttwiz.automatum.boundary.DeviceRequest.Shared(it, request) },
            { org.asyncttwiz.automatum.boundary.DeviceResult.Shared(failed) }) { result ->
            done((result as? org.asyncttwiz.automatum.boundary.DeviceResult.Shared)?.answer ?: failed)
        }
    }

    /** I-D36: the engine's reason for refusing [attacks] (or [blocks]) as the declaration on [board] (a
     * board the worker published, with its lanes as the page has them), worked out in the worker; [done] gets it on the
     * page's thread (null: none). */
    fun combatRefusal(board: TableBoard, attacks: List<org.asyncttwiz.automatum.LaneAttack>?, blocks: List<org.asyncttwiz.automatum.LaneBlock>?,
        done: (String?) -> Unit) {
        val r = checkNotNull(remote) { "Combat's reasons go to the worker only when the device is there" }
        val number = board.values?.number ?: return done(null)
        r.request("combat refusal", { org.asyncttwiz.automatum.boundary.DeviceRequest.CombatRefusal(it, number, board.board.combat, attacks, blocks) },
            { org.asyncttwiz.automatum.boundary.DeviceResult.Text(null) }) { result ->
            done((result as? org.asyncttwiz.automatum.boundary.DeviceResult.Text)?.text)
        }
    }

    /** ZON-080: the cost chips of the hand card [cardId] on [board] (a board the worker published), worked
     * out in the worker; [done] gets them on the page's thread (null: none, or not held there any more). */
    fun handChips(board: TableBoard, cardId: String, done: (org.asyncttwiz.automatum.HandCastChips?) -> Unit) {
        val r = checkNotNull(remote) { "Cost chips go to the worker only when the device is there" }
        val number = board.values?.number ?: return done(null)
        r.request("chips", { org.asyncttwiz.automatum.boundary.DeviceRequest.Chips(it, number, cardId) },
            { org.asyncttwiz.automatum.boundary.DeviceResult.Chips(null, held = false) }) { result ->
            val chips = result as? org.asyncttwiz.automatum.boundary.DeviceResult.Chips
            if (chips?.held == false) AppLog.info("automatum", "Cost chips of $cardId: board $number no longer held in the worker")
            done(chips?.chips)
        }
    }

    /** The engine state of a flow the worker worked out on [board] (a board it published): the page's
     * copy of the board's state with the flow's changes applied straight. */
    fun castState(flow: org.asyncttwiz.automatum.boundary.CastFlowValue, board: TableBoard): GameState {
        val r = checkNotNull(remote) { "Only a flow worked out in the worker comes without its state" }
        val base = requireNotNull(board.engine) { "The flow's board has no engine state" }.state
        val changes = flow.changes?.let { r.codec.decodeElement(kotlinx.serialization.builtins.ListSerializer(arcanum.engine.change.Change.serializer()), it) }
        return castState(base, changes.orEmpty())
    }

    // Last, once every property above is set
    /** Replays (owner, 2026-11-29): this game is a finished match's replay ([EngineSnapshot.replay]): every board shows what at
     * least one player could see at its point ([ReplaySight]), [me] being only whose seat is at the bottom. */
    @Volatile var replay: Boolean = snapshot.replay
        private set

    /** Replays (HIS-267, Swap sides): whose seat is at the bottom of the replay's boards; [me] until swapped. */
    @Volatile var seat: String = me
        private set

    /** Replays (HIS-267): puts [account]'s seat at the bottom of the boards, the board published anew (any thread). */
    fun seat(account: String) {
        if (account == seat) return
        seat = account
        AppLog.info("replay", "Replay ${gameId.take(8)}: ${account.take(8)}'s seat at the bottom")
        remote?.let { r -> r.tell { org.asyncttwiz.automatum.boundary.DeviceRequest.Seat(it, account) }; return }
        worker.run { if (!this::device.isInitialized) return@run; built = null; publish() }
    }

    /** Whose seat the board being played is drawn from: a replay's [seat], else the device's ([GameDevice.seat]: the player whose turn or blocks this player
     * decides, TRN-172, CMB-108; [me] otherwise). */
    private val boardViewer: String get() = if (replay) seat else device.seat.value

    /** TRN-013: who acts on a board drawn from [viewer]'s side as [status] says: the player whose side it is while this player acts. */
    private fun attentionOf(status: GameDevice.Status, viewer: String): String? = when (status) {
        GameDevice.Status.YourMove, GameDevice.Status.Drafting, is GameDevice.Status.Stopped -> viewer
        is GameDevice.Status.Waiting -> device.opponent.value.takeIf { it != viewer } ?: me
        else -> null
    }

    /** What is face up on a board of [model] drawn from [viewer]'s side: what this player may see; null on their own side and in a replay (worked out there). */
    private fun seenBy(model: GameModel, viewer: String): Set<arcanum.engine.state.ObjectId>? =
        if (replay || viewer == me) null else model.visible(PlayerId(me))

    /** A replay's sight of [model], the state at the line's event [nodeId] (engine thread); null for a game in play. */
    private fun sightAt(model: GameModel, nodeId: String): org.asyncttwiz.automatum.ReplaySight? {
        if (!replay) return null
        val event = device.session.events.lastOrNull { it.id == nodeId } ?: device.olderEvents.lastOrNull { it.id == nodeId }
        return org.asyncttwiz.automatum.ReplaySight.of(model, event)
    }

    init { load(snapshot, base) }

    private companion object {
        /** SYS-025's budget for an action's local result. */
        const val SLOW_MS = 20.0
        /** HIS-112: a play shown's end slower than this on the engine thread is logged. */
        const val SLOW_SHOW_MS = 50L
        /** The start of every own action's line in the app log (SYS-030): "Own action what=… path=… totalMs=…". */
        const val OWN_ACTION = "Own action "
        /** An action made on a board the device has moved on from ([refusedText]: SYS-012's note). */
        const val STALE_REASON = "stale"
        val STALE = GameDevice.Acted.Refused(STALE_REASON)
    }
}

/**
 * TRN-119 (owner 2026-12-04): the landing an own action's early board carries ([EngineGame.Shown.landing], and whether it is
 * unknown): where the player's own pass (or their answer, STK-261) folded in next lands ([computed], [computedUnknown]) when
 * one follows ([stepFollows]); else the landing of the board before ([last], [lastUnknown]), which still holds while the
 * device's own step it was for is held (a press during a hold keeps reading it instead of blanking the button for a board).
 */
internal fun <T> earlyLanding(stepFollows: Boolean, computed: T?, computedUnknown: Boolean, last: T?, lastUnknown: Boolean): Pair<T?, Boolean> =
    if (stepFollows) computed to computedUnknown else last to lastUnknown

/** TBL-249: a coin flipped in an event shown ([EngineGame.Shown.coins]): the [serial]-th the device showed. */
class ShownCoin(val serial: Long, val flip: CoinFlip)

/** TBL-249: how many of the latest coins flipped [EngineGame.Shown.coins] holds. */
const val MAX_COIN_FEED = 16
