package arcanum.parser.sets.kld

import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 10: Equipment, additional costs, attack and block restrictions, a free cast from the graveyard, cost changes and counterspells. */
class KldChunk10CostsCountersTest {
    private fun additional(part: CostPart) = static(Mechanic.AdditionalCost(cost = cost(part)))
    private fun less(what: ObjectFilter, times: Value) =
        static(Mechanic.CostChange(what = what, change = CostChange.Less(ManaCost.parse("{1}")!!, times)))
    private val x: Value = Value.Announced("X")
    private val equipReminder = "({2}: Attach to target creature you control. Equip only as a sorcery.)"

    // CR 301.5, 702.6a, 603.6a: "it" is the Artificer that entered
    @Test
    fun tinkerersMonocle() = card(
        name = "Tinkerer's Monocle",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+2.
            Whenever an Artificer you control enters, you may attach this Equipment to it.
            Equip {2} $equipReminder
        """,
    ) parsesTo abilities(
        static(pt(1, 2), affects = Objects.AttachedTo(Objects.Self)),
        triggered(enters(and(sub("Artificer"), you)),
            Step.May(listOf(doing(Effect.Attach(Objects.Self, toObjects(Objects.EventObject(EventRole.After))))), player = Players.You)),
        Keyword.Equip(manaCost("{2}")),
    )

    // CR 301.5, 702.6a
    @Test
    fun cinderplateBracer() = card(
        name = "Cinderplate Bracer",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Equip {2} $equipReminder
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = Objects.AttachedTo(Objects.Self)),
        Keyword.Equip(manaCost("{2}")),
    )

    // CR 601.2b, 118.8
    @Test
    fun purgingGathering() = card(
        name = "Purging Gathering",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard two cards.
            Draw three cards.
        """,
    ) parsesTo abilities(
        additional(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))),
        spell(draw(3)),
    )

    // CR 601.2b, 118.8, 701.6a
    @Test
    fun vanishingFlourish() = card(
        name = "Vanishing Flourish",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, return a permanent you control to its owner's hand.
            Counter target spell.
        """,
    ) parsesTo abilities(
        additional(CostPart.ReturnToHand(CostObjects.Choose(and(permanentFilter, you), count = n(1)))),
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 601.2b, 107.3a: the announced X is both the number sacrificed and the exact number of targets (CR 601.2c)
    @Test
    fun cullTheContenders() = card(
        name = "Cull the Contenders",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice X creatures.
            Destroy X target creatures.
        """,
    ) parsesTo abilities(
        additional(CostPart.Sacrifice(CostObjects.Choose(creature, count = x))),
        spell(destroy(target("creatures")), targets = listOf(slot("creatures", creature).copy(min = x, max = x)), announced = listOf("X")),
    )

    // CR 601.2b, 118.8, 120.3
    @Test
    fun volatileSabotage() = card(
        name = "Volatile Sabotage",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice an artifact.
            Volatile Sabotage deals 3 damage to each creature.
        """,
    ) parsesTo abilities(
        additional(sacrificeA(artifact)),
        spell(damage(3, toObjects(Objects.Each(creature)))),
    )

    // CR 601.2b, 608.2h: the mana value of the sacrificed permanent as it last existed. The audit's doubt about the cost's span is a false
    // alarm: a cost part that chooses objects spans the objects' phrase
    @Test
    fun ghoulishInquiry() = card(
        name = "Ghoulish Inquiry",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice an artifact or creature.
            Draw cards equal to the mana value of the sacrificed permanent.
        """,
    ) parsesTo abilities(
        additional(sacrificeA(or(artifact, creature), preBind = "sacrificed")),
        spell(doing(Effect.Draw(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), Combine.Single)))),
    )

    // CR 509.1b
    @Test
    fun broadFinnedCloudwhale() = card(
        name = "Broad-Finned Cloudwhale",
        cost = "{2}{U}{U}",
        type = "Creature — Whale",
        pt = "4/3",
        text = """
            Flying
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying)))),
    )

    // CR 506.5, 508.1c
    @Test
    fun steadfastHyena() = card(
        name = "Steadfast Hyena",
        cost = "{1}{W}",
        type = "Creature — Hyena",
        pt = "3/2",
        text = """
            Vigilance
            This creature can't attack alone.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.CantAttackAlone),
    )

    // CR 503.1a, 509.1b, 608.2c
    @Test
    fun fretsawSwarm() = card(
        name = "Fretsaw Swarm",
        cost = "{1}{B}",
        type = "Creature — Insect",
        pt = "1/1",
        text = """
            This creature can't block.
            At the beginning of your upkeep, put a +1/+1 counter on this creature and you lose 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), counters(Objects.Self), loseLife(1)),
    )

    // CR 113.6m: the cost and the effect name the graveyard, so the engine lets the ability work only there (played in
    // KldChunk10CostsCountersScenariosTest); the audit's "incorrect" is a false alarm
    @Test
    fun slagpileForager() = card(
        name = "Slagpile Forager",
        cost = "{2}",
        type = "Artifact Creature — Construct",
        pt = "3/2",
        text = """
            This creature can't block.
            {1}{B}, Exile another creature card from your graveyard: Return this card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        activated(cost(mana("{1}{B}"), CostPart.Exile(CostObjects.Choose(and(another, creature), count = n(1)), from = Zone.Graveyard)),
            move(Objects.Self, Zone.Battlefield, postBind = "returned")),
    )

    // CR 603.6a, 608.2g, 118.9; CR 614.1a: the spell is exiled whenever it would go from the Stack to the graveyard
    @Test
    fun tidalReclaimerEngine() = card(
        name = "Tidal Reclaimer Engine",
        cost = "{4}{U}{U}",
        type = "Artifact Creature — Construct",
        pt = "5/6",
        text = """
            Flash
            When this creature enters, you may cast target instant card from your graveyard without paying its mana cost. If that spell would be put into your graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, withoutPaying = true, bind = "spell", caster = Players.You))), player = Players.You),
            doing(Effect.ApplyMechanics(
                listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("spell")), from = Zone.Stack, to = Zone.Graveyard),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
                null, Duration.Indefinitely)),
            targets = listOf(slot("card", inYourGraveyard(instant)))),
    )

    // CR 601.2f, 118.7
    @Test
    fun workshopOverseer() = card(
        name = "Workshop Overseer",
        cost = "{3}",
        type = "Artifact Creature — Construct",
        pt = "3/2",
        text = "Artifact spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        less(and(artifact, spellFilter, you), n(1)),
    )

    // CR 601.2f, 202.3 (the total mana value), 113.6m (the second ability works only in the graveyard)
    @Test
    fun forgeheapTitan() = card(
        name = "Forgeheap Titan",
        cost = "{11}",
        type = "Artifact Creature — Construct",
        pt = "10/10",
        text = """
            This spell costs {X} less to cast, where X is the total mana value of noncreature artifacts you control.
            Sacrifice two artifacts: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        less(isSelf, Value.Of(NumericProperty.ManaValue, Objects.Each(and(not(creature), artifact, you)), Combine.Total)),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(artifact, count = n(2)))), move(Objects.Self, Zone.Hand),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 105.2c (colorless), 701.6a
    @Test
    fun solemnRebukeOfGears() = card(
        name = "Solemn Rebuke of Gears",
        cost = "{U}",
        type = "Instant",
        text = "Counter target colorless spell.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(ObjectFilter.Colorless, spellFilter)))),
    )

    // CR 118.12a, 701.6a
    @Test
    fun radicalSnub() = card(
        name = "Radical Snub",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target nonartifact spell unless its controller pays {2}.",
    ) parsesTo abilities(
        spell(
            Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", and(not(artifact), spellFilter)))),
    )
}
