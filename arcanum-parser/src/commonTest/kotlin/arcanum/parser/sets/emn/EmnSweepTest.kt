package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    // CR 608.2c, 702.33d: after a sentence with one target, "if it was kicked" asks about that target, in a spell, an activated ability and a trigger about
    // another object
    @Test
    fun ifItWasKickedAsksTheTargetOfTheSentenceBefore() {
        val target = Objects.Target("creature")
        val kicked = Condition.Paid(Keyword.Kicker.Kind, times = 1, of = target)
        fun last(a: Ability) = when (a) { is Ability.Spell -> a.instructions; is Ability.Activated -> a.instructions; is Ability.Triggered -> a.instructions; else -> error("$a") }.steps.last()
        fun condition(type: String, text: String) = (last(OracleParser.parse(OracleCard("Emn Sweep Kicked Probe", "{1}", type, text)).abilities.single()) as Step.If).condition
        assertEquals(kicked, condition("Instant", "Untap target creature. If it was kicked, draw a card."))
        assertEquals(kicked, condition("Instant", "Untap target creature. Draw a card if it was kicked."))
        assertEquals(kicked, condition("Instant", "Untap target creature. If it was kicked, it gets +2/+2 until end of turn."))
        assertEquals(Condition.Not(kicked), condition("Instant", "Untap target creature. If it wasn't kicked, draw a card."))
        assertEquals(kicked, condition("Creature — Human", "{T}: Untap target creature. If it was kicked, draw a card."))
        assertEquals(kicked, condition("Creature — Human", "Whenever another creature you control dies, untap target creature. If it was kicked, draw a card."))
        assertEquals(kicked, condition("Creature — Human", "When this creature enters, untap target creature. If it was kicked, draw a card."))
        assertEquals(Condition.CastFrom(null, target), condition("Instant", "Untap target creature. If it was cast, draw a card."))
    }

    // CR 608.2c: where the text leaves open whether "it" is the target or this object, or which target, it stays unread
    @Test
    fun ifItWasKickedIsUnreadWhereItMayBeEither() {
        fun unread(type: String, text: String) = assertTrue(OracleParser.parse(OracleCard("Emn Sweep Open Probe", "{1}", type, text)).abilities.any { it is Ability.Unparsed }, text)
        unread("Instant", "Kicker {2}\nUntap target creature. If it was kicked, draw a card.")
        unread("Creature — Human", "Kicker {2}\nWhen this creature enters, untap target creature. If it was kicked, draw a card.")
        unread("Creature — Human", "When this creature enters, untap target creature. If it was cast, draw a card.")
        unread("Instant", "Untap two target creatures. If it was kicked, draw a card.")
    }

    // CR 702.33d: about this permanent or spell itself it reads as before
    @Test
    fun ifItWasKickedAboutThisObjectStillReads() {
        val own = Condition.Paid(Keyword.Kicker.Kind, times = 1, of = Objects.Self)
        fun ability(type: String, text: String) = OracleParser.parse(OracleCard("Emn Sweep Own Probe", "{1}", type, "Kicker {2}\n$text")).abilities.last()
        assertEquals(own, (ability("Creature — Human", "When this creature enters, if it was kicked, untap target creature.") as Ability.Triggered).interveningIf)
        assertEquals(own, ((ability("Instant", "Untap target creature. If this spell was kicked, draw a card.") as Ability.Spell).instructions.steps.last() as Step.If).condition)
    }

    // CR 109.2b, 112.1: "a spell" of a cost, of any type, is on the Stack
    @Test
    fun aSpellExiledForACostIsOnTheStack() {
        val read = OracleParser.parse(OracleCard("Emn Sweep Spell Eater", "{1}", "Creature — Human", "Exile a spell you control: Draw a card.")).abilities.single() as Ability.Activated
        assertEquals(Zone.Stack, (read.cost.parts.single() as CostPart.Exile).from)
    }
}
