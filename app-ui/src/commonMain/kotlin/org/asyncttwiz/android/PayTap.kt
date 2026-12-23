package org.asyncttwiz.android

import arcanum.engine.decision.ManaUse
import org.asyncttwiz.automatum.ManaWays

/**
 * STK-024, STK-049 (review 147a9c5af6): one tap on an open payment (STK-140, problem report 9RSRF5: or on a hand card's extra in the
 * cast panel), as the player made it: kept while the tap before it is still worked out and taken once that one is done, on the
 * payment (or the extras) shown then (never a tap that silently does nothing).
 */
sealed interface PayTap {
    /** What was tapped, for the app log. */
    val what: String
    /** The table card that shakes when the tap no longer pays the payment (TBL-118); null for a chip in the panel. */
    val card: String?

    /** The battlefield card [cardId] tapped as a source. */
    data class Source(val cardId: String) : PayTap {
        override val what get() = "source $cardId"
        override val card get() = cardId
    }

    /** A chip in the panel or bar (pool mana, life, a source used with other objects) for the uses [group]. */
    data class Chip(val group: List<ManaUse>) : PayTap {
        override val what get() = "chip ${ManaWays.label(group.first())}"
        override val card: String? get() = null
    }

    /** [way] chosen with the corner chip of the table card [cardId]. */
    data class Way(val cardId: String, val way: ManaUse) : PayTap {
        override val what get() = "way ${ManaWays.label(way)} of $cardId"
        override val card get() = cardId
    }

    /** STK-140, ZON-082 (problem report 9RSRF5): a tap on the cast panel's extra chip of [key] (the engine's name for that extra,
     * [org.asyncttwiz.automatum.CastExtraChip.key]: its place in the panel may change while the tap waits), [name] as the chip says
     * it ([more]: on its box or count, else on its "−"), made at [at] (the app's clock, ns): shown at once, worked out in its turn. */
    data class Extra(val key: String, val more: Boolean, val name: String, val at: Long) : PayTap {
        override val what get() = "extra $name ${if (more) "+" else "−"}"
        override val card: String? get() = null
    }
}
