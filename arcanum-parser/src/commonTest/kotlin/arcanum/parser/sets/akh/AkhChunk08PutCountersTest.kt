package arcanum.parser.sets.akh

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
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
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 08: -1/-1 counters put on your own and other creatures. Invented names, the real cards' oracle text. */
class AkhChunk08PutCountersTest {
    private val snake = creatureToken("Snake", listOf(Color.Green), 1, 1, abilities = listOf(Keyword.Deathtouch))
    private val opponentOrPlaneswalker = TargetSlot("opponent or planeswalker", TargetKind.Either(
        ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent), min = Value.Fixed(1), max = Value.Fixed(1))

    /** "When this creature enters, put [amount] -1/-1 counter(s) on target creature you control." (CR 603.3d, 122.1) */
    private fun minusCountersOnYourCreature(amount: Int) =
        triggered(entersSelf, counters(target("creature"), amount, m1m1), targets = listOf(slot("creature", creatureYouControl)))

    // CR 702.15b; CR 603.3d: the target is chosen as the trigger is put on the Stack, this creature itself included (CR 115.1)
    @Test
    fun balefulAmmit() = card(
        name = "Sullen Ammit",
        cost = "{2}{B}",
        type = "Creature — Crocodile Demon",
        pt = "4/3",
        text = """
            Lifelink
            When this creature enters, put a -1/-1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        minusCountersOnYourCreature(1),
    )

    // CR 122.1; CR 118.3, 602.2b: removing a -1/-1 counter from itself is a cost of its mana ability (CR 605.1a), one mana of any one color
    @Test
    fun channelerInitiate() = card(
        name = "Conduit Initiate",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "3/4",
        text = """
            When this creature enters, put three -1/-1 counters on target creature you control.
            {T}, Remove a -1/-1 counter from this creature: Add one mana of any color.
        """,
    ) parsesTo abilities(
        minusCountersOnYourCreature(3),
        activated(cost(tap, CostPart.RemoveCounters(m1m1, n(1), CostObjects.Self)), add(anyOneColor(1))),
    )

    // CR 702.10b, 122.1
    @Test
    fun crocodileOfTheCrossing() = card(
        name = "Crocodile of the Shallows",
        cost = "{3}{G}",
        type = "Creature — Crocodile",
        pt = "5/4",
        text = """
            Haste
            When this creature enters, put a -1/-1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        minusCountersOnYourCreature(1),
    )

    // CR 508.5: the defending player is the one this creature attacks; "up to one" may choose none (CR 115.6), the removal still happens
    @Test
    fun decimatorBeetle() = card(
        name = "Ruinous Scarab",
        cost = "{3}{B}{G}",
        type = "Creature — Insect",
        pt = "4/5",
        text = """
            When this creature enters, put a -1/-1 counter on target creature you control.
            Whenever this creature attacks, remove a -1/-1 counter from target creature you control and put a -1/-1 counter on up to one target creature defending player controls.
        """,
    ) parsesTo abilities(
        minusCountersOnYourCreature(1),
        triggered(attacksSelf,
            Step.Do(Effect.RemoveCounters(target("creature"), m1m1, n(1))),
            counters(target("second creature"), 1, m1m1),
            targets = listOf(slot("creature", creatureYouControl),
                slot("second creature", and(creature, defendingOf(Objects.Self)), min = 0))),
    )

    // CR 603.10a: a dies trigger looks back; CR 608.2d: you choose as it resolves whether to put the counter
    @Test
    fun festeringMummy() = card(
        name = "Seeping Mummy",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = "When this creature dies, you may put a -1/-1 counter on target creature.",
    ) parsesTo abilities(
        triggered(diesSelf, Step.May(listOf(counters(target("creature"), 1, m1m1)), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 510.3a; CR 122.6, 603.2c: "you put one or more -1/-1 counters on a creature" is one occurrence for each creature counters are put
    // on at once (rulings register, SNC), by a spell or ability you control
    @Test
    fun hapatraVizierOfPoisons() = card(
        name = "Nefret, Vizier of Venoms",
        cost = "{B}{G}",
        type = "Legendary Creature — Human Cleric",
        pt = "2/2",
        text = """
            Whenever Nefret deals combat damage to a player, you may put a -1/-1 counter on target creature.
            Whenever you put one or more -1/-1 counters on a creature, create a 1/1 green Snake creature token with deathtouch.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, Step.May(listOf(counters(target("creature"), 1, m1m1)), Players.You), targets = listOf(slot("creature", creature))),
        triggered(Trigger.On(listOf(EventPattern.CountersPut(creature, m1m1, causedBy = you)), oneOrMore = true), create(snake)),
    )

    // CR 122.1, 701.23a (library and/or graveyard, chosen as it resolves), 701.23 (no shuffle unless the library was searched)
    @Test
    fun lilianasInfluence() = card(
        name = "Seshet's Influence",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Put a -1/-1 counter on each creature you don't control. You may search your library and/or graveyard for a card named Seshet, Death Wielder, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            counters(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))), 1, m1m1),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Seshet, Death Wielder"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You)),
    )

    // CR 606.4, 115.6 (up to one: none is legal); CR 122.1: "with a -1/-1 counter on it" is checked as it's targeted and as it resolves
    // (CR 608.2b); CR 404.1, 400.6: every creature card in your graveyard at once
    @Test
    fun lilianaDeathWielder() = card(
        name = "Seshet, Death Wielder",
        cost = "{5}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "5",
        text = """
            [+2]: Put a -1/-1 counter on up to one target creature.
            [−3]: Destroy target creature with a -1/-1 counter on it.
            [−10]: Return all creature cards from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        loyalty(2, counters(target("creature"), 1, m1m1), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, destroy(target("creature")), targets = listOf(slot("creature", and(creature, ObjectFilter.HasCounter(m1m1, atLeast = 1))))),
        loyalty(-10, move(Objects.Each(inYourGraveyard(creature)), Zone.Battlefield)),
    )

    // CR 603.3d: both targets chosen together as the trigger is put on the Stack; CR 120.3, 115.1 (opponent or planeswalker)
    @Test
    fun manticoreOfTheGauntlet() = card(
        name = "Manticore of the Proving",
        cost = "{4}{R}",
        type = "Creature — Manticore",
        pt = "5/4",
        text = "When this creature enters, put a -1/-1 counter on target creature you control. This creature deals 3 damage to target opponent or planeswalker.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 1, m1m1), damage(3, Recipients(target = "opponent or planeswalker")),
            targets = listOf(slot("creature", creatureYouControl), opponentOrPlaneswalker)),
    )

    // CR 602.2b, 118.3 (discarding a card is part of the cost); CR 509.1b: can't block this turn; CR 608.2c: "that creature" is the target.
    // Audit (unsure) on the discard part's span: the rules content is right; a cost part's span is the phrase naming it, which checkCostSpans
    // checks (here "a card", as for most discard parts of the cards read)
    @Test
    fun mercilessJavelineer() = card(
        name = "Ruthless Javelin Thrower",
        cost = "{2}{B}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "4/2",
        text = "{2}, Discard a card: Put a -1/-1 counter on target creature. That creature can't block this turn.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), discardACard), counters(target("creature"), 1, m1m1),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 122.1
    @Test
    fun orneryKudu() = card(
        name = "Stubborn Kudu",
        cost = "{2}{G}",
        type = "Creature — Antelope",
        pt = "3/4",
        text = "When this creature enters, put a -1/-1 counter on target creature you control.",
    ) parsesTo abilities(
        minusCountersOnYourCreature(1),
    )

    // CR 702.111a, 122.1; CR 603.10a: another Zombie you control as it last existed on the battlefield; each opponent (CR 102.2)
    @Test
    fun plagueBelcher() = card(
        name = "Pestilent Retcher",
        cost = "{2}{B}",
        type = "Creature — Zombie Beast",
        pt = "5/4",
        text = """
            Menace
            When this creature enters, put two -1/-1 counters on target creature you control.
            Whenever another Zombie you control dies, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        minusCountersOnYourCreature(2),
        triggered(on(EventPattern.ZoneChange(and(another, sub("Zombie"), you), from = Zone.Battlefield, to = Zone.Graveyard)),
            loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 601.2d: the division is announced as it's cast, at least one counter to each target; one or two targets (CR 115.1)
    @Test
    fun splendidAgony() = card(
        name = "Exquisite Torment",
        cost = "{2}{B}",
        type = "Instant",
        text = "Distribute two -1/-1 counters among one or two target creatures.",
    ) parsesTo abilities(
        spell(doing(Effect.PutCounters(target("creatures"), m1m1, Value.DividedShare)),
            targets = listOf(slot("creatures", creature, min = 1, max = 2).copy(divided = n(2)))),
    )
}
