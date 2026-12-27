package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 03: formidable (an ability word, CR 207.2c): activated abilities with an activation condition and attack triggers with an intervening if. */
class DtkChunk03FormidableTest {
    private val yourCreatures: Objects = Objects.Each(creatureYouControl)
    private val totalPowerEight: Condition =
        Condition.Compare(Value.Of(NumericProperty.Power, yourCreatures, Combine.Total), Comparison.AtLeast, n(8))

    private fun formidable(cost: Cost, vararg steps: Step, targets: List<TargetSlot> = emptyList()): Ability =
        Ability.Activated(cost, Instructions(targets = targets, steps = steps.toList()), anyTime.copy(condition = totalPowerEight), abilityWord = "Formidable")

    // CR 613.4b: only the base power is set, the toughness is left alone; 602.5b
    @Test
    fun calderaHulk() = card(
        name = "Caldera Hulk",
        cost = "{2}{R}",
        type = "Creature — Elemental",
        pt = "0/6",
        text = """
            {R}, {T}, Sacrifice this creature: It deals 4 damage to target creature.
            Formidable — {2}{R}: This creature has base power 8 until end of turn. Activate only if creatures you control have total power 8 or greater.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{R}"), tap, sacrificeSelf), damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        formidable(manaCost("{2}{R}"), untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(n(8), null))),
    )

    // CR 106.6; 119.5, 608.2f: each player's own count, all at once
    @Test
    fun seerOfLostPaths() = card(
        name = "Seer of Lost Paths",
        cost = "{2}{G}",
        type = "Creature — Human Shaman",
        pt = "2/3",
        text = """
            {T}: Add two mana in any combination of colors. Spend this mana only to cast creature spells.
            Formidable — {9}{G}{G}, {T}: Each player's life total becomes the number of creatures they control. Activate only if creatures you control have total power 8 or greater.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2), combination = true), restriction = and(spellFilter, creature)), Players.You))),
        formidable(cost(mana("{9}{G}{G}"), tap), Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
            doing(Effect.SetLife(Players.Bound("player"), count(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))))))), together = true)),
    )

    // CR 602.5b, 613.4c
    @Test
    fun ridgeRender() = card(
        name = "Ridge Render",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Formidable — {4}{G}: This creature gets +4/+4 until end of turn. Activate only if creatures you control have total power 8 or greater.",
    ) parsesTo abilities(
        formidable(manaCost("{4}{G}"), pump(Objects.Self, 4, 4)),
    )

    // CR 602.5b, 702.111b, 611.2c
    @Test
    fun cinderhideBruiser() = card(
        name = "Cinderhide Bruiser",
        cost = "{4}{R}",
        type = "Creature — Ogre Warrior",
        pt = "4/5",
        text = "Formidable — {3}{R}{R}: Creatures you control gain menace until end of turn. Activate only if creatures you control have total power 8 or greater. (They can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        formidable(manaCost("{3}{R}{R}"), gains(yourCreatures, Keyword.Menace)),
    )

    // CR 605.1a: a mana ability with an activation condition
    @Test
    fun ringOfGreybeards() = card(
        name = "Ring of Greybeards",
        cost = "{2}{G}{G}",
        type = "Creature — Human Shaman",
        pt = "2/4",
        text = """
            Vigilance
            Formidable — {T}: Add {C}{C}{C}. Activate only if creatures you control have total power 8 or greater.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        formidable(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}{C}{C}")!!)), Players.You))),
    )

    // CR 602.5b, 111.3
    @Test
    fun wyrmcallerAdept() = card(
        name = "Wyrmcaller Adept",
        cost = "{R}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            {R}: This creature gains flying until end of turn.
            {1}{R}: This creature gets +1/+0 until end of turn.
            Formidable — {4}{R}{R}: Create a 4/4 red Dragon creature token with flying. Activate only if creatures you control have total power 8 or greater.
        """,
    ) parsesTo abilities(
        activated(manaCost("{R}"), gains(Objects.Self, Keyword.Flying)),
        activated(manaCost("{1}{R}"), pump(Objects.Self, 1, 0)),
        formidable(manaCost("{4}{R}{R}"), create(creatureToken("Dragon", listOf(Color.Red), 4, 4, listOf(Keyword.Flying)))),
    )

    // CR 602.5b, 701.19a
    @Test
    fun clawRakedBruin() = card(
        name = "Claw-Raked Bruin",
        cost = "{2}{G}",
        type = "Creature — Bear",
        pt = "3/2",
        text = "Formidable — {1}{G}: Regenerate this creature. Activate only if creatures you control have total power 8 or greater.",
    ) parsesTo abilities(
        formidable(manaCost("{1}{G}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 702.3b
    @Test
    fun mossgateSentinel() = card(
        name = "Mossgate Sentinel",
        cost = "{1}{G}",
        type = "Creature — Elemental",
        pt = "3/3",
        text = """
            Defender
            Formidable — {G}: This creature can attack this turn as though it didn't have defender. Activate only if creatures you control have total power 8 or greater.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        formidable(manaCost("{G}"), untilEndOfTurn(Objects.Self, Mechanic.CanAttackDespiteDefender)),
    )

    // CR 509.1c: a requirement on the target
    @Test
    fun skulkingFellcat() = card(
        name = "Skulking Fellcat",
        cost = "{4}{G}",
        type = "Creature — Cat Beast",
        pt = "3/5",
        text = "Formidable — {2}{G}: Target creature blocks this creature this turn if able. Activate only if creatures you control have total power 8 or greater.",
    ) parsesTo abilities(
        formidable(manaCost("{2}{G}"), untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Is(Objects.Self))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.4, 508.3a
    @Test
    fun tusklineVanguard() = card(
        name = "Tuskline Vanguard",
        cost = "{3}{R}",
        type = "Creature — Human Warrior",
        pt = "4/2",
        text = """
            Trample
            Formidable — Whenever this creature attacks, if creatures you control have total power 8 or greater, this creature gains first strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf, gains(Objects.Self, Keyword.FirstStrike), interveningIf = totalPowerEight, abilityWord = "Formidable"),
    )

    // CR 603.4, 508.3a, 611.2c
    @Test
    fun thunderingWapiti() = card(
        name = "Thundering Wapiti",
        cost = "{3}{G}{G}",
        type = "Creature — Elk",
        pt = "5/5",
        text = "Formidable — Whenever this creature attacks, if creatures you control have total power 8 or greater, creatures you control gain trample until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, gains(yourCreatures, Keyword.Trample), interveningIf = totalPowerEight, abilityWord = "Formidable"),
    )
}
