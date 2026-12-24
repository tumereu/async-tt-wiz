@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.TurnStep
import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** SYS-206: an answer the other player's device gave for a player (their Quick's one answer) reads as that player's answer. */
class AnswerForOtherTextTest {
    private val alice = PlayerId("alice")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")

    // SYS-206, HIS-288: Alice's one answer, given by Bob's device in an event of his, reads as hers ("Alice chose yes", to Alice "You chose
    // yes"), never as Bob's
    @Test fun anAnswerGivenForAPlayerReadsAsTheirs() {
        val may = Decision.May(DecisionId("d1"), alice, null, "Draw a card?")
        val answered = Change.PendingSet(Pending(may, Continuation.StateBased()), null)
        val event = GameEvent("e", "p", "bob", EnginePart(0, listOf(EngineStep(Input.Answer(may.id, Answer.YesNo(true)), listOf(answered)))))
        assertEquals("Alice chose yes · Draw a card?", EngineEventText.of(event, null, "bob", names, Departed.NONE))
        assertEquals("You chose yes · Draw a card?", EngineEventText.of(event, null, "alice", names, Departed.NONE))
        // Without the decision in its changes, the event's author as before
        val bare = event.copy(engine = EnginePart(0, listOf(EngineStep(Input.Answer(may.id, Answer.YesNo(true)), emptyList()))))
        assertEquals("Bob chose", EngineEventText.of(bare, null, "alice", names, Departed.NONE))
    }

    // STK-186, CR 702.132a (independent review, 2026-12-24): a player among the options of a choice (whom a spell with assist asks to help) reads
    // by name, never by account id
    @Test fun aPlayerChosenAmongOptionsReadsByName() {
        val state = GameState.of(players = listOf(PlayerState(alice, 20), PlayerState(PlayerId("bob"), 20)), objects = emptyMap(),
            turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))
        fun chose(option: String): GameEvent {
            val choice = Decision.ChooseOption(DecisionId("d2"), alice, null, listOf("nobody", "bob"), "Choose a player to assist")
            return GameEvent("e", "p", "alice", EnginePart(0, listOf(EngineStep(Input.Answer(choice.id, Answer.Option(option)),
                listOf(Change.PendingSet(Pending(choice, Continuation.StateBased()), null))))))
        }
        assertEquals("You chose Bob", EngineEventText.of(chose("bob"), state, "alice", names, Departed.NONE))
        assertEquals("Alice chose you", EngineEventText.of(chose("bob"), state, "bob", names, Departed.NONE))
        assertEquals("Alice chose nobody", EngineEventText.of(chose("nobody"), state, "bob", names, Departed.NONE))
    }
}
