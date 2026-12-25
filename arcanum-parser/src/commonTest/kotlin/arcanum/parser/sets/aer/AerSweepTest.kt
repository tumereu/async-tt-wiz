package arcanum.parser.sets.aer

import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER sweep: siblings of the set's misreads, invented wordings. */
class AerSweepTest {
    private val yourCreature = ObjectFilter.And(listOf(creature, ObjectFilter.ControlledBy(PlayerFilter.You)))
    private val one = TargetSlot("creature", TargetKind.Objects(yourCreature), min = Value.Fixed(1), max = Value.Fixed(1))
    private val upToOne = TargetSlot("creature", TargetKind.Objects(yourCreature), min = Value.Fixed(0), max = Value.Fixed(1))
    private val counterOnTarget = Step.Do(Effect.PutCounters(target("creature"), p1p1, Value.Fixed(1)))
    private val sacrificeTarget = Effect.Sacrifice(target("creature"), by = Players.You)
    private val pumpTarget = Step.Do(Effect.ApplyMechanics(listOf(pt(1, 1)), Affected.Objects(target("creature")), Duration.EndOfTurn))
    private fun mayThenDraw(effect: Effect): Array<Step> = arrayOf(
        Step.Pay(steps = listOf(Step.Do(effect)), bind = "paid", payer = Players.You), Step.If(Condition.Did("paid"), listOf(draw(1))))
    private fun mayPayThenDraw(part: CostPart): Array<Step> = arrayOf(
        Step.Pay(Cost(listOf(part)), bind = "paid", payer = Players.You), Step.If(Condition.Did("paid"), listOf(draw(1))))

    // CR 608.2c
    @Test
    fun thatCreatureAfterATargetInAnEntersTrigger() = card(
        name = "Aer Sweep Reader One", cost = "{G}", type = "Creature — Elf",
        text = "When this creature enters, put a +1/+1 counter on up to one target creature you control. You may sacrifice that creature. If you do, draw a card.", pt = "1/1",
    ) parsesTo abilities(triggered(entersSelf, counterOnTarget, *mayThenDraw(sacrificeTarget), targets = listOf(upToOne)))

    // CR 608.2c
    @Test
    fun thatCreatureAfterATargetInAnAttackTrigger() = card(
        name = "Aer Sweep Reader Two", cost = "{G}", type = "Creature — Elf",
        text = "Whenever this creature attacks, put a +1/+1 counter on up to one target creature you control. You may sacrifice that creature. If you do, draw a card.", pt = "1/1",
    ) parsesTo abilities(triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)))), counterOnTarget, *mayThenDraw(sacrificeTarget),
        targets = listOf(upToOne)))

    // CR 608.2c: becoming blocked and dealing damage to a player name no other creature either
    @Test
    fun thatCreatureAfterATargetInOtherTriggersOfThisCreature() = card(
        name = "Aer Sweep Reader Seven", cost = "{G}", type = "Creature — Elf",
        text = """
            Whenever this creature becomes blocked, put a +1/+1 counter on up to one target creature you control. You may sacrifice that creature. If you do, draw a card.
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on up to one target creature you control. You may sacrifice that creature. If you do, draw a card.
        """, pt = "1/1",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))), counterOnTarget, *mayThenDraw(sacrificeTarget),
            targets = listOf(upToOne)),
        triggered(Trigger.On(listOf(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true))), counterOnTarget,
            *mayThenDraw(sacrificeTarget), targets = listOf(upToOne)))

    // CR 608.2c
    @Test
    fun itAfterATargetGetsTheCounter() = card(
        name = "Aer Sweep Reader Three", cost = "{G}", type = "Creature — Elf",
        text = "When this creature enters, target creature you control gets +1/+1 until end of turn. You may put a -1/-1 counter on it. If you do, draw a card.", pt = "1/1",
    ) parsesTo abilities(triggered(entersSelf, pumpTarget,
        *mayThenDraw(Effect.PutCounters(target("creature"), CounterKind.PowerToughness(-1, -1), Value.Fixed(1))), targets = listOf(one)))

    // CR 608.2c
    @Test
    fun itAfterATargetIsSacrificed() = card(
        name = "Aer Sweep Reader Four", cost = "{G}", type = "Creature — Elf",
        text = "When this creature enters, target creature you control gets +1/+1 until end of turn. You may sacrifice it. If you do, draw a card.", pt = "1/1",
    ) parsesTo abilities(triggered(entersSelf, pumpTarget, *mayThenDraw(sacrificeTarget), targets = listOf(one)))

    // CR 118.3: at least one, and as many as the payer likes as it resolves, not an X chosen earlier
    @Test
    fun oneOrMoreSacrificedAsItResolves() = card(
        name = "Aer Sweep Reader Five", cost = "{1}", type = "Artifact",
        text = "When this artifact enters, you may sacrifice one or more creatures. If you do, draw a card.",
    ) parsesTo abilities(triggered(entersSelf,
        *mayPayThenDraw(CostPart.Sacrifice(CostObjects.Choose(creature, count = null, atLeast = 1), preBind = "sacrificed"))))

    // CR 400.7f, 704.5m
    @Test
    fun anAuraReturnsWhenItsCreatureLeaves() = card(
        name = "Aer Sweep Reader Six", cost = "{W}", type = "Enchantment — Aura",
        text = "Enchant creature\nWhen enchanted creature leaves the battlefield, return this card to its owner's hand.",
    ) parsesTo abilities(enchant(creature),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.AttachedTo(Objects.Self)), from = Zone.Battlefield))),
            move(Objects.SelfAfter, Zone.Hand)))
}
