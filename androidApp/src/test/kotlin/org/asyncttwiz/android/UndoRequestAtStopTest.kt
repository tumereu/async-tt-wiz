package org.asyncttwiz.android

import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner problem report FRY44N (2026-12-08, fix approved 2026-12-12): Alice attacks while Bob is away, assumes his "No
 * blocks" and plays on, then asks to undo to a point after it. The request is a move at the tip of her line (owner
 * 2026-12-12): Bob, back, rests at his playback's stop at the assumed blocks, before it, so it doesn't show there (never a
 * request "from the future") nor hold his answer. The same blocks go on toward it, and it shows once his view reaches the
 * point she asked from; different blocks branch, and it goes with the discarded line. Through the app's engine games
 * ([EngineGame]).
 */
class UndoRequestAtStopTest {
    private val k = EngineCombatScenario()
    private val f = k.f

    /** Bob at his stop at Alice's assumed "No blocks", her request to undo to just after it open; Alice's attacker. */
    private fun bobAtTheStopWithARequest(): arcanum.engine.state.ObjectId {
        k.until(k::bothHaveCubs)
        k.online[f.b] = false
        val alice = k.alice
        val cub = k.creatures(alice.device.model.engine, k.me, ready = true).first()
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.DeclareAttackers(k.me, listOf(Attack(cub, TargetRef.Player(k.other)))))))
        var guard = 0
        while ((alice.device.status as? GameDevice.Status.Waiting)?.offer != null && guard++ < 5) assertIs<GameDevice.Acted.Sent>(alice.assume())
        k.confirmStops[f.b] = false
        k.settle()
        // Bob comes back and plays back to the assumed blocks, confirming the assumed passes before them
        val bob = k.sim.load(f.b)
        bob.play()
        for (i in 0 until 20) {
            bob.playToStop()
            val stop = bob.device.status as? GameDevice.Status.Stopped
            if (stop != null && stop.assumed is Input.DeclareBlockers) break
            if (stop != null) bob.act(stop.assumed)
            k.sim.flush(f.b); k.sim.deliver(f.b)
        }
        val stop = assertIs<GameDevice.Status.Stopped>(bob.device.status, "Bob's playback rests at the assumed blocks")
        assertIs<Input.DeclareBlockers>(stop.assumed)
        val line = k.sim.line()
        val assumed = line.indexOfFirst { it.assumed?.input is Input.DeclareBlockers }
        assertTrue(assumed >= 0 && assumed + 2 < line.size, "Alice played on after the assumed blocks")
        alice.requestUndo(line[assumed + 1].id, "")
        k.sim.flush(f.a)
        k.sim.deliver(f.b)
        assertNotNull(bob.device.request)
        return cub
    }

    // HIS-251, HIS-210, HIS-187 (owner 2026-12-12, FRY44N): at his stop before the point Alice asked from, Bob isn't shown her
    // request; his same blocks are taken, playback goes on, and the request shows once his view has reached that point
    @Test fun anUndoRequestShowsOnlyOnceTheViewReachesItsPoint() {
        bobAtTheStopWithARequest()
        val bob = k.bob
        assertTrue(bob.device.session.behind, "events after the stop still to show")
        assertTrue(assertNotNull(bob.shown).requestHeld, "no request from the future at the stop")
        val stop = assertIs<GameDevice.Status.Stopped>(bob.device.status)
        assertEquals(GameDevice.Acted.Confirmed, bob.act(stop.assumed))
        k.sim.flush(f.b); k.sim.deliver(f.b)
        for (i in 0 until 20) {
            if (!bob.device.session.behind) break
            bob.playToStop()
            (bob.device.status as? GameDevice.Status.Stopped)?.let { assertEquals(GameDevice.Acted.Confirmed, bob.act(it.assumed)) }
            k.sim.flush(f.b); k.sim.deliver(f.b)
        }
        assertFalse(bob.device.session.behind, "Bob's view reached the point Alice asked from")
        assertEquals(0, k.sim.branches)
        assertNotNull(k.sim.request, "the request stands")
        assertFalse(assertNotNull(bob.shown).requestHeld, "the request shows now")
    }

    // HIS-210, HIS-187, HIS-097 (owner 2026-12-12, FRY44N): Bob's real blocks at the stop differ from the assumed ones: a branch,
    // taken with the request open; the request goes with the chain it was about, on both tables
    @Test fun differentBlocksAtTheStopTakeTheRequestAway() {
        val attacker = bobAtTheStopWithARequest()
        val bob = k.bob
        val s = bob.device.model.engine
        val blocker = k.creatures(s, k.other, ready = false).first { s.obj(it)?.tapped == false }
        assertIs<GameDevice.Acted.Sent>(bob.send(listOf(Input.DeclareBlockers(k.other, listOf(Block(blocker, attacker))))))
        k.sim.flush(f.b)
        k.sim.deliver(f.a); k.sim.deliver(f.b)
        assertEquals(1, k.sim.branches)
        assertNull(k.sim.request)
        assertNull(bob.device.request)
        assertNull(k.alice.device.request)
        assertTrue(k.sim.leaks.isEmpty(), "${k.sim.leaks}")
    }
}
