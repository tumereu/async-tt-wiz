package org.asyncttwiz.automatum

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** STK-220 (owner 2026-12-01): another player's spell's own "you"/"your" stay as printed with its controller's name in brackets
 * after the first of them, cases from oracle templates. */
class ControllerWordsTest {
    private fun bob(text: String) = ControllerWords.text(text, "Bob")

    // STK-220: a subject "you" keeps its words and verb, the name after the first
    @Test fun aSubjectYouKeepsItsWords() {
        assertEquals("you (Bob) gain 2 life", bob("you gain 2 life"))
        assertEquals("You (Bob) gain 3 life.", bob("You gain 3 life."))
        assertEquals("you (Bob) lose 1 life and you draw a card", bob("you lose 1 life and you draw a card"))
        assertEquals("you (Bob) search your library for a basic land card", bob("you search your library for a basic land card"))
        assertEquals("If you (Bob) do, you gain 2 life", bob("If you do, you gain 2 life"))
        assertEquals("if you're (Bob) the monarch", bob("if you're the monarch"))
        assertEquals("spells you've (Bob) cast this turn", bob("spells you've cast this turn"))
    }

    // STK-220: relative clauses, possessives and objects
    @Test fun possessivesAndObjects() {
        assertEquals("creatures you (Bob) control get +1/+1 until end of turn", bob("creatures you control get +1/+1 until end of turn"))
        assertEquals("return a creature card from your (Bob) graveyard to your hand", bob("return a creature card from your graveyard to your hand"))
        assertEquals("deals 2 damage to you (Bob)", bob("deals 2 damage to you"))
        assertEquals("each player other than you (Bob)", bob("each player other than you"))
        assertEquals("the card is yours (Bob)", bob("the card is yours"))
        assertEquals("Bob's Pride", bob("Bob's Pride"), "no word of its controller: as printed")
        assertEquals("Youthful Scholar", bob("Youthful Scholar"))
    }

    // STK-220: opponent phrases resolve to no one player: as printed; "your opponents" names whose opponents
    @Test fun opponentPhrasesStay() {
        assertEquals("each opponent loses 2 life and you (Bob) gain 2 life", bob("each opponent loses 2 life and you gain 2 life"))
        assertEquals("target opponent reveals their hand", bob("target opponent reveals their hand"))
        assertEquals("each of your (Bob) opponents mills 3 cards", bob("each of your opponents mills 3 cards"))
    }

    // STK-220: the name is its own part, for colouring it
    @Test fun theNameIsAPart() {
        assertEquals(listOf(ControllerWords.Part.Plain("your ("), ControllerWords.Part.Name("Bob"), ControllerWords.Part.Plain(") graveyard")),
            ControllerWords.parts("your graveyard", "Bob"))
        assertEquals(listOf(ControllerWords.Part.Plain("each opponent mills 4 cards")), ControllerWords.parts("each opponent mills 4 cards", "Bob"))
        assertTrue(ControllerWords.names("You may draw a card"))
        assertFalse(ControllerWords.names("Draw a card"))
    }
}
