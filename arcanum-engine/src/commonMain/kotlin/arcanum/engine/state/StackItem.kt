package arcanum.engine.state

import arcanum.api.Ability
import arcanum.api.EventRole
import arcanum.api.Zone
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Characteristics
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A spell or ability on the Stack with the choices made for it (D19, D35): what it runs, who controls it, its targets
 * by slot, modes, announced values and the names its costs bound. A spell's card is also an object in the Stack zone
 * ([GameState.objects]); an ability or a copy of a spell exists only as this item.
 */
@Serializable
data class StackItem(
    /** The spell's card object, or [ObjectId.StackItem] for an ability or a copy (D35). */
    val id: ObjectId,
    val kind: StackItemKind,
    /** The player who put it on the Stack ("you", D19): a spell's controller by default (CR 112.2), and the default controller of the
     * permanent it becomes (CR 110.2b). A control change of a spell doesn't change it: it applies in layer 2 of the view, and a spell's
     * controller now is [arcanum.engine.resolution.Resolution.controllerOf] (reaudit cr 13). */
    val controller: PlayerId,
    /** Where it came from: the card of a spell, the object of an ability. May be stale; [snapshots] holds its last
     * known information (CR 113.7a, 608.2h). */
    val source: ObjectId?,
    /** What it runs, copied when put on the Stack (D23): the spell ability of the cast face, the activated or
     * triggered ability; null for a permanent spell without a spell ability. */
    val ability: Ability?,
    /** Where [ability] came from (D42/D44): printed, granted, keyword expansion. */
    val origin: AbilityOrigin? = null,
    /** Chosen targets by slot name (CR 601.2c); a slot of an unchosen mode is absent (CR 700.2c). */
    val targets: Map<String, List<TargetRef>> = emptyMap(),
    /** reaudit cr 10: for a slot with targets chosen for each of several players ([arcanum.api.TargetSlot.perPlayer], "for each opponent, … target
     * creature that player controls", CR 601.2c): the player each of its [targets] was chosen for, in the same order. A target is checked for
     * that player as the item resolves (CR 608.2b). */
    val targetPlayers: Map<String, List<PlayerId>> = emptyMap(),
    /** How an amount is divided among a slot's targets (CR 601.2d). */
    val divided: List<DividedShare> = emptyList(),
    /** Chosen mode indices (CR 700.2), in order; repeats allowed for repeatable modes. */
    val modes: List<Int> = emptyList(),
    /** The player who chose [modes] when not the controller ("an opponent chooses one —", CR 700.2e); that player faces the
     * dilemma (CR 700.17). */
    val modesChooser: PlayerId? = null,
    /** Announced values by name ("X", CR 107.3, 601.2b). */
    val announced: Map<String, Int> = emptyMap(),
    /** Names bound while casting or activating: cost names ("the sacrificed creature"), paid optional costs (D37). */
    val names: Bindings = Bindings.EMPTY,
    /** Last known information of objects it refers to that have changed zones (D21): its source, sacrificed objects. */
    val snapshots: List<ObjectSnapshot> = emptyList(),
    /** For a triggered ability: what it triggered on (CR 603.2), read by "it", "that player", "that much". */
    val event: TriggerEvent? = null,
    /** For a delayed triggered ability: the delayed trigger that created it. */
    val delayedTrigger: EffectId? = null,
    /** emn: for a delayed or reflexive triggered ability: when it was created (CR 701.27g, 603.12); null for a copy of one, created as it
     * was put on the Stack ([timestamp]). */
    val delayedSince: Long? = null,
    /** CR 613.7d: when it was put on the Stack. */
    val timestamp: Long,
    /** For a copy of a spell (CR 707.10): its own cast facts, as a spell card's are on its object. It copies X, the modes
     * and the additional and alternative costs paid (and the objects that paid them); it wasn't cast and no mana was
     * spent to cast it. Null for a spell (its card holds them). snc: for an activated ability, the mana spent to activate it
     * (CR 602.2b), null when none was; a copy of an ability keeps none of it (it wasn't activated, CR 707.10). */
    val cast: CastFacts? = null,
    /** For a copy of a spell or ability (CR 707.10): the spell or ability it was copied from (for a copy of a copy, that copy);
     * null for anything that isn't a copy. A copied ability keeps the original's [source] (CR 707.10, 113.7). */
    val copyOf: ObjectId? = null,
    /** neo fixes: for an activated or (dtk fixes) triggered ability that is a keyword's expansion (crew, evolve), that keyword as its source had it
     * when it was activated or triggered; the ability keeps being that keyword's ability on the Stack whatever later happens to its source ("becomes crewed" is a crew
     * ability of it resolving, CR 702.122e, 113.7a). */
    val keyword: arcanum.api.Keyword? = null,
)

/** What kind of Stack object a [StackItem] is (CR 112, 113.7, 707.10). */
@Serializable
sealed interface StackItemKind {
    /** A spell from a cast card (CR 112.1). */
    @Serializable @SerialName("spell") data object Spell : StackItemKind
    /** A copy of a spell (CR 707.10): not a card, a spell of its own (it is "this spell" when it resolves, with its
     * own [StackItem.cast]); ceases to exist when it leaves the Stack (CR 707.10a, 704.5e). */
    @Serializable @SerialName("spell-copy") data class SpellCopy(
        val copied: ObjectId,
        // spm
        /** Exceptions to the copy ("except the copy isn't legendary", CR 707.9b, 707.10): part of its copiable values. */
        val except: List<arcanum.api.CopyException> = emptyList(),
        /** The whole copiable values of the spell it copies, when it has several faces (CR 707.10g, 709.5b), kept for when
         * that spell has left the Stack: what the token it becomes has (CR 707.10f). */
        val values: CopiableValues? = null,
    ) : StackItemKind
    /** An activated ability (CR 602). */
    @Serializable @SerialName("activated") data object Activated : StackItemKind
    /** A triggered ability (CR 603), delayed and reflexive ones included. */
    @Serializable @SerialName("triggered") data object Triggered : StackItemKind
}

/** [amount] of a divided amount assigned to [target] of slot [slot] (CR 601.2d). */
@Serializable
data class DividedShare(val slot: String, val target: TargetRef, val amount: Int)

/** The event a triggered ability triggered on (CR 603.2): its objects by role, players and amount ([arcanum.api.EventPattern]). */
@Serializable
data class TriggerEvent(
    val objects: List<RoleObjects> = emptyList(),
    val players: List<PlayerId> = emptyList(),
    val amount: Int? = null,
    // dft
    /** The X announced for the ability whose cost the event paid (a cycling {X}). */
    val x: Int? = null,
    // ltr chunk 11
    /** The kinds of counter the event put ("one of each of those kinds of counters"). */
    val counterKinds: List<arcanum.api.CounterKind> = emptyList(),
    // afr chunk 12
    /** The results of the dice the event rolled, after the roll's modifiers (CR 706.2): "If any of those results was 10 or higher". */
    val rolls: List<Int> = emptyList(),
    // m12 sweep
    /** Who controlled, as it happened, the object the trigger names by its controller ([arcanum.api.Players.EventController]). */
    val controllers: List<PlayerId> = emptyList(),
)

/** The objects of an event in one [role] ("it", "that creature"). */
@Serializable
data class RoleObjects(val role: EventRole, val ids: List<ObjectId>)

/**
 * Last known information of an object (CR 608.2h, 603.10): what it was just before it left its zone, as everyone
 * could see it (D33).
 */
@Serializable
data class ObjectSnapshot(
    val id: ObjectId,
    val owner: PlayerId,
    val controller: PlayerId?,
    val zone: Zone,
    /** Null when the view had none for it. */
    val characteristics: Characteristics?,
    val counters: List<CounterEntry> = emptyList(),
    val damage: Int = 0,
    val tapped: Boolean = false,
    val token: Boolean = false,
    val attachedTo: TargetRef? = null,
    /** How it was cast ([GameObject.cast]). */
    val cast: CastFacts? = null,
    /** Its card memory (D22): what its linked abilities remembered (CR 607.2a), e.g. the card it exiled. */
    val linked: Bindings = Bindings.EMPTY,
    /** Its statuses ([GameObject.statuses]) but those of copying and merging, which its [characteristics] already show, and when it last
     * transformed ([snapshotStatuses]). */
    val statuses: List<ObjectStatus> = emptyList(),
    // fra
    /** It was an attacking creature ("if it wasn't attacking", CR 608.2h). */
    val attacking: Boolean = false,
    // mkm
    /** Its marks ([GameObject.marks]): "if the sacrificed creature was suspected" (CR 608.2h). */
    val marks: List<arcanum.api.ObjectMark> = emptyList(),
    // one
    /** Its copiable values (CR 707.2) when they weren't those of its card alone ([arcanum.engine.view.Copiable.plain]): a copy effect,
     * a prototype or a merge made them; for "a token that's a copy of it" once it has left (CR 608.2h). */
    val copiable: CopiableValues? = null,
    // khm
    /** The objects attached to it ("if it was enchanted or equipped", CR 603.10a, 608.2h); empty: none, and not stored. */
    val attachments: List<ObjectId> = emptyList(),
    // emn
    /** The mana cost its mana value came from when that wasn't its [characteristics]' own: its front face's while its back face was up,
     * both front faces' of a melded permanent (CR 202.3b-c, 608.2h; [arcanum.engine.query.FrontFaces.cost]). */
    val frontFaceCost: arcanum.api.ManaCost? = null,
    // soi fixes
    /** It was a blocking creature ("if it was blocking", CR 509.1g, 608.2h). */
    val blocking: Boolean = false,
    /** It was a blocked creature, also with every creature blocking it gone (CR 509.1h, 608.2h). */
    val blocked: Boolean = false,
    /** It was an unblocked creature: attacking, once blockers were declared (CR 509.1h, 508.4d, 608.2h). */
    val unblocked: Boolean = false,
    /** It was the only attacking creature ("if it was attacking alone", CR 506.5, 608.2h). */
    val attackingAlone: Boolean = false,
    // cr 36
    /** It stationed permanents using its toughness rather than its power ([arcanum.api.Mechanic.StationsWithToughness], CR 702.184c, 608.2h). */
    val stationsWithToughness: Boolean = false,
    // ori sweep
    /** A spell that couldn't be copied ([arcanum.api.Mechanic.CantBeCopied], CR 707.10, 608.2h). */
    val cantBeCopied: Boolean = false,
    // cr 61
    /** Its base power when that wasn't its power (CR 208.4b, 608.2h): effects or counters modified it; null: the power of its [characteristics]. */
    val basePower: Int? = null,
) {
    /** This with its part in the combat of [state], the one it was seen in (CR 506.4): whether it was attacking (alone), blocking, blocked or unblocked. */
    internal fun inCombatOf(state: GameState): ObjectSnapshot {
        val combat = state.combat ?: return this
        val attack = combat.attackers.firstOrNull { it.id == id }
        val blocking = combat.isBlocking(id)
        return if (attack == null && !blocking) this
        else copy(attacking = attack != null, blocking = blocking, blocked = combat.isBlocked(id), unblocked = combat.isUnblocked(id),
            attackingAlone = combat.isAttackingAlone(id))
    }

    /** Whether a rule that applied to it as it last existed and is kept here matches [mechanic] (CR 608.2h). */
    internal fun ruledBy(mechanic: (arcanum.api.Mechanic) -> Boolean): Boolean = stationsWithToughness && mechanic(arcanum.api.Mechanic.StationsWithToughness) ||
        cantBeCopied && mechanic(arcanum.api.Mechanic.CantBeCopied)

    /** This without what blocks did to it, for comparing what doesn't read that. */
    internal fun withoutBlocks(): ObjectSnapshot =
        if (blocking || blocked || unblocked) copy(blocking = false, blocked = false, unblocked = false) else this
}

/** The statuses of [o] an [ObjectSnapshot] keeps: all but those of copying and merging, which its characteristics show, and when it last
 * transformed (CR 701.27g) and who may go on looking at it (CR 406.3), which nothing asks once it has left. */
internal fun snapshotStatuses(o: GameObject): List<ObjectStatus> =
    if (o.statuses.isEmpty()) o.statuses
    else o.statuses.filter { it !is ObjectStatus.Merged && it !is ObjectStatus.FixedCopies && it !is ObjectStatus.GainedInCopying && it !is ObjectStatus.FaceParts &&
        it !is ObjectStatus.LastTransformed && it !is ObjectStatus.LookedAtBy && it !is ObjectStatus.PhasedOutAs &&
        it != ObjectStatus.ForecastRevealed }
