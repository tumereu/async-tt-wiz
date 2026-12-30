package arcanum.parser.sets.m15

import arcanum.api.Ability
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 08: regeneration, milling by charge counters, lands and creatures that add mana, additional costs, and restrictions on blocking,
 * countering and casting. The cards are invented, with the real cards' oracle text. */
class M15Chunk08ManaAndCastingTest {
    private val charge = CounterKind.Named("charge")
    private val onlyFlying = and(creature, kw(Keyword.Flying))
    private fun add(kind: ManaKind) = doing(Effect.AddMana(ManaProduction(kind), Players.You))
    private fun additional(sacrificed: ObjectFilter, preBind: String? = null): Ability =
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(sacrificed, preBind = preBind))))

    /** "{T}: Add {C}." and "{T}: Add {A} or {B}. This land deals 1 damage to you." */
    private fun painland(name: String, a: Color, b: Color) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add {${a.symbol}} or {${b.symbol}}. This land deals 1 damage to you.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap), add(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(a), ColorRef.Literal(b)))),
            damage(1, Recipients(players = Players.You))),
    )

    // CR 702.2b, 701.19a: "it" is the target
    @Test
    fun venomousReprieve() = card(
        name = "Venomous Reprieve",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target creature gains deathtouch until end of turn. Regenerate it. (The next time that creature would be destroyed this turn, " +
            "instead tap it, remove it from combat, and heal all damage on it.)",
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Deathtouch), doing(Effect.Action(KeywordAction.Regenerate(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.17a, 122.1
    @Test
    fun millstoneChronometer() = card(
        name = "Millstone Chronometer",
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}: Put a charge counter on this artifact.
            {T}: Target player mills X cards, where X is the number of charge counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(tap), counters(Objects.Self, 1, charge)),
        activated(cost(tap),
            doing(Effect.Mill(Players.Target("player"), Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))),
            targets = listOf(targetPlayer)),
    )

    // CR 605.1a, 120.3: five painlands, one pattern
    @Test
    fun cinderlightSmithy() = painland("Cinderlight Smithy", Color.Red, Color.White)

    @Test
    fun hollowsOfPenance() = painland("Hollows of Penance", Color.White, Color.Black)

    @Test
    fun blightmossBarrens() = painland("Blightmoss Barrens", Color.Black, Color.Green)

    @Test
    fun boilglassReef() = painland("Boilglass Reef", Color.Blue, Color.Red)

    @Test
    fun fernwaveCoast() = painland("Fernwave Coast", Color.Green, Color.Blue)

    // CR 106.6: any of the mana spent on a creature spell gives that spell haste
    @Test
    fun catalystSpriteling() = card(
        name = "Catalyst Spriteling",
        cost = "{1}{R}",
        type = "Creature — Elemental",
        pt = "2/1",
        text = "{T}, Sacrifice this creature: Add {C}{C}. If any of that mana is spent on a creature spell, it gains haste until end of turn. " +
            "(That creature can attack and {T} as soon as it comes under your control.)",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}{C}")!!),
            spellGets = listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), spellGetsIf = and(creature, spellFilter), spellGetsUntil = Duration.EndOfTurn), Players.You))),
    )

    // CR 106.6 (restricted mana), 106.1b (a colour, never colourless), 602.5 (the activation condition)
    @Test
    fun sliverWarren() = card(
        name = "Sliver Warren",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add one mana of any color. Spend this mana only to cast a Sliver spell.
            {5}, {T}: Create a 1/1 colorless Sliver creature token. Activate only if you control a Sliver.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)), restriction = and(spellFilter, sub("Sliver"))), Players.You))),
        activated(cost(mana("{5}"), tap), create(creatureToken("Sliver", emptyList(), 1, 1)),
            rules = anyTime.copy(condition = Condition.Exists(and(sub("Sliver"), you), atLeast = 1))),
    )

    // CR 118.8, 608.2h: the power of the creature as it last existed on the battlefield
    @Test
    fun legacyOfTheFallenBeast() = card(
        name = "Legacy of the Fallen Beast",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw cards equal to the sacrificed creature's power.
        """,
    ) parsesTo abilities(
        additional(creature, preBind = "sacrificed"),
        spell(doing(Effect.Draw(Players.You, power(Objects.Bound("sacrificed"))))),
    )

    // CR 118.8, 115.4
    @Test
    fun scrapburst() = card(
        name = "Scrapburst",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice an artifact.
            Scrapburst deals 5 damage to any target.
        """,
    ) parsesTo abilities(
        additional(artifact),
        spell(damage(5, toAny), targets = listOf(anyTarget)),
    )

    // CR 702.9b, 509.1b
    @Test
    fun cloudlineTern() = card(
        name = "Cloudline Tern",
        cost = "{1}{U}",
        type = "Creature — Bird",
        pt = "2/1",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(onlyFlying)),
    )

    // CR 509.1b, 603.6c (leaves-the-battlefield trigger), 115.1
    @Test
    fun skitteringRuinEngine() = card(
        name = "Skittering Ruin Engine",
        cost = "{6}",
        type = "Artifact Creature — Construct",
        pt = "6/6",
        text = """
            This creature can't be blocked by creatures with power 2 or less.
            When this creature dies, it deals 6 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        triggered(diesSelf, damage(6, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 701.6a, 702.19b
    @Test
    fun unstoppableStomper() = card(
        name = "Unstoppable Stomper",
        cost = "{3}{G}{G}{G}",
        type = "Creature — Beast",
        pt = "8/8",
        text = """
            This spell can't be countered.
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Trample,
    )

    // CR 601.3: another spell you cast this turn, whatever became of it
    @Test
    fun mirageSeraph() = card(
        name = "Mirage Seraph",
        cost = "{2}{U}",
        type = "Creature — Angel Illusion",
        pt = "4/4",
        text = """
            Cast this spell only if you've cast another spell this turn.
            Flying
        """,
    ) parsesTo abilities(
        static(Mechanic.CastRestriction(condition = Condition.HappenedThisTurn(EventPattern.Cast(spell = another, by = PlayerFilter.You),
            atLeast = 1, measure = Measure.Events))),
        Keyword.Flying,
    )
}
