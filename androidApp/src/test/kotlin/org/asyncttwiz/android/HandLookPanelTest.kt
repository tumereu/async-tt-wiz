package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.asyncttwiz.appui.AppPlatform

/**
 * ZON-127 (owner, 2026-12-01: "Look at target player's hand" opened no panel): Alice casts an Ember Glance ("Look at target player's
 * hand.") at Bob while he is away: her own table opens a panel titled "You look at Bob's hand" with his hand's cards and OK; Bob's
 * catch-up playback stops at it with "Alice looks at your hand" and his cards, until his OK.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class HandLookPanelTest {
    @get:Rule val compose = createComposeRule()
    private val f = EngineGameFixture(aliceCards = listOf(EngineGameFixture.Choices.GLANCE, "Mountain"))
    private val names = mapOf(f.a to "Alice", f.b to "Bob")

    @After fun forget() { AutomatumBoards.reset() }

    private val kit by lazy { EngineTableKit(EngineCombatScenario(f)) }

    private fun render(bob: Boolean, kit: EngineTableKit = this.kit) {
        val routes = if (bob) kit.bobRoutes else kit.routes
        val toolkit = if (bob) kit.bobToolkit else kit.toolkit
        val game = if (bob) kit.bob else kit.alice
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes) {
                        Box(Modifier.fillMaxSize()) {
                            TableSurface(kit.f.game, game.play(), if (bob) kit.f.b else kit.f.a, false, Modifier.fillMaxSize(), onIntent = toolkit::handle,
                                toolkit = toolkit, runtime = TableRuntimeHooks(navigation = {}, chat = {}, waitingLine = routes.waitingLine(game.play())))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Both keep; in her first main phase Alice casts her Ember Glance at Bob, who lets it resolve. */
    private fun aliceGlances() {
        kit.opening()
        val game = kit.alice
        val me = PlayerId(game.me)
        val card = kit.hand(EngineGameFixture.Choices.GLANCE).first()
        val copy = game.device.model.engine.deepCopy()
        val inputs = mutableListOf<Input>(Input.Cast(me, card))
        var next: Input = inputs.first()
        while (true) {
            Engine.perform(copy, next, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != me) break
            next = when (d) {
                is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(arcanum.engine.state.TargetRef.Player(PlayerId(f.b)))))
                else -> Engine.options(copy, me, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
            }
            inputs += next
        }
        assertIs<GameDevice.Acted.Sent>(game.send(inputs))
        kit.playOn("the Glance resolved") { kit.state().stack.isEmpty() && kit.alice.shown?.reveal != null }
    }

    // ZON-127, HIS-110, STK-044: Alice's Glance resolves: her table opens the look's panel above her hand, "You look at Bob's hand", with
    // his cards face up, the Glance at the right, and OK on her main button
    @Test fun theLookerSeesTheHandInAPanel() {
        aliceGlances()
        val look = assertNotNull(kit.alice.shown?.reveal, "the look's panel on her table")
        assertEquals(PlayerId(f.b), look.looked?.owner)
        assertEquals(kit.state().player(PlayerId(f.b)).hand.size, look.cards.size, "Bob's whole hand")
        render(bob = false)
        compose.onNodeWithText("You look at Bob's hand").assertExists()
        compose.onNode(hasTestTag("main-button") and hasContentDescription("OK")).assertExists()
        captureShot("$SCREENSHOTS/engine/hand-look-looker.png",
            "Alice's Ember Glance (\"Look at target player's hand.\") resolved at Bob: a panel above her hand, \"You look at Bob's hand\", shows his cards face up with the Glance at the right, and OK on her main button.")
        kit.alice.dismissReveal(look, 0L)
        assertNull(kit.alice.shown?.reveal, "closed by her OK")
    }

    // ZON-144, HIS-110 (problem report PPNPF6): Alice's Ember Augur looks at her top card, a Mountain it asks nothing about: her table shows it
    // in a panel, "You look at the top card of your library", until her OK
    @Test fun theLookerSeesTheTopCardOfTheirLibraryInAPanel() {
        val g = EngineGameFixture(aliceCards = listOf(EngineGameFixture.Choices.AUGUR) + List(3) { "Mountain" })
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        val state = alice.device.model.engine
        fun name(id: arcanum.engine.state.ObjectId) = state.obj(id)!!.definition.faces.first().name
        val me = state.player(PlayerId(g.a))
        assertEquals("Mountain", name(me.library.first()), "the dealt library's top card")
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.Cast(me.id, me.hand.first { name(it) == EngineGameFixture.Choices.AUGUR }))))
        alice.tick(3_000)
        val look = assertNotNull(alice.shown?.reveal, "the look's panel: ${alice.device.recentRecord(10)}")
        val routes = EngineTableRoutes(g.a, { alice }, {}, { alice.play() }).apply { opponentName = "Bob" }
        val toolkit = TableToolkitController(g.a, { alice.play() }, { routes.canAct() }, { action, _ -> routes.local(listOf(action)) },
            playBatch = { actions, _ -> routes.local(actions) }, engine = routes)
        compose.setContent { MaterialTheme { NoRipples { CompositionLocalProvider(LocalEngineRoutes provides routes) {
            Box(Modifier.fillMaxSize()) {
                TableSurface(g.game, alice.play(), g.a, false, Modifier.fillMaxSize(), onIntent = toolkit::handle, toolkit = toolkit,
                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, waitingLine = routes.waitingLine(alice.play())))
            }
        } } } }
        compose.waitForIdle()
        compose.onNodeWithText("You look at the top card of your library").assertExists()
        compose.onNode(hasContentDescription("Mountain", substring = true) and hasAnyAncestor(hasContentDescription("Reveal"))).assertExists()
        captureShot("$SCREENSHOTS/engine/library-look.png", "Alice's Ember Augur (\"Look at the top card of your library. If it's a creature " +
            "card, …\") found a Mountain, so it asked her nothing: a panel above her hand, \"You look at the top card of your library\", shows it, " +
            "with OK on her main button.")
        alice.dismissReveal(look, 3_500L)
        assertNull(alice.shown?.reveal, "closed by her OK")
    }

    /** Alice's table after she cast [spells], her library all Twinguards, in her first main phase, her targets the first offered; Bob let each resolve. */
    private fun aliceCasts(vararg spells: String): EngineTableKit {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(EngineGameFixture.Choices.TWINGUARD),
            aliceHand = spells.toList())))
        kit.opening()
        for (spell in spells) {
            val copy = kit.state().deepCopy()
            val inputs = mutableListOf<Input>(Input.Cast(kit.me, kit.hand(spell).first()))
            while (true) {
                Engine.perform(copy, inputs.last(), org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).changes.forEach(copy::apply)
                val d = copy.pending?.decision as? Decision.Targets ?: break
                inputs += Input.Answer(d.id, Answer.Targets(listOf(d.options.first())))
            }
            assertIs<GameDevice.Acted.Sent>(kit.alice.send(inputs))
            kit.playOn("$spell resolved") { kit.state().stack.isEmpty() && (kit.aliceMain() || kit.alice.shown?.reveal != null) }
        }
        render(bob = false, kit)
        return kit
    }

    /** Bob's one face-down creature on Alice's table: its card id and the card data of its front. */
    private fun faceDown(kit: EngineTableKit): Pair<String, org.asyncttwiz.protocol.DefinitionFace> {
        val state = kit.state()
        val creature = state.battlefield.single { state.obj(it)!!.faceDown }
        assertEquals(kit.other, state.obj(creature)!!.heldBy)
        val name = state.obj(creature)!!.definition.faces.first().name
        return (creature as arcanum.engine.state.ObjectId.Card).card.value to kit.alice.play().definitions.first { it.definition.name == name }.definition.faces.first()
    }

    // ZON-145, HIS-110: Alice's Ash Peek looks at Bob's face-down creature: her table shows its front in a panel, "You look at Bob's
    // face-down creature", with the values it prints, until her OK; the table still draws it face down
    @Test fun theLookerSeesAFaceDownCreatureInAPanel() {
        val kit = aliceCasts(EngineGameFixture.Choices.SUMMONS, EngineGameFixture.Choices.HANDOVER, EngineGameFixture.Choices.SMOKE)
        val look = assertNotNull(kit.alice.shown?.reveal, "the look's panel: ${kit.alice.device.recentRecord(10)}")
        val (_, front) = faceDown(kit)
        compose.onNodeWithText("You look at Bob's face-down creature").assertExists()
        val shown = compose.onNode(hasContentDescription(front.name, substring = true) and hasAnyAncestor(hasContentDescription("Reveal"))).fetchSemanticsNode()
        val types = front.typeLine.substringBefore(" —").split(' ').filter { it !in setOf("Legendary", "Basic", "Snow") }
        assertEquals((types + listOfNotNull("${front.power}/${front.toughness}".takeIf { it != "/" })).joinToString(", "),
            shown.config[ChoiceCardValues], "the front's own values, not the face-down 2/2's")
        captureShot("$SCREENSHOTS/engine/face-down-look.png", "Alice's Ash Peek (\"Look at target face-down creature.\") resolved at Bob's " +
            "face-down creature: a panel above her hand, \"You look at Bob's face-down creature\", shows its front with the Peek at the right and OK " +
            "on her main button; on the table it stays face down.")
        assertNull(kit.bob.shown?.reveal, "Bob's table opens nothing")
        kit.alice.dismissReveal(look, 0L)
        assertNull(kit.alice.shown?.reveal, "closed by her OK")
    }

    // TBL-255, TBL-109: with an Ember Lens on her battlefield Alice holds Bob's face-down creature: Inspect shows its front marked "Face down"
    @Test fun aFaceDownCreatureOneMayLookAtInspectsAsItsFront() {
        val kit = aliceCasts(EngineGameFixture.Choices.SUMMONS, EngineGameFixture.Choices.HANDOVER, EngineGameFixture.Choices.LENS)
        assertNull(kit.alice.shown?.reveal, "nothing looked at yet")
        val (card, front) = faceDown(kit)
        val item = kit.item(card)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Shared table").performTouchInput { down(item.visible.first().center.let { androidx.compose.ui.geometry.Offset(it.x, it.y) }) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(CardPeekHoldMillis + 250)
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(200); compose.waitForIdle()
        compose.onNodeWithText("Face down").assertExists()
        compose.onNodeWithContentDescription("Card image: ${front.name}").assertExists()
        captureShot("$SCREENSHOTS/engine/face-down-inspect.png", "Alice controls an Ember Lens (\"You may look at … face-down creatures you don't " +
            "control any time.\") and holds Bob's face-down creature: Inspect shows her its front, dimmed and marked \"Face down\".")
        compose.onNodeWithContentDescription("Shared table").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
    }

    // ZON-127, HIS-110: Bob's table opens "Alice looks at your hand" with the cards she saw (choice: his own cards shown in it, as a
    // reveal panel shows them) until his OK
    @Test fun theHandsOwnerIsToldInAPanel() {
        aliceGlances()
        kit.playOn("Bob's panel") { kit.bob.shown?.reveal != null }
        val look = assertNotNull(kit.bob.shown?.reveal, "the look's panel on Bob's table")
        assertEquals(PlayerId(f.a), look.by)
        render(bob = true)
        compose.onNodeWithText("Alice looks at your hand").assertExists()
        captureShot("$SCREENSHOTS/engine/hand-look-owner.png",
            "Alice's Ember Glance looked at Bob's hand: his table opens a panel above his hand, \"Alice looks at your hand\", showing the cards she saw (choice: his own cards in it, as a reveal panel shows them), and OK on his main button.")
    }
}
