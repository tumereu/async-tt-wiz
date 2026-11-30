package arcanum.parser.sets.afr

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AFR fixes: general parser fixes found during the set's chunks. */
class AfrFixesTest {
    private fun doesntUntap(objects: Objects) = doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(objects),
        Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(objects))))

    // CR 701.26a (tap), 115.6 (up to two), 502.3, 611.2: each creature doesn't untap during its own controller's next untap step (the engine
    // gives each its own duration); 701.22a (scry)
    @Test
    fun suddenSquall() = card(
        name = "Sudden Squall",
        cost = "{3}{U}",
        type = "Instant",
        text = "Tap up to two target creatures. Those creatures don't untap during their controllers' next untap steps. Scry 1.",
    ) parsesTo abilities(
        spell(tapIt(target("creatures")), doesntUntap(target("creatures")), scry(1),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 603.4 (intervening if), 608.2c ("those creatures" are the creatures told to tap, found once), 502.3, 611.2 (each through its own
    // controller's next untap step)
    @Test
    fun breachingKraken() = card(
        name = "Breaching Kraken",
        cost = "{7}{U}{U}",
        type = "Creature — Kraken",
        pt = "9/9",
        text = "When this creature enters, if you cast it from your hand, tap all nonblue creatures. Those creatures don't untap during their controllers' next untap steps.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Bind(Objects.Each(and(not(ObjectFilter.OfColor(ColorRef.Literal(Color.Blue))), creature)), "tapped"),
            tapIt(Objects.Bound("tapped")), doesntUntap(Objects.Bound("tapped")),
            interveningIf = Condition.CastFrom(Zone.Hand, Objects.Self)),
    )
}
