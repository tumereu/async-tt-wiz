package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 04: effects that last until end of turn, creatures with power 5 or greater, two planeswalkers. */
class AlaChunk04ApplyTest {
    private val creatureSlot = slot("creature", creature)

    /** "target creature with power 5 or greater" */
    private val strongCreatureSlot = slot("creature", and(creature, power(Comparison.AtLeast, 5)))
    private val yourCreatures = Objects.Each(creatureYouControl)

    private fun loyalty(amount: Int, vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        Ability.Activated(cost(CostPart.Loyalty(n(amount))), Instructions(targets = targets, steps = steps.toList()), anyTime)

    // ---- Until end of turn

    // CR 115.3: "target" twice: two targets, which may be the same creature
    @Test
    fun twofoldWithering() = card(
        name = "Twofold Withering",
        cost = "{U}{B}",
        type = "Instant",
        text = """
            Target creature gets -3/-0 until end of turn.
            Target creature gets -0/-3 until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), -3, 0),
            pump(target("second creature"), 0, -3),
            targets = listOf(creatureSlot, slot("second creature", creature)),
        ),
    )

    // CR 602.1, 702.9a, 702.19a
    @Test
    fun sunspireBattlemage() = card(
        name = "Sunspire Battlemage",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            {G}, {T}: Target creature gains trample until end of turn.
            {U}, {T}: Target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{G}"), tap), gains(target("creature"), Keyword.Trample), targets = listOf(creatureSlot)),
        activated(cost(mana("{U}"), tap), gains(target("creature"), Keyword.Flying), targets = listOf(creatureSlot)),
    )

    // CR 602.1, 701.26a
    @Test
    fun wildcanopyBattlemage() = card(
        name = "Wildcanopy Battlemage",
        cost = "{2}{G}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            {R}, {T}: Target creature gets +2/+0 until end of turn.
            {W}, {T}: Tap target creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{R}"), tap), pump(target("creature"), 2, 0), targets = listOf(creatureSlot)),
        activated(cost(mana("{W}"), tap), tapIt(target("creature")), targets = listOf(creatureSlot)),
    )

    // CR 603.6a: any creature, its own controller's and itself too
    @Test
    fun sorepoxBeetle() = card(
        name = "Sorepox Beetle",
        cost = "{1}{B}",
        type = "Creature — Insect",
        pt = "1/1",
        text = "When this creature enters, target creature gets -1/-1 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), -1, -1), targets = listOf(creatureSlot)),
    )

    // CR 603.6a, 613.1f, 613.4c
    @Test
    fun skylaneShepherd() = card(
        name = "Skylane Shepherd",
        cost = "{4}{W}",
        type = "Creature — Bird Cleric",
        pt = "2/2",
        text = """
            Flying
            When this creature enters, target creature gets +2/+2 and gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(target("creature"), 2, 2, has(Keyword.Flying)), targets = listOf(creatureSlot)),
    )

    // CR 603.2, 603.6a: "another artifact": not itself, an artifact too
    @Test
    fun etherglassFiend() = card(
        name = "Etherglass Fiend",
        cost = "{1}{B}",
        type = "Artifact Creature — Illusion",
        pt = "0/1",
        text = """
            Flying
            Whenever another artifact you control enters, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(and(another, artifact, you)), pump(Objects.Self, 2, 2)),
    )

    // CR 611.2c: every player's creatures
    @Test
    fun creepingBlightmist() = card(
        name = "Creeping Blightmist",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "All creatures get -2/-2 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -2, -2)),
    )

    // CR 603.2, 202.3: any spell you cast; X is that spell's mana value
    @Test
    fun spellglutOoze() {
        val itsManaValue = Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Object), Combine.Single)
        card(
            name = "Spellglut Ooze",
            cost = "{2}{G}",
            type = "Creature — Ooze",
            pt = "1/1",
            text = "Whenever you cast a spell, this creature gets +X/+X until end of turn, where X is that spell's mana value.",
        ) parsesTo abilities(
            triggered(youCast(ObjectFilter.Any), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(itsManaValue, itsManaValue))),
        )
    }

    // CR 702.4a
    @Test
    fun bloodcrystalRush() = card(
        name = "Bloodcrystal Rush",
        cost = "{4}{R}{G}",
        type = "Sorcery",
        text = "Target creature gets +3/+3 and gains double strike until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.DoubleStrike)), targets = listOf(creatureSlot)),
    )

    // CR 611.2c, 702.7a, 702.19a, 702.15a
    @Test
    fun colossalUltimatum() = card(
        name = "Colossal Ultimatum",
        cost = "{R}{R}{G}{G}{G}{W}{W}",
        type = "Sorcery",
        text = "Until end of turn, creatures you control get +5/+5 and gain first strike, trample, and lifelink.",
    ) parsesTo abilities(
        spell(pump(yourCreatures, 5, 5, has(Keyword.FirstStrike, Keyword.Trample, Keyword.Lifelink))),
    )

    // CR 611.2c, 702.18a
    @Test
    fun closedShellFormation() = card(
        name = "Closed Shell Formation",
        cost = "{3}{U}",
        type = "Instant",
        text = "Creatures you control gain shroud until end of turn. (They can't be the targets of spells or abilities.)",
    ) parsesTo abilities(
        spell(gains(yourCreatures, Keyword.Shroud)),
    )

    // CR 702.14a, 702.14c
    @Test
    fun tidepoolNipper() = card(
        name = "Tidepool Nipper",
        cost = "{2}{B}",
        type = "Creature — Beast",
        pt = "2/2",
        text = "{U}: This creature gains islandwalk until end of turn. (It can't be blocked as long as defending player controls an Island.)",
    ) parsesTo abilities(
        activated(manaCost("{U}"), gains(Objects.Self, Keyword.Landwalk(sub("Island"), "Islandwalk"))),
    )

    // CR 118.3, 302.6: any untapped creature you control, itself too (no "another")
    @Test
    fun hilltopContemplative() = card(
        name = "Hilltop Contemplative",
        cost = "{2}{G}",
        type = "Creature — Human Monk",
        pt = "2/2",
        text = "Tap an untapped creature you control: This creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        activated(cost(CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))), pump(Objects.Self, 1, 1)),
    )

    // ---- Power 5 or greater

    // CR 115.1, 702.10a
    @Test
    fun briarpitGoader() = card(
        name = "Briarpit Goader",
        cost = "{1}{R}",
        type = "Creature — Human Scout",
        pt = "1/1",
        text = """
            Haste
            {T}: Target creature with power 5 or greater gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap), gains(target("creature"), Keyword.Haste), targets = listOf(strongCreatureSlot)),
    )

    // CR 615.1a: all damage, combat damage or not, from any source
    @Test
    fun titansHandmaiden() = card(
        name = "Titan's Handmaiden",
        cost = "{3}{G}",
        type = "Creature — Elf Cleric",
        pt = "2/2",
        text = "{1}{W}, {T}: Prevent all damage that would be dealt to target creature with power 5 or greater this turn.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}{W}"), tap),
            doing(Effect.ApplyMechanics(
                listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(target("creature")))))),
                affects = null, Duration.EndOfTurn)),
            targets = listOf(strongCreatureSlot),
        ),
    )

    // CR 611.2c, 701.21a
    @Test
    fun zephyrdrunkReveler() = card(
        name = "Zephyrdrunk Reveler",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "1/2",
        text = """
            Flying
            Sacrifice this creature: Creatures you control with power 5 or greater gain flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeSelf), gains(Objects.Each(and(creature, you, power(Comparison.AtLeast, 5))), Keyword.Flying)),
    )

    // CR 115.1, 702.19a
    @Test
    fun mossbackTuskbeast() = card(
        name = "Mossback Tuskbeast",
        cost = "{4}{G}",
        type = "Creature — Plant Elephant",
        pt = "5/3",
        text = "{1}: Target creature with power 5 or greater gains trample until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}"), gains(target("creature"), Keyword.Trample), targets = listOf(strongCreatureSlot)),
    )

    // CR 115.1, 702.7a
    @Test
    fun scytheclawColossus() = card(
        name = "Scytheclaw Colossus",
        cost = "{2}{R}{G}{W}",
        type = "Creature — Beast",
        pt = "5/3",
        text = "{1}: Target creature with power 5 or greater gains first strike until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}"), gains(target("creature"), Keyword.FirstStrike), targets = listOf(strongCreatureSlot)),
    )

    // CR 115.1, 702.12a
    @Test
    fun lanceproofBehemoth() = card(
        name = "Lanceproof Behemoth",
        cost = "{5}{G}{G}",
        type = "Creature — Beast",
        pt = "5/5",
        text = """
            Indestructible
            {1}: Target creature with power 5 or greater gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        activated(manaCost("{1}"), gains(target("creature"), Keyword.Indestructible), targets = listOf(strongCreatureSlot)),
    )

    // ---- Planeswalkers

    // CR 606.4; 502.3 (its controller's next untap step, whoever that is); 115.4, 119.3; 701.8a
    @Test
    fun ajaniOfTheRedVerdict() = card(
        name = "Ajani of the Red Verdict",
        cost = "{2}{R}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "3",
        text = """
            [+1]: Target permanent doesn't untap during its controller's next untap step.
            [−2]: Ajani of the Red Verdict deals 3 damage to any target and you gain 3 life.
            [−7]: Destroy all lands target player controls.
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("permanent"))))),
            targets = listOf(slot("permanent", permanentFilter))),
        loyalty(-2, damage(3, toAny), gainLife(3), targets = listOf(anyTarget)),
        loyalty(-7, destroy(Objects.Each(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))), targets = listOf(targetPlayer)),
    )

    // CR 606.4; 611.2c; 613.1b (control), 702.10a; 111.3
    @Test
    fun sarkhanOfTheWildHunt() = card(
        name = "Sarkhan of the Wild Hunt",
        cost = "{2}{R}{G}",
        type = "Legendary Planeswalker — Sarkhan",
        loyalty = "4",
        text = """
            [+1]: Creatures you control get +1/+1 and gain haste until end of turn.
            [−2]: Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
            [−6]: Create five 4/4 red Dragon creature tokens with flying.
        """,
    ) parsesTo abilities(
        loyalty(1, pump(yourCreatures, 1, 1, has(Keyword.Haste))),
        loyalty(-2,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(creatureSlot)),
        loyalty(-6, create(creatureToken("Dragon", listOf(Color.Red), 4, 4, listOf(Keyword.Flying)), count = n(5))),
    )
}
