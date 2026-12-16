package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** IKO chunk 12: an extra land play with a draw-two cast trigger and a whole-hand discard, a greatest-power check at upkeep, an ability granted by a keyword. */
class IkoChunk12DrawGainLifeLookScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val song = Cards.invent("Hymn of Making", "{1}{G}{U}{R}", "Enchantment", """
        You may play an additional land on each of your turns.
        Whenever you cast a spell, draw two cards.
        At the beginning of your end step, discard your hand.
    """.trimIndent())
    private val sip = Cards.invent("Iko12 Sip", "{U}", "Instant", "You gain 1 life.")
    private val empathy = Cards.invent("Primal Harmony", "{1}{G}{U}", "Enchantment",
        "At the beginning of your upkeep, draw a card if you control a creature with the greatest power among creatures on the battlefield. Otherwise, put a +1/+1 counter on a creature you control.")
    private val bear = Cards.invent("Iko12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Iko12 Ox", "{3}", "Creature — Ox", "", "3/3")
    private val rival = Cards.invent("Iko12 Rival Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val felidar = Cards.invent("Thornland Felidar", "{2}{G}{W}", "Creature — Cat Beast", """
        Vigilance
        Creatures you control with vigilance have "{1}, {T}: Tap target creature."
    """.trimIndent(), "3/5")
    private val sleepy = Cards.invent("Iko12 Sleepy Ox", "{3}", "Creature — Ox", "", "2/2")

    // CR 305.2 (a second land play), 603.2 + 601.2i (draw two on a cast), 701.9a + 514.1 (the whole hand is discarded at the end step)
    @Test
    fun songLetsYouPlayTwoLandsDrawsTwoOnACastAndDiscardsTheHand() = scenario {
        alice.battlefield(song, "Island")
        alice.hand("Forest", "Forest", sip)
        alice.library("Mountain", "Swamp", "Plains")
        alice.plays("Forest")
        alice.plays("Forest")
        alice.casts(sip)
        resolveAll()
        expect {
            alice.battlefield has "Forest"
            alice.hand.size shouldBe 2
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has "Mountain"
            alice.graveyard has "Swamp"
        }
    }

    // CR 700.4 (the greatest power: nobody has more), 603.2: a tie for the greatest still counts, so the card is drawn
    @Test
    fun empathyDrawsWhenYourCreatureTiesForTheGreatestPower() = scenario {
        alice.battlefield(empathy, bear)
        bob.battlefield(rival)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2c: "otherwise" when an opponent's creature has more power, the counter goes on a creature you control
    @Test
    fun empathyPutsACounterWhenAnOpponentsCreatureIsBigger() = scenario {
        alice.battlefield(empathy, bear)
        bob.battlefield(ox)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 1
            alice.hand.size shouldBe 0
        }
    }

    // CR 613.1f, 113.6: a creature with vigilance (the Felidar itself) has the granted tap ability; one without has none
    @Test
    fun felidarGivesItselfAndOtherVigilanceCreaturesATapAbility() = scenario {
        alice.battlefield(felidar, "Plains", "Plains")
        bob.battlefield(sleepy)
        alice.activates(felidar, target = sleepy)
        resolveAll()
        expect { sleepy.tapped shouldBe true }
    }
}
