package arcanum.parser.sets.bng

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.api.SharedQuality
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods sweep: "cards exiled with this creature": the engine reads only those still in exile ([Objects.Remembered]). */
class BngSweepTest {
    // CR 607.2a: the cards the other ability exiled; that they must still be in exile is in the engine's BngSweepScenariosTest
    @Test
    fun relicHoarder() = card(
        name = "BngSweep Relic Hoarder",
        cost = "{G}{G}",
        type = "Creature — Raccoon Scout",
        pt = "3/3",
        text = """
            As long as there are four or more card types among cards exiled with this creature, it gets +4/+4 and has trample.
            {1}: Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        static(pt(4, 4), has(Keyword.Trample), condition = Condition.Compare(
            Value.CountDistinct(Objects.Remembered("exiled"), SharedQuality.CardType), Comparison.AtLeast, n(4))),
        activated(cost(mana("{1}")),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )
}
