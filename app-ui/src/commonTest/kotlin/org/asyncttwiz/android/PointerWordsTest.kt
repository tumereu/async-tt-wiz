package org.asyncttwiz.android

import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** WEB-143 (owner 2026-11-29): texts about the pointer say "click" in the desktop layout and "tap" in the phone layout. */
class PointerWordsTest {
    @AfterTest fun phone() { PointerWords.desktop = false }

    private val alice = PlayerId("alice")
    private fun cards(n: Int) = (1..n).map { ObjectId.Card(arcanum.engine.state.CardId("c$it"), 0) }

    // WEB-143: a choice's instruction, each in its layout's words
    @Test fun aChoicesInstructionSaysClickOnTheDesktop() {
        val discard = Decision.ChooseObjects(DecisionId("d"), alice, null, cards(8), 1, 1, "Discard down to 7 cards")
        assertEquals("Click the cards to discard (exactly 1).", ObjectsShape.of(discard, desktop = true).instruction)
        assertEquals("Tap the cards to discard (exactly 1).", ObjectsShape.of(discard, desktop = false).instruction)
        val order = Decision.ChooseObjects(DecisionId("o"), alice, null, cards(3), 3, 3, "Order them")
        assertEquals("Drag the cards into order, or click them in order: 1 goes on top.", ObjectsShape.of(order, desktop = true).instruction)
        val color = Decision.ChooseColor(DecisionId("c"), alice, null, emptyList())
        assertEquals("Click one.", choiceHint(color, desktop = true))
        assertEquals("Tap one.", choiceHint(color, desktop = false))
        assertEquals("Click the sources to pay with, then Pay; or Don't pay.", payOrDecline(true))
        assertEquals("Click the card to put on the bottom of your library, then OK.", AutomatumOpening.hint(1, desktop = true))
        assertEquals("Tap the 2 cards to put on the bottom of your library, then OK.", AutomatumOpening.hint(2))
    }

    // WEB-143: texts made outside a screen follow the layout drawn; a hold's instruction says what to do with a mouse
    @Test fun textsMadeElsewhereFollowTheLayoutDrawn() {
        PointerWords.desktop = true
        assertEquals("Dismiss the reveal first: click OK.", REVEAL_BUSY)
        assertEquals("Click OK on the last game's result first.", RESULT_FIRST)
        assertEquals("Automatum can't play every card of this deck yet. Rest the pointer on the warning sign to see which.", AUTOMATUM_DECK_BLOCKED)
        PointerWords.desktop = false
        assertEquals("Dismiss the reveal first: tap OK.", REVEAL_BUSY)
        assertEquals("Automatum can't play every card of this deck yet. Hold the warning sign to see which.", AUTOMATUM_DECK_BLOCKED)
    }

    // WEB-143: MTG's tapping keeps its words in either layout: the engine's own sentence of a choice is shown as it is
    @Test fun mtgTappingKeepsItsWords() {
        PointerWords.desktop = true
        val tapChoice = Decision.ChooseObjects(DecisionId("t"), alice, null, cards(2), 1, 1, "Tap an untapped creature you control")
        assertEquals("Tap an untapped creature you control", ObjectsShape.of(tapChoice, desktop = true).title)
    }
}
