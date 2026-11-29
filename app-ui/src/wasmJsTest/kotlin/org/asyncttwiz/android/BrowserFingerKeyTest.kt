@file:OptIn(ExperimentalWasmJsInterop::class)

package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WEB-024, WEB-087 (prod reports YFJWGG, S2BBU5, owner 2026-11-29, Firefox on Windows: Alt showed and hid Firefox's menu bar,
 * resizing the window, so the table was laid out again in half-second frames and the panel's cards moved from row to row):
 * the page's key listeners ([jsListenKeys]) on real browser events.
 */
class BrowserFingerKeyTest {
    private companion object {
        /** Whether the app takes the next key event, and the modifiers let go that it was told of. */
        var takes = true
        val letGo = mutableListOf<String>()
        val installed by lazy {
            jsListenKeys({ _, _, _, _, _, _, _, _ -> takes }, lost = { _, _ -> },
                modifiers = { alt, _, _, _, what -> if (!alt) letGo += "Alt by $what" })
        }
    }

    // WEB-024 (YFJWGG, S2BBU5): an Alt whose press the app took keeps the browser's own Alt handling off on its key-up too,
    // also when the app had let it go meanwhile and doesn't take the key-up (Firefox's menu bar comes on that key-up)
    @Test fun theKeyUpOfATakenAltIsThePagesToo() {
        installed
        takes = true
        assertTrue(pageKey("Alt", down = true), "the press taken: its default off")
        takes = false
        assertTrue(pageKey("Alt", down = false), "its release too, though the app no longer holds it")
        // An Alt whose press the app didn't take (a text field had the keyboard) keeps the browser's handling
        assertFalse(pageKey("Alt", down = true))
        assertFalse(pageKey("Alt", down = false))
    }

    // WEB-087 (YFJWGG: the Inspect Alt opened closed again 1 to 6 ms later): a pointer move right after Alt went down that
    // says Alt is up doesn't let it go
    @Test fun aPointerMoveRightAfterAltWentDownDoesntLetItGo() {
        installed
        takes = true
        letGo.clear()
        pageKey("Alt", down = true)
        pagePointerMove(alt = false)
        assertEquals(emptyList(), letGo, "not let go by a move in its first moment")
        pageKey("Alt", down = false)
    }
}

/** A cancelable key event of [key] on the page; whether its default was prevented. */
private fun pageKey(key: String, down: Boolean): Boolean = js("""(() => {
    const event = new KeyboardEvent(down ? 'keydown' : 'keyup', { key: key, altKey: down && key === 'Alt', cancelable: true });
    window.dispatchEvent(event);
    return event.defaultPrevented;
})()""")

/** A mouse move on the page whose modifiers say whether Alt is held ([alt]). */
private fun pagePointerMove(alt: Boolean): Unit = js("""{
    window.dispatchEvent(new PointerEvent('pointermove', { altKey: alt, pointerType: 'mouse' }));
}""")
