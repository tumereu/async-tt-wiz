package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.api.NumericProperty
import arcanum.api.Total
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER fixes: a cost can't be paid in part (CR 118.3). Costs that remove several counters from permanents, one that names an object which is gone,
 * one that puts counters where none can go; and no question about casting a card that isn't there. The cards are probes with invented wordings.
 */
class AerFixCostsScenariosTest {
    private val broker = Cards.invent("Aer Counter Broker", "{2}", "Artifact", "{1}, Remove two +1/+1 counters from a creature you control: Draw a card.")
    private val pooledBroker = Cards.invent("Aer Pooled Broker", "{2}", "Artifact", "{1}, Remove two +1/+1 counters from among creatures you control: Draw a card.")
    private val steepToll = Cards.invent("Aer Steep Toll Golem", "{3}", "Artifact",
        "When this artifact enters, you may remove two +1/+1 counters from a creature you control. If you do, draw a card.")
    private val sharedToll = Cards.invent("Aer Shared Toll Golem", "{3}", "Artifact",
        "When this artifact enters, you may remove two +1/+1 counters from among creatures you control. If you do, draw a card.")
    private val scribe = Cards.invent("Aer Parting Scribe", "{1}{W}", "Creature — Human Cleric",
        "When this creature dies, you may exile this card from your graveyard. If you do, draw a card.", "1/1")
    private val witherer = Cards.invent("Aer Withering Toll", "{2}{B}", "Creature — Zombie",
        "When this creature enters, you may put a -1/-1 counter on another creature you control. If you do, draw a card.", "2/2")
    private val stillness = Cards.invent("Aer Grave Stillness", "{2}{W}", "Enchantment", "Counters can't be put on artifacts, creatures, enchantments, or lands.")
    private val chain = Cards.invent("Aer Frostbound Chain", "{1}{U}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature can't become untapped and can't have counters put on it.")
    private val censer = Cards.invent("Aer Blistering Censer", "{2}", "Artifact", "{1}, Put a -1/-1 counter on a creature you control: You gain 1 life.")
    private val keeper = Cards.invent("Aer Vault Keeper", "{4}", "Artifact Creature — Construct",
        "When this creature dies, reveal cards from the top of your library until you reveal a nonland card with mana value 3 or less. You may cast that card without paying its mana cost. Put all revealed cards not cast this way on the bottom of your library in a random order.", "3/3")
    private val prospect = Cards.invent("Aer Deep Prospect", "{3}{R}", "Enchantment",
        "When this enchantment enters, exile cards from the top of your library until you exile a nonland card. You may cast it without paying its mana cost if that spell's mana value is 8 or less. If you don't, put that card into your hand.")
    private val echo = Cards.invent("Aer Mirrored Echo", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val ruin = Cards.invent("Aer Plain Ruin", "{1}{B}", "Instant", "Destroy target creature.")
    private val sweep = Cards.invent("Aer Grave Sweep", "{W}", "Instant", "Exile target card from a graveyard.")
    private val leash = Cards.invent("Aer Frayed Leash", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val cub = Cards.invent("Aer Barrow Cub", "{G}", "Creature — Bear", "", "1/1")
    private val bear = Cards.invent("Aer Barrow Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Aer Barrow Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val rival = Cards.invent("Aer Barrow Rival", "{3}{G}", "Creature — Ox", "", "4/4")

    private val plus = CounterKind.PowerToughness(1, 1)
    private val minus = CounterKind.PowerToughness(-1, -1)

    private fun Scenario.offered(name: String): Boolean =
        Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }

    /** Pays the open mana payment as the engine suggests. */
    private fun Scenario.pays() {
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // ---- Several counters from one permanent

    /** Two counters come from one creature: the Cub, with one, is no choice, and neither is Bob's Rival. */
    // CR 118.3 (a cost is paid in full or not at all), 602.2b
    @Test
    fun aCostOfTwoCountersOffersOnlyCreaturesWithTwo() = scenario(players = 3) {
        alice.battlefield(broker, "Forest")
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.battlefield(bear, counters = listOf(plus to 2))
        alice.battlefield(ox, counters = listOf(plus to 3))
        bob.battlefield(rival, counters = listOf(plus to 4))
        alice.library("Island")
        alice.activates(broker)
        assertEquals(setOf(card(bear), card(ox)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(ox)
        pays()
        resolveAll()
        expect {
            ox.counters(plus) shouldBe 1
            bear.counters(plus) shouldBe 2
            alice.hand has "Island"
        }
    }

    /** With one counter on the Cub only, the ability isn't offered and can't be activated. */
    // CR 118.3, 602.2b
    @Test
    fun oneCounterDoesntPayForTwo() = scenario {
        alice.battlefield(broker, "Forest")
        alice.battlefield(cub, counters = listOf(plus to 1))
        assertFalse(offered(broker))
        assertEquals("Not enough to remove counters from: 0 of 1", assertFailsWith<IllegalArgumentException> { alice.activates(broker) }.message)
        expect { cub.counters(plus) shouldBe 1 }
    }

    /** The same cost paid as an ability resolves: the Cub's one counter isn't two, so it can't be chosen for it. */
    // CR 118.3, 118.12, 608.2d
    @Test
    fun aTollOfTwoCountersOffersOnlyCreaturesWithTwo() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.battlefield(bear, counters = listOf(plus to 2))
        alice.battlefield(ox, counters = listOf(plus to 3))
        alice.hand(steepToll)
        alice.library("Island")
        alice.casts(steepToll)
        resolveAll()
        may(true)
        assertEquals(setOf(card(bear), card(ox)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(bear)
        expect {
            bear.counters(plus) shouldBe 0
            cub.counters(plus) shouldBe 1
            alice.hand has "Island"
        }
    }

    // ---- Several counters from among permanents

    /** One counter among Alice's creatures doesn't pay for two, whatever Bob's have: the ability isn't offered and can't be activated. */
    // CR 118.3, 602.2b
    @Test
    fun countersFromAmongMustBeThere() = scenario(players = 3) {
        alice.battlefield(pooledBroker, "Forest")
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.battlefield(ox, counters = listOf(minus to 3))
        bob.battlefield(rival, counters = listOf(plus to 4))
        assertFalse(offered(pooledBroker))
        assertEquals("Their total +1/+1 counters can't reach 2", assertFailsWith<IllegalArgumentException> { alice.activates(pooledBroker) }.message)
    }

    /** Two creatures with a counter each pay together; one of them alone is refused as the choice is made. */
    // CR 118.3, 601.2h, 602.2b
    @Test
    fun creaturesGiveTheCountersTogether() = scenario {
        alice.battlefield(pooledBroker, "Forest")
        alice.battlefield(cub, bear, counters = listOf(plus to 1))
        alice.library("Island")
        assertTrue(offered(pooledBroker))
        alice.activates(pooledBroker)
        assertEquals(Total(NumericProperty.Counters(plus), Value.Fixed(2)), decision<Decision.ChooseObjects>().total)
        assertFalse(CastScreen.selection(state, listOf(TargetRef.Object(card(cub)))).done, "one counter isn't two")
        assertTrue(CastScreen.selection(state, listOf(TargetRef.Object(card(cub)), TargetRef.Object(card(bear)))).done)
        assertEquals("Their total +1/+1 counters must be at least 2", assertFailsWith<IllegalArgumentException> { alice.chooses(cub) }.message)
        alice.chooses(cub, bear)
        pays()
        resolveAll()
        expect {
            cub.counters(plus) shouldBe 0
            bear.counters(plus) shouldBe 0
            alice.hand has "Island"
        }
    }

    /** With more counters on the chosen creatures than the cost takes, Alice says which creature gives each. */
    // CR 118.3, 601.2h (the payer chooses how the cost is paid), 602.2b
    @Test
    fun thePayerSaysHowManyCountersEachCreatureGives() = scenario {
        alice.battlefield(pooledBroker, "Forest")
        alice.battlefield(cub, bear, counters = listOf(plus to 2))
        alice.library("Island")
        alice.activates(pooledBroker)
        alice.chooses(cub, bear)
        assertEquals(listOf("$cub: +1/+1", "$bear: +1/+1"), decision<Decision.ChooseOption>().options)
        option(cub)
        option(bear)
        pays()
        resolveAll()
        expect {
            cub.counters(plus) shouldBe 1
            bear.counters(plus) shouldBe 1
            alice.hand has "Island"
        }
    }

    /** Paid as an ability resolves: no creature has two, two of them have one each, and those two counters are the cost, not two from each. */
    // CR 118.3, 118.12, 608.2d
    @Test
    fun aTollFromAmongIsPaidTogether() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(cub, bear, counters = listOf(plus to 1))
        alice.battlefield(ox, counters = listOf(plus to 1))
        alice.hand(sharedToll)
        alice.library("Island")
        alice.casts(sharedToll)
        resolveAll()
        may(true)
        assertFailsWith<IllegalArgumentException> { alice.chooses(cub) }
        alice.chooses(cub, ox)
        expect {
            cub.counters(plus) shouldBe 0
            ox.counters(plus) shouldBe 0
            bear.counters(plus) shouldBe 1
            alice.hand has "Island"
        }
    }

    /** One counter among all of Alice's creatures: the toll can't be paid, so it isn't asked and draws nothing. */
    // CR 118.3, 118.12
    @Test
    fun aTollFromAmongThatCantBeMetIsntAsked() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.hand(sharedToll)
        alice.library("Island")
        alice.casts(sharedToll)
        resolveAll()
        assertNull(pending, "one counter can't pay for two")
        expect {
            alice.hand.isEmpty()
            cub.counters(plus) shouldBe 1
        }
    }

    // ---- Costs on something that isn't there

    /** The Scribe itself dies: its card is in the graveyard, exiling it pays. */
    // CR 603.6c, 118.12
    @Test
    fun aDeadCardPaysWithItself() = scenario {
        alice.battlefield(scribe, "Swamp", "Swamp")
        alice.hand(ruin)
        alice.library("Island")
        alice.casts(ruin, target = scribe)
        resolveAll()
        may(true)
        expect {
            alice.exile has scribe
            alice.hand has "Island"
        }
    }

    /** A token copy of the Scribe dies: no card of it is in the graveyard, so nothing can be exiled, nothing is asked and no card is drawn. */
    // CR 118.3, 111.7 (a token that left the battlefield ceases to exist), 704.5d
    @Test
    fun aTokenHasNoCardToExileAsACost() = scenario {
        alice.battlefield(scribe, "Swamp", "Swamp", "Island", "Island", "Island")
        alice.hand(echo, ruin)
        alice.library("Forest", "Forest")
        alice.casts(echo, target = scribe, paying = listOf("Island", "Island", "Island"))
        resolveAll()
        val token = state.battlefield.single { state.obj(it)?.token == true }
        alice.casts(ruin)
        answer(Answer.Targets(listOf(TargetRef.Object(token))))
        pays()
        resolveAll()
        assertNull(pending, "there is no card to exile")
        expect {
            alice.library.size shouldBe 2
            alice.hand.isEmpty()
            scribe.zone shouldBe Zone.Battlefield
        }
    }

    /** Bob exiles the dead Scribe's card with the trigger on the Stack: it can't be exiled from the graveyard any more. */
    // CR 118.3, 400.7 (in exile it is a new object)
    @Test
    fun aCardGoneFromTheGraveyardPaysNothing() = scenario(players = 3) {
        alice.battlefield(scribe, "Swamp", "Swamp")
        alice.hand(ruin)
        alice.library("Forest")
        bob.battlefield("Plains")
        bob.hand(sweep)
        alice.casts(ruin, target = scribe)
        allPass()
        alice.passes()
        bob.casts(sweep, target = scribe)
        resolveAll()
        assertNull(pending, "it isn't in the graveyard")
        expect {
            alice.library.size shouldBe 1
            alice.exile has scribe
        }
    }

    /** "You may put a -1/-1 counter on another creature you control" with no other creature: nothing to put it on, no card (Bob's Rival isn't hers). */
    // CR 118.3, 118.12
    @Test
    fun aCounterWithNothingToPutItOnPaysNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(witherer)
        alice.library("Island")
        bob.battlefield(rival)
        alice.casts(witherer)
        resolveAll()
        assertNull(pending, "no other creature of hers")
        expect { alice.hand.isEmpty() }
    }

    /** The same with the Cub there, but no counter can be put on a creature: that can't be paid either. */
    // CR 118.3, 122.1, 614.17b (a cost that includes an event that can't happen can't be chosen)
    @Test
    fun aCounterThatCantBePutPaysNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", cub, stillness)
        alice.hand(witherer)
        alice.library("Island")
        alice.casts(witherer)
        resolveAll()
        assertNull(pending, "counters can't be put on the Cub")
        expect {
            alice.hand.isEmpty()
            cub.counters(minus) shouldBe 0
        }
    }

    /** With two other creatures Alice says which one gets the counter, and draws. */
    // CR 118.12, 608.2d
    @Test
    fun aCounterOnAnotherCreaturePays() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear, ox)
        alice.hand(witherer)
        alice.library("Island")
        alice.casts(witherer)
        resolveAll()
        may(true)
        assertEquals(setOf(card(bear), card(ox)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(ox)
        expect {
            ox.counters(minus) shouldBe 1
            alice.hand has "Island"
        }
    }

    /** Alice's chained Ox can't get a counter while her Bear and her Rival can: she is asked among those two, as she activates an ability and as one
     * resolves. */
    // CR 118.3, 602.2b, 614.17b
    @Test
    fun aCounterGoesOnlyOnACreatureThatCanGetIt() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", censer, chain, ox, bear, rival)
        attach(chain, to = ox)
        alice.hand(witherer)
        alice.library("Island", "Plains")
        val can = setOf(card(bear), card(rival))
        alice.activates(censer)
        assertEquals(can, decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(rival)
        pays()
        resolveAll()
        alice.casts(witherer)
        resolveAll()
        may(true)
        assertEquals(can, decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(rival)
        expect {
            rival.counters(minus) shouldBe 2
            ox.counters(minus) shouldBe 0
            alice.life shouldBe 21
            alice.hand has "Island"
        }
    }

    /** Only the chained Ox is there: the ability isn't offered, and as the other resolves nothing is asked and no card drawn. */
    // CR 118.3, 118.12, 614.17b
    @Test
    fun aCreatureThatCantGetTheCounterPaysNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", censer, chain, ox)
        attach(chain, to = ox)
        alice.hand(witherer)
        alice.library("Island")
        assertFalse(offered(censer), "only the Ox, which can't get the counter")
        alice.casts(witherer)
        resolveAll()
        assertNull(pending, "the Ox can't get the counter")
        expect {
            alice.hand.isEmpty()
            ox.counters(minus) shouldBe 0
        }
    }

    // ---- "You may cast that card" with no card

    /** No nonland card with mana value 3 or less in the library: all of it is revealed and put back, and there is nothing to ask. */
    // CR 608.2d (an impossible option can't be chosen), 609.3
    @Test
    fun noCardFoundAsksNothing() = scenario {
        alice.battlefield(keeper, "Swamp", "Swamp")
        alice.hand(ruin)
        alice.library("Forest", ox, "Island")
        alice.casts(ruin, target = keeper)
        resolveAll()
        assertNull(pending, "no card was found to cast")
        expect {
            alice.library.names.toSet() shouldBe setOf("Forest", ox, "Island")
            stack.isEmpty()
        }
    }

    /** The same where "if you don't" follows: a library of lands is exiled, and no card goes to the hand. */
    // CR 608.2c, 608.2d
    @Test
    fun noCardExiledAsksNothingBeforeIfYouDont() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(prospect)
        alice.library("Forest", "Island")
        alice.casts(prospect)
        resolveAll()
        assertNull(pending, "no card was found to cast")
        expect {
            alice.exile.names.toSet() shouldBe setOf("Forest", "Island")
            alice.hand.isEmpty()
        }
    }

    /** A card found is asked about even when it can't be cast now (an Aura with nothing to enchant): the question doesn't tell which it is. */
    // CR 608.2g, 601.2c, 303.4a
    @Test
    fun aCardThatCantBeCastIsStillAskedAbout() = scenario {
        alice.battlefield(keeper, "Swamp", "Swamp")
        alice.hand(ruin)
        alice.library("Forest", leash, "Island")
        alice.casts(ruin, target = keeper)
        resolveAll()
        may(true)
        expect {
            stack.isEmpty()
            alice.library.names.toSet() shouldBe setOf("Forest", leash, "Island")
        }
    }
}
