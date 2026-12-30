package arcanum.parser.sets.m14

import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 05: the Slivers, and artifacts, that give your permanents an ability. */
class M14Chunk05GainAbilitiesTest {
    private val slivers = Objects.Each(and(sub("Sliver"), creatureYouControl))

    // CR 613.1f, 702.10b-c: every Sliver you control, this one included
    @Test
    fun racingSliver() = card(
        name = "Racing Sliver",
        cost = "{2}{R}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control have haste. (They can attack and {T} as soon as they come under your control.)",
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = slivers),
    )

    // CR 613.1f, 702.4b
    @Test
    fun scythelimbSliver() = card(
        name = "Scythelimb Sliver",
        cost = "{3}{W}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control have double strike. (They deal both first-strike and regular combat damage.)",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), affects = slivers),
    )

    // CR 613.1f, 702.12b: every artifact you control, creature or not, this one included
    @Test
    fun unbreakingFoundry() = card(
        name = "Unbreaking Foundry",
        cost = "{9}",
        type = "Artifact",
        text = "Artifacts you control have indestructible. (Effects that say \"destroy\" don't destroy them. Artifact creatures with indestructible can't be destroyed by damage.)",
    ) parsesTo abilities(
        static(has(Keyword.Indestructible), affects = Objects.Each(and(artifact, you))),
    )

    // CR 613.1f, 702.9b
    @Test
    fun galesailSliver() = card(
        name = "Galesail Sliver",
        cost = "{U}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Sliver creatures you control have flying.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), affects = slivers),
    )

    // CR 613.1f, 702.19b
    @Test
    fun tremorhideSliver() = card(
        name = "Tremorhide Sliver",
        cost = "{6}{G}",
        type = "Creature — Sliver",
        pt = "5/5",
        text = "Sliver creatures you control have trample. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        static(has(Keyword.Trample), affects = slivers),
    )

    // CR 613.1f, 113.1, 605.1a: each Sliver has the mana ability itself
    @Test
    fun manaveinSliver() = card(
        name = "Manavein Sliver",
        cost = "{1}{G}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Sliver creatures you control have \"{T}: Add one mana of any color.\"",
    ) parsesTo abilities(
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))), affects = slivers),
    )

    // CR 613.1f, 702.20b
    @Test
    fun sentrySliver() = card(
        name = "Sentry Sliver",
        cost = "{1}{W}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control have vigilance. (Attacking doesn't cause them to tap.)",
    ) parsesTo abilities(
        static(has(Keyword.Vigilance), affects = slivers),
    )

    // CR 613.1f, 702.7b
    @Test
    fun quickstabSliver() = card(
        name = "Quickstab Sliver",
        cost = "{R}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Sliver creatures you control have first strike. (They deal combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), affects = slivers),
    )

    // CR 613.1f, 702.15b
    @Test
    fun siphoningSliver() = card(
        name = "Siphoning Sliver",
        cost = "{2}{B}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control have lifelink. (Damage dealt by a Sliver creature you control also causes you to gain that much life.)",
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), affects = slivers),
    )

    // CR 613.1f, 603.1, 508.3a: "this creature" is the Sliver that has the ability, and it deals the damage
    @Test
    fun barbcasterSliver() = card(
        name = "Barbcaster Sliver",
        cost = "{4}{R}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control have \"Whenever this creature attacks, it deals 1 damage to any target.\"",
    ) parsesTo abilities(
        static(has(triggered(attacksSelf, damage(1, toAny), targets = listOf(anyTarget))), affects = slivers),
    )
}
