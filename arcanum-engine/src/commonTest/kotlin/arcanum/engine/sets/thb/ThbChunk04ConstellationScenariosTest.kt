package arcanum.engine.sets.thb

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** Chunk 4 of THB, Constellation: a creature that becomes a copy of another and keeps its ability, a tapper that picks among several opponents'
 * creatures, and a token maker whose Pegasus tokens get lifelink. */
class ThbChunk04ConstellationScenariosTest {
    private val shifter = Cards.invent("Thb Shapeshifting Scholar", "{1}{U}", "Creature — Human Wizard", """
        Constellation — Whenever an enchantment you control enters, you may have this creature become a copy of another target creature, except it has this ability.
    """, "1/1")
    private val stallion = Cards.invent("Thb Enchanted Stallion", "{4}{W}", "Creature — Unicorn", """
        Constellation — Whenever an enchantment you control enters, tap target creature an opponent controls.
    """, "4/4")
    private val archon = Cards.invent("Thb Sunlit Archon", "{2}{W}{W}", "Creature — Archon", """
        Flying
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        Pegasus creatures you control have lifelink.
        Constellation — Whenever an enchantment you control enters, create a 2/2 white Pegasus creature token with flying.
    """, "3/4")
    private val boon = Cards.invent("Thb Quiet Boon", "{W}", "Enchantment", "")
    private val brute = Cards.invent("Thb Copy Brute", "{3}{R}", "Creature — Ogre", "Trample", "4/4")
    private val wisp = Cards.invent("Thb Copy Wisp", "{1}{U}", "Creature — Spirit", "Flying", "2/2")

    // CR 707.2, 707.9b, 611.2a: the copy has no end, and "except it has this ability" keeps the trigger, so a second enchantment copies again
    @Test
    fun becomesACopyAndKeepsTheAbility() = scenario {
        alice.battlefield("Plains", "Plains", shifter)
        alice.hand(boon, boon)
        bob.battlefield(brute, wisp)
        alice.casts(boon)
        playOut(brute)
        expect {
            shifter.power shouldBe 4
            shifter hasKeyword Keyword.Trample
        }
        alice.casts(boon)
        playOut(wisp)
        expect {
            shifter.power shouldBe 2
            shifter hasKeyword Keyword.Flying
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { shifter.power shouldBe 2 }
    }

    // CR 603.5: "you may": declining leaves the creature as it is
    @Test
    fun decliningTheCopyLeavesIt() = scenario {
        alice.battlefield("Plains", shifter)
        alice.hand(boon)
        bob.battlefield(brute)
        alice.casts(boon)
        playOut(may = false)
        expect { shifter.power shouldBe 1 }
    }

    // CR 701.26, 115.1: with two opponents, the chosen creature of the one is tapped and the other's is not
    @Test
    fun tapsTheChosenOpponentCreature() = scenario(players = 3) {
        alice.battlefield("Plains", stallion)
        alice.hand(boon)
        bob.battlefield(brute)
        carol.battlefield(wisp)
        alice.casts(boon)
        playOut(wisp)
        expect {
            wisp.tapped shouldBe true
            brute.tapped shouldBe false
            stallion.tapped shouldBe false
        }
    }

    // CR 111.1, 613.1f: the Pegasus token the Archon makes has lifelink from the Archon's static ability
    @Test
    fun archonMakesPegasusWithLifelink() = scenario {
        alice.battlefield("Plains", archon)
        alice.hand(boon)
        alice.casts(boon)
        playOut()
        expect {
            alice.battlefield has "Pegasus Token"
            "Pegasus Token" hasKeyword Keyword.Lifelink
        }
    }
}
