package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.asyncttwiz.appui.AppPlatform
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
import kotlin.test.assertTrue

/**
 * CMB-103 to CMB-106 (owner, 2026-12-14): the "Keyword badges" and "Badge style" settings: with Always every creature on both
 * battlefields shows its keyword badges at all times, as words or as icons. Boards made by hand of invented creatures (each
 * keyword's reminder-free oracle wording), with the engine state of the same cards ([EngineFixture]), outside any combat.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class KeywordBadgesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    /** The cards' rules parsed from their text, as on a device (the test boards' engine state otherwise has printed values only). */
    @Before fun parsed() {
        AutomatumBoards.reset()
        AutomatumBoards.definitionSource = { defs -> defs.associate { s ->
            s.digest to org.asyncttwiz.protocol.game.GameCards.parse(s.definition, arcanum.parser.OracleParser::parseCard).let { p ->
                p.definition?.let { org.asyncttwiz.storage.ParsedCard.Read(it, p.manualAbilities) }
                    ?: org.asyncttwiz.storage.ParsedCard.Unreadable(p.problem.orEmpty())
            }
        } }
        settings(AppLayout.Phone).keywordBadges(KeywordBadgeShowing.DEFAULT)
        settings(AppLayout.Phone).badgeStyle(BadgeStyle.DEFAULT)
    }

    @After fun forget() {
        AutomatumBoards.definitionSource = null
        AutomatumBoards.reset()
        for (layout in listOf(AppLayout.Phone, AppLayout.Desktop)) {
            settings(layout).keywordBadges(KeywordBadgeShowing.DEFAULT)
            settings(layout).badgeStyle(BadgeStyle.DEFAULT)
        }
    }

    private fun settings(layout: AppLayout) = CardAppearancePreferences(AppPlatform.current, layout)

    private val a = TableStatesFixture.a
    private val b = TableStatesFixture.b
    private val game = TableStatesFixture.game

    private fun face(name: String, type: String, cost: String = "", text: String = "", pt: String = ""): DefinitionFace {
        val (power, toughness) = if (pt.isEmpty()) "" to "" else pt.substringBefore('/') to pt.substringAfter('/')
        return DefinitionFace(name.lowercase().replace(' ', '-'), name, typeLine = type, manaCost = cost, rulesText = text,
            power = power, toughness = toughness, corner = pt, scryfallId = placeholderPrinting(name))
    }
    private fun creature(name: String, text: String, pt: String = "2/2") = face(name, "Creature — Soldier", "{0}", text, pt)
    private val forest = face("Forest", "Basic Land — Forest")
    private val mountain = face("Mountain", "Basic Land — Mountain")

    /** CMB-103: one creature for each keyword with a badge, in the badges' order. */
    private val single = listOf(
        creature("Gale Kestrel", "Flying"), creature("Thicket Spider", "Reach"), creature("Grim Marauder", "Menace"),
        creature("Stampede Rhino", "Trample"), creature("Duel Fencer", "First strike"), creature("Twinblade Adept", "Double strike"),
        creature("Venom Adder", "Deathtouch"), creature("Dawn Acolyte", "Lifelink"), creature("Watchful Sentinel", "Vigilance"),
        creature("Ember Courier", "Haste"), creature("Veiled Wisp", "Hexproof"), creature("Glasswing Sentry", "Ward {2}"),
        creature("Adamant Golem", "Indestructible"), creature("Rampart Wall", "Defender", "0/4"))

    private val skyRaider = creature("Sky Raider", "Flying\nHaste\nLifelink", "3/2")
    private val thornBrute = creature("Thorn Brute", "Reach\nTrample", "4/4")
    private val bladeMaster = creature("Blade Master", "Double strike\nMenace\nVigilance", "2/3")
    private val gladeWarden = creature("Glade Warden", "Vigilance\nWard {1}", "1/3")
    private val ashenSpecter = creature("Ashen Specter", "Flying\nDeathtouch\nHexproof", "1/1")
    private val ironWall = creature("Iron Wall", "Defender\nReach\nIndestructible", "0/6")
    private val cub = creature("Ember Cub", "", "2/1")
    private val lantern = face("Copper Lantern", "Artifact", "{1}")

    /** One card of a test board: [face] in [owner]'s [zone]. */
    private class Put(val owner: String, val zone: PlayZone, val face: DefinitionFace, val tapped: Boolean = false)

    /** A board of [cards] (each library ten Mountains), Alice's precombat main phase of turn 4. */
    private fun board(cards: List<Put>): PlayState {
        fun id(value: String) = TableStatesFixture.id("keyword-badges/$value")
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
                covered = !battlefield, tapped = put.tapped, corner = put.face.corner, timestamp = n + 1L,
                placement = if (battlefield) PlayPlacement(BoardPosition(slot, 0), id("card/$n")) else null)
        }
        return TableStatesFixture.initial.copy(definitions = definitions.values.toList(), board = BoardState(
            listOf(PlayPlayer(a, "20"), PlayPlayer(b, "20")), playCards,
            containers.map { c -> c.copy(cards = playCards.filter { it.containerId == c.id }.map { it.id }) },
            TurnState(a, "4", "PRECOMBAT_MAIN", "MAIN")))
    }

    private fun bf(owner: String, face: DefinitionFace, count: Int = 1, tapped: Boolean = false) =
        List(count) { Put(owner, PlayZone.BATTLEFIELD, face, tapped) }

    /** CMB-106: every keyword's creature, the first seven on Bob's battlefield and the others on Alice's. */
    private val iconsBoard by lazy { board(single.take(7).flatMap { bf(b, it) } + single.drop(7).flatMap { bf(a, it) }) }

    /** CMB-104: a busy board: lands, creatures of several keywords each on both sides, a group of two alike, tapped ones, a creature
     * without keywords and an artifact. */
    private val busyBoard by lazy { board(
        bf(a, forest, 4) + bf(a, skyRaider, 2) + bf(a, thornBrute) + bf(a, bladeMaster, tapped = true) + bf(a, gladeWarden) + bf(a, cub) +
        bf(a, lantern) + bf(b, mountain, 4) + bf(b, ashenSpecter) + bf(b, ironWall) + bf(b, single[4], tapped = true) + bf(b, single[11]) +
        bf(b, single[2]) + bf(b, cub)) }

    /** [viewer]'s table of [play], in the phone's portrait layout or ([desktop]) the desktop layout's, as the app draws it. */
    private fun render(play: PlayState, viewer: String = a, desktop: Boolean = false, zoomedIn: Boolean = false) {
        val toolkit = TableToolkitController(viewer, { engineTableBoard(play, viewer) }, { true }, { _, _ -> true })
        // Zoomed in as far as a pinch goes (TBL-010), centred on the battlefields' creatures, so the badges are at their full size
        if (zoomedIn) TablePresentation.scene(game, engineTableBoard(play, viewer), viewer, 412f, 892f, false).let { scene ->
            val cards = scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.BATTLEFIELD && !it.projection }.map { it.bounds }
            val centre = TablePoint((cards.minOf { it.x } + cards.maxOf { it.right }) / 2, (cards.minOf { it.y } + cards.maxOf { it.bottom }) / 2)
            val port = kotlin.test.assertNotNull(scene.world).viewport.center
            toolkit.layoutState.value = TableLayoutState(TableCamera(centre.x - port.x, centre.y - port.y, zoom = TablePresentation.MAX_ZOOM))
        }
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
                            TableSurface(game, board, viewer, false, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle,
                                toolkit = toolkit, runtime = hooks)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun badges(words: String) = compose.onAllNodesWithContentDescription(words, useUnmergedTree = true)

    // CMB-064, CMB-104: by default no creature shows a badge outside declaring attackers, on either battlefield
    @Test fun noBadgesOutsideDeclaringAttackersByDefault() {
        render(busyBoard)
        for (words in listOf("flying", "reach", "deathtouch", "defender", "ward {2}")) badges(words).assertCountEquals(0)
    }

    // CMB-103, CMB-104, CMB-105, CMB-106 (owner, 2026-12-14): with Always and Icons every keyword's creature shows its own icon badge
    // above it, in Alice's main phase, on both battlefields; each read aloud as its keyword
    @Test @Config(qualifiers = "w412dp-h892dp-port-xxhdpi") fun everyKeywordsIcon() {
        settings(AppLayout.Phone).keywordBadges(KeywordBadgeShowing.Always)
        settings(AppLayout.Phone).badgeStyle(BadgeStyle.Icons)
        render(iconsBoard, zoomedIn = true)
        for (words in listOf("flying", "reach", "menace", "trample", "first strike", "double strike", "deathtouch", "lifelink", "vigilance",
            "haste", "hexproof", "ward {2}", "indestructible", "defender")) badges(words).assertCountEquals(1)
        captureShot("$SCREENSHOTS/keyword-badges/icons.png",
            "With Keyword badges Always and Badge style Icons, in Alice's main phase, her table zoomed in as far as a pinch goes and drawn at a phone's pixel density (xxhdpi), each creature with one keyword shows its icon badge above it: on Bob's side Gale Kestrel flying (wings), Thicket Spider reach (bow and arrow), Grim Marauder menace (two figures), Stampede Rhino trample (boot), Duel Fencer first strike (one sword), Twinblade Adept double strike (two swords), Venom Adder deathtouch (skull); on Alice's Dawn Acolyte lifelink (heart with a plus), Watchful Sentinel vigilance (eye), Ember Courier haste (bolt), Veiled Wisp hexproof (shield with a hexagon), Glasswing Sentry ward (shield with a wave), Adamant Golem indestructible (solid shield) and Rampart Wall defender (brick wall).")
    }

    // CMB-104, CMB-103, CMB-065: Always with Icons and words: every creature on both battlefields, tapped ones too, shows its keyword badges above
    // it outside combat, one per line; a group of two alike on its top card only; the ward's cost as a symbol
    @Test fun alwaysWithWordsOnABusyBoard() {
        settings(AppLayout.Phone).keywordBadges(KeywordBadgeShowing.Always)
        render(busyBoard)
        badges("lifelink").assertCountEquals(1)
        badges("ward {1}").assertCountEquals(1)
        badges("ward {2}").assertCountEquals(1)
        badges("double strike").assertCountEquals(1)
        badges("first strike").assertCountEquals(1)
        assertEquals(2, compose.onAllNodesWithContentDescription("flying", useUnmergedTree = true).fetchSemanticsNodes().size, "Sky Raiders' top and Specter")
        captureShot("$SCREENSHOTS/keyword-badges/always-words.png",
            "With Keyword badges Always and the default Icons and words style, in Alice's main phase every creature on both battlefields, her tapped Blade Master and Bob's tapped Duel Fencer too, shows its keywords as violet word badges stacked above it, each the keyword's icon followed by its word (\"ward {2}\" with its cost as a symbol), the badges on the tapped cards the same size as on the untapped ones, her two Sky Raiders' badges on the top one of their group, her Ember Cub without keywords none.")
    }

    // CMB-104, CMB-105, CMB-065: the same board with Icons: the badges side by side in a compact row above each creature, the same
    // size on a tapped card (owner, 2026-12-15)
    @Test fun alwaysWithIconsOnABusyBoard() {
        settings(AppLayout.Phone).keywordBadges(KeywordBadgeShowing.Always)
        settings(AppLayout.Phone).badgeStyle(BadgeStyle.Icons)
        render(busyBoard)
        badges("double strike").assertCountEquals(1)
        badges("ward {2}").assertCountEquals(1)
        captureShot("$SCREENSHOTS/keyword-badges/always-icons.png",
            "The same busy board with Badge style Icons: each creature's keywords as small violet icons side by side above it, as many as fit the card's width and wrapping onto another row, the icons on the tapped Blade Master and Duel Fencer the same size as on the untapped cards (Blade Master's double strike, menace and vigilance; Iron Wall's reach, indestructible and defender).")
        // TBL-240: an icon badge takes no touch: holding it inspects its creature
        compose.mainClock.autoAdvance = false
        val badge = compose.onNodeWithContentDescription("double strike", useUnmergedTree = true)
        badge.performTouchInput { down(center) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithContentDescription("Card inspection content", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Card image: Blade Master", useUnmergedTree = true).assertExists()
        badge.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    // CMB-104, CMB-105: Settings → Table: "Keyword badges" and "Badge style", each with its one-line explanation, the defaults chosen;
    // a choice is kept for the layout
    @Test fun theSettings() {
        val preferences = settings(AppLayout.Phone)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { CardSettings(preferences) } } }
        compose.onNodeWithTag("$KEYWORD_BADGES_TAG-${KeywordBadgeShowing.WhileDeclaringAttackers.id}").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("$BADGE_STYLE_TAG-${BadgeStyle.IconsAndWords.id}").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("$KEYWORD_BADGES_TAG-${KeywordBadgeShowing.Always.id}").performScrollTo().performClick()
        compose.onNodeWithTag("$BADGE_STYLE_TAG-${BadgeStyle.Icons.id}").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(KeywordBadgeShowing.Always, preferences.read().keywordBadges)
            assertEquals(BadgeStyle.Icons, preferences.read().badgeStyle)
        }
        assertEquals(KeywordBadgeShowing.WhileDeclaringAttackers, settings(AppLayout.Desktop).read().keywordBadges, "the desktop layout's own")
        compose.onNodeWithTag(KEYWORD_BADGES_TAG).performScrollTo()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/keyword-badges/settings.png",
            "Settings → Table under \"Show mana costs\": \"Keyword badges\" (when creatures show their keywords as violet badges above them) set to Always instead of the default While declaring attackers, and \"Badge style\" (icons and words, or icons alone that take less room) set to Icons instead of the default Icons and words.")
    }

    // CMB-104, CMB-105 (WEB-015): Always with Icons on the desktop table, its cards larger
    @Test @Config(qualifiers = "w1440dp-h900dp-land-mdpi") fun alwaysWithIconsOnTheDesktopTable() {
        settings(AppLayout.Desktop).keywordBadges(KeywordBadgeShowing.Always)
        settings(AppLayout.Desktop).badgeStyle(BadgeStyle.Icons)
        render(busyBoard, desktop = true)
        badges("double strike").assertCountEquals(1)
        assertTrue(badges("ward {2}").fetchSemanticsNodes().isNotEmpty())
        captureShot("$SCREENSHOTS/keyword-badges/desktop-icons.png",
            "The busy board on Alice's desktop table with Keyword badges Always and Badge style Icons: each creature's keyword icons in a row above it on both battlefields.")
    }
}
