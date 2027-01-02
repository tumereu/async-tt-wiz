package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.automatum.AutomatumLog
import org.asyncttwiz.automatum.boundary.CastAnswer
import org.asyncttwiz.automatum.boundary.CastChange
import org.asyncttwiz.automatum.boundary.CastChoices
import org.asyncttwiz.automatum.boundary.CastFlowValue
import org.asyncttwiz.automatum.boundary.CastOp
import org.asyncttwiz.automatum.boundary.CastRequest
import org.asyncttwiz.automatum.boundary.HandChoiceWire
import org.asyncttwiz.automatum.boundary.ManaBelongs
import org.asyncttwiz.automatum.HandCasts
import org.asyncttwiz.automatum.ManaPicks
import org.asyncttwiz.automatum.ManaWays
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.newSingleThreadExecutor
import org.asyncttwiz.appui.postToMain
import org.asyncttwiz.appui.simpleClassName

/**
 * Where Automatum's engine work for the player's own actions runs (SYS-025): [Background] on one worker thread with
 * the results back on the main thread in order (the app), [Inline] at once on the caller's thread (tests).
 */
interface AutomatumWork {
    /** Runs [work], then [done] with its result on the main thread. */
    fun <T> run(work: () -> T, done: (T) -> Unit)

    /** Runs [first], then [shown] with its result on the main thread while the work [next] gives for it (null: none)
     * goes on at once (nothing queued meanwhile runs in between, I-D47), then [done] with that. */
    fun <A, B> staged(first: () -> A, shown: (A) -> Unit, next: (A) -> (() -> B)?, done: (B) -> Unit) =
        run(first) { a -> shown(a); next(a)?.let { run(it, done) } }

    object Inline : AutomatumWork {
        override fun <T> run(work: () -> T, done: (T) -> Unit) = done(work())
    }

    object Background : AutomatumWork {
        private val worker = newSingleThreadExecutor("automatum", daemon = true)
        override fun <T> run(work: () -> T, done: (T) -> Unit) {
            worker.execute { val result = work(); postToMain { done(result) } }
        }
        override fun <A, B> staged(first: () -> A, shown: (A) -> Unit, next: (A) -> (() -> B)?, done: (B) -> Unit) {
            worker.execute {
                val a = first()
                postToMain { shown(a) }
                val second = next(a) ?: return@execute
                val b = second()
                postToMain { done(b) }
            }
        }
    }
}

/**
 * Where the table's Automatum work runs ([EngineTableScreen]'s [TableToolkitController]: its casts, shared flows, combat and
 * board values): [AutomatumWork.Background] in the app; tests of the whole app at real pace provide [AutomatumWork.Inline],
 * so nothing a frame shows waits for a thread the test clock doesn't move.
 */
val LocalAutomatumWork = androidx.compose.runtime.staticCompositionLocalOf<AutomatumWork> { AutomatumWork.Background }

/**
 * Casting from the hand through Automatum (integration spec §3 I2a): one private flow at a time (I-D11). Its engine
 * calls stay on this device and go out as the player's own inputs ([engineSend]) when the cast is complete; Undo or Back
 * drops it, sending nothing. While it is open nothing else changes the game ([open] blocks the toolkit's actions, D32);
 * looking stays free (I-D10).
 *
 * The flow runs as a session where the engine is ([port]: in-process on [work], off the main thread in
 * the app, SYS-025; in the browser the engine's Web Worker beside the game's device), and the panel draws the plain data
 * each step answers ([flow], a [CastShown]), never the flow itself. Meanwhile [busy] is true, the panel shows it and takes
 * no input. A step's result applies only if nothing replaced it (Cancel, another step).
 *
 * [current]: the board the player acts on, null while they can't act (the timeline reviewed, offline); the cast follows
 * only that board, never one shown in review. [fail]: a message for the player.
 */
class CastController(
    private val viewer: String,
    private val current: () -> TableBoard?,
    private val fail: (String?) -> Unit,
    private val work: AutomatumWork = AutomatumWork.Inline,
    /** The pictures of tokens a cast makes (§4.6). */
    private val tokenArt: org.asyncttwiz.automatum.TokenArt = org.asyncttwiz.automatum.TokenArt.None,
    /** UI review round 2 #4 (I-D46 b): shakes a card on the table, for a cast that can't go on ([visual]), saying why (TBL-118). */
    private val shake: (String, String) -> Unit = { _, _ -> },
    /** I-D56 step C: sends the complete cast as the player's own inputs (null: sent; else why not), and the device does
     * what follows by itself (null: casting isn't available here). */
    private val engineSend: ((List<Input>) -> String?)? = null,
    /** HIS-110 (owner, 2026-11-07): the other player's reveal panel is open: nothing is cast until its OK. */
    private val revealing: () -> Boolean = { false },
    /** STK-025, HIS-099 (owner problem report RC3J4K): how many times a board already shown was taken back (an undo or
     * rewind, a branch, an own event refused), and the last one's words ([EngineGame.takeBacks]). */
    private val takeBacks: () -> Long = { 0L },
    private val lastTakeBack: () -> String = { "" },
    /** Of [takeBacks], those where the game itself went back (an undo or rewind, a branch; [EngineGame.rewinds]). */
    private val rewinds: () -> Long = { 0L },
    /** STK-283: whether the player is on Quick now ([EngineRoutes.quick]): a cast begun then takes a loyalty counter without asking when that is
     * the only way left to pay a cost ([org.asyncttwiz.automatum.CastFlow.quick]); else it asks. */
    private val quick: () -> Boolean = { false },
    /** Where the cast's flow session runs: in-process on [work] unless said otherwise ([TableCastPort]: the
     * browser's engine worker when the game's device is there). */
    private val port: CastPort = LocalCastPort(viewer) { w, d -> work.run(w, d) },
    /** TBL-130: the stacks of identical battlefield cards on a board as the table lays them out (Autotap takes the topmost). */
    private val stacks: (TableBoard) -> List<List<String>> = { TopmostSources.stacks(BattlefieldLayout.groups(it, viewer)) },
) : FlowQuestions {
    /** The take-backs counted when the open cast began, or it was last worked out again after one ([takeBacks]). */
    private var startedAt = 0L
    /** The rewinds counted when the open cast began ([rewinds]): a later one took the game back behind it. */
    private var startedRewinds = 0L
    /** The open cast's session where the flow runs. */
    private var session = 0L
    /** The open cast as the panel draws it, null when none. */
    var flow by mutableStateOf<CastShown?>(null); private set
    /** The plays the engine offers for the card being cast (its ways: faces, alternative costs). */
    var ways by mutableStateOf<List<Input>>(emptyList()); private set
    /** STK-024 (owner 2026-11-07): the mana uses that pay the cast ([payment]): Autotap's suggestion while the player
     * hasn't changed it ([custom]) with Autotap on, else the sources the player tapped on the table. */
    override var mana by mutableStateOf<List<ManaUse>>(emptyList()); private set
    /** Whether [mana] pays [payment] (true when the cast has none). */
    override var paid by mutableStateOf(false); private set
    /** STK-024 (owner 2026-11-07): the payment the open cast comes to ([HandCasts.ahead]: the open one, or the one it reaches
     * with the questions before it answered as the chips are worked out), shown in the panel while it is open; null when
     * it has none. */
    var payment by mutableStateOf<Decision.ManaPayment?>(null); private set
    /** The engine objects among [payment]'s sources that lie on the battlefield (tapped on the table). */
    private var fieldSources: Set<ObjectId> = emptySet()
    /** Whether the player changed the payment by tapping sources: with Autotap on, what they picked stays and what they took
     * out isn't used again while Autotap fills in the rest ([taps]); with it off, only what they picked pays. */
    var custom by mutableStateOf(false); private set
    /** STK-024 (owner 2026-11-08, 2026-11-09): the sources the player tapped in this cast (with their ways), the ways chosen with a
     * source's corner chip, and the sources taken out. */
    private var taps = ManaTaps()
    /** ZON-080, ZON-082 (owner 2026-11-07): a hand card's cast panel's ways and extras (the way and extras chosen in it);
     * null for any other cast (a chip's, a card menu's). */
    var hand by mutableStateOf<org.asyncttwiz.automatum.HandCastOptions?>(null); private set
    /** ZON-082, STK-140 (problem report 9RSRF5): [hand] as Automatum last worked it out; [hand] shows the extras' taps not worked
     * out yet on top of it ([shownHand]), so an extra's box or count changes the moment it is tapped. */
    private var handWorked: org.asyncttwiz.automatum.HandCastOptions? = null
    /** The extra's tap whose step is being worked out, for the log: what it changes, when it was tapped and sent. */
    private var extraStep: ExtraStep? = null
    private class ExtraStep(val what: String, val tapped: Long, val sent: Long)
    /** An extra's tap ([extraStep]) is being worked out: what the extras' chips say can be paid may change with it. */
    private var extraWorking = false
    /** A hand card's cast panel opened before its first question while it has ways or extras to choose: its targets
     * wait for Cast (the panel isn't a target bar yet). */
    var choosing by mutableStateOf(false); private set
    /** Targets picked so far for a slot that takes several. */
    var picked by mutableStateOf<List<TargetRef>>(emptyList()); private set
    /** The eye icon (I-D10): the panel is hidden so the board can be looked at. */
    var hidden by mutableStateOf(false); private set
    /** The engine is working out the last step (SYS-025): the panel shows it and takes no input meanwhile, but taps on the
     * extras and the payment, which wait their turn ([queuedTaps], STK-140). */
    var busy by mutableStateOf(false); private set
    /** STK-024 (review 147a9c5af6): taps on the payment made while a step was worked out (the last tap, or the cast followed
     * onto a new board), taken in order once it is done (before, such a tap did nothing); STK-140 (problem report 9RSRF5): and
     * taps on the extras, shown at once. */
    private val queuedTaps = ArrayDeque<PayTap>()
    /** Why the last step in the open panel was refused ("Not enough mana to pay {5}{R}."), shown inside the panel (UI
     * review round 2 #4: no message over the table); null when none. */
    var notice by mutableStateOf<String?>(null); private set
    /** "Autotap mana sources" (I-D47, Settings → Automatum, on by default): a payment is made with the engine's suggestion
     * (mana in the pool first) and never asked; off, the mana section lets the player choose the sources. */
    var autotap by mutableStateOf(true)

    /** STK-023 (owner playtest 2026-11-05 evening): the most each announced number of the open cast (an X, open or
     * answered) may be so that the cast can still be paid now, by decision ([HandCasts.mostAnnounced]: below its least
     * when even that can't be paid). */
    private var announcedMost by mutableStateOf<Map<arcanum.engine.decision.DecisionId, HandCasts.Announceable>>(emptyMap())

    override fun most(decision: Decision): Int? {
        val own = super.most(decision)
        val payable = announcedMost[decision.id]?.most ?: return own
        return own?.let { minOf(it, payable) } ?: payable
    }

    /** STK-024 (owner 2026-11-14): an X being set in the panel ([Decision.Announce]) shows what pays that much: the payment
     * is worked out again with it (not answered; a later step or preview replaces it), without making the panel busy. */
    override fun preview(decision: Decision, value: Int) {
        val f = flow ?: return
        if (decision !is Decision.Announce || f.pending?.id != decision.id) return
        setting = value
        // (once the step being worked out is done, [previewNow])
        if (busy) return
        val run = ++generation
        AppLog.info("cast", "X set to $value in the panel: the payment worked out with it (version ${f.version})")
        port.ask(CastRequest(session, f.version, null, CastOp.Preview(Answer.Number(value), choices())), null, { current()?.let(stacks) }) { answer ->
            // Owner problem report 4DKZET: a refused preview says which version it named
            if (answer is CastAnswer.Refuse) AppLog.info("cast", "X $value previewed on version ${f.version} (shown ${flow?.version}) refused: ${answer.message}")
            if (run != generation || flow !== f) return@ask
            apply(answer, null, f, value)
        }
    }

    /** The X being set for the open question ([preview]), null while none has been. */
    private var setting: Int? = null
    /** The X the payment last worked out is for ([preview]); null: the least, as every other step works it out (not shown while one is being set). */
    private var previewed: Int? = null
    /** STK-024: a step is done: the payment is worked out with the X being set where it isn't: one set meanwhile or kept on a new board (STK-055),
     * an extra or an earlier choice changed since (ZON-082, STK-137), or a step that took the place of its [preview]. */
    private fun previewNow() {
        val value = setting ?: return
        if (busy || value == previewed) return
        flow?.pending?.let { preview(it, value) }
    }

    /** STK-055: the open question's id as first asked, while the cast is worked out again on new boards ([follow]) and asks the same; null: its own. */
    private var firstAsked by mutableStateOf<arcanum.engine.decision.DecisionId?>(null)
    override fun asked(decision: Decision): arcanum.engine.decision.DecisionId =
        firstAsked?.takeIf { decision.id == flow?.pending?.id } ?: decision.id

    /** STK-052, STK-138: a value of an X known not to be payable (a gap a reduction leaves), to leave nothing to target or to be forbidden by a rule greys Cast at the X step. */
    override fun refused(decision: Decision, value: Int): String? {
        val known = announcedMost[decision.id] ?: return null
        val name = (decision as? Decision.Announce)?.name ?: "number"
        return when (value) {
            in known.untargeted -> "Nothing to target with this $name."
            in known.prohibited -> "It can't be cast with this $name."
            in known.unpayable -> NOT_PAYABLE_NOW
            else -> null
        }
    }

    /** The text of the ability being activated (§3 I4), shown in the panel instead of the card's whole text; null for
     * a cast or land play. */
    var abilityText by mutableStateOf<String?>(null); private set

    /** The card being cast while the engine begins the cast (before [flow] is there). */
    private var starting by mutableStateOf<String?>(null)
    private var listed: List<Answer> = emptyList()
    private var visible: Set<ObjectId> = emptySet()
    private var generation = 0

    val open: Boolean get() = flow != null || starting != null
    /** The card being cast (or played, or whose ability is activated) while a cast is [open]. */
    val castCard: String? get() = flow?.cardId ?: starting
    /** The open question when it is picked on the table: targets, or (D1) a choice of battlefield permanents, such as a
     * creature to sacrifice ([TablePick]). */
    val pick: TablePick? get() {
        val f = flow ?: return null
        val decision = f.pending ?: return null
        val candidates = selection?.candidates
        pickOf?.let { (of, known, pick) -> if (of === decision && known == candidates) return pick }
        return TablePick.of(decision, f.state, candidates).also { pickOf = Triple(decision, candidates, it) }
    }
    private var pickOf: Triple<Decision, List<TargetRef>?, TablePick?>? = null
    /** Castability §3: what may be picked in the open choice given [picked], worked out where the flow runs ([reselect]): the
     * tap's own response is immediate, the glows follow. */
    private var selection by mutableStateOf<arcanum.engine.Selection?>(null)
    /** The picks [selection] was worked out for. */
    private var selectionFor by mutableStateOf<List<TargetRef>>(emptyList())
    private var selectionRun = 0
    /** Castability §3: Done (or None) can be pressed: [picked] is a selection that can be paid; false while that is worked out. */
    val pickDone: Boolean get() {
        val open = pick ?: return false
        return picked.size >= open.min && selectionFor == picked && selection?.done != false
    }
    /** The open question is picked on the table ([pick]): the panel is a slim bar. */
    val targeting: Boolean get() = pick != null && !choosing

    /**
     * STK-211 (owner 2026-11-19, CR 601.2h, 701.59a): the cards a mana ability's cost uses (collecting evidence, discarding, exiling
     * from a graveyard), being chosen by the payer in the panel: [choice] for [use] (opened by tapping its source on the table, or
     * the payment line's Change); its OK pays with them ([pickCostObjects]).
     */
    class CostPick(val choice: arcanum.engine.decision.ManaCostChoice, val use: ManaUse.Ability)
    /** STK-211: the cost choice open in the panel, null when none. */
    var costPick by mutableStateOf<CostPick?>(null); private set

    /** STK-211: the cost choice [use]'s cards are chosen in, when its cards are the payer's to pick in the panel: cards off the
     * battlefield (a graveyard's, the hand's); those on it are tapped on the table (STK-162). */
    fun costChoiceOf(use: ManaUse): arcanum.engine.decision.ManaCostChoice? {
        val ability = use as? ManaUse.Ability ?: return null
        if (!ManaPicks.usesObjects(ability)) return null
        val state = flow?.state
        return payment?.costChoices?.firstOrNull { it.source == ability.source && it.ability == ability.ability }
            ?.takeIf { c -> c.options.isNotEmpty() && c.options.none { state?.obj(it)?.zone == arcanum.api.Zone.Battlefield } }
    }

    /** STK-211: opens the panel's choice of the cards [use] takes (the payment line's Change, or a tap on its source). */
    fun openCostPick(use: ManaUse): Boolean {
        val choice = costChoiceOf(use) ?: return false
        costPick = CostPick(choice, use as ManaUse.Ability)
        AppLog.info("cast", "Payment: choosing the cards ${atwCard(use.source) ?: use.source}'s cost uses (${choice.text}, " +
            "${choice.options.size} to choose from, now ${use.answers})")
        return true
    }

    /** STK-211: the cost choice closed without choosing: the payment stays as it was. */
    fun cancelCostPick() {
        costPick?.let { AppLog.info("cast", "Payment: choosing the cards ${atwCard(it.use.source) ?: it.use.source}'s cost uses cancelled") }
        costPick = null
    }

    /** STK-211: the payer chose [chosen] for the open cost choice: its source pays with those cards (kept exactly, Autotap filling in
     * the rest), in place of what it paid with before. */
    fun pickCostObjects(chosen: List<ObjectId>): Boolean {
        val pick = costPick ?: return false
        costPick = null
        var i = 0
        val use = pick.use.answering(pick.use.answers.map { a -> if (a is Answer.Objects && i++ == pick.choice.index) Answer.Objects(chosen) else a })
        AppLog.info("cast", "Payment: ${atwCard(use.source) ?: use.source}'s cost uses ${chosen.map { atwCard(it) ?: it.toString() }}, chosen by the payer " +
            "(listed ${pick.use.answers}); paying before ${paySources()}")
        val paying = mana.filter { it is ManaUse.Ability && it.source == use.source && it.ability == use.ability }
        if (paying.isNotEmpty()) {
            // Its earlier cards go: the source pays once, with these
            mana = mana - paying.toSet()
            taps = taps.copy(tapped = taps.tapped - paying.toSet(), chosen = taps.chosen - paying.toSet())
        }
        val ways = listOf<ManaUse>(use)
        if (busy) { queueTap(PayTap.Chip(ways)); return true }
        tapWays(ways, "source ${atwCard(use.source)} with the payer's cards", ManaBelongs.Key(ManaPicks.key(use)))
        return true
    }
    /** STK-024 (owner 2026-11-07): the open panel takes the table's mana sources: a tap on one adds it to the payment or
     * takes it out ([tapSource]). */
    val paying: Boolean get() = flow != null && !targeting && payment != null

    /** A new session for a cast about to begin ([starting] set with it). */
    private fun opening(cardId: String, text: String?) {
        session = nextSession()
        starting = cardId; startedAt = takeBacks(); startedRewinds = rewinds()
        // Problem report G9GAL7: the board and the take-backs a cast began on, and who could act there
        val play = current()
        AppLog.info("cast", "Cast session $session of ${play?.let { cardName(it, cardId) } ?: cardId} ($cardId) begins on ${play?.let(::place) ?: "no board"}; " +
            "take-backs $startedAt, rewinds $startedRewinds")
        hidden = false
        abilityText = text
    }

    /** The player's choices a step carries ([CastChoices]). */
    private fun choices() = CastChoices(autotap, mana, custom, taps.wire())

    /**
     * Casts (or plays, a land) the hand card [cardId] [way] (the first way the engine offers when null, ZON-004) with the
     * optional additional costs [extras] chosen with its cost chips (I-D50, ZON-080: times each is paid, in order; the
     * cast never asks them). False with a message when it can't be begun: a cast is already open, the card is in the
     * other player's hand (I-D27: nothing about it is read or shown), or (once worked out) the engine doesn't allow it
     * now (I-D28).
     */
    fun start(cardId: String, way: Input? = null, extras: List<Int> = emptyList()): Boolean {
        val play = current() ?: return false
        if (open) { fail(BUSY); return false }
        // A shared flow waits for an answer (D32): nothing is cast meanwhile
        if (revealing()) { fail(REVEAL_BUSY); return false }
        if (play.flowOpen) { fail(SharedFlowController.BUSY); return false }
        if (inHandRow(play, cardId, viewer) != true) { fail(NOT_YOURS); return false }
        val autotapOn = autotap
        opening(cardId, null)
        return step(CastOp.Start(cardId, way, extras, autotapOn, quick()), play)
    }

    /**
     * ZON-079, ZON-080 (owner 2026-11-07): a tap on the raised hand card [cardId] (a double-tap, a drag, the "Cast…" chip):
     * a card without any choice (one complete way asking nothing before its payment) is cast at once as [start] does;
     * otherwise the cast panel opens with its ways and extras ([hand]) and its questions; the answer that leaves only the
     * payment sends it, Autotap paying (STK-023). [known]: its chips when already worked out. False with a message when it
     * can't be begun.
     */
    fun startFromHand(cardId: String, known: org.asyncttwiz.automatum.HandCastChips? = null): Boolean {
        val play = current() ?: return false
        if (open) { fail(BUSY); return false }
        if (revealing()) { fail(REVEAL_BUSY); return false }
        if (play.flowOpen) { fail(SharedFlowController.BUSY); return false }
        if (inHandRow(play, cardId, viewer) != true) { fail(NOT_YOURS); return false }
        val autotapOn = autotap
        opening(cardId, null)
        return step(CastOp.FromHand(cardId, known, autotapOn, quick()), play)
    }

    /** ZON-080, ZON-113 (owner 2026-11-07, 2026-12-24): a tap on way chip [index] of a hand card's cast panel: the cast goes on that way,
     * keeping the extras it has too while they can be paid ([org.asyncttwiz.automatum.HandCasts.keptExtras]) and the answers that still
     * fit. A way the player can't pay for now does nothing. */
    fun handWay(index: Int): Boolean = handChoice { o ->
        if (index == o.way || o.ways.getOrNull(index)?.affordable != true) null else index to o.times
    }

    /** ZON-082, STK-140: a tap on extra chip [index] of a hand card's cast panel turns it on or off (a repeatable one counts up),
     * shown at once ([extraTap]); one the player can't pay for now is never turned on. */
    fun handExtra(index: Int): Boolean = extraTap(index, more = true)

    /** ZON-082, STK-140: the small "−" of a repeatable extra in the cast panel: once fewer, shown at once ([extraTap]). */
    fun handLess(index: Int): Boolean = extraTap(index, more = false)

    /**
     * ZON-082, STK-140 (problem report 9RSRF5: the box changed only once Automatum had worked the tap out, half a second later): a
     * tap on extra chip [index]'s box or count ([more]) or on its "−". The panel shows it at once; Automatum works it out now, or
     * once the step it is working out is done (the tap waits its turn, [nextTap], as a tap on the payment does). An extra the player
     * can't pay for now is never turned on; a tap Automatum then refuses goes back, the panel saying why ([extraWorked], [takeExtra]).
     */
    private fun extraTap(index: Int, more: Boolean): Boolean {
        flow ?: return false
        val shown = hand ?: return false
        val worked = handWorked ?: shown
        val chip = shown.extras.getOrNull(index) ?: return false
        val now = shown.times.getOrElse(index) { 0 }
        val next = extraNext(chip, now, more) ?: return false
        // Whether it can be paid is known for what Automatum worked out; a tap beyond that, or made while another extra's tap is
        // still worked out or waiting (turning a kicker off may let an offspring be paid), is checked when it is worked out
        val extrasPending = extraWorking || queuedTaps.any { it is PayTap.Extra }
        if (next > now && !chip.affordable && !extrasPending && now == worked.times.getOrElse(index) { 0 }) {
            AppLog.info("cast", "Cast panel: extra ${chip.name} tapped at ${extraCount(chip, now)}: not ${extraCount(chip, next)}, it can't be paid now")
            return false
        }
        val play = if (busy) null else current() ?: return false
        val tapped = org.asyncttwiz.appui.nanoTime()
        val times = shown.times.toMutableList().also { it[index] = next }
        hand = shown.copy(times = times)
        val tap = PayTap.Extra(chip.key, more, chip.name, tapped)
        val change = "${extraCount(chip, now)} → ${extraCount(chip, next)}"
        if (play == null) {
            AppLog.info("cast", "Cast panel: ${tap.what} tapped ($change), shown at once")
            return queueTap(tap)
        }
        AppLog.info("cast", "Cast panel: ${tap.what} tapped ($change), shown at once; Automatum works it out now")
        return stepExtra(shown.way, times, "${tap.what} ($change)", tapped, play)
    }

    /** An extra's count after a tap on [chip] at [now] ([more]: on its box or count, else on its "−"); null when it changes nothing. */
    private fun extraNext(chip: org.asyncttwiz.automatum.CastExtraChip, now: Int, more: Boolean): Int? = when {
        more -> if (chip.repeatable) now + 1 else if (now > 0) 0 else 1
        now > 0 -> now - 1
        else -> null
    }

    /** An extra's count in words, for the log. */
    private fun extraCount(chip: org.asyncttwiz.automatum.CastExtraChip, times: Int): String =
        if (chip.repeatable) "×$times" else if (times > 0) "on" else "off"

    /** Automatum works out the hand card's way [way] with the extras paid [times] (the extra's tap [what], made at [tapped]) on [play]. */
    private fun stepExtra(way: Int, times: List<Int>, what: String, tapped: Long, play: TableBoard): Boolean {
        extraStep = ExtraStep(what, tapped, org.asyncttwiz.appui.nanoTime())
        return step(CastOp.HandChoice(way, times, choices(), keys = handWorked?.extras?.map { it.key }), play)
    }

    /** ZON-082, STK-140: [worked] as the panel shows it: the extras' taps still waiting ([PayTap.Extra]) made on it, in order. */
    private fun shownHand(worked: org.asyncttwiz.automatum.HandCastOptions): org.asyncttwiz.automatum.HandCastOptions {
        var times = worked.times
        for (tap in queuedTaps) {
            if (tap !is PayTap.Extra) continue
            val index = worked.extras.indexOfFirst { it.key == tap.key }.takeIf { it >= 0 } ?: continue
            val next = extraNext(worked.extras[index], times.getOrElse(index) { 0 }, tap.more) ?: continue
            times = times.toMutableList().also { it[index] = next }
        }
        return if (times == worked.times) worked else worked.copy(times = times)
    }

    /**
     * ZON-082, STK-140 (problem report 9RSRF5): [tap], made while a step was worked out, worked out now on what Automatum worked out
     * since. One that can't be paid there (a count beyond what the mana pays) isn't: the extras go back to what Automatum worked
     * out, the extras' taps after it with them, and the panel says why.
     */
    private fun takeExtra(tap: PayTap.Extra) {
        val worked = handWorked ?: return
        val waited = (org.asyncttwiz.appui.nanoTime() - tap.at) / 1_000_000
        // STK-140: its extra by the engine's name for it, wherever it is now (the extras before it may have changed meanwhile)
        val index = worked.extras.indexOfFirst { it.key == tap.key }
        if (index < 0) {
            AppLog.info("cast", "Cast panel: ${tap.what} (${tap.key}) not taken after waiting $waited ms: that extra is no longer offered " +
                "(the extras now ${worked.extras.map { it.key }}, ${worked.times})")
            hand = shownHand(worked)
            return
        }
        val chip = worked.extras[index]
        val now = worked.times.getOrElse(index) { 0 }
        val next = extraNext(chip, now, tap.more)
        if (next == null) {
            AppLog.info("cast", "Cast panel: ${tap.what} not taken after waiting $waited ms: it changes nothing on the extras worked out (${worked.times})")
            hand = shownHand(worked)
            return
        }
        val play = current()
        val why = when {
            // As the chip says it (ZON-082: "can't be paid now"), also for an extra that costs no mana
            next > now && !chip.affordable -> "${chip.name}${chip.cost?.let { " $it" }.orEmpty()}${if (chip.repeatable) " ×$next" else ""} can't be paid now."
            play == null -> CANT_ACT
            else -> null
        }
        val change = "${extraCount(chip, now)} → ${extraCount(chip, next)}"
        if (why != null || play == null) {
            val dropped = dropExtraTaps()
            hand = worked
            notice = why
            AppLog.info("cast", "Cast panel: ${tap.what} ($change) not taken after waiting $waited ms: $why; the extras back to ${worked.times}" +
                if (dropped > 0) ", the $dropped extras' taps after it with it" else "")
            return
        }
        val times = worked.times.toMutableList().also { it[index] = next }
        hand = shownHand(worked.copy(times = times))
        AppLog.info("cast", "Cast panel: ${tap.what} ($change) taken after waiting $waited ms; Automatum works it out now")
        stepExtra(worked.way, times, "${tap.what} ($change)", tap.at, play)
    }

    /** ZON-082, STK-140 (problem report 9RSRF5): the extra's tap [step] worked out ([answer]), with how long it took: kept, or refused
     * (the extras go back to what Automatum worked out before, the extras' taps made after it with them; the panel says why,
     * [apply]). */
    private fun extraWorked(step: ExtraStep, answer: CastAnswer) {
        val at = org.asyncttwiz.appui.nanoTime()
        val took = "${(at - step.sent) / 1_000_000} ms (${(at - step.tapped) / 1_000_000} ms after the tap)"
        when (answer) {
            is CastAnswer.Refuse -> {
                val dropped = dropExtraTaps()
                handWorked?.let { hand = it }
                AppLog.info("cast", "Cast panel: ${step.what} refused in $took: ${answer.message}; the extras back to ${handWorked?.times}" +
                    if (dropped > 0) ", the $dropped extras' taps after it with it" else "")
            }
            is CastAnswer.Show -> AppLog.info("cast", "Cast panel: ${step.what} worked out in $took: the extras ${handWorked?.times}" +
                (hand?.times?.takeIf { it != handWorked?.times }?.let { ", shown $it with the taps waiting" } ?: ""))
            else -> AppLog.info("cast", "Cast panel: ${step.what} answered in $took: ${answer::class.simpleName}")
        }
    }

    /** Takes the extras' taps still waiting out of [queuedTaps]; how many there were. */
    private fun dropExtraTaps(): Int {
        val before = queuedTaps.size
        queuedTaps.removeAll { it is PayTap.Extra }
        return before - queuedTaps.size
    }

    private fun handChoice(choose: (org.asyncttwiz.automatum.HandCastOptions) -> Pair<Int, List<Int>>?): Boolean {
        flow ?: return false
        val o = hand ?: return false
        if (busy) return false
        val (way, times) = choose(o) ?: return false
        val play = current() ?: return false
        return step(CastOp.HandChoice(way, times, choices()), play)
    }

    /**
     * Begins what a card menu offers (§3 I4, [org.asyncttwiz.automatum.CardPlays]): [input] (a cast one way, a land play,
     * activating an ability or taking a special action) of the card [cardId], through the same panel as a cast, its
     * [text] shown for an ability. False with a message when it can't be begun.
     */
    fun begin(cardId: String, input: Input, text: String? = null): Boolean {
        val play = current() ?: return false
        if (open) { fail(BUSY); return false }
        if (revealing()) { fail(REVEAL_BUSY); return false }
        if (play.flowOpen) { fail(SharedFlowController.BUSY); return false }
        val autotapOn = autotap
        opening(cardId, text.takeIf { input is Input.Activate })
        return step(CastOp.Begin(cardId, input, autotapOn, quick()), play)
    }

    /** Answers the open question. */
    override fun answer(answer: Answer): Boolean {
        AppLog.info("decision", "Cast answer tapped: ${answer.toString().take(400)}")
        return update(CastChange.Give(answer))
    }
    override val engine: GameState? get() = flow?.state ?: null.also { Faults.report("CastController", "engine state read with no cast open") }
    override fun atwCard(id: ObjectId): String? = flow?.atwCard(id)
    override fun listedAnswers(): List<Answer> = listed
    /** I-D27: the cast runs on full information; the panel names only what the caster may see. */
    override fun shown(id: ObjectId): Boolean {
        val open = flow ?: return false
        return id is ObjectId.StackItem || id in visible || org.asyncttwiz.automatum.LastKnown.public(open.state, id)
    }

    /** Changes the answer of an earlier section (a toggle above the current one). */
    fun change(index: Int, answer: Answer): Boolean = update(CastChange.Change(index, answer))

    /** Opens the decision of an earlier section again (its answer and the later ones are dropped): "Change" on a
     * section whose answer is chosen on the table (targets). */
    fun back(index: Int): Boolean = update(CastChange.Back(index))

    /** Another way of casting the card (face, alternative cost), keeping the choices that still fit. */
    fun way(input: Input): Boolean = update(CastChange.Way(input))

    /** A tap on a table item while targets are chosen (I-D5: players by their life squares). True when it was taken;
     * false when it isn't a legal target (the table shakes it, I-D46 b) or nothing is targeted now. */
    fun tapTarget(item: TableItem): Boolean {
        val f = flow ?: return false
        val pick = pick ?: return false
        if (busy) return true
        val target = targetOf(f, pick.options, item) ?: return false
        fail(null)
        val max = pick.max
        if (max == 1 && pick.min <= 1) return sending { answer(pick.answer(listOf(target))) }
        picked = if (target in picked) picked - target else picked + target
        reselect(f)
        return true
    }

    /** TBL-212: why a tap on [item], which the open pick doesn't take, shakes it: a legal target that only costs more than can be paid says
     * that (TBL-118, STK-149), as does a pile holding one. */
    fun refusedPick(item: TableItem): String {
        val f = flow ?: return NOT_A_TARGET
        val play = current() ?: return NOT_A_TARGET
        val costly = selection?.unpayable.orEmpty().takeIf { it.isNotEmpty() } ?: return NOT_A_TARGET
        val at = targetGlow(play, costly.map(f::ref))
        val unpaid = item.id in at || item.sourceId in at || item.cardId in at || (item.zone == PlayZone.STACK && CombatStackRules.stack(play.board).id in at)
        return if (unpaid) CANT_PAY else NOT_A_TARGET
    }

    /** Castability §3: the same for a choice of cards in the panel. */
    override fun selectionOf(chosen: List<ObjectId>, done: (arcanum.engine.Selection?) -> Unit) {
        val f = flow ?: return done(null)
        port.ask(CastRequest(session, f.version, op = CastOp.Selection(chosen.map { TargetRef.Object(it) })), null, { null }) { answer ->
            done((answer as? CastAnswer.Selected)?.selection?.selection())
        }
    }

    /** Castability §3: selecting or unselecting re-evaluates every candidate where the flow runs. With as many picked as the
     * choice takes and those payable, it is confirmed ([confirm]: by the player's own tap only, never by a new board). */
    private fun reselect(f: CastShown, confirm: Boolean = true) {
        val now = picked
        val run = ++selectionRun
        port.ask(CastRequest(session, f.version, op = CastOp.Selection(now)), null, { null }) { answer ->
            val result = (answer as? CastAnswer.Selected)?.selection?.selection()
            if (run == selectionRun && flow === f && picked == now && result != null) {
                selection = result
                selectionFor = now
                val max = pick?.max
                if (confirm && max != null && now.size >= max && result.done) confirmTargets()
            }
        }
    }

    /** Confirms the targets (or cards, D1) picked for a question that takes several. */
    fun confirmTargets(): Boolean {
        val open = pick
        if (open == null || !pickDone) return false
        return sending { answer(open.answer(picked)) }
    }

    /** STK-024 (owner 2026-11-08, partial override): adds a mana source to the cast's payment or takes it out (a pool or life chip in
     * the panel, or a source used with other objects). With Autotap on, a source you pick stays and Autotap fills in the rest; one you
     * take out isn't used again in this cast. With it off, only your picks pay. The tapped sources are a set: their colours are
     * worked out together so they pay whenever they can, whatever order they were tapped in ([ManaTaps]). */
    override fun toggleMana(group: List<ManaUse>) {
        val key = ManaPicks.key(group.first())
        if (busy) { queueTap(PayTap.Chip(group)); return }
        tapWays(group.filter { it in (payment?.options ?: group) }.ifEmpty { group }, "chip ${ManaWays.label(group.first())}", ManaBelongs.Key(key))
    }

    /** STK-024 (owner playtest 2026-11-09): a tap on a source whose uses are [ways] ([belongs]: the payment's uses of it): one paying
     * is taken out, one not paying is added with its sensible way ([ManaTaps.tap]), worked out where the flow runs. */
    private fun tapWays(ways: List<ManaUse>, what: String, belongs: ManaBelongs) {
        flow ?: return
        payment ?: return
        // Its callers queue a tap made while a step is worked out ([queueTap])
        if (busy) return
        val current = mana
        val autotapOn = autotap
        val before = taps
        custom = true
        step(CastOp.Tap(ways, belongs, what, current, before.wire(), autotapOn), null)
    }

    /** STK-024 (owner playtest 2026-11-09): [way] chosen with the corner chip of the table card [cardId] paying the cast: it pays that
     * way from now on, kept exactly, and the rest is worked out around it. */
    fun chooseWay(cardId: String, way: ManaUse) {
        flow ?: return
        payment ?: return
        if (!paying) return
        if (busy) { queueTap(PayTap.Way(cardId, way)); return }
        val autotapOn = autotap
        val before = taps
        val mine = waysOf(cardId)
        custom = true
        step(CastOp.ChooseWay(cardId, way, mine, before.wire(), autotapOn), null)
    }

    /** STK-024: the ways the table card [cardId] can pay the open payment (its mana abilities and colours, convoke), in the engine's
     * order; empty when it pays none. */
    fun waysOf(cardId: String): List<ManaUse> = payment?.options.orEmpty().filter { tableSource(it) == cardId }

    /** STK-024: the way the table card [cardId] pays the open payment now, null when it doesn't. */
    fun paidWith(cardId: String): ManaUse? = if (!paying) null else mana.firstOrNull { tableSource(it) == cardId }

    /** STK-024 (owner 2026-11-07): a tap on the battlefield card [cardId] while the panel is open ([paying]): when it is a
     * source the payment can use, it is added to the payment (its sensible way) or taken out; false when it isn't one. */
    fun tapSource(cardId: String): Boolean {
        if (!paying) return false
        if (busy) return queueTap(PayTap.Source(cardId))
        val ways = waysOf(cardId)
        if (ways.isEmpty()) {
            // STK-211 (owner 2026-11-19): a source whose cost uses cards off the battlefield: paying, a tap takes it out; else the
            // panel asks which cards it uses
            mana.firstOrNull { tableCard(it) == cardId && costChoiceOf(it) != null }?.let { used ->
                AppLog.info("cast", "Payment: source $cardId tapped, its cost using ${(used as ManaUse.Ability).answers}, taken out; paying before ${paySources()}")
                // STK-158: taken out, it isn't used again in this cast, whichever cards Autotap would list for it
                val all = listOf(used) + payment?.options.orEmpty().filter { it is ManaUse.Ability && it.source == used.source && it != used }
                if (busy) return queueTap(PayTap.Chip(all))
                tapWays(all, "source $cardId", ManaBelongs.Uses(all))
                return true
            }
            // A source used with other objects (the creature an altar sacrifices): one pick per object set
            val group = groupOf(cardId) ?: return false
            if (openCostPick(group.first())) return true
            // STK-024 (owner 2026-11-14): never a chip naming the objects its cost uses; which ones the engine lists, for reports
            AppLog.info("cast", "Payment: source $cardId tapped, its cost using ${(group.first() as? ManaUse.Ability)?.answers}, " +
                "${if (mana.any { it in group }) "taken out" else "added"}; paying before ${paySources()}")
            toggleMana(group)
            return true
        }
        AppLog.info("cast", "Payment: source $cardId tapped (${ways.size} ways), paying before ${paySources()}")
        tapWays(ways, "source $cardId", ManaBelongs.Uses(ways))
        return true
    }

    /** STK-024 (review 147a9c5af6), STK-140: [tap], made while a step is still worked out, waits for it and is taken then. */
    private fun queueTap(tap: PayTap): Boolean {
        queuedTaps.addLast(tap)
        AppLog.info("cast", "${if (tap is PayTap.Extra) "Cast panel" else "Payment"}: ${tap.what} tapped while a step is worked out: " +
            "taken once it is done (${queuedTaps.size} waiting)")
        return true
    }

    /** The next taps waiting ([queueTap]), taken now on the payment shown; one that no longer pays it shakes its card (TBL-118). */
    private fun nextTap() {
        while (!busy) {
            val tap = queuedTaps.removeFirstOrNull() ?: return
            if (tap is PayTap.Extra) { takeExtra(tap); continue }
            val taken = paying && when (tap) {
                is PayTap.Source -> tapSource(tap.cardId)
                is PayTap.Chip -> { toggleMana(tap.group); true }
                is PayTap.Way -> waysOf(tap.cardId).contains(tap.way).also { if (it) chooseWay(tap.cardId, tap.way) }
                is PayTap.Extra -> false
            }
            if (!taken) {
                AppLog.info("cast", "Payment: ${tap.what} not taken: the payment shown has no such source now")
                tap.card?.let { shake(it, NO_LONGER_PAYS) }
            }
        }
    }

    /** The payment's uses tapped by tapping [cardId] on the table: one of its mana abilities, or another way to pay with it
     * alone (convoke, improvise). A source used with other objects (the creature an altar sacrifices) has several: the first
     * not paying yet, else the one paying. */
    private fun groupOf(cardId: String): List<ManaUse>? {
        val decision = payment ?: return null
        val groups = ManaPicks.groups(decision).filter { group -> tableCard(group.first()) == cardId }
        return groups.firstOrNull { group -> mana.none { it in group } } ?: groups.firstOrNull()
    }

    /** The table card [use] is tapped on: a battlefield source's (by [fieldSources]), or the one card of another way to pay. */
    private fun tableCard(use: ManaUse): String? = when (use) {
        is ManaUse.Ability -> atw(use.source).takeIf { use.source in fieldSources }
        is ManaUse.Special -> use.objects.singleOrNull()?.let(::atw)
        else -> null
    }

    /** STK-024: the table card [use] is tapped on, null for what is a chip in the panel: pool mana, life, a way with several cards,
     * a source in the hand, and a source used with other objects (each of those is a pick of its own). */
    fun tableSource(use: ManaUse): String? {
        if (payment == null) return null
        if (use is ManaUse.Ability && use.answers.any { it is Answer.Objects }) return null
        return tableCard(use)
    }

    /** STK-024 (owner 2026-11-07): the sources that pay the open panel's cast now (outlined in amber on the table). */
    fun paySources(): Set<String> {
        if (!paying) return emptySet()
        return mana.mapNotNull { tableCard(it) }.toSet() + mana.filterIsInstance<ManaUse.Special>().flatMap { it.objects.mapNotNull(::atw) }
    }

    /** STK-024: the table cards a tap adds to the open panel's payment (or takes out); WEB-144 (owner, 2026-12-27): with what is only tapped for
     * convoke or improvise (CR 702.51a, 702.126a), not a card whose ability makes mana but is no mana ability (CR 605.1a). */
    fun payableSources(): Set<String> {
        if (!paying) return emptySet()
        return payment?.options.orEmpty().mapNotNull { tableCard(it) }.toSet()
    }

    /** STK-140: the panel's Cast pressed: it gives the choice built up in the panel ([answering]: an X, several modes, a division), which goes
     * on, out too with only the payment left, whoever pays; without one it casts ([cast]). */
    fun press(answering: (() -> Unit)?) {
        if (answering == null) cast() else sending(answering)
    }
    /** The answer being given sends a hand card's cast once only its payment is left, also one the player pays by hand: Cast's own
     * ([press]) or a target picked on the table (STK-155). */
    private var sends = false
    private fun <T> sending(answer: () -> T): T {
        sends = true
        return try { answer() } finally { sends = false }
    }

    /** "Cast": pays with the chosen mana (when the cast is at its payment) and sends the whole flow. In a hand card's
     * panel still choosing its way, it goes on to the targets first. Nothing is sent while the player can't act (the
     * timeline reviewed, offline): the cast stays open. */
    fun cast(): Boolean {
        val f = flow ?: return false
        if (busy) return false
        if (choosing) {
            choosing = false
            if (pick != null) return true
        }
        current() ?: run { fail(CANT_ACT); return false }
        if (f.pending !is Decision.ManaPayment && !f.complete) return false
        return step(CastOp.Cast(autotap, custom, mana), null)
    }

    /**
     * STK-139: Cast with other numbers written for choices already made ([numbers]: each step with its answer now, such as an X
     * changed while the payment is open): they are answered first, one step at a time, then it goes on as Cast does. Where it can't
     * any more (the picks don't pay the new X, STK-163; another choice opened), the panel stays, showing the new numbers.
     */
    fun castWith(numbers: List<Pair<Int, Answer>>): Boolean {
        if (flow == null || busy) return false
        notice = null
        castAfter = numbers
        castNext()
        return true
    }

    /** What is still to be answered before the cast goes on ([castWith]); null: nothing waits. */
    private var castAfter: List<Pair<Int, Answer>>? = null

    /** The next step of [castWith], once the last is worked out. */
    private fun castNext() {
        val left = castAfter ?: return
        if (busy) return
        val f = flow
        // The last number was refused (the panel says why), or the cast is gone
        if (f == null || notice != null) { castAfter = null; return }
        if (left.isNotEmpty()) {
            castAfter = left.drop(1)
            left.first().let { (index, answer) -> change(index, answer) }
            return
        }
        castAfter = null
        val ready = paid && (f.complete || f.pending is Decision.ManaPayment)
        AppLog.info("cast", "Cast after the numbers written: ${if (ready) "goes on" else "stays open (${f.pending?.kind ?: "complete"}, " +
            "${if (paid) "paid" else "not paid"})"}")
        if (ready) cast()
    }

    /**
     * Drops the cast with [message]: one saying the card can't be cast, played or paid for now, or that the table changed
     * under it, shakes the card instead of a message (UI review round 2 #4, I-D46 b: Inspect says why); genuine failures
     * (offline, can't be worked out or sent) keep their message.
     */
    private fun drop(message: String) {
        val card = castCard
        cancel("dropped: $message")
        if (card != null && visual(message)) { fail(null); shake(card, message) } else fail(message)
    }

    /** Undo or Back (STK-025): the whole cast is dropped; nothing was sent (I-D11). A step still being worked out is
     * dropped with it. */
    fun cancel(how: String = "cancelled") {
        notice = null
        // I-D43: how each cast flow ended
        if (flow != null || starting != null) {
            (flow?.gameId ?: current()?.gameId)?.let { AutomatumLog.flow(it, "cast", how, flow?.cardId ?: starting.orEmpty()) }
            // The session ends where the flow runs
            port.ask(CastRequest(session, op = CastOp.Close(how)), null, { null }) {}
        }
        generation++
        if (queuedTaps.isNotEmpty()) AppLog.info("cast", "Payment: ${queuedTaps.size} taps waiting dropped with the cast ($how)")
        queuedTaps.clear()
        castAfter = null
        busy = false; starting = null
        flow = null; ways = emptyList(); mana = emptyList(); paid = false; picked = emptyList(); hidden = false; abilityText = null
        payment = null; fieldSources = emptySet(); custom = false; hand = null; handWorked = null; extraStep = null; extraWorking = false; choosing = false
        taps = ManaTaps(); selection = null; selectionFor = emptyList(); selectionRun++; costPick = null
        announcedMost = emptyMap(); setting = null; previewed = null; firstAsked = null
        listed = emptyList(); visible = emptySet()
    }

    fun toggleHidden() { hidden = !hidden }

    /** The table items that glow as legal targets of the open question: cards by id (and the Graveyard or Exile pile
     * holding one, opened to pick it), players by their life square. */
    fun glow(play: TableBoard): Set<String> {
        val f = flow ?: return emptySet()
        val pick = pick ?: return emptySet()
        return targetGlow(play, pick.options.map(f::ref))
    }

    /**
     * STK-047 (owner 2026-11-11, which pick is which): the text of what is cast or activated with the phrase picked now and
     * what was chosen for the phrases before ([org.asyncttwiz.automatum.PickText]); null without a pick on the table or a
     * text to show it in. Worked out once per pick and picks so far.
     */
    fun pickText(play: TableBoard): org.asyncttwiz.automatum.PickText? {
        val f = flow ?: return null
        val pick = pick ?: return null
        pickTextOf?.let { (of, now, text) -> if (of === f && now == picked) return text }
        val costs = f.steps.mapNotNull { (d, a) ->
            (d as? Decision.ChooseObjects)?.cost?.let { at -> at to (a as? Answer.Objects)?.chosen.orEmpty() } }
        val announcing = org.asyncttwiz.automatum.PickText.announcing(f.continuation, pick.decision)
        val text = announcing?.let {
            runCatching { org.asyncttwiz.automatum.PickText.of(f.state, it, pick.decision, costs, picked, rulesTextOf(play, f.cardId)) }
                .onFailure { problem -> AppLog.warn("cast", "No pick text for ${pick.decision.id.value}: $problem") }.getOrNull()
        }
        if (pickTextOf?.first !== f) AppLog.info("cast", "Pick text for ${pick.decision.id.value} (${pick.decision.kind}" +
            "${(pick.decision as? Decision.ChooseObjects)?.cost?.let { ", cost part $it" } ?: ""}): " +
            (text?.let { t -> "now \"${t.now}\", ${t.parts.size} parts, roles ${t.roles.map { it.second }}" } ?: "none") +
            ", earlier cost choices ${costs.size}")
        pickTextOf = Triple(f, picked, text)
        return text
    }
    private var pickTextOf: Triple<CastShown, List<TargetRef>, org.asyncttwiz.automatum.PickText?>? = null

    /** STK-047 (owner 2026-11-11): what each table card picked so far in the open cast is for ("Target", "Sacrificed",
     * "Equip"), by its card id, for its chip on the table. */
    fun pickRoles(play: TableBoard): Map<String, String> {
        val f = flow ?: return emptyMap()
        if (!targeting) return emptyMap()
        return pickText(play)?.roles.orEmpty().mapNotNull { (ref, role) -> (f.ref(ref) as? MtgRef.Card)?.cardId?.let { it to role } }.toMap()
    }

    /** STK-047: the table items picked so far for a question that takes several, drawn as picked. */
    fun pickedGlow(play: TableBoard): Set<String> {
        val f = flow ?: return emptySet()
        if (pick == null) return emptySet()
        return targetPicks(play, picked.map(f::ref))
    }

    /** The Stack entries that are legal targets of the open question, top first (picked in Manage Stack). */
    fun stackTargets(play: TableBoard): List<String> {
        val f = flow ?: return emptyList()
        val pick = pick ?: return emptyList()
        return targetEntries(play, pick.options.map(f::ref))
    }

    /**
     * The board the player acts on may have changed under the open cast (D32: the other player acted, an Undo): the cast
     * is worked out again on it, keeping the choices that still fit, the player's own mana tapping included while its
     * sources are still there; dropped with a message when it can't be cast there any more. Only the board the player acts on counts: while the timeline is reviewed or the connection
     * is down nothing changes.
     */
    fun follow() {
        val f = flow ?: return
        // STK-025, HIS-099 (owner problem report RC3J4K): an undo or rewind (the other player's accepted, a branch) took the
        // table back behind where the cast began: it is dropped at once, as Back or Undo drop it, even where the card could
        // be cast again
        if (rewinds() != startedRewinds) {
            AppLog.info("undo", "Open cast of ${current()?.let { cardName(it, f.cardId) } ?: f.cardId} dropped: the table went back " +
                "behind where it began (${lastTakeBack()})")
            drop(TABLE_CHANGED)
            return
        }
        // Owner, 2026-11-23 (a "The table changed: cast it again." of your own cast is a fault): a board only corrected (the
        // device's own events losing a race to the other player's same moves, the game loaded again, an own event refused)
        // took nothing back in the game: the cast is worked out again on the board now, as when the other player acted (D32)
        if (takeBacks() != startedAt) {
            AppLog.info("cast", "Open cast of ${current()?.let { cardName(it, f.cardId) } ?: f.cardId}: a shown board was corrected " +
                "without the game going back (${lastTakeBack()}): the cast is worked out again on the board now")
            startedAt = takeBacks()
        }
        // Checked again once the step being worked out is done
        if (busy) return
        val play = current() ?: return
        if (f.gameId != play.gameId) return
        if (f.board === play.board) return
        // ZON-082, STK-140: with the extras Automatum worked out; the extras' taps still waiting are made after it ([nextTap])
        step(CastOp.Follow(choices(), handWorked?.let { HandChoiceWire(it.way, it.times, it.extras.map { e -> e.key }) }), play)
    }

    /**
     * Sends [op] for the open session ([version]: the flow shown; none when it opens the session) where the flow runs, made on
     * [play] (the board the player acts on, null when the step doesn't read it), and applies its answer unless something
     * replaced it meanwhile. True when it was taken (in-process at once: what the answer says).
     */
    private fun step(op: CastOp, play: TableBoard?, version: Long? = flow?.version): Boolean {
        val run = ++generation
        busy = true
        var result = true
        val base = flow
        val extra = extraStep.also { extraStep = null }
        extraWorking = extra != null
        val opening = op is CastOp.Start || op is CastOp.FromHand || op is CastOp.Begin
        val request = CastRequest(session, if (opening) null else version, play?.values?.number, op)
        port.ask(request, play, { current()?.let(stacks) }) { answer ->
            // Owner problem report 4DKZET: a refusal ("The table changed: cast it again.") says which version the step named
            if (answer is CastAnswer.Refuse || answer is CastAnswer.Drop) AppLog.info("cast", "Cast step ${op::class.simpleName} " +
                "on version ${request.version} (session $session, shown ${flow?.version}) ${if (answer is CastAnswer.Drop) "dropped the cast" else "refused"}: " +
                ((answer as? CastAnswer.Refuse)?.message ?: (answer as CastAnswer.Drop).message) + if (run != generation) " (replaced meanwhile)" else "")
            if (run != generation) return@ask
            extraWorking = false
            // Owner, 2026-11-23: "The table changed: cast it again." told of the player's own cast is a fault
            ((answer as? CastAnswer.Refuse)?.message ?: (answer as? CastAnswer.Drop)?.message)?.takeIf { it == TABLE_CHANGED }?.let {
                Faults.report("CastController", "own cast refused: the table changed", mapOf("step" to (op::class.simpleName ?: "step"),
                    "answer" to (answer::class.simpleName ?: "answer"), "session" to "$session", "version" to "${request.version}",
                    "shown" to "${flow?.version}", "board" to "${request.board}", "now" to "${current()?.values?.number}",
                    "card" to (flow?.cardId ?: starting ?: "-"), "lastTakeBack" to lastTakeBack().take(300)))
            }
            busy = false
            result = apply(answer, play, base)
            extra?.let { extraWorked(it, answer) }
            nextTap()
            previewNow()
            castNext()
        }
        return result
    }

    /** [value] on the board it runs on: [play] (the step's) when [CastFlowValue.fresh], else [base]'s. */
    private fun shownOf(value: CastFlowValue, play: TableBoard?, base: CastShown?): CastShown {
        val on = if (value.fresh) requireNotNull(play) { "A fresh flow without the step's board" }
            else requireNotNull(base) { "A flow step without the flow shown" }.play
        return CastShown(value, on) { port.state(value, on) }
    }

    private fun apply(answer: CastAnswer, play: TableBoard?, base: CastShown?, x: Int? = null): Boolean = when (answer) {
        is CastAnswer.Show -> {
            val p = answer.panel
            val shown = shownOf(p.flow, play, base)
            // STK-055 (push review 2026-12-24): worked out again on a new board and asking what it asked before, it keeps what the player had
            // picked or set for that so far, as far as it still fits
            val again = base != null && p.flow.fresh && asksTheSame(base, shown)
            val candidates = p.selection?.candidates.orEmpty()
            val kept = if (again) picked.filter { it in candidates } else emptyList()
            if (again) AppLog.info("cast", "Cast of ${shown.cardId} worked out again on a new board: the same question (${shown.pending?.id?.value}, asked " +
                "as ${firstAsked ?: base.pending?.id}); ${kept.size} of ${picked.size} picks kept" + (setting?.let { ", X set to $it" } ?: ""))
            previewed = x
            if (!again && shown.pending?.id != base?.pending?.id) setting = null
            firstAsked = when {
                again -> firstAsked ?: base.pending?.id
                shown.pending?.id == base?.pending?.id -> firstAsked
                else -> null
            }
            starting = null
            notice = null
            p.ways?.let { ways = it }
            if (p.ways != null) AutomatumLog.flow(shown.gameId, "cast", "started", shown.cardId)
            listed = p.listed; visible = p.visible
            flow = shown; picked = kept
            announcedMost = p.most.associate { it.decision to HandCasts.Announceable(it.most, it.unpayable, it.untargeted, it.prohibited) }
            selection = p.selection?.selection(); selectionFor = emptyList(); selectionRun++
            // STK-024: with an X being set the payment shown stays until the one for that X follows ([previewNow]): the least X's never shows between
            if (x != null || setting == null) {
                mana = p.mana; paid = p.paid; payment = p.payment; fieldSources = p.fieldSources
                // With Autotap off the picks are what pays, carried to a payment whose cost changed (STK-024)
                if (!autotap && custom) taps.chosen.filter { it in p.mana }.let { kept ->
                    taps = ManaTaps(tapped = p.mana.filterNot { it in kept }, chosen = kept)
                }
            }
            p.hand?.let { handWorked = it; hand = shownHand(it) }
            p.choosing?.let { choosing = it }
            if (p.clear) fail(null)
            if (kept.isNotEmpty()) reselect(shown, confirm = false)
            follow()
            true
        }
        is CastAnswer.Mana -> {
            if (base != null && flow === base) { mana = answer.mana; paid = answer.paid; taps = answer.taps.taps() }
            else AppLog.warn("cast", "Payment: a tap's result came for a flow no longer shown (${base?.cardId}): not applied")
            follow()
            true
        }
        is CastAnswer.Engine -> sendEngine(answer, shownOf(answer.ready, play, base))
        is CastAnswer.Drop -> { drop(answer.message); false }
        is CastAnswer.Refuse -> { notice = answer.message; follow(); false }
        is CastAnswer.Selected, CastAnswer.None -> true
    }

    /** I-D56 step C: sends a complete cast's own inputs on the board the player acts on now (worked out again when it
     * moved on meanwhile); the device shows it at once (its own pending event). */
    private fun sendEngine(planned: CastAnswer.Engine, ready: CastShown): Boolean {
        val play = current() ?: return unsent(ready)
        if (play.board !== ready.board) {
            starting = null
            return step(CastOp.Replan(autotap), play, ready.version)
        }
        val card = ready.cardId
        cancel("sent")
        val route = engineSend ?: run { fail("Casting isn't available here."); return false }
        val refusal = route(planned.inputs) ?: return true
        AutomatumLog.refusal(play.gameId, "cast", "$refusal: ${planned.inputs}")
        // I-D56 §5: a cast that would show hidden cards while the line is tentative waits; its card shakes, saying why (TBL-118)
        val held = org.asyncttwiz.protocol.game.GameDevice.heldOf(refusal)
        shake(card, held?.let(::waitToCatchUp) ?: refusedShakeText(refusal))
        fail(held?.let(::waitToCatchUp))
        return false
    }

    /**
     * The complete cast [ready] can't go out: the player can't act now. STK-210 (problem report G9GAL7; owner, 2027-01-01): where the game
     * went back since it began (the other player's undo arrived while it was worked out), it is dropped as an open one is ([follow]); else it
     * stays open, ready.
     */
    private fun unsent(ready: CastShown): Boolean {
        val back = rewinds() != startedRewinds
        AppLog.warn("cast", "Cast of ${cardName(ready.play, ready.cardId)} (session $session, worked out on ${place(ready.play)}) can't be sent: the player " +
            "can't act now; take-backs $startedAt → ${takeBacks()}, rewinds $startedRewinds → ${rewinds()} (${lastTakeBack().ifEmpty { "none" }}): " +
            if (back) "dropped, the game went back" else "kept open")
        if (back) { drop(TABLE_CHANGED); return false }
        showReady(ready); fail(CANT_ACT)
        return false
    }

    /** Where [play] is, for the log: its board's number, turn and step, who holds priority and the Stack's size. */
    private fun place(play: TableBoard): String = "board ${play.values?.number}" + (play.engine?.state?.let { s ->
        " (turn ${s.turn.number} ${s.turn.step}, priority ${s.priority.holder?.value?.take(8)}, stack ${s.stack.size})" } ?: "")

    /** [done] (complete) shown ready to cast, after a send that couldn't go out yet. */
    private fun showReady(done: CastShown) {
        starting = null
        if (flow == null || flow?.cardId == done.cardId) { flow = done; mana = emptyList(); paid = false; picked = emptyList() }
    }

    /** Applies [change] to the open cast: shown with its open question, or sent when nothing is left to decide. */
    private fun update(change: CastChange): Boolean {
        flow ?: return false
        if (busy) return false
        val c = choices()
        // STK-023 (problem report JHP5PK; owner, 2026-12-31): an answer that leaves only the payment sends the cast, Autotap paying, also in a
        // raised hand card's panel; there a payment made by hand waits for Cast (STK-163), unless Cast itself (STK-140) or the last target on
        // the table (STK-155) gave the answer
        val raised = hand != null && !sends
        // An answer goes on past a hand card's way: its targets are picked on the table from here
        choosing = false
        return step(CastOp.Update(change, c, raised), null)
    }

    private fun targetOf(f: CastShown, options: List<TargetRef>, item: TableItem): TargetRef? {
        if (item.kind == TableItemKind.LIFE) return options.firstOrNull { it == TargetRef.Player(PlayerId(item.owner ?: return null)) }
        val ids = listOfNotNull(item.sourceId, item.cardId)
        return options.firstOrNull { target ->
            when (val ref = f.ref(target)) {
                is MtgRef.Card -> ref.cardId in ids
                is MtgRef.StackItem -> f.board.stackEffects.any { it.id in ids && it.item?.id == ref }
                is MtgRef.Player -> false
            }
        }
    }

    companion object {
        const val BUSY = "Finish the cast first, or drop it with Undo."
        const val TABLE_CHANGED = CastSessions.TABLE_CHANGED
        /** I-D56 §5: the hold text of an action refused because it would show hidden cards while the line is tentative. */
        /** TRN-159, TRN-160 (owner 2026-12-05): what the information rule held back, as its texts say it. */
        fun heldWords(held: org.asyncttwiz.protocol.game.GameDevice.Held): String = when (held) {
            org.asyncttwiz.protocol.game.GameDevice.Held.Cards -> "hidden cards"
            org.asyncttwiz.protocol.game.GameDevice.Held.Random -> "a random result"
            org.asyncttwiz.protocol.game.GameDevice.Held.Both -> "hidden cards or a random result"
        }

        /** TRN-159: the refusal's text for an action the information rule held back for [held]. */
        fun waitToCatchUp(held: org.asyncttwiz.protocol.game.GameDevice.Held): String =
            "Wait for the other player to catch up: this would show you ${heldWords(held)}."

        /** Whether a dropped cast's [message] is shown by shaking its card (a refusal) rather than said (a failure). */
        fun visual(message: String) = message.endsWith("can't be cast now.") || message.endsWith("can't be played now.") ||
            message.endsWith("that can't be done now.") || message.startsWith("Not enough mana") || message.startsWith("The table changed")
        const val CANT_ACT = "You can't cast right now (reviewing the timeline, or offline). The cast stays open."
        /** I-D27: the same for every card in the other player's hand, whatever it is. */
        const val NOT_YOURS = "Only its owner can cast that card."
        const val NOT_ALLOWED = CastSessions.NOT_ALLOWED
        /** STK-024: a payment that can't be made with the mana chosen. */
        fun notPaid(payment: Decision.ManaPayment) = CastSessions.notPaid(payment)
        const val FAILED = CastSessions.FAILED
        const val TAKE_OVER = "Automatum can't take over this board:"

        /** The table's cast sessions, numbered across the page (the engine side keys them by game). */
        private val sessions = org.asyncttwiz.appui.AtomicLong()
        private fun nextSession(): Long = sessions.incrementAndGet()

        /** The ATW card of an engine object, when it is a card. */
        private fun atw(id: ObjectId): String? = (id as? ObjectId.Card)?.card?.value

        fun cardName(play: TableBoard, cardId: String): String = CastSessions.cardName(play, cardId)

        fun land(play: TableBoard, cardId: String): Boolean = CastSessions.land(play, cardId)

        /** Whether [cardId] is in [viewer]'s own hand, which the player at the table sees (CMB-108: not while they only choose [viewer]'s blocks). */
        fun ownHand(play: TableBoard, cardId: String, viewer: String): Boolean {
            val card = play.board.cards.singleOrNull { it.id == cardId } ?: return false
            return play.board.containers.any { it.id == card.containerId && it.zone == PlayZone.HAND && it.accountId == viewer && !it.unseen }
        }

        /** Whether [cardId] is in [viewer]'s hand row (ZON-079): their own hand, or a card from another zone the row shows
         * ([HandRow.cards]); null when Automatum hasn't worked [play] out for [viewer] (not known yet). */
        fun inHandRow(play: TableBoard, cardId: String, viewer: String): Boolean? {
            if (ownHand(play, cardId, viewer)) return true
            if (AutomatumBoards.cached(play, viewer) == null) return null
            return HandRow.cards(play, viewer).any { it.cardId == cardId }
        }

        /** The hand menu's Play with Automatum on (ZON-007): "Play" for a land, "Cast" for anything else, and "Cast" for a
         * card [viewer] can't see face up, whatever it is (I-D27). */
        fun playLabel(play: TableBoard, cardId: String, viewer: String): String {
            val card = play.board.cards.singleOrNull { it.id == cardId } ?: return "Cast"
            if (!CardVisibility.isVisibleFaceUp(play.board, card, viewer)) return "Cast"
            return if (land(play, cardId)) "Play" else "Cast"
        }
    }
}

/**
 * STK-055: whether the cast [now], [before] worked out again on a new board ([CastController.follow]), asks what it asked there: every answer
 * given is still there, and the open question is the same one, whatever its id (the game may have had other inputs meanwhile). A question the
 * new board skips, or an answer it no longer takes, leaves another one open.
 */
internal fun asksTheSame(before: CastShown, now: CastShown): Boolean {
    val was = before.pending ?: return false
    val open = now.pending ?: return false
    return before.begin == now.begin && before.steps.map { it.second } == now.steps.map { it.second } &&
        was.kind == open.kind && was.player == open.player && when (was) {
            is Decision.Targets -> was.slot == (open as Decision.Targets).slot
            is Decision.ChooseObjects -> (open as Decision.ChooseObjects).let { it.cost == was.cost && it.text == was.text }
            is Decision.Modes -> (open as Decision.Modes).options.map { it.text } == was.options.map { it.text }
            is Decision.Announce -> was.name == (open as Decision.Announce).name
            is Decision.Divide -> was.among == (open as Decision.Divide).among
            else -> true
        }
}

/**
 * An open cast as the cast panel and its target bar draw it: the plain data its session's last step
 * answered ([value]) on the board it runs on ([play]), never the flow itself. Its engine state ([state]) is the flow's own
 * in-process, else the page's copy of [play]'s with the flow's changes, worked out once when first read.
 */
class CastShown(val value: CastFlowValue, val play: TableBoard, state: () -> GameState) {
    /** The engine state the cast is at now (full information; the panel names only what the caster may see, I-D27). */
    val state: GameState by lazy(state)
    /** The session's version of this flow. */
    val version: Long get() = value.version
    /** The ATW card being cast or played, or whose ability is activated. */
    val cardId: String get() = value.cardId
    /** [Input.Cast], [Input.PlayLand] or [Input.Activate]. */
    val begin: Input get() = value.begin
    /** Whether this flow activates an ability or takes a special action (not a cast or land play). */
    val activation: Boolean get() = begin is Input.Activate
    /** The open question of the cast itself, null when it is complete. */
    val pending: Decision? get() = value.pending
    val complete: Boolean get() = pending == null
    /** Each answered decision with its answer, in order. */
    val steps: List<Pair<Decision, Answer>> = value.steps.map { it.decision to it.answer }
    /** The engine's open continuation (the announcement the open question is part of). */
    val continuation: arcanum.engine.decision.Continuation? get() = value.continuation
    /** The board the flow runs on. */
    val board: BoardState get() = play.board
    val gameId: String get() = play.gameId

    /** The ATW reference of an engine object or player (target glow, labels). */
    fun ref(target: TargetRef): MtgRef = when (target) {
        is TargetRef.Player -> MtgRef.Player(target.id.value)
        is TargetRef.Object -> when (val id = target.id) {
            is ObjectId.Card -> MtgRef.Card(id.card.value, id.zoneChanges)
            is ObjectId.StackItem -> MtgRef.StackItem(id.id)
        }
    }

    /** The ATW card of an engine object, when it is a card. */
    fun atwCard(id: ObjectId): String? = (id as? ObjectId.Card)?.card?.value
}

/** The table items that glow for the legal targets [refs] (I-D6): cards by id, a Graveyard or Exile pile holding one
 * (tapped, it opens to pick from, i12review #14), Stack entries by id, and the Stack itself when an entry below the top
 * is one (tapped, Manage Stack opens to pick from), players by their life square. */
fun targetGlow(play: TableBoard, refs: List<MtgRef>): Set<String> = refs.flatMap { ref ->
    // UI review round 2 #4 (decided for the owner): a spell on the Stack glows as its entry only, never as its real card
    // (in a hand, STK-001) or the pile holding it
    val entries = play.board.stackEffects.filter { it.item?.id == ref }.map { it.id }
    if (entries.isNotEmpty()) return@flatMap entries
    when (ref) {
        is MtgRef.Player -> listOf("life/${ref.accountId}")
        is MtgRef.Card -> listOf(ref.cardId) + listOfNotNull(play.board.cards.singleOrNull { it.id == ref.cardId }?.containerId
            ?.takeIf { id -> play.board.containers.any { it.id == id && it.zone in PublicPiles.zones } })
        is MtgRef.StackItem -> emptyList()
    }
}.toSet() + listOfNotNull(CombatStackRules.stack(play.board).takeIf { stack ->
    targetEntries(play, refs).any { it != stack.cards.firstOrNull() } }?.id)

/** STK-047: the table items drawn as picked for the picked targets [refs]: cards by id, Stack entries by id, players by
 * their life square (never the pile or the Stack holding one: it may hold other targets still to pick). */
fun targetPicks(play: TableBoard, refs: List<MtgRef>): Set<String> = refs.flatMapTo(HashSet()) { ref ->
    val entries = play.board.stackEffects.filter { it.item?.id == ref }.map { it.id }
    if (entries.isNotEmpty()) return@flatMapTo entries
    when (ref) {
        is MtgRef.Player -> listOf("life/${ref.accountId}")
        is MtgRef.Card -> listOf(ref.cardId)
        is MtgRef.StackItem -> emptyList()
    }
}

/** The Stack entries that are legal targets among [refs]: a spell by its card (its item's object), an ability by its
 * item (I-D6), top first. */
fun targetEntries(play: TableBoard, refs: List<MtgRef>): List<String> {
    val wanted = refs.filter { it !is MtgRef.Player }.toSet()
    val entries = play.board.stackEffects.associateBy { it.id }
    return CombatStackRules.stack(play.board).cards.filter { id -> entries[id]?.item?.id in wanted }
}
