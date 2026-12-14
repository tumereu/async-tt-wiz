package org.asyncttwiz.android

import org.asyncttwiz.protocol.DraftCopy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PodQuickLookTest {
    private val card = DraftCopy("copy:1", "def:1")

    // WEB-117 (full-verify 0.3.9: DesktopDraftTest saw no quick look again after a click): a press whose release the card never got
    // holds the quick look back only until the mouse moves with no button down
    @Test fun aMoveWithNoButtonDownEndsAPressWhoseReleaseWasMissed() {
        val look = PodQuickLook()
        look.over(card, true)
        look.press(true)
        look.moved(buttonsDown = true)
        assertTrue(look.pressed, "still pressed while a button is down")
        val releases = look.releases
        look.moved(buttonsDown = false)
        assertFalse(look.pressed, "a move with no button down lets the quick look come again")
        assertEquals(releases + 1, look.releases, "counted as a release, so the rest timer starts again")
        look.moved(buttonsDown = false)
        assertEquals(releases + 1, look.releases, "moves with nothing pressed change nothing")
    }
}
