package arcanum.parser.sets.dom

import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Keyword
import arcanum.api.Comparison
import arcanum.api.Objects
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 09: apply. Until-end-of-turn pumps and keyword grants (CR 611.2, 613.4c), from spells, cast triggers (CR 603.2), attack
 * triggers (CR 508.1m), activated abilities with sacrifice and discard costs (CR 602.2), and a historic cost (CR 700.6).
 */
class DomChunk09ApplyTest {
    private val historic = or(artifact, legendary, sub("Saga"))
    private val targetCreature = slot("creature", creature)

    // CR 702.9 (flying), 702.10 (haste), 603.2, 613.4c: only Wizards you control
    @Test
    fun adelizTheCinderWind() = card(
        name = "Velmira, the Ember Gale",
        cost = "{1}{U}{R}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/2",
        text = """
            Flying, haste
            Whenever you cast an instant or sorcery spell, Wizards you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(youCast(or(instant, sorcery)), pump(Objects.Each(and(sub("Wizard"), you)), 1, 1)),
    )

    // CR 613.4c, 121.1: two instructions of one spell, in order
    @Test
    fun befuddle() = card(
        name = "Muddled Thoughts",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -4, 0), draw(1), targets = listOf(targetCreature)),
    )

    // CR 613.4c; CR 608.2h: "if it's legendary" checks the target as the spell resolves; CR 702.15 (lifelink)
    @Test
    fun blessingOfBelzenlok() = card(
        name = "Boon of the Hollow Lord",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets +2/+1 until end of turn. If it's legendary, it also gains lifelink until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 1),
            ifThen(Condition.ObjectMatches(target("creature"), legendary), gains(target("creature"), Keyword.Lifelink)),
            targets = listOf(targetCreature)),
    )

    // CR 602.2, 118.3 (sacrifice as a cost), 613.4c
    @Test
    fun bloodtallowCandle() = card(
        name = "Gloomwax Taper",
        cost = "{1}",
        type = "Artifact",
        text = "{6}, {T}, Sacrifice this artifact: Target creature gets -5/-5 until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{6}"), tap, sacrificeSelf), pump(target("creature"), -5, -5), targets = listOf(targetCreature)),
    )

    // CR 611.2c: the creatures you control as it resolves; CR 613.4c
    @Test
    fun charge() = card(
        name = "Sudden Rally Call",
        cost = "{W}",
        type = "Instant",
        text = "Creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 613.4c, 702.7 (first strike), 702.10 (haste)
    @Test
    fun ferventStrike() = card(
        name = "Kindling Lunge",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +1/+0 and gains first strike and haste until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0, has(Keyword.FirstStrike, Keyword.Haste)), targets = listOf(targetCreature)),
    )

    // CR 613.4c, 111.1
    @Test
    fun fungalInfection() = card(
        name = "Sporeblight Touch",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets -1/-1 until end of turn. Create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        spell(pump(target("creature"), -1, -1), create(creatureToken("Saproling", listOf(Color.Green), 1, 1)), targets = listOf(targetCreature)),
    )

    // CR 508.1m, 115.3 ("another target": not this creature), 702.9
    @Test
    fun pegasusCourser() = card(
        name = "Skymane Escort",
        cost = "{2}{W}",
        type = "Creature — Pegasus",
        pt = "1/3",
        text = """
            Flying
            Whenever this creature attacks, another target attacking creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 613.4c, 702.19 (trample), 506.4 (attacking creature)
    @Test
    fun runAmok() = card(
        name = "Frenzied Onrush",
        cost = "{1}{R}",
        type = "Instant",
        text = "Target attacking creature gets +3/+3 and gains trample until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.Trample)), targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 702.15 (lifelink), 602.2, 700.6: the discarded card must be historic
    @Test
    fun sanctumSpirit() = card(
        name = "Reliquary Wisp",
        cost = "{3}{W}",
        type = "Creature — Spirit",
        pt = "3/2",
        text = """
            Lifelink
            Discard a historic card: This creature gains indestructible until end of turn. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        activated(cost(CostPart.Discard(CostObjects.Choose(historic, count = n(1)))), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 702.9, 702.7, 700.6, 603.2
    @Test
    fun serraDisciple() = card(
        name = "Halo Acolyte",
        cost = "{1}{W}",
        type = "Creature — Bird Cleric",
        pt = "1/1",
        text = """
            Flying, first strike
            Whenever you cast a historic spell, this creature gets +1/+1 until end of turn. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        triggered(youCast(historic), pump(Objects.Self, 1, 1)),
    )

    // CR 602.2, 118.3; CR 608.2h: the sacrificed creature as it last existed
    @Test
    fun thallidOmnivore() = card(
        name = "Moldmaw Devourer",
        cost = "{3}{B}",
        type = "Creature — Fungus",
        pt = "3/3",
        text = "{1}, Sacrifice another creature: This creature gets +2/+2 until end of turn. If a Saproling was sacrificed this way, you gain 2 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(and(another, creature), preBind = "sacrificed")),
            pump(Objects.Self, 2, 2),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("sacrificed"), sub("Saproling"))), Comparison.AtLeast, n(1)), gainLife(2))),
    )

    // CR 611.2c, 702.7, 121.1
    @Test
    fun warlordsFury() = card(
        name = "Captain's Ire",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Creatures you control gain first strike until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.FirstStrike), draw(1)),
    )
}
