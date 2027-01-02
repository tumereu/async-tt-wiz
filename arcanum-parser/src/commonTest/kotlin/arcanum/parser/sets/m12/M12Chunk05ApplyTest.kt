package arcanum.parser.sets.m12

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 05: effects that change a permanent for a time. Aegis Angel, Benalish Veteran, Goblin Tunneler and Wring Flesh have
 * their texts tested under M15, AKH, AKH and M14.
 */
class M12Chunk05ApplyTest {
    private fun artifactsNamed(first: String, second: String): Condition = Condition.And(listOf(first, second).map {
        Condition.Exists(and(artifact, ObjectFilter.Named(it), you), atLeast = 1) })
    private fun lends(mana: String, keyword: Ability) = activated(manaCost(mana), gains(target("creature"), keyword),
        targets = listOf(slot("creature", creatureYouControl)))

    // CR 702.15b
    @Test
    fun opalineMage() = card(
        name = "Opaline Mage",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = "{1}{W}: Target creature you control gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)",
    ) parsesTo abilities(lends("{1}{W}", Keyword.Lifelink))

    // CR 702.10b
    @Test
    fun cinderMage() = card(
        name = "Cinder Mage",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "2/1",
        text = "{R}: Target creature you control gains haste until end of turn. (It can attack and {T} this turn.)",
    ) parsesTo abilities(lends("{R}", Keyword.Haste))

    // CR 702.2b
    @Test
    fun umbralMage() = card(
        name = "Umbral Mage",
        cost = "{1}{B}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = "{1}{B}: Target creature you control gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(lends("{1}{B}", Keyword.Deathtouch))

    // CR 508.3a: the target may be the Drake itself
    @Test
    fun prowlingPeakDrake() = card(
        name = "Prowling Peak Drake",
        cost = "{4}{U}",
        type = "Creature — Drake",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature attacks, target creature you control gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2c, 201.2; the change of control has no duration (CR 611.2a)
    @Test
    fun gildedCirclet() = card(
        name = "Gilded Circlet of Aldrath",
        cost = "{2}",
        type = "Artifact",
        text = "{3}, {T}: Tap target creature. Gain control of that creature instead if you control artifacts named Gilded Rod of Aldrath and Gilded Seat of Aldrath.",
    ) parsesTo abilities(
        activated(
            cost(mana("{3}"), tap),
            ifThen(
                artifactsNamed("Gilded Rod of Aldrath", "Gilded Seat of Aldrath"),
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
                otherwise = listOf(tapIt(target("creature"))),
            ),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.21a, 613.4c
    @Test
    fun carrionBroodSwarm() = card(
        name = "Carrion Brood Swarm",
        cost = "{1}{B}{B}",
        type = "Creature — Insect",
        pt = "2/1",
        text = """
            Flying
            Sacrifice a creature: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeA(creature)), pump(Objects.Self, 1, 1)),
    )

    // CR 611.2c
    @Test
    fun wardensOath() = card(
        name = "Wardens' Oath",
        cost = "{1}{W}{W}",
        type = "Instant",
        text = "White creatures you control get +2/+2 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), creature, you)), 2, 2)),
    )

    // CR 702.13b, 611.2c
    @Test
    fun dreadCountenance() = card(
        name = "Dread Countenance",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Creatures you control gain intimidate until end of turn. (Each of those creatures can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.Intimidate)),
    )

    // CR 601.2d, 603.3d: divided as the trigger is put on the Stack
    @Test
    fun emberpeakTitan() = card(
        name = "Emberpeak Titan",
        cost = "{4}{R}{R}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            {R}: This creature gets +1/+0 until end of turn.
            Whenever this creature enters or attacks, it deals 3 damage divided as you choose among one, two, or three targets.
        """,
    ) parsesTo abilities(
        activated(manaCost("{R}"), pump(Objects.Self, 1, 0)),
        triggered(entersOrAttacksSelf, damage(Value.DividedShare, toAny),
            targets = listOf(TargetSlot("any", anyTarget.what, min = n(1), max = n(3), divided = n(3)))),
    )

    // CR 611.2b
    @Test
    fun cunningArtifactThief() = card(
        name = "Cunning Artifact Thief",
        cost = "{2}{U}{U}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = "When this creature enters, gain control of target artifact for as long as you control this creature.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("artifact")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("artifact", artifact)),
        ),
    )

    // CR 702.16a, 608.2d
    @Test
    fun turnAsideHarm() = card(
        name = "Turn Aside Harm",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
