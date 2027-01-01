package arcanum.engine.sets.m13

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Magic 2013 chunk 06 in play: the invented names carry the oracle text of Hellion Crucible and Slumbering Dragon. */
class M13Chunk06PressureAndSlumberScenariosTest {
    private val pressure = CounterKind.Named("pressure")
    private val crucible = Cards.invent("Crucible of the Deepworm", null, "Land", """
        {T}: Add {C}.
        {1}{R}, {T}: Put a pressure counter on this land.
        {1}{R}, {T}, Remove two pressure counters from this land and sacrifice it: Create a 4/4 red Hellion creature token with haste. (It can attack and {T} as soon as it comes under your control.)
    """)
    private val cinderwyrm = Cards.invent("Drowsing Cinderwyrm", "{R}", "Creature — Dragon", """
        Flying
        This creature can't attack or block unless it has five or more +1/+1 counters on it.
        Whenever a creature attacks you or a planeswalker you control, put a +1/+1 counter on this creature.
    """, "3/3")

    private fun Scenario.attack(by: ScenarioPlayer, vararg attacks: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(by.id, attacks.map { (attacker, defender) -> Attack(card(attacker), TargetRef.Player(defender.id)) }))
    private fun refused(block: () -> Unit) { assertFailsWith<IllegalArgumentException> { block() } }

    // ---- Crucible of the Deepworm (Hellion Crucible)

    // CR 118.3: with one counter the cost of two can't be paid; the second counter comes from its own ability
    @Test
    fun oneCounterIsNotEnough() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.battlefield(crucible, counters = listOf(pressure to 1))
        assertEquals(2, activatable().count { it == crucible })
        alice.activates(crucible, ability = 1)
        playOut()
        expect {
            crucible.counters(pressure) shouldBe 2
            crucible.tapped shouldBe true
        }
    }

    // CR 602.2b, 118.3: both counters and the land itself are paid at once; the token attacks at once (CR 702.10b)
    @Test
    fun twoCountersAndTheLandMakeAHellion() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.battlefield(crucible, counters = listOf(pressure to 2))
        assertEquals(3, activatable().count { it == crucible })
        alice.activates(crucible, ability = 2)
        expect { alice.graveyard has crucible }
        playOut()
        expect {
            "Hellion Token".power shouldBe 4
            "Hellion Token" hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Hellion Token")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // ---- Drowsing Cinderwyrm (Slumbering Dragon)

    // CR 508.3a-b, 509.1b: only the attackers coming at its controller count, and their counters are there before blockers are declared
    @Test
    fun twoAttackersMayWakeTheDragon() {
        for ((before, awake) in listOf(3 to true, 2 to false)) scenario(players = 3) {
            turn(number = 2, active = bob)
            alice.battlefield(cinderwyrm, counters = listOf(Plain.p1p1 to before))
            alice.battlefield(Plain.turtle)
            bob.battlefield(Plain.bear, Plain.ogre, Plain.elf)
            advanceTo(TurnStep.DeclareAttackers)
            attack(bob, Plain.bear to alice, Plain.ogre to alice, Plain.elf to carol)
            playOut()
            expect { cinderwyrm.counters(Plain.p1p1) shouldBe before + 2 }
            advanceTo(TurnStep.DeclareBlockers)
            if (awake) {
                alice.blocks(cinderwyrm to Plain.ogre)
                advanceTo(TurnStep.EndOfCombat)
                expect {
                    bob.graveyard has Plain.ogre
                    alice.life shouldBe 18
                    carol.life shouldBe 19
                }
            } else refused { alice.blocks(cinderwyrm to Plain.ogre) }
        }
    }

    // CR 508.1c: five counters, not four, and its own attack puts no counter on it
    @Test
    fun theDragonAttacksWithFiveCounters() {
        for ((have, awake) in listOf(4 to false, 5 to true)) scenario {
            alice.battlefield(cinderwyrm, counters = listOf(Plain.p1p1 to have))
            alice.battlefield(Plain.elf)
            advanceTo(TurnStep.DeclareAttackers)
            if (awake) {
                alice.attacks(cinderwyrm)
                advanceTo(TurnStep.EndOfCombat)
                expect {
                    bob.life shouldBe 12
                    cinderwyrm.counters(Plain.p1p1) shouldBe 5
                }
            } else refused { alice.attacks(cinderwyrm) }
        }
    }
}
