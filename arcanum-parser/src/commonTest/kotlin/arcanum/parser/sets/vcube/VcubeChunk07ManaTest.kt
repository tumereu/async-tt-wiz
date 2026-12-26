package arcanum.parser.sets.vcube

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 07: mana artifacts and mana lands. */
class VcubeChunk07ManaTest {
    private val x: Value = Value.Announced("X")
    private val charge = CounterKind.Named("charge")
    private val chargeCounters: Value = Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single)
    private val threeColorless: Ability = activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{C}{C}{C}")!!)))
    private val twoColorless = ManaKind.Fixed(ManaCost.parse("{C}{C}")!!)

    private fun damageToYou(amount: Int): Step = damage(amount, Recipients(players = Players.You))

    private fun oneOf(vararg colors: Color) = ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })

    private fun combinationOf(amount: Int, vararg colors: Color) = ManaKind.Choose(n(amount), colors = colors.map { ColorRef.Literal(it) }, combination = true)

    // CR 702.33c (multikicker), 614.1c (enters with counters), 605.1a
    @Test
    fun overflowingGrail() = card(
        name = "Overflowing Grail",
        cost = "{0}",
        type = "Artifact",
        text = """
            Multikicker {2} (You may pay an additional {2} any number of times as you cast this spell.)
            This artifact enters with a charge counter on it for each time it was kicked.
            {T}: Add {C} for each charge counter on this artifact.
        """,
    ) parsesTo abilities(
        Keyword.Multikicker(manaCost("{2}")),
        entersWith(charge, Value.TimesPaid(Keyword.Kicker.Kind, Objects.Self)),
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{C}")!!, times = chargeCounters))),
    )

    // CR 601.2b-c: X is announced on activation and is the number of targets, no more and no fewer
    @Test
    fun candlestandOfTolvar() = card(
        name = "Candlestand of Tolvar",
        cost = "{1}",
        type = "Artifact",
        text = "{X}, {T}: Untap X target lands.",
    ) parsesTo abilities(
        Ability.Activated(cost(mana("{X}"), tap), Instructions(
            targets = listOf(TargetSlot("land", TargetKind.Objects(land), min = x, max = x)),
            announced = listOf("X"),
            steps = listOf(untapIt(target("land"))),
        ), anyTime),
    )

    private fun obelisk(name: String, cost: String, untap: String) = card(
        name = name,
        cost = cost,
        type = "Artifact",
        text = """
            This artifact doesn't untap during your untap step.
            {T}: Add {C}{C}{C}.
            $untap: Untap this artifact.
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        threeColorless,
        activated(cost(mana(untap)), untapIt(Objects.Self)),
    )

    // CR 502.3, 605.1a
    @Test
    fun bleakObelisk() = obelisk(name = "Bleak Obelisk", cost = "{2}", untap = "{4}")

    // CR 502.3, 605.1a
    @Test
    fun slateObelisk() = obelisk(name = "Slate Obelisk", cost = "{3}", untap = "{3}")

    // CR 702.44a, 605.1a (a mana ability without a tap)
    @Test
    fun fivefoldPrism() = card(
        name = "Fivefold Prism",
        cost = "{2}",
        type = "Artifact",
        text = """
            Sunburst (This artifact enters with a charge counter on it for each color of mana spent to cast it.)
            Remove a charge counter from this artifact: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Sunburst,
        activated(cost(CostPart.RemoveCounters(charge, n(1), from = CostObjects.Self)), add(ManaKind.Choose(n(1)))),
    )

    private fun charm(name: String, first: Color, second: Color, words: String) = card(
        name = name,
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}: Add {C}.
            {T}: Add $words. This artifact deals 1 damage to you.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap), add(oneOf(first, second)), damageToYou(1)),
    )

    // CR 605.1a: the damage is part of the mana ability
    @Test
    fun charmOfDominion() = charm(name = "Charm of Dominion", first = Color.Blue, second = Color.Black, words = "{U} or {B}")

    // CR 605.1a
    @Test
    fun charmOfAdvancement() = charm(name = "Charm of Advancement", first = Color.White, second = Color.Blue, words = "{W} or {U}")

    // CR 505.1a (the first main phase), 608.2c (as many as were removed), 106.1b (each mana's color its own choice)
    @Test
    fun confederateRelic() = card(
        name = "Confederate Relic",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add one mana of any color.
            {T}: Put a charge counter on this artifact.
            At the beginning of your first main phase, remove all charge counters from this artifact. Add one mana of any color for each charge counter removed this way.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Choose(n(1)))),
        activated(cost(tap), counters(Objects.Self, 1, charge)),
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            doing(Effect.RemoveCounters(Objects.Self, charge, chargeCounters, bind = "removed")),
            add(ManaKind.Choose(Value.Bound("removed"), combination = true))),
    )

    // CR 106.1b
    @Test
    fun relicOfTheDreadLord() = card(
        name = "Relic of the Dread Lord",
        cost = "{4}",
        type = "Artifact",
        text = """
            {T}: Add two mana in any combination of {U}, {B}, and/or {R}.
            {3}, {T}: Draw two cards, then discard a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(combinationOf(2, Color.Blue, Color.Black, Color.Red))),
        activated(cost(mana("{3}"), tap), draw(2), discard(1)),
    )

    // CR 106.1b, 605.1a (a sacrifice as a mana ability's cost)
    @Test
    fun orcishTimberhewer() = card(
        name = "Orcish Timberhewer",
        cost = "{R}",
        type = "Creature — Orc",
        pt = "1/1",
        text = "{T}, Sacrifice a Forest: Add three mana in any combination of {R} and/or {G}.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeA(sub("Forest"))), add(combinationOf(3, Color.Red, Color.Green))),
    )

    // CR 605.1a
    @Test
    fun elderCrypt() = card(
        name = "Elder Crypt",
        cost = null,
        type = "Land",
        text = "{T}: Add {C}{C}. This land deals 2 damage to you.",
    ) parsesTo abilities(
        activated(cost(tap), add(twoColorless), damageToYou(2)),
    )

    // CR 305.1, 305.4: another land you play, not one put onto the battlefield
    @Test
    fun cityOfTurncoats() = card(
        name = "City of Turncoats",
        cost = null,
        type = "Land",
        text = """
            When you play another land, sacrifice this land.
            {T}: Add {C}{C}.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.PlayLand(another, PlayerFilter.You)), sacrificeIt),
        activated(cost(tap), add(twoColorless)),
    )

    // CR 118.3b, 605.1a
    @Test
    fun skylineCanopy() = card(
        name = "Skyline Canopy",
        cost = null,
        type = "Land",
        text = """
            {T}, Pay 1 life: Add {G} or {W}.
            {1}, {T}, Sacrifice this land: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap, CostPart.PayLife(n(1))), add(oneOf(Color.Green, Color.White))),
        activated(cost(mana("{1}"), tap, sacrificeSelf), draw(1)),
    )

    // CR 602.5: exactly seven, neither more nor fewer
    @Test
    fun archiveOfAlendria() = card(
        name = "Archive of Alendria",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Draw a card. Activate only if you have exactly seven cards in hand.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap), draw(1), rules = anyTime.copy(condition = Condition.Compare(Value.HandSize(Players.You), Comparison.Equal, n(7)))),
    )
}
