package arcanum.parser.sets.ths

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 08: Equipment, milling, protection, regeneration and mana abilities. */
class ThsChunk08EquipProtectionRegenerateManaTest {
    /** The creature this Equipment is attached to (CR 301.5). */
    private val equipped = Objects.AttachedTo(Objects.Self)
    private fun equip(cost: String): Keyword = Keyword.Equip(manaCost(cost))
    private fun regenerate(objects: Objects): Step = doing(Effect.Action(KeywordAction.Regenerate(objects)))
    private fun add(kind: ManaKind): Step = doing(Effect.AddMana(ManaProduction(kind), Players.You))
    private fun symbols(mana: String, times: Value? = null): ManaKind = ManaKind.Fixed(ManaCost.parse(mana)!!, times)
    private fun protectionFrom(color: Color): Keyword = Keyword.Protection(ObjectFilter.OfColor(color))

    // ---- Equipment

    // CR 702.6a, 702.9, 702.10
    @Test
    fun swiftwingSandals() = card(
        name = "Swiftwing Sandals",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has flying and haste.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying, Keyword.Haste), affects = equipped),
        equip("{2}"),
    )

    // CR 509.1b: a restriction on what may block the equipped creature; Wall is a creature type (CR 205.3m)
    @Test
    fun thiefsBlindHelm() = card(
        name = "Thief's Blind Helm",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature can't be blocked except by Walls.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(Mechanic.CanBeBlockedOnlyBy(sub("Wall")), affects = equipped),
        equip("{2}"),
    )

    // CR 113.3b, 301.5d: the creature has the ability, so {T} taps the creature
    @Test
    fun cronesEye() = card(
        name = "Crone's Eye",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has "{1}, {T}: Scry 1." (To scry 1, look at the top card of your library, then you may put that card on the bottom.)
            Equip {1}
        """,
    ) parsesTo abilities(
        static(has(activated(cost(mana("{1}"), tap), scry(1))), affects = equipped),
        equip("{1}"),
    )

    // ---- Mill

    // CR 608.2c: you draw, then the target player mills
    @Test
    fun tidemothersBounty() = card(
        name = "Tidemother's Bounty",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Draw three cards. Target player mills three cards.",
    ) parsesTo abilities(
        spell(draw(3), mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // ---- Protection

    // CR 702.16a, 613.4c, 700.5, 111.4: the tokens are 1/0 themselves
    @Test
    fun shaperOfTheSwells() = card(
        name = "Shaper of the Swells",
        cost = "{3}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/1",
        text = """
            Protection from red
            Elemental creatures you control get +1/+1.
            When this creature enters, create a number of 1/0 blue Elemental creature tokens equal to your devotion to blue. (Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)
        """,
    ) parsesTo abilities(
        protectionFrom(Color.Red),
        static(pt(1, 1), affects = Objects.Each(and(sub("Elemental"), creature, you))),
        triggered(entersSelf, create(creatureToken("Elemental", listOf(Color.Blue), 1, 0), count = Value.Devotion(listOf(Color.Blue), Players.You))),
    )

    // CR 101.2, 702.10, 702.16a, 107.3m, 614.1c
    @Test
    fun fogcleaverHydra() = card(
        name = "Fogcleaver Hydra",
        cost = "{X}{G}",
        type = "Creature — Hydra",
        pt = "0/0",
        text = """
            This spell can't be countered.
            Haste, protection from blue
            This creature enters with X +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Haste,
        protectionFrom(Color.Blue),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(of = Objects.Self))))),
    )

    // CR 702.16a, 105.2b (multicolored: two or more colours), 603.2
    @Test
    fun championOfTheTempleSteps() = card(
        name = "Champion of the Temple Steps",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            Protection from multicolored
            Whenever an opponent casts a multicolored spell, you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ObjectFilter.Multicolored),
        triggered(on(EventPattern.Cast(ObjectFilter.Multicolored, PlayerFilter.Opponent)), gainLife(1)),
    )

    // ---- Regeneration

    // CR 608.2c ("it" is the target), 701.19a; the life is part of the effect, not a cost
    @Test
    fun boonOfTheLordBelow() = card(
        name = "Boon of the Lord Below",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets +2/+0 until end of turn. Regenerate it. You lose 2 life.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 0), regenerate(target("creature")), loseLife(2), targets = listOf(slot("creature", creature))),
    )

    // CR 508.1d, 701.19a
    @Test
    fun bullroarRaider() = card(
        name = "Bullroar Raider",
        cost = "{1}{R}",
        type = "Creature — Minotaur Berserker",
        pt = "2/3",
        text = """
            This creature attacks each combat if able.
            {2}{B}: Regenerate this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        activated(cost(mana("{2}{B}")), regenerate(Objects.Self)),
    )

    // CR 602.1a: the mana and the life are both costs
    @Test
    fun sentinelOfTheDimGate() = card(
        name = "Sentinel of the Dim Gate",
        cost = "{3}{W}{B}",
        type = "Creature — Griffin Skeleton",
        pt = "3/3",
        text = """
            Flying, vigilance
            {W}{B}, Pay 3 life: Regenerate this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        activated(cost(mana("{W}{B}"), CostPart.PayLife(n(3))), regenerate(Objects.Self)),
    )

    // ---- Mana abilities (CR 605.1a)

    // CR 700.5, 106.1
    @Test
    fun harvestMothersAcolyte() = card(
        name = "Harvest-Mother's Acolyte",
        cost = "{3}{G}",
        type = "Creature — Human Druid",
        pt = "1/4",
        text = "{T}: Add an amount of {G} equal to your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        activated(cost(tap), add(symbols("{G}", times = Value.Devotion(listOf(Color.Green), Players.You)))),
    )

    // CR 700.5: the devotion to the colour chosen
    @Test
    fun umbrakosShrineToNight() = card(
        name = "Umbrakos, Shrine to Night",
        cost = null,
        type = "Legendary Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color. (Your devotion to a color is the number of mana symbols of that color in the mana costs of permanents you control.)
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap), Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            add(ManaKind.Choose(Value.DevotionTo(listOf(ColorRef.Chosen("color")), Players.You), listOf(ColorRef.Chosen("color"))))),
    )

    // CR 602.1a: two costs
    @Test
    fun satyrCarouser() = card(
        name = "Satyr Carouser",
        cost = "{1}{G}",
        type = "Creature — Satyr",
        pt = "2/1",
        text = "{R}, Sacrifice this creature: Add {R}{R}{R}.",
    ) parsesTo abilities(
        activated(cost(mana("{R}"), sacrificeSelf), add(symbols("{R}{R}{R}"))),
    )

    // CR 702.3, 702.11, 106.1
    @Test
    fun mossbarkCaryatid() = card(
        name = "Mossbark Caryatid",
        cost = "{1}{G}",
        type = "Creature — Plant",
        pt = "0/3",
        text = """
            Defender, hexproof
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Hexproof,
        activated(cost(tap), add(ManaKind.Choose(n(1)))),
    )

    // CR 106.1
    @Test
    fun namelessStrand() = card(
        name = "Nameless Strand",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{1}"), tap), add(ManaKind.Choose(n(1)))),
    )
}
