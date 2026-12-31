package arcanum.engine.view

import arcanum.api.CardType
import arcanum.api.Subtype

// cr 67
/** What an effect that changes card types and subtypes leaves (CR 205.1a, b): for the layers, and for what a card is as it enters with such an effect. */
internal object TypeChanges {
    /** [types] with [add]ed ones, or [replace]d by them, without those it [remove]s. CR 205.1a: setting card types keeps instant and sorcery. */
    fun types(types: List<CardType>, add: List<CardType>, replace: Boolean, remove: List<CardType>): List<CardType> =
        (if (replace) add + types.filter { it == CardType.Instant || it == CardType.Sorcery } else types + add).distinct().filterNot { it in remove }

    /** [subtypes] of an object whose card types change from [before] to [after]. */
    fun subtypes(before: List<CardType>, after: List<CardType>, subtypes: List<Subtype>, add: List<Subtype>, replace: Boolean, remove: List<Subtype>): List<Subtype> {
        // CR 205.1a: new subtypes replace those of the same kind only
        val replacedKinds = if (replace) add.map { Subtypes.kindOf(it) }.toSet() else emptySet()
        // CR 205.1a: a subtype goes with its card type, unless it's also a subtype of a card type the object still has
        val kept = if ((before - after.toSet()).isEmpty()) subtypes else subtypes.filter { s -> Subtypes.kindOf(s).types.any { it in after } }
        return (kept.filterNot { Subtypes.kindOf(it) in replacedKinds } + add).distinct() - remove.toSet()
    }
}
