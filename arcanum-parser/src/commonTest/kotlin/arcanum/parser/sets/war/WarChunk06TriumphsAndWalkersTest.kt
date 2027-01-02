package arcanum.parser.sets.war

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/**
 * War of the Spark chunk 06: attackers counted and given counters as one batch (CR 508.1, 603.2c); a planeswalker that becomes a creature until
 * end of turn (CR 205.1b, 514.2); a card put onto the battlefield with an additional counter (CR 122.6); exiled artifact cards put onto the
 * battlefield (CR 608.2c); counters removed from an object or an opponent (CR 115.1, 122.1); a card that wasn't put into a graveyard this combat
 * (CR 400.7, 506.1); a revealed card put into your hand (CR 701.20a); sacrifices bigger with a Gideon (CR 608.2c) and all but one (CR 701.21a);
 * spells that can't be cast until the end of your next turn (CR 101.2, 611.2a); one search or another (CR 701.23a); an opponent's attack on your
 * planeswalkers (CR 506.2, 508.1); loyalty counters removed (CR 122.1, 603.2c); damage dealt by creatures with deathtouch (CR 120.3).
 */
class WarChunk06TriumphsAndWalkersTest {
    private val gideon: ObjectFilter = sub("Gideon")
    private val opponentOrPlaneswalker = TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent),
        min = n(1), max = n(1))
    private fun youControlA(subtype: String): Condition = Condition.Exists(and(sub(subtype), planeswalker, you), atLeast = 1)
    private fun exileTop(count: Int): Step =
        Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(count), fromTop = true), Destination(Zone.Exile), postBind = "exiled"))
    private val mayPlayExiled: Step = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
        Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))

    // CR 508.1, 603.2c: one trigger for the declaration of two or more non-Gideon attackers, a counter on each of them (not on an attacking
    // Gideon); CR 205.1b (still a planeswalker: its types and subtypes kept), 613.4b (base 5/5), 615.1, 514.2 (until end of turn); CR 610.1
    // (Gideon and the creatures exiled at once)
    @Test
    fun gideonTheOathkeeper() = card(
        name = "Gideon, the Oathkeeper",
        cost = "{4}{W}{W}",
        type = "Legendary Planeswalker — Gideon",
        loyalty = "4",
        text = """
            Whenever you attack with two or more non-Gideon creatures, put a +1/+1 counter on each of those creatures.
            [+2]: Until end of turn, Gideon becomes a 5/5 white Soldier creature that's still a planeswalker. Prevent all damage that would be dealt to him this turn. (He can't attack if he was cast this turn.)
            [−9]: Exile Gideon and each creature your opponents control.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(and(not(gideon), creature, you))), oneOrMore = true, atLeast = 2),
            counters(Objects.EventObject(EventRole.Object))),
        loyalty(2,
            untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Soldier")))),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.White))),
                Mechanic.SetPowerToughness(n(5), n(5))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))),
                affects = null, duration = Duration.EndOfTurn))),
        loyalty(-9, move(Objects.Union(listOf(Objects.Self, Objects.Each(and(creature, opponents)))), Zone.Exile)),
    )

    // CR 601.2b, 601.2h (the additional cost), 608.2h (the sacrificed creature's mana value as it last existed), 701.23a; CR 122.6 (the counter
    // put on it as it enters), 701.24a
    @Test
    fun neogenesisRite() = card(
        name = "Neogenesis Rite",
        cost = "{G}{U}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Search your library for a creature card with mana value equal to 1 plus the sacrificed creature's mana value, put that card onto the battlefield with an additional +1/+1 counter on it, then shuffle.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(
            search(and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(n(1),
                Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), Combine.Single)))))),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(1)))))),
            shuffle),
    )

    // CR 702.41a (affinity for artifacts on creature and planeswalker spells you cast), 601.2f; CR 107.3a (X as the text defines it), 120.3;
    // CR 406.1, 608.2c (the artifact cards among the ten exiled ones put onto the battlefield)
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun tezzeretKeeperOfTheSpan() = card(
        name = "Tezzeret, Keeper of the Span",
        cost = "{4}{U}{B}",
        type = "Legendary Planeswalker — Tezzeret",
        loyalty = "5",
        text = """
            Creature and planeswalker spells you cast have affinity for artifacts. (They cost {1} less to cast for each artifact you control.)
            [+2]: Tezzeret deals X damage to each opponent, where X is the number of artifacts you control. You gain X life.
            [−3]: Return target artifact card from your graveyard to your hand.
            [−8]: Exile the top ten cards of your library. Put all artifact cards from among them onto the battlefield.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Affinity(forWhat = artifact, printed = "artifacts")), affects = Objects.Each(and(or(creature, planeswalker), spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You)))),
        loyalty(2, Step.BindValue(Value.Count(Objects.Each(and(artifact, you))), "X"), damage(Value.Bound("X"), eachOpponent), Step.Do(Effect.GainLife(Players.You, Value.Bound("X")))),
        loyalty(-3, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
        loyalty(-8, move(Objects.LibraryCards(Players.You, n(10), fromTop = true), Zone.Exile, postBind = "exiled"),
            move(Objects.Where(Objects.Bound("exiled"), artifact), Zone.Battlefield)),
    )

    // CR 115.1, 115.4 (one target, an object or an opponent); CR 122.1 (counters of any kinds, up to five in all, the number chosen as it
    // resolves, CR 107.1c)
    @Test
    fun costOfTreachery() = card(
        name = "Cost of Treachery",
        cost = "{B}",
        type = "Sorcery",
        text = "Remove up to five counters from target artifact, creature, planeswalker, or opponent.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Number(n(0), n(5)), bind = "removed", chooser = Players.You),
            Step.Do(Effect.RemoveCounters(target("target"), null, Value.Bound("removed"), players = Players.Target("target"))),
            targets = listOf(TargetSlot("target", TargetKind.Either(or(artifact, creature, planeswalker), PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 702.19 (trample), 510.2, 603.2; CR 400.7 (a card put into the graveyard is a new object), 506.1 (this combat: since the combat phase
    // began), 115.1 (target card in your graveyard)
    @Test
    fun storrevRotfarmLich() = card(
        name = "Storrev, Rotfarm Lich",
        cost = "{1}{B}{B}{G}",
        type = "Legendary Creature — Zombie Elf Wizard",
        pt = "5/4",
        text = """
            Trample
            Whenever Storrev deals combat damage to a player or planeswalker, return to your hand target creature or planeswalker card in your graveyard that wasn't put there this combat.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = planeswalker, players = PlayerFilter.Any), combat = true)),
            move(target("card"), Zone.Hand),
            targets = listOf(slot("card", and(or(creature, planeswalker),
                not(ObjectFilter.ThisCombat(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Graveyard), role = EventRole.After)),
                inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    // CR 701.20a (the chosen permanent card revealed), 401.4 (the rest on the bottom in any order), 119.1
    @Test
    fun bondOfThriving() = card(
        name = "Bond of Thriving",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Look at the top three cards of your library. You may reveal a permanent card from among them and put it into your hand. Put the rest " +
            "on the bottom of your library in any order. You gain 3 life.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(permanentCard, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1),
            gainLife(3)),
    )

    // CR 701.21a (the opponent chooses what to sacrifice), 508.1, 509.1 (declared as an attacker or as a blocker this turn); CR 608.2c (with a
    // Gideon planeswalker as it resolves, two instead of one)
    @Test
    fun gideonsVerdict() {
        val attackedOrBlocked = and(creature, or(ObjectFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Any)),
            ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Any, ObjectFilter.Any), role = EventRole.Object)),
            ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))
        fun sacrifices(count: Int) = listOf(
            Step.Choose(Choice.Objects(attackedOrBlocked, n(count), n(count)), bind = "sacrificed", chooser = Players.Target("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))
        card(
            name = "Gideon's Verdict",
            cost = "{1}{W}",
            type = "Instant",
            text = "Target opponent sacrifices a creature of their choice that attacked or blocked this turn. If you control a Gideon planeswalker, that " +
                "player sacrifices two of those creatures of their choice instead.",
        ) parsesTo abilities(
            spell(ifThen(youControlA("Gideon"), *sacrifices(2).toTypedArray(), otherwise = sacrifices(1)), targets = listOf(targetOpponent)),
        )
    }

    // CR 101.4, 701.21a (each player chooses one to keep, then all the others are sacrificed at once); CR 101.2, 611.2a (no creature or
    // planeswalker spells cast by any player until the end of your next turn)
    @Test
    fun loneDuel() {
        val theirs = and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player"))))
        card(
            name = "Lone Duel",
            cost = "{3}{W}{W}",
            type = "Sorcery",
            text = "Each player chooses a creature or planeswalker they control, then sacrifices the rest. Players can't cast creature or planeswalker " +
                "spells until the end of your next turn.",
        ) parsesTo abilities(
            spell(
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(theirs, n(1), n(1)), bind = "kept", chooser = Players.Bound("player"),
                        text = "Choose a creature or planeswalker you control, then sacrifice the rest."),
                    doing(Effect.Sacrifice(Objects.Except(Objects.Each(theirs), Objects.Bound("kept")))))),
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantCast(and(or(creature, planeswalker), spellFilter))), Affected.Players(Players.Each(PlayerFilter.Any)),
                    Duration.UntilEndOfYourNextTurn))),
        )
    }

    // CR 608.2c (the condition as it resolves picks the search), 701.23a, 701.20a (the cards found revealed), 701.24a
    @Test
    fun nissasHarvest() = card(
        name = "Nissa's Harvest",
        cost = "{G}{G}",
        type = "Sorcery",
        text = "Search your library for up to two basic Forest cards. If you control a Nissa planeswalker, instead search your library for up to " +
            "three land cards. Reveal those cards, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            ifThen(youControlA("Nissa"), search(land, max = 3, reveal = true),
                otherwise = listOf(search(and(ObjectFilter.Super(Supertype.Basic), sub("Forest")), max = 2, reveal = true))),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 120.3, 119.1; CR 508.3e, 603.2c (cr 43: one trigger for each of your planeswalkers attacked, however many creatures attack it), 506.2,
    // 508.1a ("that player": the attacking player, the active player)
    @Test
    fun vowOfKaya() = card(
        name = "Vow of Kaya",
        cost = "{1}{W}{B}",
        type = "Legendary Enchantment",
        text = """
            When Vow of Kaya enters, it deals 3 damage to any target and you gain 3 life.
            Whenever an opponent attacks a planeswalker you control with one or more creatures, Vow of Kaya deals 2 damage to that player and you gain 2 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toAny), gainLife(3), targets = listOf(anyTarget)),
        triggered(Trigger.On(listOf(EventPattern.Attack(opponents, target = RecipientFilter(objects = and(planeswalker, you)))), oneOrMore = true,
            batchPerPlayer = true), damage(2, Recipients(players = Players.Active)), gainLife(2)),
    )

    // CR 122.1, 603.2c (one trigger for each removal, however many counters it removes: a loyalty cost, damage), 120.3c; CR 115.1 (target
    // opponent or planeswalker); CR 406.1, 601.3 (the exiled cards playable this turn)
    @Test
    fun chandraKilnArtisan() = card(
        name = "Chandra, Kiln Artisan",
        cost = "{2}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "4",
        text = """
            Whenever one or more loyalty counters are removed from Chandra, she deals that much damage to target opponent or planeswalker.
            [+1]: Exile the top card of your library. You may play it this turn.
            [−7]: Exile the top seven cards of your library. You may play them this turn.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.CountersRemoved(ObjectFilter.Is(Objects.Self), CounterKind.Loyalty)), oneOrMore = true),
            damage(Value.EventAmount, Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
        loyalty(1, exileTop(1), mayPlayExiled),
        loyalty(-7, exileTop(7), mayPlayExiled),
    )

    // CR 702.2b, 120.3, 603.2 (damage dealt to a player or planeswalker, combat or not), 122.1; CR 111.1, 701.8a (the token's trigger)
    @Test
    fun vraskaHiveSovereign() = card(
        name = "Vraska, Hive Sovereign",
        cost = "{2}{B/G}{B/G}",
        type = "Legendary Planeswalker — Vraska",
        loyalty = "5",
        text = """
            Whenever a creature you control with deathtouch deals damage to a player or planeswalker, put a +1/+1 counter on that creature.
            [−2]: Create a 1/1 black Assassin creature token with deathtouch and "Whenever this token deals damage to a planeswalker, destroy that planeswalker."
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(and(creature, you, kw(Keyword.Deathtouch.kind)), RecipientFilter(objects = planeswalker, players = PlayerFilter.Any))),
            counters(Objects.EventObject(EventRole.Source))),
        loyalty(-2, create(creatureToken("Assassin", listOf(Color.Black), 1, 1, listOf(Keyword.Deathtouch,
            triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = planeswalker))),
                destroy(Objects.EventObject(EventRole.Object))))), bind = "token")),
    )

    // Fixed along the way (a held-out card the time-counter trigger above made read: Regenerations Restored): "exile it" is this enchantment,
    // the object the counters were removed from, not "the exiled card" (CR 608.2c); "When you do" only if it was exiled (CR 603.12): it isn't
    // after leaving the battlefield (vanishing's sacrifice resolving first, CR 400.7, 702.63a); one trigger per removal event (CR 603.2c)
    @Test
    fun hourglassOfTheTwelfthReturn() = card(
        name = "Hourglass of the Twelfth Return",
        cost = "{W}{U}",
        type = "Enchantment",
        text = """
            Vanishing 12 (This enchantment enters with twelve time counters on it. At the beginning of your upkeep, remove a time counter from it. When the last is removed, sacrifice it.)
            Whenever one or more time counters are removed from Hourglass of the Twelfth Return, scry 1 and you gain 1 life. Then if Hourglass of the Twelfth Return has no time counters on it, exile it. When you do, take an extra turn after this one.
        """,
    ) parsesTo abilities(
        Keyword.Vanishing(12),
        triggered(Trigger.On(listOf(EventPattern.CountersRemoved(ObjectFilter.Is(Objects.Self), CounterKind.Time)), oneOrMore = true),
            doing(Effect.Scry(Players.You, n(1))),
            doing(Effect.GainLife(Players.You, n(1))),
            Step.If(Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Time, atLeast = 1))), then = listOf(
                doing(Effect.Move(Objects.EventObject(EventRole.Object), Destination(Zone.Exile), postBind = "exiled")).thisWay(),
                Step.If(Condition.NonEmpty("exiled"), then = listOf(
                    doing(Effect.ReflexiveTrigger(Instructions(steps = listOf(doing(Effect.ExtraTurn(Players.You))))))))))),
    )
}
