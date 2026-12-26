package arcanum.engine.sets.ogw

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/*
 * OGW fix 9: life pays symbols of a mana ability's own cost in a payment too, as it does when the ability is activated by itself: a Phyrexian symbol (CR 107.4f) and "For each {B} in a
 * cost, you may pay 2 life rather than pay that mana" (CR 601.2g, 602.2b).
 */
class OgwManaAbilityLifeScenariosTest {
    private fun ode(name: String, cost: String, text: String = "You gain 1 life.") = Cards.invent("Ode to $name", cost, "Instant", text)
    private val green2 = ode("Two Husks", "{G}{G}")
    private val green3 = ode("Three Husks", "{G}{G}{G}")
    private val green4 = ode("Four Husks", "{G}{G}{G}{G}")

    private val patronText = "For each {B} in a cost, you may pay 2 life rather than pay that mana."
    private val patron = Cards.invent("Patron of Husks", "{4}", "Enchantment", patronText)
    private val bloom = Cards.invent("Husk Bloom", "{2}", "Artifact", "{B}, {T}: Add {G}{G}.")
    private val bloom2 = Cards.invent("Husk Orchid", "{2}", "Artifact", "{B}{B}, {T}: Add {G}{G}{G}.")
    private val mixed = Cards.invent("Husk Lantern", "{2}", "Artifact", "{1}{B}, {T}: Add {G}{G}{G}.")
    private val sting = Cards.invent("Stinging Hollow", null, "Land", "{T}: Add {C}. This land deals 1 damage to you.")
    private val vow = Cards.invent("Vow Beyond the End", "{2}", "Enchantment", "You don't lose the game for having 0 or less life.")

    private fun Scenario.castsFor(spell: String, life: Int) {
        assertEquals(listOf<String?>(spell), castable())
        val before = alice.life
        alice.casts(spell)
        resolveAll()
        assertEquals(before - life + 1, alice.life)
    }

    // CR 107.4f, 601.2h, 602.2b: life for a {B} in any cost, a mana ability's own too
    @Test
    fun lifePaysForAManaAbilitysOwnCost() = scenario {
        alice.battlefield(patron, bloom)
        alice.hand(green2)
        castsFor(green2, life = 2)
    }

    // CR 107.4f: a Phyrexian symbol of its own cost, with no effect that says so, and a hybrid Phyrexian one
    @Test
    fun lifePaysAPhyrexianSymbolOfItsOwnCost() {
        for ((name, symbol) in listOf("Glistening Bud" to "{G/P}", "Glistening Graft" to "{W/U/P}")) scenario {
            val bud = Cards.invent(name, "{2}", "Artifact", "$symbol, {T}: Add {G}{G}.")
            alice.battlefield(bud)
            alice.hand(green2)
            castsFor(green2, life = 2)
        }
    }

    // CR 107.4e, 601.2b: a hybrid symbol announced as {B}
    @Test
    fun lifePaysAHybridSymbolOfItsOwnCost() = scenario {
        val graft = Cards.invent("Husk Graft", "{2}", "Artifact", "{2/B}{W/B}, {T}: Add {G}{G}.")
        alice.battlefield(patron, graft)
        alice.hand(green2)
        castsFor(green2, life = 4)
    }

    // CR 107.4f: each symbol by itself; the suggested payment takes life only for what mana doesn't pay
    @Test
    fun ofSeveralSymbolsOnlyWhatManaDoesntPayTakesLife() {
        for ((swamps, life) in listOf(0 to 4, 1 to 2, 2 to 0)) scenario {
            alice.battlefield(patron, bloom2, *Array(swamps) { "Swamp" })
            alice.hand(green3)
            castsFor(green3, life)
        }
    }

    // CR 119.4: the life of several mana abilities and of the spell's own cost is one total
    @Test
    fun allTheLifeAPaymentTakesIsCountedTogether() {
        for (have in listOf(3, 4)) scenario {
            alice.battlefield(patron, bloom, bloom)
            alice.hand(green4)
            alice.life = have
            assertEquals(if (have == 4) listOf<String?>(green4) else emptyList(), castable())
        }
        val toll = ode("Tolls", "{G}{G}", "As an additional cost to cast this spell, pay 2 life.\nYou gain 1 life.")
        for (have in listOf(3, 4)) scenario {
            alice.battlefield(patron, bloom)
            alice.hand(toll)
            alice.life = have
            assertEquals(if (have == 4) listOf<String?>(toll) else emptyList(), castable())
        }
        val black = ode("Dusk", "{G}{G}{B}")
        for (have in listOf(3, 4)) scenario {
            alice.battlefield(patron, bloom)
            alice.hand(black)
            alice.life = have
            assertEquals(if (have == 4) listOf<String?>(black) else emptyList(), castable())
        }
    }

    // CR 119.4, 601.2g: damage of the land that pays the {1} comes before the life of the {B}, so there must be that much left
    @Test
    fun damageForItsOwnManaComesBeforeItsLife() {
        for (have in listOf(2, 3)) scenario {
            alice.battlefield(patron, vow, mixed, sting)
            alice.hand(green3)
            alice.life = have
            assertEquals(if (have == 3) listOf<String?>(green3) else emptyList(), castable())
            if (have == 3) castsFor(green3, life = 3)
        }
    }

    // CR 118.3, 119.4: damage of a mana ability that pays for something else can wait until the life is paid
    @Test
    fun damageForTheSpellComesAfterTheLife() = scenario {
        val spell = ode("Husks and Stings", "{C}{G}{G}")
        alice.battlefield(patron, vow, sting, bloom)
        alice.hand(spell)
        alice.life = 2
        castsFor(spell, life = 3)
    }

    // CR 118.3, 119.4: of two such lands the one that deals less pays the {1}, the other the spell, whichever is listed first
    @Test
    fun theLandThatHurtsLessPaysTheOwnCost() = scenario {
        val thorn = Cards.invent("Thorned Hollow", null, "Land", "{T}: Add {C}. This land deals 2 damage to you.")
        val spell = ode("Husks and Thorns", "{C}{G}{G}{G}")
        alice.battlefield(patron, vow, thorn, sting, mixed)
        alice.hand(spell)
        alice.life = 3
        castsFor(spell, life = 5)
    }

    // CR 119.4, 601.2h, 605.3a: an effect that stops paying life for casts and other activations leaves mana abilities alone, unless it names them too; nor can one who can't lose life pay (CR 119.8)
    @Test
    fun anEffectThatStopsPayingLifeIsReadForTheManaAbility() {
        val barred = mapOf(
            Cards.invent("Seal of Mercy", "{2}", "Artifact", "Players can't pay life to cast spells or to activate abilities that aren't mana abilities.") to false,
            Cards.invent("Seal of Grace", "{2}", "Artifact", "Players can't pay life to cast spells or activate abilities.") to true,
        )
        for ((seal, stops) in barred) scenario {
            alice.battlefield(patron, bloom, seal)
            alice.hand(green2)
            assertEquals(if (stops) emptyList() else listOf<String?>(green2), castable(), seal)
            if (!stops) castsFor(green2, life = 2)
        }
        scenario {
            val stillness = Cards.invent("Husk Stillness", "{W}", "Instant", "Until end of turn, your life total can't change.")
            alice.battlefield(patron, bloom)
            alice.hand(green2, stillness)
            assertEquals(listOf<String?>(green2), castable())
            alice.castsWithoutCosts(stillness)
            resolveAll()
            assertEquals(emptyList(), castable())
        }
    }

    // CR 109.5: "you" is the enchantment's controller: another player's doesn't help
    @Test
    fun anotherPlayersPatronDoesntHelp() = scenario(players = 3) {
        carol.battlefield(patron)
        alice.battlefield(bloom)
        alice.hand(green2)
        assertEquals(emptyList(), castable())
    }

    // CR 602.2b: for an activated ability too
    @Test
    fun itPaysForAnActivatedAbility() = scenario {
        val font = Cards.invent("Husk Font", "{2}", "Artifact", "{G}{G}: You gain 1 life.")
        alice.battlefield(patron, bloom, font)
        assertEquals(1, activatable().count { it == font })
        alice.activates(font)
        resolveAll()
        assertEquals(19, alice.life)
    }

    // CR 118.12a, 605.3a, 608.2g: and for a cost paid while something resolves, by whoever pays it
    @Test
    fun itPaysACostWhileSomethingResolves() = scenario(players = 3) {
        val quell = Cards.invent("Quell the Ode", "{U}", "Instant", "Counter target spell unless its controller pays {2}.")
        val free = ode("Beginnings", "{0}")
        alice.battlefield(patron, bloom)
        alice.hand(free)
        carol.battlefield("Island")
        carol.hand(quell)
        alice.casts(free)
        alice.passes()
        bob.passes()
        carol.casts(quell, target = free)
        allPass()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.life shouldBe 19
            bloom.tapped shouldBe true
        }
    }

    // CR 605.3a, 119.4: one that can be used again pays life each time, as often as there is life
    @Test
    fun oneUsedAgainPaysLifeEachTime() {
        val vat = Cards.invent("Husk Vat", "{3}", "Artifact", "{B}: Add {G}{G}.")
        for (have in listOf(3, 4)) scenario {
            alice.battlefield(patron, vow, vat)
            alice.hand(green4)
            alice.life = have
            assertEquals(if (have == 4) listOf<String?>(green4) else emptyList(), castable())
            if (have == 4) castsFor(green4, life = 4)
        }
        val still = Cards.invent("Husk Still", "{3}", "Artifact", "{1}{B}: Add {G}{G}.")
        for (have in listOf(5, 6)) scenario {
            alice.battlefield(patron, vow, still, "Forest")
            alice.hand(green4)
            alice.life = have
            assertEquals(if (have == 6) listOf<String?>(green4) else emptyList(), castable())
            if (have == 6) castsFor(green4, life = 6)
        }
    }

    // CR 601.2f, 602.2b: the cost as effects change it: a {B} of a raised cost, and none of one that costs no {B} any more
    @Test
    fun itsOwnCostIsReadAsEffectsChangeIt() = scenario {
        val adviser = Cards.invent("Husk Adviser", "{U}", "Enchantment", "Activated abilities of creatures you control cost {2} less to activate.")
        val tender = Cards.invent("Husk Tender", "{2}", "Creature — Elf", "{2}{B}, {T}: Add {G}{G}.", "1/1")
        alice.battlefield(patron, adviser, tender)
        alice.hand(green2)
        castsFor(green2, life = 2)
    }

    // CR 601.2g, 119.4: a source with no damage or life is used before life, one that has to be sacrificed after it
    @Test
    fun lifeIsTakenBeforeASacrificeAndAfterPlainMana() = scenario {
        val seed = Cards.invent("Husk Seed", "{1}", "Artifact", "Sacrifice this artifact: Add {B}.")
        alice.battlefield(patron, bloom, seed)
        alice.hand(green2)
        castsFor(green2, life = 2)
        expect { alice.battlefield has seed }
    }

    // CR 107.4f, 601.2h: the payer may pick either way by hand: each is a way of its own that says which symbols life pays, the one with mana first
    @Test
    fun thePayerPicksWhichSymbolsLifePays() {
        for ((life, paid) in listOf(null to 0, "{B}" to 2, "{B}{B}" to 4)) scenario {
            alice.battlefield(patron, bloom2, "Swamp", "Swamp")
            alice.hand(green3)
            perform(Input.Cast(alice.id, card(green3)))
            val pay = decision<Decision.ManaPayment>()
            val ways = pay.options.filterIsInstance<ManaUse.Ability>().filter { it.source == card(bloom2) }
            assertEquals(listOf(null, "{B}", "{B}{B}"), ways.map { it.lifeFor?.toString() })
            assertEquals(null, pay.suggestion.filterIsInstance<ManaUse.Ability>().single { it.source == card(bloom2) }.lifeFor)
            val swamps = pay.options.filterIsInstance<ManaUse.Ability>().filter { nameOf(state.objOrThrow(it.source)) == "Swamp" }
            alice.answers(Answer.ManaPayment(ways.filter { it.lifeFor?.toString() == life } + swamps.take(2 - paid / 2)))
            resolveAll()
            assertEquals(21 - paid, alice.life)
        }
    }

    // CR 119.4: a way that takes more life than there is isn't offered; one picked all the same is refused
    @Test
    fun aWayWithoutTheLifeForItIsntOffered() = scenario {
        alice.battlefield(patron, bloom2, "Swamp", "Swamp")
        alice.hand(green3)
        alice.life = 3
        perform(Input.Cast(alice.id, card(green3)))
        val pay = decision<Decision.ManaPayment>()
        val ways = pay.options.filterIsInstance<ManaUse.Ability>().filter { it.source == card(bloom2) }
        assertEquals(listOf(null, "{B}"), ways.map { it.lifeFor?.toString() })
        assertFails { alice.answers(Answer.ManaPayment(listOf(ways.last().copy(lifeFor = arcanum.api.ManaCost.parse("{B}{B}"))))) }
    }
}
