package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 51: cards one instruction puts into the library and into the graveyard go there at once: a shuffle that
 * replaces a card going to the graveyard leaves the library's out (CR 701.24g).
 */
class ReauditCr51Test {
    private val seen = Objects.Bound("seen")
    private val rest = Objects.Except(seen, Objects.Bound("toHand"))

    private fun moves(text: String): List<Effect.Move> {
        val spell = OracleParser.parse(OracleCard("Quiet Sorting C51", "{1}{U}", "Sorcery", text)).abilities.single() as? Ability.Spell ?: fail(text)
        return spell.instructions.steps.mapNotNull { (it as? Step.Do)?.effect as? Effect.Move }.filter { it.to.zone != Zone.Hand }
    }

    // CR 701.24g: in either order written
    @Test
    fun oneOnTheBottomAndOneIntoTheGraveyard() {
        val look = "Look at the top three cards of your library. Put one of those cards into your hand,"
        val bottom = Destination(Zone.Library, libraryPosition = -1)
        val last = Objects.Except(rest, Objects.Bound("toGraveyard"))
        assertEquals(listOf(Effect.Move(Objects.Bound("toGraveyard"), Destination(Zone.Graveyard), keptOnTop = last), Effect.Move(last, bottom)),
            moves("$look one into your graveyard, and one on the bottom of your library."))
        val first = Objects.Bound("toBottom")
        assertEquals(listOf(Effect.Move(Objects.Except(rest, first), Destination(Zone.Graveyard), keptOnTop = first), Effect.Move(first, bottom)),
            moves("$look one on the bottom of your library, and one into your graveyard."))
    }

    // CR 701.24g; the rest on the bottom isn't shuffled (as before the fix)
    @Test
    fun someOnTopAndTheRestElsewhere() {
        val kept = Objects.Bound("kept")
        fun keptOnTop(rest: String) = moves("Look at the top three cards of your library. Put up to two of them on top of your library and the rest $rest.").map { it.keptOnTop }
        assertEquals(listOf(kept, null), keptOnTop("into your graveyard"))
        assertEquals(listOf<Objects?>(null, null), keptOnTop("on the bottom in a random order"))
    }
}
