package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 8 of M21: a battalion creature played in combat and a static trample grant to creatures with +1/+1 counters. */
class M21Chunk08PutCountersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val phalanx = Cards.invent("Hasty Phalanx", "{2}{W}", "Creature — Human Soldier",
        "Battalion — Whenever this creature and at least two other creatures attack, put a +1/+1 counter on this creature.", "3/2")
    private val pridecat = Cards.invent("Pridecat", "{2}{G}", "Creature — Cat",
        "When this creature enters, put a +1/+1 counter on target creature you control.\n" +
            "Each creature you control with a +1/+1 counter on it has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
        "2/1")

    // CR 702.101a (battalion), 508.1a: with two other attackers it triggers
    @Test
    fun phalanxGrowsWhenItAttacksWithTwoOthers() = scenario {
        alice.battlefield(phalanx, Plain.bear, Plain.elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(phalanx, Plain.bear, Plain.elf)
        resolveAll()
        expect { phalanx.counters(p1p1) shouldBe 1 }
    }

    // CR 702.101a: only one other attacker is not enough
    @Test
    fun phalanxDoesntGrowWithOnlyOneOther() = scenario {
        alice.battlefield(phalanx, Plain.bear, Plain.elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(phalanx, Plain.bear)
        resolveAll()
        expect { phalanx.counters(p1p1) shouldBe 0 }
    }

    // CR 613.1f, 702.19: your creatures with a +1/+1 counter have trample, the cat itself once the counter lands on it; not an opponent's
    @Test
    fun pridecatGivesTrampleToYourCreaturesWithCounters() = scenario {
        alice.battlefield(pridecat)
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 1))
        alice.battlefield(Plain.ogre)
        bob.battlefield(Plain.elf, counters = listOf(p1p1 to 1))
        expect {
            Plain.bear hasKeyword Keyword.Trample
            Plain.ogre lacksKeyword Keyword.Trample
            Plain.elf lacksKeyword Keyword.Trample
        }
    }
}
