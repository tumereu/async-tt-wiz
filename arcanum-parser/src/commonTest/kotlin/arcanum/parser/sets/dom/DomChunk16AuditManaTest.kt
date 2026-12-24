package arcanum.parser.sets.dom

import arcanum.api.Effect
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Players
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Dominaria chunk 16: an audit doubt on a REPEAT card's mana. */
class DomChunk16AuditManaTest {
    // CR 106.1b, 605.1a: "three mana of any one color" is one colour chosen once for all three (combination = false); the audit's doubt
    // (each could be a different colour) is a false alarm: that reading is "in any combination of colors" (combination = true)
    @Test
    fun gildedLotus() = card(
        name = "Gilded Corolla",
        cost = "{5}",
        type = "Artifact",
        text = "{T}: Add three mana of any one color.",
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(3), colors = null, combination = false)), Players.You))),
    )
}
