package arcanum.parser.sets.akh

import arcanum.api.ActivationRules
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.PlayerFilter
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Timing
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 09: replacement effects of tokens and counters, and permanents that enter tapped. Invented names, the real cards' oracle text. */
class AkhChunk09ReplacementTest {
    // CR 614.1a, 614.16
    @Test
    fun anointedProcession() = card(
        name = "Twinned Pilgrimage",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "If an effect would create one or more tokens under your control, it creates twice that many of those tokens instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CreateToken(you), modify = listOf(Modification.MultiplyAmount(2)))),
    )

    // CR 614.1a, 122.6
    @Test
    fun vizierOfRemedies() = card(
        name = "Balm Vizier",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "2/1",
        text = "If one or more -1/-1 counters would be put on a creature you control, that many -1/-1 counters minus one are put on it instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CountersPut(and(creature, you), m1m1), modify = listOf(Modification.AddAmount(n(-1))))),
    )

    // CR 614.1d; CR 602.5d; CR 113.6m: no zone is stated, so the engine works out that it functions only in the graveyard
    // (played in AkhChunk09ReplacementScenariosTest); "one or fewer cards in hand" is not two or more
    @Test
    fun dreadWanderer() = card(
        name = "Duskroad Jackal",
        cost = "{B}",
        type = "Creature — Zombie Jackal",
        pt = "2/1",
        text = """
            This creature enters tapped.
            {2}{B}: Return this card from your graveyard to the battlefield. Activate only as a sorcery and only if you have one or fewer cards in hand.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(manaCost("{2}{B}"), move(Objects.Self, Zone.Battlefield, postBind = "returned"),
            rules = ActivationRules(timing = Timing.Sorcery, activatedBy = PlayerFilter.You,
                condition = Condition.Not(Condition.Exists(and(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 2)))),
    )

    /** "This land enters tapped." and "{T}: Add {A} or {B}." (CR 614.1d, 605.1a). */
    private fun tappedLand(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    // CR 614.1d
    @Test
    fun cinderBarrens() = tappedLand("Scorched Fen Road", "B", "R")

    // CR 614.1d
    @Test
    fun forsakenSanctuary() = tappedLand("Defiled Chapel", "W", "B")

    // CR 614.1d
    @Test
    fun foulOrchard() = tappedLand("Rotting Grove", "B", "G")

    // CR 614.1d
    @Test
    fun highlandLake() = tappedLand("Upland Mere", "U", "R")

    // CR 614.1d
    @Test
    fun meanderingRiver() = tappedLand("Meltwater Bend", "W", "U")

    // CR 614.1d
    @Test
    fun stoneQuarry() = tappedLand("Hewnstone Pit", "R", "W")

    // CR 614.1d
    @Test
    fun submergedBoneyard() = tappedLand("Flooded Catafalque", "U", "B")

    // CR 614.1d
    @Test
    fun timberGorge() = tappedLand("Lumber Ravine", "R", "G")

    // CR 614.1d
    @Test
    fun tranquilExpanse() = tappedLand("Hushed Meadowland", "G", "W")

    // CR 614.1d
    @Test
    fun woodlandStream() = tappedLand("Sylvan Brooklet", "G", "U")
}
