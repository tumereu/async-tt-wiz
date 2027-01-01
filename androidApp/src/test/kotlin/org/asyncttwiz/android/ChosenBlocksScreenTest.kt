package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CMB-108 (CR 509.1a): Alice's Ember Drill has her choose how Bob's creatures block this turn: her table turns to his side and declares
 * blockers with his creatures as with her own, his waits, saying so.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class ChosenBlocksScreenTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private val elf = EngineGameFixture.Choices.ELF
    private val drill = EngineGameFixture.Choices.DRILL
    private val goat = EngineGameFixture.Choices.GOAT
    private val k = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(elf, drill), bobCards = listOf(goat),
        aliceHand = listOf(elf, elf, drill))))

    private var phone by mutableStateOf("" to 0)

    /** [viewer]'s table drawn afresh from their live board. */
    private fun show(viewer: String) {
        val first = phone.first.isEmpty()
        phone = viewer to phone.second + 1
        if (first) compose.setContent {
            val (who, n) = phone
            val game = if (who == k.f.a) k.alice else k.bob
            val routes = if (who == k.f.a) k.routes else k.bobRoutes
            val toolkit = if (who == k.f.a) k.drawn else k.bobToolkit
            androidx.compose.runtime.key(who, n) {
                MaterialTheme {
                    NoRipples {
                        CompositionLocalProvider(LocalEngineRoutes provides routes) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(k.f.game, game.play(), routes.seat, false, Modifier.fillMaxSize(), connected = true, onIntent = toolkit::handle,
                                    toolkit = toolkit, runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true,
                                        waitingLine = routes.waitingLine(game.play()),
                                        controlLine = routes.controlLine(emptyMap()), account = who.takeIf { it != routes.seat }))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun workOut() {
        k.drawn.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
    }

    private fun cast(card: String) {
        val held = k.atw(k.hand(card).first())
        assertTrue(k.toolkit.cast.start(held), "$card is cast: ${k.toolkit.error}")
        k.playOn("$card resolved") { k.hand(card).none { k.atw(it) == held } && k.aliceMain() }
    }

    /** Bob has two Goats; Alice cast two hasty Elves and her Drill and attacks with both; the blocks are awaited. */
    private fun choosing(): Pair<List<String>, List<String>> {
        k.bobMain = { s ->
            if (k.scenario.cards(s, k.other, s.battlefield, goat).size == 2) false else {
                val card = k.scenario.cards(s, k.other, s.player(k.other).hand, goat).first()
                k.bob.send(k.scenario.cast(s, k.other, arcanum.engine.input.Input.Cast(k.other, card))); true
            }
        }
        k.opening()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        k.playOn("Alice's second turn", rounds = 40) { k.aliceMain() && k.state().turn.number >= 3 }
        k.bobMain = null
        cast(elf); cast(elf); cast(drill)
        k.toAttacks()
        workOut()
        val elves = k.field(elf).map(k::atw)
        assertTrue(k.toolkit.stage(k.alice.play(), elves, null), "both staged")
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (2)")
        k.playOn("the blocks awaited on both phones") {
            listOf(k.alice, k.bob).all { it.device.model.engine.turn.step == TurnStep.DeclareBlockers }
        }
        workOut()
        return elves to k.field(goat, k.other).map(k::atw)
    }

    // CMB-108, CMB-034, CMB-079, CMB-095, TRN-151, TRN-155: Alice's table has the block screen with Bob's Goats, Bob's waits with nothing to declare or assume; she
    // can't leave a Goat out; her Block (2) makes them block as Bob's blockers
    @Test fun aliceChoosesHowBobsCreaturesBlock() {
        val (elves, goats) = choosing()
        val alices = assertNotNull(AutomatumBoards.combat(k.alice.play())).choices
        assertEquals(k.f.a to k.f.b, alices.declaring to alices.side)
        assertEquals(k.f.b, k.routes.seat, "her table is drawn from Bob's side")
        assertEquals("You choose Bob's blocks", k.routes.controlLine(emptyMap()))
        assertTrue(k.hand(goat, k.other).none { k.alice.play().engine!!.visible(it) }, "his hand stays hidden from her")
        val his = k.scene().items.filter { it.zone == org.asyncttwiz.protocol.PlayZone.HAND && it.kind == TableItemKind.CARD && it.owner == k.f.b }
        assertTrue(his.isNotEmpty() && his.all { it.covered && it.value.isEmpty() && "Goat" !in it.label }, "and is drawn face down: $his")
        val held = k.atw(k.hand(goat, k.other).first())
        assertEquals("Covered card", TablePresentation.inspection(k.alice.play(), k.f.b, held)?.name, "nor does holding a card show it")
        assertFalse(CastController.ownHand(k.alice.play(), held, k.f.b))
        assertEquals(CombatDeclaring.Blockers, k.drawn.declaring(k.alice.play()))
        assertNull(k.bobToolkit.declaring(k.bob.play()), "Bob declares nothing")
        assertEquals(goats.toSet(), k.drawn.combat.blockable(k.alice.play(), k.f.b, false))
        assertTrue(k.bobToolkit.combat.blockable(k.bob.play(), k.f.b, false).isEmpty())
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.YourBlocks), k.bob.device.status, "a wait without an Assume")
        val waits = assertNotNull(k.bobRoutes.waitingLine(k.bob.play()))
        assertTrue(waits.endsWith(" is choosing your blocks"), waits)
        assertTrue(assertNotNull(k.bobRoutes.quietWait()).endsWith(" is choosing…"))
        show(k.f.a)
        captureShot("$SCREENSHOTS/chosen-blocks/1-choosing-alice.png",
            "Alice's phone: she cast Ember Drill (\"… you choose how those creatures block\") and attacked with two Elves; now her table has turned to Bob's side, a violet band says she chooses his blocks, and she declares blockers with his two Goats, which glow, a dashed slot over each attacker, his hand face down.")
        show(k.f.b)
        compose.onAllNodes(hasText(waits, substring = true), useUnmergedTree = true).assertCountEquals(1)
        captureShot("$SCREENSHOTS/chosen-blocks/1-waiting-bob.png",
            "Bob's phone at the same moment: Alice's two Elves attack him, and his table waits, saying that she is choosing his blocks; he has nothing to declare.")
        // Bob's tap on his own Goat places nothing
        k.tap(k.item(goats[0], viewer = k.f.b), k.bobToolkit, k.f.b)
        assertNull(k.bobToolkit.combat.selected)
        // None or one Goat: refused
        val shown = { AutomatumBoards.combat(k.alice.play()) }
        assertNotNull(shown()?.noneRefusal, "no blocks: refused")
        fun pair(attacker: String) = k.alice.play().board.combat!!.pairs.first { p -> p.attackers.any { it.sourceId == attacker } }.id
        k.tap(k.item(goats[0]))
        assertTrue(k.drawn.combat.selected in goats, "a Goat of Bob's pile picked: ${k.drawn.error}")
        assertTrue(k.drawn.block(k.alice.play(), goats[0], pair(elves[0])), "${k.drawn.error}")
        k.settle()
        workOut()
        assertNotNull(shown()?.draftRefusal, "the other Goat can block too")
        assertTrue(k.drawn.block(k.alice.play(), goats[1], pair(elves[0])), "${k.drawn.error}")
        k.settle()
        workOut()
        assertNull(shown()?.draftRefusal)
        show(k.f.a)
        captureShot("$SCREENSHOTS/chosen-blocks/2-placed-alice.png",
            "Alice's phone, still on Bob's side: she placed both of Bob's Goats on her first Elf, with their arrows and the damage preview; the main button reads Block (2).")
        show(k.f.b)
        captureShot("$SCREENSHOTS/chosen-blocks/2-placed-bob.png",
            "Bob's phone at the same moment: he sees the blocks Alice is placing with his Goats, and still waits for her.")
        assertTrue(k.drawn.automatumStep(TableActionIntent.Next(k.scope)), "Block (2): ${k.drawn.error}")
        k.playOn("the blocks declared") { k.state().combat?.blocksDecided != false }
        val declared = k.alice.shown!!.line.last { e -> e.engine?.steps?.any { it.input is arcanum.engine.input.Input.DeclareBlockers } == true }
        assertEquals(k.f.a, declared.author, "Alice made them")
        assertFalse(declared.assumed != null, "not an assumption")
        assertEquals(goats.toSet(), declared.engine!!.steps.mapNotNull { it.input as? arcanum.engine.input.Input.DeclareBlockers }.single().blocks.map { k.atw(it.blocker) }.toSet())
    }
}
