package arcanum.parser.sets.bfz

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunks 13 and 14: a creature everything must block, +1/+1 counters from combat damage, spells and life gained, library searches, a creature
 * counting creatures, and the top three cards looked at.
 */
class BfzChunk13BlockCountersAndSearchTest {
    // CR 509.1c
    @Test
    fun breakerOfArmies() = card(
        name = "Shatterer of Hosts",
        cost = "{8}",
        type = "Creature — Eldrazi",
        pt = "10/8",
        text = "All creatures able to block this creature do so.",
    ) parsesTo abilities(
        static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)),
    )

    // CR 510.2, 603.2: every attacking creature of yours, itself included
    @Test
    fun drana() = card(
        name = "Vessa, Redeemer of Sejiri",
        cost = "{1}{B}{B}",
        type = "Legendary Creature — Vampire Ally",
        pt = "2/3",
        text = """
            Flying, first strike
            Whenever Vessa deals combat damage to a player, put a +1/+1 counter on each attacking creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        triggered(combatDamageToAPlayer, counters(Objects.Each(and(attacking, creature, you)))),
    )

    // CR 118.12 (audit unsure: false alarm; a Step.Pay is optional unless marked mandatory, see the scenario), 205.1b, 611.2a
    @Test
    fun noyanDar() = card(
        name = "Oren Tal, Tide Shaper",
        cost = "{3}{W}{U}",
        type = "Legendary Creature — Merfolk Ally",
        pt = "4/4",
        text = "Whenever you cast an instant or sorcery spell, you may put three +1/+1 counters on target land you control. If you do, that land becomes a 0/0 Elemental creature with haste that's still a land.",
    ) parsesTo abilities(
        triggered(
            youCast(or(instant, sorcery)),
            Step.Pay(steps = listOf(counters(target("land"), 3)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.ApplyMechanics(
                listOf(
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                    Mechanic.SetPowerToughness(n(0), n(0)),
                    has(Keyword.Haste),
                ),
                Affected.Objects(target("land")),
                Duration.Indefinitely,
            ))),
            targets = listOf(slot("land", and(land, you))),
        ),
    )

    // CR 118.12 (audit unsure: false alarm; the payment may be declined, see the scenario)
    @Test
    fun sereneSteward() = card(
        name = "Tranquil Quartermaster",
        cost = "{1}{W}",
        type = "Creature — Human Cleric Ally",
        pt = "2/2",
        text = "Whenever you gain life, you may pay {W}. If you do, put a +1/+1 counter on target creature.",
    ) parsesTo abilities(
        triggered(
            on(EventPattern.GainLife(PlayerFilter.You)),
            Step.Pay(manaCost("{W}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), counters(target("creature"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 602.1a, 602.5d
    @Test
    fun voraciousNull() = card(
        name = "Ravening Husk",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "{1}{B}, Sacrifice another creature: Put two +1/+1 counters on this creature. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, creature))), counters(Objects.Self, 2), rules = asSorcery),
    )

    // CR 701.23a, 701.24 (the card found isn't shuffled in), 601.2f
    @Test
    fun conduitOfRuin() = card(
        name = "Channel of Desolation",
        cost = "{6}",
        type = "Creature — Eldrazi",
        pt = "5/5",
        text = """
            When you cast this spell, you may search your library for a colorless creature card with mana value 7 or greater, reveal it, then shuffle and put that card on top.
            The first creature spell you cast each turn costs {2} less to cast.
        """,
    ) parsesTo abilities(
        triggered(youCastThis, Step.May(
            steps = listOf(
                search(and(colorless, creature, manaValue(Comparison.AtLeast, 7)), reveal = true),
                doing(Effect.Shuffle(library = Players.You, except = Objects.Bound("found"))),
                move(Objects.Bound("found"), Zone.Library, position = 0),
            ),
            player = Players.You,
        )),
        static(
            Mechanic.CostChange(and(creature, spellFilter, you), CostChange.Less(ManaCost.parse("{2}")!!, n(1))),
            condition = Condition.Not(Condition.HappenedThisTurn(EventPattern.Cast(creature, PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
        ),
    )

    // CR 701.23a, 119.3
    @Test
    fun nissasRenewal() = card(
        name = "Oran's Regrowth",
        cost = "{5}{G}",
        type = "Sorcery",
        text = "Search your library for up to three basic land cards, put them onto the battlefield tapped, then shuffle. You gain 7 life.",
    ) parsesTo abilities(
        spell(search(basicLand(), max = 3), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle, gainLife(7)),
    )

    // CR 701.23a: any land card, not only a basic one
    @Test
    fun sylvanScrying() = card(
        name = "Canopy Scrying",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Search your library for a land card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(land, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 604.3; CR 701.26a (audit unsure: false alarm; the cost taps only untapped permanents you control, see the scenario)
    @Test
    fun veteranWarleader() = card(
        name = "Seasoned Warmarshal",
        cost = "{1}{G}{W}",
        type = "Creature — Human Soldier Ally",
        pt = "*/*",
        text = """
            Seasoned Warmarshal's power and toughness are each equal to the number of creatures you control.
            Tap another untapped Ally you control: This creature gains your choice of first strike, vigilance, or trample until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(count(creatureYouControl), count(creatureYouControl)), characteristicDefining = true),
        activated(
            cost(CostPart.TapObjects(CostObjects.Choose(and(another, sub("Ally")), count = n(1)))),
            Step.Choose(Choice.Option(listOf("first strike", "vigilance", "trample")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "first strike"), gains(Objects.Self, Keyword.FirstStrike), otherwise = listOf(
                ifThen(Condition.Chose("keyword", "vigilance"), gains(Objects.Self, Keyword.Vigilance), otherwise = listOf(
                    gains(Objects.Self, Keyword.Trample))))),
        ),
    )

    // ---- Chunk 14

    // CR 701.20a, 401.4 (audit unsure: false alarm; the engine asks for the order of the cards put on the bottom, see the scenario)
    @Test
    fun anticipate() = card(
        name = "Foretell the Tide",
        cost = "{1}{U}",
        type = "Instant",
        text = "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(objects = Objects.LibraryCards(of = Players.You, count = n(3), fromTop = true), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(filter = ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("seen")), bind = "kept",
                chooser = Players.You),
            doing(Effect.Move(Objects.Bound("kept"), Destination(Zone.Hand))),
            doing(Effect.Move(Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("kept")),
                Destination(Zone.Library, libraryPosition = -1))),
        ),
    )
}
