package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.AssumeResolves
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TRN-119, TRN-163, TRN-165, TRN-166 (owner 2026-12-04, R1): while Alice's phone is about to pass for her by itself (a play shown
 * holding it back), her main button already reads where those passes land: that point's step press or Assume, the quiet status
 * where nothing of hers waits, or Skip where it can't tell; a press skips there, her phone passes at once and the press is made
 * there. Games played through the simulated server; time on the test clock. The gallery's "landing" sequence.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class MainButtonLandingTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() { AutomatumBoards.reset() }

    private fun render(kit: EngineTableKit) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes) {
                        Box(Modifier.fillMaxSize()) { StackAnimatedTable(kit, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        // The play shown grown in the middle (well within its time)
        repeat(4) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    }

    /** Alice (Quick, assuming by [assume]) casts an Ember Herald; its enters trigger shows on her table, her own pass over it held
     * back until the show is done. */
    private fun heraldsTriggerShown(assume: AssumeResolves, bobNormal: Boolean = false, cap: Int? = null): EngineTableKit {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(heralds = true)))
        kit.opening()
        kit.playLand()
        if (bobNormal) kit.bobKnownAsNormal()
        kit.alice.settings(PlaySettings(mode = ResponseMode.AutoSkip, assume = assume))
        kit.alice.showPlays(true)
        kit.settle()
        cap?.let { kit.alice.device.landingStepCap = it }
        val herald = kit.atw(kit.hand("Ember Herald").first())
        assertTrue(kit.toolkit.cast.start(herald), "${kit.toolkit.error}")
        kit.playOn("the Herald's trigger shown on Alice's table, her pass held", rounds = 40) {
            val shown = kit.alice.shown
            // Bob taken for Normal: the Herald itself waits for him first; she assumes he lets it resolve
            if (shown?.show == null && (shown?.status as? GameDevice.Status.Waiting)?.offer == GameDevice.Offer.AssumeResolves &&
                kit.state().stack.any { kit.state().stackItems[it]?.kind == arcanum.engine.state.StackItemKind.Spell }) kit.alice.assume()
            kit.alice.shown?.let { it.show?.kind == GameDevice.PlayKind.Triggered && it.ownStepHeld } == true
        }
        return kit
    }

    // TRN-119, TRN-163, TRN-165, TRN-166, STK-029 (owner 2026-12-04): under her Herald's trigger shown, her Quick about to pass for
    // her over it and her "Always assume resolves" assuming Bob's pass, the button already says "To combat" (never Resolve); her
    // tap ends the show, her phone passes, the trigger resolves and her press goes to combat
    @Test fun aStepPressWhereHerOwnPassesLandIsShownAndMadeThere() {
        val kit = heraldsTriggerShown(AssumeResolves.Always)
        val landing = assertNotNull(kit.alice.shown?.landing, "a landing foreseen")
        assertEquals(GameDevice.Status.YourMove, landing.status)
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag("main-button").assert(hasContentDescription("To combat"))
        captureShot("$SCREENSHOTS/engine/landing-step-press.png",
            "Alice cast an Ember Herald in Quick and its enters trigger shows large on her table; her phone will pass over it by itself and assume Bob's pass, so her main button already says To combat, where those passes land.")
        compose.onNodeWithTag("main-button").performClick()
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        compose.runOnIdle { assertNull(kit.alice.shown?.show, "the show ended by the press") }
        kit.playOn("her press made where her passes landed: out of Main 1") {
            kit.state().stack.isEmpty() && kit.state().turn.step != TurnStep.PrecombatMain
        }
        assertTrue(kit.state().battlefield.any { kit.state().obj(it)?.token == true }, "the trigger resolved: its token")
        assertEquals(kit.me, kit.state().turn.active, "still her turn: to combat, not an End turn")
    }

    // TRN-119, TRN-070 (owner 2026-12-04): with Bob taken for Normal and only Normal assumptions, her passes land at Bob's wait:
    // the button already holds its "Assume resolves"
    @Test fun anAssumeWherePassesLandIsShown() {
        val kit = heraldsTriggerShown(AssumeResolves.Normal, bobNormal = true)
        val landing = assertNotNull(kit.alice.shown?.landing, "a landing foreseen")
        assertEquals(GameDevice.Offer.AssumeResolves, assertIs<GameDevice.Status.Waiting>(landing.status).offer)
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag("engine-wait-action").assert(hasContentDescription("Assume resolves"))
        captureShot("$SCREENSHOTS/engine/landing-assume.png",
            "Alice's Ember Herald trigger shows on her table; her phone will pass over it by itself and then wait for Bob, whom it takes for Normal, so her main button already holds the violet Assume resolves of that wait.")
    }

    // TRN-119, R1 (owner 2026-12-04, DE-1): where her phone can't tell in advance where its passes land, the button says Skip; a
    // tap skips there and presses nothing: the trigger resolves and she stands at her Main 1, her move
    @Test fun skipWhereTheLandingCantBeForeseen() {
        val kit = heraldsTriggerShown(AssumeResolves.Always, cap = 1)
        assertTrue(kit.alice.shown?.landingUnknown == true, "the landing can't be foreseen")
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag("main-button").assert(hasContentDescription(SKIP_LABEL))
        captureShot("$SCREENSHOTS/engine/landing-skip.png",
            "Alice's Ember Herald trigger shows on her table and her phone can't tell in advance where its own passes land (its foresight cut to one step for this picture, as past its limit), so her main button says Skip: a press skips there and presses nothing.")
        compose.onNodeWithTag("main-button").performClick()
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        kit.playOn("the trigger resolved, Alice at her Main 1") { kit.aliceMain() && kit.state().battlefield.any { kit.state().obj(it)?.token == true } }
        assertEquals(TurnStep.PrecombatMain, kit.state().turn.step, "Skip pressed nothing there")
    }

    // TRN-119, TRN-164, TRN-004, HIS-148 (owner 2026-12-04): Bob's Spark at her Cub shows on Alice's table; tapped out, her Quick
    // passes for her (Bob's phone assumed it) and the Spark resolves, then the game waits for Bob: the button's place says "Bob's move…" quietly, and nothing skips
    @Test fun theQuietStatusWhereNothingOfHersWaits() {
        val kit = EngineTableKit()
        val cub = kit.toReadyCub()
        kit.castCub()
        kit.alice.settings(PlaySettings(mode = ResponseMode.AutoSkip))
        kit.alice.showPlays(true)
        kit.scenario.confirmStops[kit.f.a] = false
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.bobCastsSpark { s -> TargetRef.Object(s.battlefield.first { (it as arcanum.engine.state.ObjectId.Card).card.value == cub }) }
        kit.playOn("Bob's Spark shown on Alice's table", rounds = 40) { kit.alice.shown?.show?.kind == GameDevice.PlayKind.Cast }
        // Her pass, assumed by Bob's phone (her Quick passes there), comes with his events: where it all lands, his main phase
        val ahead = kit.alice.shown?.let { it.landing ?: it.rest }
        assertEquals(GameDevice.Status.Waiting(GameDevice.Wait.TheirTurn), assertNotNull(ahead, "a point ahead").status)
        compose.mainClock.autoAdvance = false
        render(kit)
        compose.onNodeWithTag(QUIET_WAIT_TAG).assert(androidx.compose.ui.test.hasText("Bob's move…"))
        captureShot("$SCREENSHOTS/engine/landing-quiet.png",
            "Bob's Storm Spark at Alice's Ember Cub shows on her table; tapped out, her Quick passes for her and the Spark resolves, and then the game waits for Bob, so the main button's place quietly says Bob's move and nothing skips the show.")
    }
}
