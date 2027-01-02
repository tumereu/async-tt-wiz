package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Re-audit CR fixes, batch 73: X in the other abilities of a permanent whose disguise or morph cost has an X is the one chosen for that cost (CR 702.37f, 702.168e). */
class ReauditCr73Test {
    private val x = Value.CastX(of = Objects.Self)

    private fun abilities(text: String): List<Ability> = OracleParser.parse(OracleCard("Deep Lurker C73", "{4}{G}", "Creature — Giant", text, "2", "2")).abilities

    // CR 702.168e, 708.11
    @Test
    fun asItIsTurnedFaceUpReadsTheXOfTheDisguiseCost() {
        val turned = abilities("Disguise {X}{G}{G}\nAs this creature is turned face up, put X +1/+1 counters on it.").last() as Ability.Static
        val steps = ((turned.mechanics.single() as Mechanic.Replacement).modify.single() as Modification.AsTurnedFaceUp).steps
        assertEquals(x, ((steps.single() as Step.Do).effect as Effect.PutCounters).amount)
    }

    // CR 702.37f
    @Test
    fun otherAbilitiesReadTheXOfTheMorphCost() {
        val dies = abilities("Morph {X}{G}\nWhen this creature dies, each opponent loses X life.").last() as Ability.Triggered
        assertEquals(x, ((dies.instructions.steps.single() as Step.Do).effect as Effect.LoseLife).amount)
        // the trigger on the turning itself reads that event's
        val turned = abilities("Morph {X}{G}\nWhen this creature is turned face up, you gain X life.").last() as Ability.Triggered
        assertEquals(Value.EventX, ((turned.instructions.steps.single() as Step.Do).effect as Effect.GainLife).amount)
    }

    // CR 107.3a: an ability activated for {X} has an X of its own
    @Test
    fun anAbilityWithAnXOfItsOwnKeepsIt() {
        val pump = abilities("Disguise {X}{G}\n{X}, {T}: You gain X life.").last() as Ability.Activated
        assertEquals(Value.Announced("X"), ((pump.instructions.steps.single() as Step.Do).effect as Effect.GainLife).amount)
    }
}
