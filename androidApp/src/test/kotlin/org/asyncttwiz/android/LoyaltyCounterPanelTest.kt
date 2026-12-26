package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.engine.Engine
import arcanum.engine.state.GameState
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.MacroCommand
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * STK-283, STK-284 (owner, 2026-12-24): a loyalty counter that can pay a cost instead ("You may remove a loyalty counter from a planeswalker you control
 * rather than pay this Vehicle's crew cost"), at Alice's table in each response mode. She has an Ember Galley (crew 3), an Ember Regent with three
 * loyalty and no creature, so the counter is the only way left to crew the Galley.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class LoyaltyCounterPanelTest {
    @get:Rule val compose = createComposeRule()
    private val inHand = listOf(Choices.GALLEY, Choices.REGENT, Choices.PROPHET)
    private val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = inHand + List(27) { "Mountain" }, aliceHand = inHand)))
    private val cast get() = kit.toolkit.cast

    @After fun forget() = AutomatumBoards.reset()

    /** Alice's Main 1 in [mode], the Galley and [planeswalkers] on her battlefield. */
    private fun board(mode: ResponseMode, planeswalkers: List<String> = listOf(Choices.REGENT)) {
        kit.opening()
        for (name in listOf(Choices.GALLEY) + planeswalkers) {
            val card = kit.atw(kit.hand(name).first())
            assertTrue(cast.start(card), "$name is cast: ${kit.toolkit.error}")
            kit.playOn("$name on the battlefield") { card in kit.field(name).map(kit::atw) && kit.aliceMain() }
        }
        kit.alice.settings(kit.alice.shown!!.settings.copy(mode = mode))
        kit.settle()
        assertEquals(mode, kit.alice.shown!!.settings.mode)
    }
    private fun GameState.loyalty(name: String = Choices.REGENT): Int = objOrThrow(kit.field(name).single()).counters(CounterKind.Loyalty)
    private fun GameState.crewed(): Boolean = CardType.Creature in Engine.view(this)[kit.field(Choices.GALLEY).single()]!!.characteristics!!.types

    /** One tap activates the Galley's only ability (TBL-122). */
    private fun tapGalley() = kit.tap(kit.item(kit.atw(kit.field(Choices.GALLEY).single())))

    /** Plays on until the Galley is crewed, Alice passing over her own ability where her mode leaves that to her; then the game is the same on Bob's
     * device. */
    private fun untilCrewed() {
        repeat(10) {
            if (!kit.state().crewed()) {
                if (kit.alice.device.status == GameDevice.Status.YourMove && kit.state().stack.isNotEmpty()) kit.alice.pass()
                kit.settle()
            }
        }
        assertTrue(kit.state().crewed(), "crewed: ${kit.alice.device.status}")
        kit.settle()
        val bobs = kit.bob.device.model.engine
        assertTrue(bobs.crewed(), "crewed on Bob's device too: ${kit.bob.device.status}")
        assertEquals(kit.state().loyalty(), bobs.loyalty())
    }

    private fun render() {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize()) {
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        settled()
    }
    private fun settled() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }

    /** The panel asks how the crew cost is paid, its creatures greyed as a way that can't be paid now; nothing is paid yet. */
    private fun assertAsked() {
        compose.onNodeWithContentDescription("Cast panel").assertExists()
        compose.onNodeWithText(CREATURES).assertIsNotEnabled()
        compose.onNodeWithText("It can't be paid now.").assertExists()
        compose.onNodeWithText(COUNTER).assertIsEnabled()
        assertEquals(3, kit.state().loyalty())
        assertTrue(kit.state().stack.isEmpty(), "nothing on the Stack yet")
    }

    /** STK-172: on [mode] the tap asks; Back drops it with the game as it was; asked again, a tap on the counter takes it and crews the Galley. */
    private fun asksFirst(mode: ResponseMode, shot: Boolean = false) {
        board(mode)
        render()
        val before = kit.state().deepCopy()
        compose.runOnIdle { tapGalley() }
        settled()
        assertAsked()
        if (shot) compose.onRoot().captureShot("$SCREENSHOTS/cast-panel/loyalty-counter-asked.png",
            "In Normal, Alice tapped her Ember Galley (crew 3), whose crew cost a loyalty counter can pay instead: she has no creature, so the counter is the " +
                "only way, and the panel still asks, the creatures greyed with \"It can't be paid now.\" and the counter there to choose.")
        androidx.test.espresso.Espresso.pressBack()
        settled()
        assertFalse(cast.open, "Back drops it")
        compose.onNodeWithContentDescription("Cast panel").assertDoesNotExist()
        assertEquals(before, kit.state(), "nothing paid, nothing crewed")
        compose.runOnIdle { tapGalley() }
        settled()
        assertAsked()
        compose.onNodeWithText(COUNTER).performClick()
        settled()
        assertFalse(cast.open, "paid and activated: ${kit.toolkit.error}")
        kit.settle()
        assertEquals(2, kit.state().loyalty())
        untilCrewed()
    }

    // STK-283, STK-284, STK-172, STK-025, CR 602.2b, 118.3
    @Test fun normalAsksBeforeTheCounterGoes() = asksFirst(ResponseMode.Normal, shot = true)

    // STK-283, STK-284, STK-025, CR 602.2b, 118.3
    @Test fun controlAsksBeforeTheCounterGoes() = asksFirst(ResponseMode.FullControl)

    // STK-283, SYS-063: on Quick the same tap crews the Galley at once, the only way taken
    @Test fun quickTakesTheOnlyWayAtOnce() {
        board(ResponseMode.AutoSkip)
        tapGalley()
        assertFalse(cast.open, "nothing asked: ${kit.toolkit.error}")
        kit.settle()
        assertEquals(2, kit.state().loyalty())
        untilCrewed()
    }

    // STK-283, STK-284, STK-277: on Quick while she records a macro: she is in Control then, so the same tap asks, and which planeswalker gives the counter too though she has only one
    @Test fun quickAsksWhileSheRecordsAMacro() {
        board(ResponseMode.AutoSkip)
        render()
        compose.runOnIdle { kit.alice.macro(MacroCommand.Record) }
        settled()
        assertTrue(kit.alice.shown!!.recording)
        compose.runOnIdle { tapGalley() }
        settled()
        assertAsked()
        compose.onNodeWithText(COUNTER).performClick()
        settled()
        assertTrue(cast.targeting, "which one gives the counter is picked on the table: ${kit.toolkit.error}")
        assertEquals(3, kit.state().loyalty())
        compose.runOnIdle { kit.tap(kit.item(kit.atw(kit.field(Choices.REGENT).single()))) }
        settled()
        assertFalse(cast.open, "paid and activated: ${kit.toolkit.error}")
        kit.settle()
        assertEquals(2, kit.state().loyalty())
        assertEquals(listOf("Activate", "ChooseOption", "ChooseObjects"), kit.alice.device.macroShown()!!.recording!!.steps.map { it.kind })
    }

    // STK-284: with two planeswalkers Quick takes the way but not the choice between them
    @Test fun quickAsksWhichPlaneswalker() {
        board(ResponseMode.AutoSkip, listOf(Choices.REGENT, Choices.PROPHET))
        tapGalley()
        assertTrue(cast.targeting, "which one gives the counter is picked on the table: ${kit.toolkit.error}")
        val both = listOf(Choices.REGENT, Choices.PROPHET).map { kit.atw(kit.field(it).single()) }
        assertIs<TablePick.Objects>(cast.pick)
        assertEquals(both.toSet(), cast.glow(kit.alice.play()).intersect(both.toSet()))
        kit.tap(kit.item(both.last()))
        assertFalse(cast.open, "paid and activated: ${kit.toolkit.error}")
        kit.settle()
        assertEquals(listOf(3, 2), listOf(Choices.REGENT, Choices.PROPHET).map { kit.state().loyalty(it) })
        untilCrewed()
    }

    private companion object {
        const val CREATURES = "Tap any number of other untapped creatures you control with total power 3 or more"
        const val COUNTER = "Remove a loyalty counter from a planeswalker you control"
    }
}
