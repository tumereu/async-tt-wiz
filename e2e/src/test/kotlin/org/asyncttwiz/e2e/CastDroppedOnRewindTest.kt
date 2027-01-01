package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import java.time.Duration
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Owner problem report RC3J4K (beta11): "cast panel did not disappear when i accepted opponent undo". Alice had begun a
 * cast when Bob asked to undo; her Accept took the table back behind where the cast began, and the cast stayed open on the
 * rewound board until a later board dropped it.
 */
class CastDroppedOnRewindTest : E2e() {
    private val deck = TestDeck("Flicks", listOf(TestCards.mountain to 20, TestCards.flick to 20))
    private val targeting = hasContentDescription("Choose targets")

    // STK-055, STK-210, STK-025, HIS-099 (problem report RC3J4K): Alice plays a Mountain, then begins casting Ember Flick (its target
    // bar open); Bob asks to go back to before her Mountain and she accepts: the table goes back and her open cast is dropped
    // at once, though Ember Flick could be cast there again
    @Test fun acceptingTheOtherPlayersUndoDropsTheOpenCast() {
        startGame(deck, deck, deal = { a, _ -> "Mountain" in hand(a) && "Ember Flick" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        // The point to go back to read once Alice's game has settled: an event of hers still on its way (her phone's own pass
        // at the opening) may be taken by the server as Bob's same event instead (SYS-077), and an undo to her own id for it
        // was refused, "inapplicable" (full run 2026-11-20)
        waitUntil("Alice's Main 1, settled") { alice.inOwnMain() && alice.settled(this) }
        val before = alice.engine { device.session.tip }
        alice.playFromHand("Mountain", this)
        waitUntil("Alice's Mountain on the server", along = listOf(bob)) {
            alice.field("Mountain").isNotEmpty() && quiet() && alice.inOwnMain()
        }
        alice.playFromHand("Ember Flick", this)
        waitUntil("Alice's cast of Ember Flick open, asking for its target") { alice.shows(targeting) }
        bob.game!!.requestUndo(before, "")
        waitUntil("Alice asked to accept the undo") { alice.shows(hasTestTag("request-accept")) }
        alice.node(hasTestTag("request-accept")).performClick()
        waitUntil("Alice's table back before her Mountain") {
            alice.engine { device.session.tip == before } && alice.hand("Mountain").isNotEmpty() && alice.field("Mountain").isEmpty()
        }
        run(skip = Duration.ofMillis(500))
        assertFalse(alice.shows(targeting), "the open cast is dropped: ${alice.screen()}")
        assertTrue(alice.hand("Ember Flick").isNotEmpty(), "Ember Flick still in her hand")
    }

    // STK-025, STK-210, HIS-099 (problem report G9GAL7; owner, 2027-01-01): Bob goes to combat and Alice, in Control, has her priority in his
    // main phase; he takes it back, and his undo is on her phone but not on her screen yet as she begins to cast Ember Flick: once her
    // table shows the board gone back, the cast is dropped (it stayed open, never to be sent), and at her next priority she casts it
    @Test fun aCastBegunAsTheOtherPlayersUndoArrivesIsDropped() {
        val held = HeldWorker()
        startGame(deck, deck, bobStarts = true, aliceWorker = held, aliceSettings = PlaySettings(mode = ResponseMode.FullControl),
            deal = { a, _ -> "Ember Flick" in hand(a) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        fun alicesPriority() = alice.shown.engine.let { it.priority.holder == alice.me && it.turn.active == bob.me && it.stack.isEmpty() }
        // Her priority in his main phase; the stops before it (his upkeep, his draw step) passed
        fun inBobsMain() = alicesPriority() && alice.state.turn.step == TurnStep.PrecombatMain
        fun passedOn(): Boolean {
            if (alicesPriority() && !inBobsMain() && quiet()) alice.once { alice.stepArrow()?.let(alice::tap) }
            return inBobsMain() && alice.settled(this) && alice.stepArrow() != null
        }
        waitUntil("Bob's Main 1, settled") {
            if (!bob.inOwnMain() && alicesPriority() && quiet()) alice.once { alice.stepArrow()?.let(alice::tap) }
            bob.inOwnMain() && bob.settled(this) && alice.settled(this)
        }
        val before = bob.engine { device.session.tip }
        bob.tap("To combat")
        waitUntil("Alice's priority in Bob's main phase") { passedOn() }
        alice.handCard("Ember Flick").performClick()
        waitUntil("Ember Flick raised") { alice.raisedInHand() == "Ember Flick" && alice.settled(this) }
        held.holding = true
        assertIs<GameDevice.Undo.Free>(bob.game!!.undo())
        waitUntil("Bob's undo on Alice's phone, not on her screen") { alice.engine { device.session.tip } == before }
        assertTrue(inBobsMain(), "her table still shows her priority")
        alice.handCard("Ember Flick").performClick()
        waitUntil("her cast of Ember Flick open, asking for its target") { alice.shows(targeting) }
        held.release()
        run(skip = Duration.ofMillis(500))
        assertFalse(alicesPriority(), "her table went back to Bob's main phase")
        assertFalse(alice.shows(targeting), "the open cast is dropped: ${alice.screen()}")
        waitUntil("Bob's Main 1 again") { bob.inOwnMain() && bob.settled(this) && alice.settled(this) }
        bob.tap("To combat")
        waitUntil("Alice's priority again") { passedOn() }
        alice.playFromHand("Ember Flick", this)
        waitUntil("her new cast open") { alice.shows(targeting) }
    }
}
