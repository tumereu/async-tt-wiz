package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** SOI sweep: wordings beside the rules the set's fixes changed, read as themselves. */
class SoiSweepTest {
    private fun steps(text: String, type: String = "Sorcery"): List<Step> = when (val a =
        OracleParser.parse(OracleCard("Soi Sweep Reader", "{1}", type, text, "1/1".takeIf { "Creature" in type })).abilities.single()) {
        is Ability.Triggered -> a.instructions.steps
        is Ability.Spell -> a.instructions.steps
        is Ability.Activated -> a.instructions.steps
        else -> error("$text read as $a")
    }
    private val elf = "Creature — Elf"
    private fun anyOf(bind: String, kind: ObjectFilter) = Condition.Compare(Value.Count(Objects.Where(Objects.Bound(bind), kind)), Comparison.AtLeast, n(1))
    private fun isOne(bind: String, kind: ObjectFilter) = Condition.ObjectMatches(Objects.Bound(bind), kind)
    private fun ifStep(text: String, type: String = "Sorcery"): Step.If = steps(text, type).filterIsInstance<Step.If>().single()

    // CR 109.2, 608.2i: words without "card" mean the permanents as they last were, whatever the exile took: all of a kind, one chosen, a target
    @Test
    fun permanentsExiledThisWayAreAsTheyWere() {
        val was = anyOf("permanents exiled this way", sub("Pirate"))
        listOf("Exile all creatures.", "Exile all artifacts and creatures.", "Choose a creature you control and exile it.", "Exile up to two target creatures.").forEach { exile ->
            val read = steps("$exile If a Pirate was exiled this way, draw a card.")
            assertEquals("permanents exiled this way", read.firstNotNullOf { (it as? Step.Do)?.effect as? Effect.Move }.arrivedBind, exile)
            assertEquals(ifThen(was, draw(1)), read.last(), exile)
        }
        assertEquals(listOf(doing(Effect.Move(Objects.Each(creature), Destination(Zone.Exile), arrivedBind = "permanents exiled this way")), ifThen(was, draw(1))),
            steps("Exile all creatures. If at least one Pirate was exiled this way, draw a card."))
    }

    // CR 608.2c: "a … was exiled (sacrificed) this way" of several: any one of them
    @Test
    fun anyOneOfSeveralIsEnough() {
        assertEquals(anyOf("exiled", land), ifStep("Exile the top three cards of your library. If a land card was exiled this way, draw a card.").condition)
        assertEquals(anyOf("sacrificed", sub("Pirate")),
            ifStep("Each player sacrifices a creature of their choice. If a Pirate was sacrificed this way, draw a card.").condition)
        assertEquals(anyOf("sacrificed", sub("Pirate")),
            ifStep("{T}, Sacrifice two creatures: Draw a card. If a Pirate was sacrificed this way, you gain 2 life.", elf).condition)
        assertEquals(anyOf("permanents sacrificed this way", sub("Pirate")),
            ifStep("Sacrifice any number of creatures. If a Pirate was sacrificed this way, draw a card.").condition)
    }

    // CR 608.2c, 608.2h: life for each of one kind destroyed counts that kind, as each last was
    @Test
    fun lifeForEachOfAKindDestroyedCountsTheKind() {
        fun read(all: ObjectFilter, kind: ObjectFilter) = listOf(doing(Effect.Destroy(Objects.Each(all), preBind = "destroyed")),
            doing(Effect.GainLife(arcanum.api.Players.You, Value.Times(Value.Count(Objects.Where(Objects.Bound("destroyed"), kind)), 1))))
        assertEquals(read(creature, sub("Pirate")), steps("Destroy all creatures. You gain 1 life for each Pirate destroyed this way."))
        assertEquals(read(or(artifact, creature), creature), steps("Destroy all artifacts and creatures. You gain 1 life for each creature destroyed this way."))
    }

    // CR 109.2, 608.2c: "it's an Elf card" is about the card just found, milled, discarded or drawn, in every kind of ability and never this permanent
    @Test
    fun itIsTheCardJustNamed() {
        val elfCard = sub("Elf")
        val anyMilled = arcanum.api.Condition.Compare(arcanum.api.Value.Count(Objects.Where(Objects.Bound("milled"), elfCard)), arcanum.api.Comparison.AtLeast,
            arcanum.api.Value.Fixed(1))
        val find = "search your library for a creature card, reveal it, put it into your hand, then shuffle."
        val gain = "If it's an Elf card, you gain 2 life."
        listOf("When this creature enters,", "When this creature dies,", "Whenever this creature attacks,", "Whenever another creature enters,").forEach { trigger ->
            assertEquals(ifThen(isOne("put found", elfCard), gainLife(2)), ifStep("$trigger $find $gain", elf), trigger)
            // cr 65, CR 701.17d: any one of the cards, when a replacement made the one milled several
            assertEquals(ifThen(anyMilled, gainLife(2)), ifStep("$trigger mill a card. $gain", elf), trigger)
            assertEquals(ifThen(isOne("discarded", elfCard), gainLife(2)), ifStep("$trigger discard a card. $gain", elf), trigger)
            assertEquals(ifThen(isOne("drawn", elfCard), gainLife(2)), ifStep("$trigger draw a card and reveal it. $gain", elf), trigger)
        }
        assertEquals(isOne("put found", elfCard), ifStep("${find.replaceFirstChar { it.uppercase() }} $gain").condition)
        assertEquals(isOne("put found", elfCard), ifStep("{T}: ${find.replaceFirstChar { it.uppercase() }} $gain", elf).condition)
        assertEquals(isOne("put found", elfCard), ifStep("Whenever another creature enters, $find If that card is an Elf card, you gain 2 life.", elf).condition)
        assertEquals(isOne("discarded", elfCard), ifStep("Whenever another creature enters, you may discard a card. $gain", elf).condition)
    }

    // CR 608.2c, 608.2h: what "it" was, and "its" power, after an object chosen and sacrificed or returned: that object's, in abilities as in spells; "this
    // creature deals damage equal to its power" keeps its own
    @Test
    fun itIsTheObjectJustSacrificed() {
        // the name the HOU sweep's rule for "If it was" gives the creature as it is sacrificed or returned
        assertEquals(isOne("picked", sub("Elf")), ifStep("When this creature enters, sacrifice another creature. If it was an Elf, draw a card.", elf).condition)
        assertEquals("picked", ((steps("When this creature enters, sacrifice another creature. If it was an Elf, draw a card.", elf)
            .first { (it as? Step.Do)?.effect is Effect.Sacrifice } as Step.Do).effect as Effect.Sacrifice).preBind)
        assertEquals(isOne("picked", sub("Elf")),
            ifStep("When this creature enters, return another creature you control to its owner's hand. If it was an Elf, draw a card.", elf).condition)
        val its = doing(Effect.GainLife(arcanum.api.Players.You, power(Objects.Bound("sacrificed"))))
        assertEquals(its, steps("When this creature enters, sacrifice another creature. You gain life equal to its power.", elf).last())
        assertEquals(its, steps("{T}: Sacrifice another creature. You gain life equal to its power.", elf).last())
        assertEquals(damage(power(Objects.Self), eachOpponent),
            steps("When this creature enters, sacrifice another creature. This creature deals damage equal to its power to each opponent.", elf).last())
    }
}
