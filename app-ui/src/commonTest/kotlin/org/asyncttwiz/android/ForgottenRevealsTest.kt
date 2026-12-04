package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals

/** HIS-110 (review of problem report E9UCDK): the reveals a table's OK dismissed are forgotten once taken back, as the device forgets them. */
class ForgottenRevealsTest {
    // HIS-110: a dismissed reveal whose event left the shown line is forgotten (should it come back it opens again); one on the line, or
    // still held by the device (its dismissal on its way, a game loaded at its event), is kept
    @Test fun onlyRevealsTakenBackAreForgotten() {
        val dismissed = listOf("e1#0", "e1#1", "e2#0", "e3#0")
        assertEquals(listOf("e2#0"), forgottenReveals(dismissed, onLine = setOf("e1"), held = "e3#0"))
        assertEquals(emptyList(), forgottenReveals(dismissed, onLine = setOf("e1", "e2", "e3"), held = null))
    }
}
