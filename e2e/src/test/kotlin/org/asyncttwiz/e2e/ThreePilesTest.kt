package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STK-296, STK-297, HIS-302, CR 700.3: Alice has a Mountain and an Ember Shard, gives Bob a Goat and a Bear and casts her Ember Caprice. She separates
 * hers into three piles on one screen, Bob his with hers in view; one pile of each is picked at random and sacrificed, and both see which.
 */
class ThreePilesTest : E2e() {
    private val inChoice = hasAnyAncestor(hasContentDescription("Automatum choice"))

    @Test fun bothPlayersSeparateAndSeeThePicks() {
        val hers = listOf("Mountain", "Ember Shard", "Goat for You", "Bear for You", "Ember Caprice")
        startGame(TestDeck("Caprices", listOf(TestCards.mountain, TestCards.shard, TestCards.goatGift, TestCards.bearGift, TestCards.caprice).map { it to 8 }),
            TestDeck.glimmers(), deal = { a, _ -> hers.all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Mountain", this)
        waitUntil("her Mountain", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Shard", this)
        waitUntil("her Shard", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.field("Ember Shard").isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        for ((spell, token) in listOf("Goat for You" to "Goat Token", "Bear for You" to "Bear Token")) {
            alice.playFromHand(spell, this)
            waitUntil("Bob's $token", along = listOf(bob)) {
                if (alice.shows(hasText("Choose target opponent") and isHeading()))
                    alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
                else if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                bob.field(token).isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
            }
        }
        alice.playFromHand("Ember Caprice", this)
        waitUntil("Alice separating her permanents", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            alice.state.pending?.separating != null && alice.shows(hasText("Pile 1 · 2") and inChoice)
        }
        moves(alice, "Ember Shard", 2)
        alice.tap("OK")
        waitUntil("Bob separating his, Alice's piles in view") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.state.pending?.let { it.decision.player == bob.me && it.separating != null } == true && bob.shows(hasText("Pile 1 · 2") and inChoice) &&
                bob.shows(hasText("${alice.name}'s piles") and inChoice)
        }
        // Alice's one OK answered both her questions; she sees her own piles as she waits
        assertEquals(listOf(1, 1, 0), bob.state.pending!!.separating!!.made.single().piles.map { it.size })
        waitUntil("Alice's panel of the piles so far") { alice.showsText("Piles so far") && alice.showsText("Your piles") }
        moves(bob, "Goat Token", 2)
        bob.tap("OK")
        waitUntil("both panels with the picks") {
            listOf(alice, bob).all { p -> p.state.pending == null && p.state.stack.isEmpty() && p.showsText("Piles · Ember Caprice") }
        }
        for ((player, other) in listOf(alice to bob, bob to alice)) {
            // Pile 1 or 2 with its card, or the empty Pile 3
            val yours = (1..3).filter { player.showsText("Your Pile $it was picked at random") || player.showsText("Your Pile $it (no cards) was picked at random") }
            val theirs = (1..3).filter { player.showsText("${other.name}'s Pile $it was picked at random") || player.showsText("${other.name}'s Pile $it (no cards) was picked at random") }
            assertEquals(listOf(1, 1), listOf(yours.size, theirs.size), "one pick each on ${player.name}'s screen: ${player.screen()}")
            // What was picked is gone from the battlefield, the rest is there
            val piles = if (player == alice) listOf("Mountain", "Ember Shard") else listOf("Bear Token", "Goat Token")
            for ((i, name) in piles.withIndex()) assertEquals(yours.single() != i + 1, player.field(name).isNotEmpty(), "$name, Pile ${yours.single()} picked")
        }
        for (player in listOf(alice, bob)) {
            player.revealOk()
            waitUntil("${player.name}'s panel closed") { !player.showsText("Piles · Ember Caprice") }
        }
        alice.openGameLog(this)
        waitUntil("the log with the split and the picks: ${alice.gameLogLines()}") { alice.gameLogLines().any {
            "${bob.name} separated their permanents into Pile 1 (Bear Token), Pile 2 (Goat Token), Pile 3 (no cards)" in it &&
                "${bob.name}'s Pile" in it && "was picked at random" in it } }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "no leaks: ${alice.leaks.leaks + bob.leaks.leaks}")
    }

    /** [player] taps the card [name] of the screen until it is in Pile [pile] (a tap moves it to the next pile). */
    private fun moves(player: E2ePlayer, name: String, pile: Int) {
        repeat(pile - 1) { player.nodes(hasContentDescription(name) and inChoice)[0].performClick() }
        waitUntil("$name in Pile $pile") { player.shows(hasContentDescription(name) and hasAnyAncestor(hasContentDescription("Pile $pile area")) and inChoice) }
    }
}
