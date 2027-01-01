package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cards outside the game (LOB-141) as the table draws them: a wish's choice (STK-299) and a spell cast from there on the Stack (STK-298), from the hand row (ZON-149). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class OutsideCardsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private var frame by mutableIntStateOf(0)

    private fun kit(card: String) = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(card, "Mountain"),
        aliceOutside = listOf(Choices.TWIN, Choices.CHARM, Choices.REGENT))))

    /** [play] with a test picture on every card, as real cards have. */
    private fun pictured(play: TableBoard) = play.copy(definitions = play.definitions.map { submitted -> submitted.copy(definition = submitted.definition.copy(
        faces = submitted.definition.faces.map { it.copy(scryfallId = it.scryfallId ?: placeholderPrinting(it.name)) })) })

    private fun render(kit: EngineTableKit) {
        compose.setContent { MaterialTheme { NoRipples { CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
            Box(Modifier.fillMaxSize()) {
                TableSurface(kit.f.game, frame.let { pictured(kit.alice.play()) }, kit.f.a, false, Modifier.fillMaxSize(), connected = true, onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
            }
        } } } }
        compose.waitForIdle()
    }

    // STK-299: the three cards outside the game are small cards with their art, type icons and corner; holding one inspects it
    @Test fun aWishShowsTheCardsOutsideTheGame() {
        val kit = kit(Choices.WISH)
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.WISH).first())), "the Wish is cast: ${kit.toolkit.error}")
        kit.playOn("the Wish's choice") { kit.state().pending?.decision is Decision.ChooseObjects }
        render(kit)
        val twin = compose.onNode(hasContentDescription(Choices.TWIN) and hasAnyAncestor(hasContentDescription("Automatum choice")), useUnmergedTree = true)
        assertEquals("Creature, 1/1", twin.fetchSemanticsNode().config.getOrElse(ChoiceCardValues) { "" })
        captureShot("$SCREENSHOTS/outside-cards/wish.png", "Alice's Ember Wish resolves (\"You may put a card you own from outside the game into your hand\"): " +
            "the panel above her hand shows the three cards outside the game, from her deck's Side and Maybe, as small cards with their art.")
        twin.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(800)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card image: ${Choices.TWIN}").assertExists()
        captureShot("$SCREENSHOTS/outside-cards/wish-inspect.png", "She holds one of them, Opal Twin: its large card shows while she holds it.")
        twin.performTouchInput { up() }
        compose.waitForIdle()
    }

    // ZON-149, ZON-107, TBL-117: an Ember Rift lets her play one card from outside the game: each is in her hand row with its badge, glowing, and a
    // tap raises it with its chips; STK-298, STK-001: cast, it is its card on the Stack, and the others leave her hand row
    @Test fun aCardIsPlayedFromOutsideTheGame() {
        val kit = kit(Choices.RIFT)
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.RIFT).first())), "the Rift is cast: ${kit.toolkit.error}")
        kit.playOn("the Rift resolved") { kit.state().player(kit.me).graveyard.isNotEmpty() && kit.aliceMain() }
        val twin = kit.atw(kit.scenario.cards(kit.state(), kit.me, kit.state().player(kit.me).outside, Choices.TWIN).single())
        fun row() = kit.scene().items.filter { it.outside }
        assertEquals(3, row().size, "her three cards outside the game")
        val item = row().single { it.cardId == twin }
        assertTrue(item.fromElsewhere && item.label.endsWith(", from outside the game"), item.label)
        assertTrue(twin in kit.toolkit.playable(kit.alice.play()), "it glows")
        kit.tap(item)
        assertEquals(twin, kit.toolkit.hand.raised)
        assertEquals(listOf("Cast" to true), kit.toolkit.hand.chips?.chips?.map { it.name to it.affordable })
        render(kit)
        captureShot("$SCREENSHOTS/outside-cards/hand-row.png", "An Ember Rift lets Alice play a card from outside the game this turn: the three cards of her " +
            "deck's Side and Maybe are at the right end of her hand row, after the thin divider, each with a badge (an arrow leaving a box) in its top-right " +
            "corner; she tapped Opal Twin, which is raised with its Cast chip.")
        // STK-044: in the Control response mode her own spell waits on the Stack
        kit.alice.settings(PlaySettings(mode = ResponseMode.FullControl))
        kit.scenario.confirmStops[kit.f.a] = false
        assertTrue(kit.toolkit.hand.chip(0), "the chip")
        assertEquals(1, kit.state().stack.size, "on the Stack")
        assertEquals(twin, kit.scene().items.single { it.zone == PlayZone.STACK && it.kind == TableItemKind.CARD }.sourceId)
        assertEquals(emptyList(), row().map { it.label }, "the Rift allowed one card")
        compose.runOnIdle { frame++ }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/outside-cards/stack.png", "She cast Opal Twin with the chip: it is on the Stack as any other spell, waiting for her (Control mode) to resolve it, and the " +
            "other two have left her hand row, as the Rift allowed one card.")
    }
}
