package arcanum.parser.sets.m20

import arcanum.api.Color
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Destination
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 01: twelve Auras ("Enchant creature" / "Enchant land" and what the enchanted permanent gets, has or does). */
class M20Chunk01EnchantTest {
    // CR 510.1c (damage assigned by toughness), 613.4c, 113.10 ("this creature" in the granted ability is the enchanted creature)
    @Test
    fun glovesOfDawn() = card(
        name = "Gloves of Dawn", cost = "{2}{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +0/+2 and assigns combat damage equal to its toughness rather than its power.
            Enchanted creature has "{2}{W}: Untap this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(0, 2), Mechanic.AssignsDamageByToughness, affects = enchanted),
        static(has(activated(cost(mana("{2}{W}")), untapIt(Objects.Self))), affects = enchanted),
    )

    // CR 303.4, 603.6a, 702.9a
    @Test
    fun seraphicPresent() = card(
        name = "Seraphic Present", cost = "{1}{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature has flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, draw(1)),
        static(has(Keyword.Flying), affects = enchanted),
    )

    // CR 702.8a (flash), 613.4c
    @Test
    fun wildSummons() = card(
        name = "Wild Summons", cost = "{2}{G}", type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(2, 2), affects = enchanted),
    )

    // CR 303.4, 605.1a (the granted mana ability), 106.1b: both mana are of the one chosen color
    @Test
    fun presentOfEden() = card(
        name = "Present of Eden", cost = "{2}{G}", type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, you gain 3 life.
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, gainLife(3)),
        static(has(activated(cost(tap), add(anyOneColor(2)))), affects = enchanted),
    )

    // CR 603.6a, 613.4c
    @Test
    fun dazzlingWard() = card(
        name = "Dazzling Ward", cost = "{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap target creature an opponent controls.
            Enchanted creature gets +1/+3.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
        static(pt(1, 3), affects = enchanted),
    )

    // CR 613.4c, 113.10, 602.1
    @Test
    fun toughShell() = card(
        name = "Tough Shell", cost = "{U}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +0/+2 and has "{T}: Draw a card, then discard a card."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(0, 2), has(activated(cost(tap), draw(1), discard(1))), affects = enchanted),
    )

    // CR 613.4c, 508.1c
    @Test
    fun frenziedWrath() = card(
        name = "Frenzied Wrath", cost = "{1}{R}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and can't block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted),
    )

    // CR 613.4c
    @Test
    fun elmenform() = card(
        name = "Elmenform", cost = "{2}{G}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+3.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 3), affects = enchanted),
    )

    // CR 508.1c, 509.1b
    @Test
    fun calmness() = card(
        name = "Calmness", cost = "{1}{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted),
    )

    // CR 502.3 (doesn't untap), 603.6a
    @Test
    fun slumberLock() = card(
        name = "Slumber Lock", cost = "{3}{U}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 603.10a (leaves-the-battlefield trigger looks back), 603.6c, 122.1b (the counter), 110.2 (under your control)
    @Test
    fun profaneContract() = card(
        name = "Profane Contract", cost = "{2}{B}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When enchanted creature dies, return that card to the battlefield under your control with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Do(Effect.Move(Objects.EventObject(EventRole.After),
                Destination(Zone.Battlefield, controller = arcanum.api.Players.You, counters = listOf(arcanum.api.CountersToPut(p1p1, n(1))))))),
    )

    // CR 111.1, 603.6a, 613.4c
    @Test
    fun houndPact() = card(
        name = "Hound Pact", cost = "{4}{G}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, create a 2/2 green Wolf creature token.
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
        static(pt(2, 2), affects = enchanted),
    )
}
