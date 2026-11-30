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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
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
 * TBL-245, TBL-246, TBL-247, TBL-248, TBL-239 (owner, 2026-11-29, 2026-11-30): card faces show their colours as a faint tint,
 * their mana cost as symbols in the name row of hand and panel cards (with a switch, off by default, and a size), and their type
 * icons and P/T on every small card. Boards made by hand of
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

    /** [viewer]'s table of [play] as the app draws it: portrait, [landscape] or ([desktop]) the desktop layout's. Drawn once per
     * test; a later call only lets it settle (the cards and their symbols follow the Settings as they change). */
    private fun render(play: PlayState, viewer: String = a, landscape: Boolean = false, desktop: Boolean = false,
        toolkit: TableToolkitController = TableToolkitController(viewer, { engineTableBoard(play, viewer) }, { true }, { _, _ -> true })) {
        if (drawn) { compose.waitForIdle(); return }
        drawn = true
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    EngineFixtureTable(play, viewer) {
                        val board = engineTableBoard(play, viewer)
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

    private var drawn = false

    /** [viewer]'s hand row items of [play] with [appearance]. */
    private fun handRow(play: PlayState, appearance: CardAppearance = CardAppearance(), viewer: String = a): List<TableItem> {
        val board = engineTableBoard(play, viewer)
        val scene = TablePresentation.scene(game, board, viewer, 412f, 892f, false, appearance = appearance,
            computed = assertNotNull(board.values).computed)
        return scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.HAND && it.owner == viewer && !it.projection }
    }
    private fun List<TableItem>.named(name: String) = single { it.label.startsWith("$name, ") }

    /** The [layout]'s "Show mana costs" on (TBL-247) at "Mana symbol size" [size] (TBL-248) while [block] runs. */
    private fun withManaCosts(layout: AppLayout = AppLayout.Phone, size: ManaSymbolSize = ManaSymbolSize.Medium, block: () -> Unit) {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, layout)
        preferences.manaCosts(true)
        preferences.manaSymbolSize(size)
        try { block() } finally { preferences.manaCosts(false); preferences.manaSymbolSize(ManaSymbolSize.Medium) }
    }

    /** TBL-248: the [layout]'s "Mana symbol size" [size] from now on. */
    private fun symbolSize(size: ManaSymbolSize, layout: AppLayout = AppLayout.Phone) =
        CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, layout).manaSymbolSize(size)

    // TBL-245: the tint rule as the table shows it: mono, gold, hybrid, colourless, the lands' kinds; a hand card's mana cost
    @Test fun eachCardTakesItsTint() {
        val items = handRow(handBoard, CardAppearance(manaCosts = true))
        assertEquals(FrameTint.Mono('G'), items.named("Grove Stalker").tint)
        assertEquals(FrameTint.Gold, items.named("Tidecaller Pact").tint)
        assertEquals(FrameTint.Pair('R', 'W'), items.named("Cinderhorn Mediator").tint)
        assertEquals(FrameTint.Colorless, items.named("Hollow Lantern").tint)
        assertEquals(FrameTint.Pair('G', 'U'), items.named("Tidegrove Ford").tint)
        assertEquals("{X}{R}", items.named("Blazing Torrent").manaCost)
        assertNull(items.named("Tidegrove Ford").manaCost, "a land has no mana cost")
        val board = engineTableBoard(tintBoard, a)
        val field = TablePresentation.scene(game, board, a, 412f, 892f, false, appearance = CardAppearance(manaCosts = true),
            computed = assertNotNull(board.values).computed).items
            .filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.BATTLEFIELD && it.owner == a && !it.projection }
        assertEquals(FrameTint.Mono('G'), field.first { it.label.startsWith("Forest, ") }.tint)
        assertEquals(FrameTint.Gold, field.named("Prism Hollow").tint)
        assertEquals(FrameTint.Colorless, field.named("Dustwind Flats").tint)
        assertTrue(field.all { it.manaCost == null }, "no mana cost on the battlefield")
        // Bob's hidden hand shows nothing of its cards
        assertTrue(handRow(handBoard, viewer = b).none { it.owner == a })
    }

    // TBL-247 (owner, 2026-11-30: "default off"): by default no hand card shows its mana cost; its tint, types and P/T stay
    @Test fun theManaCostsAreOffByDefault() {
        assertEquals(false, CardAppearance().manaCosts)
        assertEquals(false, DesktopCardAppearance.manaCosts)
        val off = handRow(handBoard)
        assertTrue(off.all { it.manaCost == null })
        assertEquals(FrameTint.Mono('G'), off.named("Grove Stalker").tint)
        assertEquals("2/2", off.named("Grove Stalker").corner)
        assertEquals("{1}{G}", handRow(handBoard, CardAppearance(manaCosts = true)).named("Grove Stalker").manaCost)
        render(handBoard)
        compose.onNodeWithContentDescription("Grove Stalker, owner Alice, untapped, Creature, 2/2").assertExists()
        kotlin.test.assertEquals(0, compose.onAllNodes(SemanticsMatcher.keyIsDefined(CardManaCost)).fetchSemanticsNodes().size)
        captureShot("$SCREENSHOTS/hand-faces/mana-costs-off.png",
            "By default (\"Show mana costs\" off), Alice's seven-card hand shows its tints, type icons and P/T, without the mana cost symbols.")
    }

    // TBL-246, TBL-248 (owner, 2026-11-30): with "Show mana costs" on, the mana cost sits at the right end of each card's name row,
    // the name clipped at it; at each "Mana symbol size", portrait
    @Test fun handFacesPortrait() = withManaCosts {
        render(handBoard)
        compose.onNode(SemanticsMatcher.expectValue(CardManaCost, "{2}{W}{U}{B}")).assertExists()
        captureShot("$SCREENSHOTS/hand-faces/portrait-medium.png",
            "Alice's seven-card hand in portrait with \"Show mana costs\" on at the Medium symbol size (the default): each card's mana cost as symbols at the right end of its name row, the name clipped at them, nothing over the art (choice: Medium a little under the name's height; the symbols take at most about half the row).")
        symbolSize(ManaSymbolSize.Small)
        render(handBoard)
        captureShot("$SCREENSHOTS/hand-faces/portrait-small.png",
            "The same hand with the Small mana symbol size: smaller symbols, more of each name (choice: 0.8× Medium).")
        symbolSize(ManaSymbolSize.Large)
        render(handBoard)
        captureShot("$SCREENSHOTS/hand-faces/portrait-large.png",
            "The same hand with the Large mana symbol size: larger symbols, less of each name (choice: 1.25× Medium).")
    }

    // TBL-246, TBL-248: the same in landscape
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun handFacesLandscape() = withManaCosts {
        render(handBoard, landscape = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-medium.png",
            "Alice's hand in landscape with \"Show mana costs\" on at the Medium symbol size: the symbols at the right end of each name row, where the fan's next card covers them on all but the last card.")
        symbolSize(ManaSymbolSize.Small)
        render(handBoard, landscape = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-small.png", "The same landscape hand with the Small mana symbol size.")
        symbolSize(ManaSymbolSize.Large)
        render(handBoard, landscape = true)
        captureShot("$SCREENSHOTS/hand-faces/landscape-large.png", "The same landscape hand with the Large mana symbol size.")
    }

    // TBL-246, TBL-248 (WEB-015): the desktop table's hand with "Hand cards: full picture" off (its default shows printed pictures,
    // unchanged)
    @Test @Config(qualifiers = "w1440dp-h900dp-land-mdpi") fun handFacesOnTheDesktopTable() = withManaCosts(AppLayout.Desktop) {
        CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current, AppLayout.Desktop).fullPicture(hand = true, enabled = false)
        render(handBoard, desktop = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-medium.png",
            "Alice's hand on the desktop table with \"Hand cards: full picture\" off and \"Show mana costs\" on at the Medium symbol size: the symbols at the right end of each name row, sized with the name, where the fan's next card covers them until a card rises.")
        symbolSize(ManaSymbolSize.Small, AppLayout.Desktop)
        render(handBoard, desktop = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-small.png", "The same desktop hand with the Small mana symbol size.")
        symbolSize(ManaSymbolSize.Large, AppLayout.Desktop)
        render(handBoard, desktop = true)
        captureShot("$SCREENSHOTS/hand-faces/desktop-large.png", "The same desktop hand with the Large mana symbol size.")
    }

    // TBL-245: battlefields of every tint
    @Test fun battlefieldTints() {
        render(tintBoard)
        captureShot("$SCREENSHOTS/battlefield/tints.png",
            "Alice's battlefield of green, blue, black, white and red creatures, the gold Sage, the red-to-white hybrid Mediator, a silver artifact and a red planeswalker, with a green Forest, a blue Island, a white Plains, the green-to-blue Tidegrove Ford, the gold any-colour Prism Hollow and the silver colourless Dustwind Flats; Bob's the same kinds, no mana cost on any battlefield card.")
    }

    // TBL-239, TBL-245, TBL-246: a graveyard list's cards show their tints, mana costs (with "Show mana costs" on), type icons and
    // printed P/T or loyalty
    @Test fun aGraveyardListShowsTypesAndPowerAndToughness() = withManaCosts {
        val toolkit = TableToolkitController(a, { engineTableBoard(graveBoard, a) }, { true }, { _, _ -> true })
        render(graveBoard, toolkit = toolkit)
        compose.onNodeWithContentDescription("Alice graveyard, 7 cards").performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val board = engineTableBoard(graveBoard, a)
        val scene = TablePresentation.scene(game, board, a, 412f, 892f, false, toolkit.layoutState.value,
            appearance = CardAppearance(manaCosts = true), computed = assertNotNull(board.values).computed)
        val stalkerRow = scene.items.single { it.label == "Graveyard panel: Grove Stalker" }
        assertEquals(listOf("Creature"), stalkerRow.cardTypes)
        assertEquals("2/2", stalkerRow.corner)
        assertEquals("{1}{G}", stalkerRow.manaCost)
        assertEquals("3", scene.items.single { it.label == "Graveyard panel: Ash Oracle" }.corner, "its printed loyalty")
        captureShot("$SCREENSHOTS/zones/graveyard-types-pt.png",
            "Alice's graveyard list opened by a double tap on her graveyard, \"Show mana costs\" on: each card tinted in its colours with its mana cost symbols at the right end of its name row (the name clipped at them), its type icons and in its corner a creature's printed P/T or the planeswalker's printed loyalty 3.")
    }

    // TBL-239, TBL-245, TBL-246: the cards of a discard panel (Alice's discard to hand size, played on the simulated server) show
    // their tints, mana costs (with "Show mana costs" on), type icons and P/T
    @Test fun aDiscardPanelShowsTypesAndPowerAndToughness() = withManaCosts {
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
            captureShot("$SCREENSHOTS/panels/discard-types-pt.png",
                "Alice's discard to hand size with \"Show mana costs\" on: each card of the Hand area tinted red (her Mountains as red lands), with its mana cost symbol at the right end of its name row (the name clipped at it), its type icon and an Ember Cub's P/T 2/1 on its bottom row.")
        } finally {
            AutomatumBoards.reset()
        }
    }

    // TBL-247, TBL-248: the switch and the symbol size in Settings → Table
    @Test fun theShowManaCostsSwitch() {
        val preferences = CardAppearancePreferences(org.asyncttwiz.appui.AppPlatform.current)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { CardSettings(preferences) } } }
        compose.onNodeWithTag(MANA_COSTS_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(manaSymbolSizeTag(ManaSymbolSize.Large)).performScrollTo()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/settings/show-mana-costs.png",
            "Settings → Table's card settings scrolled to the end after a tap on \"Show mana costs\" (off by default): the switch on and under it \"Mana symbol size\", Small, Medium (chosen, the default) or Large, shown only while the costs show (choice: radio rows as the other choices of Settings).")
    }
}
