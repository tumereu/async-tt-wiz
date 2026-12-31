package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class ZnrChunk05ConditionsAndPartyTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val fullParty: Condition = Condition.Compare(party, Comparison.AtLeast, n(4))
    private val partyTypes: ObjectFilter = or(sub("Cleric"), sub("Rogue"), sub("Warrior"), sub("Wizard"))
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val equipmentYouControl: ObjectFilter = and(equipment, you)

    private fun land(name: String, color: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(
        entersTapped,
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))),
    )

    // CR 702.12b (indestructible), 608.2h (the counter is checked as the spell resolves), 122.1
    @Test
    fun vacantHunger() = card(
        name = "Vacant Hunger",
        cost = "{1}{B}",
        type = "Instant",
        text = "Target creature you control gains indestructible until end of turn. Draw a card if that creature has a +1/+1 counter on it. " +
            "(Damage and effects that say \"destroy\" don't destroy the creature.)",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.Indestructible),
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.HasCounter(p1p1, atLeast = 1)), draw(1)),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 509.1b (can't be blocked while the condition holds), 700.8c (a full party), 603.4 (intervening if), 611.2c (the creatures that get the
    // ability are fixed as it resolves), 603.2 (the granted trigger)
    @Test
    fun deftSnarewalker() = card(
        name = "Deft Snarewalker",
        cost = "{1}{U}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = """
            This creature can't be blocked if you had another Cleric, Rogue, Warrior, or Wizard enter the battlefield under your control this turn.
            At the beginning of combat on your turn, if you have a full party, creatures you control gain "Whenever this creature deals combat damage to a player, draw a card" until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(another, partyTypes, you), to = Zone.Battlefield),
            atLeast = 1, measure = Measure.Events)),
        triggered(beginningOfCombatOnYourTurn,
            untilEndOfTurn(Objects.Each(creatureYouControl), has(triggered(combatDamageToAPlayer, draw(1)))),
            interveningIf = fullParty),
    )

    // CR 601.2f (the cost reduction), 102.3 (one opponent alone), 205.4c (basic); 701.8a (destroy); 712 (modal double-faced)
    @Test
    fun grislyRending() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Grisly Rending",
            cost = "{2}{B}{B}",
            type = "Instant",
            text = """
                This spell costs {1} less to cast if an opponent controls no basic lands.
                Destroy target creature.
            """,
        ) to abilities(
            static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, n(1))),
                condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Not(Condition.Exists(
                    and(ObjectFilter.Super(Supertype.Basic), land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1))))), atLeast = 1)),
            spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
        ),
        land("Grisly Hollow", "B"),
    )

    // CR 118.12a (counter unless its controller pays), 700.8a (one more generic mana for each creature in your party, counted as it resolves)
    @Test
    fun unifiedRebuff() = card(
        name = "Unified Rebuff",
        cost = "{U}",
        type = "Instant",
        text = "Counter target noncreature spell unless its controller pays {1} plus an additional {1} for each creature in your party. $partyReminder",
    ) parsesTo abilities(
        spell(
            Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = Value.Sum(listOf(n(1), party))))),
                payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", and(not(creature), spellFilter))),
        ),
    )

    // CR 120.3 (damage), 614.1a (a replacement for the rest of the turn), 700.4 (any permanent put into a graveyard from the battlefield dies);
    // only a permanent actually dealt damage this way (CR 615.1a)
    @Test
    fun shardfieldPeril() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Shardfield Peril",
            cost = "{R}",
            type = "Instant",
            text = "Shardfield Peril deals 1 damage to any target. If a permanent dealt damage this way would die this turn, exile it instead.",
        ) to abilities(
            spell(
                Step.Do(Effect.DealDamage(toAny, Value.Fixed(1), Objects.Self, postBind = "damaged")),
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(
                    ObjectFilter.Is(Objects.Bound("damaged")),
                    from = Zone.Battlefield, to = Zone.Graveyard), modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn)),
                targets = listOf(anyTarget),
            ),
        ),
        land("Shardfield Grotto", "R"),
    )

    // CR 601.2f (the reduction reads the spell's target, chosen before the total cost, 601.2c), 107.3 (X); 613.1b (control, layer 2)
    @Test
    fun tidecallersSeizure() = card(
        name = "Tidecaller's Seizure",
        cost = "{X}{U}{U}{U}",
        type = "Sorcery",
        text = """
            This spell costs {3} less to cast if it targets a creature whose controller has eight or more cards in their graveyard.
            Gain control of target creature with mana value X.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{3}")!!, n(1))),
            condition = Condition.ObjectMatches(target("creature"), and(creature, ObjectFilter.ControlledBy(PlayerFilter.Where(Condition.Exists(
                and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 8)))))),
        spell(
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))),
            announced = listOf("X"),
        ),
    )

    // CR 601.2h, 602.2b (all its charge counters are removed as the cost is paid, none too), 122.1; "that much" is the number removed
    @Test
    fun chargedTrinket() = card(
        name = "Charged Trinket",
        cost = "{2}",
        type = "Artifact",
        text = """
            Whenever you cast an instant, sorcery, or Wizard spell, put a charge counter on this artifact.
            {2}, {T}, Remove all charge counters from this artifact: It deals that much damage to target creature.
        """,
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery, sub("Wizard"))), counters(Objects.Self, 1, CounterKind.Named("charge"))),
        activated(
            cost(mana("{2}"), tap, CostPart.RemoveCounters(CounterKind.Named("charge"),
                Value.Of(NumericProperty.Counters(CounterKind.Named("charge")), Objects.Self, Combine.Single), CostObjects.Self, bind = "removed")),
            damage(Value.Bound("removed"), toObjects(target("creature"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 113.6m (works from the hand), 509.1h (unblocked), 508.4 (put onto the battlefield attacking: its controller chooses what it attacks; not
    // ninjutsu, CR 702.49c); 603.2, 110.2a (onto the battlefield under your control), 110.4a (permanent card)
    @Test
    fun orrinVale() = card(
        name = "Orrin Vale, the Swindler",
        cost = "{3}{U}{B}",
        type = "Legendary Creature — Merfolk Rogue",
        pt = "4/4",
        text = """
            Flash
            {2}{U}{B}, Return an unblocked attacking Rogue you control to its owner's hand: Put this card from your hand onto the battlefield tapped and attacking.
            Whenever Orrin Vale deals combat damage to a player, you may put target permanent card from that player's graveyard onto the battlefield under your control.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        activated(
            cost(mana("{2}{U}{B}"), CostPart.ReturnToHand(CostObjects.Choose(and(ObjectFilter.HasStatus(Status.Unblocked), attacking, sub("Rogue"), you),
                count = n(1)))),
            Step.Do(Effect.Move(Objects.Self, Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen))),
            functionsIn = listOf(Zone.Hand),
        ),
        triggered(combatDamageToAPlayer,
            Step.May(listOf(move(target("card"), Zone.Battlefield, controller = Players.You)), Players.You),
            targets = listOf(slot("card", and(permanentCard, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 602.1, 601.2f (activation cost reduction: {1} less for each creature in your party, CR 700.8a), 509.1b
    @Test
    fun reefbedProwler() = card(
        name = "Reefbed Prowler",
        cost = "{2}{U}",
        type = "Creature — Merfolk Rogue",
        pt = "2/3",
        text = "{4}{U}: This creature gets +1/+0 until end of turn and can't be blocked this turn. This ability costs {1} less to activate for each creature in your party. $partyReminder",
    ) parsesTo abilities(
        activated(cost(mana("{4}{U}")), untilEndOfTurn(Objects.Self, pt(1, 0), Mechanic.CantBeBlocked),
            rules = anyTime.copy(costChange = CostChange.Less(ManaCost.parse("{1}")!!, party))),
    )

    // CR 603.2, 605.1b (a triggered ability that adds mana isn't a mana ability unless it triggers from one), 700.8a
    @Test
    fun ferventSparkcaller() = card(
        name = "Fervent Sparkcaller",
        cost = "{2}{R}",
        type = "Creature — Human Wizard",
        pt = "3/2",
        text = "When this creature enters, add {R} for each creature in your party. $partyReminder",
    ) parsesTo abilities(
        triggered(entersSelf, add(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = party))),
    )

    // CR 604.3, 208.2a (a characteristic-defining power), 700.8a; 700.8c, 603.4 (full party, intervening if)
    @Test
    fun highCantorOfUlmar() = card(
        name = "High Cantor of Ulmar",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "*/2",
        text = """
            High Cantor of Ulmar's power is equal to the number of creatures in your party. $partyReminder
            At the beginning of combat on your turn, if you have a full party, target creature gets +1/+1 and gains flying until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(party, null), characteristicDefining = true),
        triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 1, 1, has(Keyword.Flying)),
            targets = listOf(slot("creature", creature)), interveningIf = fullParty),
    )

    // CR 606 (loyalty abilities), 111.1, 701.3a (attach; choosing no Equipment attaches nothing), 608.2c ("it": the token); 701.20a, 401.4
    // (reveal, then the rest on the bottom in a random order); 120.3 (twice the number of Equipment you control)
    @Test
    fun tessalyScionOfElders() = card(
        name = "Tessaly, Scion of Elders",
        cost = "{2}{R}{W}",
        type = "Legendary Planeswalker — Nahiri",
        loyalty = "4",
        text = """
            [+1]: Create a 1/1 white Kor Warrior creature token. You may attach an Equipment you control to it.
            [−2]: Look at the top six cards of your library. You may reveal a Warrior or Equipment card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            [−3]: Tessaly deals damage to target creature or planeswalker equal to twice the number of Equipment you control.
        """,
    ) parsesTo abilities(
        loyalty(1,
            create(creatureToken("Kor Warrior", listOf(Color.White), 1, 1), bind = "token"),
            Step.Choose(Choice.Objects(and(equipment, you, ObjectFilter.AttachableTo(Objects.Bound("token"))), n(0), n(1)), bind = "equipment", chooser = Players.You),
            Step.Do(Effect.Attach(Objects.Bound("equipment"), Recipients(objects = Objects.Bound("token"))))),
        loyalty(-2,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(sub("Warrior"), equipment), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-3,
            damage(Value.Times(count(equipmentYouControl), 2), toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 506.2 (the defending player), 608.2d (that player chooses as it resolves); 122.6 (enters with the additional counter); 611.2e, 205.1b (a
    // Vampire as it enters, keeping its other types)
    @Test
    fun vessraTheFinalBloodlord() = card(
        name = "Vessra, the Final Bloodlord",
        cost = "{3}{B}{B}",
        type = "Legendary Creature — Vampire Cleric",
        pt = "4/4",
        text = """
            Flying
            Whenever Vessra attacks, defending player chooses a nonlegendary creature card in your graveyard. You return that card to the battlefield with an additional +1/+1 counter on it. The creature is a Vampire in addition to its other types.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(not(legendary), creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), n(1), n(1)),
                bind = "chosen", chooser = Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(1))),
                entersAs = listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Vampire"))))))))),
    )

    // CR 509.1b (Cowards can't block Warriors); 700.2 (a mode chosen this turn isn't available again this turn), 205.1a (becomes a Coward:
    // its creature types are replaced), 613.1d
    @Test
    fun ridgebackBully() = card(
        name = "Ridgeback Bully",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = """
            Cowards can't block Warriors.
            {1}: Choose one that hasn't been chosen this turn —
            • This creature gets +1/+1 until end of turn.
            • Target creature becomes a Coward until end of turn.
            • Target Warrior gains trample until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(sub("Warrior")), affects = Objects.Each(sub("Coward"))),
        Ability.Activated(cost(mana("{1}")), Instructions(modes = modes(
            mode(pump(Objects.Self, 1, 1)),
            mode(untilEndOfTurn(target("creature"), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Coward"))), replaceSubtypes = true)),
                targets = listOf(slot("creature", creature))),
            mode(gains(target("Warrior"), Keyword.Trample), targets = listOf(slot("Warrior", sub("Warrior")))),
        ).copy(onlyUnchosenThisTurn = true)), anyTime),
    )

    // CR 700.8c, 603.4 (full party); 115.1 (choose target), 611.2 (until your next turn), 602.5 (its activated abilities, mana abilities too);
    // 701.21a (sacrifice it as a cost), 608.2d (the choice as it resolves)
    @Test
    fun seraphineWardenOfTheTides() = card(
        name = "Seraphine, Warden of the Tides",
        cost = "{1}{W}{U}",
        type = "Legendary Creature — Angel Wizard",
        pt = "3/3",
        text = """
            Flying
            At the beginning of combat on your turn, if you have a full party, choose target nonland permanent an opponent controls. Until your next turn, it can't attack or block, and its activated abilities can't be activated.
            Sacrifice Seraphine: Choose hexproof or indestructible. Creatures you control gain that ability until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(beginningOfCombatOnYourTurn,
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true)),
                Affected.Objects(target("permanent")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents))), interveningIf = fullParty),
        activated(cost(sacrificeSelf),
            Step.Choose(Choice.Option(listOf("hexproof", "indestructible")), bind = "ability", chooser = Players.You),
            ifThen(Condition.Chose("ability", "hexproof"), gains(Objects.Each(creatureYouControl), Keyword.Hexproof)),
            ifThen(Condition.Chose("ability", "indestructible"), gains(Objects.Each(creatureYouControl), Keyword.Indestructible))),
    )

    // CR 115.1 (choose target), 119.3 (lose life), 611.2c (the target gains the ability until end of turn), 700.4, 603.6c (the dies trigger),
    // 110.2a (under its owner's control)
    @Test
    fun bloodfenRenewal() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Bloodfen Renewal",
            cost = "{B}",
            type = "Instant",
            text = "Choose target creature. You lose 2 life. Until end of turn, that creature gains \"When this creature dies, return it to the battlefield tapped under its owner's control.\"",
        ) to abilities(
            spell(
                loseLife(2),
                gains(target("creature"), triggered(diesSelf, Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield,
                    tapped = true, controller = Players.OwnerOf(Objects.EventObject(EventRole.After))))))),
                targets = listOf(slot("creature", creature)),
            ),
        ),
        land("Bloodfen Bog", "B"),
    )

    // CR 115.1, 506.4 (attacking or blocking), 120.3 (twice the number of creatures in your party, CR 700.8a)
    @Test
    fun drilledManeuvers() = card(
        name = "Drilled Maneuvers",
        cost = "{W}",
        type = "Instant",
        text = "Choose target attacking or blocking creature. Drilled Maneuvers deals damage to that creature equal to twice the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        spell(
            damage(Value.Times(party, 2), toObjects(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature))),
        ),
    )

    // CR 115.1, 122.1 (a +1/+1 counter for each creature in your party, CR 700.8a)
    @Test
    fun mightOfFellowship() = card(
        name = "Might of Fellowship",
        cost = "{G}",
        type = "Sorcery",
        text = "Choose target creature you control. Put a +1/+1 counter on it for each creature in your party. $partyReminder",
    ) parsesTo abilities(
        spell(counters(target("creature"), party), targets = listOf(slot("creature", creatureYouControl))),
    )
}
