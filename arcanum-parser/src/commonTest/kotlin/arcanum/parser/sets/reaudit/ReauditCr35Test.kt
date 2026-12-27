package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Re-audit CR fixes, batch 35: a splice card's text with "target" replaced by "each", for an overloaded spell (CR 702.47c, 702.96a, 613.8a). */
class ReauditCr35Test {
    private fun abilitiesOf(text: String) = OracleParser.parse(OracleCard("Sprouting Verse C35", "{G}", "Instant", text)).abilities
    private val splice = "Splice onto instant or sorcery {G}"

    // CR 702.96a, b
    @Test
    fun aSpliceCardWithATargetHasItsTextForAnOverloadedSpell() {
        val overloaded = abilitiesOf("Target creature gets +2/+2 until end of turn.\n$splice").firstNotNullOf { it as? Keyword.Splice }.overloaded
        val printed = abilitiesOf("Each creature gets +2/+2 until end of turn.").filterIsInstance<Ability.Spell>().single().instructions
        assertEquals(printed, overloaded)
        assertTrue(printed.targets.isEmpty())
    }

    // CR 702.47c: without a target the text is the same either way
    @Test
    fun aSpliceCardWithoutTargetsNeedsNone() =
        assertEquals(null, abilitiesOf("Draw a card.\n$splice").firstNotNullOf { it as? Keyword.Splice }.overloaded)
}
