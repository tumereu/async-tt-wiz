package arcanum.parser.sets.emn

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Eldritch Moon chunk 03: copy effects between a creature and the one it met (CR 707.2), damage and counts read from what was sacrificed, discarded or
 * blocked, and a trigger on being sacrificed while a spell with emerge is cast (CR 702.119).
 */
class EmnChunk03EffectsTest {
    private val x: Value = Value.Announced("X")
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    private fun handOf(player: Players): ObjectFilter = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player)))

    // ---- Copies

    // CR 508.1m, 115.1 (another target), 118.12 ("if you do"), 707.2 + 608.2h (a copy of the creature as it last existed), 611.2a (until end of turn), 603.7c
    // (the delayed trigger returns the card this ability exiled), 110.2a (under its owner's control)
    @Test
    fun stolenFaceSkulker() = card(
        name = "Stolen-Face Skulker",
        cost = "{2}{U}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/3",
        text = """
            Whenever this creature attacks, you may exile another target nontoken creature. If you do, this creature becomes a copy of that creature until end of turn. Return the exiled card to the battlefield under its owner's control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        triggered(
            attacksSelf,
            Step.Pay(payer = Players.You, bind = "paid", steps = listOf(
                move(target("creature"), Zone.Exile, postBind = "exiled"),
                doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            )),
            ifThen(Condition.Did("paid"),
                untilEndOfTurn(Objects.Self, Mechanic.CopyOf(target("creature"))),
                delayed(stepBegins(TurnStep.End, PlayerFilter.Any),
                    move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))),
            targets = listOf(slot("creature", and(another, not(token), creature))),
        ),
    )

    // CR 510.2 (combat damage), 603.2, 707.2, 611.2a (no duration: for as long as it stays on the battlefield)
    @Test
    fun creepingSameness() = card(
        name = "Creeping Sameness",
        cost = "{G}",
        type = "Creature — Spirit",
        pt = "1/3",
        text = "Whenever this creature deals combat damage to a creature, that creature becomes a copy of this creature.",
    ) parsesTo abilities(
        triggered(
            on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = creature), combat = true)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(Objects.Self)), Affected.Objects(Objects.EventObject(EventRole.Object)), Duration.Indefinitely)),
        ),
    )

    // ---- Combat

    // CR 509.3b, 509.3d (once for each creature), 608.2f (one action: the creature and its controller are dealt damage at once), 608.2h (its last controller)
    @Test
    fun gatheredPackleaders() = card(
        name = "Gathered Packleaders",
        cost = "{5}{R}",
        type = "Creature — Wolf",
        pt = "5/5",
        text = "Whenever this creature blocks or becomes blocked by a creature, this creature deals 3 damage to that creature and 3 damage to that creature's controller.",
    ) parsesTo abilities(
        triggered(
            Trigger.On(listOf(
                EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true),
                EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true),
            )),
            damage(3, Recipients(objects = Objects.EventObject(EventRole.OtherCombatant),
                players = Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))),
        ),
    )

    // CR 701.8a, 509.1g (the attackers it was declared as blocking, also once it has left the battlefield), 611.2c, 702.19d
    @Test
    fun gallopOver() = card(
        name = "Gallop Over",
        cost = "{R}{W}",
        type = "Instant",
        text = "Destroy target blocking creature. Creatures that were blocked by that creature this combat gain trample until end of turn.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            gains(Objects.Each(and(creature, ObjectFilter.ThisCombat(EventPattern.Block(ObjectFilter.Is(target("creature")), ObjectFilter.Any),
                role = EventRole.OtherCombatant))), Keyword.Trample),
            targets = listOf(slot("creature", and(ObjectFilter.HasStatus(arcanum.api.Status.Blocking), creature))),
        ),
    )

    // CR 615.1a, 609.7 (any source but a Human one, judged as it would deal the damage; one with no creature type isn't a Human, CR 205.3m)
    @Test
    fun driveBackTheUnnatural() = card(
        name = "Drive Back the Unnatural",
        cost = "{1}{W}",
        type = "Instant",
        text = "Prevent all damage that would be dealt this turn by non-Human sources.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(not(sub("Human")), RecipientFilter()))), null, Duration.EndOfTurn))),
    )

    // ---- What a cost sacrificed or discarded

    // CR 118.1 (one instruction: all sacrificed at once), 601.2b (any number, none too), 608.2h (counted as they last existed, this creature among them), 111.4
    @Test
    fun harbingerOfTheMerging() = card(
        name = "Harbinger of the Merging",
        cost = "{2}{G}",
        type = "Creature — Human Horror",
        pt = "3/2",
        text = "{T}, Sacrifice this creature and any number of other non-Eldrazi creatures: Create a 3/2 colorless Eldrazi Horror creature token for each creature sacrificed this way.",
    ) parsesTo abilities(
        activated(
            cost(
                tap,
                CostPart.Sacrifice(CostObjects.Self),
                CostPart.Sacrifice(CostObjects.Choose(and(another, not(sub("Eldrazi")), creature), count = null), preBind = "sacrificed", together = true),
            ),
            create(eldraziHorror, Value.Count(Objects.Where(Objects.Union(listOf(Objects.Self, Objects.Bound("sacrificed"))), creature))),
        ),
    )

    // CR 601.2b, 107.3a (X announced), 601.2h, 608.2h (the discarded cards as they last existed), 202.3, 120.3 (each target is dealt the whole amount)
    @Test
    fun stoneseersFury() = card(
        name = "Stoneseer's Fury",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard X cards.
            Stoneseer's Fury deals damage equal to the total mana value of the discarded cards to each of up to X target creatures and/or planeswalkers.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = x), preBind = "discarded")))),
        spell(
            damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("discarded"), Combine.Total), toObjects(target("planeswalkers"))),
            targets = listOf(TargetSlot("planeswalkers", TargetKind.Objects(or(creature, planeswalker)), min = n(0), max = x)),
            announced = listOf("X"),
        ),
    )

    // CR 601.2h (both costs), 601.2c (exactly two targets), 613.4c, 611.2a
    @Test
    fun coldHeartedDisposal() = card(
        name = "Cold-Hearted Disposal",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card and sacrifice a creature.
            Two target creatures each get -13/-13 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard, sacrificeA(creature)))),
        spell(pump(target("creatures"), -13, -13), targets = listOf(slot("creatures", creature, min = 2, max = 2))),
    )

    // CR 603.2, 701.21a, 601.2 (from its announcement until it is cast: a cost, or a mana ability's), 702.119a; 401.4 (the rest in any order)
    @Test
    fun blightedEnvoy() = card(
        name = "Blighted Envoy",
        cost = "{2}{G}",
        type = "Creature — Human Horror",
        pt = "1/1",
        text = """
            When this creature enters, look at the top four cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
            When you sacrifice this creature while casting a spell with emerge, create a 3/2 colorless Eldrazi Horror creature token.
        """,
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1))),
        ),
        triggered(on(EventPattern.Sacrifice(ObjectFilter.Is(Objects.Self), whileCasting = and(spellFilter, kw(Keyword.Emerge.Kind)))), create(eldraziHorror)),
    )

    // ---- Players, libraries and life

    // CR 107.3a, 115.1, 608.2c (the tokens first, then counted once), 608.2h, 613.4c
    @Test
    fun grimDeliverance() = card(
        name = "Grim Deliverance",
        cost = "{X}{X}{B}",
        type = "Sorcery",
        text = "Target player creates X 2/2 black Zombie creature tokens, then up to one target creature gets -1/-1 until end of turn for each Zombie that player controls.",
    ) parsesTo abilities(
        spell(
            doing(Effect.CreateToken(creatureToken("Zombie", listOf(arcanum.api.Color.Black), 2, 2), x, Players.Target("player"))),
            Value.Times(count(and(sub("Zombie"), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))), -1).let { each ->
                untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(each, each))
            },
            targets = listOf(targetPlayer, slot("creature", creature, min = 0)),
            announced = listOf("X"),
        ),
    )

    // CR 119.3, 608.2c (in the order written), 608.2d (that opponent chooses the card), 401.4
    @Test
    fun probingInquest() = card(
        name = "Probing Inquest",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Target opponent loses 3 life and puts a card from their hand on top of their library.",
    ) parsesTo abilities(
        spell(
            loseLife(3, Players.Target("opponent")),
            Step.Choose(Choice.Objects(handOf(Players.Target("opponent")), n(1), n(1)), bind = "chosen", chooser = Players.Target("opponent")),
            move(Objects.Bound("chosen"), Zone.Library, position = 0),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 601.2c (none, one or two), 400.7 (new objects), 110.2a (each under its own owner's control)
    @Test
    fun flickerAside() = card(
        name = "Flicker Aside",
        cost = "{2}{U}",
        type = "Instant",
        text = "Exile up to two target creatures you control, then return those cards to the battlefield under their owner's control.",
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = 2)),
        ),
    )

    // CR 103.6b (an opening-hand action), 603.7: "the first upkeep" is the game's first, the starting player's (CR 103.8), whoever revealed the card; 119.5
    @Test
    fun foreseenGrace() = card(
        name = "Foreseen Grace",
        cost = "{5}{W}{W}",
        type = "Sorcery",
        text = """
            You may reveal this card from your opening hand. If you do, at the beginning of the first upkeep, your life total becomes 26.
            Your life total becomes 26.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.OpeningHandReveal(Instructions(steps = listOf(
            delayed(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), doing(Effect.SetLife(Players.You, n(26)))))))),
            affects = Affected.Objects(Objects.Self), functionsIn = listOf(Zone.Hand)),
        spell(doing(Effect.SetLife(Players.You, n(26)))),
    )

    // CR 701.26a, 502.3 (its controller's next untap step, whoever controls it then), 611.2a
    @Test
    fun crimsonValleyTaverner() = card(
        name = "Crimson Valley Taverner",
        cost = "{3}{R}",
        type = "Creature — Vampire",
        pt = "3/3",
        text = "When this creature enters, tap target land an opponent controls. That land doesn't untap during its controller's next untap step.",
    ) parsesTo abilities(
        triggered(entersSelf, tapIt(target("land")), doesntUntapNext(target("land")), targets = listOf(slot("land", and(land, opponents)))),
    )
}
