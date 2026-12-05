package org.asyncttwiz.android

import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EntryStep
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.MainPress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HIS-101, HIS-119, HIS-120, HIS-099, HIS-076, HIS-168 (owner, 2026-11-08): a main button press on the record is an event of its player's timeline, in words. */
class MainExitTextTest {
    private fun pass(press: MainPress? = null) =
        GameEvent("e", "p", "a", EnginePart(0, listOf(EngineStep(Input.PassPriority(PlayerId("a")), emptyList()))), press = press)

    @Test fun aPressIsOnItsPlayersTimelineInWords() {
        assertFalse(EngineEventText.onTimeline(pass(), "a"), "any other pass isn't")
        assertTrue(EngineEventText.onTimeline(pass(MainPress.ToCombat), "a"))
        assertEquals("You went to combat", EngineEventText.timelineText(pass(MainPress.ToCombat), null, "a", emptyMap(), Departed.NONE))
        assertEquals("You went to the end step", EngineEventText.timelineText(pass(MainPress.ToEndStep), null, "a", emptyMap(), Departed.NONE))
        assertEquals("You ended the turn", EngineEventText.timelineText(pass(MainPress.EndTurn), null, "a", emptyMap(), Departed.NONE))
    }

    @Test fun theOtherPlayersPressShowsOnlyAsWhatItLedTo() {
        for (press in listOf(MainPress.ToCombat, MainPress.ToEndStep, MainPress.EndTurn))
            assertFalse(EngineEventText.onTimeline(pass(press), "b"), "$press")
    }

    @Test fun itsUndoSaysSo() {
        assertEquals("Undid: went to combat", EngineEventText.undid(pass(MainPress.ToCombat), null, "a", "a", emptyMap()))
        assertEquals("Alice undid: went to combat", EngineEventText.undid(pass(MainPress.ToCombat), null, "b", "a", mapOf("a" to "Alice")))
        assertEquals("Alice undid: went to the end step", EngineEventText.undid(pass(MainPress.ToEndStep), null, "b", "a", mapOf("a" to "Alice")))
        assertEquals("Undid: End turn", EngineEventText.undid(pass(MainPress.EndTurn), null, "a", "a", emptyMap()))
        assertEquals("Alice undid: End turn", EngineEventText.undid(pass(MainPress.EndTurn), null, "b", "a", mapOf("a" to "Alice")))
    }

    /** Bob's pass ([author] made it: Bob, or Alice's phone assuming it). */
    private fun bobsPass(author: String) = GameEvent("x", "p", author, EnginePart(0, listOf(EngineStep(Input.PassPriority(PlayerId("b")), emptyList(),
        assumedBy = PlayerId(author).takeIf { author != "b" }))))

    // HIS-119, HIS-274, HIS-099 (owner 2026-12-04): Bob's pass that took him into his blockers is an event of his timeline and an
    // Undo dialog point, "You went to blockers", whoever made it; Alice's timeline doesn't show it
    @Test fun anEntryPassIsOnlyOnItsPlayersTimelineInWords() {
        for (author in listOf("b", "a")) {
            val e = bobsPass(author)
            val entries = mapOf(e.id to EntryStep.Blockers)
            assertTrue(EngineEventText.onTimeline(e, "b", entries), "made by $author")
            assertEquals("You went to blockers", EngineEventText.timelineText(e, null, "b", emptyMap(), Departed.NONE, entries))
            assertFalse(EngineEventText.onTimeline(e, "a"), "Alice's device has no such entry")
        }
        assertEquals("Undid: went to blockers", EngineEventText.undid(bobsPass("a"), null, "b", "b", emptyMap(), EntryStep.Blockers))
        assertEquals(listOf("You went to attackers", "You went to blockers", "You went to damage", "You went to cleanup", "You went to your turn"),
            listOf(EntryStep.Attackers, EntryStep.Blockers, EntryStep.Damage, EntryStep.Cleanup, EntryStep.Untap).map { "You ${EngineEventText.wentInto(it)}" })
    }
}
