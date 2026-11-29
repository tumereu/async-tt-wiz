package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import arcanum.api.TurnStep
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.android.DESKTOP_SEAT_BOX_TAG
import org.asyncttwiz.android.DESKTOP_UNDO_TAG
import org.asyncttwiz.android.FULL_PICTURE_BATTLEFIELD_TAG
import org.asyncttwiz.android.FULL_PICTURE_HAND_TAG
import org.asyncttwiz.android.HOTKEY_SHEET_TAG
import org.asyncttwiz.android.HotkeyAction
import org.asyncttwiz.android.INSPECT_LIST_TAG
import org.asyncttwiz.android.INSPECT_SEPARATOR_TAG
import org.asyncttwiz.android.PANEL_GO_ON_TAG
import org.asyncttwiz.android.hotkeyRowTag
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop table (WEB-023, WEB-031, WEB-015): Alice plays in the desktop layout at 1440 × 900 with the mouse
 * and the keyboard, Bob on his phone's layout beside her.
 */
@Config(qualifiers = "w1440dp-h900dp-land-mdpi")
class DesktopTableTest : E2e() {
    /** Alice (desktop layout) holds a Mountain and an Ember Cub; Bob a Mountain. Both have opened the game. [bobWaits]: Bob
     * plays in Control and Alice assumes none of his passes, so what she casts waits on the Stack until he passes. */
    private fun start(bobWaits: Boolean = false) {
        startGame(aliceDesktop = true, aliceSettings = PlaySettings().assuming(AssumeResolves.Never).takeIf { bobWaits },
            bobSettings = PlaySettings(mode = ResponseMode.FullControl).takeIf { bobWaits },
            deal = { a, b -> "Mountain" in hand(a) && "Ember Cub" in hand(a) && "Mountain" in hand(b) })
        bothOpen()
        assertTrue(alice.shows(hasTestTag("phase-track")), "Alice's table in the desktop layout: ${alice.screen()}")
    }

    /** WEB-023, ZON-079, ZON-102: a click raises Alice's hand card [name], a click on the raised card plays it. */
    private fun clickFromHand(name: String) {
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.handCard(name).performMouseInput { click() }
        waitUntil("$name raised in Alice's hand") { alice.raisedInHand() == name && alice.settled(this) }
        alice.handCard(name).performMouseInput { click() }
    }

    /** TRN-062: Alice keeps with a click on the Keep quick action; both go on to her Main 1. */
    private fun keep() {
        alice.control("Keep").performMouseInput { click() }
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
    }

    private fun sheetShown() = alice.shows(hasTestTag(HOTKEY_SHEET_TAG))

    // WEB-034, WEB-023, WEB-024, WEB-031, WEB-018: "?" lists the keys and closes again; Alice keeps by a click, plays a Mountain and
    // casts an Ember Cub by clicks, holds Alt over the Cub to inspect it, Space goes on from her Main 1 and Shift+Space ends
    // her turn
    @Test fun aTurnWithTheMouseAndTheKeys() {
        start()
        alice.pressKey("?", shift = true)
        waitUntil("the list of keys over Alice's table") { sheetShown() }
        assertTrue(alice.showsText("Ctrl+Z") && alice.showsText("Shift+Space"), "her keys listed: ${alice.screen()}")
        alice.pressKey("?", shift = true)
        waitUntil("the list closed") { !sheetShown() }
        keep()
        // WEB-018, WEB-079 (owner, desktop playtest 2026-11-14): under the quick actions Undo is a third of the row, the main button the
        // other two thirds, lined up with no room between them
        waitUntil("Alice's main button") { alice.settled(this) && alice.shows(hasTestTag("main-button")) }
        val undo = alice.tagged(DESKTOP_UNDO_TAG).fetchSemanticsNode().boundsInRoot
        val main = alice.tagged("main-button").fetchSemanticsNode().boundsInRoot
        val row = main.right - undo.left
        // a third of the row and two thirds, with the quick actions' gap between them
        val gap = org.asyncttwiz.android.DesktopTable.ACTION_GAP * org.asyncttwiz.android.DesktopTable.UI_SCALE
        assertEquals((row - 2 * gap) / 3, undo.width, 1.5f, "Undo a third of the row: $undo, $main")
        assertEquals(row - (row - 2 * gap) / 3 - gap, main.width, 1.5f, "the main button two thirds: $undo, $main")
        assertTrue(main.left - undo.right in 0f..4f && kotlin.math.abs(main.top - undo.top) <= 1f, "lined up, no room between: $undo, $main")
        clickFromHand("Mountain")
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) {
            alice.field("Mountain").isNotEmpty() && alice.showsOnBattlefield("Mountain") && alice.inOwnMain()
        }
        val cub = atw(alice.hand("Ember Cub").first())
        clickFromHand("Ember Cub")
        waitUntil("the Cub on Alice's battlefield", along = listOf(bob)) {
            cub in alice.field("Ember Cub").map(::atw) && alice.showsOnBattlefield("Ember Cub") && alice.inOwnMain() && alice.settled(this)
        }
        assertTrue(!alice.refusalSeen, "nothing refused")
        // WEB-024: Alt held over the Cub inspects it; released, the Inspect closes
        alice.battlefieldCard("Ember Cub").performMouseInput { moveTo(center) }
        run()
        assertTrue(alice.key("Alt", true, at = 100_000), "the finger key taken")
        waitUntil("the Cub inspected") { alice.shows(hasTestTag("card-inspection")) }
        alice.key("Alt", false, at = 101_000)
        waitUntil("the Inspect closed") { !alice.shows(hasTestTag("card-inspection")) }
        // WEB-031: Space is a tap on the main button
        val words = alice.mainWords()
        alice.pastMainGuard()
        alice.pressKey(" ")
        waitUntil("Alice past her Main 1 after Space (the main button said $words)") {
            alice.state.turn.step != TurnStep.PrecombatMain || alice.state.turn.active != alice.me
        }
        // Shift+Space is its hold: End turn
        waitUntil("Alice's main button") { alice.settled(this) && alice.stepArrow() != null || alice.state.turn.active != alice.me }
        if (alice.state.turn.active == alice.me) {
            alice.pastMainGuard()
            alice.pressKey(" ", shift = true)
        }
        waitUntil("Bob's turn after Alice's Shift+Space", along = listOf(bob)) { alice.state.turn.number >= 2 }
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty())
    }

    // WEB-017, WEB-078, STK-007 (owner playtest 2026-11-15: "web chat pane now completely hides the stack? It should completely not hide
    // the stack, i.e. push it to the side. Stack is better as a thing on the field, not in the chat pane at all"): Alice casts
    // her Ember Cub and waits for Bob: with the chat dock open the Cub is on the Stack at the battlefields' right edge, wholly
    // left of the dock, which holds only the chat; a click on the Stack opens the Stack list; folded away by the chat button,
    // the Stack moves right with the battlefields' edge
    @Test fun theStackStaysOnTheFieldBesideTheChatDock() {
        start(bobWaits = true)
        keep()
        clickFromHand("Mountain")
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        clickFromHand("Ember Cub")
        waitUntil("the Cub on Alice's Stack, waiting for Bob") {
            alice.state.stack.isNotEmpty() && alice.shows(hasContentDescription("Stack, 1 entries")) && alice.settled(this)
        }
        run()
        val dock = alice.tagged("desktop-dock").fetchSemanticsNode().boundsInRoot
        val stack = alice.node(hasContentDescription("Stack, 1 entries")).fetchSemanticsNode().boundsInRoot
        assertTrue(stack.right <= dock.left && stack.width > 0f, "the Stack on the field, wholly left of the chat dock: $stack, dock $dock")
        assertTrue(!alice.showsText("Top · Ember Cub"), "nothing of the Stack in the dock: ${alice.screen()}")
        alice.node(hasContentDescription("Stack, 1 entries")).performMouseInput { click() }
        waitUntil("the Stack list open") { alice.showsText("Top · Ember Cub") }
        alice.control("Close").performMouseInput { click() }
        waitUntil("the Stack list closed") { !alice.showsText("Top · Ember Cub") }
        alice.tagged("dock-button").performMouseInput { click() }
        waitUntil("Alice's chat dock folded away") { !alice.shows(hasTestTag("desktop-dock")) && alice.settled(this) }
        run()
        val folded = alice.node(hasContentDescription("Stack, 1 entries")).fetchSemanticsNode().boundsInRoot
        assertEquals(stack.right + (dock.right - dock.left), folded.right, 2f, "the Stack moved right with the battlefields' edge: $folded")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // ZON-001, ZON-126, WEB-016, WEB-076 (owner, desktop playtest 2026-11-14: "Opponent hand should be a fan like in mobile?"): on Alice's desktop
    // table Bob's hand is the phone's small fan of card backs in his seat header, after his piles and level with his life
    // square, its cards overlapping (a row of small cards side by side before)
    @Test fun theOtherPlayersHandIsAFanInTheirSeatHeader() {
        start()
        val life = alice.described("${bob.name}, life 20", substring = true).fetchSemanticsNode().boundsInRoot
        val exile = alice.described("${bob.name} exile,", substring = true).fetchSemanticsNode().boundsInRoot
        val cards = alice.nodes(hasContentDescription("Covered card, owner ${bob.name}, ", substring = true)).fetchSemanticsNodes()
            .map { it.boundsInRoot }.sortedBy { it.left }
        assertEquals(bob.state.player(bob.me).hand.size, cards.size, "his whole hand as card backs: ${alice.screen()}")
        assertTrue(cards.all { it.left > exile.right && it.center.y > life.top && it.center.y < life.bottom },
            "in his seat header after his piles: $cards, exile $exile, life $life")
        assertTrue(cards.zipWithNext().all { (a, b) -> b.left < a.right }, "fanned, each card over the one before: $cards")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // WEB-016, WEB-015, WEB-071, TBL-121 (owner notes 2026-11-16: "An opponent's life, hand etc could sit in a similar box as yours.
    // Default camera pan could be so that these are on the left side of the 'pos 0' so that they don't obstruct cards played"):
    // on Alice's desktop table Bob's seat header is a box at the top left like hers at the bottom left; once she has played her
    // Mountain and cast her Ember Cub, the table as it opened (untouched) has no card under either box, her cards just right of
    // both, and Bob's battlefield reaches up to the top row beside his box
    @Test fun theTableOpensWithNoCardUnderEitherSeatBox() {
        start()
        keep()
        clickFromHand("Mountain")
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        clickFromHand("Ember Cub")
        waitUntil("the Cub on Alice's battlefield", along = listOf(bob)) {
            alice.field("Ember Cub").isNotEmpty() && alice.showsOnBattlefield("Ember Cub") && alice.inOwnMain() && alice.settled(this)
        }
        run()
        val boxes = alice.nodes(hasTestTag(DESKTOP_SEAT_BOX_TAG)).fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top }
        assertEquals(2, boxes.size, "both seat boxes: ${alice.screen()}")
        val (bobs, alices) = boxes
        val bobLife = alice.described("${bob.name}, life 20", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue(bobs.contains(bobLife.center) && bobs.left <= 1f && alices.left <= 1f && bobs.bottom < alices.top,
            "Bob's box at the top left holding his life square, Alice's at the bottom left: $bobs, $alices, life $bobLife")
        val cards = listOf("Mountain", "Ember Cub").map { alice.battlefieldCard(it).fetchSemanticsNode().boundsInRoot }
        assertTrue(cards.all { card -> boxes.none { it.overlaps(card) } }, "no card under a seat box: $cards, boxes $boxes")
        val right = maxOf(bobs.right, alices.right)
        assertTrue(cards.all { it.left >= right && it.left < right + it.width }, "her cards just right of both boxes ($right): $cards")
        val bobsField = alice.battlefieldBounds(bob)
        assertTrue(bobsField.top < bobs.bottom, "Bob's battlefield reaching up beside his box: $bobsField, box $bobs")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // TBL-010, TBL-012, WEB-029 (found 2026-11-24 by the desktop battlefield worker): on Alice's desktop table, zoomed in and
    // panned until Bob's battlefield leaves the view, its node goes too, and Fit table brings it back at once (before, it
    // stayed away until something else composed the table)
    @Test fun theBattlefieldNodesFollowTheCamera() {
        start()
        battlefieldNodesFollowTheCamera(alice, bob)
    }

    // WEB-084, TBL-121, TBL-010, TBL-012 (owner 2026-11-24: desktop battlefield cards 4× the phone's, the least zoom lower so
    // the rows fit): in a 1440 × 900 window, with Alice's Mountain and Ember Cub out, her table opens with both battlefields' three
    // rows whole in view and her Mountain above her seat box; zoomed out as far as it goes (0.325×) the Cub is 0.325 × 4 × 28 dp
    // wide and both battlefields are whole in view, as they are again when the table is fitted from there
    @Test fun theFourTimesBattlefieldFitsAt1440() = battlefieldFits(1440f to 900f)

    // WEB-084, TBL-121, TBL-010, TBL-012: the same in a 1920 × 1080 window, where the Cub also opens wider than the 2× cards before
    // could (56 dp at most: the opening zooms out, never in past 1×)
    @Config(qualifiers = "w1920dp-h1080dp-land-mdpi")
    @Test fun theFourTimesBattlefieldFitsAt1920() = battlefieldFits(1920f to 1080f, openedWiderThan = 2f * 28f)

    private fun battlefieldFits(window: Pair<Float, Float>, openedWiderThan: Float = 0f) {
        start()
        keep()
        clickFromHand("Mountain")
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        clickFromHand("Ember Cub")
        waitUntil("the Cub on Alice's battlefield", along = listOf(bob)) {
            alice.field("Ember Cub").isNotEmpty() && alice.showsOnBattlefield("Ember Cub") && alice.inOwnMain() && alice.settled(this)
        }
        run()
        val (width, height) = window
        val boxes = alice.nodes(hasTestTag(DESKTOP_SEAT_BOX_TAG)).fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top }
        val (bobsBox, alicesBox) = boxes
        fun cub() = alice.battlefieldCard("Ember Cub").fetchSemanticsNode().boundsInRoot
        /** Both battlefields whole in view: neither cut by the table's edges (as tall as each other), Bob's from below the
         * table's top, Alice's Mountain above what floats at the bottom. */
        fun assertBothWhole(what: String) {
            val fields = listOf(alice.battlefieldBounds(bob), alice.battlefieldBounds())
            val mountain = alice.battlefieldCard("Mountain").fetchSemanticsNode().boundsInRoot
            assertTrue(fields[0].top >= bobsBox.top + 2f && kotlin.math.abs(fields[0].height - fields[1].height) < 1f && fields[1].bottom <= height,
                "$what in ${width}x$height: both battlefields whole in view: $fields")
            assertTrue(mountain.bottom <= alicesBox.top + 1f && mountain.top >= fields[1].top, "$what: her Mountain above her seat box: $mountain, box $alicesBox")
        }
        assertBothWhole("the opening")
        assertTrue(cub().width > openedWiderThan + 4f, "the Cub opened wider than $openedWiderThan: ${cub()}")
        /** The table's own step [label] ("Zoom in", "Fit table"), as its accessibility action takes it. */
        fun step(label: String) {
            alice.described("Shared table").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action()
            run()
        }
        repeat(16) { step("Zoom out") }
        assertEquals(.325f * 4f * 28f, cub().width, 1f, "zoomed out as far as it goes (0.325×), the Cub 4× the phone's 28 dp")
        assertBothWhole("the least zoom")
        step("Fit table")
        assertTrue(cub().width > .325f * 4f * 28f + 4f, "fitted: zoomed in from the least zoom as far as the rows allow: ${cub()}")
        assertBothWhole("fitted")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // WEB-017, WEB-078, LOB-066, LOB-162, LOB-163, WEB-031, WEB-089 (owner, desktop playtest 2026-11-14: "Two different ways of showing chat, do we need those?"):
    // Alice folds the dock away; Bob's message lights the top row's chat button, whose click unfolds the dock to its chat,
    // ready to type, with no chat panel over the table (before: the side panel), and the message read there clears the dot.
    // Folded away again, C does the same
    @Test fun theChatButtonOpensTheDocksChat() {
        start()
        val draft = hasContentDescription("Chat message draft")
        alice.tagged("dock-button").performMouseInput { click() }
        waitUntil("Alice's dock folded away") { !alice.shows(hasTestTag("desktop-dock")) }
        bob.described("Chat, ", substring = true).performClick()
        waitUntil("Bob's chat open") { bob.shows(draft) }
        bob.described("Chat message draft").performTextInput("Ready?")
        waitUntil("Bob's draft") { bob.lobby.state.chat.draft?.text == "Ready?" }
        bob.described("Send").performClick()
        waitUntil("Bob's message accepted") { bob.lobby.state.chat.messages.size == 1 }
        bob.described("Close chat").performClick()
        waitUntil("Alice's chat button lit", along = listOf(bob)) { alice.shows(hasContentDescription("Chat, 1 unread messages")) }
        alice.described("Chat, 1 unread messages").performMouseInput { click() }
        waitUntil("the dock's chat unfolded, ready to type: ${alice.screen()}") {
            alice.shows(hasTestTag("desktop-dock")) && alice.shows(draft and isFocused())
        }
        assertTrue(!alice.shows(hasContentDescription("Close chat")), "no chat panel over the table: ${alice.screen()}")
        assertTrue(alice.showsText("Ready?"), "Bob's message in the dock")
        waitUntil("Bob's message read") { alice.lobby.state.chat.unread == 0 }
        // Folded away again, the chat key unfolds it ready to type too
        alice.tagged("dock-button").performMouseInput { click() }
        waitUntil("Alice's dock folded away") { !alice.shows(hasTestTag("desktop-dock")) }
        alice.pressKey("c")
        waitUntil("the dock's chat unfolded by C, ready to type") { alice.shows(hasTestTag("desktop-dock")) && alice.shows(draft and isFocused()) }
        assertTrue(!alice.shows(hasContentDescription("Close chat")), "no chat panel over the table: ${alice.screen()}")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    /** How cyan the glow is at [x], [y] of [picture]: how far its red falls below its green and blue (0 on white or grey). */
    private fun cyanAt(picture: android.graphics.Bitmap, x: Float, y: Float): Int {
        val pixel = picture.getPixel(x.toInt(), y.toInt())
        val red = (pixel shr 16) and 255; val green = (pixel shr 8) and 255; val blue = pixel and 255
        return minOf(green, blue) - red
    }

    /** WEB-015, WEB-074 (owner 2026-11-16): the mouse on Alice's hand card [name] (the [index]th from the left): it is drawn over the
     * others where it lies, neither moved nor turned; its bounds then, and where it lay before. */
    private fun hoverInHand(name: String, index: Int = 0): Pair<androidx.compose.ui.geometry.Rect, androidx.compose.ui.geometry.Rect> {
        waitUntil("Alice's game settled") { alice.settled(this) }
        val resting = alice.handCard(name, index).fetchSemanticsNode().boundsInWindow
        alice.handCard(name, index).performMouseInput { moveTo(center) }
        repeat(3) { run(skip = java.time.Duration.ofMillis(300)) }
        waitUntil("Alice's game settled with the mouse on $name") { alice.settled(this) }
        return alice.handCard(name, index).fetchSemanticsNode().boundsInWindow to resting
    }

    // TBL-117, TBL-168 (owner, desktop playtest 2026-11-14: "No 'playable card' highlight for hand cards like in mobile or all cards
    // are highlight?"), WEB-022, WEB-015, WEB-074: at Alice's Main 1 with no land out, her Mountain may be played and glows around it as
    // on the phone, as far from the card for its size; her Ember Cub, which she can't pay for, doesn't. Each is looked at with
    // the mouse on it, drawn over the others where it lies in the fan (owner 2026-11-16: hovering moves nothing), just above
    // its top; the Cub dealt with no Mountain beside it, whose glow would reach there
    @Test fun onlyThePlayableHandCardGlowsAsOnThePhone() {
        fun lonelyCub(hand: List<String>) = hand.indices.firstOrNull { i ->
            hand[i] == "Ember Cub" && hand.getOrNull(i - 1) != "Mountain" && hand.getOrNull(i + 1) != "Mountain" }
        startGame(aliceDesktop = true, deal = { a, _ -> "Mountain" in hand(a) && lonelyCub(hand(a)) != null })
        bothOpen()
        keep()
        val hand = alice.state.player(alice.me).hand.map { id -> alice.state.obj(id)?.definition?.faces?.first()?.name.orEmpty() }
        val cubIndex = hand.take(lonelyCub(hand) ?: error("no Cub apart from the Mountains: $hand")).count { it == "Ember Cub" }
        fun glow(name: String, index: Int = 0): Pair<Int, Int> {
            val (card, resting) = hoverInHand(name, index)
            assertEquals(resting.top, card.top, 1f, "hovering moves nothing: $resting -> $card")
            val picture = alice.picture()
            // Just above the card's top in its middle (its turn keeps its edge a little lower there than its corner)
            val y = card.top - 4f
            // The battlefield's own colour at the same height at the window's left, away from the cards
            return cyanAt(picture, card.center.x, y) to cyanAt(picture, 20f, y)
        }
        val (mountain, field) = glow("Mountain")
        assertTrue(mountain - field >= 10, "the Mountain glows: $mountain over $field")
        val (cub, cubField) = glow("Ember Cub", cubIndex)
        assertTrue(cub - cubField <= 3, "the Cub doesn't glow: $cub over $cubField")
    }

    // WEB-024, WEB-107, TBL-132, TBL-195, TBL-133, TBL-191 (owner 2026-11-15): on the desktop table nothing clicks a change, so Inspect by Alt held shows a
    // change line's explanation at once with its source: Alice casts her Ash Pup, then Ember Beckoning has the Ring tempt her;
    // Alt held over the Pup shows its Ring-bearer line, "From The Ring" and what a Ring-bearer is, without any click
    @Test fun altInspectExplainsAChangeWithoutAClick() {
        startGame(TestDeck("Ring", listOf(TestCards.mountain to 14, TestCards.pup to 13, TestCards.beckoning to 13)), aliceDesktop = true,
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> listOf("Ash Pup", "Ember Beckoning").all { it in hand(a) } })
        bothOpen()
        keep()
        clickFromHand("Ash Pup")
        waitUntil("the Pup on Alice's battlefield", along = listOf(bob)) { alice.field("Ash Pup").isNotEmpty() && alice.inOwnMain() }
        val pup = alice.field("Ash Pup").single()
        // The fan's next Ash Pup comes to lie under the mouse, and its quick look would cover the fan: the mouse goes up first
        alice.tagged("phase-track").performMouseInput { moveTo(center) }
        run()
        clickFromHand("Ember Beckoning")
        waitUntil("the Ring's temptation", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            arcanum.api.ObjectMark.RingBearer in alice.state.obj(pup)?.marks.orEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        waitUntil("the Ring-bearer's word on Alice's table") {
            alice.settled(this) && alice.shows(hasContentDescription(", Ring-bearer", substring = true))
        }
        alice.battlefieldCard("Ash Pup").performMouseInput { moveTo(center) }
        run()
        assertTrue(alice.key("Alt", true), "the finger key taken")
        waitUntil("the Pup inspected") { alice.shows(hasTestTag("card-inspection")) }
        val bearer = arcanum.api.RulesGlossary.state("ring-bearer")!!.text
        assertTrue(alice.showsText("Ring-bearer: legendary, can't be blocked by creatures with greater power") &&
            alice.showsText("From The Ring") && alice.shows(hasContentDescription("Rule explanation")) && alice.showsText(bearer),
            "the line with its source and explanation, no click: ${alice.screen()}")
        alice.key("Alt", false)
        waitUntil("the Inspect closed with Alt let go") { !alice.shows(hasTestTag("card-inspection")) }
        assertTrue(!alice.refusalSeen, "nothing refused")
    }

    // WEB-015, WEB-073, WEB-016, WEB-018, WEB-019, WEB-081, WEB-024, WEB-085, WEB-031, WEB-088 (owner playtest 2026-11-15): Alice's hand is a fan at the bottom of her
    // desktop table, its cards partly below the window's bottom: a click on a Mountain raises it and a second plays it from the
    // fan. Her Ember Burst's cast panel has its Cast in its bottom right corner as on
    // the main button, which casts it. Held, Ctrl keeps her in Control mode and let go puts back her mode; with another key it
    // is that key's chord. In her next turn her second Mountain stacks on the first: Alt over them lists both one under the
    // other, and the wheel scrolls the list while Alt is held
    @Test fun theHandFanPanelCornerAndHeldKeys() {
        // The deal follows each run's random account ids (per-player random streams since 336be95d5): Bob's Mountain is asked for,
        // as playing along through his turn he plays one if he holds it, else his cleanup's discard waits for him
        startGame(TestDeck.bursts(), aliceDesktop = true,
            deal = { a, b -> hand(a).count { it == "Mountain" } >= 2 && "Ember Burst" in hand(a) && "Mountain" in hand(b) })
        bothOpen()
        keep()
        waitUntil("Alice's game settled") { alice.settled(this) }
        val resting = alice.handCard("Mountain").fetchSemanticsNode().boundsInRoot
        // The card's part in view (its semantics end at the window's bottom) is shorter than a card
        assertTrue(resting.bottom >= 899f && resting.height < resting.width * 1.3f, "partly below the window's bottom: $resting")
        clickFromHand("Mountain")
        waitUntil("the Mountain played from the fan", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        // WEB-019, WEB-081: the cast panel's go-on in its corner, as the main button says it
        clickFromHand("Ember Burst")
        waitUntil("the Burst's cast panel with Cast in its corner") {
            alice.shows(hasContentDescription("Cast panel")) &&
                alice.shows(hasTestTag(PANEL_GO_ON_TAG) and hasContentDescription("Cast", substring = true))
        }
        val panel = alice.described("Cast panel").fetchSemanticsNode().boundsInRoot
        val corner = alice.tagged(PANEL_GO_ON_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(kotlin.math.abs(corner.right - panel.right) < 24f && corner.top >= panel.bottom - 1f,
            "at the panel's bottom right: $corner, $panel")
        alice.described("One more").performMouseInput { click() }
        waitUntil("X at 1") { alice.shows(hasContentDescription("Value 1")) && alice.settled(this) }
        alice.pastMainGuard()
        alice.tagged(PANEL_GO_ON_TAG).performMouseInput { click() }
        waitUntil("Alice's target bar") { alice.showsText("Choose any target") }
        alice.described("${bob.name}, life 20", substring = true).performMouseInput { click() }
        waitUntil("the Burst dealing 1 to Bob", along = listOf(bob)) {
            alice.state.player(bob.me).life == 19 && alice.inOwnMain() && alice.settled(this)
        }
        // WEB-031, WEB-088: Ctrl held is Control mode until it is let go; Ctrl with another key is that key's chord
        val mode = { alice.game?.shown?.settings?.mode }
        val own = mode()
        assertTrue(own != null && own != ResponseMode.FullControl, "Alice not in Control to begin with: $own")
        alice.key("Control", true, ctrl = true)
        repeat(2) { run(skip = java.time.Duration.ofMillis(300)) }
        waitUntil("Control while Ctrl is held") {
            mode() == ResponseMode.FullControl && alice.shows(hasContentDescription("Response mode") and
                androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Control"))
        }
        alice.key("Control", false)
        waitUntil("back to her mode once let go") { mode() == own }
        alice.key("Control", true, ctrl = true)
        alice.key("k", true, ctrl = true)
        alice.key("k", false, ctrl = true)
        repeat(2) { run(skip = java.time.Duration.ofMillis(300)) }
        alice.key("Control", false)
        run()
        assertEquals(own, mode(), "Ctrl+K is a chord, never Control mode")
        // WEB-024, WEB-085: the next turn her second Mountain stacks on the first; Alt held over them lists both, the wheel scrolls them
        alice.pastMainGuard()
        alice.pressKey(" ", shift = true)
        waitUntil("Alice's next Main 1", along = listOf(bob)) { alice.state.turn.number >= 3 && alice.inOwnMain() }
        clickFromHand("Mountain")
        waitUntil("two Mountains on Alice's battlefield", along = listOf(bob)) {
            alice.field("Mountain").size == 2 && alice.inOwnMain() && alice.settled(this)
        }
        alice.battlefieldCard("Mountain").performMouseInput { moveTo(center) }
        run()
        assertTrue(alice.key("Alt", true), "the finger key taken")
        waitUntil("both Mountains inspected, one under the other") {
            alice.shows(hasTestTag(INSPECT_LIST_TAG)) && alice.shows(hasTestTag(INSPECT_SEPARATOR_TAG))
        }
        val line = alice.tagged(INSPECT_SEPARATOR_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(line.width > line.height, "a line across between them: $line")
        alice.tagged(INSPECT_LIST_TAG).performMouseInput { scroll(3f) }
        run()
        val scrolled = alice.tagged(INSPECT_SEPARATOR_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(scrolled.top < line.top - 50f, "the wheel scrolled the list while Alt is held: $line -> $scrolled")
        alice.key("Alt", false)
        waitUntil("the Inspect closed with Alt let go") { !alice.shows(hasTestTag("card-inspection")) }
        assertTrue(!alice.refusalSeen, "nothing refused")
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // WEB-015, WEB-074, WEB-103, ZON-079, ZON-103 (owner 2026-11-16: "a raised card on the desktop hand isn't indicated at all"; hovering is to bring a card
    // to the front only, as on a draft card, and a raised card pops out as a hovered one did, keeping its turn in the fan): the
    // mouse on Alice's Mountain moves nothing; a click raises it: it pops out of the fan, still turned, and stays out after the
    // mouse leaves; a click on her battlefield lowers it back into the fan
    @Test fun aRaisedHandCardPopsOutOfTheFanAndAHoveredOneStays() {
        // The Mountain away from the fan's middle, where a card isn't turned
        startGame(aliceDesktop = true, deal = { a, _ ->
            hand(a).let { h -> "Ember Cub" in h && h.indexOf("Mountain").let { it >= 0 && it != h.size / 2 } } })
        bothOpen()
        keep()
        val (hovered, resting) = hoverInHand("Mountain")
        assertEquals(resting.top, hovered.top, 1f, "hovering doesn't move the card: $resting -> $hovered")
        assertEquals(null, alice.raisedInHand(), "nothing raised by the mouse on it")
        alice.handCard("Mountain").performMouseInput { click() }
        waitUntil("the Mountain raised in Alice's hand") { alice.raisedInHand() == "Mountain" && alice.settled(this) }
        repeat(3) { run(skip = java.time.Duration.ofMillis(300)) }
        val raised = alice.handCard("Mountain").fetchSemanticsNode().boundsInWindow
        assertTrue(raised.top < resting.top - 40f && raised.bottom < 900f, "popped out of the fan, whole in view: $resting -> $raised")
        assertTrue(raised.width > 28f * 5.2f + 4f, "still turned as in the fan, not upright: $raised")
        alice.tagged("phase-track").performMouseInput { moveTo(center) }
        repeat(3) { run(skip = java.time.Duration.ofMillis(300)) }
        assertEquals("Mountain", alice.raisedInHand(), "still out with the mouse gone")
        alice.table().performMouseInput { click() }
        waitUntil("the Mountain lowered into the fan") { alice.raisedInHand() == null && alice.settled(this) }
        assertEquals(resting.top, alice.handCard("Mountain").fetchSemanticsNode().boundsInWindow.top, 1f, "back where it lay")
        assertTrue(!alice.refusalSeen, "nothing refused")
    }

    // TBL-139, TBL-146, WEB-022 (owner 2026-11-16): in her desktop layout's Settings Alice finds "Hand cards: full picture" on and
    // "Battlefield cards: full picture" off; her Ember Twin on the battlefield (with its token copy, the test cards' one card
    // with a picture) shows the app's frame, faintly red as the red card it is (TBL-019, TBL-245). She turns the battlefield's on:
    // back at the table the Twin shows its whole printed card (the test pictures' beige text box low on the card, where the app's
    // frame is its tint; looked at right of the type icons' white chip a full picture has at its bottom left, TBL-236)
    @Test fun theFullPictureSettings() {
        startGame(TestDeck.thirds(TestCards.twin), aliceDesktop = true, deal = { a, _ -> "Mountain" in hand(a) && "Ember Twin" in hand(a) })
        bothOpen()
        keep()
        clickFromHand("Mountain")
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        clickFromHand("Ember Twin")
        waitUntil("the Twin and its copy on Alice's battlefield", along = listOf(bob)) {
            alice.field("Ember Twin").size == 2 && alice.showsOnBattlefield("Ember Twin") && alice.inOwnMain() && alice.settled(this)
        }
        // The mouse away from the cards, so no quick look covers the Twin
        alice.tagged("phase-track").performMouseInput { moveTo(center) }
        // [settle]: the frames of a second first, so a white spot is the frame's and not a picture still coming. Not while
        // waiting for the beige: a wait's every round moving the phones' clock on by a second ran it two hours ahead in a
        // minute's timeout, and its background syncs spent the accounts' lobby limit for the tests after it (2026-11-21)
        // Low on the card, between the type icons and the P/T of the app's frame (TBL-233), right of a full picture's chip
        fun spot(settle: Boolean): Int {
            if (settle) repeat(3) { run(skip = java.time.Duration.ofMillis(300)) }
            val card = alice.battlefieldCard("Ember Twin").fetchSemanticsNode().boundsInWindow
            return alice.picture().getPixel((card.left + card.width * .45f).toInt(), (card.top + card.height * .8f).toInt())
        }
        /** Whether [pixel] is the red card's frame tint (TBL-245), within a few steps in each channel. */
        fun redFrame(pixel: Int): Boolean = org.asyncttwiz.android.CardTints.Red.toArgb().let { tint ->
            listOf(16, 8, 0).all { shift -> kotlin.math.abs(((pixel shr shift) and 255) - ((tint shr shift) and 255)) <= 4 } }
        // how far the spot is towards a printed card's beige text box: its red over its blue (0 on the frame's tint)
        fun textBox(settle: Boolean): Int = spot(settle).let { if (redFrame(it)) 0 else ((it shr 16) and 255) - (it and 255) }
        val frame = spot(settle = true)
        assertTrue(redFrame(frame), "the app's frame on the battlefield, in the red card's tint: ${frame.toUInt().toString(16)}")
        alice.pressKey("?", shift = true)
        waitUntil("the list of keys") { sheetShown() }
        alice.tagged("hotkey-sheet-settings").performClick()
        waitUntil("Alice's settings") { alice.shows(hasTestTag(FULL_PICTURE_BATTLEFIELD_TAG)) && !sheetShown() }
        alice.tagged(FULL_PICTURE_HAND_TAG).performScrollTo().assertIsOn()
        alice.tagged(FULL_PICTURE_BATTLEFIELD_TAG).performScrollTo().assertIsOff()
        alice.tagged(FULL_PICTURE_BATTLEFIELD_TAG).performClick()
        waitUntil("the battlefield's switch on") { runCatching { alice.tagged(FULL_PICTURE_BATTLEFIELD_TAG).assertIsOn() }.isSuccess }
        alice.activity.onBackPressedDispatcher.onBackPressed()
        run()
        if (!alice.shows(hasTestTag("phase-track"))) alice.openGame(game, this)
        waitUntil("Alice's table") { alice.shows(hasTestTag("phase-track")) && alice.game?.shown != null && alice.settled(this) }
        alice.tagged("phase-track").performMouseInput { moveTo(center) }
        waitUntil("the Twin's whole printed card on the battlefield") { textBox(settle = false) >= 12 }
        assertEquals(emptyList(), alice.leaks.leaks)
    }

    // WEB-035, WEB-033, WEB-034: from the list of keys Alice opens Settings and gives the main button N; the server keeps it
    // for her account; back at the table Space no longer goes on and N does
    @Test fun aReboundKeyActsOnTheTable() {
        start()
        alice.pressKey("?", shift = true)
        waitUntil("the list of keys") { sheetShown() }
        alice.tagged("hotkey-sheet-settings").performClick()
        waitUntil("Alice's keyboard settings") { alice.shows(hasTestTag("keyboard-shortcuts")) && !sheetShown() }
        alice.tagged(hotkeyRowTag(HotkeyAction.Main)).performScrollTo().performClick()
        waitUntil("the row waiting for a key") { alice.showsText("Press a key… Esc cancels") }
        alice.pressKey("n")
        waitUntil("N on the main button's row") { alice.shows(hasContentDescription("Main button: N")) }
        waitUntil("the server keeping Alice's key") {
            runBlocking { org.asyncttwiz.android.AccountApi(E2eStack.origin, E2eHttp.client()).use { it.accountSettings(alice.account.token) } }.keyBindings ==
                mapOf("main" to "N")
        }
        alice.activity.onBackPressedDispatcher.onBackPressed()
        run()
        if (!alice.shows(hasTestTag("phase-track"))) alice.openGame(game, this)
        waitUntil("Alice's table") { alice.shows(hasTestTag("phase-track")) && alice.game?.shown != null }
        keep()
        waitUntil("Alice's game settled") { alice.settled(this) && alice.stepArrow() != null }
        alice.pastMainGuard()
        alice.pressKey(" ")
        repeat(3) { run(skip = java.time.Duration.ofMillis(400)) }
        assertTrue(alice.inOwnMain(), "Space does nothing now")
        alice.pastMainGuard()
        alice.pressKey("n")
        waitUntil("Alice past her Main 1 after N") { alice.state.turn.step != TurnStep.PrecombatMain || alice.state.turn.active != alice.me }
        assertEquals(emptyList(), alice.leaks.leaks)
    }
}
