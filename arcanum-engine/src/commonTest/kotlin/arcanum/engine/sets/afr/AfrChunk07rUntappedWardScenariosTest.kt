package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/**
 * AFR chunk 07r: a Dragon with ward {4} only while untapped, and a combat-damage draw topped up to three cards in hand. Invented name, real
 * oracle text.
 */
class AfrChunk07rUntappedWardScenariosTest {
    private val vyrmeth = Cards.invent("Vyrmeth, Dune Ruin", "{3}{U}{U}", "Legendary Creature — Dragon", """
        Flying
        Vyrmeth has ward {4} as long as it's untapped.
        Whenever Vyrmeth deals combat damage to a player, draw a card. Then if you have fewer than three cards in hand, draw cards equal to the difference.
    """.trimIndent(), "5/5")

    // CR 702.21a, 611.3a: untapped, it has ward: targeting it triggers
    @Test
    fun untappedItHasWard() = scenario {
        bob.battlefield(vyrmeth)
        alice.hand("Storm Spark")
        alice.castsWithoutCosts("Storm Spark", target = vyrmeth)
        expect { stack.names shouldBe listOf("Storm Spark", "ability of $vyrmeth") }
    }

    // CR 611.3a: tapped, it has no ward: nothing triggers
    @Test
    fun tappedItHasNoWard() = scenario {
        bob.battlefield(vyrmeth, tapped = true)
        alice.hand("Storm Spark")
        alice.castsWithoutCosts("Storm Spark", target = vyrmeth)
        expect { stack.names shouldBe listOf("Storm Spark") }
    }

    // CR 510.3a, 608.2c: one card drawn, then hand 2 is fewer than three: one more (the difference)
    @Test
    fun combatDamageTopsTheHandUpToThree() = scenario {
        alice.battlefield(vyrmeth)
        alice.hand("Island")
        alice.library("Forest", "Forest", "Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vyrmeth)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 15
            alice.hand.size shouldBe 3
            vyrmeth lacksKeyword arcanum.api.Keyword.Ward.Kind
        }
    }

    // CR 608.2c: three cards already after the first draw: nothing more
    @Test
    fun aFullHandDrawsOnlyOne() = scenario {
        alice.battlefield(vyrmeth)
        alice.hand("Island", "Island", "Island")
        alice.library("Forest", "Forest", "Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vyrmeth)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { alice.hand.size shouldBe 4 }
    }
}
