package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import arcanum.engine.state.TargetRef
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-31 (CR 118.9b): where a card lets its player pay {0} rather than an equip or cycling cost, each cost is an action of its own, "Equip {2}"
 * and "Equip {0}", used at once without a question; the one that can't be paid is greyed, saying why.
 */
class FreeCostTest : E2e() {
    private val greyed = SemanticsMatcher("greyed") { "can't be paid now" in it.config.getOrElse(SemanticsProperties.StateDescription) { "" } }
    private val free = hasContentDescription("Equip {0}")
    private val dear = hasContentDescription("Equip {2} (Not enough mana.)")

    // TBL-257, TBL-124, TBL-122: with one Mountain Alice's Sabre opens both equips, the {2} one greyed; {0} asks only for the target and the Mountain stays
    // untapped. Its second equip this turn has its own cost only, so no free chip is left
    @Test fun anEquipForNothingIsAnActionOfItsOwn() {
        startGame(TestDeck("Sabres", listOf(TestCards.mountain to 14, TestCards.forgehand to 13, TestCards.sabre to 13)), TestDeck.thirds(),
            deal = { a, _ -> listOf("Mountain", "Ember Forgehand", "Ember Sabre").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        for (name in listOf("Mountain", "Ember Forgehand", "Ember Sabre")) {
            alice.playFromHand(name, this)
            waitUntil("$name on the battlefield", along = listOf(bob)) { alice.field(name).size == 1 && alice.inOwnMain() && alice.settled(this) }
        }
        val sabre = alice.field("Ember Sabre").single()
        alice.battlefieldCard("Ember Sabre").performClick()
        waitUntil("both equips: ${alice.screen()}") { alice.shows(free) && alice.shows(dear) }
        alice.node(free).performClick()
        waitUntil("the Equip asking for its target: ${alice.screen()}") { alice.shows(hasContentDescription("Choose targets")) }
        assertFalse(alice.showsText("Pay {0}", substring = true), "no cost asked: ${alice.screen()}")
        alice.battlefieldCard("Ember Forgehand").performClick()
        waitUntil("the Sabre on the Forgehand, on both phones", along = listOf(bob)) {
            listOf(alice, bob).all { it.state.obj(sabre)?.attachedTo is TargetRef.Object } && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        assertEquals(false, alice.state.obj(alice.field("Mountain").single())?.tapped, "nothing paid")
        waitUntil("no free equip left this turn: ${alice.screen()}") { alice.settled(this) && !alice.shows(free) }
    }

    // ZON-108, ZON-080, ZON-111: Alice's Musing, raised with no land out, has both cyclings, the {R} one greyed; a tap on "Cycling {0}" cycles it at once
    @Test fun aCyclingForNothingIsAChipOfItsOwn() {
        startGame(TestDeck("Vantages", listOf(TestCards.vantage to 14, TestCards.musing to 26)), TestDeck.thirds(),
            deal = { a, _ -> "Ember Vantage" in hand(a) && "Ember Musing" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Vantage", this)
        waitUntil("the Vantage on the battlefield", along = listOf(bob)) { alice.field("Ember Vantage").size == 1 && alice.inOwnMain() && alice.settled(this) }
        val hand = alice.state.player(alice.me).hand.size
        alice.handCard("Ember Musing").performClick()
        waitUntil("both cyclings: ${alice.screen()}") {
            alice.shows(hasContentDescription("Way Cycling {R}") and greyed) && alice.shows(hasContentDescription("Way Cycling {0}"))
        }
        assertFalse(alice.shows(hasContentDescription("Way Cycling {0}") and greyed), "the free one can be done")
        alice.node(hasContentDescription("Way Cycling {0}")).performClick()
        waitUntil("the Musing cycled, on the server", along = listOf(bob)) {
            val me = alice.state.player(alice.me)
            me.graveyard.any { cardName(alice.state, it) == "Ember Musing" } && me.hand.size == hand && alice.inOwnMain() &&
                alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
