package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.performClick
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.engine.Engine
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-24: whether a loyalty counter that can pay a cost instead is taken without a question goes by the response mode: only Quick takes it when
 * it is the only way. Alice has an Ember Galley (crew 3: "You may remove a loyalty counter from a planeswalker you control rather than pay this Vehicle's
 * crew cost"), an Ember Sage with three loyalty and no creature to crew it with.
 */
class LoyaltyCounterCostTest : E2e() {
    private fun loyalty(player: E2ePlayer) = player.state.obj(player.field("Ember Sage", alice.me).single())!!.counters(CounterKind.Loyalty)
    private fun crewed(player: E2ePlayer) =
        CardType.Creature in Engine.view(player.state)[player.field("Ember Galley", alice.me).single()]!!.characteristics!!.types

    /** Alice taps her Galley, whose one ability is its crew (TBL-122). */
    private fun tapsGalley() {
        waitUntil("Alice's game settled") { alice.settled(this) && alice.inOwnMain() }
        alice.battlefieldCard("Ember Galley").performClick()
    }

    /** [done] on both phones, the Stack empty, Alice resolving what her phone leaves to her. */
    private fun both(what: String, done: (E2ePlayer) -> Boolean) = waitUntil(what, along = listOf(bob)) {
        if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
        listOf(alice, bob).all { done(it) && it.state.stack.isEmpty() } && alice.inOwnMain()
    }

    // STK-283, STK-284, STK-172, SYS-063, STK-025, CR 602.2b, 118.3: on Normal her tap asks, the creatures greyed; Back leaves the Galley uncrewed and the
    // Sage its three loyalty; asked again, the counter crews it. On Quick the next tap takes a counter at once
    @Test fun normalAsksBeforeTheCounterGoesAndQuickTakesIt() {
        startGame(TestDeck("Galleys", listOf(TestCards.galley to 20, TestCards.sage to 20)), aliceSettings = PlaySettings(mode = ResponseMode.Normal),
            deal = { a, _ -> "Ember Galley" in hand(a) && "Ember Sage" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        for (name in listOf("Ember Galley", "Ember Sage")) {
            alice.playFromHand(name, this)
            both("$name on the battlefield") { it.field(name, alice.me).isNotEmpty() }
        }
        tapsGalley()
        waitUntil("the panel asking how to pay: ${alice.screen()}") { alice.showsText(COUNTER) }
        assertTrue(alice.shows(hasAnyDescendant(hasText(CREATURES)) and isNotEnabled()), "the creatures greyed: ${alice.screen()}")
        assertTrue(alice.showsText("It can't be paid now."), alice.screen())
        assertEquals(3, loyalty(alice), "nothing paid yet")
        alice.activity.onBackPressedDispatcher.onBackPressed()
        waitUntil("the panel closed by Back") { !alice.showsText(COUNTER) }
        repeat(4) { run(skip = java.time.Duration.ofMillis(500)) }
        for (player in listOf(alice, bob)) {
            assertEquals(3, loyalty(player), "${player.name}: nothing paid")
            assertFalse(crewed(player), "${player.name}: not crewed")
            assertTrue(player.state.stack.isEmpty(), "${player.name}: nothing activated")
        }
        tapsGalley()
        waitUntil("the panel asking again: ${alice.screen()}") { alice.showsText(COUNTER) }
        alice.text(COUNTER).performClick()
        both("the Galley crewed with the counter") { loyalty(it) == 2 && crewed(it) }
        alice.game!!.settings(alice.shown.settings.copy(mode = ResponseMode.AutoSkip))
        waitUntil("Alice on Quick") { alice.shown.settings.mode == ResponseMode.AutoSkip }
        tapsGalley()
        both("another counter taken at once") { assertFalse(alice.showsText(COUNTER), "asked on Quick"); loyalty(it) == 1 }
        assertTrue("\"$COUNTER\" is the only way to pay left, taken without asking (Quick)" in E2ePlayer.log(), "the reason logged")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    private companion object {
        const val CREATURES = "Tap any number of other untapped creatures you control with total power 3 or more"
        const val COUNTER = "Remove a loyalty counter from a planeswalker you control"
    }
}
