package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 12: a flavor-worded phase-out, the lands that enter tapped if you control two or more other lands and become creatures, a cast
 * trigger for creature spells sharing no creature type, a reflexive trigger when a pump leaves the power at 20, and die-roll triggers ("one
 * or more dice", "a natural 20", "any of those results"). The test cards are invented: new names, the real cards' exact oracle text with the
 * new names.
 */
class AfrChunk12LandsAndDiceTriggersTest {
    // CR 614.1c: checked as the land would enter
    private val entersTappedIfTwoOtherLands = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersTapped)), condition = Condition.Exists(and(another, land, you), atLeast = 2))

    private fun tapFor(color: String): Ability =
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{$color}")!!)), Players.You)))

    /** CR 205.1b: "It's still a land." keeps its types; layers 4, 5, 6 and 7b until end of turn (CR 611.2a). */
    private fun becomes(sub: String, color: Color, power: Value, toughness: Value, vararg also: Mechanic): Step =
        untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype(sub)))),
            Mechanic.SetColors(listOf(ColorRef.Literal(color))), Mechanic.SetPowerToughness(power, toughness), *also)

    private fun creatureLand(name: String, color: String, activation: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            If you control two or more other lands, this land enters tapped.
            {T}: Add {$color}.
            $activation
        """,
    )

    private val rollOneOrMoreDice: Trigger = on(EventPattern.RollDie(PlayerFilter.You))

    // CR 207.2c (a flavor word), 702.26a (phasing)
    @Test
    fun phasingHound() = card(
        name = "Phasing Hound",
        cost = "{2}{W}",
        type = "Creature — Dog",
        pt = "1/1",
        text = """
            Double strike
            Teleport — {3}{W}: This creature phases out. (Treat it and anything attached to it as though they don't exist until your next turn.)
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        activated(cost(mana("{3}{W}")), doing(Effect.PhaseOut(Objects.Self)), abilityWord = "Teleport"),
    )

    // CR 614.1c, 205.1b, 613.1d-f (layers 4, 5, 7b)
    @Test
    fun grottoOfTheRimeWyrm() {
        val activation = "{4}{W}: This land becomes a 3/4 white Dragon creature with flying until end of turn. It's still a land."
        val becomes = becomes("Dragon", Color.White, n(3), n(4), has(Keyword.Flying))
        creatureLand("Grotto of the Rime Wyrm", "W", activation) parsesTo abilities(
            entersTappedIfTwoOtherLands, tapFor("W"), activated(cost(mana("{4}{W}")), becomes))
    }

    // CR 614.1c, 604.3a (a granted ability), 508.4 (a token put onto the battlefield attacking)
    @Test
    fun warrenOfTheHobgoblin() {
        val activation = "{3}{R}: Until end of turn, this land becomes a 3/2 red Goblin creature with \"Whenever this creature attacks, create a 1/1 " +
            "red Goblin creature token that's tapped and attacking.\" It's still a land."
        val goblin = creatureToken("Goblin", listOf(Color.Red), 1, 1)
        val granted = triggered(attacksSelf, doing(Effect.CreateToken(goblin, n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen)))
        creatureLand("Warren of the Hobgoblin", "R", activation) parsesTo abilities(
            entersTappedIfTwoOtherLands, tapFor("R"), activated(cost(mana("{3}{R}")), becomes("Goblin", Color.Red, n(3), n(2), has(granted))))
    }

    // CR 614.1c, 702.21a (ward)
    @Test
    fun citadelOfTheCloudGiants() {
        val activation = "{5}{U}: Until end of turn, this land becomes a 7/7 blue Giant creature with ward {3}. It's still a land. (Whenever it " +
            "becomes the target of a spell or ability an opponent controls, counter it unless that player pays {3}.)"
        val becomes = becomes("Giant", Color.Blue, n(7), n(7), has(Keyword.Ward(cost(mana("{3}")))))
        creatureLand("Citadel of the Cloud Giants", "U", activation) parsesTo abilities(
            entersTappedIfTwoOtherLands, tapFor("U"), activated(cost(mana("{5}{U}")), becomes))
    }

    // CR 614.1c, 702.111a (menace), 604.3a: 'with menace and "…"' grants both
    @Test
    fun nestOfTheManyEyes() {
        val activation = "{3}{B}: Until end of turn, this land becomes a 3/3 black Beholder creature with menace and \"Whenever this creature " +
            "attacks, exile target card from defending player's graveyard.\" It's still a land."
        val defendersGraveyard = and(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))
        val granted = triggered(attacksSelf, move(target("card"), Zone.Exile), targets = listOf(slot("card", defendersGraveyard)))
        creatureLand("Nest of the Many Eyes", "B", activation) parsesTo abilities(
            entersTappedIfTwoOtherLands, tapFor("B"),
            activated(cost(mana("{3}{B}")), becomes("Beholder", Color.Black, n(3), n(3), has(Keyword.Menace), has(granted))))
    }

    // CR 614.1c, 107.3a (X announced as the ability is activated, "X can't be 0" limits it, CR 602.2b, 601.2b)
    @Test
    fun denOfTheManyHeads() {
        val activation = "{X}{G}: Until end of turn, this land becomes an X/X green Hydra creature. It's still a land. X can't be 0."
        val x = Value.Announced(name = "X")
        creatureLand("Den of the Many Heads", "G", activation) parsesTo abilities(
            entersTappedIfTwoOtherLands, tapFor("G"), Ability.Activated(cost(mana("{X}{G}")),
                Instructions(steps = listOf(becomes("Hydra", Color.Green, x, x)), announced = listOf("X")), anyTime.copy(minimumX = 1)))
    }

    // CR 603.2, 205.3d (sharing a creature type), 707.10f (a copy of a permanent spell becomes a token)
    @Test
    fun vessaCuratorOfBeasts() = card(
        name = "Vessa, Curator of Beasts",
        cost = "{2}{G}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/2",
        text = "Whenever you cast a creature spell that doesn't share a creature type with a creature you control or a creature card in your " +
            "graveyard, copy that spell. (A copy of a creature spell becomes a token.)",
    ) parsesTo abilities(
        triggered(youCast(and(creature, spellFilter, not(ObjectFilter.Shares(SharedQuality.CreatureType,
            Objects.Each(or(and(creature, you), inYourGraveyard(creature))))))),
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = false))),
    )

    // CR 603.12 (a reflexive trigger), 613.4c (+1/+0 in layer 7c)
    @Test
    fun blazeOfTheHighPeaks() = card(
        name = "Blaze of the High Peaks",
        cost = "{4}{R}{R}",
        type = "Legendary Creature — Dragon",
        pt = "6/6",
        text = """
            This spell can't be countered.
            Flying, haste
            {R}: Blaze of the High Peaks gets +1/+0 until end of turn. When its power becomes 20 this way, it deals 20 damage to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Flying,
        Keyword.Haste,
        activated(cost(mana("{R}")), pump(Objects.Self, 1, 0),
            ifThen(Condition.Compare(power(Objects.Self), Comparison.Equal, n(20)),
                doing(Effect.ReflexiveTrigger(Instructions(targets = listOf(anyTarget), steps = listOf(damage(20, toAny))))))),
    )

    // CR 706.1 (once for each instruction to roll), 120.3
    @Test
    fun boastfulDwarf() = card(
        name = "Boastful Dwarf",
        cost = "{1}{R}",
        type = "Creature — Dwarf Shaman",
        pt = "1/3",
        text = "Whenever you roll one or more dice, this creature deals 1 damage to each opponent.",
    ) parsesTo abilities(
        triggered(rollOneOrMoreDice, damage(1, eachOpponent)),
    )

    // CR 706.2 (a natural result), 603.6 (a trigger working from the graveyard), 702.4a (double strike)
    @Test
    fun luckyStrike() = card(
        name = "Lucky Strike",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Target creature gains double strike until end of turn.
            When you roll a natural 20, return this card from your graveyard to your hand. (A natural 20 is a roll that displays 20 on the die.)
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.DoubleStrike), targets = listOf(slot("creature", creature))),
        triggered(on(EventPattern.RollDie(PlayerFilter.You, natural = 20)), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 207.2c (a flavor word), 706.2 (the results after modifiers): "any of those results" is the highest of them
    @Test
    fun faridaFiendsFavored() = card(
        name = "Farida, Fiend's Favored",
        cost = "{2}{U}{R}",
        type = "Legendary Creature — Tiefling Warlock",
        pt = "3/3",
        text = "Dark One's Own Luck — Whenever you roll one or more dice, Farida gains flying and menace until end of turn. If any of those " +
            "results was 10 or higher, draw a card.",
    ) parsesTo abilities(
        triggered(rollOneOrMoreDice, gains(Objects.Self, Keyword.Flying, Keyword.Menace),
            ifThen(Condition.Compare(Value.HighestEventRoll, Comparison.AtLeast, n(10)), draw(1)), abilityWord = "Dark One's Own Luck"),
    )

    // CR 706.1, 111.1 (a token)
    @Test
    fun glimmerwoodTrickster() = card(
        name = "Glimmerwood Trickster",
        cost = "{2}{U}",
        type = "Creature — Gnome Warlock",
        pt = "2/2",
        text = "Whenever you roll one or more dice, create a 1/1 blue Faerie Dragon creature token with flying.",
    ) parsesTo abilities(
        triggered(rollOneOrMoreDice, create(creatureToken("Faerie Dragon", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying)))),
    )
}
