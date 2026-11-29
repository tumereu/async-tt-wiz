package org.asyncttwiz.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import org.asyncttwiz.protocol.DeckValidation
import org.asyncttwiz.protocol.GameLifecycle
import org.asyncttwiz.storage.StorageOpenFailure
import org.asyncttwiz.appui.AppPlatform

/** The only normal application entry point. Storage failure still gates account entry. */
class MainActivity : ComponentActivity() {
    /** Makes the app's [AuthViewModel] on the platform's services. */
    private val authFactory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = AuthViewModel(AppServices.current) as T
    }
    private val updates get() = ViewModelProvider(this)[AppUpdateViewModel::class.java]
    // ComponentActivity result APIs; the old Fragment that Firebase pulls in transitively is never used here.
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    private val installPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updates.permissionReturned(packageManager.canRequestPackageInstalls())
    }
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    // A successful install replaces this process, so any return means it was cancelled or failed.
    private val installer = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { updates.installerReturned() }
    private fun installUpdate(apk: java.io.File) {
        try {
            if (!packageManager.canRequestPackageInstalls()) {
                AppLog.info("update", "Asking for permission to install updates")
                updates.awaitingPermission(true)
                installPermission.launch(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:$packageName")))
            } else {
                AppLog.info("update", "Opening the installer")
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.updates", apk)
                installer.launch(android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        } catch (failure: RuntimeException) { updates.awaitingPermission(false); updates.installerFailed(failure) }
    }
    internal fun gameInput() = ViewModelProvider(this, authFactory)[AuthViewModel::class.java].heartbeat.input()
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        gameInput()
        return super.dispatchTouchEvent(event)
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        gameInput()
        return super.dispatchKeyEvent(event)
    }
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        gameInput()
        return super.dispatchGenericMotionEvent(event)
    }
    private var resumed by mutableStateOf(false)
    private var notificationRoute by mutableStateOf<ActivityRoute?>(null)
    private fun consumeActivityIntent(intent: android.content.Intent?) {
        if (intent?.action != "org.asyncttwiz.ACTIVITY") return
        val route = ActivityRoute.parse(intent.getStringExtra("account"), intent.getStringExtra("binding"),
            intent.getStringExtra("kind"), intent.getStringExtra("game"), intent.getStringExtra("identity"), intent.getStringExtra("pod"))
        setIntent(android.content.Intent(android.content.Intent.ACTION_MAIN).setClass(this, MainActivity::class.java))
        notificationRoute = route
    }
    private fun consumeResetIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_VIEW) return
        val link = intent.dataString
        // Retain only the parsed volatile controller secret, never the raw URI/extras in Activity state.
        setIntent(android.content.Intent(android.content.Intent.ACTION_MAIN).setClass(this, MainActivity::class.java))
        ViewModelProvider(this, authFactory)[AuthViewModel::class.java].reset.open(link)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        consumeActivityIntent(intent)
        consumeResetIntent(intent)
    }
    /** Whether the game table is shown: it hides the navigation bar too when "Hide navigation buttons" is on (SYS-079,
     * SYS-210). Set from composition. */
    private var tableShown = false
    private fun tableShown(shown: Boolean) {
        if (shown == tableShown) return
        tableShown = shown
        val buttons = SystemBars.buttonNavigation(this)
        if (shown) AppLog.info("display", "Table opens: ${if (buttons) "button" else "gesture"} navigation, Hide navigation buttons " +
            "${if (hideNavigationOnTable) "on" else "off"}: the navigation bar " +
            if (SystemBars.navigationShown(true, buttons, hideNavigationOnTable)) "shown, with room left for it" else "hidden")
        fullscreen()
    }
    /** SYS-210: Settings → Table → "Hide navigation buttons". Set from composition. */
    private var hideNavigationOnTable = false
    private fun tableHidesNavigation(on: Boolean) {
        if (on == hideNavigationOnTable) return
        hideNavigationOnTable = on
        if (tableShown) AppLog.info("display", "Hide navigation buttons ${if (on) "on" else "off"} on the table")
        fullscreen()
    }
    /** SYS-079: the phone's navigation (button or gesture), read again whenever the bars are set; told to the screens. */
    private val navigation = androidx.compose.runtime.mutableStateOf<SystemNavigation>(SystemNavigation.Buttons)
    /** SYS-085: whether the table is drawn into the camera's strip of the screen (Settings → Edge to edge). */
    private var edgeToEdge = false
    private fun tableEdgeToEdge(on: Boolean) {
        if (on == edgeToEdge) return
        edgeToEdge = on
        AppLog.info("display", "Table edge to edge ${if (on) "on" else "off"}")
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = SystemBars.cutoutMode(on)
        }
    }
    private fun fullscreen() {
        // API29 can retain a visible status bar after rotation despite the decor FULLSCREEN bit.
        if (android.os.Build.VERSION.SDK_INT < 30)
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val buttons = SystemBars.buttonNavigation(this)
        SystemBars.navigation(buttons).let { kind ->
            if (navigation.value != kind) { AppLog.info("display", "Navigation: ${if (buttons) "buttons" else "gestures"}"); navigation.value = kind }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
            // The screens leave room for it (the table too, while it shows it: safe drawing or navigation bar insets).
            if (SystemBars.navigationShown(tableShown, buttons, hideNavigationOnTable)) show(WindowInsetsCompat.Type.navigationBars())
            else hide(WindowInsetsCompat.Type.navigationBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // IME/system dialogs may reveal bars. Returning to the app restores immersive presentation.
        if (hasFocus) fullscreen()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        fullscreen()
        updates.foreground()
        updates.resumePermission(packageManager.canRequestPackageInstalls())
        ViewModelProvider(this, authFactory)[AuthViewModel::class.java].catalog.foreground()
        val auth = ViewModelProvider(this, authFactory)[AuthViewModel::class.java]
        auth.controller.foreground()
        // AuthViewModel owns socket/reconnect maintenance across configuration changes.
        // Resume only nudges that owner; it must never create a UI-owned connection.
        auth.lobby.foreground()
        auth.activity.foreground()
        PublicArtwork.current()?.wake("app opened")
    }

    override fun onPause() {
        resumed = false
        ViewModelProvider(this, authFactory)[AuthViewModel::class.java].lobby.background()
        AndroidActivityDelivery.get(this).display(ActivityScreen.NONE, false)
        ViewModelProvider(this, authFactory)[AuthViewModel::class.java].heartbeat.display(null, null)
        super.onPause()
    }

    override fun onStop() {
        // Going to the background (or closing) starts the waiting-game checks; a rotation is neither.
        if (!isChangingConfigurations) AndroidActivityDelivery.get(this).background()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = ViewModelProvider(this)[StorageViewModel::class.java]
        val auth = ViewModelProvider(this, authFactory)[AuthViewModel::class.java]
        val catalog = auth.catalog
        consumeActivityIntent(intent)
        consumeResetIntent(intent)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        fullscreen()
        setContent {
            MaterialTheme {
                LaunchedEffect(auth.lobby.state.connectionMessage) {
                    if (auth.lobby.state.connectionMessage == "Update the app to continue this game") updates.requireForRules()
                }
                if (updates.required || updates.initialCheck) {
                    AppUpdateScreen(updates, ::installUpdate)
                    return@MaterialTheme
                }
                val state = auth.controller.state
                val token = auth.controller.sessionToken()
                // Read in composition, not inside SideEffect, so opening a game/pod or resuming
                // reruns the effect below and clears that screen's notifications.
                val shown by remember { derivedStateOf {
                    ActivityScreen.of(auth.controller.state.destination, auth.lobby.state.selected, auth.pods.state)
                } }
                val activityScreen = shown
                // LOB-243: the open pod's last change (or the Pods list's pods), so news seen while it is open is told too
                val podVersion by remember { derivedStateOf { podSeenVersion(shown, auth.pods.state) } }
                val foreground = resumed
                SideEffect {
                    if (auth.lobby.state.detail == null) DebugJank.state("screen" to state.destination.name.lowercase())
                    if (!state.restoring && !state.busy) {
                        DebugCrashes.authenticated(if (state.account != null) token else null)
                        if (auth.activity.session(state.account?.accountId, token)) auth.activity.foreground()
                    }
                    val gameScreen = activityScreen.game
                    auth.activity.display(activityScreen, foreground)
                    auth.heartbeat.display(gameScreen?.takeIf { foreground }, token)
                    auth.podSeen.display(activityScreen, podVersion, token, foreground)
                    if (state.account != null) auth.activity.rememberPods(auth.pods.state.pods)
                    val route = notificationRoute
                    if (route != null && !state.restoring && !state.busy) {
                        notificationRoute = null
                        auth.openActivity(route)
                    }
                }
                // Prompts wait while the card records install (LOB-096), not after a failure
                val catalogBlocked = !catalog.state.ready && !catalog.state.failed
                val releaseNotes = remember { ReleaseNotePreferences(AppPlatform.current) }
                var whatsNew by remember { mutableStateOf(releaseNotes.unseen()) }
                // From the first frame (even over sign-in); catalog and permission prompts wait for it instead.
                if (ReleaseNotes.showDialog(whatsNew, notificationRoute != null, activityScreen))
                    WhatsNewDialog(whatsNew) { releaseNotes.markSeen(whatsNew); whatsNew = emptyList() }
                val permissionPrefs = remember { getSharedPreferences("notification-permission", 0) }
                var asked by remember { mutableStateOf(permissionPrefs.getBoolean("asked", false)) }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { auth.activity.foreground() }
                val alertsPrompt = whatsNew.isEmpty() && ActivityPermissionPrompt.shouldPrompt(android.os.Build.VERSION.SDK_INT, state.account != null,
                    state.destination, auth.lobby.state.selected, asked, catalogBlocked,
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                val reportChoices = remember { ReportChoiceStore(AppPlatform.current) }
                var reportChoice by remember { mutableStateOf(reportChoices.choice) }
                if (alertsPrompt) {
                    fun dismiss() { asked = true; permissionPrefs.edit().putBoolean("asked", true).apply() }
                    ScreenDialog({ dismiss() }, title = "Invitation, game and draft alerts", actions = {
                        DialogCancelButton("Not now", { dismiss() })
                        DialogMainButton("Enable alerts", { dismiss(); permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) })
                    }) {
                        Text("Enable Android notifications for invitations, opponent activity and drafts? You can change each channel in Android settings.")
                    }
                } else if (ReportPrompt.shouldPrompt(Diagnostics.alwaysOn, reportChoice, state.account != null, state.destination,
                        auth.lobby.state.selected, whatsNew.isNotEmpty() || catalogBlocked || notificationRoute != null)) {
                    // LOB-104: asked once; closing the dialog counts as "No thanks".
                    ReportsPromptDialog { on -> Diagnostics.choose(on); reportChoice = reportChoices.choice }
                }
                // Always attached: reports can be turned on at any time; drawn() records only while they are on.
                Surface(Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    // A completed content draw, not Choreographer's pre-draw frame timestamp.
                    DebugLatency.drawn()
                }) {
                    if (storage.state == StorageState.Ready) {
                        // I-D51: Automatum support icons work lists out with the device's card definitions.
                        androidx.compose.runtime.CompositionLocalProvider(LocalCardListSupport provides auth.cardListSupport,
                            LocalCardMarks provides auth.cardMarks, LocalSystemNavigation provides navigation.value) {
                        AccountEntry(auth.controller, auth.reset, catalog, auth.deckImport, auth.decks, auth.lobby, auth.cubes, exit = ::finish, pods = auth.pods,
                            tableShown = ::tableShown, tableHidesNavigation = ::tableHidesNavigation, tableEdgeToEdge = ::tableEdgeToEdge)
                        }
                    }
                    else Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Async Tabletop Wizards", style = MaterialTheme.typography.headlineSmall)
                        Text("Specialized tabletop simulator for asynchronous wizardry")
                        when (val state = storage.state) {
                            StorageState.Opening -> Text("Opening local storage…")
                            StorageState.Ready -> Unit
                            is StorageState.Failed -> {
                                Text(if (state.reason == StorageOpenFailure.UNSUPPORTED_VERSION)
                                    "Local data needs a newer app. Update the app without uninstalling."
                                else "Local storage could not be opened. Your data has not been erased.")
                                Button(onClick = storage::retry) { Text("Retry") }
                            }
                        }
                    }
                }
            }
        }
    }
}
