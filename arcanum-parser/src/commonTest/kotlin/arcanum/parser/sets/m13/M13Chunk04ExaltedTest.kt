package arcanum.parser.sets.m13

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 04: exalted (CR 702.83) beside other abilities, given to other creatures, and what else happens when a creature attacks alone (CR 506.5). */
class M13Chunk04ExaltedTest {
    private val exalted = "Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)"

    // CR 506.5, 508.1: any creature you control, no other creature attacking; the tap is optional
    @Test
    fun benisonOfTheLoneCharge() = card(
        name = "Benison of the Lone Charge", cost = "{3}{W}", type = "Enchantment",
        text = """
            $exalted
            Whenever a creature you control attacks alone, you may tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Exalted,
        triggered(on(EventPattern.Attack(creatureYouControl, alone = true)), Step.May(listOf(tapIt(target("creature"))), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.9a, 702.83a
    @Test
    fun swiftquillSquire() = card(
        name = "Swiftquill Squire", cost = "{1}{W}", type = "Creature — Bird Soldier", pt = "1/1",
        text = """
            Flying
            $exalted
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Exalted)

    // CR 614.1d, 702.83a: a land has exalted as any permanent does
    @Test
    fun chapelOfTheLoneBanner() = card(
        name = "Chapel of the Lone Banner", cost = null, type = "Land",
        text = """
            This land enters tapped.
            $exalted
            {T}: Add {C}.
        """,
    ) parsesTo abilities(entersTapped, Keyword.Exalted, addOne("{C}"))

    // CR 702.10a, 702.83a
    @Test
    fun gravemantleStalker() = card(
        name = "Gravemantle Stalker", cost = "{3}{B}", type = "Creature — Vampire Rogue", pt = "2/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Haste, Keyword.Exalted)

    // CR 701.19a, 702.83a
    @Test
    fun oathboundBones() = card(
        name = "Oathbound Bones", cost = "{B}", type = "Creature — Skeleton", pt = "0/2",
        text = """
            $exalted
            {3}{B}: Regenerate this creature. (The next time this creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
        """,
    ) parsesTo abilities(
        Keyword.Exalted,
        activated(manaCost("{3}{B}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 702.3a, 702.83a
    @Test
    fun wardensOfAkravel() = card(
        name = "Wardens of Akravel", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "0/4",
        text = """
            Defender (This creature can't attack.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Defender, Keyword.Exalted)

    // CR 702.16a, 702.83a
    @Test
    fun knightOfTheBrightOath() = card(
        name = "Knight of the Bright Oath", cost = "{1}{W}", type = "Creature — Human Knight", pt = "2/1",
        text = """
            Protection from black (This creature can't be blocked, targeted, dealt damage, or enchanted by anything black.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Protection(ObjectFilter.OfColor(Color.Black)), Keyword.Exalted)

    // CR 702.16a, 702.83a
    @Test
    fun knightOfTheAshenOath() = card(
        name = "Knight of the Ashen Oath", cost = "{1}{B}", type = "Creature — Human Knight", pt = "2/1",
        text = """
            Protection from white (This creature can't be blocked, targeted, dealt damage, or enchanted by anything white.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Protection(ObjectFilter.OfColor(Color.White)), Keyword.Exalted)

    // CR 506.5 (this creature attacks alone), 508.5 (its defending player), 701.21a (who chooses among the creatures they control)
    @Test
    fun vexoramTyrantOfCinders() {
        val defender = Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))
        card(
            name = "Vexoram, Tyrant of Cinders", cost = "{4}{B}{B}", type = "Legendary Creature — Demon", pt = "5/5",
            text = """
                Flying
                $exalted
                Whenever Vexoram attacks alone, defending player sacrifices a creature of their choice.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            Keyword.Exalted,
            triggered(on(EventPattern.Attack(ObjectFilter.Is(Objects.Self), alone = true)),
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(defender))), n(1), n(1)), bind = "sacrificed",
                    chooser = defender),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        )
    }

    // CR 702.83a
    @Test
    fun acolyteOfVexoram() = card(
        name = "Acolyte of Vexoram", cost = "{2}{B}", type = "Creature — Human Cleric", pt = "3/1", text = exalted,
    ) parsesTo abilities(Keyword.Exalted)

    // CR 613.1f, 702.83a, 113.2c: exalted given to each other creature you control
    @Test
    fun resplendentArchonOfValor() = card(
        name = "Resplendent Archon of Valor", cost = "{2}{W}{W}", type = "Creature — Angel", pt = "4/3",
        text = """
            Flying
            $exalted
            Other creatures you control have exalted. (If a creature has multiple instances of exalted, each triggers separately.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Exalted,
        static(has(Keyword.Exalted), affects = Objects.Each(and(another, creature, you))),
    )
}
