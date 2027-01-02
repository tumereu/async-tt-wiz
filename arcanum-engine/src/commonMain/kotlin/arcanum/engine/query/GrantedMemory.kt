package arcanum.engine.query

import arcanum.api.Ability
import arcanum.api.CopyException
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.state.Bindings
import arcanum.engine.state.CopiableValues
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.fixedCopies
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Copiable

// m21 fixes
/**
 * Whose choices an ability another object gave refers to. "As this Aura enters, choose a color. Enchanted creature has protection
 * from the chosen color": the granted ability is printed on the Aura, within the ability that grants it (CR 607.1a), so "the chosen
 * color" is the Aura's choice (CR 607.2d), not one the creature made. The granted ability's names carry the granter under [HOLDER];
 * [Evaluator] reads remembered values ([arcanum.engine.state.GameObject.linked]) there first, then on the object with the ability.
 *
 * cr 46: a pair of linked abilities given together is linked on the object that has them, only to each other (CR 607.5): what they keep there
 * is under keys named by the ability or effect that gave them ([OWN]), apart from what the object's printed abilities keep.
 *
 * cr 06: abilities a permanent acquired by becoming a copy, or by having another object's activated abilities, are linked only to each
 * other, never to what its other abilities did (CR 607.5): what they remember is kept under keys of their own ([key]), named by what gave
 * them ([PAIR]). A choice none of them made is undefined (CR 607.5a). A permanent that entered as a copy made its choices as that copy, so
 * those are its own.
 */
internal object GrantedMemory {
    const val HOLDER = "\$memory-of"

    /** The name holding what gave the ability and those linked to it: a copy effect, or the object whose activated abilities it has. */
    private const val PAIR = "\$memory-pair"
    private const val MARK = "@pair:"

    /** dka: the name by which an effect object that gave an object another one's activated abilities as it resolved ([arcanum.api.Mechanic.GainAbilitiesOf.asResolved])
     * keeps which one the ability at [index] of its mechanic [mechanic] is from: linked only to the others that effect gave from it (CR 607.5). */
    fun lentAs(mechanic: Int, index: Int): String = "\$lent-by:$mechanic.$index"

    /** dka: the name by which such an effect object keeps the keyword whose ability the one at [index] of its mechanic [mechanic] is, if it is one's (equip, CR
     * 702.6a): the ability alone is gained, and it stays that keyword's ability ([arcanum.engine.view.keywordOf]). */
    fun lentKeyword(mechanic: Int, index: Int): String = "\$lent-keyword:$mechanic.$index"

    /** The name holding what gave the ability, for what it keeps on the object that has it. */
    private const val OWN = "\$memory-given"

    // cr 50
    /** The name saying that a copy effect gave its object the ability. */
    private const val COPIED = "\$memory-copied"

    /** The names of an ability a copy effect gave. */
    val OF_A_COPY: Bindings = Bindings.EMPTY.with(COPIED, NamedValue.Option("copied"))

    /** CR 607.2i, 607.5: whether [names]' ability is one its object has by a copy effect: a cost paid as the object was cast was never one that ability's
     * own linked ability asked. */
    fun ofACopy(names: Bindings): Boolean = COPIED in names.values

    /** dka, CR 607.5: whether [names]' ability is one its object has from another object (by a copy effect, "has all activated abilities of", or gained as an effect
     * resolved): the costs its object was cast with were asked by the object's own abilities, never by one linked to it. */
    fun fromAnother(names: Bindings): Boolean = ofACopy(names) || PAIR in names.values

    /** The object whose memory an ability reads, and the pair it belongs to there (null: the object's own). */
    private class Place(val holder: ObjectId, val pair: String?)

    /** The names that make an ability with [origin] on [self] read what is linked to it: its granter's memory when another object gave it
     * (the innermost granter of a chain of grants, where the words are printed, or the source of the effect that gave it), and only its
     * own pair's. */
    fun names(state: GameState, self: ObjectId, origin: AbilityOrigin?): Bindings {
        val place = place(state, self, origin ?: return Bindings.EMPTY)
        val names = if (place.holder == self) Bindings.EMPTY
            else Bindings.EMPTY.with(HOLDER, NamedValue.Objects(listOf(place.holder))).with(OWN, NamedValue.Option(given(origin)))
        val copied = printedOn(origin)?.let { copying(state, self, it) } != null
        return (if (copied) names.with(OF_A_COPY) else names).let { if (place.pair == null) it else it.with(PAIR, NamedValue.Option(place.pair)) }
    }

    /** What is printed on the object itself of [origin]: the ability, or the keyword it is of; null for what another object or effect gives. */
    private fun printedOn(origin: AbilityOrigin): AbilityOrigin.Printed? = when (origin) {
        is AbilityOrigin.Printed -> origin
        is AbilityOrigin.Expansion -> printedOn(origin.keyword)
        else -> null
    }

    /** The granter [names] holds. */
    fun of(names: Bindings): ObjectId? = (names[HOLDER] as? NamedValue.Objects)?.ids?.firstOrNull()

    /** The key [names]' ability keeps and reads [key] under on its [of] granter, or on its own object when nothing granted it. */
    fun key(names: Bindings, key: String): String = (names[PAIR] as? NamedValue.Option)?.let { key + MARK + it.option } ?: key

    /** The key [names]' ability keeps and reads [key] under on the object it is on; what a keyword's cost named as the object was cast is the
     * object's, whichever effect gave it the keyword. */
    fun ownKey(names: Bindings, key: String): String = when {
        of(names) == null -> key(names, key)
        key in arcanum.api.KeywordExpansions.COST_NAMES -> key
        else -> (names[OWN] as? NamedValue.Option)?.let { key + MARK + it.option } ?: key
    }

    /** What gave an object its ability [origin]: the same for the abilities given together (CR 607.5). */
    private fun given(origin: AbilityOrigin): String = when (origin) {
        is AbilityOrigin.FromAbility -> "g:${origin.source}:${origin.by.key}"
        is AbilityOrigin.Expansion -> given(origin.keyword)
        is AbilityOrigin.FromEffect -> "e:${origin.effect.value}"
        else -> origin.key
    }

    /** [key] without the pair it is kept for. */
    fun plainKey(key: String): String = key.substringBefore(MARK)

    private fun place(state: GameState, on: ObjectId, origin: AbilityOrigin): Place = when (origin) {
        is AbilityOrigin.FromAbility -> place(state, origin.source, origin.by)
        is AbilityOrigin.Expansion -> place(state, on, origin.keyword)
        is AbilityOrigin.FromEffect -> state.effects[origin.effect]?.let { e ->
            (e.names[lentAs(origin.mechanic, origin.index)] as? NamedValue.Option)?.let { Place(on, "e:${origin.effect.value}:${it.option}") }
                ?: e.source?.let { Place(it, (e.names[PAIR] as? NamedValue.Option)?.option) }
        } ?: Place(on, null)
        is AbilityOrigin.Borrowed -> Place(on, "b:${origin.from}")
        is AbilityOrigin.Printed -> Place(on, copyGiving(state, on, origin))
        else -> Place(on, null)
    }

    /** One copy effect on an object: its [key], the values it gives and its exceptions. */
    private class Copying(val key: String, val timestamp: Long, val values: CopiableValues?, val except: List<CopyException>, val entering: Boolean)

    /** The copy effect that gave [id], a permanent that became a copy, its ability [origin]; null for its own abilities, those a copy
     * effect's exceptions added ("except it has this ability", CR 707.9a) and those of a permanent that entered as a copy. */
    private fun copyGiving(state: GameState, id: ObjectId, origin: AbilityOrigin.Printed): String? {
        val copy = copying(state, id, origin)?.takeIf { !it.entering } ?: return null
        val copied = Copiable.exceptions(Copiable.copiedByEffect(copy.values ?: return copy.key, state.objOrThrow(id).flipped), withoutAdded(copy.except))
        val abilities = copied.faceUp.faces.getOrNull(origin.face)?.abilities ?: copied.gained
        return copy.key.takeIf { origin.index < abilities.size }
    }

    /** The copy effect whose values [id] has, on the battlefield, its ability [origin] among them; null when it is no copy. */
    private fun copying(state: GameState, id: ObjectId, origin: AbilityOrigin.Printed): Copying? {
        val o = state.obj(id)?.takeIf { it.zone == Zone.Battlefield && !it.faceDown && origin.card == null } ?: return null
        val copies = state.effects.values.filter { it.locked?.contains(id) == true }.flatMap { e ->
            e.mechanics.filterIsInstance<Mechanic.CopyOf>().filterNot { arcanum.engine.view.Copiable.isForm(it) }.map {
                Copying(e.id.value, e.timestamp, e.copiedValues, it.except, arcanum.engine.action.Actions.COPIED in e.names.values)
            }
        } + o.fixedCopies.mapNotNull { fixed ->
            val source = state.obj(fixed.source) ?: return@mapNotNull null
            val copy = (source.definition.faces.getOrNull(source.face)?.abilities?.getOrNull(fixed.ability) as? Ability.Static)?.mechanics
                ?.filterIsInstance<Mechanic.CopyOf>()?.firstOrNull() ?: return@mapNotNull null
            Copying("${fixed.source}:${fixed.ability}", source.timestamp, fixed.values, copy.except, entering = false)
        }
        // CR 613.2a, 613.7: the latest one's values are those it has
        return copies.maxByOrNull { it.timestamp }
    }

    private fun withoutAdded(except: List<CopyException>): List<CopyException> = except.mapNotNull { e ->
        when (e) {
            is CopyException.AddAbilities -> null
            is CopyException.IfType -> e.copy(then = withoutAdded(e.then))
            // akh chunk 04
            is CopyException.IfMarked -> e.copy(then = withoutAdded(e.then))
            else -> e
        }
    }
}
