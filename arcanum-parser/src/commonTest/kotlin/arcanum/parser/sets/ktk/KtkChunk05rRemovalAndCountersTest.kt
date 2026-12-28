package arcanum.parser.sets.ktk

import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 05r: X counters as a cost, the rest destroyed, X damage to a spell's controller, what is attached destroyed too, counters on three
 * targets, counters and an untap, a graveyard exiled as a creature dies. */
class KtkChunk05rRemovalAndCountersTest {
    private val x = Value.Announced("X")
    private val minusX = Value.Times(x, -1)

    // CR 107.3a, 602.2b: X is announced (0 is fine: "X", not "one or more"); CR 118.3: spread among the creatures as the payer chooses
    @Test
    fun tollOfTheForebears() = card(
        name = "Toll of the Forebears",
        cost = "{B}",
        type = "Enchantment",
        text = "{B}, Remove X +1/+1 counters from among creatures you control: Target creature gets -X/-X until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{B}"), CostPart.RemoveCounters(p1p1, x, CostObjects.Choose(creatureYouControl, count = null), distributed = true)),
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(minusX, minusX)),
            targets = listOf(slot("creature", creature)))
            .let { it.copy(instructions = it.instructions.copy(announced = listOf("X"))) },
    )

    // CR 115.10, 608.2d: chosen as it resolves, not targeted; none may be chosen
    @Test
    fun lastDuneStanding() = card(
        name = "Last Dune Standing",
        cost = "{4}{W}{B}{G}",
        type = "Sorcery",
        text = "Choose up to one creature. Destroy the rest.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(creature, n(0), n(1)), bind = "chosen", chooser = Players.You),
            destroy(Objects.Each(and(creature, not(ObjectFilter.Is(Objects.Bound("chosen"))))))),
    )

    // CR 608.2c, 608.2h: the damage is dealt whether or not the {X} was paid, to who controls the spell or last controlled it
    @Test
    fun mindlashToll() = card(
        name = "Mindlash Toll",
        cost = "{X}{U}{R}",
        type = "Instant",
        text = "Counter target spell unless its controller pays {X}. Mindlash Toll deals X damage to that spell's controller.",
    ) parsesTo abilities(
        spell(
            Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = x))), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            damage(x, Recipients(players = Players.ControllerOf(target("spell")))),
            targets = listOf(slot("spell", spellFilter)), announced = listOf("X")),
    )

    // CR 701.8, 608.2f: all destroyed at once, any permanent attached to any creature (CR 301.5, 303.4)
    @Test
    fun ceaseTheFeud() = card(
        name = "Cease the Feud",
        cost = "{3}{W}{W}",
        type = "Sorcery",
        text = "Destroy all creatures and all permanents attached to creatures.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(or(creature, and(permanentFilter, ObjectFilter.Attached(to = Objects.Each(creature))))))),
    )

    // CR 115.3: three different targets; CR 608.2c: one instruction, all the counters at once
    @Test
    fun threefoldBloom() = card(
        name = "Threefold Bloom",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature, two +1/+1 counters on another target creature, and three +1/+1 counters on a third target creature.",
    ) parsesTo abilities(
        spell(
            Step.Simultaneously(listOf(
                counters(target("creature"), 1),
                counters(target("second creature"), 2),
                counters(target("third creature"), 3))),
            targets = listOf(
                slot("creature", creature),
                slot("second creature", creature).copy(distinctFrom = listOf("creature")),
                slot("third creature", creature).copy(distinctFrom = listOf("creature", "second creature")))),
    )

    // CR 122.1, 701.26b
    @Test
    fun drakehideGift() = card(
        name = "Drakehide Gift",
        cost = "{3}{G}",
        type = "Instant",
        text = "Put two +1/+1 counters on target creature and untap it.",
    ) parsesTo abilities(
        spell(counters(target("creature"), 2), untapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 603.7c (a delayed trigger, this turn only); CR 603.10a, 608.2h: its controller as it last existed on the battlefield, not its owner
    @Test
    fun scourToCinders() = card(
        name = "Scour to Cinders",
        cost = "{4}{R}",
        type = "Instant",
        text = "Scour to Cinders deals 6 damage to target creature. When that creature dies this turn, exile its controller's graveyard.",
    ) parsesTo abilities(
        spell(
            damage(6, toObjects(target("creature"))),
            doing(Effect.CreateDelayedTrigger(
                trigger = dies(ObjectFilter.Is(target("creature"))),
                instructions = Instructions(steps = listOf(
                    move(Objects.Each(and(inZone(Zone.Graveyard),
                        ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(Objects.EventObject(EventRole.Before)))))), Zone.Exile))),
                duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )
}
