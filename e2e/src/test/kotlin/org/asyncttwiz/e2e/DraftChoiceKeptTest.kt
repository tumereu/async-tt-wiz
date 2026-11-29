package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.protocol.*
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Draft choices made before Confirm are kept (owner, 2026-11-29): "Selected grid column/row choice disappears if you e.g. go to
 * build tab. All draft choices should be retained like in booster, the ux thing is not exclusive to booster."
 */
class DraftChoiceKeptTest : E2e() {
    // DRF-069, DRF-083: a Grid pod for Alice and Bob; Alice selects row 1 of her grid, goes to Build and comes back: row 1 is
    // still selected and Confirm takes it
    @Test fun aSelectedGridRowIsStillSelectedAfterBuild() {
        launchPlayers()
        val name = "E2E Grid choice ${UUID.randomUUID().toString().take(6)}"
        val pod = ServerSetup.draftingPod(alice.account, bob.account, name,
            cards = listOf(TestCards.mountain, TestCards.cub, TestCards.spark, TestCards.herald), settings = DraftSettings.grid().copy(grids = 2, gridsOpenAtOnce = 2))
        alice.auth.navigate(ShellDestination.PODS)
        alice.pods.open(pod)
        waitUntil("Alice's grid") { alice.shows(hasContentDescription("Select row 1") and isEnabled()) }
        alice.node(hasContentDescription("Select row 1")).performClick()
        waitUntil("row 1 selected") { alice.shows(hasContentDescription("Select row 1") and isSelected()) &&
            alice.shows(hasTestTag("pod-grid-confirm") and isEnabled()) }
        alice.text("Build").performClick()
        waitUntil("the Build tab") { alice.shows(hasTestTag("pod-build")) || !alice.shows(hasContentDescription("Select row 1")) }
        alice.text("Draft").performClick()
        waitUntil("Alice's grid again") { alice.shows(hasContentDescription("Select row 1") and isEnabled()) }
        assertTrue(alice.shows(hasContentDescription("Select row 1") and isSelected()), "row 1 still selected: ${alice.screen()}")
        assertTrue(alice.shows(hasTestTag("pod-grid-confirm") and isEnabled()), "Confirm takes it: ${alice.screen()}")
        // Nothing was taken by itself; Confirm takes row 1
        assertTrue(ServerSetup.pod(alice.account, pod).grid!!.mine.pool.isEmpty())
        alice.tagged("pod-grid-confirm").performClick()
        waitUntil("row 1 on the server") { ServerSetup.pod(alice.account, pod).grid!!.publicView.log.any {
            it.player == alice.account.id && it.line == GridLine(GridLineType.ROW, 0) } }
    }

    // DRF-069, DRF-216: a Rotisserie pod; the player to pick frames a card, the app closes and starts again: the card is still
    // framed, "Pick <card>" ready, and nothing was taken by itself
    @Test fun aFramedRotisserieCardIsStillFramedAfterARestart() {
        launchPlayers()
        val name = "E2E Rotisserie choice ${UUID.randomUUID().toString().take(6)}"
        val pod = ServerSetup.draftingPod(alice.account, bob.account, name, settings = DraftSettings.rotisserie().copy(cardsPerPlayer = 5))
        val seating = ServerSetup.pod(alice.account, pod).limited!!.seating
        var picker = listOf(alice, bob).single { it.id == seating[0] }
        fun open() {
            picker.auth.navigate(ShellDestination.PODS)
            picker.pods.open(pod)
            waitUntil("${picker.name}'s Rotisserie pool") { picker.pods.state.detail?.takeIf { it.id == pod }?.limited?.board?.size == 10 }
        }
        open()
        val detail = picker.pods.state.detail!!
        val copy = detail.limited!!.board[3].copy
        val card = copy.id
        val label = "Pick " + detail.definitions.first { it.digest == copy.definition }.definition.name
        picker.tagged("pod-rotisserie-pool").performScrollToNode(hasTestTag("pod-rotisserie-$card"))
        picker.tagged("pod-rotisserie-$card").performClick()
        waitUntil("the card framed") { picker.shows(hasTestTag("pod-limited-confirm") and isEnabled()) && picker.shows(hasText(label)) }
        // DRF-069: saved on the server about half a second after the choice (the app logs it)
        waitUntil("the choice kept on the server") { org.asyncttwiz.android.AppLog.text().lines().any {
            "unconfirmed choice saved on the server (card $card at turn 0)" in it } }
        assertEquals(DraftChoice.Card(0, card), ServerSetup.pod(picker.account, pod).draftChoice)
        picker = restart(picker)
        open()
        waitUntil("the card still framed after the restart") { picker.shows(hasTestTag("pod-limited-confirm") and isEnabled()) }
        assertTrue(picker.shows(hasText(label)), "\"$label\" again: ${picker.screen()}")
        assertTrue(ServerSetup.pod(picker.account, pod).limited!!.pool.isEmpty(), "nothing taken by itself")
        picker.tagged("pod-limited-confirm").performClick()
        waitUntil("the framed card taken") { ServerSetup.pod(picker.account, pod).limited!!.pool.map { it.id } == listOf(card) }
        assertEquals(null, ServerSetup.pod(picker.account, pod).draftChoice)
    }
}
