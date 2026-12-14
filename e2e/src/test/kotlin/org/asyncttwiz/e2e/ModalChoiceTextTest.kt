package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report PKSNR3 (2026-12-06): the other player cast a modal spell ("Choose one — • Target opponent exiles a creature
 * they control. • Target opponent exiles an enchantment they control.") choosing its second mode; asked to pick an
 * enchantment, the reporter saw only "Choose one —" as the question and nothing highlighted.
 */
class ModalChoiceTextTest : E2e() {
    private val bar = hasContentDescription("Choose on the table")
    private val mode = "Target opponent exiles an enchantment they control."

    // STK-230, STK-181, CR 700.2: Alice casts Ember Grudge at Bob choosing its enchantment mode; Bob, asked on his table to pick an
    // enchantment of his, sees the Grudge's whole text with the chosen mode's line shining, never "Choose one —" as the question;
    // his pick exiles one of his two Ember Amplifiers. Bob on Normal: on Quick the identical Amplifiers are one answer, given for him
    // (SYS-208, SYS-206)
    @Test fun theOtherPlayersChosenModeShinesInTheQuestion() {
        startGame(TestDeck("Grudges", listOf(TestCards.mountain to 20, TestCards.grudge to 20)),
            TestDeck("Amplifiers", listOf(TestCards.mountain to 10, TestCards.amplifier to 30)), bobStarts = true,
            deal = { a, b -> "Ember Grudge" in hand(a) && hand(b).count { it == "Ember Amplifier" } >= 2 })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        for (n in 1..2) {
            bob.playFromHand("Ember Amplifier", this)
            waitUntil("Amplifier $n on Bob's battlefield", along = listOf(alice)) { bob.field("Ember Amplifier").size == n && bob.inOwnMain() }
        }
        bob.hold("To combat")
        // Her instant keeps priority for her in Bob's turn: she passes where her phone stops
        waitUntil("Alice's Main 1", along = listOf(bob)) {
            when (alice.status) {
                GameDevice.Status.CatchUp -> alice.once { alice.tapToWatch() }
                is GameDevice.Status.Stopped, GameDevice.Status.YourMove -> if (!alice.inOwnMain() && alice.state.turn.active != alice.me)
                    alice.stepArrow()?.takeIf { it != "To combat" }?.let { arrow -> alice.once { alice.tap(arrow) } }
                else -> {}
            }
            alice.inOwnMain()
        }
        bob.game!!.settings(bob.shown.settings.copy(mode = ResponseMode.Normal))
        waitUntil("Bob's Normal known on both phones", along = listOf(alice)) {
            alice.engine { device.opponentMode } == ResponseMode.Normal && bob.shown.settings.mode == ResponseMode.Normal
        }
        alice.playFromHand("Ember Grudge", this)
        waitUntil("the Grudge's modes: ${alice.screen()}") { alice.shows(hasText(mode, substring = true)) }
        alice.nodes(hasText(mode, substring = true))[0].performClick()
        waitUntil("Bob's choice asked on his table", along = listOf(alice)) {
            if (alice.shows(hasContentDescription("Choose targets"))) alice.once {
                alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
            }
            // On Normal Bob stops at the Grudge on the Stack: he lets it resolve
            if (bob.stepArrow() == "Resolve") bob.once { bob.tap("Resolve") }
            bob.state.pending?.decision is Decision.ChooseObjects && bob.shows(bar)
        }
        val asked = bob.state.pending?.decision as Decision.ChooseObjects
        assertEquals(mode, asked.text, "the question is the chosen mode's line")
        assertTrue(bob.shows(hasContentDescription("Question: ${TestCards.grudge.faces.first().rulesText}")), "the whole text: ${bob.screen()}")
        assertTrue(bob.shows(hasContentDescription("Choosing now: $mode")), "the chosen mode shining: ${bob.screen()}")
        assertFalse(bob.shows(hasText("Choose one —")), "no modal header as the title: ${bob.screen()}")
        bob.battlefieldCard("Ember Amplifier").performClick()
        waitUntil("one of Bob's Amplifiers exiled", along = listOf(alice)) {
            if (bob.state.pending?.decision is Decision.ChooseObjects && bob.field("Ember Amplifier").size == 2)
                bob.once { bob.battlefieldCard("Ember Amplifier", index = 1).performClick() }
            bob.field("Ember Amplifier").size == 1 && bob.state.pending == null && bob.state.stack.isEmpty()
        }
        assertFalse(bob.refusalSeen, "no refusal: ${bob.shownTexts}")
    }
}
