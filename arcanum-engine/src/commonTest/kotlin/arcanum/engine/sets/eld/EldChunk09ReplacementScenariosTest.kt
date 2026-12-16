package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** ELD chunk 09 played: lands that enter tapped unless you control certain lands, creatures entering with counters, damage turned into counters
 * removed, and a Treasure-like X entering and a counter mover. */
class EldChunk09ReplacementScenariosTest {
    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val keep = Cards.invent("Hearthstone Keep", null, "Land", """
        This land enters tapped unless you control a Plains.
        {T}: Add {W}.
        {2}{W}{W}, {T}: Create a 1/1 white Human creature token.
    """)
    private val mine = Cards.invent("Anvilreach Mine", null, "Land — Mountain", """
        ({T}: Add {R}.)
        This land enters tapped unless you control three or more other Mountains.
        When this land enters untapped, create a 1/1 red Dwarf creature token.
    """)
    private val goblin = Cards.invent("Gruntgully the Giving", "{1}{R}{G}", "Legendary Creature — Goblin Shaman",
        "Each other non-Human creature you control enters with an additional +1/+1 counter on it.", "3/3")
    private val bear = Cards.invent("Thicket Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val squire = Cards.invent("Village Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val knight = Cards.invent("Oathbound Champion", "{1}{B}{B}", "Creature — Human Knight", """
        This creature enters with four +1/+1 counters on it.
        This creature attacks each combat if able.
        If damage would be dealt to this creature while it has a +1/+1 counter on it, prevent that damage and remove a +1/+1 counter from it.
    """, "0/0")
    private val bolt = Cards.invent("Emberwick Lash", "{R}", "Instant", "Emberwick Lash deals 3 damage to target creature.")
    private val hydra = Cards.invent("Rootbane Hydra", "{X}{G}{G}", "Creature — Turtle Hydra", """
        This creature enters with X +1/+1 counters on it.
        {2}{G}, Remove a +1/+1 counter from this creature: Destroy target artifact or enchantment.
    """, "0/0")
    private val trinket = Cards.invent("Dusty Trinket", "{1}", "Artifact", "")
    private val rack = Cards.invent("Spear Rack", "{4}", "Artifact", """
        This artifact enters with three +1/+1 counters on it.
        {T}: Move a +1/+1 counter from this artifact onto target creature. Activate only as a sorcery.
    """)
    private val caves = Cards.invent("Mossy Falls", null, "Land", """
        This land enters tapped.
        When this land enters, you gain 1 life.
        {T}: Add {G} or {U}.
    """)

    // CR 614.1c, 305.1: tapped without a Plains, untapped with one
    @Test
    fun keepEntersTappedWithoutAPlains() = scenario {
        alice.hand(keep)
        alice.plays(keep)
        expect { keep.tapped shouldBe true }
    }

    @Test
    fun keepEntersUntappedWithAPlains() = scenario {
        alice.battlefield("Plains")
        alice.hand(keep)
        alice.plays(keep)
        expect { keep.tapped shouldBe false }
    }

    // CR 614.1c, 603.6a: with three other Mountains it enters untapped and makes the Dwarf; the trigger doesn't happen when it enters tapped
    @Test
    fun mineEntersUntappedWithThreeMountainsAndMakesADwarf() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(mine)
        alice.plays(mine)
        resolveAll()
        expect {
            mine.tapped shouldBe false
            alice.battlefield.names.size shouldBe 5
        }
    }

    @Test
    fun mineEntersTappedWithTwoMountainsAndMakesNothing() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(mine)
        alice.plays(mine)
        resolveAll()
        expect {
            mine.tapped shouldBe true
            alice.battlefield.names.size shouldBe 3
        }
    }

    // CR 614.1c, 614.12: a non-Human creature gets the counter, a Human and the goblin itself don't
    @Test
    fun goblinGivesNonHumansACounter() = scenario {
        alice.battlefield(goblin, "Forest", "Forest", "Plains")
        alice.hand(bear, squire)
        alice.casts(bear)
        resolveAll()
        alice.casts(squire)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 1
            bear.power shouldBe 3
            squire.counters(p1p1) shouldBe 0
            goblin.counters(p1p1) shouldBe 0
        }
    }

    // CR 614.1c, 615.1, 122.1: each damage is prevented and costs a counter while one remains; the knight enters as a 4/4
    @Test
    fun knightLosesACounterInsteadOfTakingDamage() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain")
        alice.hand(knight, bolt)
        alice.casts(knight)
        resolveAll()
        expect { knight.counters(p1p1) shouldBe 4 }
        alice.casts(bolt, target = knight)
        resolveAll()
        expect {
            knight.counters(p1p1) shouldBe 3
            alice.battlefield has knight
        }
    }

    // CR 107.3, 614.1c: X is chosen as it's cast, and the Hydra enters with that many counters
    @Test
    fun hydraEntersWithXCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(hydra)
        alice.casts(hydra, x = 3)
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 3 }
    }

    // CR 118.12 (removing a counter as a cost), 701.7: the counter goes, the artifact is destroyed
    @Test
    fun hydraRemovesACounterToDestroyAnArtifact() = scenario {
        alice.battlefield(hydra, "Forest", "Forest", "Forest", counters = listOf(p1p1 to 2))
        bob.battlefield(trinket)
        alice.activates(hydra, target = trinket)
        playOut()
        expect {
            hydra.counters(p1p1) shouldBe 1
            bob.graveyard has trinket
        }
    }

    // CR 614.1c, 122.2: three counters, one moved to a creature at sorcery speed
    @Test
    fun rackEntersWithThreeAndMovesOne() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", bear)
        alice.hand(rack)
        alice.casts(rack)
        resolveAll()
        expect { rack.counters(p1p1) shouldBe 3 }
        alice.activates(rack, target = bear)
        resolveAll()
        expect {
            rack.counters(p1p1) shouldBe 2
            bear.counters(p1p1) shouldBe 1
        }
    }

    // CR 614.1c, 603.6a: tapped, and the trigger gains the life
    @Test
    fun fallsEntersTappedAndGainsLife() = scenario {
        alice.hand(caves)
        alice.plays(caves)
        resolveAll()
        expect {
            caves.tapped shouldBe true
            alice.life shouldBe 21
        }
    }
}
