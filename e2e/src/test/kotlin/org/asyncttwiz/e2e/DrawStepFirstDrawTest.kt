package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report MAAHAX (owner, 0.3.13, 2026-12-31, "extra ping from the orc dude?"): the opponent's Orcish Bowmasters dealt 1 damage for
 * the one card drawn in the draw step, though it triggers on "a card except the first one they draw in each of their draw steps". The
 * engine looked for an earlier draw in the step when the draw itself was already among the step's events, so it counted as its own
 * predecessor. Bob has an Ember Harrier (the same wording) out; Alice's turn comes.
 */
class DrawStepFirstDrawTest : E2e() {
    /** Bob's Harrier asking him for a target, or already on the Stack, on Alice's or his own table. */
    private fun pinging(): Boolean = listOf(alice, bob).any { p ->
        p.game?.shown?.engine?.let { s -> s.pending?.decision is Decision.Targets || s.stack.isNotEmpty() } == true
    }

    // CR 504.1, 603.2: Alice's draw step draw triggers nothing; the card she then draws in her main phase does, once
    @Test fun theDrawStepsOwnDrawDoesntTriggerIt() {
        startGame(TestDeck("Readings", listOf(TestCards.mountain to 20, TestCards.study to 20)),
            TestDeck("Harriers", listOf(TestCards.mountain to 20, TestCards.harrier to 20)), bobStarts = true,
            deal = { a, b -> "Ember Reading" in hand(a) && "Ember Harrier" in hand(b) && "Mountain" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ember Harrier", this)
        bobPings(20)
        val hand = alice.state.player(alice.me).hand.size
        val library = alice.state.player(alice.me).library.size
        bob.hold("To combat")
        waitUntil("Alice's Main 1, or the Harrier's trigger before it") {
            bob.takeIf { !pinging() }?.playAlong()
            alice.state.turn.active == alice.me && (alice.inOwnMain() || pinging())
        }
        assertFalse(pinging(), "the Harrier triggered in Alice's ${alice.state.turn.step} step on the first card she drew in it")
        assertEquals(19, alice.state.player(alice.me).life, "no ping in her draw step")
        assertEquals(hand + 1, alice.state.player(alice.me).hand.size, "she drew her card for the turn")
        assertEquals(library - 1, alice.state.player(alice.me).library.size)
        // The game's own log, which a problem report carries, says why
        val log = alice.engine { device.repro(codec).log }
        assertTrue(log.any { "Ember Harrier" in it && "doesn't trigger" in it && "draw step" in it }, "the log says why: ${log.takeLast(20)}")
        // Any other card she draws pings her
        alice.playFromHand("Ember Reading", this)
        bobPings(19)
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /** The Harrier's trigger asks Bob its target: Alice, at [life], who loses 1. */
    private fun bobPings(life: Int) {
        waitUntil("the Harrier's trigger asking Bob its target", along = listOf(alice)) {
            bob.state.pending?.decision is Decision.Targets && bob.shows(hasContentDescription("Choose targets"))
        }
        bob.node(hasContentDescription("${alice.name}, life $life", substring = true)).performClick()
        waitUntil("Alice at ${life - 1}", along = listOf(alice)) {
            listOf(alice, bob).all { it.state.player(alice.me).life == life - 1 && it.state.stack.isEmpty() && it.state.pending == null }
        }
    }
}
