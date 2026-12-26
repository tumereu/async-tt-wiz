package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
 * STK-241..STK-245 (owner, 2026-12-06, prod report 5HZ5J7): a choice from among a group of cards as its panel on the table: the chooser's
 * when the choice was made without asking (one legal combination) or by Quick, the other player's in the place of their reveal with the
 * chooser's answer bordered, "No card could be chosen" when none could, and a card picked at random with a border of its own. Alice casts
 * invented cards (an Ember Inquisition worded as Dread Fugue, an Ember Torment, an Ember Sorting, an Ember Lottery) while Bob is away.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class RevealChoicePanelTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() {
        AutomatumBoards.reset()
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("card-appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val frame = mutableIntStateOf(0)
    private fun refresh() { compose.runOnIdle { frame.intValue++ }; compose.waitForIdle() }

    /** STK-245: the random pick's border colour the table is drawn with (the gallery's candidates). */
    private val randomColor = androidx.compose.runtime.mutableStateOf(RandomPickColor)

    private fun render(g: EngineGameFixture, game: EngineGame, viewer: String) {
        val names = mapOf(g.a to "Alice", g.b to "Bob")
        val routes = EngineTableRoutes(viewer, { game }, {}, { game.play() }).apply { opponentName = names.getValue(if (viewer == g.a) g.b else g.a) }
        val toolkit = TableToolkitController(viewer, { game.play() }, { routes.canAct() }, { action, _ -> routes.local(listOf(action)) },
            playBatch = { actions, _ -> routes.local(actions) }, engine = routes)
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes, LocalRandomPickColor provides randomColor.value) {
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

    /** [game]'s player's cast of the hand card [name] with their own answers (the first listed), as the cast panel makes it. */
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

    private fun names(game: EngineGame, player: String, zone: (arcanum.engine.state.PlayerState) -> List<arcanum.engine.state.ObjectId>) =
        game.device.model.engine.let { s -> zone(s.player(PlayerId(player))).map { s.obj(it)!!.definition.faces.first().name } }

    /** Alice (Bob kept and is away, his deck of [bobCards]) casts [spell] from a deck of it and Mountains; it resolves on his assumed pass. */
    private fun aliceCasts(spell: String, bobCards: List<String>, aliceCards: List<String> = listOf(spell, "Mountain")): Pair<EngineGameFixture, EngineGame> {
        val g = EngineGameFixture(aliceCards = aliceCards, bobCards = bobCards)
        val alice = EngineGame(g.game.id, g.a, g.base, g.snapshot(otherKept = true)).apply { tick(1_000); keep(); tick(2_000) }
        // LOB-135: the game lets assumptions reveal hands, so Bob's assumed pass resolves the spell revealing his
        alice.assumeReveals(org.asyncttwiz.protocol.AssumeReveals(hands = true))
        assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, spell)))
        alice.tick(3_000)
        return g to alice
    }

    /** Bob catching up on [alice]'s events of [g], stopped at his first panel. */
    private fun bobCatchesUp(g: EngineGameFixture, alice: EngineGame): EngineGame {
        alice.shown?.reveal?.let { alice.dismissReveal(it, 3_500) }
        alice.endTurn()
        alice.tick(5_000)
        val bob = EngineGame(g.game.id, g.b, g.base, g.behind(alice.device.session.pending, alice.device.model))
        bob.startPlayback()
        var guard = 0
        while (bob.shown?.status is GameDevice.Status.Playing && bob.shown?.reveal == null && guard++ < 200) bob.step()
        return bob
    }

    private fun mainOk() = compose.onNode(hasTestTag("main-button") and hasContentDescription("OK"))

    /** Bob's deck: one Ash Pup among Mountains, his opening hand holding it alone of his nonland cards. */
    private val onePup = listOf(EngineGameFixture.Choices.PUP) + List(9) { "Mountain" }

    // STK-241, STK-242, STK-243, CR 609.3 (prod report 5HZ5J7): of Bob's revealed hand only the Ash Pup can be chosen: nothing asks Alice,
    // and her choice's panel shows the Pup with the violet border of a pick, Bob's Mountains dimmed under "Other cards"; her OK closes it
    @Test fun theChooserSeesTheOnlyLegalCardChosen() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.INQUISITION, onePup)
        assertEquals(1, names(alice, g.b) { it.hand }.count { it == EngineGameFixture.Choices.PUP } + names(alice, g.b) { it.graveyard }.count(),
            "one Pup in Bob's hand, now discarded: hand ${names(alice, g.b) { it.hand }}, graveyard ${names(alice, g.b) { it.graveyard }}")
        val choice = assertNotNull(alice.shown?.reveal?.choice, "her choice's panel")
        assertTrue(choice.forced)
        render(g, alice, g.a)
        compose.onNodeWithContentDescription("${EngineGameFixture.Choices.PUP}, chosen", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Other cards") and isHeading(), useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Ability: ", substring = true).assertExists()
        captureShot("$SCREENSHOTS/engine/choice-forced-chooser.png", "Alice cast her Ember Inquisition at Bob; of his revealed hand only " +
            "the Ash Pup could be chosen, so nothing asked her: her choice's panel shows the Pup with the violet border of a pick, his " +
            "Mountains dimmed under \"Other cards\", and OK on her main button only closes it.")
        mainOk().performClick()
        refresh()
        compose.runOnIdle { assertNull(alice.shown?.reveal) }
    }

    // STK-244, HIS-155 (prod report 5HZ5J7): Bob, catching up, gets the same panel for his own hand, titled by his reveal, with the Pup
    // Alice's spell took bordered
    @Test fun theRevealingPlayerSeesTheChoiceWithItsAnswer() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.INQUISITION, onePup)
        val bob = bobCatchesUp(g, alice)
        val reveal = assertNotNull(bob.shown?.reveal, "his panel")
        assertNotNull(reveal.choice)
        render(g, bob, g.b)
        compose.onNodeWithText("You revealed · ${EngineGameFixture.Choices.INQUISITION}").assertExists()
        compose.onNodeWithContentDescription("${EngineGameFixture.Choices.PUP}, chosen", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/engine/choice-forced-other.png", "Bob catching up: Alice's Ember Inquisition made him reveal his hand, " +
            "so he gets her choice's panel, \"You revealed · Ember Inquisition\", with the Ash Pup it took bordered in violet and his " +
            "Mountains under \"Other cards\"; his OK is his own.")
    }

    // STK-242: Bob's hand holds no card that can be chosen: Alice's panel says "No card could be chosen" over all his cards under "Other cards"
    @Test fun nothingChoosableSaysSo() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.INQUISITION, listOf("Mountain"))
        val choice = assertNotNull(alice.shown?.reveal?.choice)
        assertTrue(choice.options.isEmpty())
        render(g, alice, g.a)
        compose.onNodeWithText(NOTHING_CHOSEN).assertExists()
        compose.onNode(hasText("Other cards") and isHeading(), useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/engine/choice-nothing.png", "Alice cast her Ember Inquisition at Bob, whose hand holds only Mountains: " +
            "her choice's panel says \"No card could be chosen\" over all his cards under \"Other cards\".")
    }

    // STK-242, SYS-063: Alice's Ember Sorting looks at her top four cards, all Ash Pups: putting two of them into her hand has one answer,
    // which her Quick gives; her panel opens with the two Pups it chose bordered
    @Test fun aQuickAnswerShowsTheChoosersPanel() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.SORTING, listOf("Mountain"),
            aliceCards = listOf(EngineGameFixture.Choices.SORTING) + List(9) { EngineGameFixture.Choices.PUP })
        val choice = assertNotNull(alice.shown?.reveal?.choice, "her panel: ${alice.device.recentRecord(10)}")
        assertTrue(choice.quick, "$choice")
        render(g, alice, g.a)
        compose.onAllNodes(hasContentDescription("${EngineGameFixture.Choices.PUP}, chosen"), useUnmergedTree = true).assertCountEquals(2)
        captureShot("$SCREENSHOTS/engine/choice-quick.png", "Alice cast her Ember Sorting: her top four cards were all Ash Pups, so " +
            "putting two of them into her hand had one answer and Quick gave it; her choice's panel shows the two Pups it chose with the violet " +
            "border of a pick beside the other two.")
    }

    // STK-286, STK-224, STK-244 (problem report 39RUB9): Alice mills Bob and casts an Ember Remorse: her choice has his hand's cards under "Bob's
    // hand", the Mountains she can't choose dimmed after the Pups there, and his graveyard's under "Bob's graveyard"; Bob's panel says "Your …"
    @Test fun cardsOfTwoZonesAreUnderAHeadingEach() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.EROSION, listOf(EngineGameFixture.Choices.PUP, "Mountain", "Mountain"),
            aliceCards = listOf(EngineGameFixture.Choices.EROSION, EngineGameFixture.Choices.REMORSE))
        assertEquals(3, names(alice, g.b) { it.graveyard }.size, "Bob milled")
        assertIs<GameDevice.Acted.Sent>(alice.send(cast(alice, EngineGameFixture.Choices.REMORSE)))
        alice.tick(6_000)
        val d = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "her choice")
        val hand = names(alice, g.b) { it.hand }
        assertTrue("Mountain" in hand && EngineGameFixture.Choices.PUP in hand, "a card to choose and one that can't be: $hand")
        assertTrue(d.others.isNotEmpty())
        render(g, alice, g.a)
        for (heading in listOf("Bob's hand", "Bob's graveyard")) compose.onNode(hasText(heading) and isHeading(), useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Bob's hand, ${hand.size}", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Bob's graveyard, 3", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Other cards"), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/engine/choice-two-zones.png", "Alice milled Bob and cast her Ember Remorse (\"You choose a nonland card from " +
            "it or a card from their graveyard\"): her choice shows Bob's hand and Bob's graveyard under a heading each, and in his hand the " +
            "Mountains she can't choose come after the Ash Pups, dimmed.")
        val bob = bobCatchesUp(g, alice)
        val places = assertNotNull(bob.shown?.reveal?.choice, "Bob's panel of her choice").places
        assertEquals(setOf(arcanum.api.Zone.Hand, arcanum.api.Zone.Graveyard), places.map { it.zone }.toSet())
        assertEquals(setOf(PlayerId(g.b)), places.map { it.owner }.toSet())
    }

    /** Alice's Ember Torment at Bob: she picks his Ash Pup, and he discards it and then a card at random. */
    private fun torment(): Pair<EngineGameFixture, EngineGame> {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.TORMENT, listOf(EngineGameFixture.Choices.PUP, "Mountain", "Mountain"))
        val d = assertIs<Decision.ChooseObjects>(alice.device.model.engine.pending?.decision, "her choice")
        val pup = d.options.first { alice.device.model.engine.obj(it)!!.definition.faces.first().name == EngineGameFixture.Choices.PUP }
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.Answer(d.id, Answer.Objects(listOf(pup))))))
        alice.tick(4_000)
        assertNull(alice.shown?.reveal, "no second panel of hers after her own tap")
        return g to alice
    }

    // STK-244, STK-245: Bob, catching up on Alice's Ember Torment, sees her pick bordered in violet and the card discarded at random bordered
    // in the random pick's own colour
    @Test fun aRandomPickHasABorderOfItsOwn() {
        val (g, alice) = torment()
        val bob = bobCatchesUp(g, alice)
        val reveal = assertNotNull(bob.shown?.reveal)
        assertEquals(1, reveal.random.size, "$reveal")
        render(g, bob, g.b)
        compose.onNodeWithContentDescription("${EngineGameFixture.Choices.PUP}, chosen", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription(", $RANDOM_WORD", substring = true, useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/engine/choice-random.png", "Bob catching up on Alice's Ember Torment: her choice's panel shows the Ash " +
            "Pup she picked with the violet border and the card he then discarded at random with an amber border of its own.")
    }

    // STK-245 (the colour is the owner's to settle in the gallery): the same panel with each candidate colour of the random pick's border
    @Test fun theRandomPickColourCandidates() {
        val (g, alice) = torment()
        val bob = bobCatchesUp(g, alice)
        render(g, bob, g.b)
        for ((i, candidate) in RANDOM_PICK_CANDIDATES.withIndex()) {
            compose.runOnIdle { randomColor.value = candidate.second }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(", $RANDOM_WORD", substring = true, useUnmergedTree = true).assertExists()
            captureShot("$SCREENSHOTS/engine/choice-random-${i + 1}-${candidate.first}.png", "Candidate ${i + 1} of ${RANDOM_PICK_CANDIDATES.size} " +
                "for the border of a card picked at random: ${candidate.first}${if (i == 0) " (the one built)" else ""}, beside Alice's violet pick " +
                "in Bob's panel of her Ember Torment.")
        }
    }

    // STK-245, HIS-252, STK-230: Alice's Ember Lottery reveals her top four cards and puts a random creature card among them onto the
    // battlefield: Bob's reveal panel highlights the revealing sentence and borders the card picked at random in its own colour
    @Test fun aRevealsRandomPickIsBorderedInTheRevealPanel() {
        val (g, alice) = aliceCasts(EngineGameFixture.Choices.LOTTERY, listOf("Mountain"),
            aliceCards = listOf(EngineGameFixture.Choices.LOTTERY) + List(4) { EngineGameFixture.Choices.PUP })
        val bob = bobCatchesUp(g, alice)
        val reveal = assertNotNull(bob.shown?.reveal)
        assertNull(reveal.choice)
        render(g, bob, g.b)
        compose.onNodeWithText("Alice revealed · ${EngineGameFixture.Choices.LOTTERY}").assertExists()
        assertEquals(1, reveal.random.size, "a creature picked at random: ${reveal.cards} ${reveal.random}")
        compose.onNodeWithContentDescription("${EngineGameFixture.Choices.PUP}, $RANDOM_WORD", useUnmergedTree = true).assertExists()
    }
}
