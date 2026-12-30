package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 05: converge (an ability word, CR 207.2c): the number of colours of mana spent to cast the spell (CR 601.2h), which the permanent it
 * becomes keeps (CR 400.7d).
 */
class BfzChunk05ConvergeTest {
    private val colors = Value.ManaSpent(distinctColors = true, of = Objects.Self)
    private val creatureSlot = slot("creature", creature)

    private fun converge(vararg steps: Step, targets: List<TargetSlot> = emptyList()): Ability =
        Ability.Spell(Instructions(targets = targets, steps = steps.toList()), abilityWord = "Converge")

    /** "Converge — This <permanent> enters with a <kind> counter on it for each color of mana spent to cast it." (CR 614.1c) */
    private fun entersWithOneForEachColor(kind: CounterKind = p1p1): Ability =
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(kind, colors)))).copy(abilityWord = "Converge")

    // CR 701.23a, 608.2g: one card of any of the three types, each with that mana value; cast as the spell resolves
    @Test
    fun bringToLight() = card(
        name = "Prismatic Summons",
        cost = "{3}{G}{U}",
        type = "Sorcery",
        text = "Converge — Search your library for a creature, instant, or sorcery card with mana value less than or equal to the number of colors of mana spent to cast this spell, exile that card, then shuffle. You may cast that card without paying its mana cost.",
    ) parsesTo abilities(
        converge(
            search(and(or(creature, instant, sorcery), ObjectFilter.ManaValue(Comparison.AtMost, colors))),
            move(Objects.Bound("found"), Zone.Exile, postBind = "exiled"),
            shuffle,
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
        ),
    )

    // CR 608.2c, 115.1: any creature may be the target; its power is checked as the spell resolves; no duration (CR 611.2a)
    @Test
    fun exertInfluence() = card(
        name = "Chromatic Coercion",
        cost = "{4}{U}",
        type = "Sorcery",
        text = "Converge — Gain control of target creature if its power is less than or equal to the number of colors of mana spent to cast this spell.",
    ) parsesTo abilities(
        converge(
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Power(Comparison.AtMost, colors)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), arcanum.api.Affected.Objects(target("creature")), arcanum.api.Duration.Indefinitely))),
            targets = listOf(creatureSlot),
        ),
    )

    // the same condition with "greater" and another number
    @Test
    fun theComparisonAndTheNumberAreFree() = card(
        name = "Studied Dismissal",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Destroy target creature if its toughness is greater than or equal to the number of cards in your hand.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Toughness(Comparison.AtLeast,
                count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(arcanum.api.PlayerFilter.You))))), destroy(target("creature"))),
            targets = listOf(creatureSlot),
        ),
    )

    @Test
    fun brilliantSpectrum() = card(
        name = "Fivefold Study",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Converge — Draw X cards, where X is the number of colors of mana spent to cast this spell. Then discard two cards.",
    ) parsesTo abilities(converge(doing(Effect.Draw(Players.You, colors)), discard(2)))

    @Test
    fun infuseWithTheElements() = card(
        name = "Hedron Infusion",
        cost = "{3}{G}",
        type = "Instant",
        text = "Converge — Put X +1/+1 counters on target creature, where X is the number of colors of mana spent to cast this spell. That creature gains trample until end of turn.",
    ) parsesTo abilities(
        converge(counters(target("creature"), colors), gains(target("creature"), Keyword.Trample), targets = listOf(creatureSlot)),
    )

    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun painfulTruths() = card(
        name = "Bitter Revelations",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Converge — You draw X cards and lose X life, where X is the number of colors of mana spent to cast this spell.",
    ) parsesTo abilities(converge(Step.BindValue(colors, "X"), doing(Effect.Draw(Players.You, Value.Bound("X"))), doing(Effect.LoseLife(Players.You, Value.Bound("X")))))

    @Test
    fun prismArray() = card(
        name = "Crystal Lattice",
        cost = "{4}{U}",
        type = "Enchantment",
        text = """
            Converge — This enchantment enters with a crystal counter on it for each color of mana spent to cast it.
            Remove a crystal counter from this enchantment: Tap target creature.
            {W}{U}{B}{R}{G}: Scry 3.
        """,
    ) parsesTo abilities(
        entersWithOneForEachColor(CounterKind.Named("crystal")),
        activated(cost(CostPart.RemoveCounters(CounterKind.Named("crystal"), n(1), CostObjects.Self)), tapIt(target("creature")), targets = listOf(creatureSlot)),
        activated(cost(mana("{W}{U}{B}{R}{G}")), scry(3)),
    )

    @Test
    fun radiantFlames() = card(
        name = "Prism Conflagration",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Converge — Prism Conflagration deals X damage to each creature, where X is the number of colors of mana spent to cast this spell.",
    ) parsesTo abilities(converge(damage(colors, toObjects(Objects.Each(creature)))))

    // CR 611.2c, 608.2h: the creatures and X are fixed as it resolves; CR 608.2c: then the second paragraph
    @Test
    fun roilmagesTrick() = card(
        name = "Undertow Trick",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Converge — Creatures your opponents control get -X/-0 until end of turn, where X is the number of colors of mana spent to cast this spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        converge(untilEndOfTurn(Objects.Each(creatureOpponentControls), Mechanic.ModifyPowerToughness(Value.Times(colors, -1), n(0))), draw(1)),
    )

    @Test
    fun skyriderElf() = card(
        name = "Skyline Glider Elf",
        cost = "{X}{G}{U}",
        type = "Creature — Elf Warrior Ally",
        pt = "0/0",
        text = """
            Flying
            Converge — This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
        """,
    ) parsesTo abilities(Keyword.Flying, entersWithOneForEachColor())

    @Test
    fun tajuruStalwart() = card(
        name = "Hedron Stalwart",
        cost = "{2}{G}",
        type = "Creature — Elf Scout Ally",
        pt = "0/1",
        text = "Converge — This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.",
    ) parsesTo abilities(entersWithOneForEachColor())

    @Test
    fun woodlandWanderer() = card(
        name = "Glade Wanderer",
        cost = "{3}{G}",
        type = "Creature — Elemental",
        pt = "2/2",
        text = """
            Vigilance, trample
            Converge — This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
        """,
    ) parsesTo abilities(Keyword.Vigilance, Keyword.Trample, entersWithOneForEachColor())

    @Test
    fun unifiedFront() = card(
        name = "United Vanguard",
        cost = "{3}{W}",
        type = "Sorcery",
        text = "Converge — Create a 1/1 white Kor Ally creature token for each color of mana spent to cast this spell.",
    ) parsesTo abilities(converge(create(creatureToken("Kor Ally", listOf(Color.White), 1, 1), count = colors)))
}
