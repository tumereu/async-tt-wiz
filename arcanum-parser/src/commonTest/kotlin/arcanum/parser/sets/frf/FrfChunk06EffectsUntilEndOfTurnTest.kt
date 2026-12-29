package arcanum.parser.sets.frf

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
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
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 06: Dragons whose attacks do something, creatures strengthened, weakened or protected for a turn, a creature that becomes more step by step,
 * and a creature taken for a turn if you pay. */
class FrfChunk06EffectsUntilEndOfTurnTest {
    /** The creature that attacked. */
    private val attacker = Objects.EventObject(EventRole.Object)
    private val aDragonYouControlAttacks = on(EventPattern.Attack(and(sub("Dragon"), you)))

    // CR 508.3a: each Dragon you control that attacks, itself too; CR 702.4a
    @Test
    fun ashkarraWorldRender() = card(
        name = "Ashkarra, World Render",
        cost = "{5}{R}{G}",
        type = "Legendary Creature — Dragon",
        pt = "6/4",
        text = """
            Flying, trample
            Whenever a Dragon you control attacks, it gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(aDragonYouControlAttacks, gains(attacker, Keyword.DoubleStrike)),
    )

    // CR 508.5: the player that Dragon attacks; CR 611.2c: the creatures that player controls as it resolves
    @Test
    fun velumgarTheDriftingDeath() = card(
        name = "Velumgar, the Drifting Death",
        cost = "{4}{U}{B}",
        type = "Legendary Creature — Dragon",
        pt = "3/7",
        text = """
            Flying, hexproof
            Whenever a Dragon you control attacks, creatures defending player controls get -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Hexproof,
        triggered(aDragonYouControlAttacks,
            pump(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(attacker))))), -1, -1)),
    )

    // CR 602.1, 115.1c, 509.1b
    @Test
    fun burstPastTheLine() = card(
        name = "Burst Past the Line",
        cost = "{1}{R}",
        type = "Enchantment",
        text = "{R}: Target creature with power 2 or less gains haste until end of turn and can't be blocked this turn.",
    ) parsesTo abilities(
        activated(manaCost("{R}"), untilEndOfTurn(target("creature"), has(Keyword.Haste), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 603.6a, 613.4c
    @Test
    fun orcDeadeye() = card(
        name = "Orc Deadeye",
        cost = "{3}{B}",
        type = "Creature — Orc Archer",
        pt = "4/2",
        text = "Whenever another creature you control enters, target creature an opponent controls gets -1/-1 until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(another, creature, you)), pump(target("creature"), -1, -1), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 700.2a; 508.1k (attacking or not); "it" is the target
    @Test
    fun mercilessInstincts() = card(
        name = "Merciless Instincts",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Target nonattacking creature gains reach and deathtouch until end of turn. Untap it.
            • Target attacking creature gets +2/+2 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(gains(target("creature"), Keyword.Reach, Keyword.Deathtouch), untapIt(target("creature")),
                targets = listOf(slot("creature", and(not(attacking), creature)))),
            mode(pump(target("creature"), 2, 2, has(Keyword.Trample)),
                targets = listOf(slot("creature", and(attacking, creature)))),
        ))),
    )

    // CR 608.2d, 118.12: not a target, chosen as it resolves, and only a creature really returned makes this one indestructible
    @Test
    fun frostfangSabertooth() = card(
        name = "Frostfang Sabertooth",
        cost = "{2}{G}{G}",
        type = "Creature — Cat",
        pt = "4/3",
        text = "{1}{G}: You may return another creature you control to its owner's hand. If you do, this creature gains indestructible until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}{G}"),
            Step.Pay(cost(CostPart.ReturnToHand(CostObjects.Choose(and(another, creature, you), count = n(1)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), gains(Objects.Self, Keyword.Indestructible))),
    )

    // CR 700.2a, 702.12b, 701.8a
    @Test
    fun gallantStance() = card(
        name = "Gallant Stance",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
            • Destroy target creature with toughness 4 or greater.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creature))),
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(4)))))),
        ))),
    )

    // CR 611.2c: the creatures you control as it resolves; the same ones untap
    @Test
    fun battleFlare() = card(
        name = "Battle Flare",
        cost = "{2}{R}{W}",
        type = "Instant",
        text = "Creatures you control get +2/+1 until end of turn. Untap those creatures.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 2, 1), untapIt(Objects.Each(creatureYouControl))),
    )

    // CR 205.1a (the new creature types replace the old ones), 613.4b, 611.2a (no duration: it lasts), 608.2c (the "if" is asked as it resolves)
    @Test
    fun wardenOfTheEldestTree() = card(
        name = "Warden of the Eldest Tree",
        cost = "{G}",
        type = "Creature — Human",
        pt = "1/1",
        text = """
            {1}{W/B}: This creature becomes a Human Warrior with base power and toughness 3/3.
            {2}{W/B}{W/B}: If this creature is a Warrior, it becomes a Human Spirit Warrior with trample and lifelink.
            {3}{W/B}{W/B}{W/B}: If this creature is a Spirit, put five +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        activated(manaCost("{1}{W/B}"), becomes(listOf("Human", "Warrior"), Mechanic.SetPowerToughness(n(3), n(3)))),
        activated(manaCost("{2}{W/B}{W/B}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Warrior")),
            becomes(listOf("Human", "Spirit", "Warrior"), has(Keyword.Trample, Keyword.Lifelink)))),
        activated(manaCost("{3}{W/B}{W/B}{W/B}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Spirit")), counters(Objects.Self, 5))),
    )

    private fun becomes(subtypes: List<String>, also: Mechanic): Step = doing(Effect.ApplyMechanics(
        listOf(Mechanic.SetTypes(addSubtypes = subtypes.map { SubtypeRef.Literal(Subtype(it)) }, replaceSubtypes = true), also),
        Affected.Objects(Objects.Self), Duration.Indefinitely))

    // CR 118.12, 603.5: Audit (unsure) on whether the payment is optional: a false alarm, `Step.Pay` asks unless it is `mandatory`
    // (played in FrfChunk06EffectsUntilEndOfTurnScenariosTest); CR 613.1b, 702.10
    @Test
    fun yevkaDragonclaw() = card(
        name = "Yevka Dragonclaw",
        cost = "{2}{G}",
        type = "Legendary Creature — Human Warrior",
        pt = "4/2",
        text = """
            Trample
            At the beginning of combat on your turn, you may pay {1}{U/R}{U/R}. If you do, gain control of target creature an opponent controls with power less than Yevka Dragonclaw's power until end of turn, untap that creature, and it gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(
            beginningOfCombatOnYourTurn,
            Step.Pay(manaCost("{1}{U/R}{U/R}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
                untapIt(target("creature")),
                gains(target("creature"), Keyword.Haste)),
            targets = listOf(slot("creature", and(creature, opponents, ObjectFilter.Power(Comparison.Less, power(Objects.Self))))),
        ),
    )
}
