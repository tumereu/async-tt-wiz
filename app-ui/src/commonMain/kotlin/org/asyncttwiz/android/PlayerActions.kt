package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.*

/** LOB-139, TRN-030: what your own Life panel's quick messages do ([send], a plain chat message) and its Write button
 * ([write], opening the chat); the chips are greyed unless [enabled] (a message could go now). */
data class TableQuickChat(val enabled: Boolean, val send: (String) -> Unit, val write: () -> Unit)

val LocalTableQuickChat = compositionLocalOf<TableQuickChat?> { null }

/**
 * The Life panel of [accountId] (TRN-030), opened by tapping their life square. Life itself shows only on the square
 * (only the rules change it, I-D52), so the panel holds what else there is: for the other player, titled with their
 * name, their presence line (TRN-043); your own, titled "Quick messages", the quick messages and Write (LOB-139).
 */
@Composable
fun PlayerPanel(state: TableBoard, accountId: String, viewer: String, close: () -> Unit) {
    val player = state.board.players.singleOrNull { it.accountId == accountId } ?: return
    val own = player.accountId == viewer
    val quick = LocalTableQuickChat.current
    val names = LocalPlayerNames.current
    val title = if (own) "Quick messages"
        else remember(names, accountId) { org.asyncttwiz.automatum.PlayerNames.of(names.orEmpty(), accountId, "The other player", "PlayerPanel") }
    InlinePopupPanel(close, title = title) {
        // TRN-043 (owner, 2026-12-15): their presence not known yet reads "Not seen yet", so the panel is never empty
        val presence = LocalOpponentPresence.current
        if (!own && presence != null) PlayerStatusLabel(rememberPresenceLine(presence), dot = rememberPresenceDot(presence)?.color)
        else if (!own) PlayerStatusLabel(PresenceText.NOT_SEEN, dot = PresenceDot.OFFLINE.color)
        if (own && quick != null) QuickMessages(quick, close)
    }
}

/** LOB-139: the six quick messages as chips, each sent with one tap (closing the panel), and the icon-only Write. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickMessages(quick: TableQuickChat, close: () -> Unit) {
    val color = LocalInlinePopupColor.current
    FlowRow(Modifier.widthIn(max = 344.dp).semantics { contentDescription = "Quick messages" },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (text in QuickChatMessages) RingPress(MenuControl(text, quick.enabled) { quick.send(text); close() },
            Modifier.heightIn(min = 40.dp), color) {
            Text(text, Modifier.padding(horizontal = 10.dp), color = MenuInk.copy(alpha = if (quick.enabled) 1f else .38f),
                style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        // SYS-045: icon only, holding it names it; the last item of the chips' flow, as tall as they are
        RingPress(MenuControl("Write a message") { close(); quick.write() }, Modifier.size(40.dp), color) {
            Icon(Icons.Outlined.Edit, null, tint = color)
        }
    }
}

/** Popups float over the table without a sheet, so plain text needs its own backing to stay readable. */
@Composable
private fun PlayerStatusLabel(text: String, dot: Color? = null) {
    Surface(shape = RoundedCornerShape(4.dp), color = Color.White, border = BorderStroke(1.dp, LocalInlinePopupColor.current.copy(alpha = .4f))) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // The same dot as on the life square, so the line explains what its colour means.
            if (dot != null) Box(Modifier.padding(end = 6.dp).size(8.dp).background(dot, CircleShape))
            Text(text, style = MaterialTheme.typography.labelMedium, color = MenuInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
