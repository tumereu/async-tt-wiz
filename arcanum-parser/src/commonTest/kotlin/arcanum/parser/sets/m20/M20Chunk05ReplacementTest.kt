package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 05: a creature that enters with a counter for each other creature its controller controls. */
class M20Chunk05ReplacementTest {
    // CR 614.1c (enters with counters), 122.1, 702.20 (vigilance)
    @Test
    fun squadCaptain() = card(
        name = "Standard Marshal M20",
        cost = "{4}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            This creature enters with a +1/+1 counter on it for each other creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        entersWith(p1p1, count(and(another, creature, you))),
    )
}
