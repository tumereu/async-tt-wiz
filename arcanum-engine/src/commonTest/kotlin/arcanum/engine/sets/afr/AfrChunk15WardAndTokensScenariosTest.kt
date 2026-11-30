package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.spm.playOut
import kotlin.test.Test

/** AFR chunk 15: a spell that can't be countered, an untap that waits for lifegain, an optional payment that draws. Invented names, real oracle text. */
class AfrChunk15WardAndTokensScenariosTest {
    private val dart = Cards.invent("Arcane Dart", "{1}{R}{R}", "Sorcery", """
        This spell can't be countered.
        Arcane Dart deals 3 damage divided as you choose among one, two, or three targets.
    """)
    private val veto = Cards.invent("Muffling Veto", "{U}", "Instant", "Counter target spell.")
    private val brute = Cards.invent("Lingering Brute", "{2}{G}", "Creature — Horror", """
        This creature doesn't untap during your untap step.
        Whenever you gain life, untap this creature.
    """, "4/5")
    private val draught = Cards.invent("Healing Draught", "{G}", "Instant", "You gain 2 life.")
    private val eye = Cards.invent("Eye of Mordak", "{2}", "Legendary Artifact", """
        When Eye of Mordak enters, you draw a card and you lose 2 life.
        At the beginning of your upkeep, you may pay {2}. If you do, you draw a card and you lose 2 life.
    """)

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    // CR 101.2, 701.6: the counterspell does nothing, the damage is dealt
    @Test
    fun dartCantBeCountered() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(dart)
        bob.battlefield("Island")
        bob.hand(veto)
        alice.casts(dart, target = "bob")
        alice.passes()
        bob.casts(veto, target = dart)
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // CR 502.3: stays tapped through the untap step; CR 603.2: untaps when its controller gains life
    @Test
    fun bruteStaysTappedUntilYouGainLife() = scenario {
        alice.battlefield(brute, tapped = true)
        alice.battlefield("Forest")
        alice.hand(draught)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { brute.tapped shouldBe true }
        alice.casts(draught)
        resolveAll()
        expect { brute.tapped shouldBe false }
    }

    // CR 603.2: gaining life is the event; the opponent's gain doesn't untap it
    @Test
    fun opponentsLifeGainDoesNotUntapBrute() = scenario {
        alice.battlefield(brute, tapped = true)
        bob.battlefield("Forest")
        bob.hand(draught)
        turn(2, bob, TurnStep.PrecombatMain)
        bob.casts(draught)
        resolveAll()
        expect { brute.tapped shouldBe true }
    }

    // CR 121.1, 119.3: the enter trigger draws and loses 2; CR 117.3: the upkeep payment is optional and draws again when paid
    @Test
    fun eyeDrawsWhenItEntersAndWhenPaidAtUpkeep() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(eye)
        alice.library("Island", "Plains", "Forest")
        bob.library("Island", "Island")
        alice.casts(eye)
        resolveAll()
        expect { alice.life shouldBe 18; alice.hand has "Island" }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        may(true)
        playOut()
        expect { alice.life shouldBe 16; alice.hand has "Plains" }
    }

    // CR 117.3: declining the payment draws nothing and loses no life
    @Test
    fun eyeDoesNothingWhenThePaymentIsDeclined() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(eye)
        alice.library("Island", "Plains", "Forest")
        bob.library("Island", "Island")
        alice.casts(eye)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.life shouldBe 18 }
    }
}
