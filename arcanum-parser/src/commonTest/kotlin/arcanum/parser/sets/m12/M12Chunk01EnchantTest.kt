package arcanum.parser.sets.m12

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 01: the Auras (enchant, CR 303.4, 702.5). Angelic Destiny, Dark Favor, Divine Favor, Goblin War Paint, Pacifism and Trollhide
 * are tested with the sets that share them (FDN, M13, M14, BFZ).
 */
class M12Chunk01EnchantTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    // CR 603.4; 513.1: "the end step" is every player's; the enchanted creature's power is tested, but it is this Aura that is destroyed
    @Test
    fun snareOfTheLurker() = aura("Snare of the Lurker", "{2}{G}", """
        Enchant creature
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
        At the beginning of the end step, if enchanted creature's power is 4 or greater, destroy this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), destroy(Objects.Self),
            interveningIf = Condition.ObjectMatches(enchanted, power(Comparison.AtLeast, 4))),
    )

    // CR 702.5a (one list of what it can enchant), 603.2e; "it" is the permanent that became tapped
    @Test
    fun vergeOfRuin() = aura("Verge of Ruin", "{2}{B}{B}", """
        Enchant creature or land
        When enchanted permanent becomes tapped, destroy it.
    """) parsesTo abilities(
        enchant(or(creature, land)),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted))), destroy(Objects.EventObject(EventRole.Object))),
    )

    // CR 303.4e, 602.2: the Aura's own activated ability, not one the creature has
    @Test
    fun cinderBreath() = aura("Cinderlung Gift", "{R}", """
        Enchant creature
        {R}: Enchanted creature gets +1/+0 until end of turn.
    """) parsesTo abilities(
        enchant(creature),
        activated(cost(mana("{R}")), pump(enchanted, 1, 0)),
    )

    // CR 613.1f, 702.9a
    @Test
    fun borrowedWings() = aura("Lofting Breeze Mark", "{U}", """
        Enchant creature
        Enchanted creature has flying.
    """) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Flying), affects = enchanted),
    )

    // CR 115.1, 603.2e: the creature becomes the target, whoever controls the spell or ability; it is this Aura that is destroyed
    @Test
    fun glacialCell() = aura("Glacial Cell", "{1}{U}", """
        Enchant creature
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
        When enchanted creature becomes the target of a spell or ability, destroy this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(enchanted), by = ObjectFilter.Any)), destroy(Objects.Self)),
    )

    // CR 613.1f, 702.15b
    @Test
    fun mendingBond() = aura("Mending Bond Mark", "{W}", """
        Enchant creature
        Enchanted creature has lifelink. (Damage dealt by the creature also causes its controller to gain that much life.)
    """) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Lifelink), affects = enchanted),
    )

    // CR 509.1c: a requirement on every creature, whoever controls it
    @Test
    fun beguilingScent() = aura("Beguiling Scent", "{1}{G}{G}", """
        Enchant creature
        All creatures able to block enchanted creature do so.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.MustBlock(ObjectFilter.Is(enchanted)), affects = Objects.Each(creature)),
    )

    // CR 613.1b, 109.5: "you" is the Aura's controller
    @Test
    fun dominatingWhisper() = aura("Dominating Whisper", "{3}{U}{U}", """
        Enchant creature
        You control enchanted creature.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
    )

    // CR 613.4c, 702.16a
    @Test
    fun soulguardMantle() = aura("Soulguard Mantle", "{1}{W}", """
        Enchant creature
        Enchanted creature gets +1/+1 and has protection from creatures.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Protection(creature)), affects = enchanted),
    )
}
