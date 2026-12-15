@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Duration
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectMark
import arcanum.api.RulesGlossary
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.state.CardId
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.setup
import org.asyncttwiz.automatum.EngineProjection
import org.asyncttwiz.automatum.PlayerStates
import org.asyncttwiz.automatum.StateGlyph
import org.asyncttwiz.automatum.StateIcon
import org.asyncttwiz.automatum.StepFlow
import org.asyncttwiz.protocol.EngineRecord
import org.asyncttwiz.protocol.EngineRecordKind
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.PlayZone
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
import kotlin.test.assertTrue
import kotlin.test.assertNotNull

/** What the rules keep and the picture doesn't show: card states (TBL-133, ZON-094), restrictions from effects (TBL-134) and a
 * player's and the game's states (TRN-072, TRN-073). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CardStatesTest {
    @get:Rule val compose = createComposeRule()
    @After fun forget() = AutomatumBoards.reset()

    private val f = TableStatesFixture
    private val names = mapOf(f.b to "Bob", f.a to "Alice")
    private val sentinel = f.source(f.a, "1/3")
    private val river = f.source(f.a, "1/2")
    private val blocker = f.source(f.b, "2/3")

    private fun id(card: PlayCard) = ObjectId.Card(CardId(card.id), card.zoneChanges)
    private fun GameState.mark(card: PlayCard, edit: (GameObject) -> GameObject) { setup.objects[id(card)] = edit(objects.getValue(id(card))) }
    private fun GameState.player(account: String, edit: (arcanum.engine.state.PlayerState) -> arcanum.engine.state.PlayerState) {
        val at = players.indexOfFirst { it.id.value == account }
        setup.players[at] = edit(players[at])
    }

    /** The table [viewer] draws of [play] with [edit] made to its engine state, as [EngineFixture] makes it. */
    private fun board(play: PlayState = f.initial, viewer: String = f.a, edit: GameState.() -> Unit): TableBoard {
        // The emblems' records are what a board shows of the engine's emblems: the test's state doesn't hold them
        val state = TestEngineState.of(play.copy(board = play.board.copy(engineRecords = emptyList())))
        StepFlow.settledPriority(state)?.let { state.setup.priority = it }
        state.edit()
        val model = GameModel(state, TableState(secret = LineRandom.secret(ByteArray(32) { 7 })))
        val me = PlayerId(viewer)
        val visible = model.visible(me)
        val engine = EngineView(model.engine, model.table, me, visible)
        val values = EngineBoardValues.make(EngineProjection.Board(play.board, play.definitions), play.gameId, engine.state, viewer,
            Engine.view(engine.state), visible, EngineWorker.Direct)
        return TableBoard(play.gameId, play.id, play.root.id, play.board, play.definitions, engine, values)
    }

    private fun scene(board: TableBoard, viewer: String = f.a, width: Float = 412f, height: Float = 892f, landscape: Boolean = false) =
        TablePresentation.scene(f.game, board, viewer, width, height, landscape, computed = board.values!!.computed)

    private fun changes(board: TableBoard, card: PlayCard, viewer: String = f.a) =
        InspectChanges.of(board, viewer, listOf(card), names)[card.id].orEmpty()

    // TBL-133: a card's states come first on its chip, which is cut short (TBL-113), whatever else changed on it
    @Test fun aStateComesFirstOnTheChip() {
        val board = board {
            mark(sentinel) { it.copy(marks = listOf(ObjectMark.RingBearer, ObjectMark.Monstrous), statuses = listOf(arcanum.engine.state.ObjectStatus.Goaded(listOf(PlayerId(f.b)))),
                counters = listOf(CounterEntry(CounterKind.PowerToughness(1, 1), 2, 1))) }
        }
        val item = scene(board).items.first { it.sourceId == sentinel.id && it.zone == PlayZone.BATTLEFIELD }
        assertEquals(listOf("Ring-bearer", "Goaded", "Monstrous"), item.automatumMarks.take(3))
        assertTrue(item.automatumMarks.joinToString(", ").take(32).startsWith("Ring-bearer, Goaded, Monstrous"), "the states survive the cut")
        assertTrue(item.label.contains(", Ring-bearer, Goaded, Monstrous"), "read aloud too: ${item.label}")
        assertEquals(emptyList(), scene(board).items.first { it.sourceId == river.id && it.zone == PlayZone.BATTLEFIELD }.automatumMarks)
    }

    // TBL-133, TBL-190, TBL-192: every state with its own word; the words a face-down permanent keeps to itself aren't among them
    @Test fun eachStatesWordAndWhatStaysHidden() {
        val marks = listOf(ObjectMark.Renowned to "Renowned", ObjectMark.Suspected to "Suspected", ObjectMark.Saddled to "Saddled",
            ObjectMark.Solved to "Solved", ObjectMark.Prepared to "Prepared", ObjectMark.Harnessed to "Harnessed",
            ObjectMark.Unlocked(arcanum.api.Door.Left) to "Left unlocked", ObjectMark.Named("tribute paid") to "Tribute paid")
        for ((mark, word) in marks) {
            val computed = board { mark(sentinel) { it.copy(marks = listOf(mark)) } }.values!!.computed
            assertEquals(listOf(word), computed.cards.getValue(sentinel.id).states)
        }
        val board = board(viewer = f.b) { mark(sentinel) { it.copy(marks = listOf(ObjectMark.Manifested, ObjectMark.Cloaked)) } }
        assertEquals(emptyList(), board.values!!.computed.cards.getValue(sentinel.id).states)
        assertEquals(emptyList(), changes(board, sentinel, f.b).map { it.text }, "nothing tells the opponent how it came face down")
    }

    // TBL-133, TBL-191: Inspect says what a Ring-bearer gets at the Ring's current level, with the Ring as its source; TBL-132 explains it
    @Test fun aRingBearersInspectLineFollowsTheRingsLevel() {
        fun line(level: Int) = changes(board {
            mark(sentinel) { it.copy(marks = listOf(ObjectMark.RingBearer)) }
            player(f.a) { it.copy(statuses = playerStatuses(ring = level)) }
        }, sentinel).first()
        assertEquals("Ring-bearer: legendary, can't be blocked by creatures with greater power", line(1).text)
        assertEquals("The Ring", line(1).source)
        assertTrue(line(2).text.endsWith("; when it attacks, you draw a card, then discard a card"), line(2).text)
        assertEquals(4, line(9).text.split("; ").size, "the Ring has four levels")
        assertEquals("Ring-bearer", RulesGlossary.first(line(1).text)?.name)
    }

    // TBL-133, TBL-191, TBL-192: goaded names who goaded it in the viewer's words; a battle's protector and what was chosen for a permanent show too
    @Test fun goadedProtectorAndChosenValuesInInspect() {
        val edit: GameState.() -> Unit = {
            mark(sentinel) { it.copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Goaded(listOf(PlayerId(f.b))), arcanum.engine.state.ObjectStatus.Protector(PlayerId(f.a))),
                linked = it.linked.with("chosen", NamedValue.Colors(listOf(arcanum.api.Color.Blue))).with("\$secret", NamedValue.Name("Hidden"))) }
        }
        val board = board(edit = edit)
        assertEquals(listOf("Goaded by Bob: attacks each combat if able, and not Bob if it can", "Protector: you", "Chosen: blue"),
            changes(board, sentinel).map { it.text }.take(3))
        assertEquals(listOf("Goaded by you: attacks each combat if able, and not you if it can", "Protector: Alice", "Chosen: blue"),
            changes(board(viewer = f.b, edit = edit), sentinel, f.b).map { it.text }.take(3))
        assertTrue(changes(board, sentinel).none { "Hidden" in it.text }, "the engine's own memory stays its own")
    }

    /** Alice's Sentinel keeping "type" (Goblin), secretly chosen by Alice ([known]: who knows it) when [secret]. */
    private fun secretly(secret: Boolean = true, known: List<String> = listOf(f.a)): GameState.() -> Unit = {
        mark(sentinel) { o ->
            val memory = o.linked.with("type", NamedValue.SubtypeValue(arcanum.api.Subtype("Goblin")))
            o.copy(linked = if (!secret) memory else memory.with(arcanum.engine.state.Secrets.markerKey("type"), NamedValue.Players(known.map(::PlayerId))))
        }
    }

    // TBL-133, TBL-193 (owner 2026-11-16: A Killer Among Us): a secret choice shows its value only to who chose it; the other player reads
    // "Secret choice"; revealed, it reads the same as any choice to everyone. 3+ players: each who knows it sees it
    @Test fun aSecretChoiceShowsOnlyToWhoChoseIt() {
        assertEquals(listOf("Chosen: Goblin (secret)"), changes(board(edit = secretly()), sentinel).map { it.text })
        val bobs = changes(board(viewer = f.b, edit = secretly()), sentinel, f.b).map { it.text }
        assertEquals(listOf("Secret choice"), bobs)
        assertTrue(bobs.none { "Goblin" in it }, "never the value: $bobs")
        assertEquals(listOf("Chosen: Goblin (secret)"), changes(board(viewer = f.b, edit = secretly(known = listOf(f.a, f.b))), sentinel, f.b).map { it.text })
        for (viewer in listOf(f.a, f.b))
            assertEquals(listOf("Chosen: Goblin"), changes(board(viewer = viewer, edit = secretly(secret = false)), sentinel, viewer).map { it.text })
        // Nothing of it on the card's chip, for anyone
        assertEquals(emptyList(), board(viewer = f.b, edit = secretly()).values!!.computed.cards.getValue(sentinel.id).states)
    }

    // TBL-192 (owner, 2026-12-15): what was chosen for a permanent shows also when it is odd or even, a number or a player, each reader
    // naming the player from their side ("you" for the chooser's own pick of themselves, Bob by name); a number the card noted (its "Note
    // your life total") is no choice and shows nothing
    @Test fun anOddOrEvenANumberAndAPlayerShowAsChosen() {
        val edit: GameState.() -> Unit = {
            mark(sentinel) { it.copy(linked = it.linked.with("quality", NamedValue.Option("odd")).with("number", NamedValue.Number(3))
                .with("opponent", NamedValue.Players(listOf(PlayerId(f.b))))) }
        }
        assertEquals(listOf("Chosen: odd", "Chosen: 3", "Chosen: Bob"), changes(board(edit = edit), sentinel).map { it.text })
        assertEquals(listOf("Chosen: odd", "Chosen: 3", "Chosen: you"), changes(board(viewer = f.b, edit = edit), sentinel, f.b).map { it.text })
        val groups = gameInspectGroups(board(edit = edit), f.a, ManualInspection(f.game.id, f.initial.id, sentinel.id, listOf(sentinel.faceId)), sentinel, names)
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/states/chosen-odd-number-player.png",
            "Alice holds her Meadow Sentinel, for which odd, the number 3 and Bob were chosen as it entered: the panel under the card lists " +
                "\"Chosen: odd\", \"Chosen: 3\" and \"Chosen: Bob\".")
    }

    // TBL-133, TBL-193 (owner 2026-11-16): the other player's Inspect of a card keeping a secret choice says one was made, not what
    @Test fun aSecretChoiceInTheOtherPlayersInspect() {
        val table = board(viewer = f.b, edit = secretly())
        val groups = gameInspectGroups(table, f.b, ManualInspection(f.game.id, f.initial.id, sentinel.id, listOf(sentinel.faceId)), sentinel, names)
        assertEquals(listOf("Secret choice"), groups.first().changes.map { it.text })
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/states/secret-choice-inspect.png",
            "Bob holds Alice's Meadow Sentinel, which keeps a creature type Alice chose secretly: the panel under the card says only " +
                "\"Secret choice\", never the type.")
    }

    // HIS-091, HIS-124, TBL-133, TBL-193 (owner 2026-11-16): the event whose cost revealed the secret choice (sacrificing its keeper in the same
    // event) names what was revealed, to both players; an event revealing nothing says nothing of it
    @Test fun theEventThatRevealsASecretChoiceNamesIt() {
        val state = board(edit = secretly()).engine!!.state
        val kept = state.objects.getValue(id(sentinel))
        val marker = arcanum.engine.state.Secrets.markerKey("type")
        val revealedKept = kept.copy(linked = arcanum.engine.state.Bindings(kept.linked.values - marker))
        val gone = revealedKept.copy(id = ObjectId.Card(CardId(sentinel.id), sentinel.zoneChanges + 1), zone = Zone.Graveyard, linked = arcanum.engine.state.Bindings())
        val activate = arcanum.engine.input.Input.Activate(PlayerId(f.a), kept.id, arcanum.engine.view.AbilityOrigin.Printed(0, 0))
        fun event(vararg changes: arcanum.engine.change.Change) = org.asyncttwiz.protocol.game.GameEvent("e", "p", f.a,
            org.asyncttwiz.protocol.game.EnginePart(0, listOf(org.asyncttwiz.protocol.game.EngineStep(activate, changes.toList()))))
        val revealing = event(arcanum.engine.change.Change.Memory(kept.id, marker, kept.linked[marker], null),
            arcanum.engine.change.Change.ZoneChange(listOf(arcanum.engine.change.Move(revealedKept, gone, 0, 0))))
        assertEquals("Alice activated Meadow Sentinel's ability · Alice revealed: Goblin", EngineEventText.of(revealing, state, f.b, names, Departed.NONE))
        assertEquals("You activated Meadow Sentinel's ability · You revealed: Goblin", EngineEventText.of(revealing, state, f.a, names, Departed.NONE))
        assertEquals("Alice activated Meadow Sentinel's ability", EngineEventText.of(event(), state, f.b, names, Departed.NONE))
    }

    // TBL-134: what an effect tells a creature it can't do is a line in Inspect with its source, like a change line; not on the chip
    @Test fun anEffectsRestrictionIsAnInspectLineWithItsSource() {
        val board = board {
            setup.effects[EffectId("E1")] = EffectObject(EffectId("E1"), listOf(Mechanic.CantBlock(arcanum.api.ObjectFilter.Any)), affects = null,
                locked = listOf(id(sentinel)), source = id(blocker), controller = PlayerId(f.b), timestamp = 900, createdTurn = 1, duration = Duration.EndOfTurn)
        }
        val line = changes(board, sentinel).single { it.text.startsWith("Can't block") }
        assertEquals("Can't block until end of turn", line.text)
        assertEquals("Lantern Guide", line.source)
        assertEquals(emptyList(), board.values!!.computed.cards.getValue(sentinel.id).states, "not on the chip")
        assertEquals(emptyList(), scene(board).items.first { it.sourceId == sentinel.id && it.zone == PlayZone.BATTLEFIELD }.automatumMarks)
    }

    // TBL-134, CR 508.1d (owner, 2026-12-01: the card's words kept, the player they mean in brackets): Bob's "attack a player other than
    // you if able" on Alice's Sentinel reads "other than you (Bob)", the same for both players
    @Test fun aRequirementKeepsTheCardsPlayerWords() {
        val effect: GameState.() -> Unit = {
            setup.effects[EffectId("E1")] = EffectObject(EffectId("E1"), listOf(Mechanic.MustAttack(playerOtherThan = arcanum.api.Players.You)),
                // A requirement isn't a layer mechanic: what it affects is worked out from its words each time (CR 611.2c)
                affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Bound("affected")), locked = listOf(id(sentinel)), source = id(blocker),
                controller = PlayerId(f.b), timestamp = 900, createdTurn = 1, duration = Duration.EndOfTurn,
                names = arcanum.engine.state.Bindings(mapOf("affected" to arcanum.engine.state.NamedValue.Objects(listOf(id(sentinel))))))
        }
        val board = board(edit = effect)
        fun line(board: TableBoard, viewer: String) =
            changes(board, sentinel, viewer).let { all -> assertNotNull(all.singleOrNull { it.text.startsWith("Attacks") }, "$all") }.text
        assertEquals("Attacks a player other than you (Bob) if able until end of turn", line(board, f.a))
        assertEquals(line(board, f.a), line(board(viewer = f.b, edit = effect), f.b), "the same on Bob's table")
        val groups = gameInspectGroups(board, f.a, ManualInspection(f.game.id, f.initial.id, sentinel.id, listOf(sentinel.faceId)), sentinel, names)
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/states/requirement-player-words.png",
            "Holding your Meadow Sentinel, which Bob's effect makes attack a player other than him: the panel's line keeps the card's words, " +
                "\"Attacks a player other than you (Bob) if able until end of turn\", Bob named in brackets after its \"you\".")
    }

    // TBL-134, TBL-198: a Ring-bearer's rule from the Ring is its own line, not a line of its own again
    @Test fun theRingsRestrictionIsNotListedTwice() {
        val board = board {
            mark(sentinel) { it.copy(marks = listOf(ObjectMark.RingBearer)) }
            val emblem = ObjectId.Card(CardId("ring-emblem"), 0)
            setup.objects[emblem] = GameObject(emblem, PlayerId(f.a), PlayerId(f.a), Zone.Command, CardDefinition(Layout.Normal, listOf(FaceDefinition("The Ring",
                abilities = listOf(arcanum.api.Ability.Static(listOf(Mechanic.CantBeBlockedBy(arcanum.api.ObjectFilter.Any)),
                    arcanum.api.Affected.Objects(arcanum.api.Objects.Each(arcanum.api.ObjectFilter.HasStatus(arcanum.api.Status.Marked(ObjectMark.RingBearer))))))))), timestamp = 900)
            setup.command.add(emblem)
        }
        assertEquals(1, changes(board, sentinel).count { it.text.contains("blocked") }, "${changes(board, sentinel)}")
    }

    /** Both players with states, the chips' whole set for the opponent: designations, speed, the Ring, counters. */
    private fun GameState.playerStates() {
        player(f.a) { it.copy(statuses = playerStatuses(Designation.Monarch, speed = 2, ring = 2),
            counters = listOf(CounterEntry(CounterKind.Poison, 3, 1))) }
        player(f.b) { it.copy(statuses = playerStatuses(Designation.Initiative, Designation.CitysBlessing, ring = 6),
            counters = listOf(CounterEntry(CounterKind.Energy, 5, 1))) }
        setup.statuses = listOf(arcanum.engine.state.GameStatus.DayNight(night = true))
    }

    /** A player's statuses as the engine keeps them: [designations], [speed] and the Ring's temptations ([ring]), 0 for none. */
    private fun playerStatuses(vararg designations: Designation, speed: Int = 0, ring: Int = 0): List<arcanum.engine.state.PlayerStatus> =
        (designations.map { arcanum.engine.state.PlayerStatus.Designated(it) } +
            listOfNotNull(speed.takeIf { it > 0 }?.let { arcanum.engine.state.PlayerStatus.Speed(it) },
                ring.takeIf { it > 0 }?.let { arcanum.engine.state.PlayerStatus.RingTempted(it) })).sortedBy { it.key }

    /** Emblems for both, as in TRN-053. */
    private fun withEmblems(play: PlayState) = play.copy(board = play.board.copy(engineRecords = listOf(
        EngineRecord("emblem:1", EngineRecordKind.Emblem, 1, "{}", f.a, "Creatures you control get +1/+1."),
        EngineRecord("emblem:2", EngineRecordKind.Emblem, 2, "{}", f.a, "Spells you cast cost {1} less to cast."),
        EngineRecord("emblem:3", EngineRecordKind.Emblem, 3, "{}", f.b, "Your opponents can't gain life."))))

    /** A dungeon on the opponent's side with its marker on a room (TRN-069). */
    private fun GameState.dungeon() {
        val crypt = ObjectId.Card(CardId("00000000-0000-5000-8000-0000000000d1"), 0)
        setup.objects[crypt] = GameObject(crypt, PlayerId(f.b), PlayerId(f.b), Zone.Command, CardDefinition(Layout.Normal, listOf(FaceDefinition("Lantern Crypt",
            types = listOf(CardType.Dungeon), rooms = listOf(arcanum.api.DungeonRoom("Hall of Moths", arcanum.api.Instructions(), emptyList()))))),
            timestamp = 901, statuses = listOf(arcanum.engine.state.ObjectStatus.VentureRoom(0)))
        setup.command.add(crypt)
    }

    // TRN-072, TRN-130, TRN-131: a player's states as chips, in their order, by the rules' words; each round chip shows its state's own icon with
    // its current level where it has one (owner notes 2026-11-14); a counter with no icon of its own keeps letters
    @Test fun aPlayersStatesInOrder() {
        val state = board { playerStates() }.engine!!.state
        assertEquals(listOf("Monarch", "Speed 2", "Ring 2/4", "Poison 3"), PlayerStates.of(state, f.a).map { it.label })
        assertEquals(listOf("Initiative", "City's blessing", "Ring 4/4", "Energy 5"), PlayerStates.of(state, f.b).map { it.label })
        assertTrue(PlayerStates.of(state, f.a).all { it.explanation != null }, "each explains itself")
        assertEquals("Night", PlayerStates.dayOrNight(state)?.label)
        fun glyphs(account: String) = PlayerStates.of(state, account).map { it.glyph }
        assertEquals(listOf(StateGlyph.Icon(StateIcon.Monarch), StateGlyph.Icon(StateIcon.Speed, 2), StateGlyph.Icon(StateIcon.Ring, 2),
            StateGlyph.Icon(StateIcon.Poison, 3)), glyphs(f.a))
        assertEquals(listOf(StateGlyph.Icon(StateIcon.Initiative), StateGlyph.Icon(StateIcon.CitysBlessing), StateGlyph.Icon(StateIcon.Ring, 4),
            StateGlyph.Icon(StateIcon.Energy, 5)), glyphs(f.b))
        assertEquals(StateGlyph.Night, PlayerStates.dayOrNight(state)?.glyph)
        val shared = board { player(f.a) { it.copy(statuses = playerStatuses(Designation.EnduringStory, speed = 1),
            counters = listOf(CounterEntry(CounterKind.Energy, 2, 1), CounterEntry(CounterKind.Named("experience"), 4, 2),
                CounterEntry(CounterKind.Named("shield"), 1, 3), CounterEntry(CounterKind.Named("stash"), 2, 4))) } }.engine!!.state
        assertEquals(listOf(StateGlyph.Icon(StateIcon.EnduringStory), StateGlyph.Icon(StateIcon.Speed, 1), StateGlyph.Icon(StateIcon.Energy, 2),
            StateGlyph.Icon(StateIcon.Experience, 4), StateGlyph.Letters("S1"), StateGlyph.Letters("St2")), PlayerStates.of(shared, f.a).map { it.glyph },
            "experience has its icon; counters with none keep letters, told apart from each other")
    }

    private fun assertClear(scene: TableScene, width: Float, height: Float, hands: Boolean = true) {
        for (life in scene.items.filter { it.kind == TableItemKind.LIFE }) {
            val chips = life.stateChips
            assertTrue(chips.isNotEmpty(), "${life.id} has chips")
            val round = chips.map { it.bounds } + life.emblemChips
            for ((n, a) in round.withIndex()) for (b in round.drop(n + 1)) assertEquals(null, a.intersection(b), "${life.id}: apart: $a, $b")
            assertTrue(round.all { it.width == it.height && it.width >= EmblemChips.MIN_SIZE }, "round, one size: $round")
            val others = scene.items.filter { hands && it.kind == TableItemKind.HAND || it.kind == TableItemKind.PILE || it.kind == TableItemKind.LIFE }
                .flatMap { it.visible } + life.emblemChips
            for (chip in chips) {
                assertTrue(chip.bounds.x >= 0 && chip.bounds.right <= width && chip.bounds.y >= 0 && chip.bounds.bottom <= height, "on the screen: $chip")
                others.forEach { other -> assertEquals(null, other.intersection(chip.bounds), "${life.id}: ${chip.label} clear of $other") }
            }
        }
    }

    // TRN-072, TRN-132, TRN-126: in portrait the round chips sit right of the piles, before the emblems, clear of the hands, on a narrow screen too
    @Test fun portraitChipsKeepClear() {
        val play = withEmblems(f.initial)
        for (width in listOf(412f, 360f)) assertClear(scene(board(play) { playerStates() }, width = width), width, 892f)
        // TRN-069: with a dungeon, the fourth pile's room still holds them
        assertClear(scene(board(play) { playerStates(); dungeon() }, width = 360f), 360f, 892f)
    }

    // TRN-072, TRN-132, TRN-053, TRN-126, TRN-128, TRN-069 (owner gallery review 2026-11-09, gallery 157): on any width, a dungeon's fourth pile or not, each
    // player's chips, emblems and room stay in their own row, clear of the hands and of the piles as drawn: what doesn't fit folds
    // into "+N", which stands for the rest
    @Test fun chipsStayInTheirRowOnAnyWidth() {
        val play = withEmblems(f.initial)
        for (width in listOf(412f, 360f, 320f, 300f, 280f, 240f)) for (withDungeon in listOf(false, true)) {
            val all = scene(board(play) { playerStates(); if (withDungeon) dungeon() }, width = width)
            assertClear(all, width, 892f)
            for (life in all.items.filter { it.kind == TableItemKind.LIFE }) {
                val row = all.viewports.single { it.id == "dock/${life.owner}" }.bounds.let { TableBounds(0f, it.y, width, it.height) }
                val where = "$width, dungeon $withDungeon, ${life.id}"
                val parts = life.stateChips.map { it.bounds } + life.emblemChips + listOfNotNull(life.chipsArea)
                parts.forEach { assertEquals(it, it.intersection(row), "$where: $it in the row $row") }
                val room = if (withDungeon && life.owner == f.b) 1 else 0
                assertEquals(PlayerStates.of(board { playerStates() }.engine!!.state, life.owner!!).size + room,
                    life.stateChips.count { it.chip != null } + life.stateChips.sumOf { it.hidden.size }, "$where: all of them, shown or under +N")
            }
        }
    }

    // TRN-072, TRN-069, TRN-053, TRN-126 (owner gallery review 2026-11-10, gallery 157): on the 320 dp phone, where the opponent's fourth
    // pile leaves the least room, your room, states and emblems are round chips over two lines, all of them shown. ZON-125, TRN-126
    // (owner playtest 2026-11-29): the opponent's chips get only what their piles and hand's fan leave, at least one chip's room:
    // their states fold into "+N" there, every one of them shown or under it, clear of their three piles and their fan
    @Test fun roundChipsFitTwoLinesWhereTheDungeonLeavesTheLeastRoom() {
        val all = scene(board(withEmblems(f.initial)) { playerStates(); dungeon() }, width = 320f)
        val opponent = all.items.single { it.id == "life/${f.b}" }
        assertEquals(listOf("Room: Hall of Moths", "Initiative", "City's blessing", "Ring 4/4", "Energy 5"),
            opponent.stateChips.flatMap { placed -> placed.chip?.let { listOf(it.label) } ?: placed.hidden.map { it.label } }, "all shown or under +N")
        assertTrue(opponent.stateChips.isNotEmpty(), "at least one chip shown")
        val fan = all.items.single { it.kind == TableItemKind.HAND && it.handFan && it.owner == f.b }
        for (chip in opponent.stateChips.map { it.bounds } + opponent.emblemChips) assertTrue(chip.x >= fan.bounds.right, "$chip after the fan ${fan.bounds}")
        for (zone in listOf("LIBRARY", "GRAVEYARD", "EXILE")) assertTrue(all.items.single { it.id == f.id("b/$zone") }.bounds.right <= fan.bounds.x,
            "the fan clear of the $zone pile")
        val own = all.items.single { it.id == "life/${f.a}" }
        assertEquals(listOf("Monarch", "Speed 2", "Ring 2/4", "Poison 3"), own.stateChips.map { it.label })
        assertEquals(2, own.emblemChips.size)
    }

    // TRN-072, TRN-132, TRN-053, TRN-128 (owner gallery review 2026-11-10, gallery 157): many states at once on a narrow phone: the round chips shrink,
    // then the states' last chip reads "+N" for those left out, never overlapping; the emblems keep their chips
    @Test fun manyStatesFoldIntoPlusN() {
        val many = board(withEmblems(f.initial)) {
            playerStates()
            player(f.a) { it.copy(statuses = playerStatuses(Designation.Monarch, Designation.Initiative, Designation.CitysBlessing,
                Designation.EnduringStory, speed = 2, ring = 2), counters = listOf(CounterEntry(CounterKind.Poison, 3, 1), CounterEntry(CounterKind.Energy, 5, 2),
                CounterEntry(CounterKind.Named("shield"), 1, 3), CounterEntry(CounterKind.Named("rad"), 4, 4))) }
        }
        val states = PlayerStates.of(many.engine!!.state, f.a)
        assertTrue(states.size >= 9, "$states")
        for ((width, height, landscape) in listOf(Triple(320f, 640f, false), Triple(412f, 892f, false), Triple(892f, 412f, true))) {
            val scene = scene(many, width = width, height = height, landscape = landscape)
            assertClear(scene, width, height)
            val own = scene.items.single { it.id == "life/${f.a}" }
            assertEquals(states.size, own.stateChips.count { it.chip != null } + own.stateChips.sumOf { it.hidden.size }, "$width: all, shown or under +N")
            if (width == 320f) {
                assertTrue(own.stateChips.last().label.startsWith("+"), "folded: ${own.stateChips.map { it.label }}")
                assertEquals(2, own.emblemChips.size, "both emblems keep their chips")
            }
        }
    }

    // TRN-072, TRN-132, TRN-127: in landscape right after the piles in the bar row; what doesn't fit is a "+N" chip that stands for the rest
    @Test fun landscapeChipsKeepClearAndFold() {
        val play = withEmblems(f.initial)
        for ((width, height) in listOf(892f to 412f, 800f to 360f, 640f to 360f)) {
            val scene = scene(board(play) { playerStates() }, width = width, height = height, landscape = true)
            assertClear(scene, width, height)
            for (life in scene.items.filter { it.kind == TableItemKind.LIFE }) {
                val chips = life.stateChips
                assertEquals(PlayerStates.of(board { playerStates() }.engine!!.state, life.owner!!).size,
                    chips.count { it.chip != null } + chips.sumOf { it.hidden.size }, "all of them, shown or under +N: $chips")
                val row = scene.viewports.single { it.id == "dock/${life.owner}" }.bounds
                chips.forEach { assertEquals(it.bounds, it.bounds.intersection(row), "in the row: $it") }
            }
        }
        val narrow = scene(board(play) { playerStates() }, width = 640f, height = 360f, landscape = true)
        assertTrue(narrow.items.single { it.id == "life/${f.a}" }.stateChips.last().label.startsWith("+"), "folded on the narrow screen")
    }

    // TRN-073: the game's day or night sits above the Stack, whoever looks
    @Test fun dayOrNightSitsAboveTheStack() {
        val scene = scene(board { playerStates() })
        val chip = scene.dayNightChip!!
        val stack = scene.stackRegion!!
        assertEquals("Night", chip.label)
        assertTrue(chip.bounds.bottom <= stack.y - 8.5f && chip.bounds.right <= stack.right, "$chip above $stack")
        assertEquals(null, scene(board { }).dayNightChip, "neither day nor night yet")
    }

    private fun render(play: PlayState, table: TableBoard, landscape: Boolean = false, runtime: TableRuntimeHooks = TableRuntimeHooks()) {
        val toolkit = TableToolkitController(f.a, { table }, { true }, { _, _ -> true })
        compose.setContent { MaterialTheme {
            EngineFixtureTable(play, f.a) {
                TableSurface(f.game, table, f.a, landscape, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle, toolkit = toolkit,
                    runtime = runtime)
            }
        } }
        compose.waitForIdle()
    }

    private val shotPlay = withEmblems(f.initial)
    private fun allStates() = board(shotPlay) { playerStates(); dungeon() }

    /** [board] with what Alice's table knows of Bob's cards usable from other zones set to [others] (ZON-136; the engine's side of
     * it, OffZoneCards.playableBy, is tested in automatum's OtherPlayableTest). */
    private fun withOthersPlayable(base: TableBoard, others: List<org.asyncttwiz.automatum.OtherPlayable>): TableBoard {
        val values = base.values!!
        val wire = values.computed.wire()
        val state = base.engine!!.state
        val computed = org.asyncttwiz.automatum.ComputedBoard.restored(org.asyncttwiz.automatum.ComputedBoard.Wire(wire.cards,
            wire.unsupported, wire.manualAbilities, wire.manualCards, wire.exileStates, wire.handRow, wire.computed, wire.withEffects,
            mapOf(f.b to others)), state)
        val view = Engine.view(state)
        return base.copy(values = EngineBoardValues(f.a, computed, EngineProjection.Board(base.board, base.definitions), base.gameId,
            state, view, arcanum.engine.Host.visible(state, PlayerId(f.a), view), EngineWorker.Direct))
    }

    // ZON-136 (owner playtest 2026-11-19, N17): Bob's cards he may use from other zones (one in his graveyard, his library's top card he
    // may play) show as a cyan "▶2" chip in his row of round chips on Alice's table, and a tap on it lists them, the top card only by
    // where it is; Alice's own row has none
    @Test fun theOtherPlayersPlayableCardsAtAGlance() {
        val grave = f.initial.board.cards.first { it.containerId == f.id("b/GRAVEYARD") }
        val table = withOthersPlayable(board { }, listOf(org.asyncttwiz.automatum.OtherPlayable(grave.id, "graveyard"),
            org.asyncttwiz.automatum.OtherPlayable(null, "library")))
        val scene = scene(table)
        val chip = scene.items.single { it.id == "life/${f.b}" }.stateChips.single { it.playable.isNotEmpty() }
        val name = f.initial.definitions.single { it.digest == grave.definition }.definition.faces.single().name
        assertEquals(listOf(name to "Graveyard", "The top card of their library" to "Library"), chip.playable.map { it.name to it.zone })
        assertEquals(listOf(PlayZone.GRAVEYARD, PlayZone.LIBRARY), chip.playable.map { it.pile }, "each with its pile")
        assertEquals(null, chip.playable.last().artwork, "nothing of the hidden card")
        assertEquals("Bob may play 2 cards from other zones", chip.label)
        assertTrue(scene.items.single { it.id == "life/${f.a}" }.stateChips.none { it.playable.isNotEmpty() }, "none on Alice's own row")
        assertEquals(listOf(grave.id, null), chip.playable.map { it.cardId }, "the seen card for Inspect, nothing of the hidden one")
        render(f.initial, table)
        compose.onNode(hasTestTag(OtherPlayableChip.TAG)).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(OtherPlayableChip.LIST_TAG)).assertExists()
        // Owner 2026-11-22: titled "Playable from other zones"
        compose.onNode(hasText("Playable from other zones") and hasAnyAncestor(hasTestTag(OtherPlayableChip.LIST_TAG)), useUnmergedTree = true)
            .assertExists()
        // Owner 2026-11-21 (E9, cards as cards): each a small card, read with its zone's word, the hidden one a card back; owner
        // 2026-11-22: its zone's pile badge in its top-right corner, as on Alice's own hand row cards from other zones (ZON-106),
        // no word
        compose.onNodeWithContentDescription("$name, Graveyard").assertExists()
        compose.onNodeWithContentDescription("The top card of their library, Library").assertExists()
        for ((zone, card) in listOf("graveyard" to name, "library" to "The top card of their library")) {
            val badge = compose.onNodeWithTag("$ZONE_BADGE_TAG/$zone", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val face = compose.onNode(hasContentDescription(card) and hasAnyAncestor(hasTestTag(OtherPlayableChip.LIST_TAG)),
                useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue(badge.top < face.top + 4.dp && badge.bottom < face.top + face.height / 3 &&
                badge.right > face.right - 4.dp && badge.left > face.left + face.width / 3, "$zone's badge in the card's top-right corner: $badge on $face")
        }
        compose.onNode(hasText("Graveyard") and hasAnyAncestor(hasTestTag(OtherPlayableChip.LIST_TAG)), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/states/other-playable.png",
            "Bob may cast a card from his graveyard and play his library's top card: on Alice's table a round chip edged in cyan with " +
                "\"▶2\" sits in his row of round chips; Alice tapped it and its list, titled \"Playable from other zones\", shows them as " +
                "small cards: the graveyard card with the graveyard's tombstone badge in its top-right corner, and the library's top card " +
                "as a card back with the library's book badge in its top-right corner.")
        // Holding the card Alice may see inspects it; the card back doesn't open. STK-220 (faults HY55HQ, EXFKFB): its Inspect has
        // the players' names, no fault
        compose.mainClock.autoAdvance = false
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        val seen = compose.onNode(hasContentDescription(name) and hasAnyAncestor(hasTestTag(OtherPlayableChip.LIST_TAG)), useUnmergedTree = true)
        try {
            seen.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(700)
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithContentDescription("Card inspection content").assertExists()
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
        assertEquals(emptyList(), faults.map { it.key }, "the other zones' Inspect has the players' names")
        seen.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card inspection content").assertDoesNotExist()
    }

    /** Bob with four emblems and two cards he may use from other zones (the ▶ chip, ZON-136), as Alice's table shows them. */
    private fun playableAndEmblems(): Pair<PlayState, TableBoard> {
        val play = f.initial.copy(board = f.initial.board.copy(engineRecords = listOf("Creatures you control get +1/+1.",
            "Spells you cast cost {1} less to cast.", "Your opponents can't gain life.", "You have no maximum hand size.")
            .mapIndexed { n, text -> EngineRecord("emblem:${n + 1}", EngineRecordKind.Emblem, n + 1L, "{}", f.b, text) }))
        val grave = f.initial.board.cards.first { it.containerId == f.id("b/GRAVEYARD") }
        return play to withOthersPlayable(board(play) { }, listOf(org.asyncttwiz.automatum.OtherPlayable(grave.id, "graveyard"),
            org.asyncttwiz.automatum.OtherPlayable(null, "library")))
    }

    /** On [scene], Bob's hand fan lies after his three piles, over none of them, and his round chips after the fan, over neither. */
    private fun assertBobsRowApart(scene: TableScene, where: String) {
        val piles = listOf("LIBRARY", "GRAVEYARD", "EXILE").map { zone -> scene.items.single { it.id == f.id("b/$zone") } }
        val fan = scene.items.single { it.kind == TableItemKind.HAND && it.handFan && it.owner == f.b }
        val dock = scene.viewports.single { it.id == "dock/${f.b}" }
        for (pile in piles) {
            assertTrue(pile.bounds.right <= fan.bounds.x, "$where: Bob's hand fan ${fan.bounds} clear of his ${pile.zone} pile ${pile.bounds}")
            assertTrue(pile.bounds.x >= dock.bounds.x && pile.bounds.right <= dock.bounds.right,
                "$where: his ${pile.zone} pile ${pile.bounds} whole in his row's piles ${dock.bounds}, not scrolled under the fan")
        }
        val chips = scene.items.single { it.id == "life/${f.b}" }.let { life -> life.stateChips.map { it.bounds } + life.emblemChips }
        assertTrue(chips.isNotEmpty(), "$where: his chips shown")
        for (chip in chips) assertTrue(chip.x >= fan.bounds.right, "$where: his chip $chip after his fan ${fan.bounds}")
    }

    // ZON-136, ZON-125, TRN-126, TRN-053 (owner playtest 2026-11-29: the ▶ chip pushed the other player's hand over their exile pile):
    // Bob's ▶ chip takes one of his row's chip places, so fewer of his emblems show (the rest in "+N"), and his hand's fan stays
    // after his piles, clear of them
    @Test fun theOtherPlayersPlayableChipTakesAnEmblemsPlaceNotTheirPiles() {
        val (play, table) = playableAndEmblems()
        assertBobsRowApart(scene(table), "412 dp")
        assertBobsRowApart(scene(table, width = 320f, height = 640f), "320 dp")
        val life = scene(table).items.single { it.id == "life/${f.b}" }
        assertTrue(life.stateChips.any { it.playable.isNotEmpty() }, "the ▶ chip shown: ${life.stateChips.map { it.label }}")
        render(play, table)
        compose.onRoot().captureShot("$SCREENSHOTS/states/other-playable-emblems.png",
            "Bob may play two cards from other zones and has four emblems: on Alice's table his row shows his life square, his three " +
                "piles and his hand's small fan after them, clear of the piles; then his round chips, the cyan \"▶2\" chip taking one of " +
                "their places, so fewer of his emblems show by themselves and a \"+N\" chip holds the rest.")
    }

    // TRN-072, TRN-073, TRN-053, TRN-069: with chips, emblems and a dungeon together
    @Test fun playerChipsPortrait() {
        render(shotPlay, allStates())
        compose.onRoot().captureShot("$SCREENSHOTS/states/player-chips-portrait.png",
            "Portrait table where each player has states, shown as round chips with a letter before their emblems: M, S2, R2 and P3 (Monarch, " +
                "Speed 2, Ring 2/4, Poison 3) for you; a door for the dungeon room, then I, C, R4 and E5 (Initiative, City's blessing, Ring 4/4, " +
                "Energy 5) for the opponent. A moon chip for Night sits above the Stack.")
    }

    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun playerChipsLandscape() {
        render(shotPlay, allStates(), landscape = true)
        compose.onRoot().captureShot("$SCREENSHOTS/states/player-chips-landscape.png",
            "Landscape table with the same states: each player's round chips in one line after their piles in their bar row, the opponent's " +
                "starting with the door of their dungeon room, the emblems last; the moon chip for Night sits above the Stack.")
    }

    // LOB-136, LOB-166, TRN-072, TRN-132 (owner gallery review 2026-11-09): on a narrow phone too the other player's chips stay in their row (they
    // used to lie under the life square): the bubble under the square lies clear of them; a tap on it reads it, holding opens the chat
    @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @Test fun aChatBubbleLiesClearOfStateChipsOnANarrowPhone() {
        var read: String? = null
        var opened: String? = null
        render(shotPlay, allStates(), runtime = TableRuntimeHooks(chatBubbles = TableChatBubbles(
            IncomingChatBubble("m1", "Thinking… give me a moment, I have a lot of triggers to order here", 1, 1), null, true, "Bob",
            read = { read = it }, open = { opened = it }, sentShown = {})))
        val bubble = compose.onNode(hasTestTag("chat-bubble"))
        val at = bubble.fetchSemanticsNode().boundsInRoot
        assertTrue(compose.onAllNodes(hasTestTag(STATE_CHIP_TAG)).fetchSemanticsNodes().none { it.boundsInRoot.overlaps(at) }, "clear of the chips: $at")
        compose.onRoot().captureShot("$SCREENSHOTS/states/bubble-clear-of-chips.png",
            "A narrow 320 dp phone with Bob's unread message: its bubble lies right under his life square, over the top of his battlefield, " +
                "while his round chips (room, states and emblem) stay above it in his row right of his piles and his hand's fan.")
        bubble.performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals("m1", opened, "holding it opens the chat, no chip's explanation")
        bubble.performClick()
        assertEquals("m1", read, "a tap reads it")
    }

    @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @Test fun playerChipsNarrowScreen() {
        render(shotPlay, allStates())
        compose.onRoot().captureShot("$SCREENSHOTS/states/player-chips-narrow.png",
            "A narrow 320 dp phone with the same states, emblems and a dungeon: each player's room, states and emblems are round chips of one size, " +
                "over two lines right of their piles (which scroll under them), none overlapping and all shown, clear of the hands.")
    }

    // TRN-072, TRN-133, TRN-129, TBL-132 (owner 2026-11-21, E7: "like emblems"): holding a chip inspects that player's states and
    // emblems together until the finger lifts, one dark panel each: the state's icon, name, the words that say more and its
    // explanation; a tap does nothing
    @Test fun holdingAChipInspectsTheStatesAndEmblems() {
        render(shotPlay, allStates())
        compose.mainClock.autoAdvance = false
        val chip = compose.onAllNodesWithTag(STATE_CHIP_TAG).filter(hasContentDescription("Monarch")).onFirst()
        val text = RulesGlossary.state("monarch")!!.text
        compose.onNodeWithText(text).assertDoesNotExist()
        chip.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription("Card inspection content").assertExists()
        compose.onNodeWithText(text).assertExists()
        for (state in listOf("Monarch", "Speed, Speed 2", "The Ring, Ring 2/4", "Poison, Poison 3"))
            compose.onNodeWithContentDescription("Player state: $state").assertExists()
        compose.onNodeWithText(RulesGlossary.state("speed")!!.text).assertExists()
        for (emblem in listOf("Creatures you control get +1/+1.", "Spells you cast cost {1} less to cast."))
            compose.onAllNodesWithContentDescription("Emblem: $emblem").assertCountEquals(2) // its chip and its panel
        compose.onNodeWithContentDescription("Player state: Initiative").assertDoesNotExist() // nothing of Bob's
        captureShot("$SCREENSHOTS/states/player-chip-explained.png",
            "Holding your round crown chip (Monarch): Inspect shows your states and emblems together over the dimmed screen, one dark " +
                "panel each outlined in green: Monarch, Speed 2, Ring 2/4 and Poison 3, each with its icon large, its name, its words and " +
                "what it means, then your two emblems, until the finger lifts.")
        chip.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText(text).assertDoesNotExist()
        compose.onNodeWithContentDescription("Card inspection content").assertDoesNotExist()
    }

    /** Alice's creatures with states and a restriction, for the pictures. */
    private fun stated() = board {
        mark(sentinel) { it.copy(marks = listOf(ObjectMark.RingBearer)) }
        mark(river) { it.copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Goaded(listOf(PlayerId(f.b)))), marks = listOf(ObjectMark.Monstrous)) }
        mark(blocker) { it.copy(marks = listOf(ObjectMark.Suspected)) }
        player(f.a) { it.copy(statuses = playerStatuses(ring = 2)) }
        setup.effects[EffectId("E1")] = EffectObject(EffectId("E1"), listOf(Mechanic.DoesntUntap), affects = null, locked = listOf(id(sentinel)),
            source = id(blocker), controller = PlayerId(f.b), timestamp = 900, createdTurn = 1, duration = Duration.UntilYourNextTurn)
    }

    /** Alice's Sentinel face down and tapped with two +1/+1 counters, Bob's Guide giving it +1/+0 until end of turn and keeping it
     * from untapping, on [viewer]'s table. */
    private fun faceDownSentinel(viewer: String): TableBoard {
        val counters = listOf(CounterEntry(CounterKind.PowerToughness(1, 1), 2, 1))
        val play = f.initial.copy(board = f.initial.board.copy(cards = f.initial.board.cards.map {
            if (it.id == sentinel.id) it.copy(covered = true, explicitlyCovered = true, tapped = true,
                typedCounters = listOf(org.asyncttwiz.protocol.TypedCounter("+1/+1", 2, 1))) else it }))
        return board(play, viewer) {
            mark(sentinel) { it.copy(faceDown = true, tapped = true, counters = counters) }
            setup.effects[EffectId("E1")] = EffectObject(EffectId("E1"),
                listOf(Mechanic.ModifyPowerToughness(arcanum.api.Value.Fixed(1), arcanum.api.Value.Fixed(0))),
                affects = null, locked = listOf(id(sentinel)), source = id(blocker), controller = PlayerId(f.b), timestamp = 900, createdTurn = 1,
                duration = Duration.EndOfTurn)
            setup.effects[EffectId("E2")] = EffectObject(EffectId("E2"), listOf(Mechanic.DoesntUntap), affects = null, locked = listOf(id(sentinel)),
                source = id(blocker), controller = PlayerId(f.b), timestamp = 901, createdTurn = 1, duration = Duration.UntilYourNextTurn)
        }
    }

    // TBL-029, TBL-231 (owner playtest 2026-11-20: face-down cards don't show their public modifiers): a face-down permanent hides only its
    // face: both players' tables show its counters, its P/T as changed (2/2 face down, two +1/+1 counters, +1/+0: 5/4), that it is
    // tapped and changed by effects (it doesn't untap), and Inspect lists its counters and effects for both; nothing names it to Bob
    @Test fun aFaceDownPermanentShowsWhatIsPublic() {
        for (viewer in listOf(f.a, f.b)) {
            val table = faceDownSentinel(viewer)
            val card = table.board.cards.single { it.id == sentinel.id }
            val item = scene(table, viewer).items.single { it.sourceId == sentinel.id && it.zone == PlayZone.BATTLEFIELD && it.viewport != "combat" }
            assertTrue(item.covered, "its face hidden on the table")
            assertEquals("5/4", item.corner, "the P/T as changed for $viewer")
            assertTrue(item.tapped, "tapped for $viewer")
            assertEquals(listOf("+1/+1" to 2), item.counterBubbles.map { it.name to it.count }, "its counters for $viewer")
            assertTrue(item.effectsMarker, "changed by effects for $viewer")
            val groups = gameInspectGroups(table, viewer, ManualInspection(f.game.id, f.initial.id, sentinel.id,
                org.asyncttwiz.protocol.ManualDisclosure.permittedFaces(table.board, table.definitions, card, viewer, inspecting = true).map { it.faceId }), card, names)
            val lines = groups.first().changes.map { it.text }
            assertTrue(lines.any { "+1/+1 counter" in it }, "Inspect lists its counters for $viewer: $lines")
            assertTrue(lines.any { "+1/+0" in it } && lines.any { "untap" in it }, "Inspect lists its effects for $viewer: $lines")
            if (viewer == f.b) {
                assertTrue(groups.first().tiles.all { it is InspectTile.Covered }, "Bob sees no face")
                assertTrue((lines + item.label + groups.first().changes.mapNotNull { it.source }).none { "Sentinel" in it },
                    "nothing names it to Bob: $lines ${item.label}")
            }
        }
    }

    // TBL-231 (owner playtest 2026-11-20): what Bob sees holding Alice's face-down permanent: its back, and under it its counters and
    // the effects on it
    @Test fun faceDownInspect() {
        val table = faceDownSentinel(f.b)
        val card = table.board.cards.single { it.id == sentinel.id }
        val groups = gameInspectGroups(table, f.b, ManualInspection(f.game.id, f.initial.id, sentinel.id, emptyList()), card, names)
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } }
        compose.waitForIdle()
        compose.onNodeWithText("+1/+1 counter ×2").assertExists()
        captureShot("$SCREENSHOTS/states/face-down-inspect.png",
            "Bob holds Alice's face-down creature, tapped with two +1/+1 counters and pumped by his Lantern Guide: Inspect shows only its " +
                "back, and under it its counters and the effects on it (+1/+0 until end of turn, doesn't untap until his next turn).")
    }

    // TBL-133: the state's word on the card's chip on the table
    @Test fun cardStateChips() {
        render(f.initial, stated())
        compose.onRoot().captureShot("$SCREENSHOTS/states/card-state-chips.png",
            "Portrait table where your Meadow Sentinel is your Ring-bearer, your River Adept is goaded and monstrous, and the opponent's Lantern Guide is " +
                "suspected: each chip under the title starts with the state's word, a little smaller where the word is long for the card; the Sentinel, " +
                "which an effect keeps from untapping, also has a small violet sparkle in its top-left corner.")
    }

    // TBL-136 (owner, 2026-11-12): a card an effect applies to (the Sentinel doesn't untap) carries a violet sparkle in its top-left
    // corner and reads "changed by effects"; one with only states and no effect or can't line (the goaded, monstrous River Adept) none
    @Test fun effectsMarker() {
        val table = stated()
        val home = scene(table)
        fun item(card: PlayCard, scene: TableScene = home) = scene.items.single { it.sourceId == card.id && it.zone == PlayZone.BATTLEFIELD && it.viewport != "combat" }
        assertTrue(item(sentinel).effectsMarker && item(sentinel).label.contains(", changed by effects"), item(sentinel).label)
        assertTrue(!item(river).effectsMarker, "${changes(table, river)}")
        // The suspected Lantern Guide's "Can't block" is a can't line Inspect lists (TBL-134): it carries the sparkle too
        assertTrue(item(blocker).effectsMarker, "${changes(table, blocker)}")
        val port = assertNotNull(home.world).viewport.center
        val at = item(sentinel).bounds.center
        val toolkit = TableToolkitController(f.a, { table }, { true }, { _, _ -> true })
        toolkit.layoutState.value = TableLayoutState(TableCamera(at.x - port.x, at.y - port.y, zoom = 3f))
        compose.setContent { MaterialTheme {
            EngineFixtureTable(f.initial, f.a) {
                TableSurface(f.game, table, f.a, false, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle, toolkit = toolkit)
            }
        } }
        compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/states/effects-marker.png",
            "Zoomed in on your Meadow Sentinel, which an effect of the opponent's keeps from untapping: a small violet sparkle sits in its " +
                "top-left corner (Inspect lists the effect); your River Adept beside it has only states (goaded, monstrous) and no sparkle.")
    }

    // TBL-133, TBL-134: Inspect lists the states and what effects tell it, with the change lines
    @Test fun cardStateInspect() {
        val table = stated()
        val groups = gameInspectGroups(table, f.a, ManualInspection(f.game.id, f.initial.id, sentinel.id, listOf(sentinel.faceId)), sentinel, names)
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0)) } } }
        compose.waitForIdle()
        assertEquals(listOf("Ring-bearer: legendary, can't be blocked by creatures with greater power; when it attacks, you draw a card, then discard a card",
            "Doesn't untap until Bob's next turn"), groups.first().changes.map { it.text }.take(2))
        captureShot("$SCREENSHOTS/states/card-state-inspect.png",
            "Holding your Ring-bearer: under the card the panel lists what it is (what a Ring-bearer gets at the Ring's level 2) and that it doesn't " +
                "untap until Bob's next turn.")
    }

    // TBL-132, TBL-195: pinned, a state's line explains the state on a tap, with its source
    @Test fun pinnedAStatesLineExplainsIt() {
        val groups = listOf(InspectGroup("card", emptyList(), listOf(InspectChange("Goaded by Bob: attacks each combat if able, and not Bob if it can"),
            InspectChange("Ring-bearer: legendary, can't be blocked by creatures with greater power", "The Ring"))))
        val swipe = InspectSwipe()
        compose.setContent { MaterialTheme { NoRipples { InspectContent(groups, ScrollState(0), swipe) } } }
        compose.runOnIdle { swipe.moved(-200f, 0f); assertTrue(swipe.released()) }
        compose.waitForIdle()
        compose.onNodeWithText("Ring-bearer: legendary, can't be blocked by creatures with greater power").performClick()
        compose.onNodeWithText("From The Ring").assertExists()
        compose.onNodeWithText(RulesGlossary.state("ring-bearer")!!.text).assertExists()
    }

    // ZON-094: a plotted card in exile says so on its chip and in Inspect; a card without one stays as it was
    @Test fun aStateInExile() {
        val exile = f.id("a/EXILE")
        val play = f.initial.copy(board = f.initial.board.copy(
            cards = f.initial.board.cards.map { if (it.id == sentinel.id) it.copy(containerId = exile) else it },
            containers = f.initial.board.containers.map { when {
                it.id == exile -> it.copy(cards = it.cards + sentinel.id)
                sentinel.id in it.cards -> it.copy(cards = it.cards - sentinel.id)
                else -> it
            } }))
        val card = play.board.cards.first { it.id == sentinel.id }
        val table = board(play) { mark(card) { it.copy(marks = listOf(ObjectMark.Plotted)) } }
        assertEquals(listOf("Plotted"), table.values!!.computed.exileStates[card.id])
        assertEquals("Plotted", changes(table, card).first().text)
        assertEquals(emptyMap(), board(play) { }.values!!.computed.exileStates)
    }
}
