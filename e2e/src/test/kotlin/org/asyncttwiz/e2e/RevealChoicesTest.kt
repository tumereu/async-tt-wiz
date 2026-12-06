package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Prod report 5HZ5J7 (owner, 2026-12-06): Dread Fugue cast for {B}; of the revealed hand only Birds of Paradise could be chosen, the engine
 * took it without asking (CR 609.3), the caster saw only the plain reveal panel and the revealing player no panel at all, and the card
 * silently went to the graveyard. Now both get the choice's panel (STK-242, STK-244) with the card taken bordered as chosen, each OK their
 * own and blocking nobody (STK-243); a choice really made shows the revealing player the pick once it is made. Alice casts an Ember
 * Inquisition ("Target opponent reveals their hand. You choose a nonland card from it with mana value 2 or less. That player discards
 * that card.") at Bob, whose deck holds Cinder Hounds ({R}) and Mountains.
 */
class RevealChoicesTest : E2e() {
    private val inDecision = hasAnyAncestor(hasContentDescription("Automatum choice"))
    private val inPanel = hasAnyAncestor(hasContentDescription("Choice"))
    private val chosenHound = hasContentDescription("Cinder Hound, chosen") and inPanel

    private fun houndsIn(player: E2ePlayer, zone: (arcanum.engine.state.PlayerState) -> List<arcanum.engine.state.ObjectId>) =
        zone(player.state.player(bob.me)).count { cardName(player.state, it) == "Cinder Hound" }

    /** A game where Alice holds an Ember Inquisition and Bob's hand, of Cinder Hounds, Ember Cubs and Mountains, is as [wanted] says;
     * both phones live at her Main 1. */
    private fun start(wanted: (List<String>) -> Boolean) {
        startGame(TestDeck("Inquisitions", listOf(TestCards.mountain to 20, TestCards.inquisition to 20)),
            TestDeck("Hounds", listOf(TestCards.mountain to 26, TestCards.hound to 7, TestCards.cub to 7)),
            deal = { a, b -> "Ember Inquisition" in hand(a) && "Mountain" in hand(b) && wanted(hand(b)) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
    }

    /** Alice casts her Inquisition at Bob and passes it on until [done]: the target picked on the table if asked (STK-047). */
    private fun aliceCasts(what: String, done: () -> Boolean) {
        alice.playFromHand("Ember Inquisition", this)
        waitUntil(what) {
            if (alice.shows(hasText("Choose target opponent") and isHeading()))
                alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            done()
        }
    }

    // STK-241, STK-242, STK-243, STK-244, HIS-155, CR 609.3 (prod report 5HZ5J7): only one Cinder Hound in Bob's hand can be chosen: nothing
    // asks Alice, and both phones open the choice's panel with the Hound bordered as chosen (Alice's titled as her choice, Bob's by his own
    // reveal); Alice's OK closes only hers and her table plays on while Bob's stays open, closed by his own OK
    @Test fun theOnlyLegalCardShowsBothPlayersTheChoiceAndNeitherWaitsForTheOther() {
        start { hand -> hand.count { it == "Cinder Hound" } == 1 && "Ember Cub" !in hand }
        aliceCasts("Alice's panel of the choice made without asking") { alice.shown.reveal?.choice != null && alice.shows(chosenHound) }
        assertFalse(alice.shows(hasContentDescription("Cinder Hound") and inDecision), "nothing asked of Alice: ${alice.screen()}")
        val hers = assertNotNull(alice.shown.reveal?.choice)
        assertTrue(hers.forced, "made without asking: $hers")
        assertTrue(alice.shows(hasText("Other cards") and isHeading()), "his Mountains under Other cards: ${alice.screen()}")
        waitUntil("Bob's panel of the same choice") {
            bob.shown.reveal?.choice != null && bob.showsText("You revealed · Ember Inquisition") && bob.shows(chosenHound)
        }
        // Alice's OK is hers alone: Bob's panel stays, her table plays on
        alice.revealOk()
        waitUntil("Alice's panel closed and the Hound in Bob's graveyard on her table") {
            !alice.showsRevealOk() && houndsIn(alice) { it.graveyard } == 1 && alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() }
        }
        assertTrue(alice.inOwnMain(), "her table goes on to her main phase: ${alice.screen()}")
        assertTrue(bob.showsRevealOk() && bob.shows(chosenHound), "Bob's panel waits for his own OK: ${bob.screen()}")
        bob.revealOk()
        waitUntil("Bob's panel closed, the Hound in his graveyard on his table") { !bob.showsRevealOk() && houndsIn(bob) { it.graveyard } == 1 }
        assertFalse(alice.showsRevealOk(), "Bob's OK opens nothing of Alice's")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "no leaks: ${alice.leaks.leaks + bob.leaks.leaks}")
    }

    // STK-244, STK-225: a Hound and an Ember Cub in Bob's hand (two different cards: SYS-208 counts identical ones as one answer): Alice is
    // asked, her choice her one panel; Bob's phone opens the choice's panel of
    // his revealed hand with no answer, and once Alice picks a Hound it shows her pick bordered before his OK
    @Test fun theRevealingPlayerSeesTheChoiceMadeOnceItIsMade() {
        start { hand -> "Cinder Hound" in hand && "Ember Cub" in hand }
        aliceCasts("Alice's choice among Bob's hand") { alice.shows(hasContentDescription("Cinder Hound") and inDecision) }
        assertEquals(null, alice.shown.reveal, "no panel of Alice's beside her choice")
        waitUntil("Bob's panel of her choice, not answered yet") { bob.shown.reveal?.choice != null && bob.showsText("You revealed · Ember Inquisition") }
        assertFalse(bob.shows(chosenHound), "no pick yet: ${bob.screen()}")
        alice.nodes(hasContentDescription("Cinder Hound") and inDecision)[0].performClick()
        waitUntil("the Hound picked") { alice.shows(hasContentDescription("Cinder Hound, chosen") and inDecision) }
        alice.text("OK").performClick()
        waitUntil("her pick bordered in Bob's panel") { bob.showsRevealOk() && bob.shows(chosenHound) }
        assertEquals(listOf("Cinder Hound"), bob.shown.reveal?.choice?.chosen?.map { c -> cardName(bob.state, bob.state.objects.values.first { it.card == c }.id) })
        assertFalse(alice.showsRevealOk(), "no second panel of Alice's after her own tap")
        bob.revealOk()
        waitUntil("the Hound in Bob's graveyard on both tables") {
            !bob.showsRevealOk() && houndsIn(alice) { it.graveyard } == 1 && houndsIn(bob) { it.graveyard } == 1
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "no leaks: ${alice.leaks.leaks + bob.leaks.leaks}")
    }
}
