package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * STX chunk 09: tokens created with X and a threshold on X (CR 107.3b, 608.2c), a token for every player's upkeep (CR 503.1, 603.2) with a
 * once-each-turn life payment (CR 602.5b, 119.4), counters on each Fractal (CR 122.1) and a "choose two" modal spell (CR 700.2d). Invented
 * cards with the real cards' oracle text.
 */
class StxChunk09CreateTokenScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val relic = Cards.invent("Study Relic", "{2}", "Artifact", "")
    private val vow = Cards.invent("Study Vow", "{1}{W}", "Enchantment", "")
    private val bear = Cards.invent("Study Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    private val blot = Cards.invent("Smother the Sky", "{X}{W}{B}", "Sorcery",
        "Create X tapped 2/1 white and black Inkling creature tokens with flying. If X is 6 or more, destroy all noncreature, nonland permanents.")
    private val beledros = Cards.invent("Eldest Witherdragon", "{5}{B}{G}", "Legendary Creature — Elder Dragon", """
        Flying
        At the beginning of each upkeep, create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
        Pay 10 life: Untap all lands you control. Activate only once each turn.
    """, "4/4")
    private val biomath = Cards.invent("Fractal Savant", "{1}{G}{U}", "Creature — Human Wizard",
        "When this creature enters, create a 0/0 green and blue Fractal creature token. Put a +1/+1 counter on each Fractal you control.", "2/2")
    private val fractalMaker = Cards.invent("Fractal Maker", "{U}", "Sorcery",
        "Create a 0/0 green and blue Fractal creature token. Put two +1/+1 counters on it.")
    private val command = Cards.invent("Lorehold Command Echo", "{3}{R}{W}", "Instant", """
        Choose two —
        • Create a 3/2 red and white Spirit creature token.
        • Creatures you control get +1/+0 and gain indestructible and haste until end of turn.
        • Lorehold Command Echo deals 3 damage to any target. Target player gains 3 life.
        • Sacrifice a permanent, then draw two cards.
    """)

    // CR 107.3b: X = 2 makes two tapped Inklings; 608.2c: X is below 6, so nothing is destroyed
    @Test
    fun smallXMakesTappedTokensAndDestroysNothing() = scenario {
        alice.battlefield("Plains", "Swamp", "Plains", "Swamp", relic)
        alice.hand(blot)
        alice.casts(blot, x = 2)
        playOut()
        expect {
            alice.battlefield.names.count { it == "Inkling Token" } shouldBe 2
            "Inkling Token".tapped shouldBe true
            "Inkling Token".power shouldBe 2
            alice.battlefield has relic
        }
    }

    // CR 608.2c: X = 6 destroys every noncreature, nonland permanent (both players'), not the creatures, tokens or lands
    @Test
    fun xOfSixDestroysNoncreatureNonlandPermanents() = scenario {
        alice.battlefield(*Array(4) { "Plains" }, *Array(4) { "Swamp" }, relic, bear)
        bob.battlefield(vow, "Forest")
        alice.hand(blot)
        alice.casts(blot, x = 6)
        playOut()
        expect {
            alice.battlefield.names.count { it == "Inkling Token" } shouldBe 6
            alice.graveyard has relic
            bob.graveyard has vow
            alice.battlefield has bear
            bob.battlefield has "Forest"
            alice.battlefield has "Plains"
        }
    }

    // CR 503.1, 603.2: each player's upkeep triggers it (Bob's and Carol's too); CR 602.5b: the life payment works once each turn
    @Test
    fun beledrosMakesAPestAtEveryUpkeepAndUntapsOncePerTurn() = scenario(players = 3) {
        alice.battlefield(beledros, "Forest", "Swamp")
        listOf(alice, bob, carol).forEach { it.library(*Array(10) { "Island" }) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Pest Token" } shouldBe 1 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Pest Token" } shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Pest Token" } shouldBe 3 }
    }

    @Test
    fun beledrosUntapsAllLandsForTenLifeOnlyOnceEachTurn() = scenario {
        alice.battlefield(beledros)
        alice.battlefield("Forest", "Swamp", tapped = true)
        bob.battlefield("Forest", tapped = true)
        alice.activates(beledros, ability = 0)
        playOut()
        expect {
            alice.life shouldBe 10
            alice.battlefield.names.count { it == "Forest" } shouldBe 1
            "Forest".tapped shouldBe false
            "Swamp".tapped shouldBe false
        }
        assertFailsWith<IllegalArgumentException>("once each turn") { alice.activates(beledros, ability = 0) }
    }

    // CR 122.1: the new token (0/0) and the Fractal already there both get a counter
    @Test
    fun biomathematicianPutsACounterOnEachFractalYouControl() = scenario {
        alice.battlefield("Island", "Forest", "Island", "Island")
        alice.hand(fractalMaker, biomath)
        alice.casts(fractalMaker)
        playOut()
        alice.casts(biomath)
        playOut()
        expect {
            val fractals = alice.battlefield.names.count { it == "Fractal Token" }
            fractals shouldBe 2
        }
        val counters = cards("Fractal Token", zone = Zone.Battlefield).map { it.counters(p1p1) }.sorted()
        assertEquals(listOf(1, 3), counters)
    }

    // CR 700.2d: Alice chooses the Spirit and the sacrifice-and-draw modes; the two modes are carried out in the printed order
    @Test
    fun commandSpiritThenSacrificeAndDraw() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Plains", "Plains", relic)
        alice.library("Island", "Island", "Island")
        alice.hand(command)
        alice.casts(command)
        answer(Answer.Modes(listOf(0, 3)))
        playOut(relic)
        expect {
            alice.battlefield.names.count { it == "Spirit Token" } shouldBe 1
            "Spirit Token".power shouldBe 3
            alice.hand.names.count { it == "Island" } shouldBe 2
        }
    }

    // CR 700.2d, 608.2c: +1/+0 and indestructible for her creatures; 3 damage to Bob and Alice gains 3
    @Test
    fun commandPumpAndDamageWithAGain() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Plains", "Plains", bear)
        alice.hand(command)
        alice.casts(command)
        answer(Answer.Modes(listOf(1, 2)))
        // the damage's target (Bob) and the life gain's (Alice), then the payment
        answer(Answer.Targets(listOf(target("bob"))))
        answer(Answer.Targets(listOf(target("alice"))))
        playOut()
        expect {
            bear.power shouldBe 3
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
    }
}
