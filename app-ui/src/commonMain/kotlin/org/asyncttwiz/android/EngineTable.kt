package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItemKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.first
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.SettingsChange
import org.asyncttwiz.protocol.game.ResponseMode
import org.asyncttwiz.protocol.game.TableChange
import org.asyncttwiz.automatum.EngineDrafts
import org.asyncttwiz.appui.screenWidthDp
import org.asyncttwiz.appui.screenHeightDp

/**
 * The table's routes into a game played on engine state (I-D56 step C): the player's own inputs ([send]: a cast, an
 * answer, a declaration), the step arrow's pass and End turn, the opening, and the combat staging and battlefield places
 * ([local]). Null on today's model.
 */
interface EngineRoutes {
    /** The player's own [inputs] of one flow; null when sent, else why not ([GameDevice.REVEALS_HIDDEN], …). */
    fun send(inputs: List<Input>): String?
    fun pass(): Boolean
    fun endTurn(): Boolean
    fun mulligan(): Boolean
    fun keep(): Boolean
    /** TRN-062: the cards a mulligan puts on the bottom, right after it. */
    fun bottom(cards: List<String>): Boolean
    /** LOB-297: the companion ([card]'s id, or none) the player chooses first of their own opening. */
    fun companion(card: String?): Boolean
    /** STK-025, HIS-099 (problem report RC3J4K): how many times a board already shown was taken back, and the last one's words. */
    fun takeBacks(): Long = 0L
    fun lastTakeBack(): String = ""
    /** STK-025, HIS-099: of [takeBacks], those where the game itself went back (an undo or rewind, a branch). */
    fun rewinds(): Long = 0L
    /** Table actions the controls make: a card moved on its own battlefield (its place, shared), the combat staging,
     * attack choices and early answers (shared as table changes at the head, I-D54 §8; behind it the declaring player's
     * own until declared, I-D56 §12). False for anything else (nothing changes the game by hand). [requestId]: the batch's
     * request id the table worked [actions] out with (an action may name what an earlier one of them made, the combat
     * area its Open made); null for one action. */
    fun local(actions: List<PlayAction>, requestId: String? = null): Boolean
    /** Whether the game waits for the other player's choice now (nobody holds priority: a choice while resolving, a
     * trigger's targets or modes, their blockers, their mulligan): what the viewer tries meanwhile is refused with a shake
     * and the event text's flash (HIS-075, TBL-118). */
    fun othersChoice(): Boolean = false

    /** CMB-040 (owner, 2026-11-05): the defender's blocks the viewer places on the lanes while waiting for them (null when
     * not waiting for the defender's blocks); assumed only by the main button. */
    fun assuming(): AssumedBlocks? = null

    /** Whether the viewer's response mode for this game is Control (STK-036): the step arrow's words depend on it (TRN-063). */
    fun control(): Boolean = false

    /** STK-283: whether it is Quick: the mode they act in, so not while they record a macro (Control then, STK-277). */
    fun quick(): Boolean = false

    /** HIS-110: whether the other player's reveal panel is open: it comes before any choice panel of the viewer's. */
    fun revealing(): Boolean = false

    /** STK-268 (owner, 2026-12-23): whether the viewer, recording a macro, is asked what they mean by a choice just made: it comes before
     * any choice panel of theirs. */
    fun askingMeaning(): Boolean = false

    /** HIS-112, STK-058, TBL-125 (owner playtest 2026-11-15): why a choice asked while something resolves waits before its
     * panel opens (a play shown still flying or showing, the top entry's arrows, the board's steps up to it), or null. */
    fun choiceHeld(): String? = null

    /** STK-261, STK-237, HIS-095 (problem report YHQ8WZ): why the viewer's own [decision], asked on [play], isn't theirs to answer on this
     * table now: it isn't the very question asked where the game really rests (playback passes it by, a remembered answer or
     * one given further along takes it); null when it is. */
    fun notAskedWhereItRests(decision: arcanum.engine.decision.Decision, play: TableBoard): String? = null

    /** HIS-112: whether a play shows large in the middle of the table: the Stack line and the wait's words give way. */
    fun showing(): Boolean = false

    /** CMB-034: whether the viewer may act on the board shown now (not while playback runs on past it). */
    fun mayAct(): Boolean = true

    /** HIS-021, HIS-112, HIS-113: what a finger held on the table pauses; null without a game's view to wait. */
    val viewPause: ViewPause? get() = null

    /** HIS-021, HIS-112, HIS-113: whether a held finger pauses something the view is waiting on now (the corner's icon). */
    fun viewPaused(): Boolean = false

    /** The Stack animation of this table (owner spec 2026-11-14: HIS-112, STK-058, TBL-125); null without a game's view. */
    val stackAnimation: StackAnimation? get() = null
}

/**
 * CMB-040 (owner, 2026-11-05): the defender's blocks the attacker places on the lanes while waiting for them, at the
 * event [tip]: by blocker (the defender's creature's card id), the attacker pairs it blocks, its own first. Personal and
 * drawn only: nothing is shared, nothing assumed until the main button's Assume.
 */
class AssumedBlocks(val tip: String) {
    var blocks by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set
    private var cache: Triple<BoardState, Map<String, List<String>>, TableBoard>? = null

    /** [blocker] blocks exactly the attackers of [pairs] (none: it blocks nothing). */
    fun set(blocker: String, pairs: List<String>) { blocks = if (pairs.isEmpty()) blocks - blocker else blocks + (blocker to pairs) }
    fun clear() { blocks = emptyMap() }

    /** [play] with these blocks drawn on its lanes (the same board while they are unchanged). */
    fun board(play: TableBoard): TableBoard {
        val placed = blocks
        cache?.takeIf { it.first === play.board && it.second == placed }?.let { return it.third }
        var board = play.board
        for ((blocker, pairs) in placed) {
            val area = board.combat ?: break
            board = runCatching { CombatStackRules.stage(board, play.definitions,
                org.asyncttwiz.protocol.CommandIds.uuidV5(blocker, "assumed-block"), CombatAction.SetBlocks(area.id, blocker,
                    pairs.filter { id -> area.pairs.any { it.id == id } }, emptyList())) }.getOrDefault(board)
        }
        val shown = if (board === play.board) play else play.copy(board = board, values = play.values?.onLanes(board))
        cache = Triple(play.board, placed, shown)
        return shown
    }

    /** The blocks to assume on [board] (the board without them): each blocker with each attacker of its pairs. */
    fun inputs(board: BoardState): List<Pair<String, String>> = blocks.flatMap { (blocker, pairs) ->
        pairs.flatMap { id -> board.combat?.pairs?.firstOrNull { it.id == id }?.attackers.orEmpty().map { blocker to it.sourceId } }
    }
}

/** The open table's engine routes and the async panels' own state (personal UI). */
class EngineTableRoutes(val viewer: String, private val game: () -> EngineGame?, private val sent: () -> Unit,
    private val shown: () -> TableBoard?, private val acknowledge: () -> Unit = {}) : EngineRoutes {
    /** TRN-065: the player tapped OK on a final result (the game is back in its lobby). */
    fun acknowledgeResult() = acknowledge()
    val engine: EngineGame? get() = game()

    /** TRN-172, CMB-108: the player whose side the table is drawn from: the one whose decisions the player makes now, else [viewer] themselves. */
    val seat: String get() = shown()?.engine?.viewer?.value ?: viewer

    /** HIS-279: the rounds to skip the player set in the notice of the other player's repeat (its run to them), kept while the notice
     * makes way for another panel or the timeline. */
    var skipRounds by mutableStateOf<Pair<String, Int>?>(null)
    /** The rewind dialog (hold Undo, or an undo that needs the other player's approval): its chosen target. */
    var rewind by mutableStateOf<RewindChoice?>(null)
    /** The note shown now (such as SYS-012's refusal note), each told once. */
    var note by mutableStateOf<String?>(null)
        private set
    /** SYS-078 (owner, 2026-11-05): the notes told while another one shows, in order: each shows when the one before is
     * done, never replacing it at once. */
    private val waitingNotes = ArrayDeque<String>()

    /** Tells [text]: at once when no note shows, else after the notes before it (the same text twice in a row: once). */
    fun tell(text: String) {
        if (note == null) note = text
        else if ((waitingNotes.lastOrNull() ?: note) != text) waitingNotes.addLast(text)
    }

    /** The note shown is done (its time is up, or the player tapped it): the next one shows. */
    fun noteDone() { note = waitingNotes.removeFirstOrNull() }
    /** Bumped when an Undo can't do anything: the button shakes (I-D46 b), saying why ([undoShakeReason], TBL-118). */
    var undoShake by mutableIntStateOf(0)
    /** TBL-118 (owner 2026-11-19): why the last Undo couldn't do anything, in plain words. */
    var undoShakeReason by mutableStateOf<String?>(null); private set

    data class RewindChoice(val target: String?,
        /** HIS-107 (problem report JJY3ZY): opened because an Undo tapped wasn't free after all (the server refused it, or so it
         * was judged once the action it waited for was in): the dialog says why at [target]. */
        val refused: Boolean = false)

    /** TRN-075: bumped when the move passes to the player from the other player: the main button pulses once. */
    var moveCue by mutableIntStateOf(0)

    /** TRN-074: the turn banner to show. */
    val banners = TurnBannerQueue()

    /** Timeline mode (HIS-004): the shown event the board is reviewed at; null in play mode. */
    var review: String?
        get() = reviewAt
        set(at) {
            // Report DH3QX6: every move on the timeline but Auto's own steps (its start and stop say those)
            if (at != reviewAt && !reviewPlaying) AppLog.info("timeline", "Timeline at ${at ?: "none (play mode)"}, from ${reviewAt ?: "play mode"}")
            reviewAt = at
        }
    private var reviewAt by mutableStateOf<String?>(null)
    /** Timeline mode's Auto (HIS-013). */
    var reviewPlaying: Boolean
        get() = autoPlaying
        set(on) {
            if (on != autoPlaying) AppLog.info("timeline", "Timeline Auto ${if (on) "on" else "off"} at $reviewAt")
            autoPlaying = on
        }
    private var autoPlaying by mutableStateOf(false)

    /** CMB-040: the blocks being placed to assume while waiting for the defender's (personal). */
    private var assumed: AssumedBlocks? = null

    override fun assuming(): AssumedBlocks? {
        val shown = game()?.observedShown ?: return null
        val status = shown.status as? GameDevice.Status.Waiting ?: return null
        if (status.offer != GameDevice.Offer.AssumeBlockers || review != null) return null
        return assumed?.takeIf { it.tip == shown.tip } ?: AssumedBlocks(shown.tip).also { assumed = it }
    }

    /** CMB-040: assumes the blocks placed (none: no blocks); a refusal is told with the engine's reason. */
    private fun assumeBlocks(g: EngineGame, placed: AssumedBlocks) {
        val s = g.observedShown?.engine ?: return
        val board = shown()?.board ?: return
        fun objectOf(card: String) = s.battlefield.firstOrNull { (it as? ObjectId.Card)?.card?.value == card }
        val chosen = placed.inputs(board).mapNotNull { (b, a) -> Block(objectOf(b) ?: return@mapNotNull null, objectOf(a) ?: return@mapNotNull null) }
        g.assume(chosen) { acted ->
            when (acted) {
                is GameDevice.Acted.Refused -> tell("These blocks can't be assumed: ${acted.reason}")
                else -> placed.clear()
            }
            pump()
        }
    }

    /** Whether the table is still animating a published board's steps (the motion queue), for the take-back's playback
     * to wait for its rewind (HIS-097). Set by the table. */
    var motionBusy: () -> Boolean = { false }

    /** HIS-112, Stack animation: whether the table is ready for the plays shown now (the board's steps where they went on
     * the Stack, no entry's arrows playing; read as snapshot state). Set by the table. */
    var showReady: () -> Boolean = { true }

    /** Enters timeline mode at [at] (HIS-004); playback running meanwhile waits paused for the centre text (HIS-006). */
    fun enterReview(at: String) {
        engine?.historyRetry()
        game()?.takeIf { it.observedShown?.status is GameDevice.Status.Playing }?.holdPlayback()
        reviewPlaying = false; review = at
    }
    fun leaveReview() { reviewPlaying = false; review = null }

    /** After an action on the engine game: what it sends goes out and the table shows its new board. */
    fun pump() = sent()

    private fun done(acted: GameDevice.Acted?): Boolean { sent(); return acted is GameDevice.Acted.Sent || acted == GameDevice.Acted.Confirmed || acted == GameDevice.Acted.Made }

    /**
     * An own action on the engine game in its callback form ([EngineWorker.call]): [ask] starts it,
     * [answered] reads its result on this thread. Android waits for the engine thread, so the result is in before this
     * returns and the press's answer is that result, in the same frame as before; a page whose engine side answers later
     * gets [asked] now (the action went out; its board and any refusal's note come with the board published after it).
     * [what] names it in the log when its answer comes later (an undo's answer is logged with what it took back).
     */
    private inline fun <T, R> own(asked: R, what: String, ask: (result: (T) -> Unit) -> Unit, crossinline answered: (T) -> R): R {
        val answer = Answer<R>()
        var later = false
        ask { result ->
            if (later) AppLog.info("engine", "Own $what answered later: $result")
            answer.set(answered(result))
        }
        if (answer.arrived) return answer.get()
        later = true
        AppLog.info("engine", "Own $what asked of the engine side; its answer comes later")
        return asked
    }

    override fun send(inputs: List<Input>): String? {
        val g = game() ?: return "unavailable"
        ownAction()
        return own(null, "send", { g.send(inputs, result = it) }) { acted ->
            if (acted is GameDevice.Acted.Refused) ownActionDropped()
            sent()
            when (acted) {
                is GameDevice.Acted.Sent, GameDevice.Acted.Confirmed, GameDevice.Acted.Kept, GameDevice.Acted.Made -> null
                is GameDevice.Acted.Refused -> acted.reason
            }
        }
    }
    override fun pass(): Boolean { val g = game() ?: return done(null); return own(true, "pass", { g.pass(it) }, ::done) }
    /** TRN-017, STK-029: holding Resolve, the Resolve chain. */
    fun holdResolve(): Boolean { val g = game() ?: return done(null); return own(true, "holdResolve", { g.holdResolve(it) }, ::done) }
    override fun endTurn(): Boolean { val g = game() ?: return false; return own(true, "endTurn", { g.endTurn(it) }) { sent(); true } }
    override fun mulligan(): Boolean { val g = game() ?: return done(null); return own(true, "mulligan", { g.mulligan(it) }, ::done) }
    override fun keep(): Boolean { val g = game() ?: return done(null); return own(true, "keep", { g.keep(it) }, ::done) }
    override fun companion(card: String?): Boolean { val g = game() ?: return done(null); return own(true, "companion", { g.companion(card, it) }, ::done) }
    override fun bottom(cards: List<String>): Boolean { val g = game() ?: return done(null); return own(true, "bottom", { g.bottom(cards, it) }, ::done) }
    /** TRN-046, TRN-064: an ending tool's action [what] ([ask]: its callback form), then what it sends goes out; true when it
     * sent an event (a page whose engine side answers later: asked). */
    fun ending(what: String, ask: (result: (GameDevice.Acted) -> Unit) -> Unit): Boolean =
        own(true, "ending $what", ask) { acted -> sent(); acted is GameDevice.Acted.Sent }
    override fun takeBacks(): Long = game()?.takeBacks ?: 0L
    override fun lastTakeBack(): String = game()?.lastTakeBack.orEmpty()
    override fun rewinds(): Long = game()?.rewinds ?: 0L

    override fun local(actions: List<PlayAction>, requestId: String?): Boolean {
        val g = game() ?: return false
        val play = shown() ?: return false
        // Worked out on the engine side on the board shown (I-D56 step D2; in the browser's worker); what goes
        // out is sent from here after. Not on a board the device has moved on from (switchreview #6)
        return own(true, "onShown", { g.stageOwn(play, actions, requestId, it) }) { done -> sent(); done }
    }

    fun status(): GameDevice.Status? = game()?.observedShown?.status

    override fun control(): Boolean = game()?.observedShown?.mode == ResponseMode.FullControl

    override fun quick(): Boolean = game()?.observedShown?.mode == ResponseMode.AutoSkip

    override fun revealing(): Boolean = openReveal() != null

    override fun askingMeaning(): Boolean = game()?.observedShown?.macros?.recording?.let { !it.reviewing && it.ask != null } == true

    /** [choiceHeld]'s answer, set by the table (read as snapshot state where it can be). */
    var choiceHold: () -> String? = { null }

    override fun choiceHeld(): String? = choiceHold()

    override fun notAskedWhereItRests(decision: arcanum.engine.decision.Decision, play: TableBoard): String? {
        // TRN-172, TRN-174 (CR 724.5): a controlled player's question is their controller's to answer, on the controller's table
        play.engine?.let { view ->
            val decider = arcanum.engine.Host.decider(view.state, decision.player)
            if (decider != view.actor) return "it is ${decider.value.take(8)}'s to answer, who controls ${decision.player.value.take(8)}"
        }
        // STK-261 (problem report 6NTXY5): the player's own action's early board, shown before the device answers the question it
        // opened by itself (their remembered order of triggers after a land play): it never rests there
        val published = game()?.observedShown
        if (published != null && published.ownActionShown && published.answerFollows && published.engine.pending?.decision == decision)
            return "the own action's early board v${published.version}: the device answers it by itself next, in the action's event"
        // The point the view comes to rest at ([real]): a stop in playback (an assumed answer in Control, STK-237) rests on its
        // question; with no rest point or landing ahead, the live board
        val real = real(play)
        val there = real.board.engine?.state?.pending?.decision
        if (there == decision) return null
        val where = when { real.landing -> "where the device's own steps land"; real.rest -> "at the rest point ahead"; else -> "on the live board" }
        return "status ${status()?.let { it::class.simpleName }}, the game rests $where (${real.status?.let { it::class.simpleName }}) " +
            "asking ${there?.let { "${it::class.simpleName} ${it.id.value} of ${it.player.value.take(8)}" } ?: "nothing of anyone"}"
    }

    /**
     * HIS-110 (owner, 2026-11-12: OK dismissed late): the reveals this table's OK dismissed whose dismissal the engine thread
     * hasn't published yet. OK closes the panel at once, on this phone, whatever the engine thread is busy with; the device
     * catches up ([EngineGame.dismissReveal]). By reveal ([GameDevice.Reveal.key], problem report E9UCDK: one event can open
     * several panels, each closed by its own OK): what was dismissed never opens again (HIS-110), so they are kept.
     */
    private val dismissedReveals = mutableStateListOf<String>()

    /** How far back the shown line is looked at for the events of dismissed reveals (a taken-back event is near its end). */
    private val LINE_LOOKED_AT = 2_000

    /** E9UCDK: the dismissed reveals this table has sent again ([checkHiddenReveal]), once each. */
    private val revealsSentAgain = HashSet<String>()

    /** HIS-110: the reveal whose panel is open on this table: the shown one, unless its OK was tapped already. */
    fun openReveal(): GameDevice.Reveal? = game()?.observedShown?.reveal?.takeIf { it.key !in dismissedReveals }

    /** HIS-110: the player tapped the reveal panel's OK on [reveal]: it closes now; the engine thread dismisses it after. */
    fun dismissReveal(reveal: GameDevice.Reveal) {
        val current = game() ?: return
        if (reveal.key in dismissedReveals) return
        dismissedReveals += reveal.key
        current.dismissReveal(reveal, org.asyncttwiz.appui.nanoTime())
        sent()
    }

    /**
     * HIS-110 (problem report E9UCDK: the game stuck behind a panel the table had hidden): when the board published ([where])
     * still holds a reveal whose panel this table closed, its dismissal is sent again, once: the engine thread reports a fault
     * when the device really still held it after the first, and passes over it when the first simply hadn't arrived yet.
     */
    fun checkHiddenReveal(where: String) {
        val g = game() ?: return
        val shown = g.observedShown ?: return
        // HIS-110 (review of E9UCDK): a reveal taken back (its event off the shown line: an undo, a branch, a refusal) is forgotten
        // here as the device forgets it, so should its event come back it opens again
        val gone = if (dismissedReveals.isEmpty()) emptyList()
            else forgottenReveals(dismissedReveals, shown.line.takeLast(LINE_LOOKED_AT).mapTo(HashSet()) { it.id }, shown.reveal?.key)
        if (gone.isNotEmpty()) {
            dismissedReveals.removeAll(gone)
            revealsSentAgain.removeAll(gone.toSet())
            AppLog.info("game", "Reveals dismissed here forgotten, off the shown line: taken back, or made again under a new id ($where): $gone")
        }
        val held = shown.reveal ?: return
        if (held.key !in dismissedReveals || !revealsSentAgain.add(held.key)) return
        AppLog.info("game", "Reveal ${held.key} still held on the board published ($where) though its panel closed here: its " +
            "dismissal is sent again")
        g.dismissReveal(held, org.asyncttwiz.appui.nanoTime(), again = true)
    }

    override fun showing(): Boolean = game()?.observedShown?.show != null

    override val viewPause = ViewPause()

    override val stackAnimation = StackAnimation(viewer)

    /** Live and in catch-up playback, not in timeline mode (its own Auto, HIS-017) or a branch's take-back (HIS-106). */
    override fun viewPaused(): Boolean = viewPause.paused && review == null && game()?.observedShown?.let { s ->
        !s.takingBack && (s.show != null || s.combatHold != null || s.status is GameDevice.Status.Playing ||
            stackAnimation.targeting?.done == false) } == true

    /** TRN-015, I-D56 §14: the step arrow acts only for the viewer: shown while they may act. */
    fun arrowShown(status: GameDevice.Status? = status()): Boolean = when (status) {
        GameDevice.Status.YourMove, GameDevice.Status.Drafting, is GameDevice.Status.Stopped -> true
        else -> false
    }

    /** Whether the viewer may act on the table now (their move, or a decision stop in playback). */
    fun canAct(): Boolean = arrowShown()

    override fun mayAct(): Boolean = canAct()

    /** Whether an own action of the player's is still being worked out off the engine game (the main button's step or
     * declaration, a cast's step: [SharedFlowController.busy], [CastController.busy]), before it reaches it. Set by the
     * table. */
    var working: () -> Boolean = { false }
    /** TRN-063 (owner, 2026-11-06): the board version an own action (a main button press, a cast or answer sent) was
     * made on while its result hasn't arrived; null when none. */
    private var awaiting by mutableStateOf<Long?>(null)

    /** The player's own action is made now ([send], the main button): its result is the next board published. */
    fun ownAction() { awaiting = game()?.observedShown?.version }

    /** The own action made last wasn't taken (nothing will be published for it). */
    fun ownActionDropped() { awaiting = null }

    /**
     * TRN-063: whether an own action of the player's waits for its result: worked out off the engine game ([working]) or
     * made and no newer board published since. [board]: the board the table shows, read so that a reader following
     * snapshot state sees each new one.
     */
    @Suppress("UNUSED_PARAMETER")
    fun ownActionPending(board: TableBoard?): Boolean {
        if (working()) return true
        val made = awaiting ?: return false
        return (game()?.observedShown?.version ?: return false) <= made
    }

    /** Drops the player's open cast or activation (STK-025: nothing of it sent yet); true when there was one. Set by the
     * table's toolkit. */
    var dropInteraction: () -> Boolean = { false }
    /** HIS-107: an Undo tapped while [working]: made once that work is done ([workDone]). */
    private var undoAfterWork = false

    /** Undo (a tap, I-D56 §10, HIS-084): free at once, else the rewind dialog with that target chosen; right after the
     * player's own action, while it is still being worked out or on its way, it waits for it and then takes it back
     * (HIS-107; the dialog opens then when it isn't free, [GameDevice.Note.RequestNeeded]). */
    fun undo(): Boolean {
        // STK-025, HIS-084 (owner playtest 2026-11-05 evening): an interaction's undo point is its start: with a cast or
        // activation open (nothing sent yet) Undo drops it, landing just before it began, where it would after it was made
        if (dropInteraction()) return true
        val g = game() ?: return false
        // Owner problem report 2026-11-05: Attack is worked out off the main thread first; an Undo tapped meanwhile was
        // made before it (taking back what came before, then the attack refused)
        if (working()) { undoAfterWork = true; AppLog.info("engine", "Undo waits for the action being worked out"); return true }
        return own(true, "undo", { g.undo(result = it) }) { u ->
            when (u) {
                is GameDevice.Undo.Free, is GameDevice.Undo.Queued -> { sent(); true }
                is GameDevice.Undo.Request -> {
                    AppLog.info("undo", "Undo dialog opened at ${u.target}: it needs a request (${u.reason})")
                    sent(); rewind = RewindChoice(u.target); true
                }
                is GameDevice.Undo.Unavailable -> {
                    undoShakeReason = undoRefusal(u.reason)
                    AppLog.info("engine", "Undo not taken: ${u.reason} (its shake says: $undoShakeReason)")
                    undoShake++; false
                }
            }
        }
    }

    /** The work [working] watched is done (main thread, after its result was handed on): an Undo tapped meanwhile is made
     * now. */
    fun workDone() { if (undoAfterWork && !working()) { undoAfterWork = false; undo() } }

    /** Holding Undo opens the rewind dialog to pick any earlier point (§10). */
    fun holdUndo() {
        engine?.historyRetry()
        rewind = RewindChoice(game()?.observedShown?.undoTarget)
        AppLog.info("undo", "Undo dialog opened by a hold at ${rewind?.target}, tip ${game()?.observedShown?.tip}")
    }

    /** The other player's name, for the wait's words and the unconfirmed mark's tooltip (set by the table). */
    var opponentName: String = "The other player"

    /** The player's own name, as the table names them from another player's side ([acrossName]). */
    var ownName: String = "The other player"

    /** TRN-172: the name of the player across the table from the side it is drawn from ([seat]). */
    val acrossName: String get() = if (seat == viewer) opponentName else ownName

    /** A wait's own control on the main button (TRN-066, TRN-070): an Assume button, or Cancel for the viewer's own
     * undo request; holding it does [hold] (named [holdName], TRN-017: a Stack wait's Assume is the Resolve chain, another
     * Assume its tap), else says [tooltip]. [refusal]: greyed (TRN-071: assuming would show hidden information), a tap
     * shakes it and holding it says why. [assumption]: an Assume, drawn in the Assume violet (TRN-063, owner 2026-11-10);
     * false for Cancel, the viewer's own action, drawn as the main button's own actions are. */
    class WaitAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tooltip: String? = null,
        val refusal: String? = null, val hold: (() -> Unit)? = null, val holdName: String? = null, val assumption: Boolean = true,
        val run: () -> Unit)

    /** The control the main button shows while the other player must act, or null for none: "Assume resolves" with
     * something on the Stack (STK-028), else "Assume pass" (TRN-070, owner playtest 2026-11-05 evening; owner notes 2026-11-14: nothing to resolve); while their
     * blocks are awaited "Assume no blockers", or "Assume blockers" once blockers are placed on the lanes (CMB-040). */
    fun waitAction(): WaitAction? = waitAction(game()?.observedShown?.status, game()?.observedShown?.engine)

    /** [waitAction] at [status] (TRN-163: where the view comes to rest, [EngineGame.Shown.rest], or the shown status) with the
     * engine state there, [engine]. */
    fun waitAction(status: GameDevice.Status?, engine: arcanum.engine.state.GameState?): WaitAction? {
        val g = game() ?: return null
        val shown = g.observedShown ?: return null
        val state = engine ?: return null
        if (status !is GameDevice.Status.Waiting) return null
        val name = opponentName
        return when (status.offer) {
            // TRN-017 (owner 2026-11-07): holding a Stack wait's Assume is the Resolve chain; holding any other Assume, its tap
            GameDevice.Offer.AssumeResolves -> if (state.stack.isNotEmpty())
                WaitAction("Assume resolves", AssumeIcon,
                    "Assume $name lets it resolve and go on; if they respond when they come back, the game goes back there",
                    hold = { g.holdAssume { pump() } }, holdName = RESOLVE_CHAIN) { g.assume { pump() } }
                else WaitAction("Assume pass", AssumeIcon,
                    "Assume $name lets the game go on; if they act here when they come back, the game goes back there",
                    hold = { g.assume { pump() } }, holdName = "Assume pass") { g.assume { pump() } }
            // TRN-161, HIS-096, HIS-183 (owner, 2026-11-15; its name: 2026-12-29): their opening keep, assumed only by this button
            GameDevice.Offer.AssumeKeep -> WaitAction("Premove turn 1", AssumeIcon,
                "Play your first turn now; $name's mulligans are applied under it, and your turn stays as far as it doesn't depend on their hand",
                hold = { g.assume { pump() } }, holdName = "Premove turn 1") { g.assume { pump() } }
            // CMB-040 (owner, 2026-11-05): the blocks placed on the lanes, assumed only by this button
            GameDevice.Offer.AssumeBlockers -> assuming()?.let { placed ->
                if (placed.blocks.isEmpty()) WaitAction("Assume no blockers", AssumeIcon,
                    "Assume $name doesn't block and go on; if they block when they come back, the game goes back there. " +
                        "${PointerWords.tap()} or drag their creatures onto your attackers to assume blocks instead.",
                    hold = { assumeBlocks(g, placed) }, holdName = "Assume no blockers") { assumeBlocks(g, placed) }
                else WaitAction("Assume blockers", AssumeIcon,
                    "Assume $name blocks as placed on the lanes and go on; if they block differently when they come back, the game goes back there",
                    hold = { assumeBlocks(g, placed) }, holdName = "Assume blockers") { assumeBlocks(g, placed) }
            }
            null -> when {
                status.reason == GameDevice.Wait.Request && shown.request?.by == viewer ->
                    WaitAction("Cancel request", Icons.Outlined.Close, assumption = false) { g.cancelRequest(); pump() }
                // TRN-067, TRN-071 (owner gallery review, 2026-11-06): where assuming their answer would show hidden
                // information (or a random result a branch wouldn't work out again), Assume shows greyed; holding it says why
                status.reason is GameDevice.Wait.HeldBack -> WaitAction(
                    if (state.stack.isNotEmpty()) "Assume resolves" else "Assume pass", AssumeIcon,
                    refusal = "Assuming this would show you ${CastController.heldWords((status.reason as GameDevice.Wait.HeldBack).held)}: wait for $name.") {}
                else -> null
            }
        }
    }

    /** TRN-063, STK-029 (owner playtest 2026-11-12): only a play shown or a combat's hold keeps the device from a step of
     * the player's own it makes by itself: the main button holds nothing meanwhile. */
    fun ownStepHeld(): Boolean = game()?.observedShown?.ownStepHeld == true

    /**
     * TRN-163, TRN-164 (owner 2026-11-19): where the game really is for the player, for what the main button holds: the point the
     * view comes to rest at once what it still waits on is done ([EngineGame.Shown.rest]: playback behind the head) with its
     * status and board, else the shown status on the live board ([live]: the board published, whatever step of it the table
     * still draws), the blocks placed to assume drawn on it (CMB-040). Never the step being animated.
     */
    class Real(val status: GameDevice.Status?, val board: TableBoard, val rest: Boolean,
        /** TRN-119 (owner 2026-12-04): the point is where the device's own steps land ([EngineGame.Shown.landing]). */
        val landing: Boolean = false,
        /** TRN-119, R1: steps the device makes by itself come and where they land can't be foreseen
         * ([EngineGame.Shown.landingUnknown]): the main button shows Skip. */
        val unknown: Boolean = false,
        /** DE-2: a reveal panel opens on the way to the point ([EngineGame.Rest.revealOnWay]): the main button shows Skip. */
        val revealOnWay: Boolean = false)

    /** [Real] now; [live]: the board the table draws (taken when no live board of its play is published). TRN-119 (owner
     * 2026-12-04): while the device is about to make steps of its own, where they land. */
    fun real(live: TableBoard): Real {
        val published = game()?.observedShown ?: return Real(status(), live, false)
        val landing = published.landing
        if (landing != null) return Real(landing.status, landing.board, true, landing = true, revealOnWay = landing.revealOnWay)
        val rest = published.rest
        if (published.landingUnknown) return Real(rest?.status ?: published.status, rest?.board ?: live, true, unknown = true,
            revealOnWay = rest?.revealOnWay == true)
        if (rest != null) return Real(rest.status, rest.board, true, revealOnWay = rest.revealOnWay)
        // The table's live board (the one published: the screen's state, whatever step of it the table still draws)
        val board = shown()?.takeIf { it.playId == live.playId } ?: live
        return Real(published.status, assuming()?.board(board) ?: board, false)
    }

    /** TRN-165: whether the view still waits on something a press of the main button skips first: the table's own animations
     * ([viewBusy], set by the table: the board's steps, a Stack entry's arrows), the device's view holds (a play shown, a combat's
     * hold) or playback behind its rest point (the catch-up's pause included). */
    fun skipNeeded(): Boolean = viewBusy() || deviceSkip()

    private fun deviceSkip(): Boolean = game()?.observedShown?.let {
        it.rest != null || it.moments.isNotEmpty() || it.landing != null || it.landingUnknown } == true

    /** TRN-165: the table's own animations still playing (set by the table). */
    var viewBusy: () -> Boolean = { false }
    /** TRN-165: ends the table's own animations at once, [why] for the log: the board's steps jump to the last, a Stack entry's
     * arrows end, the next scene is drawn without moving (set by the table). */
    var skipView: (why: String) -> Unit = {}

    /** TRN-165: a press of the main button waiting for the board after its skip ([EngineGame.skipToRest]): made once that board
     * ([version]) is drawn, when the button still says [label] there; [hold]: its hold. */
    class PendingPress(val label: String, val hold: Boolean, val version: Long,
        /** TRN-119: pressed where the device's own steps were foreseen to land (not made there: logged as a wrong guess). */
        val landing: Boolean = false)

    /** TRN-165: the press waiting for its skip's board (the main button acts on it, [QuickActionStrip]). */
    var pendingPress by mutableStateOf<PendingPress?>(null)

    /**
     * TRN-165 (owner 2026-11-19): a tap ([hold] false) or hold of the main button saying [label] while the view still waits on
     * something ([skipNeeded]): what plays on the table ends at once ([skipView]) and, when the device's view holds or playback
     * stand between, the device shows everything up to where the view comes to rest ([EngineGame.skipToRest]); the press is then
     * made on that board ([pendingPress]). True when the press waits for that board; false when it is made now (nothing waits,
     * or only the table's own animations did).
     */
    fun skipFirst(label: String, hold: Boolean): Boolean {
        if (!skipNeeded()) return false
        val g = game() ?: return false
        val shown = g.observedShown
        val device = deviceSkip()
        val landing = shown?.landing != null
        AppLog.info("game", "Main button ${if (hold) "hold" else "tap"} \"$label\" while the view still plays: skipped first " +
            "(the table's animations ${viewBusy()}, view holds ${shown?.moments?.size ?: 0}, rest ahead ${shown?.rest != null}, " +
            "landing ${if (landing) "foreseen" else if (shown?.landingUnknown == true) "unknown" else "none"}, " +
            "status ${shown?.status?.let { it::class.simpleName }})" + when {
                !device -> "; made now"
                label == SKIP_LABEL -> "; it stops where the player acts next"
                landing -> "; deferred until the phone's own steps are made, then made where they land if the button still says the same"
                else -> "; made once the device shows where the view rests"
            })
        skipView("the main button's \"$label\"")
        if (!device) return false
        pendingPress = null
        g.skipToRest(label) { version -> checkHiddenReveal("after the skip"); pendingPress = PendingPress(label, hold, version, landing); pump() }
        return true
    }

    /** TRN-004 (owner playtest 2026-11-12): the quiet status in the main button's place while the game waits for the other
     * player ([quietWaitText]), or null. */
    fun quietWait(status: GameDevice.Status? = status()): String? = (status as? GameDevice.Status.Waiting)?.let { quietWaitText(it.reason, opponentName) }

    /** The wait of [othersChoice], or null: the other player is choosing, declaring blockers or deciding on a mulligan. */
    private fun choiceWait(): GameDevice.Wait? = (status() as? GameDevice.Status.Waiting)?.reason
        ?.takeIf { it is GameDevice.Wait.Choosing || it == GameDevice.Wait.Blockers || it == GameDevice.Wait.YourBlocks || it == GameDevice.Wait.Keep }

    override fun othersChoice(): Boolean = choiceWait() != null

    /** HIS-075: the event text's status while the other player makes a choice, in the wait's words (TRN-066: "Bob is
     * choosing · Ember Divination", "Bob is deciding on a mulligan"), or null when the game doesn't wait for one. */
    fun choosingText(play: TableBoard): String? = choiceWait()?.let { waitingText(it, play, opponentName) }

    /** The wait band's words while the other player must act (TRN-066), or null. */
    fun waitingLine(play: TableBoard): String? {
        val shown = game()?.observedShown ?: return null
        val status = shown.status as? GameDevice.Status.Waiting ?: return null
        // TRN-066 (owner, 2026-11-09): "Waiting for Bob" says where Bob is when he is behind (the player went ahead on assumptions)
        if (status.reason == GameDevice.Wait.TheirTurn) shown.opponentAt?.let { return behindText(it, viewer, opponentName) }
        return waitingText(status.reason, play, opponentName)
    }

    /** TRN-173: the violet band's words while the player decides for another one, by their name ([names]), or null. */
    fun controlLine(names: Map<String, String>): String? {
        val shown = game()?.observedShown?.takeIf { it.status !is GameDevice.Status.Over } ?: return null
        fun name(id: String) = names[id] ?: opponentName
        shown.engine.control?.takeIf { it.controller.value == viewer }?.let {
            return "You control ${name(it.player.value)}'s ${if (it.combatOnly) "combat" else "turn"}" }
        return seat.takeIf { it != viewer }?.let { "You choose ${name(it)}'s blocks" }
    }
}

/** TRN-063 (owner, 2026-11-10): the icon of every Assume on the main button, the Assume setting's own (TRN-059). */
val AssumeIcon = Icons.Outlined.FastForward

/** TRN-063 (owner, 2026-11-10): whether the main button draws [action] in the Assume violet: an Assume that can act now (a
 * greyed one stays greyed; Cancel is the viewer's own action, drawn as the others). */
/**
 * HIS-110 (review of E9UCDK): of the reveal keys a table's OK dismissed ([GameDevice.Reveal.key], "event#index"), those to forget:
 * their event is no longer on the shown line [onLine] (taken back), and the device doesn't hold that reveal now ([held]: a game
 * loaded at its event keeps it off the line).
 */
internal fun forgottenReveals(dismissed: List<String>, onLine: Set<String>, held: String?): List<String> =
    dismissed.filter { key -> key != held && key.substringBeforeLast('#') !in onLine }

fun assumeLook(action: EngineTableRoutes.WaitAction): Boolean = action.assumption && action.refusal == null

/**
 * The wait's control on the main button (TRN-066, TRN-070, MTG Arena-like): the same shape and size; an Assume filled with
 * the Assume violet, white words and its own icon ([AssumeIcon]), so an assumption reads apart from your own actions at a
 * glance (TRN-063, owner 2026-11-10); Cancel request in the own actions' look; holding it says what it does.
 */
@Composable
fun EngineWaitArrow(action: EngineTableRoutes.WaitAction, modifier: Modifier) {
    // TRN-071: a refused Assume is greyed; a tap shakes it, holding it says why
    var shakes by remember { mutableIntStateOf(0) }
    val refused = action.refusal != null
    val assume = assumeLook(action)
    val fill = if (assume) AutomatumViolet else Color.White
    ActionSquare(action.label, "", true, modifier.shaken(shakes, action.refusal, "wait action").shadow(3.dp, AdvanceArrowShape)
        .background(fill, AdvanceArrowShape)
        .border(1.dp, if (assume) AutomatumViolet else AutomatumStepOutline, AdvanceArrowShape).clip(AdvanceArrowShape)
        .testTag("engine-wait-action").semantics { if (refused) disabled(); stateDescription = if (assume) "Assumption" else "" },
        fill = fill, ink = when { refused -> AutomatumStepInk.copy(alpha = .38f); assume -> Color.White; else -> AutomatumStepInk },
        compactContent = true,
        gestureKey = action.label to action.refusal, tooltip = action.refusal ?: action.tooltip,
        // TRN-017: a greyed one only says why
        holdName = action.holdName.takeIf { !refused && action.hold != null }, onHold = action.hold.takeIf { !refused },
        keys = LocalTableHotkeys.current?.main,
        icon = { MainButtonContent(icon = { Icon(action.icon, null, Modifier.size(20.dp), tint = LocalContentColor.current) },
            label = action.label) }, onClick = { if (refused) shakes++ else action.run() })
}

val LocalEngineRoutes = staticCompositionLocalOf<EngineTableRoutes?> { null }

/** The note for a refusal of the player's own action (SYS-012: never dropped silently), or null when it shakes instead
 * (any other refusal: what it was made on, or the main button, [TableToolkitController.refusedShake]). */
fun refusedText(reason: String): String? = GameDevice.heldOf(reason)?.let(CastController::waitToCatchUp) ?: when (reason) {
    "stale", "newLine" -> NOT_TAKEN
    GameDevice.DRAFT_DROPPED -> NOT_TAKEN
    else -> null
}

/**
 * TBL-118, HIS-089 (owner 2026-11-19): why an Undo can't do anything ([GameDevice.Undo.Unavailable.reason]), in plain words for
 * its shake's bubble; a reason without words of its own is a fault ([refusalReason]).
 */
fun undoRefusal(reason: String): String = when (reason) {
    "nothing" -> "Nothing to undo yet."
    "final" -> "The game is over: nothing more can be undone."
    "playback" -> "Catch up first: watch the moves up to the newest one."
    GameDevice.REWIND_REQUESTED -> "An undo request is open: wait for the answer."
    "sending", "drafting" -> "Your last move is still on its way: try again in a moment."
    "stale" -> "The game moved on: try again."
    else -> refusalReason(null, "undo: $reason")
}

/**
 * TBL-118, SYS-139 (owner 2026-11-19): the bubble of a refusal of the player's own action that shakes ([refusedText] has no
 * note for it): an open undo request says so; any other reason is the engine's or the server's, which has no plain words
 * (the device took the action as allowed): the catch-all, reported as a fault ([Faults.placeholder]) with the reason.
 */
fun refusedShakeText(reason: String): String = when (reason) {
    GameDevice.REWIND_REQUESTED -> "An undo request is open: wait for the answer."
    else -> org.asyncttwiz.protocol.Faults.placeholder("Refusal", "own action refused without plain words", REFUSED_NOW,
        mapOf("reason" to reason))
}

/**
 * TBL-118, SYS-139 (owner problem report FRY44N, 2026-12-12): what a refused step of a choice the table runs (a block, a pick)
 * says: waiting to catch up, the game having moved on ([refusedText]), an open undo request, or the catch-all reported as a
 * fault ([refusedShakeText]), never a bare "not allowed".
 */
fun flowRefusalText(reason: String): String = GameDevice.heldOf(reason)?.let(CastController::waitToCatchUp)
    ?: refusedText(reason) ?: refusedShakeText(reason)

/** SYS-139: the catch-all of a refusal of the player's own action the device took as allowed. */
const val REFUSED_NOW = "The game didn't allow that now."

/** The record of a refusal shown by a shake ([LocalShownTexts]: nothing in the app hears it; the e2e phones do). */
const val REFUSAL_SHAKEN = "Refusal shaken:"

/** A player's own action the game moved on from before it reached the server (SYS-012). */
const val NOT_TAKEN = "That wasn't taken: the game moved on first. The table shows where it is now."

/** TRN-004 (owner playtest 2026-11-12): the quiet status in the main button's place while the game waits for [opponent]
 * and the button holds nothing, in plain words; null where nobody else is waited on (your own events on their way, an undo
 * request or a result suggestion, answered in their own dialogs). */
fun quietWaitText(wait: GameDevice.Wait, opponent: String): String? = when (wait) {
    is GameDevice.Wait.Respond, is GameDevice.Wait.MayAct, is GameDevice.Wait.HeldBack -> "$opponent's answer…"
    GameDevice.Wait.Blockers -> "$opponent is blocking…"
    GameDevice.Wait.YourBlocks -> "$opponent is choosing…"
    GameDevice.Wait.Keep -> "$opponent's mulligan…"
    is GameDevice.Wait.Choosing -> "$opponent is choosing…"
    GameDevice.Wait.TheirTurn, is GameDevice.Wait.Controlled -> "$opponent's move…"
    GameDevice.Wait.Sending, GameDevice.Wait.Request, GameDevice.Wait.Suggestion -> null
}

/** The waiting bar's words (§14) for [wait]. */
fun waitingText(wait: GameDevice.Wait, play: TableBoard, opponent: String): String? = when (wait) {
    is GameDevice.Wait.Respond -> "$opponent may respond to ${engineName(play, wait.to) ?: "your spell"}"
    is GameDevice.Wait.MayAct -> "$opponent may act · ${org.asyncttwiz.automatum.EngineProjection.position(wait.step).label}"
    GameDevice.Wait.Blockers -> "$opponent is declaring blockers"
    GameDevice.Wait.YourBlocks -> "$opponent is choosing your blocks"
    GameDevice.Wait.Keep -> "$opponent is deciding on a mulligan"
    is GameDevice.Wait.Choosing -> "$opponent is choosing" + (wait.source?.let { engineName(play, it) }?.let { " · $it" } ?: "")
    GameDevice.Wait.TheirTurn -> "Waiting for $opponent"
    is GameDevice.Wait.Controlled -> "$opponent controls your ${if (wait.combat) "combat" else "turn"}"
    is GameDevice.Wait.HeldBack -> "Waiting for $opponent · going on would show you ${CastController.heldWords(wait.held)}"
    GameDevice.Wait.Request -> "Waiting for the undo request to be answered"
    GameDevice.Wait.Suggestion -> "Waiting for an answer to the suggested result"
    GameDevice.Wait.Sending -> null
}

/** TRN-066 (owner, 2026-11-09): where the other player [opponent] is when they are behind [viewer]: "Bob is at turn 5 · their
 * combat" (a combat step as "combat", any other step by its name; "your" in the viewer's own turn). */
fun behindText(at: GameDevice.OpponentAt, viewer: String, opponent: String): String {
    val whose = if (at.active.value == viewer) "your" else "their"
    val position = org.asyncttwiz.automatum.EngineProjection.position(at.step)
    val step = if (position.phase == "COMBAT") "combat" else position.label.lowercase()
    return "$opponent is at turn ${at.turn} · $whose $step"
}

/** The name of engine object [id] as the board's viewer may see it, or null; an ability on the Stack is named as its
 * source's ability ("Ember Herald's ability", STK-046), a copy of a spell as its spell. */
private fun engineName(play: TableBoard, id: ObjectId): String? {
    val item = (id as? ObjectId.StackItem)?.let { play.engine?.state?.stackItems?.get(it) }
    // D7: a copy by what it copies ("copy of Storm Spark", "copy of Bre of Clan Stoutarm's triggered ability")
    if (item != null && (item.copyOf != null || item.kind is StackItemKind.SpellCopy)) play.engine?.state?.let { state ->
        return org.asyncttwiz.automatum.ShownNames.of(state, item) { it?.let { s -> sourceName(play, s) } } }
    val ability = item != null && (item.kind is StackItemKind.Activated || item.kind is StackItemKind.Triggered)
    // STK-022 (owner playtest 2026-12-14): an ability the rules give a player, with no source, by its rule's name ("Speed's
    // ability"), never "your spell"
    val name = sourceName(play, id) ?: item?.let { org.asyncttwiz.automatum.StackAbilityText.ruleName(it) }
    return name?.let { if (ability) "$it's ability" else it }
}

/** The name of engine object [id] (a Stack item's source) as the board's viewer may see it, or null. */
private fun sourceName(play: TableBoard, id: ObjectId): String? {
    val view = play.engine ?: return null
    val state = view.state
    val obj = when (id) {
        is ObjectId.Card -> state.objects[id]
        is ObjectId.StackItem -> state.stackItems[id]?.source?.let { state.objects[it] }
    }
    if (obj != null) return if (!view.visible(obj.id) || obj.faceDown) "a card" else obj.shownFace?.name
    return state.stackItems[id]?.snapshots?.firstOrNull()?.characteristics?.name
}

/** The response mode's name and what it means (§2), for the toggle and the response mode dialog. */
fun ResponseMode.label(): String = when (this) {
    ResponseMode.FullControl -> "Control"
    ResponseMode.Normal -> "Normal"
    ResponseMode.AutoSkip -> "Quick"
}

/** TRN-059: the colour the response mode's cell fills with, by how much control you keep. */
fun ResponseMode.color(): Color = when (this) {
    ResponseMode.FullControl -> ControlBlue
    ResponseMode.Normal -> AutomatumViolet
    ResponseMode.AutoSkip -> QuickAmber
}

/** TRN-059: the colour the Assume resolves cell fills with, by how much control you keep: Never as Control, Normal as
 * Normal, No mana (Normal going on where they can't respond, as Quick) as Quick, and Always its own red-orange. */
fun AssumeResolves.color(): Color = when (this) {
    AssumeResolves.Never -> ControlBlue
    AssumeResolves.Normal -> AutomatumViolet
    AssumeResolves.WhenNoMana -> QuickAmber
    AssumeResolves.Always -> AssumeAlwaysRed
}

fun ResponseMode.meaning(): String = when (this) {
    ResponseMode.FullControl -> "Stop wherever you get priority, also after your own spells."
    ResponseMode.Normal -> "Stop in your main phases and where the other player's spell, attack, blocks or end step lets you respond."
    ResponseMode.AutoSkip -> "As Normal, but go on by itself where you can't respond, and answer questions with only one answer."
}

private val MODES: List<ResponseMode> get() = ResponseMode.order

/** "Assume resolves" (HIS-096): the choice's name, its short form for the quick action, and what it means. */
fun AssumeResolves.label(): String = when (this) {
    AssumeResolves.Never -> "Never"
    AssumeResolves.Normal -> "Normal"
    AssumeResolves.WhenNoMana -> "When they have no mana"
    AssumeResolves.Always -> "Always"
}

fun AssumeResolves.short(): String = when (this) {
    AssumeResolves.Never -> "Never"
    AssumeResolves.Normal -> "Normal"
    AssumeResolves.WhenNoMana -> "No mana"
    AssumeResolves.Always -> "Always"
}

fun AssumeResolves.meaning(): String = when (this) {
    AssumeResolves.Never -> "Wait wherever the other player gets priority, with Assume on the main button, as Control stops."
    AssumeResolves.Normal -> "Go on at once where Normal mode would, and at their pause in your end step and right after your " +
        "attack; wait with Assume where Normal mode stops. After something they did, their own mode decides."
    AssumeResolves.WhenNoMana -> "As Normal, and also go on at once at their pauses while the table shows them no untapped mana " +
        "source, no mana in their pool and no ability they could activate."
    AssumeResolves.Always -> "Go on at once wherever the other player gets priority after something you did, assuming they let " +
        "things resolve; they can still respond later. After something they did, their own mode decides."
}

/**
 * The quick-actions row's toggles on engine state (I-D56 §14, TRN-059): in live play the response mode (a tap goes to
 * the next of Control, Normal and Quick), "Assume resolves" (a tap goes to the next of Never, Normal, When they have no
 * mana and Always) and "Autotap mana"; in catch-up playback (HIS-095) the same three, Assume resolves greyed.
 * A new response mode applies from the next point on: the stop the player stands at stays ([GameDevice.settings]).
 */
@Composable
fun RowScope.EngineToggleCells(routes: EngineTableRoutes, enabled: Boolean) {
    val game = routes.engine ?: return
    // Read on every board published: the settings shown are the newest
    val shown = game.observedShown ?: return
    val settings = shown.settings
    // Each change is made where the device is, on its settings as they are then (a second tap before the row is drawn again
    // goes on from the first's; a Remember or a hold key in between is kept)
    fun set(change: SettingsChange) { game.change(change); routes.pump() }
    val autotap = Triple("Autotap mana", "Autotap\nmana", Icons.Outlined.WaterDrop) to
        ({ set(SettingsChange.ToggleAutotap) } to settings.autotap)
    // TRN-059, HIS-095 (owner 2026-11-07, report WDKHSB): catch-up playback's response mode cell is live play's (name,
    // colour, a tap going on to the next mode), so the mode it stops by always shows
    val mode = Triple("Response mode", "${shown.mode.label()}\n(mode)", Icons.Outlined.Tune) to
        ({ set(SettingsChange.NextMode) } to null)
    // TRN-059 (owner playtest 2026-11-12, the always-show rule): the three cells always show in the same places; in catch-up
    // playback, where the device assumes nothing, Assume resolves stays greyed (a tap shakes it, holding it says why)
    val assumeIdle = shown.behind
    // STK-277 (owner, 2026-12-24): while a macro is recorded the cell shows Control, and a tap shakes it (holding it says why)
    val modeLocked = shown.modeHeld
    val cells = listOf(
        mode,
        // TRN-059: a tap goes on to the next of Never, Normal, When they have no mana and Always
        Triple("Assume resolves setting", "Assume:\n${settings.assume.short()}", Icons.Outlined.FastForward) to
            ({ set(SettingsChange.NextAssume) } to null),
        autotap)
    for ((what, action) in cells) key(what.first) {
        val (name, label, icon) = what
        val (toggle, on) = action
        val choice = name == "Assume resolves setting"
        val greyed = choice && assumeIdle
        // TRN-059 (owner playtest 2026-11-06): the mode and Assume cells always fill in their choice's colour; the
        // toggles fill violet when on
        val fillColor = when {
            name == "Response mode" -> shown.mode.color()
            choice -> settings.assume.color()
            else -> AutomatumViolet
        }
        val filled = (on == true || on == null) && !greyed
        val tooltip = when (name) {
            "Response mode" -> "Response mode: ${shown.mode.label()}. ${shown.mode.meaning()} ${PointerWords.tap()} for the next mode; it applies from the next point on."
            "Assume resolves setting" -> "Assume resolves: ${settings.assume.label()}. ${settings.assume.meaning()} ${PointerWords.tap()} for the next choice."
            else -> "Autotap mana sources: casting pays by itself, with mana in your pool first"
        }
        val locked = name == "Response mode" && modeLocked
        val control = MenuControl(name, enabled && !greyed && !locked, selected = on == true, color = fillColor,
            refused = if (greyed) assumeIdleReason(settings.assume) else if (locked) recordingModeReason(settings.mode, here = shown.recording) else null) { toggle() }
        RingPress(control, Modifier.weight(1f).height(48.dp).semantics {
                stateDescription = if (choice) settings.assume.label() else if (on == null) shown.mode.label() else if (filled) "On" else "Off" },
            fillColor, fill = if (filled) fillColor else Color.White, role = if (on == null) Role.Button else Role.Switch,
            tooltip = tooltip) {
            val ink = (if (filled) Color.White else MenuInk).let { it.copy(alpha = if (enabled && !greyed) 1f else .45f) }
            Column(Modifier.fillMaxSize().padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(icon, null, Modifier.size(16.dp), tint = ink)
                    if (on != null) Icon(if (filled) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null,
                        Modifier.size(13.dp), tint = ink)
                }
                Text(if (on == null && !choice) shown.mode.label() else label, color = ink, fontSize = 11.sp, lineHeight = 12.sp, letterSpacing = 0.sp,
                    maxLines = 2, textAlign = TextAlign.Center, fontWeight = if (filled) FontWeight.Bold else FontWeight.Medium,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** WEB-031 (M): the next response mode (Control, Normal, Quick), as a tap on the quick actions' mode cell does; false without
 * a game shown, and while a macro is recorded (Control then, STK-277). */
fun EngineTableRoutes.nextResponseMode(): Boolean {
    val game = engine ?: return false
    val shown = game.observedShown ?: return false
    val settings = shown.settings
    if (shown.modeHeld) {
        AppLog.info("game", "Response mode by its hotkey: stays Control while a macro is ${if (shown.recording) "recorded" else "gone on with on another device"} (set: ${settings.mode.label()})")
        return false
    }
    val next = MODES[(MODES.indexOf(settings.mode) + 1) % MODES.size]
    AppLog.info("game", "Response mode by its hotkey: ${settings.mode.label()} -> ${next.label()}")
    game.change(SettingsChange.NextMode); pump()
    return true
}

/**
 * WEB-031 (owner playtest 2026-11-15: "hold control to stay in control mode until you release it, returning to your current
 * mode"): while the hold key is held the response mode is Control, as the quick actions' mode cell then shows: the mode it
 * had before (kept by [HoldKey]; null when it already was Control, so its release changes nothing).
 */
fun EngineTableRoutes.holdControl(key: String): ResponseMode? {
    val game = engine ?: return null
    val shown = game.observedShown ?: return null
    val settings = shown.settings
    if (shown.mode == ResponseMode.FullControl) {
        AppLog.info("game", "Response mode held in Control by $key: already Control")
        return null
    }
    AppLog.info("game", "Response mode held in Control by $key: ${settings.mode.label()} -> Control until it is released")
    game.change(SettingsChange.Mode(ResponseMode.FullControl)); pump()
    return settings.mode
}

/** WEB-031: the hold key let go ([why]): the response mode goes back to [previous], unless it was changed meanwhile. */
fun EngineTableRoutes.releaseControl(previous: ResponseMode, why: String) {
    val game = engine ?: return
    val settings = game.observedShown?.settings ?: return
    if (settings.mode != ResponseMode.FullControl) {
        AppLog.info("game", "Response mode hold ended ($why): changed meanwhile to ${settings.mode.label()}, kept")
        return
    }
    AppLog.info("game", "Response mode hold ended ($why): Control -> ${previous.label()}")
    // Only while still Control on the device (a change made meanwhile is kept)
    game.change(SettingsChange.Mode(previous, onlyFrom = ResponseMode.FullControl)); pump()
}

/** STK-277: what holding the response mode's cell says while it is Control for a macro, recorded [here] or gone on with on another device of the player's; [set]: their own mode. */
fun recordingModeReason(set: ResponseMode, here: Boolean = true): String {
    val until = if (here) "once the recording ends." else "after your next action here."
    return "Response mode: Control " + (if (here) "while you record a macro, so every pass and choice is yours to make. "
        else "while you record or repeat a macro on another device, or did so before the app was closed. ") +
        if (set == ResponseMode.FullControl) "You can change it $until" else "It is ${set.label()} again $until"
}

/** TRN-059: what holding the greyed Assume resolves cell says in catch-up playback, where the device assumes nothing. */
fun assumeIdleReason(assume: AssumeResolves): String = "Assume resolves: ${assume.label()}. Not used while you catch up on " +
    "moves already made; it works again once you're caught up."

/**
 * The async play panels of a game on engine state (I-D56 §14), docked above the hand like every Automatum panel: the
 * waiting bar with its Assume button, the Assume blockers screen, the decision-stop line, the
 * result line, the assumer's indicator, the notes, and the undo dialogs.
 */
@Composable
fun EngineAsyncHost(toolkit: TableToolkitController, routes: EngineTableRoutes, play: TableBoard, scene: TableScene?,
    names: Map<String, String>, presence: ReceivedPresence?, summary: GameSummary, peekScroll: androidx.compose.foundation.ScrollState? = null,
    peekSwipe: InspectSwipe? = null) {
    val game = routes.engine ?: return
    // HIS-112, HIS-113: every board published composes this again (a play shown or reveal it brings begins at once, even when
    // the table's board stayed the same one)
    val shown = game.observedShown ?: return
    val status = shown.status
    val opponent = org.asyncttwiz.automatum.PlayerNames.of(names, shown.opponent.value, "The other player", "EngineTable")
    // Timeline mode (HIS-004) shows an earlier board, view-only: no async panels over it, only an incoming request
    val reviewing = routes.review != null
    // TRN-066, TRN-068: the wait is the band under the other player's hand (TableRuntimeHooks.waitingLine) with its Assume or
    // Cancel in the step arrow's place, and the unconfirmed mark sits at the arrow's corner (QuickActionStrip): nothing
    // here covers the board (CMB-040: assumed blocks are placed on the lanes)
    // HIS-095 (owner playtest 2026-11-04 #1): a stop at the other player's assumption about you looks like any point
    // where you may act: no words over the board say it was assumed
    // HIS-110: a reveal, the other player's or your own, stops the view until dismissed, before anything else docked above the hand
    // (owner, 2026-11-12) OK closes it at once on this phone, before the engine thread has published the dismissal
    val reveal = routes.openReveal().takeIf { !reviewing }
    // HIS-110 (problem report E9UCDK): a panel closed here never leaves the device holding playback behind it
    LaunchedEffect(shown) { routes.checkHiddenReveal("board ${shown.version}") }
    if (reveal != null) AboveHand(handRow(scene, routes.seat), PromptPlace.Choice) {
        // HIS-110: named by who revealed (Bob, when Alice's spell makes him reveal his hand), as the card's text has it
        RevealPanel(play, routes.seat, reveal, if (reveal.by.value == routes.viewer) "You" else names[reveal.by.value] ?: opponent,
            (reveal.left?.owner ?: reveal.exiled?.owner ?: reveal.looked?.owner)?.let { names[it.value] } ?: opponent,
            // STK-244: the chooser of a choice's panel, by name
            reveal.choice?.chooser?.let { if (it.value == routes.viewer) "You" else names[it.value] ?: opponent } ?: opponent, names) {
            AppLog.info("game", "Reveal OK pressed: ${reveal.by.value.take(8)} revealed ${reveal.cards.map { it.value }} in ${reveal.event}, " +
                "panel ${reveal.index + 1} of the event" + (reveal.choice?.let { c -> ", a choice's panel (${c.chooser.value.take(8)}'s, ${c.how}, " +
                "chosen ${c.chosen?.map { it.value } ?: "not yet"}): OK only acknowledges it" } ?: "") + "; the panel closes at once")
            routes.dismissReveal(reveal)
        }
    }
    // HIS-112: the other player's play (or a trigger of the viewer's own) large in the middle of the table for the
    // "Show plays and combat" time, then to the Stack; the view holds meanwhile. Timeline mode ends it
    val playbackPreferences = rememberHistoryPlaybackPreferences(routes.viewer)
    val showMillis by playbackPreferences.showPlaysState()
    LaunchedEffect(game, showMillis > 0) { game.showPlays(showMillis > 0) }
    // HIS-112 (owner playtest 2026-11-11): the next play shows the moment the one before lands, not once the device's
    // dismissal of that one is back from the engine thread: the plays this table ended are passed over until the device's
    // list drops them (the Stack animation keeps them: their entries show on the board from their landing on)
    val stackAnimation = routes.stackAnimation
    // HIS-112 (owner 2026-11-12): the plays put on the Stack in one go show together: they fly in, then show from the pile's top,
    // the first put on the Stack first (HIS-134, owner, 2026-12-29); the pile stays the same one until its last has landed
    val open = playShowGroup(shown.moments, stackAnimation.ended)
    val pile = remember(game) { PlayShowPile() }
    val shows = pile.of(open)
    val show = shows.firstOrNull()
    val showPace = remember(game) { PlayShowPace() }
    if ((show != null || shown.combatHold != null) && reviewing) LaunchedEffect(show, shown.combatHold) { game.dismissShows(); routes.pump() }
    // TRN-074: a play and the turn banner never overlap: one follows the other
    if (show != null && !reviewing && scene != null && !routes.banners.holdsPlays) key(show) {
        val peekHeight = holdPreviewScreenHeight()
        // Made from the board with their entries on it (the table's board has them off until they land)
        val unhiddenPlay = LocalUnhiddenPlay.current ?: play
        val livePlay = LocalLivePlay.current ?: unhiddenPlay
        PlayShowOverlay(unhiddenPlay, scene, routes.seat, shows, names, showMillis, routes.viewPause,
            pace = showPace, open = { it in open }, ready = { routes.showReady() }, after = { livePlay },
            // TBL-104, TBL-131: holding it inspects it as holding the Stack's entry does: scrolled and pinned by the same finger;
            // a special action its card (HIS-112, owner 2026-11-20: it has no Stack entry)
            inspect = { held, holding ->
                if (holding) {
                    peekScroll?.let { it.dispatchRawDelta(-it.value.toFloat()) }
                    peekSwipe?.begin()
                    toolkit.peek(if (held.kind == GameDevice.PlayKind.Special) held.card?.value else "entry:${held.entry}")
                } else if (peekSwipe?.released() != true) toolkit.peek(null)
            },
            moved = { dx, dy, step ->
                if (peekSwipe?.moved(dx, dy) != true) peekScroll?.holdPreviewScroll(step, peekHeight)
            }) { ended -> stackAnimation.land(ended); game.dismissShow(ended); routes.pump() }
    }
    // TRN-065 (owner, prod 0.2.0: a player left the table after a concession): whether the result's dialog shows at this table
    // and why not, on every change once the game is over
    val endDialog = (status as? GameDevice.Status.Over)?.let { over ->
        when { reviewing -> "hidden: the timeline is open"; reveal != null -> "hidden: a reveal first"
            over.final && over.ownOk -> "gone: this player's OK was the last"; else -> "shown" } +
            " (final ${over.final}, own OK ${over.ownOk}, ended by ${over.endedBy?.value?.take(8)}, ${over.ending})"
    }
    val endDialogSeen = remember(game) { mutableStateOf<String?>(null) }
    LaunchedEffect(endDialog) {
        if (endDialog != null || endDialogSeen.value != null) AppLog.info("game", "Result dialog at the table of " +
            "${routes.viewer.take(8)}: ${endDialog ?: "none, the board shown isn't over (status ${status::class.simpleName})"}")
        endDialogSeen.value = endDialog
    }
    if (!reviewing) when (status) {
        is GameDevice.Status.Playing -> EnginePlayback(routes)
        else -> if (reveal != null) Unit else when (status) {
        // TRN-065 (owner 2026-11-09): the result in a dialog in the middle of the screen until both OKs stand: the player whose
        // own action made it final (a concession, an accepted suggestion) has given theirs with it and waits for the other's
        // here, with no button (nothing to take back); both go to the lobby once both OKs stand, as on a result the rules gave
        is GameDevice.Status.Over -> if (!(status.final && status.ownOk)) {
            val won = (status.result as? arcanum.engine.setup.GameResult.Won)?.winner?.value
            val causes = shown.engine.players.mapNotNull { p -> p.loss?.let { org.asyncttwiz.protocol.lossCause(it) }?.let { p.id.value to it } }.toMap()
            // TRN-169 (owner, 2026-12-14): the game that decided a pod game's match says so, before its record is written too
            val match = summary.podMatch?.let { PodBestOfText.result(it, play.playId, won, routes.viewer, names) }
            val text = GameEndText.of(won, status.ending, causes, routes.viewer, names).copy(match = match.orEmpty())
            val ended = status.final && status.endedBy == PlayerId(routes.viewer)
            GameEndDialog(text, if (status.ownOk || ended) "Waiting for $opponent to acknowledge" else null,
                // An open undo request freezes the game (HIS-100): the answer comes first
                enabled = shown.request == null,
                takeBack = if (status.ownOk && !ended) ({
                    AppLog.info("game", "Result OK taken back at the table: ${status.ending}")
                    game.takeBackResult { routes.pump() }
                }) else null,
                ok = if (ended) null else ({
                    AppLog.info("game", "Result OK pressed at the table: ${status.ending}, final ${status.final}")
                    if (status.final) { routes.acknowledgeResult(); routes.pump() } else game.confirmResult { routes.pump() }
                }))
        }
        GameDevice.Status.Reload -> AboveHand(handRow(scene, routes.seat)) { EngineBar("Loading the game again…", "loading line") {} }
        else -> {}
        }
    }
    // Incoming undo request (§10): Accept / Deny; the game is frozen meanwhile. HIS-251: not before the view has caught up to
    // where the other player asked it from (logged by the engine game as it is held back and shown)
    val request = shown.request
    if (request != null && request.by != routes.viewer && !shown.requestHeld) EngineRequestDialog(routes, opponent, summary, names)
    routes.rewind?.let { EngineRewindDialog(routes, it, names, opponent, summary) }
    // Notes (§8, §10): told once
    val recordShown = LocalShownTexts.current
    LaunchedEffect(game.shownVersion) {
        while (game.notes.isNotEmpty()) {
            when (val note = game.notes.removeAt(0)) {
                // HIS-185, SYS-078 (owner, 2026-11-22): a branch shows no note (the centre text says it, HIS-190); what it
                // took back is only logged, naming the first real action of yours taken back (problem report DY6VCM) and the first
                // event of yours with its input (problem report QJL33K: which choice wasn't made again)
                is GameDevice.Note.Branched -> AppLog.info("game", "Branch, shown without a note: " + EngineEventText.branched(
                    names[note.by.value] ?: opponent, note.discarded, note.actions, game.observedShown?.engine, routes.viewer) +
                    " (${note.takenBack.size} events taken back, ${note.actions.size} of them actions of yours; the first of yours " +
                    (note.takenBack.firstOrNull { it.author == routes.viewer }?.let { e ->
                        "${e.id.take(8)}: ${e.engine?.steps?.firstNotNullOfOrNull { it.input } ?: "a table change"}" } ?: "none") + ")")
                // HIS-099, HIS-168 (owner, 2026-11-22): the other player's undo of events you had seen: your board goes back
                // the way it came, with no text at the top (logged by the transition, EngineTableScreen)
                is GameDevice.Note.TakenBack -> {}
                is GameDevice.Note.RequestNeeded -> {
                    AppLog.info("undo", "Undo to ${note.target.take(8)} isn't free (the server refused it, or it waited for an action and " +
                        "isn't free by now): the Undo dialog opens there, asking $opponent (HIS-107)")
                    routes.rewind = EngineTableRoutes.RewindChoice(note.target, refused = true)
                }
                // SYS-012 (owner, 2026-11-08): any other refusal of your own action shakes what it was made on, never a
                // silent snap back (problem report N7FU6Y); the board shows where the game is
                is GameDevice.Note.Refused -> refusedText(note.reason)?.let(routes::tell) ?: run {
                    toolkit.refusedShake((note.on as? arcanum.engine.state.ObjectId.Card)?.card?.value, refusedShakeText(note.reason))
                    recordShown("$REFUSAL_SHAKEN ${note.reason}")
                }
            }
        }
    }
    routes.note?.let { text ->
        RecordShown(text)
        LaunchedEffect(text) { delay(6_000); if (routes.note == text) routes.noteDone() }
        Box(Modifier.fillMaxWidth().padding(top = 56.dp), contentAlignment = Alignment.TopCenter) {
            Surface(shape = RoundedCornerShape(8.dp), color = Color(0xff2f3a37), shadowElevation = 6.dp,
                modifier = Modifier.padding(horizontal = 24.dp).clickable { routes.noteDone() }.testTag("engine-note")) {
                CardText(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White,
                    style = androidx.compose.ui.text.TextStyle(fontSize = 14.sp))
            }
        }
    }
}

/** The one-line panels docked above the hand (the loading line): [text] and [buttons], with the eye at the left
 * that hides and shows it like every Automatum panel (STK-044); [what] names it for the eye. */
@Composable
private fun EngineBar(text: String, what: String, buttons: @Composable RowScope.() -> Unit) {
    var hidden by remember(text) { mutableStateOf(false) }
    Box(Modifier.testTag("engine-bar")) {
        AutomatumDockPanel(text, hidden, { hidden = !hidden }, what, buttons = buttons, resizable = false) {
            Text(text, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp)
        }
    }
}

/** HIS-099: [board] drawn small and view-only: the whole table laid out at a phone's size ([landscape]: turned) and
 * scaled down to [height] (a small table would lay itself out differently); [dim] while a newer one is worked out. */
@Composable
private fun BoardPreview(summary: GameSummary, board: TableBoard, viewer: String, landscape: Boolean = false,
    height: Float = PREVIEW_HEIGHT, dim: Boolean = false) {
    val tableWidth = if (landscape) PREVIEW_TABLE_HEIGHT else PREVIEW_TABLE_WIDTH
    val tableHeight = if (landscape) PREVIEW_TABLE_WIDTH else PREVIEW_TABLE_HEIGHT
    val scale = height / tableHeight
    Box(Modifier.fillMaxWidth().height(height.dp).testTag("undo-board").semantics { contentDescription = "The board it goes back to" },
        contentAlignment = Alignment.TopCenter) {
        Box(Modifier.size((tableWidth * scale).dp, height.dp).clipToBounds()
            .border(1.dp, MenuBorder, RoundedCornerShape(4.dp)).graphicsLayer { alpha = if (dim) .6f else 1f }) {
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(tableWidth.dp, tableHeight.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }) {
                TableSurface(summary, board, viewer, landscape, Modifier.fillMaxSize(), connected = false,
                    runtime = TableRuntimeHooks(liveView = false, controlsConnected = false))
            }
        }
    }
}

private const val PREVIEW_HEIGHT = 300f
/** The Undo dialog's board in landscape: a turned table, as wide as the dialog allows. */
private const val PREVIEW_HEIGHT_LANDSCAPE = 120f
/** The Undo dialog's board on a landscape phone (two columns): about as wide as its left column. */
private const val PREVIEW_HEIGHT_TWO_COLUMNS = 150f
/** The Undo dialog on a landscape phone: two columns, the board and the strip beside the words and the message (HIS-207). */
private const val UNDO_DIALOG_WIDTH_TWO_COLUMNS = 760
/** A landscape screen shorter than this (dp) gets the Undo dialog in two columns. */
private const val UNDO_TWO_COLUMNS_BELOW_DP = 600
private const val PREVIEW_TABLE_WIDTH = 412f
private const val PREVIEW_TABLE_HEIGHT = 892f
/** HIS-099: how long the Undo dialog's choice rests before its board is worked out (dragging through events works out none). */
const val UNDO_PREVIEW_DELAY_MS = 250L
/** HIS-111, HIS-099 (owner 2026-11-07): how close to the oldest event held the timeline's cursor (or the Undo dialog's
 * choice) comes before the next older page of history is asked for. */
const val OLDER_HISTORY_MARGIN = 12

private const val QUICK_PLAYBACK_MS = 120L

/** Stack animation: the longest playback waits for the table to settle on an event that put an entry on the Stack. */
private const val STACK_SETTLE_CAP_MS = 1_000L

/** HIS-021 (§29.3): the playback delay at Card move speed 1×: about a third of the old 1 s default. */
const val PLAYBACK_DELAY_MS = 330L

/** HIS-021 (§29.3): the playback delay at the Card move speed [multiplier] (TBL-038): faster moves, shorter delay. */
fun playbackDelay(multiplier: Float): Long = (PLAYBACK_DELAY_MS / cardMoveMultiplier(multiplier)).toLong()

/**
 * HIS-021 (§27, §29.3, §29.6): how long playback waits after showing [shown] before the next event: nothing after an
 * event that changed nothing you can see ([EnginePlaybackPace.quiet]: only the step indicator moved; with playback's Full
 * control on, [mode], the delay too, except a pass made right after the same player's own action, [previous], HIS-104), a
 * short moment after the other player's staging and early answers, nothing after an event that left an entry it put on the
 * Stack there (Stack animation, owner 2026-11-14: an entry stays on the Stack only as long as its own animation, its move
 * there and its arrows, which the table plays before the next event), else the playback [delay]. Nothing while the board
 * shown is in the [opening] (§29.1: the opening is never played back, its events show at once).
 */
fun playbackWait(shown: GameEvent?, delay: Long, mode: ResponseMode, previous: GameEvent? = null, opening: Boolean = false): Long = when {
    shown == null || opening -> 0L
    EnginePlaybackPace.quiet(shown) -> if (mode == ResponseMode.FullControl && !EnginePlaybackPace.passAfterOwnAction(shown, previous)) delay else 0L
    shown.engine == null && shown.table.all { it is TableChange.AttackDraft || it is TableChange.BlockDraft ||
        it is TableChange.EarlyAnswered } -> QUICK_PLAYBACK_MS
    EnginePlaybackPace.leavesStackEntry(shown) -> 0L
    else -> delay
}

/**
 * Playback (§7, §27, §29): the other player's actions shown one at a time; each event that changes something you can see
 * keeps its animation and the playback delay after it, the others (passes, steps where nothing happened, an empty
 * combat) go by at once unless Control is on.
 */
@Composable
private fun EnginePlayback(routes: EngineTableRoutes) {
    val game = routes.engine ?: return
    val multiplier by rememberCardMovePreferences(routes.viewer).multiplierState()
    // HIS-021, HIS-112 (owner, 2026-11-22: a pause after declaring attacks before the triggers went on): each board published
    // starts playback's next step, read as snapshot state. Keyed on the game's plain version, which nothing observes, the
    // step tried while a play shown or a combat hold held the view never came again once it ended: the table waited for an
    // unrelated message to recompose it
    val version = game.shownVersion
    val woken = remember(game) { longArrayOf(-1L) }
    LaunchedEffect(game, version) {
        val shown = game.observedShown ?: return@LaunchedEffect
        val from = woken[0].also { woken[0] = shown.version }
        // HIS-021 (owner, 2026-11-08): a finger held on the table pauses playback between events; a branch's take-back goes
        // on (HIS-106)
        val pause = routes.viewPause.takeUnless { shown.takingBack }
        // HIS-097: a branch's playback of the other player's new events starts once the rewind back to the branch point
        // has played
        if (shown.takingBack) snapshotFlow { routes.motionBusy() }.first { !it }
        val last = shown.held.lastOrNull()?.takeIf { it.id == shown.localHead }
        // HIS-112, HIS-021: an event whose plays were shown already had its moment: no playback delay after it
        // §29.1: the opening shows at once. A game loaded from before its first event holds that event at the local head; the
        // delay after it (as after an event just played back) held the other player's keep back while the player's own Keep
        // was refused for playback (the backlog's "opening a game from its very first event", e2e OpeningKeepTest)
        val opening = shown.board.engine?.state?.turn?.number == 0
        val wait = if (last != null && last.id == shown.showDone) 0L
            else playbackWait(last, playbackDelay(multiplier), shown.mode, shown.held.getOrNull(shown.held.size - 2), opening)
        val stack = routes.stackAnimation
        if (!shown.takingBack && stack.busy) snapshotFlow { stack.busy }.first { !it }
        if (!shown.takingBack && stack.driven && last != null && EnginePlaybackPace.leavesStackEntry(last)) {
            // Stack animation (owner spec 2026-11-14): an entry put on the Stack stays there only as long as its own animation:
            // its move there (the table settling on the event's board), then its arrows (step 4) below
            val settled = withTimeoutOrNull(STACK_SETTLE_CAP_MS) { snapshotFlow { stack.settledNode == last.id }.first { it } }
            if (settled == null) AppLog.info("game", "Playback: the table didn't settle on ${last.id.take(8)} within $STACK_SETTLE_CAP_MS ms; going on")
        }
        // Stack animation: the next event waits for the top entry's arrows (step 4) to play
        if (!shown.takingBack && stack.busy) snapshotFlow { stack.busy }.first { !it }
        AppLog.info("game", "Playback woken by board v${shown.version} (after v$from): next step after " +
            "${last?.id?.take(8) ?: "no event held"} in $wait ms" + if (pause?.paused == true) ", paused by a finger or Inspect" else "")
        if (pause != null) pause.wait(wait) else if (wait > 0) delay(wait)
        // TBL-150 (playtest Q review): the next event waits for the beat after a resolution shown (a newer board would end it)
        if (!shown.takingBack && stack.beatOwed) {
            AppLog.info("game", "Playback: the next step after ${last?.id?.take(8)} waits for the beat after a resolution")
            snapshotFlow { stack.beatOwed }.first { !it }
        }
        // The callback form (the device may be in the browser's worker; Android answers at once)
        if (game.observedShown?.status is GameDevice.Status.Playing) game.step { event ->
            AppLog.info("game", "Playback step on board v${shown.version}: " +
                (event?.let { "showed ${it.id.take(8)}" } ?: "nothing to show (the device holds; its record says why)"))
            routes.pump()
        }
    }
}

/**
 * HIS-021 (§27, §29.6, owner 2026-11-04): which events playback lets go by at once. An event is quiet when it is only
 * priority passes and declarations of no attackers or no blockers, and what they led to changed nothing you can see: no
 * card moved, tapped, turned or changed, no life, counters or damage, no Stack entry added or resolved, no attacker or
 * block (an empty combat beginning or ending is nothing), no new turn; only the step indicator moves.
 */
object EnginePlaybackPace {
    fun quiet(event: GameEvent): Boolean {
        val part = event.engine ?: return false
        if (event.table.isNotEmpty()) return false
        if (part.steps.any { it.input?.let(::empty) == false }) return false
        return part.changes.none(::visible)
    }

    /**
     * Stack animation (owner spec 2026-11-14; the fixed pause it removes: HIS-021's playback delay held a spell or ability
     * the other player put on the Stack there, small, before the next event could resolve it): whether [event] put an entry
     * on the Stack that is still there after it.
     */
    fun leavesStackEntry(event: GameEvent): Boolean {
        val added = HashSet<ObjectId>()
        for (change in event.engine?.changes.orEmpty()) when (change) {
            is arcanum.engine.change.Change.StackItemAdded -> added += change.item.id
            is arcanum.engine.change.Change.StackItemRemoved -> added -= change.item.id
            else -> {}
        }
        return added.isNotEmpty()
    }

    /**
     * HIS-104 (owner 2026-11-07: a manual resolve is indistinguishable): whether [event] is a player's own pass made right
     * after their own action [previous] (a cast, an activation, not a pass or an assumption), as a player in Control
     * resolving by hand after their cast: a lower mode would have passed by itself inside that action's event, so playback
     * gives it no delay of its own.
     */
    fun passAfterOwnAction(event: GameEvent, previous: GameEvent?): Boolean {
        if (previous == null || event.parentId != previous.id || event.author != previous.author) return false
        if (event.assumed != null || previous.assumed != null) return false
        val acting = previous.engine?.steps?.firstOrNull { it.input != null }?.input ?: return false
        return event.engine?.steps?.firstOrNull { it.input != null }?.input is Input.PassPriority && acting !is Input.PassPriority
    }

    private fun empty(input: Input): Boolean = input is Input.PassPriority ||
        (input is Input.DeclareAttackers && input.attacks.isEmpty()) || (input is Input.DeclareBlockers && input.blocks.isEmpty())

    /** Who attacks whom and who blocks whom: an empty combat (none, or one without attackers) shows nothing. */
    private fun fights(combat: arcanum.engine.state.CombatState?) =
        combat?.attackers.orEmpty().map { it.id to it.target } to combat?.blockers.orEmpty().map { it.id to it.attackers }

    private fun visible(change: arcanum.engine.change.Change): Boolean = when (change) {
        is arcanum.engine.change.Change.ZoneChange, is arcanum.engine.change.Change.Created, is arcanum.engine.change.Change.Removed,
        is arcanum.engine.change.Change.Status, is arcanum.engine.change.Change.Face, is arcanum.engine.change.Change.Counters,
        is arcanum.engine.change.Change.Damage, is arcanum.engine.change.Change.DamageMarked, is arcanum.engine.change.Change.Life,
        is arcanum.engine.change.Change.StackItemAdded, is arcanum.engine.change.Change.StackItemRemoved,
        is arcanum.engine.change.Change.Attached, is arcanum.engine.change.Change.ControlStart,
        is arcanum.engine.change.Change.Lost, is arcanum.engine.change.Change.Shuffle -> true
        is arcanum.engine.change.Change.Combat -> fights(change.before) != fights(change.after)
        is arcanum.engine.change.Change.Step -> change.before.number != change.after.number
        else -> false
    }
}

/** The incoming undo request (§10): the other player's message, what it takes back as far as the viewer has seen, Accept
 * or Deny; never how many actions go. */
@Composable
private fun EngineRequestDialog(routes: EngineTableRoutes, opponent: String, summary: GameSummary, names: Map<String, String>) {
    val game = routes.engine ?: return
    val shownGame = game.observedShown ?: return
    // HIS-111: a point before what the device holds shows once its older history is in (the board is published again).
    // The request's view arrives through a callback (on Android at once, in the same composition)
    val answer = remember(game.shownVersion) {
        AnsweredValue<EngineGame.RequestView?>().also { a ->
            game.requestView(routes.viewer, shownGame.localHead, shownGame.request?.target ?: "", a::set)
        }
    }
    val preview = answer.value
    LaunchedEffect(game.shownVersion, answer.arrived && preview == null) { if (answer.arrived && preview == null) game.loadForRequest() }
    ScreenDialog({}, title = "$opponent asks to undo", actions = {
        DialogCancelButton("Deny", { game.answerRequest(false); routes.pump() }, Modifier.testTag("request-deny"))
        DialogMainButton("Accept", { game.answerRequest(true); routes.pump() }, Modifier.testTag("request-accept"), icon = "ready")
    }) {
        val message = preview?.message.orEmpty()
        if (message.isNotBlank()) Text("“$message”", style = MaterialTheme.typography.bodyLarge)
        val turn = preview?.turn
        Text("The game goes back to " + (turn?.let { if (it.number == 0) "the opening" else "turn ${it.number}, ${org.asyncttwiz.automatum.EngineProjection.position(it.step).label}" } ?: "an earlier point") +
            if (preview?.unseen == true) ", and actions you haven't seen yet are taken back." else ".", style = MaterialTheme.typography.bodyMedium)
        // HIS-099: the board it goes back to, as far as the viewer has seen (their local head's when the target is past it):
        // the table's own drawing laid out at a phone's size and drawn smaller; nothing on it acts
        preview?.board?.let { BoardPreview(summary, it, routes.viewer) }
        // HIS-042 (owner 2026-11-19, playtest N4): the events it takes back touched library cards: the libraries reshuffle
        preview?.let { EngineEventText.reshuffleWarning(it.libraries, routes.viewer, names) }?.let { warning ->
            LaunchedEffect(warning) { AppLog.info("undo", "Undo request dialog says: $warning") }
            Text(warning, Modifier.testTag("undo-reshuffle"), style = MaterialTheme.typography.bodyMedium)
        }
        Text("The game waits until you answer.", style = MaterialTheme.typography.bodySmall)
    }
}

/** One point of the Undo dialog (HIS-099): the timeline [event] ([shown] as the timeline shows it); choosing it goes back
 * to just before it, [target]. */
class UndoPoint(val event: GameEvent, val shown: HistoryTimelineEvent) {
    val target: String get() = requireNotNull(event.parentId)
}

/**
 * The Undo dialog's points (HIS-099): exactly the timeline's events ([timeline], HIS-005: the player's own and the other
 * player's, no passes, HIS-101) on the main line up to the local head, older history loaded included (owner 2026-11-07:
 * back to the game's first event), oldest first; the game's first event (the server's start, nothing before it) is no
 * point.
 */
fun undoPoints(shown: EngineGame.Shown, timeline: List<HistoryTimelineEvent>): List<UndoPoint> {
    val held = HashMap<String, GameEvent>(shown.older.size + shown.held.size)
    shown.older.associateByTo(held) { it.id }
    shown.held.associateByTo(held) { it.id }
    return timeline.mapNotNull { t -> held[t.id]?.takeIf { e -> e.engine?.steps.orEmpty().none { it.input is Input.StartGame } }
        ?.let { UndoPoint(it, t) } }
}

/**
 * The Undo dialog (§10, HIS-099): the board at the chosen point on top (worked out once the choice rests a moment,
 * [UNDO_PREVIEW_DELAY_MS]), under it the timeline's strip of the points with the chosen one in the centre, dragged left
 * and right (or tapped) to choose, and its text; then Undo: done at once when it is free, else, with an optional message,
 * sent to the other player as an undo request ("Ask <name>").
 */
@Composable
private fun EngineRewindDialog(routes: EngineTableRoutes, choice: EngineTableRoutes.RewindChoice, names: Map<String, String>, opponent: String,
    summary: GameSummary) {
    val game = routes.engine ?: return
    // HIS-111: read as snapshot state, so the points follow every board published (older history coming in), not only the
    // dialog's own content
    val published = game.observedShown ?: return
    val timeline = game.timeline.events(game, names)
    val points = remember(published.version, timeline) { undoPoints(published, timeline) }
    // The point opened at: the one just after the default target (HIS-084), else the newest. Until the player chooses
    // one it follows the boards published: a target not among the points yet (the game loading again after an undo shown
    // at once that the server found needs approval, SYS-025; or in older history) is sought, its older history asked
    // for, and Undo waits until it is chosen
    var chosen by remember(choice) { mutableStateOf<String?>(null) }
    val opening = points.lastOrNull { it.target == choice.target }?.event?.id
    val seeking = chosen == null && opening == null && choice.target != null && (published.needsReload || !published.olderComplete)
    LaunchedEffect(seeking, points.size, published.needsReload) { if (seeking && !published.needsReload) game.loadOlder() }
    val point = points.firstOrNull { it.event.id == (chosen ?: opening) } ?: points.lastOrNull()
    val target = point?.target
    var message by remember(choice) { mutableStateOf("") }
    // HIS-099: the board there and whether the other player must approve, worked out once the choice rests (at once when
    // the dialog opens); the last one stays meanwhile, dimmed
    var preview by remember(choice) { mutableStateOf<Pair<String, EngineGame.UndoPreview>?>(null) }
    LaunchedEffect(target, game.shownVersion) {
        val t = target ?: return@LaunchedEffect
        if (preview != null) delay(UNDO_PREVIEW_DELAY_MS)
        // HIS-005: a point whose board needs older history keeps the last board, dimmed, until its page is in (the
        // board is published again then: this runs again)
        // Through a callback (on Android at once, without suspending)
        val next = kotlinx.coroutines.suspendCancellableCoroutine<EngineGame.UndoPreview> { c -> game.undoPreview(t) { c.resume(it) } }
        preview = if (next.loading) t to EngineGame.UndoPreview(preview?.second?.board, null, loading = true) else t to next
    }
    // HIS-099 (owner 2026-11-07: back to the game's first event): a choice near the oldest point held asks for older history
    val chosenIndex = points.indexOf(point)
    LaunchedEffect(chosenIndex, points.size, published.olderComplete) {
        if (point != null && chosenIndex < OLDER_HISTORY_MARGIN && !published.olderComplete) game.loadOlder()
    }
    val current = preview?.takeIf { it.first == target && !it.second.loading }?.second
    val needsRequest = (current ?: preview?.second?.takeIf { !it.loading })?.needsRequest
    val landscape = screenWidthDp() > screenHeightDp()
    // A short landscape screen (a phone turned) lays the dialog out in two columns; a tall one (a desktop window) keeps one
    val twoColumns = landscape && screenHeightDp() < UNDO_TWO_COLUMNS_BELOW_DP
    val boardHeight = if (twoColumns) PREVIEW_HEIGHT_TWO_COLUMNS else if (landscape) PREVIEW_HEIGHT_LANDSCAPE else PREVIEW_HEIGHT
    ScreenDialog({ AppLog.info("undo", "Undo dialog dismissed"); routes.rewind = null }, title = "Undo", actions = {
        DialogCancelButton("Cancel", { AppLog.info("undo", "Undo dialog cancelled" +
            if (choice.refused) " (opened by the refused undo to ${choice.target?.take(8)})" else ""); routes.rewind = null })
        DialogMainButton(if (needsRequest == true) "Ask $opponent" else "Undo", {
            val t = target ?: return@DialogMainButton
            val text = message.trim()
            game.undo(t) { u ->
                if (u is GameDevice.Undo.Request) game.requestUndo(u.target, text)
                routes.rewind = null
                routes.pump()
            }
        }, Modifier.testTag("rewind-confirm"), enabled = target != null && current != null && !seeking && !published.needsReload,
            icon = if (needsRequest == true) "send" else "withdraw")
    }, maxWidth = if (twoColumns) UNDO_DIALOG_WIDTH_TWO_COLUMNS.dp else 380.dp) {
        if (point == null) {
            Text("Nothing to undo yet: your actions are still on their way.", style = MaterialTheme.typography.bodyMedium)
            return@ScreenDialog
        }
        val pictures: @Composable () -> Unit = {
            val board = preview?.second?.board
            if (board != null) BoardPreview(summary, board, routes.viewer, landscape,
                boardHeight, dim = current == null)
            else Box(Modifier.fillMaxWidth().height(boardHeight.dp))
            // HIS-099: the timeline's strip of the points (its icons and separators), the chosen one in the centre
            HistoryTimeline(points.map { it.shown }, point.event.id, routes.viewer, {}, { chosen = it },
                Modifier.fillMaxWidth().testTag("undo-scroller"), loadingStart = game.historyLoading && !published.olderComplete)
        }
        val words: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Go back to just before", style = MaterialTheme.typography.bodySmall, color = Color(0xff66757a))
                Text(point.shown.description, Modifier.testTag("undo-point"), style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            }
            if (needsRequest == true) {
                // HIS-042 (owner 2026-11-19, playtest N4): the events it takes back touched library cards: the libraries reshuffle
                current?.let { EngineEventText.reshuffleWarning(it.libraries, routes.viewer, names) }?.let { warning ->
                    LaunchedEffect(warning, target) { AppLog.info("undo", "Undo dialog at ${target?.take(8)} says: $warning") }
                    Text(warning, Modifier.testTag("undo-reshuffle"), style = MaterialTheme.typography.bodyMedium)
                }
                Text("Undoing requires confirmation from $opponent.",
                    style = MaterialTheme.typography.bodySmall)
                // HIS-107, HIS-089 (problem report JJY3ZY): opened by an Undo that wasn't free after all, it says why at that point
                current?.blockedBy?.takeIf { choice.refused && target == choice.target }?.let { block ->
                    val why = remember(block, timeline) { undoReasonText(block.reason, block.author,
                        timeline.lastOrNull { it.id == block.event }?.description, routes.viewer, opponent, names) }
                    LaunchedEffect(why, target) { AppLog.info("undo", "Undo dialog of the refused undo to ${target?.take(8)} says why: $why " +
                        "(${block.reason} at ${block.event.take(8)} by ${block.author.take(8)}; ${block.why})") }
                    Text(why, Modifier.testTag("undo-reason"), style = MaterialTheme.typography.bodySmall)
                }
                ScreenTextField(message, { message = it.take(500) }, Modifier.fillMaxWidth().testTag("rewind-message"), placeholder = "Message (optional)",
                    keyboardOptions = MessageKeyboard)
            }
        }
        // HIS-207 (release fix 0.3.0: in one column a landscape phone cut the reshuffle line off and hid the message under a
        // scroll): on a landscape phone the board and the strip on the left, the words and the message beside them
        if (twoColumns) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { pictures() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { words() }
        } else { pictures(); words() }
    }
}
