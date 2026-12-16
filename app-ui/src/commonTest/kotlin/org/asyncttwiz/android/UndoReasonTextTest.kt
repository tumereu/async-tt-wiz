package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals

/** HIS-209, HIS-107, HIS-089 (problem report JJY3ZY): the Undo dialog opened by the server's refusal says why in plain words. */
class UndoReasonTextTest {
    private val names = mapOf("a" to "Alice", "b" to "Bob")
    private fun text(reason: String, author: String = "b", event: String? = null) = undoReasonText(reason, author, event, "a", "Bob", names)

    // HIS-209, HIS-087: the other player's real input after the point, in the timeline's words of it
    @Test fun theOtherPlayersInputIsNamedByItsEvent() {
        assertEquals("After this point: Bob chose no · You may pay {1}. If you do, draw a card.",
            text("otherPlayersInput", event = "Bob chose no · You may pay {1}. If you do, draw a card."))
        assertEquals("Bob acted after this point.", text("otherPlayersInput"))
    }

    // HIS-087: something new shown to you, a random result (HIS-192), what they have seen of your assumption, a hidden source's choice
    @Test fun theOtherReasons() {
        assertEquals("You saw a new card after this point: You drew a card.", text("shown", "a", "You drew a card"))
        assertEquals("A random result came after this point.", text("random", "a"))
        assertEquals("Bob has seen what you assumed for them after this point.", text("confirmed", "a"))
        assertEquals("Bob has a choice from a card you can't see after this point.", text("hiddenSource"))
    }
}
