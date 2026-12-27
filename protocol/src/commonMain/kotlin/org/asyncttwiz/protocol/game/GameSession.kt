package org.asyncttwiz.protocol.game

import arcanum.engine.change.Change
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId


/**
 * A device's copy of one game's main line (I-D54 §3, I-D56 §7, §13): it runs the same engine on the same events as the
 * server. The policy of what the device does with it (playback stops, its own passes, assumptions, undo) is
 * [GameDevice]'s; this is the data.
 *
 * - [events] is the main line as the server accepted it, from [lineStart] (a recent point: older events are trimmed) up
 *   to [head]. The player's **local head** ([localHead]) is the newest of them shown; the events after it are
 *   [buffered], received and not shown yet (playback shows them one at a time, [showNext]).
 * - [model] is what the player sees: the state at [localHead], then the device's own events the server hasn't confirmed
 *   yet ([pending]), applied at once (provisional; latency hidden everywhere). Pending events exist only while nothing
 *   is buffered (the device acts at the head) or as the one answer it gave at its local head (a branch, I-D56 §8).
 * - The player's inputs go into a draft event ([begin]): a private flow (a cast being announced) stays in the draft
 *   until it is complete and is then sent as one [Submission] ([send]); [abandon] takes it back. A draft at the local
 *   head while events are buffered is the player's answer at a decision stop: sent as a new line (a branch), it
 *   discards the buffered events.
 * - The server's events come in through [received]: the device's own next pending event is confirmed; another player's
 *   event that is that pending event but for who made it takes its place, the board as it is ([Received.Adopted]); another player's
 *   table-only event on [head] that doesn't touch what the pending events and the draft touch is slipped in under them
 *   (shown at once; the server makes them on it the same way, [Acceptance.commutes]); any other event on [head] drops
 *   whatever the device had pending (the server refuses it: its parent moved) and is buffered; an event on an earlier
 *   main-line event is a branch (the line after it is discarded, and the shown state goes back to it when it was past
 *   it). A rewind ([rewound]) deletes the events after its target. A draft dropped by any of these is abandoned
 *   ([drafting] turns false, [EventBuilder.finished] true). What the model can't follow exactly is [Received.Reload]: the
 *   caller loads the game again.
 */
class GameSession(base: GameModel, baseId: String, events: List<GameEvent>, localHead: String, val me: PlayerId) {
    /** Older constructor: a session at [head] with nothing buffered. */
    constructor(model: GameModel, head: String, me: PlayerId) : this(model, head, emptyList(), head, me)

    /** What the player sees: the state at [localHead] and the [pending] events on it. */
    val model: GameModel = base

    /** The event before the first of [events]: the oldest point the device can go back to without loading. */
    var lineStart: String = baseId
        private set

    private val line = ArrayList<GameEvent>(events)
    /** How many of [line] are applied to [model] (the rest are buffered). */
    private var shown = 0
    private val waiting = ArrayDeque<GameEvent>()
    private var draft: EventBuilder? = null
    private var draftAt: String? = null
    /** The open draft is the player's opening answer at the other player's assumed keep, sent behind the head without a
     * new line (it re-applies, [Reapply]). */
    private var draftReapplies = false
    /** The events the device's own pending branch replaces, and those received on them since (ignored). */
    private val superseded = mutableSetOf<String>()
    /** The events the player's own undo took back on this device before the server's rewind came ([undoLocally]), and
     * those received on them since: the server still takes or has them until it makes the rewind (ignored). */
    private val ghosts = mutableSetOf<String>()

    /** Called with the state before each event played back ([showNext]), for tests' leak oracle. */
    var beforeShow: ((GameState, GameEvent) -> Unit)? = null
    /** Called with the state before each event the device sends ([sendEvent]), for tests' leak oracle. */
    var onSent: ((GameState, GameEvent) -> Unit)? = null

    init {
        val upTo = if (localHead == baseId) 0 else line.indexOfFirst { it.id == localHead } + 1
        require(localHead == baseId || upTo > 0) { "The local head $localHead isn't on the line" }
        repeat(upTo) { model.apply(line[shown++]) }
    }

    /** The newest main-line event shown to the player. */
    val localHead: String get() = if (shown == 0) lineStart else line[shown - 1].id

    /** The main line's newest event as this device knows it. */
    val head: String get() = line.lastOrNull()?.id ?: lineStart

    /** The main line after [lineStart] up to [head], oldest first. */
    val events: List<GameEvent> get() = line.toList()

    /** The events shown to the player: the main line up to [localHead], then [pending]: a view without a copy of the line
     * (games reach 10k+ events), valid until the session changes next. */
    fun shownView(): List<GameEvent> {
        val n = shown
        val w = waiting.toList()
        return object : AbstractList<GameEvent>() {
            override val size: Int get() = n + w.size
            override fun get(index: Int): GameEvent = if (index < n) line[index] else w[index - n]
        }
    }

    /** The received events past [localHead], not shown yet. */
    val buffered: List<GameEvent> get() = line.subList(shown, line.size).toList()

    /** [buffered] as a view without a copy (a repeat of 200 rounds holds over a thousand), valid until the session changes next. */
    val ahead: List<GameEvent> get() = line.subList(shown, line.size)

    /** Whether events past the local head are waiting to be shown. */
    val behind: Boolean get() = shown < line.size

    /** The device's own events sent and not yet confirmed, oldest first. */
    val pending: List<GameEvent> get() = waiting.toList()

    /** The event a new draft is made on: the last pending event, else [localHead]. */
    val tip: String get() = waiting.lastOrNull()?.id ?: localHead

    /** Whether a draft is open ([begin]). */
    val drafting: Boolean get() = draft != null

    /** The engine steps of the open draft so far. */
    val drafted: List<EngineStep> get() = draft?.engineSteps.orEmpty()

    /** Whether [id] is [lineStart] or on [events]. */
    fun knows(id: String): Boolean = id == lineStart || line.any { it.id == id }

    /** The index in [events] of [id] (−1 for [lineStart]), or null when unknown. */
    fun indexOf(id: String): Int? = if (id == lineStart) -1 else line.indexOfFirst { it.id == id }.takeIf { it >= 0 }

    /** The main-line events after [id] up to [head] (null when [id] isn't known). */
    fun after(id: String): List<GameEvent>? = indexOf(id)?.let { line.subList(it + 1, line.size).toList() }

    /**
     * Opens the draft of a new event [id] on [tip]; its inputs and table changes apply to [model] as they are made.
     * [newLine]: the draft starts that line as its first step (a branch at the local head while events are buffered,
     * I-D56 §8). Behind the head only a draft at the local head is made, and only one that starts a line is sent. [reshuffle]: the
     * line reshuffles the libraries (the game's switch for its kind, HIS-042).
     */
    fun begin(id: String, newLine: Int? = null, reapplies: Boolean = false, reshuffle: Boolean = true): EventBuilder {
        check(draft == null) { "A draft is open" }
        if (behind) check(waiting.isEmpty()) { "Behind the head, only a branch at the local head is made" }
        return EventBuilder(model, id, tip, me.value).also { b ->
            newLine?.let { b.startLine(it, reshuffle) }
            draft = b; draftAt = tip; draftReapplies = reapplies
        }
    }

    /** Ends the draft: it becomes a pending event, and the submission to send for it. A branch discards the buffered
     * events (they are the line it replaces). */
    fun send(): Submission = submission(sendEvent())

    /**
     * What to send for [event], the last of the [pending] ones or one made beside them: with whether its author is asked every choice also where an event still waiting before it
     * said that ([GameEvent.everyChoice]), or one there leaves them asked: the server may take another player's same event in the place of that one ([Acceptance.Confirmed.alias]), which says
     * nothing of it, or ends it where it starts a line. Where the state has it already it changes nothing ([arcanum.engine.Host.askEveryChoice]).
     */
    fun submission(event: GameEvent): Submission = Submission.of(event).let { own ->
        val before = waiting.takeWhile { it.id != event.id }
        if (own.everyChoice != null || own.acts.none { it is Act.Perform } || before.isEmpty()) own
        else own.copy(everyChoice = before.lastOrNull { it.everyChoice != null }?.everyChoice ?: true.takeIf { me in model.engine.askedEveryChoice })
    }

    /** [send], returning the event made. */
    fun sendEvent(): GameEvent {
        val builder = checkNotNull(draft) { "No draft is open" }
        check(!behind || builder.startsLine || draftReapplies) { "Behind the head only a branch is sent" }
        draft = null; draftAt = null; draftReapplies = false
        val event = builder.build()
        onSent?.let { hook -> hook(model.copy().also { it.revert(event) }.engine, event) }
        while (behind) superseded += line.removeAt(line.lastIndex).id
        waiting.addLast(event)
        return event
    }

    /** The open draft as made so far ([EventBuilder.provisional]), null when none is open. */
    fun draftEvent(): GameEvent? = draft?.provisional()

    /** Takes the open draft back, if any. */
    fun abandon() {
        draft?.abandon()
        draft = null; draftAt = null; draftReapplies = false
    }

    /** One acting point at once: [input] (the other player's, assumed, when [assumed]: I-D56 §3), the random answers
     * from the line's stream that follow it, and [table] changes (I-D35); starting [newLine] first when given (a
     * branch, or the line a rewind left due, [Rewind.lineDue]). */
    fun act(id: String, input: Input?, table: List<TableChange> = emptyList(), assumed: Boolean = false, newLine: Int? = null,
        reshuffle: Boolean = true): Submission {
        val builder = begin(id, newLine, reshuffle = reshuffle)
        try {
            if (input != null) {
                builder.perform(input, assumedBy = if (assumed) me else null)
                builder.answerRandoms()
            }
            table.forEach(builder::table)
        } catch (e: RuntimeException) {
            abandon()
            throw e
        }
        return send()
    }

    /** Shows the next buffered event (playback): it is applied to [model] and becomes the local head. */
    fun showNext(): GameEvent {
        check(behind && draft == null && waiting.isEmpty()) { "Nothing to show" }
        val event = line[shown]
        beforeShow?.invoke(model.engine, event)
        model.apply(event)
        shown++
        return event
    }

    /**
     * Macros (owner, 2026-12-23): the view goes back to the shown main-line event [target]; the line stays as it is, so the
     * events after it wait to be shown again ([buffered]). Returns those events, oldest first; null when it can't go back
     * exactly (the caller loads the game again) or isn't at rest there (a draft or events of the device's own are open).
     */
    fun stepBack(target: String): List<GameEvent>? {
        if (draft != null || waiting.isNotEmpty() || superseded.isNotEmpty()) return null
        val at = indexOf(target)?.takeIf { it < shown - 1 } ?: return null
        val back = line.subList(at + 1, shown).toList()
        for (e in back.asReversed()) {
            model.revert(e)
            if (model.stale) return null
        }
        shown = at + 1
        return back
    }

    /** What [received], [refused] and [rewound] did. */
    sealed interface Received {
        /** The device's own pending event, as the server stored it. */
        data object Confirmed : Received
        /** The other player's event that is the device's own first pending event [mine] but for who made it
         * ([Acceptance.duplicate]: their assumption of the player's answer, or their own answer the player's device
         * assumed): it takes [mine]'s place on the line with the board as it is; the server drops [mine] as its
         * duplicate (owner 2026-11-07, SYS-077). */
        data class Adopted(val mine: GameEvent) : Received
        /** Another event on [head], buffered; [dropped] are the device's events (and draft) it replaced. */
        data class Applied(val dropped: List<GameEvent>, val draftDropped: Boolean) : Received
        /**
         * The main line changed before [head] (a branch, or a rewind): [discarded] are the events no longer on it, oldest
         * first, [takenBack] those of them the player had been shown (the model went back to the point where the line
         * changed), [dropped] the device's own pending events.
         */
        data class Changed(val discarded: List<GameEvent>, val takenBack: List<GameEvent>, val dropped: List<GameEvent>) : Received
        /** Already known (a repeated delivery). */
        data object Known : Received
        /** Not on this line, or not reachable exactly from here: load the game again. */
        data object Reload : Received
    }

    /** The server's accepted [event]. */
    fun received(event: GameEvent): Received {
        if (knows(event.id) || event.id in superseded || event.id in ghosts) return Received.Known
        // An event the server took before the player's own undo, on what the undo takes back
        if (event.parentId in ghosts) { ghosts += event.id; return Received.Known }
        // An event the server took before the device's own branch, on the line the branch replaces
        if (event.parentId in superseded) { superseded += event.id; return Received.Known }
        val first = waiting.firstOrNull()
        if (first != null && first.id == event.id) {
            if (first != event) return Received.Reload
            waiting.removeAt(0)
            if (waiting.isEmpty()) superseded.clear()
            line += event
            shown++
            return Received.Confirmed
        }
        // Behind the head (no pending events), a new event is buffered; a draft at the local head stays
        if (event.parentId == head && behind) {
            line += event
            return Received.Applied(emptyList(), false)
        }
        if (event.parentId == head) {
            adopt(event)?.let { return it }
            slip(event)?.let { return it }
            val hadDraft = draft != null
            val dropped = dropPending() ?: return Received.Reload
            line += event
            return Received.Applied(dropped, hadDraft)
        }
        // A branch at an earlier main-line event (I-D56 §8)
        val at = indexOf(event.parentId) ?: return Received.Reload
        val changed = cut(at + 1) ?: return Received.Reload
        line += event
        return changed
    }

    /**
     * Another player's [event] on [head] while the device acts there: when it is table-only and commutes with the first
     * pending events (or, with none pending, the draft: [Acceptance.commutes]), it goes in under them (applied to the
     * shown state and shown: it touches nothing they touch), and the first of them is now made on it, as the server
     * makes it (I-D56 §6: such events never make an input stale). The pending events from the first that doesn't
     * commute are dropped with the draft (the server refuses them). Null when nothing commutes (the caller drops all).
     */
    private fun slip(event: GameEvent): Received? {
        val open = draft
        if ((waiting.isEmpty() && open == null) || behind || !Acceptance.commutes(event, emptyList())) return null
        val keep = waiting.indexOfFirst { !Acceptance.commutes(event, it.table) }.let { if (it < 0) waiting.size else it }
        val draftKept = open != null && keep == waiting.size && Acceptance.commutes(event, open.tableChanges)
        if (keep == 0 && !draftKept) return null
        if (!draftKept) abandon()
        val dropped = waiting.drop(keep)
        for (e in dropped.asReversed()) {
            model.revert(e)
            if (model.stale) return Received.Reload
        }
        repeat(dropped.size) { waiting.removeAt(waiting.lastIndex) }
        beforeShow?.invoke(model.engine, event)
        try { model.apply(event) } catch (_: IllegalStateException) { return Received.Reload }
        line += event
        shown++
        if (waiting.isNotEmpty()) waiting[0] = waiting[0].copy(parentId = event.id)
        else if (draftKept && open != null) { open.parentId = event.id; draftAt = event.id }
        return Received.Applied(dropped, open != null && !draftKept)
    }

    /**
     * Owner 2026-11-07 (SYS-077): another player's [event] on [head] that is the device's first pending event but for who
     * made it: their device's assumption of the player's answer that the player's own same answer crossed on the wire, or
     * their own answer that this device assumed for them ([Acceptance.duplicate], the server's rule: it drops the
     * pending event as the duplicate and takes the events made on it on [event]). It takes the pending event's place:
     * shown, with the board, the later pending events and the open draft as they are (nothing taken back or made
     * again); the next pending event, or the draft, is now made on it. Null when it isn't such an event, or when its
     * changes differ from the pending event's after all (then it is dropped as any event on [head] drops them). All they may differ
     * in is which players are asked every choice from it on (STK-277: each says that only of themselves).
     */
    private fun adopt(event: GameEvent): Received.Adopted? {
        val mine = waiting.firstOrNull() ?: return null
        if (behind || mine.parentId != event.parentId || event.author == me.value) return null
        val theirs = event.assumed
        val own = mine.assumed
        // Their assumption of the player's own first input, or the player's assumption of their own first input
        val crossed = (theirs != null && own == null && theirs.assumedBy != me) || (theirs == null && own?.assumedBy == me)
        if (!crossed || !Acceptance.duplicate(Submission.of(mine), event)) return null
        fun rest(e: GameEvent) = e.engine?.changes.orEmpty().filterNot { it is Change.AskedEveryChoice }
        if (event.engine?.timestampBefore != mine.engine?.timestampBefore || rest(event) != rest(mine) || event.table != mine.table) return null
        waiting.removeAt(0)
        line += event
        shown++
        if (waiting.isNotEmpty()) waiting[0] = waiting[0].copy(parentId = event.id)
        else draft?.let { it.parentId = event.id; draftAt = event.id }
        askedAsIn(event, mine)
        return Received.Adopted(mine)
    }

    /**
     * [event] took the place of the device's [mine] ([adopt]): who is asked every choice from here on is as [event] left it. What [mine] said of the player themselves the next of
     * the events made on it says now, as the server makes that one ([submission]); with none there to say it, the state goes back and their next event says it.
     */
    private fun askedAsIn(event: GameEvent, mine: GameEvent) {
        fun said(e: GameEvent) = e.engine?.changes.orEmpty().filterIsInstance<Change.AskedEveryChoice>().associateBy { it.player }
        val was = said(mine)
        val now = said(event)
        for (player in was.keys + now.keys) {
            // Both were made on the same state
            val before = (was[player] ?: now.getValue(player)).before
            val after = was[player]?.after ?: before
            val theirs = now[player]?.after ?: before
            if (after == theirs) continue
            val change = Change.AskedEveryChoice(player, before = theirs, after = after)
            if (player == me && sayNext(change)) continue
            draft?.forgetKept()
            model.changing()
            model.engine.apply(change.inverse())
        }
    }

    /** The first of the [pending] events that can, else the open draft, says [said] ([saying]): the state after them stays as it is. */
    private fun sayNext(said: Change.AskedEveryChoice): Boolean {
        for ((i, event) in waiting.withIndex()) {
            val part = event.engine ?: continue
            waiting[i] = event.copy(engine = part.copy(steps = saying(part.steps, said) ?: continue))
            return true
        }
        return draft?.say(said) == true
    }

    /** What [reapplied] did: [takenBack] are the old line's events the player had been shown and that weren't made again
     * (taken back as a branch), [dropped] the device's own pending events, [carried] whether the local head moved to the
     * event made again from its own. */
    class Reapplied(val takenBack: List<GameEvent>, val dropped: List<GameEvent>, val carried: Boolean, val discarded: List<GameEvent>)

    /**
     * HIS-115, HIS-116: the server re-applied this player's line after main-line event [parent]: on the other player's
     * opening move (the first of [made]), or on the point their rewind to [parent] landed on (spec §3.6); [made] (that
     * move, or the rewind's table-only events, then the events made again from the old line's, [GameEvent.carriedFrom])
     * replaces the line after [parent]. The shown state follows without a take-back of what stands: it goes to the event
     * made from the one the local head was on, or, when that one was taken back, to the last event made (the branch
     * point). The pending events are dropped (the server refuses them as stale). Null when it can't follow exactly.
     */
    fun reapplied(parent: String, made: List<GameEvent>): Reapplied? {
        if (superseded.isNotEmpty()) return null
        val at = indexOf(parent) ?: return null
        if (made.withIndex().any { (i, e) -> e.parentId != (if (i == 0) parent else made[i - 1].id) }) return null
        val was = localHead
        val old = line.subList(at + 1, line.size).toList()
        val shownOld = old.take((shown - at - 1).coerceAtLeast(0))
        val changed = cut(at + 1) ?: return null
        line += made
        val carried = made.lastOrNull { it.carriedFrom != null && it.carriedFrom == was }
        val target = when {
            carried != null -> carried.id
            shownOld.isEmpty() -> null
            else -> made.lastOrNull()?.id ?: parent
        }
        if (target != null) while (localHead != target) {
            val next = line[shown]
            beforeShow?.invoke(model.engine, next)
            try { model.apply(next) } catch (_: IllegalStateException) { return null }
            shown++
        }
        val again = made.mapNotNull { it.carriedFrom }.toSet()
        return Reapplied(shownOld.filter { it.id !in again }, changed.dropped, carried != null, old)
    }

    /** Whether [id] is an event the device's own pending branch replaced (the line it discards). */
    fun supersedes(id: String): Boolean = id in superseded

    /** The server's rewind (I-D56 §10): the main line's events after [target] are deleted, then [events] (the new line's
     * first event and those added again after it) follow it. */
    fun rewound(target: String, events: List<GameEvent>): Received {
        ghosts.clear()
        val at = indexOf(target) ?: return Received.Reload
        val changed = cut(at + 1) ?: return Received.Reload
        for (event in events) {
            if (event.parentId != head) return Received.Reload
            line += event
        }
        return changed
    }

    /**
     * SYS-025 (owner, 2026-11-08): the player's own free undo to [target] (the local head or a shown main-line event) shown
     * at once: the open draft, the pending events and the main-line events after [target] are taken back, as the server's
     * rewind will take them; until it comes they are ghosts: the server's confirmations of them and events made on them
     * are ignored ([received]), a refusal of one is nobody's ([ghost]). Null (nothing changed) when [target] isn't shown
     * or the device is behind or branching; [Received.Reload] when the model can't go back exactly.
     */
    fun undoLocally(target: String): Received? {
        if (behind || superseded.isNotEmpty()) return null
        val at = indexOf(target)?.takeIf { it < shown } ?: return null
        val changed = cut(at + 1) ?: return Received.Reload
        ghosts += changed.discarded.map { it.id } + changed.dropped.map { it.id }
        return changed
    }

    /** Whether [id] is an event the player's own undo took back before the server's rewind came ([undoLocally]). */
    fun ghost(id: String): Boolean = id in ghosts

    /** The server made the player's own undos shown here ([undoLocally]): what they took back is gone there too. */
    fun undone() = ghosts.clear()

    /** HIS-297: [events], a line that stands again after an undo of the player's own, which they went back past meanwhile: they are ghosts as what
     * that further undo took back is, until the server's rewind for it comes. */
    fun ignore(events: List<GameEvent>) { events.mapTo(ghosts) { it.id } }

    /** Cuts the line to its first [keep] events, the model going back when it showed more: null when it can't exactly. */
    private fun cut(keep: Int): Received.Changed? {
        if (superseded.isNotEmpty()) return null
        abandon()
        val dropped = dropPending() ?: return null
        val discarded = line.subList(keep, line.size).toList()
        val takenBack = line.subList(keep, shown.coerceAtLeast(keep)).toList()
        for (e in takenBack.asReversed()) {
            model.revert(e)
            if (model.stale) return null
        }
        shown = minOf(shown, keep)
        repeat(line.size - keep) { line.removeAt(line.lastIndex) }
        return Received.Changed(discarded, takenBack, dropped)
    }

    /** Reverts and drops the pending events and the draft: the events dropped, or null when the model can't go back. */
    private fun dropPending(): List<GameEvent>? {
        abandon()
        val dropped = waiting.toList()
        for (e in dropped.asReversed()) {
            model.revert(e)
            if (model.stale) return null
        }
        waiting.clear()
        return dropped
    }

    /** The server refused the device's event [id]: it and every pending event made on it are taken back (and the open
     * draft, made on them): [Received.Applied] with the events dropped (none when [id] was dropped already), after
     * which [model] is the state at the last event still pending, or at [localHead]; or [Received.Reload]. */
    fun refused(id: String): Received {
        val at = waiting.indexOfFirst { it.id == id }
        if (at < 0) return Received.Applied(emptyList(), false)
        // A refused branch: the line it replaced is gone from this copy
        if (superseded.isNotEmpty()) return Received.Reload
        val hadDraft = draft != null
        abandon()
        val dropped = waiting.drop(at)
        for (e in dropped.asReversed()) {
            model.revert(e)
            if (model.stale) return Received.Reload
        }
        repeat(dropped.size) { waiting.removeAt(waiting.lastIndex) }
        return Received.Applied(dropped, hadDraft)
    }

    /**
     * The state at main-line event [id] (a copy; [model] is unchanged): from the shown state, taking back the pending
     * events and then reverting or applying along the line. Null when [id] isn't known or can't be reached exactly (more
     * than [GameModel.KEPT_DROPS] turns back: the server has it).
     */
    fun stateAt(id: String): GameModel? {
        check(draft == null) { "A draft is open" }
        val target = indexOf(id) ?: return null
        val copy = model.copy()
        for (e in waiting.reversed()) { copy.revert(e); if (copy.stale) return null }
        var at = shown - 1
        while (at > target) { copy.revert(line[at--]); if (copy.stale) return null }
        while (at < target) copy.apply(line[++at])
        return copy
    }

    /** The state at [head] (a copy): the shown state with the buffered events applied, or the pending ones at the tip. */
    fun headModel(): GameModel {
        check(draft == null) { "A draft is open" }
        val kept = headKept?.takeIf { behind && waiting.isEmpty() }?.let { (id, at) -> indexOf(id)?.takeIf { it >= shown - 1 }?.let { it + 1 to at } }
        headKept = null
        val (from, at) = kept ?: (shown to model.copy())
        for (i in from until line.size) at.apply(line[i])
        if (!behind || waiting.isNotEmpty()) return at
        headKept = line.last().id to at
        return at.copy()
    }

    /** The state at [head] worked out last while events wait to be shown, and the event it is at: while the line only grows it is worked out on
     * from there (another player's repeat of a macro arrives event by event, over a thousand of them). Never handed out. */
    private var headKept: Pair<String, GameModel>? = null

    /** Forgets the events up to [id] (shown, before the local head): [lineStart] moves to it. */
    fun trim(id: String) {
        val at = indexOf(id) ?: return
        if (at < 0 || at >= shown) return
        line.subList(0, at + 1).clear()
        shown -= at + 1
        lineStart = id
    }
}
