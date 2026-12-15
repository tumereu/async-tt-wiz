package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards that put counters (chunk 08). The invented names carry the oracle text of the real cards. */
class M21Chunk08PutCountersTest {
    private val battalion = Trigger.On(EventPattern.Attack(ObjectFilter.Is(Objects.Self), withOthers = 2))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 603.4 (intervening "if"), 122.1
    @Test
    fun adherentOfFaith() = card(name = "Adherent of Faith", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "2/1",
        text = "At the beginning of combat on your turn, if you control a Basri planeswalker, put a +1/+1 counter on this creature.") parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, counters(Objects.Self),
            interveningIf = Condition.Exists(and(sub("Basri"), planeswalker, you), 1)),
    )

    // CR 122.1, 608.2c
    @Test
    fun solidarityOfOld() = card(name = "Solidarity of Old", cost = "{1}{W}", type = "Sorcery",
        text = "Put a +1/+1 counter on each creature you control.") parsesTo abilities(
        spell(counters(Objects.Each(creatureYouControl))),
    )

    // CR 306.5 (loyalty abilities), 122.1, 611.2 (a continuing effect from a resolved ability), 702.20 (vigilance)
    @Test
    fun paladinOfTheLamp() = card(name = "Paladin of the Lamp", cost = "{4}{W}{W}", type = "Legendary Planeswalker — Basri", loyalty = "4",
        text = """
            [+1]: Put a +1/+1 counter on up to one target creature. It gains vigilance until end of turn.
            [−1]: Whenever a creature attacks this turn, put a +1/+1 counter on it.
            [−6]: Creatures you control get +2/+2 and gain flying until end of turn.
        """) parsesTo abilities(
        loyalty(1, counters(target("creature")), gains(target("creature"), Keyword.Vigilance), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-1, doing(Effect.CreateDelayedTrigger(
            on(EventPattern.Attack(creature)),
            Instructions(steps = listOf(counters(Objects.EventObject(EventRole.Object)))),
            Duration.EndOfTurn, repeats = true))),
        loyalty(-6, pump(Objects.Each(creatureYouControl), 2, 2, Mechanic.GainAbilities(listOf(Keyword.Flying)))),
    )

    // CR 122.1, 120.3 (damage from a creature), 608.2c
    @Test
    fun edgeOfTheHunt() = card(name = "Edge of the Hunt", cost = "{3}{G}", type = "Sorcery",
        text = "Put a +1/+1 counter on target creature you control. Then that creature deals damage equal to its power to target creature you don't control.") parsesTo abilities(
        spell(counters(target("creature")), damage(power(target("creature")), toObjects(target("second creature")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 122.1 (a loyalty counter), 603.4, 608.2d ("you may": chosen on resolution, up to one)
    @Test
    fun scroungerOfTheDead() = card(name = "Scrounger of the Dead", cost = "{2}{B}", type = "Creature — Human Wizard", pt = "3/2",
        text = "At the beginning of each end step, if a creature died this turn, you may put a loyalty counter on a Liliana planeswalker you control.") parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any),
            Step.Choose(Choice.Objects(and(sub("Liliana"), planeswalker, you), n(0), n(1)), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), kind = CounterKind.Loyalty),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )

    // CR 702.101a (battalion is an ability word), 508.1a
    @Test
    fun makeshiftBattalionLookalike() = card(name = "Hasty Phalanx", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "3/2",
        text = "Battalion — Whenever this creature and at least two other creatures attack, put a +1/+1 counter on this creature.") parsesTo abilities(
        Ability.Triggered(trigger = battalion, instructions = Instructions(steps = listOf(counters(Objects.Self))), abilityWord = "Battalion"),
    )

    // CR 122.1, 613.1f (abilities from a static), 702.19 (trample)
    @Test
    fun boarcatLike() = card(name = "Pridecat", cost = "{2}{G}", type = "Creature — Cat", pt = "2/1",
        text = """
            When this creature enters, put a +1/+1 counter on target creature you control.
            Each creature you control with a +1/+1 counter on it has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """) parsesTo abilities(
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        static(has(Keyword.Trample), affects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1)))),
    )

    // CR 603.4, 700.4 (died this turn), 701.21 (untap)
    @Test
    fun maulerOfTheFang() = card(name = "Mauler of the Fang", cost = "{3}{G}", type = "Creature — Cat", pt = "3/3",
        text = "At the beginning of your end step, if a creature died this turn, put a +1/+1 counter on this creature and untap it.") parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), counters(Objects.Self), doing(Effect.Untap(Objects.Self)),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )

    // CR 602.1, 122.1
    @Test
    fun veteranOfTheOrder() = card(name = "Veteran of the Order", cost = "{1}{W}", type = "Creature — Human Knight", pt = "1/2",
        text = """
            {W}, {T}: Put a +1/+1 counter on target creature with a +1/+1 counter on it.
            {4}{W}{W}, {T}: Put a +1/+1 counter on target creature.
        """) parsesTo abilities(
        activated(cost(mana("{W}"), tap), counters(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.HasCounter(p1p1, atLeast = 1))))),
        activated(cost(mana("{4}{W}{W}"), tap), counters(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 700.2 (modal), 122.1, 119.1 (gain life)
    @Test
    fun truffleHog() = card(name = "Truffle Hog", cost = "{2}{G}", type = "Creature — Boar", pt = "2/2",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • You gain 4 life.
        """) parsesTo abilities(
        Ability.Triggered(entersSelf, Instructions(modes = modes(mode(counters(Objects.Self)), mode(gainLife(4))))),
    )
}
