package arcanum.engine.sets.m13

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import kotlin.test.Test
import kotlin.test.assertFalse

/** Magic 2013 chunk 09 in play: the invented names carry the oracle text of Hamletback Goliath and Clock of Omens. */
class M13Chunk09CountersAndUntapScenariosTest {
    private val colossus = Cards.invent("Mountainback Colossus", "{6}{R}", "Creature — Giant Warrior",
        "Whenever another creature enters, you may put X +1/+1 counters on this creature, where X is that creature's power.", "6/6")
    private val elk = Cards.invent("Budding Marsh Elk", "{2}{W}", "Creature — Elk", "This creature enters with a +1/+1 counter on it.", "2/2")
    private val dispatch = Cards.invent("Grim Dispatch", "{1}{B}", "Instant", "Destroy target creature.")
    private val chronometer = Cards.invent("Chronometer of Portents", "{4}", "Artifact",
        "Tap two untapped artifacts you control: Untap target artifact.")
    private val hourglass = Cards.invent("Etched Hourglass", "{1}", "Artifact", "")
    private val sextant = Cards.invent("Dented Sextant", "{1}", "Artifact", "")
    private val spyglass = Cards.invent("Lacquered Spyglass", "{1}", "Artifact", "")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 603.6a, 608.2h: Carol's Elk is destroyed in response, so X is its power as it last existed on the battlefield, its counter included (2 + 1)
    @Test
    fun theCountersAreThePowerOfACreatureThatHasLeft() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(colossus, "Swamp", "Swamp")
        alice.hand(dispatch)
        carol.battlefield("Plains", "Plains", "Plains")
        carol.hand(elk)
        carol.casts(elk)
        allPass()
        carol.passes()
        alice.casts(dispatch, target = elk)
        allPass()
        expect {
            carol.graveyard has elk
            colossus.counters(p1p1) shouldBe 0
        }
        playOut()
        expect {
            colossus.counters(p1p1) shouldBe 3
            colossus.power shouldBe 9
        }
    }

    // CR 602.2b, 601.2c, 601.2h: the target is chosen before the cost is paid, so an artifact tapped for the cost can be the one that untaps
    @Test
    fun itUntapsAnArtifactTappedForItsCost() = scenario {
        alice.battlefield(chronometer, hourglass, sextant)
        alice.activates(chronometer, target = hourglass, choosing = listOf(chronometer, hourglass))
        expect {
            chronometer.tapped shouldBe true
            hourglass.tapped shouldBe true
        }
        playOut()
        expect {
            chronometer.tapped shouldBe true
            hourglass.tapped shouldBe false
            sextant.tapped shouldBe false
        }
    }

    // CR 118.3, 602.2b (audit false alarm): Bob's untapped artifacts can't pay Alice's cost
    @Test
    fun anOpponentsArtifactsDontPayForIt() = scenario {
        alice.battlefield(chronometer)
        bob.battlefield(hourglass, sextant, spyglass)
        assertFalse(chronometer in activatable(alice))
    }
}
