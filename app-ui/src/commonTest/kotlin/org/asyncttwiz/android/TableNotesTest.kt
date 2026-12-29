package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TableNotesTest {
    // SYS-078: notes on the table show one at a time; a note told while another one shows waits for it and shows next,
    // never replacing it at once (the same text twice in a row: once)
    @Test fun aNoteToldWhileAnotherShowsWaitsForIt() {
        val other = "Your undo wasn't taken: the game moved on first."
        val routes = EngineTableRoutes("a", { null }, {}, { null })
        routes.tell(NOT_TAKEN)
        routes.tell(other)
        routes.tell(other)
        assertEquals(NOT_TAKEN, routes.note)
        routes.noteDone()
        assertEquals(other, routes.note)
        routes.noteDone()
        assertNull(routes.note)
    }
}
