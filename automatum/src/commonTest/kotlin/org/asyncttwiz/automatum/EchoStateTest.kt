@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.state.ControlSince
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** TBL-190: a permanent whose echo is still to be asked for says "Echo" (CR 702.30a). */
class EchoStateTest {
    init {
        Cards.invent("Cinder Courser", "{2}{R}", "Creature — Elemental Horse", "Echo {2}{R}", "4/2")
    }

    private fun states(since: ControlSince?): List<String> {
        val table = EngineTable()
        val card = table.put(table.alice, Zone.Battlefield, "Cinder Courser").single()
        table.update(card) { it.copy(controlSince = since) }
        val state = table.state()
        return ComputedBoard.of(table.board(state, table.alice), table.base().definitions, table.definitions, table.alice, state,
            Engine.view(state)).cards.getValue(card).states
    }

    // TBL-190: it came under Alice's control since her last upkeep: her next one asks for the echo
    @Test fun anEchoStillToBeAskedForIsAState() = assertEquals(listOf("Echo"), states(ControlSince(PlayerId("alice"), 1, upkeeps = 0)))

    // TBL-190: long under her control, nothing is asked any more
    @Test fun anEchoNoLongerDueIsNoState() = assertEquals(emptyList(), states(ControlSince(PlayerId("alice"), 0)))
}
