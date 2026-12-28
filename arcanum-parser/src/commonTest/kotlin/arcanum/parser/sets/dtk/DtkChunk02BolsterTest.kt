package arcanum.parser.sets.dtk

import arcanum.api.Combine
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Status
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 02: bolster (CR 701.39a). */
class DtkChunk02BolsterTest {
    private val eachOfYoursWithACounter: Objects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, 1)))

    // CR 107.3c: X is what the text defines, counted as the spell resolves; 611.2c
    @Test
    fun dawnlightTouch() = card(
        name = "Dawnlight Touch",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = "Bolster X, where X is the number of cards in your hand. Each creature you control with a +1/+1 counter on it gains trample until end of turn. (To bolster X, choose a creature with the least toughness among creatures you control and put X +1/+1 counters on it.)",
    ) parsesTo abilities(
        spell(
            bolster(Value.Count(Objects.Each(and(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            gains(eachOfYoursWithACounter, Keyword.Trample),
        ),
    )

    // CR 107.3a: with no "where X is", X is the number announced for the cost
    @Test
    fun swellingRanks() = card(
        name = "Swelling Ranks",
        cost = "{X}{G}",
        type = "Sorcery",
        text = "Bolster X.",
    ) parsesTo abilities(
        spell(bolster(Value.Announced(name = "X")), announced = listOf("X")),
    )

    // CR 603.6a
    @Test
    fun kiteMarshal() = card(
        name = "Kite Marshal",
        cost = "{4}{W}",
        type = "Creature — Bird Soldier",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, bolster(1)),
    )

    // CR 508.3a
    @Test
    fun roostCaptain() = card(
        name = "Roost Captain",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = """
            First strike
            Whenever this creature attacks, bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(attacksSelf, bolster(1)),
    )

    // CR 701.39a
    @Test
    fun elderscaleBoon() = card(
        name = "Elderscale Boon",
        cost = "{4}{G}",
        type = "Instant",
        text = "Bolster 4. (Choose a creature with the least toughness among creatures you control and put four +1/+1 counters on it.)",
    ) parsesTo abilities(
        spell(bolster(4)),
    )

    // CR 602.1
    @Test
    fun rootboundMemory() = card(
        name = "Rootbound Memory",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "{2}{W}: Bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        activated(manaCost("{2}{W}"), bolster(1)),
    )

    // CR 608.2c: in the order written; bolster targets nothing
    @Test
    fun lastingTriumph() = card(
        name = "Lasting Triumph",
        cost = "{4}{W}",
        type = "Instant",
        text = "Destroy target attacking or blocking creature. Bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            bolster(1),
            targets = listOf(slot("creature", and(or(ObjectFilter.HasStatus(Status.Attacking), ObjectFilter.HasStatus(Status.Blocking)), creature))),
        ),
    )

    // CR 613.4c: "other" than the enchanted creature, "you" the Aura's controller; 113.10: the granted ability is the creature's
    @Test
    fun radianceOfCommand() {
        val onOthers = Value.Of(NumericProperty.Counters(p1p1), Objects.Each(and(not(ObjectFilter.Is(enchanted)), creature, you)), Combine.Total)
        card(
            name = "Radiance of Command",
            cost = "{1}{W}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                Enchanted creature gets +1/+1 for each +1/+1 counter on other creatures you control.
                Enchanted creature has vigilance and "{W}, {T}: Bolster 1." (To bolster 1, choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)
            """,
        ) parsesTo abilities(
            enchant(creature),
            static(Mechanic.ModifyPowerToughness(onOthers, onOthers), affects = enchanted),
            static(has(Keyword.Vigilance, activated(cost(mana("{W}"), tap), bolster(1))), affects = enchanted),
        )
    }

    // CR 608.2c
    @Test
    fun plumeBanquet() = card(
        name = "Plume Banquet",
        cost = "{4}{G}",
        type = "Instant",
        text = "Destroy target creature with flying. Bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)",
    ) parsesTo abilities(
        spell(destroy(target("creature")), bolster(2), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 603.6a
    @Test
    fun dunewrightMage() = card(
        name = "Dunewright Mage",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        triggered(entersSelf, bolster(1)),
    )

    // CR 603.6a
    @Test
    fun scrublandForager() = card(
        name = "Scrubland Forager",
        cost = "{4}{G}",
        type = "Creature — Dog Scout",
        pt = "2/2",
        text = "When this creature enters, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)",
    ) parsesTo abilities(
        triggered(entersSelf, bolster(2)),
    )

    // CR 608.2c: in the order written, so the bolstered creature gets a second counter
    @Test
    fun scaleswornBlessing() = card(
        name = "Scalesworn Blessing",
        cost = "{3}{W}",
        type = "Instant",
        text = "Bolster 1, then put a +1/+1 counter on each creature you control with a +1/+1 counter on it. (To bolster 1, choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        spell(bolster(1), counters(eachOfYoursWithACounter)),
    )
}
