package arcanum.parser.sets.bng

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 05b: mana for each counter, a cost reduced in colored mana only, two Gods and an exchange with a spell. */
class BngChunk05bCountersExchangeGodsTest {
    private fun notACreatureUnlessDevotion(vararg colors: Color) = static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
        condition = Condition.Compare(Value.Devotion(colors.toList(), Players.You), Comparison.Less, n(7)))

    // CR 107.3m (the X of the spell it was), 605.1a: one color for all of the mana, chosen as the ability makes it
    @Test
    fun hornOfTheSeasons() = card(
        name = "Horn of the Seasons",
        cost = "{X}{X}{X}",
        type = "Artifact",
        text = """
            This artifact enters with X charge counters on it.
            {T}: Choose a color. Add one mana of that color for each charge counter on this artifact.
        """,
    ) parsesTo run {
        val charge = CounterKind.Named("charge")
        abilities(
            static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(charge, Value.CastX(Objects.Self))))),
            activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(
                Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))), Players.You))),
        )
    }

    // CR 601.2f, 118.7: "only the amount of colored mana" switches CR 118.7b and c off
    @Test
    fun fumehornGoader() = card(
        name = "Fumehorn Goader",
        cost = "{1}{B}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "2/3",
        text = "Minotaur spells you cast cost {B}{R} less to cast. This effect reduces only the amount of colored mana you pay. " +
            "(For example, if you cast a Minotaur spell with mana cost {2}{R}, it costs {2} to cast.)",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Minotaur"), spellFilter, you), CostChange.Less(ManaCost.parse("{B}{R}")!!, n(1)), coloredOnly = true)),
    )

    // CR 118.12a: the player whose upkeep it is may sacrifice a creature; if they don't, they are dealt the damage
    @Test
    fun varkasGodOfCarnage() = card(
        name = "Varkas, God of Carnage",
        cost = "{2}{B}{R}",
        type = "Legendary Enchantment Creature — God",
        pt = "7/5",
        text = """
            Indestructible
            As long as your devotion to black and red is less than seven, Varkas isn't a creature.
            At the beginning of each opponent's upkeep, Varkas deals 2 damage to that player unless they sacrifice a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(Color.Black, Color.Red),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Opponent),
            Step.Pay(Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1))))), bind = "paid", payer = Players.EventPlayer),
            ifThen(Condition.Not(Condition.Did("paid")), damage(2, Recipients(players = Players.EventPlayer)))),
    )

    // CR 701.12a, 608.2d: the exchange is the optional action; CR 115.7d: any of the targets may stay as they are
    @Test
    fun bafflingChimera() = card(
        name = "Baffling Chimera",
        cost = "{4}{U}",
        type = "Enchantment Creature — Chimera",
        pt = "3/3",
        text = "Whenever an opponent casts a spell, you may exchange control of this creature and that spell. If you do, you may choose new targets " +
            "for the spell. (If the spell becomes a permanent, you control that permanent.)",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(ObjectFilter.Any, by = PlayerFilter.Opponent)),
            Step.Pay(steps = listOf(Step.Do(Effect.ExchangeControl(Objects.Self, Objects.EventObject(EventRole.Object)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.Do(Effect.ChangeTargets(Objects.EventObject(EventRole.Object), Players.You, optional = true)))),
    )

    // CR 603.4: "last turn" is the turn before this one, whoever's it was
    @Test
    fun thessaraGodOfTheAgora() = card(
        name = "Thessara, God of the Agora",
        cost = "{2}{W}{U}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/5",
        text = """
            Indestructible
            As long as your devotion to white and blue is less than seven, Thessara isn't a creature.
            At the beginning of each upkeep, if you had another creature enter the battlefield under your control last turn, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(Color.White, Color.Blue),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), draw(1),
            interveningIf = Condition.HappenedLastTurn(EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield), atLeast = 1,
                measure = Measure.Events)),
    )
}
