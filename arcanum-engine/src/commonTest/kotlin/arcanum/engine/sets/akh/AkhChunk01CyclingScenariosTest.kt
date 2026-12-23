package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** AKH chunk 01: cycling. */
class AkhChunk01CyclingScenariosTest {
    private val fiend = Cards.invent("Fiend of the Sunken Dunes", "{3}{B}{B}", "Creature — Demon", """
        Flying
        Whenever you cycle or discard another card, put a -1/-1 counter on each creature your opponents control.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent(), "5/4")
    private val horror = Cards.invent("Horror of the Shattered Plain", "{4}{B}", "Creature — Horror", """
        Whenever you cycle or discard another card, this creature gets +2/+1 until end of turn.
        Cycling {B} ({B}, Discard this card: Draw a card.)
    """.trimIndent(), "4/4")
    private val serpent = Cards.invent("Silt-Bed Serpent", "{5}{U}", "Creature — Serpent", """
        This creature can't attack unless there are five or more cards in your graveyard.
        Cycling {U} ({U}, Discard this card: Draw a card.)
    """.trimIndent(), "5/5")
    private val gorgeMire = Cards.invent("Gorge Mire", null, "Land — Swamp Mountain", """
        ({T}: Add {B} or {R}.)
        This land enters tapped.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val brackishTarns = Cards.invent("Brackish Tarns", null, "Land — Island Swamp", """
        ({T}: Add {U} or {B}.)
        This land enters tapped.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val trial = Cards.invent("Weighed in Trial", "{4}{R}", "Instant", """
        Weighed in Trial deals 7 damage to target creature.
        Cycling {3}{R} ({3}{R}, Discard this card: Draw a card.)
        When you cycle this card, you may have it deal 2 damage to target creature.
    """.trimIndent())
    private val inundation = Cards.invent("Rising Inundation", "{4}{U}{U}", "Sorcery", """
        Return up to two target creatures to their owners' hands.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val reflection = Cards.invent("Sifting Reflection", "{1}", "Sorcery", "Draw a card, then discard a card.")
    private val ox = Cards.invent("Sandstrider Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val heron = Cards.invent("Reedmarsh Heron", "{2}{U}", "Creature — Bird", "", "3/3")
    private val hyena = Cards.invent("Duststorm Hyena", "{2}{R}", "Creature — Hyena", "", "3/3")

    // CR 702.29a, 702.29d: the cycled card is discarded to pay the cost, yet the ability triggers once; CR 122.1: one -1/-1 counter on each
    // creature each opponent controls, none on your own
    @Test
    fun fiendShrinksEachOpponentsCreaturesOnceForACycledCard() = scenario(players = 3) {
        alice.battlefield(fiend, ox, "Swamp", "Swamp")
        alice.hand(inundation)
        alice.library("Island")
        bob.battlefield(heron)
        carol.battlefield(hyena)
        alice.activates(inundation)
        resolveAll()
        expect {
            heron.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 1
            hyena.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 1
            ox.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 0
            fiend.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 0
            alice.hand has "Island"
        }
    }

    // CR 701.9a, 702.29d: a card discarded by an effect triggers it as a cycled card does, each time
    @Test
    fun horrorGrowsForACycledCardAndForADiscardedOne() = scenario {
        alice.battlefield(horror, "Swamp", "Swamp", "Swamp")
        alice.hand(inundation, reflection)
        alice.library("Island", "Plains")
        alice.activates(inundation)
        resolveAll()
        expect { horror.power shouldBe 6 }
        alice.casts(reflection)
        resolveAll()
        decision<Decision.ChooseObjects>()
        alice.chooses("Island")
        resolveAll()
        expect {
            horror.power shouldBe 8
            horror.toughness shouldBe 6
            alice.graveyard has "Island"
        }
    }

    // CR 508.1c: it can't attack with four cards in your graveyard
    @Test
    fun serpentCantAttackWithFourCardsInYourGraveyard() = scenario {
        alice.battlefield(serpent)
        alice.graveyard("Island", "Island", "Swamp", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(serpent) }
    }

    // CR 508.1c: with five cards in your graveyard it attacks
    @Test
    fun serpentAttacksWithFiveCardsInYourGraveyard() = scenario {
        alice.battlefield(serpent)
        alice.graveyard("Island", "Island", "Swamp", "Plains", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(serpent)
        expect { serpent.tapped shouldBe true }
    }

    // CR 614.1c: one of the cycle enters tapped; CR 702.29a: another is cycled from the hand like any card
    @Test
    fun gorgeMireEntersTappedAndTarnsAreCycled() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(gorgeMire, brackishTarns)
        alice.library("Island")
        alice.plays(gorgeMire)
        expect { gorgeMire.tapped shouldBe true }
        alice.activates(brackishTarns)
        resolveAll()
        expect {
            alice.graveyard has brackishTarns
            alice.hand has "Island"
        }
    }

    // CR 702.29c: the trigger works from the graveyard the card was cycled into, and the card there deals the damage (CR 120.3)
    @Test
    fun weighedInTrialCycledDealsTwoDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(trial)
        alice.library("Island")
        bob.battlefield(heron, hyena)
        alice.activates(trial)
        resolveAll()
        targets(heron)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            heron.view.obj?.damage shouldBe 2
            hyena.view.obj?.damage shouldBe 0
            alice.hand has "Island"
        }
    }
}
