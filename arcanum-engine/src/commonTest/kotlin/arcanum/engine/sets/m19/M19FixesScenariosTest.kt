package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * Core Set 2019 fixes, played: "it" as the subject of "It deals damage …" and "its" in a number are the object the instructions named
 * before (the creature chosen, the target the counters went on, the card revealed), not the spell, which has no power (CR 608.2c,
 * 608.2h). The invented names carry the oracle text of Crush Underfoot, Nova Flame and Nissa's Revelation, and of two cards with the
 * same "it" after a target.
 */
class M19FixesScenariosTest {
    private val tremor = Cards.invent("Giantfoot Tremor M19fx", "{1}{R}", "Instant",
        "Choose a Giant creature you control. It deals damage equal to its power to target creature.")
    private val bigGiant = Cards.invent("Cragback Giant M19fx", "{4}{R}", "Creature — Giant", "", "4/4")
    private val lifelinkGiant = Cards.invent("Dawnhide Giant M19fx", "{2}{W}", "Creature — Giant", "Lifelink", "2/3")
    private val brute = Cards.invent("Tusked Brute M19fx", "{2}{G}", "Creature — Boar", "", "3/5")
    private val kindling = Cards.invent("Starburst Kindling M19fx", "{X}{2}{R}{R}", "Sorcery",
        "Put X +1/+1 counters on target creature you control. It deals damage equal to its power to each other creature.")
    private val ox = Cards.invent("Furrow Ox M19fx", "{1}{G}", "Creature — Ox", "", "2/2")
    private val wall = Cards.invent("Ashen Wall M19fx", "{1}{W}", "Creature — Wall", "Defender", "0/5")
    private val unveiling = Cards.invent("Verdant Unveiling M19fx", "{5}{G}{G}", "Sorcery",
        "Scry 5, then reveal the top card of your library. If it's a creature card, you draw cards equal to its power and you gain life " +
            "equal to its toughness.")
    private val hulk = Cards.invent("Mossback Hulk M19fx", "{3}{G}", "Creature — Beast", "", "3/4")
    private val lunge = Cards.invent("Kindled Lunge M19fx", "{1}{R}", "Instant",
        "Target creature you control gets +2/+0 until end of turn. It deals damage equal to its power to any target.")
    private val prod = Cards.invent("Emberhorn Prod M19fx", "{2}{R}", "Sorcery",
        "Put a +1/+1 counter on target creature you control. It deals damage equal to its power to target creature.")

    // CR 608.2c, 608.2h, 702.15b: the Giant chosen as the spell resolves deals damage equal to its power: the lifelink Giant's 2 (not the
    // other Giant's 4, not the spell's none), and its controller gains that much
    @Test
    fun chosenGiantDealsItsPowerAsTheSource() = scenario {
        alice.battlefield(bigGiant, lifelinkGiant, "Mountain", "Mountain")
        alice.hand(tremor)
        bob.battlefield(brute)
        alice.casts(tremor, target = brute)
        playOut(lifelinkGiant)
        expect {
            alice.graveyard has tremor
            brute.view.obj?.damage shouldBe 2
            alice.life shouldBe 22
        }
    }

    // CR 608.2c, 608.2h, 122.1: the target with X counters (3/3 with X = 1) deals 3 damage to each other creature of every player, not to
    // itself (3 players)
    @Test
    fun targetWithCountersDealsItsPowerToEveryOtherCreature() = scenario(players = 3) {
        alice.battlefield(ox, wall, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(kindling)
        bob.battlefield(brute)
        carol.battlefield(lifelinkGiant)
        alice.casts(kindling, target = ox, x = 1)
        resolveAll()
        expect {
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            ox.view.obj?.damage shouldBe 0
            wall.view.obj?.damage shouldBe 3
            brute.view.obj?.damage shouldBe 3
            carol.graveyard has lifelinkGiant
        }
    }

    // CR 608.2h: the revealed card's power is the number of cards drawn and its toughness the life gained (3/4: three cards, the revealed
    // card first, and 4 life)
    @Test
    fun revealedCreaturesPowerIsTheCardsDrawn() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(unveiling)
        alice.library(hulk, "Island", "Island", "Island", "Island", "Swamp", "Swamp")
        alice.casts(unveiling)
        playOut()
        expect {
            alice.hand has hulk
            alice.hand.size shouldBe 3
            alice.life shouldBe 24
        }
    }

    // CR 608.2c: "it" is the pumped target, before "any target": 4 damage to Bob
    @Test
    fun pumpedTargetDealsItsPowerToAPlayer() = scenario {
        alice.battlefield(ox, "Mountain", "Mountain")
        alice.hand(lunge)
        alice.casts(lunge, targets = listOf(ox, "bob"))
        resolveAll()
        expect {
            bob.life shouldBe 16
            ox.view.obj?.damage shouldBe 0
        }
    }

    // CR 115.3, 608.2c: the two "target creature"s are two targets; the first, with its counter (3/3), deals 3 damage to the second,
    // Bob's 0/5 wall (before, both were the second, and the wall dealt its own 0 to itself)
    @Test
    fun counteredTargetDealsItsPowerToTheSecondTarget() = scenario {
        alice.battlefield(ox, "Mountain", "Mountain", "Mountain")
        alice.hand(prod)
        bob.battlefield(wall)
        alice.casts(prod, targets = listOf(ox, wall))
        resolveAll()
        expect {
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            ox.view.obj?.damage shouldBe 0
            wall.view.obj?.damage shouldBe 3
        }
    }
}
