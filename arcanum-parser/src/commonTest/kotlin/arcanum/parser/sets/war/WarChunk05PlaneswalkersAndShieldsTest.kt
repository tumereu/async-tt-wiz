package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * War of the Spark chunk 05: damage dealt instead under a condition (CR 608.2b); attackers of you or your planeswalkers dealt damage by each
 * Dragon (CR 508.1, 603.2) and planeswalkers that become Dragon creatures (CR 205.1a); planeswalkers destroyed counted (CR 701.8a); a hand
 * discarded and redrawn plus one (CR 701.9a); opponents' spells that can't make you discard or sacrifice (CR 101.2, 609.3) and a named card
 * from among revealed ones (CR 201.3); power doubled (CR 701.10b); opponents held to one draw each turn (CR 121.2); a permanent sacrificed or
 * returned as a creature enters (CR 614.1c, 614.12); control exchanged between permanents sharing a type (CR 701.12b); a card exiled face down
 * and looked at (CR 406.3) returned when a token leaves (CR 603.7); noncombat damage to you and your other permanents prevented (CR 615.1).
 */
class WarChunk05PlaneswalkersAndShieldsTest {
    private val pw: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val loyaltyCounter: CounterKind = CounterKind.Loyalty
    private val dragon: ObjectFilter = sub("Dragon")

    // CR 608.2b (the condition checked as the spell resolves), 120.3: 5 damage instead of 3 with a Chandra planeswalker
    @Test
    fun blazingTriumph() {
        val target = toObjects(target("permanent"))
        card(
            name = "Blazing Triumph",
            cost = "{1}{R}",
            type = "Instant",
            text = "Blazing Triumph deals 3 damage to target creature or planeswalker an opponent controls. Blazing Triumph deals 5 damage instead if " +
                "you control a Chandra planeswalker.",
        ) parsesTo abilities(
            spell(
                ifThen(Condition.Exists(and(sub("Chandra"), pw, you), atLeast = 1), damage(5, target), otherwise = listOf(damage(3, target))),
                targets = listOf(slot("permanent", and(or(creature, pw), opponents))),
            ),
        )
    }

    // CR 508.1, 603.2 (an attack on you or on a planeswalker you control), 120.3 (each Dragon the source of its own damage); CR 205.1a (the
    // new card type and subtype replace the old ones: no longer planeswalkers), 611.2c (the planeswalkers you control as it resolves)
    @Test
    fun sarkhanTheWingbound() = card(
        name = "Sarkhan the Wingbound",
        cost = "{3}{R}{R}",
        type = "Legendary Planeswalker — Sarkhan",
        loyalty = "5",
        text = """
            Whenever a creature attacks you or a planeswalker you control, each Dragon you control deals 1 damage to that creature.
            [+1]: Until end of turn, each planeswalker you control becomes a 4/4 red Dragon creature and gains flying.
            [−3]: Create a 4/4 red Dragon creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(pw, you), players = PlayerFilter.You))),
            Step.ForEach(arcanum.api.Each.Objects(Objects.Each(and(dragon, you))), "source", together = true, steps = listOf(
                damage(1, toObjects(Objects.EventObject(arcanum.api.EventRole.Object)), source = Objects.Bound("source"))))),
        loyalty(1, untilEndOfTurn(Objects.Each(and(pw, you)),
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon"))), replaceTypes = true,
                replaceSubtypes = true),
            Mechanic.SetColors(listOf(arcanum.api.ColorRef.Literal(Color.Red))),
            Mechanic.SetPowerToughness(n(4), n(4)),
            Mechanic.GainAbilities(listOf(Keyword.Flying)))),
        loyalty(-3, create(creatureToken("Dragon", listOf(Color.Red), 4, 4, listOf(Keyword.Flying)))),
    )

    // CR 115.1 (any number of targets), 701.8a; CR 608.2c: two loyalty counters for each planeswalker the destruction destroyed, on the one
    // chosen after it
    @Test
    fun theEldersigil() = card(
        name = "The Eldersigil",
        cost = "{B}{B}",
        type = "Sorcery",
        text = "Destroy any number of target planeswalkers. Choose a planeswalker you control. Put two loyalty counters on it for each planeswalker " +
            "destroyed this way.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Destroy(target("planeswalkers"), postBind = "destroyed")),
            Step.Choose(Choice.Objects(and(pw, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), Value.Times(Value.Count(Objects.Bound("destroyed")), 2), loyaltyCounter),
            targets = listOf(slot("planeswalkers", pw, min = 0, max = null)),
        ),
    )

    // CR 701.9a, 608.2c ("that many" the cards discarded), 121.2; the life gained is the hand's size as that instruction is carried out
    @Test
    fun heartwarmingReunion() = card(
        name = "Heartwarming Reunion",
        cost = "{2}{R}{W}",
        type = "Instant",
        text = "Discard all the cards in your hand, then draw that many cards plus one. You gain life equal to the number of cards in your hand.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Discard(Players.You, Value.Fixed(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), postBind = "discarded")),
            Step.Do(Effect.Draw(Players.You, Value.Sum(listOf(Value.Count(Objects.Bound("discarded")), n(1))))),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
        ),
    )

    // CR 510.1, 603.2 (combat damage to a player or planeswalker); 701.9a, 608.2c ("that many", "that much": the cards discarded), 106.4 (the
    // mana stays until end of turn)
    @Test
    fun nehebDreadhordeBrute() = card(
        name = "Neheb, Dreadhorde Brute",
        cost = "{2}{R}{R}",
        type = "Legendary Creature — Zombie Minotaur Warrior",
        pt = "5/4",
        text = """
            Trample
            Whenever Neheb deals combat damage to a player or planeswalker, you may discard any number of cards. If you do, draw that many cards and add that much {R}. Until end of turn, you don't lose this mana as steps and phases end.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = pw, players = PlayerFilter.Any), combat = true)),
            Step.Pay(Cost(listOf(CostPart.Discard(CostObjects.Choose(cardFilter, null), preBind = "discarded"))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                Step.Do(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
                Step.Do(Effect.AddMana(arcanum.api.ManaProduction(arcanum.api.ManaKind.Fixed(arcanum.api.ManaCost.parse("{R}")!!,
                    Value.Count(Objects.Bound("discarded"))), keptUntil = Duration.EndOfTurn), Players.You)))),
    )

    // CR 101.2, 609.3 (an opponent's spell or ability can't make you discard or sacrifice); CR 201.3 (a nonland card name), 701.20a
    @Test
    fun tamiyoKeeperOfTales() {
        val named = Objects.Where(Objects.Bound("seen"), and(cardFilter, ObjectFilter.ChosenName("name")))
        card(
            name = "Tamiyo, Keeper of Tales",
            cost = "{2}{G}{U}",
            type = "Legendary Planeswalker — Tamiyo",
            loyalty = "5",
            text = """
                Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents.
                [+1]: Choose a nonland card name, then reveal the top four cards of your library. Put all cards with the chosen name from among them into your hand and the rest into your graveyard.
                [−3]: Return target card from your graveyard to your hand.
            """,
        ) parsesTo abilities(
            playerStatic(Mechanic.CantBeMadeToDiscardBy(PlayerFilter.Opponent)),
            static(Mechanic.CantBeSacrificedBy(PlayerFilter.Opponent), affects = Objects.Each(and(permanentFilter, you))),
            loyalty(1,
                Step.Choose(Choice.CardName(nonland), bind = "name", chooser = Players.You),
                Step.Do(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
                move(named, Zone.Hand),
                move(Objects.Except(Objects.Bound("seen"), named), Zone.Graveyard)),
            loyalty(-3, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(cardFilter)))),
        )
    }

    // CR 701.10b (double the power: +X/+0, X its power as the ability resolves), 611.2c (those creatures); CR 603.6c, 603.10a (leaves the
    // battlefield), 401.4 (third from the top)
    @Test
    fun godEternalRhamun() = card(
        name = "God-Eternal Rhamun",
        cost = "{3}{G}{G}",
        type = "Legendary Creature — Zombie God",
        pt = "5/5",
        text = """
            Deathtouch
            When God-Eternal Rhamun enters, double the power of each other creature you control until end of turn. Those creatures gain vigilance until end of turn.
            When God-Eternal Rhamun dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        whenThisEnters(Step.ForEach(arcanum.api.Each.Objects(Objects.Each(and(another, creature, you))), "creature", listOf(
            untilEndOfTurn(Objects.Bound("creature"), Mechanic.ModifyPowerToughness(power(Objects.Bound("creature")), n(0), multiplied = true)),
            gains(Objects.Bound("creature"), Keyword.Vigilance)))),
        Ability.Triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
            Instructions(steps = listOf(Step.May(listOf(move(Objects.EventObject(arcanum.api.EventRole.After), Zone.Library, position = 2)), Players.You)))),
    )

    // CR 121.2 (each draw counted), 101.2; CR 701.20a, 401.4 (the rest on the bottom in a random order)
    @Test
    fun narsetVeilParter() = card(
        name = "Narset, Veil Parter",
        cost = "{1}{U}{U}",
        type = "Legendary Planeswalker — Narset",
        loyalty = "5",
        text = """
            Each opponent can't draw more than one card each turn.
            [−2]: Look at the top four cards of your library. You may reveal a noncreature, nonland card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MaxDrawsPerTurn(1), players = Players.Each(PlayerFilter.Opponent)),
        loyalty(-2,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(not(creature), not(land)), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 614.1c, 614.12 (as it enters, by its controller's choice), 701.21a; "twice that many": two counters for each permanent sacrificed
    @Test
    fun ravenousHellion() = card(
        name = "Ravenous Hellion",
        cost = "{2}{R}",
        type = "Creature — Hellion",
        pt = "2/2",
        text = "As this creature enters, you may sacrifice any number of creatures and/or planeswalkers. If you do, it enters with twice that many " +
            "+1/+1 counters on it.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(or(creature, pw), null), postBind = "sacrificed"))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.Modify(Modification.EntersWithCounters(p1p1, Value.Times(Value.Count(Objects.Bound("sacrificed")), 2))))))))),
    )

    // CR 614.1c, 614.12; a nonland permanent you control returned to its owner's hand
    @Test
    fun rescuingSphinx() = card(
        name = "Rescuing Sphinx",
        cost = "{2}{U}{U}",
        type = "Creature — Sphinx",
        pt = "3/2",
        text = """
            Flying
            As this creature enters, you may return a nonland permanent you control to its owner's hand. If you do, this creature enters with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(Cost(listOf(CostPart.ReturnToHand(CostObjects.Choose(and(nonland, permanentFilter, you), n(1)), postBind = "returned"))),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.Modify(Modification.EntersWithCounters(p1p1, n(1))))))))),
    )

    // CR 701.12a, 701.12b: two target permanents sharing a permanent type (CR 110.4a), checked as it resolves (CR 608.2b)
    @Test
    fun allegianceReversal() = card(
        name = "Allegiance Reversal",
        cost = "{U}{U}{R}",
        type = "Sorcery",
        text = "Exchange control of two target permanents that share a permanent type.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ExchangeControl(target("permanent"), target("other permanent"))),
            targets = listOf(slot("permanent", permanentFilter), slot("other permanent", and(permanentFilter,
                ObjectFilter.Shares(SharedQuality.PermanentType, target("permanent")))).copy(distinctFrom = listOf("permanent"))),
        ),
    )

    // CR 401.2 (a library's order hidden), 701.20a-like look: only alice sees the card
    @Test
    fun saheelisSteelwing() = card(
        name = "Saheeli's Steelwing",
        cost = "{4}",
        type = "Artifact Creature — Drake",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, look at the top card of target opponent's library.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(doing(Effect.LookAt(Objects.LibraryCards(Players.Target("opponent"), n(1), fromTop = true), Players.You)),
            targets = listOf(targetOpponent)),
    )

    // CR 601.2f (colorless spells cost {2} less); CR 406.3 (a card exiled face down its exiler looked at may be looked at while it remains
    // exiled), 603.7a, 603.7c (a delayed trigger for that token, once); CR 105.2 (one or more colors)
    @Test
    fun uginTheUnknowable() = card(
        name = "Ugin, the Unknowable",
        cost = "{6}",
        type = "Legendary Planeswalker — Ugin",
        loyalty = "4",
        text = """
            Colorless spells you cast cost {2} less to cast.
            [+1]: Exile the top card of your library face down and look at it. Create a 2/2 colorless Spirit creature token. When that token leaves the battlefield, put the exiled card into your hand.
            [−3]: Destroy target permanent that's one or more colors.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(ObjectFilter.Colorless, spellFilter, you), arcanum.api.CostChange.Less(arcanum.api.ManaCost.parse("{2}")!!, n(1)))),
        loyalty(1,
            Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(Objects.Bound("exiled"))), Affected.Players(Players.You), Duration.Indefinitely)),
            Step.Do(Effect.CreateToken(creatureToken("Spirit", emptyList(), 2, 2), n(1), Players.You, bind = "token")),
            Step.Do(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("token")), from = Zone.Battlefield)),
                Instructions(steps = listOf(move(Objects.Bound("exiled"), Zone.Hand)))))),
        loyalty(-3, destroy(target("permanent")), targets = listOf(slot("permanent", and(permanentFilter, not(ObjectFilter.Colorless))))),
    )

    // CR 615.1, 615.6 (noncombat damage to you and to your permanents other than this one); CR 406.1 (exile)
    @Test
    fun theDrifter() = card(
        name = "The Drifter",
        cost = "{3}{W}",
        type = "Legendary Planeswalker",
        loyalty = "5",
        text = """
            Prevent all noncombat damage that would be dealt to you and other permanents you control.
            [−2]: Exile target creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(another, permanentFilter, you), players = PlayerFilter.You),
            combat = false))),
        loyalty(-2, move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(arcanum.api.Comparison.AtLeast, 4))))),
    )
}
