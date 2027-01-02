package arcanum.engine.change

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.state.CombatState
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.NamedValue
import arcanum.engine.state.CastFacts
import arcanum.engine.state.GameStatus
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.UseCounts
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * One MTG-level change to a [arcanum.engine.state.GameState] (D56, D59): a zone change, a tap, counters, life, mana,
 * Stack items, effect objects, steps and priority, statuses, the open continuation, the engine's bookkeeping. Each carries its before- and
 * after-values, so [arcanum.engine.state.GameState.apply] and [arcanum.engine.state.GameState.revert] are mechanical. Event changes carry
 * their Magic meaning ([Meaning]: cast, died, sacrificed, drew, …) and are logged as the turn's tagged events (D33);
 * [isEvent] says which. [Reverted] takes a change back inside a batch (cancelling a cast, D58).
 *
 * Exceptions to exact reversal, by design (D59): the timestamp counter never goes back (D34).
 */
@Serializable
sealed interface Change {
    /** The change that undoes this one's effect on the state (logging aside: [arcanum.engine.state.GameState.revert] also
     * removes the logged event). Pure events ([Damage], [Happened]) change no state and are their own inverse. */
    fun inverse(): Change

    /** Logged as a tagged event of the turn (D33); bookkeeping (priority, ledgers, the continuation) is not. */
    val isEvent: Boolean get() = true

    /**
     * One simultaneous zone change of one or more objects (CR 400.7, D44: one tagged event). Each object leaves its
     * zone as [Move.before] and arrives as [Move.after], a new object with a new id.
     */
    @Serializable @SerialName("zone-change")
    data class ZoneChange(val moves: List<Move>, val by: CausedBy? = null) : Change {
        override fun inverse() = ZoneChange(moves.reversed().map { it.inverse() })
    }

    /** Objects come into existence: tokens (CR 111), emblems (CR 114); [Placed.index] is the position in the zone. */
    @Serializable @SerialName("created")
    data class Created(val objects: List<Placed>, val meanings: List<Meaning> = listOf(Meaning.TokenCreated), val by: CausedBy? = null) : Change {
        override fun inverse() = Removed(objects.reversed(), meanings)
    }

    /** Objects cease to exist: a token that left the battlefield (CR 111.7, 704.5d). Inverse of [Created]. */
    @Serializable @SerialName("removed")
    data class Removed(val objects: List<Placed>, val meanings: List<Meaning> = listOf(Meaning.CeasedToExist)) : Change {
        override fun inverse() = Created(objects.reversed(), meanings)
    }

    /** A status of an object switches: tapped (CR 701.26), face down, phased out, a mark. */
    @Serializable @SerialName("status")
    data class Status(
        val id: ObjectId, val flag: StatusFlag, val before: Boolean, val after: Boolean,
        val meanings: List<Meaning> = emptyList(), val by: CausedBy? = null,
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** The face that is up changes: transform (CR 701.28), flip (CR 710), turning a split card's half. */
    @Serializable @SerialName("face")
    data class Face(val id: ObjectId, val before: Int, val after: Int, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** Counters of [kind] on an object or player change from [before] to [after] (null: none; CR 122). [controller]: an object
     * holder's controller after layers as they changed, filled in as the change is recorded, so "a counter was removed from a
     * permanent you controlled this turn" judges the permanent as it was then (CR 608.2h). */
    @Serializable @SerialName("counters")
    data class Counters(
        val holder: TargetRef, val kind: CounterKind, val before: CounterEntry?, val after: CounterEntry?,
        val meanings: List<Meaning> = emptyList(), val by: CausedBy? = null, val controller: PlayerId? = null,
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /**
     * Counters put on or removed from several objects or players by one instruction, at once (CR 608.2c, 122.6): one event made of
     * [parts]. The recorder keeps and logs the parts themselves; this whole is what their triggers are looked for in
     * ([Recorder.countersTogether]), so "one or more counters are put on one or more creatures" triggers once (CR 603.2c). cr 63: permanents phasing in
     * together are one too (CR 502.1, [Recorder.atOnce]), and so are permanents becoming tapped or untapped together (CR 502.3, 508.1f, [Recorder.tapsTogether]),
     * attachments moving together (CR 701.3a, [Recorder.attachedTogether])
     * and permanents turned over together (CR 701.27a, [Recorder.turnedTogether]).
     */
    @Serializable @SerialName("simultaneous")
    data class Simultaneous(val parts: List<Change>) : Change {
        override fun inverse() = Simultaneous(parts.reversed().map { it.inverse() })
    }

    /**
     * One damage event (CR 120, D44): every source and recipient dealt damage at once. The results are their own
     * changes ([DamageMarked], [Life], [Counters]); this one is the event that triggers and is counted.
     */
    @Serializable @SerialName("damage")
    data class Damage(val dealt: List<DamageDealt>) : Change {
        override fun inverse() = this
    }

    /** Damage marked on a permanent changes (CR 120.3e, 120.6), with "dealt damage by deathtouch" (CR 704.5h). */
    @Serializable @SerialName("damage-marked")
    data class DamageMarked(
        val id: ObjectId, val before: Int, val after: Int,
        val deathtouchBefore: Boolean = false, val deathtouchAfter: Boolean = false,
    ) : Change {
        override fun inverse() = copy(before = after, after = before, deathtouchBefore = deathtouchAfter, deathtouchAfter = deathtouchBefore)
    }

    /** A player's life total changes (CR 119). */
    @Serializable @SerialName("life")
    data class Life(val player: PlayerId, val before: Int, val after: Int, val meanings: List<Meaning> = emptyList(), val by: CausedBy? = null) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** A player's mana pool changes: mana added, spent or emptied (CR 106.4). */
    @Serializable @SerialName("mana-pool")
    data class ManaPool(
        val player: PlayerId, val before: List<ManaUnit>, val after: List<ManaUnit>, val meanings: List<Meaning> = emptyList(),
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** A spell's or ability's choices go on the Stack. [index] is the Stack position for an ability or copy (its id is
     * inserted there); null for a spell, whose card a [ZoneChange] put on the Stack. */
    @Serializable @SerialName("stack-item-added")
    data class StackItemAdded(val item: StackItem, val index: Int?, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = StackItemRemoved(item, index, meanings)
    }

    /** A Stack item's record goes: it resolved, was countered, or its ability or copy left the Stack. */
    @Serializable @SerialName("stack-item-removed")
    data class StackItemRemoved(
        val item: StackItem, val index: Int?, val meanings: List<Meaning> = emptyList(), val by: CausedBy? = null,
        // cr 48
        /** A copy of a spell as it last was on the Stack, when that isn't what [item] says: another player had gained control of it, or an effect had changed
         * its characteristics (CR 112.2, 608.2h). */
        val seen: arcanum.engine.state.ObjectSnapshot? = null,
    ) : Change {
        override fun inverse() = StackItemAdded(item, index, meanings)
    }

    /** A Stack item's choices change (new targets, CR 115.7; a new controller). */
    @Serializable @SerialName("stack-item-updated")
    data class StackItemUpdated(val before: StackItem, val after: StackItem, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** An effect object is created (CR 611.2, D19). */
    @Serializable @SerialName("effect-added")
    data class EffectAdded(val effect: EffectObject) : Change {
        override fun inverse() = EffectRemoved(effect)
    }

    /** An effect object ends: its duration is over, or its shield is used up (D26). */
    @Serializable @SerialName("effect-removed")
    data class EffectRemoved(val effect: EffectObject, val meanings: List<Meaning> = listOf(Meaning.EffectEnded)) : Change {
        override fun inverse() = EffectAdded(effect)
    }

    /** An effect object changes: a shield's uses or amount go down (D26), its locked set follows a spell (CR 400.7d). */
    @Serializable @SerialName("effect-updated")
    data class EffectUpdated(val before: EffectObject, val after: EffectObject) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    @Serializable @SerialName("delayed-trigger-added")
    data class DelayedTriggerAdded(val trigger: DelayedTrigger) : Change {
        override fun inverse() = DelayedTriggerRemoved(trigger)
    }

    /** A delayed trigger ends: it triggered (once), or its duration is over (CR 603.7b). */
    @Serializable @SerialName("delayed-trigger-removed")
    data class DelayedTriggerRemoved(val trigger: DelayedTrigger, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = DelayedTriggerAdded(trigger)
    }

    /** An Aura, Equipment or Fortification becomes attached, moves or becomes unattached (CR 701.3); attaching gives
     * it a new timestamp (CR 613.7e). */
    @Serializable @SerialName("attached")
    data class Attached(
        val id: ObjectId, val before: TargetRef?, val after: TargetRef?,
        val timestampBefore: Long, val timestampAfter: Long, val by: CausedBy? = null,
    ) : Change {
        override fun inverse() = copy(before = after, after = before, timestampBefore = timestampAfter, timestampAfter = timestampBefore)
    }

    /** An object gets a new timestamp without moving: turned face up or down, transformed (CR 613.7f, g). */
    @Serializable @SerialName("restamped")
    data class Restamped(val id: ObjectId, val before: Long, val after: Long) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** Linked-ability memory under [key] changes (CR 607, [arcanum.engine.state.GameObject.linked]): null is nothing kept. */
    @Serializable @SerialName("memory")
    data class Memory(val id: ObjectId, val key: String, val before: NamedValue?, val after: NamedValue?) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** How an object was cast changes ([arcanum.engine.state.GameObject.cast], D22): null is no facts. */
    @Serializable @SerialName("cast-facts")
    data class CastFactsChanged(val id: ObjectId, val before: CastFacts?, val after: CastFacts?) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** An object's counts of uses by turn change (activations, resolutions, triggers, modes; D41): the engine's bookkeeping. */
    @Serializable @SerialName("uses")
    data class UsesCounted(val id: ObjectId, val before: UseCounts, val after: UseCounts) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** An object's status of [before]'s or [after]'s key changes ([ObjectStatus]): null is none (at its default). */
    @Serializable @SerialName("object-status")
    data class ObjectStatusChanged(val id: ObjectId, val before: ObjectStatus?, val after: ObjectStatus?) : Change {
        init { require(before != null || after != null) { "A status change needs a status" } }
        /** The status's key. */
        val key: String get() = (before ?: after)!!.key
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** A player's status of [before]'s or [after]'s key changes ([PlayerStatus]): null is none (at its default). A designation
     * gained or lost (CR 725–726) is an event; the other statuses are not. */
    @Serializable @SerialName("player-status")
    data class PlayerStatusChanged(val player: PlayerId, val before: PlayerStatus?, val after: PlayerStatus?) : Change {
        init { require(before != null || after != null) { "A status change needs a status" } }
        /** The status's key. */
        val key: String get() = (before ?: after)!!.key
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = before is PlayerStatus.Designated || after is PlayerStatus.Designated
    }

    /** The game's status of [before]'s or [after]'s key changes ([GameStatus]): null is none. */
    @Serializable @SerialName("game-status")
    data class GameStatusChanged(val before: GameStatus?, val after: GameStatus?) : Change {
        init { require(before != null || after != null) { "A status change needs a status" } }
        /** The status's key. */
        val key: String get() = (before ?: after)!!.key
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** Who has controlled an object continuously since when changes (CR 302.6). */
    @Serializable @SerialName("control-start")
    data class ControlStart(
        val id: ObjectId, val before: arcanum.engine.state.ControlSince?, val after: arcanum.engine.state.ControlSince?,
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** Fields of an object that have no change of their own (goaded). Same id and zone before and after. */
    @Serializable @SerialName("object-updated")
    data class ObjectUpdated(val before: GameObject, val after: GameObject, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** The turn, step or active player changes (CR 500); [meanings] say a turn or step began. */
    @Serializable @SerialName("step")
    data class Step(val before: TurnState, val after: TurnState, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** Priority passes or is given (CR 117, D57). */
    @Serializable @SerialName("priority")
    data class Priority(val before: PriorityState, val after: PriorityState, val meanings: List<Meaning> = emptyList()) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** Attackers or blockers are declared, or combat ends (CR 506–511). */
    @Serializable @SerialName("combat")
    data class Combat(
        val before: CombatState?, val after: CombatState?, val meanings: List<Meaning> = emptyList(),
        // cr 52
        /** As blockers are declared: them and the creatures they block as they were then (CR 608.2i). Of attackers, [GameEvent.AttackedWithPower] says it. */
        val seen: List<SeenThen> = emptyList(),
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
        // cr 62
        /** As attackers are declared: those declared, not the ones put onto the battlefield attacking before (CR 508.4). */
        internal val declaredAttackers: List<arcanum.engine.state.Attacker>
            get() = after?.attackers.orEmpty().filter { a -> before?.attackers.orEmpty().none { it.id == a.id } }
    }

    /** A card-defined ledger entry of [player] changes (D22: "a spell with that name resolved earlier this game"). */
    @Serializable @SerialName("ledger")
    data class Ledger(val player: PlayerId, val key: String, val before: Int, val after: Int) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** A player loses the game (CR 104.3, [arcanum.engine.state.PlayerState.loss]): [before] null (still in the game) and
     * [after] the reason they lost; its inverse takes the loss back. */
    @Serializable @SerialName("lost")
    data class Lost(val player: PlayerId, val before: arcanum.engine.setup.LossReason?, val after: arcanum.engine.setup.LossReason?) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** A library is shuffled (CR 701.24): its cards become new objects, except [Shuffle.kept] (D45). The host
     * decides the new order; the engine only asks. */
    @Serializable @SerialName("shuffle")
    data class Shuffle(val player: PlayerId, val before: List<GameObject>, val after: List<GameObject>) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /** Objects are put back in another order where they are, keeping their identity (CR 401.4). */
    @Serializable @SerialName("reorder")
    data class Reorder(val zone: Zone, val owner: PlayerId?, val before: List<ObjectId>, val after: List<ObjectId>) : Change {
        override fun inverse() = copy(before = after, after = before)
    }

    /**
     * Which of [player]'s library cards have a place some player knows (the engine's bookkeeping):
     * [before] and [after]. Recorded by the engine as places become known (cards put into the library at a known place,
     * looked at or revealed where they lie, reordered) or unknown (a shuffle); bookkeeping, not an event.
     */
    /** An input was performed: the game's count of inputs (the engine's bookkeeping) goes from
     * [before] to [after], the first change of each input's outcome. Bookkeeping, not an event; stored in short form
     * (every input's outcome has one). */
    @Serializable @SerialName("inputs")
    data class InputCounted(@SerialName("b") val before: Int, @SerialName("a") val after: Int) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    @Serializable @SerialName("library-places")
    data class LibraryPlaces(val player: PlayerId, val before: Map<ObjectId, Int>, val after: Map<ObjectId, Int>) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** [player] attempted to draw from an empty library since the last state-based action check ([after]), or that is checked
     * (CR 704.5b): the engine's bookkeeping, not an event. */
    @Serializable @SerialName("empty-draw")
    data class EmptyLibraryDraw(val player: PlayerId, val before: Boolean, val after: Boolean) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** The host asks [player] every choice of theirs from now on, or no more ([after], [arcanum.engine.Host.askEveryChoice]): a setting of the game as it is
     * played, not an event. */
    @Serializable @SerialName("asked-every-choice")
    data class AskedEveryChoice(val player: PlayerId, val before: Boolean, val after: Boolean) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** The mana [player] spent to cast spells this turn (CR 700.14) changes: the engine's bookkeeping, not an event (the
     * [GameEvent.SpentOnSpells] event says it). */
    @Serializable @SerialName("spent")
    data class SpentCounted(val player: PlayerId, val before: arcanum.engine.state.SpentOnSpells?, val after: arcanum.engine.state.SpentOnSpells?) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /**
     * Cards whose identity [to] looks at (null: everyone sees them): searched, scried, looked at, revealed, the cards of a
     * choice among hidden cards. Changes nothing; a host learns from it what a player saw in passing
     * ([arcanum.engine.Host.revealed]) and the engine which library places became known. [look]: an instruction to look at just these
     * cards made it (CR 701.20e: "Look at the top card of your library."), not a search, a scry or a choice that shows cards on its
     * way, so a host can show the looker the cards even when nothing is asked about them.
     */
    @Serializable @SerialName("shown")
    data class Shown(val to: PlayerId?, val ids: List<ObjectId>, val look: Boolean = false) : Change {
        override fun inverse() = this
        override val isEvent: Boolean get() = false
    }

    /** Something happened that changes no state but can trigger and be counted (D33): an ability was activated, a coin
     * flipped, cards revealed. */
    @Serializable @SerialName("happened")
    data class Happened(val event: GameEvent, val by: CausedBy? = null) : Change {
        override fun inverse() = this
        /** A choice made without asking, or a pile picked, is a host's record, no event: nothing was done (CR 608.2c) and nothing triggers on it. */
        override val isEvent: Boolean get() = !event.onlyRecorded
    }

    /** Takes [change] back: applying it reverts [change] (and its logged event), reverting it applies [change] again.
     * Cancelling a cast returns the cast's changes, last first, wrapped in this (CR 601.2, D58). */
    @Serializable @SerialName("reverted")
    data class Reverted(val change: Change) : Change {
        override fun inverse() = change
        override val isEvent: Boolean get() = false
    }

    /** The triggered abilities waiting to be put on the Stack change (CR 603.3, D42): one triggered, or they were put
     * on the Stack. */
    @Serializable @SerialName("triggers-waiting")
    data class TriggersWaiting(
        val before: List<arcanum.engine.decision.WaitingTrigger>, val after: List<arcanum.engine.decision.WaitingTrigger>,
    ) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }

    /** The open decision and its continuation are set or cleared (D58). */
    @Serializable @SerialName("pending")
    data class PendingSet(val before: Pending?, val after: Pending?) : Change {
        override fun inverse() = copy(before = after, after = before)
        override val isEvent: Boolean get() = false
    }
}

/**
 * What made a change, for a history line ("Storm Spark: bob lost 3 life", D33): the spell or ability being resolved,
 * or a replacement's or "as enters" ability's object ([source], by [name] as it was then, [controller]'s), and the
 * Stack [item] resolving. Set on [Change.ZoneChange], [Change.Created], [Change.Status], [Change.Counters],
 * [Change.Attached], [Change.Life], [Change.Happened] and [Change.StackItemRemoved] (countered) made by the
 * instructions of a spell or ability; null for what a rule or a player's own action does (state-based and turn-based
 * actions, casting, paying costs, playing a land), whose [Meaning]s say it. Damage names its source in
 * [DamageDealt.sourceSeen]; a Stack item names its source and targets.
 */
@Serializable
data class CausedBy(
    val source: ObjectId?, val name: String?, val controller: PlayerId, val item: ObjectId? = null,
    // cr 54
    /** The static ability of [source] that made it, for a reveal by "you may reveal … as you draw it" (miracle): only the ability linked to that one
     * triggers on it (CR 607.2h, 607.5, 702.94a). */
    val ability: arcanum.engine.view.AbilityOrigin? = null,
)

/** [change] with [by] as what made it, if it is of a kind that says so and says nothing yet. */
internal fun Change.causedBy(by: CausedBy): Change = when (this) {
    is Change.ZoneChange -> if (this.by == null) copy(by = by) else this
    is Change.Created -> if (this.by == null) copy(by = by) else this
    is Change.Status -> if (this.by == null) copy(by = by) else this
    is Change.Counters -> if (this.by == null) copy(by = by) else this
    is Change.Life -> if (this.by == null) copy(by = by) else this
    is Change.Happened -> if (this.by == null) copy(by = by) else this
    is Change.StackItemRemoved -> if (this.by == null) copy(by = by) else this
    is Change.Attached -> if (this.by == null) copy(by = by) else this
    else -> this
}

/** One object's part of a [Change.ZoneChange]: [before] leaves its zone at [fromIndex], [after] arrives at [toIndex]. */
@Serializable
data class Move(
    val before: GameObject,
    val after: GameObject,
    val fromIndex: Int,
    val toIndex: Int,
    val meanings: List<Meaning> = emptyList(),
    /** What everyone could see of it as it left (D33): characteristics after layers, for history and "dies" triggers. */
    val seen: ObjectSnapshot? = null,
    /** A merged permanent's other components (CR 731.3): put into the new zone as their own objects as it leaves the
     * battlefield ([before] is merged), taken out of it again when the move is taken back ([after] is merged). */
    val parts: List<Placed> = emptyList(),
    // cr 44
    /** Of the counters [after] enters the battlefield with, those a player other than its controller put on it (CR 122.6a). */
    val countersBy: List<CountersPutBy> = emptyList(),
    // cr 46
    /** What [after] is on the battlefield as it entered, when that isn't what is printed on it: "a creature that entered this turn" is one that
     * was a creature then (CR 603.6b), whatever it has become since. */
    val entered: arcanum.engine.view.Characteristics? = null,
) {
    fun inverse() = Move(after, before, toIndex, fromIndex, meanings, seen, parts, countersBy, entered)
    val from: Zone get() = before.zone
    val to: Zone get() = after.zone
}

// cr 44
/** [count] counters of [kind] [player] put on a permanent as it entered the battlefield, when an effect says they put them (CR 122.6a, tribute's
 * opponent, 702.104a). */
@Serializable
data class CountersPutBy(val kind: arcanum.api.CounterKind, val count: Int, val player: PlayerId)

/** An object and its position in its zone. cr 44: [countersBy], cr 46: [entered]: as [Move.countersBy] and [Move.entered], of a token created.
 * m15 chunk 10: [entersSilently] only as triggers are looked for, never in a recorded change: the token's entering doesn't cause abilities to trigger
 * ("Creatures entering don't cause abilities to trigger", CR 603.6a), while its creation still does (CR 701.7a). */
@Serializable
data class Placed(
    val obj: GameObject, val index: Int, val countersBy: List<CountersPutBy> = emptyList(), val entered: arcanum.engine.view.Characteristics? = null,
    @Transient val entersSilently: Boolean = false,
)

/** [amount] damage from [source] to [recipient] (CR 120); [combat] for combat damage (CR 510). */
@Serializable
data class DamageDealt(
    val source: ObjectId,
    val recipient: TargetRef,
    val amount: Int,
    val combat: Boolean = false,
    /** The source as it was when it dealt the damage (CR 120.3, 608.2h). */
    val sourceSeen: ObjectSnapshot? = null,
    // ltr chunk 07
    /** The part of [amount] over lethal damage for a creature, or over a planeswalker's loyalty (CR 120.4a): "is dealt excess damage". */
    val excess: Int = 0,
    // cr 52
    /** The recipient, when it is an object, as it was dealt the damage ("a creature an opponent controlled was dealt excess damage", CR 608.2i). */
    val recipientSeen: SeenThen? = null,
)

// cr 52
/** [id] as it was when an event happened to it, for what looks back at the event later (CR 608.2i): its controller and characteristics. */
@Serializable
data class SeenThen(val id: ObjectId, val controller: PlayerId?, val characteristics: arcanum.engine.view.Characteristics?)

/** Events without state of their own ([Change.Happened]). */
@Serializable
sealed interface GameEvent {
    /** Whether it is only a record for the hosts, no event: nothing was done, so nothing triggers on it and it isn't one of the turn's events. */
    val onlyRecorded: Boolean get() = false
    // ltr chunk 13
    /** The final chapter ability of the Saga [saga] resolved (CR 715.2c). */
    @Serializable @SerialName("final-chapter-resolved")
    data class FinalChapterResolved(val saga: ObjectId) : GameEvent
    /** [player] activated an ability of [source] (CR 602); mana abilities too (CR 605). */
    @Serializable @SerialName("activated")
    data class Activated(
        val player: PlayerId, val source: ObjectId, val ability: String, val manaAbility: Boolean,
        // fra
        /** For a loyalty ability, the loyalty counters its cost put (positive) or removed (negative) (CR 606.4). */
        val loyalty: Int? = null,
        // hob
        /** The keyword whose expansion the ability is, by its id ("equip"), for "the first equip ability you activate each turn". */
        val keyword: String? = null,
        // gtc backfill
        /** The ability put on the Stack (none for a mana ability), "that ability" of a trigger on its activation. */
        val item: ObjectId? = null,
        // dft
        /** The ability's label ("whenever you activate an exhaust ability", CR 702.177a). */
        val label: arcanum.api.AbilityLabel? = null,
    ) : GameEvent
    // vcube
    /** A player voted (CR 701.38a); each vote is one event, recorded in the order given once every player has voted. [name] is the name of
     * what they voted for, which may be gone right after (a token). */
    @Serializable @SerialName("voted") data class Voted(val vote: arcanum.engine.decision.Vote, val name: String? = null) : GameEvent
    /** [ids] were revealed to every player (CR 701.20). */
    @Serializable @SerialName("revealed") data class Revealed(val player: PlayerId, val ids: List<ObjectId>,
        // cubes4 chunk 07
        /** Those of [ids] revealed as they were put into a hidden zone from a public one (a resolving spell, a dying permanent: CR 400.2), where every
         * player saw them: nothing new to anyone. */
        val public: List<ObjectId> = emptyList()) : GameEvent
    /**
     * [player]'s choice from among a group of cards (those just revealed, looked at, exiled or milled:
     * [arcanum.engine.decision.Decision.ChooseObjects.among]) made without asking: exactly one combination of them was legal, so
     * [chosen] is it (CR 609.3), empty when none could be chosen. [options] are the cards that could be chosen, [others] the group's
     * other cards, [text] the choice's sentence as a decision would have said it. Changes nothing and triggers nothing: it tells a
     * host what was chosen, so it can show the choice its chooser wasn't asked.
     */
    @Serializable @SerialName("chosen-without-asking") data class ChosenWithoutAsking(
        val player: PlayerId, val chosen: List<ObjectId>, val options: List<ObjectId>, val others: List<ObjectId>, val text: String,
    ) : GameEvent {
        override val onlyRecorded: Boolean get() = true
    }
    /**
     * One of the piles a player made was picked at random (CR 700.3): [separated], theirs, and [picked], the picked one's place among them
     * from 0. [names]: what each of the piles' objects was called then, pile after pile, as it may be gone right after (a token); null for one
     * without a name (a face-down permanent). Changes nothing and triggers nothing: it tells a host what the randomness led to.
     */
    @Serializable @SerialName("pile-picked") data class PilePicked(val separated: arcanum.engine.decision.SeparatedPiles, val picked: Int,
        val names: List<String?>) : GameEvent {
        override val onlyRecorded: Boolean get() = true
        /** The picked pile's objects. */
        val pile: List<ObjectId> get() = separated.piles[picked]
        /** What [id], an object of the piles, was called; null without a name. */
        fun nameOf(id: ObjectId): String? = separated.piles.flatten().indexOf(id).takeIf { it >= 0 }?.let(names::getOrNull)
    }
    /** [player] flipped a coin (CR 705). dom chunk 03: [called] false: a flip that cares only whether the coin came up heads ([won]) or
     * tails, which nobody wins or loses (CR 705.2). */
    @Serializable @SerialName("coin") data class CoinFlipped(val player: PlayerId, val won: Boolean, val called: Boolean = true) : GameEvent
    /** [player] rolled dice with [sides] sides (CR 706): [results] are the natural results, [modifier] the roll's own modifier added to
     * each (afr: the result is natural + modifier, CR 706.2). */
    @Serializable @SerialName("die") data class DieRolled(val player: PlayerId, val sides: Int, val results: List<Int>, val modifier: Int = 0) : GameEvent
    /** [player] searched [library]'s library (CR 701.23). */
    @Serializable @SerialName("searched") data class Searched(val player: PlayerId, val library: PlayerId) : GameEvent
    /** [player] copied the spell or ability [copy] (CR 707.10), by the effect of [by] (the copier: the object whose ability or
     * spell made the copy; null when none). */
    @Serializable @SerialName("copied") data class Copied(val player: PlayerId, val copy: ObjectId, val by: ObjectId? = null) : GameEvent
    /** [player] is the starting player (CR 103.1), chosen by [chooser] (null: given). */
    @Serializable @SerialName("starting-player") data class StartingPlayer(val player: PlayerId, val chooser: PlayerId?) : GameEvent
    /** [player] took their [count]th mulligan (CR 103.5). */
    @Serializable @SerialName("mulliganed") data class Mulliganed(val player: PlayerId, val count: Int) : GameEvent
    /** [player] kept an opening hand of [cards] cards (CR 103.5). */
    @Serializable @SerialName("kept") data class Kept(val player: PlayerId, val cards: Int) : GameEvent
    /** [player] paid a cost to cast a spell: the mana they spent to cast spells this turn went from [before] to
     * [after] (CR 700.14, expend). */
    @Serializable @SerialName("spent-on-spells") data class SpentOnSpells(val player: PlayerId, val before: Int, val after: Int) : GameEvent
    /** [player] conceded the game (CR 104.3a). */
    @Serializable @SerialName("conceded") data class Conceded(val player: PlayerId) : GameEvent
    /** The game was in a loop of mandatory actions: it is a draw (CR 104.4b, 733.4). */
    @Serializable @SerialName("mandatory-loop") data object MandatoryLoop : GameEvent
    /** The players still in the game agreed to end it with [result] ([arcanum.engine.input.Input.AgreedResult]: an
     * intentional draw, CR 104.4i, or the others conceding, CR 104.3a). */
    @Serializable @SerialName("result-agreed") data class ResultAgreed(val result: arcanum.engine.setup.GameResult) : GameEvent
    /** [player] completed [dungeon] (CR 309.7). */
    @Serializable @SerialName("completed-dungeon") data class CompletedDungeon(val player: PlayerId, val dungeon: ObjectId) : GameEvent
    /** [player] took the initiative (CR 727.2, 727.5: also when they had it). */
    @Serializable @SerialName("took-initiative") data class TookInitiative(val player: PlayerId) : GameEvent
    /** The Class [id] became level [level] (CR 717.2a). */
    @Serializable @SerialName("became-level") data class BecameLevel(val id: ObjectId, val level: Int) : GameEvent
    /** [player] unlocked door [door] (0 left, 1 right) of [id] (CR 709.5h); [fully]: it now has both unlocked designations
     * (709.5i). */
    @Serializable @SerialName("unlocked") data class Unlocked(val player: PlayerId, val id: ObjectId, val door: Int, val fully: Boolean) : GameEvent
    /** [player] manifested dread (CR 701.62b): [manifested] the permanent (null if none), [rest] the cards put into their
     * graveyard. */
    @Serializable @SerialName("manifested-dread") data class ManifestedDread(
        val player: PlayerId, val manifested: ObjectId?, val rest: List<ObjectId>,
    ) : GameEvent
    // tla
    /** A mutating creature spell, card [card], merged with [permanent] as it resolved, on top or under it (CR 702.140c, d). */
    @Serializable @SerialName("mutated") data class Mutated(val permanent: ObjectId, val card: ObjectId, val onTop: Boolean) : GameEvent
    /** [attacker] enlisted [enlisted]: tapped it as it attacked (CR 702.154a, c). cr 28: [instance]: the key of the enlist ability whose cost that
     * was, the only one whose linked ability triggers (CR 702.154d, 607.2h); empty when the attacker has lost it since. */
    @Serializable @SerialName("enlisted") data class Enlisted(val attacker: ObjectId, val enlisted: ObjectId, val instance: String? = null) : GameEvent
    /** dtk chunk 07: [first] and [second] fought (CR 701.14a); the same creature twice when it fought itself (CR 701.14c). */
    @Serializable @SerialName("fought") data class Fought(val first: ObjectId, val second: ObjectId) : GameEvent
    // afr
    /** [attacker] became an attacking creature as attackers were declared, with power [power] then (CR 508.1k); recorded right
     * after the declaration ([Change.Combat] with [Meaning.AttackersDeclared]). Pack tactics totals it. cr 52: [seen]: all it was then, for "if you
     * attacked with a Warrior this turn" (CR 608.2i, 508.6). */
    @Serializable @SerialName("attacked-with-power") data class AttackedWithPower(val attacker: ObjectId, val power: Int, val seen: SeenThen? = null,
        // cr 94
        /** The planeswalker or battle it attacked, as it was then; null for a player. */
        val target: SeenThen? = null) : GameEvent
    /** The Ring tempted [player] (CR 701.54d); [bearer]: the creature they chose as their Ring-bearer, if they could. */
    @Serializable @SerialName("ring-tempted") data class RingTempted(val player: PlayerId, val bearer: ObjectId?) : GameEvent
    /** Day became night ([night]) or night became day (CR 732.1a). */
    @Serializable @SerialName("day-night") data class DayNightChanged(val night: Boolean) : GameEvent
    /** A triggered ability of [source] triggered on an event of [cause]'s kind and was put on the Stack as [item] (CR 603.2): what
     * "attacking causes a triggered ability of that creature to trigger" looks for. [attack]: the event was [source] attacking; [entering]: the
     * event was a permanent entering ("a permanent entering causes a triggered ability to trigger"). */
    @Serializable @SerialName("ability-triggered") data class AbilityTriggered(val source: ObjectId, val item: ObjectId, val attack: Boolean, val entering: Boolean = false) : GameEvent
    // fin
    /** Control of [id] passed from [from] to [to] (CR 613.1b), noticed with the state-based checks. */
    @Serializable @SerialName("control-changed") data class ControlChanged(val id: ObjectId, val from: PlayerId, val to: PlayerId) : GameEvent
    /** [player] would mill [count] cards (CR 701.17): proposed only, for replacements of the mill. */
    @Serializable @SerialName("milling") data class Milling(val player: PlayerId, val count: Int) : GameEvent
    /** [player] did the keyword action [action] (a permanent's controller, for what a permanent does) to or with [objects], [amount] the cards
     * looked at for scry and surveil: what [arcanum.api.EventPattern.KeywordActionDone] reads, one event type for every verb. Recorded when the rules say the
     * action counts as done (CR 701.22d, 701.44b, 701.57b, 702.143c, ...). */
    @Serializable @SerialName("keyword-action-done") data class KeywordActionDone(
        val action: arcanum.api.KeywordActionKind, val player: PlayerId, val objects: List<ObjectId> = emptyList(), val amount: Int? = null,
        /** The card the action revealed, where it went (explore, CR 701.44a). */
        val revealed: ObjectId? = null,
    ) : GameEvent
    // bro
    /** [player] scried and put [count] (one or more) of the cards on the bottom of their library (CR 701.22a): what
     * [arcanum.api.EventPattern.ScriedToBottom] reads. */
    @Serializable @SerialName("scried-to-bottom") data class ScriedToBottom(val player: PlayerId, val count: Int) : GameEvent
}

/**
 * The Magic meaning of a change (D33): what history texts say and what "this turn" questions count. A manual move
 * carries only what the move itself defines (D42: died, entered, left the battlefield, put into a graveyard).
 */
@Serializable
sealed interface Meaning {
    @Serializable @SerialName("cast") data object Cast : Meaning
    @Serializable @SerialName("resolved") data object Resolved : Meaning
    @Serializable @SerialName("countered") data object Countered : Meaning
    /** Didn't resolve: all its targets were illegal (CR 608.2b). */
    @Serializable @SerialName("fizzled") data object Fizzled : Meaning
    @Serializable @SerialName("activated") data object Activated : Meaning
    @Serializable @SerialName("triggered") data object Triggered : Meaning
    /** A copy of a spell or ability put on the Stack (CR 707.10): neither cast, activated nor triggered. */
    @Serializable @SerialName("copied") data object Copied : Meaning
    /** Cast, activated or put on the Stack targeting another player, a permanent, spell or ability another player controls, or a
     * card in another player's graveyard: its controller committed a crime (CR 700.13). Decided as it goes on the Stack
     * ([Recorder.record]), so it stays a crime when its targets later leave or change control. */
    @Serializable @SerialName("crime") data object Crime : Meaning
    /** Put into a graveyard from the battlefield (CR 700.4). */
    @Serializable @SerialName("died") data object Died : Meaning
    @Serializable @SerialName("destroyed") data object Destroyed : Meaning
    @Serializable @SerialName("sacrificed") data object Sacrificed : Meaning
    @Serializable @SerialName("discarded") data object Discarded : Meaning
    /** A card discarded to pay the cost of a cycling ability: it was cycled (CR 702.29c, 702.29f). */
    @Serializable @SerialName("cycled") data object Cycled : Meaning
    // dft
    /** Done to pay the cost of an ability whose X was announced as [x] ("Cycling {X}{2}{W}", read by "When you cycle this card, create X tokens"),
     * becoming monstrous by "monstrosity [x]" (read by "When this creature becomes monstrous, create X tokens", CR 701.37c), or turned
     * face up for a morph or disguise cost with X = [x] ("When this creature is turned face up, create X tokens", CR 702.37f, 702.168e). */
    @Serializable @SerialName("cost-x") data class CostX(val x: Int) : Meaning
    @Serializable @SerialName("drew") data object Drew : Meaning
    @Serializable @SerialName("milled") data object Milled : Meaning
    @Serializable @SerialName("exiled") data object Exiled : Meaning
    @Serializable @SerialName("returned-to-hand") data object ReturnedToHand : Meaning
    @Serializable @SerialName("put-into-library") data object PutIntoLibrary : Meaning
    @Serializable @SerialName("put-into-graveyard") data object PutIntoGraveyard : Meaning
    @Serializable @SerialName("entered") data object Entered : Meaning
    @Serializable @SerialName("left-battlefield") data object LeftBattlefield : Meaning
    /** Removed from the game (a completed dungeon, CR 309.7): back outside the game. */
    @Serializable @SerialName("left-the-game") data object LeftTheGame : Meaning
    @Serializable @SerialName("played-land") data object PlayedLand : Meaning
    @Serializable @SerialName("token-created") data object TokenCreated : Meaning
    /** A copy of a card was created in the card's zone (CR 707.12). */
    @Serializable @SerialName("card-copied") data object CardCopied : Meaning
    @Serializable @SerialName("ceased-to-exist") data object CeasedToExist : Meaning
    /** Became part of a merged permanent (CR 731.2b: it leaves its zone). */
    @Serializable @SerialName("merged") data object Merged : Meaning
    @Serializable @SerialName("turned-face-up") data object TurnedFaceUp : Meaning
    @Serializable @SerialName("turned-face-down") data object TurnedFaceDown : Meaning
    @Serializable @SerialName("transformed") data object Transformed : Meaning
    @Serializable @SerialName("flipped") data object Flipped : Meaning
    @Serializable @SerialName("phased-out") data object PhasedOut : Meaning
    @Serializable @SerialName("phased-in") data object PhasedIn : Meaning
    @Serializable @SerialName("regenerated") data object Regenerated : Meaning
    @Serializable @SerialName("life-gained") data object LifeGained : Meaning
    @Serializable @SerialName("life-lost") data object LifeLost : Meaning
    @Serializable @SerialName("life-paid") data object LifePaid : Meaning
    @Serializable @SerialName("mana-added") data object ManaAdded : Meaning
    @Serializable @SerialName("mana-spent") data object ManaSpent : Meaning
    @Serializable @SerialName("mana-emptied") data object ManaEmptied : Meaning
    @Serializable @SerialName("paid") data object Paid : Meaning
    // msh
    /** Done to pay that keyword's cost (tapped for teamwork, CR 702.194a). */
    @Serializable @SerialName("paid-for") data class PaidFor(
        @Serializable(with = arcanum.api.KeywordKindSerializer::class) val keyword: arcanum.api.KeywordKind,
        // dft
        /** The permanent whose ability's cost it paid (a crew or saddle ability: "that Mount or Vehicle", CR 702.171c, 702.122b). */
        val source: ObjectId? = null,
    ) : Meaning
    // tmt
    /** Tapped to pay the cost of [vehicle]'s crew ability: it crewed that Vehicle (CR 702.122b, c). */
    @Serializable @SerialName("crewed") data class Crewed(val vehicle: ObjectId) : Meaning
    // emn
    /** Sacrificed by the player casting [spell] while they cast it: for one of its costs or for a mana ability activated to pay them (CR 601.2g, h; what
     * [arcanum.api.EventPattern.Sacrifice.whileCasting] reads). */
    @Serializable @SerialName("while-casting") data class WhileCasting(val spell: ObjectId) : Meaning
    @Serializable @SerialName("priority-passed") data object PriorityPassed : Meaning
    @Serializable @SerialName("priority-granted") data object PriorityGranted : Meaning
    @Serializable @SerialName("turn-began") data object TurnBegan : Meaning
    @Serializable @SerialName("step-began") data object StepBegan : Meaning
    @Serializable @SerialName("attackers-declared") data object AttackersDeclared : Meaning
    // rna
    /** Tapped because it was declared as an attacker (CR 508.1f), not as a cost to attack: what [arcanum.api.EventPattern.Tap.declaredAsAttacker]
     * reads. */
    @Serializable @SerialName("declared-as-attacker") data object DeclaredAsAttacker : Meaning
    @Serializable @SerialName("blockers-declared") data object BlockersDeclared : Meaning
    @Serializable @SerialName("combat-ended") data object CombatEnded : Meaning
    /** Attackers or blockers stopped being in combat before it ended (CR 506.4). */
    @Serializable @SerialName("removed-from-combat") data object RemovedFromCombat : Meaning
    @Serializable @SerialName("effect-ended") data object EffectEnded : Meaning
    @Serializable @SerialName("shield-used") data object ShieldUsed : Meaning
    /** Done by a state-based action (CR 704). */
    @Serializable @SerialName("state-based") data object StateBased : Meaning
}
