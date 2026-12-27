package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Comprehensive Rules review fixes, lane 2 batch 30: doubling a power uses a negative one (CR 107.1b, 701.10c), "+X/+X, where X is its power"
 * doesn't, so their models differ. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes30Test {
    private val power = Value.Of(NumericProperty.Power, target("creature"), Combine.Single)
    private fun gets(mechanic: Mechanic) = Step.Do(Effect.ApplyMechanics(listOf(mechanic), Affected.Objects(target("creature")), Duration.EndOfTurn))

    // CR 701.10b, c
    @Test
    fun doublingIsMarked() = card(
        name = "Burst of Fury P30", cost = "{G}", type = "Sorcery",
        text = "Double the power of target creature until end of turn.",
    ) parsesTo abilities(
        spell(gets(Mechanic.ModifyPowerToughness(power, Value.Fixed(0), multiplied = true)), targets = listOf(slot("creature", creature))),
    )

    // CR 107.1b
    @Test
    fun getsItsPowerIsNot() = card(
        name = "Matching Blow P30", cost = "{G}", type = "Sorcery",
        text = "Target creature gets +X/+0 until end of turn, where X is its power.",
    ) parsesTo abilities(
        spell(gets(Mechanic.ModifyPowerToughness(power, Value.Fixed(0))), targets = listOf(slot("creature", creature))),
    )
}
