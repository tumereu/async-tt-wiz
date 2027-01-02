package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import arcanum.parser.cube.thisWay
import kotlin.test.Test

class M21Chunk02FightAndConditionsTest {
    private val handOfYou = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))
    private val discardYourHand = doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(handOfYou)))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val eot = Duration.EndOfTurn

    // CR 701.14a (fight), 115.3 ("another target": not this creature), 120.3 (dealt damage: that much to the target opponent), 702.12b
    @Test
    fun jeeringHobgoblin() = card(
        name = "Jeering Hobgoblin",
        cost = "{4}{R}",
        type = "Creature — Goblin",
        pt = "1/1",
        text = """
            Indestructible
            Whenever this creature is dealt damage, it deals that much damage to target opponent.
            {2}{R}, {T}: This creature fights another target creature.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            damage(Value.EventAmount, Recipients(players = Players.Target("opponent"))), targets = listOf(targetOpponent)),
        activated(cost(mana("{2}{R}"), tap), doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 614.1c (a replacement of how it enters: exiled instead), 601.2 (a permanent spell that resolves was cast), 111.1 (tokens aren't affected)
    @Test
    fun wardenOfTheThreshold() = card(
        name = "Warden of the Threshold",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            Flash
            If a nontoken creature would enter and it wasn't cast, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(token), creature, not(ObjectFilter.WasCast())), to = Zone.Battlefield),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
    )

    // CR 614.1a: triple the damage of any source you control; "to that permanent or player" names the same recipient
    @Test
    fun blazingUnshackling() = card(
        name = "Blazing Unshackling",
        cost = "{3}{R}{R}{R}",
        type = "Enchantment",
        text = "If a source you control would deal damage to a permanent or player, it deals triple that damage to that permanent or player instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Damage(you, RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
            modify = listOf(Modification.MultiplyAmount(3)))),
    )

    // CR 615.1a, 615.5 (the prevention and what follows it), 704.5 / 603.8 (a state trigger), 603.6c (leaves the battlefield), 104.3e
    @Test
    fun ninefoldWard() = card(
        name = "Ninefold Ward",
        cost = "{1}{W}{W}",
        type = "Enchantment",
        text = """
            Hexproof
            If a source would deal damage to you, prevent that damage and put an incarnation counter on this enchantment.
            When there are nine or more incarnation counters on this enchantment, exile it.
            When this enchantment leaves the battlefield, you lose the game.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You)),
            additional = Instructions(steps = listOf(counters(Objects.Self, 1, CounterKind.Named("incarnation")))), perSource = true)),
        Ability.Triggered(Trigger.State(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Named("incarnation"), atLeast = 9))),
            Instructions(steps = listOf(move(Objects.Self, Zone.Exile, postBind = "exiled")))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), doing(Effect.LoseGame(Players.You))),
    )

    // CR 601.2f, 118.7c (a reduction by coloured mana takes off those symbols), 725.1 (end the turn)
    @Test
    fun severedMoment() = card(
        name = "Severed Moment",
        cost = "{3}{U}{U}{U}",
        type = "Instant",
        text = """
            During your turn, this spell costs {2}{U}{U} less to cast.
            End the turn. (Exile all spells and abilities from the stack, including this card. The player whose turn it is discards down to their maximum hand size. Damage wears off, and "this turn" and "until end of turn" effects end.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}{U}{U}")!!, n(1))), condition = Condition.YourTurn),
        spell(doing(Effect.EndTurn)),
    )

    // CR 613.1f (layer 6: the abilities of whichever card is on top), 401.5 (a revealed top card), 601.3 (casting from the library)
    @Test
    fun peekingLookout() {
        val top = Objects.LibraryCards(Players.You, n(1), fromTop = true)
        card(
            name = "Peeking Lookout",
            cost = "{R}{R}",
            type = "Creature — Goblin Rogue",
            pt = "2/2",
            text = """
                Play with the top card of your library revealed.
                You may cast Goblin spells from the top of your library.
                As long as the top card of your library is a Goblin card, this creature has all activated abilities of that card.
            """,
        ) parsesTo abilities(
            playerStatic(Mechanic.MayLookAt(top, reveal = true)),
            static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, resultingSpell = sub("Goblin")),
                affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
            static(Mechanic.GainAbilitiesOf(top), condition = Condition.ObjectMatches(top, sub("Goblin"))),
        )
    }

    // CR 701.23 (a library searched only when chosen; shuffled only then), 603.2d (an additional trigger while the condition holds)
    @Test
    fun shrineOfEveryPath() = card(
        name = "Shrine of Every Path",
        cost = "{W}{U}{B}{R}{G}",
        type = "Legendary Enchantment — Shrine",
        text = """
            At the beginning of your upkeep, you may search your library and/or graveyard for a Shrine card and put it onto the battlefield. If you search your library this way, shuffle.
            If a triggered ability of another Shrine you control triggers while you control six or more Shrines, that ability triggers an additional time.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Step.May(listOf(
            doing(Effect.Search(Players.You, sub("Shrine"), max = n(1), zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You,
                zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Battlefield),
            ifThen(Condition.Searched("found", Zone.Library), shuffle),
        ), player = Players.You)),
        static(Mechanic.TriggersAdditionalTime(null, and(another, sub("Shrine"), you, permanentFilter)), condition = Condition.Exists(and(sub("Shrine"), you), atLeast = 6)),
    )

    // CR 606 (loyalty abilities), 601.2a (cast from the graveyard), 614.1a (exiled instead), 118.9 / 611.2c (a permission for the turn, for every
    // card in your hand then)
    @Test
    fun vessaEmberConduit() {
        val redInstantOrSorcery = or(and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), instant), and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), sorcery))
        card(
            name = "Vessa, Ember Conduit",
            cost = "{4}{R}{R}",
            type = "Legendary Planeswalker — Chandra",
            loyalty = "5",
            text = """
                [+1]: Vessa deals 3 damage to each opponent.
                [−2]: You may cast target red instant or sorcery card from your graveyard. If that spell would be put into your graveyard, exile it instead.
                [−8]: Discard your hand, then draw seven cards. Until end of turn, you may cast spells from your hand without paying their mana costs.
            """,
        ) parsesTo abilities(
            loyalty(1, damage(3, eachOpponent)),
            loyalty(-2,
                Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, bind = "spell", caster = Players.You))), player = Players.You),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("spell")), from = Zone.Stack, to = Zone.Graveyard),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.Indefinitely)),
                targets = listOf(slot("card", inYourGraveyard(redInstantOrSorcery))),
            ),
            loyalty(-8,
                discardYourHand,
                draw(7),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Hand, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You)),
                    Affected.Objects(Objects.Each(handOfYou)), eot)),
            ),
        )
    }

    // CR 400.7 (the exiled cards), 305.1 / 601.2a (played from exile this turn), 701.23a (two zones searched), 105.2 ("red" describes both types)
    @Test
    fun vessaBlazingHeart() {
        val redInstantOrSorcery = and(or(instant, sorcery), ObjectFilter.OfColor(ColorRef.Literal(Color.Red)))
        card(
            name = "Vessa, Blazing Heart",
            cost = "{3}{R}{R}",
            type = "Legendary Planeswalker — Chandra",
            loyalty = "5",
            text = """
                [+1]: Discard your hand, then exile the top three cards of your library. Until end of turn, you may play cards exiled this way.
                [+1]: Vessa deals 2 damage to any target.
                [−9]: Search your graveyard and library for any number of red instant and/or sorcery cards, exile them, then shuffle. You may cast them this turn. Add six {R}.
            """,
        ) parsesTo abilities(
            loyalty(1,
                discardYourHand,
                move(Objects.LibraryCards(Players.You, n(3), fromTop = true), Zone.Exile, postBind = "exiled").thisWay(),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), eot)),
            ),
            loyalty(1, damage(2, toAny), targets = listOf(anyTarget)),
            loyalty(-9,
                doing(Effect.Search(Players.You, redInstantOrSorcery,
                    max = count(and(redInstantOrSorcery, or(inZone(Zone.Graveyard), inZone(Zone.Library)), ObjectFilter.OwnedBy(PlayerFilter.You))),
                    zones = listOf(Zone.Graveyard, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
                move(Objects.Bound("found"), Zone.Exile, postBind = "exiled"),
                shuffle,
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), eot)),
                add(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}{R}{R}{R}")!!)),
            ),
        )
    }

    // CR 610.3 (exiled until it leaves), 607.2a ("exiled with": the linked ability's cards), 118.9 (without paying), 611.2a (one spell in all)
    @Test
    fun effigyOfPersistence() = card(
        name = "Effigy of Persistence",
        cost = "{2}{W}",
        type = "Artifact",
        text = """
            When this artifact enters, exile all creature cards with mana value 3 or less from your graveyard until this artifact leaves the battlefield.
            {1}{W}, {T}: Until end of turn, you may cast a creature spell from among cards exiled with this artifact without paying its mana cost.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(Objects.Each(inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
        ),
        activated(cost(mana("{1}{W}"), tap),
            // reaudit fixes 22, CR 601.3e: "a creature spell" is the spell's kind, on every card exiled with it
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You, total = 1,
                resultingSpell = creature)), Affected.Objects(Objects.Remembered("exiled")), eot)),
        ),
    )

    // CR 115.3 ("another target creature": a different object), 611.2a (until end of turn covers both)
    @Test
    fun noviceBlunder() = card(
        name = "Novice Blunder",
        cost = "{U}",
        type = "Instant",
        text = "Until end of turn, target creature gets +0/+2 and another target creature gets -2/-0.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 0, 2),
            pump(target("second creature"), -2, 0),
            targets = listOf(slot("creature", creature), slot("second creature", creature).copy(distinctFrom = listOf("creature"))),
        ),
    )

    // CR 601.2f (X fixed as the cost is determined), 120.1 (every source's noncombat damage to opponents this turn), 603.2 (a trigger per opponent)
    @Test
    fun cinderhostColossus() = card(
        name = "Cinderhost Colossus",
        cost = "{5}{R}",
        type = "Creature — Elemental",
        pt = "6/6",
        text = """
            This spell costs {X} less to cast, where X is the total amount of noncombat damage dealt to your opponents this turn.
            Trample
            Whenever a source you control deals noncombat damage to an opponent, this creature deals that much damage to target creature or planeswalker that player controls.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!,
            Value.EventsThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent), combat = false), Measure.Amount)))),
        Keyword.Trample,
        triggered(on(EventPattern.Damage(you, RecipientFilter(players = PlayerFilter.Opponent), combat = false)),
            damage(Value.EventAmount, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 606.3 (loyalty abilities any time you could cast an instant, still once each turn), 702.26 (phasing), 500.7 (two extra turns)
    @Test
    fun orondeKeeperOfHours() = card(
        name = "Oronde, Keeper of Hours",
        cost = "{2}{U}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "3",
        text = """
            You may activate loyalty abilities of Oronde on any player's turn any time you could cast an instant.
            [+1]: Draw a card, then discard a card.
            [−3]: Target creature you don't control phases out. (Treat it and anything attached to it as though they don't exist until its controller's next turn.)
            [−10]: Take two extra turns after this one.
        """,
    ) parsesTo abilities(
        static(Mechanic.LoyaltyAtInstantSpeed),
        loyalty(1, draw(1), discard(1)),
        loyalty(-3, doing(Effect.PhaseOut(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
        loyalty(-10, Step.Repeat(n(2), listOf(doing(Effect.ExtraTurn(Players.You))))),
    )

    // CR 601.2f (a cost reduction for spells with flying), 702.9 (flying)
    @Test
    fun skygazerOfTheOrbs() = card(
        name = "Skygazer of the Orbs",
        cost = "{W}{U}",
        type = "Creature — Bird Wizard",
        pt = "2/2",
        text = """
            Flying
            Creature spells with flying you cast cost {1} less to cast.
            Whenever another creature you control with flying enters, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(creature, spellFilter, kw(Keyword.Flying.kind), you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(enters(and(another, creature, you, kw(Keyword.Flying.kind))), pump(Objects.Self, 1, 1)),
    )

    // CR 701.20a (reveal), 610.3 (exiled until this creature leaves the battlefield)
    @Test
    fun sailclothPilferer() = card(
        name = "Sailcloth Pilferer",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "1/2",
        text = """
            Flying
            When this creature enters, target opponent reveals their hand. You choose a noncreature, nonland card from it. Exile that card until this creature leaves the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(not(creature), not(land)), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 201.3 / 205.4c (a card name other than a basic land's), 701.23 (search, exile), 400.7 (the cards that were in the hand, noted before they
    // move), 111.2 (that player creates the tokens)
    @Test
    fun graveNamecaller() {
        val opponent = Players.Target("opponent")
        card(
            name = "Grave Namecaller",
            cost = "{1}{B}{B}",
            type = "Sorcery",
            text = "Choose a card name other than a basic land card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. That player shuffles, then creates a 2/2 black Zombie creature token for each card exiled from their hand this way.",
        ) parsesTo abilities(
            spell(
                Step.Choose(Choice.CardName(not(basicLand())), bind = "name", chooser = Players.You),
                doing(Effect.Search(opponent, ObjectFilter.ChosenName("name"),
                    max = count(and(ObjectFilter.OwnedBy(PlayerFilter.Is(opponent)), or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))),
                    zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
                Step.Bind(Objects.Where(Objects.Bound("found"), inZone(Zone.Hand)), "exiled from hand"),
                Step.Do(Effect.Move(Objects.Bound("found"), arcanum.api.Destination(Zone.Exile), preBind = "exiled this way", arrivedOnly = true)),
                doing(Effect.Shuffle(opponent)),
                doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), Value.Count(Objects.Where(Objects.Bound("exiled from hand"), ObjectFilter.Is(Objects.Bound("exiled this way")))), opponent)),
                targets = listOf(targetOpponent),
            ),
        )
    }

    // CR 700.2 (modes), 611.2c (the creatures there as it resolves), 122.8 / 704.5i (loyalty counters removed from each planeswalker)
    @Test
    fun blightedMiasma() = card(
        name = "Blighted Miasma",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • All creatures get -2/-2 until end of turn.
            • Remove two loyalty counters from each planeswalker.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(Objects.Each(creature), -2, -2)),
            mode(doing(Effect.RemoveCounters(Objects.Each(planeswalker), CounterKind.Loyalty, n(2)))),
        ),
    )
}
