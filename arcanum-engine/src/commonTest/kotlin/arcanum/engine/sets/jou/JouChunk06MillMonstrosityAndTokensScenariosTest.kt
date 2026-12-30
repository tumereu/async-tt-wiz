package arcanum.engine.sets.jou

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** JOU chunk 06: a creature exiled to return a card, each player milling, a creature given up when its controller is dealt combat damage, a becoming-monstrous sweep, and a
 * hand counted as a spell resolves. */
class JouChunk06MillMonstrosityAndTokensScenariosTest {
    private val spinner = Cards.invent("Loomfate Spinner", "{1}{B}{G}", "Enchantment Creature — Spider", """
        Reach
        At the beginning of your upkeep, mill two cards. (Put the top two cards of your library into your graveyard.)
        {1}{B}{G}, Exile this creature: Return target card from your graveyard to your hand.
    """, "2/3")
    private val carouser = Cards.invent("Vinebound Carouser", "{1}{B}", "Creature — Zombie Satyr", "When this creature dies, each player mills three cards.", "1/3")
    private val colossus = Cards.invent("Swarmhide Colossus", "{2}{G}{G}", "Creature — Giant", """
        When you're dealt combat damage, sacrifice this creature.
        {4}{G}{G}: Monstrosity 2. (If this creature isn't monstrous, put two +1/+1 counters on it and it becomes monstrous.)
        As long as this creature is monstrous, it has reach.
    """, "6/6")
    private val hound = Cards.invent("Cinderhowl Hound", "{4}{R}", "Creature — Dog", """
        {5}{R}{R}: Monstrosity 1. (If this creature isn't monstrous, put a +1/+1 counter on it and it becomes monstrous.)
        When this creature becomes monstrous, it deals 2 damage to each opponent and each creature they control.
    """, "4/3")
    private val forethought = Cards.invent("Grim Forethought", "{2}{B}", "Instant",
        "Target creature gets -X/-X until end of turn, where X is the number of cards in your hand.")

    // CR 503.1a, 701.17a: two cards milled in its controller's upkeep; CR 602.2b: exiled as a cost, so it is gone from the battlefield, never a card in the graveyard to return
    @Test
    fun spinnerMillsAndIsExiledToReturnACard() = scenario {
        alice.battlefield(spinner, "Swamp", "Forest", "Forest")
        alice.library(Plain.elf, Plain.idol, "Island", "Island")
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { alice.graveyard.names.toSet() shouldBe setOf(Plain.elf, Plain.idol) }
        alice.activates(spinner, target = Plain.idol)
        playOut()
        expect {
            alice.hand has Plain.idol
            alice.graveyard.names shouldBe listOf(Plain.elf)
            alice.exile has spinner
        }
    }

    // CR 700.4, 701.17a, b: each of three players mills; one with fewer cards mills all they have
    @Test
    fun carouserMillsEachPlayer() = scenario(players = 3) {
        alice.battlefield(carouser)
        alice.library("Island", "Island", "Island", "Island")
        bob.library("Plains", "Plains", "Plains", "Plains", "Plains")
        carol.library("Swamp", "Swamp")
        bob.hand(Plain.doom)
        alice.passes()
        bob.castsWithoutCosts(Plain.doom, target = carouser)
        resolveAll()
        expect {
            listOf(alice, bob, carol).map { it.library.size } shouldBe listOf(1, 2, 0)
            alice.graveyard.size shouldBe 4 // three Islands and the creature
            bob.graveyard.size shouldBe 4 // three Plains and the spell
            carol.graveyard.size shouldBe 2
        }
    }

    // CR 510.2, 603.2c: two attackers' damage at once triggers it once
    @Test
    fun colossusIsSacrificedWhenYouAreDealtCombatDamage() = scenario(players = 3) {
        alice.battlefield(colossus, Plain.elf)
        bob.battlefield(Plain.bear, Plain.ogre)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.bear, Plain.ogre, defender = "alice")
        advanceTo(TurnStep.CombatDamage) // nobody blocks
        expect {
            alice.life shouldBe 15
            stack.size shouldBe 1
        }
        resolveAll()
        expect {
            colossus.zone shouldBe Zone.Graveyard
            Plain.elf.zone shouldBe Zone.Battlefield
        }
    }

    // CR 120.1: neither a spell's damage nor combat damage dealt to another player is combat damage to its controller
    @Test
    fun colossusStaysForOtherDamage() = scenario(players = 3) {
        alice.battlefield(colossus)
        bob.battlefield(Plain.bear)
        bob.hand(Plain.shock)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(Plain.shock, target = "alice")
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.bear, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            alice.life shouldBe 18
            carol.life shouldBe 18
            colossus.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.37a, b: monstrous from then on, with reach as long as it is
    @Test
    fun colossusHasReachOnceMonstrous() = scenario {
        alice.battlefield(colossus, *Array(6) { "Forest" })
        expect { colossus lacksKeyword Keyword.Reach.kind }
        alice.activates(colossus)
        playOut()
        expect {
            colossus.power shouldBe 8
            colossus hasKeyword Keyword.Reach.kind
        }
    }

    // CR 701.37b, 120.3: every opponent and their creatures, not its own side
    @Test
    fun houndBurnsEachOpponentAndTheirCreatures() = scenario(players = 3) {
        alice.battlefield(hound, Plain.elf, *Array(7) { "Mountain" })
        bob.battlefield(Plain.bear, Plain.turtle)
        carol.battlefield(Plain.flyer, Plain.ogre)
        alice.activates(hound)
        playOut()
        expect {
            listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 18, 18)
            hound.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.flyer.zone shouldBe Zone.Graveyard
            Plain.turtle.view.obj?.damage shouldBe 2
            Plain.ogre.view.obj?.damage shouldBe 2
        }
    }

    // CR 611.2d, 608.2h: X is counted as it resolves (the spell itself has left the hand, CR 601.2a) and doesn't change with the hand after that
    @Test
    fun forethoughtCountsTheHandOnce() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(forethought, "Island", "Island", "Plains")
        bob.battlefield(Plain.giant)
        alice.casts(forethought, target = Plain.giant)
        playOut()
        expect { Plain.giant.power to Plain.giant.toughness shouldBe (2 to 2) }
        alice.plays("Plains")
        assertEquals(2, alice.hand.size)
        expect { Plain.giant.power to Plain.giant.toughness shouldBe (2 to 2) }
    }
}
