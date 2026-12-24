package arcanum.engine.sets.rna

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.abilityIndex
import kotlin.test.Test
import kotlin.test.assertFails

/** RNA chunk 10, played: a creature that enters tapped and returns from its owner's graveyard only during their turn after an opponent lost
 * life, with three players. The Gates, the pay-2-life lands and the pay-{1}-or-sacrifice Gate are mechanically the same as RTR's played
 * lands (RtrMonoColorArtifactAndLandCardsScenariosTest); their parser tests are in RnaChunk10ReplacementTest. */
class RnaChunk10ReplacementScenariosTest {
    private val bones = Cards.invent("Rna10 Sewer Bones", "{B}", "Creature — Skeleton Warrior", """
        This creature enters tapped.
        {1}{B}: Return this card from your graveyard to your hand. Activate only during your turn and only if an opponent lost life this turn.
    """, "2/1")
    private val spark = Cards.invent("Rna10 Spark", "{R}", "Instant", "Rna10 Spark deals 1 damage to any target.")
    private val bleed = Cards.invent("Rna10 Self Bleed", "{B}", "Instant", "You lose 1 life.")

    // CR 614.1c: the creature spell resolves and the permanent enters tapped
    @Test
    fun entersTappedWhenCast() = scenario {
        alice.battlefield("Swamp")
        alice.hand(bones)
        alice.casts(bones)
        resolveAll()
        expect { bones.tapped shouldBe true }
    }

    // CR 602.5b, 113.6k: from the graveyard, on your turn, once an opponent (here the third player) lost life this turn (CR 119.3, 120.3a)
    @Test
    fun returnsOnYourTurnAfterAnOpponentLostLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain")
        alice.graveyard(bones)
        alice.hand(spark)
        val returning = abilityIndex(bones, "Return this card", Zone.Graveyard)
        assertFails { alice.activates(bones, ability = returning) }
        alice.casts(spark, target = "carol")
        resolveAll()
        alice.activates(bones, ability = returning)
        resolveAll()
        expect {
            carol.life shouldBe 19
            alice.hand has bones
        }
    }

    // CR 602.5b: your own life loss is no opponent's
    @Test
    fun yourOwnLifeLossDoesNotCount() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(bones)
        alice.hand(bleed)
        alice.casts(bleed)
        resolveAll()
        val returning = abilityIndex(bones, "Return this card", Zone.Graveyard)
        assertFails { alice.activates(bones, ability = returning) }
        expect {
            alice.life shouldBe 19
            alice.graveyard has bones
        }
    }

    // CR 602.5b: "during your turn": an opponent's life loss on another player's turn doesn't let it be activated
    @Test
    fun notOnAnotherPlayersTurn() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain")
        alice.graveyard(bones)
        alice.hand(spark)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.casts(spark, target = "carol")
        resolveAll()
        val returning = abilityIndex(bones, "Return this card", Zone.Graveyard)
        assertFails { alice.activates(bones, ability = returning) }
        expect {
            carol.life shouldBe 19
            alice.graveyard has bones
        }
    }
}
