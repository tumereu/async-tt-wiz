package org.asyncttwiz.android

import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.MatchEnding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** LOB-090 (owner, 2026-11-17: "Report"): the stand-ins still shown silently are reported as errors like every other one. */
class StandInReportsTest {
    private fun reported(block: () -> Unit): List<Fault> {
        val faults = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try { block() } finally { Faults.sink = sink }
        return faults
    }

    // LOB-090: a player whose name is missing reads "The other player", reported; a named one is no stand-in
    @Test fun aPlayerWithoutANameIsReported() {
        val faults = reported {
            assertEquals("The other player conceded", GameEndText.of("a", MatchEnding.Conceded("b"), emptyMap(), "a", mapOf("a" to "Alice")).reason)
        }
        assertEquals(listOf("GameEndText: player without a name"), faults.map { it.key })
        assertEquals("b", faults.single().details["player"])
        assertEquals("The other player", faults.single().details["shown"])
        assertEquals(emptyList(), reported {
            assertEquals("Bob conceded", GameEndText.of("a", MatchEnding.Conceded("b"), emptyMap(), "a", mapOf("a" to "Alice", "b" to "Bob")).reason)
        })
        val undo = reported { assertEquals("The other player undid", EngineEventText.undid(null, null, "a", "b", emptyMap())) }
        assertEquals(listOf("EngineEventText: player without a name"), undo.map { it.key })
    }

    // LOB-090: a draft card whose card data the pod didn't send reads "Card data unavailable", reported with its digest
    @Test fun aDraftCardWithoutItsCardDataIsReported() {
        val faults = reported { assertEquals("Card data unavailable", cardDataUnavailable("PodGridView", "digest-1")) }
        assertEquals(listOf("PodGridView: draft card without its card data"), faults.map { it.key })
        assertEquals("digest-1", faults.single().details["definition"])
    }

    // LOB-090: a choice panel's player without a name reads "The other player", a draft history's "a player", both reported; named
    // players and the viewer's own "You" are no stand-ins
    @Test fun choicePanelAndDraftHistoryPlayersWithoutANameAreReported() {
        val names = mapOf("a" to "Alice")
        val faults = reported {
            assertEquals("The other player", flowPlayerName("b", "a", names))
            assertEquals("a player", podHistoryPlayerName(names, "c"))
        }
        assertEquals(listOf("SharedFlowPanel: player without a name", "PodHistoryView: player without a name"), faults.map { it.key })
        assertEquals(listOf("b", "c"), faults.map { it.details["player"] })
        assertEquals(emptyList(), reported {
            assertEquals("You", flowPlayerName("a", "a", names))
            assertEquals("Bob", flowPlayerName("b", "a", names + ("b" to "Bob")))
            assertEquals("Alice", podHistoryPlayerName(names, "a"))
        })
    }

    // LOB-090: a choice to name without its source reads "Automatum", reported; triggers of several sources are "Triggers" by design
    @Test fun aChoiceWithoutItsSourceIsReported() {
        val color = Decision.ChooseColor(DecisionId("c1"), PlayerId("a"), null, arcanum.api.Color.all)
        val faults = reported { assertEquals("Automatum", sourcelessName(color)) }
        assertEquals(listOf("SharedFlowPanel: choice without a source to name"), faults.map { it.key })
        assertEquals("c1", faults.single().details["decision"])
        assertEquals(emptyList(), reported {
            assertEquals("Triggers", sourcelessName(Decision.OrderTriggers(DecisionId("o1"), PlayerId("a"), triggers = emptyList())))
        })
    }

    // STK-022, STK-030 (fault 2YMNXT: the speed rule's trigger in the trigger order panel read "Trigger 1"): a trigger the rules give a
    // player, with no source, is drawn as its rule's ability card ("Speed") with its own text, no stand-in; a card's trigger has none
    @Test fun aRuleTriggerToOrderIsNamedAfterItsRule() {
        val speed = arcanum.engine.decision.TriggerOption(0, null, "Whenever one or more opponents lose life during your turn, …",
            arcanum.engine.view.AbilityOrigin.Rule("speed"))
        val faults = reported {
            val card = assertNotNull(ruleTriggerCard(speed))
            assertEquals("Speed", card.name)
            assertEquals("Speed", card.ability?.source)
            assertEquals(speed.text, card.ability?.text)
        }
        assertEquals(emptyList(), faults.map { it.key })
        assertNull(ruleTriggerCard(speed.copy(source = arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("c1"), 0), origin = null)))
    }
}
