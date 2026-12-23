package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.PodTab
import org.asyncttwiz.android.ShellDestination
import org.junit.Test
import java.util.UUID
import kotlin.test.assertFalse

/**
 * Game history (spec game-history, owner 2026-11-07), the overall flow: a match that ends is recorded, and both players
 * find it in the game's lobby History tab and on Stats; a pod's match shows in the pod's Games tab, without decks, and in
 * its standings.
 */
class MatchHistoryTest : E2e() {
    /** [player] concedes from Table actions (TRN-064), confirming the dialog. */
    private fun concede(player: E2ePlayer) {
        player.tap("Table actions")
        waitUntil("${player.name}'s table actions") { player.showsText("Concede") }
        player.text("Concede").performClick()
        waitUntil("the Concede dialog") { player.showsText("You lose this game at once.") }
        // The menu closed; the dialog's button is the only "Concede" left
        player.text("Concede").performClick()
    }

    /** TRN-065, TRN-141, TRN-136 (owner, 2026-11-09): nobody goes to the lobby until both have pressed OK: Bob presses his once it isn't greyed. */
    private fun bobOk() {
        val ok = hasTestTag(org.asyncttwiz.android.GAME_END_OK_TAG) and androidx.compose.ui.test.isEnabled()
        waitUntil("Bob's OK no longer greyed") { bob.shows(ok) }
        bob.node(ok).performClick()
    }

    /** [player]'s game lobby History tab shows one match with [result] and "T<turns> · Conceded". */
    private fun lobbyHistory(player: E2ePlayer, result: String, turns: Int) {
        waitUntil("${player.name}'s lobby after the match") { player.shows(hasTestTag("lobby-history-tab")) }
        player.tagged("lobby-history-tab").performClick()
        waitUntil("the match in ${player.name}'s History tab") {
            player.showsText(result) && player.showsText("T$turns · Conceded", substring = true)
        }
    }

    /** [player]'s Stats screen shows the match with [result] and its turns. */
    private fun stats(player: E2ePlayer, result: String, turns: Int) {
        player.auth.navigate(ShellDestination.MENU)
        waitUntil("${player.name}'s menu") { player.shows(hasTestTag("menu-STATS")) }
        player.tagged("menu-STATS").performClick()
        waitUntil("the match on ${player.name}'s Stats") {
            player.showsText(result) && player.showsText("T$turns · Conceded", substring = true)
        }
    }

    // LOB-126, LOB-129, LOB-130, LOB-176 (TRN-064): Alice concedes in turn 1; both see the match in the lobby's History tab and on Stats,
    // Alice a loss, Bob a win
    @Test fun aConcededMatchShowsInTheLobbyHistoryAndOnStats() {
        startGame()
        bothOpen()
        bothKeep(bobAway = false)
        concede(alice)
        // TRN-065, TRN-141 (owner, 2026-11-09): both stay at the table until Bob's OK
        bobOk()
        lobbyHistory(alice, "Loss", 1)
        lobbyHistory(bob, "Win", 1)
        stats(alice, "Loss", 1)
        stats(bob, "Win", 1)
    }

    // LOB-026, LOB-039, LOB-126 (owner, 2026-12-23): back in the lobby after the conceded match, its header offers Delete game, not
    // Cancel game; the dialog says the game goes for both players and its finished matches stay in the stats; Delete game takes it
    // off both Games lists, and the match stays on both players' Stats
    @Test fun aGameDeletedAfterItsMatchKeepsTheMatchOnStats() {
        startGame()
        bothOpen()
        bothKeep(bobAway = false)
        concede(alice)
        bobOk()
        lobbyHistory(alice, "Loss", 1)
        waitUntil("Alice's lobby knows a match ended: ${alice.screen()}") {
            alice.lobby.state.detail?.matchesPlayed == true && alice.shows(hasContentDescription("Delete game"))
        }
        assertFalse(alice.shows(hasContentDescription("Cancel game")), "no Cancel game for a played game: ${alice.screen()}")
        alice.described("Delete game").performClick()
        waitUntil("the Delete dialog: ${alice.screen()}") {
            alice.showsText("Delete ${game.gameName}?") &&
                alice.showsText("Removes this game for both players. Its finished matches stay in your stats.") && alice.showsText("Keep game")
        }
        assertFalse(alice.showsText("Removes this unstarted game", substring = true), "not the unstarted game's text")
        // The dialog's button (the header's has no text)
        alice.text("Delete game").performClick()
        waitUntil("the game off both Games lists", along = listOf(bob)) {
            alice.lobby.state.games.none { it.id == game.id } && bob.lobby.state.games.none { it.id == game.id }
        }
        stats(alice, "Loss", 1)
        stats(bob, "Win", 1)
    }

    // LOB-132, LOB-178, LOB-179: the same match on the Graphs tab: the tiles, its length in the 1-4 range, its deck's colours as a mana symbol
    @Test fun graphsShowTheMatchsLengthRangeAndColours() {
        startGame()
        bothOpen()
        bothKeep(bobAway = false)
        concede(alice)
        bobOk()
        lobbyHistory(alice, "Loss", 1)
        stats(alice, "Loss", 1)
        alice.tagged("stats-graphs-tab").performClick()
        waitUntil("Alice's graphs") { alice.shows(hasTestTag("stats-tiles")) }
        waitUntil("the one match in 1–4 of nine ranges") {
            alice.shows(hasContentDescription("1–4: 1, 5–8: 0, 9–12: 0, 13–16: 0, 17–20: 0, 21–24: 0, 25–28: 0, 29–32: 0, 33+: 0"))
        }
        waitUntil("the deck's colours as a symbol") { alice.shows(hasTestTag("stats-colors-R") and hasText("{R}")) }
    }

    // DRF-121, DRF-235, DRF-236, LOB-126: a pod match ends by Alice's concession; the pod's Games tab shows it in its matches, without decks,
    // and in the standings of its best-of-3 matches (Bob 0–0 (1–0) first, Alice 0–0 (0–1): the match isn't decided yet)
    @Test fun aPodMatchShowsInThePodGamesTabWithoutDecks() {
        launchPlayers()
        val name = "E2E history ${UUID.randomUUID().toString().take(6)}"
        val game = ServerSetup.readyBoth(alice.account, bob.account, ServerSetup.podGame(alice.account, bob.account, name))
        alice.openGame(game, this)
        concede(alice)
        // TRN-065, TRN-142 (owner, 2026-11-09): she waits at the table for Bob's OK, and leaves for other screens as usual
        waitUntil("Alice's result, waiting for Bob") { alice.showsText("Waiting for ${bob.name} to acknowledge") }
        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-PODS")) }
        alice.tagged("menu-PODS").performClick()
        waitUntil("the pod in Alice's list") { alice.showsText("$name pod") }
        alice.text("$name pod").performScrollTo().performClick()
        waitUntil("the pod open") { alice.pods.state.detail?.name == "$name pod" }
        alice.pods.tab(PodTab.GAMES)
        waitUntil("the pod's standings and match") {
            alice.shows(hasTestTag("pod-standings")) && alice.showsText("${bob.name} won")
        }
        alice.text("${bob.name} won").performScrollTo()
        assertFalse(alice.showsText("$name pod deck", substring = true), "no deck names in the pod's matches")
        waitUntil("the standings") { alice.showsText("0–0 (1–0)") && alice.showsText("0–0 (0–1)") }
    }
}
