package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 03: the set's Auras (CR 303.4, 702.5). The tax on a creature's activated abilities is [arcanum.parser.sets.m15.M15Chunk02EnchantTest]'s. */
class JouChunk03EnchantTest {
    private val isEnchantment = Condition.ObjectMatches(enchanted, enchantment)

    /** "Whenever enchanted creature deals combat damage to a player, you may sacrifice this Aura. If you do, destroy target [kind]." */
    private fun sacrificedToDestroy(kind: String, filter: ObjectFilter) = triggered(
        on(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(players = PlayerFilter.Any), combat = true)),
        Step.Pay(cost(sacrificeSelf), payer = Players.You, bind = "paid"),
        ifThen(Condition.Did("paid"), destroy(target(kind))),
        targets = listOf(slot(kind, filter)),
    )

    // CR 611.3a, 615.1, 702.4: both are checked all the time, one of them applies; all its damage is prevented, combat or not, to creatures and players
    @Test
    fun panoplyOfTheStarlit() = card(
        name = "Panoply of the Starlit",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has double strike as long as it's an enchantment. Otherwise, prevent all damage that would be dealt by enchanted creature. (A creature with double strike deals both first-strike and regular combat damage.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.DoubleStrike), affects = enchanted, condition = isEnchantment),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any))),
            condition = Condition.Not(isEnchantment)),
    )

    // CR 605.1b, 106.1: a triggered mana ability; a color for each of the two mana, chosen by the land's controller, who gets them
    @Test
    fun bazaarRevelry() = card(
        name = "Bazaar Revelry",
        cost = "{3}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Whenever enchanted land is tapped for mana, its controller adds an additional two mana in any combination of colors.
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2), combination = true)), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // CR 613.4c, 702.2
    @Test
    fun gazeStrickenMark() = card(
        name = "Gaze-Stricken Mark",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+3 and has deathtouch. (Any amount of damage it deals to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 3), has(Keyword.Deathtouch), affects = enchanted),
    )

    // CR 613.4c, 509.1b
    @Test
    fun tossedIntoGloom() = card(
        name = "Tossed into Gloom",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -2/-0 and can't block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-2, 0), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 303.4a, 510.2, 603.3d, 118.12: the artifact is targeted as it triggers, the Aura sacrificed as it resolves
    @Test
    fun willOfTheFlamecaller() = card(
        name = "Will of the Flamecaller",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            Enchanted creature gets +1/+1.
            Whenever enchanted creature deals combat damage to a player, you may sacrifice this Aura. If you do, destroy target artifact.
        """,
    ) parsesTo abilities(
        enchant(creatureYouControl),
        static(pt(1, 1), affects = enchanted),
        sacrificedToDestroy("artifact", artifact),
    )

    // CR 603.6a, 120.3, 613.4c: the Aura is the source of the damage
    @Test
    fun levinboltTiara() = card(
        name = "Levinbolt Tiara",
        cost = "{5}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, it deals 2 damage to any target.
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, damage(2, toAny), targets = listOf(anyTarget)),
        static(pt(2, 2), affects = enchanted),
    )

    // CR 303.4a, 118.12
    @Test
    fun doomedStubbornness() = card(
        name = "Doomed Stubbornness",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            Enchanted creature gets +1/+1.
            Whenever enchanted creature deals combat damage to a player, you may sacrifice this Aura. If you do, destroy target enchantment.
        """,
    ) parsesTo abilities(
        enchant(creatureYouControl),
        static(pt(1, 1), affects = enchanted),
        sacrificedToDestroy("enchantment", enchantment),
    )

    // CR 611.3a, 613.4c
    @Test
    fun starlitInfusion() = card(
        name = "Starlit Infusion",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 as long as it's an enchantment. Otherwise, it gets -2/-2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), affects = enchanted, condition = isEnchantment),
        static(pt(-2, -2), affects = enchanted, condition = Condition.Not(isEnchantment)),
    )

    // CR 613.4c, 107.1b
    @Test
    fun rootedToTheSoil() = card(
        name = "Rooted to the Soil",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -6/-0.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-6, 0), affects = enchanted),
    )
}
