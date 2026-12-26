package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk03bEffectsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val graveyardCards: Value = Value.Count(Objects.Each(ObjectFilter.And(yourGraveyard)))
    private fun emblem(vararg abilities: Ability): Step = doing(Effect.CreateEmblem(abilities.toList(), Players.You))

    // CR 606 (loyalty abilities), 115.1 (target creature card), 608.2h (its controller as it last existed), 404.2 (the target opponent's
    // own graveyard), 107.3a
    @Test
    fun lilianaDeathMage() = card(
        name = "Veyra, Death Adept",
        cost = "{4}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "4",
        text = """
            [+1]: Return up to one target creature card from your graveyard to your hand.
            [−3]: Destroy target creature. Its controller loses 2 life.
            [−7]: Target opponent loses 2 life for each creature card in their graveyard.
        """,
    ) parsesTo abilities(
        loyalty(1, move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0))),
        loyalty(-3, destroy(target("creature")), loseLife(2, Players.ControllerOf(target("creature"))), targets = listOf(slot("creature", creature))),
        loyalty(-7,
            doing(Effect.LoseLife(Players.Target("opponent"), Value.Times(count(and(creature, inZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), 2))),
            targets = listOf(targetOpponent)),
    )

    // CR 701.9b (an empty hand can't discard), 608.2e (all discard, then the opponents who couldn't lose life), 102.3 (you aren't your own
    // opponent), 113.6 (an emblem's ability, CR 114.4), 400.7 (the card put onto the battlefield is a new object that gains haste)
    @Test
    fun lilianaWakerOfTheDead() = card(
        name = "Veyra, Waker of Bones",
        cost = "{2}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "4",
        text = """
            [+1]: Each player discards a card. Each opponent who can't loses 3 life.
            [−3]: Target creature gets -X/-X until end of turn, where X is the number of cards in your graveyard.
            [−7]: You get an emblem with "At the beginning of combat on your turn, put target creature card from a graveyard onto the battlefield under your control. It gains haste."
        """,
    ) parsesTo abilities(
        loyalty(1, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
            ifThen(Condition.Compare(Value.HandSize(Players.Bound("player")), Comparison.Equal, n(0)),
                ifThen(Condition.PlayerMatches(Players.Bound("player"), PlayerFilter.Opponent), loseLife(3, Players.Bound("player"))),
                otherwise = listOf(discard(1, Players.Bound("player"))))))),
        loyalty(-3, untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(graveyardCards, -1), Value.Times(graveyardCards, -1))),
            targets = listOf(slot("creature", creature))),
        loyalty(-7, emblem(triggered(beginningOfCombatOnYourTurn,
            move(target("card"), Zone.Battlefield, controller = Players.You, postBind = "returned"),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("returned")), Duration.Indefinitely)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))))),
    )

    // CR 603.7c (a delayed trigger for the rest of the turn, each time), 603.2c (one or more attack: one event, "that many" its attackers),
    // 508.4 (tokens put onto the battlefield attacking), 114.4 (an emblem's ability)
    @Test
    fun basriKet() = card(
        name = "Bastian Kell",
        cost = "{1}{W}{W}",
        type = "Legendary Planeswalker — Basri",
        loyalty = "3",
        text = """
            [+1]: Put a +1/+1 counter on up to one target creature. It gains indestructible until end of turn.
            [−2]: Whenever one or more nontoken creatures attack this turn, create that many 1/1 white Soldier creature tokens that are tapped and attacking.
            [−6]: You get an emblem with "At the beginning of combat on your turn, create a 1/1 white Soldier creature token, then put a +1/+1 counter on each creature you control."
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creature")), gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.Attack(and(not(token), creature)), oneOrMore = true),
            Instructions(steps = listOf(doing(Effect.CreateToken(soldier, Value.EventAmount, Players.You, tapped = true, attacking = AttackTarget.Chosen)))),
            Duration.EndOfTurn, repeats = true))),
        loyalty(-6, emblem(triggered(beginningOfCombatOnYourTurn, create(soldier), counters(Objects.Each(creatureYouControl))))),
    )

    // CR 702.26a-b (phased out until its controller's untap step), 611.2b (until the end of your next turn), 608.2h (the creatures the target
    // opponent controls as it resolves)
    @Test
    fun teferiTimelessVoyager() = card(
        name = "Tovan, Timeless Drifter",
        cost = "{4}{U}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "4",
        text = """
            [+1]: Draw a card.
            [−3]: Put target creature on top of its owner's library.
            [−8]: Each creature target opponent controls phases out. Until the end of your next turn, they can't phase in. (Treat them and anything attached to them as though they don't exist.)
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1)),
        loyalty(-3, move(target("creature"), Zone.Library, position = 0), targets = listOf(slot("creature", creature))),
        loyalty(-8,
            doing(Effect.PhaseOut(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "phased")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantPhaseIn), Affected.Objects(Objects.Bound("phased")), Duration.UntilEndOfYourNextTurn)),
            targets = listOf(targetOpponent)),
    )

    // CR 613.4c (other Dogs get +1/+1), 615.1 (prevention of combat damage dealt to Dogs you control this turn)
    @Test
    fun packLeader() = card(
        name = "Pack Marshal",
        cost = "{1}{W}",
        type = "Creature — Dog",
        pt = "2/2",
        text = """
            Other Dogs you control get +1/+1.
            Whenever this creature attacks, prevent all combat damage that would be dealt this turn to Dogs you control.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Dog"), you))),
        triggered(attacksSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
            RecipientFilter(objects = ObjectFilter.Is(Objects.Each(and(sub("Dog"), you)))), combat = true))), null, Duration.EndOfTurn))),
    )

    // CR 115.3 (other target), 603.4 (intervening if), 400.3 (a permanent goes to its owner's hand), 603.10a (looked back at as it left)
    @Test
    fun barrinTolarianArchmage() = card(
        name = "Torvin, Tidal Archmage",
        cost = "{1}{U}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/2",
        text = """
            When Torvin enters, return up to one other target creature or planeswalker to its owner's hand.
            At the beginning of your end step, if a permanent was put into your hand from the battlefield this turn, draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("permanent"), Zone.Hand),
            targets = listOf(slot("permanent", and(another, or(creature, planeswalker)), min = 0))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), draw(1),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(permanentFilter, ObjectFilter.OwnedBy(PlayerFilter.You)),
                from = Zone.Battlefield, to = Zone.Hand), atLeast = 1, measure = Measure.Events)),
    )

    // CR 401.4 (the rest on the bottom in any order), 707.10 (a copy isn't cast: it wasn't cast from anywhere other than your hand)
    @Test
    fun seeTheTruth() = card(
        name = "Glimpse the Verity",
        cost = "{1}{U}",
        type = "Sorcery",
        text = "Look at the top three cards of your library. Put one of those cards into your hand and the rest on the bottom of your library in any order. " +
            "If this spell was cast from anywhere other than your hand, put each of those cards into your hand instead.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "looked")),
            ifThen(Condition.And(listOf(Condition.CastFrom(null, Objects.Self), Condition.Not(Condition.CastFrom(Zone.Hand, Objects.Self, owner = PlayerFilter.You)))),
                move(Objects.Bound("looked"), Zone.Hand),
                otherwise = listOf(
                    Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "picked", chooser = Players.You),
                    move(Objects.Bound("picked"), Zone.Hand),
                    move(Objects.Except(Objects.Bound("looked"), Objects.Bound("picked")), Zone.Library, position = -1))),
        ),
    )
}
