package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.*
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
 * Owner, 2026-12-29: the companion dialog of the lobby's Ready (LOB-293, LOB-294, LOB-295), and the revealed companion on the table: at the end of
 * its player's hand row with "Companion {3}" (ZON-146, ZON-147) and in the other player's list of cards usable from outside the hand (ZON-148).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CompanionTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    // ---- the dialog

    private fun card(name: String, type: String, cost: String, text: String = "") = CardDefinition(name, listOf(DefinitionFace("face-$name", name,
        typeLine = type, manaCost = cost, rulesText = text, power = "3", toughness = "2"))).let { SubmittedDefinition(DeckJson.digest(it), it) }
    private val cheap = "Each permanent card in your starting deck has mana value 2 or less."
    private val dear = "Your starting deck contains only cards with mana value 3 or greater and land cards."
    private val stowaway = card("Ember Stowaway", "Legendary Creature — Cat Nightmare", "{1}{R}", "Companion — $cheap\nHaste")
    private val colossus = card("Ashen Colossus", "Legendary Creature — Giant", "{5}{R}", "Companion — $dear")
    private val cub = card("Ember Cub", "Creature — Cat", "{R}")
    private var chosen: CompanionChoice? = null
    private var cancelled = false

    private fun dialog(outside: List<Pair<SubmittedDefinition, SavedDeckSection>>, last: CompanionChoice? = null, condition: String = cheap) {
        val deck = PreparedDeck("p", "d", "1", "Embers", null, "s", listOf(PreparedEntry(cub.digest, SavedDeckSection.MAINBOARD, "0", 60)) +
            outside.mapIndexed { i, (card, section) -> PreparedEntry(card.digest, section, "${60 + i}", 1) })
        val preparation = LobbyPreparation("g", "r", listOf(PlayerPreparation("a", deck = deck), PlayerPreparation("b")), listOf(cub, stowaway, colossus))
        compose.setContent { ScreenTheme { NoRipples { CompanionDialog(preparation, deck, last, { cancelled = true }) { chosen = it } } } }
        // The conditions are worked out off the main thread
        compose.waitUntil(20_000) { compose.onAllNodesWithText(condition).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithText(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true)
    private fun option(name: String) = compose.onNodeWithTag("$COMPANION_OPTION_TAG-$name")

    // LOB-293, LOB-294: each companion of Side and Maybe with its condition as its card prints it, one whose condition Main doesn't meet greyed,
    // and "No companion"; the only one that can be chosen is selected as it opens, and OK chooses it
    @Test fun theOnlyValidCompanionIsPreselectedAndAFailingOneGreyed() {
        dialog(listOf(stowaway to SavedDeckSection.SIDEBOARD, colossus to SavedDeckSection.MAYBEBOARD))
        option("Ember Stowaway").assertIsEnabled().assertIsSelected()
        option("Ashen Colossus").assertIsNotEnabled().assertIsNotSelected()
        compose.onNodeWithText(dear, useUnmergedTree = true).assertExists()
        option("No companion").assertIsEnabled().assertIsNotSelected()
        captureShot("$SCREENSHOTS/companion/dialog.png", "Alex tapped Ready with two companions outside the main deck: the dialog \"Choose your companion\" " +
            "lists each with its small card, its name and its condition; Ember Stowaway's is met, so it is already selected; Ashen Colossus's isn't, so it is " +
            "greyed; \"No companion\" is the last choice, and Cancel and OK stand below.")
        option("Ashen Colossus").performClick()
        option("Ember Stowaway").assertIsSelected()
        compose.onNodeWithTag(COMPANION_OK_TAG).assertIsEnabled().performClick()
        assertEquals(CompanionChoice(stowaway.digest), chosen)
    }

    // LOB-294, LOB-295: with no companion that can be chosen nothing is selected and OK is greyed until "No companion" is; Cancel chooses nothing
    @Test fun nothingIsPreselectedWithoutAValidCompanion() {
        dialog(listOf(colossus to SavedDeckSection.SIDEBOARD, colossus to SavedDeckSection.MAYBEBOARD), condition = dear)
        option("Ashen Colossus").assertIsNotEnabled()
        compose.onNodeWithTag(COMPANION_OK_TAG).assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
        assertNull(chosen)
        option("No companion").performClick()
        compose.onNodeWithTag(COMPANION_OK_TAG).assertIsEnabled().performClick()
        assertEquals(CompanionChoice(), chosen)
    }

    // LOB-295: in a match of several games the last game's choice is selected as the dialog opens, "No companion" too
    @Test fun theLastGamesChoiceIsPreselected() {
        dialog(listOf(stowaway to SavedDeckSection.SIDEBOARD), last = CompanionChoice())
        option("No companion").assertIsSelected()
        option("Ember Stowaway").assertIsEnabled().assertIsNotSelected()
    }

    // ---- on the table

    private var kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD, "Mountain"), companion = true)))
    private val toolkit get() = kit.toolkit
    private val companion get() = kit.f.id("${kit.f.a}/outside/0")
    private fun EngineGameFixture.id(value: String) = TableStatesFixture.id(value)

    private var frame by mutableIntStateOf(0)

    private fun render(viewer: String = kit.f.a) {
        val game = if (viewer == kit.f.a) kit.alice else kit.bob
        val tools = if (viewer == kit.f.a) toolkit else kit.bobToolkit
        val routes = if (viewer == kit.f.a) kit.routes else kit.bobRoutes
        compose.setContent { MaterialTheme { NoRipples { CompositionLocalProvider(LocalEngineRoutes provides routes) {
            Box(Modifier.fillMaxSize()) {
                TableSurface(kit.f.game, frame.let { game.play() }, viewer, false, Modifier.fillMaxSize(), connected = true, onIntent = tools::handle, toolkit = tools,
                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true))
            }
        } } } }
        compose.waitForIdle()
    }
    private fun rowItem() = kit.scene().items.single { it.id == "handRow/$companion" }

    // ZON-146, ZON-147, CR 702.139a: Alice's companion is the last card of her hand row, badged; with too little mana a tap raises it with its chip
    // greyed and says why; with three it puts the card into her hand, an ordinary hand card from then on
    @Test fun theCompanionIsPutIntoTheHandFromTheHandRow() {
        kit.opening()
        assertTrue(rowItem().companion)
        assertNull(rowItem().handZone)
        assertTrue(rowItem().label.endsWith(", your companion"), rowItem().label)
        assertFalse(companion in toolkit.playable(kit.alice.play()), "no glow: no mana")
        kit.tap(rowItem())
        assertEquals(companion, toolkit.hand.raised, "raised although it can't be used now")
        assertEquals(listOf(Triple("Companion", "{3}", false)), assertNotNull(toolkit.hand.chips).chips.map { Triple(it.name, it.cost, it.affordable) })
        assertEquals("Not enough mana.", toolkit.shaking?.reason)
        render()
        compose.onNodeWithContentDescription("Way Companion {3}").assertExists()
        captureShot("$SCREENSHOTS/companion/hand-row-greyed.png", "Alice's companion Ember Stowaway lies at the right end of her hand row, after the thin " +
            "divider, with a paw badge in its top-right corner; she tapped it without the mana for it: it is raised with its chip \"Companion {3}\" greyed.")
        toolkit.hand.lower()
        kit.playLand()
        repeat(2) { n ->
            val shard = kit.atw(kit.hand(Choices.SHARD).first())
            assertTrue(toolkit.cast.start(shard), "a Shard is cast: ${toolkit.error}")
            kit.playOn("Shard ${n + 1} on the battlefield") { kit.field(Choices.SHARD).size == n + 1 && kit.aliceMain() }
        }
        assertTrue(companion in toolkit.playable(kit.alice.play()), "it glows: three mana")
        kit.tap(rowItem())
        assertEquals(listOf(Triple("Companion", "{3}", true)), assertNotNull(toolkit.hand.chips).chips.map { Triple(it.name, it.cost, it.affordable) })
        compose.runOnIdle { frame++ }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/companion/hand-row.png", "The same with a Mountain and two Ember Shards on her battlefield: she tapped her companion again, and its " +
            "chip \"Companion {3}\" can be used.")
        assertTrue(toolkit.hand.chip(0), "the chip")
        kit.playOn("the Stowaway in her hand") { companion in kit.hand("Ember Stowaway").map(kit::atw) && kit.aliceMain() }
        assertNull(kit.scene().items.firstOrNull { it.id == "handRow/$companion" }, "an ordinary hand card now")
        assertNotNull(kit.scene().items.firstOrNull { it.cardId == companion && it.zone == PlayZone.HAND && !it.fromElsewhere })
    }

    // ZON-146, ZON-147, ZON-148 (owner, 2027-01-01: the text over a companion's chip began with "Flash", its companion line lost): a companion that has flash
    // itself is drawn on both tables with its own card data, its companion line first, outside the game and in the hand
    @Test fun aCompanionIsDrawnWithItsWholeText() {
        kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD, "Mountain"), companion = true,
            companionText = "Flash\nWhen Ember Stowaway enters, it deals 1 damage to any target.")))
        kit.opening()
        val own = kit.f.outside.single()
        val line = own.definition.faces.single().rulesText.lines().first()
        for (game in listOf(kit.alice, kit.bob)) {
            val play = game.play()
            assertEquals(own.digest, play.board.cards.single { it.id == companion }.definition, "on ${game.me}'s table")
            assertEquals(own.definition.faces.single().rulesText, cardText(play, companion))
        }
        kit.tap(rowItem())
        toolkit.hand.held = 0
        render()
        compose.onNodeWithContentDescription("Details Companion {3}").assertExists()
        // ZON-147: the popup says the companion line and why not, nothing of the card's other text
        compose.onNodeWithText(line, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Not enough mana.", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Flash", substring = true, useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/companion/chip-held.png", "Alice holds the greyed chip \"Companion {3}\" of her companion, which has flash itself: the popup " +
            "above it says only the card's companion line with its reminder text, then \"Not enough mana.\"")
    }

    // LOB-297, LOB-294: a deck dealt at random as the game started: the same dialog on the table, over the dealt hand, with no Cancel; until it is
    // answered Keep and Mulligan are refused, then the companion is revealed and she keeps
    @Test fun theGameAsksForTheCompanionOfADealtDeck() {
        kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SHARD, "Mountain"), companion = true, companionChosen = false)))
        assertEquals(7, kit.state().player(kit.me).hand.size, "her hand is dealt already")
        render()
        option("Ember Stowaway").assertIsEnabled().assertIsSelected()
        option("No companion").assertIsEnabled().assertIsNotSelected()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        captureShot("$SCREENSHOTS/companion/dealt.png", "Alice's deck was dealt at random as the game started: her table asks for her companion with the lobby's " +
            "dialog, without Cancel, Ember Stowaway selected as the only one; her dealt hand lies behind it.")
        assertFalse(toolkit.opening(TableActionIntent.Keep(kit.scope)), "Keep waits for her choice")
        assertEquals("Choose your companion first.", toolkit.error)
        compose.onNodeWithTag(COMPANION_OK_TAG).performClick()
        compose.runOnIdle { frame++ }
        compose.waitForIdle()
        compose.onNodeWithTag("companion-dialog").assertDoesNotExist()
        assertTrue(arcanum.engine.state.ObjectStatus.RevealedCompanion in kit.state().let { it.obj(it.player(kit.me).outside.first()) }!!.statuses)
        assertTrue(toolkit.opening(TableActionIntent.Keep(kit.scope)), "then she keeps: ${toolkit.error}")
    }

    // HIS-301: the companion revealed as the game starts opens a panel with OK on the other player's table, whose view the server begins before
    // the start; its own player's table shows none
    @Test fun theOtherPlayerIsShownTheCompanionRevealed() {
        val f = kit.f
        val model = f.model.copy()
        fun table(viewer: String) = EngineGame(f.game.id, viewer, f.base, EngineSnapshot(f.codec.encodeDefinitions(),
            f.id("root"), f.start.id, f.codec.encodeModel(model), localHeads = mapOf(f.a to f.start.id, f.b to f.start.id) + (viewer to f.id("root")),
            settings = PLAYS_ON, baseId = f.id("root"), base = f.rootState, events = listOf(f.codec.encodeEvent(f.start)))).also { game ->
            game.startPlayback()
            var guard = 0
            while (game.shown?.reveal == null && game.shown?.status is org.asyncttwiz.protocol.game.GameDevice.Status.Playing && guard++ < 50) game.step()
        }
        assertNull(table(f.a).shown?.reveal, "Alice chose it: no panel for her")
        val bob = table(f.b)
        val reveal = assertNotNull(bob.shown?.reveal, "Bob's panel")
        assertTrue(reveal.companion)
        assertEquals(listOf(companion), reveal.cards.map { it.value })
        val routes = EngineTableRoutes(f.b, { bob }, {}, { bob.play() }).apply { opponentName = "Alice" }
        val tools = TableToolkitController(f.b, { bob.play() }, { routes.canAct() }, { action, _ -> routes.local(listOf(action)) },
            playBatch = { actions, _ -> routes.local(actions) }, engine = routes)
        compose.setContent { MaterialTheme { NoRipples { CompositionLocalProvider(LocalEngineRoutes provides routes) {
            Box(Modifier.fillMaxSize()) {
                TableSurface(f.game, bob.play(), f.b, false, Modifier.fillMaxSize(), onIntent = tools::handle, toolkit = tools,
                    runtime = TableRuntimeHooks(navigation = {}, chat = {}))
            }
        } } } }
        compose.waitForIdle()
        compose.onNodeWithText("Alice revealed their companion", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/companion/revealed.png", "Bob's table as the game starts: Alice chose Ember Stowaway as her companion with her Ready, so a panel " +
            "above his hand, titled \"Alice revealed their companion\", shows the card with an OK button.")
    }

    // ZON-148: Bob's table lists Alice's companion with the cards she may use from outside her hand, badged as a companion, and he sees the card
    @Test fun theOtherPlayersCompanionIsInTheirPlayableList() {
        kit.opening()
        val table = kit.bob.play()
        val life = TablePresentation.scene(kit.f.game, table, kit.f.b, 412f, 892f, false, computed = table.values!!.computed).items
            .single { it.id == "life/${kit.f.a}" }
        val shown = life.stateChips.single { it.playable.isNotEmpty() }.playable.single()
        assertEquals(Triple("Ember Stowaway", "Companion", companion), Triple(shown.name, shown.zone, shown.cardId))
        assertTrue(shown.companion)
        render(kit.f.b)
        compose.onNodeWithTag(OtherPlayableChip.TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("$ZONE_BADGE_TAG/companion", useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/companion/other-player.png", "Bob's table: he tapped the cyan \"▶1\" chip in Alice's row, and its list \"Playable from other zones\" " +
            "shows her revealed companion Ember Stowaway as a small card with the paw badge in its top-right corner.")
    }
}
