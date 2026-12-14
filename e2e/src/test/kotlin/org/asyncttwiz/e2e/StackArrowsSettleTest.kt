package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.android.StackAnimationProbe
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.After
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Problem report MGUUWV (owner, 2026-12-02): back on his phone, the owner's table kept drawing turn 7 while the game went on to
 * turn 10. A Stack entry's target arrows began by the fallback for a board that doesn't settle, and cancelled themselves before
 * their first frame: they never ended, and the table held its board for good; the main button's skip didn't free it either.
 */
class StackArrowsSettleTest : E2e() {
    @After fun forget() {
        StackAnimationProbe.holdSettle = null
        StackAnimationProbe.targeting = null
    }

    // TBL-204, TBL-200, TRN-165 (problem report MGUUWV): Alice casts Ember Flick at Bob while he is away and ends her turn; back, Bob's
    // catch-up playback reaches the Flick on the Stack, whose board his table never settles on (the settle that would start its arrow
    // dropped), so its arrow starts by the fallback: it plays, and his table goes on to Alice's later boards within its time and 2 s
    // more; his main button then brings his table to the live board, his own turn
    @Test fun arrowsOfABoardThatNeverSettlesLetTheTableGoOn() {
        val deck = TestDeck("Flicks", listOf(TestCards.mountain to 20, TestCards.flick to 20))
        startGame(deck, TestDeck.thirds(), aliceSettings = PlaySettings(assume = AssumeResolves.Always), deal = { a, _ -> "Ember Flick" in hand(a) })
        bothOpen()
        bothKeep(bobAway = true)
        alice.playFromHand("Ember Flick", this)
        waitUntil("Alice's target bar") { alice.shows(hasText("Choose any target") and isHeading()) }
        alice.node(hasContentDescription("${bob.name}, life", substring = true)).performClick()
        waitUntil("the Flick resolved on Alice's table") { alice.state.stack.isEmpty() && alice.state.player(bob.me).life == 19 && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Alice's turn over, all of it on the server") {
            alice.state.turn.active == bob.me && alice.engine { device.session.pending.isEmpty() }
        }
        var arrowsAt: Long? = null
        StackAnimationProbe.holdSettle = { me, _ -> me == bob.id }
        StackAnimationProbe.targeting = { me, _, _, _ -> if (me == bob.id && arrowsAt == null) arrowsAt = System.nanoTime() }
        val logStart = AppLog.text().lines().size
        bob.back()
        // He watches as a player does: the centre text's tap, and at a stop of his (HIS-095) the main button
        waitUntil("the Flick's arrow on Bob's table, started by the fallback") {
            if (arrowsAt == null) when (bob.status) {
                GameDevice.Status.CatchUp -> bob.once { bob.tapToWatch() }
                is GameDevice.Status.Stopped -> bob.once { bob.stepArrow()?.let(bob::tap) }
                else -> {}
            }
            arrowsAt != null
        }
        assertTrue(AppLog.text().lines().drop(logStart).any { "step 4 begins without its board settling" in it }, "the fallback started it")
        // Its time (0.65 s) and 2 s more: the table draws the board after the Flick resolved (Bob at 19)
        waitUntil("Bob's table past the Flick", timeoutSeconds = 3) {
            bob.shows(hasContentDescription("${bob.name}, life 19", substring = true))
        }
        assertTrue(AppLog.text().lines().drop(logStart).any { "step 4 (targeting): 1 arrows" in it && "ended early" !in it },
            "the arrow played its whole time")
        waitUntil("Bob's main button bringing his table to the live board, his own turn") {
            if (bob.shown.behind) bob.once {
                val step = bob.stepArrow()
                if (step != null) bob.tap(step) else if (bob.showsWatch()) bob.tapToWatch()
            }
            !bob.shown.behind && bob.state.turn.active == bob.me && bob.inOwnMain()
        }
    }
}
