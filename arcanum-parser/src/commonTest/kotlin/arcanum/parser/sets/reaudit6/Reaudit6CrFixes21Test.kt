package arcanum.parser.sets.reaudit6

import arcanum.api.CardType
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.parser.TypeLine
import kotlin.test.Test
import kotlin.test.assertEquals

/** Comprehensive Rules review fixes, lane 6 batch 21 (push 2026-12-22): type lines. */
class Reaudit6CrFixes21Test {
    private fun subtypes(line: String) = TypeLine.parse(line)!!.subtypes.map { it.name }

    // CR 205.3b, 205.3m: Time Lord is one creature type, wherever it stands; every other word is its own subtype
    @Test
    fun timeLordIsOneSubtype() {
        assertEquals(TypeLine.Parsed(listOf(Supertype.Legendary), listOf(CardType.Creature), listOf(Subtype("Time Lord"), Subtype("Doctor"))),
            TypeLine.parse("Legendary Creature — Time Lord Doctor"))
        assertEquals(listOf("Human", "Time Lord"), subtypes("Creature — Human Time Lord"))
        assertEquals(listOf("Time Lord"), subtypes("Creature — Time Lord"))
        assertEquals(listOf("Human", "Wizard"), subtypes("Creature — Human Wizard"))
        assertEquals(emptyList(), subtypes("Creature"))
    }
}
