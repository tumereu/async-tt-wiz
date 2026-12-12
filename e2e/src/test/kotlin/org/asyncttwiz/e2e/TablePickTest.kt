package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest, 2026-11-07 (D1): picking a creature to sacrifice in a panel was hard: identical cards, with nothing of
 * their auras, counters or tapped state. Every cost or choice whose candidates are all battlefield permanents is now picked
 * on the table as targets are (STK-047, STK-151, STK-152): the slim bar with the question, the candidates glowing, Done; a sacrifice cost of
 * the caster's and an edict the other player answers alike.
 */
class TablePickTest : E2e() {
    private val bar = hasContentDescription("Choose on the table")

    /** Whether Bob's two Ash Pups lie side by side on his screen, each whole: their stack opened (in a closed stack the card
     * under the top one shows only as a thin strip). */
    private fun pupsOpened(): Boolean {
        val field = bob.battlefieldBounds()
        val pups = bob.nodes(hasContentDescription("Ash Pup, owner ${bob.name}, ", substring = true)).fetchSemanticsNodes()
            .filter { field.contains(it.boundsInRoot.center) }.sortedBy { it.boundsInRoot.left }
        val sizes = pups.map { minOf(it.boundsInRoot.width, it.boundsInRoot.height) }
        return pups.size == 2 && sizes.min() > .8f * sizes.max() &&
            pups[1].boundsInRoot.left >= pups[0].boundsInRoot.right - 1f
    }

    /** Alice casts her free [name] (a creature or artifact) and waits until it is on her battlefield. */
    private fun castFree(name: String, count: Int) {
        alice.playFromHand(name, this)
        waitUntil("$name $count on Alice's battlefield", along = listOf(bob)) { alice.field(name).size == count && alice.inOwnMain() }
    }

    // D1, STK-047, STK-151, STK-152, STK-023, CR 602.2b: Alice's Ember Altar ("{T}, Sacrifice another creature: …") with two identical Ash Pups
    // on her battlefield, one wearing an Ember Mantle: tapping the Altar asks the sacrifice on the table (no panel), both
    // Pups glowing; a tap on the enchanted one sacrifices it (its Mantle goes too) and the ability resolves
    @Test fun aSacrificeCostIsPickedOnTheTable() {
        startGame(TestDeck("Altars", listOf(TestCards.mountain to 10, TestCards.altar to 10, TestCards.pup to 10, TestCards.mantle to 10)),
            TestDeck.glimmers(),
            deal = { a, _ -> hand(a).let { h -> "Ember Altar" in h && h.count { it == "Ash Pup" } >= 2 && "Ember Mantle" in h } })
        bothOpen()
        bothKeep(bobAway = false)
        castFree("Ember Altar", 1)
        castFree("Ash Pup", 1)
        // The Mantle on the one Pup there is
        alice.playFromHand("Ember Mantle", this)
        waitUntil("the Mantle's target bar or the Mantle on the Pup", along = listOf(bob)) {
            alice.shows(hasContentDescription("Choose targets")) || alice.field("Ember Mantle").isNotEmpty()
        }
        if (alice.shows(hasContentDescription("Choose targets"))) alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("the Mantle on Alice's Pup", along = listOf(bob)) { alice.field("Ember Mantle").size == 1 && alice.inOwnMain() }
        castFree("Ash Pup", 2)
        val enchanted = (alice.state.obj(alice.field("Ember Mantle").single())?.attachedTo as TargetRef.Object).id
        val plain = alice.field("Ash Pup").single { it != enchanted }

        alice.battlefieldCard("Ember Altar").performClick()
        waitUntil("Alice's sacrifice asked on the table") { alice.shows(bar) && alice.shows(hasText("Sacrifice") and isHeading()) }
        assertFalse(alice.shows(hasContentDescription("Cast panel")) || alice.shows(hasContentDescription("Automatum choice")),
            "no panel: ${alice.screen()}")
        // The enchanted Pup is the one by the Mantle; a tap on its group (the Pup with its Mantle) opens it with nothing
        // picked yet (TBL-130), a tap on the Pup then picks it
        fun enchantedPup() = alice.battlefieldCard("Ember Mantle").fetchSemanticsNode().boundsInRoot.let { mantle ->
            (0..1).map { alice.battlefieldCard("Ash Pup", index = it) }
                .minBy { kotlin.math.abs(it.fetchSemanticsNode().boundsInRoot.center.x - mantle.center.x) }
        }
        fun groupOpened(): Boolean = alice.field("Ash Pup").size == 2 && alice.field("Ember Mantle").size == 1 &&
            alice.battlefieldCard("Ember Mantle").fetchSemanticsNode().boundsInRoot.let { mantle ->
                val pup = enchantedPup().fetchSemanticsNode().boundsInRoot
                pup.left >= mantle.right - 1f || mantle.left >= pup.right - 1f
            }
        enchantedPup().performClick()
        waitUntil("the enchanted Pup's group opened, the Pup and its Mantle side by side") { !alice.shows(bar) || groupOpened() }
        assertTrue(alice.shows(bar) && alice.field("Ash Pup").size == 2 && alice.field("Ember Mantle").size == 1,
            "the first tap on the group opens it and picks nothing: ${alice.screen()}")
        enchantedPup().performClick()
        waitUntil("the enchanted Pup sacrificed and the Altar's ability resolved", along = listOf(bob)) {
            alice.field("Ash Pup") == listOf(plain) && alice.field("Ember Mantle").isEmpty() && alice.state.stack.isEmpty() &&
                alice.state.player(alice.me).life == 22 && alice.inOwnMain()
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // D1, STK-047, STK-151, STK-152, STK-030, STK-187, TBL-130, TBL-165, TBL-166: Bob has two identical Ash Pups (one stack); Alice's Ember Edict ("Each opponent sacrifices
    // a creature of their choice") asks Bob on his table: the bar, his Pups glowing; a tap opens their stack, a tap on one
    // sacrifices it. Bob on Normal: on Quick the identical Pups are one answer, given for him (SYS-208, SYS-206)
    @Test fun anEdictIsAnsweredOnTheTable() {
        startGame(TestDeck("Edicts", listOf(TestCards.mountain to 20, TestCards.edict to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 10, TestCards.pup to 30)),
            deal = { a, b -> "Ember Edict" in hand(a) && hand(b).count { it == "Ash Pup" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        for (n in 1..2) {
            bob.playFromHand("Ash Pup", this)
            waitUntil("Pup $n on Bob's battlefield", along = listOf(alice)) { bob.field("Ash Pup").size == n && bob.inOwnMain() }
        }
        bob.hold("To combat")
        waitUntil("Alice's second Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number >= 3 }
        bob.game!!.settings(bob.shown.settings.copy(mode = ResponseMode.Normal))
        waitUntil("Bob's Normal known on both phones", along = listOf(bob)) {
            alice.engine { device.opponentMode } == ResponseMode.Normal && bob.shown.settings.mode == ResponseMode.Normal
        }
        alice.playFromHand("Ember Edict", this)
        waitUntil("Bob's sacrifice asked on his table", along = listOf(alice)) {
            // On Normal Bob stops at the Edict on the Stack: he lets it resolve
            if (bob.stepArrow() == "Resolve") bob.once { bob.tap("Resolve") }
            bob.state.pending?.decision is Decision.ChooseObjects && bob.shows(bar)
        }
        assertFalse(bob.shows(hasContentDescription("Automatum choice")), "no panel: ${bob.screen()}")
        // TBL-130, TBL-165, TBL-166: the first tap opens the stack of identical Pups with nothing picked yet; a tap on a member picks it
        bob.battlefieldCard("Ash Pup").performClick()
        waitUntil("Bob's Pups opened side by side") { !bob.shows(bar) || pupsOpened() }
        assertTrue(bob.shows(bar) && bob.field("Ash Pup").size == 2 && bob.state.pending?.decision is Decision.ChooseObjects,
            "the first tap on the stack opens it and picks nothing: ${bob.screen()}")
        bob.battlefieldCard("Ash Pup", index = 1).performClick()
        waitUntil("one of Bob's Pups sacrificed", along = listOf(alice)) {
            bob.field("Ash Pup").size == 1 && bob.state.pending == null && bob.state.stack.isEmpty()
        }
        assertEquals(1, bob.state.player(bob.me).graveyard.count { cardName(bob.state, it) == "Ash Pup" })
        assertTrue(!bob.refusalSeen, "no refusal: ${bob.shownTexts}")
    }
    // SYS-208, STK-241, CR 302.6 (owner, 2026-12-12: alike means identical in everything the rules can tell apart): Bob's two Ash
    // Pups differ, one his since his first turn and one entered this past turn (still summoning sick on Alice's turn), so Alice's
    // Ember Edict is no one-answer question though Bob is on Quick: it asks him on his table, and his tap sacrifices the Pup he picks
    @Test fun anEdictBetweenAnOlderPupAndOneThatJustEnteredIsAskedOnQuick() {
        startGame(TestDeck("Edicts", listOf(TestCards.mountain to 20, TestCards.edict to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 10, TestCards.pup to 30)),
            deal = { a, b -> "Ember Edict" in hand(a) && "Mountain" in hand(a) && hand(b).count { it == "Ash Pup" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ash Pup", this)
        waitUntil("the first Pup on Bob's battlefield", along = listOf(alice)) { bob.field("Ash Pup").size == 1 && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's second Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number >= 3 }
        // A land, so her hand holds seven at her cleanup
        alice.playFromHand("Mountain", this)
        waitUntil("Alice's Mountain played", along = listOf(bob)) { alice.inOwnMain() && alice.state.player(alice.me).hand.size == 7 }
        alice.hold("To combat")
        waitUntil("Bob's second Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.number >= 4 }
        bob.playFromHand("Ash Pup", this)
        waitUntil("the second Pup on Bob's battlefield", along = listOf(alice)) { bob.field("Ash Pup").size == 2 && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's third Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number >= 5 }
        assertEquals(ResponseMode.AutoSkip, bob.shown.settings.mode, "Bob on Quick")
        alice.playFromHand("Ember Edict", this)
        waitUntil("Bob's sacrifice asked on his table though he is on Quick", along = listOf(alice)) {
            bob.state.pending?.decision is Decision.ChooseObjects && bob.shows(bar)
        }
        assertEquals(ResponseMode.AutoSkip, bob.shown.settings.mode, "still on Quick")
        // Side by side (they differ), or a stack the first tap opens: a tap on one then sacrifices it
        if (!pupsOpened()) {
            bob.battlefieldCard("Ash Pup").performClick()
            waitUntil("Bob's Pups opened side by side") { pupsOpened() }
        }
        bob.battlefieldCard("Ash Pup", index = 1).performClick()
        waitUntil("one of Bob's Pups sacrificed", along = listOf(alice)) {
            bob.field("Ash Pup").size == 1 && bob.state.pending == null && bob.state.stack.isEmpty()
        }
        assertEquals(1, bob.state.player(bob.me).graveyard.count { cardName(bob.state, it) == "Ash Pup" })
        assertTrue(!bob.refusalSeen, "no refusal: ${bob.shownTexts}")
    }
}
