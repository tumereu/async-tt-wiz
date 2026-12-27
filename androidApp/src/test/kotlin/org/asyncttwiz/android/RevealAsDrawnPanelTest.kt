package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.game.GameDevice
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
 * STK-265 (owner, 2026-12-23): revealing a card as it is drawn is a yes or no about that one card (cards are drawn one at a time,
 * CR 121.2): miracle's "You may reveal this card as you draw it." with the drawn card at the panel's right, and a permanent's "You may
 * reveal the first card you draw each turn as you draw it." with that permanent there and the drawn card under "About:". Alice's deck is
 * invented Ember Epiphanies (miracle {R}); in the second test an Ember Oracle-Priest (God-Eternal Kefnet's wording) is on her battlefield.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class RevealAsDrawnPanelTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() {
        AutomatumBoards.reset()
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("card-appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val frame = mutableIntStateOf(0)
    /** Draws the table anew with the game as it is now. */
    private fun refresh() { compose.runOnIdle { frame.intValue++ }; compose.waitForIdle() }

    private fun render(kit: EngineTableKit) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        key(frame.intValue) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Alice keeps, ends her first turn and plays on to her second turn's draw, until the reveal question [text] is hers to answer. */
    private fun toReveal(kit: EngineTableKit, text: String): Decision.May {
        kit.opening()
        if (kit.hand(Choices.PRIEST).isNotEmpty()) {
            val priest = kit.atw(kit.hand(Choices.PRIEST).first())
            assertTrue(kit.toolkit.cast.start(priest), "the Oracle-Priest is cast: ${kit.toolkit.error}")
            kit.playOn("the Oracle-Priest on the battlefield") { priest in kit.field(Choices.PRIEST).map(kit::atw) && kit.aliceMain() }
        }
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.playOn("Alice's reveal of her draw", rounds = 40) {
            val d = kit.state().pending?.decision
            d is Decision.May && d.player == kit.me && d.text == text && kit.alice.device.status == GameDevice.Status.YourMove
        }
        return assertIs(kit.state().pending?.decision)
    }

    // STK-265, CR 702.94a: miracle's reveal is a yes or no about the card drawn, the card at the panel's right; Yes reveals it and its
    // trigger follows
    @Test fun miraclesRevealIsAYesOrNoAboutTheCardDrawn() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.EPIPHANY))))
        val reveal = toReveal(kit, "You may reveal this card as you draw it.")
        assertEquals(emptyList(), reveal.about, "the source is the card drawn itself")
        assertEquals(Choices.EPIPHANY, kit.state().obj(assertIs<ObjectId.Card>(reveal.source))?.definition?.faces?.first()?.name)
        render(kit)
        // STK-285: its keyword is the title
        compose.onNodeWithText("Miracle").assertIsDisplayed()
        compose.onNodeWithTag(CHOICE_SOURCE_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("Yes").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("No").onFirst().assertIsDisplayed()
        compose.onRoot().captureShot("$SCREENSHOTS/engine/reveal-as-drawn.png",
            "Alice draws an Ember Epiphany, a miracle card, as the first card of her second turn: the choice panel asks \"You may " +
                "reveal this card as you draw it.\" as a yes or no, the drawn card at its right, with No and Yes.")
        compose.onAllNodesWithText("Yes").onFirst().performClick()
        compose.waitForIdle()
        kit.settle()
        val after = kit.state().pending?.decision
        assertTrue(kit.state().stack.isNotEmpty() || after is Decision.May && after.text != reveal.text,
            "revealed: the miracle trigger follows (${kit.state().stack}, $after)")
    }

    // STK-265, CR 701.20a, 701.20c: a permanent's "You may reveal the first card you draw each turn as you draw it." asks of the same one card
    // after miracle's own: the permanent at the right, the card drawn under "About:"
    @Test fun aPermanentsRevealAsksAboutTheCardDrawn() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.EPIPHANY), aliceHand = listOf(Choices.PRIEST))))
        val miracle = toReveal(kit, "You may reveal this card as you draw it.")
        render(kit)
        compose.onAllNodesWithText("No").onFirst().performClick()
        compose.waitForIdle()
        kit.playOn("the Oracle-Priest's reveal") {
            val d = kit.state().pending?.decision
            d is Decision.May && d.text == "You may reveal the first card you draw each turn as you draw it."
        }
        val priest = assertIs<Decision.May>(kit.state().pending?.decision)
        assertEquals(listOf(miracle.source), priest.about, "the same card drawn")
        assertEquals(Choices.PRIEST, kit.state().obj(assertIs<ObjectId.Card>(priest.source))?.definition?.faces?.first()?.name)
        refresh()
        compose.onNodeWithText("About:").assertIsDisplayed()
        compose.onAllNodesWithText("Yes").onFirst().assertIsDisplayed()
    }
}
