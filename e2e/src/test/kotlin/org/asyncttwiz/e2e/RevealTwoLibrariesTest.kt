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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Problem report E9UCDK (2026-12-03, 0.3.7): the other player's Etali exiled cards from both libraries in one event, so two reveal
 * panels came (HIS-233: one per library). OK on the first closed both on the table, while the device still held the second:
 * the game waited behind a panel nobody could see, and each Resolve tap only "stopped at a reveal" again.
 */
class RevealTwoLibrariesTest : E2e() {
    /** The open reveal panel's title ("Bob exiled Plains from your library"), or null. */
    private fun E2ePlayer.panelTitle(): String? = nodes(hasText(" exiled ", substring = true) and hasAnyAncestor(hasContentDescription("Reveal")))
        .fetchSemanticsNodes().firstNotNullOfOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    // HIS-110, HIS-233, STK-225, HIS-155 (problem report E9UCDK): Bob's Rift Sovereign exiles from both libraries in one event: on Alice's
    // phone the panel of one library opens, her OK closes it and the other library's panel opens straight after, closed by her second OK;
    // Bob's choice of spells to cast, showing every card exiled, is his one panel for those cards. No board holds a reveal behind a closed panel
    @Test fun eachPanelOfOneEventClosesByItsOwnOk() {
        val logStart = AppLog.text().lines().size
        startGame(TestDeck.thirds(), TestDeck("Sovereigns", listOf(TestCards.mountain to 20, TestCards.riftSovereign to 20)), bobStarts = true,
            bobSettings = PlaySettings(assume = org.asyncttwiz.protocol.game.AssumeResolves.Always),
            deal = { a, b ->
                // A land before the first nonland card in one library at least, so lands are exiled with it
                "Rift Sovereign" in hand(b) && (library(a).first() == "Mountain" || library(b).first() == "Mountain")
            })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Rift Sovereign", this)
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
        // On Bob's phone his choice of the spells to cast shows every card exiled this way, the lands before a nonland card too: his one
        // panel for those cards (STK-225, HIS-155), no reveal panel of his. He casts none (OK, nothing tapped)
        var chose = false
        waitUntil("Bob's choice made, no reveal panel of his") {
            assertNull(bob.game?.shown?.reveal, "no reveal panel on Bob's phone: ${bob.panelTitle()}")
            if (!chose && bob.state.pending?.decision is arcanum.engine.decision.Decision.ChooseObjects && bob.shows(REVEAL_OK)) {
                chose = true
                val choice = bob.state.pending!!.decision as arcanum.engine.decision.Decision.ChooseObjects
                assertTrue(choice.others.any { bob.state.obj(it)?.definition?.faces?.first()?.name == "Mountain" }, "the lands among its other cards")
                bob.revealOk()
            }
            chose && bob.state.pending == null && bob.state.stack.isEmpty() && bob.engine { device.session.pending.isEmpty() }
        }
        val log = AppLog.text().lines().drop(logStart)
        assertTrue(log.none { "Reveal held but its panel closed" in it }, "no panel closed while its reveal was held")
        assertTrue(log.none { "stopped at a reveal" in it }, "no skip stopped at a reveal it didn't show")
    }
}
