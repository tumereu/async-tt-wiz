package arcanum.parser.sets.m19

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.DamageOccurrence
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * M19 chunk 04: lands and creatures that enter tapped, with counters, as a copy or after a colour choice. The cards are invented, with
 * the real cards' oracle text.
 */
class M19Chunk04ReplacementTest {
    /** A land of the two-colour cycle: "This land enters tapped." and "{T}: Add {A} or {B}." */
    private fun tapland(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither(a, b),
    )

    // CR 614.1c, 614.12 (enters tapped), 106.1 (one mana of either colour)
    @Test
    fun cinderBarrens() = tapland("Ashsmoke Flats", "B", "R")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun forsakenSanctuary() = tapland("Hollowed Chapelground", "W", "B")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun foulOrchard() = tapland("Rotbough Grove", "B", "G")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun highlandLake() = tapland("Craggy Tarn", "U", "R")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun meanderingRiver() = tapland("Winding Shallows", "W", "U")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun stoneQuarry() = tapland("Chiselstone Pit", "R", "W")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun submergedBoneyard() = tapland("Drowned Ossuary", "U", "B")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun timberGorge() = tapland("Splintered Ravine", "R", "G")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun tranquilExpanse() = tapland("Placid Meadowland", "G", "W")

    // CR 614.1c, 614.12, 106.1
    @Test
    fun woodlandStream() = tapland("Mossbank Brook", "G", "U")

    // CR 614.12, 614.1c (a colour chosen as it enters), 607.2a (the chosen colour), 601.2i (a cast trigger)
    @Test
    fun diamondMare() = card(
        name = "Prismhoof Steed",
        cost = "{2}",
        type = "Artifact Creature — Horse",
        pt = "1/3",
        text = """
            As this creature enters, choose a color.
            Whenever you cast a spell of the chosen color, you gain 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.Color(), bind = "color", chooser = Players.You, remember = true)))))),
        triggered(youCast(and(spellFilter, ObjectFilter.OfColor(ColorRef.Remembered("color")))), gainLife(1)),
    )

    // CR 614.1c, 614.12 (a creature that enters tapped)
    @Test
    fun diregrafGhoul() = card(
        name = "Gravemire Shambler",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "This creature enters tapped.",
    ) parsesTo abilities(
        entersTapped,
    )

    // CR 107.3m, 614.1c (enters with X counters), 509.1b (blocking restriction), 120.3, 603.2 (dealt damage: that many counters)
    @Test
    fun hungeringHydra() = card(
        name = "Gnawing Hydra",
        cost = "{X}{G}",
        type = "Creature — Hydra",
        pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            This creature can't be blocked by more than one creature.
            Whenever this creature is dealt damage, put that many +1/+1 counters on it. (It must survive the damage to get the counters.)
        """,
    ) parsesTo abilities(
        entersWith(p1p1, Value.CastX(of = Objects.Self)),
        static(Mechanic.MaximumBlockers(1)),
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            counters(Objects.EventObject(EventRole.Object), Value.EventAmount)),
    )

    // CR 707.9, 614.1c (enters as a copy), 614.12, 707.5 (a choice: may enter as itself)
    @Test
    fun mirrorImage() = card(
        name = "Glassmirror Mimic",
        cost = "{2}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/0",
        text = "You may have this creature enter as a copy of a creature you control.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(of = and(creature, you), optional = true)))),
    )

    // CR 614.1c (enters tapped), 603.6a, 118.12 (sacrifice unless you pay), 106.1 (any colour)
    @Test
    fun ruptureSpire() = card(
        name = "Fractured Obelisk",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, sacrifice it unless you pay {1}.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf,
            Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Sacrifice(Objects.Self, by = Players.You))))),
        activated(cost(tap), add(anyOneColor(1))),
    )

    // CR 614.1c, 122.6 (enters with counters), 602.1a (removing a counter is a cost), 701.8a, 608.2h (its controller as it last
    // existed creates the token), 602.5d (activate only as a sorcery)
    @Test
    fun transmogrifyingWand() = card(
        name = "Oxbinding Rod",
        cost = "{3}",
        type = "Artifact",
        text = """
            This artifact enters with three charge counters on it.
            {1}, {T}, Remove a charge counter from this artifact: Destroy target creature. Its controller creates a 2/4 white Ox creature token. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        entersWith(CounterKind.Named("charge"), n(3)),
        activated(cost(mana("{1}"), tap, CostPart.RemoveCounters(kind = CounterKind.Named("charge"), amount = n(1), from = CostObjects.Self)),
            destroy(target("creature")),
            doing(Effect.CreateToken(creatureToken("Ox", listOf(Color.White), 2, 4), n(1), Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature)), rules = asSorcery),
    )
}
