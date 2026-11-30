package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The "Waiting for you" dots (owner, 2026-11-22). */
class WaitingDotsTest {
    private val me = AccountIdentity("me", "alex")
    private val them = AccountIdentity("them", "riley")
    private fun game(id: String, lifecycle: GameLifecycle = GameLifecycle.ACTIVE, holder: String? = null,
        inviter: AccountIdentity = them, state: InvitationState = InvitationState.ACCEPTED, held: Boolean = false, pod: String? = null) =
        GameSummary(id, "Game $id", "2026-11-22T10:00:00Z", inviter, if (inviter == me) them else me, "round", "inv-$id",
            state, lifecycle, attentionHolder = holder, podId = pod, podName = pod?.let { "Pod $it" }, invitationHeld = held)
    private fun invitation(id: String, inviter: AccountIdentity = them, held: Boolean = false, pod: String? = null) =
        game(id, GameLifecycle.LOBBY, inviter = inviter, state = InvitationState.PENDING, held = held, pod = pod)
    private fun pod(id: String, attention: PodAttention) = PodSummary(id, "Pod $id", PodPhase.DRAFTING, them, listOf(me, them),
        attention, 1, "2026-11-22T10:00:00Z")

    // LOB-267: red for your move, an invitation to you or a pod challenge you can accept now; nothing for a challenge held
    // until you submit your deck, an invitation you sent, or a game waiting for the other player
    @Test fun gamesLightRedWhenTheyWaitForYou() {
        assertEquals(WaitingDot.Move, gameWaitingDot(game("move", holder = me.accountId), me.accountId))
        assertNull(gameWaitingDot(game("theirs", holder = them.accountId), me.accountId))
        assertEquals(WaitingDot.Move, gameWaitingDot(invitation("invite"), me.accountId))
        assertEquals(WaitingDot.Move, gameWaitingDot(invitation("challenge", pod = "p"), me.accountId))
        assertNull(gameWaitingDot(invitation("held", held = true, pod = "p"), me.accountId))
        assertNull(gameWaitingDot(invitation("sent", inviter = me), me.accountId))
        assertNull(gameWaitingDot(game("setup", GameLifecycle.LOBBY), me.accountId))
    }

    // LOB-267: blue for your pick, green for your deck to build (DRF-013)
    @Test fun podsLightBlueForAPickAndGreenForABuild() {
        assertEquals(WaitingDot.Pick, podWaitingDot(pod("pick", PodAttention.YOUR_PICK)))
        assertEquals(WaitingDot.Build, podWaitingDot(pod("build", PodAttention.BUILD)))
        assertNull(podWaitingDot(pod("none", PodAttention.NONE)))
    }

    // LOB-267, LOB-268: the hamburger shows the highest colour (move over pick over build) of everything but the game or pod open
    @Test fun theHamburgerShowsTheHighestColourOfEverythingButWhatIsOpen() {
        val move = game("move", holder = me.accountId)
        val pick = pod("pick", PodAttention.YOUR_PICK)
        val build = pod("build", PodAttention.BUILD)
        assertEquals(WaitingDot.Move, navigationDot(listOf(move), listOf(build, pick), emptyList(), me.accountId)?.dot)
        assertEquals(WaitingDot.Pick, navigationDot(listOf(move), listOf(build, pick), emptyList(), me.accountId, openGame = move.id)?.dot)
        assertEquals(WaitingDot.Build, navigationDot(listOf(move), listOf(build, pick), emptyList(), me.accountId, openGame = move.id, openPod = pick.id)?.dot)
        assertNull(navigationDot(listOf(move), listOf(build), emptyList(), me.accountId, openGame = move.id, openPod = build.id))
        assertNull(navigationDot(emptyList(), emptyList(), emptyList(), me.accountId))
        // A pod's games light the hamburger everywhere but in their own pod, whose Games list shows them (owner 2026-11-24):
        // its challenges and your move in its started games alike
        val challenge = invitation("challenge", pod = pick.id)
        assertEquals(WaitingDot.Move, navigationDot(listOf(challenge), listOf(pick), emptyList(), me.accountId)?.dot)
        assertEquals(WaitingDot.Move, navigationDot(listOf(challenge), listOf(pick, build), emptyList(), me.accountId, openPod = build.id)?.dot)
        assertNull(navigationDot(listOf(challenge), listOf(pick), emptyList(), me.accountId, openPod = pick.id))
        assertEquals(WaitingDot.Build, navigationDot(listOf(challenge), listOf(pick, build), emptyList(), me.accountId, openPod = pick.id)?.dot)
        val podMove = game("podMove", holder = me.accountId, pod = pick.id)
        assertNull(navigationDot(listOf(podMove), listOf(pick), emptyList(), me.accountId, openPod = pick.id))
        assertEquals(WaitingDot.Move, navigationDot(listOf(podMove), listOf(pick, build), emptyList(), me.accountId, openPod = build.id)?.dot)
        // The log names what lights it
        assertEquals("game move \"Game move\" (your move)", navigationDot(listOf(move), listOf(pick), emptyList(), me.accountId)?.why)
        assertEquals("pod pick \"Pod pick\" (Your pick · 1 pack)", navigationDot(emptyList(), listOf(pick), emptyList(), me.accountId)?.why)
    }

    // LOB-267, LOB-268, LOB-163 (owner, 2026-11-30): unread chat messages in a game's or a pod's chat wait for you in green,
    // below a move or a pick; none once read, and none from the game or pod open
    @Test fun unreadMessagesLightGreen() {
        val theirs = game("theirs", holder = them.accountId)
        assertEquals(WaitingDot.Message, gameWaitingDot(theirs, me.accountId, chatUnread = 2))
        assertNull(gameWaitingDot(theirs, me.accountId, chatUnread = 0))
        assertEquals(WaitingDot.Move, gameWaitingDot(game("move", holder = me.accountId), me.accountId, chatUnread = 2))
        assertEquals(WaitingDot.Message.color, WaitingDot.Build.color)
        val chatty = pod("chatty", PodAttention.NONE).copy(chatUnread = 1)
        assertEquals(WaitingDot.Message, podWaitingDot(chatty))
        assertEquals(WaitingDot.Pick, podWaitingDot(pod("pick", PodAttention.YOUR_PICK).copy(chatUnread = 1)))

        val unread = mapOf(theirs.id to 2)
        assertEquals(WaitingDot.Message, navigationDot(listOf(theirs), emptyList(), emptyList(), me.accountId, gameUnread = unread)?.dot)
        assertEquals("game theirs \"Game theirs\" (2 unread messages)",
            navigationDot(listOf(theirs), emptyList(), emptyList(), me.accountId, gameUnread = unread)?.why)
        assertNull(navigationDot(listOf(theirs), emptyList(), emptyList(), me.accountId, openGame = theirs.id, gameUnread = unread))
        assertNull(navigationDot(listOf(theirs), emptyList(), emptyList(), me.accountId))
        assertEquals(WaitingDot.Message, navigationDot(emptyList(), listOf(chatty), emptyList(), me.accountId)?.dot)
        assertNull(navigationDot(emptyList(), listOf(chatty), emptyList(), me.accountId, openPod = chatty.id))
        assertEquals(WaitingDot.Pick, navigationDot(listOf(theirs), listOf(pod("pick", PodAttention.YOUR_PICK)), emptyList(),
            me.accountId, gameUnread = unread)?.dot)
    }
}
