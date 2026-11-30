package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 02: boast (CR 702.142). Invented names, the real cards' oracle text. */
class KhmChunk02BoastTest {
    private val reminder = "(Activate only if this creature attacked this turn and only once each turn.)"

    // CR 702.142a (boast), 613.4b (base power set in layer 7b), 608.2h (the number is found as it resolves)
    @Test
    fun arniLikeBerserker() = card(
        name = "Brokenhelm Berserker", cost = "{2}{R}", type = "Legendary Creature — Human Berserker", pt = "3/3",
        text = """
            Haste
            Boast — {1}: You may have Brokenhelm Berserker's base power become 1 plus the greatest power among other creatures you control until end of turn. $reminder
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        boast("{1}", Step.May(listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.SetPowerToughness(
            Value.Sum(listOf(n(1), Value.Of(NumericProperty.Power, Objects.Each(and(another, creature, you)), Combine.Greatest))), null)),
            Affected.Objects(Objects.Self), Duration.EndOfTurn))), player = Players.You)),
    )

    // CR 702.142a, 601.2f (cost reductions count as the ability is activated), 702.142b-ish: only the boast abilities you activate
    @Test
    fun dragonkinBerserker() = card(
        name = "Wyrmkin Berserker", cost = "{1}{R}", type = "Creature — Human Berserker", pt = "2/2",
        text = """
            First strike
            Boast abilities you activate cost {1} less to activate for each Dragon you control.
            Boast — {4}{R}: Create a 5/5 red Dragon creature token with flying. $reminder
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(label = AbilityLabel.Boast), you),
            CostChange.Less(ManaCost.parse("{1}")!!, count(and(sub("Dragon"), you))))),
        boast("{4}{R}", create(creatureToken("Dragon", listOf(Color.Red), 5, 5, listOf(Keyword.Flying)))),
    )

    // CR 702.142a, 701.23 (the targeted player searches their own library), 701.24 (shuffle), 401.1 (the found card goes on top)
    @Test
    fun varragothLike() = card(
        name = "Bloodsky Tutor", cost = "{2}{B}", type = "Legendary Creature — Demon Rogue", pt = "2/3",
        text = """
            Deathtouch
            Boast — {1}{B}: Target player searches their library for a card, then shuffles and puts that card on top. $reminder
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        boast("{1}{B}",
            Step.Do(Effect.Search(Players.Target("player"), cardFilter, bind = "found", max = n(1), zones = listOf(Zone.Library), searcher = Players.Target("player"))),
            Step.Do(Effect.Shuffle(Players.Target("player"), except = Objects.Bound("found"))),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Library, libraryPosition = 0))),
            targets = listOf(targetPlayer)),
    )

    // CR 702.142a, 701.21 (untap), 122.1 (counter)
    @Test
    fun axgardBraggart() = card(
        name = "Hearthguard Braggart", cost = "{3}{W}", type = "Creature — Dwarf Warrior", pt = "3/3",
        text = "Boast — {1}{W}: Untap this creature. Put a +1/+1 counter on it. $reminder",
    ) parsesTo abilities(boast("{1}{W}", untapIt(Objects.Self), counters(Objects.Self)))

    // CR 702.142a, 613.4c (+1/+1 for creatures you control until end of turn)
    @Test
    fun battershieldWarrior() = card(
        name = "Shieldbreaker Warrior", cost = "{2}{W}", type = "Creature — Human Warrior", pt = "2/2",
        text = "Boast — {1}{W}: Creatures you control get +1/+1 until end of turn. $reminder",
    ) parsesTo abilities(boast("{1}{W}", pump(Objects.Each(and(creature, you)), 1, 1)))

    // CR 702.142a, 400.3 (to its owner's hand)
    @Test
    fun draugrRecruiter() = card(
        name = "Barrow Recruiter", cost = "{3}{B}", type = "Creature — Zombie Cleric", pt = "3/3",
        text = "Boast — {3}{B}: Return target creature card from your graveyard to your hand. $reminder",
    ) parsesTo abilities(boast("{3}{B}", move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))))

    // CR 702.142a, 119.3 / 119.1 (life loss and gain)
    @Test
    fun duskwielder() = card(
        name = "Gloomwielder", cost = "{B}", type = "Creature — Elf Berserker", pt = "1/2",
        text = "Boast — {1}: Target opponent loses 1 life and you gain 1 life. $reminder",
    ) parsesTo abilities(boast("{1}",
        Step.Do(Effect.LoseLife(Players.Target("opponent"), n(1))), gainLife(1), targets = listOf(targetOpponent)))

    // CR 702.142a, 702.11e (hexproof from planeswalkers), 701.21 (sacrifice as a cost), 701.21a (each opponent chooses and sacrifices, in turn order, CR 101.4)
    @Test
    fun eradicatorValkyrie() = card(
        name = "Doomsong Valkyrie", cost = "{2}{B}{B}", type = "Creature — Angel Berserker", pt = "4/3",
        text = """
            Flying, lifelink, hexproof from planeswalkers
            Boast — {1}{B}, Sacrifice a creature: Each opponent sacrifices a creature or planeswalker. $reminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        Keyword.HexproofFrom(ObjectFilter.Type(CardType.Planeswalker)),
        boast("{1}{B}", Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
            Step.Choose(Choice.Objects(and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))),
                n(1), n(1)), bind = "sacrificed", chooser = Players.Bound("opponent")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true),
            costParts = listOf(sacrificeA(creature))),
    )

    // CR 702.142a, 111.1 (token creation)
    @Test
    fun fearlessLiberator() = card(
        name = "Brazen Liberator", cost = "{1}{R}", type = "Creature — Dwarf Berserker", pt = "2/1",
        text = "Boast — {2}{R}: Create a 2/1 red Dwarf Berserker creature token. $reminder",
    ) parsesTo abilities(boast("{2}{R}", create(creatureToken("Dwarf Berserker", listOf(Color.Red), 2, 1))))

    // CR 702.142a, 613.4c (+2/+0 until end of turn)
    @Test
    fun fearlessPup() = card(
        name = "Brazen Pup", cost = "{R}", type = "Creature — Wolf", pt = "1/1",
        text = """
            First strike
            Boast — {2}{R}: This creature gets +2/+0 until end of turn. $reminder
        """,
    ) parsesTo abilities(Keyword.FirstStrike, boast("{2}{R}", pump(Objects.Self, 2, 0)))

    // CR 702.142a, 701.21 (tap)
    @Test
    fun goldmawChampion() = card(
        name = "Hearthmaw Champion", cost = "{2}{W}", type = "Creature — Dwarf Warrior", pt = "2/3",
        text = "Boast — {1}{W}: Tap target creature. $reminder",
    ) parsesTo abilities(boast("{1}{W}", tapIt(target("creature")), targets = listOf(slot("creature", creature))))

    // CR 702.142a, 120.3 (damage to any target)
    @Test
    fun hagiMob() = card(
        name = "Hagmoor Mob", cost = "{4}{R}", type = "Creature — Troll Berserker", pt = "5/4",
        text = "Boast — {1}{R}: This creature deals 1 damage to any target. $reminder",
    ) parsesTo abilities(boast("{1}{R}", damage(1, toAny), targets = listOf(anyTarget)))

    // CR 702.142a, 701.23 (search, reveal), 701.24 (shuffle)
    @Test
    fun horizonSeeker() = card(
        name = "Skyline Seeker", cost = "{2}{G}", type = "Creature — Human Warrior", pt = "3/2",
        text = "Boast — {1}{G}: Search your library for a basic land card, reveal it, put it into your hand, then shuffle. $reminder",
    ) parsesTo abilities(boast("{1}{G}", search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle))

    // CR 702.142a, 406.3 (exile), 601.2a / 305.1 (playing the exiled card this turn)
    @Test
    fun tuskeriFirewalker() = card(
        name = "Tuskmoor Firewalker", cost = "{2}{R}", type = "Creature — Human Berserker", pt = "3/2",
        text = "Boast — {1}: Exile the top card of your library. You may play that card this turn. $reminder",
    ) parsesTo abilities(boast("{1}",
        Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
        Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
            Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))))

    // CR 702.142a, 111.1 (token creation)
    @Test
    fun usherOfTheFallen() = card(
        name = "Usher of the Lost", cost = "{W}", type = "Creature — Spirit Warrior", pt = "2/1",
        text = "Boast — {1}{W}: Create a 1/1 white Human Warrior creature token. $reminder",
    ) parsesTo abilities(boast("{1}{W}", create(creatureToken("Human Warrior", listOf(Color.White), 1, 1))))
}
