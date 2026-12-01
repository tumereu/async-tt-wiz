package org.asyncttwiz.android

import arcanum.engine.Engine
import arcanum.engine.input.Input
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * TBL-125, TBL-150 (owner, 2026-12-01: playtest Q): a permanent the player sacrifices as a cost of their own action showed its
 * death's marker on the other player's table but not on their own: their action's board is shown at once (SYS-025), before its
 * event, and carried no death. That board now carries it (the death the table's step draws its marker from); the table draws the
 * marker on it since the ability's entry no longer takes its sacrificed source off the table (app-ui's CostDeathMarkerTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OwnSacrificeDeathMarkerTest {
    @After fun forget() { AutomatumBoards.reset(); EngineShownProbe.all = null }

    // TBL-125: Alice sacrifices her Ember Ghoul to its own ability ("Sacrifice this creature: You gain 1 life."): the board her
    // table shows for the action brings the Ghoul's death's marker
    @Test fun yourOwnSacrificeAsACostShowsItsDeathMarker() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.GHOUL, "Mountain")), { EarlyBoards }))
        kit.opening()
        val ghoul = kit.atw(kit.hand(Choices.GHOUL).first())
        assertTrue(kit.toolkit.cast.start(ghoul), "the Ghoul is cast: ${kit.toolkit.error}")
        kit.playOn("the Ghoul on the battlefield") { ghoul in kit.field(Choices.GHOUL).map(kit::atw) && kit.aliceMain() }
        val marked = ArrayList<String>()
        EngineShownProbe.all = { me, shown, _ ->
            if (me == kit.f.a) shown.transition?.changes.orEmpty().filter { it.key.kind == TableChangeKind.DIES }
                .forEach { marked += "${if (shown.ownActionShown) "early" else "later"} ${it.key.target}" }
        }
        val sacrifice = Engine.options(kit.state(), kit.me).filterIsInstance<Input.Activate>().single { kit.atw(it.source) == ghoul }
        assertTrue(kit.toolkit.cast.begin(ghoul, sacrifice), "the Ghoul is sacrificed: ${kit.toolkit.error}")
        kit.playOn("the Ghoul in the graveyard") { ghoul in kit.state().player(kit.me).graveyard.map(kit::atw) && kit.aliceMain() }
        assertTrue("early $ghoul" in marked, "the action's own board brings the Ghoul's death's marker: $marked")
    }

    /** Inline, as [EngineWorker.Direct], but an own action's early board shows at its performed point (SYS-025), as on a phone. */
    private object EarlyBoards : EngineWorker by EngineWorker.Direct {
        override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) {
            var told = false
            work { if (!told) { told = true; released() } }
            if (!told) released()
        }
    }
}
