package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 16: power and toughness changes, moving cards, counters, enters-tapped and enters-with-counter replacements, reveal, set power and toughness, tap costs. Invented names, the real cards' oracle text. */
class MidChunk16ModifyPtMovePutCountersReplacementRevealSetPtTapTest {
    private val opponentLostLife = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)
    private val entersTappedUnlessTwoOtherLands = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersTapped)), condition = Condition.Not(Condition.Exists(and(another, land, you), atLeast = 2)))
    private val entersWithCounterIfOpponentLostLife = Ability.Static(
        listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
        affects = Affected.Objects(Objects.Self),
        condition = opponentLostLife,
    )
    private fun loyalty(amount: Int, vararg steps: Step) =
        Ability.Activated(Cost(listOf(CostPart.Loyalty(Value.Fixed(amount)))), Instructions(steps = steps.toList()), anyTime)
    private val cardInAGraveyard = and(cardFilter, inZone(Zone.Graveyard))
    private val anyColorMana = Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))
    private fun exileUpToOneFromAGraveyard() = move(target("card"), Zone.Exile, postBind = "exiled")
    private val oneGraveyardCard = listOf(slot("card", cardInAGraveyard, min = 0))

    // CR 613.4c, 205.3 (a creature type): "other Zombies you control"
    @Test
    fun needleknitReaver() = card(
        name = "Needleknit Reaver", cost = "{U}{B}", type = "Creature — Zombie Soldier", pt = "2/3",
        text = "Other Zombies you control get +1/+0.",
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(another, sub("Zombie"), you))),
    )

    // CR 613.4c, 601.2f (cost reduction), 604.1; reaudit2: "from your graveyard" is a card you own (CR 400.3)
    @Test
    fun haughtyPhantom() = card(
        name = "Haughty Phantom", cost = "{2}{U}", type = "Creature — Spirit Knight", pt = "2/2",
        text = """
            Flying
            Other Spirits you control get +1/+1.
            Spells you cast from your graveyard cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Spirit"), you))),
        static(Mechanic.CostChange(
            what = and(spellFilter, you, ObjectFilter.WasCast(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)),
            change = CostChange.Less(mana = ManaCost.parse("{1}")!!, times = n(1)))),
    )

    // CR 106.1b, 605.1a (a mana ability), 106.5; exile up to one target card from a graveyard (CR 115.1d, 406.2)
    @Test
    fun waymarkerScarecrow() = card(
        name = "Waymarker Scarecrow", cost = "{4}", type = "Artifact Creature — Scarecrow", pt = "3/4",
        text = """
            When this creature enters, exile up to one target card from a graveyard.
            {2}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, exileUpToOneFromAGraveyard(), targets = oneGraveyardCard),
        activated(manaCost("{2}"), anyColorMana),
    )

    // CR 602.1, 118.1, 406.2, 121.1; 113.6b (works from the graveyard), 106.1b
    @Test
    fun gourdLamp() = card(
        name = "Gourd Lamp", cost = "{1}", type = "Artifact", text = """
            {1}, {T}, Sacrifice this artifact: Exile up to one target card from a graveyard. Draw a card.
            {1}, Exile this card from your graveyard: Add one mana of any color.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, sacrificeSelf), exileUpToOneFromAGraveyard(), draw(1), targets = oneGraveyardCard),
        activated(cost(mana("{1}"), CostPart.Exile(what = CostObjects.Self, from = Zone.Graveyard)), anyColorMana),
    )

    // CR 603.5 (an optional effect): the creature is chosen, up to one, as the trigger resolves (no target)
    @Test
    fun steadfastSkyhorse() = card(
        name = "Steadfast Skyhorse", cost = "{2}{W}", type = "Creature — Hippogriff", pt = "2/2",
        text = """
            Flash
            Flying
            When this creature enters, you may return another creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, creature, you), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 608.2d: the owner chooses top or bottom as it resolves; 111.1 (token), 702.147a (decayed)
    @Test
    fun tideTakesThem() = card(
        name = "Tide Takes Them", cost = "{3}{U}", type = "Instant",
        text = "Target creature's owner puts it on their choice of the top or bottom of their library. You create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.OwnerOf(target("creature"))),
            Step.If(Condition.Chose("position", "top"),
                then = listOf(move(target("creature"), Zone.Library, position = 0)),
                otherwise = listOf(move(target("creature"), Zone.Library, position = -1))),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.4 ("if you cast it": intervening if), 115.1d (up to two targets)
    @Test
    fun dawnboundSeraph() = card(
        name = "Dawnbound Seraph", cost = "{3}{W}{W}", type = "Creature — Angel", pt = "3/3",
        text = """
            Flying
            When this creature enters, if you cast it, return up to two target creature cards with mana value 2 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2)), min = 0, max = 2)),
            interveningIf = Condition.CastFrom(null, Objects.Self, by = PlayerFilter.You)),
    )

    // CR 603.2 (a trigger on another permanent entering), 122.1
    @Test
    fun gravebornVanguard() = card(
        name = "Graveborn Vanguard", cost = "{B}", type = "Creature — Zombie", pt = "1/1",
        text = "Whenever another Zombie you control enters, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Zombie"), you)), counters(Objects.Self)),
    )

    // CR 601.2d: the three counters are divided as the spell is cast, among one to three targets
    @Test
    fun shelterTheGrove() = card(
        name = "Shelter the Grove", cost = "{2}{G}{G}", type = "Instant",
        text = "Distribute three +1/+1 counters among one, two, or three target creatures you control.",
    ) parsesTo abilities(
        spell(doing(Effect.PutCounters(objects = target("creatures"), kind = p1p1, amount = Value.DividedShare)),
            targets = listOf(TargetSlot(name = "creatures", what = TargetKind.Objects(filter = and(creature, you)), min = n(1), max = n(3), divided = n(3)))),
    )

    // CR 700.4 (dies), 603.10a (looks back in time: "this creature or another creature you control")
    @Test
    fun marshalsScout() = card(
        name = "Marshal's Scout", cost = "{3}{W}", type = "Creature — Human Knight", pt = "2/4",
        text = "Whenever this creature or another creature you control dies, put a +1/+1 counter on target creature you control.",
    ) parsesTo abilities(
        triggered(dies(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))), counters(target("creature")),
            targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 603.6c (leaves the battlefield), 603.10a (looks back in time), 602.1 (remove counters as a cost), 115.1d (up to three targets)
    @Test
    fun murkgulp() = card(
        name = "Murkgulp, the Bogheap", cost = "{1}{G}{U}", type = "Legendary Creature — Ooze", pt = "3/3",
        text = """
            Trample
            Whenever a land card is put into your graveyard from anywhere, put a +1/+1 counter on Murkgulp.
            Remove three +1/+1 counters from Murkgulp: Return it to its owner's hand.
            When Murkgulp leaves the battlefield, return up to three target land cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(Trigger.On(EventPattern.ZoneChange(and(land, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard)), counters(Objects.Self)),
        activated(cost(CostPart.RemoveCounters(p1p1, n(3), from = CostObjects.Self)), move(Objects.Self, Zone.Hand)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), move(target("cards"), Zone.Hand),
            targets = listOf(slot("cards", inYourGraveyard(land), min = 0, max = 3))),
    )

    // CR 614.1c (enters with counters), 603.4 (intervening if), 608.2h; "each other Vampire you control enters with an additional counter"
    @Test
    fun crimsonCourtier() = card(
        name = "Crimson Courtier", cost = "{B}{R}", type = "Creature — Vampire Noble", pt = "2/2",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature enters, if an opponent lost life this turn, put a +1/+1 counter on each other Vampire you control.
            As long as an opponent lost life this turn, each other Vampire you control enters with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, counters(Objects.Each(and(another, sub("Vampire"), you))), interveningIf = opponentLostLife),
        Ability.Static(
            listOf(Mechanic.Replacement(EventPattern.ZoneChange(and(another, sub("Vampire"), you), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
            affects = Affected.Objects(Objects.Self),
            condition = opponentLostLife,
        ),
    )

    // CR 603.2 (leaves your graveyard, one or more), 700.4 (dies), 608.2h (its power as it last existed)
    @Test
    fun reedmossWisp() = card(
        name = "Reedmoss Wisp", cost = "{G}", type = "Creature — Treefolk Spirit", pt = "1/1",
        text = """
            Trample
            Whenever one or more cards leave your graveyard, put a +1/+1 counter on this creature.
            When this creature dies, you gain life equal to its power.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(Trigger.On(EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard), oneOrMore = true), counters(Objects.Self)),
        triggered(diesSelf, doing(Effect.GainLife(Players.You, power(Objects.Self)))),
    )

    // CR 614.1c (enters tapped), 305.1 (lands), 106.1b (mana of either colour)
    private fun checkLand(name: String, a: String, b: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped unless you control two or more other lands.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTappedUnlessTwoOtherLands, addEither(a, b))

    private fun addEither(a: String, b: String): Ability = activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1),
        colors = listOf(Color.of(a[0])!!, Color.of(b[0])!!).map { ColorRef.Literal(it) })), Players.You)))

    @Test fun hollowDunes() = checkLand("Hollow Dunes", "W", "U")
    @Test fun ashenRidgeline() = checkLand("Ashen Ridgeline", "B", "R")
    @Test fun fallowPasture() = checkLand("Fallow Pasture", "G", "W")
    @Test fun screeHollow() = checkLand("Scree Hollow", "R", "G")
    @Test fun drownedBog() = checkLand("Drowned Bog", "U", "B")

    // CR 614.1c, 700.4: "for each creature that died this turn"; xln chunk 06: each creature counts, several dying at once too (it encoded
    // the number of events, so a spell destroying two gave one counter)
    @Test
    fun carrionBrute() = card(
        name = "Carrion Brute", cost = "{2}{B}{G}", type = "Creature — Zombie Bear", pt = "4/3",
        text = """
            Trample
            This creature enters with a +1/+1 counter on it for each creature that died this turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, Value.EventsThisTurn(
                EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), Measure.Objects))))), affects = Affected.Objects(Objects.Self)),
    )

    // CR 614.1c, 119.3 (life lost this turn)
    @Test
    fun nightriderWarlord() = card(
        name = "Nightrider Warlord", cost = "{4}{R}", type = "Creature — Vampire Knight", pt = "5/4",
        text = """
            Trample
            This creature enters with a +1/+1 counter on it if an opponent lost life this turn.
        """,
    ) parsesTo abilities(Keyword.Trample, entersWithCounterIfOpponentLostLife)

    // CR 201.3 (a card name), 614.12 (as it enters), 602.5 (can't be activated), 605.1a (mana abilities exempt)
    @Test
    fun namingPin() = card(
        name = "Naming Pin", cost = "{1}", type = "Artifact", text = """
            As this artifact enters, choose a card name.
            Activated abilities of sources with the chosen name can't be activated unless they're mana abilities.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You, remember = true)))))),
        static(Mechanic.CantBeActivated(manaAbilities = false), affects = Objects.Each(and(ObjectFilter.RememberedName("name"), ObjectFilter.Or(listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard,
            Zone.Exile, Zone.Stack, Zone.Command).map { ObjectFilter.InZone(it) })))),
    )

    // CR 701.20a (reveal), 606.1 (loyalty abilities), 114.1 (emblem), 604.3 (the token's power and toughness), 402.2 (no maximum hand size)
    @Test
    fun thornAndEight() = card(
        name = "Thorn and Eight", cost = "{3}{G}{G}", type = "Legendary Planeswalker — Bramble", loyalty = "5",
        text = """
            [+1]: Reveal the top four cards of your library. Put all land cards revealed this way into your hand and the rest into your graveyard.
            [0]: Put any number of land cards from your hand onto the battlefield tapped.
            [−3]: Create a green Treefolk creature token with reach and "This token's power and toughness are each equal to the number of lands you control."
            [−8]: Return all permanent cards from your graveyard to your hand. You get an emblem with "You have no maximum hand size."
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            doing(Effect.Move(Objects.Where(Objects.Bound("seen"), land), Destination(Zone.Hand))),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), land)), Destination(Zone.Graveyard)))),
        loyalty(0,
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), min = n(0), max = null),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true)),
        loyalty(-3,
            create(TokenSpec.Defined(FaceDefinition("Treefolk Token", colorIndicator = listOf(Color.Green), types = listOf(CardType.Creature),
                subtypes = listOf(Subtype("Treefolk")), power = PrintedNumber.Star(), toughness = PrintedNumber.Star(), abilities = listOf(Keyword.Reach,
                static(Mechanic.SetPowerToughness(count(and(land, you)), count(and(land, you))), characteristicDefining = true)))))),
        loyalty(-8,
            move(Objects.Each(and(permanentCard, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))), Zone.Hand),
            doing(Effect.CreateEmblem(listOf(playerStatic(Mechanic.NoMaximumHandSize)), Players.You))),
    )

    // CR 604.3 (characteristic-defining ability), 205.2a (card types among cards in your graveyard), 513.1 (end step trigger)
    @Test
    fun devouringSlime() = card(
        name = "Devouring Slime", cost = "{3}{G}{G}", type = "Creature — Ooze", pt = "*/1+*",
        text = """
            Devouring Slime's power is equal to the number of card types among cards in your graveyard and its toughness is equal to that number plus 1.
            At the beginning of your end step, create a green Ooze creature token with "This token's power is equal to the number of card types among cards in your graveyard and its toughness is equal to that number plus 1."
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(types, Value.Sum(listOf(types, n(1)))), characteristicDefining = true),
        triggered(yourEndStep, create(TokenSpec.Defined(FaceDefinition("Ooze Token", colorIndicator = listOf(Color.Green), types = listOf(CardType.Creature),
            subtypes = listOf(Subtype("Ooze")), power = PrintedNumber.Star(), toughness = PrintedNumber.Star(), abilities = listOf(
                static(Mechanic.SetPowerToughness(tokenTypes, Value.Sum(listOf(tokenTypes, n(1)))), characteristicDefining = true)))))),
    )
    private val types = Value.CountDistinct(Objects.Each(inYourGraveyard()), SharedQuality.CardType)
    private val tokenTypes = types

    // CR 118.3, 701.26a (tap): the cost taps three creatures you control (a cost is paid only by its controller's permanents); 602.1
    @Test
    fun stitchTamer() = card(
        name = "Stitch Tamer", cost = "{1}{U}", type = "Creature — Human Wizard", pt = "2/1",
        text = "Tap three untapped creatures you control: Tap target creature.",
    ) parsesTo abilities(
        activated(cost(CostPart.TapObjects(CostObjects.Choose(creature, n(3)))), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )
}
