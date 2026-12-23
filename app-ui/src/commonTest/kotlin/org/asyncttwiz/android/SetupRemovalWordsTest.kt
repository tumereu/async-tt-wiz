package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import kotlin.test.Test
import kotlin.test.assertEquals

class SetupRemovalWordsTest {
    private val game = GameSummary("g1", "Azure Spark", "2026-12-23T00:00:00Z", AccountIdentity("a", "alex"), AccountIdentity("b", "riley"),
        "round", "invitation", InvitationState.ACCEPTED)

    // LOB-026: an unstarted game is cancelled with its pending invitation
    @Test fun anUnstartedGameIsCancelled() {
        val words = SetupRemovalWords(game)
        assertEquals("Cancel game", words.action)
        assertEquals("cancel", words.icon)
        assertEquals("Cancel Azure Spark?", words.title)
        assertEquals("Removes this unstarted game and its pending invitation.", words.text)
    }

    // LOB-026 (owner, 2026-12-23): a game back in its lobby after a match is deleted for both, its finished matches kept in the stats
    @Test fun aGameWhoseMatchEndedIsDeleted() {
        val words = SetupRemovalWords(game.copy(matchesPlayed = true))
        assertEquals("Delete game", words.action)
        assertEquals("delete", words.icon)
        assertEquals("Delete Azure Spark?", words.title)
        assertEquals("Removes this game for both players. Its finished matches stay in your stats.", words.text)
    }
}
