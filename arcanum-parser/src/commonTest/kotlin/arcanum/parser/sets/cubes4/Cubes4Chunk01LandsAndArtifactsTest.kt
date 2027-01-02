package arcanum.parser.sets.cubes4

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Cubes4 chunk 01: the lands that return a land, lands and artifacts with counters, and lands and artifacts with one more ability. */
class Cubes4Chunk01LandsAndArtifactsTest {
    private val attackingCreature = and(attacking, creature)

    /** CR 614.1d (enters tapped), 603.6a and 608.2d (which land is chosen as the trigger resolves: no target, this land too), 605.1a */
    private fun returnsALand(name: String, mana: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, return a land you control to its owner's hand.
            {T}: Add $mana.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, Step.Choose(Choice.Objects(and(land, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
        addOne(mana),
    )

    @Test
    fun ivoryTideChancery() = returnsALand("Ivory Tide Chancery", "{W}{U}")

    @Test
    fun veiledAqueduct() = returnsALand("Veiled Aqueduct", "{U}{B}")

    @Test
    fun revelersCarnarium() = returnsALand("Revelers' Carnarium", "{B}{R}")

    @Test
    fun brokenTurf() = returnsALand("Brokenwall Turf", "{R}{G}")

    @Test
    fun grovesingersSanctuary() = returnsALand("Grovesingers' Sanctuary", "{G}{W}")

    @Test
    fun tithewardBasilica() = returnsALand("Titheward Basilica", "{W}{B}")

    @Test
    fun stormglassBoilerworks() = returnsALand("Stormglass Boilerworks", "{U}{R}")

    @Test
    fun sunhammerGarrison() = returnsALand("Sunhammer Garrison", "{R}{W}")

    // CR 614.1c (tapped and with its counters), 605.1a, 608.2c (the sacrifice once the last counter is gone)
    @Test
    fun hazelWoodpile() = card(
        name = "Hazel Woodpile",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped with two depletion counters on it.
            {T}, Remove a depletion counter from this land: Add {G}{G}. If there are no depletion counters on this land, sacrifice it.
        """,
    ) parsesTo abilities(
        entersWith(2, depletion, tapped = true),
        activated(cost(tap, removeACounter(depletion)),
            doing(Effect.AddMana(arcanum.api.ManaProduction(arcanum.api.ManaKind.Fixed(arcanum.api.ManaCost.parse("{G}{G}")!!)), Players.You)),
            ifThen(noCountersLeft(depletion), sacrificeIt)),
    )

    // CR 511.1, 602.5b: the end of combat step of any player's turn
    @Test
    fun scorchingDunes() = card(
        name = "Scorching Dunes",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}: This land deals 1 damage to target attacking creature. Activate only during the end of combat step.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", attackingCreature)),
            rules = anyTime.copy(condition = Condition.StepIs(TurnStep.EndOfCombat))),
    )

    // CR 508.1k (attacking), 702.9a, 611.2a
    @Test
    fun sinkingMire() = card(
        name = "Sinking Mire",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}, Sacrifice this land: Target attacking creature without flying gets -1/-2 until end of turn.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap, sacrificeSelf), pump(target("creature"), -1, -2),
            targets = listOf(slot("creature", and(attacking, creature, not(kw(arcanum.api.Keyword.Flying)))))),
    )

    // CR 205.3i (Gate), 602.5d, 608.2h (the number of Gates as it resolves)
    @Test
    fun serpentGate() = card(
        name = "Serpent Gate",
        cost = null,
        type = "Land — Gate",
        text = """
            {T}: Add {C}.
            {2}, {T}: Target creature gets +X/+X until end of turn, where X is the number of Gates you control. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap), untilEndOfTurn(target("creature"),
            Mechanic.ModifyPowerToughness(count(and(sub("Gate"), you)), count(and(sub("Gate"), you)))),
            targets = listOf(slot("creature", creature)), rules = asSorcery),
    )

    // CR 614.1d, 205.1b (an artifact creature: it stays an artifact), 613.4b
    @Test
    fun wardingEffigy() = card(
        name = "Warding Effigy",
        cost = "{2}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {T}: Add {C}.
            {2}: This artifact becomes a 2/2 Golem artifact creature until end of turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{C}"),
        activated(manaCost("{2}"), untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(arcanum.api.SubtypeRef.Literal(Subtype("Golem"))), replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(2), n(2)))),
    )

    // CR 201.3 (the same name), 608.2h (who controls one is judged as it resolves), 121.2
    @Test
    fun kindredsKeepsake() = card(
        name = "Kindred's Keepsake",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add one mana of any color.
            {4}, {T}: Each player who controls a permanent named Kindred's Keepsake draws a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(arcanum.api.ManaProduction(anyOneColor(1)), Players.You))),
        activated(cost(mana("{4}"), tap), draw(1, Players.Each(PlayerFilter.Where(Condition.Exists(
            and(permanentFilter, ObjectFilter.Named("Kindred's Keepsake"), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1))))),
    )

    // CR 614.1c, 603.4 (an intervening "if"), 122.1a
    @Test
    fun barbedQuiver() = card(
        name = "Barbed Quiver",
        cost = "{4}",
        type = "Artifact",
        text = """
            This artifact enters with three arrowhead counters on it.
            At the beginning of your upkeep, if there are no arrowhead counters on this artifact, sacrifice it.
            {T}, Remove an arrowhead counter from this artifact: Put a -1/-1 counter on target creature.
        """,
    ) parsesTo abilities(
        entersWith(3, arrowhead),
        triggered(yourUpkeep, sacrificeIt, interveningIf = noCountersLeft(arrowhead)),
        activated(cost(tap, removeACounter(arrowhead)), counters(target("creature"), kind = CounterKind.PowerToughness(-1, -1)),
            targets = listOf(slot("creature", creature))),
    )

    private val depletion = CounterKind.Named("depletion")
    private val arrowhead = CounterKind.Named("arrowhead")
}
