package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk01EnchantTest {
    // CR 601.2c (the restriction applies as the spell is cast), 608.2b (not as it resolves), 613.1b (control-changing effect), 303.4a
    @Test
    fun grippingHold() = card(
        name = "Gripping Hold",
        cost = "{3}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            You can't choose an untapped creature as this spell's target as you cast it.
            You control enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantChooseAsTarget(and(not(tapped), creature))),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
    )

    // CR 702.8a (flash), 303.4f, 701.26a (tap), 502.3
    @Test
    fun frostSphere() = card(
        name = "Frost Sphere",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 613.4c, 205.1b (in addition to its other types), 601.3b (cast from the graveyard), 118.8 (additional costs: life, discard)
    @Test
    fun fiendishEmbrace() = card(
        name = "Fiendish Embrace",
        cost = "{1}{B}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+1, has flying, and is a Demon in addition to its other types.
            You may cast this card from your graveyard by paying 3 life and discarding a card in addition to paying its other costs.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 1), has(Keyword.Flying), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Demon")))), affects = enchanted),
        static(Mechanic.MayPlay(
            from = Zone.Graveyard,
            how = PlayKind.Cast,
            additionalCost = cost(CostPart.PayLife(n(3)), discardACard),
            holder = PlayerFilter.You,
        )),
    )

    // CR 613.4c, 702.7a (first strike), 205.1b
    @Test
    fun knightingRite() = card(
        name = "Knighting Rite",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2, has first strike, and is a Knight in addition to its other types. (It deals combat damage before creatures without first strike.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.FirstStrike), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Knight")))), affects = enchanted),
    )

    // CR 303.4a (enchant permanent), 508.1 and 509.1 (can't attack or block), 602.5 and 605.1a (mana abilities stay usable)
    @Test
    fun bindingChains() = card(
        name = "Binding Chains",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            When this Aura enters, you gain 4 life.
            Enchanted permanent can't attack or block, and its activated abilities can't be activated unless they're mana abilities.
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        triggered(entersSelf, gainLife(4)),
        // Audit (unsure) on cant-be-activated(false): false means mana abilities are kept ("unless they're mana abilities"), the right reading
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = false), affects = enchanted),
    )

    // CR 508.1d (attacks each combat if able), 613.4c
    @Test
    fun rageOfTheCursed() = card(
        name = "Rage of the Cursed",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and attacks each combat if able.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), Mechanic.MustAttack(), affects = enchanted),
    )

    // CR 613.1f (the granted ability is the creature's own), 603.10a (dies)
    @Test
    fun scarredMemory() = card(
        name = "Scarred Memory",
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

    // CR 613.1f, 119.9 (life gain trigger), 122.1 (counters)
    @Test
    fun blessingOfPromise() = card(
        name = "Blessing of Promise",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "Whenever you gain life, put that many +1/+1 counters on this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self, Value.EventAmount))), affects = enchanted),
    )

    // CR 121.1 (draw, then discard), 613.4c, 702.9a (flying)
    @Test
    fun studiousRead() = card(
        name = "Studious Read",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw two cards, then discard a card.
            Enchanted creature gets +1/+1 and has flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, draw(2), discard(1)),
        static(pt(1, 1), has(Keyword.Flying), affects = enchanted),
    )

    // CR 303.4a (enchant creature you control), 702.19a (trample)
    @Test
    fun practiceDrills() = card(
        name = "Practice Drills",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, draw a card.
            Enchanted creature gets +1/+0 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        enchant(and(creature, you)),
        triggered(entersSelf, draw(1)),
        static(pt(1, 0), has(Keyword.Trample), affects = enchanted),
    )
}
