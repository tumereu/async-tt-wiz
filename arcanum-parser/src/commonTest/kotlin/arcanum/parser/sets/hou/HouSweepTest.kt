package arcanum.parser.sets.hou

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HOU sweep: siblings of the set's parser fixes: what "that creature" and "it was" name after a pick (CR 608.2c), and short names (CR 201.5). */
class HouSweepTest {
    private fun model(text: String, name: String = "Housw Model", type: String = "Creature — Bear"): String {
        val face = OracleParser.parse(OracleCard(name, "{1}", type, text, "2", "2"))
        assertTrue(face.abilities.none { it is Ability.Unparsed }, "unread: $text")
        // without the text itself
        return Regex(""""(text|span)":("(\\.|[^"\\])*"|\{[^{}]*\}),?""").replace(Json.encodeToString(arcanum.api.FaceDefinition.serializer(), face.copy(name = "")), "")
    }

    // CR 608.2c, 608.2h: in a trigger about this creature itself or about a step, "that creature" and "it was" are the creature just picked, whatever
    // was done to it; "this creature" is the one with the ability
    @Test
    fun whatWasJustPickedIsThatCreature() {
        val own = listOf(""""role":{"type":"after"}""", """"object-is","objects":{"type":"self"}""", """"copy","objects":{"type":"self"}""", """"role":{"type":"object"}""", """"role":{"type":"before"}""")
        for (text in listOf(
            "At the beginning of your upkeep, sacrifice another creature. If it was a Goblin, draw a card.",
            "When this creature enters, sacrifice another creature. You gain life equal to that creature's toughness.",
            "When this creature enters, sacrifice another permanent. If it was a token, draw a card.",
            "When this creature enters, return a creature you control to its owner's hand. If it was a Goblin, draw a card.",
            "When this creature enters, each opponent sacrifices a creature of their choice. If that creature was legendary, draw a card.",
            "When this creature dies, target opponent sacrifices a creature of their choice. If that creature was a token, draw a card.",
            "Whenever this creature attacks, you may sacrifice an artifact. If you do, create a token that's a copy of that artifact.",
            "When this creature enters, you may exile another creature you control. If you do, create a token that's a copy of that creature.",
            "When this creature enters, you may return another creature you control to its owner's hand. If you do, you gain life equal to that creature's toughness.",
            "When this creature enters, target player discards a card. This creature deals damage to that player equal to that card's mana value.",
            "When this creature enters, discard a card. If it was a land card, draw a card.",
            "When this creature enters, discard a card. If that card was a land card, draw a card.",
            "Whenever this creature attacks, mill a card. If it was a land card, draw a card.",
        )) model(text).let { m -> own.forEach { assertFalse(it in m, "$text\n$m") } }
    }

    // CR 608.2c, 608.2h: "it" is this creature, "that creature" the one returned, in one sentence
    @Test
    fun whereXIsThatCreaturesPowerAfterAReturn() {
        val ability = OracleParser.parse(OracleCard("Housw Returner", "{1}", "Creature — Bear", "When this creature enters, you may return another creature you control " +
            "to its owner's hand. If you do, it gets +X/+0 until end of turn, where X is that creature's power.", "2", "2")).abilities.single() as Ability.Triggered
        val model = Json.encodeToString(Ability.serializer(), ability)
        assertTrue(""""property":{"type":"power"},"objects":{"type":"bound"""" in model, model)
    }

    // CR 608.2c: a trigger about another object still means that one, and "this creature" stays itself
    @Test
    fun theTriggersOwnObjectKeepsItsName() {
        assertTrue(""""role":{"type":"after"}""" in model("Whenever another creature you control enters, you may sacrifice an artifact. If you do, put a +1/+1 counter on that creature."))
        val ability = OracleParser.parse(OracleCard("Housw Model", "{1}", "Creature — Bear",
            "When this creature enters, sacrifice another creature. Put a +1/+1 counter on this creature.", "2", "2")).abilities.single() as Ability.Triggered
        assertEquals(Objects.Self, ((ability.instructions.steps.last() as Step.Do).effect as Effect.PutCounters).objects)
    }

    // CR 201.5b: a legendary card's short name, capitalized, names it wherever "this creature" would
    @Test
    fun aShortNameReadsLikeThisCreature() {
        for (text in listOf(
            "When ~ enters, ~ deals 3 damage to any target.",
            "When ~ enters, ~ deals 2 damage to each opponent and each creature they control.",
            "When ~ enters, ~ deals 2 damage to each creature and each planeswalker.",
            "When ~ enters, ~ deals 2 damage to target creature and 1 damage to that creature's controller.",
            "When ~ enters, ~ deals damage equal to its power to target creature.",
            "When ~ enters, ~ fights up to one target creature you don't control.",
            "When ~ enters, you may have ~ deal 2 damage to target creature.",
            "When ~ enters, you may sacrifice another creature. When you do, ~ deals 3 damage to any target.",
            "When ~ enters, target creature with power less than or equal to ~'s power can't block this turn.",
            "Whenever ~ attacks, ~ gets +1/+1 until end of turn for each other attacking creature.",
            "Whenever ~ attacks, ~ deals 1 damage to target opponent or planeswalker.",
            "{T}: ~ deals 1 damage to any target.",
            "{T}: ~ deals 4 damage divided as you choose among any number of target creatures.",
            "At the beginning of your end step, if you control another creature, ~ deals 1 damage to each opponent.",
        )) assertEquals(model(text.replace("~", "this creature").replaceSentenceStart()), model(text.replace("~", "Hoswen"), "Hoswen, the Red Duke", "Legendary Creature — Bear")
            .replace(""""supertypes":[{"type":"legendary"}],""", ""), text)
    }

    private fun String.replaceSentenceStart(): String = replace(Regex("""(^|\. |: )this creature""")) { it.groupValues[1] + "This creature" }
}
