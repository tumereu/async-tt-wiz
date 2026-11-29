package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 17: audit of Dawnhart Rejuvenator's "one mana of any color" (ManaKind.Choose with no colour list is all five, a false alarm). */
class MidChunk17AuditTest {
    // CR 106.1b, 605.1a, 119.1: a tap mana ability of one mana of any colour (colors = null: all five)
    @Test
    fun dawnhartRejuvenator() = card(
        name = "Dawnhart Rejuvenator", cost = "{3}{G}", type = "Creature — Human Warlock", pt = "2/4",
        text = """
            When this creature enters, you gain 3 life.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3)),
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )
}
