package arcanum.engine.casting

import arcanum.api.Ability
import arcanum.api.Duration
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordExpansions
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Recorder
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Functioning

/**
 * reaudit cr 19, CR 400.7b, 611.3d: an ability a static ability gives a permanent spell ("Creature spells you cast have offspring {2}") and that
 * functions on the battlefield goes on being the permanent's that spell becomes, whether or not the static ability still applies. It is kept as an
 * effect object with the grant's own origin and timestamp ([EffectObject.grantedAs]), so it is the same ability: had once while the static
 * ability also gives it, and the one the spell's costs were paid for.
 */
internal object KeptGrants {
    /** [spell], a permanent spell controlled by [controller], is about to resolve: what it was given goes on on the permanent [becomes] (the spell's
     * own id for a copy, whose token takes over the effects on it, CR 707.10f, 111.13). */
    fun asItResolves(recorder: Recorder, spell: ObjectId, becomes: ObjectId, controller: PlayerId) {
        val given = recorder.snapshot().view[spell]?.characteristics?.abilities.orEmpty().filter { fromAnother(it.origin, spell) && worksOnBattlefield(it.ability) }
        given.forEach { keep(recorder, listOf(becomes), it, controller) }
    }

    /** [spell] became cast for the alternative cost of [inst]: when another object's static ability gave it the keyword that let it be cast so
     * (evoke, warp), the keyword stays with the spell and the permanent it becomes until the end of the game (CR 611.3d), wherever the
     * card had it and whatever becomes of that object. [cast]: the game as the cast was announced. False when nothing was kept. */
    fun asCast(recorder: Recorder, cast: Snapshot, spell: ObjectId, inst: AbilityInstance, controller: PlayerId): Boolean {
        val origin = (inst.origin as? AbilityOrigin.Expansion)?.keyword as? AbilityOrigin.FromAbility ?: return false
        if (!fromAnother(origin, spell)) return false
        val static = cast.view[origin.source]?.characteristics?.abilities?.firstOrNull { it.origin == origin.by }?.ability as? Ability.Static ?: return false
        val ability = (static.mechanics.getOrNull(origin.mechanic) as? Mechanic.GainAbilities)?.abilities?.getOrNull(origin.index) ?: return false
        if (!worksOnBattlefield(ability)) return false
        keep(recorder, listOfNotNull(spell, (spell as? ObjectId.Card)?.next()), AbilityInstance(ability, origin, inst.timestamp), controller)
        return true
    }

    /** cr 29, CR 400.7g: [spell] was put onto the Stack by the ability of [root], which an effect gave its card where it was cast from ("target
     * instant or sorcery card in your graveyard gains harmonize until end of turn"): that ability goes on applying to the spell, so what it does
     * there does too (harmonize's reduction, CR 702.180a). [before]: the game as the cast began, the card being [card]. */
    fun asProposed(recorder: Recorder, before: Snapshot, card: ObjectId, spell: ObjectId, root: AbilityOrigin, controller: PlayerId) {
        if (root !is AbilityOrigin.FromEffect && !fromAnother(root, card)) return
        val given = before.view[card]?.characteristics?.abilities?.firstOrNull { it.origin == root } ?: return
        if (recorder.snapshot().view[spell]?.characteristics?.abilities.orEmpty().any { it.origin == root }) return
        keep(recorder, listOf(spell), given, controller)
    }

    private fun keep(recorder: Recorder, on: List<ObjectId>, given: AbilityInstance, controller: PlayerId) {
        val origin = given.origin
        val id = EffectId("kept:${on.last()}:${origin.key}")
        val state = recorder.state
        if (id in state.effects) return
        recorder.record(Change.EffectAdded(EffectObject(id, listOf(Mechanic.GainAbilities(listOf(given.ability))), affects = null, locked = on, source = (origin as? AbilityOrigin.FromAbility)?.source,
            controller = controller, timestamp = given.timestamp ?: state.nextTimestamp(), createdTurn = state.turn.number, duration = Duration.Indefinitely,
            grantedAs = origin)))
    }

    /** Whether [origin] is a grant by a static ability of another object than [spell] (its own go with it), itself no part of another keyword. */
    private fun fromAnother(origin: AbilityOrigin, spell: ObjectId): Boolean =
        origin is AbilityOrigin.FromAbility && origin.source != spell && origin.by !is AbilityOrigin.Rule

    /** Whether [ability], or any that keyword stands for, functions on the battlefield (CR 113.6) or acts as the permanent enters (warp, CR
     * 702.185a); not one that only says how it can be cast. */
    private fun worksOnBattlefield(ability: Ability): Boolean = when (ability) {
        is Keyword -> KeywordExpansions.expand(ability)?.let { parts -> parts.isEmpty() || parts.any(::worksOnBattlefield) } ?: false
        is Ability.Static -> ability.mechanics.any { it is Mechanic.DelayedTriggerAsEnters || it is Mechanic.Replacement && it.event.let { e ->
            e is EventPattern.ZoneChange && e.objects == ObjectFilter.Is(Objects.Self) && e.to == Zone.Battlefield } } || Zone.Battlefield in Functioning.zones(ability, instantOrSorcery = false) &&
            !ability.mechanics.all { it is Mechanic.MayPlay || it is Mechanic.CastRestriction || it == Mechanic.InstantSpeed }
        else -> Zone.Battlefield in Functioning.zones(ability, instantOrSorcery = false)
    }
}
