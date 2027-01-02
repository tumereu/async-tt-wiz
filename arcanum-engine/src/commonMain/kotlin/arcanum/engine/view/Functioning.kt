package arcanum.engine.view

import arcanum.api.Ability
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.MarkRules
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone

/**
 * Where an ability functions (CR 113.6): the zones it states ([Ability.Static.functionsIn] and the like), else the
 * default worked out from what it does (CR 113.6a–m). Abilities of instants and sorceries function on the Stack, those
 * of other objects on the battlefield.
 */
object Functioning {
    val EVERYWHERE: Set<Zone> = setOf(
        Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command, Zone.Outside,
    )
    private val SELF_TURNED_FACE_UP = EventPattern.TurnedFaceUp(ObjectFilter.Is(Objects.Self))

    fun zones(ability: Ability, instantOrSorcery: Boolean): Set<Zone> {
        val usual = if (instantOrSorcery) setOf(Zone.Stack) else setOf(Zone.Battlefield)
        return when (ability) {
            is Ability.Static -> ability.functionsIn?.toSet() ?: staticZones(ability, usual)
            is Ability.Activated -> ability.functionsIn?.toSet() ?: activatedZones(ability, usual)
            is Ability.Triggered -> ability.functionsIn?.toSet() ?: triggeredZones(ability, usual)
            is Ability.SpecialAction -> ability.functionsIn?.toSet() ?: usual
            is Ability.Spell -> setOf(Zone.Stack)
            else -> usual
        }
    }

    private fun staticZones(ability: Ability.Static, usual: Set<Zone>): Set<Zone> = when {
        // CR 113.6a
        ability.characteristicDefining -> EVERYWHERE
        ability.mechanics.isEmpty() -> usual
        // CR 113.6e, f: how and from where this object can be played or cast (tla, ecl: "you may cast this spell as though it had
        // flash [if …]" works where the card is cast from, its condition checked as the static applies)
        ability.mechanics.all { it is Mechanic.MayPlay || it is Mechanic.CastRestriction || it == Mechanic.InstantSpeed } && ability.selfOnly() -> EVERYWHERE
        // cr 60, CR 113.6e: an ability that gives this object another one about how it can be cast ("This spell has flash as long as …"): on the Stack only
        // (whether it may be cast then: Legality.ownConditionalFlash)
        ability.mechanics.all { it is Mechanic.GainAbilities && it.abilities.isNotEmpty() && it.abilities.all { a -> a == Keyword.Flash } } && ability.selfOnly() ->
            setOf(Zone.Stack)
        // CR 113.6h: how it enters
        ability.mechanics.all { it is Mechanic.Replacement && it.event.isSelfEntering() } -> EVERYWHERE
        // mkm: "As this creature enters or is turned face up, …": how it enters (CR 113.6h), and as it turns on the battlefield (CR 614.1e)
        ability.mechanics.all { it is Mechanic.Replacement && (it.event.isSelfEntering() || it.event == SELF_TURNED_FACE_UP) } &&
            ability.mechanics.any { (it as Mechanic.Replacement).event.isSelfEntering() } -> EVERYWHERE
        // CR 113.6d, g: what this spell costs, that it can't be countered or copied
        ability.mechanics.all { it.isOwnCastingRule() } && ability.selfOnly() -> setOf(Zone.Stack)
        // cr 20, CR 702.131a, b: ascend's static ability is a permanent's; on an instant or sorcery it is a spell ability, followed as it resolves
        ability.mechanics.all { it is Mechanic.GetsDesignation } -> setOf(Zone.Battlefield)
        // "as it resolves" replacements of the spell itself (rebound, buyback): on the Stack
        ability.mechanics.all { it is Mechanic.Replacement && it.event.isSelfLeaving(Zone.Stack) } -> setOf(Zone.Stack)
        else -> usual
    }

    private fun activatedZones(ability: Ability.Activated, usual: Set<Zone>): Set<Zone> {
        // CR 113.6j, m: a cost that moves the object out of a zone works in that zone
        ability.cost.parts.forEach { part ->
            when {
                part is CostPart.Discard && part.what == CostObjects.Self -> return setOf(Zone.Hand)
                part is CostPart.Exile && part.what == CostObjects.Self -> return setOf(part.from)
                part is CostPart.PutOnBottomOfLibrary && part.what == CostObjects.Self -> return setOf(part.from)
                part is CostPart.PutIntoGraveyard && part.what == CostObjects.Self -> return setOf(part.from)
                part is CostPart.Reveal && part.what == CostObjects.Self -> return setOf(Zone.Hand)
            }
        }
        // An effect that puts this object onto the battlefield works where it is not: the graveyard (unearth-like)
        // cr 60: also in a step within another or in a delayed trigger it creates ("… at the beginning of the next end step"); not when its cost
        // or something before it puts the object there first
        return if (!ability.cost.putsSelfElsewhere() && returnsSelf(ability.instructions) == true) setOf(Zone.Graveyard) else usual
    }

    // cr 60
    /** What [instructions] first do with where this object is (CR 113.6m): true, they put it onto the battlefield; false, they put it somewhere else, or
     * wait for that to happen, so what they do with it afterwards says nothing about where the ability works; null, neither. */
    private fun returnsSelf(instructions: Instructions): Boolean? =
        returnsSelf(instructions.steps) ?: instructions.modes?.options.orEmpty().firstNotNullOfOrNull { returnsSelf(it.instructions) }

    private fun returnsSelf(steps: List<Step>): Boolean? = steps.firstNotNullOfOrNull { step ->
        when (step) {
            is Step.Do -> returnsSelf(step.effect)
            is Step.Simultaneously -> returnsSelf(step.steps)
            is Step.Pay -> if (step.cost?.putsSelfElsewhere() == true) false else returnsSelf(step.steps)
            is Step.May -> returnsSelf(step.steps)
            is Step.If -> returnsSelf(step.then) ?: returnsSelf(step.otherwise)
            is Step.ForEach -> returnsSelf(step.steps)
            is Step.Repeat -> returnsSelf(step.steps)
            is Step.RepeatWhile -> returnsSelf(step.steps)
            is Step.Bind, is Step.BindValue, is Step.Modify, is Step.Choose, is Step.Vote, is Step.Manual -> null
        }
    }

    private fun returnsSelf(effect: Effect): Boolean? = when (effect) {
        is Effect.Move -> if (effect.objects == Objects.Self) effect.to.zone == Zone.Battlefield else null
        is Effect.Sacrifice -> if (effect.objects == Objects.Self) false else null
        is Effect.Destroy -> if (effect.objects == Objects.Self) false else null
        is Effect.ReflexiveTrigger -> returnsSelf(effect.instructions)
        is Effect.CreateDelayedTrigger ->
            if ((effect.trigger as? Trigger.On)?.events.orEmpty().any { it.movesSelf() }) false else returnsSelf(effect.instructions)
        else -> null
    }

    /** "When this creature dies", "when you sacrifice it". */
    private fun EventPattern.movesSelf(): Boolean = this is EventPattern.ZoneChange && objects.isSelfMoving() && to != Zone.Battlefield ||
        this is EventPattern.Sacrifice && objects.isSelfMoving() || this is EventPattern.Discard && cards.isSelfMoving()

    private fun arcanum.api.Cost.putsSelfElsewhere(): Boolean = parts.any { part ->
        part is CostPart.Sacrifice && part.what == CostObjects.Self || part is CostPart.Exile && part.what == CostObjects.Self
    }

    private fun triggeredZones(ability: Ability.Triggered, usual: Set<Zone>): Set<Zone> {
        val trigger = ability.trigger as? Trigger.On ?: return usual
        // CR 113.6k: a trigger condition that can't trigger from the battlefield works where it can trigger from
        return trigger.events.flatMapTo(mutableSetOf()) { eventZones(it, usual) }
    }

    /** The zones one event of a triggered ability's trigger makes it work in (CR 113.6k); [usual] when it works only where the object usually is. */
    fun eventZones(event: EventPattern, usual: Set<Zone>): Set<Zone> = when {
        event is EventPattern.Cast && event.spell.isSelf() -> setOf(Zone.Stack)
        event is EventPattern.Discard && event.cards.isSelf() -> setOf(Zone.Hand)
        // CR 702.29c: "when you cycle this card" triggers from the zone the card winds up in
        event is EventPattern.Cycle && event.cards.isSelf() -> EVERYWHERE
        // rvr: "when this card is put into your graveyard from your library" doesn't look back (CR 603.10, 603.10a): it is checked on
        // the card where it went, the graveyard (CR 113.6k)
        event is EventPattern.ZoneChange && event.objects.isSelfMoving() && event.from == Zone.Library && event.to != null &&
            event.to != Zone.Battlefield -> setOf(event.to!!)
        // "enters from your hand" is an enters ability: it works on the battlefield (CR 603.6a)
        event is EventPattern.ZoneChange && event.objects.isSelfMoving() && event.from != null &&
            event.from != Zone.Battlefield && event.to != Zone.Battlefield -> setOf(event.from!!)
        event is EventPattern.ZoneChange && event.objects.isSelfMoving() && event.from == null &&
            event.to != null && event.to != Zone.Battlefield -> EVERYWHERE
        // "When this card becomes plotted": a mark that can't live on a permanent is gained where it lives (exile, CR 702.170c)
        event is EventPattern.GotMark && event.objects.isSelf() && Zone.Battlefield !in MarkRules.of(event.mark).zones ->
            MarkRules.of(event.mark).zones
        else -> usual
    }

    private fun Ability.Static.selfOnly(): Boolean =
        (affects as? arcanum.api.Affected.Objects)?.objects == Objects.Self

    private fun ObjectFilter.isSelf(): Boolean = this == ObjectFilter.Is(Objects.Self)

    /** This object, also with qualifiers ("put into your graveyard from anywhere": this card, owned by you; bro fixes, CR 113.6k). */
    private fun ObjectFilter.isSelfMoving(): Boolean = isSelf() || (this as? ObjectFilter.And)?.all?.contains(ObjectFilter.Is(Objects.Self)) == true

    private fun EventPattern.isSelfEntering(): Boolean =
        this is EventPattern.ZoneChange && objects.isSelf() && to == Zone.Battlefield

    private fun EventPattern.isSelfLeaving(zone: Zone): Boolean =
        this is EventPattern.ZoneChange && objects.isSelf() && from == zone

    private fun Mechanic.isOwnCastingRule(): Boolean = when (this) {
        is Mechanic.AlternativeCost, is Mechanic.AdditionalCost, is Mechanic.PayManaBy, Mechanic.CantSpendMana,
        is Mechanic.XAtLeast, is Mechanic.XPaidWith, Mechanic.CantBeCountered, Mechanic.CantBeCopied -> true
        is Mechanic.CostChange -> what.isSelf()
        else -> false
    }
}
