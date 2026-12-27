package org.asyncttwiz.android

import arcanum.api.Color
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * STK-263 (owner, 2026-12-23): several different colours chosen together are one choice, its panel saying how many in words and that
 * they are picked by tapping, then OK.
 */
class ColorsChoiceTest {
    private fun colors(min: Int, max: Int, among: List<Color> = Color.all) = Decision.ChooseColors(DecisionId("c"), PlayerId("alice"), null, among, min, max)

    // STK-263: "Add two mana of different colors", "choose two colors": exactly two
    @Test fun twoColoursAreTwoDifferentOnes() {
        assertEquals("Choose two colours", choiceWhat(colors(2, 2)))
        assertEquals("Tap two different colours, then OK.", choiceHint(colors(2, 2), desktop = false))
        assertEquals("Click two different colours, then OK.", choiceHint(colors(2, 2), desktop = true))
    }

    // STK-263: "the color or colors of your choice": one to all five
    @Test fun oneOrMoreColours() {
        assertEquals("Choose one or more colours", choiceWhat(colors(1, 5)))
        assertEquals("Tap one or more colours, then OK.", choiceHint(colors(1, 5), desktop = false))
        // Fewer offered than the most it allows: still "or more"
        assertEquals("Choose one or more colours", choiceWhat(colors(1, 3, listOf(Color.White, Color.Blue, Color.Black))))
        assertEquals("Choose one to three colours", choiceWhat(colors(1, 3)))
    }

    // STK-287 (owner, 2026-12-27), CR 106.1b: a type of mana only where colourless is offered; every other colour question keeps its title
    @Test fun colourlessMakesItAChoiceOfAType() {
        val decision = Decision.ChooseColor(DecisionId("t"), PlayerId("alice"), null, listOf(Color.Green), colorless = true)
        assertEquals("Choose a type of mana", choiceWhat(decision))
        assertEquals("Choose a colour", choiceWhat(decision.copy(among = Color.all, colorless = false)))
    }

    // STK-181: the ability shown with the choice is the one naming a colour
    @Test fun theAbilityAskedAboutNamesTheColours() {
        val text = "Flying\n{T}: Target creature becomes the color or colors of your choice until end of turn."
        assertEquals("{T}: Target creature becomes the color or colors of your choice until end of turn.", askedAbilities(text, colors(1, 5)))
    }

    // STK-287, STK-181, CR 106.1b: a choice that offers colourless is of a type of mana: the ability shown with it is the one naming a type
    @Test fun theAbilityAskedAboutNamesTheTypeOfMana() {
        val color = "As this enchantment enters, choose a color."
        val type = "Whenever you tap a land for mana, add one mana of any type that land produced."
        val decision = Decision.ChooseColor(DecisionId("t"), PlayerId("alice"), null, listOf(Color.Green), colorless = true)
        assertEquals(type, askedAbilities("$color\n$type", decision))
        assertEquals(color, askedAbilities("$color\n$type", decision.copy(among = Color.all, colorless = false)))
    }
}
