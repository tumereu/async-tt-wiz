package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 06b: an upkeep win with an intervening if of three conditions, a toughness counting Knights, a cast-from-hand trigger copying the
 * spell once per condition, a trigger on your commander, and a trigger on the twelfth counter. */
class EldChunk06bEffectsTest {
    // CR 603.4 (an intervening if of three conditions, each checked as it triggers and resolves), 105.4 (colors among permanents), 205.2a (card
    // types among permanents and cards in the graveyard together), 103.4 (starting life total), 104.2a
    @Test
    fun happilyEverAfter() = card(
        name = "Fairytale Ending",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, each player gains 5 life and draws a card.
            At the beginning of your upkeep, if there are five colors among permanents you control, there are six or more card types among permanents you control and/or cards in your graveyard, and your life total is greater than or equal to your starting life total, you win the game.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(5, Players.Each(PlayerFilter.Any)), draw(1, Players.Each(PlayerFilter.Any))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.WinGame(Players.You)),
            interveningIf = Condition.And(listOf(
                Condition.Compare(Value.CountDistinct(Objects.Each(and(permanentFilter, you)), SharedQuality.Color), Comparison.AtLeast, n(5)),
                Condition.Compare(Value.CountDistinct(Objects.Each(or(and(permanentFilter, you), inYourGraveyard())), SharedQuality.CardType),
                    Comparison.AtLeast, n(6)),
                Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.StartingLife(Players.You)),
            ))),
    )

    // CR 604.3 (a characteristic-defining toughness, counting itself), 508.1m, 115.3 ("another target")
    @Test
    fun wintermoorCommander() = card(
        name = "Wintermoor Warden",
        cost = "{W}{B}",
        type = "Creature — Human Knight",
        pt = "2/*",
        text = """
            Deathtouch
            Wintermoor Warden's toughness is equal to the number of Knights you control.
            Whenever this creature attacks, another target Knight you control gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(Mechanic.SetPowerToughness(null, count(and(sub("Knight"), you))), characteristicDefining = true),
        triggered(attacksSelf, gains(target("Knight"), Keyword.Indestructible), targets = listOf(slot("Knight", and(another, sub("Knight"), you)))),
    )

    // CR 601.2a ("from your hand"), 113.6 (the trigger works on the Stack), 707.10 (each copy keeps the targets until new ones are chosen),
    // 608.2c (each "if" checked as the trigger resolves, in order)
    @Test
    fun banishIntoFable() = card(
        name = "Fabled Banishment",
        cost = "{4}{W}{U}",
        type = "Instant",
        text = """
            When you cast this spell from your hand, copy it if you control an artifact, then copy it if you control an enchantment. You may choose new targets for the copies.
            Return target nonland permanent to its owner's hand. You create a 2/2 white Knight creature token with vigilance.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(ObjectFilter.Is(Objects.Self), PlayerFilter.You, from = Zone.Hand)),
            ifThen(Condition.Exists(and(artifact, you), atLeast = 1), doing(Effect.CopySpell(Objects.Self, Players.You, newTargets = true))),
            ifThen(Condition.Exists(and(enchantment, you), atLeast = 1), doing(Effect.CopySpell(Objects.Self, Players.You, newTargets = true))),
            functionsIn = listOf(Zone.Stack)),
        spell(move(target("permanent"), Zone.Hand), create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 903.3 ("your commander": the card designated as your commander, whatever zone; a game without commanders has none), 603.2, 122.1,
    // 614.1c (enters with a counter), 118.3 (removing a counter as a cost)
    @Test
    fun tomeOfLegends() = card(
        name = "Tome of Old Legends",
        cost = "{2}",
        type = "Artifact — Book",
        text = """
            This artifact enters with a page counter on it.
            Whenever your commander enters or attacks, put a page counter on this artifact.
            {1}, {T}, Remove a page counter from this artifact: Draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.EntersWithCounters(CounterKind.Named("page"), n(1))))),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.CommanderOf(PlayerFilter.You), to = Zone.Battlefield),
            EventPattern.Attack(ObjectFilter.CommanderOf(PlayerFilter.You)))), counters(Objects.Self, 1, CounterKind.Named("page"))),
        activated(cost(mana("{1}"), tap, CostPart.RemoveCounters(CounterKind.Named("page"), n(1), CostObjects.Self)), draw(1)),
    )

    // CR 122.6 (the event that puts the twelfth counter), 503.1a (each upkeep), 701.24a (shuffle), 121.2
    @Test
    fun midnightClock() = card(
        name = "Midnight Chimeclock",
        cost = "{2}{U}",
        type = "Artifact",
        text = """
            {T}: Add {U}.
            {2}{U}: Put an hour counter on this artifact.
            At the beginning of each upkeep, put an hour counter on this artifact.
            When the twelfth hour counter is put on this artifact, shuffle your hand and graveyard into your library, then draw seven cards. Exile this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{U}")!!))),
        activated(cost(mana("{2}{U}")), counters(Objects.Self, 1, CounterKind.Named("hour"))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), counters(Objects.Self, 1, CounterKind.Named("hour"))),
        triggered(on(EventPattern.CountersPut(ObjectFilter.Is(Objects.Self), CounterKind.Named("hour"), reaching = 12)),
            doing(Effect.Move(Objects.Each(and(or(inZone(Zone.Hand), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You))),
                Destination(Zone.Library))),
            doing(Effect.Shuffle(Players.You)),
            draw(7),
            move(Objects.Self, Zone.Exile)),
    )
}
