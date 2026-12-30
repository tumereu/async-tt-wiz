package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Looking at the other player's face-down creature: once, in a panel (ZON-145), and at any time, in Inspect (TBL-255). */
class FaceDownLookTest : E2e() {
    private val title get() = "You look at ${bob.name}'s face-down creature"

    /** Alice casts [spell], tapping each of [targets] as she is asked for it, until [done]. */
    private fun aliceCasts(spell: String, vararg targets: () -> SemanticsNodeInteraction, done: () -> Boolean) {
        alice.playFromHand(spell, this)
        var asked = ""
        for (target in targets) {
            waitUntil("$spell's next target after \"$asked\": ${alice.screen()}", along = listOf(bob)) { asking().let { it.isNotEmpty() && it != asked } }
            asked = asking()
            target().performClick()
        }
        waitUntil("$spell resolved: ${alice.screen()}", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.stack.isEmpty() && done()
        }
    }

    /** What Alice's target bar asks for ("Choose target opponent"), empty while it is closed. */
    private fun asking(): String = alice.nodes(hasText("Choose target ", substring = true)).fetchSemanticsNodes()
        .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }.orEmpty()

    private fun faceDown() = alice.state.battlefield.firstOrNull { alice.state.obj(it)!!.faceDown }
    private fun heldByBob() = faceDown()?.let { alice.state.obj(it)!!.heldBy } == bob.me

    // ZON-145, TBL-255, TBL-109: Alice manifests an Ember Cub and gives it to Bob, then looks at it: her panel shows the Cub until her OK and Bob
    // gets none. Holding the creature afterwards shows her a covered card, until her Ember Lens lets her look at any time
    @Test fun aFaceDownCreatureShowsToItsLookerAlone() {
        startGame(TestDeck("Looks", listOf(TestCards.cub to 8, TestCards.summons to 8, TestCards.handover to 8, TestCards.peek to 8, TestCards.lens to 8)),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> hand(a).containsAll(listOf("Ember Summons", "Ember Handover", "Ash Peek", "Ember Lens")) && library(a).first() == "Ember Cub" })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        aliceCasts("Ember Summons") { faceDown() != null && alice.inOwnMain() }
        aliceCasts("Ember Handover", { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)) },
            { alice.battlefieldCard("Covered card") }) { heldByBob() && alice.inOwnMain() }
        aliceCasts("Ash Peek", { alice.battlefieldCard("Covered card", on = bob) }) { alice.showsText(title) }
        val look = assertNotNull(alice.shown.reveal)
        assertEquals(listOf("Ember Cub"), look.cards.map { c -> cardName(alice.state, alice.state.objects.values.first { it.card == c }.id) })
        assertTrue(alice.shows(hasContentDescription("Ember Cub", substring = true) and hasAnyAncestor(hasContentDescription("Reveal"))), alice.screen())
        assertTrue(alice.engine { device.recentRecord(40) }.any { "face-down look open" in it }, "why the panel opened is recorded")
        waitUntil("the Peek resolved on Bob's table") { bob.state.stack.isEmpty() && !bob.shown.behind && bob.state.player(alice.me).graveyard.size == 3 }
        assertNull(bob.shown.reveal, "nothing of it on Bob's phone")
        alice.tap("OK")
        waitUntil("Alice's panel closed", along = listOf(bob)) { alice.shown.reveal == null && !alice.showsText(title) && alice.inOwnMain() }
        val front = hasContentDescription("Card image: Ember Cub")
        holding(alice.battlefieldCard("Covered card", on = bob)) {
            assertTrue(alice.shows(hasContentDescription("Card inspection content")) && !alice.shows(front), "one look only: ${alice.screen()}")
        }
        aliceCasts("Ember Lens") { alice.field("Ember Lens").isNotEmpty() && alice.inOwnMain() }
        holding(alice.battlefieldCard("Covered card", on = bob)) {
            assertTrue(alice.shows(front) && alice.showsText("Face down"), "the front, marked: ${alice.screen()}")
        }
    }
}
