package arcanum.parser.sets.kld

import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 07: Vehicles with crew (CR 301.7, 702.122) and what else they do: attack, block and enters triggers, a mana ability, evasion. */
class KldChunk07CrewTest {
    // CR 702.111b, 702.122a
    @Test
    fun vashtiNightExpress() = card(
        name = "Vashti Night Express",
        cost = "{5}",
        type = "Artifact — Vehicle",
        pt = "8/6",
        text = """
            Menace
            Crew 4 (Tap any number of creatures you control with total power 4 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Crew(4),
    )

    // CR 508.3a, 115.4
    @Test
    fun ramshotCharger() = card(
        name = "Ramshot Charger",
        cost = "{5}",
        type = "Artifact — Vehicle",
        pt = "6/6",
        text = """
            Whenever this Vehicle attacks, it deals 1 damage to any target.
            Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, damage(1, toAny), targets = listOf(anyTarget)),
        Keyword.Crew(3),
    )

    // CR 603.6a: it needn't be a creature
    @Test
    fun spiceQuarterBarge() = card(
        name = "Spice Quarter Barge",
        cost = "{4}",
        type = "Artifact — Vehicle",
        pt = "5/5",
        text = """
            When this Vehicle enters, draw a card.
            Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        Keyword.Crew(3),
    )

    // CR 605.1a: a mana ability
    @Test
    fun seedkeepersCaravan() = card(
        name = "Seedkeeper's Caravan",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "5/5",
        text = """
            {T}: Add one mana of any color.
            Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
        Keyword.Crew(3),
    )

    // CR 509.1b
    @Test
    fun wreckyardStomper() = card(
        name = "Wreckyard Stomper",
        cost = "{6}",
        type = "Artifact — Vehicle",
        pt = "10/7",
        text = """
            This Vehicle can't be blocked by creatures with power 2 or less.
            Crew 5 (Tap any number of creatures you control with total power 5 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        Keyword.Crew(5),
    )

    // CR 205.1b: it keeps its other types
    @Test
    fun spokefireCruiser() = card(
        name = "Spokefire Cruiser",
        cost = "{4}",
        type = "Artifact — Vehicle",
        pt = "5/3",
        text = """
            Trample, haste
            When this Vehicle enters, it becomes an artifact creature until end of turn.
            Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(entersSelf, untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)))),
        Keyword.Crew(2),
    )

    // CR 702.122a
    @Test
    fun canyonchaseDragster() = card(
        name = "Canyonchase Dragster",
        cost = "{4}",
        type = "Artifact — Vehicle",
        pt = "6/1",
        text = """
            Trample, haste
            Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        Keyword.Crew(1),
    )

    // CR 508.3a, 611.2a
    @Test
    fun outlawFreighter() = card(
        name = "Outlaw Freighter",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "4/3",
        text = """
            Whenever this Vehicle attacks, it gets +1/+1 and gains trample until end of turn.
            Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, pump(Objects.Self, 1, 1, has(Keyword.Trample))),
        Keyword.Crew(2),
    )

    // CR 702.122a
    @Test
    fun breezeSkiff() = card(
        name = "Breeze Skiff",
        cost = "{2}",
        type = "Artifact — Vehicle",
        pt = "2/3",
        text = """
            Flying
            Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Crew(1),
    )

    // CR 603.2: one ability with two events; CR 201.5: the first part of a legendary name is the object itself
    @Test
    fun cloudregentGuildFlagship() = card(
        name = "Cloudregent, Guild Flagship",
        cost = "{5}",
        type = "Legendary Artifact — Vehicle",
        pt = "6/5",
        text = """
            Flying
            Whenever Cloudregent enters or attacks, it deals 3 damage to target creature or planeswalker an opponent controls.
            Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersOrAttacksSelf, damage(3, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)))),
        Keyword.Crew(3),
    )

    // CR 603.2, 608.2c: one ability with two events; the discard only if a card was drawn
    @Test
    fun contrabandistsRotor() = card(
        name = "Contrabandist's Rotor",
        cost = "{2}",
        type = "Artifact — Vehicle",
        pt = "3/3",
        text = """
            Flying
            Whenever this Vehicle attacks or blocks, you may draw a card. If you do, discard a card.
            Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            Trigger.On(listOf(EventPattern.Attack(isSelf), EventPattern.Block(isSelf, attacker = ObjectFilter.Any))),
            Step.Pay(steps = listOf(draw(1)), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), discard(1)),
        ),
        Keyword.Crew(1),
    )
}
