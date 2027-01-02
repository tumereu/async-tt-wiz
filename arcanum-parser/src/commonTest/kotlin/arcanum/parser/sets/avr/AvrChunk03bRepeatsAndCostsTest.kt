package arcanum.parser.sets.avr

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 03b: a process repeated while you do it, two costs (mana for each of something, any number of creatures tapped), a reduction for
 * spells of two creature types and Auras gathered from three zones. Invented names, with the oracle text of Primal Surge, Fettergeist, Bruna, Light of
 * Alabaster, Burn at the Stake and Herald of War.
 */
class AvrChunk03bRepeatsAndCostsTest {
    // CR 608.2c (repeated while this run's card was put there, 118.12), 110.4a (a permanent card), 305.4 (a land put there isn't played)
    @Test
    fun primalSurge() = card(
        name = "Wildroot Outpouring",
        cost = "{8}{G}{G}",
        type = "Sorcery",
        text = "Exile the top card of your library. If it's a permanent card, you may put it onto the battlefield. If you do, repeat this process.",
    ) parsesTo abilities(
        spell(Step.RepeatWhile(
            steps = listOf(
                move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
                ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), permanentCard),
                    Step.Pay(steps = listOf(move(Objects.Bound("exiled"), Zone.Battlefield)), payer = Players.You, bind = "put")),
            ),
            condition = Condition.And(listOf(Condition.ObjectMatches(Objects.Bound("exiled"), permanentCard), Condition.Did("put"))),
        )),
    )

    // CR 118.12a (sacrificed if you don't pay), 608.2h (counted once, as it is paid)
    @Test
    fun fettergeist() = card(
        name = "Chainrattle Gheist",
        cost = "{2}{U}",
        type = "Creature — Spirit",
        pt = "3/4",
        text = """
            Flying
            At the beginning of your upkeep, sacrifice this creature unless you pay {1} for each other creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(yourUpkeep,
            Step.Pay(cost = cost(CostPart.Mana(ManaCost.parse("{1}")!!, times = count(and(another, creature, you)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), sacrificeIt)),
    )

    // CR 608.2c (two choices, in order), 303.4i, 701.3b (only what can enchant it), 115.10a (no targets)
    @Test
    fun brunaLightOfAlabaster() = card(
        name = "Brannic, Glow of Marble",
        cost = "{3}{W}{W}{U}",
        type = "Legendary Creature — Angel",
        pt = "5/5",
        text = """
            Flying, vigilance
            Whenever Brannic attacks or blocks, you may attach to it any number of Auras on the battlefield and you may put onto the battlefield attached to it any number of Aura cards that could enchant it from your graveyard and/or hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))),
            Step.Choose(Choice.Objects(and(sub("Aura"), ObjectFilter.AttachableTo(Objects.Self)), n(0), null), bind = "attached", chooser = Players.You),
            doing(Effect.Attach(Objects.Bound("attached"), toObjects(Objects.Self))),
            Step.Choose(Choice.Objects(and(sub("Aura"), or(inZone(Zone.Graveyard), inZone(Zone.Hand)), ObjectFilter.OwnedBy(PlayerFilter.You),
                ObjectFilter.AttachableTo(Objects.Self)), n(0), null), bind = "put", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("put"), Destination(Zone.Battlefield, attachedTo = Recipients(objects = Objects.Self))))),
    )

    // CR 601.2b, 118.8 (any number, none too), 601.2h (those tapped for it are counted as it resolves)
    @Test
    fun burnAtTheStake() = card(
        name = "Torches of the Mob",
        cost = "{2}{R}{R}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, tap any number of untapped creatures you control.
            Torches of the Mob deals damage to any target equal to three times the number of creatures tapped this way.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.TapObjects(CostObjects.Choose(creature, count = null), bind = "tapped")))),
        spell(damage(Value.Times(Value.Count(Objects.Bound("tapped")), 3), toAny), targets = listOf(anyTarget)),
    )

    // CR 601.2f: one reduction for a spell of either type, so a spell of both gets it once
    @Test
    fun heraldOfWar() = card(
        name = "Trumpeter of the Charge",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature attacks, put a +1/+1 counter on it.
            Angel spells and Human spells you cast cost {1} less to cast for each +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, counters(Objects.Self)),
        static(Mechanic.CostChange(or(and(sub("Angel"), spellFilter, you), and(sub("Human"), spellFilter, you)),
            CostChange.Less(ManaCost.parse("{1}")!!, Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single)))),
    )
}
