package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasTestTag
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.EntryStep
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.ResponseMode
import org.asyncttwiz.protocol.game.UndoEntries
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * HIS-278 (owner 2026-12-04): in Control Alice goes on from her Main 2 to her end step and on to the next turn holding eight
 * cards; with her cleanup discard open one Undo takes her back to her end step priority, free.
 */
class UndoTurnBasedChoicesTest : E2e() {
    private fun discardOpen() = alice.state.pending?.let { UndoEntries.stepOf(it.continuation) } == EntryStep.Cleanup

    // HIS-278, HIS-273
    @Test fun undoWithTheCleanupDiscardOpenGoesBackToTheEndStep() {
        startGame(TestDeck("Pups", listOf(TestCards.pup to 40)), TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { _, b -> "Mountain" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        // Turn 1: Alice plays nothing; turn 3 she draws her eighth card
        alice.hold("To combat")
        waitUntil("Alice's turn 3", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 }
        alice.game!!.settings(alice.shown.settings.copy(mode = ResponseMode.FullControl))
        waitUntil("Alice's Control") { alice.shown.settings.mode == ResponseMode.FullControl && alice.settled(this) }
        waitUntil("Alice's cleanup discard open", along = listOf(bob)) {
            if (alice.settled(this) && !discardOpen() && alice.state.turn.active == alice.me &&
                (alice.status == GameDevice.Status.YourMove || alice.status is GameDevice.Status.Stopped))
                alice.once { alice.stepArrow()?.takeIf { it in listOf("Pass", "Next", "No attack", "End step", "To combat") ||
                    // Control's main button at her end step
                    it == "End turn" && alice.state.turn.step == TurnStep.End }?.let(alice::tap) }
            alice.settled(this) && discardOpen()
        }
        alice.tap("Undo")
        waitUntil("Alice back at her end step with her priority") {
            alice.settled(this) && !discardOpen() && alice.state.turn.step == TurnStep.End && alice.state.priority.holder == alice.me
        }
        assertFalse(alice.shows(hasTestTag("undo-point")), "no Undo dialog: ${alice.screen()}")
        assertNull(alice.game?.shown?.request, "no request")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
