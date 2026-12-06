package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.EdgeToEdgePreferences
import org.asyncttwiz.appui.AppPlatform
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-11-11 ("More vertical room on the phone table"): in portrait the other player's hand is a small fan of card
 * backs with its count in their life and pile row, the battlefields taking its old row; their hand's cards revealed still
 * open in the reveal panel. Settings → Table → "Edge to edge" (off by default) draws the table into the camera's strip.
 */
class TableRoomTest : E2e() {
    private val inPanel = hasAnyAncestor(hasContentDescription("Reveal"))
    private fun deck() = TestDeck("Exposures", listOf(TestCards.mountain to 20, TestCards.exposure to 20))

    /** The other player's hand cards on [player]'s table: card backs. */
    private fun backs(player: E2ePlayer, owner: E2ePlayer) =
        player.nodes(hasContentDescription("Covered card, owner ${owner.name}, ", substring = true)).fetchSemanticsNodes().map { it.boundsInRoot }

    // ZON-001, ZON-125, ZON-127, TRN-034, HIS-110: on Alice's table Bob's hand is a fan of card backs in his row, after his piles and level with
    // his life square, his battlefield starting under that row; Alice casts Ember Exposure ("Target player reveals their
    // hand") at Bob: his hand's cards open in her reveal panel, the fan stays in his row
    @Test fun theOtherPlayersHandIsAFanInTheirRowAndItsRevealOpensInAPanel() {
        startGame(deck(), deck(), deal = { a, _ -> "Ember Exposure" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        val life = alice.described("${bob.name}, life 20", substring = true).fetchSemanticsNode().boundsInRoot
        val exile = alice.described("${bob.name} exile,", substring = true).fetchSemanticsNode().boundsInRoot
        val handSize = bob.state.player(bob.me).hand.size
        val cards = backs(alice, bob)
        assertEquals(handSize, cards.size, "his whole hand as card backs: ${alice.screen()}")
        assertTrue(cards.all { it.left > exile.right && it.center.y > life.top && it.center.y < life.bottom }, "in his row after his piles: $cards")
        assertTrue(alice.battlefieldBounds(bob).top >= life.bottom, "his battlefield under his row: ${alice.battlefieldBounds(bob)}")

        val names = bob.state.player(bob.me).hand.mapNotNull { cardName(bob.state, it) }
        alice.playFromHand("Ember Exposure", this)
        waitUntil("Alice's target bar") { alice.shows(hasText("Choose target player") and isHeading()) }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("Bob's hand in Alice's reveal panel", along = listOf(bob)) {
            alice.showsText("revealed · Ember Exposure", substring = true) && alice.shown.reveal != null
        }
        for (name in names.distinct()) assertTrue(alice.shows(hasContentDescription(name, substring = true) and inPanel),
            "$name in the panel: ${alice.screen()}")
        assertEquals(handSize, backs(alice, bob).size, "the fan stays in his row")
        alice.revealOk()
        waitUntil("Alice's panel closed") { !alice.showsRevealOk() }
    }

    // SYS-085: "Edge to edge" is off by default; Alice turns it on in Settings → Table (Settings itself stays clear of the
    // camera's strip), and once she opens the game her screen asks for the table edge to edge
    @Test fun edgeToEdgeTakesTheCameraStripOnTheTable() {
        EdgeToEdgePreferences(AppPlatform.current).enabled = false
        startGame()
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-SETTINGS")) }
        alice.tagged("menu-SETTINGS").performClick()
        waitUntil("Alice's settings") { alice.shows(hasTestTag("edge-to-edge-setting")) }
        assertTrue(alice.shows(hasTestTag("edge-to-edge-setting") and isOff()), "off by default")
        alice.tagged("edge-to-edge-setting").performScrollTo().performClick()
        waitUntil("the switch on") { alice.shows(hasTestTag("edge-to-edge-setting") and isOn()) }
        assertTrue(EdgeToEdgePreferences(AppPlatform.current).enabled, "kept on the device")
        assertFalse(alice.edgeToEdge, "not outside the table")
        alice.activity.onBackPressedDispatcher.onBackPressed()
        bothOpen()
        waitUntil("Alice's table edge to edge") { alice.edgeToEdge }
        EdgeToEdgePreferences(AppPlatform.current).enabled = false
    }

    // SYS-079, SYS-210 (owner, 2026-11-29, a player's request): on Alice's phone with button navigation, "Hide navigation buttons"
    // is off by default; she turns it on in Settings → Table: her table hides the navigation bar and takes its strip; turned off,
    // the table shows the bar and ends above it
    @Test fun hideNavigationButtonsHidesTheBarOnTheTable() {
        val preference = org.asyncttwiz.android.HideNavigationPreferences(AppPlatform.current)
        preference.enabled = false
        startGame()
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-SETTINGS")) }
        alice.tagged("menu-SETTINGS").performClick()
        waitUntil("Alice's settings") { alice.shows(hasTestTag("hide-navigation-setting")) }
        assertTrue(alice.shows(hasTestTag("hide-navigation-setting") and isOff()), "off by default")
        alice.tagged("hide-navigation-setting").performScrollTo().performClick()
        waitUntil("the switch on") { alice.shows(hasTestTag("hide-navigation-setting") and isOn()) }
        assertTrue(preference.enabled, "kept on the device")
        alice.activity.onBackPressedDispatcher.onBackPressed()
        bothOpen()
        // A navigation bar of 48 dp at the bottom of Alice's window, as a phone with three buttons has
        val density = alice.activity.resources.displayMetrics.density
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(alice.activity.window, false)
        androidx.core.view.ViewCompat.dispatchApplyWindowInsets(alice.activity.window.decorView,
            androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),
                androidx.core.graphics.Insets.of(0, 0, 0, (48 * density).toInt())).build())
        fun bottom() = alice.tagged("screen-content").fetchSemanticsNode().boundsInRoot.bottom
        waitUntil("Alice's table hides the bar") { alice.tableShown && alice.hidesNavigation && !alice.navigationBarOnTable }
        run()
        val whole = bottom()
        assertEquals(alice.activity.window.decorView.height.toFloat(), whole, 2f, "the table takes the bar's strip too")
        preference.enabled = false
        waitUntil("Alice's table shows the bar") { alice.navigationBarOnTable }
        waitUntil("the table ends above the bar") { kotlin.math.abs(bottom() - (whole - 48 * density)) < 1f }
    }

    // SYS-085, SYS-210, TRN-065, TRN-142 (owner, 2026-12-06: after a concession the table dropped Edge to edge and showed the
    // navigation buttons): with Edge to edge and Hide navigation buttons on, Alice concedes: her table with the result over its
    // final board is still the table, edge to edge with the bar hidden; so is the table she opens again from the Games list
    @Test fun anEndedGamesTableStaysEdgeToEdgeWithTheBarHidden() {
        val edge = EdgeToEdgePreferences(AppPlatform.current)
        val hide = org.asyncttwiz.android.HideNavigationPreferences(AppPlatform.current)
        edge.enabled = true
        hide.enabled = true
        try {
            startGame()
            bothOpen()
            bothKeep(bobAway = false)
            waitUntil("Alice's running table edge to edge with the bar hidden") { alice.edgeToEdge && alice.tableShown && !alice.navigationBarOnTable }
            alice.tap("Table actions")
            waitUntil("Alice's table actions") { alice.showsText("Concede") }
            alice.text("Concede").performClick()
            waitUntil("the Concede dialog") { alice.showsText("You lose this game at once.") }
            alice.text("Concede").performClick()
            val dialog = hasTestTag(org.asyncttwiz.android.GAME_END_DIALOG_TAG)
            waitUntil("Alice's result over her table", along = listOf(bob)) {
                alice.shows(dialog) && alice.lobby.state.detail?.lifecycle == org.asyncttwiz.protocol.GameLifecycle.LOBBY
            }
            run(skip = java.time.Duration.ofSeconds(2))
            assertTrue(alice.shows(dialog) && !alice.shows(hasTestTag("lobby-history-tab")), "still at the table")
            assertTrue(alice.edgeToEdge, "the ended game's table still edge to edge")
            assertTrue(alice.tableShown && !alice.navigationBarOnTable, "the ended game's table still hides the bar")
            // TRN-142: opened again from the Games list, its table (the dialog over the final board) is the table too
            alice.lobby.back()
            waitUntil("Alice off the table") { !alice.shows(dialog) }
            assertFalse(alice.edgeToEdge || alice.tableShown, "the Games list is not the table")
            waitUntil("Alice's Games list or menu") { alice.showsText(game.gameName) || alice.shows(hasTestTag("menu-GAMES")) }
            if (!alice.showsText(game.gameName)) alice.tagged("menu-GAMES").performClick()
            waitUntil("the game in Alice's Games list") { alice.showsText(game.gameName) }
            alice.nodes(hasText(game.gameName))[0].performScrollTo().performClick()
            waitUntil("Alice's ended table again, edge to edge with the bar hidden") {
                alice.shows(dialog) && !alice.shows(hasTestTag("lobby-history-tab")) && alice.edgeToEdge && alice.tableShown &&
                    !alice.navigationBarOnTable
            }
        } finally {
            edge.enabled = false
            hide.enabled = false
        }
    }
}
