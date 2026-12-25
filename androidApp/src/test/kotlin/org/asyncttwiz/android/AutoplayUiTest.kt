package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.appui.AppPlatform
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
 * Autoplay (owner, 2026-12-06), on Alice's table: the order of her triggers and a "you may" of hers show a "Remember" switch;
 * answered with it on, the answer is remembered in her settings for the game, Table actions → Autoplay lists what is remembered
 * with its cards and a clear button each, and what is remembered is answered by itself the next time while what was cleared is
 * asked again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class AutoplayUiTest {
    @get:Rule val compose = createComposeRule()
    private val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.TWIN))))
    private val toolkit = kit.toolkit
    private var version by mutableIntStateOf(0)

    @After fun forget() = AutomatumBoards.reset()

    private fun render() {
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.a).showPlaysMillis = 0
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize()) {
                            version
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun refresh() { kit.settle(); version++; compose.waitForIdle() }
    private fun pending(): Decision? = kit.state().pending?.decision
    private fun remembered() = kit.alice.device.settings.autoplay.remembered

    /** Alice casts a free Opal Twin; on until a decision of hers opens (its triggers' order, or with that remembered its "you may"). */
    private fun castTwin() {
        val card = kit.atw(kit.hand(Choices.TWIN).first())
        assertTrue(toolkit.cast.start(card), "the Twin is cast: ${toolkit.error}")
        kit.playOn("the Twin's first question") {
            if (pending() == null && kit.state().stack.isNotEmpty() && kit.state().priority.holder == kit.me &&
                kit.alice.device.status == GameDevice.Status.YourMove) kit.alice.pass()
            pending() != null
        }
        refresh()
    }

    /** Alice passes until a decision of hers opens or the Stack is empty. */
    private fun resolveTriggers() {
        kit.playOn("the Twin's triggers resolving") {
            if (pending() == null && kit.state().stack.isNotEmpty() && kit.state().priority.holder == kit.me &&
                kit.alice.device.status == GameDevice.Status.YourMove) kit.alice.pass()
            pending() != null || kit.state().stack.isEmpty()
        }
        refresh()
    }

    // STK-176, STK-233 (push review 2026-12-24): Remember turned on is still on after the panel's eye hid it and showed it again, and OK
    // remembers the group of triggers
    @Test fun rememberStaysOnThroughTheEye() {
        render()
        kit.opening()
        castTwin()
        assertIs<Decision.OrderTriggers>(pending(), "the Twin's two triggers to order")
        fun eye(action: String) {
            compose.onNode(hasContentDescription("$action Automatum panel") and hasClickAction(), useUnmergedTree = true).performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("Remember").assertIsOff().performClick()
        eye("Hide")
        compose.onNodeWithContentDescription("Remember").assertDoesNotExist()
        eye("Show")
        compose.onNodeWithContentDescription("Remember").assertIsOn()
        compose.onNodeWithText("OK").performClick()
        refresh()
        assertIs<Remembered.Order>(remembered().single(), "the group remembered")
    }

    // STK-232, STK-233, STK-239, STK-183, STK-185, TRN-010 (Autoplay, owner 2026-12-06): Remember on the order of Alice's triggers and on her "you may"
    // remembers them; Table actions → Autoplay lists both with their cards; clearing the "you may" asks it again next time
    // while the remembered order goes on by itself
    @Test fun rememberedAnswersAreListedAndClearedFromTableActions() {
        render()
        kit.opening()
        castTwin()
        assertIs<Decision.OrderTriggers>(pending(), "the Twin's two triggers to order")
        compose.onNode(hasText("Order triggers") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Remember").assertIsOff().performClick()
        compose.onNodeWithContentDescription("Remember").assertIsOn()
        captureShot("$SCREENSHOTS/questions/autoplay-remember.png", "Alice's Opal Twin entered: the order of its two triggers with " +
            "the Remember switch turned on under the list, before OK.")
        compose.onNodeWithText("OK").performClick()
        refresh()
        val order = assertIs<Remembered.Order>(remembered().single(), "the group remembered")
        assertEquals(listOf(Choices.TWIN, Choices.TWIN), order.abilities.map { it.name })
        resolveTriggers()
        val may = assertIs<Decision.May>(pending(), "the Twin's \"you may draw a card\"")
        compose.onNodeWithContentDescription("Remember").assertIsOff().performClick()
        compose.onNodeWithText("Yes").performClick()
        refresh()
        val yes = assertIs<Remembered.May>(remembered().last())
        assertTrue(yes.yes && yes.ability.name == Choices.TWIN && yes.question == may.text, "$yes")
        resolveTriggers()
        // Table actions → Autoplay: both entries, each with its card(s) and a clear button
        compose.onNodeWithContentDescription("Table actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Autoplay").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Remembered: ${autoplayWords(yes)}").assertExists()
        compose.onNodeWithContentDescription("Remembered: ${autoplayWords(order)}").assertExists()
        compose.onNodeWithText("Yes").assertExists()
        compose.onNodeWithText("In this order, the top one resolving first").assertExists()
        assertEquals(2, compose.onAllNodes(hasContentDescription("Clear answer")).fetchSemanticsNodes().size)
        captureShot("$SCREENSHOTS/questions/autoplay.png", "Table actions → Autoplay after Alice answered her Opal Twin's trigger " +
            "order and its \"you may draw a card\" with Remember on: the yes and the order, each with its cards and a clear button.")
        // Clearing the "you may"
        compose.onAllNodes(hasContentDescription("Clear answer"))[0].performClick()
        refresh()
        assertEquals(listOf<Remembered>(order), remembered(), "the yes cleared, the order kept")
        compose.onAllNodes(hasContentDescription("Close") or hasText("Close")).onFirst().performClick()
        compose.waitForIdle()
        // The next Twin: its order goes on by itself, its "you may" is asked again
        castTwin()
        resolveTriggers()
        assertIs<Decision.May>(pending(), "the cleared \"you may\" asked again (the order wasn't)")
        compose.onNodeWithContentDescription("Remember").assertIsOff()
        val orders = kit.alice.device.session.events.flatMap { it.engine?.steps.orEmpty() }
            .count { ((it.input as? arcanum.engine.input.Input.Answer)?.answer is arcanum.engine.decision.Answer.Order) }
        assertEquals(2, orders, "both orders answered, the second by her device's autoplay")
    }
}
