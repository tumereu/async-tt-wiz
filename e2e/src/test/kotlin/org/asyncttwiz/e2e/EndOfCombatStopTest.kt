package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** STK-300 (CR 511.1, 602.5b): a land whose damage can be used only during the end of combat step, for a player on Quick. */
class EndOfCombatStopTest : E2e() {
    // STK-300, STK-172: Bob has a Cinder Dunes; Alice's Ember Dasher attacks him. His phone, on Quick, stops him at her end of combat step,
    // after the damage; he shoots the Dasher, passes, and the game goes on to her second main phase
    @Test fun aLandForTheEndOfCombatStopsItsPlayerThere() {
        startGame(TestDeck("Dashers", listOf(TestCards.mountain to 20, TestCards.dasher to 20)), TestDeck("Dunes", listOf(TestCards.cinderDunes to 40)),
            deal = { a, _ -> "Ember Dasher" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.hold("To combat")
        waitUntil("Bob's Main 1") { bob.inOwnMain() }
        bob.playFromHand("Cinder Dunes", this)
        waitUntil("Bob's Dunes", along = listOf(alice)) { bob.field("Cinder Dunes").isNotEmpty() && bob.inOwnMain() }
        bob.hold(requireNotNull(bob.stepArrow()))
        waitUntil("Alice's next Main 1", along = listOf(bob)) {
            if (alice.status is GameDevice.Status.Stopped) alice.once { alice.stepArrow()?.let(alice::tap) }
            alice.inOwnMain() && alice.state.turn.number >= 3
        }
        alice.playFromHand("Ember Dasher", this)
        waitUntil("the Dasher", along = listOf(bob)) { alice.field("Ember Dasher").isNotEmpty() && alice.inOwnMain() }
        alice.tap("To combat")
        waitUntil("Alice declaring attackers", along = listOf(bob)) { alice.state.turn.step == TurnStep.DeclareAttackers && alice.stepArrow() == "No attack" }
        alice.stageAttacker("Ember Dasher", this)
        val life = bob.state.player(bob.me).life
        alice.declare("Attack (1)", this)
        waitUntil("Bob's stop at Alice's end of combat: ${bob.screen()}", along = listOf(alice)) {
            bob.state.turn.step == TurnStep.EndOfCombat && (bob.status == GameDevice.Status.YourMove || bob.status is GameDevice.Status.Stopped)
        }
        assertEquals(life - 1, bob.state.player(bob.me).life, "the damage was dealt")
        waitUntil("Bob's game settled") { bob.settled(this) }
        bob.battlefieldCard("Cinder Dunes").performClick()
        waitUntil("the Dunes' abilities: ${bob.screen()}") { bob.shows(hasContentDescription("This land deals 1 damage", substring = true)) }
        bob.nodes(hasContentDescription("This land deals 1 damage", substring = true))[0].performClick()
        waitUntil("Bob asked for the target: ${bob.screen()}") { bob.showsText("Choose target attacking creature", substring = true) }
        bob.battlefieldCard("Ember Dasher", owner = alice).performClick()
        waitUntil("the Dasher died: ${bob.screen()}", along = listOf(alice)) { bob.field("Ember Dasher", alice.me).isEmpty() && bob.state.stack.isEmpty() }
        // STK-213: he acted in this step, so his pass in it is his own press
        waitUntil("Alice's Main 2: ${bob.screen()}", along = listOf(alice)) {
            if (bob.status == GameDevice.Status.YourMove) bob.once { bob.stepArrow()?.let(bob::tap) }
            alice.inOwnMain(TurnStep.PostcombatMain)
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
