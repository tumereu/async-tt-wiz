package arcanum.parser.sets.akh

import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 10 (and chunk 15's audit findings): effects that change creatures for a while. Invented names, the real cards' oracle text. */
class AkhChunk10ApplyTest {
    private val brick = CounterKind.Named("brick")

    // CR 611.2a, 613.1f, 702.10 (haste)
    @Test
    fun blightedBat() = card(
        name = "Dunefang Bat",
        cost = "{2}{B}",
        type = "Creature — Zombie Bat",
        pt = "2/1",
        text = """
            Flying
            {1}: This creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{1}"), gains(Objects.Self, Keyword.Haste)),
    )

    // CR 611.2a, 613.4c, 702.19 (trample)
    @Test
    fun bruteStrength() = card(
        name = "Sinew Surge",
        cost = "{1}{R}",
        type = "Instant",
        text = "Target creature gets +3/+1 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
    )

    // CR 508.1c, 602.5b (activate only if), 122.1; audit: "its activated abilities can't be activated" stops its mana abilities too (CR 605.1a:
    // they are activated abilities), which is what manaAbilities = true says
    @Test
    fun edificeOfAuthority() = card(
        name = "Palace of Edicts",
        cost = "{3}",
        type = "Artifact",
        text = """
            {1}, {T}: Target creature can't attack this turn. Put a brick counter on this artifact.
            {1}, {T}: Until your next turn, target creature can't attack or block and its activated abilities can't be activated. Activate only if there are three or more brick counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantAttack()), counters(Objects.Self, 1, brick),
            targets = listOf(slot("creature", creature))),
        activated(cost(mana("{1}"), tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true)),
                Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("creature", creature)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(brick, atLeast = 3)))),
    )

    // CR 508.3a, 613.4c
    @Test
    fun gracefulCat() = card(
        name = "Sunpaw Prowler",
        cost = "{2}{W}",
        type = "Creature — Cat",
        pt = "2/2",
        text = "Whenever this creature attacks, it gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, pump(Objects.Self, 1, 1)),
    )

    // CR 608.2d (the choice is made on resolution), 603.7 (the delayed trigger), 701.21a (only its controller can sacrifice it)
    @Test
    fun hazoretsFavor() = card(
        name = "Ardent Patronage",
        cost = "{2}{R}",
        type = "Enchantment",
        text = "At the beginning of combat on your turn, you may have target creature you control get +2/+0 and gain haste until end of turn. If you do, sacrifice it at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(steps = listOf(pump(target("creature"), 2, 0, has(Keyword.Haste))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(doing(Effect.Sacrifice(target("creature"), by = Players.You))))))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2c, 611.2c; audit: "other" is other than the Zombies the sentence before names (as they were then), never other than the spell
    @Test
    fun inOketrasName() = card(
        name = "By Her Lantern",
        cost = "{1}{W}",
        type = "Instant",
        text = "Zombies you control get +2/+1 until end of turn. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Bind(Objects.Each(and(sub("Zombie"), you)), "group"),
            pump(Objects.Each(and(sub("Zombie"), you)), 2, 1),
            pump(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("group"))), creature, you)), 1, 1),
        ),
    )

    private val small = Objects.Each(and(creature, you, ObjectFilter.Power(Comparison.AtMost, n(2))))
    private val others = Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("group"))), creature, you))

    // CR 608.2c: the creatures are the ones with power 2 or less before they get +2/+2; only players do something in between
    @Test
    fun otherThanTheCreaturesNamedBeforeTheyGrew() = card(
        name = "Lift the Meek",
        cost = "{1}{W}",
        type = "Instant",
        text = "Creatures you control with power 2 or less get +2/+2 until end of turn. You gain 2 life. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Bind(small, "group"),
            pump(small, 2, 2),
            Step.Do(Effect.GainLife(Players.You, n(2))),
            pump(others, 1, 1),
        ),
    )

    // CR 608.2c: a condition on the second instruction doesn't change which creatures "other" leaves out
    @Test
    fun otherInsideAConditionIsOtherThanTheGroupToo() = card(
        name = "Lift the Meeker",
        cost = "{1}{W}",
        type = "Instant",
        text = "Creatures you control with power 2 or less get +2/+2 until end of turn. If you control an artifact, other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Bind(small, "group"),
            pump(small, 2, 2),
            Step.If(Condition.Exists(and(artifact, you), atLeast = 1), then = listOf(pump(others, 1, 1))),
        ),
    )

    // CR 611.2a, 613.4c, 702.9 (flying)
    @Test
    fun mightyLeap() = card(
        name = "Dune Vault",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains flying until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    // CR 509.1b, 115.1 (the power is judged as it targets and as it resolves, CR 608.2b)
    @Test
    fun pathmakerInitiate() = card(
        name = "Trailblazer Novice",
        cost = "{1}{R}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = "{T}: Target creature with power 2 or less can't be blocked this turn.",
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 608.2c, 608.2d, 122.1; audit: "it" is the target, never the spell
    @Test
    fun shedWeakness() = card(
        name = "Slough the Blight",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. You may remove a -1/-1 counter from it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2),
            Step.May(listOf(doing(Effect.RemoveCounters(target("creature"), m1m1, n(1)))), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 611.2a, 613.1f, 603.6c, 603.10a, 400.7: the card put into the graveyard returns
    @Test
    fun supernaturalStamina() = card(
        name = "Undying Vigor",
        cost = "{B}",
        type = "Instant",
        text = "Until end of turn, target creature gets +2/+0 and gains \"When this creature dies, return it to the battlefield tapped under its owner's control.\"",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), pt(2, 0), has(triggered(diesSelf,
                doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, tapped = true,
                    controller = Players.OwnerOf(Objects.EventObject(EventRole.After)))))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 603.6a, 611.2c, 702.20 (vigilance), 205.3h (Cartouche)
    @Test
    fun trialOfSolidarity() = card(
        name = "Ordeal of Unity",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, creatures you control get +2/+1 and gain vigilance until end of turn.
            When a Cartouche you control enters, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 2, 1, has(Keyword.Vigilance))),
        triggered(enters(and(sub("Cartouche"), you)), move(Objects.Self, Zone.Hand)),
    )

    // CR 502.3, 611.2, 115.6; audit: "their controller's" is each creature's own controller (the engine gives each its own duration, played in
    // AkhChunk10ApplyScenariosTest)
    @Test
    fun decisionParalysis() = card(
        name = "Stupor of the Ages",
        cost = "{3}{U}",
        type = "Instant",
        text = "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.",
    ) parsesTo abilities(
        spell(tapIt(target("creatures")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creatures"))))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 615.1, 615.3, 702.29a; audit: a recipient filter that names nothing is any recipient (all combat damage)
    @Test
    fun hazeOfPollen() = card(
        name = "Pollen Shroud",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))), null, Duration.EndOfTurn))),
        cycling("{3}"),
    )
}
