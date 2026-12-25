package org.asyncttwiz.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.asyncttwiz.android.MatchHistoryFixtures.alex
import org.asyncttwiz.android.MatchHistoryFixtures.morgan
import org.asyncttwiz.android.MatchHistoryFixtures.riley
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Pod match length (owner, 2026-12-14): the setting in New pod, the lobby's score and greyed setting, the result dialog's
 * line on the deciding game, Ready's question once the match is won, and the Standings in matches and games.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PodBestOfScreensTest {
    @get:Rule val compose = createComposeRule()
    private val fixtures = ScreenFixtures()

    @Before fun pinClock() { AppClock.pinned = Clock.fixed(Instant.parse("2026-12-14T20:00:00Z"), ZoneOffset.UTC) }
    @After fun unpinClock() { AppClock.pinned = null; AutomatumBoards.reset(); fixtures.lobby.close() }

    // DRF-342: New pod's Game settings card starts with the match length, Best of 3 at first; the creator picks another, and
    // once the pod is made it shows greyed
    @Test fun newPodChoosesTheMatchLength() {
        val bestOf = mutableStateOf(BestOf.DEFAULT)
        val editable = mutableStateOf(true)
        compose.setContent { ScreenTheme { NoRipples { Surface(Modifier.fillMaxSize(), color = ScreenBackground) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PodGameSettingsCard(AssumeReveals(), editable.value, bestOf.value, if (editable.value) ({ bestOf.value = it }) else null) {}
            }
        } } } }
        compose.onNodeWithTag("match-length-3").assertIsSelected()
        compose.onNodeWithTag("match-length-5").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(5, bestOf.value) }
        compose.onNodeWithTag("match-length-5").assertIsSelected()
        compose.onNodeWithTag("match-length-3").assertIsNotSelected()
        captureShot("$SCREENSHOTS/pod-best-of/new-pod.png", "New pod's Game settings card starts with \"Match length\": " +
            "Best of 1, Best of 3 and Best of 5 side by side; the creator tapped Best of 5, which is now marked (Best of 3 was at first).")
        editable.value = false
        compose.waitForIdle()
        for (choice in BestOf.CHOICES) compose.onNodeWithTag("match-length-$choice").assertIsNotEnabled()
        compose.onNodeWithTag("match-length-1").performClick()
        compose.runOnIdle { assertEquals(5, bestOf.value, "fixed once the pod is made") }
    }

    private val DARK = darkColorScheme(primary = Color(0xff087f7b), onPrimary = Color.White, background = Color(0xff0f1619), surface = Color(0xff1d292d),
        surfaceVariant = Color(0xff0f1619), onSurface = Color(0xffe2ebee), onSurfaceVariant = Color(0xff9aaeb6), outlineVariant = Color(0xff33434a))

    /** Alex's pod game with riley in its lobby: Alex's deck chosen, not ready, the match as [match]. */
    private fun podLobby(match: PodMatch): GameSummary {
        fixtures.configure("ready-waiting")
        val state = fixtures.lobby.state
        val game = state.detail!!.copy(gameName = "Cube night #2", podId = "pod", podName = "Cube night", podMatch = match)
        val preparation = state.preparation!!.let { p -> p.copy(players = p.players.map { it.copy(ready = false) }) }
        fixtures.lobby.seed(state.copy(detail = game, games = state.games.map { if (it.id == game.id) game else it }, preparation = preparation))
        return game
    }

    /** The score bar's words as read out and its two numbers. */
    private fun bar(words: String, mine: Int, theirs: Int) {
        compose.onNodeWithTag("lobby-match-score").assertContentDescriptionContains(words)
        compose.onNodeWithTag("match-wins-a", useUnmergedTree = true).assertTextEquals("$mine")
        compose.onNodeWithTag("match-wins-b", useUnmergedTree = true).assertTextEquals("$theirs")
    }

    // LOB-284, LOB-291, DRF-342: a pod game's lobby shows the match score under its status line as a bar, its middle plain while the match is
    // open, and its Game settings card the pod's match length, greyed
    @Test @Config(qualifiers = "w412dp-h1500dp-port-mdpi") fun theLobbyShowsTheMatchScore() {
        val game = podLobby(PodMatch(3, listOf(PodMatchGame("p1", "a"), PodMatchGame("p2", null), PodMatchGame("p3", "b"))))
        compose.setContent { ScreenTheme { NoRipples { WaitingLobby(fixtures.lobby, alex.accountId, null) } } }
        bar("Match (best of 3): You 1–1 ${game.opponent("a").username}", 1, 1)
        compose.onNodeWithText("Game 4 · Best of 3").assertIsDisplayed()
        compose.onNodeWithTag("lobby-match-length").performScrollTo()
        compose.onNodeWithTag("lobby-match-length-3", useUnmergedTree = true).assertIsSelected().assertIsNotEnabled()
        compose.onNodeWithText("Created", substring = true).performScrollTo()
        captureShot("$SCREENSHOTS/pod-best-of/lobby-score.png", "A pod game's lobby after three games (alex won one, riley " +
            "one, one a draw): under its status line the score bar, alex at its left end and riley at its right, 1 – 1 on a plain middle and \"Game 4 · Best of 3\" on the tab under it; its Game settings card starts with the " +
            "pod's Match length, Best of 3, greyed.")
    }

    /** The score bar alone of [match], in the app's colours or on a [dark] theme (the app has none yet). */
    private fun scoreBar(match: PodMatch, dark: Boolean, name: String, caption: String) {
        compose.setContent { ScreenTheme {
            val shown: @Composable () -> Unit = { NoRipples { Surface(color = MaterialTheme.colorScheme.background) {
                Box(Modifier.padding(16.dp)) { MatchScoreBar(match, alex, riley, mapOf("a" to alex.username, "b" to riley.username)) } } } }
            if (dark) MaterialTheme(colorScheme = DARK, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = shown) else shown()
        } }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/pod-best-of/$name.png", caption)
    }
    private val open = PodMatch(3, listOf(PodMatchGame("p1", "a"), PodMatchGame("p2", "b")))
    private val won = PodMatch(3, open.games + PodMatchGame("p3", "a"))

    // LOB-284 (owner, 2026-12-25): the match open: a plain middle
    @Test @Config(qualifiers = "w412dp-h140dp-land-xhdpi") fun theScoreBarOfAnOpenMatch() = scoreBar(open, dark = false, "score-open",
        "A pod game's match score while the match is open: alex (\"You\") at the bar's left end and riley at its right, each end edged in their colour, 1 – 1 in dark digits on its plain middle, and \"Game 3 · Best of 3\" on the tab under it.")

    // LOB-284 (owner, 2026-12-25): decided: a teal middle, the winner's number in gold
    @Test @Config(qualifiers = "w412dp-h140dp-land-xhdpi") fun theScoreBarOfAWonMatch() = scoreBar(won, dark = false, "score-won",
        "The same bar once alex has won the third game: its middle is filled teal, alex's 2 in gold beside riley's white 1, and the tab says \"Best of 3 · You won the match\".")

    // LOB-284 (owner, 2026-12-25): on dark colours
    @Test @Config(qualifiers = "w412dp-h140dp-land-xhdpi") fun theScoreBarOnDark() = scoreBar(open, dark = true, "score-open-dark",
        "The match score bar while the match is open on dark colours (the app has none yet): 1 – 1 in light digits on its plain dark middle.")
    @Test @Config(qualifiers = "w412dp-h140dp-land-xhdpi") fun theWonScoreBarOnDark() = scoreBar(won, dark = true, "score-won-dark",
        "The match score bar on dark colours once alex has won: the middle filled teal, alex's 2 in gold.")

    // LOB-285: once riley has won the match, Alex's Ready asks first; Cancel leaves Alex not ready
    @Test fun readyAsksOnceTheMatchIsWon() {
        val game = podLobby(PodMatch(3, listOf(PodMatchGame("p1", "b"), PodMatchGame("p2", "a"), PodMatchGame("p3", "b"))))
        compose.setContent { ScreenTheme { NoRipples { WaitingLobby(fixtures.lobby, alex.accountId, null) } } }
        val riley = game.opponent("a").username
        bar("Match (best of 3): You 1–2 $riley · $riley won the match", 1, 2)
        compose.onNodeWithText("Best of 3 · $riley won the match").assertIsDisplayed()
        compose.onNodeWithTag("lobby-ready").assertIsEnabled().performClick()
        compose.onNodeWithText("$riley already won the match 2–1. Play another game anyway? It won't change the result.").assertIsDisplayed()
        compose.onNodeWithTag("match-decided-ready").assertIsDisplayed()
        captureShot("$SCREENSHOTS/pod-best-of/ready-question.png", "riley has won the pod game's match 2–1; alex tapped Ready " +
            "in its lobby and is asked \"riley already won the match 2–1. Play another game anyway? It won't change the result.\" " +
            "with Cancel and Ready.")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("match-decided-ready").assertDoesNotExist()
        compose.runOnIdle { assertEquals(false, fixtures.lobby.state.preparation!!.players.single { it.accountId == "a" }.ready) }
    }

    // TRN-169, TRN-065: Bob concedes the third game of a best of 3 at 1–1: Alice's result dialog adds "You won the match 2–1"
    // under how it ended (the game's record not written yet)
    @Test fun theDecidingGamesResultSaysWhoWonTheMatch() {
        val kit = EngineTableKit()
        kit.opening()
        kit.bob.concede()
        kit.playOn("Bob's concession on Alice's table", bobActs = false) { kit.alice.shown?.status is GameDevice.Status.Over }
        assertIs<GameDevice.Status.Over>(kit.alice.shown?.status)
        val summary = kit.f.game.copy(podId = "pod", podName = "Cube night",
            podMatch = PodMatch(3, listOf(PodMatchGame("p1", kit.f.b), PodMatchGame("p2", kit.f.a))))
        compose.setContent { MaterialTheme { NoRipples { CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
            Box(Modifier.fillMaxSize()) {
                val play = kit.alice.play()
                TableSurface(summary, play, kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true,
                        waitingLine = kit.routes.waitingLine(play)))
            }
        } } } }
        compose.mainClock.advanceTimeBy(OK_GREY_MILLIS)
        compose.waitForIdle()
        val dialog = hasTestTag(GAME_END_DIALOG_TAG)
        compose.onNode(hasText("You won") and hasAnyAncestor(dialog), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("game-end-match", useUnmergedTree = true).assertTextEquals("You won the match 2–1")
        captureShot("$SCREENSHOTS/pod-best-of/result.png", "Bob conceded the third game of a best-of-3 pod match at 1–1: " +
            "Alice's result dialog reads \"You won\", \"Bob conceded\" and under it \"You won the match 2–1\".")
    }

    // DRF-235, DRF-343: the Standings give matches won–lost with the games in brackets; the game after alex won the match
    // against riley, and the draw, don't count
    @Test fun standingsCountMatchesThenGames() {
        val detail = PodDetail("pod", "Cube night", PodPhase.DRAFTED, alex, DraftSettings(), PodSource("Cube", 540), DraftSupply(90, 540),
            listOf(PodMember(alex, submitted = true), PodMember(riley, submitted = true), PodMember(morgan, submitted = true)), emptyList(),
            updatedAt = "2026-12-14T00:00:00Z", bestOf = 3)
        var n = 0
        fun game(id: String, alexWins: Boolean?, opponent: AccountIdentity) = MatchHistoryFixtures.record(++n, opponent,
            when (alexWins) { true -> SuggestedResult.WIN; false -> SuggestedResult.LOSS; null -> SuggestedResult.DRAW }, 8, 10 + n,
            pod = "Cube night").let { r -> r.copy(gameId = id, gameName = "Cube night #${id.last()}", players = r.players.map { it.copy(deck = null) }) }
        val records = listOf(game("g1", true, riley), game("g1", false, riley), game("g1", true, riley), game("g1", false, riley),
            game("g2", null, morgan), game("g2", false, morgan)).reversed()
        fixtures.lobby.history.pods = mapOf("pod" to HistoryList(PodMatches(records)))
        compose.setContent { ScreenTheme { PodGamesTab(detail, alex.accountId, fixtures.lobby) } }
        compose.onNodeWithTag("pod-standings").assertIsDisplayed()
        compose.onNodeWithText(STANDINGS_HEADER).assertIsDisplayed()
        compose.onNodeWithTag("pod-standing-a").assertTextEquals("1–0 (2–2)")
        compose.onNodeWithTag("pod-standing-c").assertTextEquals("0–0 (1–0)")
        compose.onNodeWithTag("pod-standing-b").assertTextEquals("0–1 (1–2)")
        captureShot("$SCREENSHOTS/pod-best-of/standings.png", "A best-of-3 pod's Games tab: the Standings under \"Matches (games)\" " +
            "read alex 1–0 (2–2), morgan 0–0 (1–0) and riley 0–1 (1–2): alex won the match against riley 2–1 and the game played after it " +
            "doesn't count; alex and morgan's match stands at a draw and a win for morgan.")
    }
}
