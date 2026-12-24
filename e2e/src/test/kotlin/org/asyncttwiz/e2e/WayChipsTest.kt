package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-05 evening (fix): every way to cast a hand card shows as a chip above it, greyed when it can't be
 * paid or done now. A bestow creature whose bestow needed collect evidence showed no Bestow chip at all while the
 * evidence couldn't be collected. Alice holds a Cinder Lark ({R}; bestow {R} and collect evidence 6) with an empty
 * graveyard: raised, it shows Cast and a greyed Bestow; a tap on the greyed chip only shakes it, saying why (owner,
 * 2026-12-24), and the Cast chip casts the Lark the regular way in one tap (owner 2026-11-07).
 */
class WayChipsTest : E2e() {
    private val greyed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "can't be paid now")

    // ZON-080, ZON-112, TBL-252: the Bestow chip shows, greyed, while its collect evidence can't be paid
    @Test fun aBestowNeedingEvidenceShowsItsChipGreyed() {
        startGame(TestDeck.larks(), deal = { a, _ -> "Mountain" in hand(a) && "Cinder Lark" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.handCard("Cinder Lark").performClick()
        waitUntil("the Lark's chips") { alice.shows(hasContentDescription("Way Cast {R}")) }
        assertTrue(alice.shows(hasContentDescription("Way Bestow {R}") and greyed), "Bestow shown, greyed: ${alice.screen()}")
        // The greyed chip only shakes, saying the first thing that stops it, that no creature is there to enchant (CR 601.2c, before the evidence,
        // CR 601.2h): the Lark stays raised with its chips
        alice.node(hasContentDescription("Way Bestow {R}")).performClick()
        waitUntil("the greyed Bestow says why") { alice.told("Nothing it can target now.") && alice.shows(hasTestTag("refusal-bubble")) }
        assertTrue(alice.shows(hasContentDescription("Way Cast {R}")), "the chips still there")
        assertFalse(alice.refusalSeen)
        alice.node(hasContentDescription("Way Cast {R}")).performClick()
        waitUntil("the Lark on the battlefield", along = listOf(bob)) { alice.field("Cinder Lark").isNotEmpty() && alice.inOwnMain() }
    }
}
