package arcanum.parser.sets.ala

import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 01: devour and what counts the creatures devoured, Auras, regeneration. */
class AlaChunk01DevourEnchantRegenerateTest {
    /** "each creature it devoured" (CR 702.82b): what its devour ability sacrificed, kept by the permanent. */
    private val devoured: Value = Value.Count(Objects.Remembered("devoured"))

    // ---- Devour

    // CR 702.82b
    @Test
    fun bogmulchGlutton() = card(
        name = "Bogmulch Glutton",
        cost = "{4}{G}",
        type = "Creature — Elemental",
        pt = "3/3",
        text = """
            Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)
            When this creature enters, draw a card for each creature it devoured.
        """,
    ) parsesTo abilities(
        Keyword.Devour(1),
        triggered(entersSelf, draw(devoured)),
    )

    // CR 702.82b, 701.9b
    @Test
    fun cinderGourmand() = card(
        name = "Cinder Gourmand",
        cost = "{5}{B}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = """
            Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)
            When this creature enters, target player discards a card for each creature it devoured.
        """,
    ) parsesTo abilities(
        Keyword.Devour(2),
        triggered(entersSelf, doing(Effect.Discard(Players.Target("player"), devoured, ObjectFilter.Any)), targets = listOf(targetPlayer)),
    )

    // CR 702.82a, 608.2f
    @Test
    fun pyreGulletHellion() = card(
        name = "Pyre Gullet Hellion",
        cost = "{3}{R}{R}",
        type = "Creature — Hellion",
        pt = "3/3",
        text = """
            Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)
            When this creature enters, it deals 3 damage to each creature.
        """,
    ) parsesTo abilities(
        Keyword.Devour(1),
        triggered(entersSelf, damage(3, toObjects(Objects.Each(creature)))),
    )

    // CR 702.82a, 122.1
    @Test
    fun sporemawPatriarch() = card(
        name = "Sporemaw Patriarch",
        cost = "{3}{G}{G}",
        type = "Creature — Fungus",
        pt = "4/4",
        text = """
            Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)
            At the beginning of your upkeep, create a 1/1 green Saproling creature token for each +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Devour(2),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            create(saproling, count = Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single))),
    )

    // CR 702.82a
    @Test
    fun mawWingDragon() = card(
        name = "Maw-Wing Dragon",
        cost = "{3}{R}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying, haste
            Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Haste, Keyword.Devour(2))

    // CR 702.82a, 702.19b
    @Test
    fun scaletoothRavager() = card(
        name = "Scaletooth Ravager",
        cost = "{3}{R}",
        type = "Creature — Lizard Warrior",
        pt = "2/2",
        text = """
            Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)
            {G}: This creature gains trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Devour(2),
        activated(manaCost("{G}"), gains(Objects.Self, Keyword.Trample)),
    )

    // CR 702.82a
    @Test
    fun scaletoothElder() = card(
        name = "Scaletooth Elder",
        cost = "{2}{R}",
        type = "Creature — Lizard Warrior",
        pt = "1/1",
        text = "Devour 3 (As this creature enters, you may sacrifice any number of creatures. It enters with three times that many +1/+1 counters on it.)",
    ) parsesTo abilities(Keyword.Devour(3))

    // ---- Auras

    // CR 603.10a, 608.2h: the dead creature's last controller, its toughness as it last was
    @Test
    fun gravewaspCurse() = card(
        name = "Gravewasp Curse",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When enchanted creature dies, that creature's controller loses life equal to its toughness.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(dies(ObjectFilter.Is(enchanted)), doing(Effect.LoseLife(Players.ControllerOf(Objects.EventObject(EventRole.Before)),
            toughness(Objects.EventObject(EventRole.Before))))),
    )

    // CR 608.2h: after a target, "that creature" and "its" are the target
    @Test
    fun graveTithe() = card(
        name = "Grave Tithe of Husks",
        cost = "{3}{B}",
        type = "Instant",
        text = "Destroy target creature. That creature's controller loses life equal to its power.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), doing(Effect.LoseLife(Players.ControllerOf(target("creature")), power(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 305.7: the three types replace the land's own
    @Test
    fun threefoldMeadow() = card(
        name = "Threefold Meadow",
        cost = "{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land is a Mountain, Forest, and Plains.
        """,
    ) parsesTo abilities(
        enchant(land),
        static(Mechanic.SetTypes(addSubtypes = listOf("Mountain", "Forest", "Plains").map { SubtypeRef.Literal(Subtype(it)) }, replaceSubtypes = true),
            affects = enchanted),
    )

    // CR 502.3
    @Test
    fun slumberShroud() = card(
        name = "Slumber Shroud",
        cost = "{4}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact or creature
            Enchanted permanent doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(or(artifact, creature)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 613.4c, 702.7b
    @Test
    fun stormtalonGift() = card(
        name = "Stormtalon Gift",
        cost = "{2}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+0 and has first strike. (It deals combat damage before creatures without first strike.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 0), has(Keyword.FirstStrike), affects = enchanted),
    )

    // ---- Regeneration

    // CR 603.7a-b, 608.2c, 615.1a: a creature this damage was really dealt to, this turn
    @Test
    fun bareTheBones() = card(
        name = "Bare the Bones",
        cost = "{4}{R}",
        type = "Instant",
        text = "Bare the Bones deals 3 damage to target creature. When a creature dealt damage this way dies this turn, create a 1/1 black Skeleton creature token " +
            "with \"{B}: Regenerate this token.\"",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.DealDamage(Recipients(objects = target("creature")), n(3), Objects.Self, postBind = "damaged")),
            doing(Effect.CreateDelayedTrigger(
                trigger = dies(and(ObjectFilter.Is(Objects.Bound("damaged")), creature)),
                instructions = Instructions(steps = listOf(create(creatureToken("Skeleton", listOf(Color.Black), 1, 1,
                    abilities = listOf(activated(manaCost("{B}"), regenerate(Objects.Self))))))),
                duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.19a
    @Test
    fun brassMender() = card(
        name = "Brass Mender",
        cost = "{1}{W}",
        type = "Artifact Creature — Human Artificer",
        pt = "1/2",
        text = "{W}, {T}: Regenerate target artifact.",
    ) parsesTo abilities(
        activated(cost(mana("{W}"), tap), regenerate(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )

    // CR 701.19a, 701.21a: any creature, itself too
    @Test
    fun bonewingShrike() = card(
        name = "Bonewing Shrike",
        cost = "{4}{B}",
        type = "Creature — Bird Skeleton",
        pt = "3/2",
        text = """
            Flying
            {B}, Sacrifice a creature: Regenerate this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{B}"), sacrificeA(creature)), regenerate(Objects.Self)),
    )

    // CR 701.19a, 701.9a
    @Test
    fun ashscaleSkeleton() = card(
        name = "Ashscale Skeleton",
        cost = "{3}{R}",
        type = "Creature — Lizard Skeleton",
        pt = "2/1",
        text = "{1}{B}, Discard a card: Regenerate this creature.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), discardACard), regenerate(Objects.Self)),
    )
}
