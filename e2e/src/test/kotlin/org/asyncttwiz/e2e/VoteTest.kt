package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STK-291 (owner, 2026-12-25), CR 701.38: Alice gives Bob a Goat and a Bear and casts her Ember Verdict. She votes for the Goat on the
 * battlefield; Bob sees her vote in the votes panel and votes for the Bear; both are exiled, and Alice's panel shows both votes.
 */
class VoteTest : E2e() {
    // STK-291, HIS-300
    @Test fun bothPlayersVoteAndSeeTheVotes() {
        val spells = listOf("Goat for You", "Bear for You", "Ember Verdict")
        startGame(TestDeck("Verdicts", listOf(TestCards.mountain to 13, TestCards.goatGift to 9, TestCards.bearGift to 9, TestCards.verdict to 9)),
            TestDeck.glimmers(), deal = { a, _ -> spells.all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        for ((spell, token) in listOf("Goat for You" to "Goat Token", "Bear for You" to "Bear Token")) {
            alice.playFromHand(spell, this)
            waitUntil("Bob's $token", along = listOf(bob)) {
                if (alice.shows(hasText("Choose target opponent") and isHeading()))
                    alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
                else if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                bob.field(token).isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
            }
        }
        alice.playFromHand("Ember Verdict", this)
        waitUntil("Alice asked for her vote", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            alice.state.pending?.decision?.player == alice.me && alice.state.pending?.voting != null
        }
        votes(alice, "Goat Token")
        waitUntil("Bob asked, her vote in his panel") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.state.pending?.decision?.player == bob.me && bob.showsText("1 vote: ${alice.name}")
        }
        votes(bob, "Bear Token")
        waitUntil("both exiled and every vote in Alice's panel") {
            alice.state.pending == null && alice.state.stack.isEmpty() && alice.showsText("Votes · Ember Verdict") &&
                alice.showsText("1 vote: you") && alice.showsText("1 vote: ${bob.name}")
        }
        assertTrue(bob.field("Goat Token").isEmpty() && bob.field("Bear Token").isEmpty(), "both exiled: ${bob.screen()}")
        alice.node(androidx.compose.ui.test.hasTestTag("main-button")).performClick()
        waitUntil("the panel closed") { !alice.showsText("Votes · Ember Verdict") }
        alice.openGameLog(this)
        waitUntil("the log naming Bob's vote: ${alice.gameLogLines()}") { alice.gameLogLines().any { "${bob.name} voted for" in it && "Bear Token" in it } }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /** [player] taps the permanent [name] on the battlefield to vote for it. */
    private fun votes(player: E2ePlayer, name: String) {
        player.battlefieldCard(name, owner = bob).performClick()
        waitUntil("${player.name}'s vote given") { player.state.pending?.decision?.player != player.me }
    }
}
