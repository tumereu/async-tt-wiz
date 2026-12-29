package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** FRF chunk 08: mana for each attacker and an ability lent to them, a sacrifice only of your own creature, a spell cast only after another, and a
 * planeswalker's damage and its cards put onto the battlefield. */
class FrfChunk08CostsAndLoyaltyScenariosTest {
    private val wyrmfury = Cards.invent("Wyrmfury", "{2}{R}", "Instant",
        "Add {R} for each attacking creature you control. Until end of turn, attacking creatures you control gain \"{R}: This creature gets +1/+0 until end of turn.\"")
    private val losses = Cards.invent("Tolerated Losses", "{R}", "Instant",
        "As an additional cost to cast this spell, sacrifice a creature.\nTolerated Losses deals 3 damage to any target.")
    private val sentries = Cards.invent("Chiseled Stone Sentries", "{3}", "Artifact Creature — Golem", "Cast this spell only if you've cast another spell this turn.", "4/4")
    private val urgoth = Cards.invent("Urgoth, the Ghost Wyrm", "{8}", "Legendary Planeswalker — Ugin", """
        [+2]: Urgoth deals 3 damage to any target.
        [−X]: Exile each permanent with mana value X or less that's one or more colors.
        [−10]: You gain 7 life, draw seven cards, then put up to seven permanent cards from your hand onto the battlefield.
    """.trimIndent(), loyalty = "7")

    // CR 106.4, 611.2c, 500.5: {R} for each attacker of yours, spent on the ability they gained; a creature that isn't attacking neither counts nor gains it
    @Test
    fun wyrmfuryPaysForItsOwnAbility() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", Plain.bear, Plain.elf, Plain.ogre)
        alice.hand(wyrmfury)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.elf)
        alice.casts(wyrmfury)
        allPass()
        assertEquals(2, alice.pool.size)
        assertEquals(setOf<String?>(Plain.bear, Plain.elf), activatable().filter { it != "Mountain" }.toSet())
        alice.activates(Plain.bear)
        playOut()
        alice.activates(Plain.elf)
        playOut()
        assertEquals(0, alice.pool.size)
        expect { Plain.bear.power shouldBe 3; Plain.elf.power shouldBe 2; Plain.ogre.power shouldBe 3 }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 15 }
    }

    // CR 701.21a, 118.8: only a creature you control pays the cost, with opponents' creatures about too, and without one the spell can't be cast
    @Test
    fun lossesSacrificeOnlyYourOwnCreature() {
        scenario(players = 3) {
            alice.battlefield("Mountain", Plain.elf)
            bob.battlefield(Plain.ogre, Plain.bear)
            carol.battlefield(Plain.turtle)
            alice.hand(losses)
            assertTrue(losses in castable())
            alice.casts(losses, target = Plain.ogre)
            assertEquals(null, pending)
            expect { alice.graveyard has Plain.elf }
            allPass()
            expect {
                bob.graveyard has Plain.ogre
                Plain.bear.zone shouldBe Zone.Battlefield
                Plain.turtle.zone shouldBe Zone.Battlefield
            }
        }
        scenario(players = 3) {
            alice.battlefield("Mountain")
            bob.battlefield(Plain.ogre)
            carol.battlefield(Plain.turtle)
            alice.hand(losses)
            assertFalse(losses in castable())
        }
    }

    // CR 601.3, 608.2i: an opponent's spell isn't one you cast; your own counts even when it was countered
    @Test
    fun sentriesNeedAnotherSpellOfYoursThisTurn() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.battlefield("Mountain", "Island", "Island")
        alice.hand(sentries, Plain.heal)
        bob.hand(Plain.shock, Plain.counterspell)
        assertFalse(sentries in castable())
        alice.passes()
        bob.casts(Plain.shock, target = "alice")
        allPass()
        assertFalse(sentries in castable())
        alice.casts(Plain.heal)
        alice.passes()
        bob.casts(Plain.counterspell, target = Plain.heal)
        allPass()
        expect { alice.life shouldBe 18 }
        assertTrue(sentries in castable())
        alice.casts(sentries)
        allPass()
        expect { sentries.zone shouldBe Zone.Battlefield }
    }

    // CR 606.4, 120.3
    @Test
    fun urgothDealsThreeToAPlayer() = scenario(players = 3) {
        alice.battlefield(urgoth, counters = listOf(CounterKind.Loyalty to 7))
        alice.activates(urgoth, ability = 0, target = "carol")
        allPass()
        expect { carol.life shouldBe 17; bob.life shouldBe 20; urgoth.counters(CounterKind.Loyalty) shouldBe 9 }
    }

    // CR 608.2c, 110.4a: the cards just drawn can be put onto the battlefield too, lands included, no instant or sorcery; 704.5i: Urgoth is gone by then
    @Test
    fun urgothPutsPermanentCardsOntoTheBattlefield() = scenario {
        alice.battlefield(urgoth, counters = listOf(CounterKind.Loyalty to 10))
        alice.hand(Plain.bear, Plain.study)
        alice.library(Plain.golem, "Island", "Swamp", Plain.heal, Plain.ogre, Plain.charm, "Plains", "Forest")
        alice.activates(urgoth, ability = 2)
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(7, choice.options.size)
        assertEquals(0 to 7, choice.min to choice.max)
        alice.chooses(Plain.bear, Plain.golem, "Island", Plain.charm)
        expect {
            alice.life shouldBe 27
            listOf(Plain.bear, Plain.golem, "Island", Plain.charm).forEach { it.zone shouldBe Zone.Battlefield }
            alice.hand.size shouldBe 5
            alice.graveyard has urgoth
            alice.library.size shouldBe 1
        }
    }
}
