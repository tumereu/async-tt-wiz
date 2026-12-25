package arcanum.engine.sets.ogw

import arcanum.api.TurnStep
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
import kotlin.test.assertTrue

/*
 * OGW fix 10: life a mana ability gains pays what costs life after it in the same payment (CR 119.4, 601.2g, 605.3a): the next mana ability's "Pay N life", 2 life for a symbol of its cost,
 * and the final cost's own life. The payment has them in an order in which each can be paid, and nothing is castable that no order pays.
 */
class OgwManaAbilityLifeGainScenariosTest {
    private fun ode(name: String, cost: String, text: String = "You gain 1 life.") = Cards.invent("Ode to $name", cost, "Instant", text)
    private val black = ode("a Dry Vein", "{B}")
    private val black2 = ode("Two Dry Veins", "{B}{B}")
    private val balm = Cards.invent("Soothing Husk", "{3}", "Artifact", "{T}: Add {C}. You gain 1 life.")
    private val vein = Cards.invent("Dry Vein", null, "Land", "{T}, Pay 3 life: Add {B}.")
    private val vow = Cards.invent("Vow Beyond the End", "{2}", "Enchantment", "You don't lose the game for having 0 or less life.")

    /** [spell] is castable with [life] life and not with 1 less; cast with the suggested payment it leaves [left] life before it resolves. */
    private fun needs(spell: String, life: Int, left: Int, players: Int = 2, setUp: Scenario.() -> Unit) {
        for (have in listOf(life - 1, life)) scenario(players = players) {
            alice.battlefield(vow)
            setUp()
            alice.hand(spell)
            alice.life = have
            assertEquals(if (have == life) listOf<String?>(spell) else emptyList(), castable(), "with $have life")
            if (have == life) {
                alice.casts(spell)
                assertEquals(left, alice.life)
                resolveAll()
            }
        }
    }

    // CR 119.4, 601.2g, 605.3a: the life gained first pays; the mana made with it may be left over
    @Test
    fun lifeGainedFirstPaysAManaAbility() = needs(black, life = 2, left = 0) { alice.battlefield(vein, balm) }

    // CR 119.4: as many of them as it takes
    @Test
    fun severalGainEnoughTogether() = needs(black, life = 1, left = 0) { alice.battlefield(vein, balm, balm) }

    // CR 119.4: the life of two such abilities is there for each in turn
    @Test
    fun theLifeOfAllIsCountedTogether() = needs(black2, life = 5, left = 0) { alice.battlefield(vein, vein, balm) }

    // CR 107.4f, 119.4: 2 life for a symbol of a mana ability's own cost
    @Test
    fun lifeGainedFirstPaysASymbolOfItsOwnCost() = needs(ode("Graft Buds", "{G}{G}"), life = 1, left = 0) {
        alice.battlefield(Cards.invent("Glistening Bud", "{2}", "Artifact", "{G/P}, {T}: Add {G}{G}."), balm)
    }

    // CR 601.2g, h, 119.4: the final cost's own "pay life" comes after the mana abilities
    @Test
    fun lifeGainedPaysTheFinalCostsOwnLife() = needs(ode("Toll and Balm", "{1}", "As an additional cost to cast this spell, pay 3 life.\nYou gain 1 life."), life = 2, left = 0) {
        alice.battlefield(balm)
    }

    // CR 107.4f, 119.4: and a Phyrexian symbol of it
    @Test
    fun lifeGainedPaysAPhyrexianSymbolOfTheSpell() = needs(ode("Balm and Bile", "{1}{B/P}"), life = 1, left = 0) { alice.battlefield(balm) }

    // CR 602.2b: an activated ability's too
    @Test
    fun lifeGainedPaysAnActivatedAbilitysLife() {
        val font = Cards.invent("Husk Reliquary", "{2}", "Artifact", "{1}, Pay 3 life: You gain 1 life.")
        for (have in listOf(1, 2)) scenario {
            alice.battlefield(vow, balm, font)
            alice.life = have
            assertEquals(if (have == 2) 1 else 0, activatable().count { it == font })
            if (have == 2) {
                alice.activates(font)
                resolveAll()
                assertEquals(1, alice.life)
            }
        }
    }

    // CR 118.12a, 608.2g, 605.3a: a cost paid while something resolves, by whoever pays it
    @Test
    fun itPaysWhileSomethingResolves() {
        val quell = Cards.invent("Quell the Ode", "{U}", "Instant", "Counter target spell unless its controller pays {2}.")
        val free = ode("Beginnings", "{0}")
        for (have in listOf(1, 2)) scenario(players = 3) {
            alice.battlefield(vow, vein, balm)
            alice.hand(free)
            alice.life = have
            carol.battlefield("Island")
            carol.hand(quell)
            alice.casts(free)
            alice.passes()
            bob.passes()
            carol.casts(quell, target = free)
            allPass()
            assertEquals(have == 2, (pending as? Decision.May)?.player == alice.id)
            if (have == 2) {
                alice.answers(Answer.YesNo(true))
                (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
            }
            resolveAll()
            assertEquals(1, alice.life)
        }
    }

    // CR 118.3, 608.2g: and the life that cost asks beside its mana
    @Test
    fun itPaysTheLifeOfACostWhileSomethingResolves() {
        val bargain = Cards.invent("Husk Bargain", "{0}", "Sorcery", "You may pay {1} and 3 life. If you do, draw a card.")
        for (have in listOf(1, 2)) scenario {
            alice.battlefield(vow, balm)
            alice.hand(bargain)
            alice.library("Island", "Island")
            alice.life = have
            alice.casts(bargain)
            allPass()
            assertEquals(have == 2, pending is Decision.May)
            if (have == 2) {
                alice.answers(Answer.YesNo(true))
                (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
                expect { alice.hand has "Island" }
                assertEquals(0, alice.life)
            }
        }
    }

    // CR 119.7, 614.6: no life gained, none to pay with, whoever's effect it is
    @Test
    fun lifeThatIsntGainedPaysNothing() {
        val seals = listOf(Cards.invent("Husk Drought", "{2}", "Enchantment", "Your opponents can't gain life."), Cards.invent("Husk Blight", "{2}", "Enchantment", "If a player would gain life, that player gains no life instead."))
        for (seal in seals) scenario(players = 3) {
            carol.battlefield(seal)
            alice.battlefield(vow, vein, balm, balm)
            alice.hand(black)
            alice.life = 2
            assertEquals(emptyList(), castable(), seal)
            alice.life = 3
            assertEquals(listOf<String?>(black), castable(), seal)
        }
    }

    // CR 614.1a: as much as the replacements make of it
    @Test
    fun lifeGainedIsCountedAsReplacementsChangeIt() {
        needs(black, life = 1, left = 0) { alice.battlefield(vein, balm, Cards.invent("Husk Vigil", "{2}", "Enchantment", "If you would gain life, you gain that much life plus 1 instead.")) }
        needs(black, life = 1, left = 0) { alice.battlefield(vein, balm, Cards.invent("Husk Jubilee", "{2}", "Enchantment", "If you would gain life, you gain twice that much life instead.")) }
    }

    // CR 616.1: of two that apply the player chooses the order as it happens: plus 1, then twice
    @Test
    fun theOrderOfTheReplacementsIsThePlayers() {
        val vigil = Cards.invent("Husk Vigil", "{2}", "Enchantment", "If you would gain life, you gain that much life plus 1 instead.")
        val jubilee = Cards.invent("Husk Jubilee", "{2}", "Enchantment", "If you would gain life, you gain twice that much life instead.")
        val chasm = Cards.invent("Dry Chasm", null, "Land", "{T}, Pay 5 life: Add {B}.")
        for (have in listOf(0, 1)) scenario {
            alice.battlefield(vow, chasm, balm, vigil, jubilee)
            alice.hand(black)
            alice.life = have
            assertEquals(if (have == 1) listOf<String?>(black) else emptyList(), castable())
            if (have == 0) return@scenario
            alice.casts(black)
            val ask = decision<Decision.ChooseReplacement>()
            alice.answers(Answer.Replacement(ask.options.first { state.obj(it.source!!)?.let(::nameOf) == vigil }.index))
            assertEquals(0, alice.life)
        }
    }

    // CR 119.3, 614.1a: life paid is life lost: where twice as much is lost there is less left for the next
    @Test
    fun lifeLostTwiceOverIsCountedAsLost() {
        val dread = Cards.invent("Husk Dread", "{2}", "Enchantment", "If an opponent would lose life during your turn, they lose twice that much life instead.")
        val trickle = Cards.invent("Dry Trickle", null, "Land", "{T}, Pay 1 life: Add {B}.")
        needs(black2, life = 3, left = -1, players = 3) {
            alice.battlefield(trickle, trickle)
            bob.battlefield(dread)
            turn(active = bob, priority = alice)
        }
    }

    // CR 118.3, 119.4: what is paid, dealt and gained in turn: the damage after the life where it can wait
    @Test
    fun theOrderIsOneThatCanBeCarriedOut() {
        val sting = Cards.invent("Stinging Hollow", null, "Land", "{T}: Add {C}. This land deals 1 damage to you.")
        needs(ode("Veins and Stings", "{C}{C}{B}"), life = 2, left = -1) { alice.battlefield(sting, vein, balm) }
        // one that costs life and gains some itself: the smaller one first
        val spring = Cards.invent("Husk Spring", null, "Land", "{T}, Pay 1 life: Add {C}. You gain 2 life.")
        val well = Cards.invent("Husk Well", null, "Land", "{T}, Pay 2 life: Add {C}. You gain 3 life.")
        needs(black, life = 1, left = 0) { alice.battlefield(well, vein, spring) }
        // CR 605.3a: neither can be the first
        scenario {
            alice.battlefield(vow, spring, vein)
            alice.hand(black)
            alice.life = 0
            assertEquals(emptyList(), castable())
        }
    }

    // CR 601.2g, 119.4: the mana made with the life pays the one that gains it only if there is life for it before
    @Test
    fun theGainThatCostsManaWaitsForIt() {
        val urn = Cards.invent("Husk Urn", "{2}", "Artifact", "{1}, {T}: Add {R}. You gain 2 life.")
        // the {1} of the urn needs mana made without the life it gains
        needs(ode("Urns", "{B}{R}"), life = 1, left = 0) { alice.battlefield(vein, urn, OgwPlain.barren) }
        scenario {
            alice.battlefield(vow, vein, urn)
            alice.hand(ode("Embers", "{R}"))
            alice.life = 2
            assertEquals(emptyList(), castable())
        }
    }

    // CR 605.3a, 119.4: one that can be used again gains each time
    @Test
    fun oneUsedAgainGainsEachTime() {
        val wheel = Cards.invent("Husk Wheel", "{2}", "Artifact", "{1}: Add {C}. You gain 1 life.")
        for (lands in 0..1) scenario {
            alice.battlefield(vow, vein, wheel, *Array(lands) { OgwPlain.barren })
            alice.hand(black)
            alice.life = 0
            assertEquals(if (lands == 1) listOf<String?>(black) else emptyList(), castable())
            if (lands == 1) {
                alice.casts(black)
                // three times would do; the suggested payment stays above 0 life where it can
                assertEquals(1, alice.life)
            }
        }
    }

    // CR 601.2g: what gains by going away
    @Test
    fun lifeOfOneSacrificedForManaPays() = needs(black, life = 1, left = 0) {
        alice.battlefield(vein, Cards.invent("Husk Wafer", "{1}", "Artifact", "{T}, Sacrifice this artifact: Add {C}. You gain 2 life."))
    }

    // CR 605.4a: a triggered mana ability resolves at once, the life it gains too
    @Test
    fun lifeOfATriggeredManaAbilityPays() = needs(black2, life = 2, left = 0) {
        alice.battlefield(vein, "Swamp", Cards.invent("Husk Rite", "{2}", "Enchantment", "Whenever you tap a Swamp for mana, add an additional {C} and you gain 1 life."))
    }

    // CR 119.4, 605.1a: a gain with a condition counts where it holds
    @Test
    fun aGainWithAConditionCounts() {
        val rill = Cards.invent("Husk Rill", null, "Land", "{T}: Add {C}. If you control an artifact, you gain 2 life.")
        needs(black, life = 1, left = 0) { alice.battlefield(vein, rill, Cards.invent("Husk Trinket", "{1}", "Artifact")) }
        scenario {
            alice.battlefield(vow, vein, rill)
            alice.hand(black)
            alice.life = 2
            assertEquals(emptyList(), castable())
        }
    }

    // CR 109.5: only what they themselves gain
    @Test
    fun anotherPlayersGainPaysNothing() = scenario(players = 3) {
        alice.battlefield(vow, vein, Cards.invent("Husk Grove", null, "Land", "{T}: Add {C}. Each opponent gains 1 life."))
        carol.battlefield(balm)
        alice.hand(black)
        alice.life = 2
        assertEquals(emptyList(), castable())
    }

    // CR 119.4, 119.8: what may not pay life can't after a gain either
    @Test
    fun whereLifeCantBePaidAGainDoesntHelp() = scenario {
        alice.battlefield(vow, vein, balm, Cards.invent("Seal of Grace", "{2}", "Artifact", "Players can't pay life to cast spells or activate abilities."))
        alice.hand(black)
        alice.life = 2
        assertEquals(emptyList(), castable())
    }

    // CR 601.2g, 119.4: by hand it is offered, works in whatever order it is picked, and is refused without the gain
    @Test
    fun byHandTheSameCanBePaid() {
        fun Scenario.begin(): Decision.ManaPayment {
            alice.battlefield(vow, vein, balm)
            alice.hand(black)
            alice.life = 2
            perform(Input.Cast(alice.id, card(black)))
            return decision<Decision.ManaPayment>()
        }
        fun Scenario.use(pay: Decision.ManaPayment, name: String) = pay.options.filterIsInstance<ManaUse.Ability>().single { it.source == card(name) }
        for (veinFirst in listOf(true, false)) scenario {
            val pay = begin()
            assertEquals(setOf(card(vein), card(balm)), pay.suggestion.filterIsInstance<ManaUse.Ability>().map { it.source }.toSet())
            val uses = listOf(use(pay, vein), use(pay, balm))
            alice.answers(Answer.ManaPayment(if (veinFirst) uses else uses.reversed()))
            assertEquals(0, alice.life)
        }
        scenario {
            val pay = begin()
            assertFails { alice.answers(Answer.ManaPayment(listOf(use(pay, vein)))) }
        }
        // without anything that gains, one that costs too much isn't offered
        scenario {
            alice.battlefield(vow, vein, "Swamp")
            alice.hand(black)
            alice.life = 2
            perform(Input.Cast(alice.id, card(black)))
            assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Ability && it.source == card(vein) })
        }
    }

    // CR 104.3b, 601.2g: Autotap uses what gains life only where life is needed, and to stay above 0 life
    @Test
    fun autotapGainsLifeOnlyWhereItIsNeeded() {
        for ((have, left) in listOf(4 to 1, 3 to 1)) scenario {
            alice.battlefield(vein, balm)
            alice.hand(black)
            alice.life = have
            alice.casts(black)
            assertEquals(left, alice.life)
        }
    }

    // CR 601.2g: with many of each it is still told for certain
    @Test
    fun withManyOfEachItIsStillTold() {
        val chasm = Cards.invent("Dry Abyss", null, "Land", "{T}, Pay 40 life: Add {B}.")
        scenario {
            alice.battlefield(vow, *Array(12) { balm }, *Array(6) { chasm })
            alice.hand(black)
            alice.life = 27
            assertEquals(emptyList(), castable())
            alice.life = 28
            assertEquals(listOf<String?>(black), castable())
            alice.casts(black)
            assertEquals(0, alice.life)
        }
    }

    // CR 614.1a, 119.4: a replacement that applies only while there is little life, read with the life there is then
    @Test
    fun aReplacementThatReadsTheLifeTotalIsReadAsItIsThen() {
        val phial = Cards.invent("Husk Phial", "{3}", "Artifact", "If you would gain life while you have 5 or less life, you gain twice that much life instead.")
        val chasm = Cards.invent("Dry Gorge", null, "Land", "{T}, Pay 8 life: Add {B}.")
        // 4, 6, 7: only the first is doubled; 5, 7, 8
        needs(black, life = 5, left = 0) { alice.battlefield(chasm, balm, balm, phial) }
    }

    // CR 508.1h-j, 119.4: the mana of the costs to attack is made before their life is paid
    @Test
    fun lifeGainedPaysTheLifeOfACostToAttack() {
        val brawler = Cards.invent("Huskgore Brawler", "{1}{R}", "Creature — Human Berserker", "This creature can't attack unless you pay 2 life.", "3/3")
        val moat = Cards.invent("Husk Moat", "{2}{W}", "Enchantment", "Creatures can't attack you unless their controller pays {1} for each creature they control that's attacking you.")
        for (have in listOf(0, 1)) scenario {
            alice.battlefield(vow, brawler, balm)
            alice.life = have
            bob.battlefield(moat)
            advanceTo(TurnStep.DeclareAttackers)
            runCatching { alice.attacks(brawler) }
            (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
            assertEquals(have == 1, state.combat?.attackers.orEmpty().any { it.id == card(brawler) }, "with $have life")
            assertEquals(0, alice.life)
        }
    }
}
