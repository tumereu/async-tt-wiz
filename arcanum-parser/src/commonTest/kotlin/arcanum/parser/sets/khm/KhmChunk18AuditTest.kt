package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 18: audit of cards read in earlier chunks. Invented names, the real cards' oracle text. */
class KhmChunk18AuditTest {
    // Audit (unsure, false alarm): the choose-filter is just the creature type; the engine adds "untapped" and "you control" to every
    // cost-object choice (the engine scenario plays opposing and tapped creatures being refused). CR 602.2b, 701.26a (tap), 106.1b
    @Test
    fun tapAnUntappedCreatureYouControlForAnyColor() = card(
        name = "Khm18 Mana Sentinel", cost = "{G}", type = "Creature — Elf Rogue", pt = "1/2",
        text = """
            Reach
            {T}, Tap an untapped creature you control: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )
}
