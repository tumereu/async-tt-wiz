package arcanum.parser.sets.aer

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 11: a chosen creature type whose creatures enter with a counter, permanents entering tapped or with X counters, a reveal until a
 * cheap nonland card cast for free, library searches, and tapping and untapping. Invented names, the real oracle text. */
class AerChunk11ReplaceSearchTapTest {
    // CR 614.12a, 607.2d: the type is chosen as it enters and remembered; CR 614.1c: other creatures of that type enter with the counter
    @Test
    fun tinworkImpostor() = card(
        name = "Tinwork Impostor",
        cost = "{2}",
        type = "Artifact Creature — Shapeshifter",
        pt = "2/1",
        text = """
            As this creature enters, choose a creature type.
            This creature is the chosen type in addition to its other types.
            Each other creature you control of the chosen type enters with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(
            event = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))),
        )),
        static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Remembered("type")))),
        static(Mechanic.Replacement(
            event = EventPattern.ZoneChange(and(another, creature, you, ObjectFilter.Sub(SubtypeRef.Remembered("type"))), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))),
        )),
    )

    // CR 614.1d, 602.1a, 701.23a
    @Test
    fun guildlessChart() = card(
        name = "Guildless Chart",
        cost = "{1}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {T}, Sacrifice this artifact: Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap, sacrificeSelf), search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 614.1d, 605.1a
    @Test
    fun bogmistCauseway() = card(
        name = "Bogmist Causeway",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U} or {B}.
        """,
    ) parsesTo abilities(entersTapped, addEither("U", "B"))

    // CR 614.1d, 605.1a
    @Test
    fun hushleafExpanse() = card(
        name = "Hushleaf Expanse",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G} or {W}.
        """,
    ) parsesTo abilities(entersTapped, addEither("G", "W"))

    // CR 107.3m: the X of the spell it was; +1/+1 counters, not -1/-1; the last ability's cost is only the counter removed from itself
    @Test
    fun ratchetTrebuchet() = card(
        name = "Ratchet Trebuchet",
        cost = "{X}{X}",
        type = "Artifact Creature — Construct",
        pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            {4}: Put a +1/+1 counter on this creature.
            Remove a +1/+1 counter from this creature: It deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, Value.CastX(of = Objects.Self)),
        activated(manaCost("{4}"), counters(Objects.Self)),
        activated(cost(CostPart.RemoveCounters(p1p1, n(1), from = CostObjects.Self)), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 700.4, 701.20a, 608.2g: cast while the trigger resolves; whatever of the revealed cards is still in the library goes to the bottom
    @Test
    fun vaultboundSteward() = card(
        name = "Vaultbound Steward",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        pt = "3/3",
        text = "When this creature dies, reveal cards from the top of your library until you reveal a nonland card with mana value 3 or less. You may cast that card without paying its mana cost. Put all revealed cards not cast this way on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(diesSelf,
            doing(Effect.RevealUntil(and(nonland, manaValue(Comparison.AtMost, 3)), Players.You, n(1), reveal = true,
                foundBind = "found", restBind = "rest")),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
            doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), inZone(Zone.Library)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 110.4a: a permanent card is an artifact, battle, creature, enchantment, land or planeswalker card; CR 701.23a, not revealed (701.23e)
    @Test
    fun aetherspanGate() = card(
        name = "Aetherspan Gate",
        cost = "{6}",
        type = "Legendary Artifact",
        text = "{8}, {T}: Search your library for a permanent card, put it onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{8}"), tap), search(permanentCard), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 603.6a, 202.3: a mana value of exactly 3
    @Test
    fun medalkeeperMage() = card(
        name = "Medalkeeper Mage",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, you may search your library for an artifact card with mana value 3, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            search(and(artifact, manaValue(Comparison.Equal, 3)), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ), Players.You)),
    )

    // CR 701.26a
    @Test
    fun stillnessLattice() = card(
        name = "Stillness Lattice",
        cost = "{1}",
        type = "Artifact",
        text = "{2}, {T}: Tap target artifact or creature.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), tapIt(target("permanent")), targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 601.2i, 701.26b
    @Test
    fun contradictionDrive() = card(
        name = "Contradiction Drive",
        cost = "{5}",
        type = "Legendary Artifact",
        text = "Whenever you cast a spell, untap all nonland permanents you control.",
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Any), untapIt(Objects.Each(and(nonland, permanentFilter, you)))),
    )
}
