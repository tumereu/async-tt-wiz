package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 03: the planeswalkers that begin as creatures (CR 712.11, 400.7), mill, and conditions and damage of several recipients. */
class OriChunk03TransformAndConditionsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))
    private val toPlayerOrPlaneswalker = Recipients(target = "player or planeswalker")
    private val theOwner = Players.OwnerOf(Objects.Bound("exiled"))
    private fun returnTransformed(postBind: String? = null) = doing(Effect.Move(Objects.Bound("exiled"),
        Destination(Zone.Battlefield, transformed = true, controller = theOwner), postBind = postBind))
    private val exileSelf = move(Objects.Self, Zone.Exile, postBind = "exiled")
    private fun up(name: String, filter: ObjectFilter, max: Int = 1) = slot(name, filter, min = 0, max = max)
    private fun hasPowerEqualToughness() = ObjectFilter.Power(Comparison.Equal, toughness(Objects.Tested))

    // CR 120.1 (all the damage it has dealt this turn, added up), 603.2; the emblem goes to the players actually dealt damage (CR 615.1a, 114.2)
    @Test
    fun sarrel() = cardFaces(Layout.Transform,
        card(
            name = "Sarrel, Fire of Ashenvale",
            cost = "{1}{R}{R}",
            type = "Legendary Creature — Human Shaman",
            pt = "2/2",
            text = """
                Whenever you cast a red spell, untap Sarrel.
                {T}: Sarrel deals 1 damage to target player or planeswalker. If Sarrel has dealt 3 or more damage this turn, exile her, then return her to the battlefield transformed under her owner's control.
            """,
        ) to abilities(
            triggered(youCast(ObjectFilter.OfColor(ColorRef.Literal(Color.Red))), untapIt(Objects.Self)),
            activated(cost(tap),
                damage(1, toPlayerOrPlaneswalker),
                ifThen(Condition.HappenedThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), atLeast = 3, measure = Measure.Amount),
                    exileSelf, returnTransformed()),
                targets = listOf(playerOrPlaneswalker)),
        ),
        card(
            name = "Sarrel, Roaring Blaze",
            cost = null,
            type = "Legendary Planeswalker — Chandra",
            colorIndicator = "R",
            loyalty = "4",
            text = """
                [+1]: Sarrel deals 2 damage to target player or planeswalker.
                [−2]: Sarrel deals 2 damage to target creature.
                [−7]: Sarrel deals 6 damage to each opponent. Each player dealt damage this way gets an emblem with "At the beginning of your upkeep, this emblem deals 3 damage to you."
            """,
        ) to abilities(
            loyalty(1, damage(2, toPlayerOrPlaneswalker), targets = listOf(playerOrPlaneswalker)),
            loyalty(-2, damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
            loyalty(-7,
                doing(Effect.DealDamage(eachOpponent, n(6), Objects.Self, postBind = "damaged")),
                doing(Effect.CreateEmblem(listOf(triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), damage(3, Recipients(players = Players.You)))),
                    players = Players.Bound("damaged")))),
        ),
    )

    // CR 603.4 (an intervening "if"), 508.1k, 506.4 (declared as attackers, whatever became of the others); CR 508.1d (a requirement, in force only
    // during that turn, CR 611.2a); CR 205.1b, 615.1
    @Test
    fun theron() = cardFaces(Layout.Transform,
        card(
            name = "Theron, Hero of Kestos",
            cost = "{W}",
            type = "Legendary Creature — Human Soldier",
            pt = "2/1",
            text = """
                At end of combat, if Theron and at least two other creatures attacked this combat, exile Theron, then return him to the battlefield transformed under his owner's control.
                {2}{W}: Theron gains indestructible until end of turn.
            """,
        ) to abilities(
            triggered(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), exileSelf, returnTransformed(), interveningIf = Condition.And(listOf(
                Condition.ObjectMatches(Objects.Self, ObjectFilter.AttackedThisCombat),
                Condition.HappenedThisCombat(EventPattern.Attack(and(another, creature)), atLeast = 2, measure = Measure.Objects)))),
            activated(manaCost("{2}{W}"), gains(Objects.Self, Keyword.Indestructible)),
        ),
        card(
            name = "Theron, War-Tempered",
            cost = null,
            type = "Legendary Planeswalker — Gideon",
            colorIndicator = "W",
            loyalty = "3",
            text = """
                [+2]: Up to one target creature an opponent controls attacks Theron during its controller's next turn if able.
                [+1]: Until your next turn, target creature gains indestructible. Untap that creature.
                [0]: Until end of turn, Theron becomes a 4/4 Human Soldier creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
            """,
        ) to abilities(
            loyalty(2, doing(Effect.ApplyMechanics(listOf(Mechanic.MustAttack(toObjects(Objects.Self))), Affected.Objects(target("creature")),
                Duration.DuringNextTurnOf(Players.ControllerOf(target("creature"))))), targets = listOf(up("creature", creatureOpponentControls))),
            loyalty(1, doing(Effect.ApplyMechanics(listOf(has(Keyword.Indestructible)), Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
                untapIt(target("creature")), targets = listOf(slot("creature", creature))),
            loyalty(0,
                untilEndOfTurn(Objects.Self,
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf("Human", "Soldier").map { SubtypeRef.Literal(Subtype(it)) }),
                    Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Indestructible)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))),
                    affects = null, duration = Duration.EndOfTurn))),
        ),
    )

    // CR 608.2c: the token only when she was exiled and returned; CR 107.3a (X announced), 603.7c (the card in the graveyard when the emblem's trigger
    // resolves)
    @Test
    fun morwen() = cardFaces(Layout.Transform,
        card(
            name = "Morwen, Lapsed Healer",
            cost = "{1}{B}{B}",
            type = "Legendary Creature — Human Cleric",
            pt = "2/3",
            text = """
                Lifelink
                Whenever another nontoken creature you control dies, exile Morwen, Lapsed Healer, then return her to the battlefield transformed under her owner's control. If you do, create a 2/2 black Zombie creature token.
            """,
        ) to abilities(
            Keyword.Lifelink,
            triggered(dies(and(another, not(token), creature, you)), exileSelf, returnTransformed(postBind = "returned"),
                ifThen(Condition.NonEmpty("returned"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2)))),
        ),
        card(
            name = "Morwen, Defiant Gravecaller",
            cost = null,
            type = "Legendary Planeswalker — Liliana",
            colorIndicator = "B",
            loyalty = "3",
            text = """
                [+2]: Each player discards a card.
                [−X]: Return target nonlegendary creature card with mana value X from your graveyard to the battlefield.
                [−8]: You get an emblem with "Whenever a creature dies, return it to the battlefield under your control at the beginning of the next end step."
            """,
        ) to abilities(
            loyalty(2, discard(1, Players.Each(PlayerFilter.Any))),
            Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced("X"), -1))), Instructions(
                targets = listOf(slot("card", inYourGraveyard(not(legendary), creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))),
                steps = listOf(move(target("card"), Zone.Battlefield)), announced = listOf("X")), anyTime),
            loyalty(-8, doing(Effect.CreateEmblem(listOf(triggered(dies(creature),
                Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
                delayed(nextEndStep, move(Objects.Bound("sacrificed"), Zone.Battlefield, controller = Players.You)))), players = Players.You))),
        ),
    )

    // CR 603.4; CR 701.23a; CR 611.2a, 205.1b (they stay 6/6 creatures for good, and lands)
    @Test
    fun ilsa() = cardFaces(Layout.Transform,
        card(
            name = "Ilsa, Rootwood Seer",
            cost = "{2}{G}",
            type = "Legendary Creature — Elf Scout",
            pt = "2/2",
            text = """
                When Ilsa enters, you may search your library for a basic Forest card, reveal it, put it into your hand, then shuffle.
                Whenever a land you control enters, if you control seven or more lands, exile Ilsa, then return her to the battlefield transformed under her owner's control.
            """,
        ) to abilities(
            triggered(entersSelf, Step.May(listOf(search(and(ObjectFilter.Super(Supertype.Basic), sub("Forest")), reveal = true),
                move(Objects.Bound("found"), Zone.Hand), shuffle), player = Players.You)),
            triggered(enters(and(land, you)), exileSelf, returnTransformed(), interveningIf = Condition.Exists(and(land, you), atLeast = 7)),
        ),
        card(
            name = "Ilsa, Sage of Stones",
            cost = null,
            type = "Legendary Planeswalker — Nissa",
            colorIndicator = "G",
            loyalty = "3",
            text = """
                [+1]: Reveal the top card of your library. If it's a land card, put it onto the battlefield. Otherwise, put it into your hand.
                [−2]: Create Ashara, the Woken Wild, a legendary 4/4 green Elemental creature token.
                [−7]: Untap up to six target lands. They become 6/6 Elemental creatures. They're still lands.
            """,
        ) to abilities(
            loyalty(1,
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
                ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), land), move(Objects.Bound("revealed"), Zone.Battlefield),
                    otherwise = listOf(move(Objects.Bound("revealed"), Zone.Hand)))),
            loyalty(-2, create(TokenSpec.Defined(FaceDefinition("Ashara, the Woken Wild", colorIndicator = listOf(Color.Green), supertypes = listOf(Supertype.Legendary),
                types = listOf(CardType.Creature), subtypes = listOf(Subtype("Elemental")), power = PrintedNumber.Fixed(4), toughness = PrintedNumber.Fixed(4))))),
            loyalty(-7, untapIt(target("land")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                    Mechanic.SetPowerToughness(n(6), n(6))), Affected.Objects(target("land")), Duration.Indefinitely)),
                targets = listOf(up("land", land, max = 6))),
        ),
    )

    // CR 105.2, 701.17c: both of the cards that share a color are nonland; the whole process again while they do (CR 608.2c)
    @Test
    fun riddlersLessons() = card(
        name = "Riddler's Lessons",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            Whenever you draw a card, target opponent mills two cards. If two nonland cards that share a color were milled this way, repeat this process.
            {5}{U}: Draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), Objects.Where(Objects.Bound("milled"), nonland).let { milled ->
            Step.RepeatWhile(listOf(mill(2, Players.Target("opponent"), postBind = "milled")),
                Condition.ObjectMatches(Objects.Where(milled, ObjectFilter.Shares(SharedQuality.Color, milled)), ObjectFilter.Any))
        }, targets = listOf(targetOpponent)),
        activated(manaCost("{5}{U}"), draw(1), discard(1)),
    )

    // CR 107.3i, 608.2h
    @Test
    fun drowningShallows() = card(
        name = "Drowning Shallows",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Target player mills X cards, where X is the number of lands you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Mill(Players.Target("player"), count(and(land, you)))), targets = listOf(targetPlayer)),
    )

    // CR 614.1a, 614.6, 119.10
    @Test
    fun curdledRemedy() = card(
        name = "Curdled Remedy",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "If an opponent would gain life, that player loses that much life instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.GainLife(PlayerFilter.Opponent),
            instead = Instructions(steps = listOf(doing(Effect.LoseLife(Players.EventPlayer, Value.EventAmount)))))),
    )

    // CR 613.1d, 613.4b, 205.1b: each one's own mana value
    @Test
    fun firmamentOfSena() = card(
        name = "Firmament of Sena",
        cost = "{4}{W}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, you may return target enchantment card from your graveyard to the battlefield.
            As long as you control five or more enchantments, each other non-Aura enchantment you control is a creature in addition to its other types and has base power and base toughness each equal to its mana value.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Step.May(listOf(move(target("card"), Zone.Battlefield)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(enchantment)))),
        Value.Of(NumericProperty.ManaValue, Objects.Affected, Combine.Single).let { manaValue ->
            static(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(manaValue, manaValue),
                affects = Objects.Each(and(another, not(sub("Aura")), enchantment, you)), condition = Condition.Exists(and(enchantment, you), atLeast = 5))
        },
    )

    // CR 602.2b, 601.2f (the number of counters announced, none allowed), 605.1a
    @Test
    fun arcaneRelayStation() = card(
        name = "Arcane Relay Station",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Put a storage counter on this land.
            {T}, Remove any number of storage counters from this land: Add {C} for each storage counter removed this way.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{1}"), tap), counters(Objects.Self, 1, CounterKind.Named("storage"))),
        Ability.Activated(cost(tap, CostPart.RemoveCounters(CounterKind.Named("storage"), Value.Announced("X"), CostObjects.Self)), Instructions(
            steps = listOf(doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!, times = Value.Announced("X"))), Players.You))),
            announced = listOf("X")), anyTime),
    )

    // CR 113.7: a spell is its own source; its controller's own nongreen spells can't target it either
    @Test
    fun thornmothersWrath() = card(
        name = "Thornmother's Wrath",
        cost = "{5}{G}{G}",
        type = "Creature — Elemental",
        pt = "8/5",
        text = """
            This spell can't be countered.
            Haste
            This creature can't be the target of nongreen spells or abilities from nongreen sources.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Haste,
        static(Mechanic.CantBeTargeted(by = ObjectFilter.Any, fromSource = not(ObjectFilter.OfColor(ColorRef.Literal(Color.Green))))),
    )

    // CR 608.2f: one damage event, of a different amount to the creatures; CR 115.1: of the player targeted, or of the planeswalker's controller
    @Test
    fun sarrelsTemper() = card(
        name = "Sarrel's Temper",
        cost = "{4}{R}",
        type = "Instant",
        text = "Sarrel's Temper deals 4 damage to target player or planeswalker and 1 damage to each creature that player or that planeswalker's controller controls.",
    ) parsesTo abilities(
        spell(doing(Effect.DealDamage(toPlayerOrPlaneswalker, n(4), Objects.Self, also = listOf(DamageTo(toObjects(Objects.Each(and(creature,
            ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(PlayerFilter.Is(Players.Target("player or planeswalker")),
                PlayerFilter.Is(Players.ControllerOf(target("player or planeswalker"))))))))), n(1))))), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 120.1, 608.2f: the creature deals all of it at once, to creatures and to your opponents
    @Test
    fun sarrelsKindling() = card(
        name = "Sarrel's Kindling",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = "Target creature you control deals damage equal to its power to each other creature and each opponent.",
    ) parsesTo abilities(
        spell(damage(power(target("creature")), Recipients(players = Players.Each(PlayerFilter.Opponent),
            objects = Objects.Each(and(creature, not(ObjectFilter.Is(target("creature")))))), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2h: the controller of the artifact as it last existed
    @Test
    fun crushToSplinters() = card(
        name = "Crush to Splinters",
        cost = "{1}{R}",
        type = "Instant",
        text = "Destroy target artifact. Crush to Splinters deals 3 damage to that artifact's controller.",
    ) parsesTo abilities(
        spell(destroy(target("artifact")), damage(3, Recipients(players = Players.ControllerOf(target("artifact")))), targets = listOf(slot("artifact", artifact))),
    )

    // CR 208.1, 115.1: judged as it is targeted and again as the ability resolves (CR 608.2b)
    @Test
    fun boughbladeCuller() = card(
        name = "Boughblade Culler",
        cost = "{3}{B}{B}",
        type = "Creature — Elf Warrior",
        pt = "4/3",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature enters, you may destroy target non-Elf creature whose power and toughness aren't equal.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, Step.May(listOf(destroy(target("creature"))), player = Players.You),
            targets = listOf(slot("creature", and(not(sub("Elf")), creature, not(hasPowerEqualToughness()))))),
    )
}
