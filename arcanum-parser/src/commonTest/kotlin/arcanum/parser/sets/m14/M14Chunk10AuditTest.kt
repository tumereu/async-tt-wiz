package arcanum.parser.sets.m14

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 10: repeats the audit doubted. */
class M14Chunk10AuditTest {
    /** Audit (unsure) of the colours to choose from, a false alarm: a [ManaKind.Choose] that lists no colours is any of the five. */
    // CR 106.1b, 702.12b
    @Test
    fun nightsteelIngot() = card(
        name = "Nightsteel Ingot",
        cost = "{3}",
        type = "Artifact",
        text = """
            Indestructible (Effects that say "destroy" don't destroy this artifact.)
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )

    /** Audit (unsure) of whose untap step, a false alarm: each creature waits for its own controller's (played in the engine's test). */
    // CR 502.3, 611.2c
    @Test
    fun rimeBreath() = card(
        name = "Rime Breath",
        cost = "{2}{U}",
        type = "Instant",
        text = "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.",
    ) parsesTo abilities(
        spell(tapIt(target("creatures")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creatures"))))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )
}
