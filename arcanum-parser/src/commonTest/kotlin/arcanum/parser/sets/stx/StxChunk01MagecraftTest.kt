package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Strixhaven chunk 01: magecraft (CR 207.2c: an ability word; the trigger is cast or copy, CR 603.2, 707.10). */
class StxChunk01MagecraftTest {
    private val ownCreature = slot("creature", and(creature, you))

    // CR 603.2, 121.1
    @Test
    fun archmageEmeritus() = card(
        name = "Archmage Veteran", cost = "{2}{U}{U}", type = "Creature — Human Wizard", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, draw a card.",
    ) parsesTo abilities(magecraft(draw(1)))

    // CR 613.4c, 611.2a
    @Test
    fun cleverLumimancer() = card(
        name = "Keen Lumimancer", cost = "{W}", type = "Creature — Human Wizard", pt = "0/1",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature gets +2/+2 until end of turn.",
    ) parsesTo abilities(magecraft(pump(Objects.Self, 2, 2)))

    @Test
    fun eagerFirstYear() = card(
        name = "Keen First-Year", cost = "{1}{W}", type = "Creature — Human Wizard", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature gets +1/+0 until end of turn.",
    ) parsesTo abilities(magecraft(pump(Objects.Self, 1, 0)))

    // CR 122.1, 115.1
    @Test
    fun karokWrangler() = card(
        name = "Karok Herder", cost = "{4}{G}", type = "Creature — Elf Druid", pt = "3/3",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, put a +1/+1 counter on target creature you control.",
    ) parsesTo abilities(magecraft(counters(target("creature")), targets = listOf(ownCreature)))

    // CR 613.4c
    @Test
    fun leoninLightscribe() = card(
        name = "Leonin Lampscribe", cost = "{1}{W}", type = "Creature — Cat Cleric", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(magecraft(pump(Objects.Each(creatureYouControl), 1, 1)))

    // CR 613.1f, 611.2c: a granted ability, for the creatures there at resolution
    @Test
    fun loreholdApprentice() = card(
        name = "Loreford Apprentice", cost = "{R}{W}", type = "Creature — Human Cleric", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, until end of turn, Spirit creatures you control gain \"{T}: This creature deals 1 damage to each opponent.\"",
    ) parsesTo abilities(magecraft(gains(Objects.Each(and(sub("Spirit"), creature, you)),
        activated(cost(tap), damage(1, eachOpponent)))))

    // CR 702.7 (first strike), 105.2 hybrid cost
    @Test
    fun loreholdPledgemage() = card(
        name = "Loreford Pledgemage", cost = "{1}{R/W}{R/W}", type = "Creature — Kor Shaman", pt = "2/2",
        text = """
            First strike
            Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(Keyword.FirstStrike, magecraft(pump(Objects.Self, 1, 0)))

    // CR 702.3 (defender)
    @Test
    fun prismariPledgemage() = card(
        name = "Prismeri Pledgemage", cost = "{U/R}{U/R}", type = "Creature — Orc Wizard", pt = "3/3",
        text = """
            Defender
            Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature can attack this turn as though it didn't have defender.
        """,
    ) parsesTo abilities(Keyword.Defender, magecraft(untilEndOfTurn(Objects.Self, Mechanic.CanAttackDespiteDefender)))

    // CR 122.1
    @Test
    fun quandrixPledgemage() = card(
        name = "Quandrax Pledgemage", cost = "{1}{G/U}{G/U}", type = "Creature — Merfolk Druid", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(magecraft(counters(Objects.Self)))

    // CR 702.110 (menace), 702.21 (ward with a life payment), 111.4, 700.4
    @Test
    fun sedgemoorWitch() = card(
        name = "Sedgemire Witch", cost = "{2}{B}", type = "Creature — Human Warlock", pt = "3/2",
        text = """
            Menace
            Ward—Pay 3 life. (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays 3 life.)
            Magecraft — Whenever you cast or copy an instant or sorcery spell, create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
        """,
    ) parsesTo abilities(Keyword.Menace, Keyword.Ward(cost(CostPart.PayLife(n(3)))), magecraft(create(pest)))

    // CR 115.1: any creature, not only yours
    @Test
    fun silverquillApprentice() = card(
        name = "Silvermill Apprentice", cost = "{W}{B}", type = "Creature — Human Warlock", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, target creature gets +1/+0 until end of turn.",
    ) parsesTo abilities(magecraft(pump(target("creature"), 1, 0), targets = listOf(slot("creature", creature))))

    // CR 608.2d: the choice is made on resolution
    @Test
    fun silverquillPledgemage() = card(
        name = "Silvermill Pledgemage", cost = "{1}{W/B}{W/B}", type = "Creature — Vampire Cleric", pt = "3/1",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature gains your choice of flying or lifelink until end of turn.",
    ) parsesTo abilities(magecraft(
        Step.Choose(Choice.Option(listOf("flying", "lifelink")), bind = "keyword", chooser = Players.You),
        ifThen(Condition.Chose("keyword", "flying"), gains(Objects.Self, Keyword.Flying), otherwise = listOf(
            gains(Objects.Self, Keyword.Lifelink)))))

    // CR 122.1, 605.1a (mana ability that removes a counter), 118.12
    @Test
    fun spellSatchel() = card(
        name = "Spell Wallet", cost = "{2}", type = "Artifact",
        text = """
            Magecraft — Whenever you cast or copy an instant or sorcery spell, put a book counter on this artifact.
            {T}, Remove a book counter from this artifact: Add {C}.
            {3}, {T}, Remove three book counters from this artifact: Draw a card.
        """,
    ) parsesTo abilities(
        magecraft(counters(Objects.Self, kind = CounterKind.Named("book"))),
        activated(cost(tap, CostPart.RemoveCounters(CounterKind.Named("book"), n(1), CostObjects.Self)),
            Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You))),
        activated(cost(mana("{3}"), tap, CostPart.RemoveCounters(CounterKind.Named("book"), n(3), CostObjects.Self)), draw(1)),
    )

    // CR 613.4c, 111.10a
    @Test
    fun stormKilnArtist() = card(
        name = "Storm-Forge Artist", cost = "{3}{R}", type = "Creature — Dwarf Shaman", pt = "2/2",
        text = """
            This creature gets +1/+0 for each artifact you control.
            Magecraft — Whenever you cast or copy an instant or sorcery spell, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(artifact, you)), n(0))),
        magecraft(createTreasure()),
    )

    // CR 119.3
    @Test
    fun witherbloomApprentice() = card(
        name = "Witherbranch Apprentice", cost = "{B}{G}", type = "Creature — Human Druid", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(magecraft(loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)))

    @Test
    fun witherbloomPledgemage() = card(
        name = "Witherbranch Pledgemage", cost = "{3}{B/G}{B/G}", type = "Creature — Treefolk Warlock", pt = "5/5",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, you gain 1 life.",
    ) parsesTo abilities(magecraft(gainLife(1)))

    // CR 207.2c, 603.2, 701.21 (sacrifice), 118.8 (additional cost), 601.2f (cost reduction), 111.4, 101.4
    @Test
    fun extonOriqOverseer() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Exton, Oriq Overseer", cost = "{1}{W}{B}{B}", type = "Legendary Creature — Human Warlock", pt = "2/4",
            text = """
                Double strike
                Magecraft — Whenever you cast or copy an instant or sorcery spell, return target nonlegendary creature card from your graveyard to your hand.
            """,
        ) to abilities(
            Keyword.DoubleStrike,
            magecraft(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(not(legendary), creature)))),
        ),
        card(
            name = "Rouse the Blood Avatar", cost = "{6}{B}{R}", type = "Sorcery",
            text = """
                As an additional cost to cast this spell, you may sacrifice any number of creatures. This spell costs {2} less to cast for each creature sacrificed this way.
                Each opponent sacrifices a creature of their choice. Create a 3/6 black and red Avatar creature token with haste and "Whenever this token attacks, it deals 3 damage to each opponent."
            """,
        ) to abilities(
            Ability.Static(
                listOf(
                    Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = null), preBind = "sacrificed")))),
                    Mechanic.CostChange(what = ObjectFilter.Is(Objects.Self),
                        change = CostChange.Less(ManaCost.parse("{2}")!!, times = Value.Count(Objects.Bound("sacrificed")))),
                ),
                affects = Affected.Objects(Objects.Self),
            ),
            spell(
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                        bind = "sacrificed", chooser = Players.Bound("opponent")),
                    Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))))),
                create(creatureToken("Avatar", listOf(Color.Black, Color.Red), 3, 6, listOf(Keyword.Haste, triggered(attacksSelf, damage(3, eachOpponent)))), bind = "token"),
            ),
        ),
    )

    // CR 701.20 (reveal), 118.9 (alternative cost), 608.2c; the back face: 608.2c (an optional discard, then "if you do"), 305.1
    @Test
    fun jadzuOracleOfArcanum() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Jadzu, Oracle of Arcanum", cost = "{6}{U}{U}", type = "Legendary Creature — Human Wizard", pt = "5/5",
            text = """
                Discard a card: Return Jadzu to its owner's hand.
                Magecraft — Whenever you cast or copy an instant or sorcery spell, reveal the top card of your library. If it's a nonland card, you may cast it by paying {1} rather than paying its mana cost. If it's a land card, put it onto the battlefield.
            """,
        ) to abilities(
            activated(cost(discardACard), move(Objects.Self, Zone.Hand)),
            // CR 701.20a, 118.9: cast from the library for {1} instead of its mana cost; a land card can't be cast, it is put onto the battlefield
            magecraft(
                Step.Do(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
                ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), nonland), Step.May(listOf(
                    doing(Effect.Cast(Objects.Bound("revealed"), PlayKind.Cast, cost = manaCost("{1}"), caster = Players.You))), Players.You)),
                ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), land), move(Objects.Bound("revealed"), Zone.Battlefield)),
            ),
        ),
        card(
            name = "Journey to the Seer", cost = "{2}{G}{G}", type = "Sorcery",
            text = "You may put any number of land cards from your hand onto the battlefield. Then if you control eight or more lands, you may discard a card. If you do, return Journey to the Seer to its owner's hand.",
        ) to abilities(
            // Audit (unsure) on "you may discard a card. If you do": a false alarm; Step.Pay is the optional payment, the player may decline (CR 608.2c)
            spell(
                Step.May(listOf(
                    Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), null), bind = "chosen", chooser = Players.You),
                    move(Objects.Bound("chosen"), Zone.Battlefield)), Players.You),
                ifThen(Condition.Exists(and(land, you), atLeast = 8),
                    Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
                    ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Hand))),
            ),
        ),
    )

    // CR 603.2, 707.10, 707.2 (a copy has the original's mana value), 509.1b (can't be blocked)
    @Test
    fun prismariApprentice() = card(
        name = "Prismeri Apprentice", cost = "{U}{R}", type = "Creature — Human Shaman", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature can't be blocked this turn. If that spell has mana value 5 or greater, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(magecraft(
        untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked),
        ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.Object), manaValue(Comparison.AtLeast, 5)), counters(Objects.Self)),
    ))

    // CR 606.4 (loyalty abilities), 119.3, 701.20 (look), 701.21 (sacrifice), 101.4 (each opponent chooses), 608.2c (repeat)
    @Test
    fun professorOnyx() {
        val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))
        card(
            name = "Professor Jet", cost = "{4}{B}{B}", type = "Legendary Planeswalker — Liliana", loyalty = "5",
            text = """
                Magecraft — Whenever you cast or copy an instant or sorcery spell, each opponent loses 2 life and you gain 2 life.
                [+1]: You lose 1 life. Look at the top three cards of your library. Put one of them into your hand and the rest into your graveyard.
                [−3]: Each opponent sacrifices a creature with the greatest power among creatures that player controls.
                [−8]: Each opponent may discard a card. If they don't, they lose 3 life. Repeat this process six more times.
            """,
        ) parsesTo abilities(
            magecraft(loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2)),
            loyalty(1, loseLife(1),
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Hand), move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard)),
            loyalty(-3, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(creature, theirs, ObjectFilter.Power(Comparison.Equal,
                    Value.Of(NumericProperty.Power, Objects.Each(and(creature, theirs)), Combine.Greatest))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Bound("opponent")),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
            // each opponent decides in turn order (CR 101.4); the one who doesn't discard loses the life, then the whole process is done seven times
            loyalty(-8, Step.Repeat(n(7), listOf(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                Step.Pay(cost(discardACard), payer = Players.Bound("opponent"), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), loseLife(3, Players.Bound("opponent")))))))),
        )
    }

    // CR 701.20 (look, reveal), 401.4 (bottom of the library in any order)
    @Test
    fun quandrixApprentice() = card(
        name = "Quandrax Apprentice", cost = "{G}{U}", type = "Creature — Human Wizard", pt = "2/2",
        text = "Magecraft — Whenever you cast or copy an instant or sorcery spell, look at the top three cards of your library. You may reveal a land card from among them and put that card into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(magecraft(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(land, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))), move(Objects.Bound("chosen"), Zone.Hand),
        move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)))

    // CR 613.4b (a base power set), 611.2a
    @Test
    fun symmetrySage() = card(
        name = "Symmetric Sage", cost = "{U}", type = "Creature — Human Wizard", pt = "0/2",
        text = """
            Flying
            Magecraft — Whenever you cast or copy an instant or sorcery spell, target creature you control has base power 2 until end of turn.
        """,
    ) parsesTo abilities(Keyword.Flying, magecraft(
        untilEndOfTurn(target("creature"), Mechanic.SetPowerToughness(n(2), null)), targets = listOf(ownCreature)))

    // CR 614.1a (an "instead" replacement), 603.6c-ish: a granted trigger on leaving to exile, 113.12, 400.7
    @Test
    fun elementalExpressionist() = card(
        name = "Elemental Impressionist", cost = "{U/R}{U/R}{U/R}{U/R}", type = "Creature — Orc Wizard", pt = "4/4",
        text = """
            Magecraft — Whenever you cast or copy an instant or sorcery spell, choose target creature you control. Until end of turn, it gains "If this creature would leave the battlefield, exile it instead of putting it anywhere else" and "When this creature is put into exile, create a 4/4 blue and red Elemental creature token." (Each instance of that ability triggers separately.)
        """,
    ) parsesTo abilities(magecraft(
        gains(target("creature"),
            // CR 614.1a: "would leave the battlefield" is replaced by exile; CR 603.6c, 603.10a: the ability the permanent was given is a leaves-the-battlefield one
            static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, notTo = Zone.Exile),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile)))), affects = Objects.Self),
            triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile)),
                create(creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4)))),
        targets = listOf(ownCreature)))
}
