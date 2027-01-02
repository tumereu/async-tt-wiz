package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Instructions
import arcanum.api.Trigger
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/**
 * AFR chunk 09: a reveal as a creature enters, exchanging hand and library, exiling up to a damage's worth of targets, a face-down exile
 * from an opponent's library, one exile of several groups, granted abilities on a target, several "other" targets, Equipment counted per
 * creature, Treasure mana spent on a spell, "the difference" after an intervening if, an emblem's combat trigger and extra combat, and a
 * land becoming a creature with a granted P/T ability. The test cards are invented: new names, the real cards' exact oracle text with the
 * new names.
 */
class AfrChunk09ExileExchangeAndDifferencesTest {
    private val yourHand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val eventPlayer = PlayerFilter.Is(Players.EventPlayer)
    private fun cardsIn(zone: Zone) = Objects.Each(and(inZone(zone), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val exiled = Objects.Bound("exiled")

    // CR 614.12, 614.1c: the reveal and the check happen as it enters; CR 702.21a: ward
    @Test
    fun wyrmswornNovice() = card(
        name = "Wyrmsworn Novice",
        cost = "{1}{W}",
        type = "Creature — Human Monk",
        pt = "1/3",
        text = """
            As this creature enters, you may reveal a Dragon card from your hand. If you do or if you control a Dragon, this creature enters with a +1/+1 counter on it.
            Dragons you control have ward {1}. (Whenever a Dragon you control becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Objects(and(sub("Dragon"), yourHand), n(0), n(1)), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            ifThen(Condition.Or(listOf(Condition.NonEmpty("revealed"), Condition.Exists(and(sub("Dragon"), you), atLeast = 1))),
                Step.Modify(Modification.EntersWithCounters(p1p1, n(1)))),
        ))))),
        static(has(Keyword.Ward(manaCost("{1}"))), affects = Objects.Each(and(sub("Dragon"), you))),
    )

    // CR 701.12d, f: every card of each zone goes to the other; CR 114.1: an emblem; CR 402.2: no maximum hand size
    @Test
    fun archmageVelkaris() = card(
        name = "Archmage Velkaris",
        cost = "{4}{U}{U}",
        type = "Legendary Planeswalker — Mordenkainen",
        loyalty = "5",
        text = """
            [+2]: Draw two cards, then put a card from your hand on the bottom of your library.
            [−2]: Create a blue Dog Illusion creature token with "This token's power and toughness are each equal to twice the number of cards in your hand."
            [−10]: Exchange your hand and library, then shuffle. You get an emblem with "You have no maximum hand size."
        """,
    ) parsesTo abilities(
        loyalty(2, draw(2), Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Each(yourHand)), bind = "put", chooser = Players.You),
            move(Objects.Bound("put"), Zone.Library, position = -1)),
        loyalty(-2, create(TokenSpec.Defined(FaceDefinition("Dog Illusion Token", colorIndicator = listOf(Color.Blue), types = listOf(CardType.Creature),
            subtypes = listOf(Subtype("Dog"), Subtype("Illusion")), power = PrintedNumber.Star(), toughness = PrintedNumber.Star(),
            abilities = listOf(static(Mechanic.SetPowerToughness(Value.Times(Value.Count(Objects.Each(yourHand)), 2), Value.Times(Value.Count(Objects.Each(yourHand)), 2)),
                characteristicDefining = true)))))),
        // cr 65, CR 701.12d: both zones' cards move at once
        loyalty(-10, Step.Simultaneously(listOf(doing(Effect.Move(cardsIn(Zone.Hand), Destination(Zone.Library))),
            doing(Effect.Move(cardsIn(Zone.Library), Destination(Zone.Hand))))), shuffle,
            emblem(playerStatic(Mechanic.NoMaximumHandSize))),
    )

    // CR 510.2, 603.2: "that many" is the combat damage dealt; CR 115.1: up to that many targets; CR 400.7: only cards that got to exile count
    @Test
    fun bogmawDevourer() = card(
        name = "Bogmaw Devourer",
        cost = "{3}{G}{G}",
        type = "Creature — Frog Horror",
        pt = "4/4",
        text = """
            Trample, haste
            Whenever this creature deals combat damage to a player, exile up to that many target cards from their graveyard. Put a +1/+1 counter on this creature for each creature card exiled this way. You gain 1 life for each noncreature card exiled this way.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(combatDamageToAPlayer,
            move(target("cards"), Zone.Exile, postBind = "exiled").thisWay(),
            counters(Objects.Self, Value.Count(Objects.Where(exiled, creature))),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Where(exiled, not(creature))))),
            targets = listOf(TargetSlot("cards", TargetKind.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(eventPlayer))),
                min = n(0), max = Value.EventAmount))),
    )

    // CR 406.3: a face-down exiled card; CR 607.2a: cards exiled with this Class; CR 702.110: menace; CR 609.4b: spend mana as any color
    @Test
    fun cutpurseClass() = card(
        name = "Cutpurse Class",
        cost = "{U}{B}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            Whenever a creature you control deals combat damage to a player, exile the top card of that player's library face down. You may look at it for as long as it remains exiled.
            {1}{U}{B}: Level 2
            Creatures you control have menace.
            {2}{U}{B}: Level 3
            You may play cards exiled with this Class, and you may spend mana as though it were mana of any color to cast those spells.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
            doing(Effect.Move(Objects.LibraryCards(Players.EventPlayer, n(1), fromTop = true), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            doing(Effect.Remember("exiled", exiled)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(exiled)), Affected.Players(Players.You), Duration.Indefinitely))),
        classLevel("{1}{U}{B}", 2, static(has(Keyword.Menace), affects = Objects.Each(creatureYouControl))),
        classLevel("{2}{U}{B}", 3, static(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You, manaAsAnyColorOnly = true),
            affects = Objects.Remembered("exiled"))),
    )

    // CR 122.6: enters with X counters; CR 608.2h: the counters as the ability resolves; CR 610.1: one exile of them all
    @Test
    fun orbOfUnmaking() = card(
        name = "Orb of Unmaking",
        cost = "{X}{B}",
        type = "Artifact",
        text = """
            This artifact enters with X void counters on it.
            At the beginning of your upkeep, exile this artifact, all creatures and planeswalkers with mana value less than or equal to the number of void counters on it, and all creature and planeswalker cards in graveyards with mana value less than or equal to the number of void counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(CounterKind.Named("void"), Value.CastX(of = Objects.Self))))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.Move(Objects.Union(listOf(Objects.Self,
            Objects.Each(and(or(creature, planeswalker), ObjectFilter.ManaValue(Comparison.AtMost, voidCounters))),
            Objects.Each(and(or(creature, planeswalker), inZone(Zone.Graveyard), ObjectFilter.ManaValue(Comparison.AtMost, voidCounters))))), Destination(Zone.Exile)))),
    )
    private val voidCounters = Value.Of(NumericProperty.Counters(CounterKind.Named("void")), Objects.Self, Combine.Single)

    // CR 608.2c: one card at a time, until that player's exiled cards total 20 or more mana value (or their library is empty)
    @Test
    fun hystericalCackle() = card(
        name = "Hysterical Cackle",
        cost = "{1}{U}{U}",
        type = "Sorcery",
        text = "Each opponent exiles cards from the top of their library until that player has exiled cards with total mana value 20 or greater.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true, steps = listOf(
            Step.RepeatWhile(listOf(
                doing(Effect.Move(Objects.LibraryCards(Players.Bound("opponent"), n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")).thisWay(),
                doing(Effect.Remember("harvested", exiled))),
                Condition.And(listOf(
                    Condition.Compare(Value.Of(NumericProperty.ManaValue, Objects.Where(Objects.Remembered("harvested"),
                        ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))), Combine.Total), Comparison.Less, n(20)),
                    Condition.Exists(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))), atLeast = 1))))))),
    )

    // CR 611.2a: "It gains" with no duration lasts indefinitely; CR 104.3, 800.4: the Angel's controller can't lose and their opponents can't win
    @Test
    fun theTomeOfRadiantDeeds() = card(
        name = "The Tome of Radiant Deeds",
        cost = "{W}{W}{W}",
        type = "Legendary Artifact — Book",
        text = """
            At the beginning of your end step, if you gained 3 or more life this turn, create a 3/3 white Angel creature token with flying.
            {W}{W}{W}, {T}, Exile The Tome of Radiant Deeds: Put an enlightened counter on target Angel. It gains "You can't lose the game and your opponents can't win the game." Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), create(creatureToken("Angel", listOf(Color.White), 3, 3, listOf(Keyword.Flying))),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 3, measure = Measure.Amount)),
        activated(cost(mana("{W}{W}{W}"), tap, CostPart.Exile(CostObjects.Self, Zone.Battlefield)),
            counters(target("Angel"), 1, CounterKind.Named("enlightened")),
            doing(Effect.ApplyMechanics(listOf(has(playerStatic(Mechanic.CantLoseGame), playerStatic(Mechanic.CantWinGame, players = Players.Each(PlayerFilter.Opponent)))),
                Affected.Objects(target("Angel")), Duration.Indefinitely)),
            targets = listOf(slot("Angel", sub("Angel"))), rules = asSorcery),
    )

    // CR 115.3: each "other" target differs from the targets before it; CR 611.2a, 613.4c: until your next turn
    @Test
    fun azureStormwyrm() = card(
        name = "Azure Stormwyrm",
        cost = "{5}{U}{U}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            Lightning Breath — When this creature enters, until your next turn, target creature an opponent controls gets -3/-0, up to one other target creature gets -2/-0, and up to one other target creature gets -1/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            untilYourNextTurn(target("creature"), -3), untilYourNextTurn(target("other creature"), -2), untilYourNextTurn(target("second other creature"), -1),
            targets = listOf(slot("creature", creatureOpponentControls),
                slot("other creature", creature, min = 0).copy(distinctFrom = listOf("creature")),
                slot("second other creature", creature, min = 0).copy(distinctFrom = listOf("creature", "other creature"))),
            abilityWord = "Lightning Breath"),
    )
    private fun untilYourNextTurn(objects: Objects, power: Int) =
        doing(Effect.ApplyMechanics(listOf(Mechanic.ModifyPowerToughness(n(power), n(0))), Affected.Objects(objects), Duration.UntilYourNextTurn))

    // CR 613.4c: each creature counts the Equipment attached to it, continuously; CR 702.6a: equip
    @Test
    fun thardinIronmantle() = card(
        name = "Thardin Ironmantle",
        cost = "{2}{R}{W}",
        type = "Legendary Creature — Dwarf Warrior",
        pt = "5/3",
        text = """
            Each creature you control gets +2/+0 for each Equipment attached to it.
            You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(Value.Times(Value.Count(Objects.AttachmentsOf(Objects.Affected, equipment)), 2), n(0)),
            affects = Objects.Each(creatureYouControl)),
        playerStatic(Mechanic.AbilityAlternativeCost(ObjectFilter.AbilityOf(keyword = Keyword.Equip.Kind), manaCost("{0}"), firstEachTurn = true)),
    )

    // CR 120.3, 119.3: "the difference" (8 less the life that player lost this turn); CR 603.2c: once per opponent for the damage dealt at once
    @Test
    fun vexraWebMatron() = card(
        name = "Vexra, Web Matron",
        cost = "{3}{B}{B}",
        type = "Legendary Planeswalker — Lolth",
        loyalty = "4",
        text = """
            Whenever a creature you control dies, put a loyalty counter on Vexra.
            [0]: You draw a card and you lose 1 life.
            [−3]: Create two 2/1 black Spider creature tokens with reach and menace.
            [−8]: You get an emblem with "Whenever an opponent is dealt combat damage by one or more creatures you control, if that player lost less than 8 life this turn, they lose life equal to the difference."
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(creatureYouControl, from = Zone.Battlefield, to = Zone.Graveyard)), counters(Objects.Self, 1, CounterKind.Loyalty)),
        loyalty(0, draw(1), loseLife(1)),
        loyalty(-3, create(creatureToken("Spider", listOf(Color.Black), 2, 1, listOf(Keyword.Reach, Keyword.Menace)), n(2))),
        loyalty(-8, emblem(Ability.Triggered(
            Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Opponent), combat = true,
                per = arcanum.api.DamageOccurrence.Recipient)), oneOrMore = true, batchPerPlayer = true),
            Instructions(steps = listOf(Step.Do(Effect.LoseLife(Players.EventPlayer, Value.Difference(n(8), lostThisTurn))))),
            interveningIf = Condition.Compare(lostThisTurn, Comparison.Less, n(8))))),
    )
    private val lostThisTurn = Value.EventsThisTurn(EventPattern.LoseLife(eventPlayer), Measure.Amount)

    // CR 601.2h, 106.3: Treasure mana spent on this spell; CR 608.2h: the damage is the creature's power as it resolves
    @Test
    fun plunderOfTheChase() = card(
        name = "Plunder of the Chase",
        cost = "{2}{G}",
        type = "Instant",
        text = "Target creature you control gets +1/+0 until end of turn for each mana from a Treasure that was spent to cast this spell. Then that creature deals damage equal to its power to target creature an opponent controls.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.ManaSpent(of = Objects.Self, source = sub("Treasure")), n(0))),
            damage(power(target("creature")), toObjects(target("creature an opponent controls")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("creature an opponent controls", creatureOpponentControls))),
    )

    // CR 511.2: the end of combat step; CR 506.1: the first combat phase; CR 500.8: an additional combat phase
    @Test
    fun malgrathLordOfPits() = card(
        name = "Malgrath, Lord of Pits",
        cost = "{2}{R}{R}",
        type = "Legendary Planeswalker — Zariel",
        loyalty = "4",
        text = """
            [+1]: Creatures you control get +1/+0 and gain haste until end of turn.
            [0]: Create a 1/1 red Devil creature token with "When this token dies, it deals 1 damage to any target."
            [−6]: You get an emblem with "At the end of the first combat phase on your turn, untap target creature you control. After this phase, there is an additional combat phase."
        """,
    ) parsesTo abilities(
        loyalty(1, untilEndOfTurn(Objects.Each(creatureYouControl), pt(1, 0), has(Keyword.Haste))),
        loyalty(0, create(creatureToken("Devil", listOf(Color.Red), 1, 1, listOf(triggered(diesSelf, damage(1, toAny), targets = listOf(anyTarget)))))),
        loyalty(-6, emblem(Ability.Triggered(stepBegins(TurnStep.EndOfCombat, PlayerFilter.You),
            Instructions(targets = listOf(slot("creature", creatureYouControl)), steps = listOf(untapIt(target("creature")),
                doing(Effect.ExtraCombat()))),
            triggersOnlyIf = Condition.Compare(Value.EventsThisTurn(EventPattern.StepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any), Measure.Events),
                Comparison.AtMost, n(1))))),
    )

    // CR 603.10a: the creature that died as it last existed; CR 603.4: checked again on resolution; "the difference" then
    @Test
    fun tavrinDuskblade() = card(
        name = "Tavrin Duskblade",
        cost = "{3}{G}{W}",
        type = "Legendary Creature — Elf Ranger",
        pt = "3/3",
        text = """
            Double strike
            When Tavrin enters, create Nightwhisker, a legendary 4/1 green Cat creature token with trample.
            Whenever a creature dies, if it had power greater than Tavrin's power, put a number of +1/+1 counters on Tavrin equal to the difference.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(entersSelf, create(TokenSpec.Defined(FaceDefinition("Nightwhisker", colorIndicator = listOf(Color.Green),
            types = listOf(CardType.Creature), supertypes = listOf(arcanum.api.Supertype.Legendary), subtypes = listOf(Subtype("Cat")),
            power = PrintedNumber.Fixed(4), toughness = PrintedNumber.Fixed(1), abilities = listOf(Keyword.Trample))))),
        triggered(on(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard)),
            counters(Objects.Self, Value.Difference(power(died), power(Objects.Self))),
            interveningIf = Condition.ObjectMatches(died, ObjectFilter.Power(Comparison.Greater, power(Objects.Self)))),
    )
    private val died = Objects.EventObject(EventRole.Before)

    // CR 717.4: a level-up trigger; CR 305.2: an additional land; CR 205.1b: still a land; CR 604.3a: a granted P/T ability isn't
    // characteristic-defining (layer 7b, CR 613.4b)
    @Test
    fun grovewardenClass() = card(
        name = "Grovewarden Class",
        cost = "{1}{G}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            Landfall — Whenever a land you control enters, you gain 1 life.
            {2}{G}: Level 2
            You may play an additional land on each of your turns.
            {4}{G}: Level 3
            When this Class becomes level 3, target land you control becomes a creature with haste and "This creature's power and toughness are each equal to the number of lands you control." It's still a land.
        """,
    ) parsesTo abilities(
        triggered(landfall, gainLife(1), abilityWord = "Landfall"),
        classLevel("{2}{G}", 2, playerStatic(Mechanic.ExtraLandPlays(1))),
        classLevel("{4}{G}", 3, triggered(becomesLevel(3), doing(Effect.ApplyMechanics(listOf(
            Mechanic.SetTypes(add = listOf(CardType.Creature)),
            has(Keyword.Haste, static(Mechanic.SetPowerToughness(count(and(land, you)), count(and(land, you))), characteristicDefining = true))),
            Affected.Objects(target("land")), Duration.Indefinitely)),
            targets = listOf(slot("land", and(land, you))))),
    )

    // CR 119.3: each opponent's own loss this turn; CR 608.2e: all at once; CR 717.4: a level-up trigger
    @Test
    fun hexbladeClass() = card(
        name = "Hexblade Class",
        cost = "{B}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            At the beginning of your end step, if a creature died this turn, each opponent loses 1 life.
            {1}{B}: Level 2
            When this Class becomes level 2, look at the top three cards of your library. Put one of them into your hand and the rest into your graveyard.
            {6}{B}: Level 3
            At the beginning of your end step, each opponent loses life equal to the life they lost this turn. (Damage causes loss of life.)
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), loseLife(1, Players.Each(PlayerFilter.Opponent)),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
        classLevel("{1}{B}", 2, triggered(becomesLevel(2),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "picked", chooser = Players.You),
            move(Objects.Bound("picked"), Zone.Hand), move(Objects.Except(Objects.Bound("looked"), Objects.Bound("picked")), Zone.Graveyard))),
        classLevel("{6}{B}", 3, triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "player", listOf(Step.Do(Effect.LoseLife(Players.Bound("player"),
                Value.EventsThisTurn(EventPattern.LoseLife(PlayerFilter.Is(Players.Bound("player"))), Measure.Amount), bind = "lost"))), together = true))),
    )
}
