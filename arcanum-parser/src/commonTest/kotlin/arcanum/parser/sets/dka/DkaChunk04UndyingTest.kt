package arcanum.parser.sets.dka

import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 04: creatures with undying (CR 702.93). */
class DkaChunk04UndyingTest {
    private val undying = "Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control " +
        "with a +1/+1 counter on it.)"

    // CR 603.6a, 400.3: a creature entering from its owner's graveyard, whoever controls it; CR 120.1, 608.2h: that creature deals the damage
    @Test
    fun fiendOfTheAshenPit() {
        val entered = Objects.EventObject(EventRole.After)
        card(
            name = "Fiend of the Ashen Pit",
            cost = "{5}{R}",
            type = "Creature — Devil",
            pt = "4/2",
            text = """
                $undying
                Whenever this creature or another creature enters from your graveyard, that creature deals damage equal to its power to any target.
            """,
        ) parsesTo abilities(
            Keyword.Undying,
            triggered(on(EventPattern.ZoneChange(and(or(ObjectFilter.Is(Objects.Self), and(another, creature)), ObjectFilter.OwnedBy(PlayerFilter.You)),
                from = Zone.Graveyard, to = Zone.Battlefield)),
                damage(power(entered), toAny, source = entered),
                targets = listOf(anyTarget)),
        )
    }

    // CR 614.1c, 603.6a
    @Test
    fun heraldOfTheStitcher() = card(
        name = "Herald of the Stitcher",
        cost = "{B}{B}{B}",
        type = "Creature — Zombie",
        pt = "3/2",
        text = """
            This creature enters tapped.
            When this creature enters, target opponent loses 2 life.
            $undying
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, loseLife(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
        Keyword.Undying,
    )

    @Test
    fun nightheathProwler() = card(
        name = "Nightheath Prowler", cost = "{4}{R}", type = "Creature — Vampire Rogue", pt = "4/1",
        text = undying,
    ) parsesTo abilities(Keyword.Undying)

    // CR 611.2c, 702.111b
    @Test
    fun cinderheartWolf() = card(
        name = "Cinderheart Wolf",
        cost = "{2}{R}",
        type = "Creature — Wolf",
        pt = "1/1",
        text = """
            Whenever this creature attacks, creatures you control gain menace until end of turn. (They can't be blocked except by two or more creatures.)
            $undying
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, gains(Objects.Each(creatureYouControl), Keyword.Menace)),
        Keyword.Undying,
    )

    // CR 601.2b, 118.8: a cost's graveyard is its payer's
    @Test
    fun tirelessStitchling() = card(
        name = "Tireless Stitchling",
        cost = "{3}{U}{U}",
        type = "Creature — Zombie",
        pt = "4/4",
        text = """
            As an additional cost to cast this spell, exile a creature card from your graveyard.
            $undying
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard))))),
        Keyword.Undying,
    )

    // CR 509.1b
    @Test
    fun eyelessGhoul() = card(
        name = "Eyeless Ghoul",
        cost = "{3}{B}",
        type = "Creature — Zombie Soldier",
        pt = "2/2",
        text = """
            This creature can't block.
            $undying
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        Keyword.Undying,
    )

    // CR 509.1b
    @Test
    fun galeboundGeist() = card(
        name = "Galebound Geist",
        cost = "{1}{U}{U}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = """
            Flying
            This creature can block only creatures with flying.
            $undying
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),
        Keyword.Undying,
    )

    @Test
    fun briarrootGeist() = card(
        name = "Briarroot Geist", cost = "{G}{G}", type = "Creature — Spirit", pt = "2/1",
        text = "Haste\n$undying",
    ) parsesTo abilities(Keyword.Haste, Keyword.Undying)

    @Test
    fun grudgeboundVampire() = card(
        name = "Grudgebound Vampire", cost = "{4}{B}{B}", type = "Creature — Vampire", pt = "3/2",
        text = "Flying\n$undying",
    ) parsesTo abilities(Keyword.Flying, Keyword.Undying)

    @Test
    fun ravenousVorapod() = card(
        name = "Ravenous Vorapod", cost = "{2}{G}{G}{G}", type = "Creature — Insect", pt = "5/4",
        text = "Vigilance, trample\n$undying",
    ) parsesTo abilities(Keyword.Vigilance, Keyword.Trample, Keyword.Undying)

    @Test
    fun springheathCub() = card(
        name = "Springheath Cub", cost = "{G}", type = "Creature — Wolf", pt = "1/1",
        text = undying,
    ) parsesTo abilities(Keyword.Undying)
}
