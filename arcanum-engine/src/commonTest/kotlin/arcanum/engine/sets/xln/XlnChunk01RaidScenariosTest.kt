package arcanum.engine.sets.xln

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The XLN raid cards, played: the invented names carry the oracle text of Firecannon Blast, Heartless Pillage and Raiders' Wake.
 */
class XlnChunk01RaidScenariosTest {
    private val brawler = Cards.invent("Deckhand Brawler", "{1}{R}", "Creature — Human Pirate", "", "2/2")
    private val tortoise = Cards.invent("Barnacle Tortoise", "{2}{G}", "Creature — Turtle", "", "1/5")

    private val flare = Cards.invent("Cannonade Flare", "{1}{R}{R}", "Sorcery", """
        Cannonade Flare deals 3 damage to target creature.
        Raid — Cannonade Flare deals 6 damage instead if you attacked this turn.
    """)
    private val ransack = Cards.invent("Ruthless Ransack", "{2}{B}", "Sorcery", """
        Target opponent discards two cards.
        Raid — If you attacked this turn, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
    """)
    private val wake = Cards.invent("Plunderers' Wake", "{3}{B}", "Enchantment", """
        Whenever an opponent discards a card, that player loses 2 life.
        Raid — At the beginning of your end step, if you attacked this turn, target opponent discards a card.
    """)

    /** Alice attacks [defender] with the brawler on turn 1 and moves on to her second main phase. */
    private fun Scenario.attackFirst(defender: String = "bob") {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brawler, defender = defender)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
    }

    // CR 207.2c, 608.2c: after an attack the spell deals 6 damage instead of 3, enough for a 5-toughness creature (CR 704.5g)
    @Test
    fun cannonadeFlareDealsSixAfterAnAttack() = scenario {
        alice.battlefield(brawler, "Mountain", "Mountain", "Mountain")
        alice.hand(flare)
        bob.battlefield(tortoise, tapped = true)
        attackFirst()
        alice.casts(flare, target = tortoise)
        resolveAll()
        expect { bob.graveyard has tortoise }
    }

    // CR 608.2c: without an attack it deals 3 damage, and the 5-toughness creature survives
    @Test
    fun cannonadeFlareDealsThreeWithoutAnAttack() = scenario {
        alice.battlefield(brawler, "Mountain", "Mountain", "Mountain")
        alice.hand(flare)
        bob.battlefield(tortoise)
        alice.casts(flare, target = tortoise)
        resolveAll()
        expect {
            bob.battlefield has tortoise
            tortoise.view.obj?.damage shouldBe 3
        }
    }

    // CR 701.9a: only the targeted opponent discards, two cards of their choice; CR 111.10a: the raid paragraph creates a Treasure
    @Test
    fun ruthlessRansackAfterAnAttackTakesTwoCardsAndMakesATreasure() = scenario(players = 3) {
        alice.battlefield(brawler, "Swamp", "Swamp", "Swamp")
        alice.hand(ransack)
        bob.hand("Forest", "Island", "Plains")
        carol.hand("Mountain", "Swamp")
        attackFirst(defender = "carol")
        alice.casts(ransack, target = "bob")
        resolveAll()
        bob.chooses("Forest", "Island")
        resolveAll()
        expect {
            bob.graveyard has "Forest"
            bob.graveyard has "Island"
            bob.hand.size shouldBe 1
            carol.hand.size shouldBe 2
            alice.battlefield has "Treasure Token"
        }
    }

    // CR 608.2c: without an attack the opponent still discards two, and no Treasure is created
    @Test
    fun ruthlessRansackWithoutAnAttackMakesNoTreasure() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(ransack)
        bob.hand("Forest", "Island", "Plains")
        alice.casts(ransack, target = "bob")
        resolveAll()
        bob.chooses("Forest", "Island")
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            alice.battlefield lacks "Treasure Token"
        }
    }

    // CR 603.4, 513.1: the raid trigger makes the opponent Alice targets discard at her end step; CR 603.2: that discard
    // triggers the first ability, and only the discarding opponent loses 2 life
    @Test
    fun plunderersWakeRaidDiscardCostsTheTargetTwoLife() = scenario(players = 3) {
        alice.battlefield(wake, brawler)
        bob.hand("Forest")
        carol.hand("Island")
        attackFirst(defender = "bob")
        advanceTo(TurnStep.End)
        val targets = decision<Decision.Targets>()
        assertEquals(setOf(target("bob"), target("carol")), targets.options.toSet())
        alice.answers(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        expect {
            carol.graveyard has "Island"
            carol.life shouldBe 18
            bob.hand has "Forest"
            // the brawler's 2 combat damage only
            bob.life shouldBe 18
        }
    }

    // CR 603.2c: an opponent discarding two cards discards each of them, so the first ability triggers twice
    @Test
    fun plunderersWakeTriggersForEachCardDiscarded() = scenario(players = 3) {
        alice.battlefield(wake, "Swamp", "Swamp", "Swamp")
        alice.hand(ransack)
        bob.hand("Forest", "Island", "Plains")
        alice.casts(ransack, target = "bob")
        resolveAll()
        bob.chooses("Forest", "Island")
        resolveAll()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 603.4: without an attack the raid trigger doesn't trigger at the end step
    @Test
    fun plunderersWakeAsksNothingWithoutAnAttack() = scenario {
        alice.battlefield(wake)
        bob.hand("Forest")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.hand has "Forest"
            bob.life shouldBe 20
        }
    }
}
