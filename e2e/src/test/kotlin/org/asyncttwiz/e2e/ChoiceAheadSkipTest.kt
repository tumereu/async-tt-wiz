package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.CardMovePreferences
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.PLAY_SHOW_TAG
import org.asyncttwiz.android.SKIP_LABEL
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report U93P7L (2026-12-02) and about 15 others: while the other player's plays still showed on the table and the game
 * was already at the player's own choice (its panel waiting for them to land, TBL-152), the main button read a greyed "Next"
 * whose tap only shook ("Automatum is waiting for a choice"): TRN-165's skip was never reached. Owner 2026-12-04 (C, R1): it
 * shows Skip; a press skips the plays and the choice opens at once, answering nothing.
 */
class ChoiceAheadSkipTest : E2e() {
    private fun payBar() = alice.shows(hasText("Pay {1}") and isHeading()) && alice.shows(hasContentDescription("Pay on the table"))

    // TRN-165, TBL-152, TRN-164 (problem report U93P7L): Bob's End turn reaches Alice's upkeep, where her Toll Bell's trigger asks
    // her to pay, all in his one event; while its play shown is still up on her table, her button says Skip (not a greyed Next),
    // and her tap ends the show and opens the pay bar at once, nothing answered
    @Test fun aChoiceWaitingForThePlaysBeforeItShowsSkipWhichOpensIt() {
        startGame(TestDeck("Bells", listOf(TestCards.mountain to 20, TestCards.bell to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, b -> "Mountain" in hand(a) && "Ember Toll Bell" in hand(a) && "Ash Pup" in hand(b) })
        // A long show, its cards slow: the choice waits behind it long enough to be pressed
        HistoryPlaybackPreferences(AppPlatform.current, alice.id).showPlaysMillis = 3_000
        CardMovePreferences(AppPlatform.current, alice.id).multiplier = .5f
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Toll Bell", this)
        waitUntil("the Bell on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Toll Bell").isNotEmpty() && alice.inOwnMain() }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Bob's Main 1") {
            val inBobsMain = bob.state.turn.active == bob.me && bob.state.turn.step == arcanum.api.TurnStep.PrecombatMain
            when (bob.status) {
                GameDevice.Status.CatchUp -> bob.once { bob.tapToWatch() }
                is GameDevice.Status.Stopped -> if (!inBobsMain) bob.stepArrow()?.takeIf { it != "To combat" }?.let { label -> bob.once { bob.tap(label) } }
                else -> {}
            }
            bob.inOwnMain()
        }
        bob.playFromHand("Ash Pup", this)
        waitUntil("Bob's Pup on his battlefield", along = listOf(alice)) { bob.field("Ash Pup").isNotEmpty() && bob.inOwnMain() }
        waitUntil("Alice's table caught up with Bob's Main 1") {
            alice.state.turn.active == bob.me && !alice.shown.behind && alice.shown.show == null && alice.field("Ash Pup", owner = bob.me).isNotEmpty()
        }
        clockInStep {
            bob.hold(requireNotNull(bob.stepArrow()))
            // Her table plays Bob's event back toward her choice, the trigger's play shown up first
            waitUntil("the Bell's trigger shown on Alice's table, her choice waiting behind it") {
                alice.shows(hasTestTag(PLAY_SHOW_TAG)) && !payBar() && alice.shown.rest?.board?.flowOpen == true
            }
            assertEquals(SKIP_LABEL, alice.stepArrow(), "Skip, not a greyed Next: ${alice.screen()}")
            alice.tap(SKIP_LABEL)
            run(skip = Duration.ofMillis(300))
            waitUntil("the show ended and the pay bar open", timeoutSeconds = 1) {
                !alice.shows(hasTestTag(PLAY_SHOW_TAG)) && payBar()
            }
        }
        assertFalse(alice.refusalSeen, "no refusal shaken: ${alice.shownTexts}")
        assertTrue(alice.state.pending?.decision is Decision.May, "nothing answered: the choice still open")
    }
}
