package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Answer
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-05 evening: the cast panel has no OK before Cast and no Cancel. Alice's deck is Ember Bursts ({X}:
 * X damage to any target) and Mountains; with one Mountain X goes from 0 to 1 and no further, and Cast answers X and goes
 * on to the target.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CastPanelChoicesTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.BURST, "Mountain"))))

    private fun render(kit: EngineTableKit = this.kit) {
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
        compose.waitForIdle()
    }

    /** TRN-063: a press of the main button within [MainButtonGuard.MILLIS] of the last one is taken for a double tap's second. */
    private fun notADoubleTap() =
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(MainButtonGuard.MILLIS))

    // STK-023, STK-138, STK-052, STK-140 (owner playtest 2026-11-05 evening): an X cast has no OK of its own and no Cancel; − / + stop at the
    // least X and the most one Mountain pays; Cast answers X and the cast goes on to its target, then resolves
    @Test fun anXCastHasNoOkAndItsXIsBounded() {
        kit.opening()
        kit.playLand()
        val burst = kit.atw(kit.hand(Choices.BURST).first())
        assertTrue(kit.toolkit.cast.start(burst), "the cast begins: ${kit.toolkit.error}")
        render()
        compose.onNodeWithContentDescription("Cast panel").assertExists()
        // STK-023, STK-135: the title names the card cast
        compose.onNode(hasText("Cast Ember Burst") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Value 0").assertExists()
        compose.onNodeWithContentDescription("One less").assertIsNotEnabled()
        compose.onNodeWithContentDescription("One more").assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Value 1").assertExists()
        compose.onNodeWithContentDescription("One more").assertIsNotEnabled()
        compose.onNodeWithText("OK").assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Set the value, then Cast.").assertExists()
        compose.onNodeWithText("Cast").assertIsEnabled()
        compose.onRoot().captureShot("$SCREENSHOTS/cast-panel/x-cast.png",
            "Alice began casting Ember Burst ({X}) with one Mountain and tapped + once: the cast panel shows X at 1 in its box (a tap on it would open a numeric input) with + greyed at the most her mana pays, the Mana section naming the Mountain that will pay it (STK-024: the outline follows X), the eye, and Cast on the main button, no OK and no Cancel.")
        compose.onNodeWithText("Cast").performClick()
        compose.waitForIdle()
        assertTrue(kit.toolkit.cast.targeting, "X answered, the target is next")
        compose.onNode(hasText("Choose any target") and isHeading()).assertExists()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        kit.tap(kit.scene().items.single { it.kind == TableItemKind.LIFE && it.owner == kit.f.b })
        kit.playOn("the Burst resolving") { kit.state().player(PlayerId(kit.f.b)).life == 19 }
        assertEquals(19, kit.state().player(PlayerId(kit.f.b)).life)
    }

    // STK-139, STK-023, STK-138 (independent review, 2026-12-24: Cast dropped an X written in the numeric input unless its check was pressed
    // first): Cast answers the X as written; one the mana can't pay greys Cast
    @Test fun castTakesTheXAsWritten() {
        kit.opening()
        kit.playLand()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.BURST).first())), "the cast begins: ${kit.toolkit.error}")
        render()
        compose.onNodeWithContentDescription("Value 0").performClick()
        compose.onNodeWithContentDescription("Number").performTextReplacement("5")
        compose.waitForIdle()
        compose.onNodeWithText("At most 1.").assertExists()
        compose.onNodeWithText("Cast").performClick()
        compose.waitForIdle()
        assertFalse(kit.toolkit.cast.targeting, "nothing is cast with an X that can't be paid")
        notADoubleTap()
        compose.onNodeWithContentDescription("Number").performTextReplacement("1")
        compose.waitForIdle()
        compose.onNodeWithText("Cast").performClick()
        compose.waitForIdle()
        assertTrue(kit.toolkit.cast.targeting, "X answered, the target is next")
        kit.tap(kit.scene().items.single { it.kind == TableItemKind.LIFE && it.owner == kit.f.b })
        kit.playOn("the Burst resolving") { kit.state().player(PlayerId(kit.f.b)).life == 19 }
    }

    // STK-139, STK-163 (independent review, 2026-12-24): an X already chosen, its numeric input open again while the payment is: Cast takes the
    // number written first. The Mountain picked doesn't pay the new X, so the panel stays, showing it; with the Shard picked too, Cast casts
    @Test fun castTakesAnEarlierXAsWritten() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.BURST, Choices.SHARD, "Mountain"))))
        val cast = kit.toolkit.cast
        kit.opening()
        val mountain = kit.playLand()
        val shard = kit.atw(kit.hand(Choices.SHARD).first())
        assertTrue(cast.start(shard), "the Shard is cast: ${kit.toolkit.error}")
        kit.playOn("the Shard on the battlefield") { shard in kit.field(Choices.SHARD).map(kit::atw) && kit.aliceMain() }
        cast.autotap = false
        assertTrue(cast.start(kit.atw(kit.hand(Choices.BURST).first())), "the cast begins: ${kit.toolkit.error}")
        // At the payment with X 1 and Bob chosen, nothing picked to pay it yet
        assertTrue(cast.answer(Answer.Number(1)), "X 1")
        assertTrue(cast.targeting, "the target next")
        kit.tap(kit.scene().items.single { it.kind == TableItemKind.LIFE && it.owner == kit.f.b })
        kit.tap(kit.item(mountain))
        assertTrue(cast.paying && cast.paid && cast.pick == null, "X 1, the target chosen, the Mountain pays")
        render(kit)
        compose.onNodeWithContentDescription("Value 1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Number").performTextReplacement("2")
        compose.waitForIdle()
        notADoubleTap()
        compose.onNodeWithText("Cast").performClick()
        compose.waitForIdle()
        assertTrue(cast.open, "not cast with the X as it was")
        compose.onNodeWithContentDescription("Value 2").assertExists()
        assertFalse(cast.paid, "the Mountain alone doesn't pay X 2")
        kit.tap(kit.item(shard))
        compose.waitForIdle()
        assertTrue(cast.paid, "the Mountain and the Shard pay it")
        notADoubleTap()
        compose.onNodeWithText("Cast").performClick()
        kit.playOn("the Burst resolving") { kit.state().player(PlayerId(kit.f.b)).life == 18 }
    }

    // STK-023, STK-138: with no mana at all X can only be 0 (Ember Burst costs nothing then); + stays greyed
    @Test fun withNoManaXStaysAtItsLeast() {
        kit.opening()
        val burst = kit.atw(kit.hand(Choices.BURST).first())
        assertTrue(kit.toolkit.cast.start(burst), "the cast begins: ${kit.toolkit.error}")
        render()
        compose.onNodeWithContentDescription("Value 0").assertExists()
        compose.onNodeWithContentDescription("One more").assertIsNotEnabled()
        compose.onNodeWithText("Cast").assertIsEnabled()
    }
}
