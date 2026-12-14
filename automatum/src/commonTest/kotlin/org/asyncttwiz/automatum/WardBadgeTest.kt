@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import kotlin.test.Test
import kotlin.test.assertEquals

/** CMB-103 (owner, 2026-12-14): a ward's keyword badge carries its cost when the cost is mana. */
class WardBadgeTest {
    init {
        Cards.invent("Glasswing Sentry", "{1}{U}", "Creature — Bird", "Flying\nWard {2}", "1/3")
        Cards.invent("Bloodglass Sentry", "{1}{B}", "Creature — Horror", "Ward—Pay 3 life.", "2/2")
    }
    private val table = EngineTable()

    private fun computed(name: String): ComputedCard {
        val card = table.put(table.alice, Zone.Battlefield, name).single()
        val state = table.state()
        return ComputedBoard.of(table.board(state, table.alice), table.base().definitions, table.definitions, table.alice, state,
            Engine.view(state)).cards.getValue(card)
    }

    // CMB-103: "Ward {2}" with its mana cost
    @Test fun aWardWithAManaCost() {
        val sentry = computed("Glasswing Sentry")
        assertEquals(listOf("Flying", "Ward"), sentry.keywords)
        assertEquals(listOf("Ward {2}"), sentry.wards)
    }

    // CMB-103: a ward paid otherwise is just "Ward"
    @Test fun aWardWithAnotherCost() = assertEquals(listOf("Ward"), computed("Bloodglass Sentry").wards)
}
