package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay

val TimelineFaintInk = Color(0xff253d44).copy(alpha = .38f)
const val PLAYBACK_FLASH_HOLD_MILLIS = 300L

fun TimelinePlaybackStatus.icon(): ImageVector = when (this) {
    TimelinePlaybackStatus.PLAYING -> Icons.Outlined.PlayArrow
    TimelinePlaybackStatus.PAUSED -> Icons.Outlined.Pause
    TimelinePlaybackStatus.REWINDING -> Icons.Outlined.FastRewind
}
fun TimelinePlaybackStatus.label() = when (this) {
    TimelinePlaybackStatus.PLAYING -> "Playing"
    TimelinePlaybackStatus.PAUSED -> "Paused"
    TimelinePlaybackStatus.REWINDING -> "Rewinding"
}

/** The board centre while in timeline mode ([replay]: a replay's label instead, HIS-266). Purely visual: no pointer handlers. */
@Composable
fun TimelineCentreText(status: TimelinePlaybackStatus, replay: String? = null) {
    Column(if (replay != null) Modifier.padding(horizontal = 16.dp) else Modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompositionLocalProvider(LocalContentColor provides TimelineFaintInk) {
                if (replay != null) Icon(Icons.Outlined.Replay, null, Modifier.size(24.dp)) else TableChromeIcon("history")
                Text(replay ?: "Timeline mode", style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current,
                    textAlign = if (replay != null) androidx.compose.ui.text.style.TextAlign.Center else null)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(status.icon(), null, Modifier.size(20.dp), tint = TimelineFaintInk)
            Text(status.label(), style = MaterialTheme.typography.titleSmall, color = TimelineFaintInk)
        }
    }
}

/** What the corner shows for a change of [TimelinePlaybackStatus] (null: not in timeline mode).
 * A rewind stays shown; play/pause only flash; entering or leaving while paused shows nothing. */
fun playbackFlashFor(before: TimelinePlaybackStatus?, now: TimelinePlaybackStatus?): TimelinePlaybackStatus? = when (now) {
    before -> null
    TimelinePlaybackStatus.REWINDING, TimelinePlaybackStatus.PLAYING -> now
    TimelinePlaybackStatus.PAUSED, null ->
        if (before == TimelinePlaybackStatus.PLAYING || before == TimelinePlaybackStatus.REWINDING) TimelinePlaybackStatus.PAUSED else null
}

/** A large play/pause icon flashed in the board's top-right corner whenever playback starts or stops
 * (manual, auto-pause, end of playback); a running rewind shows constantly. Purely visual. */
@Composable
fun PlaybackStatusFlash(status: TimelinePlaybackStatus?, modifier: Modifier = Modifier) {
    var before by remember { mutableStateOf(status) }
    var shown by remember { mutableStateOf<TimelinePlaybackStatus?>(null) }
    LaunchedEffect(status) {
        val flash = playbackFlashFor(before, status)
        before = status
        shown = flash
        if (flash != null && flash != TimelinePlaybackStatus.REWINDING) {
            delay(PLAYBACK_FLASH_HOLD_MILLIS)
            shown = null
        }
    }
    Box(modifier, contentAlignment = Alignment.TopEnd) {
        InstantShowFadeOut(shown, Modifier.padding(8.dp)) { flash ->
            Icon(flash.icon(), null, Modifier.size(56.dp).testTag("playback-flash")
                .semantics { contentDescription = flash.label() }, tint = Color(0xff253d44).copy(alpha = .85f))
        }
    }
}

/** The test tag of the icon saying a held finger pauses the view. */
const val VIEW_PAUSED_TAG = "view-paused"

/** How quickly that icon fades in and out. */
private const val VIEW_PAUSED_FADE_MILLIS = 120

/** HIS-021, HIS-112, HIS-113: the pause icon in the board's top-right corner, where timeline mode's flash shows, while a held
 * finger pauses what the view is waiting on; a quick fade in and out. Purely visual. */
@Composable
fun ViewPausedIcon(paused: Boolean, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(paused, Modifier.padding(8.dp), androidx.compose.animation.fadeIn(tween(VIEW_PAUSED_FADE_MILLIS)),
            androidx.compose.animation.fadeOut(tween(VIEW_PAUSED_FADE_MILLIS))) {
            Icon(TimelinePlaybackStatus.PAUSED.icon(), null, Modifier.size(56.dp).testTag(VIEW_PAUSED_TAG)
                .semantics { contentDescription = "Paused while you hold" }, tint = Color(0xff253d44).copy(alpha = .85f))
        }
    }
}
