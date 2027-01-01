package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Step
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Comprehensive Rules review fixes, lane 2 batch 64: tokens of several kinds one instruction creates are created at once (CR 701.7a). Invented cards. */
class Reaudit2CrFixes64Test {
    private fun steps(text: String): List<Step> = OracleParser.parse(OracleCard(name = "Mixed Notion P64", manaCost = "{4}{G}", typeLine = "Sorcery", text = text)).abilities
        .filterIsInstance<Ability.Spell>().single().instructions.steps

    private fun List<Step>.created(): List<Int> = map { step -> if (step is Step.Simultaneously) step.steps.count { (it as Step.Do).effect is Effect.CreateToken } else if ((step as? Step.Do)?.effect is Effect.CreateToken) 1 else 0 }

    // CR 701.7a: one event, whatever else the sentence or the card does
    @Test
    fun oneInstructionCreatesThemTogether() = listOf(
        "Create a 2/2 white Knight creature token with vigilance, a 3/3 green Centaur creature token, and a 4/4 green Rhino creature token with trample." to listOf(3),
        "Create a 1/1 green Squirrel creature token and a Food token." to listOf(2),
        "Create a Treasure token and a 1/1 colorless Pilot creature token with \"This token crews Vehicles as though its power were 2 greater.\"" to listOf(2),
        "Draw a card. Create a 1/1 green Squirrel creature token and a Food token." to listOf(0, 2),
    ).forEach { (text, created) -> assertEquals(created, steps(text).created(), text) }

    // CR 608.2c: two instructions are done one after the other
    @Test
    fun twoInstructionsAreTwoEvents() = listOf("Create a Food token, then create a Treasure token.", "Create a Food token. Create a Treasure token.").forEach {
        assertEquals(listOf(1, 1), steps(it).created(), it) }

    // CR 701.3b, 603.12: the reflexive ability asks whether anything became attached
    @Test
    fun becameAttachedThisWay() {
        val (attach, then) = steps("Attach any number of target Equipment you control to target creature you control. When one or more Equipment become attached to that creature this way, that creature deals damage equal to its power to up to one target creature.")
        assertEquals("attached", (attach as Step.Pay).bind)
        assertEquals(Condition.Did("attached"), (then as Step.If).condition)
    }
}
