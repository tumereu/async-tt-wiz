package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 2026-12-31 (CR 101.2, 116.2a): a land an effect keeps from entering the battlefield keeps its Play, greyed, and says why when tapped. */
class LandCantEnterTest : E2e() {
    private val greyed = SemanticsMatcher("greyed") { "can't be paid now" in it.config.getOrElse(SemanticsProperties.StateDescription) { "" } }
    private val inRow get() = "Sunken Pass, owner ${alice.name}, untapped, Land, from graveyard"
    private val play = hasContentDescription("Way Play")

    // TBL-252, ZON-112, ZON-107, TBL-212: Alice may play lands from her graveyard, where her sacrificed Sunken Pass lies; her Turnkey keeps cards there from
    // entering: raised in her hand row, the Pass shows its Play greyed, and a tap on it says so and plays nothing
    @Test fun aLandThatCantEnterShowsItsPlayGreyed() {
        startGame(TestDeck("Passes", listOf(TestCards.sunkenPass to 14, TestCards.digger to 13, TestCards.turnkey to 13)), TestDeck.thirds(),
            deal = { a, _ -> listOf("Sunken Pass", "Ash Digger", "Ash Turnkey").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        for (name in listOf("Sunken Pass", "Ash Digger", "Ash Turnkey")) {
            alice.playFromHand(name, this)
            waitUntil("$name on the battlefield", along = listOf(bob)) { alice.field(name).size == 1 && alice.inOwnMain() && alice.settled(this) }
        }
        alice.battlefieldCard("Sunken Pass").performClick()
        val sacrifice = hasContentDescription("Sacrifice this land: You gain 1 life.")
        waitUntil("the Pass's abilities: ${alice.screen()}") { alice.shows(sacrifice) }
        alice.node(sacrifice).performClick()
        waitUntil("the Pass in her graveyard, on the server", along = listOf(bob)) {
            alice.named(alice.state.player(alice.me).graveyard, "Sunken Pass").size == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() &&
                alice.engine { device.session.pending.isEmpty() } && alice.settled(this)
        }
        waitUntil("the Pass in her hand row: ${alice.screen()}") { alice.shows(hasContentDescription(inRow)) }
        alice.described(inRow).performClick()
        waitUntil("raised, its Play greyed: ${alice.screen()}") { alice.raisedInHand() == "Sunken Pass" && alice.shows(play and greyed) }
        alice.node(play).performClick()
        waitUntil("told why: ${alice.shownTexts}") { alice.told("It can't enter the battlefield.") }
        assertEquals("Sunken Pass", alice.raisedInHand(), "still raised")
        assertTrue(alice.field("Sunken Pass").isEmpty(), "not played")
    }
}
