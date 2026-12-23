package arcanum.engine.sets.m19

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Core Set 2019 chunk 11 in play: an extra-turn instant shuffled into its owner's library instead of going to the graveyard after it
 * resolves, when countered and when discarded (3 players), an exchange of control between two players and none between two creatures
 * of one player, a "can't be blocked this turn" judged as the turn goes on, and -X/-X counting the spell's own life gain but not an
 * opponent's (3 players). The cards are invented, with the real cards' exact oracle text.
 */
class M19Chunk11ControlTurnsAbilitiesLifeLookScenariosTest {
    private val ruse = Cards.invent("Turnabout Ruse", "{4}{U}", "Sorcery", "Exchange control of two target creatures.")
    private val spiral = Cards.invent("Spiral of Hours", "{5}{U}{U}", "Instant", """
        Take an extra turn after this one.
        If Spiral of Hours would be put into a graveyard from anywhere, reveal Spiral of Hours and shuffle it into its owner's library instead.
    """)
    private val craving = Cards.invent("Nightterror's Craving", "{B}", "Instant",
        "You gain 1 life. Target creature gets -X/-X until end of turn, where X is the amount of life you gained this turn.")
    private val gatesmasher = Cards.invent("Etherium Gatesmasher", "{4}", "Artifact", """
        When this artifact enters, look at the top five cards of your library. You may reveal a blue or artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        {5}{U}, {T}, Sacrifice this artifact: Creatures you control can't be blocked this turn.
    """)

    private val filler = Cards.invent("Quiet Pebble M19c11", "{1}", "Artifact", "")
    private val prod = Cards.invent("Mind Prod M19c11", "{B}", "Sorcery", "Target player discards a card.")
    private val sip = Cards.invent("Mending Sip M19c11", "{W}", "Instant", "You gain 3 life.")
    private val mule = Cards.invent("Pack Mule M19c11", "{1}{W}", "Creature — Ox", "", "2/2")
    private val boar = Cards.invent("Tusk Boar M19c11", "{2}{G}", "Creature — Boar", "", "3/3")
    private val brute = Cards.invent("Hulking Brute M19c11", "{4}{G}", "Creature — Beast", "", "5/5")
    private val cub = Cards.invent("Hasty Cub M19c11", "{R}", "Creature — Wolf", "Haste", "1/1")

    private fun Scenario.stockLibraries() {
        alice.library(filler, filler, filler, filler)
        bob.library(filler, filler, filler, filler)
        carol.library(filler, filler, filler, filler)
    }

    /** Resolved, it goes to its owner's library instead of the graveyard (CR 608.2n), and Alice's extra turn comes before Bob's. */
    // CR 500.7, 614.1a, 608.2n, 113.6b, 701.24a (3 players)
    @Test
    fun spiralResolvesIntoTheLibraryAndAliceTakesTheNextTurn() = scenario(players = 3) {
        stockLibraries()
        alice.hand(spiral)
        alice.castsWithoutCosts(spiral)
        resolveAll()
        expect {
            alice.graveyard lacks spiral
            alice.library has spiral
            alice.library.size shouldBe 5
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(alice.id, state.turn.active)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
    }

    /** Countered, it doesn't resolve (no extra turn) and is still shuffled into the library instead of the graveyard. */
    // CR 701.6a, 614.1a, 113.6b (it functions on the stack)
    @Test
    fun spiralCounteredGoesToTheLibraryWithoutAnExtraTurn() = scenario {
        alice.library(filler, filler, filler)
        bob.library(filler, filler, filler)
        alice.hand(spiral)
        bob.battlefield("Island", "Island")
        bob.hand("Denial")
        alice.castsWithoutCosts(spiral)
        alice.passes()
        bob.casts("Denial", target = spiral)
        resolveAll()
        expect {
            bob.graveyard has "Denial"
            alice.graveyard lacks spiral
            alice.library has spiral
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(bob.id, state.turn.active)
    }

    /** Discarded from Bob's hand by Alice's spell, it goes into its owner's (Bob's) library. */
    // CR 614.1a, 113.6b (it functions in the hand), 701.9a
    @Test
    fun spiralDiscardedGoesIntoItsOwnersLibrary() = scenario {
        alice.library(filler, filler)
        bob.library(filler, filler)
        alice.hand(prod)
        bob.hand(spiral)
        alice.castsWithoutCosts(prod, target = "bob")
        resolveAll()
        expect {
            bob.graveyard lacks spiral
            bob.hand lacks spiral
            bob.library has spiral
            alice.library lacks spiral
            bob.library.size shouldBe 3
        }
    }

    /** Bob's and Carol's creatures trade controllers; two creatures of one player stay where they are. */
    // CR 701.12a, 701.12b (3 players)
    @Test
    fun ruseExchangesBetweenPlayersButNotWithinOnePlayer() = scenario(players = 3) {
        alice.hand(ruse, ruse)
        bob.battlefield(mule, brute)
        carol.battlefield(boar)
        alice.castsWithoutCosts(ruse, targets = listOf(mule, boar))
        resolveAll()
        expect {
            mule.controller shouldBe carol.id
            boar.controller shouldBe bob.id
        }
        alice.castsWithoutCosts(ruse, targets = listOf(boar, brute))
        resolveAll()
        expect {
            boar.controller shouldBe bob.id
            brute.controller shouldBe bob.id
            mule.controller shouldBe carol.id
        }
    }

    /** "Can't be blocked" changes no characteristics, so a creature cast after the ability resolved can't be blocked either (audit). */
    // CR 611.2c, 509.1b, 602.2
    @Test
    fun gatesmasherMakesLaterCreaturesUnblockableToo() = scenario {
        alice.library(filler, filler, filler, filler, filler, filler)
        alice.battlefield(gatesmasher, mule, "Island", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(cub)
        bob.battlefield(brute)
        alice.activates(gatesmasher)
        resolveAll()
        expect { alice.graveyard has gatesmasher }
        alice.castsWithoutCosts(cub)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mule, cub)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(brute to mule) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(brute to cub) }
    }

    /** X counts Alice's 3 life from earlier and the spell's own 1, not Carol's gain: the 5/5 becomes 1/1. */
    // CR 608.2c (the gain comes first), 608.2h, 613.4c (3 players)
    @Test
    fun cravingCountsTheLifeYouGainedThisTurnIncludingItsOwn() = scenario(players = 3) {
        alice.hand(sip, craving)
        carol.hand(sip)
        bob.battlefield(brute)
        alice.castsWithoutCosts(sip)
        resolveAll()
        alice.passes()
        bob.passes()
        carol.castsWithoutCosts(sip)
        resolveAll()
        expect {
            alice.life shouldBe 23
            carol.life shouldBe 23
        }
        alice.castsWithoutCosts(craving, target = brute)
        resolveAll()
        expect {
            alice.life shouldBe 24
            brute.power shouldBe 1
            brute.toughness shouldBe 1
        }
    }
}
