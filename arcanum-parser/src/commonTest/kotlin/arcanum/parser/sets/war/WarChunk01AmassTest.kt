package arcanum.parser.sets.war

import arcanum.api.Affected
import arcanum.api.Choice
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
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * War of the Spark chunk 01: amass Zombies (CR 701.47a) on spells, enters, dies, upkeep and loyalty abilities, with X counted as the
 * instruction is followed (CR 608.2h); "the Army you amassed" as a damage source (CR 701.47c); "[damage] and you gain life equal to the
 * damage dealt this way" (CR 608.2c, 120.3); Zombie tokens given keywords (CR 613.1f).
 */
class WarChunk01AmassTest {
    /** The life gained is the damage the first half actually dealt, after prevention (CR 608.2c, 120.3); then a mill and amass. */
    // CR 608.2c, 120.3, 701.17a, 701.47a
    @Test
    fun callOfTheUndyingLegion() = card(
        name = "Call of the Undying Legion",
        cost = "{2}{U}{U}{B}",
        type = "Sorcery",
        text = "Call of the Undying Legion deals 4 damage to target creature and you gain life equal to the damage dealt this way. " +
            "Target player mills four cards. Amass Zombies 4. ${amassReminder("four")}",
    ) parsesTo abilities(
        spell(
            doing(Effect.DealDamage(toObjects(target("creature")), n(4), Objects.Self, bind = "damage")),
            doing(Effect.GainLife(Players.You, Value.Bound("damage"))),
            mill(4, Players.Target("player")),
            amassZombies(4),
            targets = listOf(slot("creature", creature), targetPlayer),
        ),
    )

    /** "The Army you amassed" is the Army amass chose, whether or not it got counters; it deals damage equal to its own power to each
     * creature that isn't an Army (CR 701.47c, 120.1). */
    // CR 701.47a, 701.47c, 608.2h
    @Test
    fun sweepingSavagery() = card(
        name = "Sweeping Savagery",
        cost = "{1}{B}{R}{R}",
        type = "Sorcery",
        text = "Amass Zombies 2, then the Army you amassed deals damage equal to its power to each non-Army creature. (To amass Zombies 2, " +
            "put two +1/+1 counters on an Army you control. It's also a Zombie. If you don't control an Army, create a 0/0 black Zombie Army " +
            "creature token first.)",
    ) parsesTo abilities(
        spell(
            amassZombies(n(2), bind = "army"),
            damage(power(Objects.Bound("army")), toObjects(Objects.Each(and(not(sub("Army")), creature))), source = Objects.Bound("army")),
        ),
    )

    // CR 702.111a, 606.4, 701.47a
    @Test
    fun vorrakMarshalOfRuin() = card(
        name = "Vorrak, Marshal of Ruin",
        cost = "{2}{B/R}{B/R}",
        type = "Legendary Planeswalker — Angrath",
        loyalty = "5",
        text = """
            Creatures you control have menace.
            [−2]: Amass Zombies 2. ${amassReminder("two")}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Menace), affects = Objects.Each(creatureYouControl)),
        loyalty(-2, amassZombies(2)),
    )

    // CR 603.6a, 701.47a
    @Test
    fun lazotepSkywing() = card(
        name = "Lazotep Skywing",
        cost = "{2}{U}",
        type = "Creature — Zombie Bird Warrior",
        pt = "2/2",
        text = """
            Flying
            When this creature enters, amass Zombies 1. ${amassReminder("a")}
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, amassZombies(1)),
    )

    /** Zero targets may be chosen; the spell still amasses (CR 115.6, 608.2b). */
    // CR 115.6, 701.47a
    @Test
    fun drainingEdgework() = card(
        name = "Draining Edgework",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Up to one target creature gets -2/-2 until end of turn. Amass Zombies 2. ${amassReminder("two")}",
    ) parsesTo abilities(
        spell(pump(target("creature"), -2, -2), amassZombies(2), targets = listOf(slot("creature", creature, min = 0))),
    )

    // CR 701.47a
    @Test
    fun heartlessDismissal() = card(
        name = "Heartless Dismissal",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Return target nonland permanent to its owner's hand.
            Amass Zombies 1. ${amassReminder("a")}
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), amassZombies(1), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    /** X is the number of cards in your hand as amass is followed, after the two draws (CR 608.2c, 608.2h, 107.3c). */
    // CR 101.2, 107.3c, 608.2h
    @Test
    fun beginTheLastStand() = card(
        name = "Begin the Last Stand",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Draw two cards, then amass Zombies X, where X is the number of cards in your hand. ${amassReminder("X")}
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(draw(2), amassZombies(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    /** The spell's controller may pay; amass happens either way (CR 118.12, 608.2c). */
    // CR 701.6a, 118.12, 701.47a
    @Test
    fun smotherDissent() = card(
        name = "Smother Dissent",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Counter target spell unless its controller pays {2}.
            Amass Zombies 2. ${amassReminder("two")}
        """,
    ) parsesTo abilities(
        spell(
            Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
            amassZombies(2),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    /** The power is part of the trigger event, judged as the token is declared an attacker, not an intervening if (CR 508.3a, 603.4). */
    // CR 503.1a, 508.3a, 702.15a, 701.47a
    @Test
    fun gravehordeIncursion() = card(
        name = "Gravehorde Incursion",
        cost = "{1}{B}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, you lose 1 life and amass Zombies 1. ${amassReminder("a")}
            Whenever a Zombie token you control with power 6 or greater attacks, it gains lifelink until end of turn.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), loseLife(1), amassZombies(1)),
        triggered(on(EventPattern.Attack(and(sub("Zombie"), token, you, power(Comparison.AtLeast, 6)))),
            gains(Objects.EventObject(EventRole.Object), Keyword.Lifelink)),
    )

    // CR 702.19a, 613.1f, 701.47a
    @Test
    fun gravehordeSiblings() = card(
        name = "Gravehorde Siblings",
        cost = "{3}{R}",
        type = "Creature — Zombie Jackal Warrior",
        pt = "2/2",
        text = """
            When this creature enters, amass Zombies 2. ${amassReminder("two")}
            Zombie tokens you control have trample.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(2)),
        static(has(Keyword.Trample), affects = Objects.Each(and(sub("Zombie"), token, you))),
    )

    // CR 702.9a, 613.1f, 701.47a
    @Test
    fun eternalSkymarshal() = card(
        name = "Eternal Skymarshal",
        cost = "{4}{U}",
        type = "Creature — Zombie Wizard",
        pt = "3/3",
        text = """
            When this creature enters, amass Zombies 2. ${amassReminder("two")}
            Zombie tokens you control have flying.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(2)),
        static(has(Keyword.Flying), affects = Objects.Each(and(sub("Zombie"), token, you))),
    )

    // CR 702.11b, 702.111a, 701.47a
    @Test
    fun glintingTaskmaster() = card(
        name = "Glinting Taskmaster",
        cost = "{1}{U}{B}",
        type = "Creature — Zombie Wizard",
        pt = "1/4",
        text = """
            When this creature enters, amass Zombies 1. ${amassReminder("a")}
            Zombie tokens you control have hexproof and menace.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(1)),
        static(has(Keyword.Hexproof, Keyword.Menace), affects = Objects.Each(and(sub("Zombie"), token, you))),
    )

    // CR 702.7a, 603.6c, 701.47a
    @Test
    fun grimRecruitling() = card(
        name = "Grim Recruitling",
        cost = "{R}",
        type = "Creature — Zombie Warrior",
        pt = "1/1",
        text = """
            First strike
            When this creature dies, amass Zombies 1. ${amassReminder("a")}
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(diesSelf, amassZombies(1)),
    )

    // CR 603.6c, 701.47a
    @Test
    fun crierOfTheDreadhorde() = card(
        name = "Crier of the Dreadhorde",
        cost = "{3}{B}",
        type = "Creature — Zombie Warrior",
        pt = "3/2",
        text = "When this creature dies, amass Zombies 2. ${amassReminder("two")}",
    ) parsesTo abilities(
        triggered(diesSelf, amassZombies(2)),
    )

    // CR 601.2b, 601.2h, 701.47a
    @Test
    fun exaltTheGodPharaoh() = card(
        name = "Exalt the God-Pharaoh",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards. Amass Zombies 1. ${amassReminder("a")}
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2), amassZombies(1)),
    )

    /** X counts the instant and sorcery cards in your graveyard as it resolves: the spell itself is still on the Stack (CR 608.2h, 608.2n). */
    // CR 107.3c, 608.2h, 701.47a
    @Test
    fun overrunTheWard() = card(
        name = "Overrun the Ward",
        cost = "{1}{U}{R}",
        type = "Sorcery",
        text = "Amass Zombies X, where X is the number of instant and sorcery cards in your graveyard. ${amassReminder("X")}",
    ) parsesTo abilities(
        spell(amassZombies(count(inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 603.6a, 701.47a
    @Test
    fun maraudingManticoreHusk() = card(
        name = "Marauding Manticore Husk",
        cost = "{5}{R}",
        type = "Creature — Zombie Manticore",
        pt = "4/5",
        text = "When this creature enters, amass Zombies 2. ${amassReminder("two")}",
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(2)),
    )

    /** The Army amassed first is among the permanents that gain hexproof (CR 608.2c, 611.2c); you gain it as a player (CR 702.11c). */
    // CR 702.11b, 702.11c, 611.2c
    @Test
    fun lazotepSheathing() = card(
        name = "Lazotep Sheathing",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Amass Zombies 1. ${amassReminder("a")}
            You and permanents you control gain hexproof until end of turn. (You and they can't be the targets of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        spell(
            amassZombies(1),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBeTargeted(by = opponents, hexproof = true)), Affected.Players(Players.You), Duration.EndOfTurn)),
            gains(Objects.Each(and(permanentFilter, you)), Keyword.Hexproof),
        ),
    )

    // CR 603.6a, 701.47a
    @Test
    fun lazotepScavenger() = card(
        name = "Lazotep Scavenger",
        cost = "{1}{B}",
        type = "Creature — Zombie Beast",
        pt = "1/2",
        text = "When this creature enters, amass Zombies 1. ${amassReminder("a")}",
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(1)),
    )

    // CR 701.47a
    @Test
    fun unendingAdvance() = card(
        name = "Unending Advance",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Amass Zombies 3. ${amassReminder("three")}",
    ) parsesTo abilities(
        spell(amassZombies(3)),
    )

    /** The opponent reveals; you choose the nonland card they discard (CR 701.20a, 701.9b). */
    // CR 701.20a, 701.9b, 701.47a
    @Test
    fun titheOfTheInvasion() = card(
        name = "Tithe of the Invasion",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent reveals their hand. You choose a nonland card from it. That player discards that card.
            Amass Zombies 1. ${amassReminder("a")}
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            amassZombies(1),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 702.2a, 613.1f, 701.47a
    @Test
    fun vizierOfTheAsp() = card(
        name = "Vizier of the Asp",
        cost = "{2}{B}",
        type = "Creature — Zombie Wizard",
        pt = "1/1",
        text = """
            When this creature enters, amass Zombies 1. ${amassReminder("a")}
            Zombie tokens you control have deathtouch.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, amassZombies(1)),
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(sub("Zombie"), token, you))),
    )
}
