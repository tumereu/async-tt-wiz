package arcanum.engine.sets.dtk

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** DTK chunk 02: bolster (CR 701.39a) from spells, attack and enters triggers, with a counted X, and an Aura that counts the others' counters. */
class DtkChunk02BolsterScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val touch = Cards.invent("Dawnlight Touch", "{2}{G}{G}", "Sorcery",
        "Bolster X, where X is the number of cards in your hand. Each creature you control with a +1/+1 counter on it gains trample until end of turn. (To bolster X, choose a creature with the least toughness among creatures you control and put X +1/+1 counters on it.)")
    private val captain = Cards.invent("Roost Captain", "{2}{W}", "Creature — Human Soldier", """
        First strike
        Whenever this creature attacks, bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)
    """.trimIndent(), "1/1")
    private val triumph = Cards.invent("Lasting Triumph", "{4}{W}", "Instant",
        "Destroy target attacking or blocking creature. Bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)")
    private val radiance = Cards.invent("Radiance of Command", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1 for each +1/+1 counter on other creatures you control.
        Enchanted creature has vigilance and "{W}, {T}: Bolster 1." (To bolster 1, choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)
    """.trimIndent())
    private val forager = Cards.invent("Scrubland Forager", "{4}{G}", "Creature — Dog Scout",
        "When this creature enters, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)", "2/2")
    private val blessing = Cards.invent("Scalesworn Blessing", "{3}{W}", "Instant",
        "Bolster 1, then put a +1/+1 counter on each creature you control with a +1/+1 counter on it. (To bolster 1, choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)")

    private val imp = Cards.invent("Dtk02 Cinder Imp", "{R}", "Creature — Imp", "", "1/1")
    private val cub = Cards.invent("Dtk02 Steppe Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val colt = Cards.invent("Dtk02 Steppe Colt", "{1}{W}", "Creature — Horse", "", "2/2")
    private val ox = Cards.invent("Dtk02 Steppe Ox", "{3}{W}", "Creature — Ox", "", "3/4")
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 107.3c, 608.2h: X counts the hand as the spell resolves (the spell itself has left it); 701.39a: only your creatures, a choice among the
    // tied ones; 608.2c: the creature just bolstered gains trample too, and each other of yours with a +1/+1 counter, no opponent's
    @Test
    fun touchCountsTheHandAndGivesTrample() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 4))
        alice.battlefield(cub, colt)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        carol.battlefield(imp, counters = listOf(p1p1 to 1))
        alice.hand(touch, "Island", "Island", "Swamp")
        alice.casts(touch)
        allPass()
        alice.chooses(colt)
        expect {
            colt.counters(p1p1) shouldBe 3
            cub.counters(p1p1) shouldBe 0
            ox.counters(p1p1) shouldBe 1
            imp.counters(p1p1) shouldBe 1
            colt hasKeyword Keyword.Trample.kind
            ox hasKeyword Keyword.Trample.kind
            cub lacksKeyword Keyword.Trample.kind
            imp lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 107.1b, 122.1: with an empty hand X is 0 and no counter is put, but the other creature with a counter still gains trample
    @Test
    fun touchWithAnEmptyHand() = scenario {
        alice.battlefield(*lands("Forest", 4))
        alice.battlefield(cub)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.hand(touch)
        alice.casts(touch)
        resolveAll()
        expect {
            cub.counters(p1p1) shouldBe 0
            cub lacksKeyword Keyword.Trample.kind
            ox hasKeyword Keyword.Trample.kind
        }
    }

    // CR 508.3a, 701.39a: the least toughness as the trigger resolves, among its controller's creatures only; it may be the attacker itself
    @Test
    fun captainBolstersTheLeastToughness() = scenario(players = 3) {
        alice.battlefield(captain, cub)
        bob.battlefield(imp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain, defender = "carol")
        allPass()
        expect {
            captain.counters(p1p1) shouldBe 1
            captain.toughness shouldBe 2
            cub.counters(p1p1) shouldBe 0
            imp.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2c: the creature is destroyed first, so it isn't among those bolster looks at, even the caster's own with the least toughness
    @Test
    fun triumphBolstersAfterDestroying() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.battlefield(imp, cub, ox)
        alice.hand(triumph)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(imp)
        alice.casts(triumph, target = imp)
        allPass()
        expect {
            alice.graveyard has imp
            cub.counters(p1p1) shouldBe 1
            ox.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2b: its only target gone, the spell doesn't resolve and bolsters nothing
    @Test
    fun triumphWithoutItsTargetBolstersNothing() = scenario {
        alice.battlefield(*lands("Plains", 10))
        alice.battlefield(imp, cub)
        alice.hand(triumph, triumph)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(imp)
        alice.casts(triumph, target = imp)
        alice.casts(triumph, target = imp)
        resolveAll()
        expect {
            alice.graveyard has imp
            cub.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.6a, 701.39a: the creature that entered is one of the tied creatures its controller chooses among
    @Test
    fun foragerMayBolsterItself() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.battlefield(cub)
        alice.hand(forager)
        alice.casts(forager)
        allPass()
        allPass()
        alice.chooses(forager)
        expect {
            forager.counters(p1p1) shouldBe 2
            cub.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2c: the bolstered creature has a counter by the second instruction, so it gets another
    @Test
    fun blessingGivesTheBolsteredCreatureTwo() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4))
        alice.battlefield(imp, cub)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        bob.battlefield(colt, counters = listOf(p1p1 to 1))
        alice.hand(blessing)
        alice.casts(blessing)
        resolveAll()
        expect {
            imp.counters(p1p1) shouldBe 2
            cub.counters(p1p1) shouldBe 0
            ox.counters(p1p1) shouldBe 2
            colt.counters(p1p1) shouldBe 1
        }
    }

    // CR 613.4c: +1/+1 for the counters on the others, not its own; 701.39a: with the bonus its toughness isn't the least; it grows at once
    @Test
    fun radianceCountsTheOthersCounters() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.battlefield(imp, counters = listOf(p1p1 to 2))
        alice.battlefield(cub, counters = listOf(p1p1 to 1))
        alice.battlefield(ox)
        alice.hand(radiance)
        alice.casts(radiance, target = imp)
        resolveAll()
        expect {
            imp.toughness shouldBe 4
            imp hasKeyword Keyword.Vigilance.kind
        }
        alice.activates(imp)
        resolveAll()
        expect {
            imp.tapped shouldBe true
            cub.counters(p1p1) shouldBe 2
            imp.power shouldBe 5
            imp.toughness shouldBe 5
            ox.counters(p1p1) shouldBe 0
        }
    }

    // CR 109.5, 113.10: on an opponent's creature the bonus counts the Aura's controller's creatures, while the granted ability is its own
    // controller's: that player bolsters a creature of theirs
    @Test
    fun radianceOnAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 2))
        alice.battlefield(cub, counters = listOf(p1p1 to 3))
        bob.battlefield("Plains", ox)
        bob.battlefield(colt, counters = listOf(p1p1 to 1))
        carol.battlefield(imp, counters = listOf(p1p1 to 1))
        alice.hand(radiance)
        alice.casts(radiance, target = ox)
        resolveAll()
        expect {
            ox.power shouldBe 6
            ox.toughness shouldBe 7
        }
        alice.passes()
        bob.activates(ox)
        resolveAll()
        expect {
            colt.counters(p1p1) shouldBe 2
            cub.counters(p1p1) shouldBe 3
            imp.counters(p1p1) shouldBe 1
            ox.power shouldBe 6
        }
    }
}
