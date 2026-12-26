package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Undo midway (owner principle 2026-12-04): while Alice stages attackers one Undo takes the whole staging back to just before
 * her To combat, in her Main 1, free; in Control first to her beginning of combat ("To attackers"), then to her Main 1.
 */
class UndoAttackTest : E2e() {
    private fun E2ePlayer.attackDraft() = shown.board.engine?.table?.attackDraft

    /** Alice's two Ash Pups from her first turn; her third turn's Main 1, To combat, both Pups staged. */
    private fun aliceStagesTwoPups(mode: ResponseMode) {
        startGame(TestDeck("Pups", listOf(TestCards.pup to 40)), TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { a, b -> hand(a).count { it == "Ash Pup" } >= 2 && "Mountain" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        for (i in 1..2) {
            alice.playFromHand("Ash Pup", this)
            waitUntil("Alice's Pup $i", along = listOf(bob)) { alice.field("Ash Pup").size == i && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } }
        }
        alice.hold("To combat")
        // Their passes up to there on the server too: where Bob's phone was first with them the board goes back and comes again, and in Control Alice would stop on the way
        waitUntil("Alice's turn 3", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 && alice.engine { device.session.pending.isEmpty() } }
        if (mode != alice.shown.settings.mode) {
            alice.game!!.settings(alice.shown.settings.copy(mode = mode))
            waitUntil("Alice's $mode") { alice.shown.settings.mode == mode && alice.settled(this) }
        }
        alice.tap("To combat")
        if (mode == ResponseMode.FullControl) {
            // Her tap of To attackers at her beginning of combat, once the board there has settled
            waitUntil("Alice past her beginning of combat", along = listOf(bob)) {
                if (alice.settled(this) && alice.state.turn.step == TurnStep.BeginningOfCombat && alice.showsControl("To attackers"))
                    alice.once { alice.tap("To attackers") }
                alice.state.turn.step == TurnStep.DeclareAttackers
            }
        }
        waitUntil("Alice declaring attackers", along = listOf(bob)) { alice.state.turn.step == TurnStep.DeclareAttackers }
        alice.stageAttacker("Ash Pup", this)
        waitUntil("one Pup staged") { alice.stepArrow() == "Attack (1)" && alice.settled(this) }
        alice.stageAttacker("Ash Pup", this, index = 1)
        waitUntil("both Pups staged, on Bob's table too", along = listOf(bob)) {
            alice.stepArrow() == "Attack (2)" && alice.settled(this) && bob.attackDraft().orEmpty().size == 2
        }
    }

    private fun assertNoDialogNorStaging() {
        assertFalse(alice.shows(hasTestTag("undo-point")), "no Undo dialog: ${alice.screen()}")
        assertNull(alice.game?.shown?.request, "no request")
        waitUntil("nothing staged on Bob's table", along = listOf(bob)) { bob.attackDraft() == null }
        assertFalse(alice.refusalSeen, "no note: ${alice.shownTexts}")
    }

    // HIS-275, HIS-273
    @Test fun twoStagedAttackersGoInOneUndo() {
        aliceStagesTwoPups(ResponseMode.AutoSkip)
        alice.tap("Undo")
        waitUntil("Alice in her Main 1, nothing staged") { alice.settled(this) && alice.inOwnMain() && alice.attackDraft() == null }
        assertNoDialogNorStaging()
    }

    // HIS-275, HIS-273, HIS-119
    @Test fun inControlUndoGoesToBeginningOfCombatThenMain1() {
        aliceStagesTwoPups(ResponseMode.FullControl)
        alice.tap("Undo")
        waitUntil("Alice at her beginning of combat with To attackers, nothing staged") {
            alice.settled(this) && alice.state.turn.step == TurnStep.BeginningOfCombat && alice.attackDraft() == null &&
                alice.shows(hasTestTag("main-button") and hasContentDescription("To attackers"))
        }
        assertNoDialogNorStaging()
        alice.tap("Undo")
        waitUntil("Alice in her Main 1") { alice.settled(this) && alice.inOwnMain() }
        assertNoDialogNorStaging()
    }
}
