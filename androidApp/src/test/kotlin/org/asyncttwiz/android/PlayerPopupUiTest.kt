package org.asyncttwiz.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.asyncttwiz.protocol.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PlayerPopupUiTest {
    @get:Rule val compose = createComposeRule()

    private val quickSent = mutableListOf<String>()
    private var writes = 0

    private fun render(landscape: Boolean, empty: Boolean = false, quickEnabled: Boolean = true, presence: Boolean = true):
        Triple<PlayState, TableToolkitController, List<PlayAction>> {
        val initial = TableFixture.play(library = 0)
        val play = initial.copy(board = initial.board.copy(players = initial.board.players.map {
            it.copy(counters = if (empty) mapOf(CounterColor.BLUE to "0", CounterColor.GRAY to "", CounterColor.GREEN to "-00")
                else mapOf(CounterColor.BLUE to "3"))
        }))
        val sent = mutableListOf<PlayAction>()
        val toolkit = TableToolkitController("a", { tableBoard(play) }, { true }, { action, _ -> sent += action; true })
        compose.setContent { MaterialTheme {
            TableSurface(TableFixture.game, tableBoard(play), "a", landscape, Modifier.fillMaxSize(), connected = true,
                onIntent = toolkit::handle, toolkit = toolkit,
                runtime = TableRuntimeHooks(quickChat = TableQuickChat(quickEnabled, { quickSent += it }, { writes++ }),
                    opponentPresence = if (!presence) null
                        else ReceivedPresence(OpponentPresence(PresenceState.ONLINE, idleSeconds = 0), monotonicMillis())))
        } }
        return Triple(play, toolkit, sent)
    }

    private fun openLife(play: PlayState, owner: String, landscape: Boolean) {
        val scene = TablePresentation.scene(TableFixture.game, tableBoard(play), "a", if (landscape) 892f else 412f,
            if (landscape) 412f else 892f, landscape)
        compose.onNodeWithContentDescription(scene.items.single { it.id == "life/$owner" }.label).performClick()
        compose.mainClock.advanceTimeBy(350)
    }

    private fun life(owner: String, landscape: Boolean = false, empty: Boolean = false) {
        val (play, toolkit, sent) = render(landscape, empty)
        openLife(play, owner, landscape)
        val own = owner == "a"
        // TRN-030 (owner, 2026-12-14): the panel holds no life row (the square shows life); the other player's is titled
        // with their name, your own "Quick messages"
        compose.onAllNodesWithContentDescription(if (own) "Quick messages" else "Bob", substring = false).onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Life", substring = false).assertDoesNotExist()
        val life = play.board.players.single { it.accountId == owner }.life
        compose.onNodeWithContentDescription("Life $life").assertDoesNotExist()
        // TRN-043: the other player's panel has their presence line, yours none
        assertEquals(!own, compose.onAllNodesWithText("Online").fetchSemanticsNodes().isNotEmpty())
        // SYS-069 (I-D52): life changes only by the rules: no steppers, value editor or counters
        for (name in listOf("Set life", "Increase life", "Decrease life", "Counters", "Edit status"))
            compose.onNodeWithContentDescription(name).assertDoesNotExist()
        for (color in CounterColor.entries)
            compose.onNodeWithContentDescription("Set ${color.name.lowercase()} counter").assertDoesNotExist()
        compose.runOnIdle { assertEquals(owner, toolkit.player) }
        assertTrue(sent.isEmpty())
        // LOB-139, LOB-172: only your own Life panel has the quick messages and Write
        for (text in QuickChatMessages)
            assertEquals(own, compose.onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty(), text)
        assertEquals(own, compose.onAllNodesWithContentDescription("Write a message").fetchSemanticsNodes().isNotEmpty())
    }

    // TRN-030
    @Test fun ownPortraitLife() = life("a")
    @Test fun opponentPortraitLife() = life("b")
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun ownLandscapeLife() = life("a", true)
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun opponentLandscapeLife() = life("b", true)
    // TRN-030, TRN-035: no Counters button in the Life panel, even with every counter empty.
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun ownEmptyLandscapeLife() = life("a", true, empty = true)
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun opponentEmptyLandscapeLife() = life("b", true, empty = true)

    // TRN-043 (owner, 2026-12-15): while the other player's presence isn't known yet their panel says "Not seen yet", never empty
    @Test fun opponentLifeBeforeTheirPresenceIsKnown() {
        val (play, _, _) = render(false, presence = false)
        openLife(play, "b", false)
        compose.onAllNodesWithText("Not seen yet").onFirst().assertIsDisplayed()
    }

    // LOB-139, TRN-030: a quick message in your own Life panel goes with one tap as a plain chat message and closes the
    // panel
    @Test fun quickMessageSendsAndCloses() {
        val (play, toolkit, sent) = render(false)
        openLife(play, "a", false)
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/chat/life-quick-messages.png",
            "Your own Life panel opened by tapping your life square: just the six quick messages (Thinking… to GG) as chips " +
                "with the pencil Write button after them, above your hand; no life row, your life square shows your life.")
        compose.onNodeWithContentDescription("Your move?").performClick()
        compose.mainClock.advanceTimeBy(350)
        assertEquals(listOf("Your move?"), quickSent)
        compose.runOnIdle { assertNull(toolkit.player) }
        compose.onNodeWithContentDescription("Quick messages").assertDoesNotExist()
        assertTrue(sent.isEmpty(), "a chat message, no game action")
    }

    // LOB-139, LOB-172, SYS-045: the icon-only Write opens the chat (holding it names it); greyed chips send nothing
    @Test fun writeOpensTheChatAndGreyedChipsSendNothing() {
        val (play, toolkit, _) = render(false, quickEnabled = false)
        openLife(play, "a", false)
        compose.onNodeWithContentDescription("GG").assertIsNotEnabled().performClick()
        compose.mainClock.advanceTimeBy(350)
        assertTrue(quickSent.isEmpty())
        compose.onNodeWithContentDescription("Write a message").performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(100)
        compose.onAllNodesWithText("Write a message").onFirst().assertExists()
        compose.mainClock.advanceTimeBy(2500)
        compose.onNodeWithContentDescription("Write a message").performClick()
        compose.mainClock.advanceTimeBy(350)
        assertEquals(1, writes)
        compose.runOnIdle { assertNull(toolkit.player) }
    }
}
