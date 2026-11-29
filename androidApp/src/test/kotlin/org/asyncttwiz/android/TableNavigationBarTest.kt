package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.asyncttwiz.appui.AppPlatform
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SYS-079, SYS-210 (owner, 2026-11-29, a player's request): on a phone with button navigation the game table shows the
 * navigation bar and leaves room for it, as other screens do, unless Settings → Table → "Hide navigation buttons" is on; with
 * gesture navigation the switch stays listed, greyed, saying why.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TableNavigationBarTest {
    @get:Rule val compose = createComposeRule()
    private val preferences get() = HideNavigationPreferences(AppPlatform.current)

    @Before @After fun off() { preferences.enabled = false }

    // SYS-079: the navigation bar shows on every screen with button navigation, on the table too unless Hide navigation buttons
    // is on; gestures keep it hidden everywhere
    @Test fun theTableShowsTheBarUnlessHidden() {
        assertTrue(SystemBars.navigationShown(table = false, buttonNavigation = true, hideOnTable = false))
        assertTrue(SystemBars.navigationShown(table = true, buttonNavigation = true, hideOnTable = false))
        assertFalse(SystemBars.navigationShown(table = true, buttonNavigation = true, hideOnTable = true))
        assertTrue(SystemBars.navigationShown(table = false, buttonNavigation = true, hideOnTable = true), "other screens keep it")
        assertFalse(SystemBars.navigationShown(table = false, buttonNavigation = false, hideOnTable = false))
        assertFalse(SystemBars.navigationShown(table = true, buttonNavigation = false, hideOnTable = false))
        assertTrue(tableNavigationShown(SystemNavigation.Buttons, hide = false))
        assertFalse(tableNavigationShown(SystemNavigation.Buttons, hide = true))
        assertFalse(tableNavigationShown(SystemNavigation.Gestures, hide = false))
        assertFalse(tableNavigationShown(null, hide = false), "a browser has no navigation bar")
    }

    private fun settings(navigation: SystemNavigation?) {
        compose.setContent {
            ScreenTheme {
                CompositionLocalProvider(LocalSystemNavigation provides navigation) {
                    Column(Modifier.fillMaxSize()) { SettingsSection("Table") { EdgeToEdgeSetting(); HideNavigationSetting() } }
                }
            }
        }
        compose.waitForIdle()
    }

    // SYS-210: with button navigation the switch sits under Edge to edge, off by default; a tap turns it on, kept on the device
    @Test fun theSwitchWithButtonNavigation() {
        settings(SystemNavigation.Buttons)
        compose.onNodeWithTag("hide-navigation-setting").assertIsEnabled().assertIsOff()
        compose.onNodeWithText("Hide navigation buttons").assertExists()
        compose.onNodeWithText("Your phone uses gesture navigation").assertDoesNotExist()
        captureShot("$SCREENSHOTS/settings/hide-navigation-buttons.png",
            "Settings → Table on a phone with button navigation: \"Hide navigation buttons\" under Edge to edge, off by default (choice: no line under it).")
        compose.onNodeWithTag("hide-navigation-setting").performClick()
        compose.onNodeWithTag("hide-navigation-setting").assertIsOn()
        assertTrue(preferences.enabled, "kept on the device")
    }

    // SYS-210: with gesture navigation the switch stays listed, greyed, saying why; a tap changes nothing
    @Test fun theSwitchWithGestureNavigation() {
        settings(SystemNavigation.Gestures)
        compose.onNodeWithTag("hide-navigation-setting").assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText("Your phone uses gesture navigation").assertExists()
        captureShot("$SCREENSHOTS/settings/hide-navigation-gestures.png",
            "Settings → Table on a phone with gesture navigation: \"Hide navigation buttons\" greyed, saying \"Your phone uses gesture navigation\".")
        compose.onNodeWithTag("hide-navigation-setting").performClick()
        assertFalse(preferences.enabled, "nothing changed")
    }

    // SYS-210: a browser has no navigation bar: no switch
    @Test fun noSwitchInABrowser() {
        settings(null)
        compose.onNodeWithTag("hide-navigation-setting").assertDoesNotExist()
        compose.onNodeWithTag("edge-to-edge-setting").assertExists()
    }

    /** Alice's table inside the screen's insets ([screenInsets]) with a navigation bar of [bar] dp on [side]; [room]: the table
     * shows the bar. The strip left for the bar is drawn dark, where Android draws its buttons. */
    private fun table(room: Boolean, bar: Int, side: String): Pair<androidx.compose.ui.geometry.Rect, androidx.compose.ui.geometry.Size> {
        val kit = EngineTableKit()
        kit.opening()
        var root: android.view.View? = null
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    root = LocalView.current
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize().background(Color(0xff101010))) {
                            Box(Modifier.fillMaxSize().screenInsets(tabletop = true, edgeToEdge = false, navigationRoom = room).testTag("table-room")) {
                                TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val view = checkNotNull(root)
            val activity = view.context as android.app.Activity
            WindowCompat.setDecorFitsSystemWindows(activity.window, false)
            val px = (bar * view.resources.displayMetrics.density).toInt()
            val insets = if (side == "bottom") Insets.of(0, 0, 0, px) else Insets.of(0, 0, px, 0)
            ViewCompat.dispatchApplyWindowInsets(activity.window.decorView,
                WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), insets).build())
        }
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag("table-room").fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().size
        return bounds to androidx.compose.ui.geometry.Size(screen.width.toFloat(), screen.height.toFloat())
    }

    // SYS-079 (owner, 2026-11-29): in portrait with button navigation the table ends above the navigation bar at the bottom
    @Test fun thePortraitTableLeavesRoomForTheBar() {
        val (table, screen) = table(room = true, bar = 48, side = "bottom")
        assertEquals(screen.height - 48f, table.bottom, 1f, "the bar's 48 dp left at the bottom: $table of $screen")
        assertEquals(screen.width, table.right, 1f)
        captureShot("$SCREENSHOTS/table/navigation-bar-portrait.png",
            "Alice's opening in portrait on a phone with button navigation: the table ends above the navigation bar's strip at the bottom (dark here; Android draws its buttons there).")
    }

    // SYS-079: in landscape the bar sits where Android puts it (here the right side), and the table leaves that strip
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun theLandscapeTableLeavesRoomForTheBar() {
        val (table, screen) = table(room = true, bar = 48, side = "right")
        assertEquals(screen.width - 48f, table.right, 1f, "the bar's 48 dp left at the side: $table of $screen")
        assertEquals(screen.height, table.bottom, 1f)
        captureShot("$SCREENSHOTS/table/navigation-bar-landscape.png",
            "Alice's opening in landscape on a phone with button navigation: the table ends before the navigation bar's strip on the right (dark here; Android draws its buttons there).")
    }

    // SYS-210: with Hide navigation buttons on the table takes the whole screen (the bar hidden; a swipe shows it over the table)
    @Test fun aHiddenBarLeavesNoRoom() {
        val (table, screen) = table(room = false, bar = 48, side = "bottom")
        assertEquals(screen.height, table.bottom, 1f, "the whole screen: $table of $screen")
    }
}
