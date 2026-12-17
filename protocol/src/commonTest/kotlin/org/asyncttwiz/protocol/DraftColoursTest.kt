package org.asyncttwiz.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

/** LOB-286 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): drafted cards by colour, and a submitted deck's
 * Main and not-Main counts. */
class DraftColoursTest {
    private fun card(cost: String, type: String = "Creature — Bear", indicator: String? = null, layout: String = "normal",
        parts: List<PrintedPart> = emptyList()) =
        CardDefinition("Test card", listOf(DefinitionFace("f", "Test card", typeLine = type, manaCost = cost, colorIndicator = indicator,
            parts = parts)), layout = layout)

    // LOB-286, CR 105.2, CR 202.2: a card's colours are its mana cost's coloured symbols (hybrid and Phyrexian too) and its colour
    // indicator; it counts in each of them (a multicoloured card in each of its colours), none colourless (a land, a colourless artifact)
    @Test fun aCardCountsInEachOfItsColours() {
        assertEquals(listOf(0), DraftColours.places(card("{1}{W}")))
        assertEquals(listOf(1), DraftColours.places(card("{U}{U}")))
        assertEquals(listOf(2), DraftColours.places(card("{2/B}")))
        assertEquals(listOf(3), DraftColours.places(card("{R/P}")))
        assertEquals(listOf(4), DraftColours.places(card("", indicator = "G")))
        assertEquals(listOf(0, 1), DraftColours.places(card("{W}{U}")))
        assertEquals(listOf(2, 4), DraftColours.places(card("{B/G}")))
        assertEquals(listOf(DraftColours.COLOURLESS), DraftColours.places(card("{3}", type = "Artifact")))
        assertEquals(listOf(DraftColours.COLOURLESS), DraftColours.places(card("", type = "Land")))
        assertEquals(listOf(DraftColours.COLOURLESS), DraftColours.places(card("", type = "Basic Land — Forest")))
        assertEquals("WG", DraftColours.colours(card("{G}{W}")))
    }

    // LOB-286, CR 709.4: a split card has both halves' colours; CR 715.4: an adventurer card only its own
    @Test fun aSplitCardHasBothHalvesColours() {
        val halves = listOf(PrintedPart("Fire", manaCost = "{1}{R}"), PrintedPart("Ice", manaCost = "{1}{U}"))
        assertEquals(listOf(1, 3), DraftColours.places(card("{1}{R}", layout = "split", parts = halves)))
        assertEquals(listOf(1, 3), DraftColours.places(card("{1}{R}", layout = "aftermath", parts = halves)))
        val adventure = listOf(PrintedPart("Giant", manaCost = "{2}{R}"), PrintedPart("Stomp", manaCost = "{1}{G}"))
        assertEquals(listOf(3), DraftColours.places(card("{2}{R}", layout = "adventure", parts = adventure)))
    }

    // LOB-286: Main counts the build's Main copies and its drafted basics in the basics (DRF-093); Side and Maybe count as not Main;
    // a multicoloured card counts in each of its colours, once among the cards; a copy whose card isn't known is left out
    @Test fun aSubmittedDecksCountsByColour() {
        val build = PodDeckBuild(listOf(PodDeckCopy("w1"), PodDeckCopy("w2", PodDeckCategory.SIDE), PodDeckCopy("m1"),
            PodDeckCopy("u1", PodDeckCategory.MAYBE), PodDeckCopy("x")), PodDeckBasics(plains = 17), landed = listOf("plains"))
        val places = mapOf("w1" to listOf(0), "w2" to listOf(0), "m1" to listOf(0, 3), "u1" to listOf(1), "plains" to listOf(DraftColours.COLOURLESS))
        val (main, side, cards) = DraftColours.counts(build, listOf("w1", "w2", "m1", "u1", "x", "plains"), places::get)
        assertEquals(listOf(2, 0, 0, 1, 0, 1), main)
        assertEquals(listOf(1, 1, 0, 0, 0, 0), side)
        assertEquals(5, cards)
    }
}
