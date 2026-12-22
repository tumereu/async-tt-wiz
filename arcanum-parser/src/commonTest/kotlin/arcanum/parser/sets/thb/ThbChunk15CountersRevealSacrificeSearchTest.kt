package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 15: put-counters, replacement, reveal, reveal-until, sacrifice, search, set-power/toughness and untap wordings. The invented names carry the oracle text of the real cards. */
class ThbChunk15CountersRevealSacrificeSearchTest {
    private val satyr = creatureToken("Satyr", listOf(Color.Red), 1, 1, abilities = listOf(static(Mechanic.CantBlock(ObjectFilter.Any))))

    private val youSacrifice: Trigger = on(EventPattern.Sacrifice(you))

    // CR 701.21a (sacrifice as a cost and a trigger), 120.3 (damage), 509.1c-style "can't block" effect (CR 611.2a)
    @Test
    fun goreSeeker() = card(
        name = "Gore Seeker", cost = "{1}{R}", type = "Creature — Satyr Berserker", pt = "1/1",
        text = """
            Whenever you sacrifice a permanent, put a +1/+1 counter on this creature.
            {1}{R}, {T}, Sacrifice a creature or enchantment: This creature deals 1 damage to target creature. That creature can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(youSacrifice, counters(Objects.Self)),
        activated(cost(mana("{1}{R}"), tap, sacrificeA(or(creature, enchantment))),
            damage(1, toObjects(target("creature"))),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 606.4 (loyalty), 122.1 (counters), 701.23 (search), 400.7, 701.24 (shuffle), 611.2 (until end of turn), 700.5 (devotion)
    @Test
    fun valdaUnbowedHero() = card(
        name = "Valda, Unbowed Hero", cost = "{2}{W}{W}{W}", type = "Legendary Planeswalker — Valda", loyalty = "5",
        text = """
            [+2]: Put a +1/+1 counter on each of up to two target creatures.
            [−2]: Search your library and/or graveyard for a card named Dawnlit Spearman and put it onto the battlefield. If you search your library this way, shuffle.
            [−8]: Until end of turn, creatures you control gain flying and get +X/+X, where X is your devotion to white.
        """,
    ) parsesTo abilities(
        loyalty(2, counters(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        loyalty(-2,
            doing(Effect.Search(Players.You, ObjectFilter.Named("Dawnlit Spearman"), max = n(1), zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Battlefield),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)),
        loyalty(-8, untilEndOfTurn(Objects.Each(creatureYouControl),
            Mechanic.GainAbilities(listOf(Keyword.Flying)),
            Mechanic.ModifyPowerToughness(Value.Devotion(listOf(Color.White), Players.You), Value.Devotion(listOf(Color.White), Players.You)))),
    )

    // CR 603.2 (draw trigger), 118.12 (pay as part of a resolution), 608.2c ("if you do"), 111.1 (token), 122.1
    @Test
    fun tidelessKraken() = card(
        name = "Tideless Kraken", cost = "{1}{U}{U}", type = "Creature — Kraken", pt = "2/3",
        text = "Whenever you draw a card, you may pay {1}. If you do, put a +1/+1 counter on this creature and create a 1/1 blue Tentacle creature token.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.Draw(PlayerFilter.You)),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid", mandatory = false),
            ifThen(Condition.Did("paid"), counters(Objects.Self),
                create(creatureToken("Tentacle", listOf(Color.Blue), 1, 1)))),
    )

    // CR 603.2 (upkeep trigger), 122.1 (counters on each other creature)
    @Test
    fun triumphsHerald() = card(
        name = "Triumph's Herald", cost = "{3}{W}{W}", type = "Creature — Human Cleric", pt = "3/3",
        text = "At the beginning of your upkeep, put a +1/+1 counter on each other creature you control.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), counters(Objects.Each(and(another, creatureYouControl)))),
    )

    // CR 106.12b (a replacement of the mana a permanent produces when tapped for mana), 614.1a
    @Test
    fun starbloomElder() = card(
        name = "Starbloom Elder", cost = "{4}{G}{G}{G}", type = "Enchantment Creature — Elemental", pt = "5/5",
        text = """
            Trample
            If you tap a permanent for mana, it produces three times as much of that mana instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.Tap(permanentFilter, forMana = true, by = PlayerFilter.You), modify = listOf(Modification.MultiplyAmount(3)))),
    )

    // CR 701.20a (reveal), 608.2c ("and/or"), 701.17a (graveyard), 400.3 (rest goes to the graveyard)
    @Test
    fun unyieldingChase() = card(
        name = "Unyielding Chase", cost = "{2}{G}", type = "Sorcery",
        text = "Reveal the top four cards of your library. You may put a creature card and/or a land card from among them into your hand. Put the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Choose(Choice.Objects(land, n(0), n(1), from = Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen"))), bind = "chosen second", chooser = Players.You),
            Step.Bind(Objects.Union(listOf(Objects.Bound("chosen"), Objects.Bound("chosen second"))), "picked both"),
            move(Objects.Bound("picked both"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("picked both")), Zone.Graveyard),
        ),
    )

    // CR 701.20 (reveal until), 701.21a, 118.12, 614.1 (rest on the bottom in a random order), 603.7
    @Test
    fun visionforgerShaman() = card(
        name = "Visionforger Shaman", cost = "{5}{R}", type = "Enchantment Creature — Minotaur Shaman", pt = "5/4",
        text = "At the beginning of your end step, you may pay {2}{R} and sacrifice a nonland permanent. If you do, reveal cards from the top of your library until you reveal a nonland permanent card. Put that card onto the battlefield and the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.Pay(cost(mana("{2}{R}"), sacrificeA(and(nonland, permanentFilter))), payer = Players.You, bind = "paid", mandatory = false),
            ifThen(Condition.Did("paid"),
                doing(Effect.RevealUntil(and(nonland, permanentCard), Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
                move(Objects.Bound("found"), Zone.Battlefield),
                doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))))),
    )

    // CR 700.2 (modes), 701.21a, 608.2d ("of their choice")
    @Test
    fun serpentsDraught() = card(
        name = "Serpent's Draught", cost = "{2}{B}", type = "Instant",
        text = """
            Choose one —
            • Target opponent sacrifices a creature of their choice.
            • Target opponent sacrifices an enchantment of their choice.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)), bind = "sacrificed", chooser = Players.Target("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))), targets = listOf(targetOpponent)),
            mode(Step.Choose(Choice.Objects(and(enchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)), bind = "sacrificed", chooser = Players.Target("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))), targets = listOf(targetOpponent)),
        ))),
    )

    private fun searchNamed(name: String, thenZone: Zone) = listOf(
        Step.May(listOf(
            doing(Effect.Search(Players.You, ObjectFilter.Named(name), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), thenZone),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You))

    // CR 701.23, 701.20, 701.24: searching two zones, shuffling only if the library was searched
    @Test
    fun dreamersForerunner() = card(
        name = "Dreamer's Forerunner", cost = "{3}{U}{B}", type = "Creature — Human Wizard", pt = "3/3",
        text = """
            Flash
            When this creature enters, you may search your library and/or graveyard for a card named Ilmera, Weaver of Fears, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(Keyword.Flash, triggered(entersSelf, *searchNamed("Ilmera, Weaver of Fears", Zone.Hand).toTypedArray()))

    @Test
    fun valdasDevotee() = card(
        name = "Valda's Devotee", cost = "{2}{W}{W}", type = "Creature — Human Soldier", pt = "3/3",
        text = "When this creature enters, you may search your library and/or graveyard for a card named Valda, Unbowed Hero, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(triggered(entersSelf, *searchNamed("Valda, Unbowed Hero", Zone.Hand).toTypedArray()))

    // CR 701.21a, 608.2c, 202.3 (mana value of the sacrificed enchantment), 400.7
    @Test
    fun crypticEmbodiment() = card(
        name = "Cryptic Embodiment", cost = "{2}{G}{U}", type = "Enchantment",
        text = "At the beginning of your end step, you may sacrifice another enchantment. If you do, search your library for a creature card with mana value equal to 1 plus the sacrificed enchantment's mana value, put that card onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.Pay(cost(sacrificeA(and(another, enchantment), preBind = "sacrificed")), payer = Players.You, bind = "paid", mandatory = false),
            ifThen(Condition.Did("paid"),
                search(and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(n(1), Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), Combine.Single))))),
                    reveal = false),
                move(Objects.Bound("found"), Zone.Battlefield),
                shuffle)),
    )

    // CR 701.23, 601.2f (cost reduction), 400.7; reaudit2: "from your graveyard" is a card you own (a card is only ever in its owner's
    // graveyard, CR 400.3), not one you cast from another player's graveyard
    @Test
    fun gravediggerLamia() = card(
        name = "Gravedigger Lamia", cost = "{4}{B}", type = "Enchantment Creature — Snake Lamia", pt = "4/4",
        text = """
            Lifelink
            When this creature enters, search your library for a card, put it into your graveyard, then shuffle.
            Spells you cast from your graveyard cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf, search(cardFilter), move(Objects.Bound("found"), Zone.Graveyard), shuffle),
        static(Mechanic.CostChange(
            what = and(spellFilter, you, ObjectFilter.WasCast(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)),
            change = CostChange.Less(mana = ManaCost.parse("{1}")!!, times = n(1)))),
    )

    @Test
    fun sunlordsWanderer() = card(
        name = "Sunlord's Wanderer", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "1/2",
        text = "When this creature enters, you may search your library for an Aura card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.Search(Players.You, sub("Aura"), max = n(1), reveal = true, zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
    )

    @Test
    fun sereneMentor() = card(
        name = "Serene Mentor", cost = "{2}{W}", type = "Sorcery",
        text = "Search your library for an enchantment card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(spell(search(enchantment, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle))

    // CR 714 (Sagas), 701.23, 111.1 (token), 119.1 (gain life)
    @Test
    fun theFoundingOfCorvos() = card(
        name = "The Founding of Corvos", cost = "{1}{W}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Search your library for a basic Plains card, reveal it, put it into your hand, then shuffle.
            II — Create a 0/4 colorless Wall artifact creature token with defender.
            III — You gain 2 life.
        """,
    ) parsesTo abilities(
        chapter(1, search(and(ObjectFilter.Super(Supertype.Basic), sub("Plains")), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
        chapter(2, create(creatureToken("Wall", emptyList(), 0, 4, abilities = listOf(Keyword.Defender), types = listOf(CardType.Artifact, CardType.Creature)))),
        chapter(3, gainLife(2)),
    )

    // CR 700.5 (devotion), 604.3 (characteristic-defining ability), 603.10a, 700.4
    private val devotionPower = { color: Color ->
        Ability.Static(
            mechanics = listOf(Mechanic.SetPowerToughness(power = Value.Devotion(listOf(color), players = Players.You), toughness = null)),
            characteristicDefining = true, affects = Affected.Objects(Objects.Self))
    }

    @Test
    fun anaxosTemperedInFlame() = card(
        name = "Anaxos, Tempered in Flame", cost = "{1}{R}{R}", type = "Legendary Enchantment Creature — Demigod", pt = "*/3",
        text = """
            Anaxos's power is equal to your devotion to red. (Each {R} in the mana costs of permanents you control counts toward your devotion to red.)
            Whenever Anaxos or another nontoken creature you control dies, create a 1/1 red Satyr creature token with "This token can't block." If the creature had power 4 or greater, create two of those tokens instead.
        """,
    ) parsesTo abilities(
        devotionPower(Color.Red),
        triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, not(token), creature, you)), from = Zone.Battlefield, to = Zone.Graveyard)),
            ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), power(Comparison.AtLeast, 4)),
                create(satyr, n(2)), otherwise = listOf(create(satyr, n(1))))),
    )

    @Test
    fun calliopeBelovedOfWaves() = card(
        name = "Calliope, Beloved of Waves", cost = "{1}{U}{U}", type = "Legendary Enchantment Creature — Demigod", pt = "*/3",
        text = """
            Calliope's power is equal to your devotion to blue. (Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)
            Creatures and enchantments you control have "Spells your opponents cast that target this permanent cost {1} more to cast."
        """,
    ) parsesTo abilities(
        devotionPower(Color.Blue),
        static(Mechanic.GainAbilities(listOf(static(Mechanic.CostChange(
            what = and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Self)),
            change = CostChange.More(mana = ManaCost.parse("{1}")!!, times = n(1)))))), affects = Objects.Each(and(or(creature, enchantment), you))),
    )

    @Test
    fun renaraCalledToTheChase() = card(
        name = "Renara, Called to the Chase", cost = "{2}{G}{G}", type = "Legendary Enchantment Creature — Demigod", pt = "*/3",
        text = """
            Renara's power is equal to your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)
            Each other creature you control enters with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        devotionPower(Color.Green),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(kind = p1p1, amount = n(1))))),
    )

    // CR 701.26a (untap)
    @Test
    fun hyraxRidgeWatcher() = card(
        name = "Hyrax Ridge Watcher", cost = "{2}{G}", type = "Creature — Human Scout", pt = "3/3",
        text = "When this creature enters, untap target creature.",
    ) parsesTo abilities(triggered(entersSelf, untapIt(target("creature")), targets = listOf(slot("creature", creature))))
}
