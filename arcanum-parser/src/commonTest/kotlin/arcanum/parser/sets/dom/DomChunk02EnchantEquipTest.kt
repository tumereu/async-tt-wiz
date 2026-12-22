package arcanum.parser.sets.dom

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 02: Auras (CR 303.4) and Equipment (CR 301.5): what they give the permanent they're attached to (layers 2 and 4-7, CR 613.1),
 * triggers on that permanent leaving or dying, judged as it last existed (CR 603.10a), "Equip legendary creature" (CR 702.6c), a prevention
 * of part of each damage event (CR 615.10) and a token copy that isn't legendary (CR 707.9b).
 */
class DomChunk02EnchantEquipTest {
    /** "historic": artifacts, legendaries and Sagas (CR 700.6). */
    private val historic = or(artifact, legendary, sub("Saga"))
    private val isLegendary = Mechanic.SetTypes(addSupertypes = listOf(Supertype.Legendary))

    // CR 702.11a: hexproof granted; CR 603.10a, 603.4, 700.6: "if it was historic" is the permanent that left, as it last existed
    @Test
    fun curatorsWard() = card(
        name = "Keeper's Veil",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            Enchanted permanent has hexproof.
            When enchanted permanent leaves the battlefield, if it was historic, draw two cards. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        static(has(Keyword.Hexproof), affects = enchanted),
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield)),
            draw(2),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), historic),
        ),
    )

    // CR 205.4a, 613.1d: legendary (layer 4); CR 613.1f, 613.4c: the keywords (layer 6) and +1/+1 (layer 7c)
    @Test
    fun onSerrasWings() = card(
        name = "On Seraphic Pinions",
        cost = "{3}{W}",
        type = "Legendary Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature is legendary, gets +1/+1, and has flying, vigilance, and lifelink.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(isLegendary, pt(1, 1), has(Keyword.Flying, Keyword.Vigilance, Keyword.Lifelink), affects = enchanted),
    )

    // CR 613.4c, 702.9a
    @Test
    fun arcaneFlight() = card(
        name = "Gossamer Lift",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Flying), affects = enchanted),
    )

    // CR 613.1f, 613.7: one effect; its other abilities are lost before defender is gained, so defender stays; CR 613.4b: base 0/4;
    // CR 205.1b, 613.1d-e: blue and a Wall in addition to its other colors and types (nothing replaced)
    @Test
    fun deepFreeze() = card(
        name = "Glacial Shackle",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has base power and toughness 0/4, has defender, loses all other abilities, and is a blue Wall in addition to its other colors and types.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(
            Mechanic.SetPowerToughness(n(0), n(4)),
            Mechanic.LoseAbilities(),
            has(Keyword.Defender),
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Wall")))),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue)), add = true),
            affects = enchanted,
        ),
    )

    // CR 603.10a, 400.7: "that card" is the creature card the dying creature became, returned to its owner's hand (CR 108.3)
    @Test
    fun demonicVigor() = card(
        name = "Grim Persistence",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1.
            When enchanted creature dies, return that card to its owner's hand.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), affects = enchanted),
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            move(Objects.EventObject(EventRole.After), Zone.Hand),
        ),
    )

    // CR 205.1b, 613.1d: a Knight in addition to its other types (its subtypes kept, not replaced); CR 702.7a
    @Test
    fun dub() = card(
        name = "Accolade of Steel",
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

    // CR 613.4c, 702.111a
    @Test
    fun frenziedRage() = card(
        name = "Seething Fury",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+1 and has menace. (It can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), has(Keyword.Menace), affects = enchanted),
    )

    // CR 613.1b: control (layer 2); CR 205.4a, 613.1d: legendary (layer 4)
    @Test
    fun inBolassClutches() = card(
        name = "In the Tyrant's Grip",
        cost = "{4}{U}{U}",
        type = "Legendary Enchantment — Aura",
        text = """
            Enchant permanent
            You control enchanted permanent.
            Enchanted permanent is legendary.
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        static(isLegendary, affects = enchanted),
    )

    // CR 707.2, 707.9b: a copy of the creature equipped as it resolves, except it isn't legendary; CR 611.2a: haste with no duration lasts
    @Test
    fun helmOfTheHost() = card(
        name = "Crown of the Legion",
        cost = "{4}",
        type = "Legendary Artifact — Equipment",
        text = """
            At the beginning of combat on your turn, create a token that's a copy of equipped creature, except the token isn't legendary. That token gains haste.
            Equip {5}
        """,
    ) parsesTo abilities(
        triggered(
            beginningOfCombatOnYourTurn,
            doing(Effect.CreateToken(TokenSpec.CopyOf(equippedCreature, listOf(CopyException.Types(removeSupertypes = listOf(Supertype.Legendary)))),
                n(1), Players.You, bind = "tokens")),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("tokens")), Duration.Indefinitely)),
        ),
        equip("{5}"),
    )

    // CR 615.10: 2 of each damage event dealt to the equipped creature is prevented, from any source
    @Test
    fun shieldOfTheRealm() = card(
        name = "Buckler of the Crown",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            If a source would deal damage to equipped creature, prevent 2 of that damage.
            Equip {1}
        """,
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(equippedCreature))), each = n(2))),
        equip("{1}"),
    )

    // CR 613.4c, 109.5: +1/+1 for each land the Equipment's controller controls; CR 702.6c-d: "Equip legendary creature" targets only a legendary
    // creature, "Equip {7}" any creature you control
    @Test
    fun blackbladeReforged() = card(
        name = "Heirblade Remade",
        cost = "{2}",
        type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 for each land you control.
            Equip legendary creature {3}
            Equip {7}
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(land, you)), count(and(land, you))), affects = equippedCreature),
        Keyword.Equip(manaCost("{3}"), onto = and(legendary, creature)),
        equip("{7}"),
    )

    // CR 603.10a: "equipped creature dies" looks back to what it was attached to; CR 701.3a: then attached to a creature you control
    @Test
    fun forebearsBlade() = card(
        name = "Ancestor's Edge",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+0 and has vigilance and trample.
            Whenever equipped creature dies, attach this Equipment to target creature you control.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(3, 0), has(Keyword.Vigilance, Keyword.Trample), affects = equippedCreature),
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(equippedCreature), from = Zone.Battlefield, to = Zone.Graveyard)),
            doing(Effect.Attach(Objects.Self, Recipients(objects = target("creature")))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
        equip("{3}"),
    )

    // CR 613.4c; CR 611.3a, 702.7a: first strike only during its controller's turn
    @Test
    fun joustingLance() = card(
        name = "Tilting Spear",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            During your turn, equipped creature has first strike.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = equippedCreature),
        static(has(Keyword.FirstStrike), affects = equippedCreature, condition = Condition.YourTurn),
        equip("{3}"),
    )

    // CR 613.4c, 702.6a
    @Test
    fun shortSword() = card(
        name = "Plain Dirk",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equippedCreature),
        equip("{1}"),
    )

    // CR 113.10: in the granted ability "this creature" is the creature that has it; CR 608.2h: whether it's a Wizard as the ability resolves
    @Test
    fun sorcerersWand() = card(
        name = "Conjurer's Rod",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has "{T}: This creature deals 1 damage to target player or planeswalker. If this creature is a Wizard, it deals 2 damage instead."
            Equip {3}
        """,
    ) parsesTo abilities(
        static(
            has(activated(
                cost(tap),
                ifThen(
                    Condition.ObjectMatches(Objects.Self, sub("Wizard")),
                    damage(2, Recipients(target = "player or planeswalker")),
                    otherwise = listOf(damage(1, Recipients(target = "player or planeswalker"))),
                ),
                targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(arcanum.api.CardType.Planeswalker), PlayerFilter.Any),
                    min = n(1), max = n(1))),
            )),
            affects = equippedCreature,
        ),
        equip("{3}"),
    )
}
