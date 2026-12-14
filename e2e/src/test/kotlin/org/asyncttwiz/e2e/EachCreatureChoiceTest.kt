package org.asyncttwiz.e2e

import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Prod problem report 6QKG9L (0.3.9, 2026-12-14, Killing Wave: "does not show which i am choosing nor what my opponent chose (board
 * or log)"): "For each creature, its controller sacrifices it unless they pay X life" asks once per creature, but the game log read
 * only "AngryPickle chose" for each answer, never which creature or what was chosen.
 */
class EachCreatureChoiceTest : E2e() {
    // HIS-289, HIS-288: Alice casts her two free creatures, then her free Ember Culling; she pays 2 life for the first creature asked
    // about and not for the other. The answer that ends it names both creatures with how each came out, in both players' game logs
    @Test fun theLogNamesEachCreatureWithItsAnswer() {
        startGame(TestDeck("Cullings", listOf(TestCards.mountain to 14, TestCards.oneType to 9, TestCards.twoTypes to 9, TestCards.culling to 8)),
            TestDeck.glimmers(), deal = { a, _ -> listOf("Lone Goat", "Elf Bear", "Ember Culling").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        for (creature in listOf("Lone Goat", "Elf Bear")) {
            alice.playFromHand(creature, this)
            waitUntil("her $creature on the battlefield", along = listOf(bob)) {
                if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                alice.field(creature).isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
            }
        }
        alice.playFromHand("Ember Culling", this)
        val paid = mutableListOf<String>()
        val declined = mutableListOf<String>()
        waitUntil("both questions answered, the Culling resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            val pending = alice.state.pending
            if (pending?.decision is Decision.May && pending.decision.player == alice.me && alice.showsText("Yes") && alice.showsText("No")) {
                val about = pending.about.map { cardName(alice.state, it).toString() }
                alice.once {
                    // The first creature asked about is paid for, the second not
                    if (paid.isEmpty()) { paid += about; alice.text("Yes").performClick() } else { declined += about; alice.text("No").performClick() }
                }
            }
            alice.state.stack.isEmpty() && alice.state.pending == null && paid.isNotEmpty() && declined.isNotEmpty() &&
                alice.engine { device.session.pending.isEmpty() }
        }
        val kept = paid.single()
        val lost = declined.single()
        assertTrue(alice.field(kept).isNotEmpty() && alice.field(lost).isEmpty(), "$kept kept, $lost sacrificed")
        alice.openGameLog(this)
        waitUntil("Alice's log naming each creature: ${alice.gameLogLines()}") {
            alice.gameLogLines().any { "your $kept: paid 2 life" in it && "your $lost: sacrificed" in it && it.startsWith("You chose") }
        }
        waitUntil("Bob caught up") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.state.stack.isEmpty() && bob.state.player(alice.me).life == 18
        }
        bob.openGameLog(this)
        waitUntil("Bob's log naming each of her creatures: ${bob.gameLogLines()}") {
            bob.gameLogLines().any { "${alice.name}'s $kept: paid 2 life" in it && "${alice.name}'s $lost: sacrificed" in it &&
                it.startsWith("${alice.name} chose") }
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
