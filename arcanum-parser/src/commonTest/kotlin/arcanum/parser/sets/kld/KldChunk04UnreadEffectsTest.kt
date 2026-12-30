package arcanum.parser.sets.kld

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** Kaladesh chunk 04: wordings newly read: counters moved onto a creature, damage to a player or planeswalker and their creatures, an extra draw
 * and a hand size, exiles for an opponent, energy, land plays, prevention, reveals and searches, two returns, crewing and graveyard triggers. */
class KldChunk04UnreadEffectsTest {
    private val hour = CounterKind.Named("hour")
    private val playerOrPlaneswalker = "player or planeswalker"
    private val looked = Objects.Bound("looked")

    // CR 603.6a; CR 122.5: from each of those permanents, as many of its +1/+1 counters as you choose (CR 608.2d), moved onto this creature
    @Test
    fun aetherbornMarauder() = card(
        name = "Aetherborn Gleaner",
        cost = "{3}{B}",
        type = "Creature — Aetherborn Rogue",
        pt = "2/2",
        text = """
            Flying, lifelink
            When this creature enters, move any number of +1/+1 counters from other permanents you control onto this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(entersSelf, Step.ForEach(Each.Objects(Objects.Each(and(another, permanentFilter, you))), "permanent", listOf(
            Step.Choose(Choice.Number(n(0), Value.Of(NumericProperty.Counters(p1p1), Objects.Bound("permanent"), Combine.Single)), bind = "moved",
                chooser = Players.You),
            doing(Effect.MoveCounters(Objects.Bound("permanent"), Objects.Self, p1p1, Value.Bound("moved")))))),
    )

    // CR 606.3 (loyalty abilities); CR 115.4: one target, a player or a planeswalker; CR 120.2: it and each creature that player controls, or that
    // planeswalker's controller controls, are dealt the damage at once
    @Test
    fun chandraPyrogenius() = card(
        name = "Varra, Pyre Savant",
        cost = "{4}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "5",
        text = """
            [+2]: Varra deals 2 damage to each opponent.
            [−3]: Varra deals 4 damage to target creature.
            [−10]: Varra deals 6 damage to target player or planeswalker and each creature that player or that planeswalker's controller controls.
        """,
    ) parsesTo abilities(
        loyalty(2, damage(2, eachOpponent)),
        loyalty(-3, damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        loyalty(-10,
            damage(6, Recipients(target = playerOrPlaneswalker, objects = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(
                PlayerFilter.Is(Players.Target(playerOrPlaneswalker)), PlayerFilter.Is(Players.ControllerOf(target(playerOrPlaneswalker)))))))))),
            targets = listOf(TargetSlot(playerOrPlaneswalker, TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                min = n(1), max = n(1)))),
    )

    // CR 115.4: "two targets", each any target; CR 115.3: two different ones, both chosen as it's cast (CR 601.2c)
    @Test
    fun furiousReprisal() = card(
        name = "Seething Retort",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Seething Retort deals 2 damage to each of two targets.",
    ) parsesTo abilities(
        spell(damage(2, toAny), targets = listOf(anyTarget.copy(min = n(2), max = n(2)))),
    )

    // CR 122.6 (enters with counters); CR 504.1, 603.2: the draw step's draw, then the trigger's card on top of it; CR 402.2, 514.1: the hand size
    // is the counters there as the cleanup step checks it; CR 701.9a (discard)
    @Test
    fun midnightOil() = card(
        name = "Lamplight Vigil",
        cost = "{2}{B}{B}",
        type = "Enchantment",
        text = """
            This enchantment enters with seven hour counters on it.
            At the beginning of your draw step, draw an additional card and remove two hour counters from this enchantment.
            Your maximum hand size is equal to the number of hour counters on this enchantment.
            Whenever you discard a card, you lose 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(hour, n(7))))),
        triggered(stepBegins(TurnStep.Draw, PlayerFilter.You), draw(1), doing(Effect.RemoveCounters(Objects.Self, hour, n(2)))),
        playerStatic(Mechanic.MaximumHandSize(Value.Of(NumericProperty.Counters(hour), Objects.Self, Combine.Single))),
        triggered(on(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You)), loseLife(1)),
    )

    // CR 701.24a (shuffle); CR 608.2d: the target opponent's choice of one of the exiled cards, or none, as it resolves; CR 110.2: that card enters
    // under their control, the others under yours
    @Test
    fun dubiousChallenge() = card(
        name = "Doubtful Wager",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Look at the top ten cards of your library, exile up to two creature cards from among them, then shuffle. Target opponent may choose one of the exiled cards and put it onto the battlefield under their control. Put the rest onto the battlefield under your control.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(10), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(creature, n(0), n(2), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), postBind = "exiled")),
            shuffle,
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(0), n(1), from = Objects.Bound("exiled")), bind = "taken", chooser = Players.Target("opponent")),
            doing(Effect.Move(Objects.Bound("taken"), Destination(Zone.Battlefield, controller = Players.Target("opponent")))),
            doing(Effect.Move(Objects.Except(Objects.Bound("exiled"), Objects.Bound("taken")), Destination(Zone.Battlefield, controller = Players.You))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 406.3: exiled face down; CR 601.2a, 609.4b: you may cast it while it stays exiled, with mana of any type (a land can't be cast)
    @Test
    fun gontiLordOfLuxury() = card(
        name = "Vesk, Lord of Plunder",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Aetherborn Rogue",
        pt = "2/3",
        text = """
            Deathtouch
            When Vesk enters, look at the top four cards of target opponent's library, exile one of them face down, then put the rest on the bottom of that library in a random order. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.Target("opponent"), n(4), fromTop = true), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(Objects.Bound("exiled"))), Affected.Players(Players.You), Duration.Indefinitely)), // CR 406.3
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely)),
            targets = listOf(targetOpponent)),
    )

    // CR 107.14, 122.1 (energy counters); CR 510.2, 603.2: "that many" is the combat damage it dealt
    @Test
    fun empyrealVoyager() = card(
        name = "Skyward Prospector",
        cost = "{1}{G}{U}",
        type = "Creature — Vedalken Scout",
        pt = "2/3",
        text = """
            Flying, trample
            Whenever this creature deals combat damage to a player, you get that many {E} (energy counters).
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(combatDamageToAPlayer, doing(Effect.GivePlayerCounters(Players.You, CounterKind.Energy, Value.EventAmount))),
    )

    // CR 305.2: each player may play one more land during each of their own turns; CR 603.4 (the intervening if), 503.1: "that player" is the
    // one whose upkeep it is, the active player (CR 102.1)
    @Test
    fun ghirapurOrrery() = card(
        name = "Lanternwork Orrery",
        cost = "{4}",
        type = "Artifact",
        text = """
            Each player may play an additional land on each of their turns.
            At the beginning of each player's upkeep, if that player has no cards in hand, that player draws three cards.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.ExtraLandPlays(1), players = Players.Each(PlayerFilter.Any)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), draw(3, Players.Active),
            interveningIf = Condition.Compare(Value.HandSize(Players.EventPlayer), Comparison.AtMost, n(0))),
    )

    // CR 615.1a: prevention for the rest of the turn; CR 510.2: combat damage only, to every player
    @Test
    fun commencementOfFestivities() = card(
        name = "Festival Truce",
        cost = "{1}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt to players this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Any),
            combat = true))), null, Duration.EndOfTurn))),
    )

    // CR 107.14, 118.3 (paying energy); CR 609.7a: the source is chosen as the ability resolves; CR 615.1a: all its damage to you this turn
    @Test
    fun consulateSurveillance() = card(
        name = "Consulate Watchpost",
        cost = "{3}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you get {E}{E}{E}{E} (four energy counters).
            Pay {E}{E}: Prevent all damage that would be dealt to you this turn by a source of your choice.
        """,
    ) parsesTo abilities(
        entersGetEnergy(4),
        activated(cost(payEnergy(2)),
            Step.Choose(Choice.Objects(or(inZone(Zone.Battlefield), and(inZone(Zone.Stack), spellFilter), inZone(Zone.Command)), n(1), n(1),
                orReferredTo = true), bind = "source", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(Objects.Bound("source")),
                RecipientFilter(players = PlayerFilter.You)))), null, Duration.EndOfTurn))),
    )

    // CR 701.20a (reveal); "the number of cards revealed this way": the artifact card and every other card turned over (the whole library when
    // none is an artifact), dealt as damage to you (CR 120.3)
    @Test
    fun madcapExperiment() = card(
        name = "Reckless Tinkering",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Reveal cards from the top of your library until you reveal an artifact card. Put that card onto the battlefield and the rest on the bottom of your library in a random order. Reckless Tinkering deals damage to you equal to the number of cards revealed this way.",
    ) parsesTo abilities(
        spell(
            doing(Effect.RevealUntil(artifact, Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Battlefield),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            damage(Value.Count(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest")))), Recipients(players = Players.You)),
        ),
    )

    // CR 606.3; CR 701.20a: every land card among the two revealed onto the battlefield (no choice), the others into your hand; CR 613.4c (−12)
    @Test
    fun nissaNaturesArtisan() = card(
        name = "Tamsa, Grove Artisan",
        cost = "{4}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "5",
        text = """
            [+3]: You gain 3 life.
            [−4]: Reveal the top two cards of your library. Put all land cards from among them onto the battlefield and the rest into your hand.
            [−12]: Creatures you control get +5/+5 and gain trample until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(3, gainLife(3)),
        loyalty(-4,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(2), fromTop = true), bind = "revealed")),
            Step.Bind(Objects.Where(Objects.Bound("revealed"), land), "chosen"),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("revealed"), Objects.Bound("chosen")), Zone.Hand)),
        loyalty(-12, untilEndOfTurn(Objects.Each(creatureYouControl), pt(5, 5), has(Keyword.Trample))),
    )

    // CR 115.1, 601.2c: two targets, each with its own filter; returned at once (CR 608.2c); CR 608.2b: one no longer legal stays
    @Test
    fun aetherTradewinds() = card(
        name = "Aether Crosswinds",
        cost = "{2}{U}",
        type = "Instant",
        text = "Return target permanent you control and target permanent you don't control to their owners' hands.",
    ) parsesTo abilities(
        spell(move(Objects.Union(listOf(target("permanent"), target("second permanent"))), Zone.Hand),
            targets = listOf(slot("permanent", and(permanentFilter, you)),
                slot("second permanent", and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 201.4 (a chosen card name), 701.23a (search); CR 107.1c: "any number of" lets the searcher find none, in the graveyard too (min 0);
    // CR 115.1: target player, you too; CR 400.7: the cards that were in the hand, named before they're exiled, are what that player draws for;
    // CR 608.2c, 614.6: only those really exiled, not one a replacement effect sent elsewhere
    @Test
    fun lostLegacy() {
        val player = Players.Target("player")
        card(
            name = "Erased Lineage",
            cost = "{1}{B}{B}",
            type = "Sorcery",
            text = "Choose a nonartifact, nonland card name. Search target player's graveyard, hand, and library for any number of cards with that name and exile them. That player shuffles, then draws a card for each card exiled from their hand this way.",
        ) parsesTo abilities(
            spell(
                Step.Choose(Choice.CardName(and(not(artifact), nonland)), bind = "name", chooser = Players.You),
                doing(Effect.Search(player, ObjectFilter.ChosenName("name"),
                    max = Value.Count(Objects.Each(and(ObjectFilter.OwnedBy(PlayerFilter.Is(player)),
                        or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library))))),
                    zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = Value.Fixed(0))),
                Step.Bind(Objects.Where(Objects.Bound("found"), inZone(Zone.Hand)), "exiled from hand"),
                doing(Effect.Move(Objects.Bound("found"), arcanum.api.Destination(Zone.Exile), preBind = "exiled this way", arrivedOnly = true)),
                doing(Effect.Shuffle(player)),
                doing(Effect.Draw(player, Value.Count(Objects.Where(Objects.Bound("exiled from hand"), ObjectFilter.Is(Objects.Bound("exiled this way")))))),
                targets = listOf(targetPlayer),
            ),
        )
    }

    // CR 701.23a: the second search looks through both the library and the graveyard (not "and/or": both are searched), then the library is
    // shuffled (CR 701.24a)
    @Test
    fun verdantCrescendo() = card(
        name = "Verdant Overture",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Search your library for a basic land card and put it onto the battlefield tapped. Search your library and graveyard for a card named Tamsa, Grove Artisan, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            search(basicLand()),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            search(ObjectFilter.Named("Tamsa, Grove Artisan"), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard)),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ),
    )

    // CR 702.122b: it crews a Vehicle when it's tapped to pay that Vehicle's crew cost; "that Vehicle" is the one crewed
    @Test
    fun gearshiftAce() = card(
        name = "Clutchgrip Ace",
        cost = "{1}{W}",
        type = "Creature — Dwarf Pilot",
        pt = "2/1",
        text = """
            First strike
            Whenever this creature crews a Vehicle, that Vehicle gains first strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self), forCost = Keyword.Crew.Kind)),
            untilEndOfTurn(Objects.EventObject(EventRole.Source), has(Keyword.FirstStrike))),
    )

    // CR 702.122b (as above); CR 702.10a (haste)
    @Test
    fun speedwayFanatic() = card(
        name = "Racetrack Zealot",
        cost = "{1}{R}",
        type = "Creature — Human Pilot",
        pt = "2/1",
        text = """
            Haste
            Whenever this creature crews a Vehicle, that Vehicle gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self), forCost = Keyword.Crew.Kind)),
            untilEndOfTurn(Objects.EventObject(EventRole.Source), has(Keyword.Haste))),
    )

    // CR 110.1: only a permanent is one, so "put into a graveyard" is from the battlefield (a token too, CR 111.7); CR 603.10a: judged as it last
    // existed there; CR 107.14; CR 601.2a, 608.2g: a spell cast from among the cards looked at, the rest on the bottom
    @Test
    fun aetherworksMarvel() = card(
        name = "Aetherworks Wonder",
        cost = "{4}",
        type = "Legendary Artifact",
        text = """
            Whenever a permanent you control is put into a graveyard, you get {E} (an energy counter).
            {T}, Pay six {E}: Look at the top six cards of your library. You may cast a spell from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(permanentFilter, you), from = Zone.Battlefield, to = Zone.Graveyard)), getEnergy(1)),
        activated(cost(tap, payEnergy(6)),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "looked")),
            // CR 601.3e: judged by the spell it would become, so a card with a land face may be cast as its other face
            doing(Effect.Cast(looked, PlayKind.Cast, withoutPaying = true, caster = Players.You, resultingSpell = nonland, upTo = 1)),
            doing(Effect.Move(Objects.Where(looked, inZone(Zone.Library)), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )
}
