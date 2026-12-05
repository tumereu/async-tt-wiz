package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * HIS-277 (owner 2026-12-04): Alice's Cinder Brute (trample) is blocked by Bob's two Ash Pups and her division of its damage
 * opens; one Undo takes her back to just after the blocks, her priority in the declare blockers step, free, the blocks kept,
 * so she could still cast something first; passing again opens the division again.
 */
class UndoBeforeDamageTest : E2e() {
    private fun goOn(player: E2ePlayer) {
        if (!player.settled(this)) return
        player.once {
            if (player.status == GameDevice.Status.YourMove || player.status is GameDevice.Status.Stopped)
                player.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let(player::tap)
        }
    }

    private fun divisionOpen() = alice.shows(hasContentDescription("Division of combat damage"))

    // HIS-277, HIS-273
    @Test fun undoWithTheDivisionOpenGoesBackToJustAfterTheBlocks() {
        startGame(TestDeck("Brutes", listOf(TestCards.mountain to 20, TestCards.brute to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 10, TestCards.pup to 30)),
            deal = { a, b -> "Cinder Brute" in hand(a) && hand(b).count { it == "Ash Pup" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Cinder Brute", this)
        waitUntil("the Brute on the battlefield", along = listOf(bob)) { alice.field("Cinder Brute").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        for (n in 1..2) {
            bob.playFromHand("Ash Pup", this)
            waitUntil("Pup $n on the battlefield", along = listOf(alice)) { bob.field("Ash Pup").size == n && bob.inOwnMain() }
        }
        bob.hold("To combat")
        waitUntil("Alice's second Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number >= 3 }
        alice.tap("To combat")
        waitUntil("Alice declaring attackers", along = listOf(bob)) { alice.state.turn.step == TurnStep.DeclareAttackers }
        alice.stageAttacker("Cinder Brute", this)
        waitUntil("the Brute staged") { alice.stepArrow() == "Attack (1)" }
        alice.declare("Attack (1)", this)
        waitUntil("Bob declaring blockers") {
            goOn(alice); goOn(bob)
            bob.status == GameDevice.Status.YourMove && bob.stepArrow() == "No blocks"
        }
        for (n in 0..1) {
            bob.pickBlocker("Ash Pup", this, index = n)
            run(skip = java.time.Duration.ofSeconds(1))
            bob.bandCard("Cinder Brute", owner = alice).performClick()
            waitUntil("Pup ${n + 1} blocking") { bob.stepArrow() == "Block (${n + 1})" }
        }
        bob.declare("Block (2)", this)
        waitUntil("Alice's division, the game settled", along = listOf(bob)) { goOn(alice); alice.settled(this) && divisionOpen() }
        alice.tap("Undo")
        waitUntil("Alice back just after the blocks with her priority") {
            alice.settled(this) && !divisionOpen() && alice.state.turn.step == TurnStep.DeclareBlockers && alice.state.priority.holder == alice.me
        }
        assertFalse(alice.shows(hasTestTag("undo-point")), "no Undo dialog: ${alice.screen()}")
        assertNull(alice.game?.shown?.request, "no request")
        assertEquals(2, alice.state.combat?.blockers.orEmpty().size, "the blocks kept")
        // She passes again: the division opens again, and OK deals it
        waitUntil("her division again", along = listOf(bob)) { goOn(alice); alice.settled(this) && divisionOpen() }
        val life = alice.state.player(bob.me).life
        alice.tap("OK")
        waitUntil("the damage dealt", along = listOf(bob)) { goOn(alice); alice.state.turn.step != TurnStep.DeclareBlockers && !divisionOpen() &&
            alice.state.turn.step != TurnStep.CombatDamage || alice.state.player(bob.me).life < life }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
