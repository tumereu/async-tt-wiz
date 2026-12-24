package arcanum.parser.sets.kld

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.CopyException
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 02: scry (CR 701.22) beside energy, crewing, discard, removal and a planeswalker's copy. */
class KldChunk02ScryTest {
    // CR 603.6a, 701.22a; CR 702.122b: a creature crews a Vehicle when it's tapped to pay its crew cost; "that Vehicle" is the one it crewed,
    // and the +1/+1 applies once the Vehicle becomes a creature (CR 208.3a)
    @Test
    fun dwarvenGearjockey() = card(
        name = "Dwarven Gearjockey",
        cost = "{R}{W}",
        type = "Creature — Dwarf Pilot",
        pt = "3/1",
        text = """
            When this creature enters, scry 2.
            Whenever this creature crews a Vehicle, that Vehicle gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, scry(2)),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self), forCost = Keyword.Crew.Kind)), pump(Objects.EventObject(EventRole.Source), 1, 1)),
    )

    // CR 107.14 (energy), 118.3 (paying energy is a cost), 701.22a
    @Test
    fun vedalkenHypothesist() = card(
        name = "Vedalken Hypothesist",
        cost = "{1}{U}",
        type = "Creature — Vedalken Rogue",
        pt = "1/3",
        text = """
            When this creature enters, you get {E}{E}{E} (three energy counters).
            {T}, Pay {E}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        entersGetEnergy(3),
        activated(cost(tap, payEnergy(1)), scry(1)),
    )

    // CR 702.15a; CR 603.6a: an artifact entering under your control, this one too if it becomes one
    @Test
    fun smugglingOverboss() = card(
        name = "Smuggling Overboss",
        cost = "{U}{B}",
        type = "Creature — Aetherborn Rogue",
        pt = "1/4",
        text = """
            Lifelink
            Whenever an artifact you control enters, scry 1.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(enters(and(artifact, you)), scry(1)),
    )

    // CR 701.22c, 101.4: each player, you too, decides in turn order whether to scry; those who do scry at once
    @Test
    fun curiousAutomaton() = card(
        name = "Curious Automaton",
        cost = "{2}",
        type = "Artifact Creature — Construct",
        pt = "2/2",
        text = "When this creature enters, each player may scry 1. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)",
    ) parsesTo abilities(
        triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true,
            steps = listOf(Step.May(listOf(doing(Effect.Scry(Players.Bound("player"), n(1)))), player = Players.Bound("player"))))),
    )

    // CR 701.22a, 107.14; CR 701.21a: sacrificing this artifact is part of the cost
    @Test
    fun lensgrindersPuzzlebox() = card(
        name = "Lensgrinder's Puzzlebox",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, scry 2, then you get {E}{E}. (You get two energy counters. To scry 2, look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
            {2}{U}, Sacrifice this artifact: Scry 2, then you get {E}{E}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, scry(2), getEnergy(2)),
        activated(cost(mana("{2}{U}"), sacrificeSelf), scry(2), getEnergy(2)),
    )

    // CR 701.22a, 121.1, 107.14
    @Test
    fun gleamOfBrilliance() = card(
        name = "Gleam of Brilliance",
        cost = "{3}{U}",
        type = "Instant",
        text = "Scry 2, then draw two cards. You get {E}{E} (two energy counters).",
    ) parsesTo abilities(
        spell(scry(2), draw(2), getEnergy(2)),
    )

    // CR 701.20a (reveal), 701.9b (the chosen card is discarded), 701.22a
    @Test
    fun sternExamination() = card(
        name = "Stern Examination",
        cost = "{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a creature card from it. That player discards that card. Scry 1.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(creature, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            scry(1),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 606.4 (loyalty abilities); CR 701.22a, 120.3 (damage to each opponent); CR 707.9b (the copy is an artifact in addition to its other
    // types: a creature copy stays a creature, CR 205.1b), 603.7b (exiled at the next end step); CR 701.23a, d (up to three, different names,
    // CR 201.2), 701.24a
    @Test
    fun ilsaVenn() = card(
        name = "Ilsa Venn",
        cost = "{1}{U}{R}",
        type = "Legendary Planeswalker — Saheeli",
        loyalty = "3",
        text = """
            [+1]: Scry 1. Ilsa Venn deals 1 damage to each opponent.
            [−2]: Create a token that's a copy of target artifact or creature you control, except it's an artifact in addition to its other types. That token gains haste. Exile it at the beginning of the next end step.
            [−7]: Search your library for up to three artifact cards with different names, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        loyalty(1, scry(1), damage(1, eachOpponent)),
        loyalty(-2,
            doing(Effect.CreateToken(TokenSpec.CopyOf(target("permanent"), listOf(CopyException.Types(add = listOf(CardType.Artifact)))), n(1),
                Players.You, bind = "tokens")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(Objects.Bound("tokens")), Duration.Indefinitely)),
            delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile)),
            targets = listOf(slot("permanent", and(or(artifact, creature), you)))),
        loyalty(-7,
            Step.Do(Effect.Search(Players.You, artifact, max = n(3), reveal = false, zones = listOf(Zone.Library), differentNames = true, bind = "found",
                searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle),
    )

    // CR 115.1 (a tapped creature), 400.3 (its owner's hand), 701.22a
    @Test
    fun flaggedForReview() = card(
        name = "Flagged for Review",
        cost = "{U}",
        type = "Instant",
        text = "Return target tapped creature to its owner's hand. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), scry(1), targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 701.8a, 208.1 (power 3 or greater, checked as it's cast and resolves, CR 608.2b), 701.22a
    @Test
    fun cloudhuntersVolley() = card(
        name = "Cloudhunter's Volley",
        cost = "{2}{W}",
        type = "Instant",
        text = "Destroy target creature with power 3 or greater. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(destroy(target("creature")), scry(1), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 3))))),
    )
}
