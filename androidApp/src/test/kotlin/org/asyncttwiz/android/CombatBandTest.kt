package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.CombatRole
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.TurnPosition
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The combat band (owner playtest 2026-11-06): always between the battlefields, collapsed to the row of target chips while
 * attackers are declared with none staged, opened by staging the first attacker, its lanes under the chips; the creatures
 * that may attack glowing red-orange (more under a finger); the defender's blocks with their arrows; the attacker placing
 * blocks to assume on the lanes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CombatBandTest {
    @get:Rule val compose = createComposeRule()
    private var k = EngineTableKit()

    @After fun forget() = AutomatumBoards.reset()

    /** [viewer]'s table as [EngineTableScreen] draws it (the blocks placed to assume on the attacker's lanes). */
    private fun render(viewer: String = k.f.a, landscape: Boolean = false) {
        val game = if (viewer == k.f.a) k.alice else k.bob
        val routes = if (viewer == k.f.a) k.routes else k.bobRoutes
        val toolkit = if (viewer == k.f.a) k.toolkit else k.bobToolkit
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes) {
                        Box(Modifier.fillMaxSize()) {
                            val play = game.play().let { b -> routes.assuming()?.board(b) ?: b }
                            TableSurface(k.f.game, play, viewer, landscape, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true,
                                    waitingLine = routes.waitingLine(play)))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Bob's Main 1: a Mountain, then an Ember Cub, so he has a creature to block with. */
    private fun bobCastsACub() {
        k.bobMain = { s ->
            val land = k.scenario.cards(s, k.other, s.player(k.other).hand, "Mountain").firstOrNull()
            val cub = k.scenario.cards(s, k.other, s.player(k.other).hand, "Ember Cub").firstOrNull()
            when {
                (s.turn.landsPlayed[k.other] ?: 0) == 0 && land != null -> { k.bob.send(listOf(Input.PlayLand(k.other, land))); true }
                cub != null && k.scenario.cards(s, k.other, s.battlefield, "Ember Cub").isEmpty() &&
                    k.scenario.cards(s, k.other, s.battlefield, "Mountain").any { s.obj(it)?.tapped == false } -> {
                    k.bob.send(k.scenario.cast(s, k.other, Input.Cast(k.other, cub))); true
                }
                else -> false
            }
        }
    }

    /** Alice declaring attackers with a ready Cub (Bob has a Cub too); the combat worked out. Returns her Cub. */
    private fun aliceDeclaring(): String {
        bobCastsACub()
        val attacker = k.toReadyCub()
        k.bobMain = null
        k.toAttacks()
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        return attacker
    }

    /** Alice has attacked with three Ember Cubs (a Cub in her first turn, two in her second); Bob, with a Cub of his own and
     * an untapped creature to block with, is declaring blockers, the combat worked out on his table. */
    private fun bobDeclaringAgainstThree(): List<String> {
        val cubs = aliceStagedThree()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        return cubs
    }

    /** Alice declares attackers with three Ember Cubs (a Cub in her first turn, two in her second) staged against Bob, who
     * has a Cub of his own. */
    private fun aliceStagedThree(): List<String> {
        bobCastsACub()
        k.toReadyCub()
        k.playLand()
        k.castCub()
        k.castCub()
        k.bobMain = null
        assertTrue(k.toolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        k.playOn("Alice's Main 1 with three ready Cubs") { k.aliceMain() && k.scenario.creatures(k.state(), k.me, ready = true).size == 3 }
        k.toAttacks()
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        val cubs = k.field("Ember Cub").map(k::atw)
        assertTrue(k.toolkit.stage(k.alice.play(), cubs, null), "all three staged")
        k.settle()
        return cubs
    }

    private fun slots() = compose.onAllNodesWithTag(COMBAT_SLOT_TAG, useUnmergedTree = true)

    // CMB-034, CMB-077, CMB-078 (owner, 2026-11-08): for the whole declare blockers step each attacker has a dashed slot, brighter once the
    // creature selected may block it; "Choose blockers" on the band until the first block; a tap on a slot blocks as a tap on
    // the attacker does and the slot goes
    @Test fun eachAttackerHasADashedBlockerSlot() {
        bobDeclaringAgainstThree()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        render(k.f.b)
        slots().assertCountEquals(3)
        compose.onNodeWithText(CHOOSE_BLOCKERS).assertExists()
        compose.onAllNodes(hasTestTag(COMBAT_SLOT_TAG) and hasStateDescription("free"), useUnmergedTree = true).assertCountEquals(3)
        captureShot("$SCREENSHOTS/combat-band/blocker-slots.png",
            "Alice attacks with three Ember Cubs and Bob declares blockers: in the band, mirrored for him, each attacker has a dashed blocker slot, \"Choose blockers\" sits between the rows until the first block, and his creature that may block glows red-orange.")
        k.tap(k.item(blocker, viewer = k.f.b), k.bobToolkit, k.f.b)
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(COMBAT_SLOT_TAG) and hasStateDescription("may go here"), useUnmergedTree = true).assertCountEquals(3)
        assertTrue(framed(blocker, k.f.b), "his Cub framed where it stands")
        captureShot("$SCREENSHOTS/combat-band/blocker-slots-selected.png",
            "Bob tapped his Ember Cub to place it: it is framed violet, the three attackers it may block glow violet and their dashed slots are brighter.")
        val slot = k.scene(k.f.b).combatSlots.first { it.role == CombatRole.BLOCKER }
        compose.runOnIdle { assertTrue(k.bobToolkit.tapCombatSlot(k.scene(k.f.b), slot.bounds.center), "the tap on the slot") }
        k.settle(bobActs = false)
        compose.waitForIdle()
        assertEquals(1, k.bob.device.model.table.blockDraft.orEmpty().size, "the block staged")
        assertEquals(2, k.scene(k.f.b).combatSlots.count { it.role == CombatRole.BLOCKER }, "the filled slot gone")
    }

    /** Whether [card]'s battlefield card on [viewer]'s table has the picked blocker's violet frame: the pixel in the middle of it, 2 dp out
     * from the card's left edge. */
    private fun framed(card: String, viewer: String): Boolean {
        val b = k.item(card, viewer = viewer).bounds
        val pixel = compose.onNodeWithContentDescription("Shared table").captureToImage().toPixelMap()[(b.x - 2f).toInt(), b.center.y.toInt()]
        fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < .04f
        return near(pixel.red, AutomatumViolet.red) && near(pixel.green, AutomatumViolet.green) && near(pixel.blue, AutomatumViolet.blue)
    }

    // CMB-034, CMB-032, CMB-071 (independent review, 2026-12-24: only the copies on the band were framed): the creature picked as the blocker to place
    // is framed in violet where it stands, of a stack of two its topmost one and not the other; tapped again it no longer is
    @Test fun theCreaturePickedToBlockWithIsFramedWhereItStands() {
        val pup = EngineGameFixture.Choices.PUP
        k = EngineTableKit(EngineCombatScenario(EngineGameFixture(creatures = true, bobCards = listOf(pup, "Mountain"))))
        k.bobMain = { s ->
            val card = k.scenario.cards(s, k.other, s.player(k.other).hand, pup).firstOrNull()
            if (card == null || k.scenario.cards(s, k.other, s.battlefield, pup).size >= 2) false
            else { k.bob.send(k.scenario.cast(s, k.other, Input.Cast(k.other, card))); true }
        }
        val attacker = k.toReadyCub()
        k.bobMain = null
        k.toAttacks()
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        attackWith(attacker)
        val stack = k.scene(k.f.b).battlefieldGroups.single { g -> k.field(pup, k.other).map(k::atw).any { it in g.members } }
        assertEquals(2, stack.members.size, "his two Pups in one stack")
        val (under, top) = stack.members
        render(k.f.b)
        assertFalse(framed(top, k.f.b) || framed(under, k.f.b), "nothing picked yet")
        tapAsTheTable(k.item(under, viewer = k.f.b), k.bobToolkit, k.f.b)
        compose.waitForIdle()
        assertEquals(top, k.bobToolkit.combat.selected, "a tap on the stack picks its topmost Pup")
        assertTrue(framed(top, k.f.b), "the picked Pup framed")
        assertFalse(framed(under, k.f.b), "the other Pup isn't")
        tapAsTheTable(k.item(top, viewer = k.f.b), k.bobToolkit, k.f.b)
        compose.waitForIdle()
        assertNull(k.bobToolkit.combat.selected, "tapped again: no longer picked")
        assertFalse(framed(top, k.f.b))
    }

    /** A finger's tap on [item] of [viewer]'s table, dispatched as the table's surface dispatches it: a battlefield card's tap is its
     * group's ([TableToolkitController.tap]). */
    private fun tapAsTheTable(item: TableItem, by: TableToolkitController, viewer: String) {
        lateinit var owner: TableGestureCoordinator
        owner = TableGestureCoordinator({ intent ->
            if (intent is TableIntent.Actions) owner.actionItem?.let { by.tap(owner.capturedActions ?: intent, it, k.scene(viewer)) }
        })
        owner.update(k.scene(viewer), true)
        owner.down(item.bounds.center, 0); owner.up(item.bounds.center, 40); owner.tick(1_000)
    }

    // STK-034, CMB-094, CMB-093, CMB-033, CR 510.1c–d (independent review, 2026-12-24: the panel never opened): Alice divides her Cub's damage
    // between two blockers, one of which also blocks her other Cub: meanwhile Bob may give that blocker's division, in the panel attached to
    // the band. Ready gives it, Withdraw takes it back, the eye hides the panel with what is divided kept; when it comes up it is applied
    // without asking him
    @Test fun aDivisionStillToComeIsGivenWhileTheOtherPlayerDivides() {
        val pup = EngineGameFixture.Choices.PUP
        val twinguard = EngineGameFixture.Choices.TWINGUARD
        k = EngineTableKit(EngineCombatScenario(EngineGameFixture(creatures = true, bobCards = listOf(pup, twinguard, "Mountain"))))
        k.bobMain = { s ->
            val card = listOf(pup, twinguard).filter { k.scenario.cards(s, k.other, s.battlefield, it).isEmpty() }
                .firstNotNullOfOrNull { k.scenario.cards(s, k.other, s.player(k.other).hand, it).firstOrNull() }
            if (card != null) k.bob.send(k.scenario.cast(s, k.other, Input.Cast(k.other, card)))
            card != null
        }
        k.toReadyCub()
        k.castCub()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.End(k.scope)), "End turn")
        k.playOn("Alice's Main 1 with two ready Cubs") { k.aliceMain() && k.scenario.creatures(k.state(), k.me, ready = true).size == 2 }
        k.bobMain = null
        k.toAttacks()
        val (first, second) = k.field("Ember Cub")
        assertTrue(k.toolkit.stage(k.alice.play(), listOf(first, second).map(k::atw), null), "both staged")
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (2)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        val guard = k.field(twinguard, k.other).single()
        k.bob.send(listOf(Input.DeclareBlockers(k.other, listOf(Block(guard, first), Block(k.field(pup, k.other).single(), first), Block(guard, second)))))
        k.playOn("Alice dividing her Cub's damage") {
            if (k.alice.device.status == GameDevice.Status.YourMove && k.state().pending == null && k.state().priority.holder == k.me)
                k.toolkit.automatumStep(TableActionIntent.Next(k.scope))
            k.state().pending?.decision is Decision.Divide && k.bob.device.status is GameDevice.Status.Waiting
        }
        val dividing = assertIs<Decision.Divide>(k.state().pending?.decision)
        assertEquals(k.me to first, dividing.player to dividing.source, "Alice divides first")
        fun bobsTable() { k.settle(bobActs = false); k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play())); show(k.f.b) }
        fun given() = k.bob.device.model.table.earlyAnswers.values.toList()
        fun shares() = assertIs<Answer.Division>(given().single().answer).shares.associate { (it.target as TargetRef.Object).id to it.amount }
        fun panel() = compose.onAllNodesWithContentDescription("Early division")
        bobsTable()
        panel().assertCountEquals(1)
        compose.onNodeWithText("Ready").assertIsEnabled()
        compose.onAllNodesWithText("Withdraw").assertCountEquals(0)
        captureShot("$SCREENSHOTS/combat-band/early-division.png",
            "Bob's phone: his Ember Twinguard blocks both of Alice's attacking Cubs and she is dividing her first Cub's damage between his two blockers, so his own division, which comes next, is offered already in a panel attached to the band: both damage to the second Cub suggested (his Ash Pup's 1 is enough for the first), Ready to give it.")
        // Both to the first Cub instead; the eye hides the panel and what is divided is still there after
        val early = assertNotNull(k.bobToolkit.combat.earlyFor(k.bob.play(), k.f.b, k.f.a, newest = true))
        val at = early.among.indexOf(MtgRef.Card(k.atw(first), (first as ObjectId.Card).zoneChanges))
        assertEquals(2, early.suggested[early.among[1 - at]], "both to the second: ${early.suggested}")
        repeat(2) { compose.onAllNodesWithContentDescription("One less")[1 - at].performClick(); compose.waitForIdle() }
        compose.onNodeWithText("Ready").assertIsNotEnabled()
        repeat(2) { compose.onAllNodesWithContentDescription("One more")[at].performClick(); compose.waitForIdle() }
        compose.onNodeWithContentDescription("Hide early division").performClick()
        compose.waitForIdle()
        panel().assertCountEquals(0)
        compose.onAllNodesWithText("Ready").assertCountEquals(0)
        compose.onNodeWithContentDescription("Show early division").performClick()
        compose.waitForIdle()
        fun top(row: String) = compose.onNodeWithContentDescription(row).fetchSemanticsNode().boundsInRoot.top
        assertEquals(at == 0, top("Ember Cub: 2") < top("Ember Cub: 0"), "both still on the first Cub")
        // Ready gives it, Withdraw takes it back
        compose.onNodeWithText("Ready").assertIsEnabled().performClick()
        bobsTable()
        val answer = given().single()
        assertEquals(k.other, answer.player)
        assertTrue(answer.key.endsWith(":$guard"), "for his Twinguard: ${answer.key}")
        assertEquals(mapOf(first to 2, second to 0), shares())
        compose.onNodeWithText("Ready: applied when your division comes up.").assertExists()
        compose.onNodeWithText("Ready").assertIsNotEnabled()
        compose.onNodeWithText("Withdraw").assertIsEnabled().performClick()
        bobsTable()
        assertEquals(emptyList(), given(), "withdrawn")
        compose.onAllNodesWithText("Withdraw").assertCountEquals(0)
        // Withdrawn, the panel starts from the suggestion again
        repeat(2) { compose.onAllNodesWithContentDescription("One less")[1 - at].performClick(); compose.waitForIdle() }
        repeat(2) { compose.onAllNodesWithContentDescription("One more")[at].performClick(); compose.waitForIdle() }
        compose.onNodeWithText("Ready").performClick()
        bobsTable()
        assertEquals(mapOf(first to 2, second to 0), shares(), "given again")
        assertEquals(given(), k.alice.device.model.table.earlyAnswers.values.toList(), "her phone has it too")
        // Alice answers: his division is made as he gave it, so her second Cub isn't dealt any damage
        k.alice.send(listOf(Input.Answer(dividing.id, Answer.Division(dividing.suggested))))
        k.playOn("the combat damage") { k.state().pending == null && k.state().turn.step != TurnStep.DeclareBlockers }
        assertEquals(listOf(second), k.field("Ember Cub"), "her second Cub survives")
        bobsTable()
        panel().assertCountEquals(0)
    }

    // CMB-034, CMB-077, CMB-007 (owner, 2026-11-08): the slots with several attackers in landscape
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun theBlockerSlotsInLandscape() {
        bobDeclaringAgainstThree()
        render(k.f.b, landscape = true)
        slots().assertCountEquals(3)
        captureShot("$SCREENSHOTS/combat-band/blocker-slots-landscape.png",
            "In landscape Alice attacks with three Ember Cubs and Bob declares blockers: the band, zoomed with the battlefields, holds a dashed slot over each attacker and \"Choose blockers\" between the rows.")
    }

    // CMB-028, CMB-069, CMB-058 (owner, 2026-11-08): declaring attackers, the active lane has the same dashed slot at its end, in room the lane
    // keeps for it: it moves on as attackers join; the collapsed band has none
    @Test fun theActiveLaneHasADashedAttackerSlot() {
        val attacker = aliceDeclaring()
        assertTrue(k.scene().combatSlots.isEmpty(), "the collapsed band has none")
        k.tap(k.item(attacker))
        k.settle()
        render()
        slots().assertCountEquals(1)
        val scene = TablePresentation.scene(k.f.game, k.alice.play(), k.f.a, 412f, 892f, false, attackerSlots = true)
        val copy = scene.items.first { it.viewport == "combat" && it.sourceId == attacker }
        val slot = scene.combatSlots.single { it.role == CombatRole.ATTACKER }
        assertEquals(copy.bounds.y, slot.bounds.y, .001f, "in the attackers' row")
        assertTrue(slot.bounds.x >= copy.bounds.right, "after the attacker")
        assertEquals(null, scene.combatDestination(slot.bounds.center)!!.pairId, "a drop on it is a new attacker")
        captureShot("$SCREENSHOTS/combat-band/attacker-slot.png",
            "Alice staged her Ember Cub: the band opened and the lane of her active target, Bob, has a dashed slot for the next attacker beside it.")
    }

    // CMB-012, CMB-058, CMB-028, CMB-069 (owner playtest 2026-11-10): when the attack is declared and the slot goes the attackers stay put: the
    // slot takes no part in placing them, it only sits in the room the lane keeps after them
    @Test fun theAttackersStayPutWhenTheSlotGoes() {
        val cubs = aliceStagedThree()
        fun copies(slots: Boolean) = TablePresentation.scene(k.f.game, k.alice.play(), k.f.a, 412f, 892f, false, attackerSlots = slots)
            .let { scene -> scene to cubs.associateWith { cub -> scene.items.single { it.viewport == "combat" && it.sourceId == cub }.bounds } }
        val (staging, staged) = copies(true)
        val slot = staging.combatSlots.single { it.role == CombatRole.ATTACKER }
        assertTrue(staged.values.all { slot.bounds.x >= it.right }, "the slot after them")
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
        k.playOn("the attack declared", bobActs = false) { k.state().combat?.attackers?.size == 3 }
        val (declared, after) = copies(false)
        assertTrue(declared.combatSlots.none { it.role == CombatRole.ATTACKER }, "no attacker slot once declared")
        for (cub in cubs) {
            assertEquals(staged.getValue(cub).x, after.getValue(cub).x, .001f, "$cub stays put")
            assertEquals(staged.getValue(cub).y, after.getValue(cub).y, .001f, "$cub stays put")
        }
    }

    /** The phone shown by [show] (whose table, a board of theirs or their live one, and a count that redraws it). */
    private var phone by androidx.compose.runtime.mutableStateOf(Triple<String, TableBoard?, Int>("", null, 0))

    /** [viewer]'s table as [render] draws it, with [board] instead of their live board when given; one content for the test,
     * changed between pictures. */
    private fun show(viewer: String, board: TableBoard? = null) {
        val first = phone.first.isEmpty()
        phone = Triple(viewer, board, phone.third + 1)
        if (first) compose.setContent {
            val (who, fixed, n) = phone
            val game = if (who == k.f.a) k.alice else k.bob
            val routes = if (who == k.f.a) k.routes else k.bobRoutes
            val toolkit = if (who == k.f.a) k.toolkit else k.bobToolkit
            androidx.compose.runtime.key(who, n) {
                MaterialTheme {
                    NoRipples {
                        CompositionLocalProvider(LocalEngineRoutes provides routes) {
                            Box(Modifier.fillMaxSize()) {
                                val play = fixed ?: game.play().let { b -> routes.assuming()?.board(b) ?: b }
                                TableSurface(k.f.game, play, who, false, Modifier.fillMaxSize(), connected = true,
                                    onIntent = toolkit::handle, toolkit = toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true,
                                        waitingLine = routes.waitingLine(play)))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The board [viewer]'s table showed last that [which] picks among the steps of its transitions (the board right after
     * an engine step: where a combat hold stops the steps, HIS-113). */
    private fun step(viewer: String, which: (TableBoard) -> Boolean): TableBoard? =
        k.scenario.shown[viewer].orEmpty().flatMap { it.steps }.lastOrNull(which)

    // CMB-050, CMB-088, CMB-090, HIS-113, HIS-147, CMB-034, CMB-040 (owner, 2026-11-10: gallery before the release that ships the damage on the band): the
    // whole combat from both phones, one picture per pause: the attack shown, waiting for the blocks, the blocks shown, the
    // damage's hold with what it did on the band, and after the combat
    @Test fun theWholeCombatFromBothPhones() {
        val cubs = aliceStagedThree()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        val bobScope = TableActionScope(k.f.game.id, k.bob.play().playId)
        // Bob answers his own stops (his phone stops where Alice's assumes he doesn't respond)
        k.scenario.confirmStops[k.f.b] = false
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
        k.playOn("Bob's stop at Alice's attack", bobActs = false) { k.bob.device.status is GameDevice.Status.Stopped }
        // Her own attack folds what follows it into her action: the board at its event (as the steps show it while it holds)
        val declaration = k.alice.shown!!.line.last { e -> e.engine?.steps?.any { it.input is Input.DeclareAttackers } == true }
        val attack = assertNotNull(k.alice.reviewPlay(declaration.id), "the board at Alice's attack")
        show(k.f.a, attack)
        captureShot("$SCREENSHOTS/combat-sequence/1-attack-alice.png",
            "Alice's phone, 1 of 5, a forced hold (show plays and combat): she attacked Bob with three Ember Cubs and her view holds on the attack in the band for the show-plays time, while her bars already wait for Bob's blocks.")
        show(k.f.b)
        captureShot("$SCREENSHOTS/combat-sequence/1-attack-bob.png",
            "Bob's phone, 1 of 5, a forced hold (show plays and combat), then a stop: Alice's three attacking Cubs show in his band; after the hold his phone stops here, where Alice's phone assumed he doesn't respond, and Pass goes on.")
        show(k.f.a)
        captureShot("$SCREENSHOTS/combat-sequence/2-blocks-awaited-alice.png",
            "Alice's phone, 2 of 5, a wait for the other player: she waits for Bob's blocks; meanwhile her band is in assume mode, a dashed slot over each attacker, and the main button reads Assume no blockers.")
        (k.bob.device.status as GameDevice.Status.Stopped).let { k.bob.act(it.assumed) }
        k.playOn("Bob declaring blockers", bobActs = false) { Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers } }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        show(k.f.b)
        captureShot("$SCREENSHOTS/combat-sequence/2-blocks-awaited-bob.png",
            "Bob's phone, 2 of 5, neither a hold nor a wait (his own move): he declares blockers, a dashed slot over each attacker, \"Choose blockers\" on the band and No blocks on the main button.")
        val pair = k.bob.play().board.combat!!.pairs.first { p -> p.attackers.any { it.sourceId == cubs.first() } }.id
        assertTrue(k.bobToolkit.block(k.bob.play(), blocker, pair), "Bob's Cub blocks: ${k.bobToolkit.error}")
        k.settle(bobActs = false)
        assertTrue(k.bobToolkit.automatumStep(TableActionIntent.Next(bobScope)), "Block (1)")
        k.playOn("Alice's move after the blocks", bobActs = false) {
            k.alice.device.status == GameDevice.Status.YourMove && k.state().combat?.blockers?.isNotEmpty() == true
        }
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        show(k.f.a)
        captureShot("$SCREENSHOTS/combat-sequence/3-blocks-alice.png",
            "Alice's phone, 3 of 5, no hold (blocks don't hold the view) and no wait (her own move): Bob's Cub blocks her first Cub, the damage preview shows Bob going from 20 to 16 and both blocked Cubs dying, and the main button reads Next.")
        show(k.f.b)
        captureShot("$SCREENSHOTS/combat-sequence/3-blocks-bob.png",
            "Bob's phone, 3 of 5, a wait for the other player: his block is declared and he waits for Alice to go on to the damage, the damage preview on the band.")
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Alice passes")
        k.settle(bobActs = false)
        // Bob may respond: Alice's phone assumes he doesn't (Assume pass), on to the damage
        assertTrue(k.alice.assume() !is GameDevice.Acted.Refused, "Bob's pass assumed")
        // Her own action's steps, the damage's hold board among them (HIS-113)
        val aliceDealt = k.alice.transition?.steps.orEmpty().lastOrNull { it.damageDealt }
        k.playOn("the damage dealt on Alice's phone", bobActs = false) { k.state().turn.step == TurnStep.CombatDamage }
        // CMB-050, CMB-088, CMB-089 (owner playtest 2026-11-11): Bob's net 4 on his chip and nothing per lane; no life gained, so no heart
        k.scene().let { scene ->
            assertEquals(mapOf<String?, Int>(null to 4), scene.combatDealt?.targets)
            assertTrue(scene.combatDealt?.gained.orEmpty().isEmpty(), "no life gained")
        }
        show(k.f.a, assertNotNull(aliceDealt ?: step(k.f.a) { it.damageDealt }, "the damage's hold board on Alice's phone"))
        compose.onAllNodes(hasContentDescription("combat damage to", substring = true), useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("on the band", substring = true), useUnmergedTree = true).assertCountEquals(0)
        // CMB-050, CMB-090, HIS-113, HIS-147 (owner notes 2026-11-14 evening): the two Cubs that fought each carry a skull with the 2 they took
        compose.onAllNodes(hasContentDescription("Took 2 combat damage and dies"), useUnmergedTree = true).assertCountEquals(2)
        captureShot("$SCREENSHOTS/combat-sequence/4-damage-alice.png",
            "Alice's phone, 4 of 5, a forced hold (show plays and combat): the combat damage is dealt; Bob's chip carries a red splash with his total 4 (nothing per lane), and the two Cubs that fought still lie in the band, each with a skull holding the 2 it took, until the hold ends.")
        k.scenario.confirmStops[k.f.b] = true
        k.playOn("the damage dealt on Bob's phone", bobActs = false) { k.scenario.shown[k.f.b].orEmpty().any { t -> t.steps.any { it.damageDealt } } }
        show(k.f.b, step(k.f.b) { it.damageDealt })
        captureShot("$SCREENSHOTS/combat-sequence/4-damage-bob.png",
            "Bob's phone, 4 of 5, a forced hold (show plays and combat): the same damage from his side, mirrored: his chip by his battlefield carries the red splash with his total 4, and the two Cubs that fought each a skull with the 2 it took.")
        k.playOn("Alice's second main phase") {
            // The combat holds end by their time (HIS-113), as the table ends them
            for (game in listOf(k.alice, k.bob)) game.shown?.combatHold?.let { game.dismissCombatHold(it) }
            val main2 = k.alice.device.status == GameDevice.Status.YourMove && k.state().turn.step == TurnStep.PostcombatMain
            if (!main2 && k.alice.device.status == GameDevice.Status.YourMove) k.toolkit.automatumStep(TableActionIntent.Next(k.scope))
            main2
        }
        assertTrue(k.scene().combatDealt == null && k.scene().combatGainEdge == null, "gone with the combat")
        show(k.f.a)
        captureShot("$SCREENSHOTS/combat-sequence/5-after-alice.png",
            "Alice's phone, 5 of 5, no hold or wait (her own move): the combat is over and she is in her second main phase; the band is closed again and the splashes are gone, Bob at 16 life.")
        show(k.f.b)
        captureShot("$SCREENSHOTS/combat-sequence/5-after-bob.png",
            "Bob's phone, 5 of 5, a wait for the other player: after the combat he waits for Alice in her second main phase; the band is closed again and the splashes are gone.")
    }

    // CMB-050, CMB-090, HIS-113: the gallery clip of combat damage on Alice's table: from the blocks to the damage's hold (Bob's
    // splash, the skulls on the Cubs that fought) and on to her second main phase, the dead Cubs gone and the band closed
    @Test fun clipOfCombatDamage() {
        val cubs = aliceStagedThree()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        val bobScope = TableActionScope(k.f.game.id, k.bob.play().playId)
        k.scenario.confirmStops[k.f.b] = false
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
        k.playOn("Bob's stop at Alice's attack", bobActs = false) { k.bob.device.status is GameDevice.Status.Stopped }
        (k.bob.device.status as GameDevice.Status.Stopped).let { k.bob.act(it.assumed) }
        k.playOn("Bob declaring blockers", bobActs = false) { Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers } }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        val pair = k.bob.play().board.combat!!.pairs.first { p -> p.attackers.any { it.sourceId == cubs.first() } }.id
        assertTrue(k.bobToolkit.block(k.bob.play(), blocker, pair), "Bob's Cub blocks: ${k.bobToolkit.error}")
        k.settle(bobActs = false)
        assertTrue(k.bobToolkit.automatumStep(TableActionIntent.Next(bobScope)), "Block (1)")
        k.playOn("Alice's move after the blocks", bobActs = false) {
            k.alice.device.status == GameDevice.Status.YourMove && k.state().combat?.blockers?.isNotEmpty() == true
        }
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        val board = androidx.compose.runtime.mutableStateOf(k.alice.play())
        renderLive(board)
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Alice passes")
        k.settle(bobActs = false)
        assertTrue(k.alice.assume() !is GameDevice.Acted.Refused, "Bob's pass assumed")
        val aliceDealt = k.alice.transition?.steps.orEmpty().lastOrNull { it.damageDealt }
        k.playOn("the damage dealt on Alice's phone", bobActs = false) { k.state().turn.step == TurnStep.CombatDamage }
        val dealt = assertNotNull(aliceDealt ?: step(k.f.a) { it.damageDealt }, "the damage's hold board on Alice's phone")
        k.playOn("Alice's second main phase") {
            for (game in listOf(k.alice, k.bob)) game.shown?.combatHold?.let { game.dismissCombatHold(it) }
            val main2 = k.alice.device.status == GameDevice.Status.YourMove && k.state().turn.step == TurnStep.PostcombatMain
            if (!main2 && k.alice.device.status == GameDevice.Status.YourMove) k.toolkit.automatumStep(TableActionIntent.Next(k.scope))
            main2
        }
        val after = k.alice.play()
        compose.captureClip("$SCREENSHOTS/clips/combat-damage.webp",
            "Alice attacked with three Ember Cubs and Bob's Cub blocks her first: the combat damage is dealt, Bob's chip splashing red with his 4 and the two Cubs that fought each carrying a skull with the 2 it took for the hold, then her second main phase: the band closes, the dead Cubs go to the graveyards and Bob is at 16.",
            millis = 3_000L) { at ->
            when (at) {
                6 * CLIP_STEP_MILLIS -> board.value = dealt
                40 * CLIP_STEP_MILLIS -> board.value = after
            }
        }
    }

    private fun bobName() = listOf(k.f.game.inviter, k.f.game.recipient).single { it.accountId == k.f.b }.username

    /** The table drawn turns its device's plays shown and combat holds on (its "Show plays and combat" time); a clip drawing the
     * boards itself turns them off and on ([holdsByTheTables]) as theWholeCombatFromBothPhones's pictures of both tables do, so
     * both devices play on as there: no holds until after Alice's attack. */
    private fun holdsByTheClip() {
        k.alice.showPlays(false)
        k.bob.showPlays(false)
    }

    /** After Alice's attack both devices hold the combat's moments, as once theWholeCombatFromBothPhones has drawn both tables. */
    private fun holdsByTheTables() {
        k.alice.showPlays(true)
        k.bob.showPlays(true)
    }

    // CMB-050, CMB-090, HIS-113, CMB-034, CMB-040, CMB-029 (owner, 2026-11-21: the combat's pictures as clips): the gallery clip of the whole
    // combat on Alice's phone, as theWholeCombatFromBothPhones pictures it: her three staged Cubs attack and the attack holds, her
    // wait for Bob's blocks in assume mode, his block shown with the damage preview, her Next, the damage's hold on the band, and
    // her second main phase with the band closing
    @Test fun clipOfTheWholeCombatOnAlicesPhone() {
        val cubs = aliceStagedThree()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        val bobScope = TableActionScope(k.f.game.id, k.bob.play().playId)
        k.scenario.confirmStops[k.f.b] = false
        val board = androidx.compose.runtime.mutableStateOf(k.alice.play())
        renderLive(board)
        holdsByTheClip()
        val f = CLIP_STEP_MILLIS
        compose.captureClip("$SCREENSHOTS/clips/combat-alice.webp",
            "Alice's phone: she attacks Bob with her three staged Ember Cubs and the attack holds in the band, then she waits for his blocks with her band in assume mode; his Cub blocks her first, the damage preview shows, she taps Next and the damage holds on the band (Bob's chip splashing his 4, a skull with its 2 on each Cub that fought) before her second main phase, where the band closes and the dead Cubs go to the graveyards.",
            millis = 128 * f) { at ->
            when (at) {
                CLIP_LEAD_MILLIS -> {
                    assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
                    k.playOn("Bob's stop at Alice's attack", bobActs = false) { k.bob.device.status is GameDevice.Status.Stopped }
                    holdsByTheTables()
                    // Her own attack holds the view on the board at its event (HIS-113)
                    val declaration = k.alice.shown!!.line.last { e -> e.engine?.steps?.any { it.input is Input.DeclareAttackers } == true }
                    board.value = assertNotNull(k.alice.reviewPlay(declaration.id), "the board at Alice's attack")
                }
                31 * f -> board.value = k.alice.play().let { b -> k.routes.assuming()?.board(b) ?: b }
                48 * f -> {
                    (k.bob.device.status as GameDevice.Status.Stopped).let { k.bob.act(it.assumed) }
                    k.playOn("Bob declaring blockers", bobActs = false) { Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers } }
                    k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
                    val pair = k.bob.play().board.combat!!.pairs.first { p -> p.attackers.any { it.sourceId == cubs.first() } }.id
                    assertTrue(k.bobToolkit.block(k.bob.play(), blocker, pair), "Bob's Cub blocks: ${k.bobToolkit.error}")
                    k.settle(bobActs = false)
                    assertTrue(k.bobToolkit.automatumStep(TableActionIntent.Next(bobScope)), "Block (1)")
                    k.playOn("Alice's move after the blocks", bobActs = false) {
                        k.alice.device.status == GameDevice.Status.YourMove && k.state().combat?.blockers?.isNotEmpty() == true
                    }
                    k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
                    board.value = k.alice.play()
                }
                73 * f -> {
                    assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Alice passes")
                    k.settle(bobActs = false)
                    assertTrue(k.alice.assume() !is GameDevice.Acted.Refused, "Bob's pass assumed")
                    val aliceDealt = k.alice.transition?.steps.orEmpty().lastOrNull { it.damageDealt }
                    k.playOn("the damage dealt on Alice's phone", bobActs = false) { k.state().turn.step == TurnStep.CombatDamage }
                    board.value = assertNotNull(aliceDealt ?: step(k.f.a) { it.damageDealt }, "the damage's hold board on Alice's phone")
                }
                98 * f -> {
                    k.playOn("Alice's second main phase") {
                        for (game in listOf(k.alice, k.bob)) game.shown?.combatHold?.let { game.dismissCombatHold(it) }
                        val main2 = k.alice.device.status == GameDevice.Status.YourMove && k.state().turn.step == TurnStep.PostcombatMain
                        if (!main2 && k.alice.device.status == GameDevice.Status.YourMove) k.toolkit.automatumStep(TableActionIntent.Next(k.scope))
                        main2
                    }
                    board.value = k.alice.play()
                }
            }
        }
        assertEquals(16, k.state().player(k.other).life, "Bob at 16")
    }

    // CMB-050, CMB-090, HIS-113, CMB-034, CMB-031, CMB-029 (owner, 2026-11-21: the combat's pictures as clips): the gallery clip of the same
    // combat on Bob's phone: Alice's three Cubs attack and the band opens on his table, his stop, then his own move: he declares
    // blockers, his Cub blocks her first Cub and he taps Block; his wait for her, the damage's hold mirrored on his side, and her
    // second main phase with the band closing
    @Test fun clipOfTheWholeCombatOnBobsPhone() {
        val cubs = aliceStagedThree()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        val bobScope = TableActionScope(k.f.game.id, k.bob.play().playId)
        k.scenario.confirmStops[k.f.b] = false
        val board = androidx.compose.runtime.mutableStateOf(k.bob.play())
        renderLive(board, k.f.b)
        holdsByTheClip()
        val f = CLIP_STEP_MILLIS
        compose.captureClip("$SCREENSHOTS/clips/combat-bob.webp",
            "Bob's phone: Alice attacks him with three Ember Cubs and the band opens between the battlefields, his phone stopping there; then he declares blockers, puts his Cub on her first Cub's lane and taps Block, waits for her with the damage preview on the band, and the damage holds mirrored on his side (his chip splashing his 4, a skull with its 2 on each Cub that fought) before her second main phase, where the band closes.",
            millis = 130 * f) { at ->
            when (at) {
                CLIP_LEAD_MILLIS -> {
                    assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (3)")
                    k.playOn("Bob's stop at Alice's attack", bobActs = false) { k.bob.device.status is GameDevice.Status.Stopped }
                    holdsByTheTables()
                    board.value = k.bob.play()
                }
                31 * f -> {
                    (k.bob.device.status as GameDevice.Status.Stopped).let { k.bob.act(it.assumed) }
                    k.playOn("Bob declaring blockers", bobActs = false) { Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers } }
                    k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
                    board.value = k.bob.play()
                }
                48 * f -> {
                    val pair = k.bob.play().board.combat!!.pairs.first { p -> p.attackers.any { it.sourceId == cubs.first() } }.id
                    assertTrue(k.bobToolkit.block(k.bob.play(), blocker, pair), "Bob's Cub blocks: ${k.bobToolkit.error}")
                    k.settle(bobActs = false)
                    board.value = k.bob.play()
                }
                64 * f -> {
                    assertTrue(k.bobToolkit.automatumStep(TableActionIntent.Next(bobScope)), "Block (1)")
                    k.playOn("Alice's move after the blocks", bobActs = false) {
                        k.alice.device.status == GameDevice.Status.YourMove && k.state().combat?.blockers?.isNotEmpty() == true
                    }
                    k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
                    board.value = k.bob.play()
                }
                80 * f -> {
                    assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Alice passes")
                    k.settle(bobActs = false)
                    assertTrue(k.alice.assume() !is GameDevice.Acted.Refused, "Bob's pass assumed")
                    k.playOn("the damage dealt on Alice's phone", bobActs = false) { k.state().turn.step == TurnStep.CombatDamage }
                    k.scenario.confirmStops[k.f.b] = true
                    k.playOn("the damage dealt on Bob's phone", bobActs = false) { k.scenario.shown[k.f.b].orEmpty().any { t -> t.steps.any { it.damageDealt } } }
                    board.value = assertNotNull(step(k.f.b) { it.damageDealt }, "the damage's hold board on Bob's phone")
                }
                105 * f -> {
                    k.playOn("Alice's second main phase") {
                        for (game in listOf(k.alice, k.bob)) game.shown?.combatHold?.let { game.dismissCombatHold(it) }
                        val main2 = k.alice.device.status == GameDevice.Status.YourMove && k.state().turn.step == TurnStep.PostcombatMain
                        if (!main2 && k.alice.device.status == GameDevice.Status.YourMove) k.toolkit.automatumStep(TableActionIntent.Next(k.scope))
                        main2
                    }
                    board.value = k.bob.play()
                }
            }
        }
        assertEquals(16, k.bob.device.model.engine.player(k.other).life, "Bob at 16 on his phone")
    }

    // CMB-001, CMB-051, CMB-013, CMB-028, CMB-066, CMB-068 (owner playtest 2026-11-06): while Alice declares attackers with none staged the band
    // stays collapsed at its chip row and shows a chip for Bob (crossed swords, his round avatar, his name), the active
    // target filled violet; the creatures that may attack glow red-orange; a tap on the chip keeps its target active and
    // stages nothing
    @Test fun theCollapsedBandShowsTheTargetChips() {
        val attacker = aliceDeclaring()
        render()
        val scene = k.scene()
        assertNull(scene.combatPanel, "collapsed")
        val band = assertNotNull(scene.combatBand)
        assertEquals(CombatStackPresentation.CHIP_ROW * scene.camera.zoom, band.height, .001f)
        val chip = scene.combatLabels.single()
        assertEquals(null, chip.cardId)
        assertEquals(bobName(), chip.label)
        assertTrue(band.y <= chip.chip.y && band.bottom >= chip.chip.bottom)
        assertTrue(attacker in k.toolkit.combat.attackable(k.alice.play(), k.f.a), "the Cub may attack")
        compose.onNodeWithTag("combat-target-chip").assert(hasContentDescription("Attack ${bobName()}"))
            .assert(hasStateDescription("active"))
        captureShot("$SCREENSHOTS/combat-band/chips.png",
            "Alice declares attackers with nothing staged: the band between the battlefields stays collapsed at its chip row and shows Bob's target chip (crossed swords, his avatar, his name) filled violet as the active target; her Ember Cub, which may attack, glows red-orange and the main button reads No attack.")
        compose.onNodeWithTag("combat-target-chip").performClick()
        compose.waitForIdle()
        assertEquals(null, k.toolkit.combat.activeTarget(k.alice.play()))
        assertEquals(null, k.alice.play().board.combat, "a chip stages nothing")
        assertNull(k.scene().combatPanel)
    }

    // CMB-001, CMB-052 (owner playtest 2026-11-16: the chips faded in again at the damage): the target chips fade in once per combat,
    // keyed by the combat itself, the same through all its steps; the next turn's combat fades them in anew
    @Test fun theChipsFadeInOncePerCombat() {
        val board = k.alice.play().board
        fun at(turn: String, position: TurnPosition) =
            combatBandKey(board.copy(turn = board.turn.copy(number = turn, phase = position.phase, step = position.step)))
        val steps = listOf(TurnPosition.BEGIN_COMBAT, TurnPosition.DECLARE_ATTACKERS, TurnPosition.DECLARE_BLOCKERS,
            TurnPosition.FIRST_STRIKE_DAMAGE, TurnPosition.COMBAT_DAMAGE, TurnPosition.END_COMBAT)
        assertEquals(1, steps.map { at("3", it) }.toSet().size, "one key for the whole combat")
        assertTrue(at("3", TurnPosition.DECLARE_ATTACKERS) != at("5", TurnPosition.DECLARE_ATTACKERS), "a new one for the next combat")
    }

    // CMB-013, CMB-059 (owner playtest 2026-11-06): holding a chip shows the target's full name over it and highlights the
    // player's life square while held
    @Test fun holdingAChipShowsTheFullNameAndHighlightsTheTarget() {
        aliceDeclaring()
        render()
        compose.onNodeWithTag("combat-target-chip").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Target: ${bobName()}").assertExists()
        captureShot("$SCREENSHOTS/combat-band/chip-held.png",
            "Alice holds Bob's target chip while declaring attackers: his full name shows over the chip and his life square is framed violet while she holds it.")
        compose.onNodeWithTag("combat-target-chip").performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Target: ${bobName()}").assertDoesNotExist()
    }

    // TBL-117, TBL-176, CMB-028, CMB-068 (owner playtest 2026-11-06): while a finger is down on a glowing card its glow grows a little and
    // brightens
    @Test fun aFingerOnAGlowingCardGrowsItsGlow() {
        val attacker = aliceDeclaring()
        render()
        val card = k.item(attacker)
        val table = compose.onNodeWithContentDescription("Shared table")
        // The table runs a frame clock while a finger is down: the test's clock is moved by hand meanwhile
        compose.mainClock.autoAdvance = false
        table.performTouchInput { down(androidx.compose.ui.geometry.Offset(card.bounds.center.x, card.bounds.center.y)) }
        compose.mainClock.advanceTimeBy(150)
        captureShot("$SCREENSHOTS/combat-band/pressed.png",
            "Alice's finger is down on her Ember Cub while she declares attackers: its red-orange glow has grown a little and brightened, so it feels pressable.")
        table.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
    }

    // CMB-001, CMB-053, CMB-042 (owner playtest 2026-11-06): staging the first attacker opens the band by itself, its copy in the
    // lane under Bob's chip, exactly the battlefield cards' size; CMB-013, CMB-060 (owner gallery review 2026-11-06): Bob's life on
    // his chip
    @Test fun stagingTheFirstAttackerOpensTheBand() {
        val attacker = aliceDeclaring()
        assertNull(k.scene().combatPanel)
        k.tap(k.item(attacker))
        k.settle()
        val panel = assertNotNull(k.scene().combatPanel)
        val copy = k.scene().items.single { it.viewport == "combat" && it.sourceId == attacker }
        assertTrue(panel.contains(copy.bounds.center))
        val real = k.item(attacker)
        assertEquals(minOf(real.bounds.width, real.bounds.height), copy.bounds.width, .001f)
        assertEquals(maxOf(real.bounds.width, real.bounds.height), copy.bounds.height, .001f)
        val lane = k.scene().combatLabels.single()
        assertTrue(lane.chip.bottom < copy.bounds.y)
        render()
        compose.onNodeWithTag("main-button").assert(hasContentDescription("Attack (1)"))
        compose.onNodeWithContentDescription("${bobName()}: ${lane.value}").assertExists()
        captureShot("$SCREENSHOTS/combat-band/staged.png",
            "Alice tapped her ready Ember Cub: the band opened by itself between the battlefields, pushing Bob's battlefield up while hers stayed where it was, with the Cub's copy at battlefield size in the lane under Bob's chip, his life on the chip after his name, and the main button reading Attack (1).")
    }

    /** [viewer]'s table (Alice's by default) as [render] draws it, drawing whatever board [board] holds, so a clip sees the table
     * animate from one to the next; the test clock stopped. */
    private fun renderLive(board: androidx.compose.runtime.MutableState<TableBoard>, viewer: String = k.f.a) {
        val routes = if (viewer == k.f.a) k.routes else k.bobRoutes
        val toolkit = if (viewer == k.f.a) k.toolkit else k.bobToolkit
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides routes) {
                        Box(Modifier.fillMaxSize()) {
                            val play = board.value
                            TableSurface(k.f.game, play, viewer, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true,
                                    waitingLine = routes.waitingLine(play)))
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // CMB-001, CMB-053, CMB-054: the gallery clip of the band opening as Alice stages her first attacker, Bob's battlefield going up
    @Test fun clipOfTheBandOpening() {
        val attacker = aliceDeclaring()
        val board = androidx.compose.runtime.mutableStateOf(k.alice.play())
        renderLive(board)
        compose.captureClip("$SCREENSHOTS/clips/combat-band-opens.webp",
            "Alice, declaring attackers, taps her ready Ember Cub: the band opens between the battlefields, pushing Bob's battlefield up while hers stays, and the Cub's copy lies in the lane under Bob's chip.",
            millis = 1_400L) { at ->
            if (at == 6 * CLIP_STEP_MILLIS) {
                k.tap(k.item(attacker))
                k.settle()
                board.value = k.alice.play()
            }
        }
        assertNotNull(k.scene().combatPanel, "the band open")
    }

    // CMB-007, CMB-054, CMB-001 (owner playtest 2026-11-11): the band opens away from the viewer's battlefield: Alice's stays where it
    // was with the collapsed band, her creatures with it, and Bob's goes up
    @Test fun theBandOpensAwayFromYourBattlefield() {
        val attacker = aliceDeclaring()
        val collapsed = k.scene()
        val before = k.item(attacker).bounds
        k.tap(k.item(attacker))
        k.settle()
        val open = k.scene()
        assertNotNull(open.combatPanel, "open")
        assertEquals(collapsed.fields.last().gridBounds.y, open.fields.last().gridBounds.y, .01f, "Alice's battlefield stays")
        assertEquals(before, k.item(attacker).bounds, "her creature where it was")
        assertTrue(open.fields.first().gridBounds.y < collapsed.fields.first().gridBounds.y - 20f, "Bob's goes up")
        // The band sits between them
        assertEquals(open.fields.first().gridBounds.bottom, assertNotNull(open.combatPanel).y - 4f * open.camera.zoom, .01f)
    }

    // CMB-001, CMB-054, CMB-055 (owner playtest 2026-11-11): as the band closes the battlefields slide together with their cards (Bob's down,
    // Alice's staying), and the copies on the band fade out where they were: drawn over what lies beneath them (covering
    // nothing), clipped to the table rather than the closed band, taking no touch
    @Test fun theBandClosesWithTheBattlefieldsAndItsCopiesFadeWhereTheyWere() {
        val attacker = aliceDeclaring()
        k.tap(k.item(attacker))
        k.settle()
        val open = k.scene()
        val copy = open.items.single { it.viewport == "combat" && it.sourceId == attacker }
        val play = k.alice.play()
        val closed = TablePresentation.scene(k.f.game, play.copy(board = play.board.copy(combat = null)), k.f.a, 412f, 892f, false,
            reviewing = true)
        assertNull(closed.combatPanel, "closed")
        val animation = HistorySceneAnimation(open)
        assertTrue(animation.retarget(closed, 1f), "a scene change")
        val top = { p: Float -> animation.fields(p, closed).first().gridBounds.y }
        assertEquals(open.fields.first().gridBounds.y, top(0f), .01f, "Bob's battlefield starts where it was")
        assertTrue(top(.05f) > open.fields.first().gridBounds.y && top(.05f) < closed.fields.first().gridBounds.y, "and slides down: ${top(.05f)}")
        assertEquals(closed.fields.first().gridBounds.y, top(1f), .01f)
        assertEquals(closed.fields.last().gridBounds.y, animation.fields(.3f, closed).last().gridBounds.y, .01f, "Alice's stays")
        val mid = animation.frame(.3f, closed).single { it.item.cardId == copy.cardId }
        assertTrue(mid.item.leaving && mid.bounds == copy.bounds && mid.alpha in .01f..0.99f, "fading where it was: $mid")
        val drawn = TablePresentation.clip(closed.copy(items = animation.frame(.3f, closed).filter { it.alpha > 0f }
            .map { it.item.copy(bounds = it.bounds) }), 412f, 892f)
        val leaving = drawn.items.single { it.cardId == copy.cardId }
        assertEquals(copy.visible, leaving.visible, "as it was, not clipped to the closed band")
        assertTrue(drawn.hit(copy.bounds.center)?.cardId != copy.cardId, "takes no touch")
    }

    // CMB-044, CMB-074 (owner-reported 2026-11-11; CR 508.1h): Bob has an Ember Bulwark ("{X} for each creature attacking you, where X
    // is the number of enchantments you control") and an Ember Chime; Alice stages her Cub and its amber chip reads {2}, on her
    // table and on Bob's, never {X}
    @Test fun aCostToAttackShowsItsAmountOnTheChip() {
        val kit = attackCostStaged()
        val show = phones(kit)
        // Alice's table, then Bob's: the same amount on both
        for (who in listOf(kit.f.a, kit.f.b)) {
            show(who)
            compose.onNode(hasContentDescription("Pays {2}", substring = true), useUnmergedTree = true).assertExists()
            compose.onNode(hasContentDescription("Pays {X}", substring = true), useUnmergedTree = true).assertDoesNotExist()
        }
        captureShot("$SCREENSHOTS/combat-band/attack-cost.png",
            "Bob's table: he has an Ember Bulwark (each creature attacking him costs {X}, X the number of his enchantments) and an Ember Chime, and Alice staged her Ember Cub: the amber cost chip on its copy reads {2}, worked out from his board, never the letter X (Alice's table shows the same).")
    }

    // CMB-044, TBL-240, TBL-134 (owner, 2026-11-26): the amber cost chip of [aCostToAttackShowsItsAmountOnTheChip]'s attack takes no
    // touch: holding it is holding the card, on Bob's table too, and Inspect lists "Pays {2} to attack" with its source; no tip
    @Test fun holdingTheAttackCostChipInspectsTheCard() {
        val kit = attackCostStaged()
        val show = phones(kit)
        show(kit.f.b)
        val chip = compose.onNode(hasContentDescription("Pays {2}"), useUnmergedTree = true)
        // The table runs a frame clock while a finger is down: the test's clock is moved by hand meanwhile
        compose.mainClock.autoAdvance = false
        chip.performTouchInput { down(center) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Pays {2} to attack", useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("Rule explanation"), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/combat-band/attack-cost-held.png",
            "Bob holds the amber {2} cost chip on the copy of Alice's staged Ember Cub: the chip takes no touch of its own, so the hold inspects the Cub, whose lines list \"Pays {2} to attack\" (from his Ember Bulwark); no tip of its own.")
        chip.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
    }

    /** CMB-044: Bob has an Ember Bulwark and an Ember Chime, Alice two Mountains and a ready Cub, staged against him; both
     * tables have the combat worked out. */
    private fun attackCostStaged(): EngineTableKit {
        val (bulwark, chime) = EngineGameFixture.Choices.BULWARK to EngineGameFixture.Choices.CHIME
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(creatures = true, bobCards = listOf(bulwark, chime))))
        kit.bobMain = { s ->
            val held = listOf(bulwark, chime).filter { kit.scenario.cards(s, kit.other, s.battlefield, it).isEmpty() }
                .firstNotNullOfOrNull { kit.scenario.cards(s, kit.other, s.player(kit.other).hand, it).firstOrNull() }
            if (held == null) false else { kit.bob.send(kit.scenario.cast(s, kit.other, Input.Cast(kit.other, held))); true }
        }
        val attacker = kit.toReadyCub()
        kit.bobMain = null
        assertEquals(listOf(1, 1), listOf(bulwark, chime).map { kit.field(it, kit.other).size }, "Bob's Bulwark and Chime")
        // A second Mountain to pay {2} with: a cost that can't be paid isn't offered (CR 508.1d)
        kit.playLand()
        kit.toAttacks()
        kit.toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        kit.tap(kit.item(attacker))
        kit.settle()
        kit.bobToolkit.combat.show(kit.bob.play(), AutomatumBoards.combat(kit.bob.play()))
        return kit
    }

    /** Draws [kit]'s tables; the function returned shows the given viewer's, drawn afresh from their live board. */
    private fun phones(kit: EngineTableKit): (String) -> Unit {
        var phone by androidx.compose.runtime.mutableStateOf(kit.f.a to 0)
        compose.setContent {
            val (viewer, n) = phone
            val game = if (viewer == kit.f.a) kit.alice else kit.bob
            val routes = if (viewer == kit.f.a) kit.routes else kit.bobRoutes
            val toolkit = if (viewer == kit.f.a) kit.toolkit else kit.bobToolkit
            androidx.compose.runtime.key(viewer, n) {
                MaterialTheme {
                    NoRipples {
                        CompositionLocalProvider(LocalEngineRoutes provides routes) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(kit.f.game, game.play(), viewer, false, Modifier.fillMaxSize(), connected = true,
                                    onIntent = toolkit::handle, toolkit = toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { routes.undo() }, controlsConnected = true))
                            }
                        }
                    }
                }
            }
        }
        return { who -> phone = who to phone.second + 1; compose.waitForIdle() }
    }

    // CMB-037, TBL-240, TBL-134 (owner, 2026-11-25: the exert is chosen in the costs panel, CMB-098; CR 508.1g, 701.43d; owner
    // 2026-11-26: the chip takes no touch): Alice stages her Ember Charger ("You may exert this creature as it attacks. When you do,
    // it gets +1/+1 until end of turn."): no toggle under its copy; once chosen (as the costs panel's tap does) an amber "Exert"
    // cost chip; held, it is the card's: Inspect lists "Exerts as it attacks", no tip; on Bob's table the same amber chip
    @Test fun theExertChosenShowsAsAnAmberChipOnBothPhones() {
        val charger = EngineGameFixture.Choices.CHARGER
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(charger, "Mountain"))))
        kit.opening()
        val card = kit.atw(kit.hand(charger).first())
        assertTrue(kit.toolkit.cast.start(card), "the cast begins: ${kit.toolkit.error}")
        kit.playOn("the Charger on the battlefield") { card in kit.field(charger).map(kit::atw) && kit.aliceMain() }
        kit.toAttacks()
        kit.toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        kit.tap(kit.item(card))
        kit.settle()
        val show = phones(kit)
        show(kit.f.a)
        compose.onNode(hasContentDescription("Exert as it attacks"), useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasContentDescription("Pays Exert"), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/combat-band/exert-off.png",
            "Alice staged her Ember Charger (\"You may exert this creature as it attacks\"): its copy on the band has no Exert toggle; the exert is chosen in the costs panel the main button opens.")
        // The costs panel's tap on the Charger's card (CMB-098)
        assertTrue(kit.toolkit.combat.toggleOptional(card, kit.toolkit.combat.view.choices.optional.getValue(card).single().key))
        kit.settle()
        kit.toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        show(kit.f.a)
        val chip = compose.onNode(hasContentDescription("Pays Exert"), useUnmergedTree = true)
        chip.assertExists()
        captureShot("$SCREENSHOTS/combat-band/exert-on.png",
            "Alice chose to exert her staged Ember Charger in the costs panel: its copy on the band carries an amber Exert cost chip, as a cost it must pay does.")
        // The table runs a frame clock while a finger is down: the test's clock is moved by hand meanwhile
        compose.mainClock.autoAdvance = false
        chip.performTouchInput { down(center) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Exerts as it attacks", useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("Rule explanation"), useUnmergedTree = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/combat-band/exert-held.png",
            "Alice holds the amber Exert chip: it takes no touch of its own, so the hold inspects her Ember Charger, whose lines list \"Exerts as it attacks\"; no tip of its own.")
        chip.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        // Bob's table: the same amber chip, not his to change
        kit.bobToolkit.combat.show(kit.bob.play(), AutomatumBoards.combat(kit.bob.play()))
        show(kit.f.b)
        val seen = compose.onNode(hasContentDescription("Pays Exert"), useUnmergedTree = true)
        seen.assertExists()
        seen.assert(androidx.compose.ui.test.SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.StateDescription))
        captureShot("$SCREENSHOTS/combat-band/exert-other-player.png",
            "Bob's table while Alice declares attackers: her staged Ember Charger's copy shows the amber Exert chip she chose; it isn't his to change.")
    }

    // CMB-001, CMB-007 (owner, 2026-11-05): the open band in landscape
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun theOpenBandInLandscape() {
        val attacker = aliceDeclaring()
        k.tap(k.item(attacker))
        k.settle()
        render(landscape = true)
        captureShot("$SCREENSHOTS/combat-band/staged-landscape.png",
            "In landscape Alice tapped her ready Ember Cub: the band between the battlefields (across the whole width, the Stack at its right end) holds its copy in the lane aimed at Bob, zoomed with the battlefields, and the main button reads Attack (1).")
    }

    // CMB-007, CMB-054, ZON-001, ZON-125, TRN-034 (owner, 2026-11-11): on a smaller phone (393×851 dp) the open band pushes Bob's battlefield
    // up; with his hand a fan in his life and pile row (no row of its own) and Alice's row trimmed, his land still shows whole
    // under his row (on master it ended partly under his hand row)
    @Config(qualifiers = "w393dp-h851dp-port-mdpi")
    @Test fun onASmallPhoneTheOpenBandLeavesTheOtherPlayersLandsInView() {
        val attacker = aliceDeclaring()
        k.tap(k.item(attacker))
        k.settle()
        val scene = TablePresentation.scene(k.f.game, k.alice.play(), k.f.a, 393f, 851f, false, k.toolkit.layoutState.value)
        assertNotNull(scene.combatPanel, "the band open")
        val bobRow = scene.viewports.single { it.id == "dock/${k.f.b}" }.bounds
        val land = scene.items.single { it.kind == TableItemKind.CARD && it.zone == PlayZone.BATTLEFIELD && it.owner == k.f.b &&
            it.viewport != "combat" && it.typeLine.contains("Land") }
        assertEquals(listOf(land.bounds), land.visible, "Bob's Mountain whole")
        assertTrue(land.bounds.y >= bobRow.bottom, "under his row: ${land.bounds} / $bobRow")
        val fan = scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.HAND && it.owner == k.f.b }
        assertTrue(fan.isNotEmpty() && fan.all { it.bounds.center.y in bobRow.y..bobRow.bottom }, "his hand's fan in his row")
        render()
        captureShot("$SCREENSHOTS/combat-band/staged-small-phone.png",
            "On a smaller phone (393×851) Alice tapped her ready Ember Cub: the band opened, pushing Bob's battlefield up, and his Mountain shows whole under his row, which holds his hand as a small fan of card backs with its count after his piles.")
    }

    // CMB-031, CMB-034 (owner, 2026-11-05): Bob arranges his blocks on the band's lanes: his Cub blocks Alice's attacker,
    // an arrow from blocker to attacker
    @Test fun theDefenderArrangesBlocksOnTheLanes() {
        val attacker = aliceDeclaring()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        k.tap(k.item(attacker))
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        k.tap(k.item(blocker, viewer = k.f.b), k.bobToolkit, k.f.b)
        k.settle(bobActs = false)
        k.tap(k.scene(k.f.b).items.first { it.viewport == "combat" && it.sourceId == attacker }, k.bobToolkit, k.f.b)
        k.settle(bobActs = false)
        assertEquals(listOf(blocker to attacker), k.bob.device.model.table.blockDraft.orEmpty().map { k.atw(it.blocker) to k.atw(it.attacker) })
        render(k.f.b)
        captureShot("$SCREENSHOTS/combat-band/blocks.png",
            "Bob declares blockers: in the band between the battlefields, mirrored for him, his Ember Cub's copy blocks Alice's attacking Cub with an arrow from blocker to attacker, the damage preview on both, and the main button reads Block (1).")
    }

    // CMB-013, CMB-061, CMB-029 (owner gallery review 2026-11-06): while Bob declares blockers with none placed, his target chip shows
    // what the damage preview would make of his life ("20 → 18") in red, the chip widened about its centre
    @Test fun theChipShowsTheDamagePreview() {
        val attacker = aliceDeclaring()
        k.tap(k.item(attacker))
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        render(k.f.b)
        val lane = k.scene(k.f.b).combatLabels.single { it.cardId == null }
        val life = lane.value.toInt()
        compose.onNodeWithContentDescription("${bobName()} would go from $life to ${life - 2}").assertExists()
        // CMB-061 (independent review and owner, 2026-12-24: a red "−2" hung off his life square too): only his chip says it
        compose.onAllNodesWithContentDescription("Life would change by", substring = true).assertCountEquals(0)
        captureShot("$SCREENSHOTS/combat-band/chip-preview.png",
            "Bob declares blockers with none placed yet: his target chip at the bottom of the band, mirrored for him, reads his name and $life → ${life - 2} in red, what Alice's unblocked Ember Cub would do to his life; his life square says nothing of it.")
        // Alice has no chip on the band: life the preview has her gain (or lose) is still said on her life square
        val shown = AutomatumBoards.combat(k.bob.play())
        for (change in listOf(3, -1)) {
            compose.runOnIdle { k.bobToolkit.combat.show(k.bob.play(), shown.copy(preview = requireNotNull(shown.preview).copy(life = mapOf(k.f.a to change, k.f.b to -2)))) }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Life would change by $change").assertExists()
            compose.onNodeWithContentDescription("Life would change by -2").assertDoesNotExist()
        }
    }

    // CMB-102 (problem report EZZ6PF; the preview made here to depend on a choice: an attack trigger's target): while Bob declares
    // blockers the red "Choice" chip sits inside the band just left of the eye, not over his creatures; holding it
    // names the choice assumed and the answer taken
    @Test fun aPreviewThatDependsOnAChoiceShowsItsChipByTheEye() {
        val attacker = aliceDeclaring()
        k.tap(k.item(attacker))
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        val shown = AutomatumBoards.combat(k.bob.play())
        val choice = org.asyncttwiz.automatum.AssumedChoice("Targets", k.f.a, "Ember Cub", "trigger", "targets", "Ember Cub")
        render(k.f.b)
        // After the table worked out its own (the board's), the preview made to depend on the choice
        compose.runOnIdle { k.bobToolkit.combat.show(k.bob.play(), shown.copy(preview = requireNotNull(shown.preview).copy(assumed = true, assumedChoices = listOf(choice)))) }
        compose.waitForIdle()
        compose.onNodeWithTag(DEPENDS_CHIP_TAG, useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/combat-band/depends-chip.png",
            "Bob declares blockers and the damage preview was made to depend on a choice (an attack trigger's target, set by the test): the red \"Choice\" chip sits inside the band at its top right, just left of the eye, clear of his creatures.")
        compose.onNodeWithTag(DEPENDS_CHIP_TAG, useUnmergedTree = true).performTouchInput { longClick() }
        compose.waitForIdle()
        val alice = listOf(k.f.game.inviter, k.f.game.recipient).single { it.accountId == k.f.a }.username
        compose.onNodeWithText("Assumes $alice's Ember Cub trigger: targets → Ember Cub").assertExists()
        captureShot("$SCREENSHOTS/combat-band/depends-chip-tip.png",
            "Bob holds the \"Choice\" chip: its tip says \"Assumes $alice's Ember Cub trigger: targets → Ember Cub\", the choice the preview assumed and the answer it took.")
    }

    // CMB-064, TBL-240 (owner, 2026-11-26; every creature in combat, owner, 2026-12-23): while Alice declares attackers Bob's Ember
    // Skyguard (flying, deathtouch) and Ember Thornwall (reach, first strike, vigilance) show their combat keyword badges on his
    // battlefield, so she can gauge his blockers (her own Cubs have no keywords); none in her main phase before ("Outside combat" Off);
    // holding a badge inspects his creature (the badge takes no touch)
    @Test fun theOtherPlayersCreaturesShowTheirCombatKeywordsWhileYouDeclareAttackers() {
        val (skyguard, thornwall) = EngineGameFixture.Choices.SKYGUARD to EngineGameFixture.Choices.THORNWALL
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(creatures = true, bobCards = listOf(skyguard, thornwall))))
        kit.bobMain = { s ->
            val held = listOf(skyguard, thornwall).filter { kit.scenario.cards(s, kit.other, s.battlefield, it).isEmpty() }
                .firstNotNullOfOrNull { kit.scenario.cards(s, kit.other, s.player(kit.other).hand, it).firstOrNull() }
            if (held == null) false else { kit.bob.send(kit.scenario.cast(s, kit.other, Input.Cast(kit.other, held))); true }
        }
        kit.toReadyCub()
        kit.bobMain = null
        assertEquals(listOf(1, 1), listOf(skyguard, thornwall).map { kit.field(it, kit.other).size }, "Bob's Skyguard and Thornwall")
        val keywords = listOf("flying", "deathtouch", "reach", "first strike", "vigilance")
        val frame = androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        androidx.compose.runtime.key(frame.intValue) {
                            Box(Modifier.fillMaxSize()) {
                                TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        for (k in keywords) compose.onAllNodesWithContentDescription(k).assertCountEquals(0)
        kit.toAttacks()
        kit.toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        compose.runOnIdle { frame.intValue++ }
        compose.waitForIdle()
        for (k in keywords) compose.onAllNodesWithContentDescription(k).assertCountEquals(1)
        val field = compose.onNodeWithContentDescription("${bobName()} Battlefield,", substring = true).fetchSemanticsNode().boundsInRoot
        val flying = compose.onNodeWithContentDescription("flying", useUnmergedTree = true)
        assertTrue(field.contains(flying.fetchSemanticsNode().boundsInRoot.center), "on Bob's battlefield")
        captureShot("$SCREENSHOTS/combat-band/opponent-badges.png",
            "Alice declares attackers with her Ember Cub, nothing staged yet: Bob's Ember Skyguard shows violet \"flying\" and \"deathtouch\" badges and his Ember Thornwall \"reach\", \"first strike\" and \"vigilance\", each badge the keyword's icon and then its word, above each card on his battlefield (choice: above the card, away from the combat band), so she can gauge his blockers.")
        compose.mainClock.autoAdvance = false
        flying.performTouchInput { down(center) }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithContentDescription("Card inspection content", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Card image: $skyguard", useUnmergedTree = true).assertExists()
        flying.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    // CMB-035 (owner, 2026-12-24: every card in combat carried "attacking" or "blocking"): Bob's Cub blocks Alice's attacking one, his table
    // zoomed all the way out: no card on the battlefields says that it attacks or blocks, and no chip whom she attacks or deals damage
    // to: the band shows it
    @Test fun noChipSaysThatACardAttacksOrBlocks() {
        val attacker = aliceDeclaring()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        k.tap(k.item(attacker))
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
        k.tap(k.item(blocker, viewer = k.f.b), k.bobToolkit, k.f.b)
        k.settle(bobActs = false)
        k.tap(k.scene(k.f.b).items.first { it.viewport == "combat" && it.sourceId == attacker }, k.bobToolkit, k.f.b)
        k.settle(bobActs = false)
        k.bobToolkit.layoutState.value = k.bobToolkit.layoutState.value.copy(camera = TableCamera(zoom = TablePresentation.MIN_ZOOM))
        render(k.f.b)
        val copies = k.scene(k.f.b).items.filter { it.viewport == "combat" && it.kind == TableItemKind.CARD }.mapNotNull { it.sourceId }
        assertEquals(setOf(attacker, blocker), copies.toSet(), "both in the band")
        for (words in listOf("attacking", "blocking")) compose.onAllNodesWithContentDescription(words).assertCountEquals(0)
        compose.onAllNodesWithContentDescription(" → ", substring = true).assertCountEquals(0)
        captureShot("$SCREENSHOTS/combat-band/chips-zoomed-out.png",
            "Bob declares blockers with his table zoomed all the way out, his Ember Cub blocking Alice's attacking one: neither card on the battlefields says that it attacks or blocks; the band between them shows it with both copies and the arrow.")
    }

    // CMB-040, CMB-083, CMB-084, CMB-049 (owner, 2026-11-05): Bob is away when Alice attacks; while she waits for his blocks her table is at
    // once in assume mode on the lanes: she places his Cub as a blocker by taps, as he would, and the main button assumes
    // exactly that ("Assume no blockers" before, "Assume blockers" after); nothing is assumed before she presses it
    @Test fun theAttackerPlacesBlocksToAssumeOnTheLanes() {
        val attacker = aliceDeclaring()
        val blocker = k.atw(k.field("Ember Cub", k.other).single())
        k.scenario.online[k.f.b] = false
        k.alice.tick(k.scenario.sim.now + 120_000)
        k.tap(k.item(attacker))
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.settle()
        k.alice.tick(k.scenario.sim.now + 121_000)
        // HIS-096, HIS-180, HIS-178 (owner, 2026-11-06): Bob's pause after her attack is assumed at once; his blockers are a wait with Assume
        // on the main button
        val waiting = assertIs<GameDevice.Status.Waiting>(k.alice.device.status)
        assertEquals(GameDevice.Offer.AssumeBlockers, waiting.offer)
        k.alice.notes.clear()
        val placed = assertNotNull(k.routes.assuming(), "assume mode at once")
        render()
        compose.onNodeWithTag("engine-wait-action").assert(hasContentDescription("Assume no blockers"))
        k.toolkit.combat.show(placed.board(k.alice.play()), AutomatumBoards.combat(placed.board(k.alice.play())))
        // CMB-040, CMB-083 (owner, 2026-11-08): the slot and the words as the defender has them
        compose.waitForIdle()
        slots().assertCountEquals(1)
        compose.onNodeWithText(CHOOSE_BLOCKERS).assertExists()
        captureShot("$SCREENSHOTS/combat-band/assume-slots.png",
            "Alice attacks while Bob is away: waiting for his blocks her band has the defender's look: a dashed blocker slot over her Ember Cub, \"Choose blockers\" between the rows, and his creature that may block glowing red-orange.")
        k.tap(k.item(blocker))
        assertEquals(blocker, k.toolkit.combat.selected, "Bob's Cub is the blocker to place")
        compose.waitForIdle()
        assertTrue(framed(blocker, k.f.a), "framed where it stands, as on his own table")
        k.tap(k.item(attacker))
        assertEquals(mapOf(blocker to placed.blocks.getValue(blocker)), placed.blocks)
        assertTrue(k.alice.device.session.pending.none { it.assumed?.input is Input.DeclareBlockers }, "nothing assumed yet")
        compose.waitForIdle()
        compose.onNodeWithTag("engine-wait-action").assert(hasContentDescription("Assume blockers"))
        compose.onNodeWithContentDescription("Clear").assertExists()
        // CMB-040, CMB-083 (owner, 2026-11-08): the same look: his creature that may block glows, and the words are gone with the first block
        compose.onNodeWithText(CHOOSE_BLOCKERS).assertDoesNotExist()
        assertTrue(blocker in k.toolkit.combat.blockable(placed.board(k.alice.play()), k.f.a, assuming = true))
        assertTrue(k.toolkit.combat.blockable(placed.board(k.alice.play()), k.f.a, assuming = false).isEmpty())
        captureShot("$SCREENSHOTS/combat-band/assume.png",
            "Bob is away when Alice attacks with her Ember Cub: waiting for his blocks, her table is in assume mode on the band's lanes; she tapped his Cub and then her attacker, so his Cub's copy blocks it with an arrow, Clear is the quick action and the main button reads Assume blockers.")
        val expected = listOf(Block(k.state().battlefield.single { (it as? ObjectId.Card)?.card?.value == blocker },
            k.state().battlefield.single { (it as? ObjectId.Card)?.card?.value == attacker }))
        compose.onNodeWithTag("engine-wait-action").performClick()
        compose.runOnIdle {
            val assumed = k.alice.device.session.pending.firstNotNullOf { it.assumed?.input as? Input.DeclareBlockers }
            assertEquals(expected, assumed.blocks)
        }
    }

    /** Alice attacked with her ready Cub; Bob, with a Mountain and a Cub of his own, is declaring blockers, the combat worked
     * out on his table. Returns Alice's Cub. */
    private fun bobDeclaringAgainstOne(): String = aliceDeclaring().also(::attackWith)

    /** Alice, declaring attackers, attacks with [attacker]; Bob is declaring blockers, the combat worked out on his table. */
    private fun attackWith(attacker: String) {
        assertTrue(k.toolkit.stage(k.alice.play(), listOf(attacker), null), "the Cub staged")
        k.settle()
        assertTrue(k.toolkit.automatumStep(TableActionIntent.Next(k.scope)), "Attack (1)")
        k.playOn("Bob declaring blockers", bobActs = false) {
            Engine.options(k.bob.device.model.engine, k.other, org.asyncttwiz.protocol.game.EnginePreferences.of(k.bob.device.model.engine)).any { it is Input.DeclareBlockers }
        }
        k.bobToolkit.combat.show(k.bob.play(), AutomatumBoards.combat(k.bob.play()))
    }

    /** The cards in [zone] containers of [player] on [play]'s board. */
    private fun cardsIn(play: TableBoard, zone: PlayZone, player: String) =
        play.board.containers.filter { it.zone == zone && it.accountId == player }.flatMapTo(HashSet()) { it.cards }

    // CMB-095, CMB-097, CMB-096, CMB-047 (owner playtest 2026-11-21; E13; owner 2026-11-22, F2): while Alice declares attackers the
    // chip says only "Declaring attackers" and the combat band glows orange (no frame); her lands and the Cub cast this turn (it
    // can't attack) are dimmed, as are her hand and Bob's permanents; the ready Cub keeps its glow
    @Test fun declaringAttackersGlowsTheBandAndDimsWhatCantAttack() {
        bobCastsACub()
        val ready = k.toReadyCub()
        k.bobMain = null
        k.playLand()
        val sick = k.castCub()
        k.toAttacks()
        k.toolkit.combat.show(k.alice.play(), AutomatumBoards.combat(k.alice.play()))
        val play = k.alice.play()
        assertEquals(CombatDeclaring.Attackers, k.toolkit.combat.declaring(play, k.f.a))
        assertNull(k.bobToolkit.combat.declaring(k.bob.play(), k.f.b), "Bob declares nothing")
        val dimmed = DeclaringLook.dimmed(play.board, k.f.a, k.toolkit.combat.attackable(play, k.f.a))
        val mountains = k.field("Mountain").map(k::atw)
        val hand = cardsIn(play, PlayZone.HAND, k.f.a)
        val bobs = cardsIn(play, PlayZone.BATTLEFIELD, k.f.b)
        assertTrue(hand.isNotEmpty() && bobs.isNotEmpty(), "cards in her hand and on Bob's battlefield")
        assertEquals((mountains + sick).toSet() + hand + bobs, dimmed,
            "the lands, the summoning-sick Cub, her hand and Bob's permanents dimmed, not $ready")
        assertEquals("Declaring attackers", CombatDeclaring.Attackers.chip)
        render()
        compose.onNodeWithTag(DECLARING_CHIP_TAG).assert(hasContentDescription(CombatDeclaring.Attackers.chip))
        compose.onNodeWithTag(DECLARING_BAND_TAG).assertExists()
        captureShot("$SCREENSHOTS/combat-band/declaring-attackers.png",
            "Alice moved on to declaring attackers: the chip \"Declaring attackers\" sits at the table's top and the combat band between the battlefields is orange with a wave of light crossing it; her ready Ember Cub glows red-orange while her Mountains, the Cub cast this turn, her hand and Bob's permanents are dimmed.")
    }

    // CMB-095, CMB-097, CMB-096, CMB-034 (owner playtest 2026-11-21; E13; owner 2026-11-22, F2): while Bob declares blockers he sees
    // the chip "Declaring blockers" and the orange combat band; his Mountain, his hand and Alice's permanents are dimmed, but her
    // attacking Cub's copy on the band stays bright; his Cub that may block keeps its glow; Alice, waiting for his blocks, declares nothing
    @Test fun declaringBlockersGlowsTheBandAndDimsWhatCantBlock() {
        val attacker = bobDeclaringAgainstOne()
        val play = k.bob.play()
        assertEquals(CombatDeclaring.Blockers, k.bobToolkit.combat.declaring(play, k.f.b))
        assertNull(k.toolkit.combat.declaring(k.alice.play(), k.f.a), "Alice waits, declaring nothing")
        val dimmed = DeclaringLook.dimmed(play.board, k.f.b, k.bobToolkit.combat.blockable(play, k.f.b, assuming = false))
        val hand = cardsIn(play, PlayZone.HAND, k.f.b)
        val alices = cardsIn(play, PlayZone.BATTLEFIELD, k.f.a)
        assertTrue(hand.isNotEmpty() && attacker in alices, "cards in his hand, Alice's attacker on her battlefield")
        assertEquals(k.field("Mountain", k.other).map(k::atw).toSet() + hand + alices, dimmed,
            "his Mountain, his hand and Alice's permanents dimmed")
        // The attacker's copy on the band isn't a battlefield card, so it stays bright
        val copy = k.scene(k.f.b).items.single { it.viewport == "combat" && it.sourceId == attacker }
        assertFalse(copy.battlefieldCard, "the band's copy of the attacker isn't dimmed")
        assertEquals("Declaring blockers", CombatDeclaring.Blockers.chip)
        render(k.f.b)
        compose.onNodeWithTag(DECLARING_CHIP_TAG).assert(hasContentDescription(CombatDeclaring.Blockers.chip))
        compose.onNodeWithTag(DECLARING_BAND_TAG).assertExists()
        captureShot("$SCREENSHOTS/combat-band/declaring-blockers.png",
            "Alice attacked with her Ember Cub and Bob declares blockers: the chip \"Declaring blockers\" sits at his table's top and the open combat band is orange with a wave of light crossing it under Alice's attacking Cub, which stays bright there; his Cub that may block glows red-orange while his Mountain, his hand and Alice's permanents are dimmed.")
    }

    // CMB-096, TBL-128, TBL-212 (owner 2026-11-22, F2 follow-up): while Alice declares attackers her dimmed hand takes no taps: a tap
    // or a double tap on a hand card only shakes it, saying "Not while declaring attackers.", raising and casting nothing; holding
    // it still inspects it. Bob declaring blockers is told "Not while declaring blockers."
    @Test fun whileDeclaringTheHandOnlyShakes() {
        aliceDeclaring()
        val play = k.alice.play()
        assertEquals(CombatDeclaring.Attackers, k.toolkit.declaring(play))
        val card = k.atw(k.state().player(k.me).hand.first())
        k.tap(k.item(card, PlayZone.HAND))
        assertEquals(card, k.toolkit.shaking?.id, "the card shakes")
        assertEquals("Not while declaring attackers.", k.toolkit.shaking?.reason)
        assertNull(k.toolkit.hand.raised, "not raised")
        val (gestures, _) = k.gestures()
        k.doubleTap(gestures, k.item(card, PlayZone.HAND).bounds.center)
        assertFalse(k.toolkit.cast.open, "nothing cast")
        assertEquals("Not while declaring attackers.", k.toolkit.shaking?.reason)
        k.toolkit.peek(card)
        assertNotNull(k.toolkit.peek, "holding still inspects it")
        k.toolkit.peek(null)
        assertEquals("Not while declaring blockers.", CombatDeclaring.Blockers.handRefusal)
    }
}
