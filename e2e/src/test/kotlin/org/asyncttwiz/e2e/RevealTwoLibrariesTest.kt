package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Problem report E9UCDK (2026-12-03, 0.3.7): the other player's Etali exiled cards from both libraries in one event, so two reveal
 * panels came (HIS-233: one per library; a choice among them is one panel now, STK-244, so the test card exiles with no choice). OK on the first closed both on the table, while the device still held the second:
 * the game waited behind a panel nobody could see, and each Resolve tap only "stopped at a reveal" again.
 */
class RevealTwoLibrariesTest : E2e() {
    /** The open reveal panel's title ("Bob exiled Plains from your library"), or null. */
    private fun E2ePlayer.panelTitle(): String? = nodes(hasText(" exiled ", substring = true) and hasAnyAncestor(hasContentDescription("Reveal")))
        .fetchSemanticsNodes().firstNotNullOfOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    // HIS-110, HIS-233 (problem report E9UCDK): Bob's Rift Gamble exiles the top card of both libraries in one event: on Alice's phone the
    // panel of one library opens, her OK closes it and the other library's panel opens straight after, closed by her second OK; Bob's own
    // panels close by his OKs. No board holds a reveal behind a closed panel. (A choice from among such cards is the choice's one panel
    // instead, STK-244: RevealChoicesTest, ChoiceAmongRevealTest.)
    @Test fun eachPanelOfOneEventClosesByItsOwnOk() {
        val logStart = AppLog.text().lines().size
        startGame(TestDeck.thirds(), TestDeck("Gambles", listOf(TestCards.mountain to 20, TestCards.riftGamble to 20)), bobStarts = true,
            bobSettings = PlaySettings(assume = org.asyncttwiz.protocol.game.AssumeResolves.Always),
            deal = { _, b -> "Rift Gamble" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Rift Gamble", this)
        // Alice's phone passes by itself; no playing along here: that taps her OK
        waitUntil("the first exile's panel on Alice's phone") { alice.showsRevealOk() && alice.panelTitle() != null }
        val first = alice.panelTitle()!!
        assertTrue(first.startsWith("${bob.name} exiled "), "named who exiled: $first")
        val firstKey = alice.shown.reveal!!.event
        alice.revealOk()
        waitUntil("the second exile's panel on Alice's phone, of the same event") {
            alice.showsRevealOk() && alice.panelTitle().let { it != null && it != first }
        }
        val second = alice.panelTitle()!!
        assertNotEquals(first, second)
        assertTrue(listOf(first, second).any { it.endsWith(" from their library") } && listOf(first, second).any { it.endsWith(" from your library") },
            "one panel per library: $first / $second")
        assertTrue(alice.engine { device.adoptedAs(firstKey) ?: firstKey } == alice.shown.reveal!!.event, "the second panel of the same event")
        alice.revealOk()
        waitUntil("Alice's panels done, her table playing on") { alice.shown.reveal == null && !alice.showsRevealOk() }
        // Bob's own panels of the exile (HIS-233: the one who exiled too), each closed by his own OK
        waitUntil("Bob's panels done and the Gamble resolved") {
            if (bob.showsRevealOk()) bob.once { bob.revealOk() }
            bob.game?.shown?.reveal == null && bob.state.pending == null && bob.state.stack.isEmpty() && bob.engine { device.session.pending.isEmpty() }
        }
        val log = AppLog.text().lines().drop(logStart)
        assertTrue(log.none { "Reveal held but its panel closed" in it }, "no panel closed while its reveal was held")
        assertTrue(log.none { "stopped at a reveal" in it }, "no skip stopped at a reveal it didn't show")
    }
}
