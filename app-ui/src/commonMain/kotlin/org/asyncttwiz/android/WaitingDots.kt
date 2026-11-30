package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.GameLifecycle
import org.asyncttwiz.protocol.GameSummary
import org.asyncttwiz.protocol.PodAttention
import org.asyncttwiz.protocol.PodInvitation
import org.asyncttwiz.protocol.PodSummary

/**
 * LOB-267 (owner, 2026-11-22): what waits for you somewhere, as a dot's colour. Of several, the one of the highest [rank]
 * shows: your move over your pick over your deck to build or an unread message (both green).
 */
sealed class WaitingDot(val rank: Int, val color: Color, val tag: String) {
    /** Your move in a game (TRN-058), an invitation to you, or a pod challenge you can accept now. */
    data object Move : WaitingDot(3, Color(0xffe0393e), "move")
    /** Your pick in a pod, or an invitation to a pod (owner, 2026-11-25). */
    data object Pick : WaitingDot(2, Color(0xff2f7fe0), "pick")
    /** Your deck to build in a pod (DRF-013's "Build your deck"). */
    data object Build : WaitingDot(1, Color(0xff2f9e52), "build")
    /** LOB-267 (owner, 2026-11-30): unread chat messages (LOB-163) in a game's or a pod's chat: green, as [Build]. */
    data object Message : WaitingDot(1, Color(0xff2f9e52), "message")
}

/** LOB-267: [game]'s dot for [accountId]: your move in it, or an invitation (a pod challenge too) you can accept now; else
 * green while its chat holds [chatUnread] messages of the other player's you haven't read (owner, 2026-11-30). A challenge
 * held until you submit your deck (LOB-025) waits for nothing of yours yet. */
fun gameWaitingDot(game: GameSummary, accountId: String, chatUnread: Int = 0): WaitingDot? = when {
    game.lifecycle == GameLifecycle.ACTIVE && game.attentionHolder == accountId -> WaitingDot.Move
    incomingInvitation(game, accountId) && !game.invitationHeld -> WaitingDot.Move
    chatUnread > 0 -> WaitingDot.Message
    else -> null
}

/** LOB-267: [pod]'s dot: your pick, or your deck to build (DRF-013); else green while its chat holds messages of other
 * members you haven't read ([PodSummary.chatUnread], owner 2026-11-30). */
fun podWaitingDot(pod: PodSummary): WaitingDot? = when (pod.attention) {
    PodAttention.YOUR_PICK -> WaitingDot.Pick
    PodAttention.BUILD -> WaitingDot.Build
    PodAttention.NONE -> if (pod.chatUnread > 0) WaitingDot.Message else null
}

/** LOB-267 (owner, 2026-11-25): an invitation to a pod you are not in yet waits for you in blue, as a pick. */
val podInvitationWaitingDot: WaitingDot = WaitingDot.Pick

/** The hamburger's dot and what lights it ([why]: the game or pod, for the log). */
data class NavigationDot(val dot: WaitingDot, val why: String)

/**
 * LOB-268: the hamburger's one dot, in the highest colour of everything waiting for [accountId] in [games] (the games and
 * invitations), [pods] and [podInvitations] (to pods you are not in yet; blue, owner 2026-11-25), except the game ([openGame])
 * or pod ([openPod]) being looked at and (owner 2026-11-24) every game of the pod open, its challenges and its started games
 * alike, which that pod's own Games list shows; null when nothing waits. A game's unread messages ([gameUnread], by game id)
 * and a pod's light it green (owner, 2026-11-30).
 */
fun navigationDot(games: List<GameSummary>, pods: List<PodSummary>, podInvitations: List<PodInvitation>, accountId: String,
    openGame: String? = null, openPod: String? = null, gameUnread: Map<String, Int> = emptyMap()): NavigationDot? {
    val waiting = games.distinctBy { it.id }.filter { it.id != openGame && (openPod == null || it.podId != openPod) }.mapNotNull { game ->
        val unread = gameUnread[game.id] ?: 0
        gameWaitingDot(game, accountId, unread)?.let { dot -> NavigationDot(dot, "game ${game.id.take(8)} \"${game.gameName}\" (" +
            "${if (dot == WaitingDot.Message) "$unread unread messages" else if (game.lifecycle == GameLifecycle.ACTIVE) "your move"
                else if (game.podId != null) "pod challenge" else "invitation"})") }
    } + pods.distinctBy { it.id }.filter { it.id != openPod }.mapNotNull { pod ->
        podWaitingDot(pod)?.let { dot -> NavigationDot(dot, "pod ${pod.id.take(8)} \"${pod.name}\" (" +
            "${if (dot == WaitingDot.Message) "${pod.chatUnread} unread messages" else podStatus(pod)})") }
    } + podInvitations.distinctBy { it.podId }.filter { invite -> invite.podId != openPod && pods.none { it.id == invite.podId } }.map { invite ->
        NavigationDot(podInvitationWaitingDot, "pod ${invite.podId.take(8)} \"${invite.name}\" (invitation from ${invite.creator.username})")
    }
    return waiting.maxByOrNull { it.dot.rank }
}

/** LOB-268: the dot every hamburger shows (a screen's header, a game's table, a started pod's header, DRF-306, the card list
 * editors); the shell works it out with the game or pod open left out. */
val LocalNavigationDot = compositionLocalOf<WaitingDot?> { null }

/** LOB-267: the dot itself, the chat's unread dot's shape and size (LOB-163): a row's ("waiting-dot-…"), or with [hamburger]
 * the hamburger's ("navigation-dot-…"). */
@Composable
fun WaitingDotMark(dot: WaitingDot, modifier: Modifier = Modifier, hamburger: Boolean = false) {
    Box(modifier.testTag("${if (hamburger) "navigation" else "waiting"}-dot-${dot.tag}").size(6.dp).background(dot.color, CircleShape))
}

/** LOB-268: the hamburger's dot over the top right of its [button] (as the chat button's unread dot, LOB-163). */
@Composable
fun WithNavigationDot(dot: WaitingDot?, inset: Dp = 10.dp, button: @Composable () -> Unit) {
    Box {
        button()
        if (dot != null) WaitingDotMark(dot, Modifier.align(Alignment.TopEnd).padding(inset), hamburger = true)
    }
}

/** Owner, 2026-11-30: the small chat bubble a game's or pod's row carries while its chat holds [unread] messages you haven't
 * read (LOB-163), right after the row's name ("unread-chat-[id]"); nothing when none. */
@Composable
fun UnreadChatMark(unread: Int, id: String, modifier: Modifier = Modifier) {
    if (unread <= 0) return
    Icon(screenIcon("chat"), null, modifier.testTag("unread-chat-$id").size(14.dp)
        .semantics { contentDescription = "$unread unread messages" }, tint = OpponentTableColor)
}

/** A row's name on one line, shortened with … when it doesn't fit, with its [unread] messages' chat bubble ([UnreadChatMark])
 * right after it. */
@Composable
fun RowNameWithChat(name: String, unread: Int, id: String, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        RowName(name, Modifier.weight(1f, fill = false), fontWeight = fontWeight)
        UnreadChatMark(unread, id)
    }
}
