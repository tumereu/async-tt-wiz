package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Comprehensive Rules review fixes, lane 2 batch 62: "that card" after exiling a permanent is the card in exile (CR 400.7, 712.8a). Invented cards. */
class Reaudit2CrFixes62Test {
    private fun copy(text: String): Pair<String?, TokenSpec.CopyOf> {
        val steps = OracleParser.parse(OracleCard(name = "Echoing Notion P62", manaCost = "{4}{G}", typeLine = "Sorcery", text = text)).abilities
            .filterIsInstance<Ability.Spell>().single().instructions.steps.map { (it as Step.Do).effect }
        return steps.filterIsInstance<Effect.Move>().single().postBind to (steps.filterIsInstance<Effect.CreateToken>().single().token as TokenSpec.CopyOf)
    }

    // CR 712.8a, 707.2
    @Test
    fun thatCardIsTheOneInExile() = assertEquals("exiled" to TokenSpec.CopyOf(Objects.Bound("exiled"), asCard = true),
        copy("Exile target land. Create a token that's a copy of that card."))

    // CR 608.2h: "that land" and "it" are the permanent as it last existed
    @Test
    fun thatPermanentIsWhatItWas() = listOf("that permanent", "it").forEach { assertEquals(false, copy("Exile target land. Create a token that's a copy of $it.").second.asCard, it) }

    // A card from a graveyard is the same card wherever it is read
    @Test
    fun aCardFromAGraveyardReadsAsBefore() = assertEquals(false, copy("Exile target creature card from your graveyard. Create a token that's a copy of that card.").second.asCard)
}
