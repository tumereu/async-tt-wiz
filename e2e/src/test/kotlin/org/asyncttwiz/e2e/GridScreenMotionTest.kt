package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.protocol.*
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Grid screen's grids (owner playtest, 2026-11-29): "grids waiting for my opponent render larger" and "when you pick the
 * final grid pick that's queued for you, it doesn't fade/slide animate prettily". All grids take the same space, and they
 * slide and fade instead of appearing or disappearing at once.
 */
class GridScreenMotionTest : E2e() {
    // DRF-325, DRF-295, DRF-327, DRF-328: a Grid pod for Alice and Bob, one grid each to start. Alice sees her grid and Bob's waiting
    // grid with cards of one size; she picks her grid, her last queued one: the waiting text shows and both grids stay; Bob
    // picks his grid, which comes to Alice as her pick with its cards still the same size
    @Test fun aWaitingGridKeepsItsSizeWhenItBecomesYourPick() {
        launchPlayers()
        val name = "E2E Grid motion ${UUID.randomUUID().toString().take(6)}"
        val pod = ServerSetup.draftingPod(alice.account, bob.account, name,
            cards = listOf(TestCards.mountain, TestCards.cub, TestCards.spark, TestCards.herald), settings = DraftSettings.grid().copy(grids = 2, gridsOpenAtOnce = 2))
        fun grid() = ServerSetup.pod(alice.account, pod).grid!!
        val start = grid()
        val mine = start.publicView.grids.single { it.id == start.mine.headGridId && it.currentPlayer == alice.account.id }
        val bobs = start.publicView.grids.single { it.id != mine.id }
        assertEquals(bob.account.id, bobs.currentPlayer, "the other grid waits for Bob")
        alice.auth.navigate(ShellDestination.PODS)
        alice.pods.open(pod)
        waitUntil("Alice's grid and Bob's waiting one") {
            alice.shows(hasContentDescription("Select row 1") and isEnabled()) && alice.shows(hasTestTag("pod-grid-${bobs.id}-slot-4"))
        }
        // The card's laid-out size (a grid below the screen's edge has no bounds on screen)
        fun card(grid: String) = alice.tagged("pod-grid-$grid-slot-4").fetchSemanticsNode().size.let { androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
        val waiting = card(bobs.id)
        assertEquals(card(mine.id).width, waiting.width, 0.5f, "a waiting grid's cards are as large as your pick's")
        assertEquals(card(mine.id).height, waiting.height, 0.5f)

        // Alice takes row 1 of her grid, the last one queued for her: the waiting text, and both grids still there
        alice.node(hasContentDescription("Select row 1")).performClick()
        waitUntil("row 1 chosen") { alice.shows(hasTestTag("pod-grid-confirm") and isEnabled()) }
        alice.tagged("pod-grid-confirm").performClick()
        waitUntil("Alice's pick on the server") { grid().mine.pool.size == 3 }
        waitUntil("the waiting text with both grids") {
            alice.shows(hasTestTag("pod-waiting")) && alice.shows(hasText("Waiting for ${bob.name} · Grid ${mine.number}/2")) &&
                alice.shows(hasText("Waiting for ${bob.name} · Grid ${bobs.number}/2"))
        }
        assertTrue(!alice.shows(hasContentDescription("Select row 1")), "no grid to pick from: ${alice.screen()}")
        assertTrue(alice.shows(hasTestTag("pod-grid-${mine.id}-slot-0")) && alice.shows(hasTestTag("pod-grid-${bobs.id}-slot-0")),
            "no grid lost: ${alice.screen()}")

        // Bob picks row 1 of his grid: it comes to Alice as her pick, its cards the size they had while it waited for him
        ServerSetup.gridPick(bob.account, pod)
        alice.pods.refresh()
        waitUntil("Bob's grid now Alice's pick") {
            alice.shows(hasText("Your pick · Grid ${bobs.number}/2")) && alice.shows(hasContentDescription("Select row 2") and isEnabled()) &&
                !alice.shows(hasTestTag("pod-waiting"))
        }
        val picking = card(bobs.id)
        assertEquals(waiting.width, picking.width, 0.5f, "the grid's cards keep their size when it becomes your pick")
        assertEquals(waiting.height, picking.height, 0.5f)
    }
}
