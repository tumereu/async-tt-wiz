package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import arcanum.engine.input.Input
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * HIS-276 (owner 2026-12-04, questions Q5 and B): once Alice assumed Bob's blocks, Undo takes back only that assumption: she is
 * placing his blocks again, none placed, her attack kept; the next Undo takes her attack back to her Main 1.
 */
class AssumedBlocksUndoTest : E2e() {
    private fun attacking() = alice.state.combat?.attackers.orEmpty().isNotEmpty()

    private fun assumedBlocks() = alice.engine { device.session.events }.any { e ->
        e.author == alice.id && (e.assumed?.input as? Input.DeclareBlockers)?.player == bob.me }

    // HIS-276, HIS-275
    @Test fun undoAfterAssumedBlocksGoesBackToPlacingThem() {
        startGame(TestDeck("Pups", listOf(TestCards.pup to 40)), TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { a, b -> "Ash Pup" in hand(a) && "Ash Pup" in hand(b) && "Mountain" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ash Pup", this)
        waitUntil("Alice's Pup", along = listOf(bob)) { alice.field("Ash Pup").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ash Pup", this)
        waitUntil("Bob's Pup", along = listOf(alice)) { bob.field("Ash Pup").isNotEmpty() && bob.inOwnMain() && bob.engine { device.session.pending.isEmpty() } }
        bob.hold("To combat")
        waitUntil("Alice's turn 3", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 }
        away(bob, alice)
        alice.tap("To combat")
        waitUntil("Alice declaring attackers") { alice.state.turn.step == TurnStep.DeclareAttackers }
        alice.stageAttacker("Ash Pup", this)
        alice.declare("Attack (1)", this)
        waitUntil("Alice in assume mode for Bob's blockers") { alice.settled(this) && alice.showsControl("Assume no blockers") }
        alice.combatWorkedOut(this)
        alice.battlefieldCard("Ash Pup", owner = bob).performClick()
        run(skip = java.time.Duration.ofSeconds(1))
        waitUntil("a slot over her attacker") { alice.nodes(hasTestTag(org.asyncttwiz.android.COMBAT_SLOT_TAG)).fetchSemanticsNodes().isNotEmpty() }
        val slot = alice.nodes(hasTestTag(org.asyncttwiz.android.COMBAT_SLOT_TAG)).fetchSemanticsNodes().first()
        alice.node(androidx.compose.ui.test.SemanticsMatcher("node #${slot.id}") { it.id == slot.id }).performClick()
        waitUntil("the block placed") { alice.showsControl("Assume blockers") }
        alice.tap("Assume blockers")
        waitUntil("the blocks assumed") { alice.settled(this) && assumedBlocks() }
        alice.tap("Undo")
        waitUntil("placing Bob's blocks again, none placed, her Pup still attacking") {
            alice.settled(this) && !assumedBlocks() && attacking() && alice.showsControl("Assume no blockers")
        }
        assertFalse(alice.shows(hasTestTag("undo-point")), "no Undo dialog")
        alice.tap("Undo")
        waitUntil("Alice in her Main 1") { alice.settled(this) && alice.inOwnMain() && !attacking() }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
        assertTrue(alice.leaks.leaks.isEmpty())
    }
}
