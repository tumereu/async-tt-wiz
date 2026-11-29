@file:OptIn(ExperimentalWasmJsInterop::class)

package org.asyncttwiz.android

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WEB-024, WEB-087 (prod reports YFJWGG, S2BBU5, owner 2026-11-29, Firefox on Windows: Alt showed and hid Firefox's menu bar,
 * resizing the window, so the table was laid out again in half-second frames and the panel's cards moved from row to row):
 * the page's key listeners ([jsListenKeys]) on real browser events, on a clock the test sets.
 */
class BrowserFingerKeyTest {
    private companion object {
        /** Whether the app takes the next key event; the modifiers the app was told of, as held or not; the clock (ms). */
        var takes = true
        val told = mutableListOf<String>()
        var now = 0.0
        val installed by lazy {
            jsListenKeys({ _, _, _, _, _, _, _, _ -> takes }, lost = { _, _ -> },
                modifiers = { alt, shift, _, _, what -> told += "alt=$alt shift=$shift by $what" }, clock = { now })
        }
    }

    @BeforeTest fun fresh() {
        installed
        // The page starts with no key down: the window losing the focus lets every key go
        pageBlur()
        takes = true
        told.clear()
        now = 1_000.0
    }

    // WEB-024 (YFJWGG, S2BBU5): an Alt whose press the app took keeps the browser's own Alt handling off on its key-up too,
    // also when the app had let it go meanwhile and doesn't take the key-up (Firefox's menu bar comes on that key-up)
    @Test fun theKeyUpOfATakenAltIsThePagesToo() {
        assertTrue(pageKey("Alt", down = true), "the press taken: its default off")
        takes = false
        assertTrue(pageKey("Alt", down = false), "its release too, though the app no longer holds it")
        // An Alt whose press the app didn't take (a text field had the keyboard) keeps the browser's handling
        assertFalse(pageKey("Alt", down = true))
        assertFalse(pageKey("Alt", down = false))
    }

    // WEB-024: a taken Alt's key-up after the page was hidden and shown again is the browser's: the hidden page let it go
    @Test fun hidingThePageForgetsATakenAlt() {
        pageKey("Alt", down = true)
        pageHidden()
        takes = false
        assertFalse(pageKey("Alt", down = false), "no Alt of the page's left down")
    }

    // WEB-087 (YFJWGG: the Inspect Alt opened closed again 1 to 6 ms later): a pointer move in the first moment after Alt went
    // down that says it is up doesn't let it go; one after that moment does
    @Test fun aMoveWithoutAltLetsItGoOnlyAfterItsFirstMoment() {
        pageKey("Alt", down = true)
        now += 5
        pagePointerMove(alt = false)
        assertEquals(emptyList(), told, "not let go by a move in its first moment")
        now += 200
        pagePointerMove(alt = false)
        assertEquals(listOf("alt=false shift=false by a pointer move"), told, "let go by a move later without it")
    }

    // WEB-087: a press after a key-up that never came (the page still thought Alt down) has its own first moment
    @Test fun aNewPressAfterALostKeyUpHasItsOwnFirstMoment() {
        pageKey("Alt", down = true)
        now += 5_000
        pageKey("Alt", down = true)
        now += 5
        pagePointerMove(alt = false)
        assertEquals(emptyList(), told, "the second press's first moment")
    }

    // WEB-087: a Shift whose key-up was lost, let go by a move right after Alt went down, tells the app Alt is still held
    @Test fun anotherKeyLetGoInAltsFirstMomentLeavesAltHeld() {
        pageKey("Shift", down = true)
        now += 5_000
        pageKey("Alt", down = true)
        now += 5
        pagePointerMove(alt = false)
        assertEquals(listOf("alt=true shift=false by a pointer move"), told, "Shift let go, Alt told as held")
    }
}

/** A cancelable key event of [key] on the page; whether its default was prevented. */
private fun pageKey(key: String, down: Boolean): Boolean = js("""(() => {
    const event = new KeyboardEvent(down ? 'keydown' : 'keyup', { key: key, altKey: down && key === 'Alt', cancelable: true });
    window.dispatchEvent(event);
    return event.defaultPrevented;
})()""")

/** A mouse move on the page whose modifiers say whether Alt is held ([alt]); Shift isn't. */
private fun pagePointerMove(alt: Boolean): Unit = js("""{
    window.dispatchEvent(new PointerEvent('pointermove', { altKey: alt, pointerType: 'mouse' }));
}""")

/** The window loses the focus. */
private fun pageBlur(): Unit = js("window.dispatchEvent(new Event('blur'))")

/** The page is hidden (another tab shows). */
private fun pageHidden(): Unit = js("""{
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    delete document.visibilityState;
}""")
