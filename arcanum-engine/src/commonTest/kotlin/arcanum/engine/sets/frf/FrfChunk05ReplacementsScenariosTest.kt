package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** FRF chunk 05: a Siege that makes opponents' spells at you cost more or draws and discards, and a creature whose counters move between two creatures. */
class FrfChunk05ReplacementsScenariosTest {
    private val siege = Cards.invent("Cloister Siege", "{2}{U}", "Enchantment",
        "As this enchantment enters, choose Khans or Dragons.\n• Khans — At the beginning of your draw step, draw an additional card, then discard a card.\n" +
            "• Dragons — Spells your opponents cast that target you or a permanent you control cost {2} more to cast.")
    private val durkhan = Cards.invent("Durkhan the Unyielding", "{3}{W}", "Legendary Creature — Human Warrior",
        "Vigilance\nDurkhan enters with four +1/+1 counters on it.\n{1}{B/G}{B/G}: Move a +1/+1 counter from target creature onto a second target creature.", "0/0")
    private val jolt = Cards.invent("Frf05 Jolt", "{0}", "Instant", "Frf05 Jolt deals 1 damage to any target.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    private fun Scenario.siegeOf(option: String) {
        alice.casts(siege)
        playOut(options = listOf(option))
        expect { alice.battlefield has siege; stack.isEmpty() }
    }

    // ---- Cloister Siege

    // CR 601.2f, 607.2m, 102.3: {2} more at you or your permanents, for an opponent only; nothing at another player's
    @Test
    fun dragonsTaxesOpponentsSpellsAtYouAndYours() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3), Plain.giant)
        bob.battlefield(*lands("Mountain", 4))
        carol.battlefield(Plain.turtle)
        alice.hand(siege, jolt)
        bob.hand(jolt, jolt, jolt)
        siegeOf("Dragons")
        // your own spell at your own creature costs nothing more: alice has no untapped land left
        alice.casts(jolt, target = Plain.giant)
        playOut()
        expect { alice.graveyard has jolt }
        alice.passes()
        bob.casts(jolt, target = Plain.turtle)
        playOut()
        assertEquals(0, tappedMountains())
        alice.passes()
        bob.casts(jolt, target = "alice")
        playOut()
        assertEquals(2, tappedMountains())
        alice.passes()
        bob.casts(jolt, target = Plain.giant)
        playOut()
        assertEquals(4, tappedMountains())
        expect { alice.life shouldBe 19 }
    }

    // CR 504.1, 603.2b, 607.2m: the turn's draw, then the ability: one more card and a discard; no opponent's spell costs more
    @Test
    fun khansDrawsAnAdditionalCardThenDiscards() = scenario {
        alice.battlefield(*lands("Island", 3))
        bob.battlefield(*lands("Mountain", 2))
        alice.hand(siege)
        alice.library(Plain.bear, Plain.ogre, Plain.elf)
        bob.hand(jolt)
        bob.library("Island", "Island", "Island")
        siegeOf("Khans")
        alice.passes()
        bob.casts(jolt, target = "alice")
        playOut()
        assertEquals(0, tappedMountains())
        advanceTo(TurnStep.Draw, turn = 3)
        expect { alice.hand.size shouldBe 1; stack.size shouldBe 1 }
        allPass()
        assertEquals(setOf(card(Plain.bear), card(Plain.ogre)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(Plain.bear)
        expect {
            alice.hand has Plain.ogre
            alice.hand.size shouldBe 1
            alice.graveyard has Plain.bear
            alice.library.size shouldBe 1
        }
    }

    private fun Scenario.tappedMountains(): Int = (0..3).count { i -> runCatching { state.objOrThrow(card("Mountain", i)) }.getOrNull()?.tapped == true }

    // ---- Durkhan the Unyielding

    // CR 614.1c, 704.5f (never a 0/0 on the battlefield), 122.5, 115.1: any creatures, another player's too
    @Test
    fun durkhanEntersWithFourAndMovesThem() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4), *lands("Swamp", 6))
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.turtle, counters = listOf(p1p1 to 1))
        alice.hand(durkhan)
        alice.casts(durkhan, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        playOut()
        expect { durkhan.counters(p1p1) shouldBe 4; durkhan.power shouldBe 4 }
        alice.activates(durkhan, targets = listOf(durkhan, Plain.bear))
        playOut()
        expect {
            durkhan.power shouldBe 3
            Plain.bear.power shouldBe 3
            Plain.bear.counters(p1p1) shouldBe 1
        }
        alice.activates(durkhan, targets = listOf(Plain.turtle, durkhan))
        playOut()
        expect {
            durkhan.power shouldBe 4
            Plain.turtle.counters(p1p1) shouldBe 0
        }
    }

    // CR 122.5: nothing is put when there is no counter to move; the first target may have none
    @Test
    fun nothingMovesFromACreatureWithoutACounter() = scenario {
        alice.battlefield(*lands("Swamp", 3), Plain.ogre)
        alice.battlefield(durkhan, counters = listOf(p1p1 to 4))
        bob.battlefield(Plain.bear)
        alice.activates(durkhan, targets = listOf(Plain.bear, Plain.ogre))
        playOut()
        expect {
            Plain.ogre.counters(p1p1) shouldBe 0
            Plain.bear.power shouldBe 2
            durkhan.counters(p1p1) shouldBe 4
        }
    }

    // CR 601.2c: "a second target creature" can't be the first one
    @Test
    fun theSecondTargetIsAnotherCreature() = scenario {
        alice.battlefield(*lands("Swamp", 3), Plain.ogre)
        alice.battlefield(durkhan, counters = listOf(p1p1 to 4))
        bob.battlefield(Plain.bear)
        alice.activates(durkhan, target = durkhan)
        assertEquals(setOf(target(Plain.ogre), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        assertFails { targets(durkhan) }
    }
}
