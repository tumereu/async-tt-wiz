package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import org.asyncttwiz.protocol.*

/** Stats' Drafts tab (owner, 2026-11-26): the kept drafts listed and opened. */
class StatsDraftsTest {
    private val alice = AccountIdentity("alice", "Alice")
    private val bob = AccountIdentity("bob", "Bob")
    private val carol = AccountIdentity("carol", "Carol")
    private val set = PodSource(kind = PodSourceKind.SET, setCode = "TST", setName = "Test Set", boosterKind = SetBoosterKind.RECIPE_BASED,
        packSets = listOf("TST"), botRatings = true)
    private fun draft(id: String, vararg players: AccountIdentity, settings: DraftSettings = DraftSettings(), source: PodSource = set) =
        DraftRecordSummary(id, "pod-$id", "Pod $id", source, settings, "2026-11-26T10:00:00Z", players.toList())

    // LOB-280: with an opponent chosen only the drafts they were in, in their order; with All every one
    @Test fun anOpponentChipKeepsTheDraftsTheyWereIn() {
        val drafts = listOf(draft("1", alice, bob), draft("2", alice, PodBots.identity(1)), draft("3", carol, alice, bob))
        assertEquals(listOf("1", "2", "3"), statsDrafts(drafts, null).map { it.id })
        assertEquals(listOf("1", "3"), statsDrafts(drafts, "bob").map { it.id })
        assertEquals(listOf("3"), statsDrafts(drafts, "carol").map { it.id })
        assertEquals(emptyList(), statsDrafts(drafts, "dave"))
    }

    // LOB-286, LOB-287 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): Picks by colour adds up the
    // submitted decks: each colour's share of all drafted cards (a multicoloured card in each of its colours, so the shares add up past
    // 100%) and of its own how many went to Main, whole percentages ("—" without any); Sealed pools don't count, and with an opponent
    // chosen only the pods they were in; nothing without a deck to count
    @Test fun picksByColourAddUpTheSubmittedDecks() {
        fun deck(members: List<String>, main: List<Int>, side: List<Int>, cards: Int, mode: DraftMode? = DraftMode.BOOSTER) =
            PodDeckColours("pod", mode, "2026-12-14T10:00:00Z", members, main, side, cards)
        val decks = listOf(
            // A white-blue card in Main and a red-green one in Side: 27 cards in 29 counts
            deck(listOf("alice", "bob"), listOf(10, 1, 0, 2, 0, 2), listOf(2, 5, 0, 3, 1, 3), 27),
            deck(listOf("alice"), listOf(5, 0, 0, 0, 0, 0), listOf(1, 3, 0, 0, 0, 0), 9, mode = null),
            deck(listOf("alice", "bob"), listOf(0, 0, 9, 0, 0, 0), listOf(0, 0, 9, 0, 0, 0), 18, mode = DraftMode.SEALED))
        val all = statsDraftColours(decks, null)!!
        assertEquals(STATS_DRAFT_COLOURS, all.map { it.name })
        assertEquals(listOf("W", "U", "B", "R", "G", "C"), all.map { it.symbol })
        assertEquals(StatsDraftColour("White", "W", 18, 15, 50, 83), all[0])
        assertEquals(StatsDraftColour("Blue", "U", 9, 1, 25, 11), all[1])
        assertEquals(StatsDraftColour("Black", "B", 0, 0, 0, null), all[2])
        assertEquals(StatsDraftColour("Colourless", "C", 5, 2, 14, 40), all[5])
        assertEquals(listOf("50%", "25%", "0%", "14%", "3%", "14%"), all.map { statsPercent(it.share) })
        assertEquals("—", statsPercent(all[2].toMain))
        val withBob = statsDraftColours(decks, "bob")!!
        assertEquals(listOf(12, 6, 0, 5, 1, 5), withBob.map { it.picks })
        assertEquals(StatsDraftColour("White", "W", 12, 10, 44, 83), withBob[0])
        assertEquals(null, statsDraftColours(decks, "carol"))
        assertEquals(null, statsDraftColours(decks.takeLast(1), null), "only a Sealed pool")
        assertEquals(null, statsDraftColours(emptyList(), null))
    }

    // LOB-280: a row's second line names the set, then the date (the set's code without a name)
    @Test fun aRowNamesItsSetAndDate() {
        assertEquals("Test Set · ${draftDate(draft("1", alice))}", statsDraftLine(draft("1", alice)))
        assertEquals("TST", statsDraftLine(draft("1", alice).copy(finishedAt = "not a date", source = set.copy(setName = null))))
    }

    // LOB-281, DRF-160 (owner, 2026-11-27): a kept Winston, Winchester, Grid, Rochester or Rotisserie draft opens in its Picks:
    // every other player's takes in seat order, each newest first (a take's own cards in their order, unseen ones as backs),
    // named as the server names them now; Booster, Glimpse, Custom booster and Arena keep their draft history
    @Test fun aKeptPicksDraftShowsEachOpponentsPicks() {
        for (mode in listOf(DraftMode.WINSTON, DraftMode.WINCHESTER, DraftMode.GRID, DraftMode.ROCHESTER, DraftMode.ROTISSERIE))
            assertEquals(true, podHasPicksView(mode), "$mode")
        for (mode in listOf(DraftMode.BOOSTER, DraftMode.GLIMPSE, DraftMode.CUSTOM_BOOSTER, DraftMode.ARENA))
            assertEquals(false, podHasPicksView(mode), "$mode")
        fun copy(n: Int) = DraftCopy("c$n", "def-$n")
        val record = DraftRecord(draft("1", bob, alice, carol, settings = DraftSettings.winston()),
            PodDraftHistory(emptyList(), seating = listOf("bob", "alice", "carol")), listOf(
                DraftRecordTake("bob", listOf(copy(1), null)), DraftRecordTake("alice", listOf(copy(2))),
                DraftRecordTake("carol", listOf(copy(3))), DraftRecordTake("bob", listOf(copy(4), copy(5)))))
        val picks = podOpponentPicks(record, "alice")
        assertEquals(listOf("bob", "carol"), picks.map { it.account.accountId })
        assertEquals(listOf(copy(4), copy(5), copy(1), null), picks[0].cards)
        assertEquals(listOf(copy(3)), picks[1].cards)
    }

    // LOB-281 (owner, 2026-11-30: "is there a reason not to just display a loader whilst waiting for them?"): a kept draft's
    // dialog shows "Loading…" until both the draft and its set's card ratings are read, then the draft with them; the draft
    // failing to read says so first, then the ratings missing (no card records yet, or none read at all)
    @Test fun aKeptDraftWaitsForItsDraftAndRatings() {
        val rotisserie = draft("1", alice, bob, settings = DraftSettings.rotisserie())
        val booster = draft("2", alice, bob)
        val record = DraftRecord(rotisserie, PodDraftHistory(emptyList()))
        val table = DraftBotRatings("TST", mapOf("Test Bear" to 540))
        fun review(draft: DraftRecordSummary, record: HistoryList<DraftRecord>?, ratings: Map<String, DraftBotRatings?>,
            reads: Boolean = true) = statsDraftReview(draft, record, reads, ratings)
        // Each on its way
        assertEquals(StatsDraftReview.Loading, review(rotisserie, HistoryList(loading = true), emptyMap()))
        assertEquals(StatsDraftReview.Loading, review(rotisserie, HistoryList(record), emptyMap()))
        assertEquals(StatsDraftReview.Loading, review(rotisserie, HistoryList(loading = true), mapOf("TST" to table)))
        assertEquals(StatsDraftReview.Ready(record, table), review(rotisserie, HistoryList(record), mapOf("TST" to table)))
        // The draft failing, its own dialog's words; before the ratings'
        assertEquals(StatsDraftReview.Failed("Couldn't load the picks", draft = true),
            review(rotisserie, HistoryList(failed = true), mapOf("TST" to null)))
        assertEquals(StatsDraftReview.Failed("Couldn't load the draft history", draft = true), review(booster, HistoryList(failed = true), emptyMap()))
        // No ratings from card records, none read here, or no set with them
        val ratingsFailed = StatsDraftReview.Failed(STATS_DRAFT_RATINGS_FAILURE, draft = false)
        assertEquals(ratingsFailed, review(rotisserie, HistoryList(record), mapOf("TST" to null)))
        assertEquals(ratingsFailed, review(booster, HistoryList(loading = true), mapOf("TST" to null)))
        assertEquals(ratingsFailed, review(rotisserie, HistoryList(record), emptyMap(), reads = false))
        assertEquals(ratingsFailed, review(rotisserie.copy(source = set.copy(botRatings = false)), HistoryList(record), emptyMap()))
    }

    // LOB-281: Retry asks card records again for ratings they didn't have, and they're on their way again until the answer
    @Test fun ratingsWithoutAnAnswerAreAskedAgain() {
        var answer = emptyMap<String, Int>()
        val waiting = mutableListOf<org.asyncttwiz.appui.Runnable>()
        val filters = PodCardFilters(worker = { waiting += it }, readRatings = { answer })
        assertEquals(true, filters.readsRatings)
        assertEquals(false, PodCardFilters().readsRatings)
        filters.loadRatings("TST")
        assertEquals(false, "TST" in filters.ratings)
        waiting.removeAt(0).run()
        assertEquals(mapOf<String, DraftBotRatings?>("TST" to null), filters.ratings)
        answer = mapOf("Test Bear" to 540)
        filters.loadRatings("TST")
        assertEquals(false, "TST" in filters.ratings, "on its way again")
        waiting.removeAt(0).run()
        assertEquals(answer, filters.ratings["TST"]?.table)
        filters.loadRatings("TST")
        assertEquals(emptyList(), waiting, "read once it has them")
    }

    // LOB-281, DRF-212: a kept draft's history has its pod's cards per row range: 15 for a set with a booster recipe, else the
    // pack size (Arena: the offer's)
    @Test fun aKeptDraftsHistoryTakesItsPodsPackSize() {
        assertEquals(15, podHistoryPackSize(DraftSettings(cardsPerPack = 5), set))
        assertEquals(5, podHistoryPackSize(DraftSettings(cardsPerPack = 5), set.copy(boosterKind = SetBoosterKind.APPROXIMATE)))
        assertEquals(DraftSettings.arena().cardsPerPack, podHistoryPackSize(DraftSettings.arena(), set))
    }
}
