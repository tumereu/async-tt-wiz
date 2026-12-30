package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Comprehensive Rules review fixes, lane 2 batch 58: the text a card adds to an overloaded spell it is spliced onto has "each" for every "target", also in a
 * "When you do" trigger and in a mode (CR 702.96a, 702.47c, 613.8a). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes58Test {
    private val splice = "Splice onto instant or sorcery {2}{R}"

    private fun abilities(name: String, text: String): List<Ability> =
        OracleParser.parse(OracleCard(name = name, manaCost = "{1}{R}", typeLine = "Instant", text = text)).abilities
    private fun overloaded(name: String, text: String): Instructions? = abilities(name, "$text\n$splice").filterIsInstance<Keyword.Splice>().single().overloaded
    private fun spell(name: String, text: String): Instructions = abilities(name, text).filterIsInstance<Ability.Spell>().single().instructions

    @Test
    fun aReflexiveTriggersTargetIsEach() = assertEquals(
        spell("Kindled Notion P58", "Draw a card. When you do, this spell deals 2 damage to each creature."),
        assertNotNull(overloaded("Kindled Notion P58", "Draw a card. When you do, this spell deals 2 damage to target creature.")))

    @Test
    fun aModesTargetIsEach() = assertEquals(
        spell("Forked Notion P58", "Choose one —\n• Destroy each artifact.\n• You gain 2 life.").modes!!.options.map { it.instructions },
        assertNotNull(overloaded("Forked Notion P58", "Choose one —\n• Destroy target artifact.\n• You gain 2 life.")).modes!!.options.map { it.instructions })

    // Nothing changes in a text without the word
    @Test
    fun aTextWithoutTargetsHasNoOtherText() = assertNull(overloaded("Plain Notion P58", "Draw a card."))
}
