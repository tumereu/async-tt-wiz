package arcanum.engine.query

import arcanum.engine.state.Bindings
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.view.AbilityOrigin

// m21 fixes
/**
 * Whose choices an ability another object gave refers to. "As this Aura enters, choose a color. Enchanted creature has protection
 * from the chosen color": the granted ability is printed on the Aura, within the ability that grants it (CR 607.1a), so "the chosen
 * color" is the Aura's choice (CR 607.2d), not one the creature made. The granted ability's names carry the granter under [HOLDER];
 * [Evaluator] reads remembered values ([arcanum.engine.state.GameObject.linked]) there first, then on the object with the ability (a
 * pair of linked abilities gained together is linked on that object, CR 607.5).
 */
internal object GrantedMemory {
    const val HOLDER = "\$memory-of"

    /** The object whose ability gave [self] its ability with [origin], when another object did: the innermost granter of a chain of
     * grants (where the words are printed), or the source of the effect that gave it. */
    fun holder(state: GameState, self: ObjectId, origin: AbilityOrigin): ObjectId? = granter(state, origin)?.takeIf { it != self }

    /** The names that make an ability with [origin] on [self] read its granter's memory ([holder]); none when it has no other granter. */
    fun names(state: GameState, self: ObjectId, origin: AbilityOrigin?): Bindings =
        origin?.let { holder(state, self, it) }?.let { Bindings.EMPTY.with(HOLDER, NamedValue.Objects(listOf(it))) } ?: Bindings.EMPTY

    /** The granter [names] holds. */
    fun of(names: Bindings): ObjectId? = (names[HOLDER] as? NamedValue.Objects)?.ids?.firstOrNull()

    private fun granter(state: GameState, origin: AbilityOrigin): ObjectId? = when (origin) {
        is AbilityOrigin.FromAbility -> granter(state, origin.by) ?: origin.source
        is AbilityOrigin.Expansion -> granter(state, origin.keyword)
        is AbilityOrigin.FromEffect -> state.effects[origin.effect]?.source
        else -> null
    }
}
