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
import androidx.compose.ui.test.hasTestTag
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TRN-172 to TRN-175 (CR 724): Alice controls Bob's next turn (Ember Sway) or combat (Ember Reins): her table is his side of it, his waits. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class ControlledTurnScreenTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private val elf = EngineGameFixture.Choices.ELF
    private val goat = EngineGameFixture.Choices.GOAT
    private fun kit(spell: String) = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(elf, spell), bobCards = listOf(elf),
        aliceHand = listOf(elf, spell, spell))))

    private var phone by mutableStateOf("" to 0)

    /** [viewer]'s table drawn afresh from their live board, as the table screen draws it. */
    private fun show(k: EngineTableKit, viewer: String) {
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
                                        waitingLine = routes.waitingLine(game.play()), controlLine = routes.controlLine(emptyMap()),
                                        account = who.takeIf { it != routes.seat }))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun says(text: String, times: Int = 1) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).assertCountEquals(times)

    private fun workOut(k: EngineTableKit) = k.drawn.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))

    private fun cast(k: EngineTableKit, card: String) {
        val held = k.atw(k.hand(card).first())
        assertTrue(k.toolkit.cast.start(held), "$card is cast: ${k.toolkit.error}")
        k.playOn("$card resolved") { k.hand(card).none { k.atw(it) == held } && k.aliceMain() }
    }

    /** Alice, who plays first, cast an Elf and [spell] and ended her turn: Bob's main phase, hers to play. */
    private fun controlled(spell: String): EngineTableKit {
        val k = kit(spell)
        k.opening()
        cast(k, elf)
        val s = k.alice.device.model.engine
        k.alice.send(k.scenario.cast(s, k.me, arcanum.engine.input.Input.Cast(k.me, k.hand(spell).first())))
        k.playOn("$spell resolved") { k.aliceMain() && k.state().player(k.me).graveyard.size == 1 }
        assertTrue(k.toolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        return k
    }

    private fun bobsMain(k: EngineTableKit) = k.state().turn.let { it.active == k.other && it.step == TurnStep.PrecombatMain } &&
        k.state().priority.holder == k.other && k.state().stack.isEmpty()

    // TRN-172, TRN-173, TRN-174: Alice's table is Bob's side with his hand face up and her own at the top, the violet band over it; Bob's waits. She
    // casts his Elf, attacks herself with it, and her own blocks turn the table to her side and back
    @Test fun aliceControlsBobsTurn() {
        val k = controlled(EngineGameFixture.Choices.SWAY)
        k.playOn("Bob's main phase, Alice's move") { bobsMain(k) && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.b, k.routes.seat)
        val view = assertNotNull(k.alice.play().engine)
        assertTrue((k.state().player(k.other).hand + k.state().player(k.me).hand).all(view::visible), "both hands face up")
        val hands = k.scene().items.filter { it.zone == org.asyncttwiz.protocol.PlayZone.HAND && it.kind == TableItemKind.CARD }
        assertEquals(setOf(k.f.a, k.f.b), hands.map { it.owner }.toSet())
        assertTrue(hands.none { it.covered }, "and drawn so: $hands")
        show(k, k.f.a)
        says("You control Bob's turn")
        compose.onAllNodes(hasTestTag("wait-band"), useUnmergedTree = true).assertCountEquals(0)
        captureShot("$SCREENSHOTS/controlled-turn/1-controls-alice.png",
            "Alice's phone in Bob's turn, which her Ember Sway lets her control: the table is drawn from Bob's side, his hand face up at the bottom and hers at the top, and a violet band says whose turn she controls.")
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = false)), k.bob.device.status)
        show(k, k.f.b)
        says("Alice controls your turn")
        captureShot("$SCREENSHOTS/controlled-turn/1-waits-bob.png",
            "Bob's phone at the same moment: his table stands as his turn began and says that Alice controls it.")
        // His Elf, cast from his hand with her own table's controls
        val held = k.atw(k.hand(elf, k.other).first())
        assertTrue(k.controlToolkit.cast.start(held), "Bob's Elf is cast: ${k.controlToolkit.error}")
        k.playOn("Bob's Elf resolved") { k.field(elf, k.other).map(k::atw) == listOf(held) && bobsMain(k) }
        assertTrue(k.bob.play().board.cards.none { c -> c.id == held && k.bob.play().board.containers.first { it.id == c.containerId }.zone ==
            org.asyncttwiz.protocol.PlayZone.BATTLEFIELD }, "Bob's table shows nothing of it")
        assertTrue(k.controlToolkit.automatumStep(TableActionIntent.Next(k.scope)), "To combat")
        k.playOn("Bob's attackers") { k.state().turn.step == TurnStep.DeclareAttackers && k.state().priority.holder == null }
        workOut(k)
        assertEquals(CombatDeclaring.Attackers, k.controlToolkit.declaring(k.alice.play()))
        assertEquals(setOf(held), k.controlToolkit.combat.attackable(k.alice.play(), k.f.b))
        assertTrue(k.controlToolkit.stage(k.alice.play(), listOf(held), null), "staged: ${k.controlToolkit.error}")
        k.settle(); workOut(k)
        show(k, k.f.a)
        captureShot("$SCREENSHOTS/controlled-turn/2-attack-alice.png",
            "Alice's phone a little later in Bob's turn: she cast his Elf and has staged it to attack herself; the main button reads Attack (1).")
        assertTrue(k.controlToolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1): ${k.controlToolkit.error}")
        k.playOn("Alice's own blocks") { k.state().turn.step == TurnStep.DeclareBlockers && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.a, k.routes.seat, "her blocks are at her own side")
        workOut(k)
        assertEquals(CombatDeclaring.Blockers, k.toolkit.declaring(k.alice.play()))
        show(k, k.f.a)
        says("You control Bob's turn")
        captureShot("$SCREENSHOTS/controlled-turn/3-own-blocks-alice.png",
            "Alice's phone as the Elf attacks her: the blocks are her own, so the table has turned to her side, and the violet band still says that she controls Bob's turn.")
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "No blocks: ${k.toolkit.error}")
        k.playOn("Bob's pause after the blocks, hers to pass") { k.state().priority.holder == k.other && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.b, k.routes.seat, "his side again")
        workOut(k)
        assertTrue(k.controlToolkit.automatumStep(TableActionIntent.Next(k.scope)), "on to damage: ${k.controlToolkit.error}")
        k.playOn("Bob's second main phase") { k.state().turn.step == TurnStep.PostcombatMain && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.b, k.routes.seat, "and back to his")
        assertTrue(k.controlToolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        // HIS-113: the damage moment holds each view until its table, not drawn here, ends it
        k.playOn("Alice's next turn") { k.alice.dismissShows(); k.aliceMain() && k.state().turn.number == 3 }
        assertEquals(k.f.a, k.routes.seat)
        assertNull(k.routes.controlLine(emptyMap()))
        assertTrue(k.state().player(k.other).hand.none(assertNotNull(k.alice.play().engine)::visible), "Bob's hand is hidden again")
        k.playOn("Bob's table has played it back") { k.bob.dismissShows(); !k.bob.device.session.behind }
        assertTrue(k.bob.shown!!.line.any { it.decidedFor == k.other }, "the events say they were decided for him")
    }

    // TRN-172, TRN-174 (CR 514.1, 724.5): Bob's discard at the end of the controlled turn is Alice's to choose, on her table only: his has no panel,
    // also when her result suggestion has brought it on to that very point
    @Test fun aliceChoosesBobsDiscard() {
        val k = controlled(EngineGameFixture.Choices.SWAY)
        k.playOn("Bob's main phase, Alice's move") { bobsMain(k) && k.alice.device.status == GameDevice.Status.YourMove }
        assertTrue(k.controlToolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        k.playOn("Bob's discard") { k.state().pending?.decision is arcanum.engine.decision.Decision.ChooseObjects && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.other, k.state().pending?.decision?.player)
        show(k, k.f.a)
        says("Discard · 0")
        captureShot("$SCREENSHOTS/controlled-turn/5-discard-alice.png",
            "Alice's phone at the end of Bob's turn, which she controls: he has eight cards in hand, and the panel asks her which one he discards.")
        assertNull(k.bob.play().engine?.state?.pending, "Bob's table stands where the turn began")
        show(k, k.f.b)
        says("Discard · 0", 0)
        k.alice.suggest(arcanum.engine.setup.GameResult.Draw)
        k.playOn("the suggestion on Bob's table") { k.bob.play().engine?.state?.pending != null }
        show(k, k.f.b)
        says("Discard · 0", 0)
        assertNull(k.bobToolkit.flows.answering, "the choice isn't his")
    }

    // TRN-172, TRN-173, TRN-174 (CR 724.2): Ember Reins: Bob plays his main phase himself, Alice only his combat
    @Test fun aliceControlsBobsCombat() {
        val k = controlled(EngineGameFixture.Choices.REINS)
        k.playOn("Bob's own main phase", bobActs = false) { bobsMain(k) && k.bob.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.a, k.routes.seat)
        assertNull(k.routes.controlLine(emptyMap()))
        k.bob.send(k.scenario.cast(k.bob.device.model.engine, k.other, arcanum.engine.input.Input.Cast(k.other, k.hand(elf, k.other).first())))
        k.playOn("Bob's Elf resolved", bobActs = false) { k.field(elf, k.other).size == 1 && bobsMain(k) }
        k.bob.pass()
        k.playOn("Alice declares Bob's attackers", bobActs = false) { k.state().turn.step == TurnStep.DeclareAttackers && k.alice.device.status == GameDevice.Status.YourMove }
        assertEquals(k.f.b, k.routes.seat)
        workOut(k)
        show(k, k.f.a)
        says("You control Bob's combat")
        captureShot("$SCREENSHOTS/controlled-turn/4-combat-alice.png",
            "Alice's phone in Bob's combat, which her Ember Reins lets her control: his main phase was his own, and now she declares his attackers from his side of the table.")
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.Controlled(combat = true)), k.bob.device.status)
        show(k, k.f.b)
        says("Alice controls your combat")
        captureShot("$SCREENSHOTS/controlled-turn/4-combat-bob.png",
            "Bob's phone at the same moment: his table says that Alice controls his combat.")
    }
}
