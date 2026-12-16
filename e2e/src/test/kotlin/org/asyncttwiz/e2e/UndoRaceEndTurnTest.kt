package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report JJY3ZY: the player held End turn; the other player answered their upkeep trigger's question; before that reached
 * the phone the player tapped Undo: shown as free ("Undid: End turn"), the server refused it (it needed the other player's
 * approval), the game loaded again and the Undo dialog opened saying only "Undoing requires confirmation from …", no reason.
 */
class UndoRaceEndTurnTest : E2e() {
    // HIS-107, HIS-209, HIS-089, HIS-087 (problem report JJY3ZY): Alice ends her turn into Bob's upkeep, where his Toll Bell asks him to
    // pay; her phone hears nothing more while he declines; her Undo, free as her phone sees it, is refused by the server, and the
    // dialog that opens asks Bob and says why in plain words: his answer after that point
    @Test fun anUndoRefusedAfterTheOtherPlayersAnswerSaysWhy() {
        startGame(TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            TestDeck("Bells", listOf(TestCards.mountain to 20, TestCards.bell to 20)), bobStarts = true,
            deal = { a, b -> "Mountain" in hand(a) && "Mountain" in hand(b) && "Ember Toll Bell" in hand(b) })
        bothOpen()
        // (bothKeep goes on to Alice's Main 1, the game's second turn here)
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        bob.playFromHand("Ember Toll Bell", this)
        waitUntil("Bob's Bell", along = listOf(alice)) { bob.field("Ember Toll Bell").isNotEmpty() && bob.inOwnMain() }
        bob.hold(requireNotNull(bob.stepArrow()))
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.settled(this) }
        // Seven cards left: no discard in her cleanup
        alice.playFromHand("Mountain", this)
        waitUntil("Alice's Mountain", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() && alice.settled(this) }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Bob asked to pay for his Bell in his upkeep, Alice's End turn on the server", along = listOf(alice)) {
            bob.state.pending?.decision is Decision.May && bob.showsText("Don't pay") && bob.settled(this) &&
                alice.engine { device.session.pending.isEmpty() }
        }
        // Alice's phone hears nothing more until it loads the game again after her Undo: a head her app asks for before (a
        // list read showing the revisions it lacks) neither lets them through nor reaches it (her app would load the game
        // from it, Bob's answer with it)
        val undone = java.util.concurrent.atomic.AtomicBoolean(false)
        alice.connection.holdRevisions(anyHead = true, heads = true) { undone.get() }
        val before = serverGame()!!.headId
        fun bobsAnswers(events: List<org.asyncttwiz.protocol.game.GameEvent>) =
            events.count { e -> e.author == bob.id && e.engine?.steps.orEmpty().any { it.input is Input.Answer } }
        val answersBefore = bobsAnswers(bob.engine { device.session.events })
        bob.text("Don't pay").performClick()
        waitUntil("Bob's answer on the server") {
            serverGame()!!.headId != before && bob.engine { device.session.pending.isEmpty() }
        }
        assertEquals(answersBefore, bobsAnswers(alice.engine { device.session.events }), "Alice's phone hasn't heard Bob's answer")
        undone.set(true)
        alice.tap("Undo")
        waitUntil("Alice's Undo dialog, opened by the server's refusal, asking Bob and saying why") {
            alice.showsText("Ask ${bob.name}") && alice.shows(hasTestTag("undo-reason"))
        }
        val reason = alice.node(hasTestTag("undo-reason")).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        assertTrue(reason.startsWith("After this point: ${bob.name} "), "the reason names Bob's answer: $reason")
        assertTrue(alice.shows(hasText("Undoing requires confirmation from ${bob.name}.")), alice.screen())
        assertEquals(answersBefore + 1, bobsAnswers(bob.engine { device.session.events }), "Bob's answer is his own event")
    }
}
