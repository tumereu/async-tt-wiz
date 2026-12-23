package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.api.CounterKind
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Problem report ZR9X6H: a token copy of a Saga (a copy of Summon: Shiva made by Ardyn, the Usurper) entered with no lore counter,
 * so its chapter I never triggered. A Saga enters with a lore counter (CR 715.3a), and a token enters as a card does (CR 111.6).
 */
class SagaTokenCopyTest : E2e() {
    // Problem report ZR9X6H, CR 715.3a, 111.6, 715.2b: Alice casts Ember Chronicle (chapter I: each opponent loses 1 life), then Ember
    // Reflection copying it: the token copy enters with a lore counter and its own chapter I makes Bob lose 1 more, on both tables
    @Test fun aTokenCopyOfASagaEntersWithALoreCounter() {
        startGame(TestDeck("Reflections", listOf(TestCards.chronicle to 20, TestCards.reflection to 20)),
            deal = { a, _ -> "Ember Chronicle" in hand(a) && "Ember Reflection" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Chronicle", this)
        waitUntil("the Chronicle's chapter I resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.field("Ember Chronicle").isNotEmpty() && alice.state.stack.isEmpty() && alice.state.player(bob.me).life == 19 &&
                alice.inOwnMain() && alice.settled(this)
        }
        alice.playFromHand("Ember Reflection", this)
        // The Chronicle is the only permanent: Quick may choose it itself (SYS-063)
        waitUntil("Alice's target bar or the Reflection cast: ${alice.screen()}", along = listOf(bob)) {
            alice.shows(hasContentDescription("Choose targets")) || alice.state.stack.isNotEmpty()
        }
        if (alice.shows(hasContentDescription("Choose targets"))) alice.battlefieldCard("Ember Chronicle").performClick()
        fun copy() = alice.state.let { s -> alice.field("Ember Chronicle").mapNotNull { s.obj(it) }.singleOrNull { it.token } }
        waitUntil("the copy's chapter I resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            copy() != null && alice.state.stack.isEmpty() && alice.state.pending == null && alice.inOwnMain() && alice.settled(this)
        }
        assertEquals(1, assertNotNull(copy()).counters(CounterKind.Lore), "the token copy's lore counter")
        assertEquals(18, alice.state.player(bob.me).life, "the copy's chapter I made Bob lose 1 more")
        waitUntil("Bob's own table at 18 life", along = listOf(alice)) { bob.state.player(bob.me).life == 18 && bob.settled(this) }
    }
}
