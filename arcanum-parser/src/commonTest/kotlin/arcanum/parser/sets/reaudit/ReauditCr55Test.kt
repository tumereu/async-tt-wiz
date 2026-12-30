package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 55: a keyword action "you" do for each opponent is the controller's, not that opponent's (CR 608.2c, 701.53a, 701.54a), and
 * subtypes spelled with a straight apostrophe, as on cards (CR 205.3m).
 */
class ReauditCr55Test {
    /** Who does each keyword action in the loops over players [text] reads as. */
    private fun doers(text: String): List<Pair<KeywordAction, Players?>> {
        val spell = OracleParser.parse(OracleCard("Quiet Bargain C55", "{1}{B}", "Sorcery", text)).abilities.single() as? Ability.Spell ?: fail("Unread: $text")
        fun actions(steps: List<Step>): List<Effect.Action> = steps.flatMap { step ->
            when (step) {
                is Step.Do -> listOfNotNull(step.effect as? Effect.Action)
                is Step.If -> actions(step.then) + actions(step.otherwise)
                is Step.ForEach -> actions(step.steps)
                else -> emptyList()
            }
        }
        return actions(spell.instructions.steps.filterIsInstance<Step.ForEach>()).map { it.action to it.by }
    }

    // CR 608.2c, 701.53a, 701.54a
    @Test
    fun whatYouDoForEachOpponentIsYours() {
        val incubate = KeywordAction.Incubate(Value.Fixed(2))
        assertEquals(listOf(incubate to Players.You), doers("Each opponent may discard a card. If they don't, you incubate 2."))
        assertEquals(listOf(KeywordAction.TheRingTemptsYou to Players.You), doers("Each opponent may discard a card. If they don't, the Ring tempts you."))
        assertEquals(listOf(incubate to Players.You), doers("For each opponent, you incubate 2 unless that player sacrifices a creature of their choice."))
        assertEquals(listOf(incubate to Players.You), doers("Each opponent discards a card. For each opponent who can't, you incubate 2."))
        assertEquals(listOf(incubate to Players.You),
            doers("Each opponent may sacrifice a creature of their choice. For each opponent who doesn't, that player loses 2 life and you incubate 2."))
    }

    // CR 701.16a: what the text has another player do is that player's
    @Test
    fun whatAnotherPlayerDoesIsTheirs() =
        assertEquals(listOf(KeywordAction.Investigate(Value.Fixed(1)) to null), doers("Destroy target creature. Its controller investigates."))

    // CR 205.3i, 205.3m
    @Test
    fun subtypesHaveAStraightApostrophe() {
        assertEquals(emptyList(), OracleParser.subtypes.filter { '’' in it })
        assertTrue(OracleParser.subtypes.containsAll(listOf("C'tan", "Shi'ar", "Urza's")))
    }
}
