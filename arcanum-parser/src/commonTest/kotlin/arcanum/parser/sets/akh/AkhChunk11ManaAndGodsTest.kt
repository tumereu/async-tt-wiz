package arcanum.parser.sets.akh

import arcanum.api.AbilityKind
import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Timing
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 11: milling, mana, additional costs and creatures that can't attack or block. Invented names, the real cards' oracle text. */
class AkhChunk11ManaAndGodsTest {
    private val brick = CounterKind.Named("brick")
    private val blackZombie: TokenSpec = creatureToken("Zombie", listOf(Color.Black), 2, 2)
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    /** "can't attack or block unless [condition]" (CR 508.1c, 509.1b): can't while it doesn't hold. */
    private fun idleUnless(condition: Condition) = static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(condition))

    // CR 601.2f, 602.2b (a cost to activate reduced), 113.6; audit (unsure) false alarm: "tap an untapped Zombie you control" chooses among
    // untapped permanents the payer controls by itself (CR 118.3), the canonical cost form
    @Test
    fun embalmersTools() = card(
        name = "Shroudwright's Kit",
        cost = "{2}",
        type = "Artifact",
        text = """
            Activated abilities of creature cards in your graveyard cost {1} less to activate.
            Tap an untapped Zombie you control: Target player mills a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = inYourGraveyard(creature)),
            CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Zombie"), count = n(1)))), mill(1, Players.Target("player")),
            targets = listOf(targetPlayer)),
    )

    // CR 606.4, 701.17a; CR 611.2e, 205.1b, 105.3: it is a black Zombie as it enters, besides its other colors and types; audit (unsure)
    // false alarm: SetTypes adds a subtype unless replaceSubtypes says otherwise
    @Test
    fun lilianaDeathsMajesty() = card(
        name = "Morvane, Dread Regent",
        cost = "{3}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "5",
        text = """
            [+1]: Create a 2/2 black Zombie creature token. Mill two cards.
            [−3]: Return target creature card from your graveyard to the battlefield. That creature is a black Zombie in addition to its other colors and types.
            [−7]: Destroy all non-Zombie creatures.
        """,
    ) parsesTo abilities(
        loyalty(1, create(blackZombie), mill(2)),
        loyalty(-3, doing(Effect.Move(target("card"), Destination(Zone.Battlefield, entersAs = listOf(
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie")))))))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
        loyalty(-7, destroy(Objects.Each(and(not(sub("Zombie")), creature)))),
    )

    // CR 400.3, 701.17a, 608.2f (each player mills at once)
    @Test
    fun windsOfRebuke() = card(
        name = "Dune Rebuff",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target nonland permanent to its owner's hand. Each player mills two cards.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), mill(2, eachPlayer), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 702.12b, 605.1a, 106.1a: each of the five mana a color of its own
    @Test
    fun cascadingCataracts() = card(
        name = "Tumbling Cascades",
        cost = null,
        type = "Land",
        text = """
            Indestructible
            {T}: Add {C}.
            {5}, {T}: Add five mana in any combination of colors.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        tapForColorless,
        activated(cost(mana("{5}"), tap), add(ManaKind.Choose(n(5), combination = true))),
    )

    // CR 602.5d (activate only as a sorcery), 111.4
    @Test
    fun cradleOfTheAccursed() = card(
        name = "Tomb of the Forsworn",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {3}, {T}, Sacrifice this land: Create a 2/2 black Zombie creature token. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{3}"), tap, sacrificeSelf), create(blackZombie), rules = asSorcery),
    )

    // CR 602.5d, 122.1a
    @Test
    fun graspingDunes() = card(
        name = "Clutching Sands",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {1}, {T}, Sacrifice this land: Put a -1/-1 counter on target creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap, sacrificeSelf), counters(target("creature"), 1, m1m1), targets = listOf(slot("creature", creature)),
            rules = asSorcery),
    )

    // CR 106.1b, 106.7: any type, colorless too (AsCouldProduce; played by RnaFixesScenariosTest), so the audit (unsure) is a false alarm
    @Test
    fun nagaVitalist() = card(
        name = "Asp Tender",
        cost = "{1}{G}",
        type = "Creature — Snake Druid",
        pt = "1/2",
        text = "{T}: Add one mana of any type that a land you control could produce.",
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.AsCouldProduce(and(land, you), n(1)))),
    )

    // CR 605.1a, 105.4
    @Test
    fun paintedBluffs() = card(
        name = "Ochre Cliffs",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap), add(anyOneColor(1))),
    )

    // CR 605.1a, 122.1, 602.5b (activate only if); audit (unsure) false alarm: a Choose without combination is one color for all its mana
    @Test
    fun pyramidOfThePantheon() = card(
        name = "Ziggurat of the Many",
        cost = "{1}",
        type = "Artifact",
        text = """
            {2}, {T}: Add one mana of any color. Put a brick counter on this artifact.
            {T}: Add three mana of any one color. Activate only if there are three or more brick counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), add(anyOneColor(1)), counters(Objects.Self, 1, brick)),
        activated(cost(tap), add(anyOneColor(3)), rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(brick, atLeast = 3)))),
    )

    // CR 118.8, 608.2h (the sacrificed creature's last known power)
    @Test
    fun fling() = card(
        name = "Toss Aside",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Toss Aside deals damage equal to the sacrificed creature's power to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget)),
    )

    // CR 118.8, 701.9a
    @Test
    fun tormentingVoice() = card(
        name = "Whispered Torment",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    // CR 508.1c, 509.1b: "unless you have one or fewer cards in hand" = while two or more are in it
    @Test
    fun hazoretTheFervent() = card(
        name = "Sekhara the Ardent",
        cost = "{3}{R}",
        type = "Legendary Creature — God",
        pt = "5/4",
        text = """
            Indestructible, haste
            Sekhara can't attack or block unless you have one or fewer cards in hand.
            {2}{R}, Discard a card: Sekhara deals 2 damage to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        Keyword.Haste,
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any),
            condition = Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 2)),
        activated(cost(mana("{2}{R}"), discardACard), damage(2, eachOpponent)),
    )

    // CR 508.1c, 509.1b; CR 608.2d: the land is chosen as the ability resolves, after the draw
    @Test
    fun kefnetTheMindful() = card(
        name = "Ibisar the Thoughtful",
        cost = "{2}{U}",
        type = "Legendary Creature — God",
        pt = "5/5",
        text = """
            Flying, indestructible
            Ibisar can't attack or block unless you have seven or more cards in hand.
            {3}{U}: Draw a card, then you may return a land you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Indestructible,
        idleUnless(Condition.Compare(Value.HandSize(Players.You), Comparison.AtLeast, n(7))),
        activated(manaCost("{3}{U}"), draw(1), Step.Choose(Choice.Objects(and(land, you), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 508.1c, 509.1b, 111.4
    @Test
    fun oketraTheTrue() = card(
        name = "Bastara the Loyal",
        cost = "{3}{W}",
        type = "Legendary Creature — God",
        pt = "3/6",
        text = """
            Double strike, indestructible
            Bastara can't attack or block unless you control at least three other creatures.
            {3}{W}: Create a 1/1 white Warrior creature token with vigilance.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        Keyword.Indestructible,
        idleUnless(Condition.Exists(and(another, creature, you), atLeast = 3)),
        activated(manaCost("{3}{W}"), create(creatureToken("Warrior", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Vigilance)))),
    )

    // CR 508.1c, 509.1b, 115.1, 611.2a
    @Test
    fun rhonasTheIndomitable() = card(
        name = "Kobraxis the Unyielding",
        cost = "{2}{G}",
        type = "Legendary Creature — God",
        pt = "5/5",
        text = """
            Deathtouch, indestructible
            Kobraxis can't attack or block unless you control another creature with power 4 or greater.
            {2}{G}: Another target creature gets +2/+0 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        Keyword.Indestructible,
        idleUnless(Condition.Exists(and(another, creature, power(Comparison.AtLeast, 4), you), atLeast = 1)),
        activated(manaCost("{2}{G}"), pump(target("creature"), 2, 0, has(Keyword.Trample)), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 508.1c, 513.1
    @Test
    fun sandwurmConvergence() = card(
        name = "Wurmsand Confluence",
        cost = "{6}{G}{G}",
        type = "Enchantment",
        text = """
            Creatures with flying can't attack you or planeswalkers you control.
            At the beginning of your end step, create a 5/5 green Wurm creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantAttack(target = Recipients(objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), you)), players = Players.You)),
            affects = Objects.Each(and(creature, kw(Keyword.Flying.kind)))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), create(creatureToken("Wurm", listOf(Color.Green), 5, 5))),
    )
}
