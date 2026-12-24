package org.asyncttwiz.android

import arcanum.api.NumericProperty
import arcanum.api.Total
import arcanum.api.Value
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** STK-061, STK-191: the hint of a choice up to a total says the total; "at least 1" would read as if one card were enough. */
class ObjectsShapeTotalTest {
    private fun hint(total: Total?) = ObjectsShape.of(Decision.ChooseObjects(DecisionId("d"), PlayerId("a"), null, emptyList(), 1, null, "Exile", total)).instruction

    // STK-061, STK-191, CR 701.59a
    @Test fun aManaValueTotalIsRead() =
        assertEquals("Tap cards with total mana value 8 or more, then OK.", hint(Total(NumericProperty.ManaValue, Value.Fixed(8))))

    // CR 702.122a: crew's power, counted by its own rule, reads as power
    @Test fun aPowerTotalIsRead() {
        assertEquals("Tap cards with total power 3 or more, then OK.", hint(Total(NumericProperty.Power, Value.Fixed(3))))
        assertEquals("Tap cards with total power 3 or more, then OK.", hint(Total(NumericProperty.PowerFor(arcanum.api.Keyword.Crew.Kind), Value.Fixed(3))))
    }

    // CR 405.2, 608.2g, 707.10d: of the spells one effect casts, or the copies it makes, the first goes under the others: "1 goes on top" was wrong
    @Test fun anOrderOnTheStackSaysWhichGoesFirst() {
        fun shape(text: String) = ObjectsShape.of(Decision.ChooseObjects(DecisionId("d"), PlayerId("a"), null, emptyList(), 2, 2, text))
        fun hint(first: String) = "Drag the cards into order, or tap them in order: $first."
        val casts = shape("Order to cast, first cast first")
        assertEquals(hint("1 is cast first") to "Casting order", casts.instruction to casts.first)
        val copies = shape("Order the copies: the first one chosen goes on the Stack first")
        assertEquals(hint("1 goes on the Stack first") to "Order of the copies", copies.instruction to copies.first)
        val library = shape("Order on top, first on top")
        assertEquals(hint("1 goes on top") to "Top", library.instruction to library.first)
    }

    @Test fun withoutATotalItCountsAsBefore() = assertEquals("Tap at least 1 of the cards, then OK.", hint(null))
}
