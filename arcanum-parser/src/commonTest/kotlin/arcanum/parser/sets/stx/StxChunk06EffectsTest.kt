package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk06EffectsTest {
    private val x: Value = Value.Announced(name = "X")
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val notLegendary = CopyException.Types(removeSupertypes = listOf(Supertype.Legendary))
    private fun opponentWithMoreCardsThanYou(plus: Int?): Condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent,
        PlayerFilter.Where(if (plus == null) Condition.Compare(Value.HandSize(Players.Tested), Comparison.Greater, Value.HandSize(Players.You))
            else Condition.Compare(Value.HandSize(Players.Tested), Comparison.AtLeast, Value.Sum(listOf(Value.HandSize(Players.You), n(plus))))))), atLeast = 1)

    // CR 202.3, 208.1: one card for each distinct power among them
    @Test
    fun gildedProportion() = card(
        name = "Gilded Proportion",
        cost = "{1}{G}{U}",
        type = "Sorcery",
        text = "Draw a card for each different power among creatures you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, Value.CountDistinct(Objects.Each(creatureYouControl), SharedQuality.Number(NumericProperty.Power))))),
    )

    // CR 608.2c: three cards instead of the two drawn when an opponent has more, if an opponent has at least four more
    @Test
    fun lessonsOfTheElders() = card(
        name = "Lessons of the Elders",
        cost = "{2}{U}",
        type = "Sorcery — Lesson",
        text = "If an opponent has more cards in hand than you, draw two cards. Draw three cards instead if an opponent has at least four more cards in hand than you.",
    ) parsesTo abilities(
        spell(ifThen(opponentWithMoreCardsThanYou(plus = null), ifThen(opponentWithMoreCardsThanYou(plus = 4), draw(3), otherwise = listOf(draw(2))))),
    )

    // CR 120.4a: the damage beyond lethal goes to the creature's controller in the same event
    @Test
    fun hueTempest() = card(
        name = "Hue Tempest",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = "Hue Tempest deals 5 damage to target creature. Excess damage is dealt to that creature's controller instead.",
    ) parsesTo abilities(
        spell(doing(Effect.DealDamage(toObjects(target("creature")), n(5), Objects.Self, excessTo = Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.9a; CR 608.2c: "that player" is the target player
    @Test
    fun mindVacancy() = card(
        name = "Mind Vacancy",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Target player discards two cards. Then exile that player's graveyard.",
    ) parsesTo abilities(
        spell(discard(2, Players.Target("player")),
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile),
            targets = listOf(targetPlayer)),
    )

    // CR 107.3a, 601.2b-c: X is announced before the targets, so it limits them; CR 115.4: any target
    @Test
    fun thunderousArcana() = card(
        name = "Thunderous Arcana",
        cost = "{X}{X}{X}{R}{R}",
        type = "Sorcery",
        text = "Thunderous Arcana deals five times X damage to each of up to X targets.",
    ) parsesTo abilities(
        spell(damage(Value.Times(x, 5), Recipients(target = "any")), targets = listOf(anyTarget.copy(min = n(0), max = x)), announced = listOf("X")),
    )

    // CR 707.10, 707.10f: the copy of a creature spell becomes a token; CR 205.4: it isn't legendary
    @Test
    fun twinConcentration() = card(
        name = "Twin Concentration",
        cost = "{G}{U}",
        type = "Instant",
        text = "Copy target creature spell you control, except it isn't legendary if the spell is legendary. (A copy of a creature spell becomes a token.)",
    ) parsesTo abilities(
        spell(doing(Effect.CopySpell(target("spell"), Players.You, newTargets = false, except = listOf(notLegendary))),
            targets = listOf(slot("spell", and(creature, spellFilter, you)))),
    )

    // CR 603.2, 707.10: copies as the trigger resolves, one for each other instant and sorcery spell you cast this turn (CR 608.2h: before or
    // after this one); CR 707.10c: new targets for the copies
    @Test
    fun displayOfResolve() = card(
        name = "Display of Resolve",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            When you cast this spell, copy it for each other instant and sorcery spell you've cast this turn. You may choose new targets for the copies.
            Put a +1/+1 counter on target creature. It gains vigilance until end of turn.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            Step.Repeat(Value.EventsThisTurn(EventPattern.Cast(and(not(ObjectFilter.Is(Objects.Self)), or(instant, sorcery)), PlayerFilter.You), Measure.Events),
                listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))))),
        spell(counters(target("creature"), 1), gains(target("creature"), Keyword.Vigilance), targets = listOf(slot("creature", creature))),
    )

    // CR 702.15b: lifelink on the spells; CR 400.7: the card exiled is the one castable; CR 608.2d: no target, one at random; CR 614.1a
    @Test
    fun luminousScrollkeeper() = card(
        name = "Luminous Scrollkeeper",
        cost = "{2}{R}{W}",
        type = "Creature — Dwarf Cleric",
        pt = "2/4",
        text = """
            Instant and sorcery spells you control have lifelink.
            At the beginning of your upkeep, exile an instant or sorcery card at random from your graveyard. You may cast it this turn. If a spell cast this way would be put into your graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), affects = Objects.Each(and(or(instant, sorcery), spellFilter, you))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.Move(Objects.Random(Objects.Each(inYourGraveyard(instantOrSorcery)), n(1)), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, then = Destination(Zone.Exile),
                thenInsteadOf = Zone.Graveyard)), Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
    )

    private val each = Objects.Bound("each")
    private val returnEachWithCounters = doing(Effect.Move(each, Destination(Zone.Battlefield, controller = Players.OwnerOf(each), counters = listOf(
        CountersToPut(p1p1, Value.If(Condition.ObjectMatches(each, creature), n(1))),
        CountersToPut(CounterKind.Loyalty, Value.If(Condition.ObjectMatches(each, planeswalker), n(1)))))))

    // CR 603.7c: one delayed trigger at the next end step; CR 122.6, 614.1c: each enters with the counters for what it is; CR 110.2: its owner
    @Test
    fun termsConclusion() = card(
        name = "Term's Conclusion",
        cost = "{3}{W}",
        type = "Instant",
        text = "Exile any number of target creatures and/or planeswalkers you control. At the beginning of the next end step, return each of them to the battlefield under its owner's control. Each of them enters with an additional +1/+1 counter on it if it's a creature and an additional loyalty counter on it if it's a planeswalker.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)), Instructions(steps = listOf(
                Step.ForEach(Each.Objects(Objects.Bound("exiled")), "each", together = true, steps = listOf(returnEachWithCounters)))))),
            targets = listOf(slot("permanent", and(or(creature, planeswalker), you), min = 0, max = null))),
    )

    // CR 601.2f (cost reduction), 606.3 (loyalty abilities), 608.2c (more damage instead), 114.1 (emblem), 707.10c (copy with new targets);
    // back face: 613.4b (base power and toughness until your next turn), 608.2h (each exiled permanent's last controller), 111.1
    @Test
    fun rowenaScholarOfEmbersWillaScholarOfRime() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Rowena, Scholar of Embers", cost = "{2}{R}", type = "Legendary Planeswalker — Rowan", loyalty = "2",
            text = """
                Instant and sorcery spells you cast cost {1} less to cast.
                [+1]: Rowena deals 1 damage to each opponent. If you've drawn three or more cards this turn, she deals 3 damage to each opponent instead.
                [−4]: You get an emblem with "Whenever you cast an instant or sorcery spell, you may pay {2}. If you do, copy that spell. You may choose new targets for the copy."
            """,
        ) to abilities(
            static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            loyalty(1, ifThen(Condition.HappenedThisTurn(EventPattern.Draw(PlayerFilter.You), atLeast = 3, measure = Measure.Events),
                damage(3, eachOpponent), otherwise = listOf(damage(1, eachOpponent)))),
            loyalty(-4, emblem(triggered(youCast(or(instant, sorcery)),
                Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
                Step.If(Condition.Did("paid"), then = listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))))))),
        ),
        card(
            name = "Willa, Scholar of Rime", cost = "{4}{U}", type = "Legendary Planeswalker — Will", loyalty = "4",
            text = """
                Instant and sorcery spells you cast cost {1} less to cast.
                [+1]: Up to one target creature has base power and toughness 0/2 until your next turn.
                [−3]: Draw two cards.
                [−7]: Exile up to five target permanents. For each permanent exiled this way, its controller creates a 4/4 blue and red Elemental creature token.
            """,
        ) to abilities(
            static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            loyalty(1, doing(Effect.ApplyMechanics(listOf(Mechanic.SetPowerToughness(n(0), n(2))), Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
                targets = listOf(slot("creature", creature, min = 0))),
            loyalty(-3, draw(2)),
            loyalty(-7,
                doing(Effect.Move(target("permanents"), Destination(Zone.Exile), preBind = "permanent", postBind = "exiled", arrivedOnly = true)),
                Step.ForEach(Each.Objects(Objects.Bound("permanent")), "each", listOf(doing(Effect.CreateToken(
                    creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4), n(1), Players.ControllerOf(Objects.Bound("each")))))),
                targets = listOf(slot("permanents", and(permanentFilter), min = 0, max = 5))),
        ),
    )

    // CR 700.2b, 603.3c: two modes or none; CR 601.2c, 115.3: each chosen mode targets a different player
    @Test
    fun shadowquillAncient() = card(
        name = "Shadowquill Ancient",
        cost = "{3}{W}{B}",
        type = "Legendary Creature — Elder Dragon",
        pt = "2/5",
        text = """
            Flying, double strike
            At the beginning of combat on your turn, you may choose two. Each mode must target a different player.
            • Target player creates a 2/1 white and black Inkling creature token with flying.
            • Target player draws a card and loses 1 life.
            • Target player puts a +1/+1 counter on each creature they control.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.DoubleStrike,
        Ability.Triggered(beginningOfCombatOnYourTurn, Instructions(modes = Modes(listOf(
            Mode(Instructions(targets = listOf(targetPlayer.copy(distinctFrom = listOf("player2", "player3"))), steps = listOf(
                doing(Effect.CreateToken(creatureToken("Inkling", listOf(Color.White, Color.Black), 2, 1, abilities = listOf(Keyword.Flying)), n(1),
                    Players.Target("player")))))),
            Mode(Instructions(targets = listOf(targetPlayer.copy(name = "player2", distinctFrom = listOf("player", "player3"))), steps = listOf(
                draw(1, Players.Target("player2")), loseLife(1, Players.Target("player2"))))),
            Mode(Instructions(targets = listOf(targetPlayer.copy(name = "player3", distinctFrom = listOf("player", "player2"))), steps = listOf(
                // CR 122.6: that player puts them
                doing(Effect.PutCounters(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player3"))))), p1p1, n(1),
                    by = Players.Target("player3")))))),
        ), min = 2, max = 2, chooser = Players.You, optional = true))),
    )

    // CR 700.2 (modes); CR 201.4a (a card name), 611.2c (the name fixed as it resolves), 101.2 (can't cast); CR 611.2b (until your next turn),
    // 602.5 (activated abilities can't be activated, mana abilities too)
    @Test
    fun scholasticSuspension() = card(
        name = "Scholastic Suspension",
        cost = "{1}{W}",
        type = "Sorcery — Lesson",
        text = """
            Choose one —
            • Choose a nonland card name. Opponents can't cast spells with the chosen name until your next turn.
            • Choose target nonland permanent. Until your next turn, it can't attack or block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        modal(
            mode(Step.Choose(Choice.CardName(nonland), bind = "name", chooser = Players.You),
                doing(Effect.ApplyMechanics(listOf(Mechanic.CantCast(ObjectFilter.ChosenName("name"))), Affected.Players(Players.Each(PlayerFilter.Opponent)),
                    Duration.UntilYourNextTurn))),
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true)),
                Affected.Objects(target("permanent")), Duration.UntilYourNextTurn)),
                targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        ),
    )

    // CR 700.2 (modes), 107.3a (X announced), 115.1 (targets); CR 122.1, 306.5b: twice X loyalty counters removed
    @Test
    fun faceTheBygone() = card(
        name = "Face the Bygone",
        cost = "{X}{B}",
        type = "Sorcery — Lesson",
        text = """
            Choose one —
            • Return target planeswalker card with mana value X or less from your graveyard to the battlefield.
            • Remove twice X loyalty counters from target planeswalker an opponent controls.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(move(target("card"), Zone.Battlefield),
                targets = listOf(slot("card", inYourGraveyard(planeswalker, ObjectFilter.ManaValue(Comparison.AtMost, x))))),
            mode(doing(Effect.RemoveCounters(target("planeswalker"), CounterKind.Loyalty, Value.Times(x, 2))),
                targets = listOf(slot("planeswalker", and(planeswalker, opponents)))),
        ))),
    )

    // CR 712.1 (modal double-faced); CR 613.4c (+5/+5 while you control eight lands); CR 707.2, 613.1a (copy effects), 205.4 (not legendary),
    // 611.2c (the creatures you control as it resolves, other than the target)
    @Test
    fun brawnTheoristResonantFormula() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Brawn Theorist", cost = "{1}{G}{G}", type = "Creature — Troll Druid", pt = "3/3",
            text = """
                Trample
                As long as you control eight or more lands, this creature gets +5/+5.
            """,
        ) to abilities(
            Keyword.Trample,
            static(pt(5, 5), condition = Condition.Exists(and(land, you), atLeast = 8)),
        ),
        card(
            name = "Resonant Formula", cost = "{3}{U}{U}", type = "Sorcery",
            text = "Choose target creature you control. Each other creature you control becomes a copy of it until end of turn, except those creatures aren't legendary.",
        ) to abilities(
            spell(untilEndOfTurn(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creatureYouControl)), Mechanic.CopyOf(target("creature"), listOf(notLegendary))),
                targets = listOf(slot("creature", creatureYouControl))),
        ),
    )

    // CR 603.7c: a delayed trigger for the turn on the target's death; CR 603.10a, 608.2h: lesser than the mana value it had; CR 701.23 (search)
    @Test
    fun hastyRenewal() = card(
        name = "Hasty Renewal",
        cost = "{1}{B}{G}",
        type = "Instant",
        text = "Choose target creature. When that creature dies this turn, search your library for a creature card with lesser mana value, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(diesTarget, Instructions(steps = listOf(
            search(and(creature, ObjectFilter.ManaValue(Comparison.Less, Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Before), Combine.Single)))),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle)), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )
    private val diesTarget = on(EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard))

    // CR 303.4 (Aura), 508.1c/509.1c (can't attack or block), 602.5 (can't be activated); CR 602.2, 307.1: only an opponent may activate it,
    // in their own main phase with an empty stack
    @Test
    fun confinementEddy() = card(
        name = "Confinement Eddy",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant nonland permanent
            Enchanted permanent can't attack or block, and its activated abilities can't be activated.
            {3}: Destroy this Aura. Only your opponents may activate this ability and only as a sorcery.
        """,
    ) parsesTo abilities(
        enchant(and(nonland, permanentFilter)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
        activated(cost(mana("{3}")), destroy(Objects.Self), rules = ActivationRules(timing = Timing.Sorcery, activatedBy = PlayerFilter.Opponent)),
    )
}
