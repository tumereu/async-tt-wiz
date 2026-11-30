package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 01: foretell, part 1 (CR 702.143). Invented names, the real cards' oracle text. */
class KhmChunk01ForetellTest {
    private val reminder = "(During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)"

    // CR 702.143a, 601.2f: foretelling costs {1} less; CR 116.2h: it may be done whenever its player has priority, on any turn
    @Test
    fun cosmosCharger() = card(
        name = "Starfield Courser", cost = "{3}{U}", type = "Creature — Horse Spirit", pt = "3/3",
        text = """
            Flash
            Flying
            Foretelling cards from your hand costs {1} less and can be done on any player's turn.
            Foretell {2}{U} $reminder
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        static(Mechanic.CostChange(and(foretelling, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        playerStatic(Mechanic.ActivateAtInstantSpeed(foretelling)),
        foretell("{2}{U}"),
    )

    // CR 610.3: exiled until it leaves the battlefield; chosen as it resolves, any number including none (not targeted, CR 115.1)
    @Test
    fun gloriousProtector() = card(
        name = "Radiant Warden", cost = "{2}{W}{W}", type = "Creature — Angel Cleric", pt = "3/4",
        text = """
            Flash
            Flying
            When this creature enters, you may exile any number of non-Angel creatures you control until this creature leaves the battlefield.
            Foretell {2}{W}
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(not(sub("Angel")), creature, you), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), untilLeaves = Objects.Self))),
        foretell("{2}{W}"),
    )

    // CR 702.143c: "if this spell was foretold" replaces the "up to two" return with returning all of them
    @Test
    fun hauntingVoyage() = card(
        name = "Spectral Passage", cost = "{4}{B}{B}", type = "Sorcery",
        text = """
            Choose a creature type. Return up to two creature cards of that type from your graveyard to the battlefield. If this spell was foretold, return all creature cards of that type from your graveyard to the battlefield instead.
            Foretell {5}{B}{B} $reminder
        """,
    ) parsesTo abilities(
        spell(chooseCreatureType, Step.If(foretold,
            then = listOf(move(Objects.Each(inYourGraveyard(creature, ofThatType)), Zone.Battlefield)),
            otherwise = listOf(
                Step.Choose(Choice.Objects(inYourGraveyard(creature, ofThatType), n(0), n(2)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield)))),
        foretell("{5}{B}{B}"),
    )

    // CR 614.1c, 616.1: the next event of such objects entering, under any player's control, each of them a copy (CR 707.2)
    @Test
    fun mysticReflection() = card(
        name = "Mirrored Omen", cost = "{1}{U}", type = "Instant",
        text = """
            Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of the chosen creature.
            Foretell {U} $reminder
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(or(creature, ObjectFilter.Type(CardType.Planeswalker)), to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(ObjectFilter.Is(target("creature")), optional = false)))), null, Duration.EndOfTurn,
            uses = 1, perEvent = true)),
            targets = listOf(slot("creature", and(not(legendary), creature)))),
        foretell("{U}"),
    )

    // CR 702.143c: scry only if foretold
    @Test
    fun poisonTheCup() = card(
        name = "Tainted Goblet", cost = "{1}{B}{B}", type = "Instant",
        text = """
            Destroy target creature. If this spell was foretold, scry 2.
            Foretell {1}{B} $reminder
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), Step.If(foretold, then = listOf(scry(2))), targets = listOf(slot("creature", creature))),
        foretell("{1}{B}"),
    )

    // CR 113.6, 603.2: the upkeep trigger works on the battlefield and, while you control a Giant, in your graveyard; CR 119.7
    @Test
    fun quakebringer() = card(
        name = "Tremor Herald", cost = "{3}{R}{R}", type = "Creature — Giant Berserker", pt = "5/4",
        text = """
            Your opponents can't gain life.
            At the beginning of your upkeep, Tremor Herald deals 2 damage to each opponent. This ability triggers only if Tremor Herald is on the battlefield or if Tremor Herald is in your graveyard and you control a Giant.
            Foretell {2}{R}{R}
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantGainLife, players = Players.Each(PlayerFilter.Opponent)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), damage(2, eachOpponent),
            functionsIn = listOf(Zone.Battlefield, Zone.Graveyard),
            triggersOnlyIf = Condition.Or(listOf(
                Condition.ObjectMatches(Objects.Self, inZone(Zone.Battlefield)),
                Condition.And(listOf(Condition.ObjectMatches(Objects.Self, inZone(Zone.Graveyard)), Condition.Exists(and(sub("Giant"), you), atLeast = 1)))))),
        foretell("{2}{R}{R}"),
    )

    // CR 701.9a: the cards actually discarded; the difference drawn only when fewer
    @Test
    fun skullRaid() = card(
        name = "Cranial Plunder", cost = "{3}{B}", type = "Sorcery",
        text = """
            Target opponent discards two cards. If fewer than two cards were discarded this way, you draw cards equal to the difference.
            Foretell {1}{B} $reminder
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Discard(Players.Target("opponent"), n(2), ObjectFilter.Any, postBind = "discarded")),
            Step.If(Condition.Compare(Value.Count(Objects.Bound("discarded")), Comparison.Less, n(2)),
                then = listOf(doing(Effect.Draw(Players.You, Value.Difference(n(2), Value.Count(Objects.Bound("discarded"))))))),
            targets = listOf(targetOpponent)),
        foretell("{1}{B}"),
    )

    // CR 702.143c, 107.3: foretold, X tokens, X announced as it is cast for its foretell cost {X}{X}{W} (CR 601.2b; the cost paid names it, not
    // the spell's own text); cast another way, X is 0 (CR 107.3b)
    @Test
    fun starnheimUnleashed() = card(
        name = "Valkyrie Outpouring", cost = "{2}{W}{W}", type = "Sorcery",
        text = """
            Create a 4/4 white Angel Warrior creature token with flying and vigilance. If this spell was foretold, create X of those tokens instead.
            Foretell {X}{X}{W} $reminder
        """,
    ) parsesTo abilities(
        spell(Step.If(foretold, then = listOf(create(angelWarrior, Value.Announced("X"))), otherwise = listOf(create(angelWarrior)))),
        foretell("{X}{X}{W}"),
    )
    private val angelWarrior = creatureToken("Angel Warrior", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance))

    // CR 500.7: an extra turn after this one; CR 111.1
    @Test
    fun alrundsEpiphany() = card(
        name = "Seer's Revelation", cost = "{5}{U}{U}", type = "Sorcery",
        text = """
            Create two 1/1 blue Bird creature tokens with flying. Take an extra turn after this one. Exile Seer's Revelation.
            Foretell {4}{U}{U} $reminder
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Bird", listOf(Color.Blue), 1, 1, listOf(Keyword.Flying)), n(2)), doing(Effect.ExtraTurn(Players.You)),
            move(Objects.Self, Zone.Exile)),
        foretell("{4}{U}{U}"),
    )

    @Test
    fun auguryRaven() = card(
        name = "Omen Rook", cost = "{3}{U}", type = "Creature — Bird", pt = "3/3",
        text = """
            Flying
            Foretell {1}{U} $reminder
        """,
    ) parsesTo abilities(Keyword.Flying, foretell("{1}{U}"))

    // CR 603.2, 115.10: any permanent you control becoming the target of an opponent's spell or ability
    @Test
    fun battleMammoth() = card(
        name = "Warfront Mastodon", cost = "{3}{G}{G}", type = "Creature — Elephant", pt = "6/5",
        text = """
            Trample
            Whenever a permanent you control becomes the target of a spell or ability an opponent controls, you may draw a card.
            Foretell {2}{G}{G} $reminder
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.BecomesTarget(and(permanentFilter, you), opponents)), Step.May(listOf(draw(1)), Players.You)),
        foretell("{2}{G}{G}"),
    )

    // CR 701.22, 121.1
    @Test
    fun beholdTheMultiverse() = card(
        name = "Gaze Across Realms", cost = "{3}{U}", type = "Instant",
        text = """
            Scry 2, then draw two cards.
            Foretell {1}{U} $reminder
        """,
    ) parsesTo abilities(spell(scry(2), draw(2)), foretell("{1}{U}"))

    // CR 614.1a: only creatures dealt damage this way are exiled instead: those it dealt damage to this turn (prevented damage isn't dealt, CR
    // 615.1a, 120.1)
    @Test
    fun crushTheWeak() = card(
        name = "Grind the Frail", cost = "{2}{R}", type = "Sorcery",
        text = """
            Grind the Frail deals 2 damage to each creature. If a creature dealt damage this way would die this turn, exile it instead.
            Foretell {R} $reminder
        """,
    ) parsesTo abilities(
        spell(damage(2, toObjects(Objects.Each(creature))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(and(ObjectFilter.Is(Objects.Each(creature)), creature,
                    ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object)),
                    from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn))),
        foretell("{R}"),
    )

    // CR 120.3
    @Test
    fun demonBolt() = card(
        name = "Fiend Lance", cost = "{2}{R}", type = "Instant",
        text = """
            Fiend Lance deals 4 damage to target creature or planeswalker.
            Foretell {R} $reminder
        """,
    ) parsesTo abilities(
        spell(damage(4, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
        foretell("{R}"),
    )

    // CR 400.3: to its owner's hand
    @Test
    fun departTheRealm() = card(
        name = "Leave the Hall", cost = "{1}{U}", type = "Instant",
        text = """
            Return target nonland permanent to its owner's hand.
            Foretell {U} $reminder
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        foretell("{U}"),
    )

    // CR 701.8
    @Test
    fun doomskar() = card(
        name = "Ruinsky", cost = "{3}{W}{W}", type = "Sorcery",
        text = """
            Destroy all creatures.
            Foretell {1}{W}{W} $reminder
        """,
    ) parsesTo abilities(spell(destroy(Objects.Each(creature))), foretell("{1}{W}{W}"))

    // CR 603.2: the second spell you cast each turn
    @Test
    fun doomskarOracle() = card(
        name = "Ruinsky Seer", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "3/2",
        text = """
            Whenever you cast your second spell each turn, you gain 2 life.
            Foretell {W} $reminder
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2), gainLife(2)),
        foretell("{W}"),
    )

    // CR 611.2c: the creatures you control as it resolves
    @Test
    fun doomskarTitan() = card(
        name = "Ruinsky Colossus", cost = "{4}{R}{R}", type = "Creature — Giant Berserker", pt = "4/4",
        text = """
            When this creature enters, creatures you control get +1/+0 and gain haste until end of turn.
            Foretell {4}{R} $reminder
        """,
    ) parsesTo abilities(
        triggered(entersSelf, pump(Objects.Each(and(creature, you)), 1, 0, Mechanic.GainAbilities(listOf(Keyword.Haste)))),
        foretell("{4}{R}"),
    )
}
