package arcanum.engine.sets.jou

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** JOU chunk 01: what strive and its relatives add to a spell's cost for the targets it has (CR 601.2f), whatever those targets are called in the
 * spell's own text. */
class JouChunk01StriveCostScenariosTest {
    private val cinders = Cards.invent("Reduce to Cinders", "{2}{G}", "Instant", """
        Strive — This spell costs {2}{G} more to cast for each target beyond the first.
        Destroy any number of target artifacts and/or enchantments.
    """)
    private val drill = Cards.invent("Bowmaidens' Drill", "{1}{G}", "Instant", """
        Strive — This spell costs {G} more to cast for each target beyond the first.
        Until end of turn, any number of target creatures each get +1/+1 and gain "{T}: This creature fights another target creature."
    """)
    private val hush = Cards.invent("Sundering Hush", "{5}", "Sorcery", """
        This spell costs {1} less to cast for each target creature.
        Destroy any number of target artifacts and/or creatures.
    """)
    private val typedHush = Cards.invent("Sorted Hush", "{1}", "Sorcery", """
        This spell costs {1} more to cast for each creature type among target creatures.
        Until end of turn, any number of target creatures each get +1/+0 and gain "{T}: This creature fights another target creature."
    """)
    private val secondBear = Cards.invent("Jou1 Ridge Bear", "{1}{G}", "Creature — Bear", "", "3/3")
    private val forests = Array(9) { "Forest" }

    private fun cindersPays(targets: List<String>, lands: Int) = scenario(players = 3) {
        alice.battlefield(*forests)
        alice.hand(cinders)
        bob.battlefield(Plain.idol, Plain.charm)
        carol.battlefield(Plain.golem)
        alice.casts(cinders, targets = targets)
        resolveAll()
        assertEquals(lands, tappedOf(alice))
        expect { targets.forEach { card(it).zone shouldBe Zone.Graveyard } }
    }

    // CR 601.2c, 601.2f: the targets are chosen first, then each beyond the first adds {2}{G}; they may be different players' and of different types
    @Test
    fun oneTargetCostsNoMore() = cindersPays(listOf(Plain.idol), lands = 3)

    @Test
    fun aSecondTargetCostsStrivesAmountMore() = cindersPays(listOf(Plain.idol, Plain.charm), lands = 6)

    @Test
    fun aThirdTargetCostsItTwice() = cindersPays(listOf(Plain.idol, Plain.charm, Plain.golem), lands = 9)

    // CR 115.6, 601.2f: no target at all is allowed, and costs the printed mana cost, never less
    @Test
    fun noTargetCostsTheManaCost() = scenario(players = 3) {
        alice.battlefield(*forests)
        alice.hand(cinders)
        bob.battlefield(Plain.idol)
        castsAtNothing(alice, cinders)
        resolveAll()
        assertEquals(3, tappedOf(alice))
        expect { Plain.idol.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f: five lands can't pay {4}{G}{G}
    @Test
    fun aSecondTargetCantBePaidWithFiveLands() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(cinders)
        bob.battlefield(Plain.idol, Plain.charm)
        alice.casts(cinders, targets = listOf(Plain.idol, Plain.charm))
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    private fun drillPays(targets: List<String>, lands: Int) = scenario(players = 3) {
        alice.battlefield(*forests, Plain.elf)
        alice.hand(drill)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        alice.casts(drill, targets = targets)
        resolveAll()
        assertEquals(lands, tappedOf(alice))
    }

    // CR 601.2f: strive {G}, with the targets of a sentence that begins with its duration
    @Test
    fun theDrillCostsMoreForEachTargetBeyondTheFirst() {
        drillPays(listOf(Plain.elf), lands = 2)
        drillPays(listOf(Plain.elf, Plain.bear), lands = 3)
        drillPays(listOf(Plain.elf, Plain.bear, Plain.ogre), lands = 4)
    }

    // CR 601.2f: "for each target creature" counts only the creatures among artifacts and creatures: two of three targets, {5} less {2}
    @Test
    fun onlyTheTargetCreaturesAreCounted() = scenario {
        alice.battlefield(*forests)
        alice.hand(hush)
        bob.battlefield(Plain.idol, Plain.golem, Plain.bear, Plain.ogre)
        alice.casts(hush, targets = listOf(Plain.idol, Plain.golem, Plain.bear))
        resolveAll()
        assertEquals(3, tappedOf(alice))
        expect { Plain.ogre.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f, 205.3m: two Bears and an Ogre are two creature types: {1} and {1}{1}; the untargeted Elf's type isn't among them
    @Test
    fun eachCreatureTypeAmongTheTargetsIsCountedOnce() = scenario {
        alice.battlefield(*forests, Plain.elf)
        alice.hand(typedHush)
        bob.battlefield(Plain.bear, secondBear, Plain.ogre)
        alice.casts(typedHush, targets = listOf(Plain.bear, secondBear, Plain.ogre))
        resolveAll()
        assertEquals(3, tappedOf(alice))
    }
}
