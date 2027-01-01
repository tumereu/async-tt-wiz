package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val ScreenBackground = Color(0xfff7f8f9)
val ScreenBorder = Color(0xffcdd3dc)

// The extended Material set predates Symbols' crossed-swords glyph. Keep the same game motif,
// rather than substituting a video-game controller, alongside the standard outlined icons.
private val GameSwords by lazy {
    ImageVector.Builder("Games", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
            moveTo(3f, 3f); lineTo(7f, 4f); lineTo(19f, 17f); lineTo(17f, 19f); lineTo(4f, 7f); close()
            moveTo(21f, 3f); lineTo(17f, 4f); lineTo(5f, 17f); lineTo(7f, 19f); lineTo(20f, 7f); close()
            moveTo(3f, 15f); lineTo(9f, 21f); moveTo(15f, 21f); lineTo(21f, 15f)
            moveTo(3f, 21f); lineTo(6f, 18f); moveTo(18f, 18f); lineTo(21f, 21f)
        }
    }.build()
}

/** Non-table chrome deliberately has its own density; table controls keep their own theme. */
@Composable
fun ScreenTheme(content: @Composable () -> Unit) {
    fun type(size: Int, line: Int, bold: Boolean = false) = TextStyle(fontSize = size.sp, lineHeight = line.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xff087f7b), onPrimary = Color.White,
        primaryContainer = Color(0xffe1f1ec), onPrimaryContainer = Color(0xff203940),
        secondaryContainer = Color(0xffe1f1ec), background = ScreenBackground, surface = Color.White,
        surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceVariant = ScreenBackground,
        onSurface = Color(0xff20323c), onBackground = Color(0xff20323c), onSurfaceVariant = Color(0xff687d89),
        outline = Color(0xffb8ccca), outlineVariant = ScreenBorder, error = Color(0xffc62828)),
        typography = Typography(headlineSmall = type(24, 29, true), titleLarge = type(20, 24, true),
            titleMedium = type(18, 22, true), titleSmall = type(16, 20, true),
            bodyLarge = type(16, 20), bodyMedium = type(14, 20), bodySmall = type(12, 16),
            labelLarge = type(14, 18), labelMedium = type(12, 16, true), labelSmall = type(11, 14)),
        shapes = Shapes(extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(6.dp),
            medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(8.dp), extraLarge = RoundedCornerShape(8.dp)),
        content = content)
}

@Composable
fun ScreenButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(), content: @Composable RowScope.() -> Unit) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, shape = RoundedCornerShape(6.dp), colors = colors,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), content = content)
}

@Composable
fun ScreenOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled, shape = RoundedCornerShape(6.dp), colors = colors,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp), content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenIconButton(description: String, kind: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    TooltipBox(modifier = modifier, positionProvider = rememberHoldTipPosition(),
        tooltip = { PlainTooltip { Text(description) } }, state = rememberTooltipState()) {
    if (kind == "close") IconButton(onClick, Modifier.size(48.dp), enabled) { EntryIcon(description, kind) }
    else OutlinedIconButton(onClick, Modifier.size(48.dp), enabled, shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (danger) Color(0xffe1b7b7) else MaterialTheme.colorScheme.outline),
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor =
            if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)) {
        EntryIcon(description, kind)
    }
    }
}

/** An icon- or symbol-only control (I-D48): holding it shows [description], what it does, in a plain tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldTip(description: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // The outer Box takes the caller's layout modifiers (weight, align), which the tooltip's own layout doesn't pass on
    Box(modifier, propagateMinConstraints = true) {
        TooltipBox(positionProvider = rememberHoldTipPosition(),
            tooltip = { PlainTooltip { Text(description) } }, state = rememberTooltipState(), content = content)
    }
}

/** Busy feedback is always an overlay: showing it never remeasures or moves screen content. */
@Composable
fun ScreenBusyOverlay(message: String?, modifier: Modifier = Modifier.fillMaxSize(), content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        content()
        FloatingBusyPill(message, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
fun FloatingBusyPill(message: String?, modifier: Modifier = Modifier) {
    var lastMessage by remember { mutableStateOf(message.orEmpty()) }
    if (message != null) SideEffect { lastMessage = message }
    AnimatedVisibility(message != null, modifier.padding(16.dp).widthIn(max = 540.dp),
        enter = fadeIn(tween(250, easing = FastOutSlowInEasing)), exit = fadeOut(tween(250))) {
        Surface(shape = RoundedCornerShape(20.dp), shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.testTag("floating-busy-pill").semantics { liveRegion = LiveRegionMode.Polite }) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 2.dp)
                Text(lastMessage, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
}

@Composable
fun DeckThumbnail(reference: org.asyncttwiz.storage.ArtworkReference?, name: String,
    width: Dp = 28.dp, height: Dp = 40.dp) {
    Surface(Modifier.size(width, height), color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(2.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        if (reference?.printing != null || reference?.customUrl != null) {
            Box(contentAlignment = Alignment.Center) {
                Icon(screenIcon("cover"), name, Modifier.size(minOf(width, 20.dp)), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                CardArtwork(reference, "", width.value.toInt(), height.value.toInt(), Modifier.fillMaxSize())
            }
        } else Box(contentAlignment = Alignment.Center) {
            Icon(screenIcon("cover"), name, Modifier.size(minOf(width, 20.dp)), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The one title row of every regular screen: optional hamburger, title, trailing actions. */
@Composable
fun ScreenHeader(title: String, navigation: (() -> Unit)? = null, titleModifier: Modifier = Modifier,
    navigationDot: WaitingDot? = LocalNavigationDot.current, actions: @Composable RowScope.() -> Unit = {}) {
    // Fixed height: the title keeps its place whatever actions (or none) a screen shows.
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // WEB-003: the web client's on-screen Back (Android has the system's)
        LocalScreenBack.current?.let { back ->
            HoldTip("Back") { IconButton(onClick = back, Modifier.testTag("screen-back")) { EntryIcon("Back", "back") } }
        }
        // LOB-268: every hamburger carries the dot of what waits for you ([navigationDot]; the shell's, the open game or pod left out)
        if (navigation != null) WithNavigationDot(navigationDot) {
            HoldTip("Open navigation") { IconButton(onClick = navigation) { EntryIcon("Open navigation", "menu") } }
        }
        Text(title, Modifier.weight(1f).then(titleModifier), style = MaterialTheme.typography.titleLarge,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        actions()
    }
}

/** A list screen's single create action at the top right ("New game", "New pod", "Import deck", …). */
@Composable
fun ScreenCreateAction(label: String, icon: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true) {
    FilledTonalButton(onClick, modifier.heightIn(min = 40.dp), enabled, shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)) {
        EntryIcon(null, icon); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1)
    }
}

/** A 48dp field, with external labels, matching the compact mock forms without scaling text. */
@Composable
fun ScreenTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, singleLine: Boolean = true, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None, trailingIcon: (@Composable () -> Unit)? = null,
    placeholder: String? = null, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge, keyboardActions: KeyboardActions = KeyboardActions.Default) {
    BasicTextField(value, onValueChange, modifier.heightIn(min = 48.dp), enabled = enabled, singleLine = singleLine,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
        maxLines = maxLines, textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        decorationBox = { field -> ScreenTextFieldDecoration(value.isEmpty(), singleLine, placeholder, trailingIcon, field) })
}

/** [ScreenTextField] with selection control, e.g. for a dialog field that opens with its text selected. */
@Composable
fun ScreenTextField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, singleLine: Boolean = true, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge, keyboardActions: KeyboardActions = KeyboardActions.Default) {
    BasicTextField(value, onValueChange, modifier.heightIn(min = 48.dp), enabled = enabled, singleLine = singleLine,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        decorationBox = { field -> ScreenTextFieldDecoration(value.text.isEmpty(), singleLine, null, null, field) })
}

/**
 * [ScreenTextField] over a [TextFieldState], whose edits (the app's own too, a line break put in by a key handler) apply at
 * once to the text the next key types into (WEB-017's chat field). Up to [maxLines] lines tall, then it scrolls.
 */
@Composable
fun ScreenTextField(state: androidx.compose.foundation.text.input.TextFieldState, modifier: Modifier = Modifier,
    placeholder: String? = null, maxLines: Int = Int.MAX_VALUE, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: androidx.compose.foundation.text.input.KeyboardActionHandler? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge) {
    BasicTextField(state, modifier.heightIn(min = 48.dp), keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction,
        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        decorator = { field -> ScreenTextFieldDecoration(state.text.isEmpty(), false, placeholder, null, field) })
}

@Composable
private fun ScreenTextFieldDecoration(empty: Boolean, singleLine: Boolean, placeholder: String?,
    trailingIcon: (@Composable () -> Unit)?, field: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, ScreenBorder), color = Color.White) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 12.dp, end = if (trailingIcon == null) 12.dp else 0.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (empty && placeholder != null) Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant)
                field()
            }
            trailingIcon?.invoke()
        }
    }
}

/**
 * Regular-screen dialog. [title] gives every dialog the same heading; [close] adds a title-row ✕ (with that
 * description) only for dialogs without a cancel button. [actions] stay pinned below the scrolling content,
 * right aligned, main action last: use [DialogCancelButton] and [DialogMainButton]. [maxWidth]: how wide it may grow (a
 * landscape dialog laid out in two columns asks for more). [titleActions]: controls in the title row, before its ✕.
 */
@Composable
fun ScreenDialog(dismiss: () -> Unit, modifier: Modifier = Modifier, busyMessage: String? = null,
    error: String? = null, dismissError: () -> Unit = {}, title: String? = null, close: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null, maxWidth: Dp = 380.dp,
    titleActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {}) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        TrackGameDialogInput()
        // TBL-118: a dialog is a window of its own: its shakes' bubbles show in it
        val bubbles = rememberRefusalBubbles()
        ScreenTheme { CompositionLocalProvider(LocalRefusalBubbles provides bubbles) {
            Surface(modifier.padding(16.dp).widthIn(max = maxWidth).fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, ScreenBorder)) {
                Box {
                    Column(Modifier.imePadding()) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (actions == null) 16.dp else 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (title != null) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                titleActions?.invoke(this)
                                if (close != null) ScreenIconButton(close, "close", dismiss)
                            }
                            content()
                        }
                        if (actions != null) DialogActionsRow(Modifier.padding(16.dp), actions)
                    }
                    Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                        FloatingBusyPill(busyMessage)
                        FloatingTransientError(error, dismissError)
                    }
                    RefusalBubbleOverlay(bubbles, Modifier.matchParentSize())
                }
            }
        } }
    }
}

/** One bottom row of dialog actions, right aligned; the main action goes last. */
@Composable
fun DialogActionsRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

/** A button's content (I-D48, LOB-101): the [screenIcon] of [kind] and the label, never the text alone. */
@Composable
fun RowScope.ButtonLabel(kind: String, label: String) {
    Icon(screenIcon(kind), null, Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(label)
}

/** Dialog dismiss action: outlined, left of the main action; a cross before its text unless [icon] says otherwise. */
@Composable
fun DialogCancelButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: String = "close") {
    ScreenOutlinedButton(onClick, modifier, enabled) { ButtonLabel(icon, label) }
}

/** Dialog main action: filled, rightmost; red when it destroys or removes something. Its [icon] (a [screenIcon] kind)
 * is a check, or a bin when [danger], unless the call names a better one. */
@Composable
fun DialogMainButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    danger: Boolean = false, icon: String = if (danger) "delete" else "ready") {
    // WEB-048 (§6): on the desktop layout Enter presses the dialog's main button, the newest dialog's first; one that destroys or
    // removes something ([danger]) wants its click, so Enter does nothing there. Never while a text field has the keyboard.
    val currentClick by rememberUpdatedState(onClick)
    val currentEnabled by rememberUpdatedState(enabled)
    DesktopKeyboard.Listen(desktopLayout()) { key ->
        if (key.key != "Enter" || !key.down || key.textField) return@Listen false
        if (!key.repeat) {
            AppLog.info("keys", "Enter on the dialog's $label: ${when { danger -> "not for a removal, a click wants it"; !currentEnabled -> "greyed"; else -> "pressed" }}")
            if (currentEnabled && !danger) currentClick()
        }
        true
    }
    ScreenButton(onClick, modifier, enabled, colors = if (danger) ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White) else ButtonDefaults.buttonColors()) { ButtonLabel(icon, label) }
}

/** The web client's on-screen Back in screen headers (WEB-003); null where the platform has its own Back (Android). */
val LocalScreenBack = staticCompositionLocalOf<(() -> Unit)?> { null }

fun screenIcon(kind: String): ImageVector = when (kind) {
    "menu" -> Icons.Outlined.Menu
    "back" -> Icons.AutoMirrored.Outlined.ArrowBack
    "close" -> Icons.Outlined.Close
    "rotate" -> Icons.Outlined.Rotate90DegreesCw
    "cancel" -> Icons.Outlined.Cancel
    "decks" -> Icons.Outlined.Style
    "contacts" -> Icons.Outlined.PeopleOutline
    "pods" -> Icons.Outlined.TableRestaurant
    "more" -> Icons.Outlined.MoreVert
    "games" -> GameSwords
    "search" -> Icons.Outlined.Search
    "refresh" -> Icons.Outlined.Refresh
    "shuffle" -> Icons.Outlined.Shuffle
    "eye" -> Icons.Outlined.Visibility
    "eye-off" -> Icons.Outlined.VisibilityOff
    "person" -> Icons.Outlined.PersonAddAlt
    "key" -> Icons.Outlined.Key
    "edit" -> Icons.Outlined.Edit
    "rename" -> Icons.Outlined.DriveFileRenameOutline
    "prepare" -> Icons.Outlined.Tune
    "ready" -> Icons.Outlined.Check
    "pending" -> Icons.Outlined.HourglassEmpty
    "history" -> Icons.Outlined.History
    "withdraw" -> Icons.AutoMirrored.Outlined.Undo
    "chevron" -> Icons.Outlined.ChevronRight
    "chevron-left" -> Icons.Outlined.ChevronLeft
    "send" -> Icons.AutoMirrored.Outlined.Send
    "chat" -> Icons.AutoMirrored.Outlined.Chat
    "import" -> Icons.Outlined.ContentPaste
    "paste" -> Icons.Outlined.ContentPaste
    "download" -> Icons.Outlined.FileDownload
    "link" -> Icons.Outlined.Link
    "save" -> Icons.Outlined.Save
    "delete" -> Icons.Outlined.DeleteOutline
    "cover" -> Icons.Outlined.Image
    "email" -> Icons.Outlined.MailOutline
    "error" -> Icons.Outlined.ErrorOutline
    "logout" -> Icons.AutoMirrored.Outlined.Logout
    "settings" -> Icons.Outlined.Settings
    "stats" -> Icons.Outlined.BarChart
    "add" -> Icons.Outlined.Add
    "remove" -> Icons.Outlined.Remove
    "news" -> Icons.Outlined.AutoAwesome
    "report" -> Icons.Outlined.BugReport
    "sync" -> Icons.Outlined.Sync
    "presets" -> Icons.Outlined.Bookmarks
    "pack-grid" -> Icons.Outlined.GridView
    "chaos" -> Icons.Outlined.Casino
    "switch" -> Icons.Outlined.SwapHoriz
    "start" -> Icons.Outlined.PlayArrow
    "pass" -> Icons.AutoMirrored.Outlined.ArrowForward
    "take" -> Icons.Outlined.Download
    "notification-sound" -> Icons.Outlined.NotificationsActive
    else -> Icons.AutoMirrored.Outlined.Login
}
