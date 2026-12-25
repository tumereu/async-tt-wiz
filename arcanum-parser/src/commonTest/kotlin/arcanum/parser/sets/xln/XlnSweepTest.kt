package arcanum.parser.sets.xln

import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN sweep: siblings of "tap enchanted creature and remove it from combat" (Stunning Strike's "it" read as the Aura): "it" after an
 * attached object that isn't a target is that object, whatever the second verb (CR 608.2c). */
class XlnSweepTest {
    // CR 608.2c, 122.1g: the stun counter goes on the enchanted creature, the one tapped, not on the Aura
    @Test
    fun stunningShackles() = card(
        name = "Stunning Shackles",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature and put a stun counter on it.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, doing(Effect.Tap(enchanted)), counters(enchanted, 1, CounterKind.Stun)),
    )

    // CR 608.2c, 122.1: the counter goes on the enchanted creature, the one untapped
    @Test
    fun rousingBlessing() = card(
        name = "Rousing Blessing",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            {2}: Untap enchanted creature and put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        enchant(creature),
        activated(cost(mana("{2}")), doing(Effect.Untap(enchanted)), counters(enchanted, 1)),
    )

    // CR 608.2c, 506.4: an Equipment's "it" is the equipped creature
    @Test
    fun anchorChainManacle() = card(
        name = "Anchor-Chain Manacle",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            {1}: Tap equipped creature and remove it from combat.
            Equip {1}
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}")), doing(Effect.Tap(equippedCreature)), doing(Effect.RemoveFromCombat(equippedCreature))),
        equip("{1}"),
    )
}
