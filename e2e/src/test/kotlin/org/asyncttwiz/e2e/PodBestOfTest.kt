package org.asyncttwiz.e2e

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.GAME_END_OK_TAG
import org.asyncttwiz.android.PodTab
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.protocol.GameLifecycle
import org.asyncttwiz.protocol.PodMatch
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals

/**
 * Pod match length (owner, 2026-12-14), the overall flow: a best-of-1 pod's game ends by a concession; both result dialogs
 * say who won the match, the lobby shows the score, Ready asks before another game and then starts it (never refused),
 * and the pod's Standings count the match with its game in brackets.
 */
class PodBestOfTest : E2e() {
    // DRF-342, DRF-343, TRN-169, LOB-284, LOB-285, DRF-235: Alice concedes the first game of a best-of-1 pod match: both
    // dialogs say Bob won the match 1–0; in the lobby Alice reads the score, her Ready asks "Bob already won the match 1–0 …"
    // and, confirmed, gets her ready, Bob's Ready starts another game; the pod's Standings read Bob 1–0 (1–0), Alice 0–1 (0–1)
    @Test fun aDecidedMatchSaysSoAndAnotherGameStillStarts() {
        launchPlayers()
        val name = "E2E best of ${UUID.randomUUID().toString().take(6)}"
        val game = ServerSetup.readyBoth(alice.account, bob.account, ServerSetup.podGame(alice.account, bob.account, name, bestOf = 1))
        assertEquals(PodMatch(1), game.podMatch, "the pod's match length goes with its game")
        alice.openGame(game, this)
        bob.openGame(game, this)

        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Concede") }
        alice.text("Concede").performClick()
        waitUntil("the Concede dialog") { alice.showsText("You lose this game at once.") }
        alice.text("Concede").performClick()
        waitUntil("Alice's result says Bob won the match") { alice.shows(hasTestTag("game-end-match")) }
        alice.tagged("game-end-match").assertTextEquals("${bob.name} won the match 1–0")
        waitUntil("Bob's result says he won the match") { bob.shows(hasTestTag("game-end-match")) }
        bob.tagged("game-end-match").assertTextEquals("You won the match 1–0")
        val ok = hasTestTag(GAME_END_OK_TAG) and isEnabled()
        waitUntil("Bob's OK no longer greyed") { bob.shows(ok) }
        bob.node(ok).performClick()

        waitUntil("Alice's lobby with the match score") { alice.shows(hasTestTag("lobby-match-score")) }
        waitUntil("the score counts the game") {
            alice.shows(hasContentDescription("Match (best of 1): You 0–1 ${bob.name} · ${bob.name} won the match", substring = true)) &&
                alice.showsText("Best of 1 · ${bob.name} won the match")
        }
        waitUntil("Alice's Ready") { alice.shows(hasTestTag("lobby-ready") and isEnabled()) }
        alice.tagged("lobby-ready").performClick()
        waitUntil("Ready asks first") {
            alice.showsText("${bob.name} already won the match 1–0. Play another game anyway? It won't change the result.")
        }
        alice.tagged("match-decided-ready").performClick()
        waitUntil("Alice ready on the server") {
            ServerSetup.head(alice.account, game.id).preparation?.players?.single { it.accountId == alice.account.id }?.ready == true
        }
        // Never enforced: Bob's Ready (as his phone would send it after his own question) starts the next game
        assertEquals(listOf("accepted"), ServerSetup.attempt(bob.account, ServerSetup.head(bob.account, game.id).summary, org.asyncttwiz.protocol.GameAction.Ready).map { it.reason ?: it.outcome })
        waitUntil("another game started") { ServerSetup.head(alice.account, game.id).summary.lifecycle == GameLifecycle.ACTIVE }

        alice.auth.navigate(ShellDestination.MENU)
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-PODS")) }
        alice.tagged("menu-PODS").performClick()
        waitUntil("the pod in Alice's list") { alice.showsText("$name pod") }
        alice.text("$name pod").performScrollTo().performClick()
        waitUntil("the pod open") { alice.pods.state.detail?.name == "$name pod" }
        alice.pods.tab(PodTab.GAMES)
        waitUntil("the pod's standings") { alice.shows(hasTestTag("pod-standings")) }
        waitUntil("the standings count the match and its game") {
            alice.shows(hasTestTag("pod-standing-${bob.account.id}")) && alice.showsText("1–0 (1–0)") && alice.showsText("0–1 (0–1)")
        }
    }
}
