package arcanum.parser.sets.bng

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Comparison
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 09: Equipment, milling, regeneration, what attacking and blocking ask, costs by devotion, countering and damage. */
class BngChunk09EquipMillCombatDamageTest {
    private val equipped = Objects.AttachedTo(Objects.Self)
    private val oneCreature = listOf(slot("creature", creature))
    private fun devotionTo(vararg colors: Color): Value = Value.Devotion(colors.toList(), Players.You)
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))

    // CR 702.2a, 702.6a
    @Test
    fun severedGorgonVisage() = card(
        name = "Severed Gorgon Visage",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has deathtouch.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch), affects = equipped),
        equip("{2}"),
    )

    // CR 113.10, 701.26a: the creature has the ability, and its {T} taps the creature
    @Test
    fun lyreOfTheSiren() = card(
        name = "Lyre of the Siren",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has "{2}, {T}: Tap target creature."
            Equip {2}
        """,
    ) parsesTo abilities(
        static(has(activated(cost(mana("{2}"), tap), tapIt(target("creature")), targets = oneCreature)), affects = equipped),
        equip("{2}"),
    )

    // CR 700.4, 701.17a
    @Test
    fun oathbrokenWanderers() = card(
        name = "Oathbroken Wanderers",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "4/2",
        text = "When this creature dies, mill four cards.",
    ) parsesTo abilities(
        triggered(diesSelf, mill(4)),
    )

    // CR 700.5: below seven the creature type goes; CR 701.17a: "this creature" is the creature that has the granted ability
    @Test
    fun phaidraWeaverOfLies() = card(
        name = "Phaidra, Weaver of Lies",
        cost = "{3}{U}{B}",
        type = "Legendary Enchantment Creature — God",
        pt = "4/7",
        text = """
            Indestructible
            As long as your devotion to blue and black is less than seven, Phaidra isn't a creature.
            Creatures you control have "{T}: Target player mills X cards, where X is this creature's toughness."
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
            condition = Condition.Compare(devotionTo(Color.Blue, Color.Black), Comparison.Less, n(7))),
        static(has(activated(cost(tap), doing(Effect.Mill(Players.Target("player"), toughness(Objects.Self))), targets = listOf(targetPlayer))),
            affects = Objects.Each(creatureYouControl)),
    )

    // CR 701.21a: a sacrifice is always of one's own, so the cost doesn't say whose; CR 701.19a
    @Test
    fun devourerOfHope() = card(
        name = "Devourer of Hope",
        cost = "{5}{B}{B}",
        type = "Creature — Demon",
        pt = "6/4",
        text = """
            Flying
            {B}, Sacrifice another creature: Regenerate this creature.
            {2}{B}, Sacrifice two other creatures: Destroy target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{B}"), sacrificeA(and(another, creature))), regenerate(Objects.Self)),
        activated(cost(mana("{2}{B}"), CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = n(2)))), destroy(target("creature")),
            targets = oneCreature),
    )

    // CR 702.2b, 701.19a: "it" is the target
    @Test
    fun venomousMending() = card(
        name = "Venomous Mending",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target creature gains deathtouch until end of turn. Regenerate it. " +
            "(The next time that creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)",
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Deathtouch), regenerate(target("creature")), targets = oneCreature),
    )

    // CR 508.1h
    @Test
    fun risenTideSerpent() = card(
        name = "Risen-Tide Serpent",
        cost = "{4}{U}",
        type = "Creature — Serpent",
        pt = "4/4",
        text = "This creature can't attack unless you return an enchantment you control to its owner's hand. (This cost is paid as attackers are declared.)",
    ) parsesTo abilities(
        static(Mechanic.AttackCost(cost(CostPart.ReturnToHand(CostObjects.Choose(and(enchantment, you), count = n(1)))))),
    )

    // CR 702.3b, 303.4b (enchanted: an Aura attached)
    @Test
    fun columnOfBattle() = card(
        name = "Column of Battle",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "3/3",
        text = """
            Defender
            As long as this creature is enchanted, it can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        static(Mechanic.CanAttackDespiteDefender, condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Attached(attachments = sub("Aura")))),
    )

    // CR 506.5
    @Test
    fun steadfastPegasus() = card(
        name = "Steadfast Pegasus",
        cost = "{W}",
        type = "Creature — Pegasus",
        pt = "2/1",
        text = """
            Flying
            This creature can't attack or block alone.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantAttackAlone, Mechanic.CantBlockAlone),
    )

    // CR 509.1b
    @Test
    fun hornhideBrawler() = card(
        name = "Hornhide Brawler",
        cost = "{1}{B}",
        type = "Creature — Minotaur",
        pt = "2/2",
        text = "This creature can't block unless you control another Minotaur.",
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.Exists(and(another, sub("Minotaur"), you), atLeast = 1))),
    )

    // CR 601.2f, 700.5: {1} less for each
    @Test
    fun fenmistColossus() = card(
        name = "Fenmist Colossus",
        cost = "{6}{B}",
        type = "Creature — Giant",
        pt = "4/5",
        text = "This spell costs {X} less to cast, where X is your devotion to black. " +
            "(Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, devotionTo(Color.Black)))),
    )

    // CR 701.6a
    @Test
    fun annulTheLiving() = card(
        name = "Annul the Living",
        cost = "{U}{U}",
        type = "Instant",
        text = "Counter target creature or Aura spell.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(or(creature, sub("Aura")), spellFilter)))),
    )

    // CR 118.12a, 107.3c: X is counted as it resolves
    @Test
    fun tidemothersRebuke() = card(
        name = "Tidemother's Rebuke",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target spell unless its controller pays {X}, where X is your devotion to blue. " +
            "(Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)",
    ) parsesTo abilities(
        spell(
            Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = devotionTo(Color.Blue)))), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    // CR 120.3, 115.3: the first target deals the damage, another one takes it
    @Test
    fun fallOfTheMallet() = card(
        name = "Fall of the Mallet",
        cost = "{1}{R}",
        type = "Instant",
        text = "Target creature you control deals damage equal to its power to another target creature.",
    ) parsesTo abilities(
        spell(
            damage(power(target("creature")), toObjects(target("second creature")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl),
                TargetSlot("second creature", TargetKind.Objects(creature), min = n(1), max = n(1), distinctFrom = listOf("creature"))),
        ),
    )

    // CR 601.2c, 115.4: exactly two, each a different one
    @Test
    fun summitOfRage() = card(
        name = "Summit of Rage",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = "Summit of Rage deals 3 damage to each of two targets.",
    ) parsesTo abilities(
        spell(damage(3, toAny), targets = listOf(anyTarget.copy(min = n(2), max = n(2)))),
    )

    // CR 603.2, 608.2c: "that player" is the opponent dealt damage, "that much" the damage dealt to them
    @Test
    fun satyrSparkdancer() = card(
        name = "Satyr Sparkdancer",
        cost = "{1}{R}",
        type = "Enchantment Creature — Satyr",
        pt = "1/1",
        text = "Whenever an instant or sorcery spell you control deals damage to an opponent, " +
            "this creature deals that much damage to target creature that player controls.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(and(or(instant, sorcery), spellFilter, you), RecipientFilter(players = PlayerFilter.Opponent))),
            damage(Value.EventAmount, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 700.5, 120.3
    @Test
    fun harrowingTheSkies() = card(
        name = "Harrowing the Skies",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Harrowing the Skies deals damage to each creature with flying equal to your devotion to green. " +
            "(Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        spell(damage(devotionTo(Color.Green), toObjects(Objects.Each(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))))),
    )
}
