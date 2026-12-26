package arcanum.engine.sets.rix

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The RIX chunk 07 cards that give the engine something new, in play: the invented names carry the oracle text of Mutiny, Reckless
 * Rage, Shake the Foundations, Arterial Flow, Champion of Dusk and Kitesail Corsair. The chunk's other cards play as wordings other
 * sets already play and are parser tests only.
 */
class RixChunk07DamageDestroyDrawAbilitiesScenariosTest {
    private val mutiny = Cards.invent("Deckside Mutiny", "{R}", "Sorcery",
        "Target creature an opponent controls deals damage equal to its power to another target creature that player controls.")
    private val fury = Cards.invent("Heedless Fury", "{R}", "Instant",
        "Heedless Fury deals 4 damage to target creature you don't control and 2 damage to target creature you control.")
    private val rock = Cards.invent("Rock the Foundations", "{2}{R}", "Instant", """
        Rock the Foundations deals 1 damage to each creature without flying.
        Draw a card.
    """)
    private val flow = Cards.invent("Venous Flow", "{1}{B}{B}", "Sorcery",
        "Each opponent discards two cards. If you control a Vampire, each opponent loses 2 life and you gain 2 life.")
    private val champion = Cards.invent("Champion of Nightfall", "{3}{B}{B}", "Creature — Vampire Knight",
        "When this creature enters, you draw X cards and you lose X life, where X is the number of Vampires you control.", "4/4")
    private val corsair = Cards.invent("Topsail Corsair", "{1}{U}", "Creature — Human Pirate",
        "This creature has flying as long as it's attacking.", "2/1")

    private val brute = Cards.invent("Rix07 Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val guard = Cards.invent("Rix07 Guard", "{2}{W}", "Creature — Soldier", "", "1/3")
    private val pup = Cards.invent("Rix07 Pup", "{G}", "Creature — Dog", "", "1/1")
    private val bird = Cards.invent("Rix07 Bird", "{W}", "Creature — Bird", "Flying", "1/1")
    private val vampire = Cards.invent("Rix07 Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val zap = Cards.invent("Rix07 Zap", "{R}", "Instant", "Rix07 Zap deals 3 damage to target creature.")

    // CR 115.1, 120.3: the first creature deals the damage and takes none
    @Test
    fun mutinyMakesOneCreatureHitAnotherOfTheSamePlayer() = scenario(players = 3) {
        alice.hand(mutiny)
        bob.battlefield(brute, guard)
        alice.castsWithoutCosts(mutiny, targets = listOf(brute, guard))
        playOut()
        expect {
            bob.graveyard.names shouldBe listOf(guard)
            bob.battlefield has brute
        }
    }

    // CR 601.2c: "that player" is the first target's controller, not just any opponent
    @Test
    fun mutinyCantTargetAnotherOpponentsCreature() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(mutiny)
        bob.battlefield(brute, pup)
        carol.battlefield(guard)
        assertFailsWith<IllegalArgumentException> { alice.casts(mutiny, targets = listOf(brute, guard)) }
        // the second target is still asked for, with Bob's other creature alone on offer
        assertEquals(listOf(target(pup)), (pending as Decision.Targets).options)
        playOut(pup)
        expect {
            bob.graveyard has pup
            carol.battlefield has guard
        }
    }

    // CR 608.2b: with the creature that would deal the damage gone, no damage is dealt
    @Test
    fun mutinyDoesNothingWithoutItsFirstTarget() = scenario {
        alice.hand(mutiny)
        bob.battlefield(brute, guard)
        bob.hand(zap)
        alice.castsWithoutCosts(mutiny, targets = listOf(brute, guard))
        alice.passes()
        bob.castsWithoutCosts(zap, target = brute)
        playOut()
        expect {
            bob.graveyard.names.sortedBy { it } shouldBe listOf(brute, zap).sorted()
            bob.battlefield has guard
        }
    }

    // CR 608.2b: the remaining legal target still takes its own damage
    @Test
    fun furyStillHitsYourCreatureWhenTheOtherIsGone() = scenario {
        alice.battlefield(vampire)
        alice.hand(fury)
        bob.battlefield(brute)
        bob.hand(zap)
        alice.castsWithoutCosts(fury, targets = listOf(brute, vampire))
        alice.passes()
        bob.castsWithoutCosts(zap, target = brute)
        playOut()
        expect {
            bob.graveyard has brute
            alice.graveyard has vampire
        }
    }

    // CR 120.3, 702.9a: every player's creatures without flying
    @Test
    fun rockHitsEveryCreatureWithoutFlying() = scenario(players = 3) {
        alice.battlefield(pup)
        alice.hand(rock)
        alice.library("Island", "Forest")
        bob.battlefield(bird)
        carol.battlefield(pup)
        alice.castsWithoutCosts(rock)
        playOut()
        expect {
            alice.graveyard has pup
            carol.graveyard has pup
            bob.battlefield has bird
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // CR 701.9, 119.3: each opponent discards and loses life; the caster gains 2 once
    @Test
    fun flowDrainsEachOpponentWithAVampire() = scenario(players = 3) {
        alice.battlefield(vampire)
        alice.hand(flow)
        bob.hand("Island", "Forest")
        carol.hand("Swamp")
        alice.castsWithoutCosts(flow)
        playOut("Island", "Forest", "Swamp")
        expect {
            bob.hand.isEmpty()
            carol.hand.isEmpty()
            alice.life shouldBe 22
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 608.2c: without a Vampire of your own (an opponent's doesn't count) only the discard happens
    @Test
    fun flowOnlyDiscardsWithoutYourOwnVampire() = scenario {
        alice.hand(flow)
        bob.battlefield(vampire)
        bob.hand("Island", "Forest")
        alice.castsWithoutCosts(flow)
        playOut("Island", "Forest")
        expect {
            bob.hand.isEmpty()
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 608.2h: counted as the ability resolves, the Champion itself included, opponents' Vampires not
    @Test
    fun championCountsYourVampires() = scenario {
        alice.battlefield(vampire)
        alice.hand(champion)
        alice.library("Island", "Forest", "Swamp")
        bob.battlefield(vampire)
        alice.castsWithoutCosts(champion)
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Island", "Forest")
            alice.life shouldBe 18
        }
    }

    // CR 611.3a, 508.1k, 702.9b: it flies once declared as an attacker, so a creature without flying can't block it; CR 511.3:
    // it stops as combat ends
    @Test
    fun corsairFliesOnlyWhileAttacking() = scenario {
        alice.battlefield(corsair)
        bob.battlefield(guard, bird)
        turn(step = TurnStep.PrecombatMain)
        expect { corsair lacksKeyword Keyword.Flying }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(corsair)
        expect { corsair hasKeyword Keyword.Flying }
        advanceTo(TurnStep.DeclareBlockers)
        // the Bird could block, so blockers are asked for
        assertFailsWith<IllegalArgumentException> { bob.blocks(guard to corsair) }
        bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            corsair lacksKeyword Keyword.Flying
            bob.life shouldBe 18
        }
    }
}
