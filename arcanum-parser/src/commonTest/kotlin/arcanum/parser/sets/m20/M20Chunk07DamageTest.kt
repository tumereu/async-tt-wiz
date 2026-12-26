package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 07: damage wordings (two recipients, exceptions, opponent-or-planeswalker targets, counted amounts, modes). */
class M20Chunk07DamageTest {
    private val opponentOrPlaneswalker = TargetSlot("opponent or planeswalker", TargetKind.Either(
        ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
        min = Value.Fixed(1), max = Value.Fixed(1))

    // CR 120.3 (damage to a creature and to a player), 608.2h (that creature's controller)
    @Test
    fun damageCreatureAndItsController() = card(
        name = "Ember Reprisal", cost = "{2}{R}{R}", type = "Instant",
        text = "Ember Reprisal deals 4 damage to target creature and 2 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(
            atOnce(damage(4, toObjects(target("creature"))), damage(2, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 120.3, 700.9 (a spell's exception: creatures you control with flying)
    @Test
    fun damageEachCreatureExceptYourFliers() = card(
        name = "Ember Sweep M20", cost = "{2}{R}", type = "Instant",
        text = "Ember Sweep M20 deals 2 damage to each creature except for creatures you control with flying.",
    ) parsesTo abilities(
        spell(damage(2, toObjects(Objects.Each(and(creature, not(and(creatureYouControl, kw(Keyword.Flying)))))))),
    )

    // CR 120.3, 701.9 (discard), 602.5 (activate only if attacking)
    @Test
    fun discardPingerAttackingLoot() = card(
        name = "Spark-Horn Raider", cost = "{1}{R}{R}", type = "Creature — Minotaur Pirate", pt = "2/4",
        text = """
            Haste
            Whenever you discard a card, this creature deals 1 damage to each opponent.
            {1}{R}, Discard a card: Draw a card. Activate only if this creature is attacking.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(on(EventPattern.Discard(ObjectFilter.Any, players = PlayerFilter.You)), damage(1, eachOpponent)),
        activated(cost(mana("{1}{R}"), discardACard), draw(1), rules = anyTime.copy(condition = Condition.ObjectMatches(Objects.Self, attacking))),
    )

    // CR 120.3, 115.1 (opponent or planeswalker target), 700.5 (count of creatures)
    @Test
    fun enterDamageEqualToCreatures() = card(
        name = "Gore Orc Warden", cost = "{3}{B}{B}", type = "Creature — Orc Warrior", pt = "3/3",
        text = "When this creature enters, it deals damage to target opponent or planeswalker equal to the number of creatures you control.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(creatureYouControl), Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
    )

    // CR 120.3, 205.3m (Elemental), 122.1 (counters), 305.1 (eight or more lands)
    @Test
    fun elementalCountDamageAndLandfall() = card(
        name = "Roil Locus Avatar", cost = "{1}{G}{U}{R}", type = "Legendary Creature — Elemental", pt = "3/3",
        text = """
            When this creature enters, it deals damage to any target equal to the number of Elementals you control.
            Landfall — Whenever a land you control enters, put a +1/+1 counter on target Elemental you control. If you control eight or more lands, draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(and(sub("Elemental"), you)), toAny), targets = listOf(anyTarget)),
        triggered(landfall, counters(target("Elemental")),
            ifThen(Condition.Exists(and(land, you), atLeast = 8), draw(1)),
            abilityWord = "Landfall", targets = listOf(slot("Elemental", and(sub("Elemental"), you)))),
    )

    // CR 602.2 (activated ability), 120.3
    @Test
    fun activatedPlayerPing() = card(
        name = "Ashen Elemental M20", cost = "{3}{R}{R}", type = "Creature — Elemental", pt = "5/4",
        text = "{1}{R}{R}: This creature deals 1 damage to target player.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}{R}")), damage(1, Recipients(players = Players.Target("player"))), targets = listOf(targetPlayer)),
    )

    // CR 700.2 (modes), 120.3, 701.8 (destroy)
    @Test
    fun modalDamageFlierOrDestroyArtifact() = card(
        name = "Sudden Air Raid", cost = "{R}", type = "Sorcery",
        text = """
            Choose one —
            • Sudden Air Raid deals 3 damage to target creature with flying.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ),
    )

    // CR 120.3, 602.2, 700.4 (put into a graveyard from the battlefield)
    @Test
    fun wandPingAndLeavesDamage() = card(
        name = "Parting Rod", cost = "{3}", type = "Artifact",
        text = """
            {3}, {T}: This artifact deals 1 damage to any target.
            When this artifact is put into a graveyard from the battlefield, it deals 5 damage to any target.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap), damage(1, toAny), targets = listOf(anyTarget)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard)),
            damage(5, toAny), targets = listOf(anyTarget)),
    )

    // CR 120.3, 602.2
    @Test
    fun expensiveOpponentPing() = card(
        name = "Fangbound Adept", cost = "{1}{B}", type = "Creature — Human Wizard Sorcerer", pt = "1/3",
        text = "{5}{B}, {T}: This creature deals 2 damage to target opponent or planeswalker.",
    ) parsesTo abilities(
        activated(cost(mana("{5}{B}"), tap), damage(2, Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
    )

    // CR 120.3, 119.1 (gain life)
    @Test
    fun damageCreatureAndGainLife() = card(
        name = "Gloom Thirst", cost = "{B}{B}", type = "Instant",
        text = "Gloom Thirst deals 2 damage to target creature and you gain 2 life.",
    ) parsesTo abilities(
        spell(damage(2, toObjects(target("creature"))), gainLife(2), targets = listOf(slot("creature", creature))),
    )
}
