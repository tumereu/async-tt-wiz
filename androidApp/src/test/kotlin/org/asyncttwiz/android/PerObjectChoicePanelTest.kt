package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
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

/**
 * STK-254..STK-257 (owner, 2026-12-15, problem report 6QKG9L): a question asked once per object on the table. Alice casts her two free
 * creatures, a Lone Goat and an Elf Bear, then her Ember Culling ("For each creature, its controller sacrifices it unless they pay 2
 * life"), Bob away: she answers for one creature at a time in rows, the one asked framed on the battlefield too; Bob, catching up, gets
 * every creature's answer in one panel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PerObjectChoicePanelTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() {
        AutomatumBoards.reset()
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("card-appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val frame = mutableIntStateOf(0)
    private fun refresh() { compose.runOnIdle { frame.intValue++ }; compose.waitForIdle() }

    private fun render(g: EngineGameFixture, game: EngineGame, viewer: String) {
        val names = mapOf(g.a to "Alice", g.b to "Bob")
        val routes = EngineTableRoutes(viewer, { game }, {}, { game.play() }).apply { opponentName = names.getValue(if (viewer == g.a) g.b else g.a) }
        val toolkit = TableToolkitController(viewer, { game.play() }, { routes.canAct() }, { action, _ -> routes.local(listOf(action)) },
            playBatch = { actions, _ -> routes.local(actions) }, engine = routes)
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes) {
                        key(frame.intValue) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(g.game, game.play(), viewer, false, Modifier.fillMaxSize(), onIntent = toolkit::handle, toolkit = toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, waitingLine = routes.waitingLine(game.play())))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** [game]'s player's cast of the hand card [name] with their own answers, as the cast panel makes it. */
    private fun cast(game: EngineGame, name: String): List<Input> {
        val me = PlayerId(game.me)
        val card = game.device.model.engine.let { s -> s.player(me).hand.first { s.obj(it)?.definition?.faces?.first()?.name == name } }
        val copy = game.device.model.engine.deepCopy()
        val inputs = mutableListOf<Input>(Input.Cast(me, card))
        var next: Input = inputs.first()
        while (true) {
            Engine.perform(copy, next, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != me) break
            next = if (d is Decision.ManaPayment) Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                else Engine.options(copy, me, org.asyncttwiz.protocol.game.EnginePreferences.of(copy)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
            inputs += next
        }
        return inputs
    }

    // STK-254: every row of the chooser's panel is as tall as the others, whether answered, asked or "Later", so answering doesn't move them
    private fun assertRowsOneHeight(rows: Int) {
        val heights = (0 until rows).map { compose.onNodeWithTag(perObjectRowTag(it), useUnmergedTree = true).getBoundsInRoot().let { b -> b.bottom - b.top } }
        assertTrue(heights.distinct().size == 1, "row heights $heights")
    }

    private fun name(game: EngineGame, id: arcanum.engine.state.ObjectId) = game.device.model.engine.obj(id)!!.definition.faces.first().name

    /** Alice (Bob kept and is away) with her Goat and Bear on the battlefield, her Culling cast and asking about the first creature. */
    private fun aliceCulls(): Pair<EngineGameFixture, EngineGame> {
        val c = EngineGameFixture.Choices
        val g = EngineGameFixture(aliceCards = listOf(c.GOAT, c.ELF_BEAR, c.CULLING, "Mountain"), bobCards = listOf("Mountain"),
            aliceHand = listOf(c.GOAT, c.ELF_BEAR, c.CULLING))
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        var now = 3_000L
        for (spell in listOf(c.GOAT, c.ELF_BEAR, c.CULLING)) {
            assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)))
            alice.tick(now)
            now += 1_000
        }
        val pending = assertNotNull(alice.device.model.engine.pending, "the Culling's first question: ${alice.device.recentRecord(10)}")
        assertIs<Decision.May>(pending.decision)
        assertEquals(1, pending.about.size)
        return g to alice
    }

    // STK-254, STK-255, STK-256 (problem report 6QKG9L): Alice's panel lists her two creatures, the first asked with No and Yes (no Remember),
    // the second "Later"; the first is framed on the battlefield. She pays for it: the first row says "pay 2 life", the second is asked
    // and framed. A tap on the first row blinks its card on the battlefield
    @Test fun theChooserAnswersOneCreatureAtATime() {
        val (g, alice) = aliceCulls()
        val first = name(alice, alice.device.model.engine.pending!!.about.single())
        val second = listOf(EngineGameFixture.Choices.GOAT, EngineGameFixture.Choices.ELF_BEAR).single { it != first }
        render(g, alice, g.a)
        compose.onNodeWithText("Answer for each card in turn. Tap a card to find it on the battlefield.").assertExists()
        compose.onNodeWithContentDescription("$first, asked now", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(PER_OBJECT_LATER, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Remember").assertDoesNotExist()
        assertRowsOneHeight(2)
        captureShot("$SCREENSHOTS/per-object/chooser-first.png", "Alice cast her Ember Culling over her Lone Goat and Elf Bear: her panel " +
            "lists both, one per row; the $first, asked now, is highlighted with No and Yes, the $second waits dimmed with \"Later\"; " +
            "there is no Remember switch.")
        compose.onNodeWithText("Yes").performClick()
        compose.waitForIdle()
        alice.tick(10_000)
        refresh()
        val pending = assertNotNull(alice.device.model.engine.pending, "the second question")
        assertEquals(second, name(alice, pending.about.single()))
        compose.onNodeWithText("pay 2 life", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("$second, asked now", useUnmergedTree = true).assertExists()
        assertRowsOneHeight(2)
        captureShot("$SCREENSHOTS/per-object/chooser-second.png", "She paid for the $first: its row now says \"pay 2 life\", and the " +
            "$second is asked, highlighted with No and Yes.")
        // STK-255: a tap on the first row blinks the Goat's card on her battlefield, the panel stepping aside meanwhile
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(perObjectRowTag(0), useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(380)
        captureShot("$SCREENSHOTS/per-object/locate-blink.png", "A tap on the $first's row: the panel steps aside and the $first's card " +
            "blinks on Alice's battlefield in white and violet (three times), the $second asked now staying framed; the panel then comes back.")
        compose.mainClock.advanceTimeBy(2_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("pay 2 life", useUnmergedTree = true).assertIsDisplayed()
        // STK-255: the panel hidden with its eye (in portrait it covers her own battlefield), the creature asked about is framed there
        compose.onNodeWithContentDescription("Hide Automatum panel").performClick()
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/per-object/board-frame.png", "The panel hidden with its eye: on Alice's battlefield the $second " +
            "asked about is framed violet, the $first beside it.")
    }

    /** Alice (Bob kept and is away) casts [spells] from her hand in order, each resolving, until a question of hers is open. */
    private fun aliceCasts(hand: List<String>, spells: List<String>): Pair<EngineGameFixture, EngineGame> {
        val g = EngineGameFixture(aliceCards = hand + "Mountain", bobCards = listOf("Mountain"), aliceHand = hand)
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        var now = 3_000L
        for (spell in spells) {
            assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)))
            alice.tick(now)
            now += 1_000
            var guard = 0
            // A trigger of hers waits on the Stack: her pass resolves it
            while (alice.device.model.engine.pending == null && alice.device.model.engine.stack.isNotEmpty() && guard++ < 5) {
                alice.pass(); alice.tick(now); now += 1_000
            }
        }
        return g to alice
    }

    // STK-254 (owner, 2026-12-15): Alice's Ember Hoarder enters with three +1/+1 counters and she moves some onto her other creatures: how
    // many is asked for one creature at a time in the rows, the creature asked about with its number's own controls
    @Test fun howManyCountersIsAskedForEachCreature() {
        val c = EngineGameFixture.Choices
        val (g, alice) = aliceCasts(listOf(c.GOAT, c.ELF_BEAR, c.HOARDER), listOf(c.GOAT, c.ELF_BEAR, c.HOARDER))
        val may = assertIs<Decision.May>(alice.device.model.engine.pending?.decision, "the Hoarder's \"you may move\": ${alice.device.recentRecord(10)}")
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.Answer(may.id, Answer.YesNo(true)))))
        alice.tick(20_000)
        val pending = assertNotNull(alice.device.model.engine.pending, "the first number")
        assertIs<Decision.ChooseNumber>(pending.decision)
        val first = name(alice, pending.about.single())
        val second = listOf(c.GOAT, c.ELF_BEAR).single { it != first }
        render(g, alice, g.a)
        compose.onNodeWithText(perObjectHint(false)).assertExists()
        compose.onNodeWithContentDescription("$first, asked now", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(PER_OBJECT_LATER, useUnmergedTree = true).assertExists()
        assertRowsOneHeight(2)
        captureShot("$SCREENSHOTS/per-object/number-first.png", "Alice's Ember Hoarder entered with three +1/+1 counters and she chose to move " +
            "some: how many onto each other creature is asked one at a time, the $first's row highlighted with the number to choose, the " +
            "$second waiting dimmed with \"Later\".")
    }

    // STK-260 (owner, 2026-12-15): Alice's Ember Reckoning, "Each player chooses a permanent they control of each permanent type and sacrifices
    // the rest": with two creatures and two lands she is asked for a creature, then for a land, each question naming its type
    @Test fun eachPermanentTypeIsAskedByName() {
        val c = EngineGameFixture.Choices
        val (g, alice) = aliceCasts(listOf(c.GOAT, c.ELF_BEAR, c.RECKONING), listOf(c.GOAT, c.ELF_BEAR, c.RECKONING))
        val choose = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "the first type: ${alice.device.recentRecord(10)}")
        assertEquals("Choose a creature you control.", choose.text)
        render(g, alice, g.a)
        compose.onNodeWithText("Choose a creature you control.", substring = true, useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/per-object/each-type-creature.png", "Alice cast her Ember Reckoning, \"Each player chooses a permanent " +
            "they control of each permanent type and sacrifices the rest\": with her Lone Goat and Elf Bear she is asked \"Choose a creature " +
            "you control.\" under the card's text, naming the type this question is for.")
    }

    // STK-260 (owner, 2026-12-17): Alice's Ember Upheaval with her Ember Stone, "If you control an artifact, you choose the permanents for each
    // player instead": she chooses for each player, the question naming in brackets whose permanents "they" are
    @Test fun choosingForEachPlayerNamesThePlayer() {
        val c = EngineGameFixture.Choices
        val (g, alice) = aliceCasts(listOf(c.GOAT, c.ELF_BEAR, c.STONE, c.UPHEAVAL), listOf(c.GOAT, c.ELF_BEAR, c.STONE, c.UPHEAVAL))
        val choose = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "the creature: ${alice.device.recentRecord(10)}")
        assertEquals("Choose a creature from among the nonland permanents they control.", choose.text)
        assertEquals(listOf(PlayerId(g.a)), choose.they)
        render(g, alice, g.a)
        compose.onNodeWithText("Choose a creature from among the nonland permanents they (Alice) control.", substring = true, useUnmergedTree = true)
            .assertExists()
        captureShot("$SCREENSHOTS/per-object/each-player-named.png", "Alice cast her Ember Upheaval with her Ember Stone, so she chooses the " +
            "permanents for each player: with her Lone Goat and Elf Bear she is asked \"Choose a creature from among the nonland permanents they " +
            "(Alice) control.\", the player whose permanents they are named in brackets.")
    }

    // STK-257, HIS-110 (problem report 6QKG9L): Alice pays for the first creature and not the second; Bob, catching up, gets one panel
    // "Alice chose · Ember Culling" with both creatures and their answers, all at once; Alice, who gave every answer, gets none
    @Test fun theOtherPlayerSeesEveryAnswer() {
        val (g, alice) = aliceCulls()
        val first = name(alice, alice.device.model.engine.pending!!.about.single())
        for ((i, yes) in listOf(true, false).withIndex()) {
            val d = assertIs<Decision.May>(alice.device.model.engine.pending?.decision)
            assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.Answer(d.id, Answer.YesNo(yes)))))
            alice.tick(10_000L + i * 1_000)
        }
        assertNull(alice.device.model.engine.pending)
        assertNull(alice.shown?.reveal, "Alice gave every answer: no panel of hers")
        alice.endTurn()
        alice.tick(15_000)
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        bob.startPlayback()
        var guard = 0
        while (bob.shown?.status is GameDevice.Status.Playing && bob.shown?.reveal == null && guard++ < 200) bob.step()
        val panel = assertNotNull(bob.shown?.reveal, "Bob's panel")
        assertEquals(2, assertNotNull(panel.answers).rows.size)
        render(g, bob, g.b)
        compose.onNodeWithText("Alice chose · ${EngineGameFixture.Choices.CULLING}").assertExists()
        compose.onNodeWithText("paid 2 life", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("sacrificed", useUnmergedTree = true).assertExists()
        assertTrue(compose.onAllNodesWithText(first, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        captureShot("$SCREENSHOTS/per-object/other-player.png", "Bob catching up: Alice's Ember Culling asked her about each of her " +
            "creatures, and now his panel \"Alice chose · Ember Culling\" shows both at once, the $first \"paid 2 life\" and the other " +
            "\"sacrificed\"; OK on his main button closes it, and a tap on a row blinks that card on the table.")
        compose.onNode(hasTestTag("main-button") and hasContentDescription("OK")).performClick()
        refresh()
        compose.runOnIdle { assertNull(bob.shown?.reveal) }
    }
}
