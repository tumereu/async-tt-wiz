package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Step
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Comprehensive Rules review fixes, lane 2 batch 66: a reflexive "When it connives this way" asks whether it did (CR 603.12, 701.50e). Invented cards. */
class Reaudit2CrFixes66Test {
    // CR 603.12: whichever creature connives, and however much
    @Test
    fun whenItConnivesThisWayAsksWhetherItDid() = listOf(
        "Target creature you control connives. When it connives this way, draw a card.",
        "Target creature you control connives X, where X is the number of lands you control. When it connives this way, draw a card.",
        "Up to one target creature you control connives. When it connives this way, each opponent loses 2 life.",
    ).forEach { text ->
        val steps = OracleParser.parse(OracleCard(name = "Soft Rumor P66", manaCost = "{U}", typeLine = "Sorcery", text = text)).abilities
            .filterIsInstance<Ability.Spell>().single().instructions.steps
        val bind = steps.firstNotNullOf { ((it as? Step.Do)?.effect as? Effect.Action)?.bind }
        assertEquals(Condition.NonEmpty(bind), (steps.last() as Step.If).condition, text)
    }
}
