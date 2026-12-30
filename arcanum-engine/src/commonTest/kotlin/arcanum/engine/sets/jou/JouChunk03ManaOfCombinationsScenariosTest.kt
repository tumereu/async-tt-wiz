package arcanum.engine.sets.jou

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.decision.ManaUse
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * JOU chunk 03: "Whenever enchanted land is tapped for mana, its controller adds an additional two mana in any combination of colors" (CR 605.1b): a
 * color for each of the two (CR 106.1), in what the payment search finds as well as by hand.
 */
class JouChunk03ManaOfCombinationsScenariosTest {
    private fun revelry(name: String) = Cards.invent(name, "{3}{G}", "Enchantment — Aura",
        "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional two mana in any combination of colors.")
    private val revelry = revelry("Bazaar Revelry")
    private val nightRevelry = revelry("Jou3 Night Revelry")
    private val signet = Cards.invent("Jou3 Seal of Two", "{2}", "Artifact", "{1}, {T}: Add {W}{U}.")
    private fun rite(name: String, cost: String) = Cards.invent("Jou3 $name Rite", cost, "Instant", "You gain 1 life.")
    private val greenBlueRed = rite("Temur", "{G}{U}{R}")
    private val greenBlueBlue = rite("Simic", "{G}{U}{U}")
    private val blueRedWhite = rite("Jeskai", "{U}{R}{W}")
    private val fourColors = rite("Nephilim", "{G}{U}{R}{W}")
    private val fiveColors = rite("Prism", "{W}{U}{B}{R}{G}")
    private val sixMana = rite("Greater Prism", "{W}{U}{B}{R}{G}{G}")

    private fun Scenario.enchantedForest(vararg auras: String = arrayOf(revelry)) {
        alice.battlefield("Forest", *auras)
        auras.forEach { attach(it, "Forest") }
    }
    private fun Scenario.colors() = alice.pool.map { it.color }

    // CR 601.2g, 605.4a: one Forest pays {G}{U}{R} and {G}{U}{U}; not a cost without {G}, nor one of four mana. The suggested payment pays
    @Test
    fun twoColorsOfOneTriggerPay() {
        for (spell in listOf(greenBlueRed, greenBlueBlue)) scenario {
            enchantedForest()
            alice.hand(greenBlueRed, greenBlueBlue, blueRedWhite, fourColors)
            assertEquals(setOf<String?>(greenBlueRed, greenBlueBlue), castable().toSet())
            alice.casts(spell)
            assertEquals(null, pending)
            assertEquals(1, state.stack.size, "the triggered mana ability never went on the Stack (CR 605.3b)")
            assertEquals(emptyList(), colors(), "all three spent")
        }
    }

    // CR 603.2, 605.4a: two such Auras on one land: each adds two mana of its own colors
    @Test
    fun twoTriggersMakeFourColors() = scenario {
        enchantedForest(revelry, nightRevelry)
        alice.hand(fiveColors, sixMana)
        assertEquals(listOf<String?>(fiveColors), castable())
        alice.casts(fiveColors)
        assertEquals(1, state.stack.size)
        assertEquals(emptyList(), colors())
    }

    // CR 601.2g, 605.3a: one of the two pays for another mana ability, and the rest is still there for the spell
    @Test
    fun oneOfThemPaysForAnotherManaAbility() = scenario {
        enchantedForest()
        alice.battlefield(signet)
        alice.hand(fourColors, fiveColors)
        assertEquals(listOf<String?>(fourColors), castable())
        alice.casts(fourColors)
        assertEquals(1, state.stack.size)
        assertEquals(emptyList(), colors())
    }

    // CR 601.2g, 605.4a: the payer says the colors in any order, or only one of them and is asked the other
    @Test
    fun theColorsAreSaidInAnyOrderOrAsked() {
        for (said in listOf(listOf(Color.Red, Color.Blue), listOf(Color.Blue, Color.Red), listOf(Color.Red), emptyList())) scenario {
            enchantedForest()
            alice.hand(greenBlueRed)
            perform(Input.Cast(alice.id, card(greenBlueRed)))
            val forest = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Forest") }
            answer(Answer.ManaPayment(listOf(forest.copy(triggered = said))))
            (listOf(Color.Blue, Color.Red) - said.toSet()).forEach {
                decision<Decision.ChooseColor>()
                answer(Answer.ColorChoice(it))
            }
            assertEquals(null, pending, "$said")
            assertEquals(1, state.stack.size)
            assertEquals(emptyList(), colors())
        }
    }

    // CR 106.1: each way of two colors is offered once: fifteen, the order told apart in none
    @Test
    fun eachPairOfColorsIsOfferedOnce() = scenario {
        enchantedForest()
        alice.hand(greenBlueRed)
        perform(Input.Cast(alice.id, card(greenBlueRed)))
        val ways = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().map { use -> use.triggered.map { it!!.symbol }.sorted() }
        assertEquals(15, ways.size)
        assertEquals(15, ways.toSet().size)
        assertTrue(ways.all { it.size == 2 })
    }

    // CR 605.4a, 605.3b, 106.12a: outside a payment each color is asked at once, and nothing goes on the Stack
    @Test
    fun bothColorsAreAskedOutsideAPayment() = scenario {
        enchantedForest()
        alice.activates("Forest")
        answer(Answer.ColorChoice(Color.Red))
        answer(Answer.ColorChoice(Color.White))
        assertEquals(null, pending)
        assertEquals(listOf<Color?>(Color.Green, Color.Red, Color.White), colors())
        assertTrue(state.stack.isEmpty())
    }

    // CR 605.1b, 109.5: Carol's land gives Carol the mana, whose Aura it is doesn't matter, and she chooses its colors
    @Test
    fun theLandsControllerGetsTheMana() = scenario(players = 3) {
        alice.battlefield(revelry)
        alice.hand(greenBlueRed)
        carol.battlefield("Forest")
        carol.hand(greenBlueRed)
        attach(revelry, "Forest")
        turn(number = 3, active = carol)
        assertEquals(emptyList(), castable(alice))
        assertEquals(listOf<String?>(greenBlueRed), castable(carol))
        carol.activates("Forest")
        assertEquals(carol.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Blue))
        answer(Answer.ColorChoice(Color.Red))
        assertEquals(listOf<Color?>(Color.Green, Color.Blue, Color.Red), carol.pool.map { it.color })
        assertEquals(0, alice.pool.size)
    }
}
