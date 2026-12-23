package arcanum.parser.sets.rna

import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** RNA chunk 07b: the effects and triggers first left unread: a player's next untap step skipped, damage that can't reduce your life total below 1
 * until end of turn, an attack tax until your next turn, damage to each other creature the target's controller controls under a condition, a
 * cast trigger only during your main phase, a trigger on paying life, and an opponent's activations of artifacts, creatures and lands. */
class RnaChunk07bEffectsTest {
    private val blood = CounterKind.Named("blood")

    // CR 606.4 (loyalty abilities), 119.1, 121.1; CR 502.3, 611.2b (doesn't untap during its controller's next untap step); CR 701.26a (tap all of
    // that player's permanents); CR 614.10, 614.10a (that player's next untap step is skipped: one occurrence, the effect used up by it)
    @Test
    fun dovinArchitectOfLaw() = card(
        name = "Dovar, Warden of Statute",
        cost = "{4}{W}{U}",
        type = "Legendary Planeswalker — Dovin",
        loyalty = "5",
        text = """
            [+1]: You gain 2 life and draw a card.
            [−1]: Tap target creature. It doesn't untap during its controller's next untap step.
            [−9]: Tap all permanents target opponent controls. That player skips their next untap step.
        """,
    ) parsesTo abilities(
        loyalty(1, gainLife(2), draw(1)),
        loyalty(-1, tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), arcanum.api.Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
        loyalty(-9, tapIt(Objects.Each(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.SkipStep(TurnStep.Untap)), arcanum.api.Affected.Players(Players.Target("opponent")),
                Duration.Indefinitely, uses = 1)),
            targets = listOf(targetOpponent)),
    )

    // CR 614.10a: each opponent skips their own next untap step: one effect for each of them, each used up by that player's step (CR 101.4)
    @Test
    fun eachOpponentSkipsTheirNextUntapStep() = card(
        name = "Rimewatch Sentinel",
        cost = "{3}{U}",
        type = "Creature — Spirit",
        pt = "2/3",
        text = "When this creature enters, each opponent skips their next untap step.",
    ) parsesTo abilities(
        whenThisEnters(Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true, steps = listOf(
            doing(Effect.ApplyMechanics(listOf(Mechanic.SkipStep(TurnStep.Untap)), arcanum.api.Affected.Players(Players.Bound("opponent")),
                Duration.Indefinitely, uses = 1))))),
    )

    // CR 614.10a: the target player's next untap step; CR 115.1, 608.2c: "that player" is that target player (not a player of the dies event, which
    // has none): up to five of their permanents tapped
    @Test
    fun targetPlayerSkipsAndThatPlayersPermanentsAreTapped() = card(
        name = "Dawnwing Sovereign",
        cost = "{4}{W}{W}",
        type = "Legendary Creature — Dragon Spirit",
        pt = "5/5",
        text = """
            Flying
            When this creature dies, target player skips their next untap step. Tap up to five target permanents that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.SkipStep(TurnStep.Untap)), arcanum.api.Affected.Players(Players.Target("player")),
                Duration.Indefinitely, uses = 1)),
            tapIt(target("permanents")),
            targets = listOf(targetPlayer,
                slot("permanents", and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), min = 0, max = 5))),
    )

    // CR 702.8a (flash), 702.9a; CR 614.1a, 120.3a (a replacement until end of turn that the resolving ability makes: the damage is still dealt,
    // your life total goes no lower than 1, CR 611.2a); CR 602.2, 118.8 (exiling this card from your graveyard is a cost), 119.5 (life total
    // becomes 10)
    @Test
    fun angelOfGrace() = card(
        name = "Seraph of Second Breath",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "5/4",
        text = """
            Flash
            Flying
            When this creature enters, until end of turn, damage that would reduce your life total to less than 1 reduces it to 1 instead.
            {4}{W}{W}, Exile this card from your graveyard: Your life total becomes 10.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        whenThisEnters(doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.LifeTotalReduced(PlayerFilter.You, toAtMost = 0, byDamage = true),
            modify = listOf(Modification.ReduceLifeTo(1)))), null, Duration.EndOfTurn))),
        activated(cost(mana("{4}{W}{W}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), doing(Effect.SetLife(Players.You, n(10)))),
    )

    // CR 508.1d, 508.1h (a cost to attack you or your planeswalkers, for each such attacker); CR 611.2b (until your next turn), 611.2c (a rule of
    // the game, not a change of characteristics: creatures that come later are taxed too)
    @Test
    fun forbiddingSpirit() = card(
        name = "Toll-Gate Spirit",
        cost = "{1}{W}{W}",
        type = "Creature — Spirit Cleric",
        pt = "3/3",
        text = "When this creature enters, until your next turn, creatures can't attack you or planeswalkers you control unless their controller pays {2} " +
            "for each of those creatures.",
    ) parsesTo abilities(
        whenThisEnters(doing(Effect.ApplyMechanics(listOf(Mechanic.AttackCost(manaCost("{2}"), Recipients(players = Players.You,
            objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), you))))), arcanum.api.Affected.Objects(Objects.Each(creature)),
            Duration.UntilYourNextTurn))),
    )

    // CR 120.3 (damage to the target, then to each other creature that player controls); "that player" is the opponent who controls the target, as
    // the spell resolves (CR 608.2h), not the controller of each creature dealt damage; CR 608.2c (the condition is checked as it resolves, after
    // the first damage)
    @Test
    fun flamesOfTheRazeBoar() = card(
        name = "Fury of the Ash-Boar",
        cost = "{5}{R}",
        type = "Instant",
        text = "Fury of the Ash-Boar deals 4 damage to target creature an opponent controls. Then Fury of the Ash-Boar deals 2 damage to each other " +
            "creature that player controls if you control a creature with power 4 or greater.",
    ) parsesTo abilities(
        spell(
            damage(4, toObjects(target("creature"))),
            ifThen(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1),
                damage(2, toObjects(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature,
                    ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature"))))))))),
            targets = listOf(slot("creature", creatureOpponentControls)),
        ),
    )

    // CR 602.2, 605.1a (an ability of an artifact, creature, or land that isn't a mana ability, activated by an opponent); "that player" is the
    // opponent who activated it (CR 603.2); CR 702.110a (menace)
    @Test
    fun immolationShaman() = card(
        name = "Pyre-Tax Shaman",
        cost = "{1}{R}",
        type = "Creature — Lizard Shaman",
        pt = "1/3",
        text = """
            Whenever an opponent activates an ability of an artifact, creature, or land that isn't a mana ability, this creature deals 1 damage to that player.
            {3}{R}{R}: This creature gets +3/+3 and gains menace until end of turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(or(artifact, creature, land), permanentFilter), PlayerFilter.Opponent)),
            damage(1, Recipients(players = Players.EventPlayer))),
        activated(cost(mana("{3}{R}{R}")), pump(Objects.Self, 3, 3, has(Keyword.Menace))),
    )

    // CR 603.6a; CR 601.2i, 603.2 (a cast trigger that triggers only during either of your main phases, CR 505.1); CR 400.7 (returned to its owner's
    // hand, a choice of its controller as it resolves)
    @Test
    fun dovinsAcuity() = card(
        name = "Warden's Insight",
        cost = "{1}{W}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you gain 2 life and draw a card.
            Whenever you cast an instant spell during your main phase, you may return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        whenThisEnters(gainLife(2), draw(1)),
        triggered(youCast(instant), Step.May(listOf(move(Objects.Self, Zone.Hand)), Players.You),
            triggersOnlyIf = Condition.And(listOf(Condition.YourTurn,
                Condition.Or(listOf(Condition.StepIs(TurnStep.PrecombatMain), Condition.StepIs(TurnStep.PostcombatMain)))))),
    )

    // CR 119.4 (paying life, as a cost or for an effect), 603.2; "that many" is the life paid (CR 608.2c); CR 602.2, 118.3 (removing four blood
    // counters is a cost)
    @Test
    fun fontOfAgonies() = card(
        name = "Wellspring of Torment",
        cost = "{B}",
        type = "Enchantment",
        text = """
            Whenever you pay life, put that many blood counters on this enchantment.
            {1}{B}, Remove four blood counters from this enchantment: Destroy target creature.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.PayLife(PlayerFilter.You)), counters(Objects.Self, Value.EventAmount, blood)),
        activated(cost(mana("{1}{B}"), CostPart.RemoveCounters(blood, amount = n(4), from = CostObjects.Self)), destroy(target("creature")),
            targets = listOf(slot("creature", creature))),
    )
}
