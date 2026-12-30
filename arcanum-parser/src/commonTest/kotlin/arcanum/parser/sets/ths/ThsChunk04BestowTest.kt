package arcanum.parser.sets.ths

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 04: enchantment creatures with bestow (CR 702.103): what each is as a creature, and what it gives the creature it enchants. */
class ThsChunk04BestowTest {
    private val selfOrEnchanted = or(ObjectFilter.Is(Objects.Self), ObjectFilter.Is(enchanted))

    /** "Enchanted creature gets/has ..." */
    private fun enchantedCreature(vararg mechanics: Mechanic): Ability = static(*mechanics, affects = enchanted)

    /** An enchantment creature whose text is its bestow line for [bestow] and [lines]; it reads as bestow and [rest]. */
    private fun bestowed(name: String, cost: String, subtypes: String, pt: String, bestow: String, vararg lines: String, rest: List<Ability>) = card(
        name = name,
        cost = cost,
        type = "Enchantment Creature — $subtypes",
        pt = pt,
        text = (listOf("Bestow $bestow (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. " +
            "It becomes a creature again if it's not attached.)") + lines).joinToString("\n"),
    ) parsesTo abilities(Keyword.Bestow(manaCost(bestow)), *rest.toTypedArray())

    /** One with [keywords], as printed in [line], that gives the enchanted creature +[power]/+[toughness] and the same keywords. */
    private fun givesItsKeywords(name: String, cost: String, subtypes: String, pt: String, bestow: String, line: String, gives: String,
                                 power: Int, toughness: Int, vararg keywords: Keyword) =
        bestowed(name, cost, subtypes, pt, bestow, line, gives, rest = keywords.toList() + enchantedCreature(pt(power, toughness), has(*keywords)))

    // CR 613.4c, 611.3a: a bonus for both, counted all the time; "all graveyards": no owner. Not characteristic-defining (CR 604.3)
    @Test
    fun gravemoorHowler() {
        val x = count(and(creature, inZone(Zone.Graveyard)))
        bestowed("Gravemoor Howler", "{1}{B}{B}", "Horror", "0/0", "{2}{B}{B}",
            "This creature and enchanted creature each get +X/+X, where X is the number of creature cards in all graveyards.",
            rest = listOf(static(Mechanic.ModifyPowerToughness(x, x), affects = Objects.Union(listOf(Objects.Self, enchanted)))))
    }

    @Test
    fun venomwickShade() = givesItsKeywords("Venomwick Shade", "{1}{B}", "Spirit", "1/1", "{4}{B}",
        "Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)",
        "Enchanted creature gets +1/+1 and has deathtouch.", 1, 1, Keyword.Deathtouch)

    // CR 702.8a
    @Test
    fun gladeBoonbringer() = card(
        name = "Glade Boonbringer",
        cost = "{1}{G}{G}",
        type = "Enchantment Creature — Satyr",
        pt = "4/2",
        text = """
            Flash
            Bestow {3}{G}{G} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            Enchanted creature gets +4/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Bestow(manaCost("{3}{G}{G}")),
        enchantedCreature(pt(4, 2)),
    )

    // CR 702.13
    @Test
    fun grottoLanternNymph() = givesItsKeywords("Grotto Lantern Nymph", "{3}{B}", "Nymph", "2/2", "{5}{B}",
        "Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
        "Enchanted creature gets +2/+2 and has intimidate.", 2, 2, Keyword.Intimidate)

    @Test
    fun empyreanLawgiver() = givesItsKeywords("Empyrean Lawgiver", "{3}{W}{W}", "Archon", "4/4", "{5}{W}{W}",
        "Flying, first strike",
        "Enchanted creature gets +4/+4 and has flying and first strike.", 4, 4, Keyword.Flying, Keyword.FirstStrike)

    // CR 608.2c: "instead" changes the sentence before it; "this permanent" is judged as the ability resolves (CR 608.2h)
    @Test
    fun envoyOfTheFifthRiver() = bestowed("Envoy of the Fifth River", "{3}{B}", "Snake", "3/3", "{5}{B}",
        "Discard a creature card: This creature gets +2/+2 until end of turn. If this permanent is an Aura, enchanted creature gets +2/+2 until end of turn instead.",
        "Enchanted creature gets +3/+3.",
        rest = listOf(
            activated(cost(CostPart.Discard(CostObjects.Choose(creature, count = n(1)))),
                ifThen(Condition.ObjectMatches(Objects.Self, sub("Aura")), pump(enchanted, 2, 2), otherwise = listOf(pump(Objects.Self, 2, 2)))),
            enchantedCreature(pt(3, 3)),
        ))

    // CR 508.3a, 109.5 ("an opponent": of this permanent's controller)
    @Test
    fun envoyOfTheNoonSun() = bestowed("Envoy of the Noon Sun", "{3}{W}", "Elk", "3/3", "{6}{W}",
        "Whenever this creature or enchanted creature attacks, tap target creature an opponent controls.",
        "Enchanted creature gets +3/+3.",
        rest = listOf(
            triggered(on(EventPattern.Attack(selfOrEnchanted)), tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
            enchantedCreature(pt(3, 3)),
        ))

    @Test
    fun dawnwickShade() = givesItsKeywords("Dawnwick Shade", "{W}", "Spirit", "1/1", "{3}{W}",
        "Lifelink (Damage dealt by this creature also causes you to gain that much life.)",
        "Enchanted creature gets +1/+1 and has lifelink.", 1, 1, Keyword.Lifelink)

    @Test
    fun boughcrownNymph() = givesItsKeywords("Boughcrown Nymph", "{1}{G}", "Nymph Dryad", "2/2", "{3}{G}",
        "Reach",
        "Enchanted creature gets +2/+2 and has reach.", 2, 2, Keyword.Reach)

    @Test
    fun cloudspringNymph() = givesItsKeywords("Cloudspring Nymph", "{2}{U}", "Nymph", "2/2", "{4}{U}",
        "Flying",
        "Enchanted creature gets +2/+2 and has flying.", 2, 2, Keyword.Flying)

    @Test
    fun envoyOfTheDeepWood() = givesItsKeywords("Envoy of the Deep Wood", "{3}{G}", "Cat", "3/3", "{5}{G}",
        "Trample",
        "Enchanted creature gets +3/+3 and has trample.", 3, 3, Keyword.Trample)

    @Test
    fun wakefulMeadowNymph() = givesItsKeywords("Wakeful Meadow Nymph", "{2}{W}", "Nymph", "2/2", "{4}{W}",
        "Vigilance",
        "Enchanted creature gets +2/+2 and has vigilance.", 2, 2, Keyword.Vigilance)

    @Test
    fun envoyOfTheHammerForge() = givesItsKeywords("Envoy of the Hammer Forge", "{3}{R}", "Ox", "3/3", "{6}{R}",
        "Menace (This creature can't be blocked except by two or more creatures.)",
        "Enchanted creature gets +3/+3 and has menace.", 3, 3, Keyword.Menace)

    @Test
    fun cragpointNymph() = givesItsKeywords("Cragpoint Nymph", "{2}{R}", "Nymph", "2/2", "{5}{R}",
        "First strike",
        "Enchanted creature gets +2/+2 and has first strike.", 2, 2, Keyword.FirstStrike)

    // CR 510.3a; "you" is this permanent's controller (CR 109.5)
    @Test
    fun envoyOfTheFarTides() = bestowed("Envoy of the Far Tides", "{3}{U}", "Crab", "3/3", "{5}{U}",
        "Whenever this creature or enchanted creature deals combat damage to a player, draw a card.",
        "Enchanted creature gets +3/+3.",
        rest = listOf(
            triggered(on(EventPattern.Damage(selfOrEnchanted, RecipientFilter(players = PlayerFilter.Any), combat = true)), draw(1)),
            enchantedCreature(pt(3, 3)),
        ))
}
