package org.asyncttwiz.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * WEB-143 (owner 2026-11-29: in the desktop layout texts about the pointer say "click", not "tap"): the words of a text about
 * the pointer for the layout it shows in. The phone layout taps and holds; the desktop layout clicks and rests the pointer on
 * things (a hold's tooltip, WEB-028) or holds Alt over a card (WEB-024). MTG's tapping ("tap a creature of yours", {T},
 * "tapped") is never one of these and keeps its words.
 */
object PointerWords {
    /** Whether the desktop layout is drawn now ([rememberAppLayout] keeps it), for texts made outside composition. */
    var desktop by mutableStateOf(false)

    /** "Click" in the desktop layout, "Tap" in the phone layout (lowercase inside a sentence). */
    fun tap(desktop: Boolean = this.desktop, lower: Boolean = false): String =
        (if (desktop) "Click" else "Tap").let { if (lower) it.lowercase() else it }
}
