package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Problem report SG6MC4 (owner, 2026-12-12: "explore doesnt show me what the card is"): an explore reveals its nonland card and then
 * asks "Put it into your graveyard?"; the card showed nowhere while that question waited, only after the answer. HIS-282: Alice's Ember
 * Scout explores; her reveal panel shows the card before her choice, Bob's table stops at the reveal while her question still waits, and
 * her answer opens no second panel on either phone.
 */
class ExploreRevealTest : E2e() {
    private val inReveal = hasAnyAncestor(hasContentDescription("Reveal"))

    // HIS-282, HIS-110, HIS-150, HIS-153
    @Test fun theExploredCardIsRevealedWhileItsQuestionWaits() {
        startGame(TestDeck("Scouts", listOf(TestCards.mountain to 14, TestCards.scout to 13, TestCards.cub to 13)),
            TestDeck("Sparks", listOf(TestCards.mountain to 20, TestCards.spark to 20)),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> "Ember Scout" in hand(a) && library(a).first() != "Mountain" })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Ember Scout", this)
        waitUntil("Alice's explore question waiting") {
            if (alice.shown.reveal == null && (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass")) alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.pending?.decision is Decision.May
        }
        val question = assertIs<Decision.May>(alice.state.pending?.decision)
        assertEquals("Put it into your graveyard?", question.text)
        val top = alice.state.player(alice.me).library.first() as ObjectId.Card
        val name = assertNotNull(cardName(alice.state, top), "the explored card's name")
        // Her own panel first (HIS-153), the card in it
        waitUntil("Alice's reveal panel of the explored card") { alice.showsText("You revealed · Ember Scout") && alice.showsRevealOk() }
        assertTrue(alice.shows(hasContentDescription(name) and inReveal), "$name in Alice's panel: ${alice.screen()}")
        assertFalse(alice.showsText("Put it into your graveyard?", substring = true), "her choice waits behind the panel: ${alice.screen()}")
        // Bob's table stops at the reveal while her question still waits
        waitUntil("the reveal on Bob's phone") { bob.showsText("${alice.name} revealed · Ember Scout") && bob.showsRevealOk() }
        assertTrue(bob.shows(hasContentDescription(name) and inReveal), "$name in Bob's panel: ${bob.screen()}")
        assertIs<Decision.May>(alice.state.pending?.decision, "her question still waits")
        assertEquals(listOf(top.card), assertNotNull(bob.shown.reveal).cards)
        bob.revealOk()
        waitUntil("Bob's panel closed") { !bob.showsRevealOk() }
        alice.revealOk()
        waitUntil("Alice's choice after her OK") { alice.showsText("Put it into your graveyard?", substring = true) && alice.showsText("No") }
        alice.text("No").performClick()
        waitUntil("the answer made, on the server") { alice.state.pending == null && alice.engine { device.session.pending.isEmpty() } }
        run()
        assertEquals(top, alice.state.player(alice.me).library.first(), "kept on top")
        assertFalse(alice.showsRevealOk(), "no second panel of Alice's: ${alice.screen()}")
        waitUntil("Bob's table past the answer") { bob.state.pending == null }
        assertFalse(bob.showsRevealOk(), "no second panel of Bob's: ${bob.screen()}")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "no leaks: ${alice.leaks.leaks + bob.leaks.leaks}")
    }
}
