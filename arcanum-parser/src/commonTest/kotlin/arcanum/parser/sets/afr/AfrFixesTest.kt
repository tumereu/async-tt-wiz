package arcanum.parser.sets.afr

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.CopyException
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.PlayerFilter
import arcanum.api.Supertype
import arcanum.api.TokenSpec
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
            interveningIf = Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You)),
    )

    // CR 706.3a, b (the results table is part of the ability), 706.3c ("You may roll again": the same die again, and the table again;
    // the target is chosen once), 707.9b (not legendary, with the quoted ability), 508.4 (tapped and attacking), 511.2 (at end of combat),
    // 111.2 ("one of those tokens" is the same token)
    @Test
    fun delvaraChaosMage() = card(
        name = "Delvara, Chaos Mage",
        cost = "{3}{R}",
        type = "Legendary Creature — Elf Shaman",
        pt = "3/2",
        text = """
            Whenever Delvara attacks, choose target creature you control, then roll a d20.
            1—14 | Create a tapped and attacking token that's a copy of that creature, except it's not legendary and it has "At end of combat, exile this token."
            15—20 | Create one of those tokens. You may roll again.
        """,
    ) parsesTo abilities(run {
        val exileAtEndOfCombat = triggered(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), move(Objects.Self, Zone.Exile))
        val copy = doing(Effect.CreateToken(TokenSpec.CopyOf(target("creature"), listOf(
            CopyException.Types(removeSupertypes = listOf(Supertype.Legendary)), CopyException.AddAbilities(listOf(exileAtEndOfCombat)))),
            n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen))
        val again = Step.Choose(Choice.Option(listOf("roll again", "stop")), bind = "roll again", chooser = Players.You)
        triggered(attacksSelf,
            Step.RepeatWhile(listOf(roll, results(1, 14, copy), results(15, 20, copy, again)),
                Condition.And(listOf(Condition.And(listOf(rolled(Comparison.AtLeast, 15), rolled(Comparison.AtMost, 20))),
                    Condition.Chose("roll again", "roll again")))),
            targets = listOf(slot("creature", and(creature, you))))
    })
}
