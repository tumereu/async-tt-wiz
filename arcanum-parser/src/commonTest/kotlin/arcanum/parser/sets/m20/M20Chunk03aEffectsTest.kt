package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 03a: counters for each different mana cost, damage to a target player and each creature that player controls, damage to the player
 * or planeswalker an attacker attacks, "exile this and each ...", exiling from a hand and a graveyard, attackers gaining indestructible, and an
 * emblem each opponent gets. */
class M20Chunk03aEffectsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 202.1 (a mana cost is its symbols: {2}{B} and {1}{B}{B} differ), 202.1b (a card with no mana cost has none), 614.1c
    @Test
    fun embodimentOfAgonies() = card(
        name = "Vessel of Many Torments",
        cost = "{1}{B}{B}",
        type = "Creature — Demon",
        pt = "0/0",
        text = """
            Flying, deathtouch
            This creature enters with a +1/+1 counter on it for each different mana cost among nonland cards in your graveyard. (For example, {2}{B} and {1}{B}{B} are different mana costs.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        entersWith(p1p1, Value.CountDistinct(Objects.Each(inYourGraveyard(nonland)), SharedQuality.ManaCost)),
    )

    // CR 120.2 (one damage event to the player and the creatures), 115.1, 701.23 (search), 701.24a (shuffle only a searched library)
    @Test
    fun chandrasFlameWave() = card(
        name = "Kessa's Flame Surge",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = """
            Kessa's Flame Surge deals 2 damage to target player and each creature that player controls. Search your library and/or graveyard for a card named Kessa, Flame's Wrath, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        spell(
            damage(2, Recipients(objects = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))),
                players = Players.Target("player"))),
            doing(Effect.Search(Players.You, ObjectFilter.Named("Kessa, Flame's Wrath"), max = n(1), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Hand),
            ifThen(Condition.Searched("found", Zone.Library), shuffle),
            targets = listOf(targetPlayer)),
    )

    // CR 606.4 (loyalty abilities), 115.1, 120.2, 608.2h (that creature's controller as the ability resolves)
    @Test
    fun chandraFlamesFury() = card(
        name = "Kessa, Flame's Wrath",
        cost = "{4}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "4",
        text = """
            [+1]: Kessa deals 2 damage to any target.
            [−2]: Kessa deals 4 damage to target creature and 2 damage to that creature's controller.
            [−8]: Kessa deals 10 damage to target player and each creature that player controls.
        """,
    ) parsesTo abilities(
        loyalty(1, damage(2, toAny), targets = listOf(anyTarget)),
        loyalty(-2,
            damage(4, toObjects(target("creature"))),
            damage(2, Recipients(players = Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature))),
        loyalty(-8,
            damage(10, Recipients(objects = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))),
                players = Players.Target("player"))),
            targets = listOf(targetPlayer)),
    )

    // CR 506.3, 508.1b (what it attacks: a player directly or a planeswalker; a battle is neither), 603.2
    @Test
    fun scorchSpitter() = card(
        name = "Cinder Spitter Newt",
        cost = "{R}",
        type = "Creature — Elemental Lizard",
        pt = "1/1",
        text = """
            Whenever this creature attacks, it deals 1 damage to the player or planeswalker it's attacking.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, damage(1, Recipients(
            objects = Objects.Where(Objects.AttackedBy(Objects.EventObject(EventRole.Object)), planeswalker),
            players = Players.AttackedBy(Objects.EventObject(EventRole.Object))))),
    )

    // CR 606.4, 119.1 (starting life total), 608.2c (the condition checked as it resolves), 406.2 (one exile of all of them)
    @Test
    fun ajaniStrengthOfThePride() = card(
        name = "Orsk, Might of the Pride",
        cost = "{2}{W}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "5",
        text = """
            [+1]: You gain life equal to the number of creatures you control plus the number of planeswalkers you control.
            [−2]: Create a 2/2 white Cat Soldier creature token named Orsk's Pridemate with "Whenever you gain life, put a +1/+1 counter on this token."
            [0]: If you have at least 15 life more than your starting life total, exile Orsk and each artifact and creature your opponents control.
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.GainLife(Players.You, Value.Sum(listOf(count(creatureYouControl), count(and(planeswalker, you))))))),
        loyalty(-2, Step.Do(Effect.CreateToken(creatureToken("Cat Soldier", listOf(Color.White), 2, 2,
            abilities = listOf(triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self))), name = "Orsk's Pridemate"), n(1), Players.You,
            bind = "created"))),
        loyalty(0, ifThen(Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.Sum(listOf(Value.StartingLife(Players.You), n(15)))),
            move(Objects.Union(listOf(Objects.Self, Objects.Each(and(or(artifact, creature), opponents)))), Zone.Exile))),
    )

    // CR 101.2 (can't be countered), 701.20a (reveal), 406.1 (exile from a hand and a graveyard)
    @Test
    fun thoughtDistortion() = card(
        name = "Mind Unravelling",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = """
            This spell can't be countered.
            Target opponent reveals their hand. Exile all noncreature, nonland cards from that player's hand and graveyard.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            move(Objects.Each(and(not(creature), nonland, or(inZone(Zone.Hand), inZone(Zone.Graveyard)),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), Zone.Exile),
            targets = listOf(targetOpponent)),
    )

    // CR 508.3a, 603.2c (one trigger for the batch of attackers), 611.2c (the creatures that attacked), 702.12b
    @Test
    fun angelicGuardian() = card(
        name = "Sentinel of Dawnwings",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Whenever one or more creatures you control attack, they gain indestructible until end of turn. (Damage and effects that say "destroy" don't destroy them.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(EventPattern.Attack(creatureYouControl), oneOrMore = true), gains(Objects.EventObject(EventRole.Object), Keyword.Indestructible)),
    )

    // CR 114.2 (each opponent owns and controls an emblem; its "you" is that player), 101.2, 606.4, 614.1a
    @Test
    fun chandraAwakenedInferno() = card(
        name = "Kessa, Waking Blaze",
        cost = "{4}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "6",
        text = """
            This spell can't be countered.
            [+2]: Each opponent gets an emblem with "At the beginning of your upkeep, this emblem deals 1 damage to you."
            [−3]: Kessa deals 3 damage to each non-Elemental creature.
            [−X]: Kessa deals X damage to target creature or planeswalker. If a permanent dealt damage this way would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        loyalty(2, doing(Effect.CreateEmblem(listOf(triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), damage(1, Recipients(players = Players.You)))),
            Players.Each(PlayerFilter.Opponent)))),
        loyalty(-3, damage(3, toObjects(Objects.Each(and(not(sub("Elemental")), creature))))),
        // CR 107.3 (X announced, X loyalty removed), 700.4 (a planeswalker dies too), 614.1a (only one this ability dealt damage)
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced("X"), -1))), Instructions(
            targets = listOf(slot("permanent", or(creature, planeswalker))),
            steps = listOf(
                damage(Value.Announced("X"), toObjects(target("permanent"))),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                    EventPattern.ZoneChange(and(ObjectFilter.Is(target("permanent")),
                        ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object)),
                        from = Zone.Battlefield, to = Zone.Graveyard),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn))),
            announced = listOf("X")), anyTime),
    )
}
