package org.asyncttwiz.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import coil3.asImage
import coil3.memory.MemoryCache
import org.asyncttwiz.protocol.*
import org.asyncttwiz.storage.ArtworkReference
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import org.asyncttwiz.appui.AppPlatform

/** The limited engines' pick screens with (fake, card-proportioned) artwork. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-xhdpi")
class PodLimitedScreenshotTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val alice = AccountIdentity("alice", "Alice")
    private val bob = AccountIdentity("bob", "Bob")
    private val carol = AccountIdentity("carol", "Carol")
    private val members = listOf(alice, bob, carol)
    private val names = listOf("Lightning Bolt", "Counterspell", "Llanowar Elves", "Swords to Plowshares", "Dark Ritual",
        "Giant Growth", "Serra Angel", "Shivan Dragon", "Brainstorm", "Hypnotic Specter", "Wrath of God", "Birds of Paradise",
        "Sol Ring", "Fireball", "Ancestral Recall", "Terror", "Shock", "Opt")
    private val costs = listOf("{R}", "{U}{U}", "{G}", "{W}", "{B}", "{G}", "{3}{W}{W}", "{4}{R}{R}", "{U}", "{B}{B}", "{2}{W}{W}",
        "{G}", "{1}", "{X}{R}", "{U}", "{1}{B}", "{R}", "{U}")
    private val copies = names.indices.map { DraftCopy("copy-$it", "definition-$it") }
    private val definitions = copies.associate {
        val n = it.id.substringAfter("copy-").toInt()
        it.definition to CardDefinition(names[n], listOf(DefinitionFace("face", names[n], manaCost = costs[n], scryfallId = "print-$n")))
    }
    private val palette = listOf(0xff8a3b2e, 0xff2e6b8a, 0xff3f7d3a, 0xff7a5a2a, 0xff5b3f8a, 0xff2a7a72, 0xff8a2e5e, 0xff6b6b2e,
        0xff3b4f8a, 0xff4f6b2e, 0xff8a6b2e, 0xff2e4f6b).map { it.toInt() }
    private val service by lazy { CardArtworkService(RuntimeEnvironment.getApplication(), temporary.newFolder()) }
    private val columns by lazy {
        PodPickColumns(AppPlatform.current.preferences("limited-shots"), "columns", 4)
    }

    @After fun uninstall() { installArtwork(null); service.close() }

    private fun installArtwork(value: CardArtworkService?) {
        val provider = PublicArtwork::class.java.getDeclaredField("provider").apply { isAccessible = true }.get(PublicArtwork)
        provider.javaClass.getDeclaredField("service").apply { isAccessible = true }.set(provider, value)
    }

    private fun cardBitmap(width: Int, height: Int, color: Int): Bitmap {
        val w = minOf(width, (height * 488f / 680f).toInt()).coerceAtLeast(1)
        val h = minOf(height, (width * 680f / 488f).toInt()).coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xff111111.toInt())
            val paint = Paint().apply { this.color = color }
            val inset = w * .05f
            canvas.drawRect(inset, inset, w - inset, h - inset, paint)
            paint.color = 0xffd8d0b8.toInt()
            canvas.drawRect(inset * 1.4f, h * .045f, w - inset * 1.4f, h * .105f, paint)
            PlaceholderArtwork.drawArt(canvas, RectF(inset * 1.4f, h * .115f, w - inset * 1.4f, h * .55f))
        }
    }

    /**
     * Shows [content] and seeds decoded artwork for every card node tagged [tag] + copy id at its exact decode box, then
     * remounts so every card loads it at once.
     */
    private fun show(tag: (DraftCopy) -> String, shown: List<DraftCopy>, also: (DraftCopy) -> List<String> = { emptyList() },
        content: @Composable () -> Unit) {
        var generation by mutableIntStateOf(0)
        installArtwork(service)
        compose.setContent { ScreenTheme { NoRipples { key(generation) { content() } } } }
        // [also]: more nodes of the same card (shown twice), seeded at their own decode boxes.
        val nodes = shown.flatMap { copy -> (listOf(tag(copy)) + also(copy)).map { it to copy } }
        for ((node, copy) in nodes) {
            val size = compose.onNodeWithTag(node).fetchSemanticsNode().size
            val n = copy.id.substringAfter("copy-").toInt()
            val reference = ArtworkReference("print-$n", 0, "normal", null, null)
            service.loader.memoryCache!![MemoryCache.Key(CardArtworkRequest(reference, size.width, size.height).key)] =
                MemoryCache.Value(cardBitmap(size.width, size.height, palette[n % palette.size]).asImage())
        }
        compose.runOnIdle { generation++ }
        compose.waitUntil(5_000) {
            compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)).fetchSemanticsNodes().size >= nodes.size
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    // DRF-085: the picker's avatar sits in the card's top left corner, over the name (as in Grid).
    private fun assertPickerInCorner(tag: String) {
        val card = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val badge = compose.onNodeWithTag("$tag-picker", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        kotlin.test.assertEquals(card.topLeft, badge.topLeft, "badge $badge on card $card")
    }

    private fun shot(name: String, caption: String) {
        File(SCREENSHOTS).mkdirs()
        compose.onRoot().captureShot(File(SCREENSHOTS, "$name.png").path, caption)
    }

    // DRF-153, DRF-216, DRF-085
    @Test fun rotisseriePoolWithPicksAndASelection() {
        val board = copies.take(12).mapIndexed { index, copy ->
            LimitedSlot(copy, when (index) { 0 -> "bob"; 4 -> "carol"; 7 -> "alice"; else -> null })
        }
        val view = LimitedView(DraftMode.ROTISSERIE, "alice", listOf("alice", "bob", "carol"), listOf(copies[7]), false,
            currentPlayer = "alice", turn = 3, turns = 135, board = board)
        show({ "pod-rotisserie-${it.id}" }, board.map { it.copy }) {
            PodRotisserieView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns)
        }
        shot("pod-rotisserie", "Rotisserie draft for three on Alice's turn: the whole pool sorted by colour, " +
            "with the three cards already taken greyed and marked with their picker's avatar.")
        assertPickerInCorner("pod-rotisserie-copy-0")
        compose.onNodeWithTag("pod-rotisserie-copy-6").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Pick Serra Angel").assertIsEnabled()
        shot("pod-rotisserie-selected", "Rotisserie draft after Alice taps Serra Angel: the card is framed and Confirm reads " +
            "\"Pick Serra Angel\".")
    }

    // DRF-153, DRF-216, DRF-164, DRF-218: on another's turn a tap frames a free card and "Queue <card>" adds it to the end of your queue;
    // the strip shows the queue in order as small cards with their number and ✕ (a tap removes one), queued cards in the pool
    // carry their number, and a cleared queue shows its note.
    @Test fun rotisseriePickQueueStripAndQueueButton() {
        val board = copies.take(12).mapIndexed { index, copy -> LimitedSlot(copy, if (index == 4) "bob" else null) }
        var view by mutableStateOf(LimitedView(DraftMode.ROTISSERIE, "alice", listOf("alice", "bob"), emptyList(), false,
            currentPlayer = "bob", turn = 1, turns = 90, board = board, pickQueue = listOf(copies[6], copies[0])))
        val queued = mutableListOf<List<String>>()
        show({ "pod-rotisserie-${it.id}" }, board.map { it.copy },
            also = { copy -> if (copy in view.pickQueue) listOf("pod-rotisserie-queued-${copy.id}") else emptyList() }) {
            PodRotisserieView(view, members, definitions, false, { _, _, _, _, _, _ -> error("no pick on Bob's turn") },
                Modifier.fillMaxSize(), columns) { queued += it }
        }
        compose.onNodeWithContentDescription("1 · Serra Angel").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 · Lightning Bolt").assertIsDisplayed()
        compose.onNodeWithTag("pod-rotisserie-queued-copy-6-number", useUnmergedTree = true).assertTextEquals("1")
        compose.onNodeWithTag("pod-rotisserie-copy-6-badge", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Queue").assertIsNotEnabled()
        // Taps on a queued or taken card do nothing; a free card is framed for the queue.
        compose.onNodeWithTag("pod-rotisserie-copy-6").performClick()
        compose.onNodeWithTag("pod-rotisserie-copy-4").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Queue").assertIsNotEnabled()
        compose.onNodeWithTag("pod-rotisserie-copy-7").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Queue Shivan Dragon").assertIsEnabled()
        shot("pod-rotisserie-queue", "Rotisserie draft on Bob's turn with Alice's pick queue of two cards shown as small " +
            "numbered cards with an x in the strip above the button (numbered in the pool too), after she taps Shivan Dragon: " +
            "\"Queue Shivan Dragon\" below.")
        compose.onNodeWithText("Queue Shivan Dragon").performClick()
        compose.onNodeWithTag("pod-rotisserie-queued-copy-0").performClick()
        kotlin.test.assertEquals(listOf(listOf("copy-6", "copy-0", "copy-7"), listOf("copy-6")), queued)
        // Bob took a queued card: the queue is empty and the note names the card.
        compose.runOnIdle { view = view.copy(pickQueue = emptyList(), queueCleared = copies[0]) }
        compose.onNodeWithText("Queue cleared: Lightning Bolt was taken").assertIsDisplayed()
        compose.onNodeWithTag("pod-rotisserie-queue").assertDoesNotExist()
    }

    // DRF-250, DRF-252, DRF-253, DRF-153: the filter button floats in the pool's bottom right corner; its popup's red and mana value 1
    // chips leave only the red one-drops, and the button shows that a filter is set; Clear brings every card back; Back closes it
    @Test fun rotisseriePoolFilterPopup() {
        val board = copies.take(12).mapIndexed { index, copy -> LimitedSlot(copy, if (index == 4) "carol" else null) }
        val view = LimitedView(DraftMode.ROTISSERIE, "alice", listOf("alice", "bob", "carol"), emptyList(), false,
            currentPlayer = "alice", turn = 1, turns = 135, board = board)
        val filter = PodCardFilterState()
        show({ "pod-rotisserie-${it.id}" }, board.map { it.copy }) {
            PodRotisserieView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns, filter)
        }
        val pool = compose.onNodeWithTag("pod-rotisserie-pool").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithTag("pod-rotisserie-filter").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "No filter")).fetchSemanticsNode().boundsInRoot
        kotlin.test.assertTrue(button.right <= pool.right && pool.right - button.right < 40f && pool.bottom - button.bottom < 40f &&
            button.bottom <= pool.bottom, "the button in the pool's bottom right corner: $button in $pool")
        compose.onNodeWithTag("pod-rotisserie-filter").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Filter cards").assertIsDisplayed()
        compose.onNodeWithTag("pod-rotisserie-filter-clear").assertIsNotEnabled()
        // DRF-252 (owner, 2026-11-20): Multicolor is a golden M chip at the end of the colours' row, not a row of its own
        val colourless = compose.onNodeWithTag("pod-rotisserie-filter-colour-C").fetchSemanticsNode().boundsInRoot
        val multicolor = compose.onNodeWithTag("pod-rotisserie-filter-multicolour").assertContentDescriptionEquals("Multicolor")
            .fetchSemanticsNode().boundsInRoot
        kotlin.test.assertTrue(multicolor.top == colourless.top && multicolor.left > colourless.right && multicolor.width == colourless.width,
            "M beside C in the colours' row: $multicolor, $colourless")
        compose.onNodeWithTag("pod-rotisserie-filter-colour-R").performClick()
        compose.onNodeWithTag("pod-rotisserie-filter-value-1").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        // Lightning Bolt and Shock: red with mana value 1
        kotlin.test.assertEquals(listOf("copy-0"), board.map { it.copy }.filter {
            compose.onAllNodesWithTag("pod-rotisserie-${it.id}").fetchSemanticsNodes().isNotEmpty() }.map { it.id })
        compose.onNodeWithTag("pod-rotisserie-filter").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Filter on"))
        compose.onNodeWithTag("pod-rotisserie-filter-clear").assertIsEnabled()
        captureShot("$SCREENSHOTS/pod-rotisserie-filter.png", "Rotisserie draft after Alice taps the filter button in the pool's " +
            "bottom right corner and chooses red and mana value 1 in its popup (Multicolor the golden M at the end of the colours' row): " +
            "only Lightning Bolt still shows, and the button is filled with a dot.")
        compose.onNodeWithTag("pod-rotisserie-filter-clear").performClick()
        compose.waitForIdle()
        kotlin.test.assertEquals(PodCardFilter(), filter.filter)
        compose.onNodeWithTag("pod-rotisserie-copy-11").assertExists()
        // Back closes the popup; a filter set again stays
        compose.onNodeWithTag("pod-rotisserie-filter-type-Instant").performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText("Filter cards").assertDoesNotExist()
        kotlin.test.assertEquals(setOf(SearchType.INSTANT), filter.filter.types)
    }

    // DRF-164 (owner, 2026-11-19): holding a queued card in the strip inspects it (its full card) and doesn't remove it
    @Test fun holdingAQueuedCardInspectsIt() {
        val board = copies.take(6).map { LimitedSlot(it, null) }
        val view = LimitedView(DraftMode.ROTISSERIE, "alice", listOf("alice", "bob"), emptyList(), false,
            currentPlayer = "bob", turn = 1, turns = 90, board = board, pickQueue = listOf(copies[2]))
        val queued = mutableListOf<List<String>>()
        show({ "pod-rotisserie-${it.id}" }, board.map { it.copy }) {
            PodRotisserieView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns) { queued += it }
        }
        val inspect = hasContentDescription("Card inspection content")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("pod-rotisserie-queued-copy-2").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNode(inspect, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-rotisserie-queued-copy-2").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNode(inspect, useUnmergedTree = true).assertDoesNotExist()
        kotlin.test.assertEquals(emptyList(), queued, "holding removes nothing")
    }

    // DRF-155, DRF-215, DRF-085
    @Test fun rochesterOpenPacksWithHeadersAndPicks() {
        fun pack(index: Int, opener: String, current: String?, picked: Map<Int, String>): LimitedPackView {
            val cards = copies.drop(index * 6).take(6)
            return LimitedPackView("pack-$index", index + 1, opener, cards.mapIndexed { i, copy -> LimitedSlot(copy, picked[i]) },
                current, picked.size)
        }
        val packs = listOf(pack(0, "alice", "bob", mapOf(2 to "alice")), pack(1, "bob", "alice", mapOf(0 to "bob", 4 to "carol")),
            pack(2, "carol", "alice", mapOf(5 to "carol", 1 to "alice", 3 to "bob")))
        val view = LimitedView(DraftMode.ROCHESTER, "alice", listOf("alice", "bob", "carol"), emptyList(), false,
            packs = packs, round = 1, rounds = 3)
        show({ "pod-rochester-${it.id}" }, copies) {
            PodRochesterView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns)
        }
        compose.onNodeWithTag("pod-rochester-copy-7").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        shot("pod-rochester", "Rochester draft for three, round 1: Alice's two packs to pick from come first, the pack " +
            "waiting for Bob last; taken cards are greyed with their picker's avatar and Alice has framed one card.")
        assertPickerInCorner("pod-rochester-copy-2")
    }

    // DRF-157
    @Test fun winstonPilesWithSeenCardsAndBacks() {
        val piles = listOf(listOf(copies[0], null), listOf(copies[1], copies[2]), listOf(null))
        val view = LimitedView(DraftMode.WINSTON, "alice", listOf("alice", "bob"), emptyList(), false, currentPlayer = "alice",
            turn = 4, stack = 31, piles = piles, pile = 1)
        show({ "pod-winston-${it.id}" }, piles.flatten().filterNotNull()) {
            PodWinstonView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns)
        }
        shot("pod-winston", "Winston draft on Alice's turn while she looks at pile 2: cards she has seen are face up, " +
            "cards added since are backs, with Pass and Take pile 2 below.")
    }

    // DRF-159
    @Test fun winchesterFaceUpPilesWithAChosenPile() {
        val piles = listOf(listOf(copies[0], copies[1]), listOf(copies[2]), listOf(copies[3], copies[4], copies[5]), listOf(copies[6]))
        val view = LimitedView(DraftMode.WINCHESTER, "alice", listOf("alice", "bob"), emptyList(), false, currentPlayer = "alice",
            turn = 2, stack = 24, piles = piles)
        show({ "pod-winchester-${it.id}" }, piles.flatten()) {
            PodWinchesterView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns)
        }
        compose.onNodeWithTag("pod-winchester-copy-4").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Take pile 3 (3 cards)").assertIsEnabled()
        shot("pod-winchester", "Winchester draft on Alice's turn after she taps a card of pile 3: the four face-up piles, " +
            "pile 3 framed, and \"Take pile 3 (3 cards)\" below.")
    }

    // DRF-158, DRF-224, DRF-159, DRF-225, DRF-226: several tables get a chip row; the screen opens on a table where it is your pick, shows only that
    // table's piles, and moves to another such table once the server's answer to your take shows.
    @Test fun winchesterTablesChipRowOpensOnYourPick() {
        val first = listOf(listOf(copies[0], copies[1]), listOf(copies[2]), listOf(copies[3]))
        val second = listOf(listOf(copies[4]), listOf(copies[5], copies[6], copies[7]), listOf(copies[8]))
        fun table(player: String?, turn: Int, stack: Int, piles: List<List<DraftCopy>>) = LimitedTableView(player, turn, stack, piles)
        var view by mutableStateOf(LimitedView(DraftMode.WINCHESTER, "alice", listOf("alice", "bob"), emptyList(), false,
            currentPlayer = "bob", turn = 3, stack = 9, piles = first,
            tables = listOf(table("bob", 3, 9, first), table("alice", 3, 8, second))))
        val sent = mutableListOf<Pair<Int, Int>>()
        show({ "pod-winchester-${it.id}" }, second.flatten()) {
            PodWinchesterView(view, members, definitions, false, { _, turn, _, _, pile, table -> sent += table to pile!!; check(turn == 3) },
                Modifier.fillMaxSize(), columns)
        }
        compose.onNodeWithText("Table 1 · Bob picks").assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithText("Table 2 · Your pick").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Your pick · Stack: 8 cards").assertIsDisplayed()
        compose.onNodeWithTag("pod-winchester-copy-0").assertDoesNotExist()
        compose.onNodeWithTag("pod-winchester-copy-6").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Take pile 2 (3 cards)").assertIsEnabled()
        shot("pod-winchester-tables", "Winchester draft with two tables, opened on table 2 where it is Alice's pick (Bob picks at " +
            "table 1): the chip row on top, table 2's piles with pile 2 framed after a tap, and \"Take pile 2 (3 cards)\" below.")
        compose.onNodeWithText("Take pile 2 (3 cards)").performClick()
        kotlin.test.assertEquals(listOf(1 to 1), sent)
        // Bob took at table 1 meanwhile; Alice's take at table 2 shows: the screen moves to table 1, her pick now.
        compose.runOnIdle { view = view.copy(currentPlayer = "alice", turn = 4, stack = 6,
            tables = listOf(table("alice", 4, 6, first), table("bob", 4, 5, second))) }
        compose.waitForIdle()
        compose.onNodeWithText("Table 1 · Your pick").assertIsSelected()
        compose.onNodeWithText("Table 2 · Bob picks").assertIsNotSelected()
        compose.onNodeWithTag("pod-winchester-copy-0").assertExists()
        // A tap on a chip shows that table; there it is not your pick, so nothing can be taken.
        compose.onNodeWithText("Table 2 · Bob picks").performClick()
        compose.onNodeWithText("Waiting for Bob · Stack: 5 cards").assertIsDisplayed()
        compose.onNodeWithTag("pod-limited-confirm").assertDoesNotExist()
    }

    // DRF-069, DRF-226 (owner, 2026-11-29): a pile Alice framed before (another tab, a restart) is kept: the screen opens on its
    // table, though table 1 is her pick too, with that pile framed; a tap on another pile changes the kept choice
    @Test fun aKeptWinchesterPileOpensItsTableFramed() {
        val first = listOf(listOf(copies[0], copies[1]), listOf(copies[2]), listOf(copies[3]))
        val second = listOf(listOf(copies[4]), listOf(copies[5], copies[6], copies[7]), listOf(copies[8]))
        val view = LimitedView(DraftMode.WINCHESTER, "alice", listOf("alice", "bob"), emptyList(), false,
            currentPlayer = "alice", turn = 3, stack = 9, piles = first,
            tables = listOf(LimitedTableView("alice", 3, 9, first), LimitedTableView("alice", 2, 8, second)))
        var kept by mutableStateOf<DraftChoice?>(DraftChoice.Pile(1, 2, 1))
        show({ "pod-winchester-${it.id}" }, second.flatten()) {
            PodWinchesterView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns,
                kept) { kept = it }
        }
        compose.onNodeWithText("Table 2 · Your pick").assertIsSelected()
        compose.onNodeWithText("Take pile 2 (3 cards)").assertIsEnabled()
        compose.onNodeWithTag("pod-winchester-copy-8").performClick()
        compose.waitForIdle()
        kotlin.test.assertEquals(DraftChoice.Pile(1, 2, 2), kept)
        compose.onNodeWithText("Take pile 3 (1 card)").assertIsEnabled()
    }

    // DRF-156, DRF-221, DRF-157, DRF-222, DRF-223: Winston tables get the same chip row ("Bob looks" as its pile line says); the screen opens on the
    // table where it is your pick, a pass keeps it there and a take moves on to a table where it is your pick.
    @Test fun winstonTablesChipRowOpensOnYourPick() {
        val first = listOf(listOf(null, null), listOf<DraftCopy?>(null), listOf<DraftCopy?>(null))
        val second = listOf(listOf(copies[4], null), listOf(copies[5], copies[6]), listOf<DraftCopy?>(null))
        fun table(player: String?, turn: Int, stack: Int, piles: List<List<DraftCopy?>>, pile: Int) = LimitedTableView(player, turn, stack, piles, pile)
        var view by mutableStateOf(LimitedView(DraftMode.WINSTON, "alice", listOf("alice", "bob"), emptyList(), false,
            currentPlayer = "bob", turn = 2, stack = 12, piles = first,
            tables = listOf(table("bob", 2, 12, first, 0), table("alice", 2, 11, second, 1))))
        val sent = mutableListOf<Triple<LimitedAction, Int, Int>>()
        show({ "pod-winston-${it.id}" }, second.flatten().filterNotNull()) {
            PodWinstonView(view, members, definitions, false, { action, turn, _, _, pile, table -> sent += Triple(action, table, pile!!); check(turn == 2) },
                Modifier.fillMaxSize(), columns)
        }
        compose.onNodeWithText("Table 1 · Bob looks").assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithText("Table 2 · Your pick").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Your pick · Stack: 11 cards").assertIsDisplayed()
        compose.onNodeWithText("Pile 2 · 2 cards · you look at it").assertIsDisplayed()
        shot("pod-winston-tables", "Winston draft with two tables, opened on table 2 where it is Alice's turn (Bob looks at " +
            "table 1): the chip row on top, table 2's piles with pile 2 being looked at, and Pass and Take pile 2 below.")
        compose.onNodeWithTag("pod-winston-take").performClick()
        kotlin.test.assertEquals(listOf(Triple(LimitedAction.TAKE_PILE, 1, 1)), sent)
        // Bob's turn at table 1 ended meanwhile; Alice's take shows: the screen moves to table 1, her turn now.
        compose.runOnIdle { view = view.copy(currentPlayer = "alice", turn = 3, stack = 11, piles = first,
            tables = listOf(table("alice", 3, 11, first, 0), table("bob", 3, 10, second, 0))) }
        compose.waitForIdle()
        compose.onNodeWithText("Table 1 · Your pick").assertIsSelected()
        compose.onNodeWithText("Table 2 · Bob looks").assertIsNotSelected()
        compose.onNodeWithText("Pile 1 · 2 cards · you look at it").assertIsDisplayed()
    }

    // DRF-158, DRF-225: one table shows no chip row.
    @Test fun winchesterOneTableHasNoChipRow() {
        val piles = listOf(listOf(copies[0]), listOf(copies[1]))
        val view = LimitedView(DraftMode.WINCHESTER, "alice", listOf("alice", "bob"), emptyList(), false, currentPlayer = "alice",
            turn = 0, stack = 10, piles = piles, tables = listOf(LimitedTableView("alice", 0, 10, piles)))
        show({ "pod-winchester-${it.id}" }, piles.flatten()) {
            PodWinchesterView(view, members, definitions, false, { _, _, _, _, _, _ -> }, Modifier.fillMaxSize(), columns)
        }
        compose.onNodeWithTag("pod-winchester-tables").assertDoesNotExist()
        compose.onNodeWithText("Your pick · Stack: 10 cards").assertIsDisplayed()
    }

    // DRF-165, DRF-206, DRF-207, DRF-208, DRF-209, DRF-210, DRF-211, DRF-043: the draft history lists your picks in order, each pack as it came with keeps green and burns red, a
    // wheel's cards taken since greyed under their own line, a header per round naming where its packs went ("Round 2 ·
    // passed to Carol · counter-clockwise") with a divider between rounds, and the seat ring at the top; the packs chip goes
    // All packs → Returning (only the packs that came back) → New (each pack only the first time) and is remembered per pod; a
    // failure offers Retry
    @Test fun draftHistoryShowsPacksWithKeepsBurnsAndCardsTakenSince() {
        fun c(vararg n: Int) = n.map { copies[it] }
        val picks = listOf(
            DraftHistoryPick(1, 1, c(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), kept = listOf("copy-6"), burned = listOf("copy-0", "copy-2")),
            DraftHistoryPick(1, 2, c(10, 11, 12, 13, 14, 15, 16), kept = listOf("copy-13"), burned = listOf("copy-10", "copy-16")),
            DraftHistoryPick(1, 4, c(1, 3, 5, 8), kept = listOf("copy-8"), burned = listOf("copy-1"), takenSince = c(4, 7, 9),
                returning = true),
            DraftHistoryPick(2, 1, c(11, 12, 14, 15, 17), kept = listOf("copy-14"), burned = listOf("copy-17"), round = 2))
        // Seated Alice, Bob, Carol: round 1 passes to the next seat (Bob, clockwise), round 2 back (Carol)
        val history = PodDraftHistory(picks, seating = listOf("alice", "bob", "carol"))
        val shown = picks.flatMap { it.cards + it.takenSince }.distinctBy { it.id }
        var failed by mutableStateOf(false)
        var loaded by mutableStateOf<PodDraftHistory?>(history)
        var pod by mutableStateOf("pod")
        var columns by mutableStateOf(8)
        fun at(copy: DraftCopy) = picks.indices.filter { copy in picks[it].cards || copy in picks[it].takenSince }.map { "pod-history-$it-${copy.id}" }
        show({ at(it).first() }, shown, { at(it).drop(1) }) {
            PodHistoryDialog(pod, loaded, failed, definitions, columns, members, "alice", {}) {}
        }
        compose.onNodeWithText("Pack 1 · Pick 1").assertExists()
        compose.onNodeWithText("Taken since you last saw it").assertExists()
        compose.onNodeWithTag("pod-history-round-1").assertTextEquals("Round 1 · passed to Bob · clockwise")
        compose.onNodeWithTag("pod-history-round-2").assertTextEquals("Round 2 · passed to Carol · counter-clockwise")
        // The seat ring shows the round at the top of the list
        compose.onNodeWithTag("pod-history-seats-clockwise", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-history-seat-round").assertTextEquals("Round 1 · passed to Bob · clockwise")
        File(SCREENSHOTS).mkdirs()
        captureShot(File(SCREENSHOTS, "pod-draft-history.png").path, "Draft history of a three-player Glimpse draft with eight " +
            "cards per row: the seat ring of Alice, Bob and Carol at the top with clockwise arrows for round 1, then four of Alice's " +
            "picks in order under Round 1 · passed to Bob · clockwise and, after a divider, Round 2 · passed to Carol · " +
            "counter-clockwise, each pack as it came with her keep green and burns red; the pack that came round again lists " +
            "the three cards taken since, greyed.")
        // Two cards per row make the list taller than the screen; scrolled to round 2
        compose.runOnIdle { columns = 2 }
        compose.onNodeWithTag("pod-history-picks").performScrollToKey("round-1-2")
        compose.waitForIdle()
        compose.onNodeWithTag("pod-history-seats-counter-clockwise", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("pod-history-seat-round").assertTextEquals("Round 2 · passed to Carol · counter-clockwise")
        captureShot(File(SCREENSHOTS, "pod-draft-history-round-2.png").path, "The same draft history with two cards per row, scrolled to round 2: the " +
            "seat ring's arrows turn counter-clockwise and its line reads Round 2 · passed to Carol · counter-clockwise.")
        compose.runOnIdle { columns = 8 }
        compose.onNodeWithTag("pod-history-picks").performScrollToKey("round-0-1")
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("All packs").assertIsNotSelected()
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("Returning").assertIsSelected()
        compose.onNodeWithText("Pack 1 · Pick 4").assertExists()
        compose.onNodeWithText("Pack 1 · Pick 1").assertDoesNotExist()
        compose.onNodeWithTag("pod-history-round-2").assertDoesNotExist()
        captureShot(File(SCREENSHOTS, "pod-draft-history-returning.png").path, "The same draft history after one tap on its " +
            "All packs chip, which now reads Returning: only the pack that came back to Alice in round 1 is left, with the cards " +
            "taken since it was passed.")
        // DRF-209 (owner, 2026-11-26): the next tap shows each pack only the first time it reached her
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("New").assertIsSelected()
        compose.onNodeWithText("Pack 1 · Pick 1").assertExists()
        compose.onNodeWithText("Pack 1 · Pick 4").assertDoesNotExist()
        compose.onNodeWithTag("pod-history-round-2").assertExists()
        captureShot(File(SCREENSHOTS, "pod-draft-history-new.png").path, "The same draft history after a second tap, the chip " +
            "reading New: each pack only the first time it reached Alice, her first two picks of round 1 and round 2's first, " +
            "without the pack that came back.")
        // Remembered per pod on the device: another pod's history starts with All packs, this pod's comes back with New
        compose.runOnIdle { pod = "other" }
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("All packs").assertIsNotSelected()
        compose.onNodeWithText("Pack 1 · Pick 1").assertExists()
        compose.onNodeWithText("Pack 1 · Pick 4").assertExists()
        compose.runOnIdle { pod = "pod" }
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("New").assertIsSelected()
        // A third tap comes back to All packs
        compose.onNodeWithTag("pod-history-returning").performClick()
        compose.onNodeWithTag("pod-history-returning").assertTextEquals("All packs").assertIsNotSelected()
        compose.runOnIdle { loaded = null; failed = true }
        compose.onNodeWithText("Couldn't load the draft history").assertExists()
        compose.onNodeWithTag("pod-history-retry").assertExists()
    }

    // DRF-297, DRF-210, DRF-043 (owner, 2026-11-22): the draft history's seat ring shows the bot seats among the people, two
    // people and four bots seated person, bot, bot, person, bot, bot as the server seats them; round 1 passes to Bot 1
    @Test fun draftHistorySeatRingShowsTheBots() {
        val picks = listOf(DraftHistoryPick(1, 1, copies.take(8), kept = listOf("copy-3"), burned = listOf("copy-0")))
        val seating = listOf("alice", PodBots.id(1), PodBots.id(2), "bob", PodBots.id(3), PodBots.id(4))
        // The players as the pod's members give them: the people, then the bot seats (DRF-297)
        val players = listOf(alice, bob) + (1..4).map { PodBots.identity(it) }
        show({ "pod-history-0-${it.id}" }, picks.single().cards) {
            PodHistoryDialog("pod", PodDraftHistory(picks, seating = seating), false, definitions, 8, players, "alice", {}) {}
        }
        compose.onNodeWithTag("pod-history-seats").assertContentDescriptionEquals(
            "Seating: Alice, Bot 1, Bot 2, Bob, Bot 3, Bot 4; round 1 passes clockwise")
        compose.onNodeWithTag("pod-history-seat-round").assertTextEquals("Round 1 · passed to Bot 1 · clockwise")
        // The bots' avatars are robots, never an initial; Bob keeps his "B"
        for (bot in 1..4) {
            compose.onNodeWithContentDescription("Bot $bot's avatar", useUnmergedTree = true).assertExists()
            compose.onAllNodes(hasText("B") and hasAnyAncestor(hasContentDescription("Bot $bot's avatar")), useUnmergedTree = true)
                .assertCountEquals(0)
        }
        compose.onAllNodes(hasText("B") and hasAnyAncestor(hasContentDescription("Bob's avatar")), useUnmergedTree = true)
            .assertCountEquals(1)
        captureShot(File(SCREENSHOTS, "draft/history-bots.png").path, "Draft history of a Booster draft of Alice and Bob with " +
            "four bot seats: the seat ring shows Alice at the bottom, then clockwise Bot 1, Bot 2, Bob, Bot 3 and Bot 4 (the bots " +
            "as robot icons), two bots between the two people each way, beside Round 1 · passed to Bot 1 · clockwise, over Alice's first pick.")
    }

    // DRF-239: "While you were away" in a Rotisserie draft: the queue line, the count, then each pick since Alice last looked
    @Test fun whileYouWereAwayTellsThePicksAndTheClearedQueue() {
        val view = LimitedView(DraftMode.ROTISSERIE, "alice", listOf("alice", "bob", "carol"), emptyList(), false, picks = listOf(
            LimitedPickView("alice", listOf(copies[0])), LimitedPickView("bob", listOf(copies[6])),
            LimitedPickView("carol", listOf(copies[7]), clearedQueue = true), LimitedPickView("carol", listOf(copies[1])),
            LimitedPickView("bob", listOf(copies[2]))), picksSeen = 1)
        val away = podRotisserieAway(view, view.picksSeen)!!
        show({ "pod-away-card-${it.id}" }, away.picks.map { it.card }) {
            PodAwayDialog(away, "alice", members, definitions) {}
        }
        compose.onNodeWithText("Your queue was cleared: Carol took Shivan Dragon").assertExists()
        compose.onNodeWithText("4 picks since you last looked").assertExists()
        File(SCREENSHOTS).mkdirs()
        captureShot(File(SCREENSHOTS, "pod-rotisserie-away.png").path, "Alice opens her three-player Rotisserie pod after four " +
            "picks by Bob and Carol: \"While you were away\" says Carol's Shivan Dragon cleared her queue, then lists the four picks " +
            "oldest first with their cards, avatars and pick numbers.")
    }

    // DRF-160, DRF-227
    @Test fun picksDialogShowsSeenCardsAndBacksNewestFirst() {
        val picks = listOf(PodOpponentPicks(bob, listOf(null, copies[0], copies[1], null, copies[2])), PodOpponentPicks(carol, emptyList()))
        show({ "pod-picks-${it.id}" }, copies.take(3)) {
            PodPicksDialog(picks, definitions) {}
        }
        File(SCREENSHOTS).mkdirs()
        captureShot(File(SCREENSHOTS, "pod-picks.png").path, "Picks dialog of a Winston draft showing Bob's picks newest " +
            "first: cards Alice saw face up, the others as card backs, with a chip per opponent.")
    }

    // DRF-160, DRF-227: holding a card shows it in a window of the dialog, and so over it, not in the app's window behind it
    @Test fun holdingACardInThePicksDialogShowsItOverTheDialog() {
        val picks = listOf(PodOpponentPicks(bob, listOf(copies[0])))
        show({ "pod-picks-${it.id}" }, copies.take(1)) { PodPicksDialog(picks, definitions) {} }
        fun viewOf(matcher: SemanticsMatcher) =
            (compose.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("pod-picks-copy-0", useUnmergedTree = true).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val inspect = hasContentDescription("Card inspection content")
        compose.onNode(inspect, useUnmergedTree = true).assertExists()
        val parent = (viewOf(inspect).rootView.layoutParams as android.view.WindowManager.LayoutParams).token
        kotlin.test.assertEquals(viewOf(hasTestTag("pod-picks-copy-0")).windowToken, parent)
        compose.onNodeWithTag("pod-picks-copy-0", useUnmergedTree = true).performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNode(inspect, useUnmergedTree = true).assertDoesNotExist()
    }
}
