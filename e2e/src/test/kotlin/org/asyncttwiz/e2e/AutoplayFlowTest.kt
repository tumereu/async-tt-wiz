package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.android.EngineShownProbe
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.Remembered
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.After
import org.junit.Test
import java.util.Collections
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
    private val aliceEngine = HeldWorker()

    @After fun noProbes() { EngineShownProbe.all = null; AppLog.observer = null; aliceEngine.release() }

    private fun E2ePlayer.remembered(): List<Remembered> = engine { device.settings.autoplay.remembered }
    private fun E2ePlayer.orders(): List<List<Int>> = engine { device.session.events + device.session.pending }
        .flatMap { it.engine?.steps.orEmpty() }.mapNotNull { ((it.input as? Input.Answer)?.answer as? Answer.Order)?.order }

    // STK-232, STK-236, STK-237, STK-026, HIS-095 (Autoplay, owner 2026-12-06): Alice answers her Ember Watcher's "you may gain 1 life"
    // yes with Remember on in Bob's turn; Bob's phone learns it. Alice leaves; Bob casts again and his phone gives her remembered
    // yes for her: she gains the life, his game goes on to his main phase without waiting for her, and her catch-up playback on
    // her return (Quick) doesn't stop at the answer given for her. Problem report YHQ8WZ (STK-237, HIS-095): nor does her panel
    // flash open on the board asking it as playback draws it, in her catch-up or live with her at the table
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
        // YHQ8WZ: her "you may" panel (its Yes, its Remember switch) never opens on a board playback passes by
        var panelSeen: String? = null
        everyRun += {
            if (panelSeen == null && (alice.shows(hasText("Yes")) || alice.showsControl("Remember")))
                panelSeen = "at ${alice.game?.shown?.status}, her life ${alice.state.player(alice.me).life}"
        }
        waitUntil("Alice caught up") {
            if (alice.showsWatch() && alice.game?.shown?.status == GameDevice.Status.CatchUp) alice.tapToWatch()
            alice.state.player(alice.me).life == 22 && alice.game?.shown?.behind == false
        }
        assertFalse(stopped, "no playback stop at the answer given for her")
        assertEquals(null, panelSeen, "no panel of hers opened in her catch-up")
        // YHQ8WZ, live: Bob casts again with Alice at the table; his phone gives her yes, her table plays it without her panel
        bobCastsAPup(aliceAlong = true)
        // Bob only presses Resolve, never plays along: that would end his turn when Alice's table came late
        waitUntil("Alice's table at her third life gained") {
            if (bob.stepArrow() == "Resolve") bob.once { bob.tap("Resolve") }
            alice.state.player(alice.me).life == 23 && alice.game?.shown?.behind == false && bob.inOwnMain() && bob.state.stack.isEmpty()
        }
        assertFalse(stopped, "no playback stop at the answer given for her, live")
        assertEquals(null, panelSeen, "no panel of hers opened live")
        // STK-237, HIS-239: an event of its own in the game log: to Bob his assumption of her answer, to her her own
        bob.openGameLog(this)
        waitUntil("Bob's log naming her answer") { bob.gameLogLines().any { "${alice.name} chose yes (assumed) · " in it } }
        alice.openGameLog(this)
        waitUntil("Alice's log naming her answer") { alice.gameLogLines().any { it.startsWith("You chose") } }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-261, STK-237, STK-233, HIS-095, STK-185 (problem report YHQ8WZ): Alice orders her Ember Sentinel's three triggers (their order
    // matters, so Quick asks) on Bob's cast with Remember on; Bob's phone learns it. On his next casts his phone gives her order for her in
    // his event: her table plays it without her order panel opening (nor its Remember switch), live with her at the table and in her
    // catch-up on her return
    @Test fun aRememberedOrderGivenOnTheOtherPhoneOpensNoPanelInPlayback() {
        startGame(TestDeck("Sentinels", listOf(TestCards.sentinel to 40)), TestDeck("Pups", listOf(TestCards.pup to 40)))
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Sentinel", this)
        waitUntil("the Sentinel on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Sentinel").isNotEmpty() && alice.inOwnMain() }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.active == bob.me }
        fun life() = alice.state.player(alice.me).life
        /** Bob casts a Pup and presses Resolve until his Stack is empty (STK-213); [ordering]: Alice orders her triggers meanwhile. */
        fun bobCastsAPup(aliceAlong: Boolean, ordering: Boolean = false) {
            val before = bob.state.player(alice.me).life
            bob.playFromHand("Ash Pup", this)
            if (ordering) {
                waitUntil("Alice asked the order of her Sentinel's triggers", along = listOf(bob)) { alice.shows(order) && alice.settled(this) }
                alice.described("Remember").performClick()
                waitUntil("Remember on") { alice.shows(androidx.compose.ui.test.hasContentDescription("Remember") and isOn()) }
                alice.tapDecided { alice.text("OK").performClick() }
            }
            waitUntil("Bob's Stack resolved, his Main 1 again", along = if (aliceAlong) listOf(alice) else emptyList()) {
                if (bob.stepArrow() == "Resolve" && bob.settled(this)) bob.once { bob.tap("Resolve") }
                bob.state.player(alice.me).life == before + 1 && bob.state.stack.isEmpty() && bob.inOwnMain() &&
                    bob.engine { device.session.pending.isEmpty() }
            }
        }
        bobCastsAPup(aliceAlong = true, ordering = true)
        waitUntil("her order remembered and Bob's phone told") {
            alice.remembered().singleOrNull() is Remembered.Order && bob.engine { device.opponentAutoplay.remembered.size } == 1
        }
        // Bob never plays along while her table comes late: it would end his turn, and his next Pup couldn't be cast (merge gate, 2027-01-01)
        waitUntil("all of Alice's on the server, her table caught up") {
            alice.engine { device.session.pending.isEmpty() } && alice.game?.shown?.behind == false && life() == 21
        }
        // Her table's toolkit, as her table composes (what the panel, the hand's dimming and the main button's OK go by)
        var toolkit: org.asyncttwiz.android.TableToolkitController? = null
        org.asyncttwiz.android.TableProbes.composedWith = { me, inputs ->
            if (me == alice.me.value) inputs.filterIsInstance<org.asyncttwiz.android.TableToolkitController>().firstOrNull()?.let { toolkit = it }
        }
        var panelSeen: String? = null
        everyRun += {
            val t = toolkit
            val why = when {
                alice.shows(order) || alice.showsControl("Remember") -> "her order panel"
                t != null && t.flows.answering != null -> "her question answered on her table"
                t != null && t.current()?.let(t::handDimmed) == true -> "her hand dimmed"
                alice.stepArrow() == "OK" -> "the main button's OK"
                else -> null
            }
            if (panelSeen == null && why != null) panelSeen = "$why at ${alice.game?.shown?.status}, her life ${life()}"
        }
        // Live: Alice at the table
        bobCastsAPup(aliceAlong = true)
        waitUntil("Alice's table caught up") { life() == 22 && alice.game?.shown?.behind == false }
        assertEquals(null, panelSeen, "no order panel of hers opened live")
        // Her catch-up on her return
        away(alice, bob)
        bobCastsAPup(aliceAlong = false)
        alice.back()
        waitUntil("Alice caught up") {
            if (alice.showsWatch() && alice.game?.shown?.status == GameDevice.Status.CatchUp) alice.tapToWatch()
            life() == 23 && alice.game?.shown?.behind == false
        }
        assertEquals(null, panelSeen, "no order panel of hers opened in her catch-up")
        org.asyncttwiz.android.TableProbes.composedWith = null
        assertEquals(3, alice.orders().size, "her three orders, two given for her")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-261, STK-237, SYS-025, STK-185 (problem report 6NTXY5): Alice plays a Mountain with her Ember Waymark out and orders its three
    // landfall triggers (their order matters, so Quick asks) with Remember on. On her next turn her land play's order is hers by
    // Autoplay, folded into the land play's own event:
    // her table draws the land play's own board (SYS-025; held there here, as on a busy phone, until her table has judged it) without
    // her order panel opening (it flashed open for 30–81 ms), and the log says why
    @Test fun aRememberedOrderOpensNoPanelOnHerOwnLandPlaysBoard() {
        startGame(TestDeck("Waymarks", listOf(TestCards.waymark to 8, TestCards.mountain to 32)), TestDeck("Mountains", listOf(TestCards.mountain to 40)),
            aliceWorker = aliceEngine, deal = { a, _ -> "Ember Waymark" in hand(a) && hand(a).count { it == "Mountain" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        fun life() = alice.state.player(alice.me).life
        alice.playFromHand("Ember Waymark", this)
        waitUntil("the Waymark on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Waymark").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Mountain", this)
        waitUntil("Alice asked the order of her Waymark's triggers", along = listOf(bob)) { alice.shows(order) && alice.settled(this) }
        alice.described("Remember").performClick()
        waitUntil("Remember on") { alice.shows(androidx.compose.ui.test.hasContentDescription("Remember") and isOn()) }
        alice.tapDecided { alice.text("OK").performClick() }
        waitUntil("her order remembered and her triggers resolved", along = listOf(bob)) {
            alice.remembered().singleOrNull() is Remembered.Order && life() == 21 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.active == bob.me }
        // A land of his played: seven cards at his cleanup, none to discard
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's next Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 && alice.settled(this) }
        // Her land play's own board stays the one her table draws ([HeldWorker]: what follows it waits) until her table has judged
        // the question open on it: its panel opened, or the question passed by with the log saying why
        val her = alice.me.value.take(8)
        val lines = Collections.synchronizedList(mutableListOf<String>())
        AppLog.observer = { _, line -> if ("Choice panel of OrderTriggers" in line || "Own question OrderTriggers" in line) lines += line }
        EngineShownProbe.all = { me, shown, _ -> if (me == alice.id && shown.ownActionShown) aliceEngine.holding = true }
        alice.playFromHand("Mountain", this)
        // The panel's own line ends in "opens" ("… opens: nothing before it plays any more" is its hold ending, not the panel)
        fun opened(line: String) = line.endsWith(" of $her opens") || " of $her closes after " in line
        waitUntil("her land play's own board judged on her table: ${synchronized(lines) { lines.toList() }}") {
            synchronized(lines) { lines.any(::opened) || lines.any { "passes by" in it && "early board" in it } }
        }
        assertTrue(alice.game?.shown?.ownActionShown == true, "her table still on her land play's own board")
        EngineShownProbe.all = null
        aliceEngine.release()
        waitUntil("her order given for her and her triggers resolved", along = listOf(bob)) {
            life() == 22 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        AppLog.observer = null
        assertEquals(emptyList(), synchronized(lines) { lines.filter(::opened) }, "no order panel of hers opened: ${synchronized(lines) { lines.toList() }}")
        assertEquals(2, alice.orders().size, "her two orders, the second given by Autoplay")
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
