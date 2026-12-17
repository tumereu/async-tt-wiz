package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.protocol.*
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Stats' Drafts tab (owner, 2026-11-26: "deleting a pod should not take away a player's opportunity to learn"). */
class StatsDraftsTest : E2e() {
    // LOB-279, LOB-280, LOB-281, LOB-182, DRF-315, DRF-209: Alice drafts Test Set with a bot to its end and deletes the pod; Stats'
    // Drafts tab still lists the draft, and tapping it opens its draft history with the card ratings, By rating and the packs chip
    @Test fun aDeletedPodsDraftOpensFromStats() {
        launchPlayers(aliceCatalog = true)
        waitUntil("Alice's card records installed") { alice.catalog!!.state.ready }
        val name = "E2E kept draft ${UUID.randomUUID().toString().take(6)}"
        val pod = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api ->
                api.create(alice.account.token, CreatePod(UUID.randomUUID().toString(), name, setCode = "TST",
                    settings = DraftSettings(packsPerPlayer = 2, cardsPerPack = 4, bots = 1))).id
            }
        }
        ServerSetup.startPod(alice.account, pod)
        ServerSetup.pickUntil(listOf(alice.account), pod) { ServerSetup.pod(alice.account, pod).phase != PodPhase.DRAFTING }
        val picks = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api -> api.history(alice.account.token, pod).picks }
        }
        runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api -> api.destroy(alice.account.token, pod, PodRequest(UUID.randomUUID().toString())) }
        }
        assertEquals(0, E2eStack.query("select count(*) from pod where id = '$pod'").single().toInt(), "the pod is gone")

        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-STATS")) }
        alice.tagged("menu-STATS").performClick()
        waitUntil("Alice's Stats") { alice.shows(hasTestTag("stats-drafts-tab")) }
        alice.tagged("stats-drafts-tab").performClick()
        waitUntil("the deleted pod's draft in Drafts") { alice.showsText(name) && alice.showsText("Test Set · ", substring = true) }
        val kept = alice.lobby.history.drafts.value!!.single { it.podName == name }
        assertEquals(pod, kept.podId)
        alice.tagged("stats-draft-${kept.id}").performClick()
        waitUntil("its draft history with the ratings") {
            alice.shows(hasTestTag("pod-history-dialog")) && alice.lobby.history.draftRecords[kept.id]?.value != null &&
                alice.shows(hasTestTag("pod-ratings-citation")) && alice.shows(hasTestTag("pod-history-by-rating")) &&
                alice.showsText("Pack 1 · Pick 1")
        }
        assertEquals(picks, alice.lobby.history.draftRecords.getValue(kept.id).value!!.history.picks, "what the pod's history showed")
        // A rated card's chip, as in the pod's own dialog
        waitUntil("a rated card's win rate") { alice.shows(hasContentDescription("rated ", substring = true)) }
        // The packs chip goes round: All packs, then Returning
        assertTrue(alice.shows(hasTestTag("pod-history-returning") and hasAnyDescendant(hasText("All packs"))), alice.screen())
        alice.tagged("pod-history-returning").performClick()
        waitUntil("Returning") { alice.shows(hasTestTag("pod-history-returning") and hasAnyDescendant(hasText("Returning")) and isSelected()) }
        alice.tagged("pod-history-returning").performClick()
        waitUntil("New") { alice.shows(hasTestTag("pod-history-returning") and hasAnyDescendant(hasText("New")) and isSelected()) }
        alice.tagged("pod-history-returning").performClick()
        waitUntil("All packs again") { alice.shows(hasTestTag("pod-history-returning") and hasAnyDescendant(hasText("All packs"))) }
        alice.node(hasContentDescription("Close draft history")).performClick()
        waitUntil("back at the Drafts tab") { !alice.shows(hasTestTag("pod-history-dialog")) && alice.showsText(name) }
    }

    // LOB-286, LOB-287, LOB-288 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): Alice drafts a cube of
    // Red Blue ({R}{U}) with a bot, submits her deck and deletes the pod; Stats' Drafts tab starts with Picks by colour, counting her
    // whole pool of that deck, every card in both Red and Blue
    @Test fun aSubmittedDeckShowsInPicksByColour() {
        launchPlayers()
        val name = "E2E colours ${UUID.randomUUID().toString().take(6)}"
        val pod = ServerSetup.setupPod(alice.account, name, listOf(TestCards.redBlue),
            DraftSettings(packsPerPlayer = 2, cardsPerPack = 3, bots = 1))
        ServerSetup.startPod(alice.account, pod)
        ServerSetup.pickUntil(listOf(alice.account), pod) { ServerSetup.pod(alice.account, pod).phase != PodPhase.DRAFTING }
        val pool = ServerSetup.pod(alice.account, pod).draft!!.pool.size
        runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api ->
                val attempt = api.detail(alice.account.token, pod).draftAttemptId!!
                api.basics(alice.account.token, pod, SetPodBasics(UUID.randomUUID().toString(), attempt, PodDeckBasics(plains = 40)))
            }
        }
        ServerSetup.submitPodDeck(alice.account, pod)
        runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api -> api.destroy(alice.account.token, pod, PodRequest(UUID.randomUUID().toString())) }
        }

        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-STATS")) }
        alice.tagged("menu-STATS").performClick()
        waitUntil("Alice's Stats") { alice.shows(hasTestTag("stats-drafts-tab")) }
        alice.tagged("stats-drafts-tab").performClick()
        waitUntil("Picks by colour with the deleted pod's deck") {
            alice.lobby.history.draftDecks.any { it.podId == pod } && alice.shows(hasTestTag("stats-draft-colours")) &&
                alice.shows(hasTestTag("stats-draft-colour-Colourless")) && alice.showsText("Picks by colour")
        }
        val deck = alice.lobby.history.draftDecks.single { it.podId == pod }
        assertEquals(DraftMode.BOOSTER, deck.mode)
        assertEquals(listOf(alice.account.id), deck.members)
        assertEquals(pool, deck.cards, "her whole pool")
        assertEquals(listOf(0, pool, 0, pool, 0, 0), deck.main, "every drafted card in Main, in Blue and in Red")
        assertEquals(listOf(0, 0, 0, 0, 0, 0), deck.side)
        // Each of its colours shows every pick, all of them in Main; no other colour any
        for (colour in listOf("Blue", "Red")) assertTrue(alice.shows(hasTestTag("stats-draft-colour-$colour") and
            hasContentDescription("$colour: 100% of picks, 100% to Main")), alice.screen())
        assertTrue(alice.shows(hasTestTag("stats-draft-colour-Green") and hasContentDescription("Green: 0% of picks, — to Main")), alice.screen())
    }

    // LOB-279, LOB-281, DRF-160, DRF-315, DRF-316 (owner, 2026-11-27): Alice drafts a Test Set Rotisserie with a bot to its end and
    // deletes the pod; Stats' Drafts tab lists it too, and tapping it opens its Picks: the bot's chip and picks as the pod's Picks
    // showed them, with the card ratings and By rating (DRF-333, owner, 2026-11-30: after "Your picks", which opens first)
    @Test fun aDeletedRotisseriePodsPicksOpenFromStats() {
        launchPlayers(aliceCatalog = true)
        waitUntil("Alice's card records installed") { alice.catalog!!.state.ready }
        val name = "E2E kept rotisserie ${UUID.randomUUID().toString().take(6)}"
        val pod = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api ->
                api.create(alice.account.token, CreatePod(UUID.randomUUID().toString(), name, mode = DraftMode.ROTISSERIE, setCode = "TST",
                    settings = DraftSettings.rotisserie().copy(cardsPerPlayer = 5, bots = 1))).id
            }
        }
        ServerSetup.startPod(alice.account, pod)
        val picks = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api ->
                // Alice takes the first card left at each of her turns; the bot moves on the server at once (DRF-298)
                var detail = api.detail(alice.account.token, pod)
                while (detail.phase == PodPhase.DRAFTING) {
                    val limited = detail.limited!!
                    api.turn(alice.account.token, pod, PodTurn(UUID.randomUUID().toString(), detail.draftAttemptId!!, LimitedAction.TAKE_CARD,
                        limited.turn, card = limited.board.first { it.pickedBy == null }.copy.id))
                    detail = api.detail(alice.account.token, pod)
                }
                api.detail(alice.account.token, pod).limited!!.picks
            }
        }
        val bots = picks.filter { it.player == PodBots.id(1) }.asReversed().flatMap { it.cards }
        assertEquals(5, bots.size, "the bot's five picks")
        runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api -> api.destroy(alice.account.token, pod, PodRequest(UUID.randomUUID().toString())) }
        }

        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-STATS")) }
        alice.tagged("menu-STATS").performClick()
        waitUntil("Alice's Stats") { alice.shows(hasTestTag("stats-drafts-tab")) }
        alice.tagged("stats-drafts-tab").performClick()
        waitUntil("the deleted Rotisserie in Drafts") { alice.showsText(name) }
        val kept = alice.lobby.history.drafts.value!!.single { it.podName == name }
        alice.tagged("stats-draft-${kept.id}").performClick()
        // LOB-281 (owner, 2026-11-30): "Loading…" until the ratings are read too, never the picks without them
        var picksWithoutRatings = false
        waitUntil("its Picks with the ratings") {
            if (alice.shows(hasTestTag("pod-your-picks")) && !alice.shows(hasTestTag("pod-ratings-citation"))) picksWithoutRatings = true
            alice.lobby.history.draftRecords[kept.id]?.value != null && alice.showsText("Picks") && alice.showsText("Bot 1 (5)") &&
                alice.shows(hasTestTag("pod-ratings-citation")) && alice.shows(hasTestTag("pod-history-by-rating")) &&
                alice.shows(hasTestTag("pod-your-picks") and isSelected())
        }
        assertTrue(!picksWithoutRatings, "the picks showed before their card ratings")
        // DRF-333, DRF-338: "Your picks" first: her first pick and the best cards free then
        waitUntil("her first pick") { alice.shows(hasTestTag("pod-your-picks-header-0")) }
        alice.node(hasText("Bot 1 (5)")).performClick()
        waitUntil("the bot's picks") { alice.shows(hasTestTag("pod-picks-${bots.first()!!.id}")) }
        assertTrue(!alice.shows(hasTestTag("pod-history-dialog")), "its Picks, not a draft history")
        // A rated card's chip, as in the pod's own Picks ("58.0%")
        waitUntil("a rated card's win rate") { alice.shows(hasText("%", substring = true)) }
        alice.node(hasContentDescription("Close picks")).performClick()
        waitUntil("back at the Drafts tab") { !alice.showsText("Bot 1 (5)") && alice.showsText(name) }
    }

    // DRF-333, DRF-334, LOB-281 (owner, 2026-11-30: "you need to see the whole grid as it was when you were picking with
    // ratings"): Alice drafts a Test Set Grid with a bot to its end; in Stats' Drafts its Picks open on "Your picks", each grid
    // as it was when she picked: her line with her, a line the bot took before her with the bot, the bot's later line untaken,
    // and the cards' ratings
    @Test fun aKeptGridShowsEachBoardAsItWasAtYourPick() {
        launchPlayers(aliceCatalog = true)
        waitUntil("Alice's card records installed") { alice.catalog!!.state.ready }
        val name = "E2E kept grid ${UUID.randomUUID().toString().take(6)}"
        val pod = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { api ->
                api.create(alice.account.token, CreatePod(UUID.randomUUID().toString(), name, mode = DraftMode.GRID, setCode = "TST",
                    settings = DraftSettings.grid().copy(grids = 2, bots = 1))).id
            }
        }
        ServerSetup.startPod(alice.account, pod)
        // Alice takes the first row with a card at each of her picks; the bot moves on the server at once (DRF-298)
        var moves = 0
        while (ServerSetup.pod(alice.account, pod).phase == PodPhase.DRAFTING) {
            check(moves++ < 10) { "the draft didn't end" }
            ServerSetup.gridPick(alice.account, pod)
        }
        val log = ServerSetup.pod(alice.account, pod).grid!!.publicView.log.filter { it.line != null }
        val me = alice.account.identity
        val mine = log.filter { it.player == me.accountId }
        assertEquals(2, mine.size, "one pick of each grid")

        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-STATS")) }
        alice.tagged("menu-STATS").performClick()
        waitUntil("Alice's Stats") { alice.shows(hasTestTag("stats-drafts-tab")) }
        alice.tagged("stats-drafts-tab").performClick()
        waitUntil("the Grid in Drafts") { alice.showsText(name) }
        val kept = alice.lobby.history.drafts.value!!.single { it.podName == name }
        alice.tagged("stats-draft-${kept.id}").performClick()
        waitUntil("its Your picks") {
            alice.lobby.history.draftRecords[kept.id]?.value != null && alice.shows(hasTestTag("pod-your-picks") and isSelected()) &&
                alice.shows(hasTestTag("pod-ratings-citation"))
        }
        for ((index, pick) in mine.withIndex()) {
            val grid = alice.lobby.history.draftRecords.getValue(kept.id).value!!.review[index] as DraftReviewPick.Grid
            val tag = "pod-your-picks-$index-grid"
            alice.tagged("pod-your-picks-cards").performScrollToNode(hasTestTag("$tag-slot-8"))
            waitUntil("pick ${index + 1}'s header") { alice.showsText("Grid ${grid.number}/2 · Your pick") }
            // The picks on this grid up to hers, as the pod's log has them
            val before = log.takeWhile { it != pick }.filter { it.gridId == pick.gridId }
            val after = log.dropWhile { it != pick }.drop(1).filter { it.gridId == pick.gridId }
            for (position in 0..8) {
                // Where lines cross the card went to the earlier pick
                val picker = (before + pick).firstOrNull { position in it.line!!.positions() }?.player
                val slot = hasTestTag("$tag-slot-$position")
                if (picker != null) {
                    val who = if (picker == me.accountId) me.username else "Bot 1"
                    waitUntil("slot $position picked by $who") { alice.shows(slot and hasContentDescription("picked by $who", substring = true)) }
                } else assertTrue(!alice.shows(slot and hasContentDescription("picked by", substring = true)),
                    "slot $position untaken at her pick (later: ${after.map { it.player to it.line }}): ${alice.screen()}")
            }
        }
        // DRF-334, DRF-315: the cards' ratings on the board
        waitUntil("a rated card's win rate") { alice.shows(hasContentDescription("rated ", substring = true)) }
        alice.node(hasContentDescription("Close picks")).performClick()
        waitUntil("back at the Drafts tab") { !alice.shows(hasTestTag("pod-your-picks")) && alice.showsText(name) }
    }
}
