package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 02: mutate, part 1. Invented names, the real cards' oracle text. */
class IkoChunk02MutateTest {
    // CR 702.140a, d, 400.7: "permanent card" is a card of a permanent type in your graveyard (CR 110.4b), returned to your hand
    @Test
    fun ossuaryProwler() = card(
        name = "Ossuary Prowler",
        cost = "{2}{B}{G}",
        type = "Creature — Nightmare Beast",
        pt = "4/4",
        text = """
            Mutate {2}{B/G}{B/G} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Whenever this creature mutates, return target permanent card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        mutate("{2}{B/G}{B/G}"),
        triggered(wheneverThisMutates, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(permanentCard)))),
    )

    // CR 702.140a, 601.3e: a permission to cast it from the graveyard only for its mutate cost
    @Test
    fun vorrakApexOfAges() = card(
        name = "Vorrak, Apex of Ages",
        cost = "{2}{B}{G}{U}",
        type = "Legendary Creature — Nightmare Beast Elemental",
        pt = "6/6",
        text = """
            Mutate {2}{U/B}{G}{G} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Trample
            You may cast this card from your graveyard using its mutate ability.
        """,
    ) parsesTo abilities(
        mutate("{2}{U/B}{G}{G}"),
        Keyword.Trample,
        static(Mechanic.MayPlay(Zone.Graveyard, viaAlternative = Keyword.Mutate.Kind, how = PlayKind.Cast, holder = PlayerFilter.You)),
    )

    // CR 702.140a, d, 701.9a. Audit (unsure) "the non-Human creature you own target isn't visible": a false alarm, the keyword
    // Mutate {cost} stands for it (CR 702.140a; its expansion targets a non-Human creature with the same owner, MutateTest)
    @Test
    fun grottoMurmurer() = card(
        name = "Grotto Murmurer",
        cost = "{4}{B}",
        type = "Creature — Nightmare",
        pt = "4/4",
        text = """
            Mutate {3}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Menace (This creature can't be blocked except by two or more creatures.)
            Whenever this creature mutates, each opponent discards a card.
        """,
    ) parsesTo abilities(
        mutate("{3}{B}"),
        Keyword.Menace,
        triggered(wheneverThisMutates, discard(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 702.140d, 701.21a: each opponent chooses a creature they control and they're sacrificed together
    @Test
    fun clickingReaper() = card(
        name = "Clicking Reaper",
        cost = "{5}{B}",
        type = "Creature — Nightmare",
        pt = "4/6",
        text = """
            Mutate {4}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Whenever this creature mutates, each opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        mutate("{4}{B}"),
        triggered(wheneverThisMutates, eachOpponentSacrificesA(creature)),
    )

    // CR 702.140d, 118.12: "you may discard a card. If you do, draw a card."
    @Test
    fun skyspearSaurian() = card(
        name = "Skyspear Saurian",
        cost = "{4}{R}",
        type = "Creature — Dinosaur",
        pt = "5/4",
        text = """
            Mutate {3}{R} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Reach
            Whenever this creature mutates, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        mutate("{3}{R}"),
        Keyword.Reach,
        triggered(wheneverThisMutates,
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)))), payer = Players.You, bind = "paid"),
            ifThen(arcanum.api.Condition.Did("paid"), draw(1))),
    )

    // CR 702.140d, 111.1
    @Test
    fun kittenwardMatron() = card(
        name = "Kittenward Matron",
        cost = "{3}{W}",
        type = "Creature — Cat",
        pt = "3/5",
        text = """
            Mutate {2}{W}{W} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Lifelink
            Whenever this creature mutates, create two 1/1 white Cat creature tokens with lifelink.
        """,
    ) parsesTo abilities(
        mutate("{2}{W}{W}"),
        Keyword.Lifelink,
        triggered(wheneverThisMutates, create(creatureToken("Cat", listOf(Color.White), 1, 1, listOf(Keyword.Lifelink)), n(2))),
    )

    // CR 702.140d, 701.8a: flash lets it mutate at instant speed (CR 702.8a)
    @Test
    fun lamentBat() = card(
        name = "Lament Bat",
        cost = "{2}{B}{B}",
        type = "Creature — Bat",
        pt = "3/3",
        text = """
            Mutate {4}{B}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Flash
            Flying
            Whenever this creature mutates, destroy target creature or planeswalker an opponent controls.
        """,
    ) parsesTo abilities(
        mutate("{4}{B}{B}"),
        Keyword.Flash,
        Keyword.Flying,
        triggered(wheneverThisMutates, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)))),
    )

    // CR 702.140d
    @Test
    fun slumbertailEgret() = card(
        name = "Slumbertail Egret",
        cost = "{4}{U}",
        type = "Creature — Elemental Bird",
        pt = "3/4",
        text = """
            Mutate {3}{U} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Flying
            Whenever this creature mutates, draw a card.
        """,
    ) parsesTo abilities(
        mutate("{3}{U}"),
        Keyword.Flying,
        triggered(wheneverThisMutates, draw(1)),
    )

    // CR 702.140c-d, 601.2c, 701.26a: X (the number of times it has mutated, this mutation included) is the most targets; those tapped
    // don't untap during their controllers' next untap steps (each its own controller's, CR 502.3)
    @Test
    fun islebackLeviathan() = card(
        name = "Isleback Leviathan",
        cost = "{5}{U}{U}",
        type = "Creature — Leviathan",
        pt = "7/7",
        text = """
            Mutate {5}{U} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Whenever this creature mutates, tap up to X target creatures, where X is the number of times this creature has mutated. Those creatures don't untap during their controller's next untap step.
        """,
    ) parsesTo abilities(
        mutate("{5}{U}"),
        triggered(wheneverThisMutates, tapIt(target("creatures")), doesntUntapNext(target("creatures")),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creature), min = n(0), max = timesMutated))),
    )

    // CR 702.140d, 701.20 (exiled one at a time until X permanent cards are), 110.4b; the other exiled cards stay in exile
    @Test
    fun fortunateStarhorn() = card(
        name = "Fortunate Starhorn",
        cost = "{4}{G}",
        type = "Creature — Elk Beast",
        pt = "6/6",
        text = """
            Mutate {5}{G} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Whenever this creature mutates, exile cards from the top of your library until you exile X permanent cards, where X is the number of times this creature has mutated. Put those permanent cards onto the battlefield.
        """,
    ) parsesTo abilities(
        mutate("{5}{G}"),
        triggered(wheneverThisMutates,
            Step.Do(Effect.RevealUntil(permanentCard, Players.You, timesMutated, reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Battlefield)),
    )

    // CR 702.140d, 611.2c: the creatures you control as it resolves, X counted then (CR 608.2h)
    @Test
    fun packleaderTigon() = card(
        name = "Packleader Tigon",
        cost = "{3}{W}",
        type = "Creature — Cat",
        pt = "3/4",
        text = """
            Mutate {2}{W} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Whenever this creature mutates, other creatures you control get +X/+X until end of turn, where X is the number of times this creature has mutated.
        """,
    ) parsesTo abilities(
        mutate("{2}{W}"),
        triggered(wheneverThisMutates, untilEndOfTurn(Objects.Each(and(another, creature, you)), Mechanic.ModifyPowerToughness(timesMutated, timesMutated))),
    )

    // CR 702.140d, 701.20, 608.2d: you choose where the found card goes as the ability resolves
    @Test
    fun wisharaApexOfLonging() = card(
        name = "Wishara, Apex of Longing",
        cost = "{2}{G}{U}{R}",
        type = "Legendary Creature — Beast Elemental Dinosaur",
        pt = "6/6",
        text = """
            Mutate {3}{R/G}{U}{U} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Flying, trample
            Whenever this creature mutates, exile cards from the top of your library until you exile a nonland permanent card. Put that card onto the battlefield or into your hand.
        """,
    ) parsesTo abilities(
        mutate("{3}{R/G}{U}{U}"),
        Keyword.Flying,
        Keyword.Trample,
        triggered(wheneverThisMutates,
            Step.Do(Effect.RevealUntil(and(nonland, permanentCard), Players.You, n(1), reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
            Step.Choose(Choice.Option(listOf("battlefield", "hand")), bind = "destination", chooser = Players.You),
            ifThen(Condition.Chose("destination", "battlefield"), move(Objects.Bound("found"), Zone.Battlefield),
                otherwise = listOf(move(Objects.Bound("found"), Zone.Hand)))),
    )

    // CR 702.140d, 119.3, 119.10: each opponent loses X life and you gain X
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun ravenousBloodfiend() = card(
        name = "Ravenous Bloodfiend",
        cost = "{3}{B}",
        type = "Creature — Nightmare",
        pt = "3/3",
        text = """
            Mutate {2}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Deathtouch
            Whenever this creature mutates, each opponent loses X life and you gain X life, where X is the number of times this creature has mutated.
        """,
    ) parsesTo abilities(
        mutate("{2}{B}"),
        Keyword.Deathtouch,
        triggered(wheneverThisMutates, Step.BindValue(timesMutated, "X"), Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Bound("X"))), Step.Do(Effect.GainLife(Players.You, Value.Bound("X")))),
    )

    // CR 702.140d, 601.2c, 115.1: any number of targets whose powers total 10 or less (in the graveyard, CR 208.1)
    @Test
    fun mortharaxApexOfEndings() = card(
        name = "Mortharax, Apex of Endings",
        cost = "{2}{W}{B}{G}",
        type = "Legendary Creature — Cat Nightmare Beast",
        pt = "5/5",
        text = """
            Mutate {4}{G/W}{B}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            Deathtouch, lifelink
            Whenever this creature mutates, return any number of target creature cards with total power 10 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        mutate("{4}{G/W}{B}{B}"),
        Keyword.Deathtouch,
        Keyword.Lifelink,
        triggered(wheneverThisMutates, move(target("cards"), Zone.Battlefield),
            targets = listOf(TargetSlot("cards", TargetKind.Objects(inYourGraveyard(creature)), min = n(0), max = null,
                totalAtMost = Choice.TotalLimit(NumericProperty.Power, n(10))))),
    )

    // CR 702.140c, 120.3: X counted as the ability resolves
    @Test
    fun quillcockatoo() = card(
        name = "Quillcockatoo",
        cost = "{3}{R}",
        type = "Creature — Bird Beast",
        pt = "3/4",
        text = """
            Mutate {2}{R} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)
            {T}: This creature deals X damage to any target, where X is the number of times this creature has mutated.
        """,
    ) parsesTo abilities(
        mutate("{2}{R}"),
        activated(cost(tap), damage(timesMutated, toAny), targets = listOf(anyTarget)),
    )

    private fun doesntUntapNext(objects: Objects): Step = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(objects),
        Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(objects))))
}

