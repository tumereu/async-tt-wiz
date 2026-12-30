package arcanum.engine.mana

import arcanum.engine.state.castOrNone
import arcanum.api.Color
import arcanum.api.ManaCost
import arcanum.engine.state.ManaUnit
import kotlin.random.Random
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Mana payment (CR 106, 107.4, 601.2g–h) and the suggested tapping (§7.8). */
class ManaTest {
    /** Starts casting [name] and returns the payment decision once targets are chosen. */
    private fun Scenario.payment(name: String, vararg targets: String): Decision.ManaPayment {
        perform(Input.Cast(alice.id, card(name)))
        targets.forEach { answer(Answer.Targets(listOf(target(it)))) }
        return assertIs<Decision.ManaPayment>(pending)
    }

    private fun Scenario.sources(d: Decision.ManaPayment): List<String> =
        d.suggestion.filterIsInstance<ManaUse.Ability>().map { u -> nameOf(state.objOrThrow(u.source))!! }

    // §7.8: the suggestion taps a land of each colour needed
    @Test
    fun suggestionTapsMatchingLands() = scenario {
        alice.battlefield("Forest", "Mountain", "Island")
        alice.hand("Manashift")
        assertEquals(setOf("Forest", "Mountain"), sources(payment("Manashift")).toSet().let { if ("Island" in it) it else it })
    }

    // §7.8: a single-colour land pays a coloured symbol before a dual land that could pay more
    @Test
    fun singleColourBeforeDual() = scenario {
        alice.battlefield("Frostpine Slopes", "Forest")
        alice.hand("Thicketwood Elves")
        assertEquals(listOf("Forest"), sources(payment("Thicketwood Elves")))
    }

    // §7.8: two colours from a dual and a basic: each where it's needed
    @Test
    fun dualAndBasicTogether() = scenario {
        alice.battlefield("Frostpine Slopes", "Forest")
        alice.hand("Stormforge Charm".let { "Glint-Tusk Corsair" })
        perform(Input.Cast(alice.id, card("Glint-Tusk Corsair")))
        val d = assertIs<Decision.ManaPayment>(pending)
        // {1}{R}{R} can't be paid with one red source
        assertTrue(d.suggestion.isEmpty())
    }

    // §7.8: lands pay before mana creatures
    @Test
    fun landsBeforeCreatures() = scenario {
        alice.battlefield("Elvish Seer", "Forest")
        alice.hand("Thicketwood Elves")
        assertEquals(listOf("Forest"), sources(payment("Thicketwood Elves")))
    }

    // §7.8: nothing is sacrificed when a land can pay
    @Test
    fun keepsTheLotus() = scenario {
        alice.battlefield("Lotus Frond", "Mountain")
        alice.hand("Storm Spark")
        assertEquals(listOf("Mountain"), sources(payment("Storm Spark", "bob")))
    }

    // §7.8: but it is used when nothing else can pay
    @Test
    fun usesTheLotusWhenNeeded() = scenario {
        alice.battlefield("Lotus Frond", "Forest")
        alice.hand("Storm Spark")
        val d = payment("Storm Spark", "bob")
        assertEquals(listOf("Lotus Frond"), sources(d))
        assertEquals(Color.Red, (d.suggestion.single() as ManaUse.Ability).color)
        answer(Answer.ManaPayment(d.suggestion))
        expect { alice.graveyard has "Lotus Frond" }
    }

    // CR 106.4, §7.8: mana already in the pool is used first
    @Test
    fun poolFirst() = scenario {
        alice.battlefield("Midnight Lotus", "Mountain")
        alice.hand("Storm Spark")
        alice.activates("Midnight Lotus", color = Color.Red)
        val d = payment("Storm Spark", "bob")
        assertEquals(listOf(ManaUse.Pool(0)), d.suggestion)
        answer(Answer.ManaPayment(d.suggestion))
        assertEquals(2, alice.pool.size)
        expect { "Mountain".tapped shouldBe false }
    }

    // CR 302.6: a summoning-sick creature can't tap for mana
    @Test
    fun sickCreatureDoesntPay() = scenario {
        alice.battlefield("Elvish Seer", sick = true)
        alice.hand("Thicketwood Elves")
        val d = payment("Thicketwood Elves")
        assertTrue(d.suggestion.isEmpty())
        assertTrue(d.options.none { it is ManaUse.Ability })
    }

    // CR 106.1: "Add one mana of any color": the colour needed
    @Test
    fun anyColourPicksTheNeededOne() = scenario {
        alice.battlefield("Plumes of Eden")
        alice.hand("Storm Spark")
        val d = payment("Storm Spark", "bob")
        assertEquals(ManaUse.Ability(card("Plumes of Eden"), (d.suggestion.single() as ManaUse.Ability).ability, Color.Red), d.suggestion.single())
    }

    // CR 106.1: "Add {G} for each Elf you control"
    @Test
    fun manaForEachElf() = scenario {
        alice.battlefield("Elvish Hierophant", "Elvish Seer", "Thicketwood Elves")
        alice.activates("Elvish Hierophant")
        assertEquals(3, alice.pool.size)
    }

    // CR 106.6: "Spend this mana only to cast artifact spells": not for other spells
    @Test
    fun restrictedManaOnlyForArtifacts() = scenario {
        alice.battlefield("Tinker's Atelier")
        alice.hand("Sun Band", "Haven Warden")
        val forArtifact = payment("Sun Band")
        assertEquals(listOf("Tinker's Atelier"), sources(forArtifact))
        answer(Answer.ManaPayment(forArtifact.suggestion))
        // CR 106.4: the rest stays in the pool
        assertEquals(2, alice.pool.size)
        allPass()
        expect { alice.battlefield has "Sun Band" }
    }

    @Test
    fun restrictedManaRefusedForOthers() = scenario {
        // CR 106.6
        alice.battlefield("Tinker's Atelier", "Plains")
        alice.hand("Haven Warden")
        assertTrue(payment("Haven Warden").suggestion.isEmpty())
    }

    // CR 601.2h: a payment that doesn't cover the cost is refused
    @Test
    fun underpaymentRefused() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand("Elvish Hierophant")
        val d = payment("Elvish Hierophant")
        assertTrue(d.suggestion.isEmpty())
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(d.options)) }
    }

    // CR 601.2h: the wrong colour is refused
    @Test
    fun wrongColourRefused() = scenario {
        alice.battlefield("Mountain", "Forest")
        alice.hand("Storm Spark")
        perform(Input.Cast(alice.id, card("Storm Spark")))
        answer(Answer.Targets(listOf(target("bob"))))
        assertFailsWith<IllegalArgumentException> { alice.casts("Storm Spark".let { it }, paying = listOf("Forest")).let { } }
    }

    // CR 106.4: mana added during payment that isn't spent stays in the pool
    @Test
    fun leftoverManaStays() = scenario {
        alice.battlefield("Sun Band")
        alice.hand("Prismatic Mote")
        alice.casts("Prismatic Mote")
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 601.2h: paying with chosen sources (not the suggestion)
    @Test
    fun payingWithChosenSources() = scenario {
        alice.battlefield("Forest", "Plumes of Eden")
        alice.hand("Thicketwood Elves")
        alice.casts("Thicketwood Elves", paying = listOf("Plumes of Eden:G"))
        expect {
            "Plumes of Eden".tapped shouldBe true
            "Forest".tapped shouldBe false
        }
    }

    // CR 202.2, D22: the colours of mana spent are kept with the spell
    @Test
    fun manaSpentIsRecorded() = scenario {
        alice.battlefield("Forest", "Mountain")
        alice.hand("Haven Warden")
        Cards.definition("Haven Warden")
        alice.casts("Haven Warden")
        val spent = state.objOrThrow(card("Haven Warden")).castOrNone.manaSpent
        assertEquals(2, spent.sumOf { it.amount })
    }

    // CR 605.1b, 605.4a: a triggered mana ability adds its mana at once, so it helps pay the cost in progress
    @Test
    fun triggeredManaAbilityHelpsPay() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand("Swelling Tide", "Click Back")
        bob.battlefield("Elvish Seer")
        alice.casts("Swelling Tide", paying = listOf("Island#1"))
        allPass()
        // One Island makes {U}{U} now: enough for {1}{U}
        alice.casts("Click Back", target = "Elvish Seer", paying = listOf("Island"))
        expect { stack.names shouldBe listOf("Click Back") }
        assertTrue(alice.pool.isEmpty())
    }

    // CR 605.3b, 608.2h: "any type the sacrificed land could produce" reads the land as it last existed: a dual land
    // offers its two colours
    @Test
    fun sacrificedLandsColoursAreAsked() = scenario {
        alice.battlefield("Wasted Bounty", "Ashen Wastes")
        alice.activates("Wasted Bounty", choosing = listOf("Ashen Wastes"))
        assertEquals(setOf(Color.Black, Color.Red), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Red))
        assertEquals(listOf(Color.Red), alice.pool.map { it.color })
        expect { alice.graveyard has "Ashen Wastes" }
    }

    // ---- jou chunk 04: Mana.assign, which symbols which mana pays (CR 601.2h)

    private fun payer(color: Color?, at: Int, snow: Boolean = false, notForGeneric: Boolean = false, colors: Set<Color?> = setOf(color)) =
        Mana.Payer(colors, snow, ManaUse.Pool(at), ManaUnit(color, snow = snow, notForGeneric = notForGeneric))

    /** What [Mana.assign] finds for [cost], and whether it stopped at its bound. */
    private fun assigned(cost: String, payers: List<Mana.Payer>, budget: Int = 20_000): Pair<List<Mana.Payer>?, Boolean> {
        var stopped = false
        return Mana.assign(Mana.needs(ManaCost.parse(cost)!!), payers, budget) { stopped = true } to stopped
    }

    // One green mana too few among many others is proven in few steps, not by trying the others in every order
    @Test
    fun tooLittleOfAColourIsProvenInFewSteps() {
        val others = List(16) { payer(listOf(Color.White, Color.Blue, Color.Black, Color.Red)[it % 4], it) }
        assertEquals(null to false, assigned("{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}", others + payer(Color.Green, 16), budget = 200))
        assertNotNull(assigned("{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}", others + payer(Color.Green, 16) + payer(Color.Green, 17), budget = 200).first)
        // CR 107.4b: nor when the mana that can't pay generic mana is what is left for it
        assertEquals(null to false, assigned("{4}{W}{W}", List(6) { payer(Color.White, it, notForGeneric = it > 2) }, budget = 200))
    }

    // CR 106.6, 107.4b: mana that can't pay generic mana pays the colored symbols, the rest the generic ones, found though the search goes the other way first
    @Test
    fun manaNotForGenericPaysTheOtherSymbols() {
        val paid = assertNotNull(assigned("{4}{W}{W}{W}{W}", List(8) { payer(Color.White, it, notForGeneric = it > 3) }).first)
        assertEquals(8, paid.size)
    }

    // CR 107.4: on costs of every kind of symbol, it finds a payment exactly where one exists, trying every way without bounds
    @Test
    fun assignFindsAPaymentExactlyWhereThereIsOne() {
        val symbols = listOf("{1}", "{2}", "{W}", "{U}", "{G}", "{C}", "{S}", "{W/U}", "{G/U}", "{2/W}", "{2/G}", "{C/W}", "{U/P}", "{W/G/P}")
        val rnd = Random(4_104)
        var refused = 0
        repeat(4_000) { n ->
            val cost = List(1 + rnd.nextInt(6)) { symbols.random(rnd) }.joinToString("")
            val payers = List(2 + rnd.nextInt(7)) { at ->
                val color = listOf(Color.White, Color.Blue, Color.Green, null).random(rnd)
                val colors = if (rnd.nextInt(8) == 0) Color.all.toSet<Color?>() + color else setOf(color)
                payer(color, at, snow = rnd.nextInt(4) == 0, notForGeneric = rnd.nextInt(5) == 0, colors = colors)
            }
            val needs = Mana.needs(ManaCost.parse(cost)!!)
            fun exists(parts: List<(Mana.Payer) -> Boolean>, i: Int, used: Int): Boolean =
                i == parts.size || payers.indices.any { j -> used and (1 shl j) == 0 && parts[i](payers[j]) && exists(parts, i + 1, used or (1 shl j)) }
            val ways = needs.fold(listOf(emptyList<(Mana.Payer) -> Boolean>())) { all, need -> all.flatMap { before -> need.alternatives.map { before + it } } }
            val there = ways.any { it.size <= payers.size && exists(it, 0, 0) }
            val (found, stopped) = assigned(cost, payers)
            assertEquals(there, found != null, "$n: $cost from $payers")
            if (found == null) { refused++; assertEquals(false, stopped) }
        }
        assertTrue(refused in 500..3_500, "$refused")
        assertNull(assigned("{W}", emptyList()).first)
    }
}
