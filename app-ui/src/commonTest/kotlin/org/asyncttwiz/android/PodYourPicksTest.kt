package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import kotlin.test.*

/** "Your picks" of a Winston, Winchester, Grid, Rochester or Rotisserie draft kept in Stats (owner, 2026-11-30). */
class PodYourPicksTest {
    private val alice = AccountIdentity("alice", "Alice")
    private fun card(name: String) = CardDefinition(name, listOf(DefinitionFace("face", name)))
    private fun copy(n: Int) = DraftCopy("c$n", "def-$n")
    /** Cards 1–30 rated 40.1% … 43.0% ("Card 30" the best); cards 31 and up have no rating. */
    private val ratings = PodHistoryRatings(DraftBotRatings("TST", (1..30).associate { "Card $it" to 400 + it }))
    private val definitions = (1..40).associate { "def-$it" to card("Card $it") }
    private fun record(review: List<DraftReviewPick>, settings: DraftSettings, takes: List<DraftRecordTake> = emptyList(),
        pool: List<DraftCopy> = emptyList()) = DraftRecord(DraftRecordSummary("d", "p", "Pod", PodSource(kind = PodSourceKind.SET,
            setCode = "TST", botRatings = true), settings, "2026-11-30T10:00:00Z", listOf(alice)), PodDraftHistory(emptyList()),
        takes, review, pool)

    // DRF-333, DRF-334, DRF-335, DRF-336, DRF-337: each pick's header names the grid, the pack and pick, or your own pick (with its
    // table at one of several tables)
    @Test fun eachPickHasItsHeader() {
        val grid = DraftReviewPick.Grid(4, List(9) { GridPublicSlot(copy(it)) }, emptyList())
        assertEquals("Grid 4/18 · Your pick", podReviewHeader(grid, DraftSettings.grid().copy(grids = 18)))
        assertEquals("Pack 2 · Pick 3", podReviewHeader(DraftReviewPick.Rochester(2, 3, listOf(copy(1)), "c1"), DraftSettings.rochester()))
        val winchester = DraftReviewPick.Winchester(5, 1, emptyList())
        assertEquals("Pick 5", podReviewHeader(winchester, DraftSettings.winchester()))
        assertEquals("Pick 5 · Table 2", podReviewHeader(winchester, DraftSettings.winchester().copy(tables = 2)))
        assertEquals("Pick 5 · Table 2", podReviewHeader(DraftReviewPick.Winston(5, 1, emptyList()), DraftSettings.winston().copy(tables = 2)))
        assertEquals("Pick 12", podReviewHeader(DraftReviewPick.Rotisserie(12, copy(1), 11), DraftSettings.rotisserie()))
    }

    // DRF-336, DRF-337: Winchester's piles name their cards and the taken one; Winston's whether you passed or took them
    @Test fun pilesSayWhatYouDidWithThem() {
        assertEquals("Pile 1 · 1 card", podReviewPileLabel(DraftReviewPile(0, listOf(copy(1))), winston = false))
        assertEquals("Pile 3 · 2 cards · taken", podReviewPileLabel(DraftReviewPile(2, listOf(copy(1), copy(2)), taken = true), winston = false))
        assertEquals("Pile 1 · passed", podReviewPileLabel(DraftReviewPile(0, listOf(copy(1))), winston = true))
        assertEquals("Pile 2 · taken", podReviewPileLabel(DraftReviewPile(1, listOf(copy(1)), taken = true), winston = true))
    }

    // DRF-338: a Rotisserie pick shows the 15 best-rated cards still free then (the pool without the cards of the picks before
    // it), best first, and its rank among them all; your pick is among them or after them
    @Test fun aRotisseriePickShowsTheBestFreeCardsAndItsRank() {
        val pool = (1..40).map(::copy)
        // Before the pick: card 30 and card 29 (the two best) and an unrated card were taken
        val takes = listOf(DraftRecordTake("bob", listOf(copy(30))), DraftRecordTake("alice", listOf(copy(29))),
            DraftRecordTake("bob", listOf(copy(35))), DraftRecordTake("alice", listOf(copy(20))))
        val pick = DraftReviewPick.Rotisserie(4, copy(20), 3)
        val record = record(listOf(pick), DraftSettings.rotisserie(), takes, pool)
        val shown = assertNotNull(podReviewRotisserie(pick, record, definitions, ratings))
        assertEquals((28 downTo 14).map(::copy), shown.best)
        // Cards 21–28 rate higher among those free
        assertEquals(9, shown.rank)
        assertTrue(shown.pickShown)
        assertEquals("Pick 4 · 9th best available", podReviewHeader(pick, record.summary.settings, shown))
        // A pick below the 15 best follows them
        val low = DraftReviewPick.Rotisserie(4, copy(3), 3)
        val lowShown = assertNotNull(podReviewRotisserie(low, record, definitions, ratings))
        assertFalse(lowShown.pickShown)
        assertEquals(26, lowShown.rank)
        // The first pick of the draft: the best of the whole pool; an unrated pick has no rank
        val first = assertNotNull(podReviewRotisserie(DraftReviewPick.Rotisserie(1, copy(30), 0), record, definitions, ratings))
        assertEquals(1, first.rank)
        assertEquals(copy(30), first.best.first())
        assertNull(assertNotNull(podReviewRotisserie(DraftReviewPick.Rotisserie(1, copy(31), 0), record, definitions, ratings)).rank)
        // Without ratings only the pick shows
        assertNull(podReviewRotisserie(pick, record, definitions, null))
        assertEquals("Pick 4", podReviewHeader(pick, record.summary.settings, null))
    }

    // DRF-338: the rank reads as a place
    @Test fun theRankReadsAsAPlace() {
        assertEquals(listOf("Best available", "2nd best available", "3rd best available", "4th best available", "11th best available",
            "12th best available", "21st best available", "112th best available"),
            listOf(1, 2, 3, 4, 11, 12, 21, 112).map(::podReviewRankText))
    }

    // DRF-333, DRF-070: every card the picks show is prefetched, a Rotisserie's pool too
    @Test fun everyCardShownIsPrefetched() {
        val review = listOf(DraftReviewPick.Winston(1, 0, listOf(DraftReviewPile(0, listOf(copy(1))), DraftReviewPile(1, listOf(copy(2)))),
            copy(3)), DraftReviewPick.Rochester(1, 1, listOf(copy(4), copy(5)), "c4"))
        assertEquals((1..5).map(::copy) + copy(9), podReviewPrefetchCards(PodYourPicks(record(review, DraftSettings.winston(),
            pool = listOf(copy(9))), alice)))
    }
}
