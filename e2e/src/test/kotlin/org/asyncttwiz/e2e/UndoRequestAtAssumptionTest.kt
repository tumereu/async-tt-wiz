package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner problem report FRY44N (2026-12-08, fix approved 2026-12-12): the attacker pressed "Assume no blockers", played on
 * and asked to undo to a point after it; the defender's playback rested at the assumed blocks, the request held back there
 * (their view short of where it was asked from), and their Block was refused as "Automatum doesn't allow that choice":
 * neither could act. The request is a move at the tip of the requester's line (owner 2026-12-12): before its point it neither
 * shows nor holds the defender back. The same answer at the stop is taken and the request shows once the defender's view has
 * reached it; a different answer branches and the request goes with the discarded line.
 */
class UndoRequestAtAssumptionTest : E2e() {
    private fun goOn(player: E2ePlayer) {
        if (!player.settled(this)) return
        player.once {
            if (player.status == GameDevice.Status.CatchUp && player.game?.shown?.branchStop == true && player.showsWatch()) player.tapToWatch()
            else if (player.status == GameDevice.Status.YourMove || player.status is GameDevice.Status.Stopped)
                player.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let(player::tap)
        }
    }

    private fun bobsToken() = bob.state.battlefield.any { bob.state.obj(it)?.token == true }

    /** Bob taps his Herald's token on his battlefield (picking it as the blocker). */
    private fun tapBobsToken() {
        val token = bob.nodes(hasContentDescription(", owner ${bob.name}, ", substring = true)).fetchSemanticsNodes().first { n ->
            val what = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
            !what.startsWith("Ember Herald") && !what.startsWith("Mountain") && !what.startsWith("Projection") &&
                bob.battlefieldBounds().contains(n.boundsInRoot.center)
        }
        bob.node(SemanticsMatcher("node #${token.id}") { it.id == token.id }).performClick()
    }

    /**
     * Alice attacks with her Brute, assumes Bob has no blockers, plays on to the damage and asks to undo to a point after the
     * assumption. Bob's phone rests at his stop at her assumed blocks, before the point she asked from: no request there.
     */
    private fun bobAtTheStopBeforeARequest() {
        startGame(TestDeck("Brutes", listOf(TestCards.mountain to 20, TestCards.brute to 20)), TestDeck.thirds(TestCards.herald),
            deal = { a, b -> "Cinder Brute" in hand(a) && "Mountain" in hand(b) && "Ember Herald" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Cinder Brute", this)
        waitUntil("the Brute on the battlefield", along = listOf(bob)) { alice.field("Cinder Brute").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        bob.playFromHand("Ember Herald", this)
        waitUntil("Bob's Herald and its token", along = listOf(alice)) { bob.field("Ember Herald").isNotEmpty() && bobsToken() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's second Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number >= 3 }
        // Turn 3: Alice attacks; Bob doesn't answer; she assumes he has no blockers
        alice.tap("To combat")
        waitUntil("Alice declaring attackers", along = listOf(bob)) { alice.state.turn.step == TurnStep.DeclareAttackers }
        alice.stageAttacker("Cinder Brute", this)
        waitUntil("the Brute staged") { alice.stepArrow() == "Attack (1)" }
        alice.declare("Attack (1)", this)
        waitUntil("Alice's Assume no blockers") {
            goOn(alice); goOn(bob)
            alice.settled(this) && alice.showsControl("Assume no blockers") && bob.state.turn.step == TurnStep.DeclareBlockers
        }
        alice.tap("Assume no blockers")
        // She plays on: the damage, on to her Main 2
        waitUntil("Alice past the damage in her Main 2, all of it on the server") {
            goOn(alice)
            if (alice.settled(this) && alice.showsControl("OK") && alice.shows(hasContentDescription("Division of combat damage"))) alice.tap("OK")
            alice.state.turn.step == TurnStep.PostcombatMain && alice.state.player(PlayerId(bob.id)).life < 20 &&
                alice.engine { device.session.pending.isEmpty() } && alice.settled(this)
        }
        waitUntil("Bob's phone stopped at Alice's assumed blocks") { bob.status is GameDevice.Status.Stopped && bob.settled(this) }
        val target = alice.engine {
            val line = device.session.events
            line[line.indexOfFirst { it.assumed?.input is Input.DeclareBlockers } + 1].id
        }
        alice.game!!.requestUndo(target, "misclick")
        waitUntil("the request on the server and on Bob's phone") {
            serverGame()?.rewindRequest != null && bob.game?.shown?.request != null && bob.settled(this)
        }
        // Not at Bob's stop: it comes after it (never a request "from the future")
        waitUntil("Bob's phone holding the request back at the stop") { bob.game?.shown?.requestHeld == true && bob.settled(this) }
        assertTrue(bob.status is GameDevice.Status.Stopped && bob.game?.shown?.behind == true, "still at the stop, events after it to show")
        assertTrue("answered without the request" in AppLog.text(), "the request held back at the stop in the app log")
        assertFalse(bob.shows(hasTestTag("request-accept")), "no request dialog at the stop")
        bob.combatWorkedOut(this)
    }

    // HIS-251, HIS-210, HIS-187, HIS-100 (FRY44N, owner 2026-12-12): at his stop before the point Alice asked from, Bob's own
    // "No blocks", the same as her assumption, is taken; his playback goes on, and her request shows once his view reaches it
    @Test fun theSameAnswerAtTheStopGoesOnToTheUndoRequest() {
        bobAtTheStopBeforeARequest()
        waitUntil("Bob's No blocks at the stop") { bob.stepArrow() == "No blocks" && bob.settled(this) }
        val lines = serverGame()!!.lines
        bob.tap("No blocks")
        waitUntil("Bob asked to accept the undo once his view reaches where Alice asked it from") {
            if (!bob.shows(hasTestTag("request-accept"))) goOn(bob)
            bob.shows(hasTestTag("request-accept"))
        }
        assertTrue(bob.game?.shown?.behind == false, "the request shows only with nothing left to show before it")
        assertFalse(bob.refusalSeen, "Bob's No blocks isn't refused: ${bob.shownTexts}")
        assertTrue(bob.shownTexts.none { "doesn't allow" in it || "undo request is open" in it }, "${bob.shownTexts}")
        assertTrue(serverGame()!!.lines == lines, "no branch")
        bob.node(hasTestTag("request-deny")).performClick()
        waitUntil("the request closed on both phones") {
            serverGame()?.rewindRequest == null && bob.game?.shown?.request == null && alice.game?.shown?.request == null
        }
    }

    // HIS-251, HIS-210, HIS-187, HIS-097 (FRY44N, owner 2026-12-12): at his stop before the point Alice asked from, Bob blocks
    // with his token: a branch, taken although her request is open; Alice's line after the assumption is taken back and the
    // request goes with it, never shown to Bob
    @Test fun aDifferentAnswerAtTheStopBranchesAndTheUndoRequestGoes() {
        bobAtTheStopBeforeARequest()
        tapBobsToken()
        run(skip = java.time.Duration.ofSeconds(1))
        bob.bandCard("Cinder Brute", owner = alice).performClick()
        waitUntil("Bob's block staged") { bob.stepArrow() == "Block (1)" && bob.settled(this) }
        val lines = serverGame()!!.lines
        bob.tap("Block (1)")
        waitUntil("the branch on the server: Bob's block, Alice's line after the assumption taken back") {
            serverGame()?.let { s -> s.lines > lines } == true && bob.engine { device.session.pending.isEmpty() }
        }
        assertFalse(bob.refusalSeen, "Bob's block isn't refused: ${bob.shownTexts}")
        assertTrue(bob.shownTexts.none { "doesn't allow" in it || "undo request is open" in it }, "${bob.shownTexts}")
        waitUntil("the request gone on both phones") {
            serverGame()?.rewindRequest == null && bob.game?.shown?.request == null && alice.game?.shown?.request == null
        }
        assertFalse(bob.shows(hasTestTag("request-accept")), "Bob never asked")
    }
}
