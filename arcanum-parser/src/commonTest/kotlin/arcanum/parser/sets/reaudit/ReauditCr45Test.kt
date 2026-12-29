package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 45: "each card exiled this way" after an exile of permanents is the cards among them: both of a melded permanent, no token
 * (CR 713.8e, 111.6); after an exile from another zone it stays all that was exiled.
 */
class ReauditCr45Test {
    private val cards = Objects.Where(Objects.Bound("exiled"), ObjectFilter.Category(ObjectCategory.Card))

    private fun assertCounts(text: String, expected: Objects) {
        val spell = OracleParser.parse(OracleCard("Quiet Tally C45", "{3}{W}", "Sorcery", text)).abilities.single() as? Ability.Spell ?: fail(text)
        val count = when (val effect = (spell.instructions.steps.last() as? Step.Do)?.effect) {
            is Effect.GainLife -> (effect.amount as Value.Times).value
            is Effect.CreateToken -> effect.count
            is Effect.AddMana -> (effect.mana.kind as ManaKind.Fixed).times
            else -> fail("$text: ${spell.instructions.steps}")
        }
        assertEquals(Value.Count(expected), count, text)
    }

    // CR 713.8e, 111.6
    @Test
    fun eachCardOfExiledPermanents() {
        assertCounts("Exile all creatures. You gain 1 life for each card exiled this way.", cards)
        assertCounts("Exile target creature. You gain 1 life for each card exiled this way.", cards)
        assertCounts("Exile all creatures. Create a 1/1 white Spirit creature token with flying for each card exiled this way.", cards)
        assertCounts("Exile all creatures. Add {R} for each card exiled this way.", cards)
    }

    // CR 400.7 (right before the fix too)
    @Test
    fun eachCardExiledFromAGraveyard() {
        assertCounts("Exile all cards from all graveyards. You gain 1 life for each card exiled this way.", Objects.Bound("exiled"))
        assertCounts("Exile all creature cards from target player's graveyard. You gain 3 life for each card exiled this way.", Objects.Bound("exiled"))
    }
}
