package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.CardType
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner problem report 4AHNHH (2026-12-04): after Alice's attack Bob went on to his blockers (his tap confirming her phone's
 * assumption of his pass), staged a block and tapped Undo: the first Undo took back only the staging, the second went to his
 * End turn the turn before and needed Alice's approval. He wanted one Undo back to just after the attack, free, to crew first.
 * Undo midway through declaring blockers now lands there in one tap.
 */
class UndoBeforeBlocksTest : E2e() {
    private val bobsDeck = TestDeck("Cart", listOf(TestCards.cart to 14, TestCards.pup to 26))

    private fun E2ePlayer.blockDraft() = shown.board.engine?.table?.blockDraft

    private fun E2ePlayer.marks(name: String, index: Int = 0): Set<String> =
        runCatching { battlefieldCard(name, index = index).fetchSemanticsNode().config.getOrElse(org.asyncttwiz.android.TableMarks) { emptySet() } }.getOrDefault(emptySet())

    private fun E2ePlayer.mainSays(label: String) = shows(hasTestTag("main-button") and hasContentDescription(label))

    private fun cartCrewed() = bob.field("Ember Cart").singleOrNull()?.let { Engine.view(bob.state)[it]?.characteristics?.isType(CardType.Creature) } == true

    /** Turns 1 and 2: Alice's Ash Pup, Bob's Ember Cart and two Ash Pups; Alice attacks with her Pup in turn 3 and her phone
     * assumes Bob's pass after the attack; his phone stops there with "To blockers". Returns the attack's event id. */
    private fun toBobsStopAfterTheAttack(passesSetting: Boolean): String {
        startGame(TestDeck("Pups", listOf(TestCards.pup to 40)), bobsDeck,
            gameSettings = if (passesSetting) org.asyncttwiz.protocol.AssumeReveals(undoPastPasses = true) else null,
            deal = { a, b -> "Ash Pup" in hand(a) && "Ember Cart" in hand(b) && hand(b).count { it == "Ash Pup" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ash Pup", this)
        waitUntil("Alice's Pup", along = listOf(bob)) { alice.field("Ash Pup").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        for (card in listOf("Ember Cart", "Ash Pup", "Ash Pup")) {
            val before = bob.field(card).size
            bob.playFromHand(card, this)
            waitUntil("Bob's $card", along = listOf(alice)) { bob.field(card).size == before + 1 && bob.inOwnMain() && bob.engine { device.session.pending.isEmpty() } }
        }
        bob.hold("To combat")
        waitUntil("Alice's turn 3", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 }
        alice.tap("To combat")
        waitUntil("Alice declaring attackers", along = listOf(bob)) { alice.state.turn.step == TurnStep.DeclareAttackers }
        alice.stageAttacker("Ash Pup", this)
        waitUntil("the Pup staged") { alice.stepArrow() == "Attack (1)" }
        alice.declare("Attack (1)", this)
        waitUntil("Bob's phone stopped after the attack with To blockers") {
            bob.settled(this) && bob.state.turn.step == TurnStep.DeclareAttackers && bob.state.combat?.attackers.orEmpty().isNotEmpty() &&
                bob.showsControl("To blockers")
        }
        return bob.engine { device.session.events }.last { e -> e.engine?.steps?.firstOrNull()?.input is Input.DeclareAttackers }.id
    }

    /** HIS-106, HIS-190: Bob's crew at Alice's assumption of his pass is a branch: her table waits at the branch point for her tap. */
    private fun aliceFollows() { if (alice.settled(this) && alice.showsWatch()) alice.tapToWatch() }

    /** Bob taps To blockers and stages [blocker] as the block of Alice's Pup. */
    private fun bobStagesABlock(blocker: String) {
        bob.tap("To blockers")
        bob.pickBlocker(blocker, this)
        run(skip = java.time.Duration.ofSeconds(1))
        bob.bandCard("Ash Pup", owner = alice).performClick()
        waitUntil("Bob's block staged, on Alice's table too") {
            aliceFollows()
            bob.stepArrow() == "Block (1)" && bob.settled(this) && !alice.blockDraft().isNullOrEmpty()
        }
    }

    /** Bob's one Undo lands just after the attack: no dialog, no request; Alice's declare attackers step with his priority,
     * "To blockers" on his main button; nothing staged on either phone, Alice's phone shows his undo. */
    private fun bobsUndoLandsAfterTheAttack(attack: String) {
        bob.tap("Undo")
        waitUntil("Bob back just after the attack") {
            bob.settled(this) && bob.state.turn.step == TurnStep.DeclareAttackers && bob.state.priority.holder == bob.me &&
                bob.blockDraft() == null && bob.mainSays("To blockers")
        }
        assertFalse(bob.shows(hasTestTag("undo-point")), "no Undo dialog: ${bob.screen()}")
        assertNull(bob.game?.shown?.request, "no request")
        assertEquals(attack, bob.engine { device.session.events }.last { e -> e.engine?.steps?.firstOrNull()?.input is Input.DeclareAttackers }.id,
            "her attack stands")
        waitUntil("nothing staged on Alice's phone, his undo shown there", along = listOf(bob)) {
            aliceFollows()
            val events = alice.engine { device.session.events }
            val at = events.indexOfFirst { it.id == attack }
            alice.blockDraft() == null && at >= 0 && events.drop(at + 1).none { e ->
                e.author == bob.id && e.table.any { it is org.asyncttwiz.protocol.game.TableChange.BlockDraft } }
        }
        assertFalse(bob.refusalSeen, "no note: ${bob.shownTexts}")
    }

    private fun theUndoBeforeBlocks(passesSetting: Boolean) {
        val attack = toBobsStopAfterTheAttack(passesSetting)
        bobStagesABlock("Ash Pup")
        bobsUndoLandsAfterTheAttack(attack)
        // With the setting on, his crew below has his phone assume Alice's passes, which she sees: going back past them asks
        // her (HIS-232), as it should; the free Undo past his own pass she assumed is what this variant checks
        if (passesSetting) return
        // He crews the Cart with his Pups there, then blocks with it
        bob.battlefieldCard("Ember Cart").performClick()
        waitUntil("the crew asked on the table") { bob.shows(hasContentDescription("Choose on the table")) }
        bob.battlefieldCard("Ash Pup").performClick()
        // TBL-130, TBL-165: the first tap on the Pups' stack may only open it
        if (bob.marks("Ash Pup").none { it == "picked" } && bob.marks("Ash Pup", 1).none { it == "picked" }) {
            waitUntil("the Pups opened") { "target" in bob.marks("Ash Pup", 1) }
            bob.battlefieldCard("Ash Pup").performClick()
        }
        waitUntil("one Pup picked") { bob.shows(hasContentDescription("Picked: 1 picked", substring = true)) }
        bob.battlefieldCard("Ash Pup", index = 1).performClick()
        waitUntil("both picked") { bob.shows(hasTestTag("main-button") and hasContentDescription("Done")) }
        bob.tap("Done")
        waitUntil("the Cart crewed", along = listOf(alice)) {
            aliceFollows()
            if (bob.settled(this) && bob.state.stack.isNotEmpty() && bob.mainSays("Resolve")) bob.tap("Resolve")
            bob.state.stack.isEmpty() && cartCrewed() && bob.settled(this) && bob.showsControl("To blockers")
        }
        bobStagesABlock("Ember Cart")
        bob.declare("Block (1)", this)
        waitUntil("Bob's block declared") { bob.settled(this) && bob.state.turn.step != TurnStep.DeclareAttackers &&
            bob.engine { device.session.events }.any { e -> e.author == bob.id && e.engine?.steps?.firstOrNull()?.input is Input.DeclareBlockers } }
        // One Undo after the declaration: back after the attack, the Cart still crewed, the block gone
        bobsUndoLandsAfterTheAttack(attack)
        assertTrue(cartCrewed(), "the Cart still crewed")
        assertTrue(bob.engine { device.session.events }.none { e -> e.author == bob.id && e.engine?.steps?.firstOrNull()?.input is Input.DeclareBlockers })
        assertTrue(bob.leaks.leaks.isEmpty() && alice.leaks.leaks.isEmpty())
    }

    // HIS-274, HIS-273, HIS-084 (report 4AHNHH)
    @Test fun undoWhileBlockingGoesBackToJustAfterTheAttack() = theUndoBeforeBlocks(passesSetting = false)

    // HIS-274, HIS-232 (report 4AHNHH): with "Undo past the other player's passes needs a request" on, Alice's assumption of
    // Bob's own pass still leaves his undo free
    @Test fun undoWhileBlockingGoesBackToJustAfterTheAttackWithThePassesSetting() = theUndoBeforeBlocks(passesSetting = true)
}
