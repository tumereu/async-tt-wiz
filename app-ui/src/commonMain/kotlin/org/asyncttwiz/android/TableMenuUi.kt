package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.appui.DialogDim

val MenuInk = Color(0xff263e39)
val MenuBorder = Color(0xffbaccc7)

private val tempPileName = Regex("temp [1-4]")

/** Semantic names, not font-dependent unicode. Values and P/T arithmetic remain actual text. */
fun menuIcon(name: String): ImageVector {
    // An entry marked experimental keeps its own icon
    val n = name.lowercase().removeSuffix(" (experimental)")
    return when {
        n == "timeline" -> Icons.Outlined.History
        n == "game log" -> Icons.AutoMirrored.Outlined.ListAlt
        n == "view deck" -> Icons.AutoMirrored.Outlined.ViewList
        n == "concede" -> Icons.Outlined.OutlinedFlag
        n == "send problem report" -> Icons.Outlined.BugReport
        n == "game settings" -> Icons.Outlined.Settings
        n == "autoplay" -> Icons.Outlined.Autorenew
        n == "clear answer" -> Icons.Outlined.DeleteOutline
        // Macros (owner 2026-12-06)
        n == "record macro" -> Icons.Filled.FiberManualRecord
        n == "macros" -> Icons.Outlined.Repeat
        n == "stop recording" || n == "stop" -> Icons.Outlined.StopCircle
        n == "delete macro" -> Icons.Outlined.DeleteOutline
        n == "review" -> Icons.Outlined.Checklist
        n.startsWith("repeat ×") -> Icons.Outlined.Repeat
        n == "ready" -> Icons.Outlined.CheckCircleOutline
        // Automatum's quick actions (CMB-028, CMB-029, CMB-034, TRN-059): each its own icon, before the generic matches
        n == "pass" -> Icons.AutoMirrored.Outlined.ArrowForward
        n == "no blocks" -> Icons.Outlined.RemoveModerator
        n == "commit blocks" -> Icons.Outlined.GppGood
        n == "clear" -> Icons.Outlined.ClearAll
        n.startsWith("rest →") -> Icons.Outlined.GpsFixed
        n.startsWith("commit attack") -> Icons.Outlined.TaskAlt
        n == "control" -> Icons.Outlined.Tune
        n == "skip if no choice" -> Icons.Outlined.FastForward
        n == "autotap mana" -> Icons.Outlined.WaterDrop
        n == "keep" -> Icons.Outlined.CheckCircleOutline
        n == "draw + go to main" -> Icons.Outlined.Download
        n == "go to attacks" -> Icons.Outlined.Gavel
        n == "skip combat" -> Icons.Outlined.FastForward
        n == "no attack" -> Icons.Outlined.Block
        n == "no blocks + next" -> Icons.Outlined.Shield
        n == "assume no blocks" -> Icons.Outlined.RemoveModerator
        n.startsWith("close player") || n == "close" || n.startsWith("close card") || n == "close pile" -> Icons.Outlined.Close
        n == "cancel" -> Icons.Outlined.Close
        n == "dismiss" -> Icons.Outlined.VisibilityOff
        n.startsWith("card actions") -> Icons.Outlined.MoreHoriz
        n.startsWith("increase") -> Icons.Outlined.Add
        n.startsWith("decrease") -> Icons.Outlined.Remove
        n == "declare blockers" -> Icons.Outlined.Shield
        "other side" in n || "reveal" in n -> Icons.Outlined.Visibility
        "inspect" in n || "view" in n || "contents" in n || n.startsWith("look") || n == "search" -> Icons.Outlined.ZoomIn
        "face down" in n || n.startsWith("manifest") -> Icons.Outlined.Flip
        "face up" in n -> Icons.Outlined.FlipToFront
        "printed face" in n || n == "switch face" -> Icons.Outlined.FlipCameraAndroid
        "reset corner" in n || n == "reset counters" -> Icons.Outlined.SettingsBackupRestore
        "keywords" in n -> Icons.Outlined.LocalOffer
        "note" in n -> Icons.AutoMirrored.Outlined.StickyNote2
        n.startsWith("owner") -> Icons.Outlined.PersonOutline
        n == "temp pile" || tempPileName.matches(n) || n.startsWith("all to temp") || n.startsWith("top to temp") -> Icons.Outlined.MoveToInbox
        n.startsWith("deal to target") -> Icons.Outlined.LocalFireDepartment
        "bottom" in n -> Icons.Outlined.VerticalAlignBottom
        "top" in n -> Icons.Outlined.VerticalAlignTop
        "graveyard" in n || n.startsWith("mill") || n.startsWith("discard") -> Icons.Outlined.Inventory2
        n == "cast" -> Icons.Outlined.AutoAwesome
        n == "play" -> PlayCardIcon
        "exile" in n -> Icons.Outlined.Block
        "clone" in n -> Icons.Outlined.ControlPointDuplicate
        "unlink" in n || n == "links" || "remove link" in n -> Icons.Outlined.LinkOff
        "link" in n -> Icons.Outlined.Link
        "ping" in n -> Icons.Outlined.AdsClick
        "remove stack" in n || "remove this effect" in n || "close combat" in n || "advance + close" in n -> Icons.Outlined.LayersClear
        "stack" in n -> Icons.Outlined.Layers
        "remove from combat" in n -> Icons.Outlined.RemoveCircleOutline
        "declare" in n -> Icons.Outlined.Gavel
        "remove token" in n -> Icons.Outlined.DeleteOutline
        n == "rotate card" || n == "rotate back" -> Icons.Outlined.Rotate90DegreesCw
        "untap" in n -> Icons.Outlined.Rotate90DegreesCcw
        "tap" == n || "tap selected" in n -> Icons.Outlined.Rotate90DegreesCw
        "select" in n -> MultipleSelectionIcon
        "battlefield" in n -> Icons.Outlined.TableRows
        "shuffle" in n || "return hand" in n || n.startsWith("mull") -> Icons.Outlined.Shuffle
        "suggest draw" in n || n == "draw game" -> Icons.Outlined.Handshake
        n.startsWith("draw") -> Icons.Outlined.Download
        "hand" in n -> HandCardsIcon
        "choose" in n || "beginning of combat" in n || "suggest my loss" in n || n == "suggest game end" || n == "my loss" -> Icons.Outlined.Flag
        "next step" in n -> Icons.Outlined.SkipNext
        "end turn" in n || "end opponent" in n -> Icons.AutoMirrored.Outlined.LastPage
        "upkeep" in n -> Icons.Outlined.HourglassTop
        "precombat" in n -> Icons.Outlined.LooksOne
        "postcombat" in n -> Icons.Outlined.LooksTwo
        "blockers" in n -> Icons.Outlined.Shield
        "first-strike" in n -> Icons.Outlined.Bolt
        "damage" in n -> Icons.Outlined.LocalFireDepartment
        "end of combat" in n -> Icons.Outlined.OutlinedFlag
        "end step" in n -> Icons.Outlined.Nightlight
        "cleanup" in n -> Icons.Outlined.CleaningServices
        "life" in n -> Icons.Outlined.FavoriteBorder
        "increase" in n || n == "+" -> Icons.Outlined.Add
        "decrease" in n || n == "−" -> Icons.Outlined.Remove
        "create combat" in n -> Icons.Outlined.AddBox
        "blank" in n -> Icons.Outlined.CropPortrait
        "token" in n -> Icons.Outlined.LibraryAdd
        "die" in n -> Icons.Outlined.Casino
        "coin" in n -> Icons.Outlined.Paid
        "win" in n -> Icons.Outlined.EmojiEvents
        "accept" in n || n == "set" -> Icons.Outlined.Check
        "more" in n -> Icons.Outlined.MoreHoriz
        "source" in n -> Icons.AutoMirrored.Outlined.OpenInNew
        "enlarge artwork" in n -> Icons.Outlined.ZoomIn
        "fit artwork" in n -> Icons.Outlined.FitScreen
        "previous face" in n -> Icons.Outlined.ChevronLeft
        "next face" in n -> Icons.Outlined.ChevronRight
        else -> Icons.AutoMirrored.Outlined.DriveFileMove
    }
}

@Composable
fun MenuIcon(name: String, modifier: Modifier = Modifier, tint: Color = MenuInk) {
    if (name in listOf("Reveal+Hand", "Reveal+Top", "Battlefield tapped")) Box(modifier.size(24.dp)) {
        Icon(when (name) {
            "Reveal+Hand" -> HandCardsIcon
            "Reveal+Top" -> Icons.Outlined.VerticalAlignTop
            else -> Icons.Outlined.CropPortrait
        }, null, Modifier.fillMaxSize().graphicsLayer { if (name == "Battlefield tapped") rotationZ = 90f }, tint = tint)
        Icon(if (name == "Battlefield tapped") Icons.Outlined.Rotate90DegreesCw else Icons.Outlined.Visibility,
            null, Modifier.size(11.dp).align(Alignment.BottomEnd), tint = tint)
    } else if (swordsIcon(name)) Box(modifier.size(24.dp)) {
        val n = name.lowercase()
        Icon(AppPlatform.current.swordsOutlined(), name, Modifier.fillMaxSize(), tint = tint)
        // The attack's own swords, badged: "+ tap" taps, "Rest →" adds every other creature
        val badge = when {
            "+ tap" in n -> Icons.Outlined.Rotate90DegreesCw
            n.startsWith("rest →") -> Icons.Outlined.Add
            else -> null
        }
        if (badge != null) Icon(badge, null, Modifier.size(10.dp).align(Alignment.BottomEnd), tint = tint)
    } else Icon(menuIcon(name), contentDescription = name, modifier = modifier.size(24.dp), tint = tint)
}

/** Attack-making names drawn as crossed swords: Declare …, and Automatum's "Rest → <target>" (CMB-028). */
fun swordsIcon(name: String): Boolean {
    val n = name.lowercase()
    return n.startsWith("rest →") || "declare" in n && n != "declare blockers"
}

/** Bounded context panel: wrap content, never reserve an empty fullscreen sheet. [footer]: what stays in sight under the scrolling
 * [content], however long that is. */
@Composable
fun TableMenuPanel(onDismiss: () -> Unit, width: Dp = 384.dp, title: String? = null,
    border: Color? = null, titleDescription: String? = title, titleColor: Color? = null,
    gap: Dp = 4.dp, contentPadding: Dp = 12.dp, footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MenuWindowDimming()
        val bubbles = rememberRefusalBubbles()
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val opacity by animateFloatAsState(if (entered) 1f else 0f, tween(80))
        BoxWithConstraints(Modifier.fillMaxSize().tableTapRelay().pointerInput(onDismiss) {
            detectTapGestures(onTap = { onDismiss() })
        }.windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = width).fillMaxWidth().padding(8.dp).heightIn(max = minOf(820.dp, maxHeight - 16.dp))
            .graphicsLayer { alpha = opacity }
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .semantics { titleDescription?.let { paneTitle = it } },
            color = Color.White, contentColor = MenuInk, shape = RoundedCornerShape(10.dp),
            border = border?.let { BorderStroke(2.dp, it) }, shadowElevation = 12.dp) {
            val scrolling: @Composable (Modifier) -> Unit = { place -> Column(place.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
                if (title != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (titleColor != null) {
                        Box(Modifier.size(24.dp).background(titleColor))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    ManualActionSquare("Close", "", bordered = false, onClick = onDismiss)
                }
                CompositionLocalProvider(LocalRefusalBubbles provides bubbles) { content() }
            } }
            if (footer == null) scrolling(Modifier.padding(contentPadding))
            else Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(gap)) {
                scrolling(Modifier.weight(1f, fill = false))
                CompositionLocalProvider(LocalRefusalBubbles provides bubbles) { footer() }
            }
        }
        // TBL-118: the panel is a window of its own: its shakes' bubbles show in it
        RefusalBubbleOverlay(bubbles, Modifier.matchParentSize())
        }
    }
}

@Composable
fun MenuWindowDimming() {
    TrackGameDialogInput()
    DialogDim(.28f)
}

@Composable
fun MenuButton(name: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    fill: Color? = null, refused: String? = null, onClick: () -> Unit) {
    ManualActionSquare(name, "", enabled, fill = fill, modifier = modifier, labelled = true, refused = refused, onClick = onClick)
}

/** [refused]: a greyed control Automatum doesn't allow now (I-D28, SYS-040: shown and greyed, never hidden): a tap
 * shakes it and holding it shows [refused], the reason (I-D46). */
data class MenuControl(val name: String, val enabled: Boolean = true, val selected: Boolean = false,
    val color: Color? = null, val refused: String? = null, val click: () -> Unit)


