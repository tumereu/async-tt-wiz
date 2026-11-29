package org.asyncttwiz.e2e

import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performMouseInput
import arcanum.api.TurnStep
import arcanum.engine.decision.Decision
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Prod problem report YFJWGG (owner, 2026-11-29, Firefox on Windows: "Alt hover does not work in discard window. Should work
 * in all windows"): Alice plays in the desktop layout; Bob starts, so her first turn draws her an eighth card, and she ends it
 * with all eight in her hand: her cleanup's discard asks her for one. Alt held with the mouse over a card of that panel
 * inspects it, as holding it does on the phone, until Alt is let go.
 */
@Config(qualifiers = "w1440dp-h900dp-land-mdpi")
class AltInspectPanelTest : E2e() {
    private val inHandArea = hasAnyAncestor(hasContentDescription("Hand area"))

    // WEB-024, WEB-086 (problem report YFJWGG): Alt over a card of the cleanup's discard panel inspects it while held
    @Test fun altOverACardOfTheDiscardPanelInspectsIt() {
        startGame(bobStarts = true, aliceDesktop = true)
        bothOpen()
        alice.control("Keep").performMouseInput { click() }
        waitUntil("Alice's first Main 1, eight cards in her hand", along = listOf(bob)) {
            alice.inOwnMain() && alice.state.player(alice.me).hand.size == 8
        }
        alice.pastMainGuard()
        alice.pressKey(" ", shift = true)
        waitUntil("the cleanup's discard asked of Alice") {
            alice.state.turn.step == TurnStep.Cleanup && alice.state.pending?.decision is Decision.ChooseObjects &&
                alice.shows(hasContentDescription("Hand area")) && alice.settled(this)
        }
        assertIs<Decision.ChooseObjects>(alice.state.pending?.decision)
        // A card of the Hand area (not its "All to Hand" button): taller than wide
        val cards = alice.nodes(inHandArea and hasClickAction())
        val card = cards.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.height > it.boundsInRoot.width * 1.2f }
        assertTrue(card >= 0, "a card in the Hand area: ${alice.screen()}")
        cards[card].performMouseInput { moveTo(center) }
        run()
        assertTrue(!alice.shows(hasTestTag("card-inspection")), "nothing inspected before Alt: ${alice.screen()}")
        assertTrue(alice.key("Alt", true), "the finger key taken")
        waitUntil("the panel's card inspected while Alt is held") { alice.shows(hasTestTag("card-inspection")) }
        alice.key("Alt", false)
        waitUntil("the Inspect closed with Alt let go") { !alice.shows(hasTestTag("card-inspection")) }
        assertTrue("Finger key Alt down over " in E2ePlayer.log(), "the key and the card it was over logged")
        assertTrue(!alice.refusalSeen, "nothing refused: ${alice.shownTexts}")
    }
}
