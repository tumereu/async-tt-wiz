package org.asyncttwiz.android

import arcanum.api.CounterKind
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

    // STK-061, CR 118.3: "Remove two +1/+1 counters from among creatures you control": the counters the chosen cards have together
    @Test fun aCounterTotalIsRead() {
        assertEquals("Tap cards with 2 or more +1/+1 counters among them, then OK.",
            hint(Total(NumericProperty.Counters(CounterKind.PowerToughness(1, 1)), Value.Fixed(2))))
        assertEquals("Tap cards with 5 or more loyalty counters among them, then OK.", hint(Total(NumericProperty.Counters(CounterKind.Loyalty), Value.Fixed(5))))
        assertEquals("Tap cards with 3 or more counters among them, then OK.", hint(Total(NumericProperty.Counters(null), Value.Fixed(3))))
    }

    @Test fun withoutATotalItCountsAsBefore() = assertEquals("Tap at least 1 of the cards, then OK.", hint(null))
}
