package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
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
import kotlin.test.assertTrue

/**
 * STK-044, STK-177, STK-178 (owner 2026-11-05): every Automatum panel and target bar shows its source as a card: the title says only the
 * choice and the source sits at the panel's right as a small card (an ability as its Stack ability token, STK-046, STK-121);
 * holding it inspects it (TBL-104). Owner 2026-11-21 (E12): beside it, under the title, the source is named ("Spark Seer's ability",
 * a spell's name) with an ability's whole text. Alice's decks are free invented cards whose casting, resolving or triggers
 * ask Automatum's choices ([EngineGameFixture.Choices]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class ChoiceSourceTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private fun kit(vararg cards: String) = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = cards.toList())))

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

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    /** The source card ([CHOICE_SOURCE_TAG]) is [name], at the right of [panel] (its last few dp) and right of [title]. */
    private fun sourceAtTheRight(panel: String, title: String, name: String) {
        val source = compose.onNodeWithTag(CHOICE_SOURCE_TAG, useUnmergedTree = true)
        source.assert(hasContentDescription(name))
        val box = bounds(compose.onNodeWithContentDescription(panel))
        val card = bounds(source)
        val heading = bounds(compose.onNode(hasText(title) and isHeading()))
        assertTrue(box.right - card.right < 20f, "the source at the panel's right: $card in $box")
        assertTrue(card.left >= heading.right, "right of the title: $card, title $heading")
    }

    /** STK-178 (owner 2026-11-21, E12): the source is named [name] under [title], left of the source card. */
    private fun sourceNamed(name: String, title: String) {
        val words = compose.onNode(hasTestTag(CHOICE_SOURCE_NAME_TAG) and hasText(name), useUnmergedTree = true)
        val box = bounds(words)
        val card = bounds(compose.onNodeWithTag(CHOICE_SOURCE_TAG, useUnmergedTree = true))
        val heading = bounds(compose.onNode(hasText(title) and isHeading()))
        assertTrue(box.top >= heading.bottom - 1f, "the name under the title: $box, title $heading")
        assertTrue(box.right <= card.left + 1f, "the name left of the source card: $box, card $card")
    }

    /** The source is drawn as an ability token with its [marker] ("Triggered ability", "Activated ability"), STK-046, STK-121. */
    private fun sourceIsAnAbilityToken(marker: String) {
        compose.onNode(hasContentDescription(marker) and hasAnyAncestor(hasTestTag(CHOICE_SOURCE_TAG)), useUnmergedTree = true).assertExists()
    }

    /** Holding the source card shows Inspect with [image] while held and closes it on release (TBL-104). */
    private fun holdingTheSourceInspects(image: String) {
        val source = compose.onNodeWithTag(CHOICE_SOURCE_TAG, useUnmergedTree = true)
        compose.mainClock.autoAdvance = false
        source.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithContentDescription("Card inspection content").assertExists()
        compose.onNodeWithContentDescription("Card image: $image").assertExists()
        source.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card inspection content").assertDoesNotExist()
    }

    // STK-023, STK-135, STK-044, STK-177, STK-178: Alice casts Cinder Charm (a mode to choose): the cast panel's title says what is done with which
    // card, "Cast Cinder Charm", and the Charm is the small card at the panel's right; holding it inspects it
    @Test fun theCastPanelShowsTheCardAtItsRight() {
        val kit = kit(Choices.CHARM, "Mountain")
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.CHARM).first())), "the cast begins: ${kit.toolkit.error}")
        render(kit)
        compose.onNode(hasText("Cast Cinder Charm") and isHeading()).assertExists()
        sourceAtTheRight("Cast panel", "Cast Cinder Charm", Choices.CHARM)
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/cast-panel.png",
            "Alice cast Cinder Charm, which asks for a mode: the cast panel above her hand is titled \"Cast Cinder Charm\", and the Charm sits at the panel's right as a small card she can hold to inspect.")
        holdingTheSourceInspects(Choices.CHARM)
    }

    // STK-142, STK-047 (owner, 2026-12-29, problem report 883YZA: "never cut the text"): on a 360 dp phone a text as long as the longest supported
    // modal spell's shows whole, its last mode's "Target player" shining on it, the bar under half the screen and the battlefield above it
    @Config(qualifiers = "w360dp-h800dp-port-mdpi")
    @Test fun theLongestModalTextShowsWholeOnANarrowPhone() {
        val kit = kit(Choices.ORDINANCE, "Mountain")
        kit.opening()
        kit.playLand()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.ORDINANCE).first())))
        assertTrue(kit.toolkit.cast.answer(arcanum.engine.decision.Answer.Modes(listOf(0, 3))), "its first and last modes: ${kit.toolkit.error}")
        render(kit)
        compose.onNode(hasText("Choose any target") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Bob, life", substring = true).performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Choose target player") and isHeading()).assertExists()
        val text = compose.onNodeWithContentDescription("Question: ", substring = true, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        text.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        assertTrue(layout.layoutInput.text.length > 340 && !layout.hasVisualOverflow, "whole: ${layout.layoutInput.text}")
        assertEquals(layout.size.height.toFloat(), text.boundsInRoot.height, 1f, "all of it in the bar, nothing scrolled away")
        val bar = bounds(compose.onNodeWithContentDescription("Choose targets"))
        println("Bar with ${layout.layoutInput.text.length} characters at 360 dp: ${layout.lineCount} lines, $bar")
        assertTrue(bar.height < 400f, "under half the screen: $bar")
        val table = compose.onNodeWithContentDescription("Alice Battlefield", substring = true).fetchSemanticsNode().boundsInRoot
        println("Alice's battlefield at 360 dp: $table")
        assertTrue(bar.top - table.top > 50f, "her battlefield shows above it: $table, $bar")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/target-bar-longest-modal.png",
            "On a 360 dp wide phone Alice cast Cinder Ordinance, its text as long as the longest supported modal card's, choosing its first and last modes, and picked Bob for the first: the target bar above her hand shows the whole text, the last mode's \"Target player\" shining, with the battlefield still in view above it.")
    }

    // STK-047, STK-142, STK-044, STK-177, STK-178, STK-226: choosing the Charm's damage mode turns the panel into the target bar: "Choose any target", with
    // the Charm at its right
    @Test fun theTargetBarShowsTheSpellAtItsRight() {
        val kit = kit(Choices.CHARM, "Mountain")
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.CHARM).first())))
        render(kit)
        compose.onNodeWithText("Cinder Charm deals 1 damage to any target.").performClick()
        compose.waitForIdle()
        assertTrue(kit.toolkit.cast.targeting, "targets are picked on the table")
        compose.onNode(hasText("Choose any target") and isHeading()).assertExists()
        sourceAtTheRight("Choose targets", "Choose any target", Choices.CHARM)
        sourceNamed(Choices.CHARM, "Choose any target")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/target-bar.png",
            "Alice chose Cinder Charm's damage mode: the slim bar above her hand is titled \"Choose any target\" beside its eye, with the spell's name \"Cinder Charm\" and its sentence under it, and the Charm sits at the bar's right as a small card while the legal targets glow.")
        holdingTheSourceInspects(Choices.CHARM)
    }

    // STK-047, STK-044, STK-178, STK-226, STK-046, STK-121: activating Spark Totem's ability ({T}: 1 damage to any target) asks for its target in the
    // target bar, its source the ability as its token (the Totem's art with the "A" chip), not the card
    @Test fun anActivationsTargetBarShowsItsAbilityToken() {
        val kit = kit(Choices.TOTEM, "Mountain")
        kit.opening()
        val totem = kit.atw(kit.hand(Choices.TOTEM).first())
        assertTrue(kit.toolkit.cast.start(totem), "the Totem is cast")
        kit.playOn("the Totem on the battlefield") { totem in kit.field(Choices.TOTEM).map(kit::atw) && kit.aliceMain() }
        kit.tap(kit.item(totem))
        assertTrue(kit.toolkit.cast.targeting, "one tap activates its one ability, targets picked on the table: ${kit.toolkit.error}")
        render(kit)
        sourceAtTheRight("Choose targets", "Choose any target", Choices.TOTEM)
        sourceIsAnAbilityToken("Activated ability")
        sourceNamed("${Choices.TOTEM}'s ability", "Choose any target")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/target-bar-ability.png",
            "Alice tapped her Spark Totem to activate its ability: the bar above her hand is titled \"Choose any target\" over \"Spark Totem's ability\" and the ability's text, and at its right is the ability as a small dark token filled with the Totem's art and an \"A\" chip at its bottom, not the Totem card.")
        holdingTheSourceInspects(Choices.TOTEM)
    }

    /** Alice's Ember Divination resolving: her Scry 2. */
    private fun scry(kit: EngineTableKit): Decision.ChooseObjects {
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.DIVINATION).first())), "the Divination is cast")
        kit.playOn("Alice's scry") { kit.state().pending?.decision is Decision.ChooseObjects }
        return assertIs<Decision.ChooseObjects>(kit.state().pending?.decision)
    }

    // STK-030, STK-044, STK-177, STK-178, STK-226, STK-222: Alice's Ember Divination resolves: the open choice's title is only "Scry 2" and the Divination is
    // the small card at the panel's right; holding it inspects it
    @Test fun anOpenChoiceShowsItsSpellAtTheRight() {
        val kit = kit(Choices.DIVINATION, "Mountain")
        scry(kit)
        render(kit)
        compose.onNode(hasText("Scry 2") and isHeading()).assertExists()
        sourceAtTheRight("Automatum choice", "Scry 2", Choices.DIVINATION)
        sourceNamed(Choices.DIVINATION, "Scry 2")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/open-choice.png",
            "Alice's Ember Divination resolves and she scries 2: the panel above her hand is titled \"Scry 2\" with the spell's name \"Ember Divination\" under it, the Divination sits at its right as a small card, and the Top and Bottom areas hold the two cards; the panel fits its content, so it has no drag handle.")
        holdingTheSourceInspects(Choices.DIVINATION)
    }

    // STK-044, STK-179, STK-180, TBL-038 (owner playtest 2026-11-06): panel cards have the hand's 28 × 40 dp base size; a tapped card slides
    // from Top to Bottom at the card move speed instead of jumping there, and the card left behind slides into the gap
    @Test fun aTappedPanelCardSlidesToItsNewPlace() {
        val kit = kit(Choices.DIVINATION, "Mountain")
        scry(kit)
        render(kit)
        fun inArea(area: String) = hasAnyAncestor(hasContentDescription("$area area"))
        fun card(name: String) = compose.onNode(hasContentDescription(name) and (inArea("Top") or inArea("Bottom")), useUnmergedTree = true)
        // The first card in Top moves; the second slides into its place
        val (moved, stays) = listOf(Choices.DIVINATION, "Mountain").sortedBy { bounds(card(it)).left }
        val before = bounds(card(moved))
        val left = bounds(card(stays))
        assertEquals(28f, before.width, .5f)
        assertEquals(40f, before.height, .5f)
        compose.mainClock.autoAdvance = false
        card(moved).performClick()
        // Frame by frame: where the card is drawn on the way
        val path = List(30) { compose.mainClock.advanceTimeBy(16); bounds(card(moved)).top }
        compose.mainClock.advanceTimeBy(600)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = bounds(card(moved))
        compose.onNode(hasContentDescription(moved) and inArea("Bottom"), useUnmergedTree = true).assertExists()
        assertTrue(after.top > before.top + 40f, "now in Bottom: $before → $after")
        assertTrue(path.any { it > before.top + 1f && it < after.top - 1f }, "drawn between its places on the way: $before, $path, $after")
        // The card left in Top ends where the moved one was, if it was after it, or stays
        assertTrue(bounds(card(stays)).left <= left.left, "closed the gap")
    }

    // STK-044, STK-178, STK-226: in landscape the panel is at most 420 dp wide from the left edge; the source is at its right all the same
    @Config(qualifiers = "w892dp-h412dp-land-mdpi")
    @Test fun anOpenChoiceShowsItsSpellAtTheRightInLandscape() {
        val kit = kit(Choices.DIVINATION, "Mountain")
        scry(kit)
        render(kit)
        sourceAtTheRight("Automatum choice", "Scry 2", Choices.DIVINATION)
        sourceNamed(Choices.DIVINATION, "Scry 2")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/open-choice-landscape.png",
            "In landscape Alice's Ember Divination resolves and she scries 2: the panel at the left above her hand is titled \"Scry 2\" with \"Ember Divination\" under it, and the Divination sits at the panel's right as a small card.")
    }

    // STK-030, STK-044, STK-178, STK-226, STK-046, STK-121: Alice's Spark Seer enters; its trigger's target is her open choice, in the target bar:
    // "Choose any target" with the trigger as its ability token (the Seer's art, the "T" chip) at the right
    @Test fun aTriggersTargetBarShowsItsAbilityToken() {
        val kit = kit(Choices.SEER, "Mountain")
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.SEER).first())), "the Seer is cast")
        kit.playOn("the Seer's trigger asking for its target") { kit.state().pending?.decision is Decision.Targets }
        render(kit)
        assertTrue(kit.toolkit.flows.targeting, "targets are picked on the table")
        sourceAtTheRight("Choose targets", "Choose any target", Choices.SEER)
        sourceIsAnAbilityToken("Triggered ability")
        sourceNamed("${Choices.SEER}'s ability", "Choose any target")
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/trigger-target-bar.png",
            "Alice's Spark Seer entered and its trigger asks for a target: the bar above her hand is titled \"Choose any target\" over \"Spark Seer's ability\" and the trigger's text, and at its right is the trigger as a small dark ability token filled with the Seer's art and a \"T\" chip at its bottom.")
        holdingTheSourceInspects(Choices.SEER)
    }

    // STK-048, STK-018, STK-044, STK-178: in the Control response mode Alice casts two Cinder Charms, then Quench Spark: the lower Charm is a legal
    // target, so tapping the Stack opens it in place as its list, both Charms glowing as legal targets, while the target bar
    // stays above her hand with the Quench at its right; tapping the lower Charm picks it
    @Test fun theStackOpensAsItsListToPickATargetBelowTheTop() {
        val kit = kit(Choices.CHARM, Choices.CHARM, Choices.QUENCH)
        kit.opening()
        kit.alice.settings(PlaySettings(mode = ResponseMode.FullControl, assume = org.asyncttwiz.protocol.game.AssumeResolves.Always))
        kit.scenario.confirmStops[kit.f.a] = false
        repeat(2) {
            val s = kit.state()
            assertIs<GameDevice.Acted.Sent>(kit.alice.send(kit.scenario.cast(s, kit.me, Input.Cast(kit.me, kit.hand(Choices.CHARM).first()))))
        }
        assertEquals(2, kit.state().stack.size, "both Charms on the Stack, Alice holding priority")
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.QUENCH).first())), "the Quench is cast: ${kit.toolkit.error}")
        assertTrue(kit.toolkit.cast.targeting)
        render(kit)
        // The bar's source, held, inspects the Quench (with the list open, a touch outside it closes it, SYS-042, SYS-176)
        holdingTheSourceInspects(Choices.QUENCH)
        compose.runOnIdle { kit.tap(kit.scene().items.first { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE }) }
        assertTrue(kit.toolkit.stackTargeting, "the Stack opens as its list to pick from")
        compose.waitForIdle()
        compose.onNodeWithText("Stack · 2").assertExists()
        val legal = compose.onAllNodes(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
            "Legal target"))
        legal.assertCountEquals(2)
        sourceAtTheRight("Choose targets", "Choose target spell", Choices.QUENCH)
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/stack-target-list.png",
            "Alice cast two Cinder Charms and then Quench Spark, and tapped the glowing Stack: it opened in place as its list \"Stack · 2\" with both Charms glowing violet as legal targets, each row showing the Charm's text with its target named in its chosen mode (\"deals 1 damage to you\") and the mode under it, while the bar above her hand still says \"Choose target spell\" with the Quench at its right; the top Charm's green arrow to her life square stays drawn while she picks (STK-126).")
        // The lower Charm (the list's second row) is picked: the list closes and the Quench goes on the Stack targeting it
        val lower = kit.state().stack.first()
        compose.onNodeWithText("2 · ${Choices.CHARM}").performClick()
        compose.waitForIdle()
        kit.playOn("the Quench on the Stack", bobActs = false) { kit.state().stack.size == 3 }
        assertTrue(!kit.toolkit.stackTargeting, "the list closed")
        compose.onNodeWithText("Stack · 2").assertDoesNotExist()
        val quench = kit.state().stack.last()
        assertEquals(listOf<arcanum.engine.state.TargetRef>(arcanum.engine.state.TargetRef.Object(lower)),
            kit.state().stackItems.getValue(quench).targets.values.flatten(), "the Quench targets the lower Charm")
    }

    // STK-023, STK-135: a long card name in the cast panel's title wraps onto a second line and is then cut with …
    @Test fun aLongCastTitleWrapsOnceThenEllipsizes() {
        val title = "Cast Thalindra, Keeper of the Unending Ember Archive of the Western Wastes and Beyond"
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(300.dp)) { ChoiceHead(title, null, ChoiceInspector(), titleLines = 2) }
            }
        }
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNode(hasText(title) and isHeading()).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(results)
        assertEquals(2, results.single().lineCount)
        assertTrue(results.single().isLineEllipsized(1), "the second line ends in …")
    }

    /**
     * Problem report MDLPM7: in the Control response mode Alice's Ember Kindler is on her battlefield and her Spark Seer's trigger, aimed at
     * Bob, on the Stack; she activates the Kindler targeting it and lets it resolve (Bob's pass assumed): the copy's question of new
     * targets is open.
     */
    private fun copiedSeerTrigger(): EngineTableKit {
        val kit = kit(Choices.SEER, Choices.KINDLER)
        kit.opening()
        kit.alice.settings(PlaySettings(mode = ResponseMode.FullControl, assume = org.asyncttwiz.protocol.game.AssumeResolves.Always))
        kit.scenario.confirmStops[kit.f.a] = false
        val bob = arcanum.engine.state.TargetRef.Player(arcanum.engine.state.PlayerId(kit.f.b))
        fun passOn(what: String, done: () -> Boolean) {
            repeat(20) {
                if (done()) return
                val s = kit.state()
                val d = s.pending?.decision
                when {
                    d is Decision.Targets && d.player == kit.me -> kit.alice.send(listOf(Input.Answer(d.id, arcanum.engine.decision.Answer.Targets(listOf(bob)))))
                    d == null && s.priority.holder == kit.me && s.stack.isNotEmpty() -> kit.alice.act(Input.PassPriority(kit.me))
                    else -> {}
                }
                kit.settle(bobActs = false)
            }
            assertTrue(done(), what)
        }
        assertIs<GameDevice.Acted.Sent>(kit.alice.send(kit.scenario.cast(kit.state(), kit.me, Input.Cast(kit.me, kit.hand(Choices.KINDLER).first()))))
        passOn("the Kindler on Alice's battlefield") { kit.field(Choices.KINDLER).isNotEmpty() && kit.state().stack.isEmpty() }
        assertIs<GameDevice.Acted.Sent>(kit.alice.send(kit.scenario.cast(kit.state(), kit.me, Input.Cast(kit.me, kit.hand(Choices.SEER).first()))))
        passOn("the Seer's trigger on the Stack") { kit.state().let { s -> s.pending == null && s.stack.lastOrNull()?.let { s.stackItems[it]?.kind } ==
            arcanum.engine.state.StackItemKind.Triggered } }
        val trigger = kit.state().stack.last()
        val kindler = kit.field(Choices.KINDLER).single()
        val origin = assertNotNull(arcanum.engine.Engine.view(kit.state())[kindler]?.characteristics?.abilities
            ?.firstOrNull { it.ability is arcanum.api.Ability.Activated }).origin
        assertIs<GameDevice.Acted.Sent>(kit.alice.send(kit.scenario.cast(kit.state(), kit.me, Input.Activate(kit.me, kindler, origin),
            target = arcanum.engine.state.TargetRef.Object(trigger))))
        passOn("the copy's question of new targets") { kit.state().pending?.decision is Decision.May }
        return kit
    }

    // STK-178, STK-226, STK-227, STK-046, STK-212 (problem report MDLPM7, D3), CR 707.10c: the question whether to choose new targets for the copy of Alice's
    // Spark Seer's trigger has the trigger's ability token (the Seer's art, its "T" chip) at the panel's right, never no source or a card back
    @Test fun aCopysNewTargetsAskAboutTheAbilityItCopies() {
        val kit = copiedSeerTrigger()
        render(kit)
        sourceAtTheRight("Automatum choice", "Choose new targets?", Choices.SEER)
        sourceIsAnAbilityToken("Triggered ability")
        // E12 (owner 2026-11-21): named as the copy, with the copied trigger's whole text
        sourceNamed("Copy of ${Choices.SEER}'s triggered ability", "Choose new targets?")
        compose.onNodeWithText("When this creature enters, it deals 1 damage to any target.").assertExists()
        compose.onNodeWithText("Choose new targets for the copy?", substring = true).assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/copy-new-targets.png",
            "Alice copied her Spark Seer's trigger with her Ember Kindler: the panel above her hand, named \"Copy of Spark Seer's triggered ability\" with the trigger's text under it, asks whether to choose new targets for the copy, with the Seer's trigger as its ability token (the Seer's art and a \"T\" chip) at its right.")
    }

    // STK-288, STK-047, CR 707.10c (owner, 2026-12-25): after Yes the copy's targets are picked as a cast's: the target bar with the ability's text, the
    // phrase picked now shining in it, named as the copy
    @Test fun aCopysNewTargetsArePickedAsACasts() {
        val kit = copiedSeerTrigger()
        val may = assertIs<Decision.May>(kit.state().pending?.decision)
        assertEquals("Choose new targets for the copy?", may.text)
        kit.alice.send(listOf(Input.Answer(may.id, arcanum.engine.decision.Answer.YesNo(true))))
        kit.playOn("the copy's target asked", bobActs = false) { kit.state().pending?.decision is Decision.Targets }
        render(kit)
        sourceAtTheRight("Choose targets", "Choose any target", Choices.SEER)
        compose.onNodeWithText("Copy of ${Choices.SEER}'s triggered ability").assertExists()
        compose.onNodeWithContentDescription("Choosing now: any target", substring = true, useUnmergedTree = true).assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/copy-new-targets-pick.png",
            "Alice answered Yes to choosing new targets for the copy of her Spark Seer's trigger: the target bar above her hand asks for any target as it did " +
                "for the trigger itself, with the trigger's text under it and every legal target glowing.")
    }

    // STK-212, STK-018, STK-046 (problem report MDLPM7, D7): with the copy of Alice's Spark Seer's trigger on the Stack over the original, the
    // Stack list shows the copy as "Copy of Spark Seer's triggered ability" with the copy marker on its token, the original as it always was
    @Test fun aCopiedTriggerReadsAsACopyInTheStackList() {
        val kit = copiedSeerTrigger()
        val may = assertIs<Decision.May>(kit.state().pending?.decision)
        kit.alice.send(listOf(Input.Answer(may.id, arcanum.engine.decision.Answer.YesNo(false))))
        kit.playOn("the copy on the Stack", bobActs = false) { kit.state().stack.size == 2 && kit.state().pending == null }
        render(kit)
        compose.onNodeWithContentDescription("Stack, 2 entries").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Top · Copy of Spark Seer's triggered ability").assertExists()
        compose.onNodeWithText("Copy of a triggered ability").assertExists()
        compose.onNodeWithText("2 · Spark Seer's ability").assertExists()
        compose.onAllNodesWithContentDescription("Copy").assertCountEquals(1)
        compose.onRoot().captureShot("$SCREENSHOTS/choice-source/stack-copy-list.png",
            "Alice copied her Spark Seer's trigger and tapped the Stack: the list shows on top \"Copy of Spark Seer's triggered ability\" with a small violet copy marker on its ability token and \"Copy of a triggered ability\" in violet, and under it the original \"Spark Seer's ability\" without the marker.")
    }
}
