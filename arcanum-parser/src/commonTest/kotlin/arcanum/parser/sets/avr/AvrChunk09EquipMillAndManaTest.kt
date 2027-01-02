package arcanum.parser.sets.avr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AVR chunk 09: Equipment, milling, regeneration for life, mana and lands with a second ability, and blocking only creatures with flying. */
class AvrChunk09EquipMillAndManaTest {
    // CR 205.1b, 105.3: "in addition to its other colors and types" keeps what it has
    @Test
    fun hallowedPanoply() = card(
        name = "Hallowed Panoply",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2, has flying, and is a white Angel in addition to its other colors and types.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(
            pt(2, 2),
            has(Keyword.Flying),
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Angel")))),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.White)), add = true),
            affects = equipped,
        ),
        equip("{4}"),
    )

    // CR 611.3a
    @Test
    fun vigilkeeperBracers() = card(
        name = "Vigilkeeper Bracers",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            As long as equipped creature is a Human or an Angel, it has vigilance.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        static(has(Keyword.Vigilance), affects = equipped, condition = Condition.ObjectMatches(equipped, or(sub("Human"), sub("Angel")))),
        equip("{2}"),
    )

    // CR 508.1m
    @Test
    fun moonforgedPike() = card(
        name = "Moonforged Pike",
        cost = "{4}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has first strike.
            Whenever equipped creature attacks, create a 4/4 white Angel creature token with flying.
            Equip {4}
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), affects = equipped),
        triggered(
            on(EventPattern.Attack(ObjectFilter.Is(equipped))),
            create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying))),
        ),
        equip("{4}"),
    )

    // CR 508.1d
    @Test
    fun goadingTrident() = card(
        name = "Goading Trident",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+0 and attacks each combat if able.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(3, 0), Mechanic.MustAttack(), affects = equipped),
        equip("{3}"),
    )

    // CR 509.1a
    @Test
    fun bulwarkOfTheVanward() = card(
        name = "Bulwark of the Vanward",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+3 and can block an additional creature each combat.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(0, 3), Mechanic.CanBlockAdditional(1), affects = equipped),
        equip("{3}"),
    )

    // CR 701.17a, 107.3i: "you" is the caster, whoever is the target
    @Test
    fun drowningMire() = card(
        name = "Drowning Mire",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Target player mills X cards, where X is the number of lands you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Mill(Players.Target("player"), count(and(land, you)))), targets = listOf(targetPlayer)),
    )

    // CR 702.95a, b
    @Test
    fun severePreceptor() = card(
        name = "Severe Preceptor",
        cost = "{3}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            Soulbond (You may pair this creature with another unpaired creature when either enters. They remain paired for as long as you control both of them.)
            As long as this creature is paired with another creature, each of those creatures has "{T}: Target player mills two cards."
        """,
    ) parsesTo abilities(
        Keyword.Soulbond,
        static(
            has(activated(cost(tap), mill(2, Players.Target("player")), targets = listOf(targetPlayer))),
            affects = Objects.Union(listOf(Objects.Self, Objects.PairedWith(Objects.Self))),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Paired),
        ),
    )

    // CR 701.19a, 119.4
    @Test
    fun hollowmarrowBats() = card(
        name = "Hollowmarrow Bats",
        cost = "{4}{B}",
        type = "Creature — Bat Skeleton",
        pt = "4/1",
        text = """
            Flying
            Pay 4 life: Regenerate this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(CostPart.PayLife(n(4))), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 601.3b, 611.2c
    @Test
    fun distillersHideaway() = card(
        name = "Distiller's Hideaway",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {G}{U}, {T}: You may cast spells this turn as though they had flash.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(
            cost(mana("{G}{U}"), tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CastAsThoughFlash(spellFilter)), Affected.Players(Players.You), Duration.EndOfTurn)),
        ),
    )

    // CR 608.2h: counted as it resolves
    @Test
    fun hymnOfTheHost() = card(
        name = "Hymn of the Host",
        cost = "{1}{R}",
        type = "Instant",
        text = "Add {R} for each creature you control.",
    ) parsesTo abilities(
        spell(doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = count(creatureYouControl))), Players.You))),
    )

    // CR 121.1, 701.9a
    @Test
    fun forsakenBeacon() = card(
        name = "Forsaken Beacon",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}{U}{R}, {T}: Draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{1}{U}{R}"), tap), draw(1), discard(1)),
    )

    // CR 611.2a: one effect, one duration
    @Test
    fun witchhuntersBastion() = card(
        name = "Witchhunters' Bastion",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {R}{W}, {T}: Target creature gets +2/+0 and gains vigilance and haste until end of turn.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(
            cost(mana("{R}{W}"), tap),
            pump(target("creature"), 2, 0, has(Keyword.Vigilance, Keyword.Haste)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    private val blocksOnlyFliers: Ability = static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying))))

    // CR 509.1b
    @Test
    fun mournsilkSpider() = card(
        name = "Mournsilk Spider",
        cost = "{2}{G}",
        type = "Creature — Spider",
        pt = "3/3",
        text = """
            Reach
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(Keyword.Reach, blocksOnlyFliers)

    // CR 509.1b
    @Test
    fun suturedDrake() = card(
        name = "Sutured Drake",
        cost = "{2}{U}",
        type = "Creature — Zombie Drake",
        pt = "2/3",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(Keyword.Flying, blocksOnlyFliers)
}
