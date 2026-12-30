package arcanum.parser.sets.bng

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 03: tribute (CR 702.104a) and "When this creature enters, if tribute wasn't paid, ..." (CR 702.104b, 603.4). */
class BngChunk03TributeTest {
    private val entered = Objects.EventObject(EventRole.After)

    // CR 611.2a (no duration: for as long as it stays), 113.2c (a granted triggered ability), 603.10a, 400.7 (the card it became goes to the hand)
    @Test
    fun emberWreathedRoc() = card(
        name = "Ember-Wreathed Roc",
        cost = "{2}{R}{R}",
        type = "Creature — Phoenix",
        pt = "3/3",
        text = """
            Flying
            ${tributeLine(2)}
            When this creature enters, if tribute wasn't paid, it gains haste and "When this creature dies, return it to its owner's hand."
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Tribute(2),
        tributeNotPaid(doing(Effect.ApplyMechanics(
            listOf(has(Keyword.Haste, triggered(diesSelf, move(entered, Zone.Hand)))), Affected.Objects(entered), Duration.Indefinitely))),
    )

    // CR 701.14a, 603.5 (chosen as it resolves); any other creature, its controller's own too
    @Test
    fun tallgrassRavager() = card(
        name = "Tallgrass Ravager",
        cost = "{4}{G}{G}",
        type = "Creature — Hydra",
        pt = "6/6",
        text = """
            ${tributeLine(6)}
            When this creature enters, if tribute wasn't paid, you may have this creature fight another target creature. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        Keyword.Tribute(6),
        tributeNotPaid(Step.May(listOf(doing(Effect.Fight(Objects.Self, target("creature")))), Players.You),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 611.2a, 702.104b
    @Test
    fun zealotOfTheWildHunt() = card(
        name = "Zealot of the Wild Hunt",
        cost = "{1}{R}{G}",
        type = "Creature — Centaur Warrior",
        pt = "3/3",
        text = """
            Trample
            ${tributeLine(1)}
            When this creature enters, if tribute wasn't paid, it gets +1/+1 and gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Tribute(1),
        tributeNotPaid(pump(entered, 1, 1, has(Keyword.Haste))),
    )

    // CR 115.1, 701.8a
    @Test
    fun boulderhideWrecker() = card(
        name = "Boulderhide Wrecker",
        cost = "{3}{G}{G}",
        type = "Creature — Beast",
        pt = "3/3",
        text = """
            ${tributeLine(3)}
            When this creature enters, if tribute wasn't paid, destroy target noncreature permanent.
        """,
    ) parsesTo abilities(
        Keyword.Tribute(3),
        tributeNotPaid(destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter)))),
    )

    // CR 608.2g (cast while the ability resolves), 118.9 (without paying)
    @Test
    fun seerOfCrackedBones() = card(
        name = "Seer of Cracked Bones",
        cost = "{2}{R}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "3/1",
        text = """
            Haste
            ${tributeLine(2)}
            When this creature enters, if tribute wasn't paid, you may cast an instant or sorcery spell from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        Keyword.Tribute(2),
        tributeNotPaid(doing(Effect.Cast(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true,
            caster = Players.You, resultingSpell = or(instant, sorcery), upTo = 1))),
    )

    // CR 111.4
    @Test
    fun dovewingArchon() = card(
        name = "Dovewing Archon",
        cost = "{3}{W}{W}",
        type = "Creature — Archon",
        pt = "3/3",
        text = """
            Flying
            ${tributeLine(2)}
            When this creature enters, if tribute wasn't paid, create two 1/1 white Bird creature tokens with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Tribute(2),
        tributeNotPaid(create(creatureToken("Bird", listOf(Color.White), 1, 1, listOf(Keyword.Flying)), n(2))),
    )

    // CR 120.1: each opponent, not only the one chosen for tribute
    @Test
    fun canyonStriderGiant() = card(
        name = "Canyon Strider Giant",
        cost = "{4}{R}",
        type = "Creature — Giant",
        pt = "3/3",
        text = """
            ${tributeLine(2)}
            When this creature enters, if tribute wasn't paid, this creature deals 5 damage to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Tribute(2),
        tributeNotPaid(damage(5, eachOpponent)),
    )

    // CR 701.21a, 608.2d: the target opponent chooses among the creatures they control
    @Test
    fun talonShriekHarpy() = card(
        name = "Talon-Shriek Harpy",
        cost = "{3}{B}{B}",
        type = "Creature — Harpy",
        pt = "2/2",
        text = """
            Flying
            ${tributeLine(2)}
            When this creature enters, if tribute wasn't paid, target opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Tribute(2),
        tributeNotPaid(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)), bind = "sacrificed",
                chooser = Players.Target("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent)),
    )

    // CR 611.2a (no duration), 613.1b
    @Test
    fun sirenOfTheJaggedReef() = card(
        name = "Siren of the Jagged Reef",
        cost = "{3}{U}{U}",
        type = "Creature — Siren",
        pt = "1/1",
        text = """
            Flying
            ${tributeLine(3)}
            When this creature enters, if tribute wasn't paid, gain control of target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Tribute(3),
        tributeNotPaid(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 119.3
    @Test
    fun viperOfTheGildedThicket() = card(
        name = "Viper of the Gilded Thicket",
        cost = "{4}{G}",
        type = "Creature — Snake",
        pt = "4/4",
        text = """
            ${tributeLine(3)}
            When this creature enters, if tribute wasn't paid, you gain 4 life.
        """,
    ) parsesTo abilities(
        Keyword.Tribute(3),
        tributeNotPaid(gainLife(4)),
    )

    // CR 702.10b, 514.2
    @Test
    fun stormfistCyclops() = card(
        name = "Stormfist Cyclops",
        cost = "{4}{R}{R}",
        type = "Creature — Cyclops",
        pt = "5/5",
        text = """
            Trample
            ${tributeLine(3)}
            When this creature enters, if tribute wasn't paid, it gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Tribute(3),
        tributeNotPaid(gains(entered, Keyword.Haste)),
    )
}
