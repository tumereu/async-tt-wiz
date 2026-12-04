package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Problem report EZZ6PF (owner, 2026-12-02, while blocking): a red "Depends on a choice" chip showed on the combat band, and the
 * owner couldn't tell what it meant: the damage preview had met a choice after all its damage (a battle's defeat trigger), which
 * can't change the damage shown.
 */
class CombatPreviewTest : E2e() {
    // CMB-102, CMB-029: Bob has an Ember Dasher to block with; Alice attacks with her hasty first-striking Ember Duelist, whose
    // "deals combat damage to a player, you may draw a card" comes after all the damage: while Bob declares blockers his chip shows
    // the preview (20 → 19) and no "Depends on a choice" chip shows
    @Test fun aChoiceAfterTheDamageShowsNoDependsChip() {
        startGame(TestDeck("Duelists", listOf(TestCards.mountain to 20, TestCards.duelist to 20)),
            TestDeck("Dashers", listOf(TestCards.mountain to 20, TestCards.dasher to 20)), bobStarts = true,
            deal = { a, b -> "Ember Duelist" in hand(a) && "Ember Dasher" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ember Dasher", this)
        waitUntil("Bob's Dasher", along = listOf(alice)) { bob.field("Ember Dasher").size == 1 && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.field("Ember Dasher", bob.me).size == 1 }
        alice.playFromHand("Ember Duelist", this)
        waitUntil("the Duelist on the battlefield", along = listOf(bob)) { alice.field("Ember Duelist").size == 1 && alice.inOwnMain() }
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.tap("To combat")
        waitUntil("Alice declaring attackers", along = listOf(bob)) {
            alice.state.turn.step == TurnStep.DeclareAttackers && alice.stepArrow() == "No attack"
        }
        alice.combatWorkedOut(this)
        alice.stageAttacker("Ember Duelist", this)
        alice.declare("Attack (1)", this)
        val preview = hasContentDescription("${bob.name} would go from 20 to 19")
        waitUntil("Bob declaring blockers with the damage preview on his band") {
            if (bob.status == GameDevice.Status.CatchUp) bob.once { bob.tapToWatch() }
            bob.state.turn.step == TurnStep.DeclareBlockers && bob.shows(preview)
        }
        assertTrue(!bob.shows(hasContentDescription("The preview assumes the suggested answer to a choice on the way")),
            "no Depends on a choice chip: ${bob.screen()}")
    }
}
