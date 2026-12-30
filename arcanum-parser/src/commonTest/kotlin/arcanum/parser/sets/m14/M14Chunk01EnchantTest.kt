package arcanum.parser.sets.m14

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 01: the Auras (enchant, CR 303.4, 702.5). */
class M14Chunk01EnchantTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    // ---- Wordings new with this set

    // CR 603.4; 301.5a: "that creature" is the one the enchanted Equipment is attached to, one attachment further than the Aura's own
    @Test
    fun smithsJinx() = aura("Smith's Jinx", "{B}", """
        Enchant Equipment
        At the beginning of your upkeep, if enchanted Equipment is attached to a creature, destroy that creature.
    """) parsesTo abilities(
        enchant(equipment),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), destroy(Objects.AttachedTo(enchanted)),
            interveningIf = Condition.ObjectMatches(Objects.AttachedTo(enchanted), creature)),
    )

    // CR 205.1b ("still a land" keeps its types and subtypes), 613.1d-f, 613.4b; 205.3i (any land with the subtype, basic or not)
    @Test
    fun rouseTheSlagTitan() = aura("Rouse the Slag Titan", "{1}{R}{R}{R}", """
        Enchant Mountain
        Enchanted Mountain is a 7/7 red Giant creature with haste. It's still a land.
    """) parsesTo abilities(
        enchant(sub("Mountain")),
        static(Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Giant")))),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.Red))), Mechanic.SetPowerToughness(n(7), n(7)), has(Keyword.Haste), affects = enchanted),
    )

    // CR 613.1b; 603.4: the enchanted creature's power is tested, but it is this Aura that is sacrificed (CR 701.21a)
    @Test
    fun gentleTaming() = aura("Gentle Taming", "{2}{U}{U}", """
        Enchant creature
        You control enchanted creature.
        At the beginning of your end step, if enchanted creature's power is 4 or greater, sacrifice this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        triggered(yourEndStep, sacrificeIt, interveningIf = Condition.ObjectMatches(enchanted, power(Comparison.AtLeast, 4))),
    )

    // ---- Abilities of the Aura itself

    // CR 303.4e, 602.2: the Aura's own activated ability, not one the creature has
    @Test
    fun kindledBenediction() = aura("Kindled Benediction", "{W}{W}", """
        Enchant creature
        {W}: Enchanted creature gets +1/+1 until end of turn.
    """) parsesTo abilities(
        enchant(creature),
        activated(cost(mana("{W}")), pump(enchanted, 1, 1)),
    )

    // CR 502.3
    @Test
    fun closingWallsDread() = aura("Closing Walls Dread", "{1}{U}{U}", """
        Enchant creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 119.3, 613.4c
    @Test
    fun gloomsBargainMark() = aura("Gloom's Bargain Mark", "{1}{B}", """
        Enchant creature
        When this Aura enters, you lose 1 life.
        Enchanted creature gets +3/+1.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, loseLife(1)),
        static(pt(3, 1), affects = enchanted),
    )

    // CR 119.3, 613.4c
    @Test
    fun dawnmothersFavor() = aura("Dawnmother's Favor", "{1}{W}", """
        Enchant creature
        When this Aura enters, you gain 3 life.
        Enchanted creature gets +1/+3.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, gainLife(3)),
        static(pt(1, 3), affects = enchanted),
    )

    // CR 115.1, 603.2: the creature becomes the target, whoever controls the spell or ability; this Aura is sacrificed
    @Test
    fun phantomBulwarkPlate() = aura("Phantom Bulwark Plate", "{4}{U}", """
        Enchant creature
        Enchanted creature gets +4/+4.
        When enchanted creature becomes the target of a spell or ability, sacrifice this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(4, 4), affects = enchanted),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(enchanted), by = ObjectFilter.Any)), sacrificeIt),
    )

    // CR 605.1b, 106.12a: a triggered mana ability; the land's controller adds the mana
    @Test
    fun bloomingRefuge() = aura("Blooming Refuge", "{2}{G}", """
        Enchant land
        When this Aura enters, you gain 2 life.
        Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
    """) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, gainLife(2)),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // ---- What the enchanted permanent gets and has

    // CR 702.12b
    @Test
    fun everlastingWardstone() = aura("Everlasting Wardstone", "{3}{W}", """
        Enchant permanent
        Enchanted permanent has indestructible. (Effects that say "destroy" don't destroy that permanent. A creature with indestructible can't be destroyed by damage.)
    """) parsesTo abilities(
        enchant(permanentFilter),
        static(has(Keyword.Indestructible), affects = enchanted),
    )

    // CR 613.4c, 702.7b
    @Test
    fun stormclawGift() = aura("Stormclaw Gift", "{2}{R}", """
        Enchant creature
        Enchanted creature gets +3/+0 and has first strike. (It deals combat damage before creatures without first strike.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(3, 0), has(Keyword.FirstStrike), affects = enchanted),
    )

    // CR 613.4c, 702.15b
    @Test
    fun nightbloodBrand() = aura("Nightblood Brand", "{3}{B}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has lifelink.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Lifelink), affects = enchanted),
    )

    // CR 508.1c, 509.1b
    @Test
    fun oathOfStillness() = aura("Oath of Stillness", "{1}{W}", """
        Enchant creature
        Enchanted creature can't attack or block.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 109.5: the Aura's controller's Swamps; 613.4c
    @Test
    fun mireWasting() {
        val swamps = Value.Times(count(and(sub("Swamp"), you)), -1)
        aura("Mire Wasting", "{2}{B}", """
            Enchant creature
            Enchanted creature gets -1/-1 for each Swamp you control.
        """) parsesTo abilities(
            enchant(creature),
            static(Mechanic.ModifyPowerToughness(swamps, swamps), affects = enchanted),
        )
    }

    // CR 613.4c
    @Test
    fun numbingHaze() = aura("Numbing Haze", "{U}", """
        Enchant creature
        Enchanted creature gets -3/-0.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(-3, 0), affects = enchanted),
    )

    // CR 613.4c, 702.9b; 303.4e (the Aura's controller activates it)
    @Test
    fun wyrmsClasp() = aura("Wyrm's Clasp", "{2}{R}{R}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has flying.
        {R}: Enchanted creature gets +1/+0 until end of turn.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Flying), affects = enchanted),
        activated(cost(mana("{R}")), pump(enchanted, 1, 0)),
    )

    // CR 113.10 (the granted ability is the creature's), 701.19a
    @Test
    fun mosshideMantle() = aura("Mosshide Mantle", "{2}{G}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has "{1}{G}: Regenerate this creature." (The next time the creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(activated(cost(mana("{1}{G}")), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self))))), affects = enchanted),
    )
}
