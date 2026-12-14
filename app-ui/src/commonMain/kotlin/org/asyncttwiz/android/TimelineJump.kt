package org.asyncttwiz.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** HIS-272: what the step square says in timeline mode and the list's title. */
const val JUMP_TO_TURN = "Jump to a turn"

/**
 * HIS-272 (owner, 2026-11-29: jump by turn for long games): the timeline's turns ([events]' [TimelineTurn]s), the one
 * [cursor] is in marked, then "The end"; a tap moves to that turn's first event ([pick]; The end: the last event). While
 * older events aren't loaded ([complete] false) "Earlier turns" at the top loads the next older page ([earlier]).
 */
@Composable
fun TurnJumpDialog(events: List<HistoryTimelineEvent>, cursor: String, viewer: String, names: Map<String, String>,
    complete: Boolean, loading: Boolean, earlier: () -> Unit, pick: (String, String) -> Unit, dismiss: () -> Unit) {
    val turns = TimelineTurn.of(events)
    val current = TimelineTurn.at(events, turns, cursor)
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { current?.let { c -> list.scrollToItem((turns.indexOf(c) - 3).coerceAtLeast(0)) } }
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.testTag("turn-jump"),
        confirmButton = { TextButton(dismiss) { Text("Close") } },
        title = { Text(JUMP_TO_TURN) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), state = list) {
                if (!complete) item {
                    // SYS-211 (owner, 2026-12-01): loading, a spinner beside "Earlier turns"
                    JumpRow("Earlier turns", false, "turn-jump-earlier", loading) { if (!loading) earlier() }
                }
                items(turns, key = { it.eventId }) { turn ->
                    JumpRow(turn.label(viewer, names), turn == current, "turn-jump-${turn.number}") { pick(turn.eventId, turn.label(viewer, names)) }
                }
                events.lastOrNull()?.let { last -> item { JumpRow("The end", last.id == cursor, "turn-jump-end") { pick(last.id, "The end") } } }
            }
        })
}

@Composable
private fun JumpRow(text: String, marked: Boolean, tag: String, loading: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).testTag(tag).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(20.dp)) { if (marked) Icon(Icons.Outlined.Check, "Shown now", Modifier.size(20.dp)) }
        Text(text, fontWeight = if (marked) FontWeight.Bold else FontWeight.Normal)
        if (loading) LoadingSpinner(size = 18.dp)
    }
}
