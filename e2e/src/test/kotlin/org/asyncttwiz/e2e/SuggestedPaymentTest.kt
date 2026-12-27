package org.asyncttwiz.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import arcanum.api.CardType
import arcanum.engine.Engine
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 2026-12-27: what Autotap pays with when a land becomes a creature, and what a payment's chip says of a source of several mana. */
class SuggestedPaymentTest : E2e() {
    private fun E2ePlayer.tappedCount(name: String) = field(name).count { state.obj(it)?.tapped == true }

    private fun E2ePlayer.tapCast() {
        val cast = nodes(hasClickAction() and hasAnyDescendant(hasText("Cast"))).fetchSemanticsNodes().minBy { it.size.width * it.size.height }
        node(SemanticsMatcher("Cast button") { it.id == cast.id }).performClick()
    }

    private fun plays(card: String) {
        val before = alice.field(card).size
        alice.playFromHand(card, this)
        waitUntil("$card on Alice's battlefield", along = listOf(bob)) {
            alice.field(card).size == before + 1 && alice.inOwnMain() && alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() }
        }
    }

    // STK-154, STK-160: Alice activates her Stirring Crag's "{2}: This land becomes a 3/3 … creature": her Geode pays, not the Crag, though Autotap takes lands
    // first otherwise; then she casts Ember Rally ({2}{R}, its panel always open): the second Geode's chip says all it adds, "{C}{C}"
    @Test fun aLandBecomingACreatureIsPaidByOthersAndAChipSaysAllItsMana() {
        startGame(TestDeck("Crags", listOf(TestCards.stirringCrag to 10, TestCards.voidGeode to 12, TestCards.shard to 9, TestCards.rally to 9)), TestDeck.glimmers(),
            deal = { a, _ -> hand(a).count { it == "Void Geode" } >= 2 && listOf("Stirring Crag", "Ember Shard", "Ember Rally").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        for (card in listOf("Stirring Crag", "Void Geode", "Void Geode", "Ember Shard")) plays(card)
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.battlefieldCard("Stirring Crag").performClick()
        waitUntil("the Crag's abilities: ${alice.screen()}") { alice.shows(hasContentDescription("{2}: This land becomes", substring = true)) }
        alice.nodes(hasContentDescription("{2}: This land becomes", substring = true))[0].performClick()
        waitUntil("the Crag a creature: ${alice.screen()}", along = listOf(bob)) {
            alice.inOwnMain() && alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() } &&
                CardType.Creature in Engine.view(alice.state)[alice.field("Stirring Crag").single()]!!.characteristics!!.types
        }
        assertEquals(0, alice.tappedCount("Stirring Crag"), "it can still attack")
        assertEquals(1, alice.tappedCount("Void Geode"))
        alice.playFromHand("Ember Rally", this)
        waitUntil("the Rally's panel with what pays: ${alice.screen()}") { alice.shows(hasContentDescription("Pays {C}{C}: Void Geode", substring = true)) }
        alice.tapCast()
        waitUntil("the Rally resolved", along = listOf(bob)) { alice.tappedCount("Void Geode") == 2 && alice.state.stack.isEmpty() && alice.inOwnMain() }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
        assertTrue(alice.state.pending == null)
    }
}
