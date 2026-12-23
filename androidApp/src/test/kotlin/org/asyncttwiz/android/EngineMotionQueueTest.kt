package org.asyncttwiz.android

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report QVERHX (owner, 2026-11-09): the defender's phone showed the other player's attack with its combat hold
 * (HIS-113) and, while the attack's steps still played, the server's next board came (the local-head confirmation of
 * that very attack). A newer board ends the steps at once (TBL-040), but what waited on them outside composition, the
 * combat hold's wait for the steps to reach the attackers or end, never heard of it: the hold never ended, and playback
 * stayed held behind it ("Your move" with no main button) until the game was opened again.
 */
class EngineMotionQueueTest {
    private val f = EngineGameFixture()

    /** The combat damage's hold the steps stop for (HIS-113): the first of its event's. */
    private val hold = GameDevice.CombatHold("e", GameDevice.CombatMoment.Damage)

    private fun transition(serial: Long, steps: List<TableBoard>) =
        EngineGame.Transition(serial, "cursor-$serial", jump = false, changes = emptyList(), shuffled = emptySet(),
            forward = emptyList(), backward = emptyList(), steps = steps)

    // HIS-113, TBL-040, problem report QVERHX: a newer board that ends the steps is heard by a wait on them made outside
    // composition (as the combat hold's snapshot wait is)
    @Test fun aNewerBoardEndingTheStepsEndsAWaitOnThem() = runBlocking {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        // The attack's board, with steps in between
        val attack = transition(1, listOf(live, live, live))
        queue.board(2, attack, live)
        assertTrue(queue.playing, "the attack's steps play")
        val ended = launch(Dispatchers.Unconfined) { snapshotFlow { !queue.playing || queue.stoppedAt(hold) }.first { it } }
        yield()
        assertTrue(ended.isActive, "waiting on the steps")
        // The next board (the same transition: only the local heads changed) ends the steps at once
        queue.board(3, attack, live)
        Snapshot.sendApplyNotifications()
        val heard = withTimeoutOrNull(2_000) { ended.join(); true }
        assertEquals(false, queue.playing, "the steps ended")
        assertEquals(true, heard, "the wait heard that the steps ended")
    }

    // HIS-113, HIS-147 (owner playtest 2026-11-09): while the damage holds, the steps stop at the board right after the damage is
    // dealt, the creatures it destroys still on it; a board published again on the way or meanwhile keeps the steps, and the
    // hold's end publishes the board again and the steps go on from there to the end (they die), instead of ending at once
    @Test fun theDamageHoldStopsTheStepsAtTheDamageDealtAndTheyGoOnAfterIt() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val dealt = live.copy(damageDealt = true)
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val combat = transition(1, listOf(live, dealt, live))
        queue.stopAt = hold
        assertEquals(live, queue.board(2, combat, live))
        // A board published again on the way there (the server's confirmation) keeps the steps going
        assertEquals(live, queue.board(3, combat, live), "the steps still going")
        queue.settled()
        assertEquals(dealt, queue.board(3, combat, live), "on to the damage dealt")
        assertTrue(!queue.stoppedAt(hold), "not stopped before it settles")
        queue.settled()
        assertTrue(queue.stoppedAt(hold), "stopped at the damage dealt")
        queue.settled()
        assertEquals(dealt, queue.board(3, combat, live), "still there while the damage holds")
        // A board published again while it holds keeps it there
        assertEquals(dealt, queue.board(4, combat, live))
        queue.settled()
        assertTrue(queue.stoppedAt(hold))
        // The hold's end: published again, nothing holding
        queue.stopAt = null
        assertEquals(dealt, queue.board(5, combat, live), "goes on from the damage dealt")
        assertTrue(!queue.stoppedAt(hold))
        queue.settled()
        assertTrue(queue.playing, "the step after it")
        queue.settled()
        assertTrue(!queue.playing, "on to the board itself")
    }

    /** [board] with [entries] on its Stack, top first. */
    private fun stacked(board: TableBoard, vararg entries: String) = board.copy(board = board.board.copy(containers =
        board.board.containers.map { if (it.zone == org.asyncttwiz.protocol.PlayZone.STACK) it.copy(cards = entries.toList()) else it }))

    // HIS-112, HIS-132, TBL-125 (owner playtest 2026-11-15, report VSVLSK: the plays landed on a Stack their entries had already left,
    // with no arrows): the same board published again while its steps play toward a play shown not landed yet (its status,
    // the other player's presence) keeps the steps, instead of jumping to the end of the event under the play
    @Test fun aBoardPublishedAgainKeepsTheStepsTowardAPlayShown() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val cast = stacked(live, "entry:x")
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val event = transition(1, listOf(live, cast, live))
        val plays = setOf("entry:x")
        queue.stopEntries = plays
        assertEquals(live, queue.board(2, event, live, plays = plays))
        assertTrue(queue.playing)
        // Published again on the way to the play: the steps go on
        queue.board(3, event, live, plays = plays)
        assertTrue(queue.playing, "the steps still going")
        queue.settled()
        assertEquals(cast, queue.board(3, event, live, plays = plays), "on to the play's entry on the Stack")
        queue.settled()
        assertTrue(queue.reachedEntries(), "stopped where the play shows")
        assertEquals(cast, queue.board(4, event, live, plays = plays), "still there while it shows")
    }

    // HIS-112, HIS-132, HIS-137, TBL-125 (owner playtest 2026-11-15, report VSVLSK: the caster's own trigger shown over a Stack its event had
    // already resolved): the board drawn before has the entry of a play shown not landed yet, and the event's first step
    // already takes it off the Stack: that board stays drawn until the play has landed, then the steps play
    @Test fun aFirstStepTakingAPlaysEntryOffTheStackWaitsForThePlay() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val early = stacked(live, "entry:t", "entry:s")
        val resolved = stacked(live, "entry:s")
        val queue = EngineMotionQueue()
        // The own action's early board, its trigger on the Stack (kept off the table's board until its play lands)
        queue.board(1, null, early)
        val plays = setOf("entry:t")
        queue.stopEntries = plays
        val whole = transition(1, listOf(resolved, live))
        assertEquals(early, queue.board(2, whole, live, plays = plays), "the board before the steps, the trigger still there")
        queue.settled()
        assertEquals(early, queue.board(2, whole, live, plays = plays), "held while the play shows")
        assertTrue(queue.reachedEntries(), "the play may show")
        // It landed
        queue.stopEntries = emptySet()
        assertEquals(resolved, queue.board(2, whole, live), "the first step plays: the trigger resolves")
        queue.settled()
        assertEquals(live, queue.board(2, whole, live), "then the next")
    }

    /** [board] with its card [id] turned over (as a special action turns a card face up). */
    private fun turned(board: TableBoard, id: String) = board.copy(board = board.board.copy(cards =
        board.board.cards.map { if (it.id == id) it.copy(covered = !it.covered) else it }))

    // HIS-112, HIS-238 (owner, 2026-11-20): the other player's special action shows before its card changes: the board itself changes the card
    // (no steps in between), so the board before stays drawn, also published again, until the play has landed in the card
    @Test fun aSpecialActionsCardStaysAsItWasUntilItsPlayLands() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val before = game.shown!!.board
        val card = before.board.cards.first().id
        val after = turned(before, card)
        val queue = EngineMotionQueue()
        queue.board(1, null, before)
        val cards = setOf(card)
        queue.stopCards = cards
        val event = transition(1, emptyList())
        assertEquals(before, queue.board(2, event, after, cards = cards), "the card as it was while its play shows")
        queue.settled()
        assertTrue(queue.reachedEntries(), "the play may show")
        assertEquals(before, queue.board(3, event, after, cards = cards), "published again: still as it was")
        // It landed in the card
        queue.stopCards = emptySet()
        assertEquals(after, queue.board(3, event, after), "then the card changes")
    }

    // HIS-112, HIS-238 (owner, 2026-11-20): with steps in between, they stop at the step before the one changing the special action's card, and
    // go on once its play has landed (the board published again)
    @Test fun theStepsStopBeforeTheStepChangingASpecialActionsCard() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val card = live.board.cards.first().id
        val paid = live.copy(nodeId = "paid")
        val changed = turned(live, card)
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val cards = setOf(card)
        queue.stopCards = cards
        val event = transition(1, listOf(paid, changed))
        assertEquals(paid, queue.board(2, event, changed, cards = cards), "the step before the card changes")
        queue.settled()
        assertTrue(queue.reachedEntries(), "stopped there: the play may show")
        assertEquals(paid, queue.board(2, event, changed, cards = cards))
        queue.stopCards = emptySet()
        assertEquals(paid, queue.board(3, event, changed), "the play landed: published again, the steps go on from there")
        queue.settled()
        assertEquals(changed, queue.board(3, event, changed), "the card changes")
    }
    // HIS-031 (playtest Q, owner 2026-11-29: every change is seen): the delta tags of each board come out as the table draws that
    // board, each once, so a tag adding up pops with each change; a newer board ending the steps gives the rest out with its first
    @Test fun eachBoardsDeltaTagsComeOutAsTheTableDrawsIt() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        fun gain(n: Int) = listOf(TableChange(TableChangeKey("alice", TableChangeKind.LIFE), listOf(org.asyncttwiz.appui.BigInteger(n.toString()))))
        val first = live.copy(nodeId = "first"); val second = live.copy(nodeId = "second")
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        assertEquals(emptyList(), queue.takeChanges())
        val chain = EngineGame.Transition(1, "c1", jump = false, changes = gain(3), shuffled = emptySet(), forward = emptyList(),
            backward = emptyList(), steps = listOf(first, second), stepChanges = listOf(gain(1), gain(1), gain(1)))
        assertEquals(first, queue.board(2, chain, live))
        assertEquals(gain(1), queue.takeChanges(), "the first step's gain as it is drawn")
        assertEquals(emptyList(), queue.takeChanges(), "each once")
        queue.settled()
        assertEquals(second, queue.board(2, chain, live))
        assertEquals(gain(1), queue.takeChanges(), "the second step's")
        // A newer board ends the steps before the board itself was drawn: its gain comes with the newer board's first
        val next = EngineGame.Transition(2, "c2", jump = false, changes = gain(2), shuffled = emptySet(), forward = emptyList(),
            backward = emptyList(), steps = emptyList(), stepChanges = listOf(gain(2)))
        assertEquals(live, queue.board(3, next, live))
        assertEquals(gain(1) + gain(2), queue.takeChanges())
    }

    // HIS-031 (playtest Q review 2): a jump (a load, a reload, a lost race) shows no tags: the tags a newer board left unshown aren't
    // carried into it
    @Test fun aJumpDropsTheTagsLeftUnshown() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = EngineWorker.Direct)
        val live = game.shown!!.board
        val gain = listOf(TableChange(TableChangeKey("alice", TableChangeKind.LIFE), listOf(org.asyncttwiz.appui.BigInteger("2"))))
        val queue = EngineMotionQueue()
        queue.board(1, null, live)
        val chain = EngineGame.Transition(1, "c1", jump = false, changes = gain, shuffled = emptySet(), forward = emptyList(),
            backward = emptyList(), steps = listOf(live.copy(nodeId = "step")), stepChanges = listOf(emptyList(), gain))
        queue.board(2, chain, live)
        assertEquals(emptyList(), queue.takeChanges(), "the step brings no tag; the board's +2 not drawn yet")
        val jump = EngineGame.Transition(2, "c2", jump = true, changes = emptyList(), shuffled = emptySet(), forward = emptyList(),
            backward = emptyList())
        assertEquals(live, queue.board(3, jump, live))
        assertEquals(emptyList(), queue.takeChanges(), "nothing on a jump")
    }
}
