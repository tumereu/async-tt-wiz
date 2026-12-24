package org.asyncttwiz.android

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.Remembered
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Problem report YHQ8WZ: the order of Alice's triggers, remembered with Autoplay and given for her, came up on her table as
 * playback drew the board asking it: her choice panel opened for a moment, her hand dimmed and the main button said OK, then
 * playback moved on. Problem report 6NTXY5: so did it on the board of her own land play, shown before her phone folded the
 * remembered order into its event (SYS-025). Alice's whole app ([LiveTableKit], [TableScreen]) with Bob's phone beside it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class RememberedAnswerPlaybackTest {
    @get:Rule val compose = createComposeRule()
    private var screen: LiveTableScreen? = null

    @After fun close() { EngineShownProbe.all = null; screen?.close() }

    private fun failure(what: String) = "$what; the table's moments:\n" + screen!!.moments.takeLast(120).joinToString("\n")

    private val order = hasText("Order triggers") and isHeading()

    // STK-261, STK-237, STK-233, HIS-095, STK-185 (problem report YHQ8WZ): Alice orders her Ember Sentinel's three triggers (their order
    // matters, so Quick asks) on Bob's cast of an Ash Pup with Remember on; Bob's phone learns it. On his next cast the order is given for
    // her: her table plays his cast and the order without her panel opening, her hand dimming or the main button offering OK
    @Test fun aRememberedTriggerOrderOpensNoPanelAsPlaybackDrawsIt() {
        val kit = LiveTableKit(EngineGameFixture(aliceCards = listOf(Choices.SENTINEL), bobCards = listOf(Choices.PUP)))
        kit.keep()
        kit.playUntil("Bob's Main 1 with Alice's Sentinel out", plan = { game, s ->
            if (game === kit.alice && kit.inMain(game) && kit.field(Choices.SENTINEL, kit.me, s).isEmpty()) { kit.cast(game, Choices.SENTINEL); true }
            else false
        }) { kit.inMain(kit.bob) && kit.field(Choices.SENTINEL, kit.me).isNotEmpty() }
        val s = LiveTableScreen(compose, kit).also { screen = it }
        s.open()
        fun life() = kit.alice.shown?.engine?.player(kit.me)?.life
        /** Bob's phone: he lets what is on the Stack resolve (STK-213: after his own cast he presses Resolve himself). */
        fun bobResolves() {
            val b = kit.state(kit.f.b)
            if (kit.bob.device.status == GameDevice.Status.YourMove && b.stack.isNotEmpty() && b.priority.holder == kit.other &&
                b.pending == null) kit.bob.pass()
        }
        fun bobsMainAgain() = kit.inMain(kit.bob) && kit.alice.shown?.behind == false && kit.alice.shown?.engine?.stack?.isEmpty() == true
        val start = life()!!
        kit.cast(kit.bob, Choices.PUP)
        assertTrue(s.runUntil(20_000) { bobResolves(); compose.onAllNodes(order).fetchSemanticsNodes().isNotEmpty() },
            failure("Alice asked the order of her Sentinel's triggers"))
        s.run(1_000)
        compose.onNode(hasContentDescription("Remember")).performClick()
        s.run(200)
        compose.onNode(hasContentDescription("Remember") and isOn()).assertExists()
        compose.onAllNodes(hasText("OK"))[0].performClick()
        assertTrue(s.runUntil(20_000) { bobResolves(); life() == start + 1 && bobsMainAgain() &&
            kit.alice.device.settings.autoplay.remembered.size == 1 }, failure("her order remembered and her triggers resolved"))
        assertIs<Remembered.Order>(kit.alice.device.settings.autoplay.remembered.single())
        // Bob's phone learns her autoplay (the server says it with each update)
        kit.bob.device.autoplays(mapOf(kit.f.a to kit.alice.device.settings.autoplay))
        val seen = mutableListOf<String>()
        fun watch() {
            val toolkit = s.toolkit ?: return
            val board = toolkit.current()
            val status = kit.alice.shown?.status?.let { it::class.simpleName }
            if (compose.onAllNodes(order).fetchSemanticsNodes().isNotEmpty()) seen += "her order panel at $status"
            if (compose.onAllNodes(hasContentDescription("Remember")).fetchSemanticsNodes().isNotEmpty()) seen += "her Remember switch at $status"
            if (board != null && toolkit.handDimmed(board)) seen += "her hand dimmed at $status"
            if (s.mainButton("OK")) seen += "the main button's OK at $status"
            if (toolkit.flows.answering != null) seen += "her question answered on the table at $status"
        }
        kit.cast(kit.bob, Choices.PUP)
        assertTrue(s.runUntil(20_000) { bobResolves(); watch(); life() == start + 2 && bobsMainAgain() },
            failure("her order given for her and her table caught up"))
        assertEquals(emptyList(), seen.distinct(), failure("nothing of her question shown as playback drew it"))
    }

    // STK-261, STK-237, SYS-025, STK-185 (problem report 6NTXY5): Alice plays a Mountain with her Ember Waymark out and orders its three
    // landfall triggers (their order matters, so Quick asks) with Remember on. On her next turn her land play's order is hers by
    // Autoplay, folded into the land play's own event:
    // the land play's own board, drawn before that answer is made (held on her table here as on a busy phone), opens no order panel,
    // dims no hand and gives the main button no OK, and the log says why
    @Test fun aRememberedTriggerOrderOpensNoPanelOnHerOwnLandPlaysBoard() {
        val engine = HeldMain()
        val kit = LiveTableKit(EngineGameFixture(aliceCards = listOf(Choices.WAYMARK, "Mountain"), bobCards = listOf("Mountain")), engine)
        kit.keep()
        kit.playUntil("Alice's Main 1 with her Waymark out", plan = { game, s ->
            if (game === kit.alice && kit.inMain(game) && kit.field(Choices.WAYMARK, kit.me, s).isEmpty()) { kit.cast(game, Choices.WAYMARK); true }
            else false
        }) { kit.inMain(kit.alice) && kit.field(Choices.WAYMARK, kit.me).isNotEmpty() }
        val s = LiveTableScreen(compose, kit).also { screen = it }
        s.open()
        fun life() = kit.alice.shown?.engine?.player(kit.me)?.life
        fun caughtUp() = kit.inMain(kit.alice) && kit.alice.shown?.behind == false && kit.alice.shown?.engine?.stack?.isEmpty() == true &&
            kit.alice.shown?.engine?.pending == null
        fun playAMountain() {
            s.tapInHand("Mountain")
            s.run(500)
            s.tapInHand("Mountain")
        }
        val start = life()!!
        playAMountain()
        assertTrue(s.runUntil(20_000) { compose.onAllNodes(order).fetchSemanticsNodes().isNotEmpty() },
            failure("Alice asked the order of her Waymark's triggers"))
        s.run(1_000)
        compose.onNode(hasContentDescription("Remember")).performClick()
        s.run(200)
        compose.onNode(hasContentDescription("Remember") and isOn()).assertExists()
        compose.onAllNodes(hasText("OK"))[0].performClick()
        assertTrue(s.runUntil(20_000) { life() == start + 1 && caughtUp() && kit.alice.device.settings.autoplay.remembered.size == 1 },
            failure("her order remembered and her triggers resolved"))
        assertIs<Remembered.Order>(kit.alice.device.settings.autoplay.remembered.single())
        // Bob's turn, then hers again
        val turn = kit.state().turn.number
        kit.alice.endTurn()
        var bobEnded = false
        assertTrue(s.runUntil(60_000) {
            if (!bobEnded && kit.inMain(kit.bob)) { bobEnded = true; kit.bob.endTurn() }
            caughtUp() && kit.state().turn.number == turn + 2
        }, failure("Alice's next Main 1"))
        val seen = mutableListOf<String>()
        fun watch() {
            val toolkit = s.toolkit ?: return
            val board = toolkit.current()
            val at = kit.alice.shown?.let { "${it.status::class.simpleName}${if (it.ownActionShown) " (her land play's own board)" else ""}" }
            if (compose.onAllNodes(order).fetchSemanticsNodes().isNotEmpty()) seen += "her order panel at $at"
            if (compose.onAllNodes(hasContentDescription("Remember")).fetchSemanticsNodes().isNotEmpty()) seen += "her Remember switch at $at"
            if (board != null && toolkit.handDimmed(board)) seen += "her hand dimmed at $at"
            if (s.mainButton("OK")) seen += "the main button's OK at $at"
            if (toolkit.flows.answering != null) seen += "her question answered on the table at $at"
        }
        // What follows her land play's own board waits while her table draws it
        EngineShownProbe.all = { me, shown, _ -> if (me == kit.f.a && shown.ownActionShown) engine.holding = true }
        val judged = s.moments.size
        playAMountain()
        assertTrue(s.runUntil(5_000) { watch(); engine.holding }, failure("her land play's own board shown"))
        val early = kit.alice.shown
        assertTrue(early?.ownActionShown == true && early.engine.pending?.decision is Decision.OrderTriggers,
            failure("her land play's own board asking her order"))
        s.run(1_500)
        watch()
        assertTrue(kit.alice.shown === early, failure("her table still on her land play's own board"))
        assertEquals(emptyList(), seen.distinct(), failure("nothing of her question shown on her land play's own board"))
        assertTrue(s.moments.drop(judged).any { "Own question OrderTriggers" in it && "passes by" in it && "early board" in it },
            failure("the log says why her question opens nothing"))
        EngineShownProbe.all = null
        engine.release()
        assertTrue(s.runUntil(20_000) { watch(); life() == start + 2 && caughtUp() }, failure("her order given and her triggers resolved"))
        assertEquals(emptyList(), seen.distinct(), failure("nothing of her question shown after her land play's own board either"))
    }

    /**
     * [EngineWorker.Direct] with an own action's board shown at its performed point (SYS-025: its release given), and what it hands
     * the main thread waiting while [holding]: the table keeps the board it was given last while the rest of the action is
     * worked out, as on a busy phone, until [release].
     */
    private class HeldMain : EngineWorker {
        var holding = false
        private val held = ArrayDeque<() -> Unit>()
        override fun run(work: () -> Unit) = work()
        override fun <T> call(work: () -> T, done: (T) -> Unit) = done(work())
        override fun main(work: () -> Unit) { if (holding) held.addLast(work) else work() }
        override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) { work {}; released() }
        fun release() { holding = false; while (held.isNotEmpty()) held.removeFirst()() }
    }
}
