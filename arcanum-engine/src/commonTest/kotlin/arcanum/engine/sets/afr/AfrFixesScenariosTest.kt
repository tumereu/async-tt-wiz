package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.decision.Answer
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** AFR fixes: engine fixes found during the set's chunks. Invented cards with the real cards' oracle text. */
class AfrFixesScenariosTest {
    private val squall = Cards.invent("Sudden Squall", "{3}{U}", "Instant",
        "Tap up to two target creatures. Those creatures don't untap during their controllers' next untap steps. Scry 1.")
    private val kraken = Cards.invent("Breaching Kraken", "{7}{U}{U}", "Creature — Kraken",
        "When this creature enters, if you cast it from your hand, tap all nonblue creatures. Those creatures don't untap during their controllers' next untap steps.",
        "9/9")
    private val bear = Cards.invent("AfrFix Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("AfrFix Plain Cub", "{G}", "Creature — Bear", "", "1/1")

    // CR 611.2, 502.3: each target stays tapped through its own controller's next untap step: Bob's creature in his turn (2), Carol's in
    // hers (3), not only until the first of those steps
    @Test
    fun squallKeepsEachCreatureTappedThroughItsOwnControllersNextUntap() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(squall)
        alice.library("Island", "Island", "Island")
        bob.battlefield(bear)
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield(cub)
        carol.library("Forest", "Forest", "Forest")
        alice.casts(squall, targets = listOf(bear, cub))
        resolveAll()
        answer(Answer.Objects(emptyList()))
        resolveAll()
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { bear.tapped shouldBe false; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { cub.tapped shouldBe false }
    }

    // CR 603.4, 608.2c, 611.2, 502.3: every nonblue creature is tapped and each skips its own controller's next untap step; the blue
    // Kraken isn't tapped
    @Test
    fun krakenTapsEveryNonblueCreatureUntilEachControllersNextUntap() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Island" })
        alice.hand(kraken)
        alice.library("Island", "Island", "Island")
        bob.battlefield(bear)
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield(cub)
        carol.library("Forest", "Forest", "Forest")
        alice.casts(kraken)
        resolveAll()
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true; kraken.tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { bear.tapped shouldBe false; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { cub.tapped shouldBe false }
    }
}
