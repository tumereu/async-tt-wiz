package arcanum.parser.sets.m19

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * M19 chunk 05: Auras. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk05EnchantTest {
    /** "Enchant creature" and one static line "Enchanted creature gets +P/+T[ and has <keyword>]." */
    private fun pumpAura(name: String, cost: String, line: String, p: Int, t: Int, vararg keywords: Keyword) = card(
        name = name,
        cost = cost,
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            $line
        """,
    ) parsesTo abilities(
        enchant(creature),
        if (keywords.isEmpty()) static(pt(p, t), affects = enchanted) else static(pt(p, t), has(*keywords), affects = enchanted),
    )

    // CR 303.4a (enchant creature), 613.4c (+1/+0), 509.1b (can't be blocked)
    @Test
    fun aetherTunnel() = card(
        name = "Veilpassage Charm",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+0 and can't be blocked.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 0), Mechanic.CantBeBlocked, affects = enchanted),
    )

    // CR 613.4c: the count of Forests you control, kept current (CR 611.3a)
    @Test
    fun blanchwoodArmor() {
        val forests = count(and(sub("Forest"), you))
        card(
            name = "Grovebark Raiment",
            cost = "{2}{G}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                Enchanted creature gets +1/+1 for each Forest you control.
            """,
        ) parsesTo abilities(
            enchant(creature),
            static(Mechanic.ModifyPowerToughness(forests, forests), affects = enchanted),
        )
    }

    // Audit (unsure) on "destroy it": a false alarm. CR 509.3a: "When enchanted creature blocks" triggers once as it is declared a blocker;
    // the block event's object role is the blocker (EventPattern.Block), so "it" is the enchanted, blocking creature; CR 509.1h: the
    // attacker stays blocked
    @Test
    fun dwindle() = card(
        name = "Mote of Diminution",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -6/-0.
            When enchanted creature blocks, destroy it. (The attacking creature remains blocked.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-6, 0), affects = enchanted),
        triggered(on(EventPattern.Block(ObjectFilter.Is(enchanted), ObjectFilter.Any)), destroy(Objects.EventObject(EventRole.Object))),
    )

    // Audit (unsure) on "two mana of any one color": a false alarm. ManaKind.Choose without combination is one chosen colour for all of
    // its amount; FdnChunk02AuraScenariosTest.vistasLandMakesTwoOfOneColor plays it. CR 613.1f: the granted mana ability
    @Test
    fun giftOfParadise() = card(
        name = "Bounty of the Glade",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, you gain 3 life.
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, gainLife(3)),
        static(has(activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(2)), Players.You)))), affects = enchanted),
    )

    // CR 613.1f (the granted ability is the creature's own), 603.10a (it triggers as the creature dies)
    @Test
    fun infernalScarring() = card(
        name = "Hellbrand Scar",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+0 and has "When this creature dies, draw a card."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 0), has(triggered(diesSelf, draw(1))), affects = enchanted),
    )

    // CR 613.4c
    @Test
    fun knightsPledge() = pumpAura("Squire's Vow", "{1}{W}", "Enchanted creature gets +2/+2.", 2, 2)

    // CR 603.6a (the Aura's own enters trigger), 111.1 (the token), 702.20a (vigilance), 613.1f
    @Test
    fun knightlyValor() = card(
        name = "Gallant Oathbond",
        cost = "{4}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, create a 2/2 white Knight creature token with vigilance. (Attacking doesn't cause it to tap.)
            Enchanted creature gets +2/+2 and has vigilance.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance)))),
        static(pt(2, 2), has(Keyword.Vigilance), affects = enchanted),
    )

    // CR 508.1c, 509.1b
    @Test
    fun luminousBonds() = card(
        name = "Radiant Fetters",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 614.12, 607.2d (the creature chosen as it enters, remembered), 707.2, 613.2a (layer 1 copy)
    @Test
    fun metamorphicAlteration() = card(
        name = "Mimetic Reshaping",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            As this Aura enters, choose a creature.
            Enchanted creature is a copy of the chosen creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.Objects(creature, Value.Fixed(1), Value.Fixed(1)),
                bind = "chosen", chooser = Players.You, remember = true)))))), Affected.Objects(Objects.Self)),
        static(Mechanic.CopyOf(Objects.Remembered("chosen")), affects = enchanted),
    )

    // CR 613.4c
    @Test
    fun oakenform() = pumpAura("Barkhide Swell", "{2}{G}", "Enchanted creature gets +3/+3.", 3, 3)

    // CR 613.4c, 702.19a (trample)
    @Test
    fun prodigiousGrowth() = pumpAura("Towering Overgrowth", "{4}{G}{G}", "Enchanted creature gets +7/+7 and has trample.", 7, 7, Keyword.Trample)

    // CR 613.4c, 702.19a; CR 113.6m (a graveyard-only activated ability)
    @Test
    fun talonsOfWildwood() = card(
        name = "Claws of the Thicket",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
            {2}{G}: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Trample), affects = enchanted),
        activated(manaCost("{2}{G}"), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 603.6a, 701.26a (tap), 502.3 (doesn't untap)
    @Test
    fun waterknot() = card(
        name = "Tidebind Coil",
        cost = "{1}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )
}
