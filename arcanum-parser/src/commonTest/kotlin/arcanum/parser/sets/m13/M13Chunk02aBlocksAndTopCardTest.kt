package arcanum.parser.sets.m13

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2013 chunk 02, first part: attack and block requirements, who chooses the blocks, the top card of a library, islandwalk and mill. Stormtide
 * Leviathan and Jace, Memory Adept are read and played in M15's chunk 04a and M14's chunk 02.
 */
class M13Chunk02aBlocksAndTopCardTest {
    private val topCard = Objects.LibraryCards(Players.You, n(1), fromTop = true)
    private val mustBlock = Mechanic.MustBlock(ObjectFilter.Any)

    // CR 702.14a, 702.14c, 508.1c: Islands of any player
    @Test
    fun harborCoilfin() = card(
        name = "Harbor Coilfin",
        cost = "{4}{U}{U}",
        type = "Creature — Serpent",
        pt = "5/5",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            This creature can't attack unless there are five or more Islands on the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Landwalk(sub("Island"), "Islandwalk"),
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(sub("Island"), atLeast = 5))),
    )

    // CR 107.3a, 602.2b: X is announced as it is activated
    @Test
    fun hourglassOfMadness() = card(
        name = "Hourglass of Madness",
        cost = "{3}",
        type = "Artifact",
        text = "{X}, {T}: Target player mills X cards.",
    ) parsesTo abilities(
        Ability.Activated(cost(mana("{X}"), tap), Instructions(targets = listOf(targetPlayer),
            steps = listOf(doing(Effect.Mill(Players.Target("player"), Value.Announced("X")))), announced = listOf("X")), rules = anyTime),
    )

    // CR 401.5, 611.3a, 105.2: one static ability on it and the others
    @Test
    fun nightmoorPatriarch() = card(
        name = "Nightmoor Patriarch",
        cost = "{1}{B}{B}{B}",
        type = "Creature — Vampire",
        pt = "3/3",
        text = """
            Play with the top card of your library revealed.
            As long as the top card of your library is black, this creature and other Vampire creatures you control get +2/+1 and have flying.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(topCard, reveal = true)),
        static(pt(2, 1), has(Keyword.Flying),
            affects = Objects.Union(listOf(Objects.Self, Objects.Each(and(another, sub("Vampire"), creature, you)))),
            condition = Condition.ObjectMatches(topCard, ObjectFilter.OfColor(Color.Black))),
    )

    // CR 611.3a: a card type instead of a colour
    @Test
    fun marshRunnelGuide() = card(
        name = "Marsh Runnel Guide",
        cost = "{1}{G}{U}",
        type = "Creature — Elf Druid",
        pt = "2/2",
        text = "As long as the top card of your library is a creature card, this creature gets +3/+3.",
    ) parsesTo abilities(
        static(pt(3, 3), condition = Condition.ObjectMatches(topCard, creature)),
    )

    // CR 508.1d, 509.1c
    @Test
    fun courtroomInstigator() = card(
        name = "Courtroom Instigator",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = """
            {T}: Target creature attacks this turn if able.
            {T}: Target creature blocks this turn if able.
        """,
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.MustAttack()), targets = listOf(slot("creature", creature))),
        activated(cost(tap), untilEndOfTurn(target("creature"), mustBlock), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 509.1c
    @Test
    fun rampantHourOfTeeth() = card(
        name = "Rampant Hour of Teeth",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = "Creatures you control get +3/+3 until end of turn. Each creature your opponents control blocks this turn if able.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 3, 3), untilEndOfTurn(Objects.Each(creatureOpponentControls), mustBlock)),
    )

    /** Every player's blocks, chosen by you, for [duration]; nothing is made to block (CR 509.1a, 802.4). */
    private fun youChooseTheBlocks(duration: Duration): Step =
        doing(Effect.ApplyMechanics(listOf(Mechanic.YouChooseTheirBlocks), Affected.Players(Players.Each(PlayerFilter.Any)), duration))

    // CR 508.1a, 508.3a, 509.1a, 511.2
    @Test
    fun marenFieldTactician() = card(
        name = "Maren, Field Tactician",
        cost = "{2}{W}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "3/4",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Whenever Maren and at least three other creatures attack, you choose which creatures block this combat and how those creatures block.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(Trigger.On(EventPattern.Attack(ObjectFilter.Is(Objects.Self), withOthers = 3)), youChooseTheBlocks(Duration.EndOfCombat)),
    )

    // CR 509.1a: the same for every combat of the turn
    @Test
    fun drillYardOrders() = card(
        name = "Drill Yard Orders",
        cost = "{2}{W}",
        type = "Instant",
        text = "You choose which creatures block this turn and how those creatures block.",
    ) parsesTo abilities(
        spell(youChooseTheBlocks(Duration.EndOfTurn)),
    )
}
