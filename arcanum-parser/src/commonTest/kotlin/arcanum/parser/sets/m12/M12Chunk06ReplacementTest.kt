package arcanum.parser.sets.m12

import arcanum.api.CardType
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 06: permanents that enter in some way. The chunk's other cards have their texts tested elsewhere: Adaptive Automaton and
 * Rusted Sentinel under FDN, Djinn of Wishes under M19, Phantasmal Image under VCUBE, Primordial Hydra under M13 and the five lands under TDM.
 */
class M12Chunk06ReplacementTest {
    // CR 122.6a, 118.3 (a counter as a cost), 205.3m (a Pentavite by its creature type)
    @Test
    fun pentarion() = card(
        name = "Pentarion",
        cost = "{7}",
        type = "Artifact Creature — Construct",
        pt = "0/0",
        text = """
            This creature enters with five +1/+1 counters on it.
            {1}, Remove a +1/+1 counter from this creature: Create a 1/1 colorless Pentavite artifact creature token with flying.
            {1}, Sacrifice a Pentavite: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(5))))),
        activated(
            cost(mana("{1}"), CostPart.RemoveCounters(p1p1, n(1), CostObjects.Self)),
            create(creatureToken("Pentavite", emptyList(), 1, 1, abilities = listOf(Keyword.Flying), types = listOf(CardType.Artifact, CardType.Creature))),
        ),
        activated(cost(mana("{1}"), sacrificeA(sub("Pentavite"))), counters(Objects.Self)),
    )
}
