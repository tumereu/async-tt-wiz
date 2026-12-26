package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk04bTriggersTest {
    // CR 603.4 (intervening "if"), 201.2, 201.2a (two permanents share a name; one doesn't share a name with itself), 111.1 (nontoken)
    @Test
    fun chromeReplicator() = card(
        name = "Gleaming Duplicator",
        cost = "{5}",
        type = "Artifact Creature — Construct",
        pt = "4/4",
        text = "When this creature enters, if you control two or more nonland, nontoken permanents with the same name as one another, create a 4/4 colorless Construct artifact creature token.",
    ) parsesTo abilities(
        triggered(entersSelf,
            create(creatureToken("Construct", emptyList(), 4, 4, types = listOf(CardType.Artifact, CardType.Creature))),
            interveningIf = and(nonland, not(token), permanentFilter, you).let { yours ->
                Condition.Exists(and(yours, ObjectFilter.SameNameAs(Objects.Each(yours), other = true)), atLeast = 1)
            }),
    )

    // CR 606 (loyalty abilities), 602.2 (activating), 205.3j (Chandra is a planeswalker type)
    @Test
    fun keralKeepDisciples() = card(
        name = "Ridgekeep Disciples",
        cost = "{2}{R}{R}",
        type = "Creature — Human Monk",
        pt = "4/3",
        text = "Whenever you activate a loyalty ability of a Chandra planeswalker, this creature deals 1 damage to each opponent.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(sub("Chandra"), ObjectFilter.Type(CardType.Planeswalker)), PlayerFilter.You, kind = AbilityKind.Loyalty)),
            damage(1, eachOpponent)),
    )

    // CR 508.1, 603.2c (one trigger per declaration with two or more attackers at you or your planeswalkers), 603.4 (still attacking), 603.2
    // (an opponent's second spell each turn)
    @Test
    fun mangaraTheDiplomat() = card(
        name = "Velina, the Arbiter",
        cost = "{3}{W}",
        type = "Legendary Creature — Human Cleric",
        pt = "2/4",
        text = """
            Lifelink
            Whenever an opponent attacks with creatures, if two or more of those creatures are attacking you and/or planeswalkers you control, draw a card.
            Whenever an opponent casts their second spell each turn, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(
            Trigger.On(listOf(EventPattern.Attack(creatureOpponentControls,
                target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))), oneOrMore = true, atLeast = 2),
            draw(1),
            interveningIf = Condition.Compare(Value.Count(Objects.Where(Objects.EventObject(EventRole.Object), attacking)), Comparison.AtLeast, n(2)),
        ),
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), nthThisTurn = 2), draw(1)),
    )

    // CR 508.1, 603.2c: once per declaration of attackers with two or more creatures with flying
    @Test
    fun tideSkimmer() = card(
        name = "Surfline Skimmer",
        cost = "{3}{U}",
        type = "Creature — Drake",
        pt = "2/3",
        text = """
            Flying
            Whenever you attack with two or more creatures with flying, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.Attack(and(creature, kw(Keyword.Flying.kind), you))), oneOrMore = true, atLeast = 2), draw(1)),
    )

    // CR 601.2a (a spell is cast from the zone it was in), 603.2, 117.12 (optional cost), 602.1 (discard cost)
    @Test
    fun ghostlyPilferer() = card(
        name = "Wraith Pickpocket",
        cost = "{1}{U}",
        type = "Creature — Spirit Rogue",
        pt = "2/1",
        text = """
            Whenever this creature becomes untapped, you may pay {2}. If you do, draw a card.
            Whenever an opponent casts a spell from anywhere other than their hand, draw a card.
            Discard a card: This creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Untap(ObjectFilter.Is(Objects.Self))),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
        triggered(on(EventPattern.Cast(not(ObjectFilter.And(listOf(ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(Objects.Tested)))))), PlayerFilter.Opponent)), draw(1)),
        activated(cost(discardACard), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
    )
}
