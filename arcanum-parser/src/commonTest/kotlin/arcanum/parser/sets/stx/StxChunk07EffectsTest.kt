package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWayAsItWas
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

class StxChunk07EffectsTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val refine = CounterKind.Named("refine")
    private val point = CounterKind.Named("point")
    private val study = CounterKind.Named("study")
    private val inExile = Condition.ObjectMatches(Objects.Self, inZone(Zone.Exile))
    private val yourHand = listOf(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))
    private val fractal = creatureToken("Fractal", listOf(Color.Green, Color.Blue), 0, 0)

    /** A snarl: "As this land enters, you may reveal a [a] or [b] card from your hand. If you don't, this land enters tapped." */
    private fun snarl(name: String, a: String, b: String, manaA: String, manaB: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            As this land enters, you may reveal ${if (a[0] in "AEIOU") "an" else "a"} $a or $b card from your hand. If you don't, this land enters tapped.
            {T}: Add {$manaA} or {$manaB}.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Objects(ObjectFilter.And(listOf(or(sub(a), sub(b))) + yourHand), n(0), n(1)), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            ifThen(Condition.Not(Condition.NonEmpty("revealed")), Step.Modify(Modification.EntersTapped)),
        ))))),
        addEither(manaA, manaB),
    )

    // CR 614.12, 614.1c: the reveal happens as it enters; nothing revealed, it enters tapped
    @Test
    fun rimeboilTangle() = snarl("Rimeboil Tangle", "Island", "Mountain", "U", "R")

    // CR 614.12, 614.1c
    @Test
    fun stormcalmTangle() = snarl("Stormcalm Tangle", "Mountain", "Plains", "R", "W")

    // CR 614.12, 614.1c
    @Test
    fun rotbloomTangle() = snarl("Rotbloom Tangle", "Swamp", "Forest", "B", "G")

    // CR 614.12, 614.1c
    @Test
    fun glintshadeTangle() = snarl("Glintshade Tangle", "Plains", "Swamp", "W", "B")

    // CR 614.12, 614.1c
    @Test
    fun mossglintTangle() = snarl("Mossglint Tangle", "Forest", "Island", "G", "U")

    // CR 107.1b: a negative X is 0, never a bonus; CR 608.2h: the hand is counted as the spell resolves
    @Test
    fun dismalMarks() {
        val x = Value.Max(listOf(Value.Difference(n(7), Value.HandSize(Players.ControllerOf(target("creature")))), n(0)))
        card(
            name = "Dismal Marks",
            cost = "{1}{B}",
            type = "Instant",
            text = "Target creature gets -X/-X until end of turn, where X is 7 minus the number of cards in that creature's controller's hand.",
        ) parsesTo abilities(
            spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(x, -1), Value.Times(x, -1))),
                targets = listOf(slot("creature", creature))),
        )
    }

    // CR 205.1b: still a land; CR 611.2a: for good; CR 608.2h: every land that entered under your control this turn, the found one too
    @Test
    fun fractalUnfolding() {
        val unfolded = Objects.Bound("put found")
        card(
            name = "Fractal Unfolding",
            cost = "{1}{G}",
            type = "Sorcery",
            text = "Search your library for a basic land card, put it onto the battlefield tapped, then shuffle. That land becomes a 0/0 green and blue Fractal creature that's still a land. Put a +1/+1 counter on it for each land you had enter the battlefield under your control this turn.",
        ) parsesTo abilities(
            spell(
                search(basicLand()),
                move(Objects.Bound("found"), Zone.Battlefield, tapped = true, postBind = "put found"),
                shuffle,
                doing(Effect.ApplyMechanics(listOf(
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Fractal")))),
                    Mechanic.SetColors(listOf(ColorRef.Literal(Color.Green), ColorRef.Literal(Color.Blue))),
                    Mechanic.SetPowerToughness(n(0), n(0)),
                ), Affected.Objects(unfolded), Duration.Indefinitely)),
                counters(unfolded, Value.EventsThisTurn(EventPattern.ZoneChange(and(land, you), to = Zone.Battlefield), Measure.Objects)),
            ),
        )
    }

    // CR 122.1, 104.3a: the player dealt damage loses at ten counters, the counters removed first
    @Test
    fun grandScholarArena() = card(
        name = "Grand Scholar Arena",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {C}. Put a point counter on this artifact.
            Whenever a creature deals combat damage to you, remove a point counter from this artifact.
            Whenever a creature you control deals combat damage to an opponent, put a point counter on this artifact. Then if it has ten or more point counters on it, remove them all and that player loses the game.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You)), counters(Objects.Self, 1, point)),
        triggered(on(EventPattern.Damage(creature, RecipientFilter(players = PlayerFilter.You), combat = true)),
            doing(Effect.RemoveCounters(Objects.Self, point, n(1)))),
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Opponent), combat = true)),
            counters(Objects.Self, 1, point),
            ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(point, atLeast = 10)),
                doing(Effect.RemoveCounters(Objects.Self, point, Value.Of(NumericProperty.Counters(point), Objects.Self, Combine.Single))),
                doing(Effect.LoseGame(Players.EventPlayer)))),
    )

    // CR 601.2c: one target for each opponent; CR 613.1b: control for good
    @Test
    fun luredByTheCabal() = card(
        name = "Lured by the Cabal",
        cost = "{1}{U}{U}{U}",
        type = "Sorcery",
        text = "For each opponent, gain control of up to one target creature or planeswalker that player controls with mana value 3 or less.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)),
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(and(or(creature, planeswalker), manaValue(Comparison.AtMost, 3),
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.SlotPlayer)))), min = n(0), max = n(1), perPlayer = PlayerFilter.Opponent))),
    )

    // CR 614.1a, 603.12: a reflexive payment after the replacement; CR 608.2c: those creatures are the ones given counters
    @Test
    fun corvaneDeanOfBloodMirelleDeanOfSeeds() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Corvane, Dean of Blood", cost = "{B}", type = "Legendary Creature — Vampire Warlock", pt = "1/1",
            text = """
                Menace, lifelink
                If a nontoken creature an opponent controls would die, exile it instead. When you do, you may pay {2}. If you do, create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
            """,
        ) to abilities(
            Keyword.Menace,
            Keyword.Lifelink,
            static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(token), creature, opponents), from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))),
                whenApplied = Instructions(steps = listOf(Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
                    Step.If(Condition.Did("paid"), then = listOf(create(pest))))))),
        ),
        card(
            name = "Mirelle, Dean of Seeds", cost = "{2}{G}{G}", type = "Legendary Creature — Human Druid", pt = "4/4",
            text = "Whenever you gain life, you may pay {1}. If you do, put a +1/+1 counter on each creature you control and those creatures gain trample until end of turn.",
        ) to abilities(
            triggered(on(EventPattern.GainLife(PlayerFilter.You)),
                Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
                Step.If(Condition.Did("paid"), then = listOf(counters(Objects.Each(creatureYouControl)),
                    doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Trample))), Affected.Objects(Objects.Each(creatureYouControl)),
                        Duration.EndOfTurn))))),
        ),
    )

    // CR 707.10c: new targets for the copy; CR 101.4, 401.4: each player looks and reveals up to one card of each kind
    @Test
    fun roamingRelicScoutTheWildlands() {
        val player = Players.Bound("player")
        val seen = Objects.Bound("seen")
        val revealed = Objects.Union(listOf(Objects.Bound("first"), Objects.Bound("second")))
        cardFaces(
            Layout.ModalDoubleFaced,
            card(
                name = "Roaming Relic", cost = "{5}", type = "Creature — Avatar", pt = "4/4",
                text = "Whenever an opponent casts an instant or sorcery spell, they may pay {2}. If they don't, you may copy that spell. You may choose new targets for the copy.",
            ) to abilities(
                triggered(on(EventPattern.Cast(instantOrSorcery, PlayerFilter.Opponent)),
                    Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(Objects.EventObject(EventRole.Object)), bind = "paid"),
                    Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.May(listOf(
                        doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))), player = Players.You)))),
            ),
            card(
                name = "Scout the Wildlands", cost = "{3}", type = "Sorcery",
                text = "Each player looks at the top five cards of their library and may reveal a land card and/or an instant or sorcery card from among them. Each player puts the cards they revealed this way into their hand and the rest on the bottom of their library in a random order. Each player gains 3 life.",
            ) to abilities(
                spell(
                    Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                        doing(Effect.LookAt(Objects.LibraryCards(player, n(5), fromTop = true), players = player, bind = "seen")),
                        Step.Choose(Choice.Objects(land, n(0), n(1), from = seen), bind = "first", chooser = player),
                        Step.Choose(Choice.Objects(instantOrSorcery, n(0), n(1), from = Objects.Except(seen, Objects.Bound("first"))), bind = "second", chooser = player),
                        doing(Effect.Reveal(revealed)),
                        doing(Effect.Move(revealed, Destination(Zone.Hand))),
                        doing(Effect.Move(Objects.Except(seen, revealed), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
                    )),
                    gainLife(3, Players.Each(PlayerFilter.Any)),
                ),
            ),
        )
    }

    // CR 118.12: the card put on the bottom is the payment; CR 305.1: lands too may be played
    @Test
    fun zealousAshreader() = card(
        name = "Zealous Ashreader",
        cost = "{4}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "3/4",
        text = "Whenever this creature attacks, you may put an instant or sorcery card from your graveyard on the bottom of your library. If you do, exile the top two cards of your library. You may play those cards this turn.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost = null, steps = listOf(
                Step.Choose(Choice.Objects(inYourGraveyard(instantOrSorcery), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Library, position = -1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.LibraryCards(Players.You, n(2), fromTop = true), Zone.Exile, postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn))),
    )

    // CR 613.4c: a lord; CR 608.2c: 3 life for each card put into your hand
    @Test
    fun grubblePestTyrantHuntForGrubble() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Grubble, Pest Tyrant", cost = "{2}{G}", type = "Legendary Creature — Pest", pt = "3/2",
            text = """
                Other Pests, Bats, Insects, Snakes, and Spiders you control get +1/+1.
                When Grubble dies, you gain 4 life.
            """,
        ) to abilities(
            static(pt(1, 1), affects = Objects.Each(and(another, or(sub("Pest"), sub("Bat"), sub("Insect"), sub("Snake"), sub("Spider")), you))),
            triggered(diesSelf, gainLife(4)),
        ),
        card(
            name = "Hunt for Grubble", cost = "{2}{B}{B}", type = "Sorcery",
            text = "Look at the top five cards of your library. You may put any number of them into your hand and the rest into your graveyard. You lose 3 life for each card you put into your hand this way.",
        ) to abilities(
            spell(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), players = Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(0), null, from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Hand).thisWayAsItWas("put into hand this way"),
                move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard),
                doing(Effect.LoseLife(Players.You, Value.Times(Value.Count(Objects.Bound("put into hand this way")), 3))),
            ),
        ),
    )

    // CR 202.3: different mana values among the studied cards; CR 107.3: X cards exiled, each given a counter
    @Test
    fun thessalyDeanOfMatterOrvanthDeanOfIdeas() {
        val studied = and(cardFilter, inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.HasCounter(study, atLeast = 1))
        cardFaces(
            Layout.ModalDoubleFaced,
            card(
                name = "Thessaly, Dean of Matter", cost = "{2}{G}", type = "Legendary Creature — Elf Druid", pt = "2/2",
                text = """
                    {T}: Exile the top card of your library. If it's a land card, put it into your hand. Otherwise, put a study counter on it.
                    {4}{G}: Create a 0/0 green and blue Fractal creature token. Put a +1/+1 counter on it for each different mana value among nonland cards you own in exile with study counters on them.
                """,
            ) to abilities(
                activated(cost(tap), move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
                    ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), land), move(Objects.Bound("exiled"), Zone.Hand),
                        otherwise = listOf(counters(Objects.Bound("exiled"), 1, study)))),
                activated(cost(mana("{4}{G}")), create(fractal, bind = "token"),
                    counters(Objects.Bound("token"), Value.CountDistinct(Objects.Each(and(nonland, ObjectFilter.OwnedBy(PlayerFilter.You), inZone(Zone.Exile),
                        ObjectFilter.HasCounter(study, atLeast = 1))), SharedQuality.Number(NumericProperty.ManaValue)))),
            ),
            card(
                name = "Orvanth, Dean of Ideas", cost = "{2}{U}{U}", type = "Legendary Creature — Bird Wizard", pt = "3/3",
                text = """
                    Flying
                    {X}{U}{U}, {T}: Exile the top X cards of your library and put a study counter on each of them. Then you may put a card you own in exile with a study counter on it into your hand.
                """,
            ) to abilities(
                Keyword.Flying,
                Ability.Activated(cost(mana("{X}{U}{U}"), tap), Instructions(announced = listOf("X"), steps = listOf(
                    move(Objects.LibraryCards(Players.You, Value.Announced(name = "X"), fromTop = true), Zone.Exile, postBind = "exiled"),
                    counters(Objects.Bound("exiled"), 1, study),
                    Step.Choose(Choice.Objects(studied, n(0), n(1)), bind = "chosen", chooser = Players.You),
                    move(Objects.Bound("chosen"), Zone.Hand),
                )), anyTime),
            ),
        )
    }

    // CR 603.10a-like look back: creatures that entered under your control this turn (as they entered); CR 120.3e
    @Test
    fun lumeraDeanOfLightDuskarDeanOfGloom() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Lumera, Dean of Light", cost = "{1}{W}", type = "Legendary Creature — Bird Cleric", pt = "1/1",
            text = """
                Flying, vigilance
                {T}: Put a +1/+1 counter on each creature that entered the battlefield under your control this turn.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.Vigilance,
            activated(cost(tap), counters(Objects.Each(and(creature, ObjectFilter.ThisTurn(EventPattern.ZoneChange(you, to = Zone.Battlefield)))))),
        ),
        card(
            name = "Duskar, Dean of Gloom", cost = "{2}{B}{B}", type = "Legendary Creature — Human Warlock", pt = "4/4",
            text = """
                {T}: Put a +1/+1 counter on another target creature, then Duskar deals 2 damage to that creature.
                Whenever a creature you control with a +1/+1 counter on it dies, draw a card.
            """,
        ) to abilities(
            activated(cost(tap), counters(target("creature")), damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", and(another, creature)))),
            triggered(on(EventPattern.ZoneChange(and(creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1)), from = Zone.Battlefield, to = Zone.Graveyard)), draw(1)),
        ),
    )

    // CR 118.9: the keywordless alternative cost; CR 609.3: as many as were found; the opponent is chosen as it resolves
    @Test
    fun greenwardMastery() {
        val found = Objects.Bound("found")
        card(
            name = "Greenward Mastery",
            cost = "{5}{G}",
            type = "Sorcery",
            text = """
                You may pay {3}{G} rather than pay this spell's mana cost.
                Search your library for up to four basic land cards and reveal them. Put one of them onto the battlefield tapped under an opponent's control if the {3}{G} cost was paid. Put two of them onto the battlefield tapped under your control and the rest into your hand. Then shuffle.
            """,
        ) parsesTo abilities(
            static(Mechanic.AlternativeCost(cost = manaCost("{3}{G}"))),
            spell(
                search(basicLand(), max = 4, reveal = true),
                ifThen(Condition.Paid(times = 1, of = Objects.Self, alternative = true),
                    Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = found), bind = "given", chooser = Players.You),
                    Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
                    move(Objects.Bound("given"), Zone.Battlefield, tapped = true, controller = Players.Bound("opponent"))),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = Objects.Except(found, Objects.Bound("given"))), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Battlefield, tapped = true),
                move(Objects.Except(found, Objects.Union(listOf(Objects.Bound("given"), Objects.Bound("kept")))), Zone.Hand),
                shuffle,
            ),
        )
    }

    // CR 113.6: the granted abilities work in exile; CR 400.7: the exiled card; CR 601.2f: {4} less; CR 609.4b: any colour for the exiled cards
    @Test
    fun quillithDeanOfRefinementOzzamarDeanOfFervor() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Quillith, Dean of Refinement", cost = "{2}{U}", type = "Legendary Creature — Djinn Wizard", pt = "2/2",
            text = "{T}: You may exile an instant or sorcery card from your hand and put three refine counters on it. It gains \"At the beginning of your upkeep, if this card is exiled, remove a refine counter from it\" and \"When the last refine counter is removed from this card, if it's exiled, you may cast it. It costs {4} less to cast this way.\"",
        ) to abilities(
            activated(cost(tap),
                Step.Choose(Choice.Objects(ObjectFilter.And(listOf(instantOrSorcery) + yourHand), n(0), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                doing(Effect.Remember("imprinted", Objects.Bound("exiled"))),
                counters(Objects.Bound("exiled"), 3, refine),
                doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(
                    triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.RemoveCounters(Objects.Self, refine, n(1))),
                        interveningIf = inExile, functionsIn = listOf(Zone.Exile)),
                    triggered(on(EventPattern.CountersRemoved(ObjectFilter.Is(Objects.Self), refine, last = true)),
                        Step.May(listOf(doing(Effect.Cast(Objects.Self, PlayKind.Cast, caster = Players.You,
                            costChange = CostChange.Less(ManaCost.parse("{4}")!!, n(1))))), player = Players.You),
                        interveningIf = inExile, functionsIn = listOf(Zone.Exile)),
                ))), Affected.Objects(Objects.Bound("exiled")), Duration.Indefinitely))),
        ),
        card(
            name = "Ozzamar, Dean of Fervor", cost = "{3}{R}{R}", type = "Legendary Creature — Efreet Shaman", pt = "4/4",
            text = """
                At the beginning of your upkeep, exile the top card of each opponent's library. Until end of turn, you may cast spells from among those exiled cards, and you may spend mana as though it were mana of any color to cast those spells.
                Whenever you cast a spell from exile, put a +1/+1 counter on Ozzamar.
            """,
        ) to abilities(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                move(Objects.LibraryCards(Players.Each(PlayerFilter.Opponent), n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                    Affected.Objects(whileExiled()), Duration.EndOfTurn))),
            triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You, from = Zone.Exile)), counters(Objects.Self)),
        ),
    )
}
