package org.asyncttwiz.android

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SystemBarsTest {
    // SYS-079, SYS-210 (owner, 2026-11-29): button navigation shows the navigation bar everywhere, the game table too unless
    // Hide navigation buttons is on; gestures keep it hidden
    @Test fun navigationBarShowsWithButtonNavigationUnlessTheTableHidesIt() {
        assertTrue(SystemBars.navigationShown(table = false, buttonNavigation = true, hideOnTable = true))
        assertTrue(SystemBars.navigationShown(table = true, buttonNavigation = true, hideOnTable = false))
        assertFalse(SystemBars.navigationShown(table = true, buttonNavigation = true, hideOnTable = true))
        assertFalse(SystemBars.navigationShown(table = false, buttonNavigation = false, hideOnTable = false))
        assertFalse(SystemBars.navigationShown(table = true, buttonNavigation = false, hideOnTable = false))
        kotlin.test.assertEquals(SystemNavigation.Buttons, SystemBars.navigation(true))
        kotlin.test.assertEquals(SystemNavigation.Gestures, SystemBars.navigation(false))
    }

    // SYS-079: three and two buttons are button navigation; a phone that doesn't say (before Android 10) has buttons
    @Test fun navigationModeSettingTellsButtonsFromGestures() {
        assertTrue(SystemBars.buttonNavigation(0))
        assertTrue(SystemBars.buttonNavigation(1))
        assertFalse(SystemBars.buttonNavigation(2))
        assertTrue(SystemBars.buttonNavigation(null as Int?))
    }

    // SYS-085: the table edge to edge reaches into the camera's strip on the short edges; otherwise Android's default
    @Test fun edgeToEdgeDrawsIntoTheCameraStrip() {
        kotlin.test.assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, SystemBars.cutoutMode(true))
        kotlin.test.assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT, SystemBars.cutoutMode(false))
    }
}
