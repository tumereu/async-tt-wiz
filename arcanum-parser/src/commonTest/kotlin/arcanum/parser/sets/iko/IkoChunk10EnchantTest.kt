package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.Subtype
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 10: Auras (enchant), restricted mana, additional costs, pump spells and triggers. Invented names, the real cards' oracle text. */
class IkoChunk10EnchantTest {
    private val human = sub("Human")
    private fun additional(vararg parts: CostPart) = static(Mechanic.AdditionalCost(cost = arcanum.api.Cost(parts.toList())))
    private val x: Value = Value.Announced("X")

    // CR 702.36 (flash), 303.4 (enchant), 502.3 (doesn't untap)
    @Test
    fun captureSphere() = card(
        name = "Binding Orb", cost = "{3}{U}", type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(Keyword.Flash, enchant(creature), triggered(entersSelf, tapIt(enchanted)), static(Mechanic.DoesntUntap, affects = enchanted))

    // CR 613.4c (+20/+20)
    @Test
    fun colossification() = card(
        name = "Titanic Growth Aura", cost = "{5}{G}{G}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature gets +20/+20.
        """,
    ) parsesTo abilities(enchant(creature), triggered(entersSelf, tapIt(enchanted)), static(pt(20, 20), affects = enchanted))

    // CR 613.4c
    @Test
    fun deadWeight() = card(
        name = "Heavy Burden", cost = "{B}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -2/-2.
        """,
    ) parsesTo abilities(enchant(creature), static(pt(-2, -2), affects = enchanted))

    // CR 613.4c, 613.1f (loses all abilities)
    @Test
    fun mysticSubdual() = card(
        name = "Mystic Quelling", cost = "{1}{U}", type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets -2/-0 and loses all abilities. (Mutating onto the creature won't give it new abilities. It can gain abilities in other ways.)
        """,
    ) parsesTo abilities(Keyword.Flash, enchant(creature), static(pt(-2, 0), Mechanic.LoseAbilities(), affects = enchanted))

    // CR 508.1c, 509.1b
    @Test
    fun pacifism() = card(
        name = "Quiet Oath", cost = "{1}{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(enchant(creature), static(Mechanic.CantAttack(), Mechanic.CantBlock(arcanum.api.ObjectFilter.Any), affects = enchanted))

    // CR 510.1c (damage assigned by toughness), 702.20 (vigilance); the second static is on the enchanted creature, not the Aura (audit incorrect: real misread)
    @Test
    fun solidFooting() = card(
        name = "Steady Stance", cost = "{W}", type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets +1/+1.
            As long as enchanted creature has vigilance, it assigns combat damage equal to its toughness rather than its power.
        """,
    ) parsesTo abilities(
        Keyword.Flash, enchant(creature),
        static(pt(1, 1), affects = enchanted),
        static(Mechanic.AssignsDamageByToughness, affects = enchanted, condition = Condition.ObjectMatches(enchanted, kw(Keyword.Vigilance.kind))),
    )

    // CR 605.1a, 602.5b (activation restriction)
    @Test
    fun bondersEnclave() = card(
        name = "Brawn Hall", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {3}, {T}: Draw a card. Activate only if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        tapForColorless,
        Ability.Activated(cost(mana("{3}"), tap), Instructions(steps = listOf(draw(1))),
            anyTime.copy(condition = Condition.Exists(and(creature, power(arcanum.api.Comparison.AtLeast, 4), you), atLeast = 1))),
    )

    // CR 106.6 (spending restrictions)
    @Test
    fun humbleNaturalist() = card(
        name = "Modest Gardener", cost = "{1}{G}", type = "Creature — Human Druid", pt = "1/3",
        text = "{T}: Add one mana of any color. Spend this mana only to cast a creature spell.",
    ) parsesTo abilities(
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(amount = n(1)), restriction = and(spellFilter, creature)), Players.You))),
    )

    // CR 601.2b, 601.2f
    @Test
    fun catharticReunion() = card(
        name = "Frantic Rummage", cost = "{1}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard two cards.
            Draw three cards.
        """,
    ) parsesTo abilities(additional(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))), spell(draw(3)))

    // CR 601.2b, 107.3a (X is the number of cards discarded as the additional cost); audit incorrect: cost span covered only "X cards"
    @Test
    fun channeledForce() = card(
        name = "Forceful Channel", cost = "{2}{U}{R}", type = "Instant",
        text = """
            As an additional cost to cast this spell, discard X cards.
            Target player draws X cards. Forceful Channel deals X damage to up to one target creature or planeswalker.
        """,
    ) parsesTo abilities(
        additional(CostPart.Discard(CostObjects.Choose(cardFilter, count = x))),
        spell(Step.Do(Effect.Draw(Players.Target("player"), x)), damage(x, toObjects(target("permanent"))),
            targets = listOf(targetPlayer, slot("permanent", or(creature, arcanum.api.ObjectFilter.Type(CardType.Planeswalker)), min = 0)), announced = listOf("X")),
    )

    // CR 700.2d (one or both), 115.1
    @Test
    fun fightAsOne() = card(
        name = "Twin Resolve", cost = "{W}", type = "Instant",
        text = """
            Choose one or both —
            • Target Human creature you control gets +1/+1 and gains indestructible until end of turn.
            • Target non-Human creature you control gets +1/+1 and gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), 1, 1, has(Keyword.Indestructible)), targets = listOf(slot("creature", and(human, creature, you)))),
            mode(pump(target("creature"), 1, 1, has(Keyword.Indestructible)), targets = listOf(slot("creature", and(not(human), creature, you)))),
            min = 1, max = 2))),
    )

    // CR 122.1b (a trample counter gives trample), 611.2a
    @Test
    fun fullyGrown() = card(
        name = "Grown Large", cost = "{2}{G}", type = "Instant",
        text = "Target creature gets +3/+3 until end of turn. Put a trample counter on it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3), counters(target("creature"), 1, CounterKind.Keyword(Keyword.Trample)), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2a, 115.1
    @Test
    fun patagiaTiger() = card(
        name = "Cliffside Tiger", cost = "{4}{W}", type = "Creature — Cat", pt = "3/4",
        text = """
            Flying
            When this creature enters, target Human you control gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(Keyword.Flying, triggered(entersSelf, pump(target("Human"), 2, 2), targets = listOf(slot("Human", and(human, you)))))

    // CR 508.1m, 611.2a
    @Test
    fun perimeterSergeant() = card(
        name = "Border Sergeant", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "3/2",
        text = "Whenever this creature attacks, other Humans you control get +1/+0 until end of turn.",
    ) parsesTo abilities(triggered(attacksSelf, pump(Objects.Each(and(another, human, you)), 1, 0)))

    // CR 702.29 (cycling), 611.2a
    @Test
    fun pricklyMarmoset() = card(
        name = "Spiny Monkey", cost = "{2}{R}", type = "Creature — Monkey", pt = "2/3",
        text = """
            First strike
            Whenever you cycle a card, this creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(Keyword.FirstStrike, triggered(on(arcanum.api.EventPattern.Cycle(arcanum.api.ObjectFilter.Any, arcanum.api.PlayerFilter.You)), pump(Objects.Self, 2, 0)))

    // CR 205.1b (becomes a creature in addition to its types), 613.1d, 611.2a, 702.29
    @Test
    fun reptilianReflection() = card(
        name = "Saurian Mirage", cost = "{2}{R}", type = "Enchantment",
        text = "Whenever you cycle a card, you may have this enchantment become a 5/4 Dinosaur creature with trample and haste in addition to its other types until end of turn.",
    ) parsesTo abilities(
        triggered(on(arcanum.api.EventPattern.Cycle(arcanum.api.ObjectFilter.Any, arcanum.api.PlayerFilter.You)),
            Step.May(listOf(doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dinosaur")))),
                Mechanic.SetPowerToughness(n(5), n(4)),
                Mechanic.GainAbilities(listOf(Keyword.Trample, Keyword.Haste))),
                Affected.Objects(Objects.Self), Duration.EndOfTurn))), player = Players.You)),
    )

    // CR 122.1b (a flying counter gives reach), 701.26 (untap)
    @Test
    fun spontaneousFlight() = card(
        name = "Sudden Lift", cost = "{2}{W}", type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. Put a flying counter on it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), counters(target("creature"), 1, CounterKind.Keyword(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun suddenSpinnerets() = card(
        name = "Swift Webbing", cost = "{G}", type = "Instant",
        text = "Target creature gets +1/+3 until end of turn. Put a reach counter on it. Untap it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 3), counters(target("creature"), 1, CounterKind.Keyword(Keyword.Reach)), untapIt(target("creature")),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.140 (mutate), 603.2
    @Test
    fun zagothMamba() = card(
        name = "Fen Adder", cost = "{B}", type = "Creature — Nightmare Snake", pt = "1/1",
        text = "Whenever this creature mutates, target creature an opponent controls gets -2/-2 until end of turn.",
    ) parsesTo abilities(triggered(wheneverThisMutates, pump(target("creature"), -2, -2), targets = listOf(slot("creature", creatureOpponentControls))))
}
