package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Replays of finished matches (owner, 2026-11-29): a match's replay opened from its details, at the game's first event with
 * both hands shown, its top bar's Close, Jump to a turn, Game log and Swap sides, and the timeline's tools for long games.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The app's own monotonic clock (org.asyncttwiz.appui's nanoTime) on the main looper's clock, not the machine's: on a loaded machine the first composition took over
// 2 s after the event chip was posted, so it had expired before the picture (HIS-077)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi", instrumentedPackages = ["org.asyncttwiz.appui"])
class ReplayScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val f = EngineGameFixture()

    @After fun forget() = AutomatumBoards.reset()

    /** HIS-270: the speed is the app's; each test starts at 1x. */
    @org.junit.Before fun speed() { while (TimelineSpeed.factor != 1) TimelineSpeed.next() }

    private val alice = f.game.inviter
    private val bob = f.game.recipient

    /** The match as both played it: Bob kept, then Alice kept and played a Mountain, and Bob conceded. */
    private fun replay(): MatchReplay {
        val game = EngineGame(f.game.id, f.a, f.base, f.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        val state = game.device.model.engine
        val land = state.player(PlayerId(f.a)).hand.first { state.obj(it)?.definition?.faces?.first()?.name == "Mountain" }
        assertTrue(game.act(Input.PlayLand(PlayerId(f.a), land)) !is GameDevice.Acted.Refused)
        game.tick(3_000)
        val root = f.snapshot().rootId
        val events = (listOf(f.start, f.keep) + game.shown!!.line).distinctBy { it.id }
        val head = events.last().id
        val snapshot = EngineSnapshot(f.codec.encodeDefinitions(), root, head, f.codec.encodeModel(game.device.model),
            localHeads = mapOf(f.a to head, f.b to head), baseId = root, base = f.rootState, events = events.map(f.codec::encodeEvent),
            replay = true)
        return MatchReplay(record(), f.base, snapshot)
    }

    private fun record(replay: Boolean = true) = MatchRecord("replay-match", f.game.id, f.game.gameName, startedAt = "2026-11-29T10:00:00Z",
        endedAt = "2026-11-29T10:20:00Z", turns = 1, players = listOf(
            MatchPlayer(alice, SuggestedResult.WIN, 0, 20, onThePlay = true, deck = MatchDeck("Alice Red", sourceId = "deck-a")),
            MatchPlayer(bob, SuggestedResult.LOSS, 0, 20, onThePlay = false, deck = MatchDeck("Bob Red", sourceId = "deck-b"))),
        ending = MatchEnding.Conceded(bob.accountId), replay = replay)

    /** The server's answers: the replay, or a failure while [failing]. */
    private class Server(var replay: MatchReplay?) : Lobbies {
        var reads = 0
        override suspend fun replay(token: String, matchId: String): MatchReplay { reads++; return replay ?: throw LobbyFailure("unavailable") }
        override suspend fun search(token: String, query: String): UserSearch = throw LobbyFailure("not_configured")
        override suspend fun contacts(token: String, after: String?): ContactList = throw LobbyFailure("not_configured")
        override suspend fun add(token: String, input: AddContact): AccountIdentity = throw LobbyFailure("not_configured")
        override suspend fun create(token: String, input: CreateInvitation): GameSummary = throw LobbyFailure("not_configured")
        override suspend fun games(token: String, invitations: Boolean, after: String?): GameList = throw LobbyFailure("not_configured")
        override suspend fun head(token: String, id: String): GameSummary = throw LobbyFailure("not_configured")
        override fun close() = Unit
    }

    private fun controller(server: Server) = ReplayController(server, { "token" }, Immediate, { it() }, EngineWorker.Direct, devices = { null })

    private fun show(replays: ReplayController, desktop: Boolean = false) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalAppLayout provides if (desktop) AppLayout.Desktop else AppLayout.Phone) {
                        Box(Modifier.fillMaxSize()) { replays.view?.let { ReplayOverlay(replays, it, landscape = false) } }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // HIS-260, HIS-263, HIS-265, HIS-266, HIS-267: Watch replay opens the match at the game's first event with Auto off, both hands
    // face up from Alice's seat, the board centre labelled with the game and Bob, Close / Jump to a turn / Game log / Swap sides on top
    @Test fun aReplayOpensAtTheFirstEventWithBothHands() {
        val replays = controller(Server(replay()))
        replays.open(record(), f.a, "Stats")
        show(replays)
        val game = assertNotNull(replays.view?.game)
        val shown = game.shown!!
        val first = game.timeline.events(game, mapOf(f.a to "Alice", f.b to "Bob")).first()
        compose.onNodeWithText("Replay · ${f.game.gameName} · vs Bob").assertExists()
        compose.onNodeWithContentDescription("Auto advance").assertExists()
        compose.onNodeWithTag("replay-close").assertExists()
        compose.onNodeWithTag("replay-log").assertExists()
        compose.onNodeWithTag("replay-swap").assertExists()
        compose.onNodeWithContentDescription("Return to current").assertDoesNotExist()
        compose.onNodeWithContentDescription("Table actions").assertDoesNotExist()
        compose.onNodeWithContentDescription(EXIT_TIMELINE).assertDoesNotExist()
        val board = game.reviewPlay(first.id)!!.board
        val bobsHand = board.containers.single { it.zone == PlayZone.HAND && it.accountId == f.b }.cards
        assertEquals(7, bobsHand.size)
        assertTrue(bobsHand.all { id -> CardVisibility.isVisibleFaceUp(board, board.cards.single { it.id == id }, f.a) }, "Bob's opening hand face up")
        assertTrue(shown.engine.player(PlayerId(f.b)).library.isNotEmpty())
        val library = board.containers.single { it.zone == PlayZone.LIBRARY && it.accountId == f.b }.cards
        assertTrue(library.none { id -> CardVisibility.isVisibleFaceUp(board, board.cards.single { it.id == id }, f.a) }, "nobody saw Bob's library")
        compose.onRoot().captureShot("$SCREENSHOTS/replay/opened.png",
            "Alice tapped Watch replay in her conceded-by-Bob match's details: the replay opens at the game's first event with Auto off, in timeline mode's grey look labelled \"Replay · ${f.game.gameName} · vs Bob\" and dimmed half as much, Bob's opening hand face up at the top as well as hers (choice: the label's replay icon, the top bar's icons: a cross for Close, a list for Game log, up-and-down arrows for Swap sides).")
    }

    // HIS-266, HIS-267, HIS-272, WEB-021: the desktop table's replay: Close in the menu button's place, Jump to a turn, Game log and
    // Swap sides in its top row, no chat dock
    @Test @Config(qualifiers = "w1440dp-h900dp-land-mdpi") fun aReplayOnTheDesktopTable() {
        val replays = controller(Server(replay()))
        replays.open(record(), f.a, "Stats")
        show(replays, desktop = true)
        compose.onNodeWithTag("replay-close").assertExists()
        compose.onNodeWithTag("jump-to-turn").assertExists()
        compose.onNodeWithTag("dock-button").assertDoesNotExist()
        compose.onRoot().captureShot("$SCREENSHOTS/replay/desktop.png",
            "Alice's replay on the desktop table: timeline mode's look with the replay's label, Close at the top row's left end and Jump to a turn, Game log and Swap sides at its right end instead of the chat and Table actions (choice: a numbered-list icon for Jump to a turn on the desktop, which has no step square).")
    }

    // HIS-267: Swap sides puts Bob's seat at the bottom at the same event, again Alice's
    @Test fun swapSidesPutsTheOtherSeatAtTheBottom() {
        val replays = controller(Server(replay()))
        replays.open(record(), f.a, "Stats")
        show(replays)
        val game = replays.view!!.game!!
        compose.onNodeWithTag("replay-swap").performClick()
        compose.waitForIdle()
        assertEquals(f.b, game.seat)
        compose.onRoot().captureShot("$SCREENSHOTS/replay/swapped.png",
            "Alice tapped Swap sides: Bob's seat is at the bottom at the same event, his hand in the bottom bar and hers at the top, still both face up.")
        compose.onNodeWithTag("replay-swap").performClick()
        compose.waitForIdle()
        assertEquals(f.a, game.seat)
    }

    // HIS-268, HIS-239: the replay's game log; a tap on a line moves the replay to its event
    @Test fun theGameLogMovesTheReplay() {
        val replays = controller(Server(replay()))
        replays.open(record(), f.a, "Stats")
        show(replays)
        compose.onNodeWithTag("replay-log").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("game-log").assertExists()
        captureShot("$SCREENSHOTS/replay/game-log.png",
            "Alice tapped Game log in the replay's top bar: the match's events as lines of text over the replay, where a tap on a line moves the replay to that event.")
        compose.onNode(hasContentDescription("You played Mountain", substring = true) and hasTestTag("game-log-line"), useUnmergedTree = true)
            .performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("game-log").assertDoesNotExist()
    }

    // HIS-272: the step square opens Jump to a turn; The end moves to the last event, where a replay's Auto is greyed (HIS-268)
    @Test fun jumpToATurnAndTheEnd() {
        val replays = controller(Server(replay()))
        replays.open(record(), f.a, "Stats")
        show(replays)
        compose.onNodeWithTag("step-square").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("turn-jump").assertExists()
        compose.onNodeWithTag("turn-jump-0").assertExists()
        captureShot("$SCREENSHOTS/replay/jump-to-turn.png",
            "Alice tapped the step square in the replay: Jump to a turn lists the match's turns, the opening marked as shown, and The end (choice: a dialog with a check by the turn shown, The end last).")
        compose.onNodeWithTag("turn-jump-end").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("turn-jump").assertDoesNotExist()
        compose.onNodeWithContentDescription(EXIT_TIMELINE).assertDoesNotExist()
        compose.onRoot().captureShot("$SCREENSHOTS/replay/the-end.png",
            "Alice jumped to The end: the replay shows the match's last event, and its Auto button is greyed there (no Exit timeline in a replay).")
    }

    // HIS-265: a replay that can't be read says so with Retry; Retry reads it again; Close closes it
    @Test fun aFailedReplaySaysSoWithRetry() {
        val server = Server(null)
        val replays = controller(server)
        replays.open(record(), f.a, "the game's History tab")
        show(replays)
        compose.onNodeWithText("Couldn't load the replay.").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/replay/failed.png",
            "Alice's replay couldn't be read from the server: \"Couldn't load the replay.\" under its label, with Retry and Close (choice: the words and the buttons).")
        server.replay = replay()
        compose.onNodeWithTag("replay-retry").performClick()
        compose.waitForIdle()
        assertEquals(2, server.reads)
        assertNotNull(replays.view?.game)
        compose.onNodeWithTag("replay-close").performClick()
        compose.waitForIdle()
        assertNull(replays.view)
    }

    // HIS-270, HIS-271, HIS-010: a long timeline (80 events over 12 turns) has the scrubber along the strip's bottom edge, and the
    // strip ends with the speed chip before the gear; a tap on the chip makes it 2x; a tap on the track shows the event there
    @Test fun aLongTimelineHasTheScrubberAndTheSpeedChip() {
        while (TimelineSpeed.factor != 1) TimelineSpeed.next()
        val events = (0 until 80).map { i ->
            val turn = i / 7
            HistoryTimelineEvent("e$i", org.asyncttwiz.protocol.HistoryIcon.UNKNOWN, "Event $i", if (turn % 2 == 0) f.a else f.b,
                separator = if (i > 0 && i % 7 == 0) TimelineSeparator("T$turn · Main 1", true, if (turn % 2 == 0) f.a else f.b) else null,
                turn = turn, turnPlayer = if (turn % 2 == 0) f.a else f.b)
        }
        val routes = EngineTableRoutes(f.a, { null }, {}, { null })
        routes.review = "e40"
        compose.setContent {
            MaterialTheme { NoRipples {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()
                        .height(androidx.compose.ui.unit.Dp(tableBottomHeight(false, timeline = true)))) {
                        EngineReviewPanel(routes, events, f.a, false, 1_000)
                    }
                }
            } }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TimelineScrubberTag).assertExists()
        compose.onNodeWithTag("timeline-speed", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(2, TimelineSpeed.factor)
        compose.onRoot().captureShot("$SCREENSHOTS/timeline/long-scrubber.png",
            "Timeline mode in a long game (80 events over 12 turns), at event 41: a thin scrubber runs along the strip's bottom edge with a tick at each new turn and its knob at the event shown, and the strip ends with the speed chip (tapped to 2x) before the gear (choice: the chip's place and look, speeds 1x, 2x and 4x, the scrubber's look).")
        compose.onNodeWithTag(TimelineScrubberTag).performTouchInput { click(androidx.compose.ui.geometry.Offset(2f, centerY)) }
        compose.waitForIdle()
        assertEquals("e0", routes.review, "the track's left end is the first event")
        while (TimelineSpeed.factor != 1) TimelineSpeed.next()
    }

    // HIS-264, LOB-131: a match's details have Watch replay while its replay is kept, none without one
    @Test fun matchDetailsHaveWatchReplay() {
        var watched = 0
        compose.setContent { ScreenTheme { NoRipples { MatchDetailsDialog(record(), f.a, null, { watched++ }) {} } } }
        compose.waitForIdle()
        compose.onNodeWithTag("watch-replay").assertExists()
        captureShot("$SCREENSHOTS/replay/details-watch.png",
            "A finished match's details on Alice's Stats: Watch replay (a play icon and the text) beside Close while the match's replay is kept (choice: its place by Close).")
        compose.onNodeWithTag("watch-replay").performClick()
        assertEquals(1, watched)
    }

    // HIS-264, LOB-176, LOB-129: a row whose replay is kept has a small replay icon before its result chip; one without has none
    @Test fun aRowWithAReplayHasItsIcon() {
        compose.setContent { ScreenTheme { NoRipples { androidx.compose.foundation.layout.Column {
            MatchRow(record(), f.a) {}
            MatchRow(record(replay = false).copy(id = "other"), f.a) {}
        } } } }
        compose.waitForIdle()
        compose.onNodeWithTag("match-replay-replay-match", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("match-replay-other", useUnmergedTree = true).assertDoesNotExist()
        compose.onRoot().captureShot("$SCREENSHOTS/replay/row-icon.png",
            "Two of Alice's matches on Stats: the first's replay is kept, so a small replay icon stands before its result chip; the second has none (choice: the icon and its place).")
    }
}
