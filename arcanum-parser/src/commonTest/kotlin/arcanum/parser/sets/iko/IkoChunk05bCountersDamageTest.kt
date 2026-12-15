package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 05b: a choice of keyword counters as it enters (one of two, or two different of three), counters kept from creatures that left
 * and moved on, a token as big as a batch of trample damage, damage equal to a revealed card's power. */
class IkoChunk05bCountersDamageTest {
    private fun keyword(keyword: Keyword) = CounterKind.Keyword(keyword.kind)

    // CR 614.1c, 614.12 (chosen as the replacement applies), 122.1b, 702.17 (reach)
    @Test
    fun netcatcherGiraffid() = card(
        name = "Netcatcher Giraffid",
        cost = "{4}{G}",
        type = "Creature — Antelope Lizard",
        pt = "3/5",
        text = "This creature enters with your choice of a reach counter or a vigilance counter on it.",
    ) parsesTo abilities(
        entersWithChoiceOf("a reach counter", keyword(Keyword.Reach), "a vigilance counter", keyword(Keyword.Vigilance)),
    )

    // CR 614.1c, 614.12, 122.1b (two-word keyword counter "first strike")
    @Test
    fun helixGlider() = card(
        name = "Helix Glider",
        cost = "{2}{W}",
        type = "Creature — Nightmare Squirrel",
        pt = "2/2",
        text = "This creature enters with your choice of a flying counter or a first strike counter on it.",
    ) parsesTo abilities(
        entersWithChoiceOf("a flying counter", keyword(Keyword.Flying), "a first strike counter", keyword(Keyword.FirstStrike)),
    )

    // CR 614.1c, 614.12, 122.1b, 702.11 (hexproof); the reminder text is no ability
    @Test
    fun foldwingPteron() = card(
        name = "Foldwing Pteron",
        cost = "{5}{U}",
        type = "Creature — Dinosaur",
        pt = "3/6",
        text = "This creature enters with your choice of a flying counter or a hexproof counter on it. (A creature with hexproof can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        entersWithChoiceOf("a flying counter", keyword(Keyword.Flying), "a hexproof counter", keyword(Keyword.Hexproof)),
    )

    // CR 614.1c, 614.12: two choices as it enters, the second only among the kinds not chosen first ("two different"); one counter of each
    // chosen kind, CR 122.1b
    @Test
    fun gravedancer() = card(
        name = "Gravedancer",
        cost = "{1}{B}{B}",
        type = "Creature — Nightmare",
        pt = "3/3",
        text = "This creature enters with your choice of two different counters on it from among menace, deathtouch, and lifelink.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.AsEnters(
            listOf(
                Step.Choose(Choice.Option(listOf("menace", "deathtouch", "lifelink")), bind = "counter", chooser = Players.You),
                Step.Choose(
                    Choice.Option(
                        options = listOf("menace", "deathtouch", "lifelink"),
                        available = listOf("menace", "deathtouch", "lifelink").map { Condition.Not(Condition.Chose("counter", it)) },
                    ),
                    bind = "counter 2",
                    chooser = Players.You,
                ),
            ) + listOf("menace" to Keyword.Menace, "deathtouch" to Keyword.Deathtouch, "lifelink" to Keyword.Lifelink).map { (name, kw) ->
                ifThen(
                    Condition.Or(listOf(Condition.Chose("counter", name), Condition.Chose("counter 2", name))),
                    Step.Modify(Modification.EntersWithCounters(keyword(kw), n(1))),
                )
            },
        )))),
    )

    // CR 603.10a (a leaves-the-battlefield trigger looks back: the creature's counters as it last existed), 603.4 (intervening if), 122.1;
    // "move all counters" takes every counter of each kind, CR 122.1; the target is chosen as the trigger goes on the Stack, "you may" as it
    // resolves (CR 603.3d, 608.2d)
    @Test
    fun theKeepstone() = card(
        name = "The Keepstone",
        cost = "{1}",
        type = "Legendary Artifact",
        text = """
            Whenever a creature you control leaves the battlefield, if it had counters on it, put those counters on The Keepstone.
            At the beginning of combat on your turn, if The Keepstone has counters on it, you may move all counters from The Keepstone onto target creature.
        """,
    ) parsesTo abilities(
        triggered(
            on(EventPattern.ZoneChange(creatureYouControl, from = Zone.Battlefield)),
            Step.Do(Effect.PutCountersOf(Objects.Self, of = Objects.EventObject(EventRole.Before))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.HasCounter(null, atLeast = 1)),
        ),
        triggered(
            beginningOfCombatOnYourTurn,
            Step.May(listOf(Step.Do(Effect.MoveCounters(Objects.Self, target("creature"), null,
                Value.Of(NumericProperty.Counters(null), Objects.Self, Combine.Single)))), Players.You),
            targets = listOf(slot("creature", creature)),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(null, atLeast = 1)),
        ),
    )

    // CR 603.2c ("one or more": one trigger per player dealt damage by the batch), 510.2 (combat damage), 702.19 (trample); X is that batch's
    // damage to that player
    @Test
    fun quartzhideSmasher() = card(
        name = "Quartzhide Smasher",
        cost = "{2}{R}{R}{G}",
        type = "Creature — Dinosaur Beast",
        pt = "6/6",
        text = """
            Trample
            Whenever one or more creatures you control with trample deal combat damage to a player, create an X/X green Dinosaur Beast creature token with trample, where X is the amount of damage those creatures dealt to that player.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(
            Trigger.On(
                events = listOf(EventPattern.Damage(and(creature, you, kw(Keyword.Trample.kind)), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                oneOrMore = true,
                batchPerPlayer = true,
            ),
            create(TokenSpec.Defined(
                FaceDefinition("Dinosaur Beast Token", colorIndicator = listOf(Color.Green), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Dinosaur"), Subtype("Beast")), power = PrintedNumber.X, toughness = PrintedNumber.X,
                    abilities = listOf(Keyword.Trample)),
                power = Value.EventAmount,
                toughness = Value.EventAmount,
            )),
        ),
    )

    // CR 601.2b, 601.2h (the additional cost: a creature card revealed from your hand), 608.2h (its power as the spell resolves), 120.3
    @Test
    fun stampedeOfTheAgelessBeast() = card(
        name = "Stampede of the Ageless Beast",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, reveal a creature card from your hand.
            Stampede of the Ageless Beast deals damage to target creature or planeswalker equal to the revealed card's power.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Reveal(CostObjects.Choose(creature, count = n(1)), bind = "revealed")))),
        spell(
            damage(Value.Of(NumericProperty.Power, Objects.Bound("revealed"), Combine.Single), toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))),
        ),
    )
}
