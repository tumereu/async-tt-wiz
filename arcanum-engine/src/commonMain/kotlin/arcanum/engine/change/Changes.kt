package arcanum.engine.change

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.CastFacts
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.UseCounts
import arcanum.engine.state.castFacts
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.deathtouchDamage
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mergedBelow
import arcanum.engine.state.statusOf
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState

/**
 * Builds [Change]s from the state they apply to, with their before-values read from it. Each builder reads [state]
 * as it is now: when one step makes several changes, apply each (e.g. with a [Recorder]) before building the next.
 */
object Changes {
    /** Where an object goes in a zone: the top of a library is position 0; elsewhere objects go last. */
    sealed interface Position {
        data object Top : Position
        data object Bottom : Position
        data class At(val index: Int) : Position
    }

    /**
     * Moves [ids] to [to] as one event (CR 400.7, D44): each becomes a new object with a new id and a new timestamp
     * (CR 613.7d, stamped in order, D34), untapped, without counters, damage or attachments, with fresh memory. A spell
     * becoming a permanent keeps its cast facts (CR 400.7d). [controller] is who it enters the battlefield or Stack
     * under (default its owner, CR 110.2).
     */
    fun move(
        state: GameState,
        ids: List<ObjectId>,
        to: Zone,
        position: Position = if (to == Zone.Library) Position.Top else Position.Bottom,
        controller: PlayerId? = null,
        tapped: Boolean = false,
        faceDown: Boolean = false,
        meanings: List<Meaning> = emptyList(),
        counters: List<Pair<CounterKind, Int>> = emptyList(),
    ): Change.ZoneChange {
        val scratch = state.deepCopy()
        val moves = ids.mapIndexed { i, id ->
            val before = scratch.objOrThrow(id)
            val stamp = state.nextTimestamp() + i
            val keepsCastFacts = before.zone == Zone.Stack && to == Zone.Battlefield
            val entersUnderControl = to == Zone.Battlefield || to == Zone.Stack
            val newController = if (entersUnderControl) controller ?: before.owner else null
            val after = GameObject(
                id = before.id.next(),
                owner = before.owner,
                controller = newController,
                zone = to,
                definition = before.definition,
                face = if (to == Zone.Battlefield || to == Zone.Stack) before.face else 0,
                // fra: a copy of a card cast as a permanent spell becomes a token as it resolves (CR 111.13)
                token = before.token || (before.copyOfCard && before.zone == Zone.Stack && to == Zone.Battlefield),
                tapped = tapped,
                faceDown = faceDown,
                // One entry per kind: counters of one kind it enters with add up (CR 122.6)
                counters = counters.groupBy({ it.first }, { it.second }).map { (kind, n) -> CounterEntry(kind, n.sum(), stamp) }
                    .filter { it.count > 0 },
                timestamp = stamp,
                controlSince = if (to == Zone.Battlefield) state.turn.controlStarts(newController!!) else null,
                cast = if (keepsCastFacts) before.cast else null,
                statuses = before.statuses.filter { it.keptMoving(keepsCastFacts) },
                uses = if (keepsCastFacts && before.uses.modeTurns.isNotEmpty()) UseCounts(modeTurns = before.uses.modeTurns) else UseCounts.NONE,
            )
            val fromIndex = scratch.zone(before.zone, before.owner).indexOf(id)
            // Positions count without the object itself: it leaves its zone first (to the bottom of its own library)
            val target = scratch.zone(to, after.owner).filter { it != id }
            val toIndex = when (position) {
                Position.Top -> if (to == Zone.Library) 0 else target.size
                Position.Bottom -> target.size
                is Position.At -> position.index.coerceIn(0, target.size)
            }
            val parts = mergedParts(scratch, before, after, toIndex)
            val move = Move(before, after, fromIndex, toIndex, (Meanings.implied(before.zone, to) + meanings).distinct(), parts = parts)
            scratch.apply(Change.ZoneChange(listOf(move)))
            move
        }
        return Change.ZoneChange(moves)
    }

    /**
     * CR 731.3, 731.3a: as a merged permanent leaves the battlefield, each of its other components is put into the new zone as its
     * own new object: in [after]'s zone of its owner, right after [after], the components topmost first (its owner may then arrange
     * them on a library, CR 731.3a: [arcanum.engine.resolution.Effects]).
     */
    private fun mergedParts(scratch: GameState, before: GameObject, after: GameObject, toIndex: Int): List<Placed> {
        if (!before.merged) return emptyList()
        val placed = mutableMapOf<PlayerId, Int>()
        return (before.mergedAbove + before.mergedBelow).map { p ->
            val k = placed[p.owner] ?: 0
            placed[p.owner] = k + 1
            val index = if (p.owner == after.owner) toIndex + 1 + k else scratch.zone(after.zone, p.owner).size + k
            Placed(GameObject(id = p.id.next(), owner = p.owner, zone = after.zone, definition = p.definition, token = p.token,
                statuses = (listOf(ObjectStatus.ComponentOf(after.id)) + if (p.copyOfCard) listOf(ObjectStatus.CopyOfCard) else emptyList()).sortedBy { it.key },
                faceDown = after.faceDown,
                timestamp = after.timestamp), index)
        }
    }

    /** The statuses an object keeps as it changes zones: a copy of a card stays one, a prepare spell's copy stays linked; a spell
     * becoming a permanent ([keepsCastFacts], CR 400.7d) also keeps what it did and gained as a spell. */
    private fun ObjectStatus.keptMoving(keepsCastFacts: Boolean): Boolean = when (this) {
        ObjectStatus.CopyOfCard, is ObjectStatus.PrepareSpellOf -> true
        ObjectStatus.DealtCombatDamage, ObjectStatus.DealtDamage, ObjectStatus.HeldPhasedOut, is ObjectStatus.MarksGained,
        ObjectStatus.TurnedFaceUp -> keepsCastFacts
        else -> false
    }

    fun move(state: GameState, id: ObjectId, to: Zone, meanings: List<Meaning> = emptyList()): Change.ZoneChange =
        move(state, listOf(id), to, meanings = meanings)

    fun tap(state: GameState, id: ObjectId, tapped: Boolean = true, meanings: List<Meaning> = emptyList()): Change.Status =
        Change.Status(id, StatusFlag.Tapped, state.objOrThrow(id).tapped, tapped, meanings)

    /** Adds [delta] (negative removes) counters of [kind]; adding gives the kind a new timestamp (CR 613.7c). */
    fun counters(state: GameState, holder: TargetRef, kind: CounterKind, delta: Int, meanings: List<Meaning> = emptyList()): Change.Counters {
        val before = when (holder) {
            is TargetRef.Object -> state.objOrThrow(holder.id).counters.firstOrNull { it.kind == kind }
            is TargetRef.Player -> state.player(holder.id).counters.firstOrNull { it.kind == kind }
        }
        val count = (before?.count ?: 0).plusSaturated(delta).coerceAtLeast(0)
        val after = when {
            count == 0 -> null
            delta > 0 -> CounterEntry(kind, count, state.nextTimestamp())
            else -> before!!.copy(count = count)
        }
        return Change.Counters(holder, kind, before, after, meanings)
    }

    fun life(state: GameState, player: PlayerId, delta: Int, meanings: List<Meaning> = emptyList()): Change.Life {
        val before = state.player(player).life
        return Change.Life(player, before, before.plusSaturated(delta), meanings)
    }

    fun damageMarked(state: GameState, id: ObjectId, amount: Int, deathtouch: Boolean = false): Change.DamageMarked {
        val o = state.objOrThrow(id)
        return Change.DamageMarked(id, o.damage, o.damage.plusSaturated(amount), o.deathtouchDamage, o.deathtouchDamage || (deathtouch && amount > 0))
    }

    fun manaPool(state: GameState, player: PlayerId, after: List<ManaUnit>, meanings: List<Meaning>): Change.ManaPool =
        Change.ManaPool(player, state.player(player).manaPool, after, meanings)

    fun step(state: GameState, after: TurnState, meanings: List<Meaning> = emptyList()): Change.Step =
        Change.Step(state.turn, after, meanings)

    fun priority(state: GameState, after: PriorityState, meanings: List<Meaning>): Change.Priority =
        Change.Priority(state.priority, after, meanings)

    /** [id]'s status of [key] set to [after] (none when null); null when it already is. */
    internal fun status(state: GameState, id: ObjectId, key: String, after: ObjectStatus?): Change.ObjectStatusChanged? {
        val before = state.objOrThrow(id).statuses.statusOf(key, ObjectStatus::key)
        return if (before == after) null else Change.ObjectStatusChanged(id, before, after)
    }

    /** [player]'s status of [key] set to [after] (none when null); null when it already is. */
    internal fun playerStatus(state: GameState, player: PlayerId, key: String, after: PlayerStatus?): Change.PlayerStatusChanged? {
        val before = state.player(player).statuses.statusOf(key, PlayerStatus::key)
        return if (before == after) null else Change.PlayerStatusChanged(player, before, after)
    }

    /** [player] gets ([on]) or loses [designation] (CR 725–726): a [Change.PlayerStatusChanged] of [PlayerStatus.Designated]. */
    fun designation(player: PlayerId, designation: arcanum.api.Designation, on: Boolean): Change.PlayerStatusChanged =
        PlayerStatus.Designated(designation).let { Change.PlayerStatusChanged(player, it.takeIf { !on }, it.takeIf { on }) }

    /** [id]'s cast facts set to [after]; null when they already are. */
    internal fun cast(state: GameState, id: ObjectId, after: CastFacts?): Change.CastFactsChanged? {
        val before = state.objOrThrow(id).cast
        val kept = castFacts(after)
        return if (before == kept) null else Change.CastFactsChanged(id, before, kept)
    }

    /** [id]'s use counts set to [after]. */
    internal fun uses(state: GameState, id: ObjectId, after: UseCounts): Change.UsesCounted =
        Change.UsesCounted(id, state.objOrThrow(id).uses, after)

    fun pending(state: GameState, after: Pending?): Change.PendingSet = Change.PendingSet(state.pending, after)

    /** A new effect object stamped now (CR 613.7b). */
    fun effect(state: GameState, effect: (timestamp: Long) -> EffectObject): Change.EffectAdded =
        Change.EffectAdded(effect(state.nextTimestamp()))
}

/** What a zone change means by itself (D42): enough to tag a manual move. */
object Meanings {
    fun implied(from: Zone, to: Zone): List<Meaning> = buildList {
        if (to == Zone.Battlefield && from != Zone.Battlefield) add(Meaning.Entered)
        if (from == Zone.Battlefield && to != Zone.Battlefield) add(Meaning.LeftBattlefield)
        // CR 700.4: "dies" means put into a graveyard from the battlefield
        if (from == Zone.Battlefield && to == Zone.Graveyard) add(Meaning.Died)
        if (to == Zone.Graveyard && from != Zone.Graveyard) add(Meaning.PutIntoGraveyard)
        if (to == Zone.Exile && from != Zone.Exile) add(Meaning.Exiled)
    }
}

/** Applies changes to a working state as they are made and keeps them, in order: one engine call's result (D58).
 * After each event change, the triggered abilities it triggers are found ([arcanum.engine.trigger.Triggers.detect],
 * CR 603.2), looking back in time where CR 603.10 says, and recorded as waiting; then what the event took out of combat
 * is removed from it ([arcanum.engine.combat.Combat.removeWhatLeft], CR 506.4), and a soulbond pair it ended is unpaired
 * ([arcanum.engine.soulbond.Soulbond.unpairWhatEnded], CR 702.95e). */
internal class Recorder(val state: GameState, view: arcanum.engine.view.View? = null, val prefs: arcanum.engine.Preferences = arcanum.engine.Preferences()) {
    val changes = mutableListOf<Change>()

    /** The rounds of state-based actions and triggers made in this call so far ([arcanum.engine.turn.Loops.capped]). */
    var rounds = 0

    // cr 36
    /** How many of the changes of the checks so far were neither state-based actions nor triggered abilities put on the Stack, but what is checked with
     * them ("this happens immediately and isn't a state-based action", CR 702.145c): they give nobody priority in the cleanup step (CR 514.3a). */
    var besides = 0

    // cr 49
    /** When set, the questions the flows on this recorder ask and the answers they get are listed here, in order
     * ([arcanum.engine.setup.GameEnd.concede]). */
    var asked: MutableList<arcanum.engine.decision.Answer.Given>? = null

    /** Runs [block], whose changes are no state-based actions ([besides]). */
    inline fun <T> besides(block: () -> T): T {
        val before = changes.size
        return block().also { besides += changes.size - before }
    }

    /** What the engine decided by itself in this call that a host may want in its log ([arcanum.engine.Outcome.notes]). */
    val notes = mutableListOf<String>()

    // ogw fix 14
    /** What is recorded is only tried, for a payment looked for ([arcanum.engine.casting.Snapshot.trial]). */
    var trial = false

    init {
        // The recorder's state is its own (D56): its view is kept until a change can make it differ. [view], when given,
        // is the view of [state] as it is.
        state.viewCache = arcanum.engine.view.ViewCache(view)
    }

    /** What the instructions being run now are (their changes carry it, [Change.causedBy]); set by
     * [arcanum.engine.resolution.Steps.run]. */
    internal var by: CausedBy? = null

    /** Runs [block], what a player does themselves while something resolves (the mana abilities and the life that pay what it asks, CR 605.3a, 118.12): no spell or ability
     * makes its changes ([CausedBy]). */
    inline fun <T> ownAction(block: () -> T): T {
        val outer = by
        by = null
        try {
            return block()
        } finally {
            by = outer
        }
    }

    /** [justBefore]: the game just before a change that looks back (CR 603.10) and is noticed only after it took effect
     * ([arcanum.engine.sba.ControlChanges]). [targeting]: of a spell cast or an ability activated, the game as its targets were chosen, before its
     * costs were paid: what triggers on them becoming its targets triggered then (CR 601.2c, 602.2b). */
    fun record(made: Change, justBefore: GameState? = null, targeting: arcanum.engine.casting.Snapshot? = null) {
        val applied = (by?.let { made.causedBy(it) } ?: made).let { c ->
            // the holder's controller then (CR 608.2h), for "a counter was removed from a permanent you controlled this turn"
            val counters = c as? Change.Counters
            val holder = counters?.holder as? TargetRef.Object
            if (counters == null || holder == null || counters.controller != null) c
            else counters.copy(controller = state.obj(holder.id)?.let { o ->
                (if (o.zone == arcanum.api.Zone.Battlefield) arcanum.engine.view.Layers.view(state)[holder.id]?.controller else null) ?: o.controller ?: o.owner
            })
        }.let { c ->
            // CR 700.13: whether it is a crime, decided now ("you've committed a crime this turn" reads it later in the turn)
            if (c is Change.StackItemAdded && Meaning.Crime !in c.meanings && arcanum.engine.trigger.Crimes.committed(state, c)) c.copy(meanings = c.meanings + Meaning.Crime)
            // cr 48, CR 112.2, 608.2h: who controls a copy of a spell that leaves the Stack, and what it is there
            else if (c is Change.StackItemRemoved && c.seen == null && c.item.kind is arcanum.engine.state.StackItemKind.SpellCopy) c.copy(seen = arcanum.engine.query.Lki.copyLeaving(state, c.item))
            else c
        }
        val lookBack = applied.isEvent && arcanum.engine.trigger.Triggers.looksBack(applied)
        val before = justBefore ?: if (lookBack) state.deepCopy() else null
        val viewBefore = if (lookBack && justBefore == null) state.viewCache?.view else null
        state.apply(applied)
        // cr 46: what the permanents it put onto the battlefield are there, for questions about it later
        val change = arcanum.engine.trigger.Entered.told(state, applied)
        if (change !== applied) state.retell(applied, change)
        changes += change
        // Library places some player knows (CR 401.2), kept with the change that made them known
        arcanum.engine.action.LibraryPlaces.follow(this, change)
        val deferred = together
        if (deferred != null && change is Change.Counters) deferred += change
        else if (tapping != null && change is Change.Status && change.flag == arcanum.engine.state.StatusFlag.Tapped && Meaning.ManaAdded !in change.meanings) tapping!! += change
        else if (attaching != null && change is Change.Attached) attaching!! += change
        else if (turning != null && turnsOver(change)) turning!! += change
        else if (parts > 0 && change is Change.Status && change.flag == arcanum.engine.state.StatusFlag.PhasedOut && !change.after) phasingIn += change
        else if (change.isEvent) entering?.add(Undetected(change, before, viewBefore)) ?: arcanum.engine.trigger.Triggers.detect(this, change, before, viewBefore, targeting)
        // CR 506.4: what an event takes out of combat leaves it at once (combat changes set combat as they mean it)
        if (change.isEvent && change !is Change.Combat) arcanum.engine.combat.Combat.removeWhatLeft(this)
        // CR 702.95e: and what ends a soulbond pair unpairs it at once
        if (change.isEvent) arcanum.engine.soulbond.Soulbond.unpairWhatEnded(this)
    }

    // bng sweep
    /** An event whose triggers are still to be looked for, with the game just before it when it looks back. */
    private class Undetected(val change: Change, val before: GameState?, val viewBefore: arcanum.engine.view.View?)

    /** The events [entersWith] has made so far. */
    private var entering: MutableList<Undetected>? = null

    /** Runs [block]: permanents enter the battlefield and are made what they enter as, recorded after it (blocking, CR 509.4; prepared, CR 723.3a). It is all
     * one event, so what triggers on any part of it is looked for once it is all done, part by part: an ability that triggers on the entering finds the
     * permanents that way ("if it's blocking", CR 603.4, 603.6a). A block that stops for a decision finds nothing: it is run again once answered (D29). */
    fun <T> entersWith(block: () -> T): T {
        if (entering != null) return block()
        val events = mutableListOf<Undetected>().also { entering = it }
        val made = try { block() } finally { entering = null }
        // only those still made (a rollback inside the block took the others back)
        events.filter { e -> changes.any { it === e.change } }.forEach { arcanum.engine.trigger.Triggers.detect(this, it.change, it.before, it.viewBefore) }
        return made
    }

    /** The counter changes of the instruction being run, while [countersTogether] runs it. */
    private var together: MutableList<Change.Counters>? = null

    /**
     * Runs [block], one instruction (CR 608.2c), with the counters it puts on or removes from objects and players kept and logged
     * one by one, but their triggers looked for once, in the whole they make ([Change.Simultaneous]): counters put on several
     * objects at once are one event (CR 122.6, 603.2c). Nested calls join the outer one. A block that stops for a decision
     * finds nothing: it is run again once answered (D29).
     */
    fun <T> countersTogether(block: () -> T): T {
        if (together != null) return block()
        together = mutableListOf()
        return try { block().also { nextCountersEvent() } } finally { together = null }
    }

    /** Within [countersTogether]: the counters so far are an event of their own, and what follows is another ("proliferate twice
     * instead", several creatures exploring one after another, CR 603.2c). Elsewhere nothing. */
    fun nextCountersEvent() {
        val parts = together ?: return
        together = null
        // only the parts still made (a rollback inside the block took the others back)
        val kept = parts.filter { p -> changes.any { it === p } }
        when (kept.size) {
            0 -> {}
            1 -> arcanum.engine.trigger.Triggers.detect(this, kept.single(), null)
            else -> arcanum.engine.trigger.Triggers.detect(this, Change.Simultaneous(kept), null)
        }
        together = mutableListOf()
    }

    // cr 62
    /** What became tapped or untapped in the instruction being run, while [tapsTogether] runs it. */
    private var tapping: MutableList<Change>? = null

    /**
     * Runs [block], whose permanents become tapped or untapped at the same time (the attackers, CR 508.1f; the untap step, CR 502.3; one instruction or cost):
     * each is kept and logged one by one, but what triggers on them is looked for once, in the whole they make ([Change.Simultaneous], CR 603.2c). Nested calls
     * join the outer one. A permanent tapped for mana isn't one of them: what triggers on that is found at once (CR 605.4a). A block that stops for a decision
     * finds nothing: it is run again once answered (D29).
     */
    fun <T> tapsTogether(block: () -> T): T {
        if (tapping != null) return block()
        val parts = mutableListOf<Change>()
        tapping = parts
        val made = try { block() } finally { tapping = null }
        // only the parts still made (a rollback inside the block took the others back)
        val kept = parts.filter { p -> changes.any { it === p } }
        if (kept.isNotEmpty()) arcanum.engine.trigger.Triggers.detect(this, kept.singleOrNull() ?: Change.Simultaneous(kept), null)
        return made
    }

    // cr 64
    /** What became attached or unattached in the instruction being run, while [attachedTogether] runs it. */
    private var attaching: MutableList<Change>? = null

    /**
     * Runs [block], one instruction that attaches or unattaches several objects at the same time (CR 701.3a): each is kept and logged one by one, but what
     * triggers on them is looked for once, in the whole they make ([Change.Simultaneous], CR 603.2c): "becomes attached" on the board after all of them,
     * "becomes unattached" on the one before any (CR 603.10c).
     */
    fun attachedTogether(block: () -> Unit) {
        if (attaching != null) return block()
        val before = state.deepCopy()
        val viewBefore = state.viewCache?.view
        val parts = mutableListOf<Change>()
        attaching = parts
        try { atOnce(block) } finally { attaching = null }
        if (parts.isEmpty()) return
        val whole = parts.singleOrNull() ?: Change.Simultaneous(parts)
        arcanum.engine.trigger.Triggers.detect(this, whole, before.takeIf { arcanum.engine.trigger.Triggers.looksBack(whole) }, viewBefore)
    }

    // cr 66
    /** What transformed or was turned face up in the instruction being run, while [turnedTogether] runs it. */
    private var turning: MutableList<Change>? = null

    private fun turnsOver(change: Change): Boolean = (change is Change.Face && Meaning.Transformed in change.meanings) ||
        (change is Change.Status && change.flag == arcanum.engine.state.StatusFlag.FaceDown && Meaning.TurnedFaceUp in change.meanings)

    /**
     * Runs [block], one instruction (or day becoming night) that transforms permanents or turns them face up, all at the same time, with what each does as it
     * turns (CR 701.27i, 614.1e): each is kept and logged one by one, but what triggers on them is looked for once, in the whole they make
     * ([Change.Simultaneous]), by the abilities and with the characteristics there are right after all of it (CR 603.10, 701.27f). Nested calls join the outer
     * one. A block that stops for a decision finds nothing: it is run again once answered (D29).
     */
    fun turnedTogether(block: () -> Unit) {
        if (turning != null) return block()
        val parts = mutableListOf<Change>()
        turning = parts
        try { atOnce(block) } finally { turning = null }
        // only the parts still made (a rollback inside the block took the others back)
        val kept = parts.filter { p -> changes.any { it === p } }
        if (kept.isNotEmpty()) arcanum.engine.trigger.Triggers.detect(this, kept.singleOrNull() ?: Change.Simultaneous(kept), null)
    }

    // cr 45
    /** How deep [atOnce] is: state triggers wait while it isn't 0. */
    internal var parts = 0
        private set

    // cr 63
    /** The permanents phasing in within [atOnce] so far: what triggers on that sees all of them phased in (CR 502.1, 603.10). */
    private val phasingIn = mutableListOf<Change>()

    /** Runs [block], whose changes are the parts of one event that happen at the same time (permanents phasing in and out, CR 502.1, 702.26; an exchange,
     * CR 701.12): the game is never as it is between two of them, so the state triggers (CR 603.8) and the designations a condition gives (CR 702.195a) are
     * looked for once, after the last, and so is what triggers on permanents phasing in. A block that stops for a decision looks for none: it is run again once answered (D29). */
    fun <T> atOnce(block: () -> T): T {
        val before = changes.size
        parts++
        val made = try { block() } catch (stopped: Throwable) { phasingIn.clear(); throw stopped } finally { parts-- }
        if (parts == 0 && phasingIn.isNotEmpty()) {
            // only those still made (a rollback inside the block took the others back)
            val kept = phasingIn.filter { p -> changes.any { it === p } }
            phasingIn.clear()
            if (kept.isNotEmpty()) arcanum.engine.trigger.Triggers.detect(this, kept.singleOrNull() ?: Change.Simultaneous(kept), null)
        }
        if (parts == 0 && changes.size > before) arcanum.engine.trigger.Triggers.afterAll(this)
        return made
    }

    /** Applies and keeps [change] as it is, finding no triggers: for bookkeeping that follows a change
     * ([arcanum.engine.action.LibraryPlaces.follow]). */
    fun append(change: Change) {
        state.apply(change)
        changes += change
    }

    /** Takes back every change after the first [size] (a step that stopped for a decision is redone from its start
     * once answered, D29). */
    fun rollback(size: Int) {
        while (changes.size > size) changes.removeAt(changes.lastIndex).let { takenBack?.add(it); state.revert(it) }
    }

    // jou fixes 3
    /** Set where a payment's mana abilities have resolved and what else it takes is chosen next (CR 601.2g, h): the changes made up to here stay while that is asked
     * ([arcanum.engine.casting.AfterMana.keep]), so the objects to choose from are in the game. */
    var keepUpTo: Int? = null

    /** When set, what [rollback] takes back is kept here too ([arcanum.engine.action.LibraryPlaces.readByOpenStep]). */
    var takenBack: MutableList<Change>? = null
}

/** [this] + [delta], held at the largest and smallest [Int] instead of wrapping around: a life total, a counter count or marked
 * damage grown very large (a repeated loop) stays very large, never turning negative. */
internal fun Int.plusSaturated(delta: Int): Int = (toLong() + delta).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

// cr 65
/** [this] times [factor], held likewise ("double", "twice that many", CR 701.10b, g). */
internal fun Int.timesSaturated(factor: Int): Int = (toLong() * factor).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

/** The numbers [of] each added up, held likewise. */
internal inline fun <T> Iterable<T>.sumSaturated(of: (T) -> Int): Int = fold(0L) { sum, each -> sum + of(each) }.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
