package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.appui.AppPlatform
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * STK-183, STK-262 (owner, 2026-12-23): Alice's Wearying Gale ("Whenever a creature attacks, it gets -1/-0 until end of turn.") triggers
 * once for each of her three attacking Ember Leeches. In Normal she is asked their order (CR 603.3b): each row is the Gale with its line
 * and, at its right, the Leech that trigger is about; a tap on a card in a row makes it blink on her battlefield, the panel stepping aside
 * with the order she made kept.
 * In the Stack list, a tap on an ability's entry blinks its source the same way.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TriggerOrderAboutTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private fun render(k: EngineTableKit) {
        // HIS-112: no plays shown (her own triggers would hold her table a moment each)
        HistoryPlaybackPreferences(AppPlatform.current, k.f.a).showPlaysMillis = 0
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides k.routes) {
                        Box(Modifier.fillMaxSize()) {
                            TableSurface(k.f.game, k.alice.play(), k.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = k.toolkit::handle, toolkit = k.toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { k.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Alice casts the free [name] from her hand and it resolves, back in her Main 1. */
    private fun castFree(k: EngineTableKit, name: String) {
        val before = k.field(name).size
        assertTrue(k.toolkit.cast.start(k.atw(k.hand(name).first())), "$name is cast: ${k.toolkit.error}")
        k.playOn("$name on the battlefield") { k.field(name).size == before + 1 && k.aliceMain() }
    }

    /** A card in a row of the trigger order: [name]'s, the row's own card ([about] false) or what the row is about. */
    private fun rowCards(name: String, about: Boolean) = compose.onAllNodes(hasContentDescription(name) and
        hasAnyAncestor(hasContentDescription(if (about) "(about $name)" else "Trigger: ", substring = true)), useUnmergedTree = true)

    // STK-183, STK-185, STK-262, STK-030, CR 603.3b: three Leeches attack past Alice's Gale; in Normal its three triggers' order is asked
    // of her in the panel above her hand, one row each, every row showing the Leech it is about; she moves the top row down; a tap on
    // the new top row's Leech blinks that Leech on her battlefield while the panel steps aside, the order she made kept; a tap on a
    // row's Gale blinks the Gale; OK puts them on in her order
    @Test fun eachRowShowsTheAttackerItsTriggerIsAbout() {
        val k = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.GALE, Choices.LEECH, Choices.LEECH, Choices.LEECH, "Mountain"),
            aliceHand = listOf(Choices.GALE, Choices.LEECH, Choices.LEECH, Choices.LEECH))))
        k.opening()
        // STK-185: Normal asks (in Quick these three, alike in every order, would go on unasked)
        k.alice.settings(k.alice.shown!!.settings.copy(mode = ResponseMode.Normal))
        castFree(k, Choices.GALE)
        repeat(3) { castFree(k, Choices.LEECH) }
        k.toAttacks()
        val leeches = k.field(Choices.LEECH).map(k::atw)
        assertEquals(3, leeches.size)
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        assertTrue(k.toolkit.stage(k.alice.play(), leeches, null), "the Leeches staged")
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
        k.playOn("Alice asked the order of the Gale's triggers") { k.state().pending?.decision is Decision.OrderTriggers }
        val order = assertIs<Decision.OrderTriggers>(k.state().pending?.decision)
        assertEquals(3, order.triggers.size)
        val abouts = triggerAbouts(order.triggers)
        assertEquals(leeches.toSet(), abouts.values.map { k.atw(it.objects.single()) }.toSet(), "each trigger about its own Leech")
        render(k)

        compose.onNode(hasText("Order triggers") and isHeading()).assertExists()
        rowCards(Choices.GALE, about = false).assertCountEquals(3)
        rowCards(Choices.LEECH, about = true).assertCountEquals(3)
        captureShot("$SCREENSHOTS/questions/trigger-order-about.png",
            "Alice attacked with three Ember Leeches past her Wearying Gale: \"Order triggers\" lists the Gale three times, each row with its " +
                "line and, at its right, the Leech that trigger is about, small, so the rows tell apart.")

        // She moves the top row down (the top row resolves first: its trigger is the last the engine offers, suggestedTriggerOrder)
        val suggested = suggestedTriggerOrder(order)
        val mine = listOf(suggested[1], suggested[0]) + suggested.drop(2)
        val down = compose.onAllNodes(hasContentDescription("Trigger: ", substring = true), useUnmergedTree = true)[0].fetchSemanticsNode().config
            .getOrElse(SemanticsActions.CustomActions) { emptyList() }.first { it.label == "Move down" }
        compose.runOnIdle { down.action() }
        compose.waitForIdle()
        fun topLeech(): ObjectId = assertNotNull(abouts[mine.first()]).objects.single()
        // STK-262: a tap on the top row's Leech blinks it, the panel stepping aside
        compose.mainClock.autoAdvance = false
        rowCards(Choices.LEECH, about = true)[0].performClick()
        compose.mainClock.advanceTimeBy(380)
        assertEquals(k.atw(topLeech()), k.toolkit.locate.blinking?.first, "the top row's Leech blinks")
        assertTrue(k.toolkit.locate.peeking, "the panel steps aside")
        captureShot("$SCREENSHOTS/questions/trigger-order-flash.png",
            "A tap on the top row's Leech: the panel steps aside and that Leech blinks on Alice's battlefield in white and violet (three " +
                "times); the panel then comes back.")
        compose.mainClock.advanceTimeBy(2_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertFalse(k.toolkit.locate.peeking, "the panel back")
        compose.onNode(hasText("Order triggers") and isHeading()).assertIsDisplayed()
        // Her order kept through it: the top row's Leech is still the one she moved up
        rowCards(Choices.LEECH, about = true)[0].performClick()
        compose.waitForIdle()
        assertEquals(k.atw(topLeech()), k.toolkit.locate.blinking?.first, "her order kept: the same Leech on top")
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        // The row's own card: the Gale
        rowCards(Choices.GALE, about = false)[0].performClick()
        compose.waitForIdle()
        assertEquals(k.atw(k.field(Choices.GALE).single()), k.toolkit.locate.blinking?.first, "the Gale blinks")
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        // Its OK puts them on as she listed them
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        k.playOn("the Gale's triggers resolved") { k.state().pending?.decision !is Decision.OrderTriggers && k.state().stack.isEmpty() }
        val answered = (k.alice.device.session.events + k.alice.device.session.pending).flatMap { it.engine?.steps.orEmpty() }
            .mapNotNull { ((it.input as? Input.Answer)?.answer as? Answer.Order)?.order }
        assertEquals(listOf(triggerAnswer(mine).order), answered, "the order she made")
        val view = arcanum.engine.Engine.view(k.state())
        assertEquals(listOf(1, 1, 1), k.field(Choices.LEECH).map { view[it]?.characteristics?.power }, "each Leech got -1/-0")
    }

    // STK-262, STK-018: in the Stack list a tap on an ability's entry blinks its source on the battlefield, the sheet fading aside; a tap on
    // a spell's entry (on the Stack, not on the battlefield) blinks nothing
    @Test fun aTapOnAnAbilityInTheStackListBlinksItsSource() {
        val f = TableStatesFixture
        val state = f.combat()
        val board = tableBoard(state)
        val locate = BoardLocate().apply { scene = TablePresentation.scene(f.game, board, f.a, 412f, 892f, false) }
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalBoardLocate provides locate) { ManageStackDialog(board, f.a, {}) } } }
        compose.onNodeWithText("Stack · 2").assertIsDisplayed()
        // A press right after a popup opens is ignored (CardRingInputGuard)
        compose.mainClock.advanceTimeBy(400)
        // The top entry is an ability of Alice's River (STK-046); the second is a spell
        compose.onNodeWithText("2 ·", substring = true).performClick()
        compose.waitForIdle()
        assertEquals(null, locate.blinking, "a spell's entry: nothing blinks")
        compose.onNodeWithText("Top ·", substring = true).performClick()
        compose.waitForIdle()
        assertEquals(f.source(f.a, "1/2").id, locate.blinking?.first, "the ability's source blinks")
        assertTrue(locate.peeking, "the sheet steps aside")
    }
}
