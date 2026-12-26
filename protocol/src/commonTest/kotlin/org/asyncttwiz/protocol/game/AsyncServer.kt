package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.setup.StartOptions
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.replaceEach

/**
 * A server holding one game in memory as the server does (I-D54 phase 3, I-D56 step A): the tree of events with
 * checkpoints, the main line's head, each player's local head, the line counter and the warm state; submissions go
 * through [Acceptance], rewinds through [Rewind]. Devices make their events on copies of the states they show.
 */
internal class AsyncServer(val games: EngineGames, every: Int = 16) {
    val store = InMemoryHistory("root", games.codec.encodeModel(initial(games)))
    val history = GameHistory(store, games.codec, every)
    var head = "root"
        private set
    var lines = 0
        private set
    /** HIS-042: the line counter's line is a branch's (HIS-194), as the server keeps it ([EngineSnapshot.lineBranch]). */
    var lineBranch = false
        private set
    val heads = mutableMapOf<PlayerId, String>()
    /** The open undo request (I-D56 §10): only a concession is taken while it is. */
    var request: org.asyncttwiz.protocol.EngineRewindRequest? = null
    private var warm: LiveState? = null
    /** HIS-297: the last event of the line each branch discarded, by the branch's event, as the server stores it with that. */
    val left = mutableMapOf<String, String>()
    /** HIS-297: the undo request that went with that line (HIS-210), by the branch's event. */
    private val requestLeft = mutableMapOf<String, org.asyncttwiz.protocol.EngineRewindRequest>()
    /** Where a branch took a player's local head back from, until they are shown anything after it, as the server keeps it (HIS-106). */
    val takenBackFrom = mutableMapOf<PlayerId, String>()
    /** Submissions dropped as duplicates of main-line events, by id ([Acceptance.Confirmed.alias]), as the server keeps them. */
    val aliases = mutableMapOf<String, String>()
    /** The game's assume reveal settings (LOB-135) the information rule honours; nothing relaxed unless a test says. */
    var reveals: org.asyncttwiz.protocol.AssumeReveals = org.asyncttwiz.protocol.AssumeReveals.NONE
    /** The players on Quick now (SYS-063): any device may answer their one-answer questions; none unless a test says. */
    var quick: Set<PlayerId> = emptySet()
    /** Each player's autoplay as the server counts it (owner 2026-12-06): none unless a test says. */
    var autoplay: Map<PlayerId, Autoplay> = emptyMap()
    private var ids = 0
    val alice get() = games.alice
    val bob get() = games.bob

    /** The game's start, made by the server itself: both local heads at it (each player is shown their opening);
     * [handSizes]: opening hands other than seven cards. */
    fun start(starter: PlayerId = alice, handSizes: Map<PlayerId, Int> = emptyMap(), freeFirstMulligan: Boolean? = null): GameEvent {
        val model = history.stateAt("root")
        val builder = EventBuilder(model, "start", "root", starter.value)
        builder.perform(Input.StartGame(StartOptions(startingPlayer = starter, simultaneousMulligans = true, handSizes = handSizes, freeFirstMulligan = freeFirstMulligan)))
        builder.answerRandoms()
        val event = builder.build()
        add(event, model)
        heads[alice] = event.id; heads[bob] = event.id
        return event
    }

    private fun add(event: GameEvent, model: GameModel) {
        store.add(event, history.checkpointFor(store.depthOfParent(event) + 1, model))
        head = event.id
        warm = LiveState(event.id, model)
    }

    /** Takes [submission] by [author]: the result, or the refusal. Branches move the local heads on the discarded line
     * back to the branch point. */
    fun submit(submission: Submission, author: PlayerId): Result<Acceptance.Result> = try {
        val oldHead = head
        val result = Acceptance.accept(history, head, warm, submission, author, heads, lines + 1, rewind = request,
            aliases = aliases, reveals = reveals, ids = { "r${++ids}" }, quick = quick, lineBranch = lineBranch, autoplay = autoplay)
        when (result) {
            is Acceptance.Reapplied -> {
                // As the server: the event and the re-made line after it; local heads on the old line go to the events made
                // from theirs, or back to the branch point when theirs was taken back (HIS-115, HIS-116)
                val event = result.event
                val gone = MainLine.after(history, oldHead, event.parentId)!!.map { it.id }.toSet()
                val made = listOf(event) + result.reapply.events
                var model = history.stateAt(event.parentId)
                for (e in made) {
                    model.apply(e)
                    store.add(e, history.checkpointFor(store.depthOfParent(e) + 1, model))
                }
                head = made.last().id
                warm = result.live
                heads[author] = event.id
                val carried = result.reapply.events.associateBy { it.carriedFrom }
                heads.replaceEach { _, h -> if (h in gone) carried[h]?.id ?: head else h }
                if (result.reapply.stoppedAt != null) { lines = result.nextLine; lineBranch = true }
                request = null
            }
            is Acceptance.Accepted -> {
                val event = result.event
                if (result.discarded != null) {
                    val gone = MainLine.after(history, oldHead, event.parentId)!!.map { it.id }.toSet()
                    request?.takeIf { Acceptance.requestDiscarded(it, heads, gone) }?.let { requestLeft[event.id] = it }
                    heads.forEach { (p, h) -> if (h in gone) takenBackFrom[p] = h }
                    heads.replaceEach { _, h -> if (h in gone) event.parentId else h }
                    left[event.id] = oldHead
                }
                event.startsLine?.let { lines = it; lineBranch = result.discarded != null }
                store.add(event, history.checkpointFor(store.depthOfParent(event) + 1, result.live.model))
                head = event.id
                warm = result.live
                if (result.authorHead) { heads[author] = event.id; takenBackFrom -= author }
                // A concession ends an open undo request; so does a branch past it (only those are taken while one is open, HIS-210)
                request = null
            }
            is Acceptance.Confirmed -> {
                heads[author] = result.event
                takenBackFrom -= author
                result.alias?.let { aliases[it] = result.event }
            }
        }
        Result.success(result)
    } catch (refusal: Refusal) {
        // As the server: the state the refusal worked on stays warm, moved back to the head
        warm = refusal.state?.let { LiveState(head, history.move(it.model, it.at, head)) }
        Result.failure(refusal)
    }

    /** [player]'s device showed the main line up to [id]. */
    fun seen(player: PlayerId, id: String) {
        val after = MainLine.after(history, head, heads.getValue(player))!!
        check(id == heads[player] || after.any { it.id == id }) { "$id isn't ahead of ${player.value}'s local head" }
        heads[player] = id
        takenBackFrom -= player
    }

    /** [player]'s next stop with [mode]. */
    fun nextStop(player: PlayerId, mode: ResponseMode = ResponseMode.AutoSkip): NextStop.Stop? {
        val local = heads.getValue(player)
        return NextStop.of(stateAt(local), local, MainLine.after(history, head, local)!!, player, mode)
    }

    /** Why [player]'s rewind to [target] needs a request, or null when it is free. */
    fun rewindNeeds(player: PlayerId, target: String, passes: Boolean = false, before: String? = null): String? {
        // HIS-210: [before], where the undo branches past the other player's request, and the line from it isn't judged
        val after = MainLine.after(history, head, target)!!.let { a -> if (before == null) a else a.takeWhile { it.id != before } }
        return Rewind.requestNeeded(stateAt(target), target, after, player, heads.filterKeys { it != player }.values.toList(), passes, heads[player])
    }

    /** HIS-297, as the server: whether [player]'s undo to [target] is one they made already ([Rewind.madeAlready]). */
    fun madeAlready(player: PlayerId, target: String): Boolean =
        Rewind.madeAlready(stateAt(target), target, MainLine.after(history, head, target)!!, heads[player], lines)

    /** Takes the main line back to just after [target] (free or approved), as the server does: its events go, a new
     * line is due there (the next event starts it), and local heads past the target move to the new head; the other
     * players' table-only events that may stand are added again (the first starting the line). Closes an open undo
     * request. Returns the events added. */
    /** What the last [rewind] made again when it re-applied the other player's line (HIS-115), else null. */
    var rewound: Rewind.Reapplied? = null
        private set
    /** HIS-297: why the last [rewind] left the line an answer had left where it is, or null (it stood again, or there was none). */
    var away: String? = null
        private set

    fun rewind(player: PlayerId, target: String, branch: Boolean = false): List<GameEvent> {
        val after = MainLine.after(history, head, target)!!
        val gone = after.map { it.id }.toSet()
        val at = Rewind.reapplies(history.stateAt(target), after, player)
        away = null
        if (at == null && !branch) when (val line = Rewind.standsAgain(history.stateAt(target), after, player) { left[it] }) {
            is Rewind.Left.Again -> return standsAgain(player, target, after, line)
            is Rewind.Left.Away -> away = line.why
            null -> {}
        }
        store.remove(gone)
        val model = history.stateAt(target)
        lines++; lineBranch = branch
        head = target
        warm = LiveState(target, model)
        var n = 0
        rewound = null
        if (at != null) {
            // HIS-115: inside the player's opening, before the other player's assumed keep about them: that line is made again
            val r = Rewind.reapply(model, target, after, at, player, lines, { "line${lines}s${n++}" }, reshuffle = reveals.reshuffleOnUndo) { add(it, model) }
            val states = r.atBase
            for (e in r.reapply.events) {
                states.apply(e)
                store.add(e, history.checkpointFor(store.depthOfParent(e) + 1, states))
                head = e.id
            }
            warm = LiveState(head, model)
            val carried = r.reapply.events.associateBy { it.carriedFrom }
            heads.replaceEach { p, h -> when {
                p == player -> if (h in gone || h == target) r.base else h
                h in gone -> carried[h]?.id ?: head
                else -> h
            } }
            request = null
            rewound = r
            return r.standing + r.reapply.events
        }
        val events = Rewind.again(model, target, after, player, lines, { "line${lines}s${n++}" },
            reshuffle = if (branch) reveals.reshuffleOnBranch else reveals.reshuffleOnUndo) { add(it, model) }
        heads.replaceEach { _, h -> if (h in gone || h == target) head else h }
        request = null
        return events
    }

    /** HIS-297, as the server: the line [player]'s answer had left stands again ([Rewind.standsAgain]). */
    private fun standsAgain(player: PlayerId, target: String, after: List<GameEvent>, line: Rewind.Left.Again): List<GameEvent> {
        val stays = after.take(line.at)
        val gone = after.drop(line.at)
        val base = stays.lastOrNull()?.id ?: target
        val old = MainLine.after(history, line.head, base)!!
        store.remove(gone.map { it.id }.toSet())
        lines++; lineBranch = false
        val model = history.stateAt(line.head)
        head = line.head
        warm = LiveState(head, model)
        var n = 0
        val kept = Rewind.again(model, line.head, gone, player, lines, { "line${lines}s${n++}" }, reshuffle = reveals.reshuffleOnUndo) { add(it, model) }
        val events = stays + old + kept
        val ids = gone.map { it.id }.toSet()
        for (p in heads.keys.toList()) heads[p] = when {
            p == player -> target
            // They were shown what goes: the undo first, then on from the point the answer left the line at. Not whose undo request opens again: it is where they asked from (HIS-210)
            heads.getValue(p) in ids && requestLeft[gone.first().id]?.by != p.value -> base
            else -> Rewind.standsAt(p, takenBackFrom[p] ?: heads.getValue(p), base, events)
        }
        takenBackFrom.clear()
        request = requestLeft[gone.first().id]
        rewound = null
        return events
    }

    /** SYS-215, as the server: its admin takes the main line back to just after [target]: one event, the record of it, follows and starts a new line. */
    fun adminRewind(target: String): GameEvent {
        val gone = MainLine.after(history, head, target)!!.map { it.id }.toSet()
        val from = head
        store.remove(gone)
        val model = history.stateAt(target)
        lines++; lineBranch = false
        val builder = EventBuilder(model, "admin$lines", target, TableChange.AdminRewind.AUTHOR)
        builder.startLine(lines, reveals.reshuffleOnUndo)
        builder.table(TableChange.AdminRewind(from, model.engine.turn.number, model.engine.turn.step, "stuck"))
        val event = builder.build()
        add(event, model)
        heads.replaceEach { _, h -> if (h in gone) target else if (h == target) event.id else h }
        takenBackFrom.clear()
        request = null
        return event
    }

    fun state(): GameModel = warm?.takeIf { it.at == head }?.model?.copy() ?: history.stateAt(head)
    fun stateAt(id: String): GameModel = history.stateAt(id)
    fun line(): List<GameEvent> = MainLine.after(history, head, "root")!!

    // ---- Devices

    /**
     * What a device makes for [author] on [model] at [parent] (the device's own copy is used): [input] (assumed when
     * [assumed]), then [follow]'s further inputs of the author's own flow (a cast's choices), then the line's random
     * answers; [newLine] starts a line first (a branch).
     */
    fun make(model: GameModel, parent: String, author: PlayerId, input: Input, assumed: Boolean = false, newLine: Int? = null,
        follow: (GameModel) -> Input? = { null }, reshuffle: Boolean = reveals.reshuffleOnBranch): Pair<Submission, GameEvent> {
        val builder = EventBuilder(model, "e${++ids}", parent, author.value)
        newLine?.let { builder.startLine(it, reshuffle) }
        builder.perform(input, assumedBy = if (assumed) author else null)
        builder.answerRandoms()
        while (true) {
            val next = follow(model) ?: break
            builder.perform(next)
            builder.answerRandoms()
        }
        val event = builder.build()
        return Submission.of(event) to event
    }

    /** [author]'s own input at the head, made on a copy of the head's state and submitted. */
    fun act(author: PlayerId, input: Input, assumed: Boolean = false, follow: (GameModel) -> Input? = { null }): Result<Acceptance.Result> {
        // A device's engine refuses what the server's would: nothing is sent
        val model = state()
        val (submission, made) = try { make(model, head, author, input, assumed, newLine = Rewind.lineDue(model, lines), follow = follow,
            reshuffle = reveals.reshuffles(lineBranch)) }
            catch (e: IllegalArgumentException) { return Result.failure(e) } catch (e: IllegalStateException) { return Result.failure(e) }
        return submit(submission, author).also { r ->
            val accepted = r.getOrNull() as? Acceptance.Accepted
            if (accepted != null) check(accepted.event == made) { "the server made another event than the device" }
        }
    }

    /** The open decision at the head. */
    fun pending(): Decision? = state().engine.pending?.decision

    /** Keeps answering [player]'s own decisions of a flow with the first answer listed ([choose] picks otherwise). */
    fun flow(player: PlayerId, choose: (Decision, List<Input.Answer>) -> Input.Answer? = { _, a -> a.firstOrNull() }): (GameModel) -> Input? = { model ->
        val d = model.engine.pending?.decision
        if (d == null || d is Decision.Random || Host.decider(model.engine, d.player) != player) null
        else choose(d, Engine.options(model.engine, player, org.asyncttwiz.protocol.game.EnginePreferences.of(model.engine)).filterIsInstance<Input.Answer>())
    }

    /** Plays the opening: [starter] keeps, then assumes the other player's keep (I-D56 §3, kind 3). */
    fun keepAndAssumeKeep(starter: PlayerId) {
        val other = if (starter == alice) bob else alice
        act(starter, Input.Answer(pending()!!.id, Answer.Option("Keep"))).getOrThrow()
        act(starter, Input.Answer(pending()!!.id, Answer.Option("Keep")), assumed = true).getOrThrow()
        check(state().engine.turn.number == 1) { "the first turn began" }
        check(other != starter)
    }

    companion object {
        /** The game before it starts: every player's "Skip when I have no choice" off in the shared state (I-D56 §13),
         * the game's secret in the table state. */
        fun initial(games: EngineGames): GameModel = games.model()
    }
}
