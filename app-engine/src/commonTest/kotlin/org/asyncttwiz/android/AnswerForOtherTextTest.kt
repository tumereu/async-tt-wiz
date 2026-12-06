package org.asyncttwiz.android

import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** STK-237 (Autoplay, owner 2026-12-06): an answer the other player's device gave for a player reads as that player's answer. */
class AnswerForOtherTextTest {
    private val alice = PlayerId("alice")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")

    // STK-237, SYS-206: Alice's remembered yes, given by Bob's device in an event of his, reads "Alice chose" (to Alice "You chose"),
    // never as Bob's
    @Test fun anAnswerGivenForAPlayerReadsAsTheirs() {
        val may = Decision.May(DecisionId("d1"), alice, null, "Draw a card?")
        val answered = Change.PendingSet(Pending(may, Continuation.StateBased()), null)
        val event = GameEvent("e", "p", "bob", EnginePart(0, listOf(EngineStep(Input.Answer(may.id, Answer.YesNo(true)), listOf(answered)))))
        assertEquals("Alice chose", EngineEventText.of(event, null, "bob", names, Departed.NONE))
        assertEquals("You chose", EngineEventText.of(event, null, "alice", names, Departed.NONE))
        // Without the decision in its changes, the event's author as before
        val bare = event.copy(engine = EnginePart(0, listOf(EngineStep(Input.Answer(may.id, Answer.YesNo(true)), emptyList()))))
        assertEquals("Bob chose", EngineEventText.of(bare, null, "alice", names, Departed.NONE))
    }
}
