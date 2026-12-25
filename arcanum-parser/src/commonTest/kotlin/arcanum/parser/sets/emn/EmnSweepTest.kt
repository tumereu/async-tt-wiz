package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * EMN sweep, siblings of "attach it" (chunk 10): "it" and "its" in an ability that never names this object are the object the trigger is about, or the target
 * the sentence before names, never this object (CR 603.2, 603.4, 608.2c).
 */
class EmnSweepTest {
    private fun instructions(text: String): Ability.Triggered = OracleParser.parse(OracleCard("Emn Sweep Probe", "{1}", "Creature — Human", text)).abilities.single() as Ability.Triggered

    private val power = { of: Objects -> Value.Of(NumericProperty.Power, of, Combine.Single) }
    private val it = Objects.EventObject(EventRole.Object)

    /** What "it" is in [text]'s condition, an intervening if or one in the effect. */
    private fun conditionOf(text: String): Condition = instructions(text).let { a -> a.interveningIf ?: (a.instructions.steps.last() as Step.If).condition }

    // CR 603.2, 608.2h: the sacrificed creature's power, the tapped one's, the one that got counters
    @Test
    fun itsPowerIsThatOfTheObjectOfAnyTrigger() {
        for (trigger in listOf("you sacrifice another creature", "another creature becomes tapped", "you put one or more +1/+1 counters on another creature",
            "another creature becomes untapped")) {
            val read = instructions("Whenever $trigger, draw cards equal to its power.")
            assertEquals(listOf<Step>(Step.Do(Effect.Draw(Players.You, power(it)))), read.instructions.steps, trigger)
        }
    }

    // CR 120.3, 603.2: the creature that became tapped deals the damage
    @Test
    fun theTappedCreatureDealsTheDamage() {
        val read = instructions("Whenever another creature becomes tapped, it deals 1 damage to any target.").instructions.steps.single() as Step.Do
        assertEquals(it, (read.effect as Effect.DealDamage).source)
    }

    // CR 603.4, 608.2c: a condition on "it", before the effect or after it, asks about the trigger's object
    @Test
    fun ifItIsAboutTheObjectOfTheTrigger() {
        val flying = ObjectFilter.HasKeyword(Keyword.Flying)
        val before = Objects.EventObject(EventRole.Before)
        val after = Objects.EventObject(EventRole.After)
        for ((trigger, role) in listOf("another creature you control enters" to after, "another creature you control dies" to before, "another creature you control attacks" to it,
            "another creature becomes tapped" to it, "another creature becomes blocked" to it, "you cast a creature spell" to it)) {
            assertEquals(Condition.ObjectMatches(role, flying), conditionOf("Whenever $trigger, draw a card if it has flying."), trigger)
            assertEquals(Condition.ObjectMatches(role, flying), conditionOf("Whenever $trigger, if it has flying, draw a card."), trigger)
        }
        assertEquals(Condition.Not(Condition.CastFrom(null, after)), conditionOf("Whenever another creature you control enters, if it wasn't cast, draw a card."))
        assertEquals(after, (conditionOf("Whenever another creature you control enters, draw a card if it was kicked.") as Condition.Paid).of)
    }

    // CR 608.2c: with this object named, "it" is still this object
    @Test
    fun ifThisObjectIsNamedItStaysThisObject() {
        assertEquals(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasKeyword(Keyword.Flying)),
            conditionOf("Whenever another creature you control dies, put a +1/+1 counter on this creature. Draw a card if it has flying."))
    }

    // CR 608.2c, 608.2h: after a sentence with one target, the next one's "its" and "if it" are the target's, in any kind of ability
    @Test
    fun itsIsTheTargetOfTheSentenceBefore() {
        val target = Objects.Target("creature")
        val activated = OracleParser.parse("Emn Sweep Probe", "{T}: Untap target creature. Draw cards equal to its power.").abilities.single() as Ability.Activated
        assertEquals<Step>(Step.Do(Effect.Draw(Players.You, power(target))), activated.instructions.steps.last())
        val cast = "Whenever you cast a noncreature spell, untap target creature you control."
        assertEquals<Step>(Step.Do(Effect.Draw(Players.You, power(target))), instructions("$cast Draw cards equal to its power.").instructions.steps.last())
        assertEquals(target, (conditionOf("$cast If it has flying, draw a card.") as Condition.ObjectMatches).objects)
        assertFalse(instructions("$cast You gain life equal to its toughness.").instructions.toString().contains("EventObject"))
    }

    // CR 109.2b, 112.1: "a spell" of a cost, of any type, is on the Stack
    @Test
    fun aSpellExiledForACostIsOnTheStack() {
        val read = OracleParser.parse(OracleCard("Emn Sweep Spell Eater", "{1}", "Creature — Human", "Exile a spell you control: Draw a card.")).abilities.single() as Ability.Activated
        assertEquals(Zone.Stack, (read.cost.parts.single() as CostPart.Exile).from)
    }
}
