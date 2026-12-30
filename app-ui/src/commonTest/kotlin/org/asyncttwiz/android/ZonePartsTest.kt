package org.asyncttwiz.android

import arcanum.api.Zone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** STK-286, ZON-144 (problem reports 39RUB9, PPNPF6): a choice panel's cards by zone, and the words of a look at a library. */
class ZonePartsTest {
    private val names = mapOf("a" to "Alice", "b" to "Bob", "c" to "Carol")
    private val at = mapOf("cub" to ZonePlace.of(Zone.Hand, "b"), "mountain" to ZonePlace.of(Zone.Hand, "b"),
        "old cub" to ZonePlace.of(Zone.Graveyard, "b"), "hers" to ZonePlace.of(Zone.Graveyard, "c"),
        "gone 1" to ZonePlace.of(Zone.Exile, "b"), "gone 2" to ZonePlace.of(Zone.Exile, "c"))

    // STK-286: a part per zone, the hand first, each with the cards to choose and then those that can't be
    @Test fun eachZoneHasAPartOfItsOwn() {
        val parts = assertNotNull(zoneParts(listOf("old cub", "cub"), listOf("mountain"), at::get))
        assertEquals(listOf("Bob's hand", "Bob's graveyard"), parts.map { zoneHeading(it.place, "a", names) })
        assertEquals(listOf("Your hand", "Your graveyard"), parts.map { zoneHeading(it.place, "b", names) })
        assertEquals(listOf(listOf("cub") to listOf("mountain"), listOf("old cub") to emptyList<String>()), parts.map { it.options to it.others })
    }

    // STK-286: with three players each one's graveyard is a part of its own; exile is everyone's
    @Test fun eachPlayersOwnZonesAreApart() {
        val parts = assertNotNull(zoneParts(listOf("old cub", "hers", "gone 1", "gone 2"), emptyList(), at::get))
        assertEquals(listOf("Bob's graveyard", "Carol's graveyard", "Exile"), parts.map { zoneHeading(it.place, "a", names) })
        assertEquals(listOf("gone 1", "gone 2"), parts.last().options)
    }

    // STK-190, STK-224: one zone, or a card whose zone isn't known: no headings
    @Test fun oneZoneHasNoHeadings() {
        assertNull(zoneParts(listOf("cub"), listOf("mountain"), at::get))
        assertNull(zoneParts(listOf("cub", "old cub", "unknown"), emptyList(), at::get))
        assertNull(zoneParts(emptyList<String>(), emptyList(), at::get))
    }

    // ZON-144: whose library, how many cards, and whether they were its top ones
    @Test fun aLookAtALibrarySaysWhatWasLookedAt() {
        assertEquals("You look at the top card of your library", libraryLookTitle("You", "your", 1, top = true))
        assertEquals("You look at the top 3 cards of Bob's library", libraryLookTitle("You", "Bob's", 3, top = true))
        assertEquals("You look at a card of Bob's library", libraryLookTitle("You", "Bob's", 1, top = false))
        // ZON-145: a face-down creature by whose it is
        assertEquals("You look at Bob's face-down creature", faceDownLookTitle("You", "Bob's", 1))
        assertEquals("You look at Bob's 2 face-down creatures", faceDownLookTitle("You", "Bob's", 2))
    }
}
