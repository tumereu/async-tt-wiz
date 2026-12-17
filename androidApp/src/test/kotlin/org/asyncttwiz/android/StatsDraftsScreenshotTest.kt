package org.asyncttwiz.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.asyncttwiz.android.MatchHistoryFixtures.alex
import org.asyncttwiz.android.MatchHistoryFixtures.morgan
import org.asyncttwiz.android.MatchHistoryFixtures.records
import org.asyncttwiz.android.MatchHistoryFixtures.riley
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stats' Drafts tab (owner, 2026-11-26; LOB-280, LOB-281): the drafts the server keeps, listed and opened into their draft
 * history with card ratings, also after their pod is gone. Invented drafts, cards and ratings; nothing is sent.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-xhdpi")
class StatsDraftsScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val fixtures = ScreenFixtures()
    private val history get() = fixtures.lobby.history
    private val preferences get() = AppPlatform.current.preferences("pod-pick")

    @Before fun pinClock() { AppClock.pinned = Clock.fixed(Instant.parse("2026-11-26T20:00:00Z"), ZoneOffset.UTC) }
    @Before @After fun reset() {
        preferences.edit().remove("history-by-rating").remove("history-packs-pod-1").apply()
    }
    @After fun unpinClock() { AppClock.pinned = null }

    /** Invented cards: name, mana cost, type line. */
    private val cards = listOf(
        Triple("Dawnward Sentry", "{1}{W}", "Creature — Human Soldier"), Triple("Lantern Oath", "{W}", "Instant"),
        Triple("Skyhall Lancer", "{3}{W}", "Creature — Bird Knight"), Triple("Tidecall Adept", "{1}{U}", "Creature — Merfolk Wizard"),
        Triple("Mistweave", "{U}{U}", "Instant"), Triple("Archive Drake", "{3}{U}", "Creature — Drake"),
        Triple("Gravel Ghoul", "{1}{B}", "Creature — Zombie"), Triple("Bitter Harvest", "{B}", "Instant"),
        Triple("Cinder Whelp", "{R}", "Creature — Dragon"), Triple("Spark Lash", "{R}", "Instant"),
        Triple("Mossback Cub", "{G}", "Creature — Bear"), Triple("Thornwood Ranger", "{2}{G}", "Creature — Elf Ranger"),
        Triple("Brass Courier", "{2}", "Artifact Creature — Construct"), Triple("Sunken Causeway", "", "Land"),
    )
    private val definitions = cards.mapIndexed { n, (name, cost, type) ->
        SubmittedDefinition("def-$n", CardDefinition(name, listOf(DefinitionFace("face", name, typeLine = type, manaCost = cost,
            scryfallId = placeholderPrinting(name)))))
    }
    /** Invented GIH WRs (tenths of a percent); Brass Courier and the land have none. */
    private val table = cards.take(12).withIndex().associate { (n, card) -> card.first to 500 + (n * 37) % 120 }
    private fun copies(vararg n: Int) = n.map { DraftCopy("c$it", "def-$it") }

    private val testSet = PodSource(kind = PodSourceKind.SET, setCode = "TST", setName = "Test Set",
        boosterKind = SetBoosterKind.RECIPE_BASED, boosterName = "play", packSets = listOf("TST"), botRatings = true)
    private val drafts = listOf(
        DraftRecordSummary("d1", "pod-1", "Friday night draft", testSet, DraftSettings(packsPerPlayer = 2, cardsPerPack = 6),
            "2026-11-25T21:10:00Z", listOf(alex, riley, PodBots.identity(1))),
        DraftRecordSummary("d2", "pod-2", "Solo practice", testSet.copy(setName = "Test Set"), DraftSettings(packsPerPlayer = 3),
            "2026-11-19T08:30:00Z", listOf(alex, PodBots.identity(1), PodBots.identity(2))),
        DraftRecordSummary("d3", "pod-3", "Arena warm-up", testSet, DraftSettings.arena(), "2026-11-02T17:45:00Z", listOf(alex)),
        DraftRecordSummary("d4", "pod-4", "Cube club", testSet, DraftSettings(), "2026-10-30T19:00:00Z", listOf(morgan, alex)))
    /** Friday night draft as the server kept it: Alice's three picks of round 1, the last a pack that came back, and round 2's first. */
    private val friday = DraftRecord(drafts.first(), PodDraftHistory(listOf(
        DraftHistoryPick(1, 1, copies(0, 3, 6, 8, 10, 13), kept = listOf("c8")),
        DraftHistoryPick(1, 2, copies(1, 4, 7, 11, 12), kept = listOf("c4")),
        DraftHistoryPick(1, 4, copies(0, 6, 13), kept = listOf("c6"), takenSince = copies(3, 10), returning = true),
        DraftHistoryPick(2, 1, copies(2, 5, 9, 11, 12, 13), kept = listOf("c9"), round = 2)),
        definitions, seating = listOf(alex.accountId, riley.accountId, PodBots.id(1))))
    private var filters = PodCardFilters(readRatings = { code -> if (code == "TST") table else emptyMap() })

    private fun show() {
        compose.setContent { ScreenTheme { NoRipples { StatsContent(history, alex.accountId, filters, openDeck = null) } } }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    // LOB-130, LOB-280 (owner, 2026-11-26): the Drafts tab lists the kept drafts newest first, each with its pod's name, then its
    // set's name and the date
    @Test fun draftsTabListsTheKeptDrafts() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(drafts)
        show()
        compose.onNodeWithTag("stats-drafts-tab").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Friday night draft").assertIsDisplayed()
        compose.onNodeWithText("Test Set · 25 Nov 2026").assertIsDisplayed()
        val rows = compose.onAllNodes(hasTestTagPrefix("stats-draft-d")).fetchSemanticsNodes()
            .map { it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] }
        kotlin.test.assertEquals(listOf("stats-draft-d1", "stats-draft-d2", "stats-draft-d3", "stats-draft-d4"), rows)
        captureShot("$SCREENSHOTS/stats/drafts.png", "Stats after tapping its Drafts tab with All chosen: alex's four kept drafts " +
            "newest first, each row the pod's name over its set and the date alex's own draft was done.")
    }

    // LOB-286, LOB-287 (owner, 2026-12-14; 2026-12-17: mana symbols, a multicoloured card in each of its colours): the Drafts tab starts
    // with Picks by colour: each colour's share of alex's drafted cards and how many of its own went to Main, added up over the submitted
    // decks; the kept drafts follow
    @Test fun draftsTabStartsWithPicksByColour() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(drafts)
        history.draftDecks = listOf(
            PodDeckColours("pod-1", DraftMode.BOOSTER, "2026-11-25T22:00:00Z", listOf(alex.accountId, riley.accountId),
                listOf(11, 0, 0, 9, 0, 4), listOf(3, 5, 3, 3, 2, 2), 38),
            PodDeckColours("pod-4", DraftMode.BOOSTER, "2026-10-30T20:00:00Z", listOf(morgan.accountId, alex.accountId),
                listOf(0, 11, 9, 0, 0, 5), listOf(2, 3, 3, 1, 5, 2), 37))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-colours").assertIsDisplayed()
        compose.onNodeWithTag("stats-draft-colour-White").assertTextContains("21%").assertTextContains("69%")
        compose.onNodeWithTag("stats-draft-colour-Colourless").assertTextContains("17%").assertTextContains("69%")
        compose.onNodeWithContentDescription("White: 21% of picks, 69% to Main").assertIsDisplayed()
        compose.onNodeWithText("Friday night draft").assertIsDisplayed()
        captureShot("$SCREENSHOTS/stats/drafts-colours.png", "Stats' Drafts tab with All chosen starts with Picks by colour " +
            "from alex's two submitted pod decks: each colour by its mana symbol, then colourless, with its share of the drafted cards (a " +
            "multicoloured card in each of its colours) and how many of its own went to Main.")
    }

    // LOB-280: with an opponent chosen only the drafts they were in (choice)
    @Test fun anOpponentChipFiltersTheDrafts() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(drafts)
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-chip-${riley.accountId}").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Friday night draft").assertIsDisplayed()
        compose.onNodeWithText("Solo practice").assertDoesNotExist()
        compose.onNodeWithText("Cube club").assertDoesNotExist()
        captureShot("$SCREENSHOTS/stats/drafts-opponent.png", "The Drafts tab after tapping riley's chip: only the draft riley " +
            "was in is left (choice: the opponent chips filter the drafts too, by who was seated).")
    }

    // LOB-280: no kept draft yet says so
    @Test fun noDraftsSaysSo() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(emptyList())
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithText("No drafts yet. Drafts with card ratings show here once your own draft is done.").assertIsDisplayed()
    }

    // LOB-281, DRF-315, DRF-316, DRF-317, DRF-210 (owner, 2026-11-26): tapping a kept draft opens its draft history as the pod
    // showed it, with the seating, the card ratings, By rating and the packs chip, though the pod is gone; Close returns to the list
    @Test fun aKeptDraftOpensItsDraftHistory() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(drafts)
        history.draftRecords = mapOf("d1" to HistoryList(friday))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-d1").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("pod-history-dialog").assertIsDisplayed()
        compose.onNodeWithTag("pod-ratings-citation").assertTextEquals("Ratings: 17Lands")
        compose.onNodeWithTag("pod-history-0-c8-rating", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-history-0-c13-rating", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("pod-history-by-rating").assertIsDisplayed()
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("All packs")
        compose.onNodeWithTag("pod-history-seat-round").assertTextEquals("Round 1 · passed to riley · clockwise")
        captureShot("$SCREENSHOTS/stats/draft-history.png", "Tapping Friday night draft in Stats' Drafts tab opens its draft " +
            "history, the pod's own dialog: the seat ring of alex, riley and Bot 1, every pick of round 1 with alex's keep green " +
            "and each rated card's win rate chip, the citation at the top, By rating and All packs under the title.")
        // The packs chip works as in the pod's dialog
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pack 1 · Pick 4").assertExists()
        compose.onNodeWithText("Pack 1 · Pick 1").assertDoesNotExist()
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.onNode(hasContentDescription("Close draft history")).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-history-dialog").assertDoesNotExist()
        compose.onNodeWithTag("stats-draft-d1").assertIsDisplayed()
    }

    // LOB-281, DRF-211, SYS-211: a kept draft's history shows the loading spinner until it comes, and a failure offers Retry, as the pod's dialog does
    @Test fun aKeptDraftLoadsAndOffersRetryOnAFailure() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(drafts)
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        // Opening it reads it (the fixtures' worker runs nothing, so it stays on its way)
        compose.onNodeWithTag("stats-draft-d2").performClick()
        compose.waitForIdle()
        kotlin.test.assertEquals(true, history.draftRecords["d2"]?.loading)
        compose.onNodeWithTag(LOADING_SPINNER_TAG).assertIsDisplayed()
        compose.runOnIdle { history.draftRecords = mapOf("d2" to HistoryList(failed = true)) }
        compose.onNodeWithText("Couldn't load the draft history").assertIsDisplayed()
        compose.onNodeWithTag("pod-history-retry").assertIsDisplayed()
    }

    /** A Rotisserie of Test Set alex drafted with riley and Bot 1, as the server kept it: every take, oldest first. */
    private val rotisserie = DraftRecordSummary("d5", "pod-5", "Rotisserie night", testSet, DraftSettings.rotisserie().copy(cardsPerPlayer = 4),
        "2026-11-27T19:00:00Z", listOf(riley, alex, PodBots.identity(1)))
    private val rotisserieRecord = DraftRecord(rotisserie, PodDraftHistory(emptyList(), definitions,
        seating = listOf(riley.accountId, alex.accountId, PodBots.id(1))), listOf(
            DraftRecordTake(riley.accountId, copies(0)), DraftRecordTake(alex.accountId, copies(3)), DraftRecordTake(PodBots.id(1), copies(6)),
            DraftRecordTake(PodBots.id(1), copies(8)), DraftRecordTake(alex.accountId, copies(10)), DraftRecordTake(riley.accountId, copies(4)),
            DraftRecordTake(riley.accountId, copies(12)), DraftRecordTake(alex.accountId, copies(9)), DraftRecordTake(PodBots.id(1), copies(1)),
            DraftRecordTake(PodBots.id(1), copies(11)), DraftRecordTake(alex.accountId, copies(5)), DraftRecordTake(riley.accountId, copies(7))),
        // DRF-338: alex's picks 2, 5, 8 and 11, and the whole pool
        review = listOf(1, 4, 7, 10).map { before -> DraftReviewPick.Rotisserie(before + 1, copies(listOf(3, 10, 9, 5)[before / 3]).single(), before) },
        pool = copies(*IntArray(14) { it }))

    // LOB-281, DRF-160, DRF-315, DRF-316, DRF-317 (owner, 2026-11-27): a kept Rotisserie draft opens in its Picks: a chip per
    // opponent and their picks newest first with each rated card's win rate, the citation, and By rating in the title row (after
    // "Your picks", DRF-333, owner, 2026-11-30)
    @Test fun aKeptRotisserieDraftOpensItsPicks() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(listOf(rotisserie) + drafts)
        history.draftRecords = mapOf("d5" to HistoryList(rotisserieRecord))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-d5").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Picks").assertIsDisplayed()
        compose.onNodeWithTag("pod-history-dialog").assertDoesNotExist()
        compose.onNodeWithText("riley (4)").assertIsDisplayed()
        compose.onNodeWithText("Bot 1 (4)").assertIsDisplayed()
        compose.onNodeWithTag("pod-your-picks").assertIsSelected()
        compose.onNodeWithText("riley (4)").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-ratings-citation", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-picks-c7-rating", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-picks-c12-rating", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("pod-history-by-rating").assertIsDisplayed()
        captureShot("$SCREENSHOTS/stats/draft-picks.png", "Tapping Rotisserie night in Stats' Drafts tab opens its Picks, the pod's " +
            "own dialog with Your picks first; after tapping riley's chip, riley's four picks newest first with each rated card's win rate chip (Brass Courier has none), " +
            "the citation above them and By rating in the title row.")
        compose.onNodeWithText("Bot 1 (4)").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-picks-c11", useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("Close picks")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Picks").assertDoesNotExist()
        compose.onNodeWithTag("stats-draft-d5").assertIsDisplayed()
    }

    /** One of the kept drafts below opened into its "Your picks" (DRF-333). */
    private fun openYourPicks(record: DraftRecord) {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(listOf(record.summary) + drafts)
        history.draftRecords = mapOf(record.summary.id to HistoryList(record))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-${record.summary.id}").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("pod-your-picks").assertIsSelected()
        compose.onNodeWithTag("pod-ratings-citation", useUnmergedTree = true).assertExists()
    }
    private fun kept(id: String, name: String, settings: DraftSettings, review: List<DraftReviewPick>, takes: List<DraftRecordTake>,
        players: List<AccountIdentity> = listOf(alex, riley), pool: List<DraftCopy> = emptyList()) = DraftRecord(
        DraftRecordSummary(id, "pod-$id", name, testSet, settings, "2026-11-30T19:00:00Z", players),
        PodDraftHistory(emptyList(), definitions, seating = players.map { it.accountId }), takes, review, pool)
    /** A copy of card [n] as its own copy [copy]. */
    private fun card(n: Int, copy: String) = DraftCopy("$copy-$n", "def-$n")

    // DRF-333, DRF-334 (owner, 2026-11-30): a kept Grid opens on "Your picks": each grid as it was when alex picked, riley's earlier
    // column with riley's band and avatar, alex's row with alex's, every card's rating chip, no arrows or line totals
    @Test fun aKeptGridShowsEachGridAsItWasAtYourPick() {
        val grid2 = listOf(9, 10, 11, 12, 13, 0, 1, 2, 3).map { card(it, "g2") }
        val grid1 = (0..8).map { card(it, "g1") }
        val rileyColumn = GridPublicPickLog(riley.accountId, "grid-2", GridLine(GridLineType.COLUMN, 0), listOf(grid2[0], grid2[3], grid2[6]), emptyList())
        val alexRow = GridPublicPickLog(alex.accountId, "grid-2", GridLine(GridLineType.ROW, 0), listOf(grid2[1], grid2[2]), emptyList())
        val alexFirst = GridPublicPickLog(alex.accountId, "grid-1", GridLine(GridLineType.ROW, 1), grid1.slice(3..5), emptyList())
        val record = kept("d6", "Grid club", DraftSettings.grid().copy(grids = 6), listOf(
            DraftReviewPick.Grid(2, grid2.mapIndexed { position, copy ->
                GridPublicSlot(copy, when (position) { 0, 3, 6 -> riley.accountId; 1, 2 -> alex.accountId; else -> null })
            }, listOf(rileyColumn, alexRow)),
            DraftReviewPick.Grid(1, grid1.mapIndexed { position, copy -> GridPublicSlot(copy, alex.accountId.takeIf { position in 3..5 }) },
                listOf(alexFirst))),
            listOf(rileyColumn, alexRow, alexFirst).map { DraftRecordTake(it.player, it.kept) })
        openYourPicks(record)
        compose.onNodeWithTag("pod-your-picks-header-0").assertTextEquals("Grid 2/6 · Your pick")
        compose.onNodeWithTag("pod-your-picks-0-grid-slot-0", useUnmergedTree = true)
            .assert(hasContentDescription("picked by riley", substring = true))
        compose.onNodeWithTag("pod-your-picks-0-grid-slot-1", useUnmergedTree = true)
            .assert(hasContentDescription("picked by alex", substring = true))
        compose.onNodeWithTag("pod-your-picks-0-grid-slot-5", useUnmergedTree = true)
            .assert(hasContentDescription("rated ", substring = true))
        captureShot("$SCREENSHOTS/stats/your-picks-grid.png", "Tapping Grid club in Stats' Drafts tab opens its Picks on Your picks " +
            "(choice: a Your picks chip with alex's avatar first in the chip row, chosen on opening): Grid 2 as it was when alex picked, " +
            "riley's earlier column with riley's band and avatar, alex's row with alex's, each rated card's win rate chip; no arrows " +
            "or line totals.")
    }

    // DRF-333, DRF-335: a kept Rochester opens on "Your picks": each pick's pack as it was at alex's turn, the card taken marked
    @Test fun aKeptRochesterShowsThePackAtYourTurn() {
        val record = kept("d7", "Rochester club", DraftSettings.rochester(), listOf(
            DraftReviewPick.Rochester(1, 1, copies(0, 2, 3, 5, 7, 9, 11, 13), "c3"),
            DraftReviewPick.Rochester(2, 2, copies(1, 4, 6, 8, 12), "c8")),
            listOf(DraftRecordTake(alex.accountId, copies(3)), DraftRecordTake(riley.accountId, copies(10)), DraftRecordTake(alex.accountId, copies(8))))
        openYourPicks(record)
        compose.onNodeWithTag("pod-your-picks-header-0").assertTextEquals("Pack 1 · Pick 1")
        compose.onNodeWithTag("pod-your-picks-header-1").assertTextEquals("Pack 2 · Pick 2")
        compose.onNodeWithTag("pod-your-picks-0-c3", useUnmergedTree = true).assert(hasContentDescription("kept", substring = true))
        captureShot("$SCREENSHOTS/stats/your-picks-rochester.png", "A kept Rochester draft opened from Stats on Your picks: each " +
            "pick's pack as it was at alex's turn, sorted like Build columns, the card alex took green with ✓, each rated card's chip.")
    }

    // DRF-333, DRF-336: a kept Winchester opens on "Your picks": every pile at alex's pick, the one taken marked
    @Test fun aKeptWinchesterShowsEveryPileAtYourPick() {
        val record = kept("d8", "Winchester club", DraftSettings.winchester(), listOf(
            DraftReviewPick.Winchester(1, 0, listOf(DraftReviewPile(0, copies(0)), DraftReviewPile(1, copies(1, 2)),
                DraftReviewPile(2, copies(3)), DraftReviewPile(3, copies(4, 5, 6), taken = true))),
            DraftReviewPick.Winchester(2, 0, listOf(DraftReviewPile(0, copies(0, 7)), DraftReviewPile(1, copies(1, 2, 8), taken = true),
                DraftReviewPile(2, copies(3, 9)), DraftReviewPile(3, copies(10))))),
            listOf(DraftRecordTake(alex.accountId, copies(4, 5, 6)), DraftRecordTake(riley.accountId, copies(11, 12)),
                DraftRecordTake(alex.accountId, copies(1, 2, 8))))
        openYourPicks(record)
        compose.onNodeWithTag("pod-your-picks-header-0").assertTextEquals("Pick 1")
        compose.onNodeWithTag("pod-your-picks-0-pile-3", useUnmergedTree = true).assertTextEquals("Pile 4 · 3 cards · taken")
        captureShot("$SCREENSHOTS/stats/your-picks-winchester.png", "A kept Winchester draft opened from Stats on Your picks: " +
            "every face-up pile at alex's pick, each under its name and card count, the pile alex took marked \"taken\" with its " +
            "cards green with ✓.")
    }

    // DRF-333, DRF-337: a kept Winston opens on "Your picks": the piles alex looked at in each turn, passed or taken, or the card
    // drawn from the stack after passing them all
    @Test fun aKeptWinstonShowsThePilesYouLookedAt() {
        val record = kept("d9", "Winston club", DraftSettings.winston(), listOf(
            DraftReviewPick.Winston(1, 0, listOf(DraftReviewPile(0, copies(0, 1)), DraftReviewPile(1, copies(2)),
                DraftReviewPile(2, copies(3, 4), taken = true))),
            DraftReviewPick.Winston(2, 0, listOf(DraftReviewPile(0, copies(0, 1, 5)), DraftReviewPile(1, copies(2, 6)),
                DraftReviewPile(2, copies(7))), drawn = copies(13).single())),
            listOf(DraftRecordTake(alex.accountId, copies(3, 4)), DraftRecordTake(riley.accountId, listOf(null, null)),
                DraftRecordTake(alex.accountId, copies(13))))
        openYourPicks(record)
        compose.onNodeWithTag("pod-your-picks-0-pile-0", useUnmergedTree = true).assertTextEquals("Pile 1 · passed")
        compose.onNodeWithTag("pod-your-picks-0-pile-2", useUnmergedTree = true).assertTextEquals("Pile 3 · taken")
        captureShot("$SCREENSHOTS/stats/your-picks-winston.png", "A kept Winston draft opened from Stats on Your picks: the piles " +
            "alex looked at in each turn, in order, \"Pile 1 · passed\" and \"Pile 3 · taken\" with the taken pile's cards green " +
            "with ✓, and below a turn where alex passed every pile and took the top of the stack.")
    }

    // DRF-333, DRF-338: a kept Rotisserie opens on "Your picks": each pick with its rank among the cards free then and the best
    // rated of them, alex's pick marked among them
    @Test fun aKeptRotisserieShowsTheBestCardsFreeAtYourPick() {
        openYourPicks(rotisserieRecord)
        compose.onNodeWithTag("pod-your-picks-header-0").assertTextContains("Pick 2 · ", substring = true)
        compose.onNodeWithTag("pod-your-picks-0-c3", useUnmergedTree = true).assert(hasContentDescription("kept", substring = true))
        captureShot("$SCREENSHOTS/stats/your-picks-rotisserie.png", "A kept Rotisserie draft opened from Stats on Your picks: each " +
            "of alex's picks with its rank among the cards still free then (\"Pick 2 · Best available\", \"Pick 5 · 8th best available\"), the best rated of " +
            "those cards best first with their chips, alex's pick green with ✓ among them (choice: \"Best available\" for the top card).")
    }

    // LOB-281, SYS-211: a kept Picks draft shows the loading spinner until it comes, and a failure offers Retry
    @Test fun aKeptPicksDraftLoadsAndOffersRetryOnAFailure() {
        history.stats = HistoryList(records)
        history.drafts = HistoryList(listOf(rotisserie))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-d5").performClick()
        compose.waitForIdle()
        kotlin.test.assertEquals(true, history.draftRecords["d5"]?.loading)
        compose.onNodeWithTag(LOADING_SPINNER_TAG).assertIsDisplayed()
        compose.runOnIdle { history.draftRecords = mapOf("d5" to HistoryList(failed = true)) }
        compose.onNodeWithText("Couldn't load the picks").assertIsDisplayed()
        compose.onNodeWithTag("pod-picks-retry").assertIsDisplayed()
    }

    // LOB-281 (owner, 2026-11-30: "is there a reason not to just display a loader whilst waiting for them? i.e. not even show
    // the picks at all before"): with the draft read but its card ratings still on their way the dialog shows only the spinner (SYS-211),
    // then the whole list at once with the ratings
    @Test fun aKeptDraftWaitsForItsCardRatings() {
        val waiting = mutableListOf<Runnable>()
        filters = PodCardFilters(worker = { waiting += it }, readRatings = { code -> if (code == "TST") table else emptyMap() })
        history.stats = HistoryList(records)
        history.drafts = HistoryList(listOf(rotisserie) + drafts)
        history.draftRecords = mapOf("d5" to HistoryList(rotisserieRecord))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-d5").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(LOADING_SPINNER_TAG).assertIsDisplayed()
        compose.onNodeWithTag("pod-your-picks").assertDoesNotExist()
        compose.onNodeWithText("riley (4)").assertDoesNotExist()
        captureShot("$SCREENSHOTS/stats/draft-loading-ratings.png", "Tapping Rotisserie night in Stats' Drafts tab while its card " +
            "ratings are still being read on the phone: the Picks dialog shows only the animated loading spinner (owner, 2026-12-01: a spinner, not " +
            "static text), no picks yet, though the draft itself is read.")
        compose.runOnIdle { waiting.toList().also { waiting.clear() }.forEach(Runnable::run) }
        compose.waitForIdle()
        compose.onNodeWithTag("pod-your-picks").assertIsSelected()
        compose.onNodeWithTag("pod-ratings-citation", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-your-picks-header-0").assertTextContains("Pick 2 · Best available")
    }

    // LOB-281 (owner, 2026-11-30): without card ratings on the phone (card records not installed yet, or the read failed) the
    // dialog says so with Retry, the Picks and the draft history alike; Retry reads them again
    @Test fun aKeptDraftWithoutCardRatingsOffersRetry() {
        var ratings = emptyMap<String, Int>()
        filters = PodCardFilters(readRatings = { ratings })
        history.stats = HistoryList(records)
        history.drafts = HistoryList(listOf(rotisserie) + drafts)
        history.draftRecords = mapOf("d5" to HistoryList(rotisserieRecord), "d1" to HistoryList(friday))
        history.choice = StatsChoice(tab = StatsTab.Drafts)
        show()
        compose.onNodeWithTag("stats-draft-d1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Couldn't load the card ratings").assertIsDisplayed()
        compose.onNodeWithTag("pod-history-retry").assertIsDisplayed()
        compose.onNodeWithText("Pack 1 · Pick 1").assertDoesNotExist()
        compose.onNode(hasContentDescription("Close draft history")).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("stats-draft-d5").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Couldn't load the card ratings").assertIsDisplayed()
        compose.onNodeWithTag("pod-your-picks").assertDoesNotExist()
        captureShot("$SCREENSHOTS/stats/draft-ratings-failed.png", "Tapping Rotisserie night in Stats' Drafts tab on a phone whose " +
            "card records have no ratings yet: the Picks dialog says it couldn't load the card ratings, with Retry " +
            "(choice: the words \"Couldn't load the card ratings\").")
        ratings = table
        compose.onNodeWithTag("pod-picks-retry").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-your-picks").assertIsSelected()
        compose.onNodeWithTag("pod-ratings-citation", useUnmergedTree = true).assertExists()
    }

    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("test tag starts with $prefix") { node ->
        node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }
}
