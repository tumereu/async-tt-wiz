package arcanum.engine.sets.jou

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.CardType
import arcanum.api.Players
import arcanum.engine.cards.Cards
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.decision.ManaUse
import arcanum.engine.mana.Mana
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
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

    // CR 106.1, 605.4a: two such Auras: each way of four colors once (seventy), whichever of them adds which; the suggested payment is one of those offered, and the colors named the other way about pay too
    @Test
    fun theSameManaOfTwoTriggersIsOfferedOnce() = scenario {
        enchantedForest(revelry, nightRevelry)
        alice.hand(fiveColors)
        perform(Input.Cast(alice.id, card(fiveColors)))
        val payment = decision<Decision.ManaPayment>()
        val ways = payment.options.filterIsInstance<ManaUse.Ability>().map { use -> use.triggered.map { it!!.symbol }.sorted() }
        assertEquals(70, ways.size)
        assertEquals(70, ways.toSet().size)
        assertTrue(payment.suggestion.isNotEmpty() && payment.options.containsAll(payment.suggestion))
        val suggested = assertIs<ManaUse.Ability>(payment.suggestion.single())
        answer(Answer.ManaPayment(listOf(suggested.copy(triggered = suggested.triggered.reversed()))))
        assertEquals(1, state.stack.size)
        assertEquals(emptyList(), colors())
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

    // ---- jou chunk 04: colors nothing in the payment tells apart are tried once; none that something does may be left out

    /** Whether each of [costs] can be paid for an instant on the board [on] sets up: the hand's own check. */
    private fun payable(vararg costs: Pair<String, Boolean>, creature: Boolean = false, on: Scenario.() -> Unit) = scenario {
        val spells = costs.associate { (cost, pays) ->
            val name = "Jou3 ${if (creature) "Being" else "Rite"} of ${cost.filter { it.isLetterOrDigit() || it == '/' }}"
            (if (creature) Cards.invent(name, cost, "Creature — Elf", "", "1/1") else Cards.invent(name, cost, "Instant", "You gain 1 life.")) to pays
        }
        on()
        alice.hand(*spells.keys.toTypedArray())
        assertEquals(spells.filterValues { it }.keys.sorted(), castable().map { it!! }.sorted())
    }

    // CR 601.2g, 605.4a: five such Auras on one Forest: eleven mana, one of them green for sure, the other ten of any colors
    @Test
    fun fiveOfThemOnOneLand() {
        val auras = arrayOf(revelry, nightRevelry, revelry("Jou3 Dawn Revelry"), revelry("Jou3 Noon Revelry"), revelry("Jou3 Dusk Revelry"))
        payable("{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}{G}" to true, "{W}{W}{U}{U}{B}{B}{R}{R}{R}{R}{R}" to false, "{7}{W}{U}{B}{R}{G}" to false, "{X}{U}{U}" to true, "{1}{C}" to false) {
            enchantedForest(*auras)
        }
        scenario {
            val great = rite("Greatest Prism", "{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}{G}")
            enchantedForest(*auras)
            alice.hand(great)
            alice.casts(great)
            assertEquals(1, state.stack.size)
            assertEquals(emptyList(), colors())
        }
    }

    // CR 107.4b-h: hybrid, monocolored hybrid, Phyrexian, snow and colorless symbols, each paid by {G} and two of any colors or not
    @Test
    fun everyKindOfSymbolIsToldApart() {
        payable("{G/U}{R/W}{B}" to true, "{U/B}{R/W}{B}" to false, "{2/G}{2/U}{2/R}" to true, "{2/U}{2/R}{2/W}" to false, "{U/P}{R/P}{W/P}" to true, "{C}" to false, "{S}" to false) { enchantedForest() }
        // CR 119.4: with 1 life the third Phyrexian symbol can't be paid with life
        payable("{U/P}{R/P}{W/P}" to false, "{G/P}{R/P}{W/P}" to true) { enchantedForest(); alice.life = 1 }
        val snowwood = Cards.invent("Jou3 Snowwood", null, "Snow Land — Forest", "({T}: Add {G}.)")
        payable("{S}{U}{R}" to true, "{S}{S}{R}" to false, "{S}{G}{R}" to true) { alice.battlefield(snowwood, revelry); attach(revelry, snowwood) }
    }

    // CR 602.2b, 605.3a: a color only another mana ability's own cost asks
    @Test
    fun aColorOnlyAnotherManaAbilityAsksIsMade() {
        val vent = Cards.invent("Jou3 Dusk Vent", "{2}", "Artifact", "{B}, {T}: Add {C}{C}.")
        payable("{G}{U}{C}{C}" to true, "{U}{R}{C}{C}" to false, "{C}{C}" to true) { enchantedForest(); alice.battlefield(vent) }
    }

    // CR 106.6: the land's own two colors only for creature spells, the Aura's two for anything; {1} of the Seal can't be paid with the land's
    @Test
    fun limitedManaIsToldFromTheRest() {
        val grove = Cards.invent("Jou3 Herders' Grove", null, "Land", "{T}: Add two mana in any combination of colors. Spend this mana only to cast creature spells.")
        fun Scenario.board() { alice.battlefield(grove, revelry); attach(revelry, grove) }
        payable("{U}{U}{R}{R}" to true, "{W}{U}{B}{R}{G}" to false, creature = true) { board() }
        payable("{U}{R}" to true, "{U}{R}{W}" to false) { board() }
        payable("{U}{R}{W}" to true, "{U}{R}{B}" to false, "{U}{R}{W}{B}" to false) { board(); alice.battlefield(signet) }
    }

    // CR 609.4b: mana spent as though it were mana of any color, or of any type, for all or only some spells
    @Test
    fun manaSpentAsAnyColorPaysAnyOfThem() {
        fun Scenario.spends(how: Mechanic.SpendManaAsAnyColor) { enchantedForest(); effect(alice, how, affects = Affected.Players(Players.You)) }
        payable("{U}{R}{W}" to true, "{U}{C}" to false, "{U}{R}{W}{B}" to false) { spends(Mechanic.SpendManaAsAnyColor()) }
        payable("{U}{C}{C}" to true) { spends(Mechanic.SpendManaAsAnyColor(anyType = true)) }
        val creatures = Mechanic.SpendManaAsAnyColor(onlyFor = ObjectFilter.Type(CardType.Creature))
        payable("{U}{R}{W}" to true, creature = true) { spends(creatures) }
        payable("{U}{R}{W}" to false) { spends(creatures) }
    }

    // CR 609.4b, 106.1b: only colorless mana, or only mana from a snow source, as though it were of any color: a land that makes {G} or {C} makes {C} then, though neither pays {U} by itself
    @Test
    fun onlySomeManaSpentAsAnyColor() {
        val pool = Cards.invent("Jou3 Mirror Pool", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
        val gate = Cards.invent("Jou3 Grey Gate", null, "Land", "{T}: Add {C}.")
        val snowwood = Cards.invent("Jou3 Snowwood", null, "Snow Land — Forest", "({T}: Add {G}.)")
        fun Scenario.verdict(cost: String, any: Mana.AsAnyColor) = Mana.verdict(Snapshot(state), alice.id, ManaCost.parse(cost)!!, null, anyColor = any)
        scenario {
            alice.battlefield("Forest", gate, tapped = true)
            alice.battlefield(pool, revelry)
            attach(revelry, pool)
            assertIs<Mana.Verdict.Found>(verdict("{C}{U}{R}", Mana.AsAnyColor.None))
            assertIs<Mana.Verdict.Found>(verdict("{G}{U}{R}", Mana.AsAnyColor.None))
            assertEquals(Mana.Verdict.None, verdict("{U}{R}{W}", Mana.AsAnyColor.None))
            assertIs<Mana.Verdict.Found>(verdict("{U}{R}{W}", Mana.AsAnyColor.Colorless))
            assertEquals(Mana.Verdict.None, verdict("{U}{R}{W}{B}", Mana.AsAnyColor.Colorless))
        }
        for ((land, any, pays) in listOf(Triple(snowwood, Mana.AsAnyColor.Snow, true), Triple("Forest", Mana.AsAnyColor.Snow, false))) scenario {
            alice.battlefield(land, revelry)
            attach(revelry, land)
            assertEquals(pays, verdict("{U}{R}{W}", any) is Mana.Verdict.Found)
        }
    }
}
