package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail

/** War of the Spark chunk 07 in play: combat damage to a planeswalker growing the attacker and its power dealt as it dies, a planeswalker
 * sacrificed for counters, a loyalty counter only on a planeswalker of the named subtype, a life gain growing a creature, "can't be blocked"
 * covering a creature that comes under your control later that turn, deaths of your creatures and planeswalkers counted, the second spell of
 * a turn (the creature itself the first), and counters on the other creatures of one name. */
class WarChunk07PutCountersScenariosTest {
    private val butcher = Cards.invent("Graveheap Butcher", "{B}{R}", "Creature — Zombie Warrior", """
        Haste
        Whenever this creature deals combat damage to a player or planeswalker, put a +1/+1 counter on this creature.
        When this creature dies, it deals damage equal to its power to any target.
    """.trimIndent(), "1/1")
    private val mouser = Cards.invent("Gravepurr Tom", "{B}", "Creature — Zombie Cat", """
        Menace (This creature can't be blocked except by two or more creatures.)
        {2}{B}, Sacrifice another creature or planeswalker: Put two +1/+1 counters on this creature.
    """.trimIndent(), "1/1")
    private val company = Cards.invent("Marshal's Company", "{3}{W}", "Creature — Human Soldier", """
        Whenever you gain life, put two +1/+1 counters on this creature.
        {3}{W}: Put a loyalty counter on target Gideon planeswalker.
    """.trimIndent(), "3/3")
    private val strategist = Cards.invent("Vessa, Cryptic Strategist", "{4}{U}{U}", "Legendary Planeswalker — Jace", """
        Whenever you draw your second card each turn, put a +1/+1 counter on target creature you control.
        [+1]: Draw a card.
        [−7]: Creatures you control can't be blocked this turn.
    """.trimIndent(), loyalty = "4")
    private val populace = Cards.invent("Rallying Populace", "{2}{W}", "Creature — Human",
        "Whenever another creature or planeswalker you control dies, put a +1/+1 counter on this creature.", "2/2")
    private val drake = Cards.invent("Thunder Drakeling", "{3}{U}", "Creature — Elemental Drake", """
        Flying
        Whenever you cast your second spell each turn, put a +1/+1 counter on this creature.
    """.trimIndent(), "2/3")
    private val stray = Cards.invent("Petted Stray", "{W}", "Creature — Cat", """
        Lifelink
        When this creature enters, put a +1/+1 counter on each other creature you control named Petted Stray.
    """.trimIndent(), "1/1")

    private val warden = Cards.invent("War07 Oath Warden", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
    private val dawnWarden = Cards.invent("War07 Dawn Warden", "{1}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "2")
    private val seer = Cards.invent("War07 Mist Seer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val ember = Cards.invent("War07 Ember Adept", "{2}{R}", "Legendary Planeswalker — Chandra", "[−1]: You gain 1 life.", loyalty = "1")
    private val bear = Cards.invent("War07 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val fieldBear = Cards.invent("War07 Field Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hound = Cards.invent("War07 Blitz Hound", "{1}{R}", "Creature — Dog", "Haste", "2/2")
    private val strike = Cards.invent("War07 Final Strike", "{B}", "Instant", "Destroy target creature.")
    private val tonic = Cards.invent("War07 Small Tonic", "{W}", "Instant", "You gain 1 life.")
    private val loyalty = CounterKind.Loyalty
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 510.2, 603.2: combat damage to a planeswalker triggers it; CR 603.10a: as it dies, its power as it last existed (2, with the counter)
    @Test
    fun butcherGrowsHittingAPlaneswalkerAndDealsItsPowerAsItDies() = scenario {
        alice.battlefield("Swamp")
        alice.battlefield(butcher)
        alice.hand(strike)
        bob.battlefield(warden, counters = listOf(loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(butcher, defender = warden)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            warden.counters(loyalty) shouldBe 2
            butcher.counters(p1p1) shouldBe 1
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(strike, target = butcher)
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            alice.graveyard has butcher
            bob.life shouldBe 18
        }
    }

    // CR 602.2b, 701.21a: another creature or a planeswalker may be sacrificed as the cost, this creature itself isn't offered
    @Test
    fun mouserSacrificesAPlaneswalkerButNotItself() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(mouser)
        alice.battlefield(seer, counters = listOf(loyalty to 3))
        alice.battlefield(bear)
        alice.activates(mouser)
        val offered = (pending as? Decision.ChooseObjects)?.options ?: fail("No sacrifice asked: $pending")
        assertEquals(setOf(card(seer), card(bear)), offered.toSet())
        alice.chooses(seer)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.graveyard has seer
            alice.battlefield has bear
            mouser.counters(p1p1) shouldBe 2
            mouser.power shouldBe 3
        }
    }

    // CR 115.1, 205.3j: only a Gideon planeswalker can be the target; CR 606.4, 603.2: its loyalty ability's life gain grows the Company
    @Test
    fun companyAddsLoyaltyToAGideonAndGrowsOnLifeGain() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.battlefield(company)
        alice.battlefield(warden, counters = listOf(loyalty to 3))
        alice.battlefield(seer, counters = listOf(loyalty to 3))
        alice.battlefield(dawnWarden, counters = listOf(loyalty to 2))
        alice.activates(company)
        val offered = (pending as? Decision.Targets)?.options ?: fail("No target asked: $pending")
        assertEquals(setOf(target(warden), target(dawnWarden)), offered.toSet())
        targets(warden)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            warden.counters(loyalty) shouldBe 4
            dawnWarden.counters(loyalty) shouldBe 2
        }
        alice.activates(warden)
        resolveAll()
        expect {
            alice.life shouldBe 21
            company.counters(p1p1) shouldBe 2
            seer.counters(loyalty) shouldBe 3
        }
    }

    // CR 611.2c: "can't be blocked" changes no characteristics, so it covers a creature that comes under Alice's control after it resolved
    @Test
    fun strategistsUltimateCoversACreatureCastAfterIt() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.battlefield(strategist, counters = listOf(loyalty to 7))
        alice.battlefield(bear)
        alice.hand(hound)
        bob.battlefield(fieldBear)
        alice.activates(strategist, ability = 1)
        resolveAll()
        alice.casts(hound)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, hound)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(fieldBear to hound) }
        assertFailsWith<Throwable> { bob.blocks(fieldBear to bear) }
    }

    // CR 700.4: another creature and a planeswalker (put into the graveyard at 0 loyalty, CR 704.5i) Alice controls dying each give a counter;
    // an opponent's creature dying doesn't (CR 603.2)
    @Test
    fun populaceCountsYourCreaturesAndPlaneswalkersDying() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.battlefield(populace, bear)
        alice.battlefield(ember, counters = listOf(loyalty to 1))
        alice.hand(strike, strike)
        bob.battlefield(fieldBear)
        alice.casts(strike, target = bear)
        resolveAll()
        alice.activates(ember)
        resolveAll()
        alice.casts(strike, target = fieldBear)
        resolveAll()
        expect {
            alice.graveyard has ember
            bob.graveyard has fieldBear
            populace.counters(p1p1) shouldBe 2
        }
    }

    // CR 603.2: the second spell Alice casts this turn triggers it, the third doesn't; the Drakeling cast as her first spell counts too
    @Test
    fun drakelingCountsItselfAsTheFirstSpell() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Plains", "Plains")
        alice.hand(drake, tonic, tonic)
        alice.casts(drake)
        resolveAll()
        alice.casts(tonic)
        resolveAll()
        alice.casts(tonic)
        resolveAll()
        expect {
            drake.counters(p1p1) shouldBe 1
            drake.power shouldBe 3
        }
    }

    // CR 201.2, 603.6a: each other creature Alice controls with that name; not the one entering, not Bob's, not another name
    @Test
    fun strayCountersTheOtherStraysYouControl() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(stray, stray, bear)
        alice.hand(stray)
        bob.battlefield(stray)
        alice.casts(stray)
        resolveAll()
        expect {
            card(stray, 0).counters(p1p1) shouldBe 1
            card(stray, 1).counters(p1p1) shouldBe 1
            card(stray, 2).counters(p1p1) shouldBe 0
            card(stray, 3).counters(p1p1) shouldBe 0
            bear.counters(p1p1) shouldBe 0
        }
    }
}
