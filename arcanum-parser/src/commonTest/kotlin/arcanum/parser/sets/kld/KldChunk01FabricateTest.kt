package arcanum.parser.sets.kld

import arcanum.api.Comparison
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 01: fabricate (CR 702.123) beside the other abilities of its cards. */
class KldChunk01FabricateTest {
    private val selfPower = power(Objects.Self)

    // CR 702.123a (fabricate 2); CR 508.3a, 608.2d (the choice as it resolves), 608.2h (X is this creature's power then), 611.2c (the
    // creatures attacking then, any player's)
    @Test
    fun bladegroveTender() = card(
        name = "Bladegrove Tender",
        cost = "{3}{G}{G}",
        type = "Creature — Elf Artificer",
        pt = "1/1",
        text = """
            Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)
            Whenever this creature attacks, you may have other attacking creatures get +X/+X until end of turn, where X is this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Fabricate(2),
        triggered(attacksSelf, Step.May(listOf(
            untilEndOfTurn(Objects.Each(and(another, attacking, creature)), Mechanic.ModifyPowerToughness(selfPower, selfPower))), Players.You)),
    )

    // CR 702.123a (fabricate 3); CR 603.6c, 603.10a (an artifact leaving the battlefield, this creature too), 113.7a (this creature's power,
    // as it last existed if it has left)
    @Test
    fun puppetwireMaestro() = card(
        name = "Puppetwire Maestro",
        cost = "{4}{B}{B}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = """
            Fabricate 3 (When this creature enters, put three +1/+1 counters on it or create three 1/1 colorless Servo artifact creature tokens.)
            Whenever an artifact you control is put into a graveyard from the battlefield, target opponent loses life equal to this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Fabricate(3),
        triggered(dies(and(artifact, you)), doing(Effect.LoseLife(Players.Target("opponent"), selfPower)), targets = listOf(targetOpponent)),
    )

    // CR 702.123a: on an artifact creature
    @Test
    fun gearbrightColossus() = card(
        name = "Gearbright Colossus",
        cost = "{7}",
        type = "Artifact Creature — Construct",
        pt = "5/7",
        text = "Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)",
    ) parsesTo abilities(
        Keyword.Fabricate(1),
    )

    // CR 702.123a
    @Test
    fun strivingAethershade() = card(
        name = "Striving Aethershade",
        cost = "{4}{B}",
        type = "Creature — Aetherborn Artificer",
        pt = "4/3",
        text = "Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)",
    ) parsesTo abilities(
        Keyword.Fabricate(1),
    )

    // CR 702.9a, 702.20a, 702.15a (one line of three keywords); CR 702.123a; CR 613.4c (other creatures you control, Servos too)
    @Test
    fun seraphOfContrivance() = card(
        name = "Seraph of Contrivance",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "2/1",
        text = """
            Flying, vigilance, lifelink
            Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)
            Other creatures you control get +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        Keyword.Lifelink,
        Keyword.Fabricate(2),
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 509.1b (judged by the blockers' power as blocks are declared); CR 702.123a
    @Test
    fun gracefulBladewrights() = card(
        name = "Graceful Bladewrights",
        cost = "{4}{G}{G}",
        type = "Creature — Elf Artificer",
        pt = "3/4",
        text = """
            This creature can't be blocked by creatures with power 2 or less.
            Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        Keyword.Fabricate(2),
    )

    // CR 702.123a
    @Test
    fun sparkcuffTinkerer() = card(
        name = "Sparkcuff Tinkerer",
        cost = "{2}{W}",
        type = "Creature — Dwarf Artificer",
        pt = "2/2",
        text = "Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)",
    ) parsesTo abilities(
        Keyword.Fabricate(1),
    )

    // CR 702.17a; CR 702.123a
    @Test
    fun treetopWirewright() = card(
        name = "Treetop Wirewright",
        cost = "{2}{G}",
        type = "Creature — Elf Artificer",
        pt = "0/3",
        text = """
            Reach (This creature can block creatures with flying.)
            Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Fabricate(1),
    )

    // CR 702.10a; CR 702.123a
    @Test
    fun brassCircuitCharger() = card(
        name = "Brass Circuit Charger",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        pt = "2/2",
        text = """
            Haste
            Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        Keyword.Fabricate(1),
    )

    // CR 702.111a; CR 702.123a
    @Test
    fun ironknuckleCrew() = card(
        name = "Ironknuckle Crew",
        cost = "{3}{B}",
        type = "Creature — Human Artificer",
        pt = "3/1",
        text = """
            Menace
            Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Fabricate(1),
    )

    // CR 702.19a; CR 702.123a
    @Test
    fun vineboundTrailrider() = card(
        name = "Vinebound Trailrider",
        cost = "{2}{G}{G}",
        type = "Creature — Elf Artificer",
        pt = "3/3",
        text = """
            Trample
            Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Fabricate(1),
    )

    // CR 702.9a; CR 702.123a
    @Test
    fun rotorwingAviator() = card(
        name = "Rotorwing Aviator",
        cost = "{3}{W}",
        type = "Creature — Human Artificer",
        pt = "2/1",
        text = """
            Flying
            Fabricate 1 (When this creature enters, put a +1/+1 counter on it or create a 1/1 colorless Servo artifact creature token.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Fabricate(1),
    )

    // CR 702.123a (two counters or two Servos)
    @Test
    fun farsightedRetrofitter() = card(
        name = "Farsighted Retrofitter",
        cost = "{2}{W}{W}",
        type = "Creature — Dwarf Artificer",
        pt = "2/1",
        text = "Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)",
    ) parsesTo abilities(
        Keyword.Fabricate(2),
    )

    // CR 702.123a (two counters or two Servos)
    @Test
    fun armamentHobbyist() = card(
        name = "Armament Hobbyist",
        cost = "{2}{B}",
        type = "Creature — Aetherborn Artificer",
        pt = "0/1",
        text = "Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)",
    ) parsesTo abilities(
        Keyword.Fabricate(2),
    )
}
