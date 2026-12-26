package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 06 in play, energy (CR 107.14, 122.1): the invented names carry the oracle text of Aether Chaser, Aethergeode Miner, Consulate
 * Turret, Glint-Sleeve Siphoner, Gonti's Aether Heart, Gonti's Machinations, Peema Aether-Seer, Scrapper Champion and Shielded Aether Thief.
 * The chunk's other cards play as these do and are parser tests only.
 */
class AerChunk06EnergyScenariosTest {
    private val pursuer = Cards.invent("Rivetgate Pursuer", "{1}{R}", "Creature — Human Artificer", """
        First strike
        When this creature enters, you get {E}{E} (two energy counters).
        Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
    """, "2/1")
    private val prospector = Cards.invent("Blinkstone Prospector", "{1}{W}", "Creature — Dwarf Scout", """
        Whenever this creature attacks, you get {E}{E} (two energy counters).
        Pay {E}{E}: Exile this creature, then return it to the battlefield under its owner's control.
    """, "3/1")
    private val sparkgun = Cards.invent("Precinct Sparkgun", "{3}", "Artifact", """
        {T}: You get {E} (an energy counter).
        {T}, Pay {E}{E}{E}: This artifact deals 2 damage to target player or planeswalker.
    """)
    private val leech = Cards.invent("Cufflink Leech", "{1}{B}", "Creature — Human Rogue", """
        Menace
        Whenever this creature enters or attacks, you get {E} (an energy counter).
        At the beginning of your upkeep, you may pay {E}{E}. If you do, you draw a card and you lose 1 life.
    """, "2/1")
    private val heart = Cards.invent("Vorrel's Humming Heart", "{6}", "Legendary Artifact", """
        Whenever Vorrel's Humming Heart or another artifact you control enters, you get {E}{E} (two energy counters).
        Pay eight {E}, Exile Vorrel's Humming Heart: Take an extra turn after this one.
    """)
    private val schemes = Cards.invent("Vorrel's Schemes", "{B}", "Enchantment", """
        Whenever you lose life for the first time each turn, you get {E}. (You get an energy counter. Damage causes loss of life.)
        Pay {E}{E}, Sacrifice this enchantment: Each opponent loses 3 life. You gain life equal to the life lost this way.
    """)
    private val seer = Cards.invent("Rootway Current-Seer", "{3}{G}", "Creature — Elf Druid", """
        When this creature enters, you get an amount of {E} (energy counters) equal to the greatest power among creatures you control.
        Pay {E}{E}{E}: Target creature blocks this turn if able.
    """, "3/2")
    private val champion = Cards.invent("Junkring Champion", "{3}{R}", "Creature — Human Artificer", """
        Double strike (This creature deals both first-strike and regular combat damage.)
        When this creature enters, you get {E}{E} (two energy counters).
        Whenever this creature attacks, you may pay {E}{E}. If you do, put a +1/+1 counter on it.
    """, "2/2")
    private val thief = Cards.invent("Umbral Current Thief", "{1}{U}", "Creature — Vedalken Rogue", """
        Flash (You may cast this spell any time you could cast an instant.)
        Whenever this creature blocks, you get {E} (an energy counter).
        {T}, Pay {E}{E}{E}: Draw a card.
    """, "0/4")

    private val swiftEnd = Cards.invent("Aer06 Swift End", "{B}", "Instant", "Destroy target creature.")
    private val longCon = Cards.invent("Aer06 Long Con", "{U}", "Instant", "Gain control of target creature.")
    private val envoy = Cards.invent("Aer06 Quiet Envoy", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "4")

    private val energy = CounterKind.Energy
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Nothing is asked and nothing waits on the Stack. */
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    // ---- Rivetgate Pursuer (Aether Chaser)

    /** Alice attacks with [energyBefore] energy; the attack trigger resolves as far as its question, if there is one. */
    private fun Scenario.pursuerAttacksWith(energyBefore: Int) {
        alice.battlefield(pursuer)
        alice.counters(energy, energyBefore)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pursuer)
        resolveAll()
    }

    // CR 118.12, 107.14
    @Test
    fun pursuerPaysTwoEnergyForAServo() = scenario {
        pursuerAttacksWith(3)
        may(true)
        quiet()
        expect {
            alice.battlefield has "Servo Token"
            "Servo Token".power shouldBe 1
            alice.counters(energy) shouldBe 1
        }
    }

    // CR 118.12: the payment is a choice, and without it nothing is created
    @Test
    fun pursuerMayKeepItsEnergy() = scenario {
        pursuerAttacksWith(2)
        may(false)
        quiet()
        expect {
            alice.battlefield lacks "Servo Token"
            alice.counters(energy) shouldBe 2
        }
    }

    // CR 118.3: one energy can't pay {E}{E}, and none of it is taken
    @Test
    fun pursuerCantPayWithOneEnergy() = scenario {
        pursuerAttacksWith(1)
        quiet()
        expect {
            alice.battlefield lacks "Servo Token"
            alice.counters(energy) shouldBe 1
        }
    }

    // ---- Blinkstone Prospector (Aethergeode Miner)

    /** The attack's energy pays for leaving at once: the returned Prospector is untapped, out of combat, and Bob takes nothing. */
    // CR 400.7, 506.4
    @Test
    fun prospectorLeavesCombatAsANewObject() = scenario {
        alice.battlefield(prospector)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prospector)
        val attacker = card(prospector)
        resolveAll()
        expect {
            alice.counters(energy) shouldBe 2
            prospector.tapped shouldBe true
        }
        alice.activates(prospector)
        resolveAll()
        assertNotEquals(attacker, card(prospector))
        expect {
            alice.counters(energy) shouldBe 0
            alice.battlefield has prospector
            prospector.tapped shouldBe false
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    /** Activated twice: the first to resolve makes a new object, which the other ability no longer finds. */
    // CR 400.7
    @Test
    fun prospectorsSecondActivationFindsNothing() = scenario {
        alice.battlefield(prospector)
        alice.counters(energy, 4)
        alice.activates(prospector)
        alice.activates(prospector)
        expect {
            alice.counters(energy) shouldBe 0
            stack.size shouldBe 2
        }
        allPass()
        val returned = card(prospector)
        expect { stack.size shouldBe 1 }
        resolveAll()
        assertEquals(returned, card(prospector))
        expect { alice.battlefield has prospector }
    }

    /** Bob, who gained control of Alice's Prospector, pays with his own energy; it returns to Alice. */
    // CR 109.5 (the player who activated it pays), 108.3 (its owner), 611.2c
    @Test
    fun prospectorReturnsToItsOwner() = scenario(players = 3) {
        alice.battlefield(prospector)
        alice.counters(energy, 2)
        bob.battlefield("Island")
        bob.hand(longCon)
        bob.counters(energy, 2)
        turn(number = 2, active = bob)
        bob.casts(longCon, target = prospector)
        resolveAll()
        expect { prospector.controller shouldBe bob.id }
        bob.activates(prospector)
        resolveAll()
        expect {
            prospector.controller shouldBe alice.id
            bob.counters(energy) shouldBe 0
            alice.counters(energy) shouldBe 2
        }
    }

    // ---- Precinct Sparkgun (Consulate Turret)

    // CR 605.1a: energy isn't mana, so the ability uses the Stack
    @Test
    fun sparkgunChargesThroughTheStack() = scenario {
        alice.battlefield(sparkgun)
        alice.activates(sparkgun, ability = 0)
        expect {
            stack.size shouldBe 1
            alice.counters(energy) shouldBe 0
        }
        resolveAll()
        expect {
            alice.counters(energy) shouldBe 1
            sparkgun.tapped shouldBe true
        }
    }

    // CR 120.3c: damage to a planeswalker removes that many loyalty counters
    @Test
    fun sparkgunDamagesAPlaneswalker() = scenario {
        alice.battlefield(sparkgun)
        alice.counters(energy, 3)
        bob.battlefield(envoy, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(sparkgun, ability = 1, target = envoy)
        resolveAll()
        expect {
            envoy.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 20
            alice.counters(energy) shouldBe 0
        }
    }

    // ---- Cufflink Leech (Glint-Sleeve Siphoner)

    // CR 603.2: entering and attacking each trigger it
    @Test
    fun leechGetsEnergyAsItEnters() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(leech)
        alice.casts(leech)
        resolveAll()
        expect { alice.counters(energy) shouldBe 1 }
    }

    // CR 508.3a
    @Test
    fun leechGetsEnergyAsItAttacks() = scenario {
        alice.battlefield(leech)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(leech)
        resolveAll()
        expect { alice.counters(energy) shouldBe 1 }
    }

    // CR 118.12, 503.1a
    @Test
    fun leechTradesEnergyAndLifeForACard() = scenario {
        alice.battlefield(leech)
        alice.counters(energy, 2)
        alice.library("Island", "Island")
        beginStep(TurnStep.Upkeep)
        resolve()
        may(true)
        expect {
            alice.hand has "Island"
            alice.life shouldBe 19
            alice.counters(energy) shouldBe 0
        }
    }

    /** The payment is a choice: declined, Alice keeps her energy and her life and draws nothing. */
    // CR 118.12
    @Test
    fun leechsPaymentIsOptional() = scenario {
        alice.battlefield(leech)
        alice.counters(energy, 2)
        alice.library("Island", "Island")
        beginStep(TurnStep.Upkeep)
        resolve()
        may(false)
        expect {
            alice.hand.isEmpty()
            alice.life shouldBe 20
            alice.counters(energy) shouldBe 2
        }
    }

    // ---- Vorrel's Humming Heart (Gonti's Aether Heart)

    /** The Heart itself and Alice's Idol give two energy each; her Bear and Bob's Idol none. */
    // CR 603.6a, 109.5
    @Test
    fun heartCountsItselfAndItsControllersArtifacts() = scenario {
        alice.battlefield(*Array(8) { "Island" })
        alice.hand(heart, Blb.idol, Blb.bear)
        bob.hand(Blb.idol)
        alice.casts(heart)
        resolveAll()
        expect { alice.counters(energy) shouldBe 2 }
        alice.casts(Blb.idol)
        resolveAll()
        expect { alice.counters(energy) shouldBe 4 }
        alice.castsWithoutCosts(Blb.bear)
        resolveAll()
        bob.castsWithoutCosts(Blb.idol)
        resolveAll()
        expect {
            alice.battlefield has Blb.bear
            bob.battlefield has Blb.idol
            alice.counters(energy) shouldBe 4
            bob.counters(energy) shouldBe 0
        }
    }

    /** Exiled as a cost, before the ability resolves; Alice's extra turn comes before Bob's. */
    // CR 602.2b, 601.2h, 500.7
    @Test
    fun heartGivesAnExtraTurn() = scenario(players = 3) {
        alice.battlefield(heart)
        alice.counters(energy, 9)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island", "Island")
        alice.activates(heart)
        expect {
            alice.exile has heart
            alice.counters(energy) shouldBe 1
            stack.size shouldBe 1
        }
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(alice.id, state.turn.active)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
    }

    // CR 118.3
    @Test
    fun heartNeedsAllEightEnergy() = scenario {
        alice.battlefield(heart)
        alice.counters(energy, 7)
        assertFails { alice.activates(heart) }
    }

    // ---- Vorrel's Schemes (Gonti's Machinations)

    /** Alice's second loss in her turn gives nothing; the damage of Bob's turn is that turn's first loss. */
    // CR 603.2, 119.2, 120.3a
    @Test
    fun schemesTriggerOnTheFirstLossOfEachTurn() = scenario {
        alice.battlefield(schemes, "Swamp", "Swamp")
        alice.hand(Blb.pact, Blb.pact)
        alice.library("Island", "Island")
        bob.battlefield("Mountain")
        bob.hand(Blb.shock)
        bob.library("Island", "Island")
        alice.casts(Blb.pact)
        resolveAll()
        expect {
            alice.life shouldBe 18
            alice.counters(energy) shouldBe 1
        }
        alice.casts(Blb.pact)
        resolveAll()
        expect {
            alice.life shouldBe 16
            alice.counters(energy) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.casts(Blb.shock, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 14
            alice.counters(energy) shouldBe 2
        }
    }

    /** Two creatures deal their combat damage at once: only one of the losses is the first. */
    // CR 510.2, 603.2c
    @Test
    fun schemesTriggerOnceForSimultaneousCombatDamage() = scenario {
        alice.battlefield(schemes)
        bob.battlefield(Blb.bear, Blb.ogre)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Blb.bear, Blb.ogre)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            alice.life shouldBe 15
            alice.counters(energy) shouldBe 1
        }
    }

    /** The first loss of the turn came before the Schemes did, so the next one isn't the first. */
    // CR 603.2
    @Test
    fun schemesDontCountALaterLossAsTheFirst() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(Blb.pact, schemes, Blb.pact)
        alice.casts(Blb.pact)
        resolveAll()
        alice.casts(schemes)
        resolveAll()
        alice.casts(Blb.pact)
        resolveAll()
        expect {
            alice.life shouldBe 16
            alice.battlefield has schemes
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 119.3, 608.2c: both opponents' losses add up
    @Test
    fun schemesDrainEveryOpponent() = scenario(players = 3) {
        alice.battlefield(schemes)
        alice.counters(energy, 2)
        alice.activates(schemes)
        expect { alice.graveyard has schemes }
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 26
            alice.counters(energy) shouldBe 0
        }
    }

    // ---- Rootway Current-Seer (Peema Aether-Seer)

    /** Alice's Boar has power 4; Bob's Giant with power 5 isn't hers. */
    // CR 608.2h, 109.5
    @Test
    fun seerGetsEnergyForHerControllersGreatestPower() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", Blb.boar)
        alice.hand(seer)
        bob.battlefield(Blb.giant)
        alice.casts(seer)
        resolveAll()
        expect { alice.counters(energy) shouldBe 4 }
    }

    /** Bob destroys the Seer with its trigger on the Stack: the greatest power left is the Bear's. */
    // CR 608.2h: worked out as the ability resolves; CR 113.7a: the ability exists without its source
    @Test
    fun seersPowerDoesntCountOnceItIsGone() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", Blb.bear)
        alice.hand(seer)
        bob.battlefield("Swamp")
        bob.hand(swiftEnd)
        alice.casts(seer)
        allPass()
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(swiftEnd, target = seer)
        resolveAll()
        expect {
            alice.graveyard has seer
            alice.counters(energy) shouldBe 2
        }
    }

    // CR 509.1c: declaring no block, or another blocker alone, disobeys a requirement that could be obeyed
    @Test
    fun seerForcesTheTargetToBlock() = scenario {
        alice.battlefield(seer, Blb.bear)
        alice.counters(energy, 3)
        bob.battlefield(Blb.ogre, Blb.giant)
        alice.activates(seer, target = Blb.ogre)
        resolveAll()
        expect { alice.counters(energy) shouldBe 0 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Blb.bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks() }
        assertFailsWith<IllegalArgumentException> { bob.blocks(Blb.giant to Blb.bear) }
        bob.blocks(Blb.ogre to Blb.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has Blb.bear
            bob.life shouldBe 20
        }
    }

    // ---- Junkring Champion (Scrapper Champion)

    /** The counter is there before damage: 3 first-strike and 3 regular damage. */
    // CR 702.4b, 613.4c
    @Test
    fun championStrikesTwiceWithItsCounter() = scenario {
        alice.battlefield(champion)
        alice.counters(energy, 2)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(champion)
        resolveAll()
        may(true)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            champion.counters(p1p1) shouldBe 1
            bob.life shouldBe 14
            alice.counters(energy) shouldBe 0
        }
    }

    // ---- Umbral Current Thief (Shielded Aether Thief)

    /** Cast after attackers are declared, it blocks and gives energy; it can't yet use its {T} ability, even with the energy for it. */
    // CR 702.8a, 509.3a, 302.6
    @Test
    fun thiefAmbushesAnAttacker() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(thief)
        alice.counters(energy, 2)
        bob.battlefield(Blb.bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Blb.bear)
        bob.passes()
        alice.casts(thief)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(thief to Blb.bear)
        resolveAll()
        expect { alice.counters(energy) shouldBe 3 }
        bob.passes()
        assertFails { alice.activates(thief) }
    }

    /** The energy of the block pays for a card; tapped, the Thief still blocks the Bear. */
    // CR 509.1h, 107.14
    @Test
    fun thiefDrawsWhileItBlocks() = scenario {
        alice.battlefield(thief)
        alice.counters(energy, 2)
        alice.library("Island", "Island")
        bob.battlefield(Blb.bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Blb.bear)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(thief to Blb.bear)
        resolveAll()
        bob.passes()
        alice.activates(thief)
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.counters(energy) shouldBe 0
            thief.tapped shouldBe true
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            alice.battlefield has thief
        }
    }
}
