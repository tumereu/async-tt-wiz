package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.PLAY_SHOW_TAG
import org.asyncttwiz.android.QUIET_WAIT_TAG
import org.asyncttwiz.android.SKIP_LABEL
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Owner decisions 2026-12-04 (plan D+E, revised by R1): while animations play or the phone is about to pass for the player by
 * itself, the main button already shows the press waiting where those passes land (Resolve, Assume or a step press), the quiet
 * status where nothing of theirs waits there, or Skip where something else waits (a reveal on the way); a press skips there,
 * the phone's own passes are made at once, and the press is made there if the button still says the same.
 */
class MainButtonLandingTest : E2e() {
    // TRN-119, TRN-163, TRN-165, TRN-166, HIS-189, STK-029, TRN-004: Alice (Quick) casts her Ember Herald; during her own trigger's
    // play shown her button already reads "To combat" (never Resolve), where her phone's pass and its assumption of Bob's land.
    // Her tap ends the show, her phone passes, the trigger resolves, and her tap is made at her Main 1: on to combat. On Bob's
    // phone meanwhile nothing of his waits once her play is done: its place says "Alice's move…" quietly, nothing skipped
    @Test fun aStepPressWhereThePhonesOwnPassesLandIsShownAndMadeThere() {
        startGame(heralds, mountains, deal = { a, _ -> "Mountain" in hand(a) && "Ember Herald" in hand(a) })
        HistoryPlaybackPreferences(AppPlatform.current, alice.id).showPlaysMillis = HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS
        HistoryPlaybackPreferences(AppPlatform.current, bob.id).showPlaysMillis = HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS
        bothOpen()
        bothKeep(bobAway = false)
        assertEquals(ResponseMode.AutoSkip, alice.shown.settings.mode)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        var bobQuiet = false
        clockInStep {
            alice.playFromHand("Ember Herald", this)
            waitUntil("the Herald's trigger shown on Alice's table", along = listOf(bob)) {
                // Bob's table shows her plays too: his button's place stays quiet under them
                if (bob.shown.show != null && bob.shows(hasText("${alice.name}'s move…") and hasAnyAncestor(hasTestTag(QUIET_WAIT_TAG)))) bobQuiet = true
                alice.shown.show?.kind == GameDevice.PlayKind.Triggered && alice.shows(hasTestTag(PLAY_SHOW_TAG))
            }
            assertTrue(alice.shown.ownStepHeld, "her phone passes by itself once the show is done")
            assertNotNull(alice.shown.landing, "where her phone's own steps land")
            assertEquals("To combat", alice.stepArrow(), "the press where her passes land, never Resolve: ${alice.screen()}")
            alice.tap("To combat")
            waitUntil("the show ended, the trigger resolved and her tap made: out of her Main 1", along = listOf(bob)) {
                if (bob.shown.show != null && bob.shows(hasText("${alice.name}'s move…") and hasAnyAncestor(hasTestTag(QUIET_WAIT_TAG)))) bobQuiet = true
                alice.shown.show == null && alice.state.stack.isEmpty() && alice.state.turn.active == alice.me &&
                    alice.state.turn.step != arcanum.api.TurnStep.PrecombatMain
            }
        }
        assertTrue(alice.state.battlefield.any { alice.state.obj(it)?.token == true }, "the trigger resolved: its token")
        assertEquals(alice.me, alice.state.turn.active, "on to combat, not an End turn")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
        assertTrue(alice.shownTexts.none { it.startsWith(org.asyncttwiz.android.BOTTOM_BAR + "Resolve") }, "never Resolve on her button")
        assertTrue(bobQuiet, "Bob's button's place quiet under her plays: ${bob.shownTexts.filter { it.startsWith(org.asyncttwiz.android.BOTTOM_BAR) }}")
    }

    // TRN-164, TRN-166, TRN-119, HIS-110 (owner 2026-12-04, R1, DE-2): back after Bob revealed a card and played his turn, Alice's
    // catch-up rests past a reveal on the way: her button shows Skip, never the press where it rests; Skip stops at the reveal's
    // panel and presses nothing
    @Test fun aRevealOnTheWayShowsSkipWhichStopsAtItsPanel() {
        startGame(TestDeck.thirds(), TestDeck.insights(), bobStarts = true, bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { _, b -> "Ember Insight" in hand(b) && "Mountain" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        away(alice, bob)
        bob.playFromHand("Ember Insight", this)
        waitUntil("Bob's own panel") { bob.showsRevealOk() }
        bob.revealOk()
        waitUntil("Bob's own panel gone") { !bob.showsRevealOk() && bob.inOwnMain() }
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain on his battlefield") { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Bob's turn over, all of it on the server") { bob.state.turn.active == alice.me && bob.engine { device.session.pending.isEmpty() } }
        alice.back()
        waitUntil("Alice's catch-up paused with a reveal on the way to where it rests") {
            alice.status == GameDevice.Status.CatchUp && alice.shown.rest?.revealOnWay == true && alice.stepArrow() != null
        }
        assertEquals(SKIP_LABEL, alice.stepArrow(), "Skip, never the press where it rests: ${alice.screen()}")
        val turn = alice.state.turn
        alice.tap(SKIP_LABEL)
        waitUntil("Alice's table at the reveal, its panel open") { alice.shown.reveal != null && alice.showsRevealOk() }
        assertTrue(alice.shown.behind, "stopped at the reveal: Bob's later events still to show")
        assertEquals(turn.number, alice.state.turn.number, "nothing pressed")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    private companion object {
        val heralds = TestDeck("Heralds", listOf(TestCards.mountain to 20, TestCards.herald to 20))
        val mountains = TestDeck("Mountains", listOf(TestCards.mountain to 40))
    }
}
