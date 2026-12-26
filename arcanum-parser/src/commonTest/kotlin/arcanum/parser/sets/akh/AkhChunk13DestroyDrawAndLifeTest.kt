package arcanum.parser.sets.akh

import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 13: destroying, discarding, drawing, ending the turn, granted abilities and life. Invented names, the real cards' oracle text. */
class AkhChunk13DestroyDrawAndLifeTest {
    private val x: Value = Value.Announced("X")
    private val eachOpponentPlayer: Players = Players.Each(PlayerFilter.Opponent)
    private val brick: CounterKind = CounterKind.Named("brick")

    // CR 107.3a, 601.2c: exactly X targets
    @Test
    fun byForce() = card(
        name = "Rubblefist Sweep",
        cost = "{X}{R}",
        type = "Sorcery",
        text = "Destroy X target artifacts.",
    ) parsesTo abilities(
        spell(destroy(target("artifacts")), announced = listOf("X"),
            targets = listOf(TargetSlot("artifacts", TargetKind.Objects(artifact), min = x, max = x))),
    )

    // CR 603.6a, 608.2d ("may" chosen as it resolves), 614.1d
    @Test
    fun manglehorn() = card(
        name = "Rust Gorger",
        cost = "{2}{G}",
        type = "Creature — Beast",
        pt = "2/2",
        text = """
            When this creature enters, you may destroy target artifact.
            Artifacts your opponents control enter tapped.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(destroy(target("artifact"))), player = Players.You), targets = listOf(slot("artifact", artifact))),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(artifact, opponents), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
    )

    // CR 603.6a, 701.9a
    @Test
    fun bloodrageBrawler() = card(
        name = "Frenzied Longhorn",
        cost = "{1}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "4/3",
        text = "When this creature enters, discard a card.",
    ) parsesTo abilities(
        triggered(entersSelf, discard(1)),
    )

    // CR 107.3a, 121.1, 608.2c
    @Test
    fun pullFromTomorrow() = card(
        name = "Draw on the Morrow",
        cost = "{X}{U}{U}",
        type = "Instant",
        text = "Draw X cards, then discard a card.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, x)), discard(1), announced = listOf("X")),
    )

    // CR 602.5b
    @Test
    fun seekerOfInsight() = card(
        name = "Truthseeking Acolyte",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = "{T}: Draw a card, then discard a card. Activate only if you've cast a noncreature spell this turn.",
    ) parsesTo abilities(
        activated(cost(tap), draw(1), discard(1), rules = anyTime.copy(
            condition = Condition.HappenedThisTurn(EventPattern.Cast(not(creature), PlayerFilter.You), atLeast = 1, measure = Measure.Events))),
    )

    // CR 603.6a, 400.3
    @Test
    fun trialOfKnowledge() = card(
        name = "Ordeal of Learning",
        cost = "{3}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, draw three cards, then discard a card.
            When a Cartouche you control enters, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(3), discard(1)),
        triggered(enters(and(sub("Cartouche"), you)), move(Objects.Self, Zone.Hand)),
    )

    // CR 725.1, 603.7a, 104.3e: the caster's own next end step
    @Test
    fun gloriousEnd() = card(
        name = "Ruinous Finale",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            End the turn. (Exile all spells and abilities from the stack, including this card. The player whose turn it is discards down to their maximum hand size. Damage wears off, and "this turn" and "until end of turn" effects end.)
            At the beginning of your next end step, you lose the game.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.EndTurn),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.You),
                Instructions(steps = listOf(doing(Effect.LoseGame(Players.You)))))),
        ),
    )

    // CR 613.1f, 702.19
    @Test
    fun khenraCharioteer() = card(
        name = "Jackal Charioteer",
        cost = "{1}{R}{G}",
        type = "Creature — Jackal Warrior",
        pt = "3/3",
        text = """
            Trample
            Other creatures you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 613.1f, 613.4c (the bonus counts itself: "Minotaurs", not "other"), 510.2, 701.9a
    @Test
    fun nehebTheWorthy() = card(
        name = "Horak, the Honored",
        cost = "{1}{B}{R}",
        type = "Legendary Creature — Minotaur Warrior",
        pt = "2/2",
        text = """
            First strike
            Other Minotaurs you control have first strike.
            As long as you have one or fewer cards in hand, Minotaurs you control get +2/+0.
            Whenever Horak deals combat damage to a player, each player discards a card.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(has(Keyword.FirstStrike), affects = Objects.Each(and(another, sub("Minotaur"), you))),
        static(pt(2, 0), affects = Objects.Each(and(sub("Minotaur"), you)),
            condition = Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 2))),
        triggered(combatDamageToAPlayer, discard(1, Players.Each(PlayerFilter.Any))),
    )

    // CR 613.1f, 702.10, 115.3 ("another" target isn't itself)
    @Test
    fun samutVoiceOfDissent() = card(
        name = "Senet, Voice of Defiance",
        cost = "{3}{R}{G}",
        type = "Legendary Creature — Human Warrior",
        pt = "3/4",
        text = """
            Flash
            Double strike, vigilance, haste
            Other creatures you control have haste.
            {W}, {T}: Untap another target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.DoubleStrike,
        Keyword.Vigilance,
        Keyword.Haste,
        static(has(Keyword.Haste), affects = Objects.Each(and(another, creature, you))),
        activated(cost(mana("{W}"), tap), untapIt(target("creature")), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 700.4, 111.1, 118.12 (the draw is what "if you do" asks about); 701.23, 201.2, 602.5b
    @Test
    fun gateToTheAfterlife() = card(
        name = "Portal to the Hereafter",
        cost = "{3}",
        type = "Artifact",
        text = """
            Whenever a nontoken creature you control dies, you gain 1 life. Then you may draw a card. If you do, discard a card.
            {2}, {T}, Sacrifice this artifact: Search your graveyard, hand, and/or library for a card named Hierophant-Queen's Boon and put it onto the battlefield. If you search your library this way, shuffle. Activate only if there are six or more creature cards in your graveyard.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            gainLife(1),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            doing(Effect.Search(Players.You, ObjectFilter.Named("Hierophant-Queen's Boon"), max = n(1),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Battlefield),
            ifThen(Condition.Searched("found", Zone.Library), shuffle),
            rules = anyTime.copy(condition = Condition.Exists(inYourGraveyard(creature), atLeast = 6))),
    )

    // CR 122.1 (the counter is part of the effect, not of the cost), 602.5b
    @Test
    fun luxaRiverShrine() = card(
        name = "Sunken River Shrine",
        cost = "{3}",
        type = "Artifact",
        text = """
            {1}, {T}: You gain 1 life. Put a brick counter on this artifact.
            {T}: You gain 2 life. Activate only if there are three or more brick counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), gainLife(1), counters(Objects.Self, 1, brick)),
        activated(cost(tap), gainLife(2), rules = anyTime.copy(
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(brick, atLeast = 3)))),
    )

    // CR 602.5b, 205.3j (planeswalker types), 115.1
    @Test
    fun desiccatedNaga() = card(
        name = "Withered Naga",
        cost = "{2}{B}",
        type = "Creature — Zombie Snake",
        pt = "3/2",
        text = "{3}{B}: Target opponent loses 2 life and you gain 2 life. Activate only if you control a Liliana planeswalker.",
    ) parsesTo abilities(
        activated(manaCost("{3}{B}"), loseLife(2, Players.Target("opponent")), gainLife(2), targets = listOf(targetOpponent),
            rules = anyTime.copy(condition = Condition.Exists(and(sub("Liliana"), planeswalker, you), atLeast = 1))),
    )

    // CR 603.6c, 119.3
    @Test
    fun tatteredMummy() = card(
        name = "Ragged Mummy",
        cost = "{1}{B}",
        type = "Creature — Zombie Jackal",
        pt = "1/2",
        text = "When this creature dies, each opponent loses 2 life.",
    ) parsesTo abilities(
        triggered(diesSelf, loseLife(2, eachOpponentPlayer)),
    )

    // CR 513.1, 110.5, 608.2h
    @Test
    fun throneOfTheGodPharaoh() = card(
        name = "Seat of the God-Queen",
        cost = "{2}",
        type = "Legendary Artifact",
        text = "At the beginning of your end step, each opponent loses life equal to the number of tapped creatures you control.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), doing(Effect.LoseLife(eachOpponentPlayer, count(and(tapped, creature, you))))),
    )

    // CR 603.6a, 119.3
    @Test
    fun waywardServant() = card(
        name = "Errant Servitor",
        cost = "{W}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "Whenever another Zombie you control enters, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Zombie"), you)), loseLife(1, eachOpponentPlayer), gainLife(1)),
    )
}
