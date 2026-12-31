package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report JHP5PK (prod 0.3.13): a raised land asking "As it enters, choose a color" stayed in its panel after the colour was
 * tapped, saying "Ready to cast.", until Play was pressed. The panel a raised hand card opens plays or casts it at once when an answer
 * leaves only the payment.
 */
class RaisedCardSendsAtOnceTest : E2e() {
    private val panel = hasContentDescription("Cast panel") or hasContentDescription("Play panel")

    /** The panel a tap on the raised hand card opened: its button saying [option] tapped. */
    private fun choose(option: String) {
        waitUntil("\"$option\" offered: ${alice.screen()}") { alice.showsText(option) }
        assertTrue(alice.shows(panel), "the choice is in the cast panel: ${alice.screen()}")
        alice.text(option).performClick()
    }

    // STK-023, CR 614.12a: Alice taps Green for her Ember Refuge: it is played with no further press, tapped, green chosen
    @Test fun aLandWithAColourToChooseIsPlayedByTheColoursTap() {
        startGame(TestDeck("Refuges", listOf(TestCards.mountain to 20, TestCards.refuge to 20)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Refuge" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Ember Refuge", this)
        choose("Green")
        waitUntil("the Refuge played by the tap on Green: ${alice.screen()}", along = listOf(bob)) {
            alice.field("Ember Refuge").size == 1 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        val refuge = checkNotNull(alice.state.obj(alice.field("Ember Refuge").single()))
        assertTrue(refuge.tapped, "it enters tapped")
        assertTrue("Green" in refuge.linked.toString(), "green is its colour: ${refuge.linked}")
        assertFalse(alice.shows(panel), "the panel is gone: ${alice.screen()}")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-023, STK-024, STK-040, CR 601.2b: with a Mountain out Alice taps "You gain 2 life." for her Ember Respite: it is cast with no
    // further press, Autotap paying with the Mountain
    @Test fun aSpellWithAModeToChooseIsCastByTheModesTap() {
        startGame(TestDeck("Respites", listOf(TestCards.mountain to 20, TestCards.respite to 20)), TestDeck.glimmers(),
            deal = { a, _ -> "Ember Respite" in hand(a) && "Mountain" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain out", along = listOf(bob)) {
            alice.field("Mountain").size == 1 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        val life = alice.state.player(alice.me).life
        alice.playFromHand("Ember Respite", this)
        choose("You gain 2 life.")
        waitUntil("the Respite cast by the tap on its mode, and resolved: ${alice.screen()}", along = listOf(bob)) {
            alice.state.stack.isEmpty() && alice.inOwnMain() && alice.named(alice.state.player(alice.me).graveyard, "Ember Respite").size == 1
        }
        assertEquals(life + 2, alice.state.player(alice.me).life)
        assertEquals(true, alice.state.obj(alice.field("Mountain").single())?.tapped, "the Mountain paid")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
