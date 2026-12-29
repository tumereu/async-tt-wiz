package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 12: forced attacks and blocks, counters, replacements, reveals, searches, set power and toughness. */
class OriChunk12CombatCountersSearchTest {
    // ---- Attacking and blocking

    // CR 508.1d, 613.4c
    @Test
    fun ironmaulJuggernaut() = card(
        name = "Ironmaul Juggernaut",
        cost = "{3}",
        type = "Artifact Creature — Juggernaut",
        pt = "2/3",
        text = """
            This creature attacks each combat if able.
            This creature gets +2/+0 as long as you control another artifact.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        static(pt(2, 0), condition = Condition.Exists(and(another, artifact, you), atLeast = 1)),
    )

    // CR 509.1c
    @Test
    fun beckoningUnicorn() = card(
        name = "Beckoning Unicorn",
        cost = "{3}{G}",
        type = "Creature — Unicorn",
        pt = "2/2",
        text = "All creatures able to block this creature do so.",
    ) parsesTo abilities(static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)))

    // ---- Counters

    // CR 603.2, 601.2i
    @Test
    fun votiveSpirits() = card(
        name = "Votive Spirits",
        cost = "{2}{W}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = """
            Flying
            Whenever you cast an enchantment spell, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(enchantment), counters(Objects.Self)),
    )

    // CR 603.2, 601.2i: any player's spell of any kind
    @Test
    fun runefedHydra() = card(
        name = "Runefed Hydra",
        cost = "{2}{G}",
        type = "Creature — Hydra",
        pt = "1/1",
        text = """
            Trample
            Whenever a player casts a spell, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Any)), counters(Objects.Self)),
    )

    // CR 603.6a, 122.1a
    @Test
    fun seraphOfTheSteadfast() = card(
        name = "Seraph of the Steadfast",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, put a +1/+1 counter on each creature you control with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, counters(Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1))))),
    )

    // ---- Replacements

    // CR 614.1a, 614.11
    @Test
    fun vaelorinsRepository() = card(
        name = "Vaelorin's Repository",
        cost = "{5}",
        type = "Legendary Artifact",
        text = """
            If you would gain life, you gain twice that much life instead.
            If you would draw a card except the first one you draw in each of your draw steps, draw two cards instead.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.GainLife(PlayerFilter.You), modify = listOf(Modification.MultiplyAmount(2)))),
        static(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You, exceptFirstIn = TurnStep.Draw), instead = Instructions(steps = listOf(draw(2))))),
    )

    // CR 614.1a, 609.7
    @Test
    fun cinderjawHellion() = card(
        name = "Cinderjaw Hellion",
        cost = "{3}{R}{R}",
        type = "Creature — Hellion",
        pt = "4/5",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            If another red source you control would deal damage to a permanent or player, it deals that much damage plus 1 to that permanent or player instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.Damage(and(another, ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), you), RecipientFilter()),
            modify = listOf(Modification.AddAmount(n(1))))),
    )

    // CR 107.3m, 614.1c; 603.10a, 608.2h: the counters it had as it died
    @Test
    fun foldwingStrider() = card(
        name = "Foldwing Strider",
        cost = "{X}{X}",
        type = "Artifact Creature — Construct",
        pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            When this creature dies, create a 1/1 colorless Thopter artifact creature token with flying for each +1/+1 counter on this creature.
            {1}, {T}: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(of = Objects.Self))))),
        triggered(diesSelf, create(
            creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying), types = listOf(CardType.Artifact, CardType.Creature)),
            count = Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single))),
        activated(cost(mana("{1}"), tap), counters(Objects.Self)),
    )

    // CR 614.12, 105.1
    @Test
    fun spectrumBand() = card(
        name = "Spectrum Band",
        cost = "{1}",
        type = "Artifact",
        text = """
            As this artifact enters, choose a color.
            Whenever you cast a spell of the chosen color, you gain 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You, remember = true)))))),
        triggered(youCast(and(spellFilter, ObjectFilter.OfColor(ColorRef.Remembered("color")))), gainLife(1)),
    )

    // CR 614.1c
    @Test
    fun shufflingGhast() = card(
        name = "Shuffling Ghast",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = "This creature enters tapped.",
    ) parsesTo abilities(entersTapped)

    // ---- Revealing

    // CR 701.20a, 608.2c, 701.9b: without a card chosen, that player discards two of their own choice
    @Test
    fun dreadSnare() = card(
        name = "Dread Snare",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You may choose a nonland card from it. If you do, that player discards that card. If you don't, that player discards two cards.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Pay(steps = listOf(Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You)),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                otherwise = listOf(discard(2, Players.Target("opponent")))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 701.20a, 401.4
    @Test
    fun boughHerald() = card(
        name = "Bough Herald",
        cost = "{3}{G}",
        type = "Creature — Elf",
        pt = "2/2",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            When this creature enters, reveal the top four cards of your library. Put all Elf cards revealed this way into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.LibraryCards(of = Players.You, count = n(4), fromTop = true), bind = "seen")),
            move(Objects.Where(Objects.Bound("seen"), sub("Elf")), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), sub("Elf"))), Zone.Library, position = -1)),
    )

    // CR 701.20a, 701.21a
    @Test
    fun primalBound() = card(
        name = "Primal Bound",
        cost = "{1}{G}",
        type = "Enchantment",
        text = "{G}, Sacrifice a creature: Reveal cards from the top of your library until you reveal a creature card. " +
            "Put that card into your hand and the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        activated(cost(mana("{G}"), sacrificeA(creature)),
            doing(Effect.RevealUntil(creature, Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Hand),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // ---- Sacrificing

    // CR 701.21a, 508.1k, 509.1g
    @Test
    fun sunlitFlare() = card(
        name = "Sunlit Flare",
        cost = "{W}{W}",
        type = "Instant",
        text = "Target player sacrifices an attacking or blocking creature of their choice.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature,
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)), bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetPlayer),
        ),
    )

    // ---- Searching

    // CR 201.4a, 701.23a, 701.23b
    @Test
    fun boundlessErasure() = card(
        name = "Boundless Erasure",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Choose a creature card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. Then that player shuffles.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.CardName(creature), bind = "name", chooser = Players.You),
            doing(Effect.Search(Players.Target("opponent"), ObjectFilter.ChosenName("name"),
                max = count(and(ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))), or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(Objects.Bound("found"), Zone.Exile),
            doing(Effect.Shuffle(Players.Target("opponent"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 603.4, 701.23a: any Plains, basic or not; an opponent on their own controls more
    @Test
    fun knightOfThePaleLily() = card(
        name = "Knight of the Pale Lily",
        cost = "{W}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            First strike
            When this creature enters, if an opponent controls more lands than you, you may search your library for a Plains card, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf, Step.May(listOf(search(sub("Plains")), move(Objects.Bound("found"), Zone.Battlefield), shuffle), Players.You),
            interveningIf = Condition.PlayerExists(
                PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                    count(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested)))), Comparison.Greater, count(and(land, you)))))),
                atLeast = 1)),
    )

    // CR 701.23a, 303.4
    @Test
    fun totemHornedOryx() = card(
        name = "Totem-Horned Oryx",
        cost = "{4}{W}",
        type = "Creature — Antelope",
        pt = "2/5",
        text = "When this creature enters, you may search your library for an Aura card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(sub("Aura"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
    )

    // CR 701.23a, 202.3, 205.4a
    @Test
    fun thicketBellower() = card(
        name = "Thicket Bellower",
        cost = "{4}{G}{G}",
        type = "Creature — Beast",
        pt = "6/5",
        text = "When this creature enters, you may search your library for a nonlegendary green creature card with mana value 3 or less, put it onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            search(and(not(legendary), ObjectFilter.OfColor(ColorRef.Literal(Color.Green)), creature, manaValue(Comparison.AtMost, 3))),
            move(Objects.Bound("found"), Zone.Battlefield), shuffle), Players.You)),
    )

    // ---- Power and toughness set by a count

    // CR 604.3, 613.4a
    @Test
    fun duskDestrier() = card(
        name = "Dusk Destrier",
        cost = "{5}{B}",
        type = "Creature — Nightmare Horse",
        pt = "*/*",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Dusk Destrier's power and toughness are each equal to the number of Swamps you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        count(and(sub("Swamp"), you)).let { static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true) },
    )

    // CR 604.3, 613.4a
    @Test
    fun graveboundRevenant() = card(
        name = "Gravebound Revenant",
        cost = "{4}{B}",
        type = "Creature — Spirit",
        pt = "*/*",
        text = """
            Flying
            Gravebound Revenant's power and toughness are each equal to the number of creature cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        count(inYourGraveyard(creature)).let { static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true) },
    )

    // CR 604.3, 613.4a: only its power
    @Test
    fun wildlandIncarnate() = card(
        name = "Wildland Incarnate",
        cost = "{2}{R}{G}",
        type = "Creature — Elemental",
        pt = "*/4",
        text = "Wildland Incarnate's power is equal to the number of lands you control.",
    ) parsesTo abilities(static(Mechanic.SetPowerToughness(count(and(land, you)), null), characteristicDefining = true))

    // ---- Tapping

    // CR 702.8a, 701.26a, 701.26b, 608.2d: which of the two is chosen as it resolves
    @Test
    fun leapingKrasis() = card(
        name = "Leaping Krasis",
        cost = "{1}{G}{U}",
        type = "Creature — Fish Lizard",
        pt = "3/3",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, you may tap or untap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.May(listOf(Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("creature")), otherwise = listOf(untapIt(target("creature"))))), Players.You),
            targets = listOf(slot("creature", creature))),
    )
}
