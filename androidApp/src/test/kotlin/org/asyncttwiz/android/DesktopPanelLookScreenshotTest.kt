package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.ChatMessage
import org.asyncttwiz.protocol.PlayZone
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * The desktop table's panels and the look of its cards under the mouse (prod reports YFJWGG and S2BBU5, owner 2026-11-29):
 * the cleanup's discard panel as wide as its cards want, a panel card inspected by Alt, and the ring a card shows hovered,
 * clicked or chosen. Alice's table as [EngineTableScreen] draws it in the desktop layout, the chat docked.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1440dp-h900dp-land-mdpi")
class DesktopPanelLookScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    /** The screenshots' names; those ending "-before" were recorded with the look before the owner's 2026-11-29 reports, for
     * the gallery's before and after. */
    private val shots = "$SCREENSHOTS/desktop/panel-look"
    private val ending = ""

    private fun lobby(kit: EngineTableKit): LobbyController {
        val lobby = ScreenFixtures().lobby
        val game = kit.f.game
        fun message(n: Int, author: String, text: String) = ChatMessage("m$n", game.id, game.playId!!, author, text, n.toString(), "date")
        lobby.seed(lobby.state.copy(selected = game.id, detail = game, chatLoaded = true, chat = ChatPresentation(messages =
            IndexedChatMessages().upsert(listOf(message(1, kit.f.b, "good game so far"), message(2, kit.f.a, "too many cards!"))))))
        return lobby
    }

    private val picturedBoards = java.util.IdentityHashMap<TableBoard, TableBoard>()
    /** [play] with every card face given a printing of the test pictures, as real cards have (TBL-139). */
    private fun pictured(play: TableBoard): TableBoard = picturedBoards.getOrPut(play) {
        play.copy(definitions = play.definitions.map { submitted -> submitted.copy(definition = submitted.definition.copy(
            faces = submitted.definition.faces.map { it.copy(scryfallId = it.scryfallId ?: placeholderPrinting(it.name)) })) })
    }

    private fun render(kit: EngineTableKit, width: Float) {
        val lobby = lobby(kit)
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalAppLayout provides AppLayout.Desktop, LocalEngineRoutes provides kit.routes,
                        LocalDesktopFrame provides DesktopFrame(true)) {
                        val play = pictured(kit.alice.play())
                        Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
                            DesktopTopRow(kit.f.game, play, kit.f.a, kit.toolkit, reviewing = false, navigation = {}, returnCurrent = null,
                                changes = null, dockOpen = true, toggleDock = {}, chat = null, chatUnread = 0)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                TableSurface(kit.f.game, play, kit.f.a, true, Modifier.fillMaxSize(), connected = true,
                                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, undo = { kit.routes.undo() }, controlsConnected = true,
                                        waitingLine = kit.routes.waitingLine(play),
                                        desktopDock = { DesktopDock { m -> ChatPanel(lobby, kit.f.a, m, docked = true) } }))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        check(width > 0f)
    }

    /** The scene of Alice's desktop table in a [width] × [height] window. */
    private fun scene(kit: EngineTableKit, width: Float, height: Float): TableScene = pictured(kit.alice.play()).let { play ->
        TablePresentation.scene(kit.f.game, play, kit.f.a, width, height - DesktopTable.topRow(width), true, kit.toolkit.layoutState.value,
            appearance = DesktopCardAppearance, landscapeHome = true, handRow = HandRow.cards(play, kit.f.a), desktop = DesktopFrame())
    }

    private fun mouseTo(at: Offset) {
        compose.onAllNodes(isRoot()).onFirst().performMouseInput { moveTo(at) }
        compose.mainClock.advanceTimeBy(QUICK_LOOK_MILLIS / 2)
        compose.waitForIdle()
    }

    /** The mouse on [item] of Alice's table in a window [width] wide (the table lies under the top row). */
    private fun hover(item: TableItem, width: Float = 1440f) =
        mouseTo(Offset(item.bounds.center.x, item.bounds.center.y + DesktopTable.topRow(width)))

    private fun discardPanel(width: Float, height: Float, name: String, size: String) {
        val kit = EngineTableKit()
        kit.toAliceDiscard()
        render(kit, width)
        compose.onNodeWithText("Discard · 0").assertExists()
        val panel = compose.onNodeWithContentDescription("Hand area").fetchSemanticsNode().boundsInRoot
        assertTrue(panel.width > 0f && panel.right <= width, "the panel in the window: $panel")
        val cards = compose.onAllNodes(hasAnyAncestor(hasContentDescription("Hand area")) and hasClickAction(), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height > it.width * 1.2f }
        assertTrue(cards.size == 8 && cards.map { it.top }.distinct().size == 1, "all eight cards in one row: $cards")
        captureShot("$shots-$name$ending.png",
            "Alice ended her turn with eight cards in a $size window: her cleanup's discard is the centred overlay, as wide as its eight cards in one row want (choice: up to 60% of the window), \"Click the cards to discard\".")
    }

    // WEB-024, WEB-086 (prod report YFJWGG: "Alt hover does not work in discard window"): Alt held with the mouse over a card of
    // the discard panel inspects it until let go
    @Test fun altOverAPanelCardInspectsIt() {
        val kit = EngineTableKit()
        kit.toAliceDiscard()
        render(kit, 1440f)
        compose.onAllNodes(hasAnyAncestor(hasContentDescription("Hand area")) and hasClickAction(), useUnmergedTree = true)[1]
            .performMouseInput { moveTo(center) }
        compose.waitForIdle()
        compose.runOnIdle { DesktopKeyboard.dispatch(DesktopKey("Alt", true, 10_000)) }
        compose.waitForIdle()
        compose.onNodeWithTag("card-inspection").assertExists()
        compose.onNodeWithContentDescription("Close inspection").assertDoesNotExist()
        captureShot("$SCREENSHOTS/desktop/alt-inspect-panel.png",
            "Alice holds Alt with the mouse over a card of her cleanup's discard panel on the desktop table: it is inspected over the panel, its picture with its changes beside it and no close button, until she lets Alt go.")
        compose.runOnIdle { DesktopKeyboard.dispatch(DesktopKey("Alt", false, 11_000)) }
        compose.waitForIdle()
        compose.onNodeWithTag("card-inspection").assertDoesNotExist()
    }

    // WEB-080, WEB-142 (prod report YFJWGG: "There would be much more width here to show the choices"): the cleanup's
    // discard at 1920 × 1080
    @Config(qualifiers = "w1920dp-h1080dp-land-mdpi")
    @Test fun theDiscardPanelInAFullHdWindow() = discardPanel(1920f, 1080f, "discard-1920", "1920 × 1080")

    // WEB-080, WEB-142: and at 1280 × 720
    @Config(qualifiers = "w1280dp-h720dp-land-mdpi")
    @Test fun theDiscardPanelInASmallWindow() = discardPanel(1280f, 720f, "discard-1280", "1280 × 720")

    // WEB-140 (prod report S2BBU5): the mouse on a card of Alice's hand fan
    @Test fun aHandCardUnderTheMouse() {
        val kit = EngineTableKit()
        kit.opening()
        render(kit, 1440f)
        val card = scene(kit, 1440f, 900f).items.filter { it.zone == PlayZone.HAND && it.kind == TableItemKind.CARD && it.owner == kit.f.a }
            .sortedBy { it.bounds.x }[2]
        hover(card.copy(bounds = card.handSlot ?: card.bounds))
        captureShot("$shots-hand-hover$ending.png",
            "The mouse rests on the third card of Alice's hand fan on the desktop table: it shows the light ring around its rounded corners with a soft glow (choice: the dark ink as a soft shadow, 1.5 dp ring).")
    }

    // WEB-140 (prod report S2BBU5): the mouse on Alice's Ember Cub, then the left button down on it
    @Test fun aBattlefieldCardUnderTheMouseAndClicked() {
        val kit = EngineTableKit()
        val cub = kit.toReadyCub()
        render(kit, 1440f)
        val item = scene(kit, 1440f, 900f).items.single { it.cardId == cub && it.battlefieldCard }
        hover(item)
        captureShot("$shots-battlefield-hover$ending.png",
            "The mouse rests on Alice's ready Ember Cub on her desktop table: the Cub shows the light ring around its rounded corners with a soft glow.")
        // The gestures tick every frame while the button is down: the clock moves on by hand meanwhile
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(isRoot()).onFirst().performMouseInput { press() }
        compose.mainClock.advanceTimeBy(120)
        captureShot("$shots-battlefield-pressed$ending.png",
            "The left button goes down on Alice's Ember Cub (not yet let go): the Cub shows the stronger ring and glow of a card a click is on (choice: the same ink, stronger, instead of the amber outline).")
        compose.onAllNodes(isRoot()).onFirst().performMouseInput { release() }
        compose.mainClock.advanceTimeBy(DOUBLE_TAP_MILLIS + 100)
        compose.mainClock.autoAdvance = true
    }

    // WEB-140 (prod report S2BBU5): Alice's Ember Unveiling asks her to choose the Ash Pup among the revealed cards; she clicks
    // it, then moves the mouse away
    @Test fun aChosenPanelCard() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.UNVEILING, "Mountain", Choices.PUP, Choices.DIVINATION))))
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.UNVEILING).first())), "the cast begins: ${kit.toolkit.error}")
        kit.playOn("Alice's choice among the revealed cards") { kit.state().pending?.decision is arcanum.engine.decision.Decision.ChooseObjects }
        render(kit, 1440f)
        compose.onAllNodes(hasContentDescription(Choices.PUP) and hasClickAction(), useUnmergedTree = true).onFirst()
            .performMouseInput { click() }
        compose.waitForIdle()
        mouseTo(Offset(300f, 300f))
        compose.onAllNodes(hasContentDescription("${Choices.PUP}, chosen"), useUnmergedTree = true).onFirst().assertExists()
        captureShot("$shots-panel-chosen$ending.png",
            "Alice's Ember Unveiling revealed her top cards and asks her to choose a creature card: she clicked the Ash Pup in the centred overlay and moved the mouse away; the chosen Pup shows the strong ring and glow in violet (choice: violet, the colour a chosen card had).")
    }
}
