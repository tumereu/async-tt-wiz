package arcanum.parser.sets.m14

import arcanum.api.AbilityKind
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 06: landfall, mana, additional costs, blocking, copying and countering, cost changes and tokens. */
class M14Chunk06LandfallCostsCountersTokensTest {
    private val x: Value = Value.Announced("X")
    private val colorlessMana = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You)))

    // CR 207.2c, 603.6a
    @Test
    fun sporeloamHulk() = card(
        name = "Sporeloam Hulk",
        cost = "{3}{G}{G}",
        type = "Creature — Fungus",
        pt = "3/3",
        text = "Landfall — Whenever a land you control enters, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        triggered(landfall, create(creatureToken("Saproling", listOf(Color.Green), 1, 1)), abilityWord = "Landfall"),
    )

    // CR 605.1a, 602.1a: {C}, and an ability with a target that isn't a mana ability; CR 205.4c (nonbasic)
    @Test
    fun creepingBarrens() = card(
        name = "Creeping Barrens",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}, {T}, Sacrifice this land: Destroy target nonbasic land.
        """,
    ) parsesTo abilities(
        colorlessMana,
        activated(cost(mana("{4}"), tap, sacrificeSelf), destroy(target("land")),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land)))),
    )

    // CR 605.1a, 106.1a
    @Test
    fun glimmeringCavern() = card(
        name = "Glimmering Cavern",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        colorlessMana,
        activated(cost(mana("{1}"), tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )

    // CR 601.2b, 601.2h
    @Test
    fun slabHarvest() = card(
        name = "Slab Harvest",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(draw(2)),
    )

    // CR 601.2b, 601.2h
    @Test
    fun recklessHunch() = card(
        name = "Reckless Hunch",
        cost = "{R}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    // CR 100.2a; CR 201.2, 701.21a: six creatures of that name, this one or not; CR 701.23a
    @Test
    fun gloombornAcolyte() = card(
        name = "Gloomborn Acolyte",
        cost = "{B}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            A deck can have any number of cards named Gloomborn Acolyte.
            {B}, Sacrifice six creatures named Gloomborn Acolyte: Search your library for a Demon creature card, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        static(Mechanic.AnyNumberInDeck),
        activated(
            cost(mana("{B}"), CostPart.Sacrifice(CostObjects.Choose(and(creature, ObjectFilter.Named("Gloomborn Acolyte")), count = n(6)))),
            search(and(sub("Demon"), creature)),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
        ),
    )

    // CR 509.1b
    @Test
    fun wraithlikeDuelist() = card(
        name = "Wraithlike Duelist",
        cost = "{1}{U}{U}",
        type = "Creature — Illusion Warrior",
        pt = "2/2",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
    )

    // CR 702.13b; CR 509.1b: what this creature may block, not what may block it
    @Test
    fun oneEyedDespot() = card(
        name = "One-Eyed Despot",
        cost = "{5}{R}",
        type = "Creature — Cyclops",
        pt = "3/4",
        text = """
            Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            This creature can't block creatures with power 2 or less.
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        static(Mechanic.CantBlock(and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 707.10, 707.10c: a triggered ability on the Stack is copied as a spell is
    @Test
    fun sonorousAmplifier() = card(
        name = "Sonorous Amplifier",
        cost = "{2}",
        type = "Artifact",
        text = "{2}, {T}: Copy target triggered ability you control. You may choose new targets for the copy. (A triggered ability uses the words \"when,\" \"whenever,\" or \"at.\")",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), doing(Effect.CopySpell(target("ability"), Players.You, newTargets = true)),
            targets = listOf(slot("ability", and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(AbilityKind.Triggered), you)))),
    )

    // CR 601.2f
    @Test
    fun keeperOfSkerryIsle() = card(
        name = "Keeper of Skerry Isle",
        cost = "{2}{U}",
        type = "Creature — Bird Wizard",
        pt = "2/2",
        text = """
            Flying
            Creature spells with flying you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(creature, spellFilter, kw(Keyword.Flying.kind), you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 107.3a, 202.3: X is announced before the target is chosen
    @Test
    fun hexBurst() = card(
        name = "Hex Burst",
        cost = "{X}{U}",
        type = "Instant",
        text = "Counter target spell with mana value X. (For example, if that spell's mana cost is {3}{U}{U}, X is 5.)",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(spellFilter, ObjectFilter.ManaValue(Comparison.Equal, x)))),
            announced = listOf("X")),
    )

    // CR 603.4, 119.3
    @Test
    fun seraphicCovenant() = card(
        name = "Seraphic Covenant",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "At the beginning of each end step, if you gained 4 or more life this turn, create a 4/4 white Angel creature token with flying.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying))),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 4, measure = Measure.Amount)),
    )

    // CR 111.3, 105.2c
    @Test
    fun nestRumblings() = card(
        name = "Nest Rumblings",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Create two 1/1 colorless Sliver creature tokens.",
    ) parsesTo abilities(
        spell(create(creatureToken("Sliver", emptyList(), 1, 1), n(2))),
    )

    // CR 205.3i, 608.2h
    @Test
    fun bayOfTheMoonlitPack() = card(
        name = "Bay of the Moonlit Pack",
        cost = "{6}{G}",
        type = "Sorcery",
        text = "Create a 2/2 green Wolf creature token for each Forest you control.",
    ) parsesTo abilities(
        spell(create(creatureToken("Wolf", listOf(Color.Green), 2, 2), count(and(sub("Forest"), you)))),
    )

    // CR 705.2, 608.2n: the spell itself goes to its owner's hand instead of the graveyard
    @Test
    fun magmaGenesis() = card(
        name = "Magma Genesis",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = "Create two 1/1 red Elemental creature tokens, then flip a coin. If you win the flip, return Magma Genesis to its owner's hand.",
    ) parsesTo abilities(
        spell(
            create(creatureToken("Elemental", listOf(Color.Red), 1, 1), n(2)),
            doing(Effect.FlipCoin(Players.You, bind = "flip")),
            ifThen(Condition.WonFlip("flip"), move(Objects.Self, Zone.Hand)),
        ),
    )

    // CR 603.10a, 110.5b (the token enters tapped)
    @Test
    fun vethridCorpsecaller() = card(
        name = "Vethrid Corpsecaller",
        cost = "{2}{B}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "Whenever this creature or another Human creature you control dies, create a tapped 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(dies(or(ObjectFilter.Is(Objects.Self), and(another, sub("Human"), creature, you))),
            doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(1), Players.You, tapped = true))),
    )
}
