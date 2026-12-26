package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 02: Food (CR 111.10b) made, sacrificed and counted by the cards. */
class EldChunk02FoodTest {
    private val sacrificeTwoFoods = CostPart.Sacrifice(CostObjects.Choose(aFood, count = n(2)))
    private val giant = creatureToken("Giant", listOf(Color.Green), 7, 7)

    // CR 603.2 (one ability, two events), 603.10a (dies looks back), 701.9 (discard), 111.10b
    @Test
    fun barteredOx() = card(
        name = "Bartered Ox",
        cost = "{3}{W}",
        type = "Creature — Ox",
        pt = "3/3",
        text = "When this creature dies and when you discard this card, create a Food token. (It's an artifact with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.Discard(ObjectFilter.Is(Objects.Self), PlayerFilter.You))),
            createFood),
    )

    // CR 102.2 (opponents), 111.10b, 602.5 (a cost sacrificing another permanent)
    @Test
    fun gluttonousOgre() = card(
        name = "Gluttonous Ogre",
        cost = "{2}{B}{G}",
        type = "Creature — Troll",
        pt = "3/3",
        text = """
            Trample
            When this creature enters, create a number of Food tokens equal to the number of opponents you have. (Food tokens are artifacts with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            {1}{G}, Sacrifice another nonland permanent: This creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, create(food, Value.CountPlayers(Players.Each(PlayerFilter.Opponent)))),
        activated(cost(mana("{1}{G}"), sacrificeA(and(another, nonland, permanentFilter))), pump(Objects.Self, 2, 2)),
    )

    // CR 701.21 (sacrifice triggers), 118.12 (optional payment), 701.20, 701.20e (look, reveal, rest on the bottom)
    @Test
    fun trailOfBreadcrumbs() = card(
        name = "Trail of Breadcrumbs",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            When this enchantment enters, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            Whenever you sacrifice a Food, you may pay {1}. If you do, look at the top two cards of your library. You may reveal a permanent card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, createFood),
        triggered(on(EventPattern.Sacrifice(and(aFood, you))),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(permanentCard, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
                Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand))),
                Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1))))),
    )

    // CR 716 (Adventure), 111.10b
    @Test
    fun curiousPair() = cardFaces(Layout.Adventure,
        card(name = "Curious Twins", cost = "{1}{G}", type = "Creature — Human Peasant", pt = "1/3") to none,
        card(name = "Treats for All", cost = "{G}", type = "Sorcery — Adventure",
            text = "Create a Food token. (Then exile this card. You may cast the creature later from exile. A Food token is an artifact with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
        ) to abilities(spell(createFood)),
    )

    // CR 603.4 (intervening if), 601.2 (cast from hand), 113.6m (graveyard ability), 602.5d
    @Test
    fun feastingTrollQueen() = card(
        name = "Feasting Troll Queen",
        cost = "{2}{G}{G}{G}{G}",
        type = "Creature — Troll Noble",
        pt = "7/6",
        text = """
            Vigilance, trample
            When this creature enters, if you cast it from your hand, create three Food tokens. (They're artifacts with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            Sacrifice three Foods: Return this card from your graveyard to the battlefield. Activate only during your turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Trample,
        triggered(entersSelf, create(food, n(3)), interveningIf = Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You)),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(aFood, count = n(3)))), move(Objects.Self, Zone.Battlefield, postBind = "returned"),
            rules = anyTime.copy(condition = Condition.YourTurn)),
    )

    // CR 702.9b (flying), 111.10b
    @Test
    fun feedThePigeon() = card(
        name = "Feed the Pigeon",
        cost = "{1}{G}",
        type = "Instant",
        text = "Feed the Pigeon deals 5 damage to target creature with flying. Create a Food token. (It's an artifact with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
    ) parsesTo abilities(
        spell(damage(5, toObjects(target("creature"))), createFood, targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
    )

    // CR 613.4c (a static +0/+1 for your creatures), 111.10b
    @Test
    fun fortifyingStores() = card(
        name = "Fortifying Stores",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            Creatures you control get +0/+1.
            When this enchantment enters, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
        """,
    ) parsesTo abilities(
        static(pt(0, 1), affects = Objects.Each(and(creature, you))),
        triggered(entersSelf, createFood),
    )

    // CR 118.12 (an optional sacrifice and "otherwise"), 111.10b
    @Test
    fun giantAppetite() = card(
        name = "Giant Appetite",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "You may sacrifice two Foods. If you do, create a 7/7 green Giant creature token. Otherwise, create three Food tokens. (They're artifacts with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
    ) parsesTo abilities(
        spell(
            Step.Pay(cost(sacrificeTwoFoods), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(giant), otherwise = listOf(create(food, n(3))))),
    )

    // CR 602.2 (two abilities, one {T}), 605.1a (a mana ability), 106.1b
    @Test
    fun gildedGander() = card(
        name = "Gilded Gander",
        cost = "{G}",
        type = "Creature — Bird",
        pt = "0/2",
        text = """
            Flying
            When this creature enters, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            {1}{G}, {T}: Create a Food token.
            {T}, Sacrifice a Food: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, createFood),
        activated(cost(mana("{1}{G}"), tap), createFood),
        activated(cost(tap, sacrificeA(aFood)), add(anyOneColor(1))),
    )

    // CR 614.1c (enters tapped unless), 603.6a, 603.10, 205.3i (Forest subtype), 111.10b
    @Test
    fun cottageOfSweets() = card(
        name = "Cottage of Sweets",
        cost = null,
        type = "Land — Forest",
        text = """
            ({T}: Add {G}.)
            This land enters tapped unless you control three or more other Forests.
            When this land enters untapped, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped)),
            condition = Condition.Not(Condition.Exists(and(another, sub("Forest"), you), atLeast = 3))),
        Ability.Triggered(on(EventPattern.ZoneChange(and(ObjectFilter.Is(Objects.Self), not(tapped)), to = Zone.Battlefield)), Instructions(steps = listOf(createFood))),
    )

    // CR 606.4 (loyalty abilities), 111.10b, 613.1d (type change), 205.1a (becomes a creature: replaces card types), 613.4b, 701.12a (exchange)
    @Test
    fun okoTrickster() = card(
        name = "Oko, Trickster of Crowns",
        cost = "{1}{G}{U}",
        type = "Legendary Planeswalker — Oko",
        loyalty = "4",
        text = """
            [+2]: Create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            [+1]: Target artifact or creature loses all abilities and becomes a green Elk creature with base power and toughness 3/3.
            [−5]: Exchange control of target artifact or creature you control and target creature an opponent controls with power 3 or less.
        """,
    ) parsesTo abilities(
        loyalty(2, createFood),
        loyalty(1, doing(Effect.ApplyMechanics(
            mechanics = listOf(
                Mechanic.LoseAbilities(),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Green))),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elk"))), replaceTypes = true, replaceSubtypes = true),
                Mechanic.SetPowerToughness(power = n(3), toughness = n(3))),
            affects = Affected.Objects(target("permanent")),
            duration = Duration.Indefinitely)),
            targets = listOf(slot("permanent", or(artifact, creature)))),
        loyalty(-5, doing(Effect.ExchangeControl(target("permanent"), target("creature"))),
            targets = listOf(slot("permanent", and(or(artifact, creature), you)), slot("creature", and(creature, opponents, power(Comparison.AtMost, 3))))),
    )

    // CR 508.1m / 509.1 (attacks or blocks), 118.12? no: CR 602.1 (sacrifice cost), 111.10b
    @Test
    fun savvyForager() = card(
        name = "Savvy Forager",
        cost = "{1}{B}{G}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = """
            Whenever this creature attacks or blocks, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            Sacrifice two Foods: Draw a card.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), attacker = ObjectFilter.Any))), createFood),
        activated(cost(sacrificeTwoFoods), draw(1)),
    )

    // CR 701.21 (each player sacrifices, of their choice), 111.10b
    @Test
    fun feastOfDeath() = card(
        name = "Feast of Death",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Each player sacrifices three creatures of their choice. You create three Food tokens. (They're artifacts with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(3), n(3)), bind = "sacrificed", chooser = Players.Bound("player")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))),
            create(food, n(3))),
    )

    // CR 602.1 (cost: tap, sacrifice, mana), 119.3 (lose life)
    @Test
    fun temptingWarlock() = card(
        name = "Tempting Warlock",
        cost = "{2}{B}",
        type = "Creature — Human Warlock",
        pt = "1/3",
        text = """
            When this creature enters, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            {2}, {T}, Sacrifice a Food: Target player loses 3 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, createFood),
        activated(cost(mana("{2}"), tap, sacrificeA(aFood)), loseLife(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 111.10b, 111.4 (a token with an ability), 603.10a (dies)
    @Test
    fun boarsQuarry() = card(
        name = "Boars' Quarry",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = "Create three 1/1 green Boar creature tokens with \"When this token dies, create a Food token.\" (A Food token is an artifact with \"{2}, {T}, Sacrifice this token: You gain 3 life.\")",
    ) parsesTo abilities(
        spell(create(creatureToken("Boar", listOf(Color.Green), 1, 1, listOf(triggered(diesSelf, createFood))), n(3))),
    )
}
