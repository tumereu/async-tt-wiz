package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import arcanum.engine.Engine
import arcanum.engine.state.PlayerId
import org.asyncttwiz.automatum.ComputedBoard
import org.asyncttwiz.automatum.FrameTint
import org.asyncttwiz.protocol.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TBL-245, TBL-246, TBL-247, TBL-239 (owner, 2026-11-29): card faces show their colours as a faint tint, their mana cost as
 * symbols on hand and panel cards (with a switch), and their type icons and P/T on every small card. Boards made by hand of
 * invented cards (wording from real oracle templates), with the engine state of the same cards ([EngineFixture]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CardFacesScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    /** The cards' rules parsed from their text, as on a device (the lands' mana abilities among them). */
    @Before fun parsed() {
        listOf("card-appearance", "card-sizes-desktop").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        AutomatumBoards.reset()
        AutomatumBoards.definitionSource = { defs -> defs.associate { s ->
            s.digest to org.asyncttwiz.protocol.game.GameCards.parse(s.definition, arcanum.parser.OracleParser::parseCard).let { p ->
                p.definition?.let { org.asyncttwiz.storage.ParsedCard.Read(it, p.manualAbilities) }
                    ?: org.asyncttwiz.storage.ParsedCard.Unreadable(p.problem.orEmpty())
            }
        } }
    }

    @After fun forget() {
        AutomatumBoards.definitionSource = null
        AutomatumBoards.reset()
        listOf("card-appearance", "card-sizes-desktop").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
    }

    private val a = TableStatesFixture.a
    private val b = TableStatesFixture.b
    private val game = TableStatesFixture.game

    private fun face(name: String, type: String, cost: String = "", text: String = "", pt: String = "", loyalty: String = ""): DefinitionFace {
        val (power, toughness) = if (pt.isEmpty()) "" to "" else pt.substringBefore('/') to pt.substringAfter('/')
        return DefinitionFace(name.lowercase().replace(' ', '-').replace(",", ""), name, typeLine = type, manaCost = cost, rulesText = text,
            power = power, toughness = toughness, loyalty = loyalty, corner = pt.ifEmpty { loyalty }, scryfallId = placeholderPrinting(name))
    }
    private val forest = face("Forest", "Basic Land — Forest")
    private val mountain = face("Mountain", "Basic Land — Mountain")
    private val plains = face("Plains", "Basic Land — Plains")
    private val island = face("Island", "Basic Land — Island")
    private val stalker = face("Grove Stalker", "Creature — Elf Warrior", "{1}{G}", pt = "2/2")
    private val pact = face("Tidecaller Pact", "Instant", "{W}{U}", "Draw two cards.")
    private val mediator = face("Cinderhorn Mediator", "Creature — Minotaur", "{R/W}{R/W}", pt = "2/2")
    private val torrent = face("Blazing Torrent", "Sorcery", "{X}{R}", "Blazing Torrent deals X damage to any target.")
    private val lantern = face("Hollow Lantern", "Artifact", "{3}", "{T}: Add {C}.")
    private val sage = face("Triumvirate Sage", "Creature — Human Wizard", "{2}{W}{U}{B}", pt = "3/4")
    private val ford = face("Tidegrove Ford", "Land", text = "{T}: Add {G} or {U}.")
    private val prism = face("Prism Hollow", "Land", text = "{T}: Add one mana of any color.")
    private val flats = face("Dustwind Flats", "Land", text = "{T}: Add {C}.")
    private val vigil = face("Ashen Vigil", "Creature — Zombie", "{1}{B}", pt = "2/1")
    private val heron = face("Skyward Heron", "Creature — Bird", "{1}{U}", "Flying", "1/2")
    private val acolyte = face("Dawn Acolyte", "Creature — Human Cleric", "{W}", pt = "1/1")
    private val cub = face("Ember Whelp", "Creature — Elemental", "{1}{R}", pt = "2/1")
    private val oracle = face("Ash Oracle", "Legendary Planeswalker — Chandra", "{2}{R}", "[+1]: You gain 1 life.", loyalty = "3")

    /** One card of a test board: [face] in [owner]'s [zone]. */
    private class Put(val owner: String, val zone: PlayZone, val face: DefinitionFace, val tapped: Boolean = false)

    /** A board of [cards] (each library ten Mountains), Alice's precombat main phase of turn 4. */
    private fun board(cards: List<Put>): PlayState {
        fun id(value: String) = TableStatesFixture.id("faces/$value")
        val all = cards + listOf(a, b).flatMap { owner -> List(10) { Put(owner, PlayZone.LIBRARY, mountain) } }
        val definitions = all.map { it.face }.distinctBy { it.name }.associate { f ->
            f.name to CardDefinition(f.name, listOf(f)).let { SubmittedDefinition(DeckJson.digest(it), it) } }
        val containers = listOf(a, b).flatMap { owner -> PlayZone.entries.filter { it != PlayZone.STACK }.map { zone ->
            PlayContainer(id("$owner/$zone"), zone, owner) } } + PlayContainer(id("stack"), PlayZone.STACK)
        val placed = mutableMapOf<String, Int>()
        val playCards = all.mapIndexed { n, put ->
            val container = containers.first { it.accountId == put.owner && it.zone == put.zone }
            val slot = placed.getOrPut(container.id) { 0 }.also { placed[container.id] = it + 1 }
            val battlefield = put.zone == PlayZone.BATTLEFIELD
            PlayCard(id("card/$n"), definitions.getValue(put.face.name).digest, put.owner, container.id, put.face.faceId,
                covered = !battlefield && put.zone != PlayZone.GRAVEYARD, tapped = put.tapped, corner = put.face.corner, timestamp = n + 1L,
                placement = if (battlefield) PlayPlacement(BoardPosition(slot, 0), id("card/$n")) else null)
        }
        return TableStatesFixture.initial.copy(definitions = definitions.values.toList(), board = BoardState(
            listOf(PlayPlayer(a, "20"), PlayPlayer(b, "20")), playCards,
            containers.map { c -> c.copy(cards = playCards.filter { it.containerId == c.id }.map { it.id }) },
            TurnState(a, "4", "PRECOMBAT_MAIN", "MAIN")))
    }

    private fun bf(owner: String, vararg faces: DefinitionFace) = faces.map { Put(owner, PlayZone.BATTLEFIELD, it) }
    private fun hand(owner: String, vararg faces: DefinitionFace) = faces.map { Put(owner, PlayZone.HAND, it) }
    private fun grave(owner: String, vararg faces: DefinitionFace) = faces.map { Put(owner, PlayZone.GRAVEYARD, it) }

    /** TBL-246: Alice's seven-card hand with a mono, a gold, a hybrid, an X, a colourless and a four-symbol cost, and a dual land. */
    private val handBoard by lazy { board(
        bf(a, forest, forest, island, mountain, plains) + hand(a, stalker, pact, mediator, torrent, lantern, sage, ford) +
        bf(b, mountain, mountain, mountain, cub) + hand(b, mountain, cub)) }

    /** TBL-245: battlefields of every tint: each colour, gold, hybrid, colourless, and lands of one, two, any and no colour. */
    private val tintBoard by lazy { board(
        bf(a, forest, island, ford, prism, flats, plains) + bf(a, stalker, heron, vigil, acolyte, cub, mediator, sage, lantern, oracle) +
        hand(a, mountain) +
        bf(b, mountain, mountain, plains, prism) + bf(b, cub, acolyte, mediator, sage, lantern) + hand(b, mountain)) }

    /** TBL-239: Alice's graveyard of a creature, a hybrid creature, an instant, a sorcery, a planeswalker and lands. */
    private val graveBoard by lazy { board(
        bf(a, forest, forest, mountain) + grave(a, stalker, mediator, pact, torrent, oracle, ford, mountain) + hand(a, mountain) +
        bf(b, mountain, mountain) + hand(b, mountain)) }

    /** [board] as the table drew it before TBL-245 and TBL-246 (no tint, no mana cost), for the comparison's "today". */
    private fun today(board: TableBoard): TableBoard {
        val values = assertNotNull(board.values)
        val wire = values.computed.wire()
        fun plain(cards: Map<String, org.asyncttwiz.automatum.ComputedCard>) = cards.mapValues { it.value.copy(frame = null, manaCost = null) }
        val state = assertNotNull(board.engine).state
        val computed = ComputedBoard.restored(ComputedBoard.Wire(plain(wire.cards), wire.unsupported, wire.manualAbilities,
            wire.manualCards, wire.exileStates, wire.handRow, wire.computed, wire.withEffects, wire.othersPlayable,
            plain(wire.offBattlefield)), state)
        val view = Engine.view(state)
        return board.copy(values = EngineBoardValues(a, computed, org.asyncttwiz.automatum.EngineProjection.Board(board.board, board.definitions),
            board.gameId, state, view, arcanum.engine.Host.visible(state, PlayerId(a), view), EngineWorker.Direct))
    }

    /** [viewer]'s table of [play] as the app draws it: portrait, [landscape] or ([desktop]) the desktop layout's; [plain]: as before
     * the tint and mana costs ([today]). Drawn once per test; a later call changes only [plain] (the cards' sizes follow the
     * Settings as they change). */
    private fun render(play: PlayState, viewer: String = a, landscape: Boolean = false, desktop: Boolean = false, plain: Boolean = false,
        toolkit: TableToolkitController = TableToolkitController(viewer, { engineTableBoard(play, viewer) }, { true }, { _, _ -> true })) {
        plainNow = plain
        if (drawn) { compose.waitForIdle(); return }
        drawn = true
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    EngineFixtureTable(play, viewer) {
                        val board = engineTableBoard(play, viewer).let { if (plainNow) today(it) else it }
                        val hooks = TableRuntimeHooks(navigation = {}, chat = {}, history = {}, undo = { true }, controlsConnected = true)
                        if (desktop) CompositionLocalProvider(LocalAppLayout provides AppLayout.Desktop, LocalDesktopFrame provides DesktopFrame(false)) {
                            Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
                                DesktopTopRow(game, board, viewer, toolkit, reviewing = false, navigation = {}, returnCurrent = null,
                                    changes = null, dockOpen = false, toggleDock = {}, chat = null, chatUnread = 0)
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    TableSurface(game, board, viewer, true, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle,
                                        toolkit = toolkit, runtime = hooks)
                                }
                            }
                        } else Box(Modifier.fillMaxSize()) {
                            TableSurface(game, board, viewer, landscape, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle,
                                toolkit = toolkit, runtime = hooks)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private var plainNow by androidx.compose.runtime.mutableStateOf(false)
    private var drawn = false

    /** [viewer]'s hand row items of [play] with [appearance]. */
    private fun handRow(play: PlayState, appearance: CardAppearance = CardAppearance(), viewer: String = a): List<TableItem> {
        val board = engineTableBoard(play, viewer)
        val scene = TablePresentation.scene(game, board, viewer, 412f, 892f, false, appearance = appearance,
            computed = assertNotNull(board.values).computed)
        return scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.HAND && it.owner == viewer && !it.projection }
    }
    private fun List<TableItem>.named(name: String) = single { it.label.startsWith("$name, ") }

    /** The phone layout's Hand card size [size] (TBL-034) while [block] runs. */
    private fun withHandSize(size: Float, block: () -> Unit) {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, AppLayout.Phone)
        preferences.customizeAreas(true)
        preferences.setSize(size, CardArea.HAND)
        try { block() } finally { preferences.customizeAreas(false) }
    }

    // TBL-245: the tint rule as the table shows it: mono, gold, hybrid, colourless, the lands' kinds; a hand card's mana cost
    @Test fun eachCardTakesItsTint() {
        val items = handRow(handBoard)
        assertEquals(FrameTint.Mono('G'), items.named("Grove Stalker").tint)
        assertEquals(FrameTint.Gold, items.named("Tidecaller Pact").tint)
        assertEquals(FrameTint.Pair('R', 'W'), items.named("Cinderhorn Mediator").tint)
        assertEquals(FrameTint.Colorless, items.named("Hollow Lantern").tint)
        assertEquals(FrameTint.Pair('G', 'U'), items.named("Tidegrove Ford").tint)
        assertEquals("{X}{R}", items.named("Blazing Torrent").manaCost)
        assertNull(items.named("Tidegrove Ford").manaCost, "a land has no mana cost")
        val board = engineTableBoard(tintBoard, a)
        val field = TablePresentation.scene(game, board, a, 412f, 892f, false, computed = assertNotNull(board.values).computed).items
            .filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.BATTLEFIELD && it.owner == a && !it.projection }
        assertEquals(FrameTint.Mono('G'), field.first { it.label.startsWith("Forest, ") }.tint)
        assertEquals(FrameTint.Gold, field.named("Prism Hollow").tint)
        assertEquals(FrameTint.Colorless, field.named("Dustwind Flats").tint)
        assertTrue(field.all { it.manaCost == null }, "no mana cost on the battlefield")
        // Bob's hidden hand shows nothing of its cards
        assertTrue(handRow(handBoard, viewer = b).none { it.owner == a })
    }

    // TBL-247: with "Show mana costs" off no hand card shows its mana cost; its tint, types and P/T stay
    @Test fun theSwitchHidesTheManaCosts() {
        val off = handRow(handBoard, CardAppearance(manaCosts = false))
        assertTrue(off.all { it.manaCost == null })
        assertEquals(FrameTint.Mono('G'), off.named("Grove Stalker").tint)
        assertEquals("2/2", off.named("Grove Stalker").corner)
        assertEquals("{1}{G}", handRow(handBoard).named("Grove Stalker").manaCost)
        CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, AppLayout.Phone).manaCosts(false)
        render(handBoard)
        compose.onNodeWithContentDescription("Grove Stalker, owner Alice, untapped, Creature, 2/2").assertExists()
        kotlin.test.assertEquals(0, compose.onAllNodes(SemanticsMatcher.keyIsDefined(CardManaCost)).fetchSemanticsNodes().size)
        captureShot("$SCREENSHOTS/hand-faces/mana-costs-off.png",
            "With \"Show mana costs\" off, Alice's seven-card hand keeps its tints, type icons and P/T, without the mana cost symbols.")
    }

    // TBL-245, TBL-246 (owner, 2026-11-29): the comparison the owner picks from, portrait: today, (a) small symbols on today's
    // card size, (b) the Hand card size 1.15× and 1.3× with the symbols in the same place
    @Test fun handFacesPortrait() {
        render(handBoard, plain = true)
        captureShot("$SCREENSHOTS/hand-faces/portrait-today.png",
            "Today: Alice's seven-card hand in portrait drawn as before, white cards with their type icons and P/T, no colour and no mana cost.")
        render(handBoard)
        compose.onNode(SemanticsMatcher.expectValue(CardManaCost, "{2}{W}{U}{B}")).assertExists()
        captureShot("$SCREENSHOTS/hand-faces/portrait-a.png",
            "(a) The same hand at today's card size: each card faintly tinted in its colours (green, gold, the hybrid's red-to-white, silver, the dual land's green-to-blue) with its mana cost as small symbols over its art's top-right corner (choice: pending the owner's pick).")
        withHandSize(1.15f) {
            render(handBoard)
            captureShot("$SCREENSHOTS/hand-faces/portrait-b115.png",
                "(b) The same hand with the Hand card size at 1.15×: the tints and the mana cost symbols, larger with the cards, at the art's top right (choice: the same place as in (a)).")
        }
        withHandSize(1.3f) {
            render(handBoard)
            captureShot("$SCREENSHOTS/hand-faces/portrait-b130.png",
                "(b) The same hand with the Hand card size at 1.3×: the tints and the mana cost symbols, larger with the cards, at the art's top right (choice: the same place as in (a)).")
        }
    }

    // TBL-245, TBL-246: the same comparison in landscape
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun handFacesLandscape() {
        render(handBoard, landscape = true, plain = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-today.png",
            "Today: Alice's seven-card hand in landscape drawn as before, white cards with no colour and no mana cost.")
        render(handBoard, landscape = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-a.png",
            "(a) The same hand in landscape at today's card size: faint tints and the mana cost as small symbols over each card's art, where the fan's next card covers all but the last card's top-right corner (question for the owner; choice: pending the owner's pick).")
        withHandSize(1.15f) {
            render(handBoard, landscape = true)
            captureShot("$SCREENSHOTS/hand-faces/landscape-b115.png",
                "(b) The same hand in landscape with the Hand card size at 1.15×, tints and mana cost symbols larger with the cards.")
        }
        withHandSize(1.3f) {
            render(handBoard, landscape = true)
            captureShot("$SCREENSHOTS/hand-faces/landscape-b130.png",
                "(b) The same hand in landscape with the Hand card size at 1.3×, tints and mana cost symbols larger with the cards.")
        }
    }

    // TBL-245, TBL-246 (WEB-015): the desktop table's hand with "Hand cards: full picture" off (its default shows printed pictures,
    // unchanged): today and (a)
    @Test @Config(qualifiers = "w1440dp-h900dp-land-mdpi") fun handFacesOnTheDesktopTable() {
        CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, AppLayout.Desktop).fullPicture(hand = true, enabled = false)
        render(handBoard, desktop = true, plain = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-today.png",
            "Today: Alice's hand on the desktop table with \"Hand cards: full picture\" off, white cards with no colour and no mana cost.")
        render(handBoard, desktop = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-a.png",
            "(a) The same desktop hand: faint tints and the mana cost symbols over each card's art, sized with the card's texts, where the fan's next card covers each card's top-right corner until it rises (question for the owner; choice: pending the owner's pick).")
    }

    // TBL-245: battlefields of every tint
    @Test fun battlefieldTints() {
        render(tintBoard)
        captureShot("$SCREENSHOTS/battlefield/tints.png",
            "Alice's battlefield of green, blue, black, white and red creatures, the gold Sage, the red-to-white hybrid Mediator, a silver artifact and a red planeswalker, with a green Forest, a blue Island, a white Plains, the green-to-blue Tidegrove Ford, the gold any-colour Prism Hollow and the silver colourless Dustwind Flats; Bob's the same kinds, no mana cost on any battlefield card.")
    }

    // TBL-239, TBL-245, TBL-246: a graveyard list's cards show their tints, mana costs, type icons and printed P/T or loyalty
    @Test fun aGraveyardListShowsTypesAndPowerAndToughness() = graveyardList("$SCREENSHOTS/zones/graveyard-types-pt.png",
        "Alice's graveyard list opened by a double tap on her graveyard: each card tinted in its colours with its mana cost symbols, its type icons and in its corner a creature's printed P/T or the planeswalker's printed loyalty 3.")

    private fun graveyardList(shot: String, caption: String) {
        val toolkit = TableToolkitController(a, { engineTableBoard(graveBoard, a) }, { true }, { _, _ -> true })
        render(graveBoard, toolkit = toolkit)
        compose.onNodeWithContentDescription("Alice graveyard, 7 cards").performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val board = engineTableBoard(graveBoard, a)
        val scene = TablePresentation.scene(game, board, a, 412f, 892f, false, toolkit.layoutState.value, computed = assertNotNull(board.values).computed)
        val stalkerRow = scene.items.single { it.label == "Graveyard panel: Grove Stalker" }
        assertEquals(listOf("Creature"), stalkerRow.cardTypes)
        assertEquals("2/2", stalkerRow.corner)
        assertEquals("{1}{G}", stalkerRow.manaCost)
        assertEquals("3", scene.items.single { it.label == "Graveyard panel: Ash Oracle" }.corner, "its printed loyalty")
        captureShot(shot, caption)
    }

    // TBL-239, TBL-245, TBL-246: the cards of a discard panel (Alice's discard to hand size, played on the simulated server) show
    // their tints, mana costs, type icons and P/T
    @Test fun aDiscardPanelShowsTypesAndPowerAndToughness() = discardPanel("$SCREENSHOTS/panels/discard-types-pt.png",
        "Alice's discard to hand size: each card of the Hand area tinted red (her Mountains as red lands), with its mana cost symbol over its art, its type icon and an Ember Cub's P/T 2/1 on its bottom row.")

    private fun discardPanel(shot: String, caption: String) {
        val kit = EngineTableKit()
        try {
            kit.toAliceDiscard()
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
            compose.onNodeWithText("Discard · 0").assertExists()
            val inHand = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasContentDescription("Hand area"))
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ember Cub") and inHand and
                SemanticsMatcher.expectValue(ChoiceCardValues, "Creature, 2/1")).onFirst().assertExists()
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Storm Spark") and inHand and
                SemanticsMatcher.expectValue(ChoiceCardValues, "Instant") and SemanticsMatcher.expectValue(CardManaCost, "{R}")).onFirst().assertExists()
            captureShot(shot, caption)
        } finally {
            AutomatumBoards.reset()
        }
    }

    /** TBL-246 variant (c), the owner's prototype (2026-11-30): the [layout]'s Hand card size 1.3× and the mana costs in the name
     * row while [block] runs. */
    private fun withVariantC(layout: AppLayout = AppLayout.Phone, block: () -> Unit) {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, layout)
        preferences.customizeAreas(true)
        preferences.setSize(1.3f, CardArea.HAND)
        preferences.manaCostsInTitle(true)
        try { block() } finally { preferences.manaCostsInTitle(false); preferences.customizeAreas(false) }
    }

    // TBL-246 variant (c) (owner gallery review 2026-11-30: "mana cost on title bar, taking space from the name"): the setting is
    // read, off by default, and leaves which cards show a mana cost as it was
    @Test fun variantCIsOffByDefaultAndKeepsWhichCardsShowCosts() {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current)
        assertEquals(false, preferences.read().manaCostsInTitle)
        withVariantC {
            assertTrue(preferences.read().manaCostsInTitle)
            val items = handRow(handBoard, preferences.read())
            assertEquals("{2}{W}{U}{B}", items.named("Triumvirate Sage").manaCost)
            assertNull(items.named("Tidegrove Ford").manaCost, "a land has no mana cost")
            assertTrue(handRow(handBoard, preferences.read().copy(manaCosts = false)).all { it.manaCost == null },
                "\"Show mana costs\" off still hides them (TBL-247)")
        }
        assertEquals(false, preferences.read().manaCostsInTitle)
        // The symbols' row: as wide as its symbols, shrinking them where the room is short
        assertEquals(5f * 2 + .4f, manaPipsWidth("{1}{G}", room = 100f, pip = 5f), .001f)
        assertEquals(10f, manaPipsWidth("{2}{W}{U}{B}", room = 10f, pip = 5f), .001f)
        assertEquals(0f, manaPipsWidth("", room = 10f, pip = 5f))
    }

    // TBL-246 variant (c): the owner's prototype in portrait, landscape and on the desktop table (beside (a) and (b))
    @Test fun handFacesVariantCPortrait() = withVariantC {
        render(handBoard)
        compose.onNode(SemanticsMatcher.expectValue(CardManaCost, "{2}{W}{U}{B}")).assertExists()
        captureShot("$SCREENSHOTS/hand-faces/portrait-c.png",
            "(c) The same hand with the Hand card size at 1.3× and each card's mana cost as symbols at the right end of its name row, the name shortened with an ellipsis before them, nothing over the art; the same faint tints (choice: the symbols a little under the name's height, taking at most about half the row).")
    }

    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun handFacesVariantCLandscape() = withVariantC {
        render(handBoard, landscape = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-c.png",
            "(c) The same hand in landscape with the Hand card size at 1.3× and the mana cost symbols at the right end of each name row, where the fan's next card covers them on all but the last card (choice: the symbols a little under the name's height, taking at most about half the row).")
    }

    @Test @Config(qualifiers = "w1440dp-h900dp-land-mdpi") fun handFacesVariantCOnTheDesktopTable() = withVariantC(AppLayout.Desktop) {
        CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, AppLayout.Desktop).fullPicture(hand = true, enabled = false)
        render(handBoard, desktop = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-c.png",
            "(c) The same desktop hand (\"Hand cards: full picture\" off) with the Hand card size at 1.3× and the mana cost symbols at the right end of each name row, sized with the name, where the fan's next card covers them until a card rises (choice: the symbols a little under the name's height, taking at most about half the row).")
    }

    // TBL-246 variant (c) on the other small cards: the battlefield (no mana costs there, as in (a)), a graveyard list, a discard panel
    @Test fun battlefieldVariantC() = withVariantC {
        render(tintBoard)
        captureShot("$SCREENSHOTS/battlefield/tints-c.png",
            "(c) The battlefields of every tint with variant (c) on: battlefield cards unchanged, their faint tints and no mana cost (as in (a), TBL-246), the hand's cards 1.3× (question for the owner: should battlefield cards also show their mana cost in the name row).")
    }

    @Test fun aGraveyardListVariantC() = withVariantC {
        graveyardList("$SCREENSHOTS/zones/graveyard-c.png",
            "(c) Alice's graveyard list opened by a double tap on her graveyard: each card tinted, its mana cost symbols at the right end of its name row, the name shortened before them, its type icons and P/T or loyalty on its bottom row, nothing over the art.")
    }

    @Test fun aDiscardPanelVariantC() = withVariantC {
        discardPanel("$SCREENSHOTS/panels/discard-c.png",
            "(c) Alice's discard to hand size: each card of the Hand area tinted, its mana cost symbol at the right end of its name row, the name shortened before it, its type icon and P/T on its bottom row, nothing over the art.")
    }

    // TBL-247: the switch in Settings → Table
    @Test fun theShowManaCostsSwitch() {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { CardSettings(preferences) } } }
        compose.onNodeWithTag(MANA_COSTS_TAG).performScrollTo()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/settings/show-mana-costs.png",
            "Settings → Table's card settings scrolled to the end: \"Show mana costs\" under the two full picture switches, on by default.")
    }
}
