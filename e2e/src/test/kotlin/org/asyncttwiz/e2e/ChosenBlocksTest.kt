package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.asyncttwiz.android.COMBAT_SLOT_TAG
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** CMB-108 (CR 509.1a): an effect lets the attacker choose how the other player's creatures block: she has the block screen, he waits. */
class ChosenBlocksTest : E2e() {
    private fun goOn(player: E2ePlayer) = player.once {
        if (player.status == GameDevice.Status.YourMove || player.status is GameDevice.Status.Stopped)
            player.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let(player::tap)
    }

    // CMB-108, TRN-151: Bob has an Ash Pup; Alice casts Ember Drill and attacks with a hasty Dasher: her phone turns to his side and declares blockers with his Pup, which
    // she can't leave out, his says she is choosing his blocks; her Block (1) makes the Pup block, and both 1/1s die
    @Test fun theAttackerChoosesTheBlocks() {
        startGame(TestDeck("Drills", listOf(TestCards.dasher to 20, TestCards.drill to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { a, b -> "Ember Dasher" in hand(a) && "Ember Drill" in hand(a) && "Ash Pup" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.hold("To combat")
        waitUntil("Bob's Main 1") { bob.inOwnMain() }
        bob.playFromHand("Ash Pup", this)
        waitUntil("Bob's Pup", along = listOf(alice)) { bob.field("Ash Pup").isNotEmpty() && bob.inOwnMain() }
        bob.hold(requireNotNull(bob.stepArrow()))
        waitUntil("Alice's next Main 1", along = listOf(bob)) {
            if (alice.status is GameDevice.Status.Stopped) alice.once { alice.stepArrow()?.let(alice::tap) }
            alice.inOwnMain() && alice.state.turn.number >= 3
        }
        alice.playFromHand("Ember Dasher", this)
        waitUntil("the Dasher", along = listOf(bob)) { alice.field("Ember Dasher").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Drill", this)
        waitUntil("the Drill resolved", along = listOf(bob)) { goOn(bob); alice.state.effects.isNotEmpty() && alice.inOwnMain() }
        alice.tap("To combat")
        waitUntil("Alice declaring attackers") { alice.state.turn.step == TurnStep.DeclareAttackers && alice.stepArrow() == "No attack" }
        alice.stageAttacker("Ember Dasher", this)
        alice.declare("Attack (1)", this)
        waitUntil("Alice choosing Bob's blocks: ${alice.screen()}") {
            goOn(bob)
            alice.state.turn.step == TurnStep.DeclareBlockers && alice.status == GameDevice.Status.YourMove && alice.stepArrow() == "No blocks"
        }
        waitUntil("the band: ${alice.screen()}") { alice.showsText("You choose ${bob.name}'s blocks") }
        waitUntil("Bob waits for them: ${bob.screen()}") { bob.showsText("${alice.name} is choosing your blocks", substring = true) }
        assertFalse(bob.stepArrow() == "No blocks", "Bob has no blocks to declare: ${bob.screen()}")
        alice.combatWorkedOut(this)
        alice.battlefieldCard("Ash Pup", owner = bob).performClick()
        run(skip = java.time.Duration.ofSeconds(1))
        alice.node(hasTestTag(COMBAT_SLOT_TAG)).performClick()
        waitUntil("the block staged: ${alice.screen()}") { alice.stepArrow() == "Block (1)" }
        val life = bob.state.player(bob.me).life
        alice.declare("Block (1)", this)
        waitUntil("the Pup and the Dasher fought", along = listOf(bob)) {
            goOn(alice); goOn(bob)
            bob.field("Ash Pup").isEmpty() && alice.field("Ember Dasher").isEmpty()
        }
        assertEquals(life, alice.state.player(bob.me).life, "blocked, it dealt him nothing")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
