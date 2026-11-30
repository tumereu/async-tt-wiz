package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.StackEffect
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Playtest Q's independent review (2026-11-29): the beat after a resolution never holds a newer board. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResolutionBeatBoardTest {
    private val base = TableFixture.play(board = 2, library = 2)
    private val entry = "entry:stack:trigger:1"
    private val before = tableBoard(base.copy(board = base.board.copy(
        containers = base.board.containers.map { if (it.zone == PlayZone.STACK) it.copy(cards = listOf(entry)) else it },
        stackEffects = listOf(StackEffect(entry, "a/BATTLEFIELD/0", controller = "a")))))
    private val gained = tableBoard(base.copy(root = base.root.copy(id = "gained"), board = base.board.copy(
        players = base.board.players.map { if (it.accountId == "a") it.copy(life = "21") else it })))

    // TBL-150, TBL-202 (review 1): the beat owed after a resolution never holds a newer board (your own cast, a choice, the server's
    // board): it is no step the board waits for, and a newer board ends it at once
    @Test fun aNewerBoardEndsTheBeatAtOnce() {
        val animation = StackAnimation("a") { 0L }
        animation.boardChanged(1)
        animation.drawn(before, instant = false)
        animation.drawn(gained, instant = false)
        val beat = assertNotNull(animation.beat, "a beat owed after the life gain")
        assertFalse(beat.done)
        assertFalse(animation.busy, "the beat holds no newer board")
        assertTrue(animation.holdsSettle, "the board's own next step still waits for it")
        animation.boardChanged(1)
        assertFalse(beat.done, "the same board published again keeps it")
        animation.boardChanged(2)
        assertTrue(beat.done, "a newer board ends it")
        assertFalse(animation.holdsSettle)
    }
}
