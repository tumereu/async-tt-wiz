package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.Remembered
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Autoplay (owner, 2026-12-06): answers remembered with the "Remember" switch are given for their player for the rest of the
 * game, by whichever device runs the step, never in Control, and Table actions → Autoplay clears them.
 */
class AutoplayFlowTest : E2e() {
    private val order = hasText("Order triggers") and isHeading()

    private fun E2ePlayer.remembered(): List<Remembered> = engine { device.settings.autoplay.remembered }
    private fun E2ePlayer.orders(): List<List<Int>> = engine { device.session.events + device.session.pending }
        .flatMap { it.engine?.steps.orEmpty() }.mapNotNull { ((it.input as? Input.Answer)?.answer as? Answer.Order)?.order }

    // STK-232, STK-236, STK-237, STK-026, HIS-095 (Autoplay, owner 2026-12-06): Alice answers her Ember Watcher's "you may gain 1 life"
    // yes with Remember on in Bob's turn; Bob's phone learns it. Alice leaves; Bob casts again and his phone gives her remembered
    // yes for her: she gains the life, his game goes on to his main phase without waiting for her, and her catch-up playback on
    // her return (Quick) doesn't stop at the answer given for her
    @Test fun theOtherPlayersPhoneGivesARememberedYesWhileTheyAreAway() {
        startGame(TestDeck("Watchers", listOf(TestCards.watcher to 40)), TestDeck("Pups", listOf(TestCards.pup to 40)))
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Watcher", this)
        waitUntil("the Watcher on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Watcher").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.active == bob.me }
        fun bobCastsAPup(aliceAlong: Boolean) {
            bob.playFromHand("Ash Pup", this)
            // STK-213: after his cast Bob presses Resolve over Alice's trigger himself
            waitUntil("Bob holding priority over the Watcher's trigger", along = if (aliceAlong) listOf(alice) else emptyList()) {
                bob.stepArrow() == "Resolve" && bob.settled(this)
            }
            bob.tap("Resolve")
        }
        bobCastsAPup(aliceAlong = true)
        waitUntil("Alice asked her Watcher's \"you may\"") {
            alice.state.pending?.decision is Decision.May && alice.shows(hasText("Yes")) && alice.showsControl("Remember")
        }
        assertIs<GameDevice.Status.Waiting>(bob.game!!.shown!!.status, "Bob waits for her: nothing remembered yet")
        alice.described("Remember").performClick()
        waitUntil("Remember on") { alice.shows(androidx.compose.ui.test.hasContentDescription("Remember") and isOn()) }
        alice.text("Yes").performClick()
        waitUntil("her yes remembered, her life gained and Bob's phone told") {
            alice.remembered().singleOrNull() is Remembered.May && bob.state.player(alice.me).life == 21 &&
                bob.engine { device.opponentAutoplay.remembered.size } == 1
        }
        waitUntil("Bob's Main 1 again", along = listOf(alice)) { bob.inOwnMain() && bob.state.stack.isEmpty() }
        waitUntil("all of Alice's on the server") { alice.engine { device.session.pending.isEmpty() } }
        away(alice, bob)
        bobCastsAPup(aliceAlong = false)
        waitUntil("Bob's phone answering for Alice, his game going on") {
            bob.state.player(alice.me).life == 22 && bob.state.stack.isEmpty() && bob.inOwnMain() && bob.engine { device.session.pending.isEmpty() }
        }
        assertTrue(bob.game!!.shown!!.status !is GameDevice.Status.Waiting, "Bob doesn't wait for Alice: ${bob.game!!.shown!!.status}")
        val answered = bob.engine { device.session.events }.last { e -> e.engine?.steps.orEmpty().any { (it.input as? Input.Answer)?.answer == Answer.YesNo(true) } }
        assertEquals(bob.id, answered.author, "made on Bob's phone")
        assertEquals(bob.me, answered.assumed?.assumedBy, "assumed for her by her remembered yes")
        // HIS-095: her catch-up playback shows Bob's moves without stopping at the answer given for her
        alice.back()
        var stopped = false
        everyRun += { if (alice.game?.shown?.status is GameDevice.Status.Stopped) stopped = true }
        waitUntil("Alice caught up") {
            if (alice.showsWatch() && alice.game?.shown?.status == GameDevice.Status.CatchUp) alice.tapToWatch()
            alice.state.player(alice.me).life == 22 && alice.game?.shown?.behind == false
        }
        assertFalse(stopped, "no playback stop at the answer given for her")
        // STK-237, HIS-239: an event of its own in the game log: to Bob his assumption of her answer, to her her own
        bob.openGameLog(this)
        waitUntil("Bob's log naming her answer") { bob.gameLogLines().any { "${alice.name} chose yes (assumed) · " in it } }
        alice.openGameLog(this)
        waitUntil("Alice's log naming her answer") { alice.gameLogLines().any { it.startsWith("You chose") } }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-233, STK-234, STK-238, STK-239, STK-185, TRN-010 (Autoplay, owner 2026-12-06): Alice orders her Ember Twinkin's two enter
    // triggers with Remember on: the next Twinkin's are put on in that order without asking. In Control the order is asked
    // anyway. Cleared from Table actions → Autoplay, it is asked again; remembered again, a Greeter's trigger beside the two (a
    // larger group) is asked
    @Test fun aRememberedTriggerOrderControlAndClearing() {
        startGame(TestDeck("Twinkins", listOf(TestCards.twinkin to 30, TestCards.greeter to 10)),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> hand(a).count { it == "Ember Twinkin" } >= 4 && "Ember Greeter" in hand(a) })
        bothOpen()
        bothKeep(bobAway = true)
        /** Alice taps the order panel's OK once her table has settled on it. */
        fun okOrder() {
            waitUntil("Alice's table settled on the order") { alice.settled(this) && alice.shows(order) }
            alice.tapDecided { alice.text("OK").performClick() }
            waitUntil("the order answered") { !alice.shows(order) || alice.state.pending?.decision !is Decision.OrderTriggers }
        }
        var asked = 0
        var shownAsked = false
        everyRun += { val now = alice.shows(order); if (now && !shownAsked) asked++; shownAsked = now }
        /** Alice casts [name]; on until her Main 1 with an empty Stack, the triggers' order answered [answer] when asked. */
        fun cast(name: String, remember: Boolean = false, answer: Boolean = true) {
            alice.playFromHand(name, this)
            waitUntil("$name resolved, its triggers asked or put on") {
                (alice.shows(order) && alice.state.pending?.decision is Decision.OrderTriggers) || (alice.inOwnMain() && alice.state.stack.isEmpty() &&
                    alice.engine { device.session.pending.isEmpty() } && alice.field(name).size > 0)
            }
            if (alice.shows(order) && answer) {
                if (remember) {
                    alice.described("Remember").performClick()
                    waitUntil("Remember on") { alice.shows(androidx.compose.ui.test.hasContentDescription("Remember") and isOn()) }
                }
                okOrder()
            }
        }
        fun toMain(control: Boolean = false) = waitUntil("Alice's Main 1 with an empty Stack") {
            // STK-036: in Control she presses Resolve over her own spell and triggers herself
            if (control && alice.stepArrow() == "Resolve" && alice.settled(this)) alice.tap("Resolve")
            alice.inOwnMain() && alice.state.stack.isEmpty() && alice.state.pending == null && alice.engine { device.session.pending.isEmpty() }
        }
        cast("Ember Twinkin", remember = true)
        toMain()
        run()
        assertEquals(1, asked)
        val group = assertIs<Remembered.Order>(alice.remembered().single())
        assertEquals(listOf("Ember Twinkin", "Ember Twinkin"), group.abilities.map { it.name })
        // The next Twinkin's two triggers: on in the remembered order, nothing asked
        cast("Ember Twinkin")
        toMain()
        run()
        assertEquals(1, asked, "the remembered group put on without asking")
        val (first, second) = alice.orders().takeLast(2)
        assertEquals(first.size, second.size)
        // STK-238: in Control the order is asked anyway
        alice.tap("Response mode")
        waitUntil("Alice in Control") { alice.engine { device.settings.mode } == ResponseMode.FullControl }
        alice.playFromHand("Ember Twinkin", this)
        waitUntil("the order asked in Control") {
            if (alice.stepArrow() == "Resolve" && alice.settled(this) && !alice.shows(order)) alice.tap("Resolve")
            alice.shows(order)
        }
        run()
        assertEquals(2, asked)
        okOrder()
        toMain(control = true)
        alice.tap("Response mode")
        alice.tap("Response mode")
        waitUntil("Alice on Quick again") { alice.engine { device.settings.mode } == ResponseMode.AutoSkip }
        assertEquals(listOf<Remembered>(group), alice.remembered(), "Control left it remembered, unused")
        // TRN-010, STK-239: cleared from Table actions → Autoplay
        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Autoplay") }
        alice.text("Autoplay").performClick()
        waitUntil("the Autoplay list") { alice.showsControl("Clear answer") }
        alice.control("Clear answer").performClick()
        waitUntil("nothing remembered") { alice.remembered().isEmpty() && alice.showsText("Nothing is remembered", substring = true) }
        alice.control("Close").performClick()
        cast("Ember Twinkin", remember = true)
        toMain()
        run()
        assertEquals(3, asked, "asked again once cleared")
        assertIs<Remembered.Order>(alice.remembered().single())
        // STK-233: with a Greeter on the battlefield a Twinkin's triggers are three, more than the remembered group: asked
        cast("Ember Greeter")
        toMain()
        cast("Ember Twinkin", answer = false)
        waitUntil("three triggers asked") { (alice.state.pending?.decision as? Decision.OrderTriggers)?.triggers?.size == 3 && alice.shows(order) }
        run()
        assertEquals(4, asked)
        okOrder()
        toMain()
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
