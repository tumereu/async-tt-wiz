package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** M20 chunk 11, played: the planeswalker's life, counters, exile and group grant, the look at the top card that puts a land onto the battlefield tapped (or the card into the hand), and the upkeep discard. The cards are invented, with the real cards' oracle text. */
class M20Chunk11DiscardDrawGainLookScenariosTest {
    private val ajani = Cards.invent("Ajani, Guiding Voice M20", "{4}{W}{W}", "Legendary Planeswalker — Ajani", """
        [+2]: You gain 2 life. Put two +1/+1 counters on up to one target creature.
        [−3]: Exile target creature. Its controller gains 2 life.
        [−10]: Creatures you control gain flying and double strike until end of turn.
    """.trimIndent(), loyalty = "5")
    private val warden = Cards.invent("Brook Warden M20", "{1}{G}{U}", "Creature — Elemental",
        "Whenever this creature or another Elemental you control enters, look at the top card of your library. If it's a land card, you may put it onto the battlefield tapped. If you don't put the card onto the battlefield, put it into your hand.", "1/1")
    private val sprite = Cards.invent("Moss Sprite M20c11", "{G}", "Creature — Elemental", "", "1/1")
    private val lizard = Cards.invent("Rotting Lizard Lord M20", "{2}{B}", "Creature — Zombie Dinosaur", "At the beginning of your upkeep, discard a card.", "7/6")
    private val bear = Cards.invent("Hollow Bear M20c11", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Dull Brute M20c11", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elk = Cards.invent("Quiet Elk M20c11", "{2}{G}", "Creature — Elk", "", "2/2")

    // CR 119.1, 122.1, 606.4: +2 gains 2 life and puts two +1/+1 counters on the target; loyalty goes up
    @Test
    fun ajaniPlusTwoGainsLifeAndPutsCounters() = scenario {
        alice.battlefield(ajani, bear, counters = listOf(CounterKind.Loyalty to 5))
        alice.activates(ajani, ability = 0, target = bear)
        resolveAll()
        expect {
            alice.life shouldBe 22
            bear.power shouldBe 4
            bear.toughness shouldBe 4
        }
    }

    // CR 608.2h, 119.1, 701.13: the exiled creature's controller (not the walker's) gains the life, with three players
    @Test
    fun ajaniMinusThreeExilesAndItsControllerGainsLife() = scenario(players = 3) {
        alice.battlefield(ajani, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(brute)
        carol.battlefield(bear)
        alice.activates(ajani, ability = 1, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            carol.life shouldBe 22
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 613.1f, 702.9, 702.4, 611.2: every creature you control gains both, not the opponent's
    @Test
    fun ajaniMinusTenGrantsFlyingAndDoubleStrikeToYourCreatures() = scenario {
        alice.battlefield(ajani, bear, counters = listOf(CounterKind.Loyalty to 10))
        bob.battlefield(brute)
        alice.activates(ajani, ability = 2)
        resolveAll()
        expect {
            bear hasKeyword Keyword.Flying.kind
            bear hasKeyword Keyword.DoubleStrike.kind
            brute lacksKeyword Keyword.Flying.kind
            ajani.zone shouldBe Zone.Graveyard
        }
    }

    // CR 603.1, 305.2: an accepted land enters tapped and the card does not also go to the hand
    @Test
    fun wardenPutsAcceptedLandOntoTheBattlefieldTapped() = scenario {
        alice.battlefield("Forest", "Island", "Forest")
        alice.hand(warden)
        alice.library("Plains", "Island")
        alice.casts(warden)
        resolveAll()
        yes()
        expect {
            alice.hand.names shouldBe emptyList()
            alice.battlefield.names.count { it == "Plains" } shouldBe 1
            "Plains".tapped shouldBe true
        }
    }

    // CR 608.2c: a declined land goes into the hand
    @Test
    fun wardenPutsDeclinedLandIntoTheHand() = scenario {
        alice.battlefield("Forest", "Island", "Forest")
        alice.hand(warden)
        alice.library("Plains", "Island")
        alice.casts(warden)
        resolveAll()
        yes(false)
        expect { alice.hand.names shouldBe listOf("Plains") }
    }

    // CR 603.1, 608.2c: a nonland card is never offered; it goes into the hand; another Elemental entering triggers it too
    @Test
    fun wardenTriggersForAnotherElementalAndTakesANonlandCard() = scenario {
        alice.battlefield(warden, "Forest")
        alice.hand(sprite)
        alice.library(elk, "Island")
        alice.casts(sprite)
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Quiet Elk M20c11") }
    }

    // CR 503.1a, 701.9a: the upkeep discard is a discard of the player's choice
    @Test
    fun lizardDiscardsAtTheBeginningOfYourUpkeep() = scenario {
        alice.battlefield(lizard)
        alice.hand(bear)
        alice.library("Forest", "Forest")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard }
    }
}
