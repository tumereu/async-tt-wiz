package org.asyncttwiz.android

import org.asyncttwiz.protocol.AccountIdentity
import org.asyncttwiz.protocol.HistoryIcon
import org.asyncttwiz.protocol.MatchEnding
import org.asyncttwiz.protocol.MatchPlayer
import org.asyncttwiz.protocol.MatchRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Timeline mode's tools for long games (owner, 2026-11-29), shared with replays: turns, the scrubber and the speed. */
class TimelineLongGamesTest {
    private fun event(id: String, turn: Int?, player: String? = null, newTurn: Boolean = false) = HistoryTimelineEvent(id, HistoryIcon.UNKNOWN,
        id, player, separator = if (newTurn) TimelineSeparator("T$turn", true, player) else null, turn = turn, turnPlayer = player)

    private val events = listOf(event("began", 0), event("keep", 0), event("land", 1, "a", newTurn = true), event("spark", 1, "a"),
        event("draw", 2, "b", newTurn = true), event("attack", 4, "b", newTurn = true))

    // HIS-272: each turn on the timeline with its first event, the opening first; a turn without events isn't listed
    @Test fun theTimelinesTurnsBeginAtTheirFirstEvents() {
        val turns = TimelineTurn.of(events)
        assertEquals(listOf(0 to "began", 1 to "land", 2 to "draw", 4 to "attack"), turns.map { it.number to it.eventId })
        val names = mapOf("a" to "Alice", "b" to "Bob")
        assertEquals(listOf("Opening", "Turn 1 · You", "Turn 2 · Bob", "Turn 4 · Bob"), turns.map { it.label("a", names) })
        assertEquals(turns[1], TimelineTurn.at(events, turns, "spark"))
        assertEquals(turns[0], TimelineTurn.at(events, turns, "keep"))
        assertEquals(turns[3], TimelineTurn.at(events, turns, "attack"))
        assertNull(TimelineTurn.at(events, turns, "nowhere"))
    }

    // HIS-271: the scrubber's track stands for the whole timeline: its ends are the first and the last event, and a place on it
    // is the nearest event
    @Test fun theScrubbersTrackSpansTheWholeTimeline() {
        assertEquals(10f, ScrubberLayout.x(0, 101, 10f, 210f))
        assertEquals(210f, ScrubberLayout.x(100, 101, 10f, 210f))
        assertEquals(110f, ScrubberLayout.x(50, 101, 10f, 210f))
        assertEquals(50, ScrubberLayout.index(110.4f, 101, 10f, 210f))
        assertEquals(0, ScrubberLayout.index(-40f, 101, 10f, 210f), "left of the track: the first event")
        assertEquals(100, ScrubberLayout.index(400f, 101, 10f, 210f), "right of it: the last")
        assertEquals(0, ScrubberLayout.index(100f, 1, 10f, 210f))
    }

    // HIS-270: the speed chip goes 1x, 2x, 4x and back to 1x; Auto's pause is the History playback pause divided by it
    @Test fun theSpeedDividesAutosPause() {
        while (TimelineSpeed.factor != 1) TimelineSpeed.next()
        assertEquals(1000L, TimelineSpeed.pause(1000L))
        TimelineSpeed.next(); assertEquals(2, TimelineSpeed.factor); assertEquals(500L, TimelineSpeed.pause(1000L))
        TimelineSpeed.next(); assertEquals(4, TimelineSpeed.factor); assertEquals(250L, TimelineSpeed.pause(1000L))
        TimelineSpeed.next(); assertEquals(1, TimelineSpeed.factor)
    }

    // HIS-266: a replay's label names its game and the other player, from either player's records
    @Test fun aReplaysLabelNamesItsGameAndOpponent() {
        val alice = AccountIdentity("a", "Alice"); val bob = AccountIdentity("b", "Bob")
        val record = MatchRecord("m", "g", "Friday Spark", startedAt = "2026-11-29T10:00:00Z", endedAt = "2026-11-29T11:00:00Z", turns = 5,
            players = listOf(MatchPlayer(alice), MatchPlayer(bob)), ending = MatchEnding.Conceded("b"), replay = true)
        assertEquals("Replay · Friday Spark · vs Bob", ReplayView(record, "a", "Stats").label)
        assertEquals("Replay · Friday Spark · vs Alice", ReplayView(record, "b", "Stats").label)
        val game = replayGame(record)
        assertEquals("Friday Spark", game.gameName)
        assertEquals(listOf("a", "b"), listOf(game.inviter.accountId, game.recipient.accountId))
    }
}
