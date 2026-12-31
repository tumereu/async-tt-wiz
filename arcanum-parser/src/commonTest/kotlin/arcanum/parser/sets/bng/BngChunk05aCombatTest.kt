package arcanum.parser.sets.bng

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 05a: keywords opponents' creatures can't have, and what combat allows (CR 113.11, 509.1b, 509.4). */
class BngChunk05aCombatTest {
    private val attackingSelf = Condition.ObjectMatches(Objects.Self, attacking)

    /** The two abilities of "Creatures you control have [keyword]." and "Creatures your opponents control lose [keyword] and can't have or gain [keyword]." */
    private fun paragon(keyword: Keyword, vararg denied: KeywordKind): List<Ability> = abilities(
        static(has(keyword), affects = Objects.Each(creatureYouControl)),
        static(*denied.map { Mechanic.CantHaveAbility(it) }.toTypedArray(), affects = Objects.Each(creatureOpponentControls)),
    )

    // CR 113.11, 702.19c (trample over planeswalkers is trample too)
    @Test
    fun paragonOfFury() = card(
        name = "Paragon of Fury",
        cost = "{1}{R}{R}",
        type = "Enchantment Creature — Human Warrior",
        pt = "3/2",
        text = """
            Creatures you control have trample.
            Creatures your opponents control lose trample and can't have or gain trample.
        """,
    ) parsesTo paragon(Keyword.Trample, Keyword.Trample, Keyword.TrampleOverPlaneswalkers)

    // CR 113.11, 702.7b (first strike only: double strike stays)
    @Test
    fun paragonOfValiance() = card(
        name = "Paragon of Valiance",
        cost = "{1}{W}{W}",
        type = "Enchantment Creature — Human Soldier",
        pt = "2/2",
        text = """
            Creatures you control have first strike.
            Creatures your opponents control lose first strike and can't have or gain first strike.
        """,
    ) parsesTo paragon(Keyword.FirstStrike, Keyword.FirstStrike)

    // CR 113.11, 702.11e
    @Test
    fun paragonOfThickHides() = card(
        name = "Paragon of Thick Hides",
        cost = "{6}{G}{G}",
        type = "Enchantment Creature — Boar",
        pt = "6/5",
        text = """
            Creatures you control have hexproof.
            Creatures your opponents control lose hexproof and can't have or gain hexproof.
        """,
    ) parsesTo paragon(Keyword.Hexproof, Keyword.Hexproof)

    // CR 113.11
    @Test
    fun paragonOfLastBreaths() = card(
        name = "Paragon of Last Breaths",
        cost = "{4}{B}{B}",
        type = "Enchantment Creature — Gorgon",
        pt = "2/3",
        text = """
            Creatures you control have deathtouch.
            Creatures your opponents control lose deathtouch and can't have or gain deathtouch.
        """,
    ) parsesTo paragon(Keyword.Deathtouch, Keyword.Deathtouch)

    // CR 113.11
    @Test
    fun paragonOfOpenSkies() = card(
        name = "Paragon of Open Skies",
        cost = "{4}{U}{U}",
        type = "Enchantment Creature — Human Wizard",
        pt = "3/2",
        text = """
            Creatures you control have flying.
            Creatures your opponents control lose flying and can't have or gain flying.
        """,
    ) parsesTo paragon(Keyword.Flying, Keyword.Flying)

    // CR 611.3a (hexproof while the condition holds), 509.1b
    @Test
    fun thalgrathTheUnmoored() = card(
        name = "Thalgrath the Unmoored",
        cost = "{5}{U}{U}",
        type = "Legendary Creature — Kraken",
        pt = "8/8",
        text = """
            Thalgrath the Unmoored has hexproof unless it's attacking or blocking.
            Thalgrath the Unmoored can't be blocked unless all creatures defending player controls block it. (If any creature that player controls doesn't block this creature, it can't be blocked.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Hexproof), condition = Condition.Not(Condition.ObjectMatches(Objects.Self,
            or(ObjectFilter.HasStatus(Status.Attacking), ObjectFilter.HasStatus(Status.Blocking))))),
        static(Mechanic.BlockedOnlyByAllCreatures),
    )

    // CR 509.1b, 511.2 (until the combat phase ends), 602.5b
    @Test
    fun slagWingedTyrant() = card(
        name = "Slag-Winged Tyrant",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/4",
        text = """
            Flying
            {1}{R}: This creature deals 1 damage to target creature. That creature can't block this combat. Activate only if this creature is attacking.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{R}")),
            damage(1, toObjects(target("creature"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(target("creature")), Duration.EndOfCombat)),
            targets = listOf(slot("creature", creature)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = attackingSelf)),
    )

    // CR 508.4 (attacking, not tapped), 509.3b (once for each creature blocked), 509.4 (blocking that creature)
    @Test
    fun kaveshPrideOfTheDunes() {
        val cub = creatureToken("Cat Soldier", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Vigilance))
        card(
            name = "Kavesh, Pride of the Dunes",
            cost = "{1}{W}{W}",
            type = "Legendary Creature — Cat Soldier",
            pt = "3/4",
            text = """
                Vigilance
                Whenever Kavesh attacks, create a 1/1 white Cat Soldier creature token with vigilance that's attacking.
                Whenever Kavesh blocks a creature, create a 1/1 white Cat Soldier creature token with vigilance that's blocking that creature.
            """,
        ) parsesTo abilities(
            Keyword.Vigilance,
            triggered(attacksSelf, doing(Effect.CreateToken(cub, n(1), Players.You, attacking = AttackTarget.Chosen))),
            triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true)),
                doing(Effect.CreateToken(cub, n(1), Players.You, blocking = Objects.EventObject(EventRole.OtherCombatant)))),
        )
    }

    // CR 509.1b, 305.6 (any land with the subtype Island)
    @Test
    fun krakenOfTheNarrows() = card(
        name = "Kraken of the Narrows",
        cost = "{5}{U}{U}",
        type = "Creature — Kraken",
        pt = "6/6",
        text = "Creatures with power less than the number of Islands you control can't block this creature.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.Power(Comparison.Less, count(and(sub("Island"), you)))))),
    )

    // CR 400.3 (each to its owner's library), 701.24a, 509.1c
    @Test
    fun undertowElemental() = card(
        name = "Undertow Elemental",
        cost = "{U}",
        type = "Creature — Elemental",
        pt = "0/1",
        text = """
            {U}: Put this creature and each creature blocking or blocked by it on top of their owners' libraries, then those players shuffle.
            {3}{U}{U}: Target creature blocks this creature this turn if able.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{U}")),
            Step.Bind(Objects.Union(listOf(Objects.Self, Objects.Each(and(creature, or(ObjectFilter.Blocking(Objects.Self), ObjectFilter.BlockedBy(Objects.Self)))))), "put"),
            doing(Effect.Move(Objects.Bound("put"), Destination(Zone.Library))),
            doing(Effect.Shuffle(Players.OwnerOf(Objects.Bound("put"))))),
        activated(cost(mana("{3}{U}{U}")),
            untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Is(Objects.Self))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.16a
    @Test
    fun veilOfDeepWater() = card(
        name = "Veil of Deep Water",
        cost = "{1}{U}",
        type = "Instant",
        text = "Target creature you control gains protection from creatures your opponents control until end of turn. Untap it.",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.Protection(creatureOpponentControls)),
            untapIt(target("creature")),
            targets = listOf(slot("creature", creatureYouControl))),
    )
}
