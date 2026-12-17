package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 13: must-attack and must-block, counters, reflexive trigger, reveal, search, set power/toughness, an extra trigger, untap. */
class M20Chunk13AttackBlockCountersSearchTest {
    private val found = Objects.Bound("found")
    private val opponentLostLife = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 508.1d (attacks each combat if able)
    @Test
    fun attacksEachCombat() = card(
        name = "Cragbound Brute", cost = "{4}{R}", type = "Creature — Ogre Berserker", pt = "6/5",
        text = "This creature attacks each combat if able.",
    ) parsesTo abilities(static(Mechanic.MustAttack()))

    // CR 509.1c (all creatures able to block it do so)
    @Test
    fun allCreaturesAbleToBlockItDoSo() = card(
        name = "Lure Hart", cost = "{3}{G}", type = "Creature — Elk", pt = "2/2",
        text = "All creatures able to block this creature do so.",
    ) parsesTo abilities(static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)))

    // CR 122.1, 602.2: another target creature with flying
    @Test
    fun counterOnAnotherFlyingCreature() = card(
        name = "Skyward Cleric", cost = "{4}{W}{W}", type = "Creature — Angel", pt = "4/4",
        text = """
            Flying
            {3}{W}: Put a +1/+1 counter on another target creature with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{3}{W}")), counters(target("creature")),
            targets = listOf(slot("creature", and(another, creature, kw(Keyword.Flying))))),
    )

    // CR 603.2, 122.1; 700.4 (dies), 603.10a: the counter on this creature when the other one was an Elemental
    @Test
    fun counterOnAnotherElementalAndOnDeath() = card(
        name = "Thicket Sprout", cost = "{2}{G}", type = "Creature — Elemental", pt = "3/2",
        text = """
            When this creature enters, put a +1/+1 counter on another target Elemental you control.
            Whenever another creature you control dies, you gain 1 life. If that creature was an Elemental, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("Elemental")), targets = listOf(slot("Elemental", and(another, sub("Elemental"), you)))),
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            gainLife(1),
            ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), sub("Elemental")), counters(Objects.Self))),
    )

    // CR 603.4 (intervening if), 119.3
    @Test
    fun endStepCounterIfOpponentLostLife() = card(
        name = "Gloomfang Stalker", cost = "{1}{B}{B}", type = "Creature — Vampire", pt = "1/1",
        text = """
            Flying
            At the beginning of your end step, if an opponent lost life this turn, put a +1/+1 counter on this creature. (Damage causes loss of life.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), counters(Objects.Self), interveningIf = opponentLostLife),
    )

    // CR 700.4, 603.10a, 122.1
    @Test
    fun diesPutsCounterOnTargetCreature() = card(
        name = "Dutiful Watchman", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "3/2",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            When this creature dies, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(diesSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 119.1, 122.1, 611.3a (double strike while 25 or more life)
    @Test
    fun counterOnLifeGainAndDoubleStrikeAtTwentyFive() = card(
        name = "Gleamblade Squire", cost = "{3}{W}", type = "Creature — Human Knight", pt = "3/3",
        text = """
            Whenever you gain life, put a +1/+1 counter on this creature.
            As long as you have 25 or more life, this creature has double strike. (It deals both first-strike and regular combat damage.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self)),
        static(has(Keyword.DoubleStrike), condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, n(25))),
    )

    // CR 119.3 (lose life), "the first time each turn" = nthThisTurn 1
    @Test
    fun counterOnFirstLifeLossEachTurn() = card(
        name = "Spiteful Warlord", cost = "{4}{B}", type = "Creature — Orc Warrior", pt = "4/4",
        text = "Whenever you lose life for the first time each turn, put a +1/+1 counter on this creature. (Damage causes loss of life.)",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.LoseLife(PlayerFilter.You)), nthThisTurn = 1), counters(Objects.Self)),
    )

    // CR 306.5d (loyalty abilities), 701.20a (reveal until), 401.4 (random order), 613.4c, 611.2a
    @Test
    fun planeswalkerCountersRevealUntilAndPump() = card(
        name = "Wilda, Grove Warden", cost = "{4}{G}{G}", type = "Legendary Planeswalker — Wilda", loyalty = "3",
        text = """
            [+1]: Put three +1/+1 counters on up to one target creature.
            [−1]: Reveal cards from the top of your library until you reveal a creature card. Put that card into your hand and the rest on the bottom of your library in a random order.
            [−6]: Target creature gets +10/+10 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creature"), 3), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-1,
            doing(Effect.RevealUntil(creature, Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(found, Zone.Hand),
            Step.Do(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-6, pump(target("creature"), 10, 10, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.12 (reflexive), 701.21 (sacrifice), 700.4
    @Test
    fun sacrificeThenDestroyAndReturnOnDeath() = card(
        name = "Midnight Reaper Knight", cost = "{2}{B}{B}{B}", type = "Creature — Elemental Knight", pt = "4/5",
        text = """
            Lifelink
            When this creature enters, you may sacrifice another creature. When you do, destroy target creature an opponent controls.
            When this creature dies, return target creature card with mana value 3 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf, Step.Pay(cost(sacrificeA(and(another, creature))), mandatory = false, payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(destroy(target("creature")), targets = listOf(slot("creature", and(creature, opponents)))))),
        triggered(diesSelf, move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 701.20a (reveal), 401.4: the Goblin cards go to hand, the rest on the bottom
    @Test
    fun revealTopFourGoblinsToHand() = card(
        name = "Gobbo Taskmaster", cost = "{3}{R}", type = "Creature — Goblin", pt = "2/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            When this creature enters, reveal the top four cards of your library. Put all Goblin cards revealed this way into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.LibraryCards(of = Players.You, count = n(4), fromTop = true), bind = "seen")),
            move(Objects.Where(Objects.Bound("seen"), sub("Goblin")), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), sub("Goblin"))), Zone.Library, position = -1)),
    )

    // CR 701.23b (and/or: the zones searched are chosen), 701.24d (shuffle only if the library was searched)
    @Test
    fun searchLibraryAndOrGraveyardForNamedCard1() = card(
        name = "Mossy Stag", cost = "{3}{G}{G}", type = "Creature — Elk Spirit", pt = "3/3",
        text = """
            Trample
            When this creature enters, you may search your library and/or graveyard for a card named Tessa, Grove Keeper, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Tessa, Grove Keeper"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(found, Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23b, 701.24d
    @Test
    fun searchLibraryAndOrGraveyardForNamedCard2() = card(
        name = "Dawnmane Gryphon", cost = "{3}{W}{W}", type = "Creature — Griffin", pt = "3/2",
        text = """
            Flying, vigilance
            When this creature enters, you may search your library and/or graveyard for a card named Ordell, Bright Leader, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Ordell, Bright Leader"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(found, Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23b, 701.24d
    @Test
    fun searchLibraryAndOrGraveyardForNamedCard3() = card(
        name = "Bloodline Guide", cost = "{3}{B}{B}", type = "Creature — Vampire", pt = "4/2",
        text = "When this creature enters, you may search your library and/or graveyard for a card named Vorik, Night Lord, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Vorik, Night Lord"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(found, Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23b, 701.24d
    @Test
    fun searchLibraryAndOrGraveyardForNamedCard4() = card(
        name = "Cloudsong Harbinger", cost = "{3}{U}{U}", type = "Creature — Bird", pt = "2/4",
        text = """
            Flying
            When this creature enters, you may search your library and/or graveyard for a card named Lian, Celestial Wind, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Lian, Celestial Wind"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(found, Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23 (up to two with different names), 701.24
    @Test
    fun searchTwoCreaturesWithDifferentNames() = card(
        name = "Twin Summons", cost = "{3}{G}{G}", type = "Instant",
        text = "Search your library for up to two creature cards with different names, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, creature, max = n(2), reveal = true, zones = listOf(Zone.Library), differentNames = true, bind = "found", searcher = Players.You)),
            move(found, Zone.Hand),
            shuffle),
    )

    // CR 604.3, 208.2 (a characteristic-defining power), 111.1 (token)
    @Test
    fun powerEqualToCreaturesAndSoldierToken() = card(
        name = "Oakheart Marshal", cost = "{1}{G}{W}", type = "Creature — Treefolk Soldier", pt = "*/5",
        text = """
            Oakheart Marshal's power is equal to the number of creatures you control.
            {3}{G}{W}: Create a 1/1 white Soldier creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(count(creatureYouControl), null), characteristicDefining = true),
        activated(cost(mana("{3}{G}{W}")), create(soldier)),
    )

    // CR 603.2d (triggers an additional time), 603.6a
    @Test
    fun enteringTriggersAnAdditionalTime() = card(
        name = "Swampwood Horror", cost = "{2}{B}{G}{U}", type = "Legendary Creature — Elemental Horror", pt = "3/5",
        text = """
            Deathtouch, lifelink
            If a permanent entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch, Keyword.Lifelink,
        static(Mechanic.TriggersAdditionalTime(EventPattern.ZoneChange(permanentFilter, to = Zone.Battlefield), and(permanentFilter, you))),
    )

    // CR 701.26b (untap), 702.19 / 509.1b (can't be blocked)
    @Test
    fun untapAnotherArtifactAndUnblockable() = card(
        name = "Skeleton Lockpick", cost = "{1}", type = "Artifact",
        text = """
            {1}, {T}: Untap another target artifact.
            {3}, {T}: Target creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), untapIt(target("artifact")), targets = listOf(slot("artifact", and(another, artifact)))),
        activated(cost(mana("{3}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 701.26b, 205.1b (still a land), 611.2b (as long as it remains on the battlefield)
    @Test
    fun untapLandAndItBecomesACreature() = card(
        name = "Greenroot Colossus", cost = "{4}{G}{G}", type = "Creature — Elemental", pt = "5/5",
        text = "{G}{G}{G}{G}{G}: Untap target land you control. It becomes a 5/5 Elemental creature with haste. It's still a land. (This effect lasts as long as that land remains on the battlefield.)",
    ) parsesTo abilities(
        activated(cost(mana("{G}{G}{G}{G}{G}")),
            untapIt(target("land")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(5), n(5)), has(Keyword.Haste)), Affected.Objects(target("land")), Duration.Indefinitely)),
            targets = listOf(slot("land", and(land, you)))),
    )
}
