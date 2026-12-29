package org.asyncttwiz.android

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineGameFixture.Choices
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
import org.asyncttwiz.appui.AppPlatform

/**
 * HIS-112, HIS-136, HIS-139, HIS-140 (owner 2026-11-07, MTG Arena as the reference): on Alice's table Bob's plays show large in the middle of the board
 * for the "Show plays and combat" time, her view held at their event meanwhile, then they fly to the Stack; no tap ends one
 * (a held finger pauses it, owner 2026-11-08), the main button skips it and acts (owner 2026-11-19), and at 0 none shows. Games played through the simulated server; time on the test clock.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class PlayShowTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After fun forget() {
        AutomatumBoards.reset()
        context.getSharedPreferences("history-playback", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun render(kit: EngineTableKit, flyIn: Boolean = true) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        // Stack animation (owner 2026-11-14): her table as the engine table draws it, the play's entry off it
                        // until it lands
                        Box(Modifier.fillMaxSize()) { StackAnimatedTable(kit, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        // HIS-112, HIS-133 (owner 2026-11-12): a play shown flies in from its source first
        if (flyIn && kit.alice.shown?.show != null) { compose.mainClock.advanceTimeBy(PLAY_SHOW_FLIGHT_MILLIS + 100L); compose.waitForIdle() }
    }

    /** From Alice's next Main 1 with a ready Cub to Bob's Storm Spark at it shown on her table. */
    private fun bobsSparkShown(): Pair<EngineTableKit, GameDevice.PlayShow> {
        val kit = EngineTableKit()
        val cub = kit.toReadyCub()
        kit.alice.showPlays(true)
        kit.scenario.confirmStops[kit.f.a] = false
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.bobCastsSpark { s -> TargetRef.Object(s.battlefield.first { (it as arcanum.engine.state.ObjectId.Card).card.value == cub }) }
        kit.playOn("Bob's Spark shown on Alice's table", rounds = 40) { kit.alice.shown?.show != null }
        return kit to assertNotNull(kit.alice.shown?.show)
    }

    // HIS-112, HIS-135, HIS-140, HIS-021, HIS-125: Bob's Storm Spark at Alice's Cub shows as its card in the middle of her board with "Bob cast Storm
    // Spark · deals 3 damage to Ember Cub" under it, her table held at the cast (the Spark on the Stack, the Cub alive)
    // for the 1.2 s default on the test clock; then it moves to the Stack and the table plays on
    @Test fun theOtherPlayersSpellShowsForItsTimeThenTheTablePlaysOn() {
        val (kit, show) = bobsSparkShown()
        assertEquals(GameDevice.PlayKind.Cast, show.kind)
        val held = kit.alice.device.session.localHead
        assertEquals(show.event, held, "her table at the cast")
        assertEquals(StackItemKind.Spell, kit.state().stackItems[kit.state().stack.last()]?.kind, "the Spark on the Stack")
        compose.mainClock.autoAdvance = false
        render(kit)
        val line = "Bob cast Storm Spark · deals 3 damage to Ember Cub"
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertIsDisplayed().assert(hasContentDescription(line))
        compose.onNodeWithTag("stack-line").assertDoesNotExist()
        captureShot("$SCREENSHOTS/engine/play-show-spell.png",
            "Bob cast Storm Spark at Alice's Ember Cub: her table shows the Spark large in the middle of the board, with \"Bob cast Storm Spark · deals 3 damage to Ember Cub\" under it, before it moves to the Stack; her table waits at the cast meanwhile.")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        kit.settle()
        assertNotNull(kit.alice.shown?.show, "still shown after 1 s")
        assertEquals(held, kit.alice.device.session.localHead, "her table still at the cast")
        assertTrue(kit.field("Ember Cub").isNotEmpty(), "the Cub still alive on her table")
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.runOnIdle { assertNull(kit.alice.shown?.show, "done after its time and its move to the Stack") }
        // She holds priority over it (STK-027) and lets it resolve
        assertEquals(kit.me, kit.state().priority.holder)
        kit.alice.pass()
        kit.playOn("the Spark resolving on Alice's table") { kit.state().stack.isEmpty() }
        assertTrue(kit.field("Ember Cub").isEmpty(), "the Cub is gone")
    }

    // HIS-112, HIS-139 (owner, 2026-11-19): no touch on the shown card ends it, a tap or a double tap (the main button skips it, TRN-165)
    @Test fun noTapEndsTheShow() {
        val (kit, _) = bobsSparkShown()
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag(PLAY_SHOW_TAG).performClick()
        compose.mainClock.advanceTimeBy(DOUBLE_TAP_MILLIS + 50)
        kit.settle()
        compose.runOnIdle { assertNotNull(kit.alice.shown?.show, "a tap does nothing") }
        compose.onNodeWithTag(PLAY_SHOW_TAG).performTouchInput { doubleClick() }
        kit.settle()
        compose.runOnIdle { assertNotNull(kit.alice.shown?.show, "nor does a double tap") }
    }

    // TRN-163, TRN-165, TBL-203 (owner 2026-11-19): while Bob's Spark shows, Alice's main button already holds what she is offered once
    // it has landed (Resolve: the Spark on the Stack and her priority), though her table keeps its entry off the Stack meanwhile;
    // her press ends the show at once and is made there: she passes, and the Spark resolves
    @Test fun theMainButtonHoldsWhatComesAfterTheShowAndItsPressSkipsItAndActs() {
        val (kit, _) = bobsSparkShown()
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag("main-button").assert(hasContentDescription("Resolve"))
        captureShot("$SCREENSHOTS/engine/main-button-during-play.png",
            "Bob cast Storm Spark at Alice's Ember Cub and her table still shows it large in the middle, its entry not on her Stack yet, while her main button already says Resolve: what she is offered once it has landed; a press skips the show and passes.")
        compose.onNodeWithTag("main-button").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.runOnIdle { assertNull(kit.alice.shown?.show, "the show ended by the press") }
        kit.playOn("the Spark resolving on Alice's table") { kit.state().stack.isEmpty() }
        assertTrue(kit.field("Ember Cub").isEmpty(), "her press passed: the Spark resolved")
    }

    // HIS-112, HIS-139, HIS-021, HIS-126, HIS-127, TBL-104 (owner, 2026-11-08): a finger held on the shown card inspects it and pauses its time, the pause
    // icon in the corner; lifted, the show goes on with the time left: 0.6 s and the hold's own time had gone of its 1.2 s
    @Test fun aHeldFingerPausesTheShowWithTheTimeLeftAndInspectsIt() {
        val (kit, _) = bobsSparkShown()
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithTag(PLAY_SHOW_TAG).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        kit.settle()
        compose.runOnIdle { assertNotNull(kit.alice.shown?.show, "still shown while held") }
        compose.onNodeWithContentDescription("Card inspection content").assertExists()
        compose.onNodeWithTag(VIEW_PAUSED_TAG).assertExists()
        compose.onNodeWithTag(PLAY_SHOW_TAG).performTouchInput { up() }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Card inspection content").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(100)
        kit.settle()
        compose.runOnIdle { assertNotNull(kit.alice.shown?.show, "the time left isn't over yet") }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        kit.settle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        kit.settle()
        compose.runOnIdle { assertNull(kit.alice.shown?.show, "over with the time left, not a whole new time") }
    }

    // HIS-021, HIS-126, HIS-127, HIS-112 (owner, 2026-11-08): a finger held on the table beside the shown play pauses it, the icon in the corner
    @Test fun aHeldFingerOnTheTableShowsThePauseIcon() {
        val (kit, _) = bobsSparkShown()
        compose.mainClock.autoAdvance = false
        render(kit)
        val table = compose.onNodeWithContentDescription("Shared table")
        table.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .08f, height * .35f)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithTag(VIEW_PAUSED_TAG).assertExists()
        captureShot("$SCREENSHOTS/engine/hold-pause.png",
            "Bob's Storm Spark shows on Alice's table and she holds a finger on the board beside it: its time is paused until she lifts her finger, and the pause icon sits in the board's top-right corner.")
        table.performTouchInput { up() }
        compose.waitForIdle()
    }

    // HIS-112, HIS-135, STK-046, STK-050: Bob cycles Shattered Reason: Alice's table shows the cycling ability, then the cycling
    // trigger, each as its ability token enlarged with its source and kind named under it
    @Test fun anAbilityAndATriggerShowAsTheirTokens() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(bobCards = listOf(Choices.REASON, "Mountain"))))
        kit.opening()
        kit.playLand()
        kit.alice.showPlays(true)
        kit.scenario.confirmStops[kit.f.a] = false
        kit.bobCycles(Choices.REASON)
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.playOn("Bob's cycling shown on Alice's table", rounds = 40) { kit.alice.shown?.show != null }
        val activation = assertNotNull(kit.alice.shown?.show)
        assertEquals(GameDevice.PlayKind.Activated, activation.kind)
        val trigger = kit.alice.device.openShows.getOrNull(1)
        assertEquals(GameDevice.PlayKind.Triggered, trigger?.kind, "the cycling trigger next: ${kit.alice.device.openShows}")
        kit.alice.dismissShow(activation)
        assertEquals(trigger, kit.alice.shown?.show)
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertIsDisplayed()
            .assert(hasContentDescription("${Choices.REASON}'s cycling trigger · each opponent mills 4 cards"))
        compose.onNode(hasContentDescription("Cycling trigger") and hasAnyAncestor(hasTestTag(PLAY_SHOW_TAG)), useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/engine/play-show-trigger.png",
            "Bob cycled Shattered Reason: after its cycling ability, Alice's table shows his cycling trigger as its ability token enlarged in the middle of the board (the card's art, the \"T\" chip), with \"Shattered Reason's cycling trigger · each opponent mills 4 cards\" under it.")
    }

    // HIS-112, HIS-134, HIS-021 (owner 2026-11-12, 2026-12-29, problem report SW4863): Bob's cycling ability and its cycling trigger go on the
    // Stack in one go: on Alice's table both fly in and pile up large in the middle, the ability (the first on the Stack) on top and shown with
    // its line, the trigger waiting large under it; the ability lands on the empty Stack, then the trigger shows and lands on top of it
    @Test fun playsPutOnTheStackTogetherPileUpAndLandOnTopOfTheStack() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(bobCards = listOf(Choices.REASON, "Mountain"))))
        kit.opening()
        kit.playLand()
        kit.alice.showPlays(true)
        kit.scenario.confirmStops[kit.f.a] = false
        kit.bobCycles(Choices.REASON)
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.playOn("Bob's cycling shown on Alice's table", rounds = 40) { kit.alice.shown?.show != null }
        val (activation, trigger) = kit.alice.device.openShows.take(2)
        assertEquals(activation.event, trigger.event, "put on the Stack in one go")
        compose.mainClock.autoAdvance = false
        render(kit, flyIn = false)
        compose.mainClock.advanceTimeBy(PLAY_SHOW_FLIGHT_MILLIS * 2L / 3)
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/engine/play-show-pile-first.png",
            "Two put on the Stack together, step 1 of 3: Bob's cycling ability and then its cycling trigger fly from his graveyard to the middle of Alice's board, the ability, first on the Stack, over the trigger coming in under it.")
        compose.mainClock.advanceTimeBy(PLAY_SHOW_FLIGHT_MILLIS + 100L)
        compose.waitForIdle()
        val isTrigger = hasContentDescription("${Choices.REASON}'s cycling trigger · each opponent mills 4 cards")
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertIsDisplayed()
            .assert(hasContentDescription("cycling", substring = true)).assert(isTrigger.not())
        compose.onNodeWithTag(PLAY_SHOW_WAITING_TAG).assertIsDisplayed().assert(isTrigger)
        captureShot("$SCREENSHOTS/engine/play-show-pile.png",
            "Bob cycled Shattered Reason, which put its cycling ability and then its cycling trigger on the Stack in one go: both flew in from his graveyard to the middle of Alice's board and lie there large, a little offset, the ability on top with its line under it and the trigger waiting under it.")
        compose.mainClock.advanceTimeBy(HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS + PLAY_SHOW_FLIGHT_MILLIS + 100L)
        compose.waitForIdle()
        compose.onNodeWithTag(PLAY_SHOW_WAITING_TAG).assertDoesNotExist()
        compose.onNodeWithTag(PLAY_SHOW_TAG).assert(isTrigger)
        kit.settle()
        compose.runOnIdle { assertEquals(trigger, kit.alice.shown?.show, "the ability done, the trigger still shown") }
        captureShot("$SCREENSHOTS/engine/play-show-pile-second.png",
            "Bob cycled Shattered Reason: the cycling ability, on top of the pile in the middle, has gone to the Stack first, and its cycling trigger is now the one shown large with its line under it; it will land on top of the ability.")
        compose.mainClock.advanceTimeBy(HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS + PLAY_SHOW_FLIGHT_MILLIS + 100L)
        compose.waitForIdle()
        kit.settle()
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertDoesNotExist()
        captureShot("$SCREENSHOTS/engine/play-show-pile-landed.png",
            "Bob cycled Shattered Reason: both have gone from the middle to the Stack, the cycling ability first and its cycling trigger on top of it.")
    }

    // HIS-134: a pile stays the same one until its last play has landed, and a new one begins with the next plays
    @Test fun aPileStaysUntilItsLastPlayHasLanded() {
        fun play(event: String, entry: String) = GameDevice.PlayShow(event, arcanum.engine.state.PlayerId("bob"), arcanum.engine.state.ObjectId.StackItem(entry), GameDevice.PlayKind.Triggered, null)
        val (a1, a2) = listOf(play("e1", "S1"), play("e1", "S2"))
        val b1 = play("e2", "S3")
        val pile = PlayShowPile()
        assertEquals(listOf(a1, a2), pile.of(listOf(a1, a2)))
        assertEquals(listOf(a1, a2), pile.of(listOf(a2)), "the first landed")
        assertEquals(listOf(b1), pile.of(listOf(b1)))
        assertEquals(emptyList(), pile.of(emptyList()))
        assertEquals(listOf(a1, a2), pile.of(listOf(a1, a2)), "shown again")
    }

    // HIS-134, HIS-135, HIS-136: the gallery clip of a trigger appearing: Bob's cycling ability and its trigger fly in together
    // and pile up, the ability shows on top with its line and flies to the Stack, then the trigger shows; from Alice's table before
    // the cycling (owner, 2026-11-21: a clip starts one step before its animation)
    @Test fun clipOfATriggerAppearing() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(bobCards = listOf(Choices.REASON, "Mountain"))))
        kit.opening()
        kit.playLand()
        kit.alice.showPlays(true)
        kit.scenario.confirmStops[kit.f.a] = false
        kit.bobCycles(Choices.REASON)
        // Bob waits in his Main 1 with his Mountain out until the clip cycles
        val plan = assertNotNull(kit.bobMain)
        var cycle = false
        kit.bobMain = { s -> if ((s.turn.landsPlayed[kit.other] ?: 0) == 0 || cycle) plan(s) else true }
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.playOn("Bob's Mountain on Alice's table", rounds = 40) { kit.field("Mountain", kit.other).isNotEmpty() }
        var version by androidx.compose.runtime.mutableIntStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme { NoRipples {
                CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                    Box(Modifier.fillMaxSize()) { StackAnimatedTable(kit, Modifier.fillMaxSize(), version = version) }
                }
            } }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.captureClip("$SCREENSHOTS/clips/trigger-appears.webp",
            "Bob, his Mountain out, cycles Shattered Reason: on Alice's table his cycling ability and its cycling trigger fly in from his graveyard together and pile up in the middle, the ability on top with its line; it flies to the Stack and the cycling trigger under it shows next, to land on top of it.",
            millis = CLIP_LEAD_MILLIS + PLAY_SHOW_FLIGHT_MILLIS + 50L + HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS + PLAY_SHOW_FLIGHT_MILLIS + 900L) { at ->
            if (at == CLIP_LEAD_MILLIS) {
                cycle = true
                kit.playOn("Bob's cycling shown on Alice's table", rounds = 40) { kit.alice.shown?.show != null }
                version++
            }
        }
    }

    // HIS-112, HIS-136, LOB-082: at 0 s ("Off") nothing shows: Bob's Spark goes to the Stack and resolves on Alice's table as before
    @Test fun offShowsNothing() {
        val kit = EngineTableKit()
        val cub = kit.toReadyCub()
        kit.alice.showPlays(true)
        HistoryPlaybackPreferences(AppPlatform.current, kit.f.a).showPlaysMillis = 0
        render(kit)
        compose.runOnIdle { }
        kit.scenario.confirmStops[kit.f.a] = false
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.bobCastsSpark { s -> TargetRef.Object(s.battlefield.first { (it as arcanum.engine.state.ObjectId.Card).card.value == cub }) }
        var shown = false
        kit.playOn("Alice holding priority over Bob's Spark", rounds = 40) {
            if (kit.alice.shown?.show != null) shown = true
            kit.state().stack.isNotEmpty() && kit.state().priority.holder == kit.me
        }
        assertTrue(!shown, "nothing shown at 0 s")
        assertNull(kit.alice.shown?.show)
    }

    // HIS-112, HIS-136 (owner playtest 2026-11-07): the flight to the Stack takes about 0.25 s at Card move speed 1×, scaled by it;
    // the card is whole over its first half and fades out over the second
    @Test fun theFlightIsAQuarterSecondScaledByCardMoveSpeedAndFadesInItsSecondHalf() {
        assertEquals(250, playShowFlightMillis(1f))
        assertEquals(125, playShowFlightMillis(2f))
        assertEquals(1000, playShowFlightMillis(.25f))
        assertEquals(1f, playShowFlightAlpha(0f))
        assertEquals(1f, playShowFlightAlpha(.5f))
        assertEquals(.5f, playShowFlightAlpha(.75f), .001f)
        assertEquals(0f, playShowFlightAlpha(1f))
    }

    // HIS-112, HIS-138 (owner playtest 2026-11-11): the same ability shown again in one chain shows 35% shorter each time, down to
    // 0.3 s (playtest Q, owner 2026-11-29: from 0.15 s; never longer than the setting), its flight likewise down to 0.1 s at Card
    // move speed 1×; the first the whole time
    @Test fun aRepeatedAbilityShowsFasterEachTimeDownToAFloor() {
        assertEquals(listOf(1_200L, 780L, 507L, 330L, 300L, 300L, 300L), (0..6).map { playShowMillis(1_200, it) })
        assertEquals(10_617L, (0 until 30).sumOf { playShowMillis(1_200, it) }, "30 repeats of 1.2 s shown: under 11 s in all")
        assertEquals(listOf(200L, 200L), (0..1).map { playShowMillis(200, it) }, "a setting below the floor stays as it is")
        assertEquals(listOf(3_000L, 1_950L), (0..1).map { playShowMillis(3_000, it) })
        assertEquals(listOf(250, 163, 106, 100, 100), (0..4).map { playShowFlightMillis(1f, it) })
        assertEquals(listOf(125, 81, 53, 50), (0..3).map { playShowFlightMillis(2f, it) })
    }

    // HIS-112, HIS-138: a chain is plays each showing within a second after the one before landed; in it each ability counts its own
    // repeats (another ability between doesn't end it); a spell is never a repeat; after a rest the next begins a chain
    @Test fun aChainCountsEachAbilityAndEndsAfterARest() {
        val pace = PlayShowPace()
        val martyr = StackAbilityShown(true, "Ember Martyr", "When this creature dies, you gain 2 life.")
        val mourner = StackAbilityShown(true, "Ember Mourner", "Whenever another creature you control dies, you gain 1 life.")
        assertEquals(0 to null, pace.begin(null, 0)); pace.landed(1_450)
        assertEquals(0 to 10L, pace.begin(martyr, 1_460)); pace.landed(2_900)
        assertEquals(0, pace.begin(mourner, 2_910).first); pace.landed(4_000)
        assertEquals(1, pace.begin(martyr.copy(), 4_300).first, "the same ability and source name: a repeat"); pace.landed(5_000)
        assertEquals(2, pace.begin(martyr, 5_900).first); pace.landed(6_000)
        assertEquals(0 to null, pace.begin(martyr, 7_001), "more than a second after the last landed: a new chain")
        // A play that never landed (taken back) leaves the next to begin a chain
        assertEquals(0 to null, pace.begin(martyr, 7_100))
    }

    // HIS-112, HIS-133, HIS-136, HIS-137 (owner playtest 2026-11-07, 2026-11-12): it flies in from its source (Bob's hand), then shows with its line;
    // after its time the line goes as the flight starts, the card flies to the Stack's top card and is gone from the screen
    // as it lands, without waiting for the device (here its dismissal never comes)
    @Test fun theShowLeavesTheScreenWhenItLandsWithoutWaitingForTheDevice() {
        val (kit, show) = bobsSparkShown()
        val play = kit.alice.play()
        val scene = TablePresentation.scene(kit.f.game, play, kit.f.a, 412f, 892f, false)
        val top = assertNotNull(playShowTarget(scene), "the Stack's top card")
        assertTrue(scene.items.any { it.zone == org.asyncttwiz.protocol.PlayZone.STACK && it.kind == TableItemKind.CARD && it.bounds == top },
            "the target is the top card's place: $top")
        var done = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { NoRipples { Box(Modifier.fillMaxSize()) {
            PlayShowOverlay(play, scene, kit.f.a, listOf(show), emptyMap(), 1_200) { done++ }
        } } } }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        val line = "cast Storm Spark"
        // Flying in: not the play shown yet, no line
        compose.onNodeWithTag(PLAY_SHOW_WAITING_TAG).assertExists()
        compose.onNodeWithText(line, substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(PLAY_SHOW_FLIGHT_MILLIS + 100L)
        compose.waitForIdle()
        compose.onNodeWithText(line, substring = true, useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(1_250)
        compose.waitForIdle()
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertExists()
        compose.onNodeWithText(line, substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(PLAY_SHOW_FLIGHT_MILLIS.toLong() + 100)
        compose.waitForIdle()
        compose.onNodeWithTag(PLAY_SHOW_TAG).assertDoesNotExist()
        assertEquals(1, done)
    }

    // HIS-112, HIS-134, HIS-141, HIS-142, HIS-149 (owner 2026-11-12): the plays put on the Stack in one go show together, in Stack order; a combat's hold first,
    // or plays of a later event, wait; plays this table ended are passed over
    @Test fun thePlaysOfOneEventShowTogether() {
        val bob = arcanum.engine.state.PlayerId("bob")
        fun play(event: String, n: Int) = GameDevice.PlayShow(event, bob, arcanum.engine.state.ObjectId.StackItem("s$n"),
            GameDevice.PlayKind.Triggered, null)
        val a1 = play("e1", 1); val a2 = play("e1", 2); val b1 = play("e2", 3)
        val hold = GameDevice.CombatHold("e0", GameDevice.CombatMoment.Damage)
        assertEquals(listOf(a1, a2), playShowGroup(listOf(a1, a2, b1), emptyList()))
        assertEquals(listOf(a1), playShowGroup(listOf(a1, a2, b1), listOf(a2)))
        assertEquals(listOf(b1), playShowGroup(listOf(a1, a2, b1), listOf(a1, a2)))
        assertEquals(emptyList(), playShowGroup(listOf(hold, a1, a2), emptyList()))
        assertEquals(listOf(a1), playShowGroup(listOf(a1, GameDevice.CombatHold("e1", GameDevice.CombatMoment.Damage), a2), emptyList()))
    }

    // HIS-112, HIS-133 (owner 2026-11-12): a play flies in from its source where the board shows it; from one out of sight (a
    // battlefield card panned away) it flies in from the board's edge in its direction, at its size
    @Test fun aSourceOutOfSightStartsAtTheBoardsEdgeInItsDirection() {
        val board = TableBounds(0f, 100f, 400f, 600f)
        val inSight = TableBounds(50f, 200f, 40f, 56f)
        assertEquals(inSight, playShowStart(board, inSight))
        assertNull(playShowStart(board, null))
        // Far to the right, level with the board's middle: at its right edge
        val right = assertNotNull(playShowStart(board, TableBounds(1180f, 372f, 40f, 56f)))
        assertEquals(400f, right.center.x, .01f); assertEquals(400f, right.center.y, .01f); assertEquals(40f, right.width)
        // Far above, a little to the left: where the line from the middle crosses the top edge
        val up = assertNotNull(playShowStart(board, TableBounds(-220f, -648f, 40f, 56f)))
        assertEquals(100f, up.center.y, .01f)
        assertEquals(200f - 400f * 300f / 1020f, up.center.x, .01f)
    }
}
