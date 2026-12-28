package arcanum.parser.sets.dtk

import arcanum.api.Comparison
import arcanum.api.CostChange
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 04: dash (CR 702.109), and what dash costs you pay. */
class DtkChunk04DashTest {
    private val dashText = "(You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)"
    private fun dash(cost: String): Keyword = Keyword.Dash(manaCost(cost))

    /** The spells a player casts for the alternative cost of [keyword]. */
    private fun castFor(keyword: KeywordKind, by: ObjectFilter): ObjectFilter = and(spellFilter, ObjectFilter.WasPaid(keyword, times = 1), by)

    // CR 118.9d, 601.2f: the reduction applies to a spell cast for its dash cost, whoever's card it is; 113.6: only from the battlefield
    @Test
    fun dashCostsYouPayCostLess() = card(
        name = "Orcish Warcaller",
        cost = "{3}{R}",
        type = "Creature — Orc Berserker",
        pt = "3/3",
        text = """
            Dash costs you pay cost {2} less (as long as this creature is on the battlefield).
            Dash {2}{R} $dashText
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(castFor(Keyword.Dash.Kind, you), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
        dash("{2}{R}"),
    )

    // CR 118.9d, 601.2f: the same wording about another keyword's cost, and another player's costs
    @Test
    fun flashbackCostsYouAndYourOpponentsPay() = card(
        name = "Catalyst Pebble",
        cost = "{2}",
        type = "Artifact",
        text = """
            Flashback costs you pay cost {2} less.
            Flashback costs your opponents pay cost {2} more.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(castFor(Keyword.Flashback.Kind, you), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
        static(Mechanic.CostChange(castFor(Keyword.Flashback.Kind, opponents), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 603.2, 603.6a: one trigger over either entering; "that creature" is the one that entered
    @Test
    fun thisOrAnotherCreatureEntersAndGetsBigger() = card(
        name = "Ambusher of the Pass",
        cost = "{2}{B}",
        type = "Creature — Orc Shaman",
        pt = "2/2",
        text = """
            Whenever this creature or another creature you control enters, that creature gets +2/+2 until end of turn.
            Dash {3}{B} $dashText
        """,
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))), pump(Objects.EventObject(EventRole.After), 2, 2)),
        dash("{3}{B}"),
    )

    // CR 604.3, 208.2: the power is a characteristic-defining ability's, the toughness is printed
    @Test
    fun powerIsTheNumberOfYourCreatures() = card(
        name = "Steppe Frontrunner",
        cost = "{2}{R}",
        type = "Creature — Human Berserker",
        pt = "*/3",
        text = """
            Trample
            Steppe Frontrunner's power is equal to the number of creatures you control.
            Dash {2}{R} $dashText
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.SetPowerToughness(count(creatureYouControl), null), characteristicDefining = true),
        dash("{2}{R}"),
    )

    // CR 702.109a
    @Test
    fun dashAlone() = card(
        name = "Clan Skirmisher",
        cost = "{1}{B}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Dash {2}{B} $dashText",
    ) parsesTo abilities(dash("{2}{B}"))

    // CR 702.109a: a dash cost below the mana cost
    @Test
    fun dashCheaperThanTheManaCost() = card(
        name = "Shrieking Brawler",
        cost = "{2}{R}",
        type = "Creature — Orc Berserker",
        pt = "2/3",
        text = "Dash {1}{R} $dashText",
    ) parsesTo abilities(dash("{1}{R}"))

    // CR 702.109a, 602.1
    @Test
    fun pumpAndDash() = card(
        name = "Stormheart Berserker",
        cost = "{R}",
        type = "Creature — Human Berserker",
        pt = "1/1",
        text = """
            {R}: This creature gets +1/+0 until end of turn.
            Dash {R} $dashText
        """,
    ) parsesTo abilities(
        activated(manaCost("{R}"), pump(Objects.Self, 1, 0)),
        dash("{R}"),
    )

    // CR 503.1a, 119.3
    @Test
    fun losesLifeEachUpkeep() = card(
        name = "Merciless Gang",
        cost = "{2}{B}",
        type = "Creature — Orc Berserker",
        pt = "5/3",
        text = """
            At the beginning of your upkeep, you lose 2 life.
            Dash {2}{B}{B} $dashText
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), loseLife(2)),
        dash("{2}{B}{B}"),
    )

    // CR 509.1b
    @Test
    fun flierThatCantBlock() = card(
        name = "Heedless Imp",
        cost = "{2}{B}",
        type = "Creature — Imp",
        pt = "2/2",
        text = """
            Flying
            This creature can't block.
            Dash {1}{B} $dashText
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        dash("{1}{B}"),
    )

    // CR 508.1d
    @Test
    fun attacksEachCombat() = card(
        name = "Hurtling Warbrute",
        cost = "{4}{R}",
        type = "Creature — Ogre Berserker",
        pt = "5/4",
        text = """
            This creature attacks each combat if able.
            Dash {3}{R} $dashText
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        dash("{3}{R}"),
    )

    // CR 509.1b: a restriction on which attackers it may block; 201.5c: the short name is this creature
    @Test
    fun cantBlockPowerfulCreatures() = card(
        name = "Vurgo Gongbreaker",
        cost = "{R}",
        type = "Legendary Creature — Orc Warrior",
        pt = "2/2",
        text = """
            Vurgo can't block creatures with power 2 or greater.
            Dash {1}{R} $dashText
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(and(creature, power(Comparison.AtLeast, 2)))),
        dash("{1}{R}"),
    )
}
