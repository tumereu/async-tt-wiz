package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 14: pumps that also grant a keyword, untap or must-be-blocked, an activated pump limited to once each turn, a base
 * power and toughness change that sets a creature type, a replaced pump, and a pump read line by line.
 * The test cards are invented: new names, the real cards' exact oracle text.
 */
class AfrChunk14ApplyTest {
    // CR 613.4c (+1/+1), 702.9 (flying), 611.2a (until end of turn)
    @Test
    fun skyborneSteed() = card(
        name = "Skyborne Steed",
        cost = "{3}{W}",
        type = "Creature — Pegasus",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, target creature gets +1/+1 and gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(target("creature"), 1, 1, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c, 702.19 (trample), 701.26 (untap)
    @Test
    fun surgeOfMight() = card(
        name = "Surge of Might",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains trample until end of turn. Untap it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Trample)), untapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 509.1c (must be blocked), 611.2c
    @Test
    fun challengeToCombat() = card(
        name = "Challenge to Combat",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Target creature gets +3/+3 until end of turn and must be blocked this turn if able.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), pt(3, 3), Mechanic.MustBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 602.5b: once each turn
    @Test
    fun snarlingDireWolf() = card(
        name = "Snarling Dire Wolf",
        cost = "{2}{G}",
        type = "Creature — Wolf",
        pt = "2/2",
        text = "{1}{G}: This creature gets +2/+2 and gains haste until end of turn. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}")), pump(Objects.Self, 2, 2, has(Keyword.Haste)), rules = anyTime.copy(perTurn = 1)),
    )

    // CR 106.3 (Treasure mana spent), 603.4 (intervening if), 702.7 (first strike), 702.10 (haste)
    @Test
    fun hastyMercenary() = card(
        name = "Hasty Mercenary",
        cost = "{3}{R}",
        type = "Creature — Dragon Warrior",
        pt = "4/3",
        text = "When this creature enters, if mana from a Treasure was spent to cast it, it gains first strike and haste until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, untilEndOfTurn(Objects.EventObject(EventRole.After), has(Keyword.FirstStrike, Keyword.Haste)),
            interveningIf = Condition.Compare(Value.ManaSpent(of = Objects.EventObject(EventRole.After), source = sub("Treasure")), Comparison.Greater, n(0))),
    )

    // CR 613.1d (type), 613.4b (base power and toughness set), 205.1a (loses creature types), 702.9
    @Test
    fun wyrmShapeSpell() = card(
        name = "Wyrm Shape Spell",
        cost = "{1}{U}",
        type = "Instant",
        text = "Until end of turn, target creature becomes a Dragon with base power and toughness 4/4 and gains flying. (It loses all other creature types.)",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon"))), replaceSubtypes = true), Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Flying)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 614.1a (replacement "instead"), 613.4c
    @Test
    fun withering() = card(
        name = "Withering Ray",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets -4/-1 until end of turn. If that creature is white, it gets -4/-4 until end of turn instead.",
    ) parsesTo abilities(
        spell(ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.OfColor(Color.White)),
            pump(target("creature"), -4, -4), otherwise = listOf(pump(target("creature"), -4, -1))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 602.1 (cost), 118.3 (sacrifice an artifact), 702.7
    @Test
    fun scrapEater() = card(
        name = "Scrap Eater",
        cost = "{2}{R}",
        type = "Creature — Beast",
        pt = "2/1",
        text = """
            First strike
            Sacrifice an artifact: This creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        activated(cost(sacrificeA(artifact)), pump(Objects.Self, 2, 0)),
    )

    // CR 602.5b, 118.3: the sacrificed permanent is another creature
    @Test
    fun graveFeeder() = card(
        name = "Grave Feeder",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = "Sacrifice another creature: This creature gets +2/+2 until end of turn. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(and(another, creature))), pump(Objects.Self, 2, 2), rules = anyTime.copy(perTurn = 1)),
    )

    // CR 608.2c: the pump and the draw are two separate steps
    @Test
    fun joltOfThought() = card(
        name = "Jolt of Thought",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Target creature gets -2/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -2, 0), draw(1), targets = listOf(slot("creature", creature))),
    )
}
