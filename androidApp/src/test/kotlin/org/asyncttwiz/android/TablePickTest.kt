package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D1 (owner playtest 2026-11-07): a cost or choice whose every candidate is a battlefield permanent is picked on the table
 * as targets are (STK-047, STK-151, STK-152, STK-153): the slim bar with the question, the candidates glowing, a group of identical ones opening on a
 * tap; a choice among cards elsewhere (a discard from the hand) keeps its panel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TablePickTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private fun render(kit: EngineTableKit) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize()) {
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Alice casts her (free) [name] from her hand and lets it resolve. */
    private fun EngineTableKit.castFree(name: String) {
        val card = atw(hand(name).first())
        assertTrue(toolkit.cast.start(card), "$name is cast: ${toolkit.error}")
        playOn("$name on the battlefield") { card in field(name).map(::atw) && aliceMain() }
    }

    // D1, STK-047, STK-151, STK-152, STK-044, STK-178, STK-023: Alice taps her Ember Altar ("{T}, Sacrifice another creature: …"): the creature
    // to sacrifice is picked on the table, not in a panel: the slim bar says "Sacrifice" over the ability's text, the Altar at
    // its right, her two Ash Pups glow violet (the Altar doesn't); a tap on a Pup sacrifices it and the ability goes on the
    // Stack
    @Test fun aSacrificeCostIsPickedOnTheTable() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.ALTAR, Choices.PUP, Choices.PUP))))
        kit.opening()
        kit.castFree(Choices.ALTAR)
        kit.castFree(Choices.PUP)
        kit.castFree(Choices.PUP)
        val altar = kit.atw(kit.field(Choices.ALTAR).single())
        val pups = kit.field(Choices.PUP).map(kit::atw)
        assertEquals(2, pups.size)
        kit.tap(kit.item(altar))
        val cast = kit.toolkit.cast
        assertTrue(cast.targeting, "the sacrifice is picked on the table: ${kit.toolkit.error}")
        val pick = assertIs<TablePick.Objects>(cast.pick)
        assertEquals("Sacrifice", pick.title)
        assertEquals(pups.toSet(), cast.glow(kit.alice.play()).intersect(pups.toSet() + altar), "the Pups glow, the Altar doesn't")
        render(kit)
        compose.onNode(hasText("Sacrifice") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Cast panel").assertDoesNotExist()
        // TBL-117, TBL-173, TBL-130, TBL-165 (owner notes 2026-11-14): the Pups' closed stack, which a tap spreads open rather than picks from, glows
        // as a pile holding choices, both members, not framed as a target
        val spread = compose.onAllNodes(hasContentDescription("${Choices.PUP}, owner", substring = true) and
            SemanticsMatcher("glowing as choices inside") { "choices inside" in it.config.getOrElse(TableMarks) { emptySet() } }).fetchSemanticsNodes()
        assertEquals(2, spread.size, "both Pups of the closed stack glow as choices inside")
        val framed = compose.onAllNodes(hasContentDescription("${Choices.PUP}, owner", substring = true) and
            SemanticsMatcher("framed as a target") { "target" in it.config.getOrElse(TableMarks) { emptySet() } }).fetchSemanticsNodes()
        assertEquals(0, framed.size, "the closed stack isn't framed as a target")
        compose.onRoot().captureShot("$SCREENSHOTS/table-pick/sacrifice-bar.png",
            "Alice tapped her Ember Altar, whose cost sacrifices another creature: the slim bar above her hand says \"Sacrifice\" over " +
                "the ability's text with the ability at its right, and the closed stack of her two Ash Pups, which a tap spreads open, " +
                "glows pulsing violet as a pile holding choices.")
        // Owner notes 2026-11-14: spread open (as a tap on the closed stack opens it, TBL-130, TBL-165, TBL-173), each Pup has the normal targeting glow
        val group = kit.scene().battlefieldGroups.single { it.members.containsAll(pups) }
        kit.toolkit.layoutState.value = kit.toolkit.layoutState.value.copy(expandedGroup = group.key)
        compose.waitForIdle()
        val opened = compose.onAllNodes(hasContentDescription("${Choices.PUP}, owner", substring = true) and
            SemanticsMatcher("framed as a target") { "target" in it.config.getOrElse(TableMarks) { emptySet() } }).fetchSemanticsNodes()
        assertEquals(2, opened.size, "both Pups framed as targets once spread")
        compose.onRoot().captureShot("$SCREENSHOTS/table-pick/sacrifice-spread.png",
            "Alice opened the glowing stack of her Ash Pups while picking the Ember Altar's sacrifice: it spread open, and each Pup " +
                "now has the normal violet targeting glow, to be picked by a tap of its own.")
        // A tap on a Pup picks it: the cost's one creature, so the ability goes on at once
        kit.tap(kit.item(pups[0]))
        assertTrue(!cast.targeting, "the pick answered the cost: ${kit.toolkit.error}")
        kit.playOn("the Pup sacrificed, the Altar's ability resolved") {
            kit.field(Choices.PUP).size == 1 && kit.state().stack.isEmpty() && kit.aliceMain()
        }
        assertEquals(22, kit.state().player(kit.me).life.toInt(), "the ability resolved: Alice gained 2")
    }

    // STK-230, STK-181 (problem report PKSNR3: the other player's modal spell asked "Choose one —" with nothing highlighted), CR 700.2:
    // a choice on the table asked with its chosen mode's line shows the spell's whole text, that mode's clause shining violet
    @Test fun aChosenModesClauseShinesInThePickBar() {
        val kit = EngineTableKit()
        kit.opening()
        val text = "Choose one —\n• Target opponent exiles a creature they control.\n• Target opponent exiles an enchantment they control."
        val mode = "Target opponent exiles an enchantment they control."
        val decision = arcanum.engine.decision.Decision.ChooseObjects(arcanum.engine.decision.DecisionId("pksnr3"),
            arcanum.engine.state.PlayerId(kit.f.a), null, kit.state().battlefield.take(2), 1, 1, mode)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                    Box(Modifier.fillMaxSize()) {
                        TablePickBar(TablePick.Objects(decision), text, null, 0, false, {}, null, kit.alice.play(), "test")
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Question: $text", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Choosing now: $mode", useUnmergedTree = true).assertExists()
    }

    // STK-260 (independent review, 2026-12-24: the bar cut its title after two lines): a question naming the player chosen for is the title whole,
    // however long it gets with their name
    @Test fun aQuestionNamingAPlayerIsTheTitleWhole() {
        val kit = EngineTableKit()
        kit.opening()
        val name = "Bartholomew the Extraordinarily Patient Planeswalker"
        val decision = Decision.ChooseObjects(arcanum.engine.decision.DecisionId("they"), kit.me, null, emptyList(), 1, 1,
            "Choose a creature from among the nonland permanents they control.", they = listOf(kit.other))
        bar(kit, names = mapOf(kit.f.b to name)) { TablePickBar(TablePick.Objects(decision), null, null, 0, false, {}, null, kit.alice.play(), "test") }
        val title = compose.onNode(isHeading())
        title.assertTextEquals("Choose a creature from among the nonland permanents they ($name) control.")
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        title.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertTrue(layout.single().lineCount > 2 && !layout.single().hasVisualOverflow, "shown whole, in ${layout.single().lineCount} lines")
    }

    // STK-176, STK-145, TRN-114 (independent review, 2026-12-24: Done went away with the hidden bar, and the eye hid the next choice's bar too):
    // the bar of up to two targets hidden with its eye to see the board: None, then Done with one picked, stays on the main button; the
    // next choice's bar opens shown
    @Test fun doneStaysWhileTheBarIsHiddenAndTheNextBarOpensShown() {
        val kit = EngineTableKit()
        kit.opening()
        val slot = MainSlot()
        fun targets(id: String) = TablePick.Targets(Decision.Targets(arcanum.engine.decision.DecisionId(id), kit.me, null, "target",
            listOf(TargetRef.Player(kit.me), TargetRef.Player(kit.other)), 0, 2))
        val pick = androidx.compose.runtime.mutableStateOf(targets("first"))
        val picked = androidx.compose.runtime.mutableIntStateOf(0)
        var confirmed = 0
        bar(kit, slot) { TablePickBar(pick.value, null, null, picked.intValue, true, { confirmed++ }, null, kit.alice.play(), "test") }
        compose.onNodeWithContentDescription("Choose targets").assertExists()
        assertEquals("None", slot.action?.label)
        compose.onNodeWithContentDescription("Hide bar").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Choose targets").assertDoesNotExist()
        assertEquals("None", slot.action?.label, "still on the main button")
        compose.runOnIdle { picked.intValue = 1 }
        compose.waitForIdle()
        assertEquals("Done", slot.action?.label, "Bob picked on the board, the bar still hidden")
        compose.onNodeWithContentDescription("Choose targets").assertDoesNotExist()
        compose.runOnIdle { slot.action!!.run() }
        assertEquals(1, confirmed)
        compose.runOnIdle { pick.value = targets("second"); picked.intValue = 0 }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Choose targets").assertExists()
        assertTrue(AppLog.text().lines().any { "opens shown for the next choice" in it }, "logged")
    }

    /** A slim [content] bar alone over Alice's empty table, her main button's [slot] beside it. */
    private fun bar(kit: EngineTableKit, slot: MainSlot? = null, names: Map<String, String> = mapOf(kit.f.a to "Alice", kit.f.b to "Bob"),
        content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes, LocalMainSlot provides slot, LocalPlayerNames provides names) {
                        Box(Modifier.fillMaxSize()) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // STK-047, STK-143, STK-148, STK-142 (owner 2026-11-11, which pick is which), CR 702.6a, 601.2c, 601.2h: Alice taps her Ember Hauberk ("Equip—Sacrifice a
    // creature."): its target, picked first, has no phrase of its own, so "Equip" shines; then the sacrifice's "a creature"
    // shines, the target named after "Equip" in brackets, and the picked Pup carries an "Equip" chip on the table
    @Test fun theEquipsTargetAndSacrificeShowWhichPickIsWhich() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.HAUBERK, Choices.PUP, Choices.ELF_BEAR))))
        kit.opening()
        kit.castFree(Choices.HAUBERK)
        kit.castFree(Choices.PUP)
        kit.castFree(Choices.ELF_BEAR)
        val hauberk = kit.atw(kit.field(Choices.HAUBERK).single())
        val pup = kit.atw(kit.field(Choices.PUP).single())
        kit.tap(kit.item(hauberk))
        val cast = kit.toolkit.cast
        assertTrue(cast.targeting, "the equip's target is picked on the table: ${kit.toolkit.error}")
        assertEquals("Equip", cast.pickText(kit.alice.play())?.now)
        kit.tap(kit.item(pup))
        assertIs<TablePick.Objects>(cast.pick, "then the sacrifice: ${kit.toolkit.error}")
        render(kit)
        compose.onNodeWithContentDescription("Question: Equip (${Choices.PUP})—Sacrifice a creature.", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Choosing now: a creature", useUnmergedTree = true).assertExists()
        compose.onNode(hasTestTag(ROLE_CHIP_TAG) and hasContentDescription("Equip: ${Choices.PUP}", substring = true), useUnmergedTree = true).assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/table-pick/equip-sacrifice-bar.png",
            "Alice tapped her Ember Hauberk and picked her Ash Pup as its equip target: the bar shows \"Equip (Ash Pup)—Sacrifice a " +
                "creature.\" with \"a creature\" lit in violet as the pick now, and the Pup carries a violet \"Equip\" chip on the table.")
        // TBL-240 (owner, 2026-11-26): the chip, above the Pup's top left corner, takes no touch of its own: holding it inspects the Pup
        val chip = compose.onNode(hasTestTag(ROLE_CHIP_TAG), useUnmergedTree = true)
        val area = chip.fetchSemanticsNode().boundsInRoot
        val card = kit.scene().items.first { it.cardId == pup && it.battlefieldCard }.bounds
        assertTrue(area.center.y < card.y * compose.density.density, "the chip's middle lies above the card: $area, $card")
        // The frames' clock stopped while the finger is down: a held finger keeps asking for frames, so the screen is never idle
        compose.mainClock.autoAdvance = false
        try {
            chip.performTouchInput { down(center) }
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithContentDescription("Card inspection content", useUnmergedTree = true).assertExists()
            compose.onNodeWithContentDescription("Card image: ${Choices.PUP}", useUnmergedTree = true).assertExists()
        } finally {
            chip.performTouchInput { up() }
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
    }

    // STK-047, STK-147 (owner, 2026-11-12: "tap me, your choices are inside"): Alice casts a Hedge Study, then a Hedge Recall ("Return
    // target card from your graveyard to your hand"): her graveyard, holding the Study, glows over its whole face, pulsing,
    // and says so to accessibility services; her exile and library, holding nothing to pick, don't
    @Test fun aPileHoldingATargetGlows() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.STUDY, Choices.RECALL))))
        kit.opening()
        val study = kit.atw(kit.hand(Choices.STUDY).first())
        assertTrue(kit.toolkit.cast.start(study), "the Study is cast: ${kit.toolkit.error}")
        kit.playOn("the Study in the graveyard") { kit.state().player(kit.me).graveyard.size == 1 && kit.aliceMain() }
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.RECALL).first())), "the Recall is cast: ${kit.toolkit.error}")
        val cast = kit.toolkit.cast
        assertTrue(cast.targeting, "its target is picked on the table: ${kit.toolkit.error}")
        val graveyard = kit.pile(org.asyncttwiz.protocol.PlayZone.GRAVEYARD)
        assertTrue(graveyard.id in cast.glow(kit.alice.play()), "the graveyard holds the target")
        render(kit)
        fun marked(pile: TableItem) = compose.onAllNodes(hasContentDescription(pile.label) and
            SemanticsMatcher("glowing, choices inside") { "choices inside" in it.config.getOrElse(TableMarks) { emptySet() } }).fetchSemanticsNodes().size
        assertEquals(1, marked(graveyard), "the graveyard glows")
        assertEquals(0, marked(kit.pile(org.asyncttwiz.protocol.PlayZone.EXILE)), "the exile doesn't")
        assertEquals(0, marked(kit.pile(org.asyncttwiz.protocol.PlayZone.LIBRARY)), "the library doesn't")
        compose.onRoot().captureShot("$SCREENSHOTS/table-pick/pile-choice-glow.png",
            "Alice cast a Hedge Recall, whose target is a card in her graveyard: while she picks it, her graveyard, holding the Hedge " +
                "Study she cast before, glows violet over its whole face with rings around it, pulsing, so it reads as \"tap me, " +
                "your choices are inside\".")
    }

    // D1, STK-030, STK-187, STK-047, STK-151, STK-153: an engine choice of battlefield permanents is a table pick, its candidates as targets and its
    // answer the chosen cards; a choice of cards in the hand (a discard) keeps its panel
    @Test fun onlyAChoiceAmongBattlefieldPermanentsIsPickedOnTheTable() {
        val kit = EngineTableKit()
        val discard = kit.toAliceDiscard()
        assertNull(TablePick.of(discard, kit.state()), "a discard from the hand keeps its panel")
        render(kit)
        assertTrue(!kit.toolkit.flows.targeting, "the discard is a panel")
        compose.onNodeWithContentDescription("Automatum choice").assertExists()
        // A plain pick among the same hand cards still keeps its panel: only battlefield candidates go to the table
        assertNull(TablePick.of(discard.copy(min = 1, max = 1, text = "Choose to exile a card"), kit.state()))
    }

    // D1, STK-047, STK-151: a table pick of permanents answers with the chosen cards, its candidates being their objects as targets
    @Test fun aPickOfPermanentsAnswersWithTheChosenCards() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.PUP))))
        kit.opening()
        kit.castFree(Choices.PUP)
        kit.castFree(Choices.PUP)
        val pups = kit.field(Choices.PUP)
        val choice = arcanum.engine.decision.Decision.ChooseObjects(arcanum.engine.decision.DecisionId("d"), kit.me, null, pups, 1, 1,
            "Choose to sacrifice a creature")
        val pick = assertIs<TablePick.Objects>(TablePick.of(choice, kit.state()))
        assertEquals("Sacrifice a creature", pick.title)
        assertEquals(pups.map { TargetRef.Object(it) }, pick.options)
        assertEquals(arcanum.engine.decision.Answer.Objects(listOf(pups[1])), pick.answer(listOf(TargetRef.Object(pups[1]))))
        // Too long a sentence for a title says how many to pick
        assertEquals("Choose one", assertIs<TablePick.Objects>(TablePick.of(choice.copy(text =
            "Each opponent sacrifices a creature of their choice."), kit.state())).title)
    }
}
