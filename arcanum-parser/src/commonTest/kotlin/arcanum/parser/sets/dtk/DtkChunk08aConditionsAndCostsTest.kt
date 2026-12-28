package arcanum.parser.sets.dtk

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 08a: a sacrifice that costs life, a bonus for an only creature, casting from the graveyard for more, becoming a creature for a turn,
 * exiling any number of cards as a cost, and blocking as though with reach. */
class DtkChunk08aConditionsAndCostsTest {
    private val creatureCardsInYourGraveyard = CostObjects.Choose(creature, count = null, atLeast = 1)

    // CR 701.21a, 608.2c: only if something was sacrificed
    @Test
    fun provokedInjury() {
        val opponent = Players.Target("opponent")
        card(
            name = "Provoked Injury",
            cost = "{1}{B}",
            type = "Sorcery",
            text = "Target opponent sacrifices a green or white creature of their choice. If that player does, they lose 2 life.",
        ) parsesTo abilities(
            spell(
                arcanum.api.Step.Choose(Choice.Objects(and(or(ObjectFilter.OfColor(Color.Green), ObjectFilter.OfColor(Color.White)), creature,
                    ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))), n(1), n(1)), bind = "sacrificed", chooser = opponent),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"), postBind = "sacrificed")),
                ifThen(Condition.NonEmpty("sacrificed"), loseLife(2, opponent)),
                targets = listOf(targetOpponent),
            ),
        )
    }

    // CR 611.3a, 613.4c, 613.1f
    @Test
    fun lonelyProwling() = card(
        name = "Lonely Prowling",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = "As long as you control exactly one creature, that creature gets +2/+0 and has deathtouch and lifelink.",
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Deathtouch, Keyword.Lifelink), affects = Objects.Each(creatureYouControl),
            condition = Condition.Compare(count(creatureYouControl), Comparison.Equal, n(1))),
    )

    // CR 601.2a, 601.2f: {1} more for each creature card in your graveyard besides this one
    @Test
    fun ascendedHeadsman() = card(
        name = "Ascended Headsman",
        cost = "{2}{B}{B}",
        type = "Creature — Zombie Warrior",
        pt = "4/3",
        text = """
            This creature can't block.
            Other Zombie creatures you control get +1/+1.
            You may cast this creature from your graveyard if you pay {1} more to cast it for each other creature card in your graveyard.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Zombie"), creature, you))),
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You, additionalCost = Cost(listOf(
            CostPart.Mana(arcanum.api.ManaCost.parse("{1}")!!, times = count(and(another, creature, *yourGraveyard.toTypedArray()))))))),
    )

    // CR 205.1a, 613.1d–f, 613.4b: both creature types replace the ones it had
    @Test
    fun flightOfTheWingless() = card(
        name = "Flight of the Wingless",
        cost = "{1}{U}",
        type = "Instant",
        text = "Until end of turn, target creature you control becomes a blue Dragon Illusion with base power and toughness 4/4, loses all abilities, and gains flying.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon")), SubtypeRef.Literal(Subtype("Illusion"))), replaceSubtypes = true),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue))),
                Mechanic.LoseAbilities(),
                has(Keyword.Flying),
                Mechanic.SetPowerToughness(n(4), n(4))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 205.1b, 604.3a: the granted ability isn't characteristic-defining (layer 7b)
    @Test
    fun beliefEmbodied() {
        val lore = CounterKind.Lore
        val number = Value.Of(arcanum.api.NumericProperty.Counters(lore), Objects.Self, arcanum.api.Combine.Single)
        card(
            name = "Belief Embodied",
            cost = "{W}",
            type = "Enchantment",
            text = """
                Whenever you cast a noncreature spell, put a lore counter on this enchantment.
                {2}{W}: Put a lore counter on this enchantment.
                {W}: Until end of turn, this enchantment becomes a Monk Avatar creature in addition to its other types and gains "This creature's power and toughness are each equal to the number of lore counters on it."
            """,
        ) parsesTo abilities(
            triggered(youCast(noncreatureSpell), counters(Objects.Self, kind = lore)),
            activated(cost(mana("{2}{W}")), counters(Objects.Self, kind = lore)),
            activated(cost(mana("{W}")), untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Monk")), SubtypeRef.Literal(Subtype("Avatar")))),
                has(static(Mechanic.SetPowerToughness(number, number))))),
        )
    }

    // CR 602.2b, 601.2b, 107.3c: at least one card, chosen as the cost is paid; X isn't announced
    @Test
    fun weaveOfCorpses() {
        val x = Value.Times(Value.Count(Objects.Bound("exiled")), 2)
        card(
            name = "Weave of Corpses",
            cost = "{2}{B}",
            type = "Enchantment",
            text = "{1}{B}, Exile one or more creature cards from your graveyard: Create a tapped X/X black Zombie Horror creature token, where X is twice the number of cards exiled this way.",
        ) parsesTo abilities(
            activated(cost(mana("{1}{B}"), CostPart.Exile(creatureCardsInYourGraveyard, from = Zone.Graveyard, preBind = "exiled")),
                doing(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Zombie Horror Token", colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Zombie"), Subtype("Horror")), power = PrintedNumber.X, toughness = PrintedNumber.X), power = x, toughness = x), n(1), Players.You, tapped = true))),
        )
    }

    // CR 609.4, 702.9b, 702.16e
    @Test
    fun wyrmStalker() = card(
        name = "Wyrm Stalker",
        cost = "{W}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Protection from Dragons
            This creature can block Dragons as though it had reach.
        """,
    ) parsesTo abilities(
        Keyword.Protection(sub("Dragon")),
        static(Mechanic.CanBlockAsThoughReach(sub("Dragon"))),
    )
}
