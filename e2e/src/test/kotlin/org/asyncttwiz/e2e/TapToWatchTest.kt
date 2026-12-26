package org.asyncttwiz.e2e

import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-06: with "<name> has made moves · Tap to watch" showing, any tap on the table starts the
 * playback, not only a tap on the text: the battlefields, the combat band and the cards on them. The hand keeps its own
 * taps.
 */
class TapToWatchTest : E2e() {
    /** Alice plays a Mountain with Bob along, then Bob leaves and she casts an Ember Herald (assuming his pass, "Always
     * assume resolves"); Bob comes back to the catch-up's centre text. */
    private fun bobComesBackToTheCatchUp() {
        startGame(TestDeck.thirds(TestCards.herald), TestDeck.glimmers(), aliceSettings = PlaySettings(assume = org.asyncttwiz.protocol.game.AssumeResolves.Always),
            deal = { a, b -> "Mountain" in hand(a) && "Ember Herald" in hand(a) && "Idle Glimmer" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on both tables", along = listOf(bob)) {
            alice.field("Mountain").isNotEmpty() && alice.inOwnMain() && bob.showsOnBattlefield("Mountain", alice)
        }
        away(bob, alice)
        alice.playFromHand("Ember Herald", this)
        waitUntil("the Herald on Alice's battlefield, all of it on the server") {
            alice.field("Ember Herald").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        bob.back()
        waitUntil("Bob's catch-up with its centre text") { bob.status == GameDevice.Status.CatchUp && bob.showsWatch() }
    }

    private fun bobWatches() = waitUntil("Bob's playback started") {
        bob.status.let { it is GameDevice.Status.Playing || it is GameDevice.Status.Stopped } && !bob.showsWatch()
    }

    // HIS-094, HIS-159 (owner playtest 2026-11-06): a tap on the empty battlefield, away from the centre text, starts the playback
    @Test fun aTapOnTheTableStartsThePlayback() {
        bobComesBackToTheCatchUp()
        val head = bob.shown.localHead
        bob.tapTable()
        bobWatches()
        waitUntil("Alice's cast played back") { bob.shown.localHead != head }
    }

    // HIS-094, HIS-159 (owner playtest 2026-11-06): a tap on the combat band between the battlefields starts the playback
    @Test fun aTapOnTheCombatBandStartsThePlayback() {
        bobComesBackToTheCatchUp()
        val fields = listOf(bob.battlefieldBounds(alice), bob.battlefieldBounds()).sortedBy { it.top }
        val table = bob.node(hasContentDescription("Shared table"))
        val origin = table.fetchSemanticsNode().boundsInRoot
        val band = androidx.compose.ui.geometry.Offset(fields.first().left + fields.first().width / 4 - origin.left,
            (fields.first().bottom + fields.last().top) / 2 - origin.top)
        table.performTouchInput { click(band) }
        bobWatches()
    }

    // HIS-094, HIS-159 (owner playtest 2026-11-06): a tap on a battlefield card (Alice's Mountain) starts the playback; a tap on a
    // hand card before it doesn't (the hand keeps its own taps: it raises the card, ZON-079)
    @Test fun aTapOnACardStartsThePlaybackButTheHandKeepsItsTaps() {
        bobComesBackToTheCatchUp()
        bob.handCard("Idle Glimmer").performClick()
        repeat(3) { run() }
        assertEquals(GameDevice.Status.CatchUp, bob.status, "a hand tap doesn't start the playback")
        assertTrue(bob.showsWatch())
        bob.battlefieldCard("Mountain", owner = alice).performClick()
        bobWatches()
    }

    // HIS-159, HIS-160, HIS-094 (owner, 2026-12-25: "I click to begin playback and it near instantly reappears, often 3-4 times in
    // succession"): Alice is still playing when Bob taps. His engine thread took in her newer events before his tap, so the
    // boards of those, still at the catch-up's pause, reach his screen after it: none of them brings the centre text back
    @Test fun movesStillArrivingDontBringTheCentreTextBackAfterTheTap() {
        startGame(TestDeck.thirds(TestCards.herald), TestDeck.glimmers(), aliceSettings = PlaySettings(assume = org.asyncttwiz.protocol.game.AssumeResolves.Always),
            deal = { a, _ -> "Mountain" in hand(a) && "Ember Herald" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        away(bob, alice)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield, all of it on the server") {
            alice.field("Mountain").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        val held = HeldWorker()
        bob = restart(bob, held)
        bob.openGame(game, this)
        waitUntil("Bob's catch-up with its centre text") { bob.status == GameDevice.Status.CatchUp && bob.showsWatch() }
        val waiting = bob.engine { device.session.buffered.size }

        // Alice plays on; Bob's engine has her new events, his screen doesn't show their boards yet
        held.holding = true
        alice.playFromHand("Ember Herald", this)
        waitUntil("the Herald on Alice's battlefield, all of it on Bob's phone") {
            alice.field("Ember Herald").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } &&
                bob.engine { device.session.buffered.size } > waiting
        }
        bob.tapToWatch()
        run()
        assertTrue(!bob.showsWatch(), "the centre text goes at once")
        bob.engine { }
        var paused = 0
        while (held.releaseNext()) {
            run()
            if (bob.status == GameDevice.Status.CatchUp) paused++
            assertTrue(!bob.showsWatch(), "the centre text came back after the tap: board v${bob.shown.version}, ${bob.status}")
        }
        assertTrue(paused > 0, "boards from before the tap reached the screen after it")
        held.release()
        waitUntil("Bob watched it all, never asked to tap again") {
            assertTrue(!bob.showsWatch(), "the centre text came back in playback: ${bob.status}")
            if (bob.status is GameDevice.Status.Stopped) bob.playAlong()
            !bob.shown.behind && bob.status !is GameDevice.Status.Playing
        }
    }
}
