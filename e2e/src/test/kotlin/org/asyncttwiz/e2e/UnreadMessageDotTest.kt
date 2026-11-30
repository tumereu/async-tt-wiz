package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.android.ShellDestination
import org.junit.Test
import kotlin.test.assertFalse

/**
 * Owner, 2026-11-30: a new message in a game's chat waits for you at the lowest level, green: it lights the hamburger's dot
 * (LOB-268) and the game's side-menu row's dot (LOB-269) green, and the row (side menu, Games list) carries a small chat
 * bubble; all of it goes once the message is read (LOB-163).
 */
class UnreadMessageDotTest : E2e() {
    private fun E2ePlayer.showsIn(tag: String, ancestor: String) = shows(hasTestTag(tag) and hasAnyAncestor(hasTestTag(ancestor)))

    // LOB-267, LOB-268, LOB-269, LOB-018, LOB-163, LOB-148: Bob writes in their accepted game's chat before it starts (nothing
    // else of Alice's waits); on Contacts Alice's hamburger dot turns green, the game's side-menu row has the green dot and the
    // chat bubble, and her Games list's row the bubble; she reads it from the row's menu and the dot and bubbles go
    @Test fun anUnreadMessageLightsTheGreenDotUntilItIsRead() {
        startGame(ready = false)
        val row = "navigation-game-${game.id}"
        alice.auth.navigate(ShellDestination.CONTACTS)
        waitUntil("Alice's game connected") { game.id in alice.lobby.state.connectedGames }
        assertFalse(alice.shows(hasTestTag("navigation-dot-message")), "nothing unread yet: ${alice.screen()}")

        ServerSetup.gameChat(bob.account, game, "Ready when you are")
        waitUntil("the green dot on Alice's Contacts hamburger") { alice.shows(hasTestTag("navigation-dot-message")) }
        waitUntil("the hamburger's dot logged with the message") { "Hamburger dot: message, from game ${game.id.take(8)}" in AppLog.text() }
        alice.described("Open navigation").performClick()
        waitUntil("the green dot and the chat bubble on the game's side-menu row") {
            alice.showsIn("waiting-dot-message", row) && alice.showsIn("unread-chat-${game.id}", row)
        }
        alice.described("Close navigation").performClick()

        // The Games list's row carries the bubble; reading the message from its menu (LOB-148) takes it all away
        alice.auth.navigate(ShellDestination.GAMES)
        waitUntil("the chat bubble on Alice's Games list row") { alice.showsIn("unread-chat-${game.id}", "quick-continue-${game.id}") }
        alice.nodes(hasText(game.gameName)).onLast().performScrollTo().performTouchInput { longClick() }
        waitUntil("the game's menu with its unread count") { alice.shows(hasText("Chat · 1 unread")) }
        alice.text("Chat · 1 unread").performClick()
        waitUntil("Bob's message read in Alice's chat") { alice.showsText("Ready when you are") && alice.lobby.state.chatUnread[game.id] == null }
        alice.described("Close chat").performClick()
        waitUntil("no chat bubble left on the Games list") {
            !alice.lobby.state.chatOpen && alice.showsText(game.gameName) && !alice.shows(hasTestTag("unread-chat-${game.id}"))
        }
        alice.auth.navigate(ShellDestination.CONTACTS)
        waitUntil("Alice's Contacts") { alice.shows(hasTestTag("destination-title")) && alice.showsText("Contacts") }
        waitUntil("the hamburger's dot gone") { !alice.shows(hasTestTag("navigation-dot-message")) }
        alice.described("Open navigation").performClick()
        waitUntil("the side menu's game row") { alice.shows(hasTestTag(row)) }
        assertFalse(alice.showsIn("waiting-dot-message", row) || alice.showsIn("unread-chat-${game.id}", row),
            "no dot or bubble on the row once read: ${alice.screen()}")
    }
}
