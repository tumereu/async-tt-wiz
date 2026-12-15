package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import arcanum.parser.sets.fdn.addEither
import kotlin.test.Test

/** Chunk 6: replacements: gain-life lands, a creature that enters tapped, +1/+1 counters put one higher, extra draws doubled, enters with X counters. */
class M21Chunk06ReplacementTest {
    // CR 614.1c (enters tapped), 603.6a, 119.1, 605.1a
    @Test
    fun gainLands() {
        listOf("B" to "R", "G" to "W", "U" to "B", "B" to "G", "R" to "G", "W" to "B", "U" to "R", "G" to "U", "W" to "U", "R" to "W").forEachIndexed { i, (a, b) ->
            card(name = "Gainland Number $i", cost = null, type = "Land",
                text = """
                    This land enters tapped.
                    When this land enters, you gain 1 life.
                    {T}: Add {$a} or {$b}.
                """) parsesTo abilities(
                entersTapped,
                triggered(entersSelf, gainLife(1)),
                addEither(a, b),
            )
        }
    }

    // CR 614.1c
    @Test
    fun entersTappedCreature() = card(name = "Idle Golem", cost = "{4}", type = "Artifact Creature — Golem", pt = "4/3",
        text = "This creature enters tapped.") parsesTo abilities(entersTapped)

    // CR 614.1a, 122.1 (one more counter), 700.4 (dies), 119.1, 603.10a (its power as it died)
    @Test
    fun conclaveMentor() = card(name = "Grove Mentor", cost = "{G}{W}", type = "Creature — Centaur Cleric", pt = "2/2",
        text = """
            If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on that creature instead.
            When this creature dies, you gain life equal to its power.
        """) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CountersPut(creatureYouControl, p1p1), modify = listOf(Modification.AddAmount(n(1))))),
        triggered(diesSelf, doing(Effect.GainLife(Players.You, power(Objects.Self)))),
    )

    // CR 614.11: draws replaced except the first of each draw step
    @Test
    fun ageOfInsight() = card(name = "Insight of Ages", cost = "{2}{U}{U}", type = "Legendary Enchantment",
        text = "If you would draw a card except the first one you draw in each of your draw steps, draw two cards instead.") parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You, exceptFirstIn = TurnStep.Draw), instead = Instructions(steps = listOf(draw(2))))),
    )

    // CR 614.1c (enters with X counters), 122.6, 603.2 (one or more counters put on another non-Hydra creature)
    @Test
    fun wildwoodScourge() = card(name = "Thornbrake Hydra", cost = "{X}{G}", type = "Creature — Hydra", pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            Whenever one or more +1/+1 counters are put on another non-Hydra creature you control, put a +1/+1 counter on this creature.
        """) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(Objects.Self))))), affects = Affected.Objects(Objects.Self)),
        triggered(Trigger.On(listOf(EventPattern.CountersPut(and(another, not(sub("Hydra")), creature, you), p1p1)), oneOrMore = true), counters(Objects.Self, 1)),
    )
}
