package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.After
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

/** Owner, 2026-12-31, on Alice's table: each cost of an equip that may be paid with {0} is a chip of its own (TBL-257), and a land that can't enter the
 * battlefield keeps its greyed Play (TBL-252). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class OwnerAnswersScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private var deck = emptyList<String>()
    private val kit by lazy { EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = deck))) }
    private val toolkit get() = kit.toolkit
    private val bubbles = RefusalBubbles()
    private var version by mutableIntStateOf(0)

    @After fun forget() = AutomatumBoards.reset()

    private fun render() {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes, LocalRefusalBubbles provides bubbles) {
                        Box(Modifier.fillMaxSize()) {
                            version
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                            RefusalBubbleOverlay(bubbles, Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun castFree(name: String): String {
        val card = kit.atw(kit.hand(name).first())
        assertTrue(toolkit.cast.start(card), "$name is cast: ${toolkit.error}")
        kit.playOn("$name on the battlefield") { card in kit.field(name).map(kit::atw) && kit.aliceMain() }
        return card
    }

    // TBL-257, TBL-124, CR 118.9b: with one Mountain the Sabre's chips are "Equip {2}", greyed, and "Equip {0}", which asks for its target only
    @Test fun anEquipThatMayBeFreeHasAChipForEachCost() {
        deck = listOf(Choices.FORGEHAND, Choices.SABRE, "Mountain")
        kit.opening()
        kit.playLand()
        castFree(Choices.FORGEHAND)
        val sabre = castFree(Choices.SABRE)
        render()
        kit.tap(kit.item(sabre))
        version++
        compose.waitForIdle()
        assertEquals(listOf("Equip {2}" to false, "Equip {0}" to true), toolkit.abilities(kit.alice.play(), sabre)?.map { it.text to it.legal })
        compose.onNodeWithContentDescription("Equip {2} (Not enough mana.)").assertExists()
        captureShot("$SCREENSHOTS/chips/equip-free-cost.png",
            "Alice tapped her Ember Sabre while her Ember Forgehand lets her pay {0} for her first equip each turn: each cost is a chip of its own, Equip {2} greyed because she has one Mountain, and Equip {0}.")
        toolkit.activateChip(1)
        assertTrue(toolkit.cast.targeting, "its target is asked at once, no cost: ${toolkit.error}")
    }

    // TBL-252, ZON-112, TBL-212, CR 116.2a: the Pass in her graveyard, raised in her hand row, has its Play greyed beside its other use; a tap on it shakes
    // the chip, saying why, and plays nothing
    @Test fun aLandThatCantEnterKeepsItsGreyedPlay() {
        deck = listOf(Choices.PASS, Choices.DIGGER, Choices.TURNKEY)
        kit.opening()
        val pass = kit.atw(kit.hand(Choices.PASS).first())
        assertTrue(toolkit.cast.start(pass), "the Pass is played: ${toolkit.error}")
        kit.playOn("the Pass on the battlefield") { pass in kit.field(Choices.PASS).map(kit::atw) && kit.aliceMain() }
        castFree(Choices.DIGGER)
        castFree(Choices.TURNKEY)
        val sacrifice = toolkit.cardPlays(kit.alice.play())!!.of(pass).single { it.text.startsWith("Sacrifice") }
        assertTrue(toolkit.play(pass, sacrifice), "sacrificed: ${toolkit.error}")
        kit.playOn("the Pass in the graveyard") { kit.state().player(kit.me).graveyard.any { kit.atw(it) == pass } && kit.aliceMain() }
        render()
        kit.tap(kit.scene().items.single { it.id == "handRow/$pass" })
        assertEquals(pass, toolkit.hand.raised, "raised: it has another use")
        version++
        compose.waitForIdle()
        assertEquals(listOf("Play" to false, "Activate" to true), assertNotNull(toolkit.hand.chips).chips.map { it.name to it.affordable })
        val tip = kit.alice.device.session.tip
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Way Play").performTouchInput { click() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertEquals("It can't enter the battlefield.", assertNotNull(bubbles.bubble).text)
        assertEquals(pass, toolkit.hand.raised, "still raised")
        assertEquals(tip, kit.alice.device.session.tip, "nothing sent")
        captureShot("$SCREENSHOTS/chips/land-cant-enter.png",
            "Alice may play lands from her graveyard, but her Ash Turnkey keeps cards there from entering the battlefield: she raised her Sunken Pass in her hand row and tapped its greyed Play chip, which only shook, a small dark bubble saying \"It can't enter the battlefield.\"")
        assertNull(toolkit.error)
    }
}
