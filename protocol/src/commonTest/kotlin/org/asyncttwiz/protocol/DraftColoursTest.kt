package org.asyncttwiz.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

/** LOB-286 (owner, 2026-12-14): drafted cards by colour group, and a submitted deck's Main and not-Main counts. */
class DraftColoursTest {
    private fun card(cost: String, type: String = "Creature — Bear", indicator: String? = null, layout: String = "normal",
        parts: List<PrintedPart> = emptyList()) =
        CardDefinition("Test card", listOf(DefinitionFace("f", "Test card", typeLine = type, manaCost = cost, colorIndicator = indicator,
            parts = parts)), layout = layout)

    // LOB-286, CR 105.2, CR 202.2: a card's colours are its mana cost's coloured symbols (hybrid and Phyrexian too) and its colour
    // indicator; one colour is that colour's group, two or more multicolour, none colourless (a land, a colourless artifact)
    @Test fun aCardsGroupIsItsColours() {
        assertEquals(0, DraftColours.group(card("{1}{W}")))
        assertEquals(1, DraftColours.group(card("{U}{U}")))
        assertEquals(2, DraftColours.group(card("{2/B}")))
        assertEquals(3, DraftColours.group(card("{R/P}")))
        assertEquals(4, DraftColours.group(card("", indicator = "G")))
        assertEquals(DraftColours.MULTICOLOUR, DraftColours.group(card("{W}{U}")))
        assertEquals(DraftColours.MULTICOLOUR, DraftColours.group(card("{B/G}")))
        assertEquals(DraftColours.COLOURLESS, DraftColours.group(card("{3}", type = "Artifact")))
        assertEquals(DraftColours.COLOURLESS, DraftColours.group(card("", type = "Land")))
        assertEquals(DraftColours.COLOURLESS, DraftColours.group(card("", type = "Basic Land — Forest")))
        assertEquals("WG", DraftColours.colours(card("{G}{W}")))
    }

    // LOB-286, CR 709.4: a split card has both halves' colours; CR 715.4: an adventurer card only its own
    @Test fun aSplitCardHasBothHalvesColours() {
        val halves = listOf(PrintedPart("Fire", manaCost = "{1}{R}"), PrintedPart("Ice", manaCost = "{1}{U}"))
        assertEquals(DraftColours.MULTICOLOUR, DraftColours.group(card("{1}{R}", layout = "split", parts = halves)))
        assertEquals(DraftColours.MULTICOLOUR, DraftColours.group(card("{1}{R}", layout = "aftermath", parts = halves)))
        val adventure = listOf(PrintedPart("Giant", manaCost = "{2}{R}"), PrintedPart("Stomp", manaCost = "{1}{G}"))
        assertEquals(3, DraftColours.group(card("{2}{R}", layout = "adventure", parts = adventure)))
    }

    // LOB-286: Main counts the build's Main copies and its drafted basics in the basics (DRF-093); Side and Maybe count as not Main;
    // a copy whose card isn't known is left out
    @Test fun aSubmittedDecksCountsByGroup() {
        val build = PodDeckBuild(listOf(PodDeckCopy("w1"), PodDeckCopy("w2", PodDeckCategory.SIDE), PodDeckCopy("m1"),
            PodDeckCopy("u1", PodDeckCategory.MAYBE), PodDeckCopy("x")), PodDeckBasics(plains = 17), landed = listOf("plains"))
        val groups = mapOf("w1" to 0, "w2" to 0, "m1" to DraftColours.MULTICOLOUR, "u1" to 1, "plains" to DraftColours.COLOURLESS)
        val (main, side) = DraftColours.counts(build, listOf("w1", "w2", "m1", "u1", "x", "plains"), groups::get)
        assertEquals(listOf(1, 0, 0, 0, 0, 1, 1), main)
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0), side)
    }
}
