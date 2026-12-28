package org.asyncttwiz.android

import arcanum.api.TurnStep
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.GameAction
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.PlayerStatus
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * I-D56 step C: the app's engine game ([EngineGame]) on the device core: the table's board from the engine's state, the
 * player's own inputs sent as submissions and shown at once, assumptions while the other player is away (the
 * indicator), the server's echo confirming them, and the other player's catch-up screen, playback and decision stop.
 */
class EngineGameTest {
    private val f = EngineGameFixture()

    private fun alice() = EngineGame(f.game.id, f.a, f.base, f.snapshot())

    // TRN-062, I-D54 §8: the opening is the engine's setup: both players mulligan at the same time
    @Test fun theOpeningShowsTheEnginesHandsToEachPlayer() {
        val game = alice()
        val board = game.play().board
        // The board drawn is plain data; the engine state is beside it in the render model
        assertNotNull(game.play().engine)
        assertTrue(board.players.all { it.status == PlayerStatus.OPENING })
        val own = board.containers.single { it.zone == PlayZone.HAND && it.accountId == f.a }
        val other = board.containers.single { it.zone == PlayZone.HAND && it.accountId == f.b }
        assertEquals(7, own.cards.size)
        assertTrue(own.cards.all { id -> !board.cards.single { it.id == id }.covered }, "her own hand face up")
        assertTrue(other.cards.all { id -> board.cards.single { it.id == id }.covered }, "Bob's hand hidden from her (I-D27)")
        assertEquals(GameDevice.Status.YourMove, game.device.status)
    }

    // I-D56 §3, §4, §14: with Bob away (he kept) the starting player keeps and plays on assumed answers: his passes are
    // assumed (the indicator counts them), everything goes out as submissions in order and shows at once
    @Test fun keepingWhileTheOtherPlayerIsAwayPlaysOnAssumedAnswers() {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(otherKept = true))
        game.tick(1_000)
        assertIs<GameDevice.Acted.Sent>(game.keep())
        game.tick(2_000)
        val sent = game.take(2_000)
        assertTrue(sent.isNotEmpty() && sent.all { it is GameAction.Submit || it is GameAction.EngineSeen })
        val state = game.device.model.engine
        assertEquals(f.a, state.turn.active.value)
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        assertEquals(GameDevice.Status.YourMove, game.device.status)
        val indicator = assertNotNull(game.device.indicator(), "her line is tentative until Bob confirms")
        assertTrue(indicator.assumed >= 1)
        val board = game.play().board
        assertTrue(board.players.none { it.status == PlayerStatus.OPENING })
        assertEquals(f.a, board.turn.accountId)
        // The server takes them in order: each echo confirms her own pending event
        val pending = game.device.session.pending
        pending.forEachIndexed { n, event -> game.revision(f.revision(event, n + 2, mapOf(f.a to event.id, f.b to f.keep.id))) }
        assertTrue(game.device.session.pending.isEmpty())
        assertNotNull(game.device.indicator(), "still tentative: Bob hasn't seen them")
    }

    // SYS-012, SYS-138 (abreview #1): the player's own action that the game moved on from before it reached the server is told
    // ("That wasn't taken…"), never dropped silently; the table goes back to the server's. TRN-027, SYS-077 (2026-11-04):
    // a declaration the server refused because the other player's event came first waits for that event and is made
    // again on it while it is still asked; here Bob conceded, so it isn't, and it is told
    @Test fun aRefusedOwnActionIsTold() {
        val game = alice()
        game.tick(1_000)
        assertIs<GameDevice.Acted.Sent>(game.keep())
        val submit = game.take(1_000).filterIsInstance<GameAction.Submit>().first()
        game.refused(submit, "stale")
        assertTrue(game.device.session.pending.isEmpty() && game.device.model.sameAs(f.snapshot().let { s ->
            f.codec.decodeModel(s.state) }), "back to the server's state")
        assertTrue(game.take(1_000).none { it is GameAction.Submit }, "not sent again on the event the server refused it on")
        val concede = org.asyncttwiz.protocol.game.EventBuilder(f.codec.decodeModel(f.snapshot().state), "bob-concedes", f.start.id, f.b)
            .run { perform(Input.Concede(arcanum.engine.state.PlayerId(f.b))); build() }
        game.revision(f.revision(concede, 2, mapOf(f.a to f.start.id, f.b to concede.id)))
        assertTrue(game.notes.any { it == GameDevice.Note.Refused("stale") }, "told: ${game.notes}")
        assertEquals(NOT_TAKEN, refusedText("stale"))
        assertTrue(game.device.session.pending.isEmpty(), "her keep isn't made again")
    }

    // TRN-074 (review 171522fa63-a): Alice and Bob keep at the same moment and his keep reaches the server first: her phone drops
    // her keep, takes his and makes hers again on it, which begins her first turn. The board jumps there (nothing animates back,
    // SYS-009) and, as that is no undo, the turn banner shows her turn
    @Test fun aTurnChangeAfterAnOwnMoveLostARaceShowsItsBanner() {
        val game = alice()
        game.tick(1_000)
        assertIs<GameDevice.Acted.Sent>(game.keep())
        assertNull(game.shown?.turnChange, "no turn yet: Bob hasn't kept")
        val ownKeep = game.device.session.pending.single().id
        game.revision(f.revision(f.keep, 2, mapOf(f.a to f.start.id, f.b to f.keep.id)))
        val shown = assertNotNull(game.shown)
        assertTrue(shown.line.none { it.id == ownKeep } && shown.line.first().id == f.keep.id, "her keep made again on his")
        assertEquals(1, shown.engine.turn.number)
        assertTrue(shown.transition?.jump == true && shown.transition?.undone == null, "a jump, no undo")
        // TBL-249 (full-verify 0.3.13): told as a corrected board, not a load: the coin chips showing stay for their time
        assertEquals(emptyList(), shown.transition?.coinsEnded)
        assertEquals(f.a, assertNotNull(shown.turnChange, "the turn banner").player)
        assertTrue(AppLog.text().lines().any { "lost a race" in it && "turn banner for ${f.a.take(8)}" in it }, "logged")
    }

    // SYS-012, SYS-139 (problem report N7FU6Y; owner 2026-11-08): an own action the server refuses for any other reason (the
    // engine's) is never a silent snap back: it shakes (no note text) what it was made on, here the main button (a keep),
    // and the app log says once which board was taken back and why
    @Test fun anOwnActionTheEngineRefusesShakesAndIsLogged() {
        val game = alice()
        game.tick(1_000)
        assertIs<GameDevice.Acted.Sent>(game.keep())
        val submit = game.take(1_000).filterIsInstance<GameAction.Submit>().first()
        val shown = game.device.session.tip
        game.refused(submit, "refusedByEngine")
        assertTrue(game.notes.any { it == GameDevice.Note.Refused("refusedByEngine", on = null) }, "made on the main button: ${game.notes}")
        assertEquals(null, refusedText("refusedByEngine"), "shaken, not said")
        val lines = AppLog.text().lines().filter { "Shown board taken back" in it && submit.submission.id in it }
        assertEquals(1, lines.size, AppLog.text())
        assertTrue("refusedByEngine" in lines.single() && "tip $shown → ${game.device.session.tip}" in lines.single(), lines.single())
    }

    // SYS-025, I-D56 step D2 (engine-state-architecture §12 item 11): the device lives on one engine thread; the table
    // reads only the snapshots it publishes. The player's own action still has its local result when it returns; the
    // device's own steps, the server's events and the board follow on the engine thread, the same as inline
    @Test fun theEngineWorkRunsOnItsOwnThreadAndTheTableReadsItsSnapshots() {
        val worker = ThreadWorker()
        try {
            val threaded = EngineGame(f.game.id, f.a, f.base, f.snapshot(), worker = worker)
            worker.drain()
            assertNotNull(threaded.shown, "published once loaded on the engine thread")
            assertEquals("test-engine", threaded.read { Thread.currentThread().name })
            val inline = alice()
            for (game in listOf(threaded, inline)) {
                game.tick(1_000)
                assertIs<GameDevice.Acted.Sent>(game.keep())
                game.tick(2_000)
            }
            worker.drain()
            val shown = assertNotNull(threaded.shown)
            val expected = assertNotNull(inline.shown)
            assertEquals(expected.status, shown.status)
            assertEquals(expected.indicator, shown.indicator)
            assertEquals(expected.line.size, shown.line.size)
            assertEquals(expected.board.board.turn, shown.board.board.turn)
            assertEquals(expected.board.board.players.map { it.status }, shown.board.board.players.map { it.status })
            // The server's echoes are worked in on the engine thread too
            val pending = threaded.read { it.session.pending }
            pending.forEachIndexed { n, event -> threaded.revision(f.revision(event, n + 2, mapOf(f.a to event.id, f.b to f.start.id))) }
            worker.drain()
            assertTrue(threaded.read { it.session.pending.isEmpty() })
            assertTrue(threaded.shown!!.version > shown.version)
        } finally { worker.close() }
    }

    /** A real engine thread with the test's own thread as the main thread: what it posts runs on [drain]. */
    private class ThreadWorker : EngineWorker, AutoCloseable {
        @Volatile private var thread: Thread? = null
        private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "test-engine").also { thread = it } }
        private val main = java.util.concurrent.LinkedBlockingQueue<() -> Unit>()
        override fun run(work: () -> Unit) { executor.execute(work) }
        override fun <T> call(work: () -> T, done: (T) -> Unit) = done(if (Thread.currentThread() === thread) work() else executor.submit<T> { work() }.get())
        override fun main(work: () -> Unit) { main.add(work) }
        /** Waits until the engine thread is idle and runs what it posted, until neither has anything left. */
        fun drain() {
            do {
                executor.submit {}.get()
                var ran = false
                while (true) { (main.poll() ?: break).invoke(); ran = true }
            } while (ran)
        }
        override fun close() { executor.shutdownNow() }
    }

    @Suppress("unused") private fun GameModel.unused() = Unit
}
