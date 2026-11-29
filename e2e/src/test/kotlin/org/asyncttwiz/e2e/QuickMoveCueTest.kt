package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.EngineShownProbe
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.YOUR_MOVE_CUE
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-29: the "Your move" sound played when the other player's play shown ended, though Bob's Quick then
 * passed for him about a second later: the cue came on his priority even when his mode was about to pass for him.
 */
class QuickMoveCueTest : E2e() {
    @After fun noProbe() { EngineShownProbe.all = null }

    private fun cues() = bob.shownTexts.count { it == YOUR_MOVE_CUE }

    // TRN-075, LOB-146, TRN-119, HIS-112 (owner playtest 2026-11-29): Bob plays in Quick with only Mountains. Alice casts a Storm
    // Spark at him: it shows on his table and resolves, his pass made for him (his mode passes it): no cue meanwhile, though the
    // move was his for that pass. When Alice then ends her turn the move really passes to him, and the cue comes
    @Test fun noYourMoveCueWhileYourModePassesForYou() {
        startGame(TestDeck.thirds(), mountains, deal = { a, _ -> "Mountain" in hand(a) && "Storm Spark" in hand(a) })
        HistoryPlaybackPreferences(AppPlatform.current, bob.id).showPlaysMillis = HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS
        bothOpen()
        bothKeep(bobAway = false)
        assertEquals(ResponseMode.AutoSkip, bob.shown.settings.mode, "Bob plays in Quick")
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield, both settled", along = listOf(bob)) {
            alice.field("Mountain").isNotEmpty() && alice.inOwnMain() && bob.shown.show == null && !bob.shown.behind && bob.settled(this)
        }
        val before = cues()
        var shown = false
        EngineShownProbe.all = { me, s, _ -> if (me == bob.id && s.show?.kind == GameDevice.PlayKind.Cast) shown = true }
        clockInStep {
            alice.playFromHand("Storm Spark", this)
            waitUntil("Alice's target bar") { alice.shows(hasText("Choose any target") and isHeading()) }
            alice.node(hasContentDescription("${bob.name}, life", substring = true)).performClick()
            // Nobody plays along: Bob's pass is made for him
            waitUntil("the Spark resolved on both tables") {
                alice.state.player(bob.me).life == 17 && alice.state.stack.isEmpty() && alice.inOwnMain() && bob.state.player(bob.me).life == 17 &&
                    bob.shown.show == null && !bob.shown.behind && bob.state.stack.isEmpty() && bob.settled(this)
            }
        }
        EngineShownProbe.all = null
        assertTrue(shown, "the Spark shown on Bob's table")
        assertEquals(before, cues(), "no Your move cue while his Quick passed for him: ${bob.shownTexts.takeLast(30)}")
        // Alice ends her turn: Bob's main phase is his move, with its cue
        alice.hold("To combat")
        waitUntil("Bob's Main 1, his cue given") { bob.inOwnMain() && cues() > before }
    }

    private companion object {
        val mountains = TestDeck("Mountains", listOf(TestCards.mountain to 40))
    }
}
