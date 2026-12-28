package org.asyncttwiz.e2e

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Owner, 2026-11-29 (playtest N): nothing showed which permanent exiled a card "until it leaves the battlefield". Inspect now
 * shows the link at both ends, the linked card as a small card that a hold in pinned Inspect inspects. Bob's Ash Pup is exiled by
 * Alice's Banisher Cub until the Cub leaves the battlefield.
 */
class LinkedCardsTest : E2e() {
    private val exiledWith = hasContentDescription("Linked cards: Exiled with it")
    private val exiledBy = hasContentDescription("Linked cards: Exiled by Banisher Cub until it leaves the battlefield")

    // TBL-241, TBL-242, CR 610.3: holding Alice's Cub shows "Exiled with it" with Bob's Pup as a small card; pinned, holding the Pup
    // inspects it on top, saying what holds it; Bob, holding his exiled Pup in his exile view, sees the Cub that holds it
    @Test fun aCardExiledUntilItsExilerLeavesIsLinkedAtBothEnds() {
        startGame(TestDeck("Banishers", listOf(TestCards.mountain to 14, TestCards.banisher to 26)),
            TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)), bobStarts = true,
            deal = { a, b -> "Banisher Cub" in hand(a) && "Ash Pup" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ash Pup", this)
        waitUntil("Bob's Pup", along = listOf(alice)) { bob.field("Ash Pup").isNotEmpty() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Banisher Cub", this)
        // The Pup is the trigger's only legal target, so it may be chosen at once
        waitUntil("the Pup exiled", along = listOf(bob)) {
            if (alice.state.pending?.decision is arcanum.engine.decision.Decision.Targets && alice.showsOnBattlefield("Ash Pup", bob))
                alice.once { alice.battlefieldCard("Ash Pup", owner = bob).performClick() }
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.named(alice.state.exile, "Ash Pup").isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        run(skip = java.time.Duration.ofMillis(500))
        val cub = alice.battlefieldCard("Banisher Cub")
        holding(cub) {
            assertTrue(alice.shows(exiledWith), "the Cub's link: ${alice.screen()}")
            assertTrue(alice.shows(hasContentDescription("Ash Pup") and hasAnyAncestor(exiledWith)), "the Pup as a small card: ${alice.screen()}")
        }
        holding(cub) { moveHeldFinger(cub, Offset(-200f, 0f)) }
        run(skip = java.time.Duration.ofMillis(400))
        assertTrue(alice.showsControl("Close inspection"), "pinned: ${alice.screen()}")
        holding(alice.node(hasContentDescription("Ash Pup") and hasAnyAncestor(exiledWith))) {
            assertTrue(alice.shows(hasContentDescription("Card image: Ash Pup")), "the Pup inspected on top: ${alice.screen()}")
            assertTrue(alice.shows(exiledBy), "what holds it: ${alice.screen()}")
        }

        // Alice does nothing more, and Bob's table has played back all she did: a tap while playback runs pauses it instead of
        // opening the exile view (HIS-165; full-verify 0.3.13: Alice, playing along, had just played a Mountain)
        waitUntil("the Pup in Bob's exile on his table, all played back", along = listOf(bob)) {
            bob.settled(this) && bob.state.exile.isNotEmpty() && bob.state.battlefield == alice.state.battlefield &&
                bob.named(bob.state.exile, "Ash Pup").isNotEmpty() && bob.shows(hasContentDescription("${bob.name} exile,", substring = true))
        }
        bob.described("${bob.name} exile,", substring = true).performClick()
        waitUntil("Bob's exile view") { bob.shows(hasContentDescription("Exile panel: Ash Pup", substring = true)) }
        holding(bob.described("Exile panel: Ash Pup", substring = true)) {
            assertTrue(bob.shows(exiledBy), "Bob sees what holds his Pup: ${bob.screen()}")
            assertTrue(bob.shows(hasContentDescription("Banisher Cub") and hasAnyAncestor(exiledBy)), "the Cub as a small card: ${bob.screen()}")
        }
        assertTrue(!alice.refusalSeen && !bob.refusalSeen, "no refusal")
    }
}
