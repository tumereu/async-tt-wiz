package arcanum.parser.sets.m12

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2012 chunk 03a. Jace, Memory Adept is tested with M14 (M14Chunk02EquipIslandwalkMillAndUnreadTest). */
class M12Chunk03aUnreadTest {
    // CR 603.2c (one trigger for each source), 120.7, 701.17a
    @Test
    fun obeliskRiddler() = card(
        name = "Obelisk Riddler",
        cost = "{4}{U}",
        type = "Creature — Sphinx",
        pt = "2/5",
        text = """
            Flying
            Whenever a source deals damage to this creature, that source's controller mills that many cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)))),
            doing(Effect.Mill(Players.ControllerOf(Objects.EventObject(EventRole.Source)), Value.EventAmount))),
    )

    // CR 121.2, 608.2d ("you may have target player mill": a may of yours), 701.17a
    @Test
    fun mustyRecollection() = card(
        name = "Musty Recollection",
        cost = "{1}{U}",
        type = "Enchantment",
        text = "Whenever you draw a card, you may have target player mill a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), Step.May(listOf(mill(1, Players.Target("player"))), Players.You), targets = listOf(targetPlayer)),
    )

    // CR 508.1d, 611.2c (every creature that player controls during that turn); 701.8a; 205.1b, 615.1
    @Test
    fun corvinAshguard() = card(
        name = "Corvin Ashguard",
        cost = "{3}{W}{W}",
        type = "Legendary Planeswalker — Gideon",
        loyalty = "6",
        text = """
            [+2]: During target opponent's next turn, creatures that player controls attack Corvin Ashguard if able.
            [−2]: Destroy target tapped creature.
            [0]: Until end of turn, Corvin Ashguard becomes a 6/6 Human Soldier creature that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
        """,
    ) parsesTo abilities(
        loyalty(2, doing(Effect.ApplyMechanics(listOf(Mechanic.MustAttack(toObjects(Objects.Self))),
            Affected.Objects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))),
            Duration.DuringNextTurnOf(Players.Target("opponent")))), targets = listOf(targetOpponent)),
        loyalty(-2, destroy(target("creature")), targets = listOf(slot("creature", and(tapped, creature)))),
        loyalty(0,
            untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf("Human", "Soldier").map { SubtypeRef.Literal(Subtype(it)) }),
                Mechanic.SetPowerToughness(n(6), n(6))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))),
                null, Duration.EndOfTurn))),
    )

    // CR 608.2c (each condition as it is reached), 102.3: some opponent compared with you
    @Test
    fun steadfastReliefColumn() = card(
        name = "Steadfast Relief Column",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "If you have less life than an opponent, you gain 6 life. If you control fewer creatures than an opponent, create three 1/1 white Soldier creature tokens.",
    ) parsesTo abilities(
        spell(
            ifThen(anOpponent(PlayerFilter.Life(Comparison.Greater, Value.LifeOf(Players.You))), gainLife(6)),
            ifThen(anOpponent(PlayerFilter.Where(Condition.Compare(creaturesOf(PlayerFilter.Is(Players.Tested)), Comparison.Greater, creaturesOf(PlayerFilter.You)))),
                create(soldier, n(3))),
        ),
    )
    private fun anOpponent(who: PlayerFilter) = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, who)), atLeast = 1)
    private fun creaturesOf(player: PlayerFilter) = count(and(creature, ObjectFilter.ControlledBy(player)))

    // CR 701.20 (reveal), 608.2c (three instructions, each about the revealed card), 110.2a
    @Test
    fun overgrownPilgrimsPouch() = card(
        name = "Overgrown Pilgrim's Pouch",
        cost = "{3}",
        type = "Artifact",
        text = "{2}, {T}: Reveal the top card of your library. If it's a creature card, create a 1/1 green Saproling creature token. If it's a land card, put that card onto the battlefield under your control. If it's a noncreature, nonland card, you gain 2 life.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(revealedIs(creature), create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
            ifThen(revealedIs(land), move(Objects.Bound("revealed"), Zone.Battlefield, controller = Players.You)),
            ifThen(revealedIs(and(not(creature), nonland)), gainLife(2))),
    )
    private fun revealedIs(filter: ObjectFilter) = Condition.ObjectMatches(Objects.Bound("revealed"), filter)

    // CR 705.2, 601.2c (one target, chosen before the flip), 120.3
    @Test
    fun bombtossingGoblin() = card(
        name = "Bombtossing Goblin",
        cost = "{2}{R}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = "{T}: Flip a coin. If you win the flip, this creature deals 2 damage to any target. If you lose the flip, this creature deals 2 damage to itself.",
    ) parsesTo abilities(
        activated(cost(tap),
            doing(Effect.FlipCoin(Players.You, bind = "flip")),
            ifThen(Condition.WonFlip("flip"), damage(2, toAny)),
            ifThen(Condition.Not(Condition.WonFlip("flip")), damage(2, toObjects(Objects.Self))),
            targets = listOf(anyTarget)),
    )

    // CR 508.1d, 109.5 ("you", the player who activated it, not a planeswalker of theirs), 611.2a
    @Test
    fun beckoningReefSinger() = card(
        name = "Beckoning Reef Singer",
        cost = "{1}{U}",
        type = "Creature — Siren",
        pt = "1/1",
        text = "{T}: Target creature an opponent controls attacks you this turn if able.",
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.MustAttack(Recipients(players = Players.You))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
