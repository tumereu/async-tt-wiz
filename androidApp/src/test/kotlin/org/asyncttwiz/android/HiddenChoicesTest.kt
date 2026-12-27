package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.input.Input
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.appui.AppPlatform
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * TBL-250, TBL-251, SYS-212, SYS-213, SYS-214 (owner, 2026-12-24): cards to pick for the open choice out of the battlefields' view: the violet glow
 * with their count at the window's border toward them, and "Pan to show choices" (Settings → Table, off by default), with which the table
 * pans to them by itself and back. Alice's table at the owner's phone's size, her cast panel covering her land row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h792dp-port-mdpi")
class HiddenChoicesTest {
    @get:Rule val compose = createComposeRule()
    private val inHand = listOf(Choices.FORK, Choices.STONE, Choices.GOAT, Choices.PUP, Choices.WHELP, Choices.REBUKE)
    /** The other cards Alice draws are Mountains (the fixture's shuffle leaves the deck's own copies of [inHand] deeper in her library). */
    private val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = inHand + List(24) { "Mountain" }, aliceHand = inHand,
        bobCards = listOf(Choices.ELF_BEAR, Choices.OX_HUMAN))))
    private val toolkit get() = kit.toolkit
    private val setting get() = PanToChoicesPreferences(AppPlatform.current)

    @Before fun off() { setting.enabled = false }
    @After fun forget() { setting.enabled = false; AutomatumBoards.reset() }

    /** Alice's third Main 1, Autotap off (she taps what pays): three Mountains played, her Ember Fork and Stone (free mana rocks), Lone Goat
     * and Ash Pup cast, an Ember Whelp ({1}{R}) and an Ember Rebuke ({3}{R}: exile target creature) in her hand; Bob cast his Elf Bear and
     * Ox Human in his first turn. */
    private fun board() {
        kit.bobMain = { s ->
            val next = listOf(Choices.ELF_BEAR, Choices.OX_HUMAN).firstNotNullOfOrNull { name ->
                kit.scenario.cards(s, kit.other, s.player(kit.other).hand, name).firstOrNull()
                    ?.takeIf { kit.scenario.cards(s, kit.other, s.battlefield, name).isEmpty() }
            }
            if (next != null) kit.bob.send(kit.scenario.cast(s, kit.other, Input.Cast(kit.other, next)))
            next != null
        }
        kit.opening()
        kit.playLand()
        repeat(2) {
            val turn = kit.state().turn.number
            assertTrue(toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
            kit.playOn("Alice's next Main 1", rounds = 40) { kit.aliceMain() && kit.state().turn.number > turn }
            kit.playLand()
        }
        for (name in listOf(Choices.FORK, Choices.STONE, Choices.GOAT, Choices.PUP)) {
            val card = kit.atw(kit.hand(name).first())
            assertTrue(toolkit.cast.start(card), "$name is cast: ${toolkit.error}")
            kit.playOn("$name on the battlefield") { card in kit.field(name).map(kit::atw) && kit.aliceMain() }
        }
        assertEquals(listOf(3, 2), listOf(mountains.size, bobs.size), "her Mountains and Bob's creatures")
        toolkit.cast.autotap = false
    }
    private val mountains: Set<String> get() = kit.field("Mountain").map(kit::atw).toSet()
    private val bobs: Set<String> get() = listOf(Choices.ELF_BEAR, Choices.OX_HUMAN).flatMap { kit.field(it, kit.other) }.map(kit::atw).toSet()

    private fun render(landscape: Boolean = false) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize()) {
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, landscape, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }
    private fun settle() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }

    /** Casts the card named [name] from the hand: its cast panel or target bar opens. */
    private fun cast(name: String) {
        compose.runOnIdle { assertTrue(toolkit.cast.start(kit.atw(kit.hand(name).first())), "the cast begins: ${toolkit.error}") }
        settle()
        assertTrue(toolkit.cast.open, "the cast is open")
    }
    private fun cancel() { compose.runOnIdle { toolkit.cast.cancel() }; settle() }

    private fun glow(side: WindowSide) = compose.onAllNodesWithTag(hiddenChoicesTag(side), useUnmergedTree = true).fetchSemanticsNodes()
    /** The glow's count at each side it shows on. */
    private fun counts(): Map<WindowSide, Int> = listOf(WindowSide.Left, WindowSide.Right, WindowSide.Top, WindowSide.Bottom).mapNotNull { side ->
        glow(side).singleOrNull()?.let { node -> side to node.config[SemanticsProperties.Text].single().text.removePrefix("+").toInt() }
    }.toMap()
    private fun hidden(vararg sides: Pair<WindowSide, Int>): Map<WindowSide, Int> = sides.toMap()
    private fun castPanel(): Rect = compose.onNodeWithContentDescription("Cast panel").fetchSemanticsNode().boundsInRoot
    /** Where the battlefield cards [ids] lie on Alice's portrait table as it is panned now. */
    private fun places(ids: Set<String>): List<TableBounds> = kit.alice.play().let { play ->
        TablePresentation.scene(kit.f.game, play, kit.f.a, 360f, 792f, false, toolkit.layoutState.value, handRow = HandRow.cards(play, kit.f.a),
            appearance = PhoneCardAppearance).items.filter { it.battlefieldCard && it.cardId in ids }.map { it.bounds }
    }
    private var camera: TableCamera
        get() = toolkit.layoutState.value.camera
        set(value) { compose.runOnIdle { toolkit.layoutState.value = toolkit.layoutState.value.copy(camera = value) }; settle() }

    // TBL-250, TBL-251: her Mountains lie under the cast panel: the glow is at the panel's top edge with their count; with the panel hidden by its eye
    // they are in view and nothing glows; zoomed in, those below and right of the table's own borders glow there
    @Test fun sourcesUnderTheCastPanelGlowAtItsTopEdge() {
        board()
        render()
        assertEquals(hidden(), counts(), "no choice, no glow")
        cast(Choices.WHELP)
        assertEquals(5, toolkit.cast.payableSources().size, "her Mountains and her rocks")
        val top = castPanel().top
        assertTrue(places(mountains).all { it.center.y > top }, "under the panel ($top): ${places(mountains)}")
        assertEquals(hidden(WindowSide.Bottom to 3), counts())
        val badge = glow(WindowSide.Bottom).single().boundsInRoot
        assertTrue(badge.bottom <= top && badge.bottom > top - 12f, "its count just above the panel's top edge ($top): $badge")
        captureShot("$SCREENSHOTS/hidden-choices/under-the-panel.png", "Alice casts an Ember Whelp with Autotap off: three of the five sources she could tap, " +
            "her Mountains, lie under the cast panel, so the panel's top edge glows violet with \"+3\".")
        compose.onNode(hasContentDescription("Hide cast panel") and hasClickAction(), useUnmergedTree = true).performClick()
        settle()
        assertEquals(hidden(), counts(), "in view with the panel hidden")
        camera = TableCamera(-87f, -10f, 2f)
        assertEquals(hidden(WindowSide.Bottom to 3, WindowSide.Right to 2), counts())
        captureShot("$SCREENSHOTS/hidden-choices/panel-hidden.png", "The same cast with its panel hidden by the eye and the table zoomed in on the creatures: " +
            "her three Mountains lie below and her two mana rocks to the right, so the battlefields' own borders glow there with \"+3\" and \"+2\".")
        cancel()
        assertEquals(hidden(), counts(), "cancelled, nothing is left to pick")
    }

    // TBL-250, TBL-251: legal targets left of and above the zoomed-in table, the glows following as it is panned
    @Test fun targetsPastTheTablesEdgesGlowThere() {
        board()
        render()
        cast(Choices.REBUKE)
        assertTrue(toolkit.cast.targeting, "the target is picked on the table")
        assertEquals(hidden(), counts(), "all four creatures in view")
        camera = TableCamera(60f, 20f, 2f)
        assertEquals(hidden(WindowSide.Left to 4), counts())
        captureShot("$SCREENSHOTS/hidden-choices/targets-to-the-left.png", "Alice picks a target for her Ember Rebuke with the table zoomed in on her mana rocks: " +
            "all four creatures she could exile, hers and Bob's, lie to the left, so the left border glows violet with \"+4\".")
        camera = TableCamera(-87f, 84f, 2f)
        assertEquals(hidden(WindowSide.Top to 2), counts())
        captureShot("$SCREENSHOTS/hidden-choices/targets-above.png", "She pans on to her own creatures, now in view with their violet target frames: of Bob's two " +
            "creatures one lies above the battlefields' view and less than half of the other shows, so its top border glows with \"+2\".")
        camera = TableCamera(-87f, 40f, 2f)
        assertEquals(hidden(WindowSide.Top to 1), counts(), "one of Bob's in view again")
    }

    // TBL-250, TBL-251, STK-044: in landscape the panel stands at the left, narrower than the table: it glows from its top and right edges, the
    // sides the table shows beside, its count at the top (owner, 2026-12-25)
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun inLandscapeThePanelGlowsFromItsSides() {
        board()
        render(landscape = true)
        cast(Choices.WHELP)
        assertEquals(hidden(WindowSide.Bottom to 3), counts())
        val panel = castPanel()
        val badge = glow(WindowSide.Bottom).single().boundsInRoot
        assertTrue(badge.bottom <= panel.top && badge.center.x < panel.right, "at the panel's top edge ($panel): $badge")
        captureShot("$SCREENSHOTS/hidden-choices/landscape.png", "In landscape Alice casts an Ember Whelp with Autotap off: the cast panel stands at the left over her " +
            "three Mountains, so its own top and right edges glow, with \"+3\" at the top; her mana rocks to its right are in view.")
    }

    // SYS-212, SYS-005: Settings → Table → "Pan to show choices", off by default; a tap turns it on, kept on the device
    @Test fun theSettingIsOffByDefault() {
        compose.setContent { ScreenTheme { Column(Modifier.fillMaxSize()) { SettingsSection("Table") { PanToChoicesSetting() } } } }
        compose.onNodeWithText("Pan to show choices").assertExists()
        compose.onNodeWithTag("pan-to-choices-setting").assertIsOff()
        assertFalse(setting.enabled)
        compose.onNodeWithTag("pan-to-choices-setting").performClick()
        compose.onNodeWithTag("pan-to-choices-setting").assertIsOn()
        assertTrue(setting.enabled, "kept on the device")
        captureShot("$SCREENSHOTS/settings/pan-to-choices.png", "Settings → Table: the \"Pan to show choices\" switch (off by default), turned on, with a line saying what it does.")
    }

    // SYS-150, SYS-212: with the setting off opening the panel and closing it moves nothing
    @Test fun withTheSettingOffNothingMoves() {
        board()
        render()
        cast(Choices.WHELP)
        assertEquals(TableCamera(), camera)
        cancel()
        assertEquals(TableCamera(), camera)
    }

    // SYS-212, SYS-213, SYS-214, SYS-150: with it on the table pans up as the cast panel opens, until the sources she could tap stand above it, stays
    // there as she taps one, and pans back to where she had it once the cast is cancelled
    @Test fun theTablePansToTheSourcesAndBack() {
        setting.enabled = true
        board()
        render()
        val mine = TableCamera(y = -20f)
        camera = mine
        captureShot("$SCREENSHOTS/hidden-choices/pan-before.png", "\"Pan to show choices\" is on: Alice's table before she casts, her three Mountains at the bottom left.")
        cast(Choices.WHELP)
        val top = castPanel().top
        assertTrue(camera.y > mine.y, "panned up: $camera")
        assertEquals(mine.zoom, camera.zoom)
        assertEquals(5, places(toolkit.cast.payableSources()).count { it.bottom <= top }, "above the panel ($top): ${places(toolkit.cast.payableSources())}")
        assertEquals(hidden(), counts(), "none is out of view")
        captureShot("$SCREENSHOTS/hidden-choices/pan-after.png", "She casts an Ember Whelp with Autotap off: as the cast panel opened the table panned up by itself, " +
            "just enough that her Mountains, which it would cover, stand above it with her other sources.")
        val there = camera
        kit.tap(kit.item(mountains.first()))
        settle()
        assertTrue(toolkit.cast.paySources().any { it in mountains }, "the tapped Mountain pays")
        assertEquals(there, camera, "not back between steps")
        cancel()
        assertEquals(mine, camera, "back where she had it")
    }

    // TBL-250, SYS-212 (owner, 2026-12-27): the Whelp's {1}{R} paid with her two rocks, the Mountains she could still tap under the panel no longer count: no
    // glow and no pan to them; one rock taken out again, they do
    @Test fun aCompletePaymentHasNothingLeftToPick() {
        board()
        render()
        cast(Choices.WHELP)
        assertEquals(hidden(WindowSide.Bottom to 3), counts())
        val rocks = (toolkit.cast.payableSources() - mountains).toList()
        for (rock in rocks) { compose.runOnIdle { toolkit.tapSource(rock) }; settle() }
        assertTrue(toolkit.cast.paid, "paid with ${toolkit.cast.paySources()}")
        assertEquals(hidden(), counts(), "paid: nothing left to pick")
        compose.runOnIdle { setting.enabled = true; toolkit.tapSource(rocks.first()) }
        settle()
        assertEquals(1, toolkit.cast.paySources().size, "one taken out")
        assertTrue(toolkit.choicePicks(kit.alice.play()).containsAll(mountains), "the Mountains count again")
        compose.runOnIdle { toolkit.tapSource(rocks.first()) }
        settle()
        assertEquals(emptySet(), toolkit.choicePicks(kit.alice.play()))
    }

    // SYS-214: her own pan while the panel is open wins: the table stays where she left it
    @Test fun herOwnPanWins() {
        setting.enabled = true
        board()
        render()
        cast(Choices.WHELP)
        assertTrue(camera.y > 0f, "panned up: $camera")
        val there = camera
        compose.onNodeWithContentDescription("Shared table").performTouchInput {
            down(percentOffset(.5f, .2f)); repeat(6) { moveBy(Offset(0f, 12f)) }; up()
        }
        settle()
        val hers = camera
        assertTrue(hers.y < there.y, "she panned down: $hers from $there")
        kit.tap(kit.item(mountains.first()))
        settle()
        assertTrue(toolkit.cast.paySources().isNotEmpty(), "the tapped Mountain pays")
        assertEquals(hers, camera, "no more pans for this cast")
        cancel()
        assertEquals(hers, camera, "and none back")
    }

    // SYS-214, TBL-121: in landscape a table never moved opens on the whole table: panned to a choice and back, it counts as never moved
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun aTableNeverMovedGoesBackToItsOpeningView() {
        setting.enabled = true
        board()
        render(landscape = true)
        cast(Choices.WHELP)
        assertTrue(camera != TableCamera(), "panned to the Mountains the panel covers")
        assertEquals(hidden(), counts())
        cancel()
        assertEquals(TableCamera(), camera)
    }
}
