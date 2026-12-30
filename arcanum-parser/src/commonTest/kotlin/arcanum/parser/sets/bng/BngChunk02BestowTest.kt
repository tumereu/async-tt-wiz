package arcanum.parser.sets.bng

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 02: enchantment creatures with bestow (CR 702.103), an Aura or a creature. */
class BngChunk02BestowTest {
    private val creaturesAndAuras = Value.Sum(listOf(count(creatureYouControl), count(and(sub("Aura"), you))))

    /** An enchantment creature with bestow [bestow] and the rules lines [lines], which reads as bestow and [rest]. */
    private fun bestowed(name: String, cost: String, subtypes: String, pt: String, bestow: String, vararg lines: String, rest: List<Ability>) = card(
        name = name,
        cost = cost,
        type = "Enchantment Creature — $subtypes",
        pt = pt,
        text = (listOf(bestowLine(bestow)) + lines).joinToString("\n"),
    ) parsesTo abilities(bestow(bestow), *rest.toTypedArray())

    // CR 611.3a, 613.4c (counted all the time), 109.5 ("you": its controller), 303.4e
    @Test
    fun hostOfTheLaurelField() = bestowed("Host of the Laurel Field", "{1}{W}{W}", "Spirit", "0/0", "{2}{W}{W}",
        "This creature and enchanted creature each get +1/+1 for each creature you control and +1/+1 for each Aura you control.",
        rest = listOf(
            static(Mechanic.ModifyPowerToughness(creaturesAndAuras, creaturesAndAuras), affects = Objects.Union(listOf(Objects.Self, enchanted))),
        ))

    // CR 608.2c ("instead" changes the sentence before it), 608.2h ("it": this permanent, as the ability resolves)
    @Test
    fun cinderveilEidolon() = bestowed("Cinderveil Eidolon", "{1}{R}", "Spirit", "1/1", "{2}{R}",
        "{R}: This creature gets +1/+0 until end of turn. If it's an Aura, enchanted creature gets +1/+0 until end of turn instead.",
        "Enchanted creature gets +1/+1.",
        rest = listOf(
            activated(cost(mana("{R}")), ifThen(Condition.ObjectMatches(Objects.Self, sub("Aura")), pump(enchanted, 1, 0), otherwise = listOf(pump(Objects.Self, 1, 0)))),
            enchantedCreature(pt(1, 1)),
        ))

    // CR 509.1c (a requirement for every creature)
    @Test
    fun gladeUnicorn() = bestowed("Glade Unicorn of Beckoning", "{2}{G}", "Unicorn", "1/1", "{5}{G}",
        "All creatures able to block this creature or enchanted creature do so.",
        "Enchanted creature gets +1/+1.",
        rest = listOf(
            static(Mechanic.MustBlock(selfOrEnchanted), affects = Objects.Each(creature)),
            enchantedCreature(pt(1, 1)),
        ))

    // CR 613.1f, 613.4c
    @Test
    fun quintessenceManticore() = bestowed("Quintessence Manticore", "{W}{U}{B}{R}{G}", "Manticore", "4/4", "{2}{W}{U}{B}{R}{G}",
        "Flying, first strike, vigilance, trample, lifelink",
        "Enchanted creature gets +4/+4 and has flying, first strike, vigilance, trample, and lifelink.",
        rest = listOf(
            Keyword.Flying,
            Keyword.FirstStrike,
            Keyword.Vigilance,
            Keyword.Trample,
            Keyword.Lifelink,
            enchantedCreature(pt(4, 4), has(Keyword.Flying, Keyword.FirstStrike, Keyword.Vigilance, Keyword.Trample, Keyword.Lifelink)),
        ))

    // CR 509.1b
    @Test
    fun ripplestepShade() = bestowed("Ripplestep Shade", "{1}{U}", "Spirit", "1/1", "{5}{U}",
        "This creature can't be blocked.",
        "Enchanted creature gets +1/+1 and can't be blocked.",
        rest = listOf(
            static(Mechanic.CantBeBlocked),
            enchantedCreature(pt(1, 1), Mechanic.CantBeBlocked),
        ))

    // CR 702.4a
    @Test
    fun twinbladeShade() = bestowed("Twinblade Shade", "{2}{W}", "Spirit", "1/1", "{5}{W}",
        "Double strike (This creature deals both first-strike and regular combat damage.)",
        "Enchanted creature gets +1/+1 and has double strike.",
        rest = listOf(
            Keyword.DoubleStrike,
            enchantedCreature(pt(1, 1), has(Keyword.DoubleStrike)),
        ))

    // CR 503.1a, 109.5 (its controller's upkeep, whoever controls the enchanted creature)
    @Test
    fun heraldOfAnguishedSkies() = bestowed("Herald of Anguished Skies", "{1}{B}{B}", "Demon", "3/3", "{3}{B}{B}",
        "Flying",
        "At the beginning of your upkeep, you lose 1 life.",
        "Enchanted creature gets +3/+3 and has flying.",
        rest = listOf(
            Keyword.Flying,
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), loseLife(1)),
            enchantedCreature(pt(3, 3), has(Keyword.Flying)),
        ))

    // CR 508.1m, 508.5 (the player the attacking one of the two attacks)
    @Test
    fun rancorousRevenant() = bestowed("Rancorous Revenant", "{1}{B}", "Zombie", "1/1", "{3}{B}",
        "Whenever this creature or enchanted creature attacks, defending player loses 2 life.",
        "Enchanted creature gets +1/+1.",
        rest = listOf(
            triggered(on(EventPattern.Attack(selfOrEnchanted)), loseLife(2, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)))),
            enchantedCreature(pt(1, 1)),
        ))

    // CR 702.103a, 613.4c
    @Test
    fun starforgedGloomshade() = bestowed("Starforged Gloomshade", "{1}{B}", "Spirit", "2/1", "{4}{B}",
        "Enchanted creature gets +2/+1.",
        rest = listOf(enchantedCreature(pt(2, 1))))

    // CR 702.103a, 613.4c
    @Test
    fun starforgedReveler() = bestowed("Starforged Reveler", "{R}", "Satyr", "1/1", "{1}{R}",
        "Enchanted creature gets +1/+1.",
        rest = listOf(enchantedCreature(pt(1, 1))))

    // CR 702.103a, 613.4c
    @Test
    fun starforgedShieldbearer() = bestowed("Starforged Shieldbearer", "{W}", "Human Soldier", "1/2", "{2}{W}",
        "Enchanted creature gets +1/+2.",
        rest = listOf(enchantedCreature(pt(1, 2))))

    // CR 702.103a, 613.4c
    @Test
    fun starforgedTidefolk() = bestowed("Starforged Tidefolk", "{2}{U}", "Merfolk", "2/3", "{4}{U}",
        "Enchanted creature gets +2/+3.",
        rest = listOf(enchantedCreature(pt(2, 3))))

    // CR 702.103a, 613.4c
    @Test
    fun starforgedPackwolf() = bestowed("Starforged Packwolf", "{2}{G}", "Wolf", "3/1", "{4}{G}",
        "Enchanted creature gets +3/+1.",
        rest = listOf(enchantedCreature(pt(3, 1))))
}
