package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.Share
import arcanum.engine.decision.TriggerOption
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.AccountIdentity
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * STK-176: hiding an Automatum panel with its eye only takes it out of view to look at the board; shown again, it holds exactly
 * what the player had done in it: a trigger order being arranged, an X set, a division made, colours tapped. (Found by a worker:
 * hiding reset each of them to where the panel had opened.) The Remember switch: AutoplayUiTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PanelEyeKeepsInputTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    /** The questions of a panel: the engine's state and the answers given. */
    private class Questions(override val engine: GameState) : FlowQuestions {
        val answers = mutableListOf<Answer>()
        override val mana = mutableStateListOf<ManaUse>()
        override fun atwCard(id: ObjectId): String? = (id as? ObjectId.Card)?.card?.value
        override fun answer(answer: Answer): Boolean { answers += answer; return true }
        override fun listedAnswers(): List<Answer> = emptyList()
        override val paid: Boolean get() = true
        override fun toggleMana(group: List<ManaUse>) {}
    }

    private val kit = EngineTableKit()
    private fun spark(): ObjectId = kit.hand("Storm Spark").first()
    private fun id(name: String) = DecisionId("eye/$name")

    /** [decision]'s panel above an empty table, hidden and shown by its own eye. */
    private fun show(decision: Decision): Questions {
        val questions = Questions(kit.state())
        val play = kit.alice.play()
        val source = choiceCardOf(questions, play, kit.f.a, spark())
        compose.setContent {
            var hidden by androidx.compose.runtime.remember { mutableStateOf(false) }
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(kit.f.a),
                        LocalPlayerAccounts provides mapOf(kit.f.a to AccountIdentity(kit.f.a, "Alice"), kit.f.b to AccountIdentity(kit.f.b, "Bob"))) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                            DecisionPanelContent(questions, hidden, { hidden = !hidden }, play, mapOf(kit.f.a to "Alice", kit.f.b to "Bob"),
                                decision, source, null)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        return questions
    }

    /** Taps the eye [what] ("Automatum panel", "cast panel") and lets the panel fold away or back. */
    private fun eye(action: String, what: String) {
        compose.onNode(hasContentDescription("$action $what") and hasClickAction(), useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    private fun hideAndShow(what: String, inside: SemanticsMatcher) {
        eye("Hide", what)
        compose.onNode(inside).assertDoesNotExist()
        eye("Show", what)
        compose.onNode(inside).assertExists()
    }

    // STK-176, STK-030, CR 603.3b: a trigger order being arranged is there as it was after the eye hides the panel and shows it again,
    // and OK puts the triggers on in that order
    @Test fun aTriggerOrderStaysArrangedThroughTheEye() {
        kit.opening()
        val (a, b) = kit.hand("Storm Spark").let { it[0] to (it.getOrNull(1) ?: it[0]) }
        val life = TriggerOption(0, a, "When this creature enters, you gain 1 life.")
        val draw = TriggerOption(1, b, "When this creature enters, draw a card.")
        val q = show(Decision.OrderTriggers(id("order"), kit.me, null, listOf(life, draw)))
        fun top(): Float = compose.onNodeWithContentDescription("Trigger: ${life.text}").fetchSemanticsNode().boundsInRoot.top -
            compose.onNodeWithContentDescription("Trigger: ${draw.text}").fetchSemanticsNode().boundsInRoot.top
        assertTrue(top() > 0f, "the suggested order: the draw at the top")
        val up = compose.onNodeWithContentDescription("Trigger: ${life.text}").fetchSemanticsNode().config
            .getOrElse(androidx.compose.ui.semantics.SemanticsActions.CustomActions) { emptyList() }.first { it.label == "Move up" }
        compose.runOnIdle { up.action() }
        compose.waitForIdle()
        assertTrue(top() < 0f, "the life trigger moved to the top")
        hideAndShow("Automatum panel", hasContentDescription("Trigger: ${life.text}"))
        assertTrue(top() < 0f, "the life trigger still at the top")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(triggerAnswer(listOf(life.index, draw.index))), q.answers)
    }

    // STK-176, STK-263, CR 106.1a (push review 2026-12-24): the colours tapped on are still on after the eye, and OK gives them
    @Test fun coloursStayChosenThroughTheEye() {
        kit.opening()
        val q = show(Decision.ChooseColors(id("colors"), kit.me, spark(), arcanum.api.Color.all, 2, 2))
        compose.onNodeWithText("Red").performClick()
        compose.onNodeWithText("Blue").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("OK").assertIsEnabled()
        hideAndShow("Automatum panel", hasText("Red"))
        compose.onNodeWithText("OK").assertIsEnabled().performClick()
        assertEquals(listOf<Answer>(Answer.Colors(listOf(arcanum.api.Color.Red, arcanum.api.Color.Blue))), q.answers)
    }

    // STK-176, STK-030, CR 601.2d: a division being made is there as it was after the eye, and OK gives it
    @Test fun aDivisionStaysMadeThroughTheEye() {
        kit.opening()
        val bob = TargetRef.Player(kit.other)
        val alice = TargetRef.Player(kit.me)
        val q = show(Decision.Divide(id("divide"), kit.me, spark(), 3, listOf(bob, alice), 1,
            suggested = listOf(Share(bob, 2), Share(alice, 1))))
        compose.onAllNodesWithContentDescription("One less")[0].performClick()
        compose.onAllNodesWithContentDescription("One more")[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Value 1").assertExists()
        compose.onNodeWithContentDescription("Value 2").assertExists()
        hideAndShow("Automatum panel", hasContentDescription("Value 2"))
        compose.onNodeWithContentDescription("Value 1").assertExists()
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Division(listOf(Share(bob, 1), Share(alice, 2)))), q.answers)
    }

    // STK-176, STK-139 (independent review, 2026-12-24): a number still being written in its numeric input is there as it was after the
    // eye, and OK takes it
    @Test fun aNumberBeingWrittenStaysThroughTheEye() {
        kit.opening()
        val q = show(Decision.ChooseNumber(id("number"), kit.me, spark(), 0, 20))
        compose.onNodeWithContentDescription("Value 0").performClick()
        compose.onNodeWithContentDescription("Number").performTextReplacement("12")
        compose.waitForIdle()
        hideAndShow("Automatum panel", hasContentDescription("Number"))
        compose.onNodeWithContentDescription("Number").assertTextContains("12")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Number(12)), q.answers)
    }

    // STK-176, STK-023, STK-138: the X set in the cast panel is there as it was after the eye, and Cast answers it
    @Test fun anXStaysSetThroughTheEye() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.BURST, "Mountain"))))
        kit.opening()
        kit.playLand()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.BURST).first())), "the cast begins: ${kit.toolkit.error}")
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
        compose.onNodeWithContentDescription("Value 0").assertExists()
        compose.onNodeWithContentDescription("One more").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Value 1").assertExists()
        hideAndShow("cast panel", hasContentDescription("Value 1"))
        compose.onNodeWithText("Cast").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(kit.toolkit.cast.targeting, "X answered, the target is next")
        kit.tap(kit.scene().items.single { it.kind == TableItemKind.LIFE && it.owner == kit.f.b })
        kit.playOn("the Burst resolving") { kit.state().player(arcanum.engine.state.PlayerId(kit.f.b)).life == 19 }
        assertEquals(19, kit.state().player(arcanum.engine.state.PlayerId(kit.f.b)).life, "X was 1")
    }
}
