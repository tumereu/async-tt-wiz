package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 15: counters, entering tapped or with counters, sacrifices, searches, tapping and untapping. */
class DtkChunk15CountersSearchTapTest {
    /** "This creature enters with [amount] +1/+1 counters on it" (CR 614.1c) */
    private fun entersWithP1p1(amount: Value): Ability = static(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersWithCounters(p1p1, amount))))

    // CR 603.2c ("one or more"), 122.6
    @Test
    fun enduringWyrmlord() = card(
        name = "Enduring Wyrmlord",
        cost = "{4}{G}{W}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever one or more +1/+1 counters are put on another creature you control, you may put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.CountersPut(and(another, creature, you), p1p1)), oneOrMore = true),
            Step.May(listOf(counters(Objects.Self)), player = Players.You)),
    )

    // CR 603.2
    @Test
    fun sunsearRegent() = card(
        name = "Sunsear Regent",
        cost = "{3}{W}{W}",
        type = "Creature — Dragon",
        pt = "4/3",
        text = """
            Flying
            Whenever an opponent casts a spell, put a +1/+1 counter on this creature and you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), counters(Objects.Self), gainLife(1)),
    )

    // CR 614.1c, 614.12
    @Test
    fun avatarOfTheSteadfast() = card(
        name = "Avatar of the Steadfast",
        cost = "{G}{G}",
        type = "Creature — Avatar",
        pt = "3/2",
        text = """
            Reach, trample
            This creature enters with a +1/+1 counter on it for each other creature you control with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Trample,
        entersWithP1p1(count(and(another, creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1)))),
    )

    // CR 614.1c, 702.3
    @Test
    fun custodianOfTheHoard() = card(
        name = "Custodian of the Hoard",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "2/5",
        text = """
            Defender
            This creature enters tapped.
        """,
    ) parsesTo abilities(Keyword.Defender, entersTapped)

    // CR 614.1c, 118.3
    @Test
    fun saltRoadProvisioners() = card(
        name = "Salt Road Provisioners",
        cost = "{2}{G}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = """
            This creature enters with two +1/+1 counters on it.
            {2}{G}, Remove a +1/+1 counter from this creature: Put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        entersWithP1p1(n(2)),
        activated(cost(mana("{2}{G}"), CostPart.RemoveCounters(p1p1, n(1), CostObjects.Self)), counters(target("creature")),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.10a: the counters it had as it last existed on the battlefield
    @Test
    fun bearerOfTheScale() = card(
        name = "Bearer of the Scale",
        cost = "{G}",
        type = "Creature — Human Soldier",
        pt = "0/0",
        text = """
            This creature enters with a +1/+1 counter on it.
            When this creature dies, put X +1/+1 counters on target creature you control, where X is the number of +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        entersWithP1p1(n(1)),
        triggered(diesSelf,
            counters(target("creature"), Value.Of(NumericProperty.Counters(p1p1), Objects.EventObject(EventRole.Before), Combine.Single)),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 701.21a
    @Test
    fun mercilessDeathfang() = card(
        name = "Merciless Deathfang",
        cost = "{4}{U}{B}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever you sacrifice a creature, target opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Sacrifice(creatureYouControl)),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent)),
    )

    // CR 701.23a
    @Test
    fun sorrinsTriumph() = card(
        name = "Sorrin's Triumph",
        cost = "{2}{R}",
        type = "Instant",
        text = "Search your library for a Dragon creature card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(and(sub("Dragon"), creature), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 701.26a
    @Test
    fun dromanaDunecaster() = card(
        name = "Dromana Dunecaster",
        cost = "{W}",
        type = "Creature — Human Wizard",
        pt = "0/2",
        text = "{1}{W}, {T}: Tap target creature without flying.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, not(kw(Keyword.Flying.kind)))))),
    )

    // CR 611.2b, 601.2f
    @Test
    fun coldpeakRegent() = card(
        name = "Coldpeak Regent",
        cost = "{3}{U}{U}",
        type = "Creature — Dragon",
        pt = "4/3",
        text = """
            Flying
            When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's untap step for as long as you control this creature.
            Spells your opponents cast that target this creature cost {2} more to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("creature", creatureOpponentControls))),
        static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Self)),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 702.16a
    @Test
    fun pristineCloudwing() = card(
        name = "Pristine Cloudwing",
        cost = "{4}{W}{U}",
        type = "Creature — Dragon",
        pt = "6/4",
        text = """
            Flying
            Whenever you cast a noncreature spell, untap this creature. It gains protection from the color of your choice until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell),
            untapIt(Objects.Self),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(Objects.Self, Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color"))))),
    )
}
