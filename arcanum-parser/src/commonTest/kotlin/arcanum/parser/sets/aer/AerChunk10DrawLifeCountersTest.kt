package arcanum.parser.sets.aer

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 10: discarding, drawing, gaining and losing life, looking at the top X cards, abilities given to Vehicles and to spells, an attack
 * requirement and one more counter of each kind. */
class AerChunk10DrawLifeCountersTest {
    /** "When this artifact is put into a graveyard from the battlefield, draw a card." */
    private val drawsAsItGoesToTheGraveyard: Ability = triggered(diesSelf, draw(1))
    private val permanentOrPlayer = TargetSlot("target", TargetKind.Either(permanentFilter, PlayerFilter.Any), min = n(1), max = n(1))
    /** "for each kind of counter on target permanent or player, give that permanent or player another counter of that kind" */
    private val anotherOfEachKind: Step = doing(Effect.OneMoreCounterOfEachKind(Recipients(target = "target")))
    private val aetherborn: ObjectFilter = and(another, sub("Aetherborn"), you)

    // CR 602.5d, 701.9a, 603.6c
    @Test
    fun instrumentOfCruelty() = card(
        name = "Instrument of Cruelty",
        cost = "{2}",
        type = "Artifact",
        text = """
            {B}, Sacrifice this artifact: Target player discards a card. Activate only as a sorcery.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{B}"), sacrificeSelf), discard(1, Players.Target("player")), targets = listOf(targetPlayer), rules = asSorcery),
        drawsAsItGoesToTheGraveyard,
    )

    // CR 121.1, 603.6c
    @Test
    fun instrumentOfScrutiny() = card(
        name = "Instrument of Scrutiny",
        cost = "{3}",
        type = "Artifact",
        text = """
            {U}, Sacrifice this artifact: Draw a card.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{U}"), sacrificeSelf), draw(1)),
        drawsAsItGoesToTheGraveyard,
    )

    // CR 119.3, 603.6c
    @Test
    fun instrumentOfBetterment() = card(
        name = "Instrument of Betterment",
        cost = "{1}",
        type = "Artifact",
        text = """
            {W}, Sacrifice this artifact: You gain 2 life.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{W}"), sacrificeSelf), gainLife(2)),
        drawsAsItGoesToTheGraveyard,
    )

    // CR 608.2h (the greatest power as it resolves), 608.2g (cast while it resolves), 601.3e (the mana value of the spell it would be)
    @Test
    fun elderOshkasExpertise() = card(
        name = "Elder Oshka's Expertise",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = """
            Draw cards equal to the greatest power among creatures you control.
            You may cast a spell with mana value 5 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Draw(Players.You, Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest))),
            doing(Effect.Cast(
                Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
                PlayKind.Cast,
                withoutPaying = true,
                caster = Players.You,
                resultingSpell = and(nonland, manaValue(Comparison.AtMost, 5)),
                upTo = 1,
            )),
        ),
    )

    // CR 122.1, 107.14
    @Test
    fun backroomDistiller() = card(
        name = "Backroom Distiller",
        cost = "{1}{G}{U}",
        type = "Creature — Human Rogue",
        text = "When this creature enters, draw a card and you get {E}{E} (two energy counters).",
        pt = "3/2",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), getEnergy(2)),
    )

    // CR 603.2, 601.2i
    @Test
    fun torvaldMasterEdificer() = card(
        name = "Torvald, Master Edificer",
        cost = "{1}{W}",
        type = "Legendary Creature — Dwarf Advisor",
        text = "Whenever you cast an Aura, Equipment, or Vehicle spell, draw a card.",
        pt = "2/2",
    ) parsesTo abilities(
        triggered(youCast(or(sub("Aura"), sub("Equipment"), sub("Vehicle"))), draw(1)),
    )

    // CR 611.3a, 301.7: every Vehicle you control, crewed or not
    @Test
    fun skywayCommodore() = card(
        name = "Skyway Commodore",
        cost = "{3}{W}",
        type = "Creature — Human Pilot",
        text = """
            Flying
            Vehicles you control have flying.
        """,
        pt = "3/1",
    ) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Flying), affects = Objects.Each(vehicleYouControl)),
    )

    // CR 702.126a, 611.3a
    @Test
    fun rousingColonnade() = card(
        name = "Rousing Colonnade",
        cost = "{3}",
        type = "Artifact",
        text = "Nonartifact spells you cast have improvise. (Your artifacts can help cast those spells. Each artifact you tap after you're done activating mana abilities pays for {1}.)",
    ) parsesTo abilities(
        static(has(Keyword.Improvise), affects = Objects.Each(and(not(artifact), spellFilter, you))),
    )

    // CR 119.3, 122.1, 107.14
    @Test
    fun cisternStrider() = card(
        name = "Cistern Strider",
        cost = "{5}",
        type = "Artifact Creature — Construct",
        text = "When this creature enters, you gain 3 life and get {E}{E}{E} (three energy counters).",
        pt = "3/3",
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3), getEnergy(3)),
    )

    // CR 107.3a, 602.2b (X is announced as it is activated), 401.4. Audit (unsure, a false alarm): a cost's tapped objects are untapped
    // permanents its payer controls (CR 118.3), so the filter says neither; the scenario with Bob's artifact checks it
    @Test
    fun tradersStevedore() = card(
        name = "Trader's Stevedore",
        cost = "{1}",
        type = "Artifact Creature — Construct",
        text = "{3}{U}, {T}, Tap X untapped artifacts you control: Look at the top X cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.",
        pt = "1/2",
    ) parsesTo abilities(
        Ability.Activated(
            cost(mana("{3}{U}"), tap, CostPart.TapObjects(CostObjects.Choose(artifact, count = Value.Announced("X")))),
            Instructions(
                steps = listOf(
                    doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Announced("X"), fromTop = true), Players.You, bind = "seen")),
                    Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                    doing(Effect.Move(Objects.Bound("kept"), Destination(Zone.Hand))),
                    doing(Effect.Move(Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("kept")),
                        Destination(Zone.Library, libraryPosition = -1))),
                ),
                announced = listOf("X"),
            ),
            anyTime,
        ),
    )

    // CR 608.2c ("instead": 3 life, not 1 and 3), 205.3j (Tezzeret is a planeswalker type)
    @Test
    fun overseersLikeness() = card(
        name = "Overseer's Likeness",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        text = "{T}: Target opponent loses 1 life. If you control a Tezzeret planeswalker, that player loses 3 life instead.",
        pt = "2/3",
    ) parsesTo abilities(
        activated(
            cost(tap),
            ifThen(
                Condition.Exists(and(sub("Tezzeret"), planeswalker, you), atLeast = 1),
                loseLife(3, Players.Target("opponent")),
                otherwise = listOf(loseLife(1, Players.Target("opponent"))),
            ),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 613.4c, 603.10a, 700.4
    @Test
    fun twilightRetinue() = card(
        name = "Twilight Retinue",
        cost = "{2}{B}{B}",
        type = "Creature — Aetherborn Rogue",
        text = """
            Other Aetherborn you control get +1/+1.
            Whenever this creature or another Aetherborn you control dies, you draw a card and you lose 1 life.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(aetherborn)),
        triggered(dies(or(ObjectFilter.Is(Objects.Self), aetherborn)), draw(1), loseLife(1)),
    )

    // CR 508.1d
    @Test
    fun barricadeFirebrand() = card(
        name = "Barricade Firebrand",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        text = "This creature attacks each combat if able.",
        pt = "3/3",
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
    )

    // CR 603.2 (one ability with two events), 122.1, 115.1
    @Test
    fun ironfistInsurgent() = card(
        name = "Ironfist Insurgent",
        cost = "{1}{G}{G}",
        type = "Creature — Human Warrior",
        text = """
            Trample
            When this creature enters or dies, for each kind of counter on target permanent or player, give that permanent or player another counter of that kind.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(
            Trigger.On(listOf(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            )),
            anotherOfEachKind,
            targets = listOf(permanentOrPlayer),
        ),
    )

    // CR 510.2, 603.2, 122.1, 115.1
    @Test
    fun cloudhullMarauder() = card(
        name = "Cloudhull Marauder",
        cost = "{1}{U}",
        type = "Creature — Human Pirate",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, for each kind of counter on target permanent or player, give that permanent or player another counter of that kind.
        """,
        pt = "2/1",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, anotherOfEachKind, targets = listOf(permanentOrPlayer)),
    )
}
