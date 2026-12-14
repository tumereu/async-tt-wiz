package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.android.timeline
import org.asyncttwiz.protocol.CardVisibility
import org.asyncttwiz.protocol.PlayZone
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Replays of finished matches (owner, 2026-11-29), the overall flow: a match that ends has a replay, which its player opens
 * from Stats → the match's details → Watch replay, at the game's first event with both hands shown; it steps, its game log
 * moves it, Swap sides turns the table, and Back closes it to Stats.
 */
class ReplayTest : E2e() {
    private fun concede(player: E2ePlayer) {
        player.tap("Table actions")
        waitUntil("${player.name}'s table actions") { player.showsText("Concede") }
        player.text("Concede").performClick()
        waitUntil("the Concede dialog") { player.showsText("You lose this game at once.") }
        player.text("Concede").performClick()
    }

    private fun bobOk() {
        val ok = hasTestTag(org.asyncttwiz.android.GAME_END_OK_TAG) and androidx.compose.ui.test.isEnabled()
        waitUntil("Bob's OK no longer greyed") { bob.shows(ok) }
        bob.node(ok).performClick()
    }

    // HIS-260, HIS-264, HIS-265, HIS-263, HIS-266, HIS-267, HIS-268: Alice concedes in turn 1; on her Stats the match's row has the
    // replay icon, its details Watch replay; the replay opens at the game's first event with Bob's opening hand face up, Next
    // steps it, a game log line moves it, Swap sides puts Bob at the bottom, and Back closes it to Stats
    @Test fun aFinishedMatchsReplayOpensFromStats() {
        startGame()
        bothOpen()
        bothKeep(bobAway = false)
        concede(alice)
        bobOk()
        waitUntil("Alice back in the lobby") { alice.shows(hasTestTag("lobby-history-tab")) }
        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-STATS")) }
        alice.tagged("menu-STATS").performClick()
        waitUntil("the match on Alice's Stats with its replay icon") {
            alice.lobby.history.stats.value?.firstOrNull()?.replay == true &&
                alice.shows(hasTestTag("match-replay-${alice.lobby.history.stats.value!!.first().id}"))
        }
        val record = alice.lobby.history.stats.value!!.first()
        alice.tagged("match-${record.id}").performScrollTo().performClick()
        waitUntil("the match's details with Watch replay") { alice.shows(hasTestTag("watch-replay")) }
        alice.tagged("watch-replay").performClick()
        waitUntil("the replay open at the game's first event") {
            alice.showsText("Replay · ${game.gameName} · vs ${bob.name}") && alice.shows(hasContentDescription("Auto advance"))
        }
        val replay = assertNotNull(alice.lobby.replays.view?.game)
        val names = mapOf(alice.id to alice.name, bob.id to bob.name)
        val events = replay.timeline.events(replay, names)
        assertEquals("The game began", events.first().description, "it opens at the game's first event")
        // HIS-263: Bob's opening hand is face up from Alice's seat; his library isn't
        val first = assertNotNull(replay.reviewPlay(events.first().id)).board
        val hand = first.containers.single { it.zone == PlayZone.HAND && it.accountId == bob.id }.cards
        assertEquals(7, hand.size)
        assertTrue(hand.all { id -> CardVisibility.isVisibleFaceUp(first, first.cards.single { it.id == id }, alice.id) }, "Bob's hand face up")
        val library = first.containers.single { it.zone == PlayZone.LIBRARY && it.accountId == bob.id }.cards
        assertTrue(library.none { id -> CardVisibility.isVisibleFaceUp(first, first.cards.single { it.id == id }, alice.id) }, "his library hidden")
        // Next steps the replay
        alice.described("Next").performClick()
        waitUntil("the replay at its second event") { alice.showsText(events[1].description, substring = true) }
        // HIS-268: the game log; a line moves the replay
        alice.tagged("replay-log").performClick()
        waitUntil("the replay's game log") { alice.shows(hasTestTag("game-log")) }
        val last = events.last()
        alice.node(hasContentDescription(last.description, substring = true) and hasTestTag("game-log-line")).performClick()
        waitUntil("the log closed, the replay at its last event") { !alice.shows(hasTestTag("game-log")) &&
            alice.shows(hasTestTag("timeline-auto") and androidx.compose.ui.test.isNotEnabled()) }
        // HIS-267: Swap sides
        alice.tagged("replay-swap").performClick()
        waitUntil("Bob's seat at the bottom") { replay.seat == bob.id }
        // HIS-265 (owner, 2026-12-01): Back closes it to the match details it was opened from, on Stats
        alice.activity.onBackPressedDispatcher.onBackPressed()
        waitUntil("the replay closed, its match details shown again") { alice.lobby.replays.view == null && alice.shows(hasTestTag("match-details")) &&
            alice.shows(hasTestTag("watch-replay")) }
        assertNull(alice.lobby.replays.view)
    }
}
