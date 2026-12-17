@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.runtime.mutableStateOf
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.ObjectMark
import arcanum.engine.Engine
import arcanum.engine.state.CardId
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.GameStatus
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.setup
import org.asyncttwiz.automatum.EngineProjection
import org.asyncttwiz.automatum.StepFlow
import org.asyncttwiz.protocol.CardDefinition
import org.asyncttwiz.protocol.DeckJson
import org.asyncttwiz.protocol.DefinitionFace
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayPlacement
import org.asyncttwiz.protocol.BoardPosition
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.TypedCounter
import org.asyncttwiz.protocol.game.EngineView
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.LineRandom
import org.asyncttwiz.protocol.game.TableState
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * HIS-284, HIS-285, HIS-286 (owner, 2026-12-14; prod report 6Z2TFD: a Room cast as a door showed no unlock): the change chips as the
 * table draws them mid-animation, each worked out by the app from two boards of engine state (as a step the table draws brings it):
 * a Room's door unlocked, a state word, the monarch, night, a counter on a card and a player's poison. Owner, 2026-12-15: beside what
 * changed with a wedge pointing at it, never over it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class ChangeChipsScreenshotTest {
    @get:Rule val compose = createComposeRule()
    @After fun forget() = AutomatumBoards.reset()

    private val f = TableStatesFixture
    private val sentinel = f.source(f.a, "1/3")
    private val river = f.source(f.a, "1/2")

    /** Alice's Room (CR 709.5) on her battlefield beside her creatures, both doors locked. */
    private val roomDefinition = CardDefinition("Ember Foyer // Ember Vault", listOf(
        DefinitionFace("foyer", "Ember Foyer", listOf("vault"), "Enchantment — Room", "{R}", "When you unlock this door, you gain 1 life.",
            scryfallId = placeholderPrinting("Ember Foyer", "Ember Vault")),
        DefinitionFace("vault", "Ember Vault", listOf("foyer"), "Enchantment — Room", "{0}", "When you unlock this door, you gain 2 life.",
            scryfallId = placeholderPrinting("Ember Foyer", "Ember Vault"))), layout = "split")
    private val roomSubmitted = SubmittedDefinition(DeckJson.digest(roomDefinition), roomDefinition)
    private val room = PlayCard(f.id("room"), roomSubmitted.digest, f.a, f.id("a/BATTLEFIELD"), "foyer", covered = false,
        placement = PlayPlacement(BoardPosition(2, 1), f.id("room-pile")), timestamp = 950)
    private val play: PlayState = f.initial.let { p ->
        p.copy(definitions = p.definitions + roomSubmitted, board = p.board.copy(cards = p.board.cards.map {
            // A +1/+1 counter on the Sentinel from the start, for its bubble
            if (it.id == sentinel.id) it.copy(typedCounters = listOf(TypedCounter("+1/+1", 1, 1))) else it } + room,
            containers = p.board.containers.map { if (it.id == room.containerId) it.copy(cards = it.cards + room.id) else it }))
    }

    private fun id(card: PlayCard) = ObjectId.Card(CardId(card.id), card.zoneChanges)
    private fun GameState.mark(card: PlayCard, edit: (GameObject) -> GameObject) { setup.objects[id(card)] = edit(objects.getValue(id(card))) }
    private fun GameState.player(account: String, edit: (arcanum.engine.state.PlayerState) -> arcanum.engine.state.PlayerState) {
        val at = players.indexOfFirst { it.id.value == account }
        setup.players[at] = edit(players[at])
    }

    /** The table Alice draws of [shown] with [edit] made to its engine state; Bob's [poison] on his board too. */
    private fun board(shown: PlayState = play, poison: Int = 0, edit: GameState.() -> Unit = {}): TableBoard {
        val state = TestEngineState.of(shown)
        StepFlow.settledPriority(state)?.let { state.setup.priority = it }
        if (poison > 0) state.player(f.b) { it.copy(counters = listOf(CounterEntry(CounterKind.Poison, poison, 1))) }
        state.edit()
        val board = if (poison == 0) shown.board else shown.board.copy(players = shown.board.players.map {
            if (it.accountId == f.b) it.copy(typedCounters = listOf(TypedCounter("poison", poison, 1))) else it })
        val model = GameModel(state, TableState(secret = LineRandom.secret(ByteArray(32) { 7 })))
        val me = PlayerId(f.a)
        val visible = model.visible(me)
        val engine = EngineView(model.engine, model.table, me, visible)
        val values = EngineBoardValues.make(EngineProjection.Board(board, shown.definitions), shown.gameId, engine.state, f.a,
            Engine.view(engine.state), visible, EngineWorker.Direct)
        return TableBoard(shown.gameId, shown.id, shown.root.id, board, shown.definitions, engine, values)
    }

    /** Alice's table at [after], mid-animation of what changed from [before] (as the table draws the step that brings it). */
    private fun shot(before: TableBoard, after: TableBoard, name: String, caption: String, expected: List<String>,
        shown: PlayState = play) {
        val made = EngineChanges.between(before, after, EngineChanges.powerToughness(GameModel(before.engine!!.state, before.engine!!.table)),
            EngineChanges.powerToughness(GameModel(after.engine!!.state, after.engine!!.table)), emptyList())
        val changes = TableChanges { 0L }
        compose.setContent { MaterialTheme {
            EngineFixtureTable(shown, f.a) {
                TableSurface(f.game, after, f.a, false, Modifier.fillMaxSize(), connected = true, runtime = TableRuntimeHooks(changes = changes))
            }
        } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { changes.applyEngine("event", jump = false, made, emptySet()) }
        assertEquals(expected, changes.active.values.sortedBy { it.serial }.map { "${it.change.key.kind} ${it.tag}" })
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(300); compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/change-chips/$name.png", caption)
    }

    // HIS-284: a Room's door unlocked: "Unlocked" beside the Room, on its left as the Stack takes its right
    @Test fun unlocked() = shot(board(), board { mark(room) { it.copy(marks = listOf(ObjectMark.Unlocked(arcanum.api.Door.Left))) } },
        "unlocked", "Portrait table a moment after Alice's Room, Ember Foyer // Ember Vault, had its Ember Foyer door unlocked: a dark " +
            "chip reading \"Unlocked\" left of the Room at its middle (the Stack takes its right), its wedge pointing at the Room, fading out after a second.", listOf("TEXT_MARK Unlocked"))

    // HIS-284, TBL-190: a state word appearing: "Monstrous" beside the River Adept
    @Test fun stateWord() = shot(board(), board { mark(river) { it.copy(marks = listOf(ObjectMark.Monstrous)) } },
        "state-word", "Portrait table a moment after Alice's River Adept became monstrous: a dark chip reading \"Monstrous\" right of " +
            "it at its middle, its wedge pointing at the card, fading out after a second.", listOf("TEXT_MARK Monstrous"))

    // HIS-286: the opponent became the monarch: "Monarch" left of his new crown chip by his life square
    @Test fun monarch() = shot(board(), board { player(f.b) { it.copy(statuses = listOf(PlayerStatus.Designated(Designation.Monarch))) } },
        "monarch", "Portrait table a moment after Bob became the monarch: a dark chip reading \"Monarch\" left of his new crown chip " +
            "by his life square at the top, its wedge pointing right at the crown.", listOf("PLAYER_STATE Monarch"))

    // HIS-286: night began: "It became night" in the table's centre
    @Test fun night() = shot(board { setup.statuses = listOf(GameStatus.DayNight(night = false)) },
        board { setup.statuses = listOf(GameStatus.DayNight(night = true)) },
        "night", "Portrait table a moment after day turned to night: a dark chip reading \"It became night\" in the table's centre, the " +
            "moon chip above the Stack.", listOf("DAY_NIGHT It became night"))

    // HIS-285, HIS-031 (owner, 2026-12-15): a second +1/+1 counter on the Sentinel: only "+1/+1" by its P/T, none at its bubble
    @Test fun cardCounter() {
        val more = play.copy(board = play.board.copy(cards = play.board.cards.map {
            if (it.id == sentinel.id) it.copy(typedCounters = listOf(TypedCounter("+1/+1", 2, 1))) else it }))
        shot(board(), board(more), "card-counter", "Portrait table a moment after Alice's Meadow Sentinel got a second +1/+1 counter: " +
            "only \"+1/+1\" right of the card at its P/T's height, which flashes; no second chip for its green counter bubble.",
            listOf("CORNER +1/+1"), shown = more)
    }

    /** [play] with Alice's Room holding [counters] (name to count). */
    private fun roomWith(vararg counters: Pair<String, Int>) = play.copy(board = play.board.copy(cards = play.board.cards.map {
        if (it.id == room.id) it.copy(typedCounters = counters.map { (name, count) -> TypedCounter(name, count, 1) }) else it }))

    // HIS-285 (owner, 2026-12-15): a charge counter more on the Room: "+1" right of the Room at its bubble's height, pointing at it
    @Test fun counterBesideTheCard() {
        val before = roomWith("charge" to 1, "oil" to 2)
        val after = roomWith("charge" to 2, "oil" to 2)
        shot(board(before), board(after), "counter-beside", "Portrait table a moment after Alice's Room, Ember Foyer // Ember Vault, " +
            "got a second charge counter: \"+1\" right of the Room at the height of its counter bubbles, its wedge pointing at the " +
            "charge bubble, which flashes.", listOf("COUNTER +1"), shown = after)
    }

    // HIS-285 (owner, 2026-12-15): the Room's last oil counter removed: its bubble is gone, but "-1" still shows right of the Room
    // where the bubble was
    @Test fun lastCounterRemoved() {
        val before = roomWith("charge" to 1, "oil" to 1)
        val after = roomWith("charge" to 1)
        shot(board(before), board(after), "last-counter-removed", "Portrait table a moment after Alice's Room, Ember Foyer // Ember " +
            "Vault, lost its last oil counter: its oil bubble is gone, and \"-1\" shows right of the Room at the height where that " +
            "bubble was, its wedge pointing there.", listOf("COUNTER -1"), shown = after)
    }

    // HIS-285: the opponent's poison went from 1 to 3: "+2" left of his poison chip by his life square
    @Test fun playerCounter() = shot(board(poison = 1), board(poison = 3), "player-counter",
        "Portrait table a moment after Bob got two more poison counters (1 to 3): \"+2\" left of his poison chip by his life " +
            "square, its wedge pointing right at the chip, which flashes.", listOf("PLAYER_COUNTER +2"))

    // HIS-285 (owner, 2026-12-17): the opponent's poison fell from 1 to 0: his poison chip stays where it was, showing 0, with "-1"
    // left of it pointing at it (not on his life square's corner), fades out with the tag and is then gone
    @Test fun playerCounterFallsToZero() {
        val before = board(poison = 1)
        val after = board()
        val made = EngineChanges.between(before, after, EngineChanges.powerToughness(GameModel(before.engine!!.state, before.engine!!.table)),
            EngineChanges.powerToughness(GameModel(after.engine!!.state, after.engine!!.table)), emptyList())
        assertEquals(listOf("PLAYER_COUNTER -1 at 0"), made.map { "${it.key.kind} ${it.delta.single()} at ${it.chipBefore}" })
        val changes = TableChanges { 0L }
        val shown = mutableStateOf(before)
        compose.setContent { MaterialTheme {
            EngineFixtureTable(play, f.a) {
                TableSurface(f.game, shown.value, f.a, false, Modifier.fillMaxSize(), connected = true, runtime = TableRuntimeHooks(changes = changes))
            }
        } }
        compose.waitForIdle()
        fun chip(label: String) = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
        chip("Poison 1").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/change-chips/counter-to-zero-1.png",
            "Portrait table with Bob at one poison counter: his poison chip (a drop with 1) by his life square at the top.")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { shown.value = after; changes.applyEngine("event", jump = false, made, emptySet()) }
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(300); compose.waitForIdle()
        chip("Poison 0").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/change-chips/counter-to-zero-2.png",
            "A moment after Bob lost his last poison counter (1 to 0): his poison chip stays where it was showing 0, and " +
                "\"-1\" lies left of it with its wedge pointing right at it, not on his life square's corner.")
        compose.mainClock.advanceTimeBy(950); compose.waitForIdle()
        chip("Poison 0").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/change-chips/counter-to-zero-3.png",
            "A second and a quarter after: the poison chip at 0 and its \"-1\" fade out together, partly faded.")
        compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        chip("Poison 0").assertDoesNotExist()
        compose.onRoot().captureShot("$SCREENSHOTS/change-chips/counter-to-zero-4.png",
            "Once the change has shown (a second and a half): Bob's poison chip is gone, as is the \"-1\".")
    }
}
