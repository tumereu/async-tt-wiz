package arcanum.engine.sets.m21

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 7 of M21: an all-players discard and life loss with a draw, and a "sacrifice a creature or discard a creature card" cost. */
class M21Chunk07DrawScenariosTest {
    private val deal = Cards.invent("Raw Bargain", "{4}{B}{B}", "Sorcery",
        "You draw two cards and each opponent discards two cards. Each player loses 2 life.")
    private val lurker = Cards.invent("Pit Skulker", "{3}{B}", "Creature — Horror",
        "When this creature enters, you may sacrifice a creature or discard a creature card. If you do, draw a card.", "3/4")

    // CR 101.4, 608.2c: each opponent (not just one) discards two; every player, the caster included, loses 2 life
    @Test
    fun bargainMakesEveryOpponentDiscardAndEveryPlayerLoseLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(deal)
        alice.library("Island", "Forest", "Mountain")
        bob.hand("Plains", "Mountain")
        carol.hand("Forest", "Island")
        alice.casts(deal)
        playOut()
        expect {
            alice.hand has "Island"
            alice.hand has "Forest"
            bob.graveyard has "Plains"
            bob.graveyard has "Mountain"
            carol.graveyard has "Forest"
            carol.graveyard has "Island"
            alice.life shouldBe 18
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 701.9 (discard), 608.2c: a non-creature card can't pay the discard, so the creature card goes and the land stays
    @Test
    fun skulkerDiscardingACreatureCardDrawsACard() = scenario {
        alice.hand(lurker, Plain.bear, "Forest")
        alice.library("Island")
        alice.castsWithoutCosts(lurker)
        playOut(Plain.bear, options = listOf("discard"))
        expect {
            alice.graveyard has Plain.bear
            alice.hand has "Forest"
            alice.hand has "Island"
        }
    }

    // CR 701.21a, 608.2c: a land card is no creature card, so the only payment is sacrificing the Skulker itself, which is a creature when it resolves
    @Test
    fun skulkerWithOnlyALandInHandCanOnlySacrificeItself() = scenario {
        alice.hand(lurker, "Forest")
        alice.library("Island")
        alice.castsWithoutCosts(lurker)
        playOut(options = listOf("sacrifice", "discard"))
        expect {
            alice.graveyard has lurker
            alice.hand has "Forest"
            alice.hand has "Island"
        }
    }
}
