package arcanum.parser.sets.war

import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** War of the Spark chunk 07: counters put on targets, on each creature you control, on this creature by triggers, and loyalty counters on a
 * planeswalker of one subtype. */
class WarChunk07PutCountersTest {
    private val youGainLife: Trigger = on(EventPattern.GainLife(PlayerFilter.You))
    private val loyaltyCounter: CounterKind = CounterKind.Loyalty

    /** "You may search your library and/or graveyard for a card named [name], reveal it, and put it into your hand. If you search your library
     * this way, shuffle." (CR 701.23a) */
    private fun searchLibraryAndGraveyardToHand(name: String): Step = Step.May(listOf(
        doing(Effect.Search(Players.You, ObjectFilter.Named(name), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
            searcher = Players.You, zonesChosen = true)),
        move(Objects.Bound("found"), Zone.Hand),
        ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You)

    // CR 122.1, 702.7b, 611.2c: a counter, first strike until end of turn on the same target, then life
    @Test
    fun battlefieldPromotion() = card(
        name = "Ranks Raised",
        cost = "{1}{W}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature. That creature gains first strike until end of turn. You gain 2 life. (A creature with first strike deals combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            gains(target("creature"), Keyword.FirstStrike),
            gainLife(2),
            targets = listOf(slot("creature", creature))),
    )

    // CR 201.2, 603.6a: each other creature you control with this card's name
    @Test
    fun charmedStray() = card(
        name = "Petted Stray",
        cost = "{W}",
        type = "Creature — Cat",
        pt = "1/1",
        text = """
            Lifelink
            When this creature enters, put a +1/+1 counter on each other creature you control named Petted Stray.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf, counters(Objects.Each(and(another, creature, you, ObjectFilter.Named("Petted Stray"))))),
    )

    // CR 120.3, 608.2h: the creature given the counter deals damage equal to its power as the spell resolves
    @Test
    fun domrisAmbush() = card(
        name = "Ambush of the Wilds",
        cost = "{R}{G}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature you control. Then that creature deals damage equal to its power to target creature or planeswalker you don't control.",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            damage(power(target("creature")), toObjects(target("permanent")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("permanent", and(or(creature, planeswalker), notYours)))),
    )

    // CR 510.2, 603.2 (combat damage to a player or a planeswalker); CR 603.10a: the dies trigger uses its power as it last existed
    @Test
    fun dreadhordeButcher() = card(
        name = "Graveheap Butcher",
        cost = "{B}{R}",
        type = "Creature — Zombie Warrior",
        pt = "1/1",
        text = """
            Haste
            Whenever this creature deals combat damage to a player or planeswalker, put a +1/+1 counter on this creature.
            When this creature dies, it deals damage equal to its power to any target.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any, objects = planeswalker), combat = true)),
            counters(Objects.Self)),
        triggered(diesSelf, damage(Value.Of(NumericProperty.Power, Objects.Self, Combine.Single), toAny), targets = listOf(anyTarget)),
    )

    // CR 122.1, 701.23a (library and/or graveyard, chosen as it resolves), 701.23 (no shuffle unless the library was searched)
    @Test
    fun gideonsBattleCry() = card(
        name = "Hymn of the Marshal",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on each creature you control. You may search your library and/or graveyard for a card named Orvan, the Ironsworn, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            counters(Objects.Each(creatureYouControl)),
            searchLibraryAndGraveyardToHand("Orvan, the Ironsworn")),
    )

    // CR 603.2 (each life gain event), 122.1, 306.5b (a loyalty counter on a planeswalker of one subtype, CR 205.3j)
    @Test
    fun gideonsCompany() = card(
        name = "Marshal's Company",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "3/3",
        text = """
            Whenever you gain life, put two +1/+1 counters on this creature.
            {3}{W}: Put a loyalty counter on target Gideon planeswalker.
        """,
    ) parsesTo abilities(
        triggered(youGainLife, counters(Objects.Self, 2)),
        activated(cost(mana("{3}{W}")), counters(target("planeswalker"), kind = loyaltyCounter),
            targets = listOf(slot("planeswalker", and(sub("Gideon"), planeswalker)))),
    )

    // CR 121.1 (each card drawn), 122.1, 306.5b
    @Test
    fun jacesProjection() = card(
        name = "Mirage Projection",
        cost = "{2}{U}{U}",
        type = "Creature — Wizard Illusion",
        pt = "2/2",
        text = """
            Whenever you draw a card, put a +1/+1 counter on this creature.
            {3}{U}: Put a loyalty counter on target Jace planeswalker.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), counters(Objects.Self)),
        activated(cost(mana("{3}{U}")), counters(target("planeswalker"), kind = loyaltyCounter),
            targets = listOf(slot("planeswalker", and(sub("Jace"), planeswalker)))),
    )

    // CR 603.2 (the second card drawn this turn), 606.4, 611.2c (can't be blocked: creatures you control as the turn goes on)
    @Test
    fun jaceArcaneStrategist() = card(
        name = "Vessa, Cryptic Strategist",
        cost = "{4}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "4",
        text = """
            Whenever you draw your second card each turn, put a +1/+1 counter on target creature you control.
            [+1]: Draw a card.
            [−7]: Creatures you control can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(drawSecondCard, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        loyalty(1, draw(1)),
        loyalty(-7, untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.CantBeBlocked)),
    )

    // CR 603.2, 603.6a: a creature you control entering with power 4 or greater (its power as it enters)
    @Test
    fun kronchWrangler() = card(
        name = "Kronch Herder",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Trample
            Whenever a creature you control with power 4 or greater enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 4))), counters(Objects.Self)),
    )

    // CR 122.1, 608.2h: the creatures you control counted as the life is gained
    @Test
    fun pledgeOfUnity() = card(
        name = "Pact of Accord",
        cost = "{1}{G}{W}",
        type = "Instant",
        text = "Put a +1/+1 counter on each creature you control. You gain 1 life for each creature you control.",
    ) parsesTo abilities(
        spell(
            counters(Objects.Each(creatureYouControl)),
            doing(Effect.GainLife(Players.You, count(creatureYouControl)))),
    )

    // CR 122.1, 509.1b
    @Test
    fun stealthMission() = card(
        name = "Shadow Errand",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Put two +1/+1 counters on target creature you control. That creature can't be blocked this turn.",
    ) parsesTo abilities(
        spell(
            counters(target("creature"), 2),
            untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", creatureYouControl))),
    )
}
