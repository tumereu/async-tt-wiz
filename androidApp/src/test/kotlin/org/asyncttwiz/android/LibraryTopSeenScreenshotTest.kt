package org.asyncttwiz.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * ZON-143 (problem report 22C24A, CR 401.5): while an ability lets Alice look at the top card of her library, her Library pile
 * shows that card face up with the eye; Bob's Library stays covered.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class LibraryTopSeenScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    // ZON-143, ZON-012: Alice's top card, a River Adept she can't play from there, face up on her Library with the eye
    @Test fun aLookedAtTopCardShowsOnTheLibrary() {
        val initial = LiveTableFixture.play(5)
        val adept = initial.definitions.single { it.definition.name == "River Adept" }
        val top = initial.board.containers.single { it.id == "a/LIBRARY" }.cards.first()
        val play = initial.copy(board = initial.board.copy(
            cards = initial.board.cards.map { if (it.id == top) it.copy(definition = adept.digest, faceId = "river", covered = false, corner = "1/2") else it },
            containers = initial.board.containers.map { if (it.id == "a/LIBRARY") it.copy(seenTop = top) else it }))
        val board = engineTableBoard(play, "a")
        val toolkit = TableToolkitController("a", { board }, { true }, { _, _ -> true })
        compose.setContent {
            MaterialTheme {
                EngineFixtureTable(play, "a") {
                    Column(Modifier.fillMaxSize()) {
                        TableSurface(LiveTableFixture.game, board, "a", false, Modifier.weight(1f), connected = true,
                            onIntent = toolkit::handle, toolkit = toolkit,
                            runtime = TableRuntimeHooks(chat = {}, history = {}, log = {}, navigation = {}, undo = { true }, controlsConnected = true))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(", top card River Adept", substring = true).assertExists()
        val output = File("$SCREENSHOTS/engine/library-top-seen.png")
        requireNotNull(output.parentFile).mkdirs()
        compose.onRoot().captureShot(output.path, "Portrait table mid-game: an ability lets you look at the top card of your library, " +
            "so your Library shows it (a River Adept) face up with the eye in its corner; the other player's Library stays covered.")
    }
}
